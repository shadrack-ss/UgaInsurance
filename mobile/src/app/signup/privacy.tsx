import { router } from 'expo-router';
import { useEffect, useState } from 'react';
import { Text, View } from 'react-native';
import { api, ApiError } from '../../api';
import { Icon, IconName } from '../../components/Icon';
import { Body, Button, Card, Note, Screen } from '../../components/ui';
import { signUp } from '../../signup';
import { colors, fonts, type } from '../../theme';

const POINTS: { icon: IconName; title: string; text: string }[] = [
  { icon: 'doc', title: 'What we collect', text: 'Phone number, name, ID, photos with time and place, and your answers on forms.' },
  { icon: 'shield', title: 'Why', text: 'To quote, issue and run your policy and claims. Your data is never sold.' },
  { icon: 'people', title: 'Who sees it', text: 'Your insurer’s staff, MTN or Airtel for payments, and the SMS provider.' },
  { icon: 'clock', title: 'How long we keep it', text: 'While your policy runs, then only as long as the law requires.' },
  { icon: 'scale', title: 'Your rights', text: 'See and correct your data, object to how it is used, or complain to the Personal Data Protection Office.' },
];

/** Figma 30 · Privacy in short (FR-A-04: a one-card summary before consent). */
export default function Privacy() {
  const [error, setError] = useState<string | null>(null);
  useEffect(() => {
    api.notice().then((n) => { signUp.noticeVersion = n.version; }).catch((e: ApiError) => setError(e.message));
  }, []);
  return (
    <Screen title="Your privacy" actions={<Button label="Continue" onPress={() => router.push('/signup/consent')} disabled={!!error} />}>
      <Text style={[type.small, { color: colors.accent, fontFamily: fonts.extrabold, letterSpacing: 0.5 }]}>PRIVACY IN SHORT</Text>
      <Text style={type.title} accessibilityRole="header">What happens to your information</Text>
      <Card style={{ gap: 16 }}>
        {POINTS.map((p) => (
          <View key={p.title} style={{ flexDirection: 'row', gap: 12 }}>
            <View style={{ width: 30, height: 30, borderRadius: 8, backgroundColor: colors.primarySoft, alignItems: 'center', justifyContent: 'center' }}>
              <Icon name={p.icon} size={16} color={colors.primary} />
            </View>
            <View style={{ flex: 1, gap: 2 }}>
              <Text style={[type.label, { fontSize: 14 }]}>{p.title}</Text>
              <Body style={{ fontSize: 13, lineHeight: 18 }}>{p.text}</Body>
            </View>
          </View>
        ))}
      </Card>
      {error ? <Note tone="error" icon="info">{error}</Note> : <Text style={type.small}>Next, you choose which optional uses to allow.</Text>}
    </Screen>
  );
}
