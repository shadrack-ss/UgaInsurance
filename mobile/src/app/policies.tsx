import { router } from 'expo-router';
import { ScrollView } from 'react-native';
import { TabScreen } from '../components/learn';
import { Body, Button, Title } from '../components/ui';

/** Figma 18e-style empty state until My policies is built (Days 6-7). */
export default function Tab() {
  return (
    <TabScreen>
      <ScrollView contentContainerStyle={{ padding: 20, gap: 18 }}>
        <Title>My policies</Title>
        <Body>You have no policies yet. Policies you buy appear here, with their full wording and payments.</Body>
        <Button label="Browse cover" onPress={() => router.replace('/learn')} />
      </ScrollView>
    </TabScreen>
  );
}
