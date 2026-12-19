import { useLocalSearchParams } from 'expo-router';
import { useEffect, useState } from 'react';
import { ActivityIndicator, Text } from 'react-native';
import { ApiError } from '../../../api';
import { Note, Screen } from '../../../components/ui';
import { wording, Wording } from '../../../learn';
import { colors, type } from '../../../theme';

/** The full policy wording behind the cards, one tap away (FR-L-06). Saved on the phone once opened. */
export default function PolicyWording() {
  const { versionId } = useLocalSearchParams<{ versionId: string }>();
  const [w, setW] = useState<Wording | null>(null);
  const [error, setError] = useState<string | null>(null);
  useEffect(() => { wording(versionId).then(setW).catch((e: ApiError) => setError(e.message)); }, [versionId]);
  return (
    <Screen title="Full policy wording">
      {error && <Note tone="error" icon="info">{error}</Note>}
      {!w && !error && <ActivityIndicator color={colors.primary} accessibilityLabel="Loading" />}
      {w && (
        <>
          <Text style={type.subtitle} accessibilityRole="header">{w.title}</Text>
          <Text style={type.small}>Version {w.versionNo}. The cards summarise this wording; if they differ, the wording applies.</Text>
          <Text style={[type.body, { fontSize: 15, lineHeight: 23 }]} selectable>{w.text}</Text>
        </>
      )}
    </Screen>
  );
}
