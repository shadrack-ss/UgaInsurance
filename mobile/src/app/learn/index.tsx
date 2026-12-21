import { router, useFocusEffect } from 'expo-router';
import { useCallback, useState } from 'react';
import { ActivityIndicator, Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';
import { api, ApiError, Me } from '../../api';
import Svg, { Defs, LinearGradient, Rect, Stop } from 'react-native-svg';
import { Icon } from '../../components/Icon';
import { CategoryBanner, categoryName, TabScreen } from '../../components/learn';
import { Button, Note } from '../../components/ui';
import {
  Category, catalogue, CatalogueItem, flushEvents, language, local, saved, scores, setLanguage, sync, version,
} from '../../learn';
import { savedProfile, token } from '../../session';
import { colors, fonts, type } from '../../theme';

type Row = CatalogueItem & { resume: string | null; onPhone: boolean };

function greeting(name: string | undefined): string {
  const h = new Date().getHours();
  const part = h < 12 ? 'Good morning' : h < 17 ? 'Good afternoon' : 'Good evening';
  return name ? `${part}, ${name}` : part;
}

/**
 * Figma 01 · Products (Learn), with 01h/01m/01p category filters and 01o offline. Anyone can
 * browse without an account (FR-A-02); products are listed by category (FR-L-01).
 */
export default function Products() {
  const [rows, setRows] = useState<Row[] | null>(null);
  const [offline, setOffline] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [filter, setFilter] = useState<Category | 'all'>('all');
  const [me, setMe] = useState<Me | null>(null);

  const load = useCallback(async () => {
    setError(null);
    let profile: Me | null = null;
    const t = await token();
    if (t) {
      profile = await api.me(t).catch(() => null);
      if (profile?.privacy.needsReconsent) return router.replace('/home');
      if (profile) await setLanguage(profile.language);
      setMe(profile);
    }
    try {
      const { data, offline: off } = await catalogue(await language());
      setOffline(off);
      if (!off) {
        await sync(data.map((p) => p.versionId));
        // A phone with an account waits until it is unlocked: that account's analytics choice applies
        if (profile) void flushEvents(profile.privacy.analytics);
        else if (!(await savedProfile())) void flushEvents(null);
      }
      const out: Row[] = [];
      for (const p of data) {
        const onPhone = await saved(p.versionId);
        let resume: string | null = null;
        if (onPhone) {
          const v = (await version(p.versionId)).data;
          const sc = scores(v, await local(p.versionId));
          if (sc.finished) resume = 'Read · ' + (sc.checks ? `understood ${sc.understood} of ${sc.checks}` : 'all cards');
          else if (sc.resume) resume = `Resume: card ${sc.resume.position} of ${v.cards.length}`;
        }
        out.push({ ...p, resume, onPhone });
      }
      setRows(out);
    } catch (e) {
      setError((e as ApiError).message);
      setRows([]);
    }
  }, []);

  useFocusEffect(useCallback(() => { void load(); }, [load]));

  const categories = [...new Set((rows ?? []).map((r) => r.category))];
  const shown = (rows ?? []).filter((r) => filter === 'all' || r.category === filter);
  const savedNames = (rows ?? []).filter((r) => r.onPhone).map((r) => r.title);

  return (
    <TabScreen>
      <ScrollView contentContainerStyle={s.content}>
        <Text style={s.greeting}>{greeting(me?.firstName)}</Text>
        <Text style={type.title} accessibilityRole="header">Understand your cover</Text>

        {offline && (
          <View style={s.offline} accessibilityLiveRegion="polite">
            <Icon name="offline" size={20} color={colors.accent} />
            <Text style={s.offlineText}>
              You’re offline. {savedNames.length ? `${savedNames.join(', ')} ${savedNames.length === 1 ? 'is' : 'are'} saved on this phone. ` : ''}
              Other products need internet.
            </Text>
          </View>
        )}

        {categories.length > 1 && (
          <ScrollView horizontal showsHorizontalScrollIndicator={false} contentContainerStyle={{ gap: 8 }}>
            {(['all', ...categories] as const).map((c) => {
              const on = filter === c;
              return (
                <Pressable key={c} onPress={() => setFilter(c)} style={[s.filter, on && s.filterOn]}
                  accessibilityRole="button" accessibilityState={{ selected: on }}>
                  <Text style={[s.filterText, on && { color: colors.onPrimary }]}>{c === 'all' ? 'All' : categoryName(c)}</Text>
                </Pressable>
              );
            })}
          </ScrollView>
        )}

        {rows === null && (
          <View style={{ gap: 16, paddingTop: 12, alignItems: 'center' }} accessibilityLabel="Loading products">
            <ActivityIndicator color={colors.primary} />
            <Text style={type.small}>Loading products…</Text>
          </View>
        )}
        {error && (
          <View style={{ gap: 12 }}>
            <Note tone="error" icon="info">{error}</Note>
            <Button label="Try again" variant="secondary" onPress={() => { setRows(null); void load(); }} />
          </View>
        )}
        {rows !== null && !error && shown.length === 0 && <Note>No products are published yet.</Note>}

        {shown.map((p) => {
          const off = offline && !p.onPhone;
          return (
            <Pressable key={p.id} disabled={off} onPress={() => router.push(`/learn/product/${p.id}`)}
              style={({ pressed }) => [s.product, off && { opacity: 0.55 }, pressed && { opacity: 0.9 }]}
              accessibilityRole="button" accessibilityState={{ disabled: off }}
              accessibilityLabel={`${p.title}, ${categoryName(p.category)}, ${p.businessClass === 'life' ? 'life' : 'general'} insurance${off ? ', needs internet' : ''}`}>
              <View style={StyleSheet.absoluteFill}>
                <CategoryBanner category={p.category} height={CARD_HEIGHT} />
              </View>
              <Svg style={StyleSheet.absoluteFill} width="100%" height="100%" preserveAspectRatio="none" viewBox="0 0 100 100">
                <Defs>
                  <LinearGradient id={`shade-${p.id}`} x1="0" y1="0" x2="0" y2="1">
                    <Stop offset="0" stopColor={colors.ink} stopOpacity="0" />
                    <Stop offset="0.2" stopColor={colors.ink} stopOpacity="0.1" />
                    <Stop offset="0.45" stopColor={colors.ink} stopOpacity="0.72" />
                    <Stop offset="0.7" stopColor={colors.ink} stopOpacity="0.88" />
                    <Stop offset="1" stopColor={colors.ink} stopOpacity="0.96" />
                  </LinearGradient>
                </Defs>
                <Rect x="0" y="0" width="100" height="100" fill={`url(#shade-${p.id})`} />
              </Svg>
              <View style={s.productBody}>
                <View style={{ flexDirection: 'row', alignItems: 'flex-end', gap: 12 }}>
                  <View style={{ flex: 1, gap: 2 }}>
                    <Text style={s.productTitle}>{p.title}</Text>
                    {!!p.summary && <Text style={s.productSummary}>{p.summary}</Text>}
                    <Text style={s.productMeta}>
                      {off ? 'Needs internet' : p.resume ?? `${p.keyFactCards} key-fact cards · ${p.checks} quick checks`}
                    </Text>
                  </View>
                  <View style={s.go}><Icon name="next" size={20} color="#ffffff" /></View>
                </View>
              </View>
            </Pressable>
          );
        })}

        {!me && rows !== null && (
          <View style={s.account}>
            <Text style={type.label}>Reading without an account</Text>
            <Text style={type.small}>Your place is kept on this phone. Create an account to keep it on any phone and to apply.</Text>
            <View style={{ flexDirection: 'row', gap: 16 }}>
              <Pressable onPress={() => router.push('/signup/phone')} accessibilityRole="link"><Text style={type.link}>Create an account</Text></Pressable>
              <Pressable onPress={() => router.push('/login')} accessibilityRole="link"><Text style={type.link}>Log in</Text></Pressable>
            </View>
          </View>
        )}
      </ScrollView>
    </TabScreen>
  );
}

const CARD_HEIGHT = 240;

const s = StyleSheet.create({
  content: { paddingHorizontal: 20, paddingTop: 20, paddingBottom: 24, gap: 18 },
  greeting: { fontFamily: fonts.semibold, fontSize: 14, color: colors.textMuted },
  offline: { flexDirection: 'row', gap: 12, backgroundColor: '#fbeedf', borderRadius: 12, padding: 14, alignItems: 'flex-start' },
  offlineText: { flex: 1, fontFamily: fonts.semibold, fontSize: 13, lineHeight: 18, color: colors.ink },
  filter: { borderRadius: 999, borderWidth: 1, borderColor: colors.border, backgroundColor: colors.surface, paddingHorizontal: 14, paddingVertical: 8 },
  filterOn: { backgroundColor: colors.primary, borderColor: colors.primary },
  filterText: { fontFamily: fonts.bold, fontSize: 13, color: colors.ink },
  product: { height: CARD_HEIGHT, borderRadius: 18, overflow: 'hidden', backgroundColor: colors.ink, justifyContent: 'flex-end' },
  productBody: { padding: 16 },
  productTitle: { fontFamily: fonts.heading, fontSize: 21, lineHeight: 27, color: '#ffffff' },
  productSummary: { fontFamily: fonts.semibold, fontSize: 14, lineHeight: 19, color: 'rgba(255,255,255,0.9)', marginTop: 2 },
  productMeta: { fontFamily: fonts.semibold, fontSize: 12, color: 'rgba(255,255,255,0.72)', marginTop: 6 },
  go: { width: 36, height: 36, borderRadius: 18, backgroundColor: 'rgba(255,255,255,0.18)', alignItems: 'center', justifyContent: 'center' },
  account: { gap: 6, borderRadius: 12, borderWidth: 1, borderColor: colors.border, padding: 14, backgroundColor: colors.surface },
});
