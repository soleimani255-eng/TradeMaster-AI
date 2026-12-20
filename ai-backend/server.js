import express from "express";
import { initializeApp, applicationDefault } from "firebase-admin/app";
import { getAppCheck } from "firebase-admin/app-check";
import rateLimit from "express-rate-limit";

const PORT = Number(process.env.PORT || 8080);
const OPENAI_MODEL = process.env.OPENAI_MODEL || "gpt-4o-mini";
const MAX_BODY_BYTES = 32 * 1024;

if (!process.env.OPENAI_API_KEY) {
  throw new Error("OPENAI_API_KEY secret is required.");
}
if (!process.env.FIREBASE_PROJECT_ID) {
  throw new Error("FIREBASE_PROJECT_ID is required for App Check verification.");
}

initializeApp({
  credential: applicationDefault(),
  projectId: process.env.FIREBASE_PROJECT_ID
});

const app = express();
app.disable("x-powered-by");
app.set("trust proxy", 1);
app.use(express.json({ limit: MAX_BODY_BYTES, strict: true }));

const limiter = rateLimit({
  windowMs: 60 * 1000,
  limit: 12,
  standardHeaders: "draft-8",
  legacyHeaders: false,
  message: { error: "تعداد درخواست‌ها زیاد است؛ کمی بعد دوباره تلاش کنید." }
});

const responseSchema = {
  type: "object",
  additionalProperties: false,
  properties: {
    direction: { type: "string", enum: ["bullish", "bearish", "neutral"] },
    strength_score: { type: "integer", minimum: 0, maximum: 100 },
    priority: { type: "string", enum: ["high", "medium", "low"] },
    summary: { type: "string" },
    bullish_factors: { type: "array", items: { type: "string" } },
    bearish_factors: { type: "array", items: { type: "string" } },
    risk_factors: { type: "array", items: { type: "string" } },
    invalidation_conditions: { type: "array", items: { type: "string" } }
  },
  required: [
    "direction",
    "strength_score",
    "priority",
    "summary",
    "bullish_factors",
    "bearish_factors",
    "risk_factors",
    "invalidation_conditions"
  ]
};

function validateSnapshot(value) {
  if (!value || typeof value !== "object" || Array.isArray(value)) return false;
  if (!["crypto", "iran_stock"].includes(value.market_type)) return false;
  if (typeof value.symbol !== "string" || !/^[\\p{L}\\p{N}._-]{1,24}$/u.test(value.symbol)) return false;
  if (typeof value.timeframe !== "string" || value.timeframe.length > 12) return false;
  if (!["BUY", "SELL", "HOLD"].includes(value.base_signal)) return false;
  if (!Number.isInteger(value.base_score) || value.base_score < 0 || value.base_score > 100) return false;
  if (!value.indicators || typeof value.indicators !== "object" || Array.isArray(value.indicators)) return false;
  return true;
}

async function verifyAppCheck(req, res, next) {
  const token = req.header("X-Firebase-AppCheck");
  if (!token) {
    return res.status(401).json({ error: "اعتبارسنجی برنامه انجام نشده است." });
  }
  try {
    const claims = await getAppCheck().verifyToken(token);
    const expectedAppId = process.env.FIREBASE_APP_ID;
    if (expectedAppId && claims.appId !== expectedAppId) {
      return res.status(403).json({ error: "این نسخه برنامه مجاز نیست." });
    }
    req.appCheckClaims = claims;
    return next();
  } catch {
    return res.status(401).json({ error: "توکن امنیتی برنامه معتبر یا به‌روز نیست." });
  }
}

app.get("/health", (_req, res) => {
  res.status(200).json({ status: "ok", service: "trademaster-ai-gateway" });
});

app.post("/v1/analyze", limiter, verifyAppCheck, async (req, res) => {
  if (!validateSnapshot(req.body)) {
    return res.status(400).json({ error: "ساختار اطلاعات تحلیل معتبر نیست." });
  }

  const snapshot = req.body;
  const instructions = [
    "You are the secondary market-research assistant inside TradeMaster AI.",
    "Analyze only the supplied snapshot. Do not claim to have live market access.",
    "Do not invent prices, entry levels, stop losses, targets, news, fundamentals, or indicators.",
    "The deterministic scanner is the primary signal source. You are a secondary reviewer, not an order engine.",
    "If the supplied indicators conflict, data is insufficient, or the base signal is HOLD, choose neutral and low priority.",
    "Use high priority only when the base signal is BUY or SELL, base_score is at least 85, and the supplied evidence is strongly aligned.",
    "A strength_score is a qualitative model rating, NOT a calibrated probability or chance of profit.",
    "Explain both supporting and opposing evidence. Be conservative and explicitly identify risks and invalidation conditions.",
    "Never promise returns and never instruct automatic execution. Return only the required structured result."
  ].join(" ");

  try {
    const controller = new AbortController();
    const timeout = setTimeout(() => controller.abort(), 25000);
    let upstream;
    try {
      upstream = await fetch("https://api.openai.com/v1/responses", {
        method: "POST",
        headers: {
          "Authorization": `Bearer ${process.env.OPENAI_API_KEY}`,
          "Content-Type": "application/json"
        },
        body: JSON.stringify({
          model: OPENAI_MODEL,
          instructions,
          input: [{
            role: "user",
            content: [{
              type: "input_text",
              text: JSON.stringify(snapshot)
            }]
          }],
          text: {
            format: {
              type: "json_schema",
              name: "market_opportunity_review",
              strict: true,
              schema: responseSchema
            }
          },
          max_output_tokens: 700
        }),
        signal: controller.signal
      });
    } finally {
      clearTimeout(timeout);
    }

    const upstreamBody = await upstream.json().catch(() => ({}));
    if (!upstream.ok) {
      const status = upstream.status === 429 ? 503 : 502;
      return res.status(status).json({
        error: upstream.status === 429
          ? "ظرفیت سرویس هوش مصنوعی موقتاً تکمیل است."
          : "دریافت تحلیل هوش مصنوعی ناموفق بود."
      });
    }

    const outputText = (upstreamBody.output || [])
      .flatMap(item => item.content || [])
      .filter(item => item.type === "output_text" && typeof item.text === "string")
      .map(item => item.text)
      .join("");

    if (!outputText) {
      return res.status(502).json({ error: "پاسخ ساختاریافته‌ای از هوش مصنوعی دریافت نشد." });
    }

    let analysis;
    try {
      analysis = JSON.parse(outputText);
    } catch {
      return res.status(502).json({ error: "قالب پاسخ هوش مصنوعی معتبر نیست." });
    }

    // Server-side guard: the model cannot upgrade a weak or unconfirmed signal.
    if (snapshot.base_signal === "HOLD" || snapshot.base_score < 65) {
      analysis.priority = "low";
    }
    if (snapshot.base_signal === "BUY" && analysis.direction === "bearish") {
      analysis.priority = "low";
    }
    if (snapshot.base_signal === "SELL" && analysis.direction === "bullish") {
      analysis.priority = "low";
    }

    return res.status(200).json({
      symbol: snapshot.symbol,
      market_type: snapshot.market_type,
      model: OPENAI_MODEL,
      analysis
    });
  } catch (error) {
    const timedOut = error?.name === "AbortError";
    return res.status(timedOut ? 504 : 502).json({
      error: timedOut
        ? "زمان پاسخ هوش مصنوعی به پایان رسید."
        : "ارتباط با سرویس هوش مصنوعی برقرار نشد."
    });
  }
});

app.use((error, _req, res, _next) => {
  if (error?.type === "entity.too.large") {
    return res.status(413).json({ error: "حجم اطلاعات درخواست بیش از حد مجاز است." });
  }
  return res.status(400).json({ error: "درخواست قابل پردازش نیست." });
});

app.listen(PORT, "0.0.0.0", () => {
  console.log(`TradeMaster AI gateway listening on ${PORT}`);
});
