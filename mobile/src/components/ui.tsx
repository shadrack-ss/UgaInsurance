import { router } from 'expo-router';
import React, { ReactNode, useRef } from 'react';
import {
  ActivityIndicator, Image, ImageSourcePropType, KeyboardAvoidingView, Platform, Pressable, ScrollView, StyleSheet, Switch, Text, TextInput,
  View, ViewStyle,
} from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { colors, fonts, type } from '../theme';
import { Icon, IconName } from './Icon';

/** A full phone screen: optional app bar with back arrow, scrolling content, actions pinned at the bottom. */
export function Screen({ title, back = true, children, actions, onBack, center, background }: {
  title?: string; back?: boolean; children: ReactNode; actions?: ReactNode; onBack?: () => void;
  /** Centre short content up and down, e.g. the welcome screen. */
  center?: boolean;
  /** A picture behind the whole screen, e.g. the language page. */
  background?: ImageSourcePropType;
}) {
  if (background) {
    return (
      <View style={s.screen}>
        <Image source={background} style={[StyleSheet.absoluteFill, { width: '100%', height: '100%' }]} resizeMode="cover"
          accessibilityIgnoresInvertColors />
        <ScreenBody title={title} back={back} actions={actions} onBack={onBack} center={center} transparent>{children}</ScreenBody>
      </View>
    );
  }
  return <ScreenBody title={title} back={back} actions={actions} onBack={onBack} center={center}>{children}</ScreenBody>;
}

function ScreenBody({ title, back = true, children, actions, onBack, center, transparent }: {
  title?: string; back?: boolean; children: ReactNode; actions?: ReactNode; onBack?: () => void; center?: boolean;
  transparent?: boolean;
}) {
  return (
    <SafeAreaView style={[s.screen, transparent && { backgroundColor: 'transparent' }]} edges={['top', 'bottom']}>
      <KeyboardAvoidingView style={{ flex: 1 }} behavior={Platform.OS === 'ios' ? 'padding' : undefined}>
        {title !== undefined && (
          <View style={s.appBar}>
            {back && (
              <Pressable onPress={onBack ?? (() => (router.canGoBack() ? router.back() : router.replace('/')))}
                accessibilityRole="button" accessibilityLabel="Back" hitSlop={12} style={s.backButton}>
                <Icon name="back" size={24} />
              </Pressable>
            )}
            <Text style={s.appBarTitle} accessibilityRole="header">{title}</Text>
          </View>
        )}
        <ScrollView contentContainerStyle={[s.content, center && { flexGrow: 1, justifyContent: 'center' }]} keyboardShouldPersistTaps="handled">{children}</ScrollView>
        {actions && <View style={s.actions}>{actions}</View>}
      </KeyboardAvoidingView>
    </SafeAreaView>
  );
}

export function Title({ children, center }: { children: ReactNode; center?: boolean }) {
  return <Text style={[type.title, center && { textAlign: 'center' }]} accessibilityRole="header">{children}</Text>;
}

export function Body({ children, center, style }: { children: ReactNode; center?: boolean; style?: object }) {
  return <Text style={[type.body, center && { textAlign: 'center' }, style]}>{children}</Text>;
}

export function Button({ label, onPress, variant = 'primary', disabled, busy }: {
  label: string; onPress: () => void; variant?: 'primary' | 'secondary'; disabled?: boolean; busy?: boolean;
}) {
  const off = disabled || busy;
  return (
    <Pressable onPress={off ? undefined : onPress} accessibilityRole="button" accessibilityState={{ disabled: !!off, busy: !!busy }}
      style={({ pressed }) => [s.button, variant === 'secondary' ? s.buttonSecondary : s.buttonPrimary,
        off && variant === 'primary' && { backgroundColor: colors.disabled }, pressed && !off && { opacity: 0.85 }]}>
      {busy ? <ActivityIndicator color={variant === 'primary' ? colors.onPrimary : colors.primary} />
        : <Text style={[s.buttonText, variant === 'secondary' && { color: colors.ink }]}>{label}</Text>}
    </Pressable>
  );
}

export function TextLink({ label, onPress }: { label: string; onPress: () => void }) {
  return (
    <Pressable onPress={onPress} accessibilityRole="link" hitSlop={8} style={{ alignSelf: 'center', paddingVertical: 4 }}>
      <Text style={type.link}>{label}</Text>
    </Pressable>
  );
}

export function Field({ label, value, onChange, placeholder, prefix, keyboard = 'default', error, autoFocus, maxLength, autoComplete }: {
  label: string; value: string; onChange: (v: string) => void; placeholder?: string; prefix?: string;
  keyboard?: 'default' | 'phone-pad' | 'number-pad'; error?: string; autoFocus?: boolean; maxLength?: number;
  autoComplete?: 'tel' | 'name-given' | 'name-middle' | 'name-family' | 'off';
}) {
  return (
    <View style={{ gap: 6 }}>
      <Text style={type.label}>{label}</Text>
      <View style={[s.input, !!error && { borderColor: colors.danger }]}>
        {prefix && <View style={s.prefix}><Text style={s.prefixText}>{prefix}</Text></View>}
        <TextInput value={value} onChangeText={onChange} placeholder={placeholder} placeholderTextColor={colors.textMuted}
          keyboardType={keyboard} style={s.inputText} accessibilityLabel={label} autoFocus={autoFocus} maxLength={maxLength}
          autoComplete={autoComplete} />
      </View>
      {!!error && <ErrorText>{error}</ErrorText>}
    </View>
  );
}

/** Six boxes over one hidden text field, so the SMS code can be typed or pasted (Figma 07, 37b). */
export function CodeBoxes({ value, onChange, error }: { value: string; onChange: (v: string) => void; error?: boolean }) {
  const input = useRef<React.ComponentRef<typeof TextInput>>(null);
  return (
    <Pressable onPress={() => input.current?.focus()} accessibilityLabel="SMS code" accessibilityHint="Six digits">
      <View style={{ flexDirection: 'row', gap: 8 }}>
        {Array.from({ length: 6 }, (_, i) => (
          <View key={i} style={[s.codeBox, i === value.length && s.codeBoxActive, error && { borderColor: colors.danger }]}>
            <Text style={s.codeDigit}>{value[i] ?? ''}</Text>
          </View>
        ))}
      </View>
      <TextInput ref={input} value={value} onChangeText={(v) => onChange(v.replace(/\D/g, '').slice(0, 6))}
        keyboardType="number-pad" autoComplete="sms-otp" textContentType="oneTimeCode" autoFocus
        style={s.hiddenInput} maxLength={6} />
    </Pressable>
  );
}

/** Four dots and a number pad for the PIN (Figma 38, 37, 37c). extraKey sits left of 0. */
export function PinPad({ value, onChange, extraKey }: { value: string; onChange: (v: string) => void; extraKey?: ReactNode }) {
  const press = (d: string) => value.length < 4 && onChange(value + d);
  const rows = [['1', '2', '3'], ['4', '5', '6'], ['7', '8', '9']];
  return (
    <View style={{ gap: 18 }}>
      <View style={s.dots} accessibilityLabel={`${value.length} of 4 digits entered`} accessibilityLiveRegion="polite">
        {[0, 1, 2, 3].map((i) => <View key={i} style={[s.dot, i < value.length && s.dotFilled]} />)}
      </View>
      <View style={{ gap: 8 }}>
        {rows.map((row) => (
          <View key={row[0]} style={s.keyRow}>{row.map((d) => <Key key={d} label={d} onPress={() => press(d)} />)}</View>
        ))}
        <View style={s.keyRow}>
          <View style={s.keyBlank}>{extraKey}</View>
          <Key label="0" onPress={() => press('0')} />
          <Pressable style={s.keyBlank} onPress={() => onChange(value.slice(0, -1))} accessibilityRole="button" accessibilityLabel="Delete">
            <Icon name="backspace" size={22} />
          </Pressable>
        </View>
      </View>
    </View>
  );
}

function Key({ label, onPress }: { label: string; onPress: () => void }) {
  return (
    <Pressable onPress={onPress} accessibilityRole="button" accessibilityLabel={label}
      style={({ pressed }) => [s.key, pressed && { backgroundColor: colors.primarySoft }]}>
      <Text style={s.keyText}>{label}</Text>
    </Pressable>
  );
}

export function Note({ children, icon = 'eye', tone = 'info' }: { children: ReactNode; icon?: IconName; tone?: 'info' | 'error' }) {
  const error = tone === 'error';
  return (
    <View style={[s.note, error && { backgroundColor: colors.dangerSoft }]} accessibilityLiveRegion={error ? 'assertive' : 'none'}>
      <Icon name={icon} size={20} color={error ? colors.danger : colors.primary} />
      <Text style={[type.body, { flex: 1, fontFamily: fonts.semibold, fontSize: 13, lineHeight: 18 }, error && { color: colors.danger }]}>{children}</Text>
    </View>
  );
}

export function ErrorText({ children }: { children: ReactNode }) {
  return <Text style={[type.small, { color: colors.danger }]} accessibilityLiveRegion="assertive">{children}</Text>;
}

/** A row with an icon, a title, a line of explanation and a switch, or a "Needed" lock (Figma 08). */
export function ChoiceRow({ icon, title, detail, value, onChange, needed }: {
  icon: IconName; title: string; detail: string; value?: boolean; onChange?: (v: boolean) => void; needed?: boolean;
}) {
  return (
    <View style={s.choice}>
      <View style={s.choiceIcon}><Icon name={icon} size={18} color={colors.primary} /></View>
      <View style={{ flex: 1, gap: 2 }}>
        <Text style={[type.label, { fontFamily: fonts.extrabold, fontSize: 14 }]}>{title}</Text>
        <Text style={type.small}>{detail}</Text>
      </View>
      {needed ? (
        <View style={{ flexDirection: 'row', alignItems: 'center', gap: 4 }}>
          <Icon name="lock" size={14} color={colors.textMuted} /><Text style={type.small}>Needed</Text>
        </View>
      ) : (
        <Switch value={value} onValueChange={onChange} accessibilityLabel={title}
          trackColor={{ false: colors.border, true: colors.primary }} thumbColor={colors.surface} />
      )}
    </View>
  );
}

export function Card({ children, style }: { children: ReactNode; style?: ViewStyle }) {
  return <View style={[s.card, style]}>{children}</View>;
}

const s = StyleSheet.create({
  screen: { flex: 1, backgroundColor: colors.bg },
  appBar: { height: 48, flexDirection: 'row', alignItems: 'center', paddingHorizontal: 12, gap: 8 },
  backButton: { width: 28, height: 28, alignItems: 'center', justifyContent: 'center' },
  appBarTitle: { fontFamily: fonts.bold, fontSize: 17, color: colors.ink },
  content: { paddingHorizontal: 20, paddingTop: 8, paddingBottom: 24, gap: 18 },
  actions: { paddingHorizontal: 24, paddingTop: 12, paddingBottom: 16, gap: 10 },
  button: { height: 48, borderRadius: 12, alignItems: 'center', justifyContent: 'center' },
  buttonPrimary: { backgroundColor: colors.primary },
  buttonSecondary: { backgroundColor: colors.surface, borderWidth: 1, borderColor: colors.border },
  buttonText: { fontFamily: fonts.bold, fontSize: 16, color: colors.onPrimary },
  input: { minHeight: 56, borderRadius: 12, borderWidth: 1, borderColor: colors.border, backgroundColor: colors.surface,
    flexDirection: 'row', alignItems: 'center', paddingHorizontal: 15, gap: 10 },
  prefix: { backgroundColor: colors.bg, borderRadius: 8, paddingHorizontal: 8, paddingVertical: 4 },
  prefixText: { fontFamily: fonts.bold, fontSize: 15, color: colors.ink },
  inputText: { flex: 1, fontFamily: fonts.semibold, fontSize: 15, color: colors.ink, paddingVertical: 14, outlineWidth: 0 },
  codeBox: { flex: 1, height: 52, borderRadius: 10, borderWidth: 1, borderColor: colors.border, backgroundColor: colors.surface,
    alignItems: 'center', justifyContent: 'center' },
  codeBoxActive: { borderColor: colors.primary, borderWidth: 2 },
  codeDigit: { fontFamily: fonts.extrabold, fontSize: 22, color: colors.ink },
  hiddenInput: { position: 'absolute', opacity: 0, width: 1, height: 1 },
  dots: { flexDirection: 'row', justifyContent: 'center', gap: 16 },
  dot: { width: 16, height: 16, borderRadius: 8, borderWidth: 1.5, borderColor: colors.border, backgroundColor: colors.surface },
  dotFilled: { backgroundColor: colors.primary, borderColor: colors.primary },
  keyRow: { flexDirection: 'row', gap: 8 },
  key: { flex: 1, height: 54, borderRadius: 12, backgroundColor: colors.surface, alignItems: 'center', justifyContent: 'center' },
  keyBlank: { flex: 1, height: 54, alignItems: 'center', justifyContent: 'center' },
  keyText: { fontFamily: fonts.bold, fontSize: 22, color: colors.ink },
  note: { flexDirection: 'row', gap: 10, alignItems: 'flex-start', backgroundColor: colors.primarySoft, borderRadius: 12, padding: 12 },
  choice: { flexDirection: 'row', alignItems: 'center', gap: 12, paddingVertical: 12 },
  choiceIcon: { width: 34, height: 34, borderRadius: 10, backgroundColor: colors.primarySoft, alignItems: 'center', justifyContent: 'center' },
  card: { backgroundColor: colors.surface, borderRadius: 16, borderWidth: 1, borderColor: colors.border, padding: 16 },
});
