import { router, useFocusEffect } from 'expo-router';
import { useCallback, useState } from 'react';
import { Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';
import { longDate } from '../apply';
import { ClaimRow, claims } from '../claims';
import { Icon } from '../components/Icon';
import { TabScreen } from '../components/learn';
import { Body, Button, Title } from '../components/ui';
import { pay, PolicyRow } from '../pay';
import { token } from '../session';
import { colors, fonts, type } from '../theme';

const TONE: Record<string, { bg: string; fg: string }> = {
  'More documents needed': { bg: '#fbeedf', fg: colors.accent },
  Declined: { bg: colors.dangerSoft, fg: colors.danger },
  Paid: { bg: colors.primarySoft, fg: colors.primary },
  'Approved, payout coming': { bg: colors.primarySoft, fg: colors.primary },
};

/** My claims (FR-C-04): each claim and where it stands, and the way to report a new one (FR-C-01). */
export default function Tab() {
  const [rows, setRows] = useState<ClaimRow[] | null>(null);
  const [active, setActive] = useState<PolicyRow[]>([]);
  const [signedIn, setSignedIn] = useState(true);

  useFocusEffect(useCallback(() => {
    token().then(async (t) => {
      setSignedIn(!!t);
      if (!t) return;
      const [list, pols] = await Promise.all([claims.mine().catch(() => []), pay.policies().catch(() => [])]);
      setRows(list);
      setActive(pols.filter((p) => p.status === 'active' || p.status === 'grace_period'));
    });
  }, []));

  function report() {
    if (active.length === 1) router.push(`/claim/new?policyId=${active[0].id}`);
    else router.push('/claim/choose');
  }

  return (
    <TabScreen>
      <ScrollView contentContainerStyle={{ padding: 20, gap: 16 }}>
        <Title>Claims</Title>
        {!signedIn && (
          <>
            <Body>Log in to report a claim or follow one.</Body>
            <Button label="Log in" onPress={() => router.push('/login')} />
          </>
        )}
        {signedIn && active.length > 0 && <Button label="Report a claim" onPress={report} />}
        {signedIn && active.length === 0 && (
          <Body>You can report a claim once your cover is active. Your policies are under My policies.</Body>
        )}
        {(rows ?? []).map((c) => {
          const tone = TONE[c.stage] ?? { bg: colors.bg, fg: colors.textMuted };
          return (
            <Pressable key={c.id} style={s.row} accessibilityRole="button" accessibilityLabel={`Claim ${c.claimNo}, ${c.stage}`}
              onPress={() => router.push(`/claim/${c.id}`)}>
              <View style={{ flex: 1, gap: 4 }}>
                <Text style={s.title}>{c.typeLabel}</Text>
                <Text style={type.small}>{c.productTitle} · {c.claimNo}</Text>
                <Text style={type.small}>Reported {longDate(c.reportedAt)}</Text>
                <View style={{ flexDirection: 'row', gap: 8, alignItems: 'center' }}>
                  <View style={[s.badge, { backgroundColor: tone.bg }]}><Text style={[s.badgeText, { color: tone.fg }]}>{c.stage}</Text></View>
                  {c.unreadMessages > 0 && <Text style={[type.small, { color: colors.accent, fontFamily: fonts.bold }]}>
                    {c.unreadMessages} new message{c.unreadMessages > 1 ? 's' : ''}</Text>}
                </View>
              </View>
              <Icon name="next" size={20} />
            </Pressable>
          );
        })}
        {signedIn && rows && rows.length === 0 && active.length > 0 && <Body>No claims yet.</Body>}
      </ScrollView>
    </TabScreen>
  );
}

const s = StyleSheet.create({
  row: { flexDirection: 'row', alignItems: 'center', gap: 12, backgroundColor: colors.surface, borderRadius: 14, borderWidth: 1,
    borderColor: colors.border, padding: 14 },
  title: { fontFamily: fonts.extrabold, fontSize: 16, color: colors.ink },
  badge: { borderRadius: 999, paddingHorizontal: 10, paddingVertical: 4 },
  badgeText: { fontFamily: fonts.bold, fontSize: 12 },
});
