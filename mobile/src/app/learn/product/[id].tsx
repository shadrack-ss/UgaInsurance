import { router, useFocusEffect, useLocalSearchParams } from 'expo-router';
import { useCallback, useState } from 'react';
import { ActivityIndicator, Pressable, StyleSheet, Text, View } from 'react-native';
import { ApiError } from '../../../api';
import { Icon } from '../../../components/Icon';
import { CategoryBanner, ScoreChips } from '../../../components/learn';
import { Body, Button, Note, Screen, TextLink } from '../../../components/ui';
import { language, local, Local, minutesLeft, scores, startVersion, Version, versionFor } from '../../../learn';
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

  const load = useCallback(async () => {
    try {
      const r = await versionFor(id, await language());
      setV(r.data);
      setUpdated(r.updated);
      setP(await local(r.data.versionId));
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
      <ScoreChips s={sc} extra={sc.finished ? undefined : `about ${minutesLeft(sc)} min left`} />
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
      {v.hasPolicyWording && <TextLink label="Read the full policy wording" onPress={() => router.push(`/learn/wording/${v.versionId}`)} />}
    </Screen>
  );
}

const s = StyleSheet.create({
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
