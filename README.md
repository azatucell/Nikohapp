# Nikohapp · 1.0.0 demo

Original 18+ matrimonial app for Android, Uzbek, Karakalpak and Russian. Native Kotlin Android shell with a local WebView UI; no website dependency for the demo. Application ID: `uz.nikohapp`. Android 6.0+.

## Try it

- Open **Actions → Android demo APK** or **Releases**. The workflow builds a debug-signed APK on each main push, runs the core tests, and publishes a prerelease if successful.
- Select **Demo bilan tanishish** to try sample profiles, filtering, mutual likes, messages, reports, blocking, language and local profile edits. Demo profiles and responses are fictional; no demo data is sent to Supabase.
- Select **Ro‘yxatdan o‘tish** to register a real account. If Supabase requires email verification, confirm the email first and then log in. Create an adult profile to discover other real profiles. New production data starts empty.

## Backend

The dedicated Nikohapp Supabase project is connected via a public publishable key in `app/src/main/assets/config.js`. No server secret is bundled. `backend/schema.sql` contains the actual schema, adult-age check, grants and row-level policies. Reports can be reviewed by authorized project administrators in the Supabase dashboard Table Editor. Other participants cannot read reports. Messages require mutual likes and are hidden after blocking.

Profile images are resized and stored as JPEG data URLs in the profile row (MVP; migrate to private Storage for scale). Email delivery is subject to Supabase Auth configuration and quota. All server user flows must be tested with actual verified accounts before public launch. In-app counts and periodic refresh are implemented; OS push notifications, commercial-release signing, automatic update installation, independent admin app and full account deletion are not included in this demo. Profile deletion removes profile-related rows, not Supabase Auth identity.

## Development

Node 20+, JDK 17, Android SDK 35 and Gradle 8.9.

```sh
node --test tests/*.test.js
gradle :app:assembleDebug
```

For browser UI development:
```sh
python3 -m http.server 8765 --directory app/src/main/assets
```

Production requires stable release signing, privacy/terms review, moderation workflows, age assurance, mail delivery setup, and device testing. Do not distribute the debug APK as a stable production update.
