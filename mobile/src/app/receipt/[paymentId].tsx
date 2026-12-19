import { useLocalSearchParams } from 'expo-router';
import { useEffect, useState } from 'react';
import { ActivityIndicator, Share, StyleSheet, Text, View } from 'react-native';
import { ApiError } from '../../api';
import { longDate, ugx } from '../../apply';
import { Row } from '../../components/pay';
import { Button, Card, Note, Screen } from '../../components/ui';
import { pay, Receipt, timeOf } from '../../pay';
import { colors, fonts, type } from '../../theme';

/** Figma 39: the receipt (FR-M-03). The SMS carries only its number. */
export default function ReceiptScreen() {
  const { paymentId } = useLocalSearchParams<{ paymentId: string }>();
  const [r, setR] = useState<Receipt | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    pay.receipt(paymentId).then(setR).catch((e: ApiError) => setError(e.message));
  }, [paymentId]);

  if (!r) {
    return <Screen title="Receipt">{error ? <Note tone="error" icon="info">{error}</Note> : <ActivityIndicator color={colors.primary} />}</Screen>;
  }
  const text = `UgaInsurance receipt ${r.receiptNo}\n${r.productTitle}, policy ${r.policyNumber}\n${ugx(r.amountUgx)} paid ${longDate(r.paidAt)}`
    + ` with ${r.providerLabel}${r.providerReference ? ` (ref ${r.providerReference})` : ''}\nCover ${longDate(r.coverFrom)} – ${longDate(r.coverTo)}`;
  return (
    <Screen title="Receipt" actions={<Button label="Share receipt" variant="secondary" onPress={() => Share.share({ message: text })} />}>
      <View style={{ alignItems: 'center', gap: 4, paddingVertical: 8 }}>
        <Text style={type.small}>Payment received</Text>
        <Text style={s.amount}>{ugx(r.amountUgx)}</Text>
        <Text style={type.small}>{longDate(r.paidAt)} at {timeOf(r.paidAt)}</Text>
      </View>
      <Card style={{ gap: 10 }}>
        <Row label="Receipt number" value={r.receiptNo} strong />
        <Row label="For" value={r.productTitle} />
        <Row label="Policy" value={r.policyNumber} />
        {r.paidBy && <Row label="Paid by" value={r.paidBy} />}
        <Row label="Cover period" value={`${longDate(r.coverFrom)} – ${longDate(r.coverTo)}`} />
        <Row label="Paid with" value={`${r.providerLabel} · ${r.payerPhone}`} />
        {r.providerReference && <Row label="Provider reference" value={r.providerReference} />}
        <Row label="Paid to" value="The insurer’s merchant account" />
      </Card>
      <Note icon="sms">The receipt number was also sent to you by SMS.</Note>
    </Screen>
  );
}

const s = StyleSheet.create({
  amount: { fontFamily: fonts.heading, fontSize: 34, lineHeight: 42, color: colors.ink },
});
