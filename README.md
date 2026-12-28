# Nikohapp · Native Android 1.1

Original 18+ matrimonial app; Kotlin native Views (no WebView UI), Android API 23+, package `uz.nikohapp`. Uzbek, Karakalpak and Russian. Dedicated Supabase backend is unchanged. The web assets are retained as reference.

## Installation
The first 1.0 demo was debug-signed with an ephemeral runner key. Android will reject a release signed with a different certificate. Uninstall that first debug demo once, then install the signed 1.1 release. Local demo state is deleted; Supabase authentication and data remain on the server. All future releases MUST use the same private signing bundle, never generate a replacement. Keep the original signing bundle in private storage.

## Secure releases and updates
The signing bundle is encrypted in Supabase Vault. Only the exact main-branch GitHub release workflow may retrieve it using a short-lived verified GitHub OIDC token. Build and signing jobs are separated. The optional `NIKOH_SIGNING_BUNDLE` repository secret remains a fallback; never commit or publish the signing bundle. Workflow uses a monotonic run-number version code and validates the signing certificate against the pinned public fingerprint. A signing or certificate verification failure stops the release; unsigned APKs are never published as updates. The workflow builds a signed APK, verifies it and publishes a stable GitHub release with update.json (package, version, file name, SHA-256). The app checks releases on launch and in Profile, offers Later/Update, downloads and verifies hash, package, newer version and installed signing certificate, then opens Android's installer. Android requires user consent and may require the install-source permission. Updates do not uninstall or erase app data.

## Backend and feature testing
Existing Supabase schema and RLS are in backend/schema.sql. Real signup/sign-in, profile photo, profile list, filters, likes, mutual chat, reports and blocking are integrated. Demo is local with fictional examples. Server admin reviews reports in Supabase Dashboard. Email verification depends on configured mail delivery. In-app counts and refresh are present; OS push and separate admin panel are not included. Test on a physical Android device before any public launch.
