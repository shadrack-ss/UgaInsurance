import { ReactNode } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import { colors, fonts, type } from '../theme';
import { Icon } from './Icon';

/** A label on the left, its value on the right. */
export function Row({ label, value, strong }: { label: string; value: string; strong?: boolean }) {
  return (
    <View style={s.row}>
      <Text style={[type.body, { flexShrink: 1 }]}>{label}</Text>
      <Text style={[type.label, s.value, strong && { fontFamily: fonts.extrabold }]}>{value}</Text>
    </View>
  );
}

/** A small capitals heading inside a card, e.g. NOT COVERED. */
export function Eyebrow({ children, color = colors.textMuted }: { children: ReactNode; color?: string }) {
  return <Text style={[s.eyebrow, { color }]}>{children}</Text>;
}

export function Bullets({ items, tone }: { items?: string[]; tone: string }) {
  if (!items || items.length === 0) return null;
  return (
    <View style={{ gap: 6 }}>
      {items.map((t, i) => (
        <View key={i} style={{ flexDirection: 'row', gap: 10 }}>
          <View style={[s.dot, { backgroundColor: tone }]} />
          <Text style={[type.body, { flex: 1 }]}>{t}</Text>
        </View>
      ))}
    </View>
  );
}

/** A tick box with its sentence; the whole row is the control. */
export function Tick({ checked, onChange, label }: { checked: boolean; onChange: (v: boolean) => void; label: string }) {
  return (
    <Pressable onPress={() => onChange(!checked)} style={s.tickRow} accessibilityRole="checkbox"
      accessibilityState={{ checked }} accessibilityLabel={label}>
      <View style={[s.box, checked && s.boxOn]}>{checked && <Icon name="check" size={16} color={colors.onPrimary} />}</View>
      <Text style={[type.body, { flex: 1 }]}>{label}</Text>
    </Pressable>
  );
}

/** One choice of several, with a round mark (e.g. MTN MoMo or Airtel Money). */
export function Choice({ selected, onPress, title, detail, badge, badgeColor }: {
  selected: boolean; onPress: () => void; title: string; detail?: string; badge: string; badgeColor: string;
}) {
  return (
    <Pressable onPress={onPress} style={[s.choice, selected && s.choiceOn]} accessibilityRole="radio"
      accessibilityState={{ selected }} accessibilityLabel={detail ? `${title}, ${detail}` : title}>
      <View style={[s.badge, { backgroundColor: badgeColor }]}><Text style={s.badgeText}>{badge}</Text></View>
      <View style={{ flex: 1, gap: 2 }}>
        <Text style={s.choiceTitle}>{title}</Text>
        {detail && <Text style={type.small}>{detail}</Text>}
      </View>
      <View style={[s.radio, selected && s.radioOn]}>{selected && <View style={s.radioDot} />}</View>
    </Pressable>
  );
}

/** Steps of a payment: done, now, still to come (Figma 12b). */
export function Steps({ steps }: { steps: { label: string; state: 'done' | 'current' | 'todo' }[] }) {
  return (
    <View style={{ gap: 12 }}>
      {steps.map((st) => (
        <View key={st.label} style={{ flexDirection: 'row', alignItems: 'center', gap: 12 }}>
          <View style={[s.step, st.state === 'done' && s.stepDone, st.state === 'current' && s.stepNow]}>
            {st.state === 'done' && <Icon name="check" size={12} color={colors.onPrimary} />}
          </View>
          <Text style={[type.body, st.state === 'current' && { fontFamily: fonts.extrabold, color: colors.ink },
            st.state === 'todo' && { color: colors.textMuted }]}>{st.label}</Text>
        </View>
      ))}
    </View>
  );
}

export const providerColors = { mtn: '#f7c600', airtel: '#e4002b' };

const s = StyleSheet.create({
  row: { flexDirection: 'row', justifyContent: 'space-between', gap: 12 },
  value: { fontSize: 14, flexShrink: 1, textAlign: 'right' },
  eyebrow: { fontFamily: fonts.extrabold, fontSize: 12, letterSpacing: 0.8 },
  dot: { width: 8, height: 8, borderRadius: 4, marginTop: 8 },
  tickRow: { flexDirection: 'row', gap: 12, alignItems: 'flex-start', paddingVertical: 4 },
  box: { width: 24, height: 24, borderRadius: 6, borderWidth: 2, borderColor: colors.primary, alignItems: 'center',
    justifyContent: 'center', marginTop: 1 },
  boxOn: { backgroundColor: colors.primary },
  choice: { flexDirection: 'row', alignItems: 'center', gap: 12, backgroundColor: colors.surface, borderRadius: 14,
    borderWidth: 1, borderColor: colors.border, padding: 14 },
  choiceOn: { borderColor: colors.primary, borderWidth: 2, padding: 13 },
  choiceTitle: { fontFamily: fonts.extrabold, fontSize: 15, color: colors.ink },
  badge: { width: 36, height: 36, borderRadius: 10, alignItems: 'center', justifyContent: 'center' },
  badgeText: { fontFamily: fonts.extrabold, fontSize: 16, color: colors.ink },
  radio: { width: 22, height: 22, borderRadius: 11, borderWidth: 2, borderColor: colors.border, alignItems: 'center', justifyContent: 'center' },
  radioOn: { borderColor: colors.primary },
  radioDot: { width: 10, height: 10, borderRadius: 5, backgroundColor: colors.primary },
  step: { width: 20, height: 20, borderRadius: 10, backgroundColor: colors.bg, borderWidth: 1, borderColor: colors.border,
    alignItems: 'center', justifyContent: 'center' },
  stepDone: { backgroundColor: colors.primary, borderColor: colors.primary },
  stepNow: { borderColor: colors.primary, borderWidth: 2 },
});
