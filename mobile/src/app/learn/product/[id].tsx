import { router, useFocusEffect, useLocalSearchParams } from 'expo-router';
import { useCallback, useState } from 'react';
import { ActivityIndicator, Pressable, ScrollView, StyleSheet, Text, useWindowDimensions, View } from 'react-native';
import { ApiError } from '../../../api';
import { Icon, SolidIcon, SolidIconName } from '../../../components/Icon';
import { CategoryBanner, categoryName, ScoreChips } from '../../../components/learn';
import { Body, Button, Note, Screen, TextLink } from '../../../components/ui';
import { catalogue, CatalogueItem, language, local, Local, minutesLeft, scores, startVersion, Version, versionFor } from '../../../learn';
import { colors, fonts, type } from '../../../theme';

/**
 * Figma 58 · Product contents: key-fact and optional cards, which are read, which is next, and
 * the scores (FR-L-12). A client part-way through an older version keeps it, with a note that
 * the policy was updated (SDD 3.2.1 v).
 */
export default function Contents() {
  const { id } = useLocalSearchParams<{ id: string }>();
  const [v, setV] = useState<Version | null>(null);
  const [p, setP] = useState<Local | null>(null);
  const [updated, setUpdated] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [others, setOthers] = useState<CatalogueItem[]>([]);
  const [openAnswer, setOpenAnswer] = useState<string | null>(null);
  const [benefitAt, setBenefitAt] = useState(0);
  const { width } = useWindowDimensions();

  const load = useCallback(async () => {
    try {
      const r = await versionFor(id, await language());
      setV(r.data);
      setUpdated(r.updated);
      setP(await local(r.data.versionId));
      catalogue(await language()).then((c) => setOthers(c.data.filter((x) => x.id !== r.data.productId))).catch(() => undefined);
    } catch (e) {
      setError((e as ApiError).message);
    }
  }, [id]);
  useFocusEffect(useCallback(() => { void load(); }, [load]));

  if (error) {
    return (
      <Screen title="Product">
        <Note tone="error" icon="info">{error}</Note>
        <Button label="Try again" variant="secondary" onPress={() => { setError(null); void load(); }} />
      </Screen>
    );
  }
  if (!v || !p) {
    return <Screen title=" "><ActivityIndicator color={colors.primary} accessibilityLabel="Loading" /></Screen>;
  }

  const sc = scores(v, p);
  // "What it is for" is the plain description in the cards of type general; the benefits are the points of the covered card
  const why = v.cards.filter((c) => c.type === 'general' && c.body).map((c) => c.body);
  const benefits = v.cards.filter((c) => c.type === 'covered').flatMap((c) => c.points)
    .filter((pt) => pt.label && pt.text).map((pt) => ({ label: pt.label as string, text: pt.text as string }));
  const keyFacts = v.cards.filter((c) => c.keyFact);
  const optional = v.cards.filter((c) => !c.keyFact);
  const target = sc.finished ? null : sc.resume && !p.viewed.includes(sc.resume.id) ? sc.resume : (sc.next ?? sc.resume);
  const open = async (position: number) => {
    await startVersion(v.productId, v.versionId);
    router.push(`/learn/read/${v.versionId}?card=${position}`);
  };
  const action = sc.finished ? 'See your scores' : p.viewed.length === 0 ? 'Start reading' : `Continue reading: card ${target!.position}`;

  const row = (c: Version['cards'][number]) => {
    const read = p.viewed.includes(c.id);
    const current = !sc.finished && target?.id === c.id && p.viewed.length > 0;
    return (
      <Pressable key={c.id} onPress={() => open(c.position)} style={[s.row, current && s.rowCurrent]}
        accessibilityRole="button" accessibilityLabel={`Card ${c.position}, ${c.title}${read ? ', read' : ''}${current ? ', reading' : ''}`}>
        <View style={[s.mark, read && s.markRead, current && s.markCurrent]}>
          {read && !current ? <Icon name="check" size={14} color={colors.onPrimary} />
            : <Text style={[s.markText, current && { color: colors.primary }]}>{c.position}</Text>}
        </View>
        <Text style={[s.rowText, read && !current && { color: colors.textMuted, fontFamily: fonts.semibold }]} numberOfLines={2}>
          {c.title}
        </Text>
        {current && <Text style={s.reading}>Reading</Text>}
      </Pressable>
    );
  };

  return (
    <Screen title={v.title} onBack={() => router.replace('/learn')}
      actions={<Button label={action} onPress={() => sc.finished ? router.push(`/learn/finish/${v.versionId}`) : open(target!.position)} />}>
      <CategoryBanner category={v.category} height={140} rounded />
      {!!v.summary && <Body>{v.summary}</Body>}
      {v.threePoints.length > 0 && (
        <View style={s.glance}>
          <Text style={s.glanceTitle}>At a glance</Text>
          {v.threePoints.map((t) => (
            <View key={t} style={s.glancePoint}>
              <View style={s.glanceDot} />
              <Text style={[type.body, { flex: 1 }]}>{t}</Text>
            </View>
          ))}
        </View>
      )}
      {why.length > 0 && (
        <View style={{ gap: 8 }}>
          <Text style={s.heading}>What {v.title} is for</Text>
          {why.map((t, i) => <Text key={i} style={type.body}>{t}</Text>)}
        </View>
      )}
      {benefits.length > 0 && (
        <View style={{ gap: 10 }}>
          <Text style={s.heading}>Key benefits</Text>
          <ScrollView horizontal pagingEnabled showsHorizontalScrollIndicator={false} style={{ marginHorizontal: -20 }}
            onScroll={(e) => setBenefitAt(Math.round(e.nativeEvent.contentOffset.x / width))} scrollEventThrottle={32}>
            {benefits.map((b, i) => (
              <View key={i} style={{ width, paddingHorizontal: 20 }}>
                <View style={s.benefit} accessible accessibilityLabel={`${b.label}. ${b.text}. ${i + 1} of ${benefits.length}`}>
                  <View style={[s.benefitIcon, { backgroundColor: benefitIcon(`${b.label} ${b.text}`).bg }]}><SolidIcon name={benefitIcon(`${b.label} ${b.text}`).name} size={30} /></View>
                  <Text style={s.benefitLabel}>{b.label}</Text>
                  <Text style={[type.body, { textAlign: 'center' }]}>{b.text}</Text>
                </View>
              </View>
            ))}
          </ScrollView>
          {benefits.length > 1 && (
            <View style={s.dots} accessibilityElementsHidden importantForAccessibility="no-hide-descendants">
              {benefits.map((_, i) => <View key={i} style={[s.dot, i === benefitAt && s.dotOn]} />)}
            </View>
          )}
        </View>
      )}
      <ScoreChips s={sc} v={v} p={p} onGoTo={(position) => void open(position)} extra={sc.finished ? undefined : `about ${minutesLeft(sc)} min left`} />
      {updated && (
        <Note icon="info">
          This policy was updated. You are reading the version you started (version {v.versionNo}); what you apply for uses
          this version.
        </Note>
      )}
      {updated && v.currentVersionId && (
        <TextLink label="Read the new version instead" onPress={async () => {
          await startVersion(v.productId, v.currentVersionId!);
          setV(null);
          void load();
        }} />
      )}

      <Text style={s.section}>KEY FACTS · EVERYONE READS THESE · {keyFacts.length} CARDS</Text>
      <View style={s.list}>{keyFacts.map(row)}</View>

      {optional.length > 0 && (
        <>
          <Text style={s.section}>MORE DETAIL · OPTIONAL · NOT COUNTED IN READ</Text>
          <View style={s.list}>{optional.map(row)}</View>
        </>
      )}
      <Text style={s.section}>QUICK ANSWERS</Text>
      <View style={s.list}>
        {keyFacts.filter((c) => c.body || c.points.length > 0).map((c) => {
          const on = openAnswer === c.id;
          return (
            <View key={c.id} style={s.faq}>
              <Pressable style={s.faqHead} onPress={() => setOpenAnswer(on ? null : c.id)} accessibilityRole="button"
                accessibilityState={{ expanded: on }} accessibilityLabel={`${c.title}. ${on ? 'Hide' : 'Show'} the answer`}>
                <Text style={s.faqQuestion}>{c.title}</Text>
                <Text style={s.faqPlus}>{on ? '–' : '+'}</Text>
              </Pressable>
              {on && (
                <View style={{ paddingHorizontal: 14, paddingBottom: 14, gap: 6 }}>
                  {!!c.body && <Text style={type.body}>{c.body}</Text>}
                  {c.points.map((pt, i) => (
                    <Text key={i} style={type.body}>{pt.label ? `${pt.label}: ` : ''}{pt.text}</Text>
                  ))}
                  {!!c.clauseRef && <Text style={type.small}>{c.clauseRef}</Text>}
                </View>
              )}
            </View>
          );
        })}
      </View>
      {v.hasPolicyWording && <TextLink label="Read the full policy wording" onPress={() => router.push(`/learn/wording/${v.versionId}`)} />}
      {others.length > 0 && (
        <>
          <Text style={s.section}>OTHER COVERS</Text>
          <ScrollView horizontal showsHorizontalScrollIndicator={false} style={{ marginHorizontal: -20 }}
            contentContainerStyle={{ paddingHorizontal: 20, gap: 12 }}>
            {others.map((o) => (
              <Pressable key={o.id} style={s.related} accessibilityRole="button" onPress={() => router.push(`/learn/product/${o.id}`)}
                accessibilityLabel={`${o.title}, ${categoryName(o.category)}`}>
                <CategoryBanner category={o.category} height={90} />
                <View style={{ padding: 12, gap: 4 }}>
                  <Text style={s.relatedName} numberOfLines={1}>{o.title}</Text>
                  {!!o.summary && <Text style={type.small} numberOfLines={2}>{o.summary}</Text>}
                  <Text style={s.relatedLink}>Read about this cover</Text>
                </View>
              </Pressable>
            ))}
          </ScrollView>
        </>
      )}
    </Screen>
  );
}

/**
 * A solid icon for a benefit, chosen from its words. The words carry the meaning: the icon only helps the eye find it,
 * so a wrong guess is harmless and the default is a shield. All icons share one colour so the tiles look alike.
 */
function benefitIcon(words: string): { name: SolidIconName; bg: string } {
  const w = words.toLowerCase();
  const bg = colors.primary;
  if (/medical|treatment|hospital|injur|health/.test(w)) return { name: 'cross', bg };
  if (/week|time|work|income|month/.test(w)) return { name: 'clock', bg };
  if (/passenger|family|people|person|child|spouse/.test(w)) return { name: 'people', bg };
  if (/death|died|funeral/.test(w)) return { name: 'umbrella', bg };
  return { name: 'shield', bg };
}

const s = StyleSheet.create({
  heading: { fontFamily: fonts.heading, fontSize: 17, color: colors.ink },
  benefit: { alignItems: 'center', backgroundColor: colors.surface, borderRadius: 16, borderWidth: 1, borderColor: colors.border, paddingVertical: 22, paddingHorizontal: 18, gap: 8 },
  dots: { flexDirection: 'row', justifyContent: 'center', gap: 6 },
  dot: { width: 7, height: 7, borderRadius: 4, backgroundColor: colors.border },
  dotOn: { width: 22, backgroundColor: colors.primary },
  benefitIcon: { width: 56, height: 56, borderRadius: 28, alignItems: 'center', justifyContent: 'center', marginBottom: 4 },
  benefitLabel: { fontFamily: fonts.bold, fontSize: 17, color: colors.ink, textAlign: 'center' },
  glance: { backgroundColor: colors.primarySoft, borderRadius: 16, padding: 14, gap: 8 },
  glanceTitle: { fontFamily: fonts.extrabold, fontSize: 12, letterSpacing: 0.6, color: colors.primary },
  glancePoint: { flexDirection: 'row', gap: 10, alignItems: 'flex-start' },
  glanceDot: { width: 7, height: 7, borderRadius: 4, backgroundColor: colors.primary, marginTop: 7 },
  faq: { borderBottomWidth: 1, borderBottomColor: colors.border },
  faqHead: { minHeight: 52, flexDirection: 'row', alignItems: 'center', gap: 12, paddingHorizontal: 14, paddingVertical: 10 },
  faqQuestion: { flex: 1, fontFamily: fonts.bold, fontSize: 15, color: colors.ink },
  faqPlus: { fontFamily: fonts.bold, fontSize: 22, color: colors.primary, width: 22, textAlign: 'center' },
  related: { width: 230, backgroundColor: colors.surface, borderRadius: 16, borderWidth: 1, borderColor: colors.border, overflow: 'hidden' },
  relatedName: { fontFamily: fonts.heading, fontSize: 15, color: colors.orange },
  relatedLink: { fontFamily: fonts.bold, fontSize: 13, color: colors.accent, marginTop: 2 },
  section: { ...type.small, fontFamily: fonts.extrabold, letterSpacing: 0.4 },
  list: { borderRadius: 16, borderWidth: 1, borderColor: colors.border, backgroundColor: colors.surface, overflow: 'hidden' },
  row: { minHeight: 52, flexDirection: 'row', alignItems: 'center', gap: 12, paddingHorizontal: 14, paddingVertical: 10,
    borderBottomWidth: 1, borderBottomColor: colors.border },
  rowCurrent: { backgroundColor: colors.primarySoft },
  mark: { width: 26, height: 26, borderRadius: 13, backgroundColor: colors.bg, alignItems: 'center', justifyContent: 'center' },
  markRead: { backgroundColor: colors.primary },
  markCurrent: { backgroundColor: colors.surface, borderWidth: 2, borderColor: colors.primary },
  markText: { fontFamily: fonts.bold, fontSize: 12, color: colors.textMuted },
  rowText: { flex: 1, fontFamily: fonts.bold, fontSize: 15, color: colors.ink },
  reading: { fontFamily: fonts.bold, fontSize: 12, color: colors.primary },
});
