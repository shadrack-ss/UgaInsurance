import { router } from 'expo-router';
import { useCallback, useState } from 'react';
import { Pressable, StyleSheet, Text, TextInput, View } from 'react-native';
import { useFocusEffect } from 'expo-router';
import { ApiError } from '../api';
import { longDate } from '../apply';
import { Eyebrow } from '../components/pay';
import { Body, Button, Card, ErrorText, Note, Screen } from '../components/ui';
import { REQUEST_LABEL, ComplaintView, DataRequestView, rights } from '../rights';
import { colors, fonts, type } from '../theme';

type Mode = null | 'complaint' | 'copy' | 'correction' | 'deletion';

/**
 * Complaints and my data (FR-S-14, FR-A-05): make a complaint, or ask for a copy, a correction or a deletion of
 * your data, and read the answers. Each shows the date we promised to answer by. A complaint answer ends with
 * how to take it to the regulator; a request ends with a letter saying what was done.
 */
export default function Rights() {
  const [complaints, setComplaints] = useState<ComplaintView[]>([]);
  const [requests, setRequests] = useState<DataRequestView[]>([]);
  const [mode, setMode] = useState<Mode>(null);
  const [text, setText] = useState('');
  const [health, setHealth] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const load = useCallback(() => {
    Promise.all([rights.complaints(), rights.requests()]).then(([c, r]) => { setComplaints(c); setRequests(r); })
      .catch((e: ApiError) => setError(e.message));
  }, []);
  useFocusEffect(load);

  async function send() {
    setBusy(true);
    setError(null);
    try {
      if (mode === 'complaint') await rights.complain(text);
      else await rights.request(mode!, text, health);
      setMode(null); setText(''); setHealth(false);
      load();
    } catch (e) {
      setError((e as ApiError).message);
    } finally {
      setBusy(false);
    }
  }

  const needsText = mode === 'complaint' || mode === 'correction';
  const ready = mode === 'complaint' ? text.trim().length >= 20 : mode === 'correction' ? text.trim().length >= 10 : true;

  if (mode) {
    return (
      <Screen title={mode === 'complaint' ? 'Make a complaint' : REQUEST_LABEL[mode]} onBack={() => { setMode(null); setError(null); }}
        actions={<Button label="Send" busy={busy} disabled={!ready} onPress={send} />}>
        {mode === 'copy' && <Body>We will send a link to your phone by SMS. It shows everything we hold about you, including health answers, and works for 24 hours.</Body>}
        {mode === 'deletion' && <Body>We delete what we are allowed to. We must keep records of policies, claims and payments. You will get a letter saying what we deleted and what we kept, and why.</Body>}
        {needsText && (
          <>
            <Text style={type.label}>{mode === 'complaint' ? 'What went wrong?' : 'What is wrong, and what should it say?'}</Text>
            <TextInput value={text} onChangeText={setText} multiline maxLength={mode === 'complaint' ? 2000 : 1000} style={s.area}
              accessibilityLabel="Your words" textAlignVertical="top" placeholderTextColor={colors.textMuted}
              placeholder={mode === 'complaint' ? 'Tell us in your own words.' : 'For example: my surname is spelled with one v.'} />
          </>
        )}
        {mode === 'correction' && (
          <Pressable style={s.check} onPress={() => setHealth(!health)} accessibilityRole="checkbox" accessibilityState={{ checked: health }}>
            <View style={[s.box, health && s.boxOn]} />
            <Text style={[type.body, { flex: 1 }]}>This is about my health information. Only an officer who may see health answers will read it.</Text>
          </Pressable>
        )}
        {error && <ErrorText>{error}</ErrorText>}
      </Screen>
    );
  }

  return (
    <Screen title="Complaints and my data" onBack={() => router.back()}>
      <Button label="Make a complaint" onPress={() => { setMode('complaint'); setError(null); }} />
      <Eyebrow>ABOUT MY DATA</Eyebrow>
      {(['copy', 'correction', 'deletion'] as const).map((t) => (
        <Button key={t} label={REQUEST_LABEL[t]} variant="secondary" onPress={() => { setMode(t); setError(null); }} />
      ))}
      {error && <ErrorText>{error}</ErrorText>}

      {complaints.length > 0 && <Eyebrow>MY COMPLAINTS</Eyebrow>}
      {complaints.map((c) => (
        <Card key={c.id} style={{ gap: 6 }}>
          <Text style={s.title}>{c.ref} · {c.stage}</Text>
          <Text style={type.small}>{c.response ? `Answered ${c.respondedAt ? longDate(c.respondedAt) : ''}` : `We will answer by ${longDate(c.replyBy)}`}</Text>
          <Body>{c.body}</Body>
          {c.response && <Note icon="info">{c.response}</Note>}
          {c.response && <Text style={type.small}>{c.ifNotSatisfied}</Text>}
        </Card>
      ))}
      {requests.length > 0 && <Eyebrow>MY REQUESTS</Eyebrow>}
      {requests.map((r) => (
        <Card key={r.id} style={{ gap: 6 }}>
          <Text style={s.title}>{REQUEST_LABEL[r.type]} · {r.stage}</Text>
          <Text style={type.small}>{r.letter ? 'Our letter:' : `We will answer by ${longDate(r.dueAt)}`}</Text>
          {r.letter && <Body>{r.letter}</Body>}
        </Card>
      ))}
    </Screen>
  );
}

const s = StyleSheet.create({
  title: { fontFamily: fonts.extrabold, fontSize: 15, color: colors.ink },
  area: { minHeight: 140, backgroundColor: colors.surface, borderRadius: 12, borderWidth: 1, borderColor: colors.border, padding: 12,
    fontFamily: fonts.regular, fontSize: 16, color: colors.ink },
  check: { flexDirection: 'row', gap: 12, alignItems: 'flex-start' },
  box: { width: 22, height: 22, borderRadius: 6, borderWidth: 2, borderColor: colors.border },
  boxOn: { backgroundColor: colors.primary, borderColor: colors.primary },
});
