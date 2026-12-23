/**
 * Donzyx IDE Free AI Relay Proxy — Cloudflare Worker
 * Backed by TiDB Cloud Auth & Quota API (`https://donzyx-ide-panel.vercel.app/api/auth/*`):
 *   - Verifies user JWT via `GET /api/auth/me`
 *   - Enforces persistent 100,000 tokens/day per user directly in TiDB Cloud
 *   - Uses Google Gemini (`GEMINI_API_KEY`) as primary provider
 *   - Optional fallback pool (`GROQ_API_KEY`, `OPENROUTER_API_KEY`)
 */

const DAILY_TOKEN_LIMIT = 100_000;
const MAX_REQ_PER_MIN = 20;
const AUTH_CACHE_TTL_MS = 30_000;
const IP_RATE_LIMIT = new Map();
const AUTH_CACHE = new Map();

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

function authApiBase(env) {
  return (env.AUTH_API_URL || "https://donzyx-ide-panel.vercel.app").replace(/\/+$/, "");
}

async function verifyUserAndQuota(authHeader, env) {
  if (!authHeader || !authHeader.startsWith("Bearer ")) {
    return { error: "Missing Authorization Bearer token. Please sign in to Donzyx IDE.", status: 401 };
  }
  const token = authHeader.slice(7).trim();
  if (!token) return { error: "Empty access token.", status: 401 };

  // 30s edge isolate cache cuts ~1s Vercel/TiDB roundtrip on back-to-back chat messages
  const cached = AUTH_CACHE.get(token);
  if (cached && Date.now() < cached.expiresAt) {
    return cached.value;
  }

  const resp = await fetch(`${authApiBase(env)}/api/auth/me`, {
    method: "GET",
    headers: { Authorization: `Bearer ${token}` },
  });
  if (!resp.ok) {
    AUTH_CACHE.delete(token);
    return { error: "Invalid or expired login session. Please sign in again.", status: 401 };
  }
  const data = await resp.json();
  if (!data?.user?.id) {
    return { error: "Unable to resolve user identity.", status: 401 };
  }
  const resolved = {
    token,
    userId: data.user.id,
    email: data.user.email || "",
    quota: data.quota || { limit: DAILY_TOKEN_LIMIT, used: 0, remaining: DAILY_TOKEN_LIMIT },
  };
  AUTH_CACHE.set(token, { value: resolved, expiresAt: Date.now() + AUTH_CACHE_TTL_MS });
  return resolved;
}

async function addTokensInTidb(token, tokens, env) {
  if (!tokens || tokens <= 0) return null;
  try {
    const resp = await fetch(`${authApiBase(env)}/api/auth/quota-add`, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        Authorization: `Bearer ${token}`,
      },
      body: JSON.stringify({ tokens: Math.ceil(tokens) }),
    });
    if (!resp.ok) return null;
    const data = await resp.json();
    return data?.quota || null;
  } catch {
    return null;
  }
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
        quotaPersistence: "tidb-cloud-postgres",
      });
    }

    if (request.method !== "POST") {
      return jsonResponse({ error: "Method Not Allowed" }, 405);
    }

    const ip = request.headers.get("CF-Connecting-IP") || "anon";
    const now = Date.now();
    const bucket = (IP_RATE_LIMIT.get(ip) || []).filter((ts) => now - ts < 60_000);
    if (bucket.length >= MAX_REQ_PER_MIN) {
      return jsonResponse({ error: "Rate limit exceeded (20 requests/min). Please slow down." }, 429);
    }
    bucket.push(now);
    IP_RATE_LIMIT.set(ip, bucket);

    const auth = await verifyUserAndQuota(request.headers.get("Authorization"), env);
    if (auth.error) return jsonResponse({ error: auth.error }, auth.status);

    const limit = auth.quota.limit || DAILY_TOKEN_LIMIT;
    const usedSoFar = auth.quota.used || 0;

    if (url.pathname === "/quota") {
      return jsonResponse({ userId: auth.userId, ...auth.quota });
    }

    if (usedSoFar >= limit) {
      return jsonResponse(
        {
          error: `Daily free quota reached (${limit.toLocaleString()} tokens/day). Resets at 00:00 UTC or add your own API key in Settings.`,
          quota: auth.quota,
        },
        429,
        {
          "X-Quota-Limit": String(limit),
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

    const pool = [
      env.GEMINI_API_KEY && {
        name: "gemini",
        url: "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions",
        key: env.GEMINI_API_KEY,
        model: env.GEMINI_MODEL || "gemini-3.5-flash-lite",
      },
      env.GEMINI_API_KEY && {
        name: "gemini-fallback",
        url: "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions",
        key: env.GEMINI_API_KEY,
        model: "gemini-2.5-flash-lite",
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
      return jsonResponse({ error: "No upstream API key configured on relay worker." }, 503);
    }

    const quotaHeaders = {
      "X-Quota-Limit": String(limit),
      "X-Quota-Used": String(usedSoFar),
      "X-Quota-Remaining": String(Math.max(0, limit - usedSoFar)),
    };

    let lastUpstreamError = "";
    for (const target of pool) {
      const upstreamBody = { ...payload, model: target.model };
      if (isStream) upstreamBody.stream_options = { include_usage: true };

      const upstream = await fetch(target.url, {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          Authorization: `Bearer ${target.key}`,
        },
        body: JSON.stringify(upstreamBody),
      });

      if (!upstream.ok) {
        const errBody = await upstream.text().catch(() => "");
        lastUpstreamError = `${target.name}(${target.model}) HTTP ${upstream.status}: ${errBody.slice(0, 220)}`;
        continue;
      }

      if (!isStream) {
        const text = await upstream.text();
        let consumed = promptEst;
        try {
          const parsed = JSON.parse(text);
          const reported = parsed?.usage?.total_tokens;
          consumed = typeof reported === "number" && reported > 0
            ? reported
            : promptEst + estimateTokensFromText(parsed?.choices?.[0]?.message?.content || "");
        } catch {
          consumed = promptEst + estimateTokensFromText(text);
        }
        // Record quota asynchronously so response returns instantly!
        ctx.waitUntil(addTokensInTidb(auth.token, consumed, env));
        return new Response(text, {
          status: upstream.status,
          headers: corsHeaders({
            "Content-Type": upstream.headers.get("Content-Type") || "application/json",
            "X-Quota-Limit": String(limit),
            "X-Quota-Used": String(usedSoFar + consumed),
            "X-Quota-Remaining": String(Math.max(0, limit - usedSoFar - consumed)),
          }),
        });
      }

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
              if (match) exactTotal = parseInt(match[1], 10) || exactTotal;
            }
          } catch {
            // best-effort metering
          }
          const consumed = exactTotal > 0 ? exactTotal : promptEst + Math.ceil(bytesRead / 16);
          await addTokensInTidb(auth.token, consumed, env);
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

    return jsonResponse(
      { error: lastUpstreamError || "All upstream providers failed or rate-limited. Try again shortly." },
      502,
      quotaHeaders
    );
  },
};
