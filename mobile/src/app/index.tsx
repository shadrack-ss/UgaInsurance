import { router } from 'expo-router';
import { useEffect, useState } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import { Icon } from '../components/Icon';
import { Body, Button, Screen, TextLink } from '../components/ui';
import { setLanguage as saveLanguage } from '../learn';
import { savedProfile, token } from '../session';
import { signUp } from '../signup';
import { colors, fonts, type } from '../theme';

const LANGUAGES = [
  { code: 'en', name: 'English' },
  { code: 'lg', name: 'Luganda', local: 'Oluganda' },
  { code: 'nyn', name: 'Runyankole', local: 'Orunyankore' },
  { code: 'sw', name: 'Swahili', local: 'Kiswahili' },
];

/** Figma 57 · Welcome and language. A signed-in phone goes straight on; a known one to log in. */
export default function Welcome() {
  const [ready, setReady] = useState(false);
  const [language, setLanguage] = useState('en');

  // A phone with an account always starts at the PIN screen (NFR-S-01)
  useEffect(() => {
    (async () => {
      if (await token()) return router.replace('/learn');
      if (await savedProfile()) return router.replace('/login');
      setReady(true);
    })();
  }, []);

  if (!ready) return <View style={{ flex: 1, backgroundColor: colors.bg }} />;
  return (
    <Screen actions={<>
      <Button label="Continue" onPress={async () => { signUp.language = language; await saveLanguage(language); router.push('/signup/phone'); }} />
      <TextLink label="Browse cover first, no account needed" onPress={async () => { await saveLanguage(language); router.push('/learn'); }} />
    </>}>
      <View style={{ height: 40 }} />
      <View style={s.logo}><Text style={s.logoText}>U</Text></View>
      <Text style={type.title} accessibilityRole="header">Understand your cover before you buy</Text>
      <Body>Read your insurer’s policies one short card at a time, apply, pay with mobile money and claim, all on your phone.</Body>
      <View style={{ flexDirection: 'row', alignItems: 'center', gap: 8 }}>
        <Icon name="globe" size={18} />
        <Text style={type.label}>Choose your language</Text>
      </View>
      <View style={{ gap: 12 }} accessibilityRole="radiogroup">
        {LANGUAGES.map((l) => {
          const on = l.code === language;
          return (
            <Pressable key={l.code} onPress={() => setLanguage(l.code)} accessibilityRole="radio" accessibilityState={{ checked: on }}
              style={[s.option, on && s.optionOn]}>
              <View style={{ flex: 1 }}>
                <Text style={s.optionName}>{l.name}</Text>
                {l.local && <Text style={type.small}>{l.local}</Text>}
              </View>
              <View style={[s.radio, on && s.radioOn]}>{on && <Icon name="check" size={14} color={colors.onPrimary} />}</View>
            </Pressable>
          );
        })}
      </View>
      <Text style={type.small}>You can change this any time in Help › Profile and settings. Anything not yet translated shows in English.</Text>
    </Screen>
  );
}

const s = StyleSheet.create({
  logo: { width: 56, height: 56, borderRadius: 12, backgroundColor: colors.primary, alignItems: 'center', justifyContent: 'center' },
  logoText: { fontFamily: fonts.heading, fontSize: 28, color: colors.onPrimary },
  option: { minHeight: 52, borderRadius: 12, borderWidth: 1, borderColor: colors.border, backgroundColor: colors.surface,
    flexDirection: 'row', alignItems: 'center', paddingHorizontal: 15, paddingVertical: 10 },
  optionOn: { borderColor: colors.primary, borderWidth: 2, backgroundColor: colors.primarySoft },
  optionName: { fontFamily: fonts.bold, fontSize: 15, color: colors.ink },
  radio: { width: 22, height: 22, borderRadius: 11, borderWidth: 1.5, borderColor: colors.border, alignItems: 'center', justifyContent: 'center' },
  radioOn: { backgroundColor: colors.primary, borderColor: colors.primary },
});
