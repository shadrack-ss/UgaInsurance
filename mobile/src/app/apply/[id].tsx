import { router, useLocalSearchParams } from 'expo-router';
import { useEffect, useMemo, useState } from 'react';
import { ActivityIndicator, Image, Pressable, StyleSheet, Text, View } from 'react-native';
import { ApiError } from '../../api';
import { Application, apply, Beneficiary, Doc, Field as FieldT, fileUrl, Form, RELATIONSHIPS, upload } from '../../apply';
import { Answer, pickDocument, Step, takePhoto } from '../../components/apply';
import { Icon } from '../../components/Icon';
import { Body, Button, Field, Note, Screen, TextLink } from '../../components/ui';
import { colors, fonts, type } from '../../theme';

type StepKey = 'details' | 'beneficiaries' | 'documents' | 'check';
const STEP_LABEL: Record<StepKey, string> = {
  details: 'Your details', beneficiaries: 'Who receives the payout', documents: 'Photos and documents', check: 'Check and send',
};

/**
 * Figma 09 · Application form, 09b/09c · Beneficiaries, 10 · Photos with GPS. A draft is saved on
 * every Next and on Save draft, so the client can continue later (FR-P-08).
 */
export default function ApplicationForm() {
  const { id } = useLocalSearchParams<{ id: string }>();
  const [app, setApp] = useState<Application | null>(null);
  const [form, setForm] = useState<Form | null>(null);
  const [answers, setAnswers] = useState<Record<string, unknown>>({});
  const [people, setPeople] = useState<Beneficiary[]>([]);
  const [step, setStep] = useState(0);
  const [busy, setBusy] = useState<string | null>(null);
  const [error, setError] = useState<{ message: string; field?: string } | null>(null);
  const [declared, setDeclared] = useState(false);

  useEffect(() => {
    let live = true;
    apply.get(id).then(async (a) => {
      if (a.status !== 'draft') return router.replace(`/apply/status/${a.id}`);
      const f = await apply.form(a.productId);
      if (!live) return;
      setApp(a);
      setForm(f);
      setAnswers(a.answers);
      setPeople(a.beneficiaries);
    }).catch((e: ApiError) => live && setError({ message: e.message }));
    return () => { live = false; };
  }, [id]);

  const steps = useMemo<StepKey[]>(() => {
    if (!form) return [];
    const out: StepKey[] = ['details'];
    if (form.beneficiaries !== 'none') out.push('beneficiaries');
    if (form.fields.some((f) => f.type === 'photo' || f.type === 'document')) out.push('documents');
    out.push('check');
    return out;
  }, [form]);

  if (!app || !form) {
    return (
      <Screen title="Apply">
        {error ? <Note tone="error" icon="info">{error.message}</Note> : <ActivityIndicator color={colors.primary} accessibilityLabel="Loading" />}
      </Screen>
    );
  }

  const key = steps[step];
  const detailFields = form.fields.filter((f) => f.type !== 'photo' && f.type !== 'document');
  const uploadFields = form.fields.filter((f) => f.type === 'photo' || f.type === 'document');

  async function saveStep(): Promise<boolean> {
    setError(null);
    try {
      if (key === 'details') {
        const changed: Record<string, unknown> = {};
        for (const f of detailFields) {
          const v = answers[f.key];
          if (f.type === 'national_id' && typeof v === 'string' && v.includes('•')) continue;   // already saved, shown masked
          if (v !== app!.answers[f.key]) changed[f.key] = v === '' ? null : v;
        }
        if (Object.keys(changed).length) setApp(await apply.save(app!.id, changed));
      }
      if (key === 'beneficiaries') {
        setApp(await apply.beneficiaries(app!.id, people.map((p) => ({ ...p, sharePercent: Number(p.sharePercent) || 0 }))));
      }
      return true;
    } catch (e) {
      const err = e as ApiError;
      setError({ message: err.message, field: err.field });
      return false;
    }
  }

  async function next() {
    setBusy('next');
    const ok = await saveStep();
    if (ok && steps[step + 1] === 'check') setApp(await apply.get(app!.id));   // the latest "still needed" list
    setBusy(null);
    if (ok) setStep(Math.min(step + 1, steps.length - 1));
  }

  async function saveDraft() {
    setBusy('save');
    const ok = await saveStep();
    setBusy(null);
    if (ok) router.replace('/policies');
  }

  async function submit() {
    setBusy('submit');
    setError(null);
    try {
      const a = await apply.submit(app!.id, declared);
      router.replace(`/apply/status/${a.id}?sent=1`);
    } catch (e) {
      setError({ message: (e as ApiError).message });
    } finally {
      setBusy(null);
    }
  }

  async function add(field: FieldT) {
    setError(null);
    const picked = field.type === 'photo' ? await takePhoto() : await pickDocument();
    if (picked === 'no_location') {
      return setError({ message: 'Allow location so the photo shows where it was taken. It is used for nothing else.' });
    }
    if (!picked) return;
    setBusy(field.key);
    try {
      await upload(app!.id, picked, field.key);
      setApp(await apply.get(app!.id));
    } catch (e) {
      setError({ message: (e as ApiError).message, field: field.key });
    } finally {
      setBusy(null);
    }
  }

  async function remove(doc: Doc) {
    setApp(await apply.removeFile(app!.id, doc.id));
  }

  const total = people.reduce((n, p) => n + (Number(p.sharePercent) || 0), 0);
  const last = key === 'check';

  return (
    <Screen title={`Apply · ${app.productTitle}`} onBack={() => (step > 0 ? setStep(step - 1) : router.back())}
      actions={last ? (
        <Button label="Send application" onPress={submit} busy={busy === 'submit'} disabled={!declared || app.missing.length > 0} />
      ) : (
        <View style={{ flexDirection: 'row', gap: 12 }}>
          <View style={{ flex: 1 }}><Button label="Save draft" variant="secondary" onPress={saveDraft} busy={busy === 'save'} /></View>
          <View style={{ flex: 1 }}><Button label="Next" onPress={next} busy={busy === 'next'} /></View>
        </View>
      )}>
      <Step number={step + 1} total={steps.length} label={STEP_LABEL[key]} />
      {error && !error.field && <Note tone="error" icon="info">{error.message}</Note>}

      {key === 'details' && detailFields.map((f) => (
        <Answer key={f.key} field={f} value={answers[f.key]} onChange={(v) => setAnswers({ ...answers, [f.key]: v })}
          error={error?.field === f.key ? error.message : undefined} />
      ))}

      {key === 'beneficiaries' && (
        <View style={{ gap: 14 }}>
          <Body>
            Name who should receive the payout{form.beneficiaries === 'offered' ? ' (you can skip this)' : ''}. Shares must total 100%.
            Their names are never sent by SMS.
          </Body>
          {people.map((p, i) => (
            <View key={i} style={s.person}>
              <View style={{ flexDirection: 'row', justifyContent: 'space-between' }}>
                <Text style={type.label}>Person {i + 1}</Text>
                <Pressable onPress={() => setPeople(people.filter((_, j) => j !== i))} accessibilityRole="button"
                  accessibilityLabel={`Remove person ${i + 1}`}><Text style={type.link}>Remove</Text></Pressable>
              </View>
              <Field label="First name" value={p.firstName} onChange={(v) => setPeople(people.map((x, j) => j === i ? { ...x, firstName: v } : x))} />
              <Field label="Middle name (optional)" value={p.middleName ?? ''} onChange={(v) => setPeople(people.map((x, j) => j === i ? { ...x, middleName: v } : x))} />
              <Field label="Surname" value={p.surname} onChange={(v) => setPeople(people.map((x, j) => j === i ? { ...x, surname: v } : x))} />
              <Text style={type.label}>Relationship</Text>
              <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: 8 }}>
                {RELATIONSHIPS.map((r) => (
                  <Pressable key={r} onPress={() => setPeople(people.map((x, j) => j === i ? { ...x, relationship: r } : x))}
                    style={[s.chip, p.relationship === r && s.chipOn]} accessibilityRole="radio" accessibilityState={{ checked: p.relationship === r }}>
                    <Text style={[s.chipText, p.relationship === r && { color: colors.onPrimary }]}>{r[0].toUpperCase() + r.slice(1)}</Text>
                  </Pressable>
                ))}
              </View>
              <Field label="Share (%)" keyboard="number-pad" value={String(p.sharePercent || '')} maxLength={3}
                onChange={(v) => setPeople(people.map((x, j) => j === i ? { ...x, sharePercent: Number(v.replace(/\D/g, '')) } : x))} />
              <Field label="Phone (optional)" keyboard="phone-pad" value={p.phone ?? ''} placeholder="0772 123 456"
                onChange={(v) => setPeople(people.map((x, j) => j === i ? { ...x, phone: v } : x))} />
            </View>
          ))}
          <Button label={people.length ? 'Add another person' : 'Add a person'} variant="secondary"
            onPress={() => setPeople([...people, { firstName: '', surname: '', relationship: '', sharePercent: people.length ? 0 : 100 }])} />
          {people.length > 0 && (
            <View style={[s.total, total !== 100 && { backgroundColor: colors.dangerSoft }]} accessibilityLiveRegion="polite">
              <Icon name={total === 100 ? 'check' : 'info'} size={16} color={total === 100 ? colors.primary : colors.danger} />
              <Text style={[type.label, { color: total === 100 ? colors.primary : colors.danger }]}>
                {total === 100 ? 'Shares total 100%' : `Shares total ${total}%. They must total 100%.`}
              </Text>
            </View>
          )}
          {error?.field?.startsWith('beneficiaries') && <Note tone="error" icon="info">{error.message}</Note>}
        </View>
      )}

      {key === 'documents' && (
        <View style={{ gap: 14 }}>
          <Body>Take photos in the app: each one is stamped with the time and place.</Body>
          {uploadFields.map((f) => {
            const docs = app.documents.filter((d) => d.fieldKey === f.key);
            return (
              <View key={f.key} style={s.upload}>
                <View style={{ flexDirection: 'row', alignItems: 'center', gap: 12 }}>
                  <View style={[s.uploadIcon, docs.length > 0 && { backgroundColor: colors.primarySoft }]}>
                    <Icon name={docs.length ? 'check' : f.type === 'photo' ? 'eye' : 'doc'} size={20} color={colors.primary} />
                  </View>
                  <View style={{ flex: 1 }}>
                    <Text style={type.label}>{f.label}{f.required ? '' : ' (optional)'}</Text>
                    <Text style={type.small}>{docs.length ? `${docs.length} added` : f.help ?? (f.type === 'photo' ? 'Take a photo' : 'Add a PDF or photo')}</Text>
                  </View>
                  <Pressable onPress={() => add(f)} accessibilityRole="button" accessibilityLabel={`${f.type === 'photo' ? 'Take photo' : 'Add file'}: ${f.label}`}>
                    {busy === f.key ? <ActivityIndicator color={colors.primary} /> : <Text style={type.link}>{f.type === 'photo' ? 'Take photo' : 'Add'}</Text>}
                  </Pressable>
                </View>
                {docs.map((d) => (
                  <View key={d.id} style={s.doc}>
                    {d.contentType.startsWith('image/') ? (
                      <Image source={{ uri: fileUrl(d) }} style={s.thumb} accessibilityLabel={f.label} />
                    ) : <Icon name="doc" size={22} />}
                    <Text style={[type.small, { flex: 1 }]}>
                      {d.lat !== null ? `${d.lat.toFixed(4)}, ${d.lng!.toFixed(4)} · ${new Date(d.takenAt!).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })}` : 'Added'}
                    </Text>
                    <Pressable onPress={() => remove(d)} accessibilityRole="button" accessibilityLabel={`Remove ${f.label}`}>
                      <Icon name="close" size={18} color={colors.textMuted} />
                    </Pressable>
                  </View>
                ))}
                {error?.field === f.key && <Text style={[type.small, { color: colors.danger }]}>{error.message}</Text>}
              </View>
            );
          })}
          <View style={{ flexDirection: 'row', gap: 8, alignItems: 'center' }}>
            <Icon name="info" size={16} color={colors.textMuted} />
            <Text style={[type.small, { flex: 1 }]}>Location is used only to confirm where the photo was taken.</Text>
          </View>
        </View>
      )}

      {key === 'check' && (
        <View style={{ gap: 14 }}>
          {app.missing.length > 0 ? (
            <Note tone="error" icon="info">Still needed: {app.missing.join(', ')}. Go back to add them.</Note>
          ) : <Note icon="check">Everything needed is here.</Note>}
          {app.beneficiaries.length > 0 && (
            <Body>Payout to: {app.beneficiaries.map((b) => `${b.firstName} ${b.surname} (${b.sharePercent}%)`).join(', ')}</Body>
          )}
          <Pressable onPress={() => setDeclared(!declared)} style={s.declare} accessibilityRole="checkbox" accessibilityState={{ checked: declared }}>
            <View style={[s.box, declared && s.boxOn]}>{declared && <Icon name="check" size={14} color={colors.onPrimary} />}</View>
            <Text style={[type.body, { flex: 1 }]}>
              My answers are true and complete. I understand that a false answer can cancel my cover.
            </Text>
          </Pressable>
          <TextLink label="Save and finish later" onPress={() => router.replace('/policies')} />
        </View>
      )}
    </Screen>
  );
}

const s = StyleSheet.create({
  person: { backgroundColor: colors.surface, borderRadius: 16, borderWidth: 1, borderColor: colors.border, padding: 14, gap: 10 },
  chip: { borderRadius: 999, borderWidth: 1, borderColor: colors.border, backgroundColor: colors.surface, paddingHorizontal: 12, paddingVertical: 7 },
  chipOn: { backgroundColor: colors.primary, borderColor: colors.primary },
  chipText: { fontFamily: fonts.bold, fontSize: 13, color: colors.ink },
  total: { flexDirection: 'row', gap: 8, alignItems: 'center', alignSelf: 'flex-start', backgroundColor: colors.primarySoft,
    borderRadius: 999, paddingHorizontal: 12, paddingVertical: 6 },
  upload: { backgroundColor: colors.surface, borderRadius: 16, borderWidth: 1, borderColor: colors.border, padding: 14, gap: 10 },
  uploadIcon: { width: 40, height: 40, borderRadius: 10, backgroundColor: colors.bg, alignItems: 'center', justifyContent: 'center' },
  doc: { flexDirection: 'row', alignItems: 'center', gap: 10 },
  thumb: { width: 56, height: 42, borderRadius: 6, backgroundColor: colors.bg },
  declare: { flexDirection: 'row', gap: 12, alignItems: 'flex-start', padding: 14, borderRadius: 12, borderWidth: 1,
    borderColor: colors.border, backgroundColor: colors.surface },
  box: { width: 22, height: 22, borderRadius: 6, borderWidth: 1.5, borderColor: colors.border, alignItems: 'center', justifyContent: 'center' },
  boxOn: { backgroundColor: colors.primary, borderColor: colors.primary },
});
