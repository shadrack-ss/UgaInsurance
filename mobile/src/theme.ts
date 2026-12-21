/** Design tokens from the Figma file "UgaInsurance – App screens" (colour variables and text). */
export const colors = {
  primary: '#276b66',
  primarySoft: '#e3efec',
  onPrimary: '#ffffff',
  ink: '#0f2a2e',
  text: '#1b2a2c',
  textMuted: '#556062',
  bg: '#e8e5da',
  surface: '#faf8f1',
  border: '#e2ded3',
  accent: '#a04c10',
  /** A brighter orange for large headings only: 3.3:1 on the page, enough for large text but not for small. */
  orange: '#d4520a',
  danger: '#a3261b',
  dangerSoft: '#f8e6e3',
  disabled: '#9fbfbb',
};

/** Headings use Open Sans, everything else Nunito Sans (loaded in app/_layout.tsx). */
export const fonts = {
  heading: 'OpenSans_700Bold',
  /** A lighter heading, used on the Home hero. */
  headingLight: 'OpenSans_600SemiBold',
  regular: 'NunitoSans_400Regular',
  semibold: 'NunitoSans_600SemiBold',
  bold: 'NunitoSans_700Bold',
  extrabold: 'NunitoSans_800ExtraBold',
};

export const type = {
  title: { fontFamily: fonts.heading, fontSize: 20, lineHeight: 27, color: colors.ink },
  subtitle: { fontFamily: fonts.heading, fontSize: 18, lineHeight: 24, color: colors.ink },
  body: { fontFamily: fonts.regular, fontSize: 14, lineHeight: 20, color: colors.text },
  label: { fontFamily: fonts.bold, fontSize: 13, lineHeight: 18, color: colors.ink },
  small: { fontFamily: fonts.semibold, fontSize: 12, lineHeight: 16, color: colors.textMuted },
  link: { fontFamily: fonts.bold, fontSize: 14, color: colors.primary },
} as const;
