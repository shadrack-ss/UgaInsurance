import { router } from 'expo-router';
import { Text, View } from 'react-native';
import { longDate, Quote, Renewal, ugx } from '../apply';
import { colors, fonts, type } from '../theme';
import { Body, Card, Note, TextLink } from './ui';

/**
 * FR-M-07: this year's price beside next year's, why it changed, what is different and the new
 * cover period. Waiting periods already served do not start again.
 */
export function RenewalCard({ renewal, quote, versionId }: { renewal: Renewal; quote: Quote | null; versionId: string }) {
  if (!quote) {
    return (
      <Note icon="clock">
        Your cover on policy {renewal.policyNumber} ends on {longDate(renewal.endsOn)}. We are preparing your renewal offer
        and will tell you by SMS and here in the app.
      </Note>
    );
  }
  const next = new Date(quote.coverStart);
  next.setFullYear(next.getFullYear() + 1);
  next.setDate(next.getDate() - 1);
  const added: string[] = [];
  const removed: string[] = [];
  for (const k of ['benefits', 'limits', 'conditions', 'exclusions'] as const) {
    const was = renewal.lastTerms[k] ?? [];
    const now = quote.terms[k] ?? [];
    const label = k === 'exclusions' ? 'Not covered: ' : '';
    added.push(...now.filter((t) => !was.includes(t)).map((t) => label + t));
    removed.push(...was.filter((t) => !now.includes(t) && !renewal.servedTerms.includes(t)).map((t) => label + t));
  }
  // Lines from last year that fell away because their waiting period is over
  const served = Object.values(renewal.lastTerms).flat().filter((t) => renewal.servedTerms.includes(t));
  return (
    <Card style={{ gap: 10 }}>
      <Text style={type.label}>Renewing policy {renewal.policyNumber}</Text>
      <Line label="" was="This year" now="Next year" head />
      <Line label="Premium a year" was={ugx(renewal.lastPremiumUgx)} now={ugx(quote.premiumUgx)} />
      <Line label="Sum insured" was={ugx(renewal.lastSumInsuredUgx)} now={ugx(quote.sumInsuredUgx)} />
      <Line label="Excess per claim" was={ugx(renewal.lastExcessUgx)} now={ugx(quote.excessUgx)} />
      {renewal.note && (
        <View style={{ gap: 2 }}>
          <Text style={type.label}>Why it changed</Text>
          <Body>{renewal.note}</Body>
        </View>
      )}
      {(added.length > 0 || removed.length > 0) && (
        <View style={{ gap: 4 }}>
          <Text style={type.label}>What is different</Text>
          {added.map((t) => <Text key={`+${t}`} style={type.body}>New: {t}</Text>)}
          {removed.map((t) => <Text key={`-${t}`} style={type.body}>No longer: {t}</Text>)}
        </View>
      )}
      {served.length > 0 && (
        <View style={{ gap: 4 }}>
          <Text style={type.label}>Waiting period over: these no longer apply</Text>
          {served.map((t) => <Text key={t} style={type.body}>• {t}</Text>)}
        </View>
      )}
      {renewal.wordingChanged && (
        <View style={{ gap: 4 }}>
          <Body>The policy wording has been updated since you signed.</Body>
          <TextLink label="Read the new wording ›" onPress={() => router.push(`/learn/wording/${versionId}`)} />
        </View>
      )}
      <Body>New cover: {longDate(quote.coverStart)} – {longDate(next.toISOString().slice(0, 10))}</Body>
      <Text style={type.small}>Waiting periods you have already served do not start again.</Text>
    </Card>
  );
}

function Line({ label, was, now, head }: { label: string; was: string; now: string; head?: boolean }) {
  const cell = head ? [type.small, { fontFamily: fonts.extrabold }] : [type.small, { color: colors.ink }];
  return (
    <View style={{ flexDirection: 'row', gap: 8 }} accessible accessibilityLabel={head ? undefined : `${label}: this year ${was}, next year ${now}`}>
      <Text style={[type.small, { flex: 1.1 }]}>{label}</Text>
      <Text style={[...cell, { flex: 1, textAlign: 'right' }]}>{was}</Text>
      <Text style={[...cell, { flex: 1, textAlign: 'right', fontFamily: fonts.bold }]}>{now}</Text>
    </View>
  );
}
