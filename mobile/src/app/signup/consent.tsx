import { router } from 'expo-router';
import { useState } from 'react';
import { Pressable, Text, View } from 'react-native';
import { Icon } from '../../components/Icon';
import { Body, Button, Card, ChoiceRow, Note, Screen, Title } from '../../components/ui';
import { signUp } from '../../signup';
import { colors, fonts } from '../../theme';

/**
 * Figma 08a / 08 · Consent (FR-A-04). Running the cover is needed; health, reading analytics and
 * offers are separate choices, all off until the client turns them on.
 */
export default function Consent() {
  const [health, setHealth] = useState(signUp.health);
  const [analytics, setAnalytics] = useState(signUp.analytics);
  const [marketing, setMarketing] = useState(signUp.marketing);
  const [agreed, setAgreed] = useState(false);
  return (
    <Screen title="Your information" actions={
      <Button label="Agree and continue" disabled={!agreed} onPress={() => {
        Object.assign(signUp, { health, analytics, marketing });
        router.push('/signup/pin');
      }} />}>
      <Title>How your information is used</Title>
      <Body>Your insurer is responsible for your data under the Data Protection and Privacy Act, 2019.</Body>
      <Card style={{ paddingVertical: 4 }}>
        <ChoiceRow icon="shield" title="Run your cover" needed
          detail="Check your application, price cover, assess claims and send SMS updates." />
        <View style={{ height: 1, backgroundColor: colors.border }} />
        <ChoiceRow icon="heart" title="Health details" value={health} onChange={setHealth}
          detail="Needed only for health cover. Asked again each time you apply." />
        <ChoiceRow icon="chart" title="Reading analytics" value={analytics} onChange={setAnalytics}
          detail="Optional. Helps make the cards clearer. Not linked to your name." />
        <ChoiceRow icon="bell" title="Offers and reminders" value={marketing} onChange={setMarketing}
          detail="Optional. Tips and new products, at most twice a week." />
      </Card>
      <Pressable onPress={() => setAgreed(!agreed)} accessibilityRole="checkbox" accessibilityState={{ checked: agreed }}
        style={{ flexDirection: 'row', gap: 12, alignItems: 'flex-start' }}>
        <View style={{ width: 24, height: 24, borderRadius: 6, borderWidth: 1.5, borderColor: agreed ? colors.primary : colors.border,
          backgroundColor: agreed ? colors.primary : colors.surface, alignItems: 'center', justifyContent: 'center' }}>
          {agreed && <Icon name="check" size={16} color={colors.onPrimary} />}
        </View>
        <Text style={{ flex: 1, fontFamily: fonts.bold, fontSize: 14, color: colors.ink }}>
          I have read the privacy summary and agree to the privacy notice.
        </Text>
      </Pressable>
      <Note icon="info">You can see, correct or object to how your data is used from Help › Privacy and my data. Some records must be kept by law.</Note>
    </Screen>
  );
}
