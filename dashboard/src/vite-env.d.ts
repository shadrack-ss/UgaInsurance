/// <reference types="vite/client" />

/**
 * The settings the dashboard reads when it is built: where staff sign in (the insurer's identity provider),
 * which client that provider knows the dashboard as, and which insurer's data it shows. Each insurer's
 * build sets its own; nothing here is secret, because it all ends up in the page.
 */
interface ImportMetaEnv {
  readonly VITE_OIDC_AUTHORITY?: string
  readonly VITE_OIDC_CLIENT_ID?: string
  readonly VITE_INSURER?: string
}
