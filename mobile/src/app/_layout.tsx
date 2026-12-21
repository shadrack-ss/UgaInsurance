import { OpenSans_600SemiBold, OpenSans_700Bold } from '@expo-google-fonts/open-sans';
import {
  NunitoSans_400Regular, NunitoSans_600SemiBold, NunitoSans_700Bold, NunitoSans_800ExtraBold,
} from '@expo-google-fonts/nunito-sans';
import { useFonts } from 'expo-font';
import { router, Stack } from 'expo-router';
import * as SplashScreen from 'expo-splash-screen';
import { StatusBar } from 'expo-status-bar';
import { useEffect, useRef } from 'react';
import { AppState, LogBox, View } from 'react-native';
import { idleTooLong, isUnlocked, lock, touch } from '../session';
import { colors } from '../theme';

SplashScreen.preventAutoHideAsync();

// react-native-web prints this in the browser preview when a slider sits inside a scrolling page and a finger moves
// across both. The page still scrolls correctly, and it is a development-only message, so it is hidden rather than
// left to cover the screen.
LogBox.ignoreLogs(["ScrollView doesn't take rejection well"]);

/**
 * The shell every phone screen sits in: loads the fonts, hides the splash screen when they are ready, and
 * locks the app after 5 minutes without a touch.
 *
 * The lock is a rule of the app, not a courtesy (SDD 5.2.1): a phone left on a table with a policy and a
 * claim open must ask for the PIN or fingerprint again. It checks every 15 seconds while the app is open and
 * again the moment the app comes back to the front, because a timer does not run while the phone is asleep.
 */
export default function RootLayout() {
  const [loaded] = useFonts({
    OpenSans_600SemiBold, OpenSans_700Bold, NunitoSans_400Regular, NunitoSans_600SemiBold, NunitoSans_700Bold, NunitoSans_800ExtraBold,
  });
  useEffect(() => {
    if (loaded) SplashScreen.hide();
  }, [loaded]);

  // Lock after 5 minutes without a touch, or when the app comes back after 5 minutes away
  const lockIfIdle = useRef(() => {
    if (isUnlocked() && idleTooLong()) {
      lock();
      router.replace('/login');
    }
  });
  useEffect(() => {
    const timer = setInterval(lockIfIdle.current, 15_000);
    const sub = AppState.addEventListener('change', (state) => {
      if (state === 'active') lockIfIdle.current();
    });
    return () => {
      clearInterval(timer);
      sub.remove();
    };
  }, []);
  if (!loaded) return null;
  return (
    <View style={{ flex: 1 }} onTouchStart={touch}>
      <StatusBar style="dark" />
      <Stack screenOptions={{ headerShown: false, contentStyle: { backgroundColor: colors.bg } }} />
    </View>
  );
}
