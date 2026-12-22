import { router, useFocusEffect, useLocalSearchParams } from 'expo-router';
import { useCallback, useState } from 'react';
import { ActivityIndicator, Pressable, StyleSheet, Text, View } from 'react-native';
import { ApiError } from '../../../api';
import { Application, apply, FREQUENCY_NAMES, longDate, ugx, upload } from '../../../apply';
import { pickDocument } from '../../../components/apply';
import { Icon } from '../../../components/Icon';
import { RenewalCard } from '../../../components/renewal';
import { tones } from '../../../components/learn';
import { Body, Button, Card, Field, Note, Screen, TextLink, Title } from '../../../components/ui';
import { colors, fonts, type } from '../../../theme';

/**
 * Where an application stands (FR-P-11): Figma 31 sent, 18b under review, 35 one more document
 * needed (FR-P-12), 32/32m/32q the quote with each payment frequency (FR-P-04) and 36 declined
 * with the reason, guideline, when to apply again and how to complain (FR-P-13).
 */
export default function ApplicationStatus() {
  const { id, sent } = useLocalSearchParams<{ id: string; sent?: string }>();
  const [app, setApp] = useState<Application | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [reply, setReply] = useState('');
  const [busy, setBusy] = useState(false);
  const [frequency, setFrequency] = useState<string | null>(null);

  const load = useCallback(() => {
    apply.get(id).then(setApp).catch((e: ApiError) => setError(e.message));
  }, [id]);
  useFocusEffect(load);

  if (!app) {
    return <Screen title="Application">{error ? <Note tone="error" icon="info">{error}</Note> : <ActivityIndicator color={colors.primary} />}</Screen>;
  }

  async function addFile(medical: boolean) {
    const picked = await pickDocument();
    if (!picked) return;
    setBusy(true);
    setError(null);
    try {
      await upload(app!.id, picked, null, medical);
      setApp(await apply.get(app!.id));
    } catch (e) {
      setError((e as ApiError).message);
    } finally {
      setBusy(false);
    }
  }

  async function sendReply() {
    setBusy(true);
    setError(null);
    try {
      setApp(await apply.reply(app!.id, reply));
      setReply('');
    } catch (e) {
      setError((e as ApiError).message);
    } finally {
      setBusy(false);
    }
  }

  const q = app.quote;
  const chosen = q ? (q.frequencyOptions.find((o) => o.frequency === frequency) ?? q.frequencyOptions[0]) : null;
  const sinceRequest = app.infoRequest ? app.documents.filter((d) => d.createdAt > app.infoRequest!.requestedAt) : [];

  return (
    <Screen title={app.renewal ? 'Your renewal' : q && app.status === 'quoted' ? 'Your quote' : 'Your application'} onBack={() => router.replace('/policies')}
      actions={app.status === 'quoted' || app.status === 'confirmed' ? (
        <Button label={app.status === 'confirmed' ? 'Continue signing' : 'Review and sign'} onPress={() => router.push(`/apply/sign/${app.id}`)} />
      ) : app.status === 'signed' ? (
        <Button label="Pay to start cover" onPress={() => router.push(`/apply/sign/${app.id}`)} />
      ) : app.status === 'active' ? (
        <Button label="View my policy" onPress={() => router.push(`/apply/sign/${app.id}`)} />
      ) : app.status === 'info_requested' ? (
        <Button label="Send to the insurer" onPress={sendReply} busy={busy} disabled={!reply.trim() && sinceRequest.length === 0} />
      ) : (
        <Button label="Back to my policies" variant="secondary" onPress={() => router.replace('/policies')} />
      )}>
      <Text style={s.eyebrow}>{app.productTitle.toUpperCase()} · {app.number}</Text>

      {sent === '1' && app.status === 'submitted' && (
        <View style={{ gap: 10, alignItems: 'center' }}>
          <View style={s.tick}><Icon name="check" size={36} color={tones.covered.dot} /></View>
          <Title center>Application sent</Title>
          <Body center>An underwriter will review it. We will tell you by SMS and here in the app when your quote is ready.</Body>
        </View>
      )}

      <View style={s.stages} accessibilityLabel={`Stage: ${app.stage}`}>
        {app.stages.map((st, i) => (
          <View key={st.key} style={s.stage}>
            <View style={[s.dot, st.state === 'done' && s.dotDone, st.state === 'current' && s.dotCurrent]}>
              {st.state === 'done' ? <Icon name="check" size={12} color={colors.onPrimary} /> : <Text style={s.dotText}>{i + 1}</Text>}
            </View>
            <Text style={[s.stageText, st.state === 'current' && { color: colors.primary, fontFamily: fonts.extrabold }]}>{st.label}</Text>
          </View>
        ))}
      </View>

      {app.renewal && !app.decline && <RenewalCard renewal={app.renewal} quote={q} versionId={app.contentVersionId} />}

      {app.status === 'info_requested' && app.infoRequest && (
        <View style={{ gap: 12 }}>
          <Title>One more thing is needed</Title>
          <Card style={{ gap: 6 }}>
            <Text style={type.label}>What the underwriter asks</Text>
            <Body>{app.infoRequest.note}</Body>
            <Text style={type.small}>Please send it by {longDate(app.infoRequest.dueAt)}. Your application waits until then.</Text>
          </Card>
          {sinceRequest.map((d) => (
            <View key={d.id} style={{ flexDirection: 'row', gap: 8, alignItems: 'center' }}>
              <Icon name="check" size={16} color={colors.primary} /><Text style={type.small}>File added</Text>
            </View>
          ))}
          <Button label={busy ? 'Adding…' : 'Add a document or photo'} variant="secondary" onPress={() => addFile(false)} />
          <TextLink label="Add a medical report (kept as health information)" onPress={() => addFile(true)} />
          <Field label="Your reply (optional)" value={reply} onChange={setReply} placeholder="Anything the underwriter should know" />
        </View>
      )}

      {['submitted', 'visit_booked', 'decline_awaiting_approval'].includes(app.status) && sent !== '1' && (
        <Note icon="clock">An underwriter is reviewing your application. We will tell you when your quote is ready.</Note>
      )}

      {q && chosen && (
        <View style={{ gap: 14 }}>
          {app.status === 'quoted' && <Title>Your quote is ready</Title>}
          {app.status === 'expired' && <Note tone="error" icon="info">This quote expired on {longDate(q.validUntil)}. Apply again for a new one.</Note>}
          {q.frequencyOptions.length > 1 && (
            <View style={s.tabs} accessibilityRole="tablist">
              {q.frequencyOptions.map((o) => {
                const on = o.frequency === chosen.frequency;
                return (
                  <Pressable key={o.frequency} onPress={() => setFrequency(o.frequency)} style={[s.tab, on && s.tabOn]}
                    accessibilityRole="tab" accessibilityState={{ selected: on }}>
                    <Text style={[s.tabText, on && { color: colors.ink }]}>{FREQUENCY_NAMES[o.frequency] ?? o.frequency}</Text>
                  </Pressable>
                );
              })}
            </View>
          )}
          <Card style={{ gap: 10 }}>
            <Text style={type.small}>Premium</Text>
            <Text style={s.premium}>{ugx(chosen.instalmentUgx)}</Text>
            <Text style={type.small}>
              {chosen.payments === 1 ? 'a year · one payment' : `${chosen.payments} payments a year · ${ugx(chosen.totalUgx)} in total`}
            </Text>
            <View style={s.rule} />
            <Row label="Sum insured" value={ugx(q.sumInsuredUgx)} />
            <Row label="Your excess" value={q.excessUgx ? `${ugx(q.excessUgx)} per claim` : 'None'} />
            <Row label="Cover starts" value={app.renewal ? longDate(q.coverStart) : 'When payment is confirmed'} />
            <Row label="Quote valid until" value={longDate(q.validUntil)} />
          </Card>
          <Card style={{ gap: 8 }}>
            <Text style={type.label}>What is insured</Text>
            <Body>{q.insuredSummary}</Body>
            <Terms title="Benefits" items={q.terms.benefits} />
            <Terms title="Limits" items={q.terms.limits} />
            <Terms title="Conditions" items={q.terms.conditions} />
            <Terms title="Not covered" items={q.terms.exclusions} />
          </Card>
          {app.beneficiaries.length > 0 && (
            <Card style={{ gap: 4 }}>
              <Text style={type.label}>Who receives the payout</Text>
              {app.beneficiaries.map((b) => (
                <Body key={b.id}>{b.firstName} {b.surname} · {b.relationship} · {b.sharePercent}%</Body>
              ))}
            </Card>
          )}
          {q.issuedBy && (
            <View style={s.approved}>
              <Icon name="check" size={16} color={tones.covered.dot} />
              <Text style={[type.body, { flex: 1, fontSize: 13 }]}>Approved by {q.issuedBy}, {q.issuedByRole}.</Text>
            </View>
          )}
        </View>
      )}

      {app.decline && (
        <View style={{ gap: 12 }}>
          <Title>We can’t offer this cover</Title>
          <Card style={{ gap: 8 }}>
            <Text style={type.label}>Why</Text>
            <Body>{app.decline.reason}</Body>
            <Text style={type.small}>Guideline: {app.decline.guideline}</Text>
            {app.decline.reapplyAfter && <Text style={type.small}>You can apply again from {longDate(app.decline.reapplyAfter)}.</Text>}
          </Card>
          <Note icon="scale">{app.decline.howToComplain}</Note>
        </View>
      )}

      {app.status === 'withdrawn' && <Note icon="info">You withdrew this application.</Note>}
      {error && <Note tone="error" icon="info">{error}</Note>}
      {['submitted', 'info_requested', 'quoted', 'confirmed'].includes(app.status) && (
        <TextLink label="Withdraw this application" onPress={async () => setApp(await apply.withdraw(app.id))} />
      )}
    </Screen>
  );
}

function Row({ label, value }: { label: string; value: string }) {
  return (
    <View style={{ flexDirection: 'row', justifyContent: 'space-between', gap: 12 }}>
      <Text style={type.body}>{label}</Text>
      <Text style={[type.label, { fontSize: 14, flexShrink: 1, textAlign: 'right' }]}>{value}</Text>
    </View>
  );
}

function Terms({ title, items }: { title: string; items?: string[] }) {
  if (!items || items.length === 0) return null;
  return (
    <View style={{ gap: 4 }}>
      <Text style={[type.small, { fontFamily: fonts.extrabold }]}>{title.toUpperCase()}</Text>
      {items.map((t, i) => <Text key={i} style={type.body}>• {t}</Text>)}
    </View>
  );
}

const s = StyleSheet.create({
  eyebrow: { fontFamily: fonts.extrabold, fontSize: 12, letterSpacing: 1, color: colors.accent },
  tick: { width: 72, height: 72, borderRadius: 36, backgroundColor: tones.covered.soft, alignItems: 'center', justifyContent: 'center' },
  stages: { gap: 10, backgroundColor: colors.surface, borderRadius: 16, borderWidth: 1, borderColor: colors.border, padding: 14 },
  stage: { flexDirection: 'row', alignItems: 'center', gap: 12 },
  dot: { width: 24, height: 24, borderRadius: 12, backgroundColor: colors.bg, alignItems: 'center', justifyContent: 'center' },
  dotDone: { backgroundColor: colors.primary },
  dotCurrent: { backgroundColor: colors.surface, borderWidth: 2, borderColor: colors.primary },
  dotText: { fontFamily: fonts.bold, fontSize: 11, color: colors.textMuted },
  stageText: { fontFamily: fonts.bold, fontSize: 14, color: colors.ink },
  tabs: { flexDirection: 'row', backgroundColor: colors.border, borderRadius: 12, padding: 4 },
  tab: { flex: 1, height: 40, borderRadius: 9, alignItems: 'center', justifyContent: 'center' },
  tabOn: { backgroundColor: colors.surface },
  tabText: { fontFamily: fonts.bold, fontSize: 14, color: colors.textMuted },
  premium: { fontFamily: fonts.heading, fontSize: 32, lineHeight: 40, color: colors.ink },
  rule: { height: 1, backgroundColor: colors.border },
  approved: { flexDirection: 'row', gap: 10, backgroundColor: tones.covered.soft, borderRadius: 12, padding: 12, alignItems: 'center' },
});
