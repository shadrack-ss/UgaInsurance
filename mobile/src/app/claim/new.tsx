import { router, useLocalSearchParams } from 'expo-router';
import { useEffect, useRef, useState } from 'react';
import { ActivityIndicator, Pressable, StyleSheet, Text, TextInput, View } from 'react-native';
import { ApiError } from '../../api';
import { longDate, ugx } from '../../apply';
import { Guide, claims, isoDaysAgo, newDraftId } from '../../claims';
import { clearDraft, loadDraft, saveDraft, sendDraft } from '../../claimDraft';
import { Step } from '../../components/apply';
import { Icon } from '../../components/Icon';
import { tones } from '../../components/learn';
import { Eyebrow } from '../../components/pay';
import { Body, Button, Card, ErrorText, Field, Note, Screen } from '../../components/ui';
import { colors, fonts, type } from '../../theme';

const WHEN = [
  { label: 'Today', days: 0 }, { label: 'Yesterday', days: 1 }, { label: '3 days ago', days: 3 },
  { label: 'A week ago', days: 7 }, { label: 'A month ago', days: 30 },
];

/**
 * Report a claim in guided steps (FR-C-01). The deadline and the checklist come first (FR-C-02),
 * counted from the day it happened. The draft ID is made once, so tapping Send twice, or sending
 * again after a dropped connection, never makes a second claim.
 *
 * What is typed is saved on the phone as it is typed, sealed (see claimDraft.ts), and put back when
 * the screen opens again. With no connection, Send keeps the claim on the phone and it goes by itself
 * when the Claims tab next sees a connection (FR-C-03, NFR-R-02).
 */
export default function ReportClaim() {
  const { policyId } = useLocalSearchParams<{ policyId: string }>();
  const draftId = useRef(newDraftId());
  const restored = useRef(false);
  const [guide, setGuide] = useState<Guide | null>(null);
  const [step, setStep] = useState<1 | 2>(1);
  const [type_, setType] = useState<string | null>(null);
  const [daysAgo, setDaysAgo] = useState<number | null>(null);
  const [typed, setTyped] = useState('');
  const [description, setDescription] = useState('');
  const [amount, setAmount] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  // Put back what was typed before, if this is the same policy
  useEffect(() => {
    loadDraft().then((d) => {
      if (d && d.policyId === policyId) {
        draftId.current = d.draftId;
        setType(d.type);
        setTyped(d.date ?? '');
        setDescription(d.description);
        setAmount(d.amount);
      }
      restored.current = true;
    });
  }, [policyId]);

  const date = typed.trim() ? typed.trim() : daysAgo === null ? null : isoDaysAgo(daysAgo);
  const dateOk = !!date && /^\d{4}-\d{2}-\d{2}$/.test(date);

  useEffect(() => {
    claims.guide(policyId, dateOk ? date! : undefined).then((g) => { setGuide(g); setError(null); })
      .catch((e: ApiError) => setError(e.message));
  }, [policyId, date, dateOk]);

  // Save as it is typed, a moment after the last key, once the old draft has been put back
  useEffect(() => {
    if (!restored.current || (!description && !type_ && !typed && daysAgo === null)) return;
    const t = setTimeout(() => {
      saveDraft({ draftId: draftId.current, policyId, type: type_, date: dateOk ? date : null, description, amount, waiting: false,
        savedAt: '' }).catch(() => undefined);
    }, 600);
    return () => clearTimeout(t);
  }, [policyId, type_, date, dateOk, typed, daysAgo, description, amount]);

  const chosen = guide?.types.find((t) => t.code === type_);

  async function send() {
    setBusy(true);
    setError(null);
    const draft = { draftId: draftId.current, policyId, type: type_, date, description, amount, waiting: true, savedAt: '' };
    try {
      const claim = await sendDraft(draft);
      await clearDraft();
      router.replace(`/claim/${claim.id}?sent=1`);
    } catch (e) {
      if ((e as ApiError).code === 'offline') {
        // No signal: keep the claim on the phone, and send it when the Claims tab sees a connection
        await saveDraft(draft);
        router.replace('/claims?saved=1');
      } else {
        setError((e as ApiError).message);
      }
    } finally {
      setBusy(false);
    }
  }

  if (!guide) {
    return <Screen title="Report a claim" onBack={() => router.replace('/claims')}>
      {error ? <Note tone="error" icon="info">{error}</Note> : <ActivityIndicator color={colors.primary} />}
    </Screen>;
  }
  if (!guide.canClaim) {
    return <Screen title="Report a claim" onBack={() => router.replace('/claims')}>
      <Note icon="info">{guide.cannotClaimReason}</Note>
    </Screen>;
  }

  return (
    <Screen title="Report a claim" onBack={() => (step === 2 ? setStep(1) : router.replace('/claims'))}
      actions={step === 1 ? (
        <Button label="Continue" disabled={!type_ || !dateOk} onPress={() => setStep(2)} />
      ) : (
        <Button label="Send my claim" busy={busy} disabled={description.trim().length < 20} onPress={send} />
      )}>
      <Step number={step} total={2} label={step === 1 ? 'What happened' : 'Tell us more'} />
      <Text style={type.small}>{guide.productTitle} · {guide.policyNumber}</Text>

      {step === 1 && (
        <>
          <Eyebrow>WHAT HAPPENED?</Eyebrow>
          {guide.types.map((t) => (
            <Pressable key={t.code} style={[s.choice, type_ === t.code && s.choiceOn]} onPress={() => setType(t.code)}
              accessibilityRole="radio" accessibilityState={{ selected: type_ === t.code }} accessibilityLabel={t.label}>
              <View style={{ flex: 1, gap: 2 }}>
                <Text style={s.choiceTitle}>{t.label}</Text>
                <Text style={type.small}>{t.description}</Text>
              </View>
              <View style={[s.radio, type_ === t.code && s.radioOn]}>{type_ === t.code && <View style={s.radioDot} />}</View>
            </Pressable>
          ))}

          <Eyebrow>WHEN DID IT HAPPEN?</Eyebrow>
          <View style={s.chips}>
            {WHEN.map((w) => (
              <Pressable key={w.label} style={[s.chip, daysAgo === w.days && !typed && s.chipOn]}
                onPress={() => { setDaysAgo(w.days); setTyped(''); }} accessibilityRole="button" accessibilityLabel={w.label}>
                <Text style={[s.chipText, daysAgo === w.days && !typed && { color: colors.onPrimary }]}>{w.label}</Text>
              </Pressable>
            ))}
          </View>
          <Field label="Or type the date (year-month-day)" value={typed} onChange={setTyped} placeholder="2026-12-14" maxLength={10}
            keyboard="number-pad" />

          {dateOk && guide.deadline && (
            <Card style={{ gap: 6, borderColor: guide.late ? colors.danger : guide.deadlineSoon ? colors.accent : colors.border }}>
              <Eyebrow color={guide.late ? colors.danger : colors.accent}>REPORT BY</Eyebrow>
              <Text style={s.deadline}>{longDate(guide.deadline)}</Text>
              {guide.late ? (
                <Body>This was more than {guide.noticeDays} days ago. You can still report it. Your insurer will see it was late and will decide.</Body>
              ) : (
                <Body>{guide.daysLeft === 0 ? 'Today is the last day.' : `${guide.daysLeft} days left.`} The time is counted from the day it happened.</Body>
              )}
              {guide.outsideCover && <Note icon="info">That day is outside your cover dates ({longDate(guide.coverStart)} to {longDate(guide.coverEnd)}). You can still report it.</Note>}
            </Card>
          )}
          {chosen && (
            <>
              <Eyebrow>HAVE THESE READY</Eyebrow>
              <Card style={{ gap: 10 }}>
                {chosen.checklist.map((c) => (
                  <View key={c.key} style={{ flexDirection: 'row', gap: 10, alignItems: 'flex-start' }}>
                    <Icon name={c.photo ? 'eye' : 'doc'} size={18} color={tones.covered.dot} />
                    <Text style={[type.body, { flex: 1 }]}>{c.label}{c.required ? '' : ' (if you have it)'}</Text>
                  </View>
                ))}
                <Text style={type.small}>You can add them on the next screen or after you send your claim.</Text>
              </Card>
            </>
          )}
        </>
      )}

      {step === 2 && (
        <>
          <Text style={type.label}>What happened?</Text>
          <TextInput value={description} onChangeText={setDescription} multiline maxLength={2000} style={s.area}
            accessibilityLabel="What happened" placeholder="Tell us in your own words, as clearly as you can."
            placeholderTextColor={colors.textMuted} textAlignVertical="top" />
          <Text style={type.small}>{description.trim().length < 20 ? 'Write at least 20 characters.' : `${description.length} of 2,000`}</Text>
          <Field label="How much are you claiming? (optional)" value={amount} onChange={setAmount} prefix="UGX" keyboard="number-pad" />
          {amount.trim() !== '' && Number(amount.replace(/\D/g, '')) > 0 && <Text style={type.small}>{ugx(Number(amount.replace(/\D/g, '')))}</Text>}
          <Note icon="shield">Your claim is sent with a reference made on your phone, so sending it twice never makes two claims.</Note>
        </>
      )}
      {error && <ErrorText>{error}</ErrorText>}
    </Screen>
  );
}

const s = StyleSheet.create({
  choice: { flexDirection: 'row', alignItems: 'center', gap: 12, backgroundColor: colors.surface, borderRadius: 14, borderWidth: 1,
    borderColor: colors.border, padding: 14 },
  choiceOn: { borderColor: colors.primary, backgroundColor: colors.primarySoft },
  choiceTitle: { fontFamily: fonts.extrabold, fontSize: 15, color: colors.ink },
  radio: { width: 22, height: 22, borderRadius: 11, borderWidth: 2, borderColor: colors.border, alignItems: 'center', justifyContent: 'center' },
  radioOn: { borderColor: colors.primary },
  radioDot: { width: 10, height: 10, borderRadius: 5, backgroundColor: colors.primary },
  chips: { flexDirection: 'row', flexWrap: 'wrap', gap: 8 },
  chip: { borderRadius: 999, borderWidth: 1, borderColor: colors.border, backgroundColor: colors.surface, paddingHorizontal: 14, paddingVertical: 9 },
  chipOn: { backgroundColor: colors.primary, borderColor: colors.primary },
  chipText: { fontFamily: fonts.bold, fontSize: 13, color: colors.ink },
  deadline: { fontFamily: fonts.extrabold, fontSize: 20, color: colors.ink },
  area: { minHeight: 140, backgroundColor: colors.surface, borderRadius: 12, borderWidth: 1, borderColor: colors.border, padding: 12,
    fontFamily: fonts.regular, fontSize: 16, color: colors.ink },
});
