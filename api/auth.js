import crypto from "node:crypto";
import {
  DAILY_TOKEN_LIMIT,
  extractBearer,
  getPool,
  getUserQuota,
  hashPassword,
  issueOtp,
  normalizeEmail,
  readBody,
  sendJson,
  setCors,
  signJwt,
  todayUtc,
  verifyJwt,
  verifyPassword,
} from "./_lib.js";

const APP_BASE = "https://donzyx-ide-panel.vercel.app";
const GOOGLE_REDIRECT_URI = `${APP_BASE}/api/auth/google/callback`;
const APP_DEEP_LINK = "donzyxide://auth/callback";

function resolveAction(req) {
  const url = new URL(req.url, APP_BASE);
  const q = url.searchParams.get("action");
  if (q) return q.replace(/^\/+|\/+$/g, "");
  return url.pathname.replace(/^\/api\/auth\/?/, "").replace(/^\/+|\/+$/g, "");
}

function userPayload(row) {
  return {
    id: row.id,
    email: row.email,
    display_name: row.display_name || row.email.split("@")[0],
    email_verified: Boolean(row.email_verified),
    auth_provider: row.auth_provider || "email",
  };
}

export default async function handler(req, res) {
  setCors(res);
  if (req.method === "OPTIONS") {
    res.statusCode = 204;
    return res.end();
  }

  const action = resolveAction(req);
  const pool = getPool();

  try {
    // 1. Health check (live TiDB Cloud query)
    if (req.method === "GET" && (action === "health" || action === "")) {
      const ping = await pool.query("SELECT current_database() AS db, NOW() AS ts");
      return sendJson(res, 200, {
        status: "ok",
        backend: "tidb-cloud-postgres",
        database: ping.rows[0]?.db,
        timestamp: ping.rows[0]?.ts,
        dailyTokenLimit: DAILY_TOKEN_LIMIT,
        googleOAuthConfigured: Boolean(process.env.GOOGLE_CLIENT_ID && process.env.GOOGLE_CLIENT_SECRET),
        smtpConfigured: Boolean(process.env.SMTP_USER && process.env.SMTP_PASS),
      });
    }

    // 2. Register (exact existing-account detection + real 6-digit OTP)
    if (req.method === "POST" && action === "register") {
      const body = await readBody(req);
      const email = normalizeEmail(body.email);
      const password = String(body.password || "");
      const displayName = String(body.display_name || body.displayName || "").trim() || email.split("@")[0];
      const deviceId = String(body.device_id || "").trim();

      if (!email || !email.includes("@")) return sendJson(res, 400, { error: "Enter a valid email address." });
      if (password.length < 8) return sendJson(res, 400, { error: "Password must be at least 8 characters." });

      const existing = await pool.query(
        "SELECT id, email, email_verified, auth_provider FROM users WHERE email = $1",
        [email]
      );

      if (existing.rows.length > 0 && existing.rows[0].email_verified) {
        return sendJson(res, 409, {
          error: "This email is already registered. Please Sign In (or use 'Sign in with Email OTP' / 'Forgot password?').",
        });
      }

      const pwHash = hashPassword(password);
      if (existing.rows.length > 0) {
        // Existing unverified account: refresh password & send a brand new 6-digit OTP
        await pool.query(
          "UPDATE users SET display_name = $1, password_hash = $2, device_id = $3, updated_at = NOW() WHERE email = $4",
          [displayName, pwHash, deviceId, email]
        );
      } else {
        await pool.query(
          "INSERT INTO users (id, email, display_name, password_hash, auth_provider, email_verified, device_id) VALUES ($1, $2, $3, $4, 'email', FALSE, $5)",
          [crypto.randomUUID(), email, displayName, pwHash, deviceId]
        );
      }

      await issueOtp(pool, email, "signup");
      return sendJson(res, 200, {
        otp_required: true,
        email,
        display_name: displayName,
        message: `We sent a 6-digit verification code to ${email}. Enter it below to activate your account.`,
      });
    }

    // 3. Password Login
    if (req.method === "POST" && action === "login") {
      const body = await readBody(req);
      const email = normalizeEmail(body.email);
      const password = String(body.password || "");
      if (!email || !password) return sendJson(res, 400, { error: "Email and password are required." });

      const found = await pool.query("SELECT * FROM users WHERE email = $1", [email]);
      if (found.rows.length === 0) {
        return sendJson(res, 401, { error: "No account found with this email. Please create an account first." });
      }
      const user = found.rows[0];
      if (!user.password_hash) {
        return sendJson(res, 401, { error: "This account uses Google Sign-In or Email OTP. Use 'Continue with Google' or 'Sign in with Email OTP'." });
      }
      if (!verifyPassword(password, user.password_hash)) {
        return sendJson(res, 401, { error: "Incorrect password. Try again or tap 'Forgot password?'." });
      }
      if (!user.email_verified) {
        await issueOtp(pool, email, "signup");
        return sendJson(res, 200, {
          otp_required: true,
          email,
          display_name: user.display_name,
          message: `Your email is not verified yet. We sent a fresh 6-digit code to ${email}.`,
        });
      }

      const accessToken = signJwt({ sub: user.id, email: user.email, name: user.display_name, scope: "user" });
      return sendJson(res, 200, { access_token: accessToken, user: userPayload(user) });
    }

    // 4. Send Email OTP anytime (passwordless login for new OR existing verified users!)
    if (req.method === "POST" && action === "otp-login") {
      const body = await readBody(req);
      const email = normalizeEmail(body.email);
      if (!email || !email.includes("@")) return sendJson(res, 400, { error: "Enter a valid email address." });

      const found = await pool.query("SELECT id FROM users WHERE email = $1", [email]);
      if (found.rows.length === 0) {
        await pool.query(
          "INSERT INTO users (id, email, display_name, auth_provider, email_verified) VALUES ($1, $2, $3, 'email', FALSE)",
          [crypto.randomUUID(), email, email.split("@")[0]]
        );
      }
      await issueOtp(pool, email, "email");
      return sendJson(res, 200, { message: `6-digit login code sent to ${email}.` });
    }

    // 5. Resend OTP anytime (signup | email | recovery)
    if (req.method === "POST" && action === "resend-otp") {
      const body = await readBody(req);
      const email = normalizeEmail(body.email);
      const purpose = ["signup", "email", "recovery"].includes(body.type) ? body.type : "signup";
      if (!email || !email.includes("@")) return sendJson(res, 400, { error: "Enter a valid email address." });

      const found = await pool.query("SELECT id, email_verified FROM users WHERE email = $1", [email]);
      if (found.rows.length === 0) {
        return sendJson(res, 404, { error: "No account found for this email." });
      }
      await issueOtp(pool, email, purpose);
      return sendJson(res, 200, { message: `New 6-digit verification code sent to ${email}.` });
    }

    // 6. Forgot Password (sends 6-digit recovery OTP)
    if (req.method === "POST" && action === "forgot-password") {
      const body = await readBody(req);
      const email = normalizeEmail(body.email);
      if (!email || !email.includes("@")) return sendJson(res, 400, { error: "Enter a valid email address." });

      const found = await pool.query("SELECT id FROM users WHERE email = $1", [email]);
      if (found.rows.length === 0) {
        return sendJson(res, 404, { error: "No account found with this email address." });
      }
      await issueOtp(pool, email, "recovery");
      return sendJson(res, 200, { message: `6-digit password reset code sent to ${email}.` });
    }

    // 7. Verify 6-digit OTP (signup | email | recovery)
    if (req.method === "POST" && action === "verify-otp") {
      const body = await readBody(req);
      const email = normalizeEmail(body.email);
      const code = String(body.token || body.code || "").replace(/\D/g, "").trim();
      const purpose = ["signup", "email", "recovery"].includes(body.type) ? body.type : "signup";

      if (!email || code.length !== 6) {
        return sendJson(res, 400, { error: "Enter the 6-digit verification code sent to your email." });
      }

      const otpRes = await pool.query(
        "SELECT * FROM otp_codes WHERE email = $1 AND purpose = $2 AND code = $3 AND used = FALSE ORDER BY created_at DESC LIMIT 1",
        [email, purpose, code]
      );
      if (otpRes.rows.length === 0) {
        return sendJson(res, 400, { error: "Invalid verification code. Please check the latest email or tap Resend Code." });
      }
      const otpRow = otpRes.rows[0];
      if (new Date(otpRow.expires_at).getTime() < Date.now()) {
        return sendJson(res, 400, { error: "This code has expired. Tap Resend Code to get a new 6-digit code." });
      }

      await pool.query("UPDATE otp_codes SET used = TRUE WHERE id = $1", [otpRow.id]);

      const userRes = await pool.query(
        "UPDATE users SET email_verified = TRUE, updated_at = NOW() WHERE email = $1 RETURNING *",
        [email]
      );
      if (userRes.rows.length === 0) {
        return sendJson(res, 404, { error: "Account not found." });
      }
      const user = userRes.rows[0];
      const scope = purpose === "recovery" ? "recovery" : "user";
      const accessToken = signJwt({ sub: user.id, email: user.email, name: user.display_name, scope }, purpose === "recovery" ? 900 : 60 * 60 * 24 * 30);
      return sendJson(res, 200, { access_token: accessToken, user: userPayload(user) });
    }

    // 8. Reset Password (requires recovery JWT)
    if ((req.method === "POST" || req.method === "PUT") && action === "reset-password") {
      const token = extractBearer(req);
      const claims = verifyJwt(token);
      if (!claims?.sub) return sendJson(res, 401, { error: "Recovery session expired. Request a new reset code." });
      const body = await readBody(req);
      const newPassword = String(body.password || "");
      if (newPassword.length < 8) return sendJson(res, 400, { error: "New password must be at least 8 characters." });

      const pwHash = hashPassword(newPassword);
      await pool.query("UPDATE users SET password_hash = $1, email_verified = TRUE, updated_at = NOW() WHERE id = $2", [pwHash, claims.sub]);
      const fullToken = signJwt({ sub: claims.sub, email: claims.email, name: claims.name, scope: "user" });
      return sendJson(res, 200, { ok: true, access_token: fullToken });
    }

    // 9. Get current user + live TiDB daily token quota
    if (req.method === "GET" && action === "me") {
      const token = extractBearer(req);
      const claims = verifyJwt(token);
      if (!claims?.sub) return sendJson(res, 401, { error: "Invalid or expired session token." });

      const userRes = await pool.query("SELECT * FROM users WHERE id = $1", [claims.sub]);
      if (userRes.rows.length === 0) return sendJson(res, 401, { error: "User not found." });
      const quota = await getUserQuota(pool, claims.sub);
      return sendJson(res, 200, { user: userPayload(userRes.rows[0]), quota });
    }

    // 9a. Send 6-Digit Email OTP for Change Password (requires authenticated session JWT)
    if (req.method === "POST" && action === "send-password-otp") {
      const token = extractBearer(req);
      const claims = verifyJwt(token);
      if (!claims?.sub) return sendJson(res, 401, { error: "Session expired. Please sign in again." });
      const userRes = await pool.query("SELECT id, email FROM users WHERE id = $1", [claims.sub]);
      if (userRes.rows.length === 0) return sendJson(res, 404, { error: "User not found." });
      const user = userRes.rows[0];
      await issueOtp(pool, normalizeEmail(user.email), "change_password");
      return sendJson(res, 200, {
        ok: true,
        message: `6-digit verification code sent to ${user.email}.`,
      });
    }

    // 9b. Change Password (requires authenticated session JWT + valid 6-digit Email OTP)
    if (req.method === "POST" && action === "change-password") {
      const token = extractBearer(req);
      const claims = verifyJwt(token);
      if (!claims?.sub) return sendJson(res, 401, { error: "Session expired. Please sign in again." });
      const body = await readBody(req);
      const currentPassword = String(body.current_password || "");
      const newPassword = String(body.new_password || "");
      const otpCode = String(body.otp_code || "").replace(/\D/g, "").trim();
      if (newPassword.length < 8) {
        return sendJson(res, 400, { error: "New password must be at least 8 characters." });
      }
      if (otpCode.length !== 6) {
        return sendJson(res, 400, { error: "Tap 'Send OTP' and enter the 6-digit code sent to your email." });
      }
      const userRes = await pool.query("SELECT * FROM users WHERE id = $1", [claims.sub]);
      if (userRes.rows.length === 0) return sendJson(res, 404, { error: "User not found." });
      const user = userRes.rows[0];
      if (user.password_hash) {
        if (!currentPassword) {
          return sendJson(res, 400, { error: "Enter your current password." });
        }
        if (!verifyPassword(currentPassword, user.password_hash)) {
          return sendJson(res, 401, { error: "Current password is incorrect." });
        }
      }
      const cleanEmail = normalizeEmail(user.email);
      const otpRes = await pool.query(
        `SELECT id FROM otp_codes
         WHERE email = $1 AND purpose = 'change_password' AND code = $2 AND used = FALSE AND expires_at > NOW()
         ORDER BY created_at DESC LIMIT 1`,
        [cleanEmail, otpCode]
      );
      if (otpRes.rows.length === 0) {
        return sendJson(res, 400, { error: "Invalid or expired 6-digit OTP code. Tap 'Send OTP' to get a fresh code." });
      }
      await pool.query("UPDATE otp_codes SET used = TRUE WHERE id = $1", [otpRes.rows[0].id]);

      const pwHash = hashPassword(newPassword);
      await pool.query("UPDATE users SET password_hash = $1, updated_at = NOW() WHERE id = $2", [pwHash, claims.sub]);
      const fullToken = signJwt({ sub: user.id, email: user.email, name: user.display_name, scope: "user" });
      return sendJson(res, 200, { ok: true, message: "Password updated successfully.", access_token: fullToken });
    }

    // 9c. Update Display Name (requires authenticated session JWT)
    if (req.method === "POST" && action === "profile") {
      const token = extractBearer(req);
      const claims = verifyJwt(token);
      if (!claims?.sub) return sendJson(res, 401, { error: "Session expired. Please sign in again." });
      const body = await readBody(req);
      const displayName = String(body.display_name || "").trim();
      if (!displayName || displayName.length > 60) {
        return sendJson(res, 400, { error: "Display name must be between 1 and 60 characters." });
      }
      const up = await pool.query(
        "UPDATE users SET display_name = $1, updated_at = NOW() WHERE id = $2 RETURNING *",
        [displayName, claims.sub]
      );
      if (up.rows.length === 0) return sendJson(res, 404, { error: "User not found." });
      const user = up.rows[0];
      const fullToken = signJwt({ sub: user.id, email: user.email, name: user.display_name, scope: "user" });
      return sendJson(res, 200, { ok: true, access_token: fullToken, user: userPayload(user) });
    }

    // 10. Increment daily token usage inside TiDB (called by Cloudflare Free AI Relay)
    if (req.method === "POST" && action === "quota-add") {
      const token = extractBearer(req);
      const claims = verifyJwt(token);
      if (!claims?.sub) return sendJson(res, 401, { error: "Invalid session token." });

      const body = await readBody(req);
      const delta = Math.max(0, Math.min(500_000, Math.ceil(Number(body.tokens || 0))));
      const day = todayUtc();
      if (delta > 0) {
        await pool.query(
          `INSERT INTO user_token_usage (user_id, usage_date, tokens_used, updated_at)
           VALUES ($1, $2, $3, NOW())
           ON CONFLICT (user_id, usage_date)
           DO UPDATE SET tokens_used = user_token_usage.tokens_used + EXCLUDED.tokens_used, updated_at = NOW()`,
          [claims.sub, day, delta]
        );
      }
      const quota = await getUserQuota(pool, claims.sub);
      return sendJson(res, 200, { quota });
    }

    // 11. Google OAuth Start
    if (req.method === "GET" && action === "google") {
      const clientId = process.env.GOOGLE_CLIENT_ID;
      if (!clientId) return sendJson(res, 503, { error: "GOOGLE_CLIENT_ID is not configured on server." });
      const params = new URLSearchParams({
        client_id: clientId,
        redirect_uri: GOOGLE_REDIRECT_URI,
        response_type: "code",
        scope: "openid email profile",
        access_type: "online",
        prompt: "select_account",
      });
      res.statusCode = 302;
      res.setHeader("Location", `https://accounts.google.com/o/oauth2/v2/auth?${params.toString()}`);
      return res.end();
    }

    // 12. Google OAuth Callback -> upserts user in TiDB -> redirects to donzyxide://auth/callback
    if (req.method === "GET" && action === "google/callback") {
      const url = new URL(req.url, APP_BASE);
      const code = url.searchParams.get("code");
      const err = url.searchParams.get("error");
      if (err || !code) {
        res.statusCode = 302;
        res.setHeader("Location", `${APP_DEEP_LINK}#error=${encodeURIComponent(err || "missing_code")}`);
        return res.end();
      }
      const tokenResp = await fetch("https://oauth2.googleapis.com/token", {
        method: "POST",
        headers: { "Content-Type": "application/x-www-form-urlencoded" },
        body: new URLSearchParams({
          code,
          client_id: process.env.GOOGLE_CLIENT_ID || "",
          client_secret: process.env.GOOGLE_CLIENT_SECRET || "",
          redirect_uri: GOOGLE_REDIRECT_URI,
          grant_type: "authorization_code",
        }),
      });
      const tokenJson = await tokenResp.json();
      if (!tokenResp.ok || !tokenJson.access_token) {
        res.statusCode = 302;
        res.setHeader("Location", `${APP_DEEP_LINK}#error=${encodeURIComponent(tokenJson.error_description || "oauth_exchange_failed")}`);
        return res.end();
      }
      const profileResp = await fetch("https://www.googleapis.com/oauth2/v3/userinfo", {
        headers: { Authorization: `Bearer ${tokenJson.access_token}` },
      });
      const profile = await profileResp.json();
      const email = normalizeEmail(profile.email);
      const displayName = String(profile.name || "").trim() || email.split("@")[0];

      const existing = await pool.query("SELECT * FROM users WHERE email = $1", [email]);
      let user;
      if (existing.rows.length > 0) {
        const up = await pool.query(
          "UPDATE users SET email_verified = TRUE, display_name = COALESCE(NULLIF(display_name,''), $1), updated_at = NOW() WHERE email = $2 RETURNING *",
          [displayName, email]
        );
        user = up.rows[0];
      } else {
        const ins = await pool.query(
          "INSERT INTO users (id, email, display_name, auth_provider, email_verified) VALUES ($1, $2, $3, 'google', TRUE) RETURNING *",
          [crypto.randomUUID(), email, displayName]
        );
        user = ins.rows[0];
      }
      const accessToken = signJwt({ sub: user.id, email: user.email, name: user.display_name, scope: "user" });
      res.statusCode = 302;
      res.setHeader(
        "Location",
        `${APP_DEEP_LINK}#access_token=${encodeURIComponent(accessToken)}&user_id=${encodeURIComponent(user.id)}&email=${encodeURIComponent(user.email)}&name=${encodeURIComponent(user.display_name)}`
      );
      return res.end();
    }

    return sendJson(res, 404, { error: `Unknown auth action: ${action}` });
  } catch (e) {
    console.error("AUTH_API_ERROR", action, e);
    return sendJson(res, 500, { error: e?.message || "Internal authentication error." });
  }
}
