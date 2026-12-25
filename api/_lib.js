import crypto from "node:crypto";
import pg from "pg";
import nodemailer from "nodemailer";

const { Pool } = pg;

export const DAILY_TOKEN_LIMIT = 100_000;

let _pool = null;

export function getPool() {
  if (_pool) return _pool;
  _pool = new Pool({
    host: process.env.TIDB_HOST,
    port: Number(process.env.TIDB_PORT || 5432),
    user: process.env.TIDB_USER,
    password: process.env.TIDB_PASS,
    database: process.env.TIDB_DB || "postgres",
    ssl: { rejectUnauthorized: true },
    max: 5,
    idleTimeoutMillis: 15_000,
    connectionTimeoutMillis: 10_000,
  });
  return _pool;
}

export function setCors(res) {
  res.setHeader("Access-Control-Allow-Origin", "*");
  res.setHeader("Access-Control-Allow-Methods", "GET, POST, PUT, OPTIONS");
  res.setHeader("Access-Control-Allow-Headers", "Content-Type, Authorization");
}

export function sendJson(res, status, payload) {
  setCors(res);
  res.statusCode = status;
  res.setHeader("Content-Type", "application/json; charset=utf-8");
  res.end(JSON.stringify(payload));
}

export async function readBody(req) {
  if (req.body && typeof req.body === "object") return req.body;
  if (typeof req.body === "string" && req.body.trim()) {
    return JSON.parse(req.body);
  }
  const chunks = [];
  for await (const chunk of req) chunks.push(chunk);
  const raw = Buffer.concat(chunks).toString("utf8").trim();
  return raw ? JSON.parse(raw) : {};
}

export function hashPassword(password) {
  const salt = crypto.randomBytes(16).toString("hex");
  const derived = crypto.scryptSync(password, salt, 64).toString("hex");
  return `scrypt$${salt}$${derived}`;
}

export function verifyPassword(password, storedHash) {
  if (!storedHash || !storedHash.startsWith("scrypt$")) return false;
  const parts = storedHash.split("$");
  if (parts.length !== 3) return false;
  const [, salt, hex] = parts;
  const derived = crypto.scryptSync(password, salt, 64);
  const expected = Buffer.from(hex, "hex");
  if (derived.length !== expected.length) return false;
  return crypto.timingSafeEqual(derived, expected);
}

function b64url(input) {
  return Buffer.from(input)
    .toString("base64")
    .replace(/=/g, "")
    .replace(/\+/g, "-")
    .replace(/\//g, "_");
}

function jwtSecret() {
  const s = process.env.JWT_SECRET;
  if (!s) throw new Error("JWT_SECRET is not configured");
  return s;
}

export function signJwt(payload, expiresInSec = 60 * 60 * 24 * 30) {
  const now = Math.floor(Date.now() / 1000);
  const header = b64url(JSON.stringify({ alg: "HS256", typ: "JWT" }));
  const body = b64url(JSON.stringify({ ...payload, iat: now, exp: now + expiresInSec }));
  const sig = crypto
    .createHmac("sha256", jwtSecret())
    .update(`${header}.${body}`)
    .digest("base64")
    .replace(/=/g, "")
    .replace(/\+/g, "-")
    .replace(/\//g, "_");
  return `${header}.${body}.${sig}`;
}

export function verifyJwt(token) {
  if (!token || typeof token !== "string") return null;
  const parts = token.split(".");
  if (parts.length !== 3) return null;
  const [header, body, sig] = parts;
  const expected = crypto
    .createHmac("sha256", jwtSecret())
    .update(`${header}.${body}`)
    .digest("base64")
    .replace(/=/g, "")
    .replace(/\+/g, "-")
    .replace(/\//g, "_");
  const sigBuf = Buffer.from(sig);
  const expBuf = Buffer.from(expected);
  if (sigBuf.length !== expBuf.length || !crypto.timingSafeEqual(sigBuf, expBuf)) return null;
  try {
    const decoded = JSON.parse(Buffer.from(body.replace(/-/g, "+").replace(/_/g, "/"), "base64").toString("utf8"));
    if (decoded.exp && decoded.exp < Math.floor(Date.now() / 1000)) return null;
    return decoded;
  } catch {
    return null;
  }
}

export function extractBearer(req) {
  const hdr = req.headers?.authorization || req.headers?.Authorization || "";
  if (!hdr.startsWith("Bearer ")) return null;
  return hdr.slice(7).trim() || null;
}

export function generateOtp6() {
  return String(crypto.randomInt(100000, 1000000));
}

export function todayUtc() {
  return new Date().toISOString().slice(0, 10);
}

export function normalizeEmail(raw) {
  return String(raw || "").trim().toLowerCase();
}

export async function sendOtpEmail(toEmail, code, purpose) {
  const smtpUser = process.env.SMTP_USER;
  const smtpPass = process.env.SMTP_PASS;
  if (!smtpUser || !smtpPass) {
    throw new Error("SMTP_USER / SMTP_PASS not configured on Vercel.");
  }

  const transporter = nodemailer.createTransport({
    host: process.env.SMTP_HOST || "smtp.gmail.com",
    port: Number(process.env.SMTP_PORT || 465),
    secure: Number(process.env.SMTP_PORT || 465) === 465,
    auth: { user: smtpUser, pass: smtpPass },
  });

  const heading =
    purpose === "recovery"
      ? "Reset your password"
      : purpose === "change_password"
      ? "Confirm password change"
      : purpose === "email"
      ? "Sign in verification code"
      : "Verify your account";
  const subject =
    purpose === "recovery"
      ? "Donzyx IDE Password Reset Code"
      : purpose === "change_password"
      ? "Donzyx IDE Password Change Verification Code"
      : "Your Donzyx IDE Verification Code";

  const html = `<!DOCTYPE html>
<html>
<body style="margin:0;padding:0;background-color:#070B14;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,Helvetica,Arial,sans-serif;">
  <table role="presentation" width="100%" cellspacing="0" cellpadding="0" style="background-color:#070B14;padding:40px 16px;">
    <tr><td align="center">
      <table role="presentation" width="100%" cellspacing="0" cellpadding="0" style="max-width:480px;background-color:#0F172A;border:1px solid #1E293B;border-radius:16px;overflow:hidden;">
        <tr><td style="height:4px;background:linear-gradient(90deg,#38BDF8,#6366F1,#8B5CF6);"></td></tr>
        <tr><td style="padding:36px 32px 28px 32px;text-align:center;">
          <div style="display:inline-block;padding:6px 14px;background-color:#172554;border:1px solid #1D4ED8;border-radius:999px;color:#60A5FA;font-size:11px;font-weight:700;letter-spacing:1.2px;text-transform:uppercase;margin-bottom:20px;">Donzyx IDE</div>
          <h1 style="margin:0 0 10px 0;color:#F8FAFC;font-size:22px;font-weight:700;">${heading}</h1>
          <p style="margin:0 0 28px 0;color:#94A3B8;font-size:14px;line-height:1.6;">Enter the 6-digit code below in the Donzyx IDE app.</p>
          <table role="presentation" width="100%" cellspacing="0" cellpadding="0" style="margin-bottom:24px;">
            <tr><td align="center" style="background-color:#090D16;border:1px solid #334155;border-radius:12px;padding:22px 16px;">
              <span style="font-family:'SF Mono','Fira Code',Menlo,Consolas,monospace;font-size:34px;font-weight:800;letter-spacing:10px;color:#38BDF8;padding-left:10px;">${code}</span>
            </td></tr>
          </table>
          <p style="margin:0;color:#64748B;font-size:12px;line-height:1.5;">This code expires in 10 minutes. Never share it with anyone.</p>
        </td></tr>
        <tr><td style="padding:18px 32px;background-color:#0B1120;border-top:1px solid #1E293B;text-align:center;">
          <p style="margin:0;color:#475569;font-size:11px;">&copy; 2026 Donzyx IDE &bull; Powered by TiDB Cloud</p>
        </td></tr>
      </table>
    </td></tr>
  </table>
</body>
</html>`;

  await transporter.sendMail({
    from: `"Donzyx IDE" <${smtpUser}>`,
    to: toEmail,
    subject,
    text: `Your Donzyx IDE 6-digit verification code is: ${code} (expires in 10 minutes).`,
    html,
  });
}

export async function issueOtp(pool, email, purpose) {
  const code = generateOtp6();
  const id = crypto.randomUUID();
  const expiresAt = new Date(Date.now() + 10 * 60 * 1000).toISOString();
  // Invalidate older unused codes for this email & purpose so latest always wins
  await pool.query("UPDATE otp_codes SET used = TRUE WHERE email = $1 AND purpose = $2 AND used = FALSE", [email, purpose]);
  await pool.query(
    "INSERT INTO otp_codes (id, email, purpose, code, expires_at, used) VALUES ($1, $2, $3, $4, $5, FALSE)",
    [id, email, purpose, code, expiresAt]
  );
  await sendOtpEmail(email, code, purpose);
  return code;
}

export async function getUserQuota(pool, userId) {
  const day = todayUtc();
  const res = await pool.query(
    "SELECT tokens_used FROM user_token_usage WHERE user_id = $1 AND usage_date = $2",
    [userId, day]
  );
  const used = res.rows[0] ? Number(res.rows[0].tokens_used) : 0;
  return {
    limit: DAILY_TOKEN_LIMIT,
    used,
    remaining: Math.max(0, DAILY_TOKEN_LIMIT - used),
    date: day,
  };
}
