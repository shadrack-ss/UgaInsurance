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

/**
 * Between steps, in memory only: the PIN waiting for the new-phone retry, and the ticket from a
 * confirmed reset code. Never in the address, where it would land in history.
 */
export const pending: { phone: string; pin: string; ticket: string } = { phone: '', pin: '', ticket: '' };
