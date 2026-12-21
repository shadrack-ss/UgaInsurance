import { router, useFocusEffect, useLocalSearchParams } from 'expo-router';
import { useCallback, useState } from 'react';
import { ActivityIndicator, Linking, Pressable, StyleSheet, Text, TextInput, View } from 'react-native';
import { ApiError } from '../../api';
import { longDate, ugx } from '../../apply';
import { Claim, ChecklistLine, claimFileUrl, claims, uploadClaimFile } from '../../claims';
import { pickDocument, takePhoto } from '../../components/apply';
import { Icon } from '../../components/Icon';
import { tones } from '../../components/learn';
import { Eyebrow, Row } from '../../components/pay';
import { Body, Button, Card, ErrorText, Note, Screen } from '../../components/ui';
import { colors, fonts, type } from '../../theme';

/**
 * Where a claim stands (FR-C-04): the stages, the written reason for a delay or a decline with the
 * policy clause (FR-C-05), the documents asked for (FR-C-10), the amount and excess when approved
 * (FR-C-07), the beneficiaries, and messages with the officer (FR-C-06).
 */
export default function ClaimScreen() {
  const { id, sent } = useLocalSearchParams<{ id: string; sent?: string }>();
  const [claim, setClaim] = useState<Claim | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [note, setNote] = useState('');
  const [text, setText] = useState('');
  const [why, setWhy] = useState('');
  const [asking, setAsking] = useState(false);

  const load = useCallback(() => {
    claims.get(id).then(setClaim).catch((e: ApiError) => setError(e.message));
  }, [id]);
  useFocusEffect(load);

  if (!claim) {
    return <Screen title="Claim" onBack={() => router.replace('/claims')}>
      {error ? <Note tone="error" icon="info">{error}</Note> : <ActivityIndicator color={colors.primary} />}
    </Screen>;
  }
  const c = claim;

  async function add(line: ChecklistLine | null) {
    setError(null);
    try {
      let picked;
      if (line?.photo) {
        const shot = await takePhoto();
        if (shot === 'no_location') { setError('Allow location so the photo can show where it was taken.'); return; }
        picked = shot;
      } else {
        picked = await pickDocument();
      }
      if (!picked) return;
      setBusy(true);
      setClaim(await uploadClaimFile(c.id, picked, line));
    } catch (e) {
      setError((e as ApiError).message);
    } finally {
      setBusy(false);
    }
  }

  async function review() {
    setBusy(true);
    setError(null);
    try {
      setClaim(await claims.requestReview(c.id, why.trim()));
      setAsking(false);
    } catch (e) {
      setError((e as ApiError).message);
    } finally {
      setBusy(false);
    }
  }

  async function documentsSent() {
    setBusy(true);
    setError(null);
    try {
      setClaim(await claims.documentsSent(c.id, note));
      setNote('');
    } catch (e) {
      setError((e as ApiError).message);
    } finally {
      setBusy(false);
    }
  }

  async function send() {
    setBusy(true);
    setError(null);
    try {
      setClaim(await claims.message(c.id, text));
      setText('');
    } catch (e) {
      setError((e as ApiError).message);
    } finally {
      setBusy(false);
    }
  }

  const d = c.decision;
  const needDocs = c.status === 'documents_requested' && c.docsRequest;

  return (
    <Screen title="Your claim" onBack={() => router.replace('/claims')}
      actions={needDocs ? <Button label="I have added the documents" onPress={documentsSent} busy={busy} /> : undefined}>
      {sent === '1' && <Note icon="check">We received your claim. An officer will look at it soon, and we will text you when something changes.</Note>}
      <Text style={s.eyebrow}>{c.typeLabel.toUpperCase()} · {c.claimNo}</Text>
      <View style={{ flexDirection: 'row', alignItems: 'center', gap: 8 }}>
        <View style={s.badge}><Text style={s.badgeText}>{c.stage}</Text></View>
        {c.late && <View style={[s.badge, { backgroundColor: '#fbeedf' }]}><Text style={[s.badgeText, { color: colors.accent }]}>Reported late</Text></View>}
      </View>

      <View style={s.stages}>
        {c.stages.map((st, i) => (
          <View key={st.key} style={{ flex: 1, alignItems: 'center', gap: 6 }}>
            <View style={[s.bar, st.state === 'done' && { backgroundColor: colors.primary }, st.state === 'current' && { backgroundColor: colors.accent },
              st.state === 'stopped' && { backgroundColor: colors.danger }]} />
            <Text style={[s.stageLabel, st.state === 'current' && { color: colors.ink }]} accessibilityLabel={`${st.label}, ${st.state}`}>{st.label}</Text>
          </View>
        ))}
      </View>

      {c.delayReason && <Note icon="clock">{c.delayReason}</Note>}

      {d?.outcome === 'declined' && (
        <Card style={{ gap: 8, borderColor: colors.danger }}>
          <Eyebrow color={colors.danger}>DECISION: NOT PAID</Eyebrow>
          <Body>{d.reason}</Body>
          <Row label="Policy clause" value={d.clause ?? ''} />
          <Text style={type.small}>{d.howToComplain}</Text>
          {c.reviewUntil && !asking && (
            <Button label="Ask for a review" onPress={() => setAsking(true)} />
          )}
          {c.reviewUntil && <Text style={type.small}>You can ask for another officer to look again until {longDate(c.reviewUntil)}.</Text>}
          {asking && (
            <>
              <TextInput value={why} onChangeText={setWhy} multiline maxLength={1000} style={s.reviewBox} textAlignVertical="top"
                accessibilityLabel="What should be looked at again" placeholder="Tell us what you want looked at again."
                placeholderTextColor={colors.textMuted} />
              <Button label="Send for review" busy={busy} disabled={why.trim().length < 10} onPress={review} />
            </>
          )}
        </Card>
      )}
      {c.reviewRequested && c.status !== 'declined' && <Note icon="info">You asked for a review. A different officer is looking at your claim again.</Note>}
      {(d?.outcome === 'approved' || d?.outcome === 'paid') && (
        <Card style={{ gap: 8 }}>
          <Eyebrow color={tones.covered.dot}>{d.outcome === 'paid' ? 'PAID' : 'APPROVED'}</Eyebrow>
          {d.assessedLossUgx != null && <Row label="Loss we assessed" value={ugx(d.assessedLossUgx)} />}
          {d.excessUgx != null && d.excessUgx > 0 && <Row label="Your excess" value={`– ${ugx(d.excessUgx)}`} />}
          <Row label={d.outcome === 'paid' ? 'We paid' : 'We will pay'} value={ugx(d.amountApprovedUgx ?? 0)} strong />
          {c.beneficiaries.length > 0 && <Text style={type.small}>Paid to: {c.beneficiaries.map((b) => `${b.firstName} ${b.surname} (${b.sharePercent}%)`).join(', ')}</Text>}
        </Card>
      )}

      {needDocs && (
        <Card style={{ gap: 8, borderColor: colors.accent }}>
          <Eyebrow color={colors.accent}>YOUR INSURER NEEDS MORE</Eyebrow>
          <Body>{c.docsRequest!.note}</Body>
          {c.docsRequest!.dueAt && <Text style={type.small}>Please send it by {longDate(c.docsRequest!.dueAt)}. Our clock stops until you reply.</Text>}
          <Pressable style={s.add} onPress={() => add(null)} accessibilityRole="button" accessibilityLabel="Add a document">
            <Icon name="doc" size={18} color={colors.primary} /><Text style={s.addText}>Add a document or photo</Text>
          </Pressable>
          <TextInput value={note} onChangeText={setNote} placeholder="Add a note (optional)" placeholderTextColor={colors.textMuted}
            style={s.input} accessibilityLabel="Note to the officer" multiline />
        </Card>
      )}

      {c.checklist.length > 0 && (
        <>
          <Eyebrow>DOCUMENTS</Eyebrow>
          <Card style={{ gap: 12 }}>
            {c.checklist.map((l) => (
              <View key={l.key} style={{ flexDirection: 'row', gap: 10, alignItems: 'center' }}>
                <View style={[s.tick, l.provided && { backgroundColor: tones.covered.dot, borderColor: tones.covered.dot }]}>
                  {l.provided && <Icon name="check" size={12} color={colors.onPrimary} />}
                </View>
                <Text style={[type.body, { flex: 1 }]}>{l.label}{l.required ? '' : ' (if you have it)'}</Text>
                {c.canAddFiles && !l.provided && (
                  <Pressable onPress={() => add(l)} hitSlop={8} accessibilityRole="button" accessibilityLabel={`Add: ${l.label}`}>
                    <Text style={s.link}>{l.photo ? 'Take photo' : 'Add'}</Text>
                  </Pressable>
                )}
              </View>
            ))}
            {c.canAddFiles && (
              <Pressable style={s.add} onPress={() => add(null)} accessibilityRole="button" accessibilityLabel="Add another document">
                <Icon name="doc" size={18} color={colors.primary} /><Text style={s.addText}>Add another document</Text>
              </Pressable>
            )}
            {busy && <ActivityIndicator color={colors.primary} />}
          </Card>
        </>
      )}
      {c.documents.length > 0 && (
        <>
          <Eyebrow>WHAT YOU HAVE SENT</Eyebrow>
          {c.documents.map((x) => (
            <Pressable key={x.id} style={s.file} onPress={() => Linking.openURL(claimFileUrl(x))} accessibilityRole="link"
              accessibilityLabel={`${x.kind.replace(/_/g, ' ')}, added ${longDate(x.createdAt)}`}>
              <Icon name="doc" size={18} />
              <View style={{ flex: 1 }}>
                <Text style={type.label}>{x.kind.replace(/_/g, ' ')}{x.addedBy === 'staff' ? ' (from your insurer)' : ''}</Text>
                <Text style={type.small}>{longDate(x.createdAt)}</Text>
              </View>
            </Pressable>
          ))}
        </>
      )}

      <Eyebrow>YOUR CLAIM</Eyebrow>
      <Card style={{ gap: 10 }}>
        <Row label="Policy" value={`${c.productTitle} · ${c.policyNumber}`} />
        <Row label="It happened" value={longDate(c.incidentAt)} />
        <Row label="Report by" value={longDate(c.deadline)} />
        {c.amountClaimedUgx != null && <Row label="You claimed" value={ugx(c.amountClaimedUgx)} />}
        <Text style={type.body}>{c.description}</Text>
      </Card>

      <Eyebrow>MESSAGES</Eyebrow>
      {c.messages.length === 0 && <Text style={type.small}>No messages yet. Write to your claims officer if you have a question.</Text>}
      {c.messages.map((m) => (
        <View key={m.id} style={[s.msg, m.mine && s.msgMine]}>
          <Text style={s.msgFrom}>{m.mine ? 'You' : m.senderName} · {longDate(m.sentAt)}</Text>
          <Text style={type.body}>{m.body}</Text>
        </View>
      ))}
      {c.canMessage && (
        <View style={{ gap: 8 }}>
          <TextInput value={text} onChangeText={setText} placeholder="Write a message" placeholderTextColor={colors.textMuted}
            style={s.input} accessibilityLabel="Write a message" multiline maxLength={2000} />
          <Button label="Send message" variant="secondary" onPress={send} disabled={!text.trim()} busy={busy} />
        </View>
      )}
      {error && <ErrorText>{error}</ErrorText>}
    </Screen>
  );
}

const s = StyleSheet.create({
  reviewBox: { minHeight: 90, backgroundColor: colors.surface, borderRadius: 12, borderWidth: 1, borderColor: colors.border, padding: 12,
    fontFamily: fonts.regular, fontSize: 15, color: colors.ink },
  eyebrow: { fontFamily: fonts.extrabold, fontSize: 12, letterSpacing: 1, color: colors.accent },
  badge: { borderRadius: 999, paddingHorizontal: 10, paddingVertical: 4, backgroundColor: colors.primarySoft },
  badgeText: { fontFamily: fonts.bold, fontSize: 12, color: colors.primary },
  stages: { flexDirection: 'row', gap: 6 },
  bar: { height: 6, alignSelf: 'stretch', borderRadius: 3, backgroundColor: colors.border },
  stageLabel: { fontFamily: fonts.bold, fontSize: 11, color: colors.textMuted, textAlign: 'center' },
  tick: { width: 22, height: 22, borderRadius: 11, borderWidth: 1, borderColor: colors.border, alignItems: 'center', justifyContent: 'center' },
  link: { fontFamily: fonts.bold, fontSize: 14, color: colors.primary },
  add: { flexDirection: 'row', alignItems: 'center', gap: 8, paddingVertical: 8 },
  addText: { fontFamily: fonts.bold, fontSize: 14, color: colors.primary },
  file: { flexDirection: 'row', alignItems: 'center', gap: 10, backgroundColor: colors.surface, borderRadius: 12, borderWidth: 1,
    borderColor: colors.border, padding: 12 },
  input: { minHeight: 56, backgroundColor: colors.surface, borderRadius: 12, borderWidth: 1, borderColor: colors.border, padding: 12,
    fontFamily: fonts.regular, fontSize: 15, color: colors.ink },
  msg: { backgroundColor: colors.surface, borderRadius: 12, borderWidth: 1, borderColor: colors.border, padding: 12, gap: 4, marginRight: 32 },
  msgMine: { backgroundColor: colors.primarySoft, borderColor: colors.primarySoft, marginRight: 0, marginLeft: 32 },
  msgFrom: { fontFamily: fonts.bold, fontSize: 12, color: colors.textMuted },
});
