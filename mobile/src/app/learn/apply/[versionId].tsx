import { router, useLocalSearchParams } from 'expo-router';
import { useEffect, useState } from 'react';
import { Body, Button, Note, Screen, Title } from '../../../components/ui';
import { token } from '../../../session';

/**
 * Where Apply and Ask a question lead from the finish screen. Someone without an account signs
 * up first (FR-A-01). The proposal form arrives on Day 5 and questions to staff later (FR-L-14),
 * so a signed-in client is told so plainly instead of seeing a dead button.
 */
export default function ApplyNext() {
  const { ask } = useLocalSearchParams<{ versionId: string; ask?: string }>();
  const [signedIn, setSignedIn] = useState<boolean | null>(null);
  useEffect(() => { token().then((t) => setSignedIn(!!t)); }, []);
  const asking = ask === '1';

  if (signedIn === false) {
    return (
      <Screen title={asking ? 'Ask a question' : 'Apply'} actions={<>
        <Button label="Create an account" onPress={() => router.push('/')} />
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
  return (
    <Screen title={asking ? 'Ask a question' : 'Apply'} actions={<Button label="Back to products" onPress={() => router.replace('/learn')} />}>
      <Title>{asking ? 'Questions are coming soon' : 'Applications open soon'}</Title>
      <Note icon="info">
        {asking
          ? 'Sending questions to the insurer from the app is not ready yet. Your reading is saved.'
          : 'Applying from the app is not ready yet. Your reading is saved, so you can apply from here once it opens.'}
      </Note>
    </Screen>
  );
}
