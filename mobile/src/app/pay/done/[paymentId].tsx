import { router, useLocalSearchParams } from 'expo-router';
import { useEffect, useState } from 'react';
import { ActivityIndicator, StyleSheet, View } from 'react-native';
import { ApiError } from '../../../api';
import { inFuture, longDate, ugx } from '../../../apply';
import { Icon } from '../../../components/Icon';
import { tones } from '../../../components/learn';
import { Row } from '../../../components/pay';
import { Body, Button, Card, Note, Screen, Title } from '../../../components/ui';
import { pay, PolicyAccount, Receipt } from '../../../pay';
import { colors } from '../../../theme';

/** Figma 13: payment confirmed, cover active (FR-M-02). The receipt number also went by SMS. */
export default function PaymentDone() {
  const { paymentId } = useLocalSearchParams<{ paymentId: string }>();
  const [receipt, setReceipt] = useState<Receipt | null>(null);
  const [policy, setPolicy] = useState<PolicyAccount | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    pay.get(paymentId).then(async (p) => {
      const [r, a] = await Promise.all([pay.receipt(paymentId), pay.policy(p.policyId)]);
      setReceipt(r);
      setPolicy(a);
    }).catch((e: ApiError) => setError(e.message));
  }, [paymentId]);

  if (!receipt || !policy) {
    return <Screen title="Payment confirmed">{error ? <Note tone="error" icon="info">{error}</Note>
      : <ActivityIndicator color={colors.primary} />}</Screen>;
  }
  const d = new Date();
  const today = `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
  const startsToday = receipt.coverFrom === today;
  return (
    <Screen title="Payment confirmed" back={false} actions={<>
      <Button label="View my policy" onPress={() => router.replace(`/policy/${policy.id}`)} />
      <Button label="See your receipt" variant="secondary" onPress={() => router.push(`/receipt/${paymentId}`)} />
    </>}>
      <View style={{ alignItems: 'center', gap: 12, paddingTop: 8 }}>
        <View style={s.tick}><Icon name="check" size={38} color={tones.covered.dot} /></View>
        <Title center>{policy.payments.filter((p) => p.status === 'successful').length > 1 ? 'Payment received'
          : inFuture(receipt.coverFrom) ? 'Your new cover is paid for' : 'Your cover is active'}</Title>
        <Body center>{receipt.productTitle} {startsToday ? 'starts today' : `runs from ${longDate(receipt.coverFrom)}`}.
          We have also sent your receipt number by SMS.</Body>
      </View>
      <Card style={{ gap: 10 }}>
        <Row label="Policy number" value={receipt.policyNumber} strong />
        <Row label="Amount paid" value={ugx(receipt.amountUgx)} />
        <Row label="Paid with" value={`${receipt.providerLabel} · ${receipt.payerPhone}`} />
        {receipt.providerReference && <Row label="Transaction ID" value={receipt.providerReference} />}
        <Row label="Cover until" value={longDate(receipt.coverTo)} />
        {receipt.nextDueDate && receipt.nextAmountUgx != null && (
          <Row label="Next payment" value={`${ugx(receipt.nextAmountUgx)} on ${longDate(receipt.nextDueDate)}`} />
        )}
      </Card>
    </Screen>
  );
}

const s = StyleSheet.create({
  tick: { width: 80, height: 80, borderRadius: 40, backgroundColor: tones.covered.soft, alignItems: 'center', justifyContent: 'center' },
});
