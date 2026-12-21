import { router, usePathname } from 'expo-router';
import { ReactNode, useEffect, useState } from 'react';
import { Image, ImageSourcePropType, Modal, Pressable, StyleSheet, Text, View } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { StatusBar } from 'expo-status-bar';
import { Category, CATEGORY_NAMES, clearProgress, Local, Point, Scores, Version } from '../learn';
import { logOut, token } from '../session';
import { colors, fonts, type } from '../theme';
import { TermText } from './Glossary';
import { Pop } from './motion';
import { Icon, IconName } from './Icon';

export const tones = {
  covered: { dot: '#2f7d4f', soft: '#e4f1e8' },
  not_covered: { dot: colors.accent, soft: '#f8eadf' },
  limit: { dot: colors.primary, soft: colors.primarySoft },
  neutral: { dot: colors.textMuted, soft: colors.bg },
};

export const understoodSoft = '#f8eadf';

/**
 * Read % and Understood x of y, side by side and never merged (FR-L-04). When the cards and answers are given, each
 * chip can be tapped: a sheet explains the number and lists what makes it up, and tapping a line opens that card.
 */
export function ScoreChips({ s, extra, v, p, onGoTo }: {
  s: Scores; extra?: string; v?: Version; p?: Local; onGoTo?: (position: number) => void;
}) {
  const [sheet, setSheet] = useState<'read' | 'understood' | null>(null);
  const tappable = !!v && !!p;
  const go = (position: number) => { setSheet(null); onGoTo?.(position); };
  const keyFacts = v ? v.cards.filter((c) => c.keyFact) : [];
  const checked = v ? v.cards.filter((c) => c.check) : [];
  return (
    <View style={st.chips}>
      <Pressable disabled={!tappable} onPress={() => setSheet('read')} style={[st.chip, { backgroundColor: colors.primary }]}
        accessibilityRole={tappable ? 'button' : undefined} accessibilityHint={tappable ? 'Shows which cards you have read' : undefined}
        accessibilityLabel={`Read ${s.readPercent} percent, ${s.keyFactsRead} of ${s.keyFactCards} key-fact cards`}>
        <Text style={[st.chipText, { color: '#ffffff' }]}>Read {s.readPercent}%{tappable ? '  ›' : ''}</Text>
      </Pressable>
      {s.checks > 0 && (
        <Pressable disabled={!tappable} onPress={() => setSheet('understood')} style={[st.chip, { backgroundColor: colors.accent }]}
          accessibilityRole={tappable ? 'button' : undefined} accessibilityHint={tappable ? 'Shows your answers to the checks' : undefined}
          accessibilityLabel={`Understood ${s.understood} of ${s.checks} checks`}>
          <Text style={[st.chipText, { color: '#ffffff' }]}>Understood {s.understood} of {s.checks}{tappable ? '  ›' : ''}</Text>
        </Pressable>
      )}
      {extra && <Text style={[type.small, { alignSelf: 'center' }]}>{extra}</Text>}
      <Modal visible={sheet !== null} transparent animationType="slide" onRequestClose={() => setSheet(null)}>
        <Pressable style={st.sheetBack} onPress={() => setSheet(null)} accessibilityLabel="Close">
          <Pressable style={st.sheet} onPress={() => undefined} accessibilityViewIsModal>
            {sheet === 'read' && v && p && (
              <>
                <Text style={st.sheetTitle}>Read {s.readPercent}%</Text>
                <Text style={type.body}>You have read {s.keyFactsRead} of {s.keyFactCards} key cards. Everyone reads these. The optional cards are not counted.</Text>
                {keyFacts.map((c) => {
                  const done = p.viewed.includes(c.id);
                  return (
                    <Pressable key={c.id} style={st.sheetRow} onPress={() => go(c.position)} accessibilityRole="button"
                      accessibilityLabel={`Card ${c.position}, ${c.title}, ${done ? 'read' : 'not read yet'}`}>
                      <View style={[st.sheetMark, done && { backgroundColor: colors.primary }]}>
                        {done && <Icon name="check" size={14} color={colors.onPrimary} />}
                      </View>
                      <Text style={st.sheetRowText}>{c.position}. {c.title}</Text>
                    </Pressable>
                  );
                })}
              </>
            )}
            {sheet === 'understood' && v && p && (
              <>
                <Text style={st.sheetTitle}>Understood {s.understood} of {s.checks}</Text>
                <Text style={type.body}>A check counts when you answer it right the first time. You can try again to learn, but the first answer is the one that counts.</Text>
                {checked.map((c) => {
                  const answered = c.check!.id in p.answers;
                  const right = answered && p.answers[c.check!.id] === c.check!.correctIndex;
                  return (
                    <Pressable key={c.id} style={st.sheetRow} onPress={() => go(c.position)} accessibilityRole="button"
                      accessibilityLabel={`${c.check!.question}. ${!answered ? 'Not answered yet' : right ? 'Right first time' : 'Not right first time'}`}>
                      <View style={[st.sheetMark, right && { backgroundColor: colors.primary }, answered && !right && { backgroundColor: colors.danger }]}>
                        {answered && <Icon name={right ? 'check' : 'close'} size={14} color={colors.onPrimary} />}
                      </View>
                      <View style={{ flex: 1 }}>
                        <Text style={st.sheetRowText}>{c.check!.question}</Text>
                        <Text style={type.small}>{!answered ? 'Not answered yet' : right ? 'Right first time' : 'Not right first time: read the card again'}</Text>
                      </View>
                    </Pressable>
                  );
                })}
              </>
            )}
            <Pressable style={st.sheetClose} onPress={() => setSheet(null)} accessibilityRole="button">
              <Text style={type.link}>Close</Text>
            </Pressable>
          </Pressable>
        </Pressable>
      </Modal>
    </View>
  );
}

const CATEGORY_ICON: Record<Category, IconName> = {
  motor: 'car', fire_property: 'home', marine: 'globe', personal_accident: 'umbrella', health: 'heart', life: 'people',
  funeral: 'people', agriculture: 'leaf', micro: 'shield',
};

/**
 * A picture for each kind of cover, bundled with the app until products carry their own images
 * (FR-L-10, Could). Funeral, Motor and Personal accident are photos; Health and Property
 * are illustrations from the Figma file. Credits: assets/products/CREDITS.md.
 */
export const CATEGORY_PICTURE: Partial<Record<Category, ImageSourcePropType>> = {
  funeral: require('../../assets/products/funeral.jpg'),
  motor: require('../../assets/products/motor.jpg'),
  personal_accident: require('../../assets/products/personal_accident.jpg'),
  health: require('../../assets/products/health.jpg'),
  fire_property: require('../../assets/products/fire_property.jpg'),
};

/** The product picture, or an icon on a soft panel for a kind of cover without one. */
export function CategoryBanner({ category, height = 120, rounded = false }: { category: Category; height?: number; rounded?: boolean }) {
  const picture = CATEGORY_PICTURE[category];
  if (picture) {
    return (
      <Image source={picture} resizeMode="cover" accessibilityIgnoresInvertColors
        style={[{ width: '100%', height }, rounded && { borderRadius: 16 }]} />
    );
  }
  return (
    <View style={[st.banner, { height }, rounded && { borderRadius: 16 }]} accessibilityElementsHidden importantForAccessibility="no-hide-descendants">
      <View style={st.bannerCircle}><Icon name={CATEGORY_ICON[category] ?? 'shield'} size={36} color={colors.primary} /></View>
    </View>
  );
}

export function categoryName(c: Category): string {
  return CATEGORY_NAMES[c] ?? c;
}

/** "label: text" points with a coloured dot by tone (Figma 02, 16). */
export function Points({ points }: { points: Point[] }) {
  return (
    <View style={{ gap: 14 }}>
      {points.map((p, i) => {
        const tone = tones[(p.tone as keyof typeof tones) ?? 'neutral'] ?? tones.neutral;
        return (
          <View key={i} style={{ flexDirection: 'row', gap: 12 }}>
            <View style={[st.dot, { backgroundColor: tone.dot }]} />
            <View style={{ flex: 1, gap: 2 }}>
              {!!p.label && <TermText style={st.pointLabel}>{p.label}</TermText>}
              {!!p.text && <TermText style={type.body}>{p.text}</TermText>}
            </View>
          </View>
        );
      })}
    </View>
  );
}

/**
 * The menu at the top right of the main screens. Help lives here, with the things a person looks for outside the four
 * tabs: their rights over their data, the language, and signing in or out. What is listed depends on whether the
 * phone has an account signed in.
 */
function MenuButton() {
  const [open, setOpen] = useState(false);
  const [signedIn, setSignedIn] = useState(false);
  useEffect(() => { if (open) token().then((t) => setSignedIn(!!t)); }, [open]);
  const go = (path: string) => { setOpen(false); router.push(path as never); };
  const items: { label: string; icon: IconName; run: () => void }[] = [
    { label: 'Help', icon: 'help', run: () => go('/help') },
    ...(signedIn ? [{ label: 'Complaints and my data', icon: 'scale' as IconName, run: () => go('/rights') }] : []),
    { label: 'Language', icon: 'globe', run: () => go('/language') },
    ...(signedIn
      ? [{ label: 'Log out', icon: 'lock' as IconName, run: async () => { setOpen(false); await logOut(); await clearProgress(); router.replace('/login'); } }]
      : [{ label: 'Log in', icon: 'lock' as IconName, run: () => go('/login') }, { label: 'Create an account', icon: 'people' as IconName, run: () => go('/signup/phone') }]),
  ];
  return (
    <>
      <Pressable style={st.menuButton} onPress={() => setOpen(true)} accessibilityRole="button" accessibilityLabel="Menu" hitSlop={6}>
        <Icon name="menu" size={26} color={colors.ink} />
      </Pressable>
      <Modal visible={open} transparent animationType="fade" onRequestClose={() => setOpen(false)}>
        <Pressable style={st.menuBack} onPress={() => setOpen(false)} accessibilityLabel="Close the menu">
          <View style={st.menuPanel} accessibilityViewIsModal>
            {items.map((it) => (
              <Pressable key={it.label} style={st.menuItem} onPress={it.run} accessibilityRole="menuitem">
                <Icon name={it.icon} size={20} color={colors.primary} />
                <Text style={st.menuText}>{it.label}</Text>
              </Pressable>
            ))}
          </View>
        </Pressable>
      </Modal>
    </>
  );
}

const TABS: { path: string; label: string; icon: IconName }[] = [
  { path: '/home', label: 'Home', icon: 'home' },
  { path: '/learn', label: 'Learn', icon: 'learn' },
  { path: '/policies', label: 'My policies', icon: 'doc' },
  { path: '/claims', label: 'Claims', icon: 'clipboard' },
];

/**
 * The four tabs along the bottom of the main screens (Figma 01), and a Help button at the top right. Help is not a
 * tab: it is somewhere to go when stuck, so it stays in the same corner on every main screen.
 */
export function TabScreen({ children }: { children: ReactNode }) {
  const path = usePathname();
  const onHelp = path === '/help';
  return (
    <SafeAreaView style={{ flex: 1, backgroundColor: colors.bg }} edges={['top', 'bottom']}>
      <StatusBar style="dark" />
      <View style={st.top}>
        {onHelp ? (
          <Pressable style={st.help} onPress={() => (router.canGoBack() ? router.back() : router.replace('/home'))}
            accessibilityRole="button" accessibilityLabel="Back">
            <Icon name="back" size={22} color={colors.primary} />
            <Text style={st.helpText}>Back</Text>
          </Pressable>
        ) : (
          <View style={st.brand} accessibilityRole="header" accessibilityLabel="UgaInsurance">
            <View style={st.brandMark}><Icon name="shield" size={18} color="#ffffff" /></View>
            <Text style={st.brandName}>UgaInsurance</Text>
          </View>
        )}
        {onHelp ? null : <MenuButton />}
      </View>
      <View style={{ flex: 1 }}>{children}</View>
      <View style={st.tabs} accessibilityRole="tablist">
        {TABS.map((t) => {
          const on = path === t.path;
          return (
            <Pressable key={t.path} style={st.tab} accessibilityRole="tab" accessibilityState={{ selected: on }}
              onPress={() => !on && router.replace(t.path as never)}>
              {on ? <Pop><Icon name={t.icon} size={22} color={colors.primary} /></Pop> : <Icon name={t.icon} size={22} color={colors.textMuted} />}
              <Text style={[st.tabText, on && { color: colors.primary, fontFamily: fonts.extrabold }]}>{t.label}</Text>
            </Pressable>
          );
        })}
      </View>
    </SafeAreaView>
  );
}

const st = StyleSheet.create({
  sheetBack: { flex: 1, backgroundColor: 'rgba(15,42,46,0.4)', justifyContent: 'flex-end' },
  sheet: { backgroundColor: colors.surface, borderTopLeftRadius: 24, borderTopRightRadius: 24, padding: 20, paddingBottom: 28, gap: 10, maxHeight: '80%' },
  sheetTitle: { fontFamily: fonts.heading, fontSize: 19, color: colors.ink },
  sheetRow: { flexDirection: 'row', alignItems: 'center', gap: 12, minHeight: 48, paddingVertical: 6, borderBottomWidth: 1, borderBottomColor: colors.border },
  sheetRowText: { fontFamily: fonts.semibold, fontSize: 14, color: colors.ink },
  sheetMark: { width: 24, height: 24, borderRadius: 12, borderWidth: 2, borderColor: colors.border, alignItems: 'center', justifyContent: 'center' },
  sheetClose: { alignSelf: 'center', minHeight: 44, justifyContent: 'center' },
  chips: { flexDirection: 'row', flexWrap: 'wrap', gap: 8 },
  chip: { borderRadius: 999, paddingHorizontal: 12, paddingVertical: 6 },
  chipText: { fontFamily: fonts.bold, fontSize: 13 },
  banner: { backgroundColor: colors.primarySoft, alignItems: 'center', justifyContent: 'center' },
  bannerCircle: { width: 72, height: 72, borderRadius: 36, backgroundColor: colors.surface, alignItems: 'center', justifyContent: 'center' },
  dot: { width: 8, height: 8, borderRadius: 4, marginTop: 7 },
  pointLabel: { fontFamily: fonts.extrabold, fontSize: 15, color: colors.ink },
  top: { flexDirection: 'row', justifyContent: 'space-between', paddingHorizontal: 16, minHeight: 56, alignItems: 'center', backgroundColor: colors.surface, borderBottomWidth: 1, borderBottomColor: colors.border, marginBottom: 12 },
  menuButton: { width: 44, height: 44, alignItems: 'center', justifyContent: 'center' },
  menuBack: { flex: 1, backgroundColor: 'rgba(15,42,46,0.35)', alignItems: 'flex-end', paddingTop: 76, paddingRight: 12 },
  menuPanel: { width: 240, backgroundColor: colors.surface, borderRadius: 16, paddingVertical: 6, borderWidth: 1, borderColor: colors.border, elevation: 8 },
  menuItem: { flexDirection: 'row', alignItems: 'center', gap: 12, minHeight: 48, paddingHorizontal: 16 },
  menuText: { fontFamily: fonts.semibold, fontSize: 15, color: colors.ink },
  brand: { flexDirection: 'row', alignItems: 'center', gap: 8 },
  brandMark: { width: 30, height: 30, borderRadius: 9, backgroundColor: colors.primary, alignItems: 'center', justifyContent: 'center' },
  brandName: { fontFamily: fonts.heading, fontSize: 17, color: colors.ink },
  help: { flexDirection: 'row', alignItems: 'center', gap: 6, minHeight: 44, paddingHorizontal: 10 },
  helpText: { fontFamily: fonts.bold, fontSize: 14, color: colors.primary },
  tabs: { flexDirection: 'row', borderTopWidth: 1, borderTopColor: colors.border, backgroundColor: colors.surface, paddingTop: 8, paddingBottom: 6 },
  tab: { flex: 1, alignItems: 'center', gap: 3, minHeight: 48, justifyContent: 'center' },
  tabText: { fontFamily: fonts.semibold, fontSize: 12, color: colors.textMuted },
});
