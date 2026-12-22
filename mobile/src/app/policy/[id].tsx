import { router, useFocusEffect, useLocalSearchParams } from 'expo-router';
import { useCallback, useState } from 'react';
import { ActivityIndicator, Pressable, StyleSheet, Text, View } from 'react-native';
import { ApiError } from '../../api';
import { apply, ApplicationRow, FREQUENCY_NAMES, inFuture, longDate, ugx } from '../../apply';
import { Icon } from '../../components/Icon';
import { tones } from '../../components/learn';
import { Eyebrow, Row } from '../../components/pay';
import { Body, Button, Card, Note, Screen } from '../../components/ui';
import { pay, per, PolicyAccount } from '../../pay';
import { colors, fonts, type } from '../../theme';

const STATUS_TONE: Record<string, { bg: string; fg: string }> = {
  active: { bg: tones.covered.soft, fg: tones.covered.dot },
  awaiting_payment: { bg: '#fbeedf', fg: colors.accent },
  grace_period: { bg: colors.dangerSoft, fg: colors.danger },
};

/**
 * Figma 41: the policy. Figma 40: payments and receipts, with how the premium is made up
 * (FR-M-04) and every instalment and payment tried (FR-M-04).
 */
export default function PolicyScreen() {
  const { id } = useLocalSearchParams<{ id: string }>();
  const [p, setP] = useState<PolicyAccount | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [renewal, setRenewal] = useState<ApplicationRow | null>(null);

  useFocusEffect(useCallback(() => {
    pay.policy(id).then(setP).catch((e: ApiError) => setError(e.message));
    apply.mine().then((rows) => setRenewal(rows.find((r) => r.renewsPolicyId === id
      && ['submitted', 'info_requested', 'quoted', 'confirmed'].includes(r.status)) ?? null)).catch(() => setRenewal(null));
  }, [id]));

  if (!p) {
    return <Screen title="Policy">{error ? <Note tone="error" icon="info">{error}</Note> : <ActivityIndicator color={colors.primary} />}</Screen>;
  }
  const b = p.breakdown;
  const tone = STATUS_TONE[p.status] ?? { bg: colors.bg, fg: colors.textMuted };
  return (
    <Screen title={p.productTitle} onBack={() => router.replace('/policies')} actions={p.amountDueUgx != null && p.status === 'awaiting_payment' ? (
      <Button label={p.openPayment ? 'See the payment waiting' : `Pay ${ugx(p.amountDueUgx)} to start cover`} onPress={() => router.push(`/pay/${p.id}`)} />
    ) : p.amountDueUgx != null ? (
      <Button label={`Pay next instalment, ${ugx(p.amountDueUgx)}`} variant="secondary" onPress={() => router.push(`/pay/${p.id}`)} />
    ) : undefined}>
      <View style={{ flexDirection: 'row', alignItems: 'center', gap: 10 }}>
        <View style={[s.badge, { backgroundColor: tone.bg }]}><Text style={[s.badgeText, { color: tone.fg }]}>{p.statusLabel}</Text></View>
        <Text style={type.small}>Policy {p.number}</Text>
      </View>
      {p.status === 'awaiting_payment' && (
        <Note icon="clock">You have signed. {inFuture(p.startDate) ? `Cover starts on ${longDate(p.startDate)}, once the first payment is confirmed.`
          : 'Cover starts as soon as the first payment is confirmed.'}</Note>
      )}
      {renewal && (
        <Button label={renewal.status === 'quoted' || renewal.status === 'confirmed' ? 'See your renewal offer' : 'Renewal being prepared'}
          onPress={() => router.push(`/apply/status/${renewal.id}`)} />
      )}
      <Card style={{ gap: 10 }}>
        <Row label="Cover period" value={`${longDate(p.startDate)} – ${longDate(p.endDate)}`} />
        <Row label="What is insured" value={p.insuredSummary} />
        <Row label="Sum insured" value={ugx(p.sumInsuredUgx)} />
        <Row label="Your excess" value={p.excessUgx ? `${ugx(p.excessUgx)} per claim` : 'None'} />
        <Row label="Premium" value={`${ugx(b.instalmentUgx)} ${per(b.frequency)}`} />
        {p.signedAt && <Row label="Signed with SMS code" value={`${longDate(p.signedAt)}`} />}
      </Card>

      <Eyebrow>HOW YOUR PREMIUM IS MADE UP</Eyebrow>
      <Card style={{ gap: 10 }}>
        <Row label="Yearly premium" value={ugx(b.yearlyPremiumUgx)} />
        {b.payments > 1 && <Row label={`Extra for paying ${(FREQUENCY_NAMES[b.frequency] ?? '').toLowerCase()}`} value={ugx(b.extraForInstalmentsUgx)} />}
        {b.payments > 1 && <Row label={`${b.payments} payments of`} value={ugx(b.instalmentUgx)} />}
        <Row label="Total for the year" value={ugx(b.totalAYearUgx)} strong />
        <View style={s.rule} />
        <Row label="Paid so far" value={ugx(b.paidUgx)} />
        <Row label="Still to pay this year" value={ugx(b.remainingUgx)} />
      </Card>

      {p.schedule.length > 1 && (
        <>
          <Eyebrow>INSTALMENTS</Eyebrow>
          <Card style={{ gap: 8 }}>
            {p.schedule.map((i) => (
              <View key={i.dueDate} style={{ flexDirection: 'row', alignItems: 'center', gap: 10 }}>
                <View style={[s.dot, i.status === 'paid' && { backgroundColor: tones.covered.dot, borderColor: tones.covered.dot }]}>
                  {i.status === 'paid' && <Icon name="check" size={10} color={colors.onPrimary} />}
                </View>
                <Text style={[type.body, { flex: 1 }]}>{longDate(i.dueDate)}</Text>
                <Text style={type.small}>{i.status === 'paid' ? 'Paid' : i.status === 'late' ? 'Late' : 'Due'}</Text>
                <Text style={[type.label, { fontSize: 14 }]}>{ugx(i.amountUgx)}</Text>
              </View>
            ))}
          </Card>
        </>
      )}

      <Eyebrow>PAYMENTS AND RECEIPTS</Eyebrow>
      {p.payments.length === 0 && <Body>No payments yet.</Body>}
      {p.payments.map((x) => (
        <Pressable key={x.id} style={s.payment} disabled={x.status !== 'successful'} accessibilityRole="button"
          accessibilityLabel={`${ugx(x.amountUgx)}, ${x.statusLabel}`}
          onPress={() => router.push(`/receipt/${x.id}`)}>
          <View style={{ flex: 1, gap: 2 }}>
            <Text style={s.payAmount}>{ugx(x.amountUgx)}</Text>
            <Text style={type.small}>{longDate(x.initiatedAt)} · {x.providerLabel} · {x.payerPhone}</Text>
            <Text style={[type.small, { color: x.status === 'successful' ? tones.covered.dot : x.status === 'failed' ? colors.danger : colors.accent,
              fontFamily: fonts.bold }]}>{x.statusLabel}{x.receiptNo ? ` · ${x.receiptNo}` : ''}</Text>
            {x.failureReason && <Text style={type.small}>{x.failureReason}</Text>}
          </View>
          {x.status === 'successful' && <Icon name="next" size={20} />}
        </Pressable>
      ))}
      {['active', 'grace_period', 'expired'].includes(p.status) && (
        <Button label="Report a claim" onPress={() => router.push(`/claim/new?policyId=${p.id}`)} />
      )}
      <Button label="Read the cards again" variant="secondary" onPress={() => router.push('/learn')} />
    </Screen>
  );
}

const s = StyleSheet.create({
  badge: { borderRadius: 999, paddingHorizontal: 10, paddingVertical: 4 },
  badgeText: { fontFamily: fonts.bold, fontSize: 12 },
  rule: { height: 1, backgroundColor: colors.border },
  dot: { width: 18, height: 18, borderRadius: 9, borderWidth: 1, borderColor: colors.border, alignItems: 'center', justifyContent: 'center' },
  payment: { flexDirection: 'row', alignItems: 'center', gap: 12, backgroundColor: colors.surface, borderRadius: 14, borderWidth: 1,
    borderColor: colors.border, padding: 14 },
  payAmount: { fontFamily: fonts.extrabold, fontSize: 16, color: colors.ink },
});
