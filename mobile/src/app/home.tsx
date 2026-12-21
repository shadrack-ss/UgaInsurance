import { router, useFocusEffect } from 'expo-router';
import { useCallback, useState } from 'react';
import { Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';
import { api, ApiError, Me } from '../api';
import { claims, ClaimRow } from '../claims';
import { Icon, IconName } from '../components/Icon';
import { TabScreen } from '../components/learn';
import { Body, Button, Card, Note } from '../components/ui';
import { longDate, ugx } from '../apply';
import { pay, PolicyRow } from '../pay';
import { token } from '../session';
import { colors, fonts, type } from '../theme';

function greeting(): string {
  const h = new Date().getHours();
  return h < 12 ? 'Good morning' : h < 17 ? 'Good afternoon' : 'Good evening';
}

/**
 * Home: where the app opens. It answers "what should I do now?" for the person's situation: a payment due, a claim
 * that has moved, or, for someone with nothing yet, a way into reading about cover. Reading without an account is
 * allowed (FR-A-02), so nothing here needs a sign-in; the person just sees the way in instead of their own cover.
 */
export default function Home() {
  const [me, setMe] = useState<Me | null>(null);
  const [signedIn, setSignedIn] = useState<boolean | null>(null);
  const [policies, setPolicies] = useState<PolicyRow[]>([]);
  const [claimRows, setClaimRows] = useState<ClaimRow[]>([]);
  const [error, setError] = useState<string | null>(null);

  useFocusEffect(useCallback(() => {
    let live = true;
    (async () => {
      const t = await token();
      if (!live) return;
      setSignedIn(!!t);
      if (!t) return;
      try {
        const [m, p, c] = await Promise.all([api.me(t), pay.policies().catch(() => []), claims.mine().catch(() => [])]);
        if (!live) return;
        if (m.privacy.needsReconsent) return router.replace('/help');
        setMe(m);
        setPolicies(p);
        setClaimRows(c);
      } catch (e) {
        if (live) setError((e as ApiError).message);
      }
    })();
    return () => { live = false; };
  }, []));

  const due = policies.filter((p) => p.amountDueUgx != null && p.amountDueUgx > 0);
  const active = policies.filter((p) => p.status === 'active');
  const open = claimRows.filter((c) => !['paid', 'closed', 'declined'].includes(c.status));
  const unread = claimRows.reduce((n, c) => n + (c.unreadMessages ?? 0), 0);

  return (
    <TabScreen>
      <ScrollView contentContainerStyle={{ padding: 20, paddingTop: 4, gap: 16 }}>
        <View style={{ gap: 4 }}>
          <Text style={type.small}>{greeting()}{me ? `, ${me.firstName}` : ''}</Text>
          <Text style={type.title}>{signedIn === false ? 'Understand cover before you sign' : 'Your cover at a glance'}</Text>
        </View>
        {error && <Note tone="error" icon="info">{error}</Note>}

        {signedIn === false && (
          <>
            <Body>Read what a policy covers in plain words, check you understood it, and only then apply. You can read without an account.</Body>
            <Button label="Browse cover" onPress={() => router.push('/learn')} />
            <Button label="Create an account" variant="secondary" onPress={() => router.push('/signup/phone')} />
            <Button label="Log in" variant="secondary" onPress={() => router.push('/login')} />
          </>
        )}

        {signedIn && due.map((p) => (
          <Tile key={p.id} icon="doc" tone="due" title={`${ugx(p.amountDueUgx ?? 0)} to pay`} text={`${p.productTitle}, ${p.number}`}
            action="Pay now" onPress={() => router.push(`/policy/${p.id}`)} />
        ))}
        {signedIn && open.map((c) => (
          <Tile key={c.id} icon="clipboard" tone={c.unreadMessages ? 'due' : 'plain'} title={c.stage} text={`${c.typeLabel}, claim ${c.claimNo}${c.unreadMessages ? ` · ${c.unreadMessages} new message${c.unreadMessages > 1 ? 's' : ''}` : ''}`}
            action="Follow" onPress={() => router.push(`/claim/${c.id}`)} />
        ))}

        {signedIn && me && (
          <Card style={{ gap: 6 }}>
            <Text style={type.label}>Your policies</Text>
            {active.length === 0
              ? <Body>You have no active cover yet. Read about a product and apply when you are ready.</Body>
              : active.map((p) => <Body key={p.id}>{p.productTitle} · until {longDate(p.endDate)}</Body>)}
            <Pressable onPress={() => router.push('/policies')} accessibilityRole="link"><Text style={type.link}>See all my policies</Text></Pressable>
          </Card>
        )}

        {signedIn && me && (
          <View style={{ gap: 10 }}>
            <Button label="Report a claim" onPress={() => router.push('/claims')} />
            <Button label="Browse cover" variant="secondary" onPress={() => router.push('/learn')} />
          </View>
        )}
        {signedIn && unread === 0 && open.length === 0 && due.length === 0 && active.length > 0 && (
          <Note icon="info">Nothing needs you right now.</Note>
        )}
      </ScrollView>
    </TabScreen>
  );
}

/** One thing that needs a look: a payment due or a claim that has a stage or a new message. */
function Tile({ icon, title, text, action, onPress, tone }: {
  icon: IconName; title: string; text: string; action: string; onPress: () => void; tone: 'due' | 'plain';
}) {
  return (
    <Pressable onPress={onPress} accessibilityRole="button" accessibilityLabel={`${title}. ${text}. ${action}`}
      style={[st.tile, tone === 'due' && { borderColor: colors.accent, borderWidth: 2 }]}>
      <View style={st.tileIcon}><Icon name={icon} size={22} color={colors.primary} /></View>
      <View style={{ flex: 1, gap: 2 }}>
        <Text style={st.tileTitle}>{title}</Text>
        <Text style={type.small}>{text}</Text>
      </View>
      <Text style={type.link}>{action}</Text>
    </Pressable>
  );
}

const st = StyleSheet.create({
  tile: { flexDirection: 'row', alignItems: 'center', gap: 12, backgroundColor: colors.surface, borderRadius: 16, borderWidth: 1, borderColor: colors.border, padding: 14, minHeight: 64 },
  tileIcon: { width: 40, height: 40, borderRadius: 20, backgroundColor: colors.primarySoft, alignItems: 'center', justifyContent: 'center' },
  tileTitle: { fontFamily: fonts.bold, fontSize: 15, color: colors.ink },
});
