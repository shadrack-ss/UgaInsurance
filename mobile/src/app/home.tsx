import { router } from 'expo-router';
import { useEffect, useState } from 'react';
import { Text, View } from 'react-native';
import { api, ApiError, Me } from '../api';
import { Body, Button, Card, Note, Screen, Title } from '../components/ui';
import { logOut, token } from '../session';
import { colors, type } from '../theme';

/**
 * Signed in. Day 2 shows who is signed in and asks again when the privacy notice has changed
 * (FR-A-09); products, policies and claims arrive from Day 4.
 */
export default function Home() {
  const [me, setMe] = useState<Me | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    let live = true;
    token()
      .then((t) => (t ? api.me(t) : null))
      .then((m) => {
        if (!live) return;
        if (m) setMe(m);
        else router.replace('/login');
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
    <Screen title="UgaInsurance" back={false} actions={
      <Button label="Log out" variant="secondary" onPress={async () => { await logOut(); router.replace('/login'); }} />}>
      <Title>{me ? `Hello, ${me.firstName}` : ' '}</Title>
      {me && (
        <View style={{ gap: 12 }}>
          <Body>You are signed in as {me.firstName} {me.middleName ? `${me.middleName} ` : ''}{me.surname} ({me.phone}).</Body>
          <Note>Products, your policies and claims will appear here.</Note>
        </View>
      )}
      {error && <Note tone="error" icon="info">{error}</Note>}
    </Screen>
  );
}
