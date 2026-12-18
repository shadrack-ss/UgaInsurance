import { useEffect, useState } from 'react';
import { Text, View } from 'react-native';
import { api, ApiError, Purpose } from '../api';
import { colors, type } from '../theme';
import { Icon } from './Icon';
import { Body, Button, CodeBoxes, ErrorText, Field, Note, Screen, TextLink, Title } from './ui';

/**
 * Phone number and the 6-digit SMS code (Figma 07 for sign-up, 37b for a forgotten PIN, and the
 * new-phone check). With `phone` given the number is not asked again and the code is sent at once.
 */
export function VerifyCode({ purpose, appBar, heading, intro, phone: knownPhone, maskedPhone, note, onTicket, footer }: {
  purpose: Purpose; appBar: string; heading: string; intro: (masked: string) => string; phone?: string; maskedPhone?: string;
  note: string; onTicket: (phone: string, ticket: string) => Promise<void> | void; footer?: React.ReactNode;
}) {
  const [phone, setPhone] = useState(knownPhone ?? '');
  const [sentTo, setSentTo] = useState<string | null>(null);
  const [code, setCode] = useState('');
  const [wait, setWait] = useState(0);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<ApiError | null>(null);

  useEffect(() => {
    if (wait <= 0) return;
    const t = setTimeout(() => setWait((w) => w - 1), 1000);
    return () => clearTimeout(t);
  }, [wait]);

  useEffect(() => {
    if (knownPhone) void send();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  async function send() {
    setBusy(true);
    setError(null);
    try {
      const sent = await api.sendCode(phone, purpose);
      setSentTo(sent.phone);
      setWait(sent.resendInSeconds);
      setCode('');
    } catch (e) {
      setError(e as ApiError);
    } finally {
      setBusy(false);
    }
  }

  async function verify() {
    setBusy(true);
    setError(null);
    try {
      const { ticket } = await api.verifyCode(phone, purpose, code);
      await onTicket(phone, ticket);
    } catch (e) {
      setError(e as ApiError);
      setCode('');
    } finally {
      setBusy(false);
    }
  }

  const codeError = error && ['wrong_code', 'code_expired'].includes(error.code);
  const masked = sentTo ?? maskedPhone ?? '';
  return (
    <Screen title={appBar} actions={<>
      {sentTo
        ? <Button label="Continue" onPress={verify} disabled={code.length !== 6} busy={busy} />
        : <Button label="Send code" onPress={send} disabled={phone.replace(/\D/g, '').length < 9} busy={busy} />}
      {footer}
    </>}>
      <Title>{heading}</Title>
      <Body>{intro(masked)}</Body>
      {!knownPhone && (
        <Field label="Phone number" prefix="+256" value={phone} onChange={setPhone} keyboard="phone-pad" placeholder="772 123 456"
          autoComplete="tel" error={error?.field === 'phone' ? error.message : undefined} autoFocus={!sentTo} />
      )}
      {sentTo && (
        <View style={{ gap: 8 }}>
          <Text style={type.label}>Enter the code we sent</Text>
          <CodeBoxes value={code} onChange={setCode} error={!!codeError} />
          {codeError && <ErrorText>{error!.message}</ErrorText>}
          <View style={{ flexDirection: 'row', alignItems: 'center', gap: 6 }}>
            <Icon name="sms" size={16} color={colors.textMuted} />
            {wait > 0
              ? <Text style={type.small}>Resend code in {Math.floor(wait / 60)}:{String(wait % 60).padStart(2, '0')}</Text>
              : <TextLink label="Send a new code" onPress={send} />}
          </View>
        </View>
      )}
      {error && !codeError && error.field !== 'phone' && <Note tone="error" icon="info">{error.message}</Note>}
      <Note>{note}</Note>
    </Screen>
  );
}
