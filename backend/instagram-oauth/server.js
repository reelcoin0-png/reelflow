"use strict";

const express = require("express");

const app = express();
app.disable("x-powered-by");
app.use(express.json({ limit: "16kb" }));

// Baseline security headers
app.use((req, res, next) => {
  res.setHeader("X-Content-Type-Options", "nosniff");
  res.setHeader("X-Frame-Options", "DENY");
  res.setHeader("Cache-Control", "no-store");
  res.setHeader("Referrer-Policy", "no-referrer");
  next();
});

const META_APP_ID = (process.env.META_APP_ID || "").trim();
const META_APP_SECRET = (process.env.META_APP_SECRET || "").trim();
const APP_DEEP_LINK = "reelsflow://oauth/instagram";
const ALLOWED_REDIRECT_URIS = new Set(
  (process.env.ALLOWED_REDIRECT_URIS || APP_DEEP_LINK)
    .split(",")
    .map((u) => u.trim())
    .filter(Boolean)
);

function isAllowedRedirectUri(uri, req) {
  const clean = uri.trim();
  if (ALLOWED_REDIRECT_URIS.has(clean)) return true;
  // Also allow this server's own HTTPS callback bridge URL (required by Meta Developer Portal)
  const host = (req.headers["x-forwarded-host"] || req.headers.host || "").split(",")[0].trim();
  if (host) {
    const selfHttpsCallback = `https://${host}/api/oauth/instagram/callback`;
    if (clean === selfHttpsCallback) return true;
  }
  return false;
}

function escapeHtml(value) {
  return String(value)
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
    .replace(/'/g, "&#39;");
}

function requireMetaConfig(res) {
  if (!META_APP_ID || !META_APP_SECRET) {
    res.status(503).json({
      error: "backend_not_configured",
      message: "Set META_APP_ID and META_APP_SECRET in server environment variables.",
    });
    return false;
  }
  return true;
}

app.get("/health", (_req, res) => {
  res.json({
    ok: true,
    service: "reelsflow-instagram-oauth-backend",
    configured: Boolean(META_APP_ID && META_APP_SECRET),
  });
});

/**
 * GET /api/oauth/instagram/callback
 * Meta Developer Portal strictly requires an HTTPS Valid OAuth Redirect URI.
 * This bridge receives Meta's callback and forwards code/state (or error) to the Android app deep link.
 */
app.get("/api/oauth/instagram/callback", (req, res) => {
  const rawCode = typeof req.query.code === "string" ? req.query.code.trim().replace(/#_$/, "") : "";
  const state = typeof req.query.state === "string" ? req.query.state.trim() : "";
  const error = typeof req.query.error === "string" ? req.query.error.trim() : "";
  const errorDesc = typeof req.query.error_description === "string" ? req.query.error_description.trim() : "";

  const params = new URLSearchParams();
  if (error) {
    params.set("error", error);
    if (errorDesc) params.set("error_description", errorDesc);
  } else if (rawCode) {
    params.set("code", rawCode);
  } else {
    params.set("error", "missing_code");
    params.set("error_description", "Meta did not return an authorization code.");
  }
  if (state) params.set("state", state);

  const deepLink = `${APP_DEEP_LINK}?${params.toString()}`;
  const safeDeepLink = escapeHtml(deepLink);
  res.setHeader("Content-Type", "text/html; charset=utf-8");
  return res.status(200).send(`<!doctype html>
<html lang="en">
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width,initial-scale=1" />
  <title>Returning to ReelsFlow</title>
  <meta http-equiv="refresh" content="0;url=${safeDeepLink}" />
</head>
<body style="font-family:sans-serif;background:#0b0b0c;color:#f5f5f5;display:flex;align-items:center;justify-content:center;min-height:100vh;margin:0;padding:24px;text-align:center;">
  <div>
    <h2 style="margin-bottom:12px;">Returning to ReelsFlow...</h2>
    <p style="color:#a1a1aa;margin-bottom:20px;">If the app does not open automatically, tap the button below.</p>
    <a href="${safeDeepLink}" style="display:inline-block;padding:12px 20px;border-radius:12px;background:#ffffff;color:#0b0b0c;text-decoration:none;font-weight:700;">Open ReelsFlow</a>
  </div>
</body>
</html>`);
});

/**
 * POST /api/oauth/instagram/exchange
 * Body: { code: string, redirectUri: string, state: string }
 * Exchanges official Meta authorization code for a short-lived token,
 * upgrades it to a 60-day long-lived Instagram Graph API token,
 * and reads the authenticated creator's username.
 */
app.post("/api/oauth/instagram/exchange", async (req, res) => {
  if (!requireMetaConfig(res)) return;

  const { code, redirectUri, state } = req.body || {};
  const cleanCode = typeof code === "string" ? code.trim().replace(/#_$/, "") : "";
  if (cleanCode.length < 5 || cleanCode.length > 2048) {
    return res.status(400).json({ error: "invalid_code", message: "Missing or invalid authorization code." });
  }
  if (typeof redirectUri !== "string" || !isAllowedRedirectUri(redirectUri, req)) {
    return res.status(400).json({ error: "invalid_redirect_uri", message: "Redirect URI is not allowlisted." });
  }
  if (typeof state !== "string" || state.trim().length < 8 || state.length > 256) {
    return res.status(400).json({ error: "invalid_state", message: "Missing CSRF state token." });
  }

  try {
    // 1. Exchange authorization code for short-lived token (META_APP_SECRET stays on server)
    const tokenForm = new URLSearchParams({
      client_id: META_APP_ID,
      client_secret: META_APP_SECRET,
      grant_type: "authorization_code",
      redirect_uri: redirectUri.trim(),
      code: cleanCode,
    });

    const shortResp = await fetch("https://api.instagram.com/oauth/access_token", {
      method: "POST",
      headers: { "Content-Type": "application/x-www-form-urlencoded" },
      body: tokenForm.toString(),
    });
    const shortData = await shortResp.json();
    if (!shortResp.ok || !shortData.access_token) {
      return res.status(502).json({
        error: "short_token_exchange_failed",
        message: shortData.error_message || "Meta rejected the authorization code exchange.",
      });
    }

    // 2. Upgrade short-lived token to long-lived (~60 days) token
    const longUrl = new URL("https://graph.instagram.com/access_token");
    longUrl.searchParams.set("grant_type", "ig_exchange_token");
    longUrl.searchParams.set("client_secret", META_APP_SECRET);
    longUrl.searchParams.set("access_token", shortData.access_token);

    let activeToken = shortData.access_token;
    let expiresIn = 3600;
    const longResp = await fetch(longUrl.toString());
    if (longResp.ok) {
      const longData = await longResp.json();
      if (longData.access_token) {
        activeToken = longData.access_token;
        expiresIn = Number(longData.expires_in) || 5184000;
      }
    }

    // 3. Read authenticated Instagram profile metadata (username) via Authorization header
    let username = null;
    const profileResp = await fetch(
      "https://graph.instagram.com/v21.0/me?fields=id,username,account_type",
      { headers: { Authorization: `Bearer ${activeToken}` } }
    );
    if (profileResp.ok) {
      const profileData = await profileResp.json();
      username = typeof profileData.username === "string" ? profileData.username : null;
    }

    const expiryDate = new Date(Date.now() + expiresIn * 1000);
    const expiryLabel = `Expires ${expiryDate.toISOString().slice(0, 10)}`;

    return res.json({
      access_token: activeToken,
      expires_in: expiresIn,
      username,
      expires_at_label: expiryLabel,
    });
  } catch (_err) {
    return res.status(500).json({
      error: "exchange_error",
      message: "Internal error while contacting Meta OAuth endpoints.",
    });
  }
});

/**
 * POST /api/oauth/instagram/refresh
 * Header: Authorization: Bearer <long_lived_token>
 */
app.post("/api/oauth/instagram/refresh", async (req, res) => {
  const authHeader = req.headers.authorization || "";
  const match = authHeader.match(/^Bearer\s+(.+)$/i);
  if (!match) {
    return res.status(401).json({ error: "missing_bearer_token" });
  }
  const currentToken = match[1].trim();
  try {
    const refreshUrl = new URL("https://graph.instagram.com/refresh_access_token");
    refreshUrl.searchParams.set("grant_type", "ig_refresh_token");
    refreshUrl.searchParams.set("access_token", currentToken);
    const resp = await fetch(refreshUrl.toString());
    const data = await resp.json();
    if (!resp.ok || !data.access_token) {
      return res.status(502).json({
        error: "refresh_failed",
        message: "Instagram token refresh rejected. Ask user to reconnect.",
      });
    }
    const expiresIn = Number(data.expires_in) || 5184000;
    const expiryDate = new Date(Date.now() + expiresIn * 1000);
    return res.json({
      access_token: data.access_token,
      expires_in: expiresIn,
      expires_at_label: `Expires ${expiryDate.toISOString().slice(0, 10)}`,
    });
  } catch (_err) {
    return res.status(500).json({ error: "refresh_error" });
  }
});

app.post("/api/oauth/instagram/revoke", (_req, res) => {
  // Stateless backend: client clears its in-memory token and user can revoke in Meta Accounts Center.
  return res.json({ ok: true });
});

const port = Number(process.env.PORT) || 8080;
app.listen(port, "0.0.0.0", () => {
  console.log(`ReelsFlow Instagram OAuth backend listening on port ${port}`);
});
