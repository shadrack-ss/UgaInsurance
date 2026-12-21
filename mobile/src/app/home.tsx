import { router, useFocusEffect } from 'expo-router';
import { useCallback, useState } from 'react';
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
 * The hero: a slider of the insurer's covers. Each slide is a solid coloured panel: the words and the button sit on
 * the colour on the left, and the photo stands clear on the right inside an arch, so the picture is never under text.
 * The next slide peeks in as a cue to swipe. It moves only when the person swipes (a slide that changes by itself is
 * hard to use with a screen reader or a shaky thumb). The button says what to do with that cover: continue if they
 * have started it, read again if they finished, otherwise start reading.
 */
const PANELS = [colors.primary, colors.ink, '#8a4310'];

function Hero({ products, reading }: { products: CatalogueItem[]; reading: Reading[] }) {
  const { width } = useWindowDimensions();
  const [at, setAt] = useState(0);
  const slide = width - 48;
  const step = slide + 12;
  const onScroll = (e: NativeSyntheticEvent<NativeScrollEvent>) => setAt(Math.round(e.nativeEvent.contentOffset.x / step));
  const slides = products.length === 0 ? [null] : products;
  return (
    <View style={{ gap: 14 }}>
      <ScrollView horizontal showsHorizontalScrollIndicator={false} snapToInterval={step} decelerationRate="fast" onScroll={onScroll}
        scrollEventThrottle={32} contentContainerStyle={{ paddingHorizontal: 20, gap: 12 }} accessibilityLabel="Covers to read about">
        {slides.map((p, i) => {
          const r = p && reading.find((x) => x.id === p.id);
          const label = !p ? 'Start reading' : r ? (r.finished ? 'Read it again' : 'Continue reading') : 'Read about this cover';
          return (
            <View key={p ? p.id : 'none'} style={[st.hero, { width: slide, backgroundColor: PANELS[i % PANELS.length] }]}>
              <View style={st.heroWords}>
                {!!p && <Text style={st.heroKind}>{categoryName(p.category).toUpperCase()}</Text>}
                <Text style={st.heroTitle} numberOfLines={3}>{p ? p.title : 'Understand your cover before you sign'}</Text>
                {!!p?.summary && <Text style={st.heroSummary} numberOfLines={3}>{p.summary}</Text>}
                <Pressable style={st.heroButton} accessibilityRole="button" accessibilityLabel={p ? `${label}: ${p.title}` : label}
                  onPress={() => router.push(p ? `/learn/product/${p.id}` : '/learn')}>
                  <Text style={st.heroButtonText}>{label}</Text>
                </Pressable>
              </View>
              <View style={st.heroArch}>
                {p ? <CategoryBanner category={p.category} height={HERO_HEIGHT - 28} />
                  : <Image source={require('../../assets/onboarding.jpg')} style={{ width: '100%', height: HERO_HEIGHT - 28 }} resizeMode="cover" accessibilityIgnoresInvertColors />}
              </View>
            </View>
          );
        })}
      </ScrollView>
      {slides.length > 1 && (
        <View style={st.dots} accessibilityElementsHidden importantForAccessibility="no-hide-descendants">
          {slides.map((q, i) => <View key={q ? q.id : i} style={[st.dot, i === at && st.dotOn]} />)}
        </View>
      )}
    </View>
  );
}

const HERO_HEIGHT = 260;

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
  hero: { height: HERO_HEIGHT, borderRadius: 24, overflow: 'hidden', flexDirection: 'row' },
  heroWords: { flex: 11, paddingLeft: 18, paddingRight: 8, paddingVertical: 18, gap: 6, justifyContent: 'center' },
  heroKind: { fontFamily: fonts.extrabold, fontSize: 11, letterSpacing: 0.8, color: 'rgba(255,255,255,0.8)' },
  heroTitle: { fontFamily: fonts.heading, fontSize: 22, lineHeight: 28, color: '#ffffff' },
  heroSummary: { fontFamily: fonts.semibold, fontSize: 13, lineHeight: 18, color: 'rgba(255,255,255,0.9)' },
  heroButton: { alignSelf: 'flex-start', marginTop: 8, backgroundColor: '#ffffff', borderRadius: 999, paddingHorizontal: 16, minHeight: 44, justifyContent: 'center' },
  heroButtonText: { fontFamily: fonts.bold, fontSize: 14, color: colors.ink },
  heroArch: { flex: 9, marginTop: 28, marginRight: 14, borderTopLeftRadius: 999, borderTopRightRadius: 999, overflow: 'hidden', backgroundColor: colors.primarySoft },
  dots: { flexDirection: 'row', justifyContent: 'center', gap: 6 },
  dot: { width: 7, height: 7, borderRadius: 4, backgroundColor: colors.border },
  dotOn: { width: 22, backgroundColor: colors.primary },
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
