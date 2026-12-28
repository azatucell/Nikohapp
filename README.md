# Nikohapp · Native Android
Original 18+ matrimonial app; Kotlin native Views, Android API 23+, package `uz.nikohapp`. Uzbek, Karakalpak and Russian. No sample profiles or local mock mode.
## Accounts
New accounts use a unique username and password, no email delivery required. The account service allocates an internal Auth identifier and a random one-time recovery code. Save the code securely; resets replace it with a new code. Android Keystore encrypts remembered sessions; passwords are not written to preferences. Existing email/password accounts remain supported after email verification. Email recovery uses PKCE; configure `nikohapp://auth/recovery` in Supabase Auth redirect URLs and a working SMTP provider for public email delivery.
## Backend
Profiles, likes, mutual chats, reports and blocks use the dedicated Supabase database and RLS. The account function has JWT validation, rate limits and service-only hashed codes. Reports are available to the project administrator in Supabase. Notifications are in-app, not OS push.
## Releases
Stable signing certificate and application ID are unchanged. CI verifies signatures, APK metadata, clean installs and in-place updates on Android 6 and 9 before publication. Newer versions update without uninstalling a permanently signed APK. A prior version signed with the old temporary debug certificate must be removed once. Never publish the signing key.
