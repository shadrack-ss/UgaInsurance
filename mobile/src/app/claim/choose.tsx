import { router } from 'expo-router';
import { useEffect, useState } from 'react';
import { ActivityIndicator, Pressable, StyleSheet, Text } from 'react-native';
import { longDate } from '../../apply';
import { Icon } from '../../components/Icon';
import { Body, Screen } from '../../components/ui';
import { pay, PolicyRow } from '../../pay';
import { colors, fonts, type } from '../../theme';

/** Which policy is the claim on? Shown only when the client has more than one policy in force. */
export default function ChoosePolicy() {
  const [rows, setRows] = useState<PolicyRow[] | null>(null);
  useEffect(() => {
    pay.policies().then((p) => setRows(p.filter((x) => ['active', 'grace_period', 'expired'].includes(x.status)))).catch(() => setRows([]));
  }, []);
  return (
    <Screen title="Report a claim" onBack={() => router.replace('/claims')}>
      <Body>Which policy is this claim on?</Body>
      {!rows && <ActivityIndicator color={colors.primary} />}
      {rows?.length === 0 && <Body>None of your policies is in force.</Body>}
      {rows?.map((p) => (
        <Pressable key={p.id} style={s.row} accessibilityRole="button" accessibilityLabel={p.productTitle}
          onPress={() => router.replace(`/claim/new?policyId=${p.id}`)}>
          <Text style={s.title}>{p.productTitle}</Text>
          <Text style={type.small}>{p.number} · until {longDate(p.endDate)}</Text>
          <Icon name="next" size={20} />
        </Pressable>
      ))}
    </Screen>
  );
}

const s = StyleSheet.create({
  row: { backgroundColor: colors.surface, borderRadius: 14, borderWidth: 1, borderColor: colors.border, padding: 14, gap: 4 },
  title: { fontFamily: fonts.extrabold, fontSize: 16, color: colors.ink },
});
