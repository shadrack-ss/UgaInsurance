import { router } from 'expo-router';
import { StatusBar } from 'expo-status-bar';
import { useEffect, useState } from 'react';
import { Image, Pressable, StyleSheet, Text, View } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import Svg, { Defs, LinearGradient, Path, Rect, Stop } from 'react-native-svg';
import { Icon } from '../components/Icon';
import { languageChosen } from '../learn';
import { savedProfile, token } from '../session';
import { colors, fonts } from '../theme';

/**
 * Onboarding: the first screen on a new phone. A picture, the name, what the app is for, and
 * Get Started, which leads to the language choice. A signed-in phone goes straight to the
 * products, a phone with an account to log in (NFR-S-01), and a phone that already chose a
 * language to the products.
 */
export default function Onboarding() {
  const [ready, setReady] = useState(false);

  useEffect(() => {
    (async () => {
      if (await token()) return router.replace('/learn');
      if (await savedProfile()) return router.replace('/login');
      if (await languageChosen()) return router.replace('/learn');
      setReady(true);
    })();
  }, []);

  if (!ready) return <View style={{ flex: 1, backgroundColor: colors.ink }} />;
  return (
    <View style={s.screen}>
      <StatusBar style="light" />
      {/* The picture fills the screen; a shade keeps the name and the words readable */}
      <View style={StyleSheet.absoluteFill}>
        <Image source={require('../../assets/onboarding.jpg')} style={s.photo} resizeMode="cover"
          accessibilityLabel="A family with an insurance agent outside their home" />
        <Svg style={StyleSheet.absoluteFill} width="100%" height="100%" preserveAspectRatio="none" viewBox="0 0 100 100">
          <Defs>
            <LinearGradient id="shade" x1="0" y1="0" x2="0" y2="1">
              <Stop offset="0" stopColor={colors.ink} stopOpacity="0.55" />
              <Stop offset="0.2" stopColor={colors.ink} stopOpacity="0" />
              <Stop offset="0.5" stopColor={colors.ink} stopOpacity="0.1" />
              <Stop offset="0.78" stopColor={colors.ink} stopOpacity="0.88" />
              <Stop offset="1" stopColor={colors.ink} stopOpacity="0.97" />
            </LinearGradient>
          </Defs>
          <Rect x="0" y="0" width="100" height="100" fill="url(#shade)" />
        </Svg>
      </View>
      <SafeAreaView style={s.safe} edges={['top', 'bottom']}>
        <Text style={s.brand} accessibilityRole="header">UgaInsurance</Text>
        <View style={s.bottom}>
          <Text style={s.title}>Understanding Insurance made easy</Text>
          <Text style={s.subtitle}>Know your Cover. Protect what matters.</Text>
          <Pressable onPress={() => router.push('/language')} accessibilityRole="button" accessibilityLabel="Get started"
            style={({ pressed }) => [s.start, pressed && { opacity: 0.85 }]}>
            <View style={s.startIcon}><Icon name="shield" size={22} color={colors.onPrimary} /></View>
            <Text style={s.startText}>Get Started</Text>
            <Svg width={34} height={14} viewBox="0 0 34 14">
              {[0, 11, 22].map((x, i) => (
                <Path key={x} d={`M${x + 2} 2l5 5-5 5`} stroke="#ffffff" strokeOpacity={0.35 + i * 0.3} strokeWidth={2}
                  fill="none" strokeLinecap="round" strokeLinejoin="round" />
              ))}
            </Svg>
          </Pressable>
        </View>
      </SafeAreaView>
    </View>
  );
}

const s = StyleSheet.create({
  screen: { flex: 1, backgroundColor: colors.ink },
  photo: { width: '100%', height: '100%' },
  safe: { flex: 1, justifyContent: 'space-between', paddingHorizontal: 24 },
  brand: { fontFamily: fonts.heading, fontSize: 22, color: '#ffffff', textAlign: 'center', marginTop: 16 },
  bottom: { gap: 14, paddingBottom: 20 },
  title: { fontFamily: fonts.heading, fontSize: 30, lineHeight: 38, color: '#ffffff', textAlign: 'center' },
  subtitle: { fontFamily: fonts.semibold, fontSize: 16, lineHeight: 22, color: 'rgba(255,255,255,0.85)', textAlign: 'center', marginBottom: 14 },
  start: { height: 64, borderRadius: 32, backgroundColor: 'rgba(255,255,255,0.14)', borderWidth: 1, borderColor: 'rgba(255,255,255,0.18)',
    flexDirection: 'row', alignItems: 'center', paddingLeft: 8, paddingRight: 22 },
  startIcon: { width: 48, height: 48, borderRadius: 24, backgroundColor: colors.primary, alignItems: 'center', justifyContent: 'center' },
  startText: { flex: 1, textAlign: 'center', fontFamily: fonts.bold, fontSize: 17, color: '#ffffff' },
});
