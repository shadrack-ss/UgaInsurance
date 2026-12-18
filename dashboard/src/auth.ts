import { User, UserManager, WebStorageStateStore } from 'oidc-client-ts'

/**
 * Staff sign in through the insurer's identity provider with OpenID Connect and PKCE; the
 * dashboard never sees a password (SRS FR-A-07). In development the provider is the local
 * Keycloak realm. For Google Workspace or Microsoft Entra ID set VITE_OIDC_AUTHORITY and
 * VITE_OIDC_CLIENT_ID to the values on the insurer's Security and sign-in screen (Figma 102).
 */
export const INSURER = import.meta.env.VITE_INSURER ?? 'demo'

export const oidc = new UserManager({
  authority: import.meta.env.VITE_OIDC_AUTHORITY ?? 'http://localhost:8180/realms/ugainsurance',
  client_id: import.meta.env.VITE_OIDC_CLIENT_ID ?? 'ugainsurance-dashboard',
  redirect_uri: `${window.location.origin}/callback`,
  post_logout_redirect_uri: `${window.location.origin}/`,
  response_type: 'code',
  scope: 'openid profile email',
  // Session storage: closing the browser ends the dashboard session
  userStore: new WebStorageStateStore({ store: window.sessionStorage }),
  automaticSilentRenew: true,
})

export type StaffMe = {
  id: string
  firstName: string
  middleName: string | null
  surname: string
  email: string
  role: string
  approvalLimitUgx: number
  healthAccess: boolean
  permissions: string[]
}

export type Problem = { status: number; code: string; message: string }

/** The API's answer to "who am I?" after sign-in: the staff record, or why there is no access. */
export async function fetchStaffMe(user: User): Promise<StaffMe | Problem> {
  const res = await fetch('/v1/staff/me', {
    headers: { Authorization: `Bearer ${user.access_token}`, 'X-Insurer': INSURER },
  })
  const body = await res.json().catch(() => ({}))
  if (res.ok) return body as StaffMe
  return { status: res.status, code: body.code ?? 'error', message: body.message ?? 'Something went wrong' }
}

export const ROLE_NAMES: Record<string, string> = {
  underwriter: 'Underwriter',
  claims_officer: 'Claims officer',
  claims_manager: 'Claims manager',
  content_editor: 'Content editor',
  compliance_officer: 'Compliance officer',
  finance_officer: 'Finance officer',
  administrator: 'Administrator',
}
