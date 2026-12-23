/**
 * Donzyx IDE Free AI Relay Proxy — Cloudflare Worker
 * Features:
 *   - Verifies Supabase user JWT (`GET /auth/v1/user`)
 *   - Enforces 100,000 tokens/day per logged-in user (UTC date key)
 *   - Uses Google Gemini (`GEMINI_API_KEY`) as primary free provider
 *   - Optional fallback pool (`GROQ_API_KEY`, `OPENROUTER_API_KEY`) if configured later
 *   - Persists quota in Cloudflare KV (`TOKEN_QUOTA`) when bound, with in-memory fallback
 *
 * Setup & Deploy:
 *   npx wrangler login
 *   npx wrangler kv namespace create TOKEN_QUOTA   # (optional but recommended; paste ID in wrangler.toml)
 *   npx wrangler secret put GEMINI_API_KEY
 *   npx wrangler deploy
 */

const DAILY_TOKEN_LIMIT = 100_000;
const MAX_REQ_PER_MIN = 20;

const IP_RATE_LIMIT = new Map();
const MEMORY_QUOTA = new Map();

function corsHeaders(extra = {}) {
  return {
    "Access-Control-Allow-Origin": "*",
    "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
    "Access-Control-Allow-Headers": "Content-Type, Authorization",
    "Access-Control-Expose-Headers": "X-Quota-Limit, X-Quota-Used, X-Quota-Remaining",
    ...extra,
  };
}

function jsonResponse(data, status = 200, extraHeaders = {}) {
  return new Response(JSON.stringify(data), {
    status,
    headers: corsHeaders({ "Content-Type": "application/json", ...extraHeaders }),
  });
}

function todayUtcKey(userId) {
  const day = new Date().toISOString().slice(0, 10); // YYYY-MM-DD
  return `quota:${userId}:${day}`;
}

async function getUsedTokens(env, key) {
  if (env.TOKEN_QUOTA) {
    const raw = await env.TOKEN_QUOTA.get(key);
    return raw ? Math.max(0, parseInt(raw, 10) || 0) : 0;
  }
  return MEMORY_QUOTA.get(key) || 0;
}

async function addUsedTokens(env, key, delta) {
  if (!delta || delta <= 0) return;
  const current = await getUsedTokens(env, key);
  const next = current + Math.ceil(delta);
  if (env.TOKEN_QUOTA) {
    // Expire automatically after 48 hours
    await env.TOKEN_QUOTA.put(key, String(next), { expirationTtl: 172800 });
  } else {
    MEMORY_QUOTA.set(key, next);
  }
  return next;
}

function estimateTokensFromText(text) {
  if (!text) return 0;
  return Math.max(1, Math.ceil(text.length / 4));
}

function estimatePromptTokens(messages) {
  if (!Array.isArray(messages)) return 0;
  let total = 0;
  for (const m of messages) {
    if (typeof m?.content === "string") {
      total += estimateTokensFromText(m.content) + 4;
    } else if (Array.isArray(m?.content)) {
      for (const part of m.content) {
        if (typeof part?.text === "string") total += estimateTokensFromText(part.text);
      }
      total += 4;
    }
  }
  return total;
}

async function verifySupabaseUser(authHeader, env) {
  if (!authHeader || !authHeader.startsWith("Bearer ")) {
    return { error: "Missing Authorization Bearer token. Please sign in to Donzyx IDE.", status: 401 };
  }
  const token = authHeader.slice(7).trim();
  if (!token) {
    return { error: "Empty access token.", status: 401 };
  }

  const supabaseUrl = (env.SUPABASE_URL || "https://evipiujzeteulwrhefvg.supabase.co").replace(/\/+$/, "");
  const apiKey = env.SUPABASE_PUBLISHABLE_KEY || "sb_publishable_Q9Zpa9C-zzlfPymDFmH9mw_p35no4DX";

  const resp = await fetch(`${supabaseUrl}/auth/v1/user`, {
    method: "GET",
    headers: {
      apikey: apiKey,
      Authorization: `Bearer ${token}`,
    },
  });

  if (!resp.ok) {
    return { error: "Invalid or expired login session. Please sign in again.", status: 401 };
  }
  const user = await resp.json();
  if (!user?.id) {
    return { error: "Unable to resolve user identity.", status: 401 };
  }
  return { userId: user.id, email: user.email || "" };
}

export default {
  async fetch(request, env, ctx) {
    const url = new URL(request.url);
    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: corsHeaders() });
    }

    if (request.method === "GET" && (url.pathname === "/" || url.pathname === "/health")) {
      return jsonResponse({
        status: "ok",
        service: "donzyx-free-relay",
        provider: env.GEMINI_API_KEY ? "gemini" : "unconfigured",
        dailyTokenLimit: DAILY_TOKEN_LIMIT,
        quotaPersistence: env.TOKEN_QUOTA ? "cloudflare-kv" : "memory-only",
      });
    }

    if (request.method !== "POST") {
      return jsonResponse({ error: "Method Not Allowed" }, 405);
    }

    // 1. Lightweight per-IP burst rate limit
    const ip = request.headers.get("CF-Connecting-IP") || "anon";
    const now = Date.now();
    const bucket = (IP_RATE_LIMIT.get(ip) || []).filter((ts) => now - ts < 60_000);
    if (bucket.length >= MAX_REQ_PER_MIN) {
      return jsonResponse({ error: "Rate limit exceeded (20 requests/min). Please slow down." }, 429);
    }
    bucket.push(now);
    IP_RATE_LIMIT.set(ip, bucket);

    // 2. Verify logged-in Supabase user
    const auth = await verifySupabaseUser(request.headers.get("Authorization"), env);
    if (auth.error) {
      return jsonResponse({ error: auth.error }, auth.status);
    }

    const quotaKey = todayUtcKey(auth.userId);
    const usedSoFar = await getUsedTokens(env, quotaKey);

    // GET quota status shortcut via POST /quota
    if (url.pathname === "/quota") {
      return jsonResponse({
        userId: auth.userId,
        limit: DAILY_TOKEN_LIMIT,
        used: usedSoFar,
        remaining: Math.max(0, DAILY_TOKEN_LIMIT - usedSoFar),
        resetsAtUtc: `${new Date().toISOString().slice(0, 10)}T23:59:59Z`,
      });
    }

    if (usedSoFar >= DAILY_TOKEN_LIMIT) {
      return jsonResponse(
        {
          error: `Daily free quota reached (${DAILY_TOKEN_LIMIT.toLocaleString()} tokens/day). Resets at 00:00 UTC or add your own API key in Settings.`,
          quota: { limit: DAILY_TOKEN_LIMIT, used: usedSoFar, remaining: 0 },
        },
        429,
        {
          "X-Quota-Limit": String(DAILY_TOKEN_LIMIT),
          "X-Quota-Used": String(usedSoFar),
          "X-Quota-Remaining": "0",
        }
      );
    }

    let payload;
    try {
      payload = await request.json();
    } catch {
      return jsonResponse({ error: "Invalid JSON body." }, 400);
    }

    const promptEst = estimatePromptTokens(payload.messages);
    const isStream = Boolean(payload.stream);

    // 3. Upstream provider pool (Gemini primary!)
    const pool = [
      env.GEMINI_API_KEY && {
        name: "gemini",
        url: "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions",
        key: env.GEMINI_API_KEY,
        model: env.GEMINI_MODEL || "gemini-2.5-flash",
      },
      env.GROQ_API_KEY && {
        name: "groq",
        url: "https://api.groq.com/openai/v1/chat/completions",
        key: env.GROQ_API_KEY,
        model: "llama-3.3-70b-versatile",
      },
      env.OPENROUTER_API_KEY && {
        name: "openrouter",
        url: "https://openrouter.ai/api/v1/chat/completions",
        key: env.OPENROUTER_API_KEY,
        model: "deepseek/deepseek-r1:free",
      },
    ].filter(Boolean);

    if (pool.length === 0) {
      return jsonResponse({ error: "No upstream API key configured. Run: npx wrangler secret put GEMINI_API_KEY" }, 503);
    }

    const quotaHeaders = {
      "X-Quota-Limit": String(DAILY_TOKEN_LIMIT),
      "X-Quota-Used": String(usedSoFar),
      "X-Quota-Remaining": String(Math.max(0, DAILY_TOKEN_LIMIT - usedSoFar)),
    };

    for (const target of pool) {
      const upstreamBody = {
        ...payload,
        model: target.model,
      };
      if (isStream) {
        upstreamBody.stream_options = { include_usage: true };
      }

      const upstream = await fetch(target.url, {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          Authorization: `Bearer ${target.key}`,
        },
        body: JSON.stringify(upstreamBody),
      });

      if (!upstream.ok) {
        continue;
      }

      if (!isStream) {
        const text = await upstream.text();
        let consumed = promptEst;
        try {
          const parsed = JSON.parse(text);
          const reported = parsed?.usage?.total_tokens;
          if (typeof reported === "number" && reported > 0) {
            consumed = reported;
          } else {
            const replyText = parsed?.choices?.[0]?.message?.content || "";
            consumed = promptEst + estimateTokensFromText(replyText);
          }
        } catch {
          consumed = promptEst + estimateTokensFromText(text);
        }
        const nextUsed = await addUsedTokens(env, quotaKey, consumed);
        return new Response(text, {
          status: upstream.status,
          headers: corsHeaders({
            "Content-Type": upstream.headers.get("Content-Type") || "application/json",
            "X-Quota-Limit": String(DAILY_TOKEN_LIMIT),
            "X-Quota-Used": String(nextUsed),
            "X-Quota-Remaining": String(Math.max(0, DAILY_TOKEN_LIMIT - nextUsed)),
          }),
        });
      }

      // Streaming SSE: tee stream, count tokens asynchronously in waitUntil
      const [clientStream, meterStream] = upstream.body.tee();
      ctx.waitUntil(
        (async () => {
          let bytesRead = 0;
          let exactTotal = 0;
          const reader = meterStream.getReader();
          const decoder = new TextDecoder();
          try {
            while (true) {
              const { value, done } = await reader.read();
              if (done) break;
              bytesRead += value.byteLength;
              const chunk = decoder.decode(value, { stream: true });
              const match = chunk.match(/"total_tokens"\s*:\s*(\d+)/);
              if (match) {
                exactTotal = parseInt(match[1], 10) || exactTotal;
              }
            }
          } catch {
            // Best-effort metering
          }
          const consumed = exactTotal > 0 ? exactTotal : promptEst + Math.ceil(bytesRead / 16);
          await addUsedTokens(env, quotaKey, consumed);
        })()
      );

      return new Response(clientStream, {
        status: upstream.status,
        headers: corsHeaders({
          "Content-Type": upstream.headers.get("Content-Type") || "text/event-stream",
          "Cache-Control": "no-cache",
          ...quotaHeaders,
        }),
      });
    }

    return jsonResponse({ error: "All upstream providers failed or rate-limited. Try again shortly." }, 502, quotaHeaders);
  },
};
