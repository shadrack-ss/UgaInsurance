import { useState } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import { call } from '../api';
import { answerCheck, CardT, recordTime } from '../learn';
import { token } from '../session';
import { colors, fonts, type } from '../theme';
import { Icon } from './Icon';
import { Pop } from './motion';
import { tones, understoodSoft } from './learn';
import { Button, Screen } from './ui';

const TYPE_LABEL: Record<string, string> = {
  covered: 'WHAT IS COVERED', not_covered: 'WHAT IS NOT COVERED', limit: 'THE MOST IT PAYS', waiting_period: 'WAITING PERIODS',
  excess: 'EXCESS', how_to_claim: 'HOW TO CLAIM', rights: 'YOUR RIGHTS', general: 'ABOUT THIS COVER',
};

/**
 * Figma 03a–03g · Quick check: one tap marks the answer; after a wrong one the right answer is
 * marked with a short explanation and the client carries on (FR-L-05). Only the first answer
 * counts for Understood, but after a wrong answer the client can try again to learn it: the retry shows right or
 * wrong, and leaves the first answer, and so the score, as it was. Works with no network: the answer travels with the card.
 */
export function QuickCheck({ versionId, card, number, total, earlier, onDone, onBack }: {
  versionId: string; card: CardT; number: number; total: number; earlier?: number;
  onDone: () => void; onBack: () => void;
}) {
  const check = card.check!;
  const [chosen, setChosen] = useState<number | null>(earlier ?? null);
  const [retries, setRetries] = useState(0);
  const answered = chosen !== null;
  const right = chosen === check.correctIndex;

  async function choose(i: number) {
    if (answered) return;
    setChosen(i);
    const { first } = await answerCheck(versionId, check.id, i);
    if (first) void recordTime(card.id, 0, i === check.correctIndex);
    // Tell the API straight away when signed in; offline, the answer goes with the next sync
    const t = await token();
    if (t) call('POST', `/v1/reading/${versionId}/checks/${check.id}`, { option: i }, t).catch(() => undefined);
  }

  return (
    <Screen title="Quick check" onBack={onBack} actions={<Button label="Continue reading" disabled={!answered} onPress={onDone} />}>
      <Text style={s.eyebrow}>CHECK {number} OF {total} · {card.eyebrow ?? TYPE_LABEL[card.type] ?? ''}</Text>
      <Text style={type.subtitle} accessibilityRole="header">{check.question}</Text>
      <View style={{ gap: 12 }} accessibilityRole="radiogroup">
        {check.options.map((o, i) => {
          const picked = chosen === i;
          const isRight = answered && i === check.correctIndex;
          const wrongPick = picked && !right;
          return (
            <Pressable key={i} onPress={() => choose(i)} disabled={answered}
              accessibilityRole="radio" accessibilityState={{ checked: picked, disabled: answered }}
              accessibilityLabel={`${o}${isRight ? ', right answer' : ''}${wrongPick ? ', your answer, not right' : ''}`}
              style={[s.option, wrongPick && s.optionWrong, picked && right && s.optionRight]}>
              <View style={[s.radio, picked && { borderWidth: 0, backgroundColor: right ? tones.covered.dot : colors.accent }]} />
              <Text style={[type.body, { flex: 1, fontSize: 15 }]}>{o}</Text>
              {wrongPick && <Icon name="close" size={20} color={colors.accent} />}
              {isRight && <Icon name="check" size={20} color={tones.covered.dot} />}
            </Pressable>
          );
        })}
      </View>
      {answered && (
        <Pop><View style={[s.result, { backgroundColor: right ? tones.covered.soft : understoodSoft }]} accessibilityLiveRegion="polite">
          <View style={{ flexDirection: 'row', gap: 8, alignItems: 'center' }}>
            <Icon name={right ? 'check' : 'close'} size={18} color={right ? tones.covered.dot : colors.accent} />
            <Text style={[s.resultTitle, { color: right ? tones.covered.dot : colors.accent }]}>{right ? 'That’s right' : 'Not quite'}</Text>
          </View>
          <Text style={[type.body, { fontSize: 13, lineHeight: 19 }]}>
            {right ? check.explanation : `The answer is “${check.options[check.correctIndex]}”. ${check.explanation}`}
          </Text>
          {right && retries > 0 && (
            <Text style={type.small}>Well done. Your first answer is the one that counts for “Understood”, but now you know it.</Text>
          )}
          {!right && (
            <Pressable style={s.retry} onPress={() => { setChosen(null); setRetries(retries + 1); }} accessibilityRole="button">
              <Text style={s.retryText}>Try again</Text>
            </Pressable>
          )}
        </View></Pop>
      )}
    </Screen>
  );
}

const s = StyleSheet.create({
  retry: { alignSelf: 'flex-start', marginTop: 4, minHeight: 44, justifyContent: 'center', paddingHorizontal: 18, borderRadius: 999, backgroundColor: colors.accent },
  retryText: { fontFamily: fonts.bold, fontSize: 14, color: '#ffffff' },
  eyebrow: { fontFamily: fonts.extrabold, fontSize: 12, letterSpacing: 1, color: colors.accent },
  option: { minHeight: 56, flexDirection: 'row', alignItems: 'center', gap: 12, borderRadius: 12, borderWidth: 1,
    borderColor: colors.border, backgroundColor: colors.surface, paddingHorizontal: 14, paddingVertical: 12 },
  optionWrong: { borderColor: colors.accent, borderWidth: 2, backgroundColor: understoodSoft },
  optionRight: { borderColor: tones.covered.dot, borderWidth: 2, backgroundColor: tones.covered.soft },
  radio: { width: 22, height: 22, borderRadius: 11, borderWidth: 1.5, borderColor: colors.border },
  result: { borderRadius: 12, padding: 14, gap: 6 },
  resultTitle: { fontFamily: fonts.extrabold, fontSize: 15 },
});
