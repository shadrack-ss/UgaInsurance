import { router } from 'expo-router';
import { useEffect, useState } from 'react';
import { ScrollView, Text, View } from 'react-native';
import { api, ApiError, Me } from '../api';
import { TabScreen } from '../components/learn';
import { Body, Button, Card, Note, Screen, Title } from '../components/ui';
import { clearProgress } from '../learn';
import { logOut, token } from '../session';
import { colors, type } from '../theme';

/**
 * Help (the ? at the top right of the main screens): who is signed in, log out, and the notice asked again when the privacy notice
 * has changed (FR-A-09). Someone reading without an account is offered sign-up or log-in.
 * FAQ, toll-free line and profile settings come later (Figma 19, 74).
 */
export default function HelpScreen() {
  const [me, setMe] = useState<Me | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [anonymous, setAnonymous] = useState(false);

  useEffect(() => {
    let live = true;
    token()
      .then((t) => (t ? api.me(t) : null))
      .then((m) => {
        if (!live) return;
        if (m) setMe(m);
        else setAnonymous(true);
      })
      .catch((e: ApiError) => live && setError(e.message));
    return () => { live = false; };
  }, []);

  async function agree() {
    if (!me) return;
    setBusy(true);
    try {
      const t = await token();
      const p = me.privacy;
      const privacy = await api.consent(t!, { noticeVersion: p.noticeVersion, agreed: true, health: p.health, analytics: p.analytics, marketing: p.marketing });
      setMe({ ...me, privacy });
    } catch (e) {
      setError((e as ApiError).message);
    } finally {
      setBusy(false);
    }
  }

  if (me?.privacy.needsReconsent) {
    return (
      <Screen title="Privacy notice" back={false} actions={<Button label="Agree and continue" onPress={agree} busy={busy} />}>
        <Text style={[type.small, { color: colors.accent }]}>OUR PRIVACY NOTICE HAS CHANGED</Text>
        <Title>What changed</Title>
        <Card><Body>{me.privacy.changes ?? 'Your insurer updated its privacy notice.'}</Body></Card>
        <Body>To keep using the app, agree to the new notice (version {me.privacy.noticeVersion}). Your other choices stay as they are.</Body>
        {error && <Note tone="error" icon="info">{error}</Note>}
      </Screen>
    );
  }

  return (
    <TabScreen>
      <ScrollView contentContainerStyle={{ padding: 20, gap: 18 }}>
        <Title>Help</Title>
        {anonymous && (
          <View style={{ gap: 12 }}>
            <Body>You are reading without an account. Create one to apply for cover and keep your place on any phone.</Body>
            <Button label="Create an account" onPress={() => router.push('/signup/phone')} />
            <Button label="Log in" variant="secondary" onPress={() => router.push('/login')} />
          </View>
        )}
        {me && (
          <Card style={{ gap: 6 }}>
            <Text style={type.label}>Signed in</Text>
            <Body>{me.firstName} {me.middleName ? `${me.middleName} ` : ''}{me.surname} · {me.phone}</Body>
          </Card>
        )}
        <Note icon="info">Questions and answers, the toll-free line and your settings will appear here.</Note>
        {me && <Button label="Complaints and my data" variant="secondary" onPress={() => router.push('/rights')} />}
        {me && (
          <Button label="Log out" variant="secondary" onPress={async () => { await logOut(); await clearProgress(); router.replace('/login'); }} />
        )}
        {error && <Note tone="error" icon="info">{error}</Note>}
      </ScrollView>
    </TabScreen>
  );
}
