import { clearProgress } from '../learn';
import { router } from 'expo-router';
import { useEffect, useState } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import { api, ApiError } from '../api';
import { Icon } from '../components/Icon';
import { Button, ErrorText, Field, Note, PinPad, Screen, TextLink } from '../components/ui';
import {
  deviceId, fingerprintEnabled, forget, pinFromFingerprint, platform, SavedProfile, savedProfile, start,
} from '../session';
import { pending } from '../signup';
import { colors, fonts, type } from '../theme';

/** Figma 37 · Log in with PIN (FR-A-03). A phone the account has not seen is sent to the SMS check. */
export default function LogIn() {
  const [profile, setProfile] = useState<SavedProfile | null | undefined>(undefined);
  const [phone, setPhone] = useState('');
  const [phoneSet, setPhoneSet] = useState(false);
  const [pin, setPin] = useState('');
  const [fingerprint, setFingerprint] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<ApiError | null>(null);

  useEffect(() => {
    (async () => {
      const p = await savedProfile();
      setProfile(p);
      if (p) {
        setPhone(p.phone);
        setPhoneSet(true);
      }
      setFingerprint(!!p && await fingerprintEnabled());
    })();
  }, []);

  async function submit(value: string) {
    setBusy(true);
    setError(null);
    try {
      const session = await api.logIn(phone, value, await deviceId(), platform);
      await start(session, phone);
      router.replace('/learn');
    } catch (e) {
      const err = e as ApiError;
      if (err.code === 'new_device') {
        pending.phone = phone;
        pending.pin = value;
        router.push('/verify-device');
      } else {
        setError(err);
      }
      setPin('');
    } finally {
      setBusy(false);
    }
  }

  async function useFingerprint() {
    const stored = await pinFromFingerprint();
    if (stored) await submit(stored);
  }

  function onPin(v: string) {
    setPin(v);
    setError(null);
    if (v.length === 4) void submit(v);
  }

  if (profile === undefined) return <View style={{ flex: 1, backgroundColor: colors.bg }} />;

  if (!phoneSet) {
    return (
      <Screen title="Log in" actions={<Button label="Continue" onPress={() => setPhoneSet(true)} disabled={phone.replace(/\D/g, '').length < 9} />}>
        <Text style={type.title} accessibilityRole="header">Log in with your phone number</Text>
        <Field label="Phone number" prefix="+256" value={phone} onChange={setPhone} keyboard="phone-pad" placeholder="772 123 456" autoFocus autoComplete="tel" />
        <TextLink label="New here? Create an account" onPress={() => router.replace('/signup/phone')} />
      </Screen>
    );
  }

  const initials = profile ? `${profile.firstName[0] ?? ''}${profile.surname[0] ?? ''}`.toUpperCase() : '';
  return (
    <Screen title="UgaInsurance" back={!profile} actions={fingerprint
      ? <Button label="Use fingerprint instead" variant="secondary" onPress={useFingerprint} /> : undefined}>
      <View style={{ alignItems: 'center', gap: 10 }}>
        {profile && <View style={s.avatar}><Text style={s.avatarText}>{initials}</Text></View>}
        <Text style={[type.title, { textAlign: 'center' }]} accessibilityRole="header">
          {profile ? `Welcome back, ${profile.firstName}` : 'Enter your PIN'}
        </Text>
        <View style={{ flexDirection: 'row', gap: 6 }}>
          <Text style={type.small}>{profile?.maskedPhone ?? phone}</Text>
          <Pressable onPress={async () => { await forget(); await clearProgress(); setProfile(null); setPhone(''); setPhoneSet(false); setFingerprint(false); }}
            accessibilityRole="link"><Text style={[type.small, { color: colors.primary, fontFamily: fonts.bold }]}>· Not you?</Text></Pressable>
        </View>
        {profile && <Text style={type.label}>Enter your PIN</Text>}
      </View>
      <PinPad value={pin} onChange={busy ? () => undefined : onPin}
        extraKey={fingerprint ? <Pressable onPress={useFingerprint} accessibilityRole="button" accessibilityLabel="Use fingerprint">
          <Icon name="fingerprint" size={26} color={colors.primary} /></Pressable> : undefined} />
      {error && (error.code === 'wrong_pin' ? <ErrorText>{error.message}</ErrorText> : <Note tone="error" icon="info">{error.message}</Note>)}
      <TextLink label="Forgot your PIN?" onPress={() => { pending.phone = phone; router.push('/forgot/code'); }} />
    </Screen>
  );
}

const s = StyleSheet.create({
  avatar: { width: 56, height: 56, borderRadius: 28, backgroundColor: colors.primary, alignItems: 'center', justifyContent: 'center', marginTop: 12 },
  avatarText: { fontFamily: fonts.extrabold, fontSize: 18, color: colors.onPrimary },
});
