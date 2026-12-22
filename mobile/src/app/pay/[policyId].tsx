import { router, useLocalSearchParams } from 'expo-router';
import { useCallback, useEffect, useState } from 'react';
import { ActivityIndicator, StyleSheet, Text, View } from 'react-native';
import { ApiError } from '../../api';
import { FREQUENCY_NAMES, ugx, inFuture, longDate } from '../../apply';
import { Icon } from '../../components/Icon';
import { tones } from '../../components/learn';
import { Bullets, Choice, Eyebrow, providerColors, Steps } from '../../components/pay';
import { Body, Button, Card, Field, Note, Screen, TextLink, Title } from '../../components/ui';
import { answerTestPrompt, networkOf, pay, Payment, PolicyAccount } from '../../pay';
import { savedProfile } from '../../session';
import { colors, fonts, type } from '../../theme';

type Provider = 'mtn' | 'airtel';
const NAMES: Record<Provider, string> = { mtn: 'MTN MoMo', airtel: 'Airtel Money' };
const CHECK_PENDING: Record<Provider, string> = { mtn: '*165#', airtel: '*185#' };

/**
 * Pay the premium by mobile money (FR-M-01). Figma 11: amount and how to pay. Figma 12b: the
 * request waits for the payer's PIN on their phone. Figma 12c: it did not go through, with the
 * reason and a retry. Success moves to Figma 13, cover active. The app never asks for the PIN.
 */
export default function PayScreen() {
  const { policyId } = useLocalSearchParams<{ policyId: string }>();
  const [policy, setPolicy] = useState<PolicyAccount | null>(null);
  const [payment, setPayment] = useState<Payment | null>(null);
  const [provider, setProvider] = useState<Provider>('mtn');
  const [own, setOwn] = useState('');
  const [other, setOther] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<ApiError | null>(null);

  const show = useCallback((p: Payment) => {
    if (p.status === 'successful') {
      router.replace(`/pay/done/${p.id}`);
      return;
    }
    setPayment(p);
  }, []);

  useEffect(() => {
    pay.policy(policyId).then((p) => {
      setPolicy(p);
      if (p.openPayment) show(p.openPayment);
    }).catch((e: ApiError) => setError(e));
    savedProfile().then((sp) => {
      if (!sp?.phone) return;
      setOwn(sp.phone);
      setProvider(networkOf(sp.phone) ?? 'mtn');
    });
  }, [policyId, show]);

  // While the request waits on the phone, look again every 3 seconds
  const waiting = payment && ['initiated', 'pending'].includes(payment.status);
  useEffect(() => {
    if (!waiting || !payment) return;
    const t = setInterval(() => {
      pay.get(payment.id).then(show).catch(() => undefined);
    }, 3000);
    return () => clearInterval(t);
  }, [waiting, payment, show]);

  if (!policy) {
    return <Screen title="Pay your premium">{error ? <Note tone="error" icon="info">{error.message}</Note>
      : <ActivityIndicator color={colors.primary} />}</Screen>;
  }

  const amount = policy.amountDueUgx;
  const first = policy.status === 'awaiting_payment';
  const number = other ?? own;

  async function start(p: Provider = provider) {
    setBusy(true);
    setError(null);
    try {
      show(await pay.start(policy!.id, p, other ?? undefined));
    } catch (e) {
      const err = e as ApiError;
      setError(err);
      if (err.code === 'payment_in_progress') {
        const fresh = await pay.policy(policy!.id);
        if (fresh.openPayment) show(fresh.openPayment);
      }
    } finally {
      setBusy(false);
    }
  }

  async function checkAgain() {
    if (!payment) return;
    setBusy(true);
    try {
      show(await pay.get(payment.id));
    } finally {
      setBusy(false);
    }
  }

  // ---- waiting for the PIN (12b) ----
  if (payment && waiting) {
    return (
      <Screen title="Payment" onBack={() => router.replace(`/policy/${policy.id}`)}>
        <View style={{ alignItems: 'center', gap: 12, paddingTop: 8 }}>
          <View style={s.ring}><ActivityIndicator size="large" color={colors.primary} /></View>
          <Title center>Approve on your phone</Title>
          <Body center>We asked {payment.providerLabel} for {ugx(payment.amountUgx)} from {payment.payerPhone}.
            Enter your mobile money PIN on that phone to approve.</Body>
        </View>
        <Card>
          <Steps steps={[
            { label: 'Payment request sent', state: 'done' },
            { label: 'Approve with your PIN', state: 'current' },
            { label: first ? 'Policy activates when confirmed' : 'Receipt when confirmed', state: 'todo' },
          ]} />
        </Card>
        <Note icon="info">No prompt? Dial {CHECK_PENDING[payment.provider]} and check pending approvals. This app never asks for your PIN.</Note>
        {__DEV__ && <TestPrompt payment={payment} onAnswered={checkAgain} />}
      </Screen>
    );
  }

  // ---- did not go through (12c) or no answer yet ----
  if (payment && (payment.status === 'failed' || payment.status === 'timed_out')) {
    const timedOut = payment.status === 'timed_out';
    return (
      <Screen title="Payment" onBack={() => router.replace(`/policy/${policy.id}`)} actions={<>
        <Button label="Try again" onPress={() => start(payment.provider)} busy={busy} />
        {timedOut
          ? <Button label="I approved it: check again" variant="secondary" onPress={checkAgain} />
          : <Button label="Pay with another number" variant="secondary" onPress={() => { setPayment(null); setError(null); }} />}
      </>}>
        <View style={{ alignItems: 'center', gap: 12, paddingTop: 8 }}>
          <View style={[s.ring, { backgroundColor: timedOut ? colors.primarySoft : colors.dangerSoft }]}>
            <Icon name={timedOut ? 'clock' : 'close'} size={34} color={timedOut ? colors.primary : colors.danger} />
          </View>
          <Title center>{timedOut ? 'No answer yet' : 'Payment didn’t go through'}</Title>
          <Body center>{timedOut
            ? `${payment.providerLabel} has not told us the payment was approved. If you approved it, it will show here; we keep checking for 24 hours.`
            : `${payment.failureReason ?? `${payment.providerLabel} did not accept the payment.`} No money was taken.`}</Body>
        </View>
        {!timedOut && (
          <Card style={{ gap: 10 }}>
            <Eyebrow>COMMON REASONS</Eyebrow>
            <Bullets tone={colors.textMuted} items={['The prompt timed out before the PIN was entered',
              'Not enough balance on the number', 'The PIN was entered wrongly']} />
          </Card>
        )}
        <Note icon="shield">{first
          ? (inFuture(policy.startDate)
            ? `Your quote and signed summary are saved. Your cover starts on ${longDate(policy.startDate)}, once a payment has gone through.`
            : 'Your quote and signed summary are saved. Your cover starts as soon as a payment goes through.')
          : 'Your cover is not affected yet. Pay before the due date to keep it.'}</Note>
        {error && <Note tone="error" icon="info">{error.message}</Note>}
      </Screen>
    );
  }

  // ---- choose how to pay (11) ----
  if (amount == null) {
    return (
      <Screen title="Pay your premium" actions={<Button label="View my policy" onPress={() => router.replace(`/policy/${policy.id}`)} />}>
        <Title>Nothing to pay now</Title>
        <Body>{policy.productTitle} is {policy.statusLabel.toLowerCase()}. There is no payment due.</Body>
      </Screen>
    );
  }
  const wrongNetwork = number && networkOf(number) && networkOf(number) !== provider;
  return (
    <Screen title="Pay your premium" onBack={() => router.replace(`/policy/${policy.id}`)}
      actions={<Button label={`Pay ${ugx(amount)}`} onPress={() => start()} busy={busy} disabled={!number || !!wrongNetwork} />}>
      {first && <Text style={s.step}>STEP 4 OF 4 · PAYMENT</Text>}
      <Card style={{ gap: 6 }}>
        <Text style={type.small}>{policy.productTitle} · {(FREQUENCY_NAMES[policy.breakdown.frequency] ?? '').toLowerCase()}</Text>
        <Text style={s.amount}>{ugx(amount)}</Text>
        <Text style={type.small}>{first ? (inFuture(policy.startDate) ? `Cover starts on ${longDate(policy.startDate)}, once the payment is confirmed.`
          : 'Cover starts as soon as the payment is confirmed.')
          : `Instalment due ${policy.nextDueDate ?? ''}`}</Text>
      </Card>
      <Eyebrow>PAY WITH</Eyebrow>
      <View style={{ gap: 10 }} accessibilityRole="radiogroup">
        {(['mtn', 'airtel'] as Provider[]).map((p) => (
          <Choice key={p} selected={provider === p} onPress={() => setProvider(p)} title={NAMES[p]} badge={p === 'mtn' ? 'M' : 'A'}
            badgeColor={p === 'mtn' ? providerColors.mtn : '#f6d5da'}
            detail={number && networkOf(number) === p ? number : undefined} />
        ))}
      </View>
      {other === null ? (
        <TextLink label="Pay from another number" onPress={() => setOther('')} />
      ) : (
        <Field label="Mobile money number" value={other} onChange={(v) => { setOther(v); const n = networkOf(v); if (n) setProvider(n); }}
          keyboard="phone-pad" placeholder="0772 123 456" autoComplete="tel"
          error={error?.field === 'phone' ? error.message : undefined} />
      )}
      {wrongNetwork && <Note tone="error" icon="info">This number is on {NAMES[networkOf(number)!]}. Choose it above, or use another number.</Note>}
      <Note icon="lock">You approve the payment on your phone with your mobile money PIN. This app never asks for your PIN.</Note>
      {error && error.field !== 'phone' && <Note tone="error" icon="info">{error.message}</Note>}
    </Screen>
  );
}

/**
 * Development only: the mobile money prompt the payer would see on their phone, so the demo
 * can approve or refuse without a real MTN or Airtel account.
 */
function TestPrompt({ payment, onAnswered }: { payment: Payment; onAnswered: () => void }) {
  const [busy, setBusy] = useState(false);
  async function answer(a: 'approve' | 'decline' | 'insufficient_funds') {
    setBusy(true);
    try {
      await answerTestPrompt(payment.reference, a);
      onAnswered();
    } finally {
      setBusy(false);
    }
  }
  return (
    <View style={s.test}>
      <Text style={[type.small, { fontFamily: fonts.extrabold }]}>TEST PROMPT · DEVELOPMENT ONLY</Text>
      <Text style={type.small}>{payment.providerLabel}: pay {ugx(payment.amountUgx)} to the insurer? Ref {payment.reference}</Text>
      <Button label="Approve" onPress={() => answer('approve')} busy={busy} />
      <View style={{ flexDirection: 'row', gap: 8 }}>
        <View style={{ flex: 1 }}><Button label="Decline" variant="secondary" onPress={() => answer('decline')} /></View>
        <View style={{ flex: 1 }}><Button label="No balance" variant="secondary" onPress={() => answer('insufficient_funds')} /></View>
      </View>
      <Text style={type.small}>Or leave it: after 10 minutes it shows as no answer.</Text>
    </View>
  );
}

const s = StyleSheet.create({
  step: { fontFamily: fonts.extrabold, fontSize: 12, letterSpacing: 1, color: colors.accent },
  amount: { fontFamily: fonts.heading, fontSize: 32, lineHeight: 40, color: colors.ink },
  ring: { width: 76, height: 76, borderRadius: 38, backgroundColor: tones.covered.soft, alignItems: 'center', justifyContent: 'center' },
  test: { gap: 8, borderWidth: 1, borderStyle: 'dashed', borderColor: colors.textMuted, borderRadius: 14, padding: 14 },
});
