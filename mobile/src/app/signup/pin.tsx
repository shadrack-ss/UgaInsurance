import * as LocalAuthentication from 'expo-local-authentication';
import { router } from 'expo-router';
import { useEffect, useState } from 'react';
import { Platform, Switch, Text, View } from 'react-native';
import { api, ApiError } from '../../api';
import { Icon } from '../../components/Icon';
import { Body, Button, Card, ErrorText, Note, PinPad, Screen, Title } from '../../components/ui';
import { deviceId, enableFingerprint, platform, start } from '../../session';
import { signUp } from '../../signup';
import { colors, fonts, type } from '../../theme';

/** Figma 38 · Create your PIN (FR-A-08), entered twice, then sign-up is sent in one request. */
export default function CreatePin() {
  const [first, setFirst] = useState('');
  const [pin, setPin] = useState('');
  const [fingerprint, setFingerprint] = useState(false);
  const [canFingerprint, setCanFingerprint] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<ApiError | null>(null);
  const confirming = first.length === 4;

  useEffect(() => {
    if (Platform.OS === 'web') return;
    (async () => setCanFingerprint(await LocalAuthentication.hasHardwareAsync() && await LocalAuthentication.isEnrolledAsync()))();
  }, []);

  async function finish() {
    if (!confirming) {
      setFirst(pin);
      setPin('');
      return;
    }
    if (pin !== first) {
      setError(new ApiError(0, 'mismatch', 'The two PINs are different. Choose your PIN again.'));
      setFirst('');
      setPin('');
      return;
    }
    setBusy(true);
    setError(null);
    try {
      const session = await api.register({
        ticket: signUp.ticket, firstName: signUp.firstName, middleName: signUp.middleName || null, surname: signUp.surname,
        language: signUp.language, pin, deviceId: await deviceId(), platform,
        consent: { noticeVersion: signUp.noticeVersion, agreed: true, health: signUp.health, analytics: signUp.analytics, marketing: signUp.marketing },
      });
      await start(session, signUp.phone);
      if (fingerprint) await enableFingerprint(pin).catch(() => undefined);
      router.replace('/learn');
    } catch (e) {
      const err = e as ApiError;
      setError(err);
      setFirst('');
      setPin('');
      if (err.code === 'ticket_invalid') router.replace('/signup/phone');
    } finally {
      setBusy(false);
    }
  }

  return (
    <Screen title="Create a PIN" actions={<Button label="Continue" onPress={finish} disabled={pin.length !== 4} busy={busy} />}>
      <Title center>{confirming ? 'Enter your PIN again' : 'Choose a 4-digit PIN'}</Title>
      <Body center>You use it to open the app and see your policies. Don’t use your mobile money PIN.</Body>
      <PinPad value={pin} onChange={(v) => { setPin(v); setError(null); }} />
      {error && (error.field === 'pin' || error.code === 'mismatch' ? <ErrorText>{error.message}</ErrorText> : <Note tone="error" icon="info">{error.message}</Note>)}
      {canFingerprint && (
        <Card style={{ flexDirection: 'row', alignItems: 'center', gap: 12 }}>
          <View style={{ width: 34, height: 34, borderRadius: 10, backgroundColor: colors.primarySoft, alignItems: 'center', justifyContent: 'center' }}>
            <Icon name="fingerprint" size={18} color={colors.primary} />
          </View>
          <View style={{ flex: 1 }}>
            <Text style={[type.label, { fontFamily: fonts.extrabold, fontSize: 14 }]}>Unlock with fingerprint</Text>
            <Text style={type.small}>Optional. You can still use your PIN.</Text>
          </View>
          <Switch value={fingerprint} onValueChange={setFingerprint} accessibilityLabel="Unlock with fingerprint"
            trackColor={{ false: colors.border, true: colors.primary }} thumbColor={colors.surface} />
        </Card>
      )}
    </Screen>
  );
}
