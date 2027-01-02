# ReelsFlow OAuth Real Setup Guide

## 1. YouTube Upload OAuth (`youtube.upload`) — Already Built Natively
ReelsFlow now uses Google's official **Identity Services `AuthorizationClient`** directly with your registered Android OAuth client from `app/google-services.json` (`com.aistudio.reelsflow.vqkrmx`). **No manual Client ID entry is needed in the app.**

To allow live uploads on your Google account, enable these in Google Cloud Console for project **`gen-lang-client-0578789862`**:
1. Open **APIs & Services → Library**, search **YouTube Data API v3**, and click **Enable**.
2. Open **Google Auth Platform / OAuth consent screen → Data Access (Scopes)** and add:
   - `https://www.googleapis.com/auth/youtube.upload`
   - `https://www.googleapis.com/auth/youtube.readonly`
3. Under **Audience / Test users**, add your Gmail account (e.g. `reelcoin0@gmail.com`).
4. In the app, tap **Connect YouTube Channel** — Google's native consent sheet opens directly.

## 2. Official Instagram OAuth (Meta) — Backend Ready to Deploy
Meta requires your `META_APP_SECRET` to stay strictly on a secure HTTPS server (never inside an Android APK).

### Step A: Meta Developer Portal
1. Create a Meta App (Business type) at `https://developers.facebook.com/`.
2. Add the **Instagram** product (**Instagram API with Instagram Login**).
3. First deploy this backend (Step B) to get your HTTPS URL (e.g. `https://your-service.run.app`).
4. In Meta's **Valid OAuth Redirect URIs**, add: `https://your-service.run.app/api/oauth/instagram/callback`
   *(Meta rejects custom schemes like `reelsflow://...`; this backend's `/api/oauth/instagram/callback` route securely forwards the login back to the app).*
5. Copy your **Instagram App ID** and **Instagram App Secret**.
6. Request / enable `instagram_business_basic` and add your Instagram Business/Creator account as a Tester.

### Step B: Deploy This Backend (`/backend/instagram-oauth`)
Deploy this folder to **Google Cloud Run**, **Render**, or **Railway** with environment variables:
- `META_APP_ID` = your Instagram App ID
- `META_APP_SECRET` = your Instagram App Secret (kept server-side only)
- `ALLOWED_REDIRECT_URIS` = `https://your-service.run.app/api/oauth/instagram/callback`

### Step C: Connect in ReelsFlow App
1. Open **Settings → Connected Accounts & OAuth**.
2. Enter your **Meta / Instagram App ID** and your deployed **HTTPS backend URL** (e.g. `https://your-service.run.app`).
3. Tap **Save OAuth Configuration** (or tap **Connect Instagram** directly — it saves automatically).
4. After login, open **Discover → My Instagram Reels** to load and import your own authorized Instagram videos into the AI Analyzer & YouTube Shorts pipeline.
