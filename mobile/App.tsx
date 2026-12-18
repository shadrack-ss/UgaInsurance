import { StatusBar } from 'expo-status-bar';
import { useEffect, useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';

// The API address. The Android emulator reaches your computer at 10.0.2.2; a real phone needs
// your computer's Wi-Fi address. Set EXPO_PUBLIC_API_URL to override.
const API_URL = process.env.EXPO_PUBLIC_API_URL ?? 'http://localhost:8080';

type ApiState = 'checking' | 'up' | 'down';

/** Day 1 shell: shows whether the app can reach the API. Screens arrive from Day 2. */
export default function App() {
  const [api, setApi] = useState<ApiState>('checking');

  useEffect(() => {
    fetch(`${API_URL}/actuator/health`)
      .then((r) => r.json())
      .then((body: { status?: string }) => setApi(body.status === 'UP' ? 'up' : 'down'))
      .catch(() => setApi('down'));
  }, []);

  return (
    <View style={styles.container}>
      <Text style={styles.title} accessibilityRole="header">UgaInsurance</Text>
      <Text style={styles.subtitle}>Understand your cover before you sign</Text>
      <Text style={[styles.badge, styles[api]]} accessibilityLiveRegion="polite">
        API: {api === 'checking' ? 'checking…' : api === 'up' ? 'connected' : 'not reachable'}
      </Text>
      <StatusBar style="auto" />
    </View>
  );
}

const styles = StyleSheet.create({
  container: {
    flex: 1,
    backgroundColor: '#fff',
    alignItems: 'center',
    justifyContent: 'center',
    padding: 24,
  },
  title: { fontSize: 28, fontWeight: '700', color: '#1a1a1a' },
  subtitle: { fontSize: 16, color: '#555', marginTop: 4, marginBottom: 24, textAlign: 'center' },
  badge: { paddingVertical: 6, paddingHorizontal: 12, borderRadius: 6, fontWeight: '600', overflow: 'hidden' },
  checking: { backgroundColor: '#eef1f5', color: '#333' },
  up: { backgroundColor: '#e3f4e8', color: '#11632d' },
  down: { backgroundColor: '#fde8e8', color: '#9b1c1c' },
});
