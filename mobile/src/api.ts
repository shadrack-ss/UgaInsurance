/**
 * The UgaInsurance API. The Android emulator reaches your computer at 10.0.2.2 and a real phone
 * needs your computer's Wi-Fi address: set EXPO_PUBLIC_API_URL. The insurer comes from
 * EXPO_PUBLIC_INSURER (each insurer's app build sets its own code).
 */
export const API_URL = process.env.EXPO_PUBLIC_API_URL ?? 'http://localhost:8080';
export const INSURER = process.env.EXPO_PUBLIC_INSURER ?? 'demo';

/** An error in the API's shape (SDD 3.4.3): a code to act on, a message to show, maybe a field. */
export class ApiError extends Error {
  constructor(public status: number, public code: string, message: string, public field?: string) {
    super(message);
  }
}

export async function call<T>(method: string, path: string, body?: unknown, token?: string, headers?: Record<string, string>): Promise<T> {
  let res: Response;
  try {
    res = await fetch(`${API_URL}${path}`, {
      method,
      headers: {
        'Content-Type': 'application/json',
        'X-Insurer': INSURER,
        ...(token ? { Authorization: `Bearer ${token}` } : {}),
        ...headers,
      },
      body: body === undefined ? undefined : JSON.stringify(body),
    });
  } catch {
    throw new ApiError(0, 'offline', 'No connection. Check your data or Wi-Fi and try again.');
  }
  if (res.status === 204) return undefined as T;
  const data = await res.json().catch(() => ({}));
  if (!res.ok) {
    throw new ApiError(res.status, data.code ?? 'error', data.message ?? 'Something went wrong. Try again.', data.field ?? undefined);
  }
  return data as T;
}

export type Purpose = 'register' | 'new_device' | 'reset_pin';

export type Session = {
  accessToken: string;
  expiresIn: number;
  refreshToken: string;
  client: { id: string; firstName: string; surname: string; phone: string };
};

export type PrivacyStatus = {
  noticeVersion: string;
  agreedVersion: string | null;
  needsReconsent: boolean;
  changes: string | null;
  health: boolean;
  analytics: boolean;
  marketing: boolean;
};

export type Me = {
  id: string;
  phone: string;
  firstName: string;
  middleName: string | null;
  surname: string;
  language: string;
  privacy: PrivacyStatus;
};

export const api = {
  sendCode: (phone: string, purpose: Purpose) =>
    call<{ phone: string; expiresInSeconds: number; resendInSeconds: number }>('POST', '/v1/auth/otp', { phone, purpose }),
  verifyCode: (phone: string, purpose: Purpose, code: string) =>
    call<{ ticket: string }>('POST', '/v1/auth/otp/verify', { phone, purpose, code }),
  notice: () => call<{ version: string; changes: string | null }>('GET', '/v1/privacy/notice'),
  register: (body: Record<string, unknown>) => call<Session>('POST', '/v1/auth/register', body),
  logIn: (phone: string, pin: string, deviceId: string, platform: string, ticket?: string) =>
    call<Session>('POST', '/v1/auth/pin', { phone, pin, deviceId, platform, ticket }),
  resetPin: (ticket: string, pin: string, deviceId: string, platform: string) =>
    call<Session>('POST', '/v1/auth/pin/reset', { ticket, pin, deviceId, platform }),
  refresh: (refreshToken: string, deviceId: string) => call<Session>('POST', '/v1/auth/refresh', { refreshToken, deviceId }),
  logOut: (refreshToken: string) => call<void>('POST', '/v1/auth/logout', { refreshToken }),
  me: (token: string) => call<Me>('GET', '/v1/me', undefined, token),
  consent: (token: string, body: { noticeVersion: string; agreed: boolean; health: boolean; analytics: boolean; marketing: boolean }) =>
    call<PrivacyStatus>('POST', '/v1/me/consents', body, token),
};
