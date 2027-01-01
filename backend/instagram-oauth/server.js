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
const ALLOWED_REDIRECT_URIS = new Set(
  (process.env.ALLOWED_REDIRECT_URIS || "reelsflow://oauth/instagram")
    .split(",")
    .map((u) => u.trim())
    .filter(Boolean)
);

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
 * POST /api/oauth/instagram/exchange
 * Body: { code: string, redirectUri: string, state: string }
 * Exchanges official Meta authorization code for a short-lived token,
 * upgrades it to a 60-day long-lived Instagram Graph API token,
 * and reads the authenticated creator's username.
 */
app.post("/api/oauth/instagram/exchange", async (req, res) => {
  if (!requireMetaConfig(res)) return;

  const { code, redirectUri, state } = req.body || {};
  if (typeof code !== "string" || code.trim().length < 5 || code.length > 2048) {
    return res.status(400).json({ error: "invalid_code", message: "Missing or invalid authorization code." });
  }
  if (typeof redirectUri !== "string" || !ALLOWED_REDIRECT_URIS.has(redirectUri.trim())) {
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
      code: code.trim(),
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
