import { router, useLocalSearchParams } from 'expo-router';
import { useCallback, useEffect, useState } from 'react';
import { ActivityIndicator, Pressable, StyleSheet, Text, View } from 'react-native';
import { ApiError } from '../../../api';
import { FREQUENCY_NAMES, longDate, ugx } from '../../../apply';
import { RenewalCard } from '../../../components/renewal';
import { tones } from '../../../components/learn';
import { Bullets, Eyebrow, Row, Tick } from '../../../components/pay';
import { Body, Button, Card, CodeBoxes, Note, Screen, TextLink, Title } from '../../../components/ui';
import { per, sign, Summary, timeOf } from '../../../pay';
import { colors, fonts, type } from '../../../theme';

/**
 * Review and sign (UC-03). Figma 04f: the one-screen summary, with how often to pay and the
 * tick (FR-P-05). Figma 33 / 33b: the SMS code that signs that exact summary; it works 5 minutes,
 * and three wrong codes pause signing for 30 minutes (FR-P-06, FR-P-07). Signing creates the
 * policy and goes on to payment.
 */
export default function SignScreen() {
  const { id } = useLocalSearchParams<{ id: string }>();
  const [sum, setSum] = useState<Summary | null>(null);
  const [step, setStep] = useState<'summary' | 'code'>('summary');
  const [frequency, setFrequency] = useState<string | null>(null);
  const [read, setRead] = useState(false);
  const [code, setCode] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<ApiError | null>(null);
  const [now, setNow] = useState(() => Date.now());

  const show = useCallback((s: Summary) => {
    if (s.policy) {
      router.replace(s.policy.status === 'awaiting_payment' ? `/pay/${s.policy.id}` : `/policy/${s.policy.id}`);
      return;
    }
    setSum(s);
    setFrequency((f) => f ?? s.frequency ?? s.quote?.frequencyOptions[0]?.frequency ?? null);
    const live = s.signing?.expiresAt && new Date(s.signing.expiresAt).getTime() > Date.now();
    if (s.status === 'confirmed' && live) setStep('code');
  }, []);

  useEffect(() => {
    sign.summary(id).then(show).catch((e: ApiError) => setError(e));
  }, [id, show]);

  useEffect(() => {
    if (step !== 'code') return;
    const t = setInterval(() => setNow(Date.now()), 1000);
    return () => clearInterval(t);
  }, [step]);

  if (!sum) {
    return <Screen title="Before you sign">{error ? <Note tone="error" icon="info">{error.message}</Note>
      : <ActivityIndicator color={colors.primary} />}</Screen>;
  }

  const q = sum.quote;
  const chosen = q?.frequencyOptions.find((o) => o.frequency === frequency) ?? q?.frequencyOptions[0];

  async function confirmAndSend() {
    if (!chosen) return;
    setBusy(true);
    setError(null);
    try {
      await sign.confirm(sum!.applicationId, chosen.frequency);
      const s = await sign.sendCode(sum!.applicationId);
      setSum(s);
      setCode('');
      setStep('code');
    } catch (e) {
      const err = e as ApiError;
      // A code sent a moment ago still works: go to it rather than block
      if (err.code === 'code_recently_sent') {
        setSum(await sign.summary(sum!.applicationId));
        setStep('code');
      } else {
        setError(err);
      }
    } finally {
      setBusy(false);
    }
  }

  async function resend() {
    setBusy(true);
    setError(null);
    try {
      setSum(await sign.sendCode(sum!.applicationId));
      setCode('');
    } catch (e) {
      setError(e as ApiError);
    } finally {
      setBusy(false);
    }
  }

  async function submit() {
    setBusy(true);
    setError(null);
    try {
      show(await sign.sign(sum!.applicationId, code));
    } catch (e) {
      const err = e as ApiError;
      setError(err);
      setCode('');
      if (['wrong_code', 'signing_locked', 'summary_changed', 'code_expired'].includes(err.code)) {
        setSum(await sign.summary(sum!.applicationId).catch(() => sum));
      }
    } finally {
      setBusy(false);
    }
  }

  if (step === 'code' && sum.signing) {
    const g = sum.signing;
    const left = g.expiresAt ? Math.max(0, Math.round((new Date(g.expiresAt).getTime() - now) / 1000)) : 0;
    const resendIn = g.resendAt ? Math.max(0, Math.round((new Date(g.resendAt).getTime() - now) / 1000)) : 0;
    const locked = g.lockedUntil && new Date(g.lockedUntil).getTime() > now;
    const codeError = error && ['wrong_code', 'code_expired', 'signing_locked'].includes(error.code);
    return (
      <Screen title="Sign your policy" onBack={() => setStep('summary')}
        actions={<Button label="Sign and continue to payment" onPress={submit} disabled={code.length !== 6 || !!locked || left === 0} busy={busy} />}>
        <Title>Enter the code we sent</Title>
        <Body>We sent a 6-digit code to {g.phone}. Entering it is your electronic signature on the application and the summary you confirmed.</Body>
        <CodeBoxes value={code} onChange={setCode} error={!!codeError} />
        {codeError ? (
          <Text style={[type.small, { color: colors.danger }]} accessibilityLiveRegion="polite">
            {error!.code === 'wrong_code' ? `${error!.message.replace(/\.$/, '')}, then signing pauses for 30 minutes.` : error!.message}
          </Text>
        ) : left > 0 ? (
          <Text style={type.small}>Code expires in {mmss(left)} · {g.triesLeft} {g.triesLeft === 1 ? 'try' : 'tries'}</Text>
        ) : (
          <Text style={[type.small, { color: colors.danger }]}>This code has expired. Ask for a new one.</Text>
        )}
        {!locked && (
          <View style={{ flexDirection: 'row', gap: 6, alignItems: 'center' }}>
            <Text style={type.small}>Didn’t get it?</Text>
            {resendIn > 0 ? <Text style={type.small}>Resend in {mmss(resendIn)}</Text>
              : <Pressable onPress={resend} accessibilityRole="button" hitSlop={8}><Text style={type.link}>Send a new code</Text></Pressable>}
          </View>
        )}
        {error && !codeError && <Note tone="error" icon="info">{error.message}</Note>}
        <Card style={{ gap: 8 }}>
          <Eyebrow>YOU ARE SIGNING</Eyebrow>
          <Body>Application {sum.number}, with your answers and documents</Body>
          {sum.confirmedAt && <Body>The summary you confirmed today at {timeOf(sum.confirmedAt)}</Body>}
          {chosen && <Body>{sum.productTitle}, {ugx(chosen.instalmentUgx)} {per(chosen.frequency)}</Body>}
        </Card>
        <Note icon="shield">A signed copy is kept with the time and the exact summary you saw.</Note>
        <TextLink label="Change how often you pay" onPress={() => setStep('summary')} />
      </Screen>
    );
  }

  const blocked = sum.quoteExpired || !q || !['quoted', 'confirmed'].includes(sum.status);
  return (
    <Screen title="Before you sign" actions={!blocked ? (
      <Button label="Confirm and sign with SMS code" onPress={confirmAndSend} disabled={!read || !chosen} busy={busy} />
    ) : (
      <Button label="Back to my application" variant="secondary" onPress={() => router.replace(`/apply/status/${sum.applicationId}`)} />
    )}>
      <Text style={s.step}>STEP 3 OF 4 · SUMMARY</Text>
      <Title>What you are agreeing to</Title>
      {sum.quoteExpired && <Note tone="error" icon="info">This quote has expired. Ask the insurer for a new one.</Note>}
      {sum.renewal && <RenewalCard renewal={sum.renewal} quote={q} versionId={sum.versionId} />}
      {q && chosen && (
        <>
          {q.frequencyOptions.length > 1 && (
            <View style={s.tabs} accessibilityRole="tablist">
              {q.frequencyOptions.map((o) => {
                const on = o.frequency === chosen.frequency;
                return (
                  <Pressable key={o.frequency} onPress={() => setFrequency(o.frequency)} style={[s.tab, on && s.tabOn]}
                    accessibilityRole="tab" accessibilityState={{ selected: on }}>
                    <Text style={[s.tabText, on && { color: colors.ink }]}>{FREQUENCY_NAMES[o.frequency] ?? o.frequency}</Text>
                  </Pressable>
                );
              })}
            </View>
          )}
          <Card style={{ gap: 14 }}>
            <View style={{ gap: 8 }}>
              <Eyebrow color={tones.covered.dot}>COVERED</Eyebrow>
              <Body>{q.insuredSummary}, up to {ugx(q.sumInsuredUgx)}</Body>
              <Bullets items={q.terms.benefits} tone={tones.covered.dot} />
            </View>
            {!!q.terms.exclusions?.length && (
              <View style={{ gap: 8 }}>
                <Eyebrow color={tones.not_covered.dot}>NOT COVERED</Eyebrow>
                <Bullets items={q.terms.exclusions} tone={tones.not_covered.dot} />
              </View>
            )}
            {!!(q.terms.limits?.length || q.terms.conditions?.length) && (
              <View style={{ gap: 8 }}>
                <Eyebrow color={colors.primary}>LIMITS AND CONDITIONS</Eyebrow>
                <Bullets items={[...(q.terms.limits ?? []), ...(q.terms.conditions ?? [])]} tone={colors.primary} />
              </View>
            )}
            {sum.beneficiaries.length > 0 && (
              <View style={{ gap: 6 }}>
                <Eyebrow>WHO RECEIVES THE PAYOUT</Eyebrow>
                {sum.beneficiaries.map((b) => (
                  <Body key={b.id}>{b.firstName} {b.surname}, {b.relationship} · {b.sharePercent}%</Body>
                ))}
              </View>
            )}
            <View style={s.rule} />
            <View style={{ gap: 8 }}>
              <Eyebrow>PREMIUM</Eyebrow>
              <Text style={s.premium}>{ugx(chosen.instalmentUgx)} <Text style={type.body}>{per(chosen.frequency)}</Text></Text>
              {chosen.payments > 1 && <Text style={type.small}>{chosen.payments} payments, {ugx(chosen.totalUgx)} a year in total</Text>}
              <Row label="Your excess" value={q.excessUgx ? `${ugx(q.excessUgx)} per claim` : 'None'} />
              <Row label="Cover starts" value={sum.renewal && q ? longDate(q.coverStart) : 'When the first payment is confirmed'} />
              {sum.coverEnd && <Row label="Cover runs" value="One year" />}
              <Row label="Quote valid until" value={longDate(q.validUntil)} />
            </View>
          </Card>
          {!blocked && <Tick checked={read} onChange={setRead} label="I have read this summary, including what is not covered." />}
          <TextLink label="Read the full policy wording ›" onPress={() => router.push(`/learn/wording/${sum.versionId}`)} />
        </>
      )}
      {error && <Note tone="error" icon="info">{error.message}</Note>}
    </Screen>
  );
}

function mmss(seconds: number): string {
  return `${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, '0')}`;
}

const s = StyleSheet.create({
  step: { fontFamily: fonts.extrabold, fontSize: 12, letterSpacing: 1, color: colors.accent },
  tabs: { flexDirection: 'row', backgroundColor: colors.border, borderRadius: 12, padding: 4 },
  tab: { flex: 1, height: 40, borderRadius: 9, alignItems: 'center', justifyContent: 'center' },
  tabOn: { backgroundColor: colors.surface },
  tabText: { fontFamily: fonts.bold, fontSize: 14, color: colors.textMuted },
  premium: { fontFamily: fonts.heading, fontSize: 26, lineHeight: 34, color: colors.ink },
  rule: { height: 1, backgroundColor: colors.border },
});
