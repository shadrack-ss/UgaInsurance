import { router } from 'expo-router';
import { StatusBar } from 'expo-status-bar';
import { useState } from 'react';
import { Image, Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import Svg, { Defs, LinearGradient, Rect, Stop } from 'react-native-svg';
import { Icon } from '../components/Icon';
import { Button } from '../components/ui';
import { setLanguage as saveLanguage } from '../learn';
import { colors, fonts } from '../theme';

const LANGUAGES = [
  { code: 'en', name: 'English' },
  { code: 'lg', name: 'Luganda', local: 'Oluganda' },
  { code: 'nyn', name: 'Runyankole', local: 'Orunyankore' },
  { code: 'sw', name: 'Swahili', local: 'Kiswahili' },
];

/**
 * Figma 57 · Choose your language, after onboarding. The onboarding picture carries on behind a
 * dark shade, with the languages on a see-through card. Choosing a language opens the products:
 * anyone can read them without an account (FR-A-02); signing up comes when they apply.
 */
export default function Language() {
  const [language, setLanguage] = useState('en');

  return (
    <View style={s.screen}>
      <StatusBar style="light" />
      <Image source={require('../../assets/onboarding.jpg')} resizeMode="cover"
        style={[StyleSheet.absoluteFill, { width: '100%', height: '100%' }]} accessibilityIgnoresInvertColors />
      {/* The picture stays sharp; a shade that deepens downwards keeps the card readable (like the reference) */}
      <Svg style={StyleSheet.absoluteFill} width="100%" height="100%" preserveAspectRatio="none" viewBox="0 0 100 100">
        <Defs>
          <LinearGradient id="langShade" x1="0" y1="0" x2="0" y2="1">
            <Stop offset="0" stopColor={colors.ink} stopOpacity="0.35" />
            <Stop offset="0.35" stopColor={colors.ink} stopOpacity="0.45" />
            <Stop offset="0.7" stopColor={colors.ink} stopOpacity="0.8" />
            <Stop offset="1" stopColor={colors.ink} stopOpacity="0.95" />
          </LinearGradient>
        </Defs>
        <Rect x="0" y="0" width="100" height="100" fill="url(#langShade)" />
      </Svg>
      <SafeAreaView style={{ flex: 1 }} edges={['top', 'bottom']}>
        <ScrollView contentContainerStyle={s.content}>
          <View style={s.heading}>
            <Icon name="globe" size={20} color="#ffffff" />
            <Text style={s.headingText} accessibilityRole="header">Choose your language</Text>
          </View>
          {/* One see-through card: rows the same height, soft dividers, none next to the chosen row */}
          <View style={s.group} accessibilityRole="radiogroup">
            {LANGUAGES.map((l, i) => {
              const on = l.code === language;
              const next = LANGUAGES[i + 1];
              const divider = next !== undefined && !on && next.code !== language;
              return (
                <View key={l.code}>
                  <Pressable onPress={() => setLanguage(l.code)} accessibilityRole="radio" accessibilityState={{ checked: on }}
                    accessibilityLabel={l.local ? `${l.name}, ${l.local}` : l.name} style={[s.row, on && s.rowOn]}>
                    <View style={{ flex: 1, justifyContent: 'center' }}>
                      <Text style={[s.name, on && { color: colors.ink }]}>{l.name}</Text>
                      {l.local && <Text style={[s.local, on && { color: colors.textMuted }]}>{l.local}</Text>}
                    </View>
                    <View style={[s.radio, on && s.radioOn]}>{on && <Icon name="check" size={14} color={colors.onPrimary} />}</View>
                  </Pressable>
                  {next !== undefined && <View style={[s.divider, !divider && { backgroundColor: 'transparent' }]} />}
                </View>
              );
            })}
          </View>
          <View style={{ marginTop: 6 }}>
            <Button label="Continue" onPress={async () => { await saveLanguage(language); router.replace('/learn'); }} />
          </View>
        </ScrollView>
      </SafeAreaView>
    </View>
  );
}

const glass = 'rgba(255,255,255,0.14)';

const s = StyleSheet.create({
  screen: { flex: 1, backgroundColor: colors.ink, overflow: 'hidden' },
  content: { flexGrow: 1, justifyContent: 'flex-end', paddingHorizontal: 20, paddingTop: 24, paddingBottom: 40, gap: 18 },
  heading: { flexDirection: 'row', alignItems: 'center', justifyContent: 'center', gap: 8 },
  headingText: { fontFamily: fonts.heading, fontSize: 22, color: '#ffffff' },
  group: { borderRadius: 18, borderWidth: 1, borderColor: 'rgba(255,255,255,0.22)', backgroundColor: glass, overflow: 'hidden' },
  // Every row the same height, with or without a local name, so nothing moves when the choice changes
  row: { height: 60, flexDirection: 'row', alignItems: 'center', paddingHorizontal: 16 },
  rowOn: { backgroundColor: 'rgba(255,253,248,0.94)' },
  divider: { height: 1, marginHorizontal: 16, backgroundColor: 'rgba(255,255,255,0.18)' },
  name: { fontFamily: fonts.bold, fontSize: 15, color: '#ffffff' },
  local: { fontFamily: fonts.semibold, fontSize: 12, color: 'rgba(255,255,255,0.72)' },
  radio: { width: 22, height: 22, borderRadius: 11, borderWidth: 1.5, borderColor: 'rgba(255,255,255,0.55)', alignItems: 'center', justifyContent: 'center' },
  radioOn: { backgroundColor: colors.primary, borderColor: colors.primary },
});
