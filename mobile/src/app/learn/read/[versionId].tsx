import { router, useLocalSearchParams } from 'expo-router';
import { useEffect, useRef, useState } from 'react';
import { ActivityIndicator, AppState, StyleSheet, Text, View } from 'react-native';
import { ApiError } from '../../../api';
import { Icon } from '../../../components/Icon';
import { Points, ScoreChips } from '../../../components/learn';
import { FadeIn, GrowBar } from '../../../components/motion';
import { GlossaryCard, TermText } from '../../../components/Glossary';
import { QuickCheck } from '../../../components/QuickCheck';
import { Button, Note, Screen } from '../../../components/ui';
import { CardT, local, Local, recordTime, scores, sync, version, Version, viewCard } from '../../../learn';
import { colors, fonts, type } from '../../../theme';

const TYPE_LABEL: Record<string, string> = {
  covered: 'WHAT IS COVERED', not_covered: 'WHAT IS NOT COVERED', limit: 'THE MOST IT PAYS', waiting_period: 'WAITING PERIODS',
  excess: 'EXCESS', how_to_claim: 'HOW TO CLAIM', rights: 'YOUR RIGHTS', general: 'ABOUT THIS COVER',
};

/** The last key-fact card: leaving it forward opens the finish screen (FR-L-13). */
function lastKeyFact(v: Version): CardT | undefined {
  return [...v.cards].reverse().find((c) => c.keyFact);
}

/**
 * Figma 02 / 16 · Card reader: one card at a time, forward and back, resuming at the last card
 * viewed (FR-L-03). Each card names the clauses it summarises (FR-L-06). A critical card's
 * check comes before the next card (FR-L-05). Time on each card is kept for analytics (FR-L-09).
 */
export default function Reader() {
  const { versionId, card } = useLocalSearchParams<{ versionId: string; card?: string }>();
  const [v, setV] = useState<Version | null>(null);
  const [p, setP] = useState<Local | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [checking, setChecking] = useState(false);
  const [retake, setRetake] = useState(false);
  const opened = useRef<{ id: string; at: number } | null>(null);

  useEffect(() => {
    version(versionId).then(async (r) => { setV(r.data); setP(await local(versionId)); })
      .catch((e: ApiError) => setError(e.message));
  }, [versionId]);

  const current = v ? (v.cards.find((c) => c.position === Number(card)) ?? v.cards[0]) : null;

  // Record the card as viewed and time how long it stays open
  useEffect(() => {
    if (!current) return;
    let live = true;
    viewCard(versionId, current.id).then((next) => live && setP(next));
    opened.current = { id: current.id, at: Date.now() };
    const stop = () => {
      if (opened.current) void recordTime(opened.current.id, (Date.now() - opened.current.at) / 1000);
      opened.current = null;
    };
    const sub = AppState.addEventListener('change', (state) => {
      if (state !== 'active') stop();
      else if (!opened.current) opened.current = { id: current.id, at: Date.now() };
    });
    return () => { live = false; sub.remove(); stop(); };
  }, [current, versionId]);

  // Send progress when leaving the reader
  useEffect(() => () => { void sync([versionId]); }, [versionId]);

  if (error) {
    return <Screen title="Card"><Note tone="error" icon="info">{error}</Note></Screen>;
  }
  if (!v || !p || !current) {
    return <Screen title=" "><ActivityIndicator color={colors.primary} accessibilityLabel="Loading" /></Screen>;
  }

  const sc = scores(v, p);
  const index = v.cards.indexOf(current);
  const goTo = (c: CardT) => router.setParams({ card: String(c.position) });
  const after = () => {
    if (lastKeyFact(v)?.id === current.id) return router.replace(`/learn/finish/${v.versionId}`);
    const next = v.cards[index + 1];
    if (next) goTo(next);
    else router.replace(`/learn/product/${v.productId}`);
  };
  const forward = () => {
    if (current.check && !(current.check.id in p.answers)) {
      return setChecking(true);
    }
    after();
  };
  const isLastKeyFact = lastKeyFact(v)?.id === current.id;

  if (checking && current.check) {
    const withCheck = v.cards.filter((c) => c.check);
    return (
      <QuickCheck versionId={v.versionId} card={current} number={withCheck.indexOf(current) + 1} total={withCheck.length}
        onBack={() => { setChecking(false); setRetake(false); }}
        onDone={async () => {
          setP(await local(v.versionId));
          setChecking(false);
          // Done again from the card: stay on the card. Done for the first time: carry on to the next one
          if (retake) setRetake(false); else after();
        }} />
    );
  }
  const progress = (index + 1) / v.cards.length;

  return (
    <Screen title={v.title} onBack={() => router.replace(`/learn/product/${v.productId}`)}
      actions={
        <View style={{ flexDirection: 'row', gap: 12 }}>
          <View style={{ flex: 1 }}>
            <Button label="Previous" variant="secondary" disabled={index === 0} onPress={() => goTo(v.cards[index - 1])} />
          </View>
          <View style={{ flex: 1 }}>
            <Button label={current.check && !(current.check.id in p.answers) ? 'Quick check' : isLastKeyFact ? 'Finish' : 'Next card'}
              onPress={forward} />
          </View>
        </View>
      }>
      <View style={{ gap: 8 }}>
        <View style={{ flexDirection: 'row', justifyContent: 'space-between' }}>
          <Text style={type.small}>Card {current.position} of {v.cards.length}{current.keyFact ? '' : ' · optional'}</Text>
          <Text style={type.small}>{current.title}</Text>
        </View>
        <View accessibilityRole="progressbar" accessibilityValue={{ min: 0, max: v.cards.length, now: index + 1 }}>
          <GrowBar percent={progress * 100} track={colors.border} fill={colors.primary} height={6} />
        </View>
      </View>
      <ScoreChips s={sc} v={v} p={p} onGoTo={(position) => { const t = v.cards.find((c) => c.position === position); if (t) goTo(t); }} />

      <GlossaryCard entries={v.glossary ?? []} productTitle={v.title} currentPosition={current.position} onGoToCard={(position) => {
        const target = v.cards.find((c) => c.position === position);
        if (target) goTo(target);
      }}>
      <FadeIn key={current.id}><View style={s.card}>
        <Text style={s.eyebrow}>{current.eyebrow ?? TYPE_LABEL[current.type] ?? ''}</Text>
        <TermText style={type.subtitle} header>{current.title}</TermText>
        {!!current.body && <TermText style={[type.body, { fontSize: 15, lineHeight: 22 }]}>{current.body}</TermText>}
        {current.points.length > 0 && <Points points={current.points} />}
        {!!current.example && (
          <View style={s.example}>
            <Icon name="info" size={18} color={colors.primary} />
            <TermText style={[type.body, { flex: 1, fontSize: 13, lineHeight: 18 }]}>{current.example}</TermText>
          </View>
        )}
        {!!current.clauseRef && <Text style={type.small}>From the policy: {current.clauseRef}</Text>}
      </View></FadeIn>
      {current.check && current.check.id in p.answers && (
        <Button label="Try the quick check again" variant="secondary" onPress={() => { setRetake(true); setChecking(true); }} />
      )}
      </GlossaryCard>
    </Screen>
  );
}

const s = StyleSheet.create({
  track: { height: 6, borderRadius: 3, backgroundColor: colors.border, overflow: 'hidden' },
  fill: { height: 6, borderRadius: 3, backgroundColor: colors.primary },
  card: { backgroundColor: colors.surface, borderRadius: 16, borderWidth: 1, borderColor: colors.border, padding: 20, gap: 16 },
  eyebrow: { fontFamily: fonts.extrabold, fontSize: 12, letterSpacing: 1, color: colors.accent },
  example: { flexDirection: 'row', gap: 10, backgroundColor: colors.primarySoft, borderRadius: 12, padding: 12 },
});
