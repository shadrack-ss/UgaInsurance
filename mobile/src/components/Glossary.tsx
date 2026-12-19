import { createContext, ReactNode, useContext, useMemo, useState } from 'react';
import { Modal, Pressable, StyleSheet, Text, View } from 'react-native';
import { GlossaryEntry } from '../learn';
import { colors, fonts, type } from '../theme';
import { Button } from './ui';

/**
 * Insurance terms in a card open their glossary entry when tapped (FR-L-08, Figma "Overlay ·
 * Glossary: excess"). Each term is marked once in each block of text, with a dotted underline,
 * so the card stays easy to read.
 */

type Ctx = { open: (e: GlossaryEntry) => void };
const GlossaryContext = createContext<Ctx | null>(null);

type Match = { entry: GlossaryEntry; pattern: RegExp };

function escape(s: string): string {
  return s.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
}

/** Wraps one card: provides the sheet, and remembers which terms are already marked. */
export function GlossaryCard({ entries, productTitle, currentPosition, onGoToCard, children }: {
  entries: GlossaryEntry[]; productTitle: string; currentPosition: number; onGoToCard: (position: number) => void;
  children: ReactNode;
}) {
  const [shown, setShown] = useState<GlossaryEntry | null>(null);
  const ctx: Ctx = { open: setShown };
  return (
    <GlossaryContext.Provider value={ctx}>
      <MatchesContext.Provider value={useMatches(entries)}>{children}</MatchesContext.Provider>
      <Modal visible={!!shown} transparent animationType="slide" onRequestClose={() => setShown(null)}>
        <Pressable style={s.backdrop} onPress={() => setShown(null)} accessibilityLabel="Close" />
        {shown && (
          <View style={s.sheet} accessibilityViewIsModal>
            <View style={s.handle} />
            <Text style={s.eyebrow}>GLOSSARY</Text>
            <Text style={type.subtitle} accessibilityRole="header">{shown.term[0].toUpperCase() + shown.term.slice(1)}</Text>
            <Text style={[type.body, { fontSize: 15, lineHeight: 22 }]}>{shown.definition}</Text>
            {!!shown.example && (
              <View style={s.example}>
                <Text style={s.exampleLabel}>ON YOUR {productTitle.toUpperCase()}</Text>
                <Text style={[type.body, { fontSize: 14 }]}>{shown.example}</Text>
              </View>
            )}
            {(shown.alsoCalled || (shown.cardPosition && shown.cardPosition !== currentPosition)) && (
              <Text style={type.small}>
                {shown.alsoCalled ? `Also called ${shown.alsoCalled}. ` : ''}
                {shown.cardPosition && shown.cardPosition !== currentPosition ? (
                  <Text style={type.link} onPress={() => { const p = shown.cardPosition!; setShown(null); onGoToCard(p); }}
                    accessibilityRole="link">More on card {shown.cardPosition}.</Text>
                ) : null}
              </Text>
            )}
            <Button label="Got it" onPress={() => setShown(null)} />
          </View>
        )}
      </Modal>
    </GlossaryContext.Provider>
  );
}

const MatchesContext = createContext<Match[]>([]);

function useMatches(entries: GlossaryEntry[]): Match[] {
  return useMemo(() => entries
    // Longer terms first, so "sum insured" wins over a shorter term inside it
    .flatMap((e) => [e.term, ...e.aliases].map((f) => ({ entry: e, form: f })))
    .sort((a, b) => b.form.length - a.form.length)
    .map(({ entry, form }) => ({ entry, pattern: new RegExp(`(?<![\\p{L}])${escape(form)}(?![\\p{L}])`, 'iu') })), [entries]);
}

/** Text whose glossary terms can be tapped. Use inside a GlossaryCard. */
export function TermText({ children, style, header }: { children: string; style?: object | object[]; header?: boolean }) {
  const ctx = useContext(GlossaryContext);
  const matches = useContext(MatchesContext);
  const role = header ? 'header' as const : undefined;
  if (!ctx || matches.length === 0 || !children) return <Text style={style} accessibilityRole={role}>{children}</Text>;

  const marked = new Set<string>();
  const parts: ReactNode[] = [];
  let rest = children;
  let key = 0;
  for (;;) {
    let best: { index: number; length: number; entry: GlossaryEntry } | null = null;
    for (const m of matches) {
      if (marked.has(m.entry.term)) continue;
      const found = m.pattern.exec(rest);
      if (found && (best === null || found.index < best.index)) best = { index: found.index, length: found[0].length, entry: m.entry };
    }
    if (!best) break;
    marked.add(best.entry.term);
    const entry = best.entry;
    parts.push(rest.slice(0, best.index));
    parts.push(
      <Text key={key++} style={s.term} onPress={() => ctx.open(entry)} accessibilityRole="button"
        accessibilityHint={`Explains ${entry.term}`}>{rest.slice(best.index, best.index + best.length)}</Text>,
    );
    rest = rest.slice(best.index + best.length);
  }
  parts.push(rest);
  return <Text style={style} accessibilityRole={role}>{parts}</Text>;
}

const s = StyleSheet.create({
  backdrop: { flex: 1, backgroundColor: 'rgba(15,42,46,0.45)' },
  sheet: { backgroundColor: colors.surface, borderTopLeftRadius: 24, borderTopRightRadius: 24, padding: 20, paddingBottom: 28, gap: 14 },
  handle: { alignSelf: 'center', width: 40, height: 4, borderRadius: 2, backgroundColor: colors.border },
  eyebrow: { fontFamily: fonts.extrabold, fontSize: 12, letterSpacing: 1, color: colors.accent },
  example: { backgroundColor: colors.primarySoft, borderRadius: 12, padding: 12, gap: 4 },
  exampleLabel: { fontFamily: fonts.extrabold, fontSize: 11, letterSpacing: 0.6, color: colors.primary },
  term: { textDecorationLine: 'underline', textDecorationStyle: 'dotted', textDecorationColor: colors.primary },
});
