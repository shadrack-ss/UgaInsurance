import { router, useLocalSearchParams } from 'expo-router';
import { useEffect, useState } from 'react';
import { ActivityIndicator } from 'react-native';
import { ApiError } from '../../../api';
import { apply } from '../../../apply';
import { Body, Button, Note, Screen, Title } from '../../../components/ui';
import { version } from '../../../learn';
import { token } from '../../../session';
import { colors } from '../../../theme';

/**
 * Apply, Ask a question and Review and sign lead here. Someone without an account signs up first
 * (FR-A-01); a signed-in client goes straight into the application for the version they read.
 * Questions to staff (FR-L-14) and signing (Day 6) are not built yet, and say so plainly.
 */
export default function ApplyNext() {
  const { versionId, ask, sign } = useLocalSearchParams<{ versionId: string; ask?: string; sign?: string }>();
  const [signedIn, setSignedIn] = useState<boolean | null>(null);
  const [error, setError] = useState<string | null>(null);
  const asking = ask === '1';
  const signing = sign === '1';

  useEffect(() => {
    (async () => {
      const t = await token();
      setSignedIn(!!t);
      if (!t || asking || signing) return;
      try {
        const v = (await version(versionId)).data;
        const a = await apply.start(v.productId, v.versionId);
        router.replace(a.status === 'draft' ? `/apply/${a.id}` : `/apply/status/${a.id}`);
      } catch (e) {
        setError((e as ApiError).message);
      }
    })();
  }, [versionId, asking, signing]);

  if (signedIn === false) {
    return (
      <Screen title={asking ? 'Ask a question' : 'Apply'} actions={<>
        <Button label="Create an account" onPress={() => router.push('/signup/phone')} />
        <Button label="I have an account: log in" variant="secondary" onPress={() => router.push('/login')} />
      </>}>
        <Title>First, create your account</Title>
        <Body>
          {asking ? 'To send a question to the insurer' : 'To apply'}, you need an account: your phone number, an SMS code and a
          4-digit PIN. Your reading so far is kept and moves to your account.
        </Body>
      </Screen>
    );
  }
  if (asking || signing) {
    return (
      <Screen title={asking ? 'Ask a question' : 'Review and sign'} actions={<Button label="Back" onPress={() => router.back()} />}>
        <Title>{asking ? 'Questions are coming soon' : 'Signing opens soon'}</Title>
        <Note icon="info">
          {asking ? 'Sending questions to the insurer from the app is not ready yet. Your reading is saved.'
            : 'Reviewing the summary and signing with an SMS code is not ready yet. Your quote is saved until its validity date.'}
        </Note>
      </Screen>
    );
  }
  return (
    <Screen title="Apply">
      {error ? <Note tone="error" icon="info">{error}</Note> : <ActivityIndicator color={colors.primary} accessibilityLabel="Opening your application" />}
    </Screen>
  );
}
