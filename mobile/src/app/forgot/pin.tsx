import { router, useLocalSearchParams } from 'expo-router';
import { useState } from 'react';
import { api, ApiError } from '../../api';
import { Body, Button, ErrorText, Note, PinPad, Screen, Title } from '../../components/ui';
import { deviceId, disableFingerprint, platform, start } from '../../session';
import { pending } from '../../signup';

/** Figma 37c · Forgot PIN: choose a new PIN. Saving it ends the sessions on other phones. */
export default function ForgotPin() {
  const { ticket } = useLocalSearchParams<{ ticket: string }>();
  const [first, setFirst] = useState('');
  const [pin, setPin] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<ApiError | null>(null);
  const confirming = first.length === 4;

  async function save() {
    if (!confirming) {
      setFirst(pin);
      setPin('');
      return;
    }
    if (pin !== first) {
      setError(new ApiError(0, 'mismatch', 'The two PINs are different. Choose your new PIN again.'));
      setFirst('');
      setPin('');
      return;
    }
    setBusy(true);
    try {
      const session = await api.resetPin(ticket, pin, await deviceId(), platform);
      await disableFingerprint(); // the fingerprint held the old PIN
      await start(session, pending.phone);
      router.replace('/home');
    } catch (e) {
      setError(e as ApiError);
      setFirst('');
      setPin('');
    } finally {
      setBusy(false);
    }
  }

  return (
    <Screen title="Reset your PIN" actions={<Button label={confirming ? 'Save new PIN' : 'Continue'} onPress={save} disabled={pin.length !== 4} busy={busy} />}>
      <Title center>{confirming ? 'Enter the new PIN again' : 'Choose a new 4-digit PIN'}</Title>
      <Body center>Don’t use your mobile money PIN. Saving it signs you out on your other phones.</Body>
      <PinPad value={pin} onChange={(v) => { setPin(v); setError(null); }} />
      {error && (error.field === 'pin' || error.code === 'mismatch' ? <ErrorText>{error.message}</ErrorText> : <Note tone="error" icon="info">{error.message}</Note>)}
    </Screen>
  );
}
