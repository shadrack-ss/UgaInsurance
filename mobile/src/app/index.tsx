import { router } from 'expo-router';
import { useEffect, useState } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import { Icon } from '../components/Icon';
import { Body, Button, Screen } from '../components/ui';
import { languageChosen, setLanguage as saveLanguage } from '../learn';
import { savedProfile, token } from '../session';
import { colors, fonts, type } from '../theme';

const LANGUAGES = [
  { code: 'en', name: 'English' },
  { code: 'lg', name: 'Luganda', local: 'Oluganda' },
  { code: 'nyn', name: 'Runyankole', local: 'Orunyankore' },
  { code: 'sw', name: 'Swahili', local: 'Kiswahili' },
];

/**
 * Figma 57 · Welcome and language. Choosing a language opens the products: anyone can read
 * them without an account (FR-A-02); signing up comes when they apply. A signed-in phone goes
 * straight on, a phone with an account to log in, and a phone that already chose a language to
 * the products.
 */
export default function Welcome() {
  const [ready, setReady] = useState(false);
  const [language, setLanguage] = useState('en');

  // A phone with an account always starts at the PIN screen (NFR-S-01)
  useEffect(() => {
    (async () => {
      if (await token()) return router.replace('/learn');
      if (await savedProfile()) return router.replace('/login');
      if (await languageChosen()) return router.replace('/learn');
      setReady(true);
    })();
  }, []);

  if (!ready) return <View style={{ flex: 1, backgroundColor: colors.bg }} />;
  return (
    <Screen center>
      <View style={[s.logo, { alignSelf: 'center' }]}><Text style={s.logoText}>U</Text></View>
      <Text style={[type.title, { textAlign: 'center' }]} accessibilityRole="header">Understanding Insurance made Easy</Text>
      <Body center style={{ fontSize: 16 }}>Browse & know your cover.</Body>
      <View style={{ flexDirection: 'row', alignItems: 'center', justifyContent: 'center', gap: 8 }}>
        <Icon name="globe" size={18} />
        <Text style={type.label}>Choose your language</Text>
      </View>
      {/* One grouped card: rows the same height, soft dividers, and none next to the chosen row */}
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
                  <Text style={s.optionName}>{l.name}</Text>
                  {l.local && <Text style={type.small}>{l.local}</Text>}
                </View>
                <View style={[s.radio, on && s.radioOn]}>{on && <Icon name="check" size={14} color={colors.onPrimary} />}</View>
              </Pressable>
              {next !== undefined && <View style={[s.divider, !divider && { backgroundColor: 'transparent' }]} />}
            </View>
          );
        })}
      </View>
      {/* Right under the choice it confirms, not pinned to the bottom of the screen */}
      <View style={{ marginTop: 6 }}>
        <Button label="Continue" onPress={async () => { await saveLanguage(language); router.replace('/learn'); }} />
      </View>
    </Screen>
  );
}

const s = StyleSheet.create({
  logo: { width: 56, height: 56, borderRadius: 12, backgroundColor: colors.primary, alignItems: 'center', justifyContent: 'center' },
  logoText: { fontFamily: fonts.heading, fontSize: 28, color: colors.onPrimary },
  group: { borderRadius: 16, borderWidth: 1, borderColor: colors.border, backgroundColor: colors.surface, overflow: 'hidden' },
  // Every row the same height, with or without a local name, so nothing moves when the choice changes
  row: { height: 60, flexDirection: 'row', alignItems: 'center', paddingHorizontal: 16 },
  rowOn: { backgroundColor: colors.primarySoft },
  divider: { height: 1, marginHorizontal: 16, backgroundColor: colors.border },
  optionName: { fontFamily: fonts.bold, fontSize: 15, color: colors.ink },
  radio: { width: 22, height: 22, borderRadius: 11, borderWidth: 1.5, borderColor: colors.border, alignItems: 'center', justifyContent: 'center' },
  radioOn: { backgroundColor: colors.primary, borderColor: colors.primary },
});
