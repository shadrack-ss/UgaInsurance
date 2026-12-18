/**
 * What the client has entered so far in sign-up (Figma 57 → 07 → 07b → 30 → 08 → 38). Kept in
 * memory only: if the app is closed half way, sign-up starts again with a new SMS code.
 */
export type SignUp = {
  language: string;
  phone: string;
  ticket: string;
  firstName: string;
  middleName: string;
  surname: string;
  noticeVersion: string;
  health: boolean;
  analytics: boolean;
  marketing: boolean;
};

export const signUp: SignUp = {
  language: 'en', phone: '', ticket: '', firstName: '', middleName: '', surname: '',
  noticeVersion: '', health: false, analytics: false, marketing: false,
};

/** Between "enter PIN" and "confirm this phone": the PIN waits here, in memory, for the retry. */
export const pending: { phone: string; pin: string } = { phone: '', pin: '' };
