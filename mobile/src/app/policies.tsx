import { router, useFocusEffect } from 'expo-router';
import { useCallback, useState } from 'react';
import { Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';
import { apply, ApplicationRow, longDate, ugx } from '../apply';
import { pay, PolicyRow } from '../pay';
import { Icon } from '../components/Icon';
import { TabScreen } from '../components/learn';
import { Body, Button, Title } from '../components/ui';
import { token } from '../session';
import { colors, fonts, type } from '../theme';

const STAGE_TONE: Record<string, { bg: string; fg: string }> = {
  Draft: { bg: colors.bg, fg: colors.textMuted },
  'More information needed': { bg: '#fbeedf', fg: colors.accent },
  'Quote ready': { bg: colors.primarySoft, fg: colors.primary },
  Declined: { bg: colors.dangerSoft, fg: colors.danger },
};

/** My policies (Figma 18, 18a draft, 18b under review, 18e none yet): policies first, then applications still in progress. */
export default function Policies() {
  const [rows, setRows] = useState<ApplicationRow[] | null>(null);
  const [policies, setPolicies] = useState<PolicyRow[]>([]);
  const [signedIn, setSignedIn] = useState(true);

  useFocusEffect(useCallback(() => {
    token().then(async (t) => {
      setSignedIn(!!t);
      if (!t) return;
      const [apps, pols] = await Promise.all([apply.mine().catch(() => []), pay.policies().catch(() => [])]);
      // A signed application is now a policy: show it once, as the policy
      setRows(apps.filter((a) => !['signed', 'active'].includes(a.status)));
      setPolicies(pols);
    });
  }, []));

  return (
    <TabScreen>
      <ScrollView contentContainerStyle={{ padding: 20, gap: 16 }}>
        <Title>My policies</Title>
        {!signedIn && (
          <>
            <Body>Log in to see your applications and policies.</Body>
            <Button label="Log in" onPress={() => router.push('/login')} />
          </>
        )}
        {policies.length > 0 && <Text style={s.section}>POLICIES</Text>}
        {policies.map((p) => {
          const active = p.status === 'active';
          return (
            <Pressable key={p.id} style={s.row} accessibilityRole="button" accessibilityLabel={`${p.productTitle}, ${p.statusLabel}`}
              onPress={() => router.push(`/policy/${p.id}`)}>
              <View style={{ flex: 1, gap: 4 }}>
                <Text style={s.title}>{p.productTitle}</Text>
                <Text style={type.small}>{p.number} · {longDate(p.startDate)} – {longDate(p.endDate)}</Text>
                <View style={[s.badge, { backgroundColor: active ? '#e4f1e8' : '#fbeedf' }]}>
                  <Text style={[s.badgeText, { color: active ? '#2f7d4f' : colors.accent }]}>
                    {p.statusLabel}{!active && p.amountDueUgx != null ? ` · ${ugx(p.amountDueUgx)}` : ''}
                  </Text>
                </View>
              </View>
              <Icon name="next" size={22} />
            </Pressable>
          );
        })}
        {signedIn && rows && rows.length === 0 && policies.length === 0 && (
          <>
            <Body>You have no policies yet. Read about a cover and apply when you are ready.</Body>
            <Button label="Browse cover" onPress={() => router.replace('/learn')} />
          </>
        )}
        {rows && rows.length > 0 && <Text style={s.section}>APPLICATIONS</Text>}
        {rows?.map((r) => {
          const tone = STAGE_TONE[r.stage] ?? { bg: colors.primarySoft, fg: colors.primary };
          return (
            <Pressable key={r.id} style={s.row} accessibilityRole="button" accessibilityLabel={`${r.productTitle}, ${r.stage}`}
              onPress={() => router.push(r.status === 'draft' ? `/apply/${r.id}` : `/apply/status/${r.id}`)}>
              <View style={{ flex: 1, gap: 4 }}>
                <Text style={s.title}>{r.productTitle}{r.renewsPolicyId ? ' · renewal' : ''}</Text>
                <Text style={type.small}>{r.number} · updated {longDate(r.updatedAt)}</Text>
                <View style={[s.badge, { backgroundColor: tone.bg }]}><Text style={[s.badgeText, { color: tone.fg }]}>{r.stage}</Text></View>
              </View>
              <Icon name="next" size={22} />
            </Pressable>
          );
        })}
      </ScrollView>
    </TabScreen>
  );
}

const s = StyleSheet.create({
  section: { ...type.small, fontFamily: fonts.extrabold, letterSpacing: 0.4 },
  row: { flexDirection: 'row', alignItems: 'center', gap: 12, backgroundColor: colors.surface, borderRadius: 16, borderWidth: 1,
    borderColor: colors.border, padding: 16 },
  title: { fontFamily: fonts.extrabold, fontSize: 16, color: colors.ink },
  badge: { alignSelf: 'flex-start', borderRadius: 999, paddingHorizontal: 10, paddingVertical: 4 },
  badgeText: { fontFamily: fonts.bold, fontSize: 12 },
});
