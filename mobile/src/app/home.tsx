import { router, useFocusEffect } from 'expo-router';
import { useCallback, useState } from 'react';
import Svg, { Defs, LinearGradient, Rect, Stop } from 'react-native-svg';
import { Image, NativeScrollEvent, NativeSyntheticEvent, Pressable, ScrollView, StyleSheet, Text, useWindowDimensions, View } from 'react-native';
import { api, ApiError, Me } from '../api';
import { longDate, ugx } from '../apply';
import { claims, ClaimRow } from '../claims';
import { Icon, IconName } from '../components/Icon';
import { CategoryBanner, categoryName, TabScreen } from '../components/learn';
import { Body, Button, Card, Note } from '../components/ui';
import { catalogue, CatalogueItem, language, local, minutesLeft, saved, scores, version } from '../learn';
import { pay, PolicyRow } from '../pay';
import { token } from '../session';
import { colors, fonts, type } from '../theme';

type Reading = CatalogueItem & { percent: number; understood: number; checks: number; finished: boolean; line: string };

function greeting(name?: string): string {
  const h = new Date().getHours();
  const part = h < 12 ? 'Good morning' : h < 17 ? 'Good afternoon' : 'Good evening';
  return name ? `${part}, ${name}` : part;
}

/**
 * Home: where the app opens. From the top: a hero with the one next step, anything that needs the person now (a
 * payment due, a claim that moved), how far they have got reading each cover, their policies, and the insurer's
 * covers to scroll through. Reading without an account is allowed (FR-A-02), so nothing here needs a sign-in: a
 * visitor sees the hero, the covers and an invitation instead of "my" sections.
 */
export default function Home() {
  const [me, setMe] = useState<Me | null>(null);
  const [signedIn, setSignedIn] = useState<boolean | null>(null);
  const [policies, setPolicies] = useState<PolicyRow[]>([]);
  const [claimRows, setClaimRows] = useState<ClaimRow[]>([]);
  const [products, setProducts] = useState<CatalogueItem[]>([]);
  const [reading, setReading] = useState<Reading[]>([]);
  const [error, setError] = useState<string | null>(null);

  useFocusEffect(useCallback(() => {
    let live = true;
    (async () => {
      // The covers and the reading progress come from the phone first, so Home works with no signal
      try {
        const { data } = await catalogue(await language());
        const started: Reading[] = [];
        for (const p of data) {
          if (!(await saved(p.versionId))) continue;
          const v = (await version(p.versionId)).data;
          const sc = scores(v, await local(p.versionId));
          if (sc.keyFactsRead === 0 && sc.understood === 0) continue;
          started.push({
            ...p, percent: sc.readPercent, understood: sc.understood, checks: sc.checks, finished: sc.finished,
            line: sc.finished ? `Read${sc.checks ? ` · understood ${sc.understood} of ${sc.checks}` : ''}`
              : `${sc.resume ? `Card ${sc.resume.position} of ${v.cards.length} · ` : ''}about ${minutesLeft(sc)} min left`,
          });
        }
        if (live) { setProducts(data); setReading(started); }
      } catch (e) {
        if (live) setError((e as ApiError).message);
      }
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
  const open = claimRows.filter((c) => !['paid', 'closed', 'declined'].includes(c.status));

  return (
    <TabScreen>
      <ScrollView contentContainerStyle={{ paddingBottom: 28, gap: 22 }}>
        <Text style={[st.heroSmall, st.pad, { color: colors.textMuted }]}>{greeting(me?.firstName)}</Text>
        <Hero products={products} reading={reading} />

        <View style={st.pad}>
          {error && <Note tone="error" icon="info">{error}</Note>}
          {signedIn && due.map((p) => (
            <Tile key={p.id} icon="doc" tone="due" title={`${ugx(p.amountDueUgx ?? 0)} to pay`} text={`${p.productTitle}, ${p.number}`}
              action="Pay now" onPress={() => router.push(`/policy/${p.id}`)} />
          ))}
          {signedIn && open.map((c) => (
            <Tile key={c.id} icon="clipboard" tone={c.unreadMessages ? 'due' : 'plain'} title={c.stage}
              text={`${c.typeLabel}, claim ${c.claimNo}${c.unreadMessages ? ` · ${c.unreadMessages} new message${c.unreadMessages > 1 ? 's' : ''}` : ''}`}
              action="Follow" onPress={() => router.push(`/claim/${c.id}`)} />
          ))}
        </View>

        <Section title="Your learning">
          {reading.length === 0 ? (
            <Card style={{ gap: 8 }}>
              <Body>You have not started reading yet. Each cover takes a few minutes, and a short check after the key cards shows what you understood.</Body>
              <Pressable onPress={() => router.push('/learn')} accessibilityRole="link"><Text style={type.link}>Choose a cover to read</Text></Pressable>
            </Card>
          ) : reading.map((r) => (
            <Pressable key={r.id} style={st.progressCard} accessibilityRole="button" onPress={() => router.push(`/learn/product/${r.id}`)}
              accessibilityLabel={`${r.title}, ${r.percent} percent read. ${r.line}`}>
              <View style={{ flexDirection: 'row', justifyContent: 'space-between', alignItems: 'baseline' }}>
                <Text style={st.cardTitle}>{r.title}</Text>
                <Text style={st.percent}>{r.percent}%</Text>
              </View>
              <View style={st.barBack}><View style={[st.barFill, { width: `${Math.max(2, r.percent)}%` }]} /></View>
              <Text style={type.small}>{r.line}</Text>
            </Pressable>
          ))}
        </Section>

        <Section title="Your policies" action={signedIn && policies.length > 0 ? { label: 'See all', onPress: () => router.push('/policies') } : undefined}>
          {signedIn === false ? (
            <Card style={{ gap: 10 }}>
              <Body>Create an account to apply for cover and see your policies here.</Body>
              <Button label="Create an account" onPress={() => router.push('/signup/phone')} />
              <Pressable onPress={() => router.push('/login')} accessibilityRole="link"><Text style={type.link}>I already have an account</Text></Pressable>
            </Card>
          ) : policies.length === 0 ? (
            <Card style={{ gap: 8 }}>
              <Body>You have no policy yet. When you are ready, open a cover below and apply.</Body>
            </Card>
          ) : policies.slice(0, 3).map((p) => (
            <Pressable key={p.id} style={st.policy} accessibilityRole="button" onPress={() => router.push(`/policy/${p.id}`)}>
              <View style={st.tileIcon}><Icon name="shield" size={22} color={colors.primary} /></View>
              <View style={{ flex: 1, gap: 2 }}>
                <Text style={st.cardTitle}>{p.productTitle}</Text>
                <Text style={type.small}>{p.number} · until {longDate(p.endDate)}</Text>
              </View>
              <Text style={[st.status, p.status !== 'active' && { color: colors.accent }]}>{p.statusLabel}</Text>
            </Pressable>
          ))}
        </Section>

        <Section title="Covers from your insurer" action={{ label: 'See all', onPress: () => router.push('/learn') }} bleed>
          <ScrollView horizontal showsHorizontalScrollIndicator={false} contentContainerStyle={{ paddingHorizontal: 20, gap: 12 }}>
            {products.map((p) => (
              <Pressable key={p.id} style={st.product} accessibilityRole="button" onPress={() => router.push(`/learn/product/${p.id}`)}
                accessibilityLabel={`${p.title}, ${categoryName(p.category)}. ${p.keyFactCards} key-fact cards`}>
                <CategoryBanner category={p.category} height={110} />
                <View style={{ padding: 12, gap: 3 }}>
                  <Text style={st.cardTitle} numberOfLines={1}>{p.title}</Text>
                  {!!p.summary && <Text style={type.small} numberOfLines={2}>{p.summary}</Text>}
                  <Text style={[type.small, { color: colors.primary }]}>{p.keyFactCards} key-fact cards · {p.checks} checks</Text>
                </View>
              </Pressable>
            ))}
          </ScrollView>
        </Section>
      </ScrollView>
    </TabScreen>
  );
}

/**
 * The hero: a full-width slider of the insurer's covers, one picture, a line and one button each. The picture runs
 * edge to edge and stays clear: only a light tint on the left, where the words sit, so the right side of the photo
 * is untouched. It moves only when the person swipes (a slide that changes by itself is hard to use with a screen
 * reader or a shaky thumb); the dots show where they are. The button says what to do with that cover: continue
 * if they have started it, read again if they finished, otherwise start reading.
 */
function Hero({ products, reading }: { products: CatalogueItem[]; reading: Reading[] }) {
  const { width } = useWindowDimensions();
  const [at, setAt] = useState(0);
  const onScroll = (e: NativeSyntheticEvent<NativeScrollEvent>) => setAt(Math.round(e.nativeEvent.contentOffset.x / width));
  const slides = products.length === 0 ? [null] : products;
  return (
    <View>
      <ScrollView horizontal pagingEnabled showsHorizontalScrollIndicator={false} onScroll={onScroll} scrollEventThrottle={32}
        accessibilityLabel="Covers to read about">
        {slides.map((p) => {
          const r = p && reading.find((x) => x.id === p.id);
          const label = !p ? 'Start reading' : r ? (r.finished ? 'Read it again' : 'Continue reading') : 'Read about this cover';
          return (
            <View key={p ? p.id : 'none'} style={{ width, paddingHorizontal: 14 }}>
              <View style={st.hero}>
                {p ? <CategoryBanner category={p.category} height={HERO_HEIGHT} />
                  : <Image source={require('../../assets/onboarding.jpg')} style={{ width: '100%', height: HERO_HEIGHT }} resizeMode="cover" accessibilityIgnoresInvertColors />}
                <Svg style={StyleSheet.absoluteFill} width="100%" height="100%" preserveAspectRatio="none" viewBox="0 0 100 100">
                  <Defs>
                    <LinearGradient id={`tint-${p ? p.id : 'none'}`} x1="0" y1="0" x2="1" y2="0">
                      <Stop offset="0" stopColor={colors.ink} stopOpacity="0.6" />
                      <Stop offset="0.55" stopColor={colors.ink} stopOpacity="0.28" />
                      <Stop offset="1" stopColor={colors.ink} stopOpacity="0" />
                    </LinearGradient>
                  </Defs>
                  <Rect x="0" y="0" width="100" height="100" fill={`url(#tint-${p ? p.id : 'none'})`} />
                </Svg>
                <View style={st.heroBody}>
                  {!!p && <Text style={st.heroKind}>{categoryName(p.category).toUpperCase()}</Text>}
                  <Text style={st.heroTitle}>{p ? p.title : 'Understand your cover before you sign'}</Text>
                  {!!p?.summary && <Text style={st.heroSummary} numberOfLines={3}>{p.summary}</Text>}
                  <Pressable style={st.heroButton} accessibilityRole="button" accessibilityLabel={p ? `${label}: ${p.title}` : label}
                    onPress={() => router.push(p ? `/learn/product/${p.id}` : '/learn')}>
                    <Text style={st.heroButtonText}>{label}</Text>
                    <Icon name="next" size={16} color="#ffffff" />
                  </Pressable>
                </View>
                {slides.length > 1 && (
                  <View style={st.dots} accessibilityElementsHidden importantForAccessibility="no-hide-descendants">
                    {slides.map((q, i) => <View key={q ? q.id : i} style={[st.dot, i === at && st.dotOn]} />)}
                  </View>
                )}
              </View>
            </View>
          );
        })}
      </ScrollView>
    </View>
  );
}

const HERO_HEIGHT = 340;

/** A titled block of the page; "bleed" lets a horizontal scroller run to the screen edge. */
function Section({ title, action, children, bleed }: {
  title: string; action?: { label: string; onPress: () => void }; children: React.ReactNode; bleed?: boolean;
}) {
  return (
    <View style={{ gap: 10 }}>
      <View style={[st.sectionHead, st.pad]}>
        <Text style={st.sectionTitle} accessibilityRole="header">{title}</Text>
        {action && <Pressable onPress={action.onPress} accessibilityRole="link" hitSlop={10}><Text style={type.link}>{action.label}</Text></Pressable>}
      </View>
      {bleed ? children : <View style={[st.pad, { gap: 10 }]}>{children}</View>}
    </View>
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
  pad: { paddingHorizontal: 20, gap: 10 },
  heroSmall: { fontFamily: fonts.semibold, fontSize: 13 },
  hero: { height: HERO_HEIGHT, overflow: 'hidden', borderTopLeftRadius: 10, borderTopRightRadius: 10, borderBottomRightRadius: 10, borderBottomLeftRadius: 90, backgroundColor: colors.ink },
  heroBody: { position: 'absolute', left: 0, right: 0, top: 0, bottom: 0, justifyContent: 'center', paddingHorizontal: 22, paddingBottom: 30, gap: 8, width: '78%' },
  heroKind: { fontFamily: fonts.extrabold, fontSize: 11, letterSpacing: 0.8, color: 'rgba(255,255,255,0.85)' },
  heroTitle: { fontFamily: fonts.heading, fontSize: 26, lineHeight: 33, color: '#ffffff' },
  heroSummary: { fontFamily: fonts.semibold, fontSize: 15, lineHeight: 21, color: '#ffffff' },
  heroButton: { alignSelf: 'flex-start', marginTop: 6, flexDirection: 'row', alignItems: 'center', gap: 8, backgroundColor: colors.accent, borderRadius: 8, paddingHorizontal: 16, minHeight: 44 },
  heroButtonText: { fontFamily: fonts.bold, fontSize: 14, color: '#ffffff' },
  dots: { position: 'absolute', left: 22, bottom: 22, flexDirection: 'row', gap: 8 },
  dot: { width: 9, height: 9, borderRadius: 5, backgroundColor: '#ffffff' },
  dotOn: { backgroundColor: colors.accent },
  sectionHead: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'baseline' },
  sectionTitle: { fontFamily: fonts.heading, fontSize: 19, color: colors.ink },
  cardTitle: { fontFamily: fonts.bold, fontSize: 15, color: colors.ink, flexShrink: 1 },
  progressCard: { backgroundColor: colors.surface, borderRadius: 16, borderWidth: 1, borderColor: colors.border, padding: 14, gap: 8 },
  percent: { fontFamily: fonts.extrabold, fontSize: 15, color: colors.primary },
  barBack: { height: 8, borderRadius: 4, backgroundColor: colors.primarySoft, overflow: 'hidden' },
  barFill: { height: 8, borderRadius: 4, backgroundColor: colors.primary },
  policy: { flexDirection: 'row', alignItems: 'center', gap: 12, backgroundColor: colors.surface, borderRadius: 16, borderWidth: 1, borderColor: colors.border, padding: 14, minHeight: 64 },
  status: { fontFamily: fonts.bold, fontSize: 12, color: colors.primary },
  product: { width: 240, backgroundColor: colors.surface, borderRadius: 16, borderWidth: 1, borderColor: colors.border, overflow: 'hidden' },
  tile: { flexDirection: 'row', alignItems: 'center', gap: 12, backgroundColor: colors.surface, borderRadius: 16, borderWidth: 1, borderColor: colors.border, padding: 14, minHeight: 64 },
  tileIcon: { width: 40, height: 40, borderRadius: 20, backgroundColor: colors.primarySoft, alignItems: 'center', justifyContent: 'center' },
  tileTitle: { fontFamily: fonts.bold, fontSize: 15, color: colors.ink },
});
