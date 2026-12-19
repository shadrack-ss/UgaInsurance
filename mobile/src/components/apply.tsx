import * as DocumentPicker from 'expo-document-picker';
import * as ImagePicker from 'expo-image-picker';
import * as Location from 'expo-location';
import { ReactNode } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import { Field as FieldT, Picked } from '../apply';
import { colors, fonts, type } from '../theme';
import { Icon } from './Icon';
import { Field } from './ui';

/** The "Why we ask" box under a material-fact question (FR-P-03, Figma 09). */
export function WhyWeAsk({ field }: { field: FieldT }) {
  if (!field.materialFact) return null;
  return (
    <View style={s.why}>
      <Icon name="info" size={18} color={colors.accent} />
      <Text style={s.whyText}>{field.whyAsked} {field.warning}</Text>
    </View>
  );
}

/** One answer of the proposal form, by field type. */
export function Answer({ field, value, onChange, error }: {
  field: FieldT; value: unknown; onChange: (v: unknown) => void; error?: string;
}) {
  const label = field.label + (field.required ? '' : ' (optional)');
  let input: ReactNode;
  switch (field.type) {
    case 'boolean':
      input = (
        <View style={{ gap: 6 }}>
          <Text style={type.label}>{label}</Text>
          <View style={{ flexDirection: 'row', gap: 10 }} accessibilityRole="radiogroup">
            {[true, false].map((b) => {
              const on = value === b;
              return (
                <Pressable key={String(b)} onPress={() => onChange(b)} style={[s.choice, on && s.choiceOn]}
                  accessibilityRole="radio" accessibilityState={{ checked: on }} accessibilityLabel={`${field.label}: ${b ? 'Yes' : 'No'}`}>
                  <Text style={[s.choiceText, on && { color: colors.onPrimary }]}>{b ? 'Yes' : 'No'}</Text>
                </Pressable>
              );
            })}
          </View>
        </View>
      );
      break;
    case 'select':
      input = (
        <View style={{ gap: 6 }}>
          <Text style={type.label}>{label}</Text>
          <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: 8 }} accessibilityRole="radiogroup">
            {field.options.map((o) => {
              const on = value === o;
              return (
                <Pressable key={o} onPress={() => onChange(o)} style={[s.chip, on && s.choiceOn]}
                  accessibilityRole="radio" accessibilityState={{ checked: on }}>
                  <Text style={[s.chipText, on && { color: colors.onPrimary }]}>{o}</Text>
                </Pressable>
              );
            })}
          </View>
        </View>
      );
      break;
    default:
      input = (
        <Field label={label} value={value === undefined || value === null ? '' : String(value)} onChange={onChange}
          keyboard={field.type === 'number' ? 'number-pad' : 'default'}
          placeholder={field.type === 'date' ? 'YYYY-MM-DD, e.g. 1994-03-14' : field.help ?? undefined}
          maxLength={field.type === 'national_id' ? 14 : 500} />
      );
  }
  return (
    <View style={{ gap: 8 }}>
      {input}
      {!!field.help && field.type !== 'text' && field.type !== 'national_id' && <Text style={type.small}>{field.help}</Text>}
      {field.type === 'national_id' && !!field.help && <Text style={type.small}>{field.help}</Text>}
      {!!error && <Text style={[type.small, { color: colors.danger }]} accessibilityLiveRegion="assertive">{error}</Text>}
      <WhyWeAsk field={field} />
    </View>
  );
}

/**
 * Takes a photo in the app, stamped with the time and where it was taken (FR-P-02). Location is
 * asked for only here and used only to confirm where the photo was taken.
 */
export async function takePhoto(): Promise<Picked | 'no_location' | null> {
  const camera = await ImagePicker.requestCameraPermissionsAsync();
  if (!camera.granted) return null;
  const where = await Location.requestForegroundPermissionsAsync();
  if (!where.granted) return 'no_location';
  const shot = await ImagePicker.launchCameraAsync({ mediaTypes: ['images'], quality: 0.6, exif: false });
  if (shot.canceled || !shot.assets?.[0]) return null;
  const position = await Location.getCurrentPositionAsync({ accuracy: Location.Accuracy.Balanced });
  const a = shot.assets[0];
  return {
    uri: a.uri, name: 'photo.jpg', type: a.mimeType ?? 'image/jpeg', takenAt: new Date().toISOString(),
    lat: position.coords.latitude, lng: position.coords.longitude,
  };
}

/** Picks a PDF or a picture of a document (ID, medical report). */
export async function pickDocument(): Promise<Picked | null> {
  const r = await DocumentPicker.getDocumentAsync({ type: ['application/pdf', 'image/jpeg', 'image/png'], copyToCacheDirectory: true });
  if (r.canceled || !r.assets?.[0]) return null;
  const a = r.assets[0];
  return { uri: a.uri, name: a.name ?? 'document', type: a.mimeType ?? 'application/octet-stream' };
}

export function Step({ number, total, label }: { number: number; total: number; label: string }) {
  return (
    <View style={{ gap: 8 }}>
      <Text style={s.step}>STEP {number} OF {total} · {label.toUpperCase()}</Text>
      <View style={s.track} accessibilityRole="progressbar" accessibilityValue={{ min: 0, max: total, now: number }}>
        <View style={[s.fill, { width: `${(number / total) * 100}%` }]} />
      </View>
    </View>
  );
}

const s = StyleSheet.create({
  why: { flexDirection: 'row', gap: 10, backgroundColor: '#fbeedf', borderRadius: 12, padding: 12, alignItems: 'flex-start' },
  whyText: { flex: 1, fontFamily: fonts.semibold, fontSize: 13, lineHeight: 18, color: colors.ink },
  choice: { flex: 1, height: 48, borderRadius: 12, borderWidth: 1, borderColor: colors.border, backgroundColor: colors.surface,
    alignItems: 'center', justifyContent: 'center' },
  choiceOn: { backgroundColor: colors.primary, borderColor: colors.primary },
  choiceText: { fontFamily: fonts.bold, fontSize: 15, color: colors.ink },
  chip: { borderRadius: 999, borderWidth: 1, borderColor: colors.border, backgroundColor: colors.surface, paddingHorizontal: 14,
    paddingVertical: 9 },
  chipText: { fontFamily: fonts.bold, fontSize: 13, color: colors.ink },
  step: { fontFamily: fonts.extrabold, fontSize: 12, letterSpacing: 1, color: colors.accent },
  track: { height: 6, borderRadius: 3, backgroundColor: colors.border, overflow: 'hidden' },
  fill: { height: 6, borderRadius: 3, backgroundColor: colors.primary },
});
