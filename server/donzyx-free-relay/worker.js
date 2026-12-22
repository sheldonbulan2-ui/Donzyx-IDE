/**
 * Donzyx IDE Free AI Relay Proxy — Cloudflare Worker
 * Deploy with: npx wrangler deploy
 * Set secrets (never committed in APK):
 *   npx wrangler secret put GEMINI_API_KEY
 *   npx wrangler secret put GROQ_API_KEY
 *   npx wrangler secret put OPENROUTER_API_KEY
 */
const RATE_LIMIT = new Map();
const MAX_REQ_PER_MIN = 20;

export default {
  async fetch(request, env) {
    const cors = {
      "Access-Control-Allow-Origin": "*",
      "Access-Control-Allow-Methods": "POST, OPTIONS",
      "Access-Control-Allow-Headers": "Content-Type, Authorization",
    };
    if (request.method === "OPTIONS") return new Response(null, { status: 204, headers: cors });
    if (request.method !== "POST") return new Response("Method Not Allowed", { status: 405, headers: cors });

    const ip = request.headers.get("CF-Connecting-IP") || "anon";
    const now = Date.now();
    const bucket = (RATE_LIMIT.get(ip) || []).filter((ts) => now - ts < 60_000);
    if (bucket.length >= MAX_REQ_PER_MIN) {
      return new Response(JSON.stringify({ error: "Rate limit exceeded (20/min)" }), {
        status: 429,
        headers: { ...cors, "Content-Type": "application/json" },
      });
    }
    bucket.push(now);
    RATE_LIMIT.set(ip, bucket);

    const payload = await request.json();
    const pool = [
      env.GEMINI_API_KEY && {
        url: "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions",
        key: env.GEMINI_API_KEY,
        model: payload.model || "gemini-2.5-flash",
      },
      env.GROQ_API_KEY && {
        url: "https://api.groq.com/openai/v1/chat/completions",
        key: env.GROQ_API_KEY,
        model: "llama-3.3-70b-versatile",
      },
      env.OPENROUTER_API_KEY && {
        url: "https://openrouter.ai/api/v1/chat/completions",
        key: env.OPENROUTER_API_KEY,
        model: "deepseek/deepseek-r1:free",
      },
    ].filter(Boolean);

    if (pool.length === 0) {
      return new Response(JSON.stringify({ error: "No upstream provider keys configured on relay worker." }), {
        status: 503,
        headers: { ...cors, "Content-Type": "application/json" },
      });
    }

    for (const target of pool) {
      const upstream = await fetch(target.url, {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          Authorization: `Bearer ${target.key}`,
        },
        body: JSON.stringify({ ...payload, model: target.model }),
      });
      if (upstream.ok) {
        return new Response(upstream.body, {
          status: upstream.status,
          headers: { ...cors, "Content-Type": upstream.headers.get("Content-Type") || "application/json" },
        });
      }
    }

    return new Response(JSON.stringify({ error: "All upstream free providers failed or rate-limited." }), {
      status: 502,
      headers: { ...cors, "Content-Type": "application/json" },
    });
  },
};
