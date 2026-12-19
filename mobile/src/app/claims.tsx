import { router } from 'expo-router';
import { ScrollView } from 'react-native';
import { TabScreen } from '../components/learn';
import { Body, Button, Title } from '../components/ui';

/** Figma 18e-style empty state until Claims is built (Days 6-7). */
export default function Tab() {
  return (
    <TabScreen>
      <ScrollView contentContainerStyle={{ padding: 20, gap: 18 }}>
        <Title>Claims</Title>
        <Body>No claims. Once you have a policy, you report and follow claims here.</Body>
        <Button label="Browse cover" onPress={() => router.replace('/learn')} />
      </ScrollView>
    </TabScreen>
  );
}
