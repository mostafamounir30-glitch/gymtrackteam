// Minimal Gemini proxy for the GymTrack AI Agent. No dependencies (Node 18+).
//
// The Android app sends the normal Gemini `generateContent` JSON body to POST /generate.
// This server adds the secret API key (from an environment variable) and forwards the request,
// so the key never has to be placed inside the APK.
//
//   GEMINI_API_KEY=xxxx node server.js
//
// Optional environment variables: PORT (8787), GEMINI_MODEL (gemini-3.5-flash-lite),
// RATE_LIMIT_PER_MIN (30), GEMINI_BASE_URL (for tests).
const http = require("http");

const PORT = Number(process.env.PORT || 8787);
const MODEL = process.env.GEMINI_MODEL || "gemini-3.5-flash-lite";
const BASE = process.env.GEMINI_BASE_URL || "https://generativelanguage.googleapis.com/v1beta";
const LIMIT = Number(process.env.RATE_LIMIT_PER_MIN || 30);
const MAX_BODY_BYTES = 256 * 1024;

if (!process.env.GEMINI_API_KEY) {
  console.error("GEMINI_API_KEY is not set. Start with: GEMINI_API_KEY=... node server.js");
  process.exit(1);
}

const hits = new Map(); // ip -> [timestamps]
function rateLimited(ip) {
  const now = Date.now();
  const recent = (hits.get(ip) || []).filter((t) => now - t < 60_000);
  recent.push(now);
  hits.set(ip, recent);
  return recent.length > LIMIT;
}

function send(res, status, body) {
  res.writeHead(status, { "Content-Type": "application/json" });
  res.end(JSON.stringify(body));
}

const server = http.createServer(async (req, res) => {
  if (req.method !== "POST" || req.url !== "/generate") return send(res, 404, { error: { message: "Not found" } });
  if (rateLimited(req.socket.remoteAddress)) return send(res, 429, { error: { message: "Too many requests" } });

  let size = 0;
  const chunks = [];
  for await (const chunk of req) {
    size += chunk.length;
    if (size > MAX_BODY_BYTES) return send(res, 413, { error: { message: "Request too large" } });
    chunks.push(chunk);
  }

  try {
    JSON.parse(Buffer.concat(chunks).toString("utf8"));
  } catch (e) {
    return send(res, 400, { error: { message: "Body must be JSON" } });
  }

  try {
    const upstream = await fetch(`${BASE}/models/${MODEL}:generateContent`, {
      method: "POST",
      headers: { "Content-Type": "application/json", "x-goog-api-key": process.env.GEMINI_API_KEY },
      body: Buffer.concat(chunks),
    });
    res.writeHead(upstream.status, { "Content-Type": "application/json" });
    res.end(await upstream.text()); // status and body are passed through unchanged
  } catch (e) {
    send(res, 502, { error: { message: "Proxy could not reach the AI service" } });
  }
});

server.listen(PORT, () => console.log(`Gemini proxy listening on :${PORT} (model ${MODEL})`));
