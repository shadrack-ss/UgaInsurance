import { router, useLocalSearchParams } from 'expo-router';
import { useEffect, useState } from 'react';
import { ActivityIndicator, StyleSheet, Text, View } from 'react-native';
import { Icon } from '../../../components/Icon';
import { tones } from '../../../components/learn';
import { Confetti, Pop } from '../../../components/motion';
import { Button, Screen, TextLink } from '../../../components/ui';
import { local, Local, scores, sync, version, Version } from '../../../learn';
import { colors, fonts, type } from '../../../theme';

/**
 * Figma 59 · Finished reading: the Read and Understood scores and the three points to remember,
 * then Apply, Save my place, or Ask a question (FR-L-13).
 */
export default function Finish() {
  const { versionId } = useLocalSearchParams<{ versionId: string }>();
  const [v, setV] = useState<Version | null>(null);
  const [p, setP] = useState<Local | null>(null);

  useEffect(() => {
    version(versionId).then(async (r) => { setV(r.data); setP(await local(versionId)); }).catch(() => router.replace('/learn'));
    void sync([versionId]);
  }, [versionId]);

  if (!v || !p) return <Screen title=" "><ActivityIndicator color={colors.primary} accessibilityLabel="Loading" /></Screen>;
  const sc = scores(v, p);
  const unread = sc.keyFactCards - sc.keyFactsRead;
  // Celebrate only a real achievement: every key card read and every check right the first time
  const celebrate = sc.finished && sc.understood === sc.checks;

  return (
    <Screen title={v.title} onBack={() => router.replace(`/learn/product/${v.productId}`)}
      actions={<Button label="Apply for this cover" onPress={() => router.push(`/learn/apply/${v.versionId}`)} />}>
      {celebrate && <Confetti />}
      <Pop style={{ alignSelf: 'center' }}><View style={s.tick}><Icon name="check" size={40} color={tones.covered.dot} /></View></Pop>
      <Text style={[type.title, { textAlign: 'center' }]} accessibilityRole="header">
        {sc.finished ? `You’ve read all of ${v.title}` : `You’ve reached the end of ${v.title}`}
      </Text>
      {!sc.finished && (
        <Text style={[type.body, { textAlign: 'center' }]}>
          {unread} key-fact {unread === 1 ? 'card is' : 'cards are'} still unread. You can go back to them from the contents.
        </Text>
      )}
      <View style={{ flexDirection: 'row', gap: 12 }}>
        <View style={[s.score, { backgroundColor: colors.primarySoft }]}
          accessibilityLabel={`Read ${sc.readPercent} percent, ${sc.keyFactsRead} of ${sc.keyFactCards} cards`}>
          <Text style={s.scoreLabel}>Read</Text>
          <Text style={s.scoreValue}>{sc.readPercent}%</Text>
          <Text style={type.small}>{sc.keyFactsRead} of {sc.keyFactCards} cards</Text>
        </View>
        {sc.checks > 0 && (
          <View style={[s.score, { backgroundColor: tones.covered.soft }]}
            accessibilityLabel={`Understood ${sc.understood} of ${sc.checks} checks right`}>
            <Text style={s.scoreLabel}>Understood</Text>
            <Text style={s.scoreValue}>{sc.understood} of {sc.checks}</Text>
            <Text style={type.small}>checks right</Text>
          </View>
        )}
      </View>
      {v.threePoints.length > 0 && (
        <View style={s.points}>
          <Text style={[type.small, { fontFamily: fonts.extrabold, letterSpacing: 0.4 }]}>THREE THINGS TO REMEMBER</Text>
          {v.threePoints.map((t, i) => (
            <View key={i} style={{ flexDirection: 'row', gap: 12 }}>
              <View style={s.dot} />
              <Text style={[type.body, { flex: 1, fontSize: 15, lineHeight: 22 }]}>{t}</Text>
            </View>
          ))}
        </View>
      )}
      <TextLink label="Not now. Save my place" onPress={() => router.replace('/learn')} />
      <TextLink label="Ask a question first" onPress={() => router.push(`/learn/apply/${v.versionId}?ask=1`)} />
      {v.hasPolicyWording && <TextLink label="Read the full policy wording" onPress={() => router.push(`/learn/wording/${v.versionId}`)} />}
    </Screen>
  );
}

const s = StyleSheet.create({
  tick: { alignSelf: 'center', width: 80, height: 80, borderRadius: 40, backgroundColor: tones.covered.soft, alignItems: 'center', justifyContent: 'center' },
  score: { flex: 1, borderRadius: 16, padding: 14, alignItems: 'center', gap: 2 },
  scoreLabel: { fontFamily: fonts.bold, fontSize: 13, color: colors.textMuted },
  scoreValue: { fontFamily: fonts.heading, fontSize: 28, lineHeight: 36, color: colors.ink },
  points: { backgroundColor: colors.surface, borderRadius: 16, borderWidth: 1, borderColor: colors.border, padding: 16, gap: 12 },
  dot: { width: 8, height: 8, borderRadius: 4, marginTop: 8, backgroundColor: colors.accent },
});
