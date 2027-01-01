# ReelsFlow — Real-Device & Production Setup Checklist

## Already Configured in This Repository
- **Android package ID (`applicationId`):** `com.aistudio.reelsflow.vqkrmx` (`namespace`: `com.example`)
- **Firebase project config (`app/google-services.json`):** Project `gen-lang-client-0578789862` (`323314465930`) with debug SHA-1 `9B:74:D2:8E:04:D7:E8:D9:BC:C7:8D:F1:46:FD:24:FC:FE:D9:42:0B` and Web OAuth client (`client_type: 3`).
- **`default_web_client_id`:** **Not blank** — automatically generated at build time by the `google-services` Gradle plugin into `app/build/generated/res/processDebugGoogleServices/values/values.xml`.
- **Firestore database ID & App Check (`firebase_applet_config.xml`):**
  - Database: `ai-studio-android-reelsflo-507eb430-5b8c-4e66-9c9f-2f0c982eab0d`
  - reCAPTCHA Enterprise site key (release App Check): configured
  - Security rules (`firestore.rules`): zero-trust owner-isolated rules deployed.
  - **Composite indexes:** **None required** — all queries use single-field `orderBy("createdAt", DESCENDING)`.
- **Encrypted OAuth Token Storage (`EncryptedTokenStore.kt`):** Android Keystore AES-256-GCM persistence for short-lived access tokens (no plaintext tokens, refresh tokens, or client secrets in the APK).
- **Instagram HTTPS Backend (`backend/instagram-oauth/`):** Ready to deploy with `/exchange`, `/refresh`, and `/revoke`.
- **Separate CI Workflows:**
  - `.github/workflows/build-apk.yml` → Debug APK (`reelsflow.apk`) using `debug.keystore.base64`
  - `.github/workflows/release-apk-aab.yml` → Signed Release APK + Play Store AAB using GitHub Secrets only.

---

## External Console Steps You Must Complete Manually

### 1. Google Cloud Console (`gen-lang-client-0578789862`)
1. **Enable API:** APIs & Services → Library → **YouTube Data API v3** → **Enable**.
2. **OAuth Consent Screen (Data Access):** Add scopes:
   - `https://www.googleapis.com/auth/youtube.upload`
   - `https://www.googleapis.com/auth/youtube.readonly`
3. **Audience / Test Users:** Add your Gmail (e.g. `reelcoin0@gmail.com`) while in Testing mode. To let *any* Google user connect YouTube, switch to **In Production** and complete Google OAuth verification.
4. **Release Signing SHA-1:** After creating your upload keystore (below), add its **SHA-1** (and Google Play App Signing SHA-1 if publishing) under **Firebase Console → Project Settings → Your Android App → Add fingerprint**, then replace `app/google-services.json` with the updated download.

### 2. Firebase App Check (Release Builds)
1. In **Firebase Console → App Check**, verify reCAPTCHA Enterprise is linked to your Android app for release builds.
2. In debug builds on your own phone, register the debug token printed in Logcat (`DebugAppCheckProviderFactory`) under **App Check → Manage debug tokens** if enforcement is turned on.

### 3. Meta Developer Portal + HTTPS Backend
1. Create a **Business** app at `https://developers.facebook.com/` and add **Instagram API with Instagram Login**.
2. Add redirect URI: `reelsflow://oauth/instagram`.
3. Enable `instagram_business_basic` and add your Instagram Business/Creator account as a Tester.
4. Deploy `backend/instagram-oauth/` to **Cloud Run**, **Render**, or **Railway** with server-side environment variables:
   - `META_APP_ID`
   - `META_APP_SECRET` (never put this in the Android app or commit it to Git)
   - `ALLOWED_REDIRECT_URIS=reelsflow://oauth/instagram`
5. In the ReelsFlow app: open **Settings → Connected Accounts & OAuth**, enter your **Meta App ID** and **HTTPS Backend URL**, tap **Save OAuth Configuration**, then **Connect Instagram**.

### 4. GitHub Secrets for Signed Release APK & Play Store AAB
Generate an upload keystore **once** locally (never commit it to Git):
```bash
keytool -genkeypair -v -keystore my-upload-key.jks -alias upload -keyalg RSA -keysize 2048 -validity 10000
base64 -w 0 my-upload-key.jks
```
In **GitHub Repo → Settings → Secrets and variables → Actions**, add:
- `RELEASE_KEYSTORE_BASE64` — base64 output of `my-upload-key.jks`
- `RELEASE_STORE_PASSWORD` — keystore password
- `RELEASE_KEY_PASSWORD` — key password (alias must be `upload` to match `app/build.gradle.kts`)

Then run **Actions → Build Signed Release APK & AAB → Run workflow** (or push a tag like `v1.0.0`).
Artifacts produced: `reelsflow-release-apk` and `reelsflow-release-aab`.

---

## Honest Feature Scope (Not Faked)
- **AI Content Analysis:** Uses video metadata + 1 optional preview frame (when a local video is attached). It does **not** perform full video/audio track inspection, speech transcription, auto-captions, or video editing.
- **Instagram Discovery:** Fetches only the authenticated user's own Reels/videos via Meta's official Graph API v21.0. Public trending Reels scraping and cookie/password logins are intentionally unsupported.
- **Copyright Gate:** Manual ownership confirmation is mandatory; neither Gemini nor the background worker bypasses it.
- **Real-Device Verification:** Automated builds and JVM unit tests run here, but physical-device Google Sign-In, YouTube Shorts resumable upload, Meta OAuth redirect, and Play Store release signing **must** be executed on your real phone after the console steps above.
