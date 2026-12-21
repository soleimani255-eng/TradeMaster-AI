import express from "express";
import { initializeApp, applicationDefault } from "firebase-admin/app";
import { getAppCheck } from "firebase-admin/app-check";
import rateLimit from "express-rate-limit";

const PORT = Number(process.env.PORT || 8080);
const AI_PROVIDER = (process.env.AI_PROVIDER || "disabled").toLowerCase();
const GEMINI_MODEL = process.env.GEMINI_MODEL || "gemini-3.5-flash-lite";
const OPENAI_MODEL = process.env.OPENAI_MODEL || "gpt-4o-mini";
const GROQ_MODEL = process.env.GROQ_MODEL || "openai/gpt-oss-20b";
const ACTIVE_MODEL = AI_PROVIDER === "gemini" ? GEMINI_MODEL : AI_PROVIDER === "openai" ? OPENAI_MODEL : AI_PROVIDER === "groq" ? GROQ_MODEL : null;
const MAX_BODY_BYTES = 32 * 1024;
const DEFAULT_RATE_LIMIT = AI_PROVIDER === "openai" ? 3 : 5;
const RATE_LIMIT_PER_MINUTE = Number(process.env.AI_RATE_LIMIT_PER_MINUTE || DEFAULT_RATE_LIMIT);

if (!["disabled", "groq", "gemini", "openai"].includes(AI_PROVIDER)) {
  throw new Error("AI_PROVIDER must be disabled, groq, gemini, or openai.");
}
if (!Number.isInteger(RATE_LIMIT_PER_MINUTE) || RATE_LIMIT_PER_MINUTE < 1 || RATE_LIMIT_PER_MINUTE > 60) {
  throw new Error("AI_RATE_LIMIT_PER_MINUTE must be an integer from 1 to 60.");
}
if (AI_PROVIDER === "gemini" && !process.env.GEMINI_API_KEY) {
  throw new Error("GEMINI_API_KEY secret is required when AI_PROVIDER=gemini.");
}
if (AI_PROVIDER === "groq" && !process.env.GROQ_API_KEY) {
  throw new Error("GROQ_API_KEY secret is required when AI_PROVIDER=groq.");
}
if (AI_PROVIDER === "openai" && !process.env.OPENAI_API_KEY) {
  throw new Error("OPENAI_API_KEY secret is required when AI_PROVIDER=openai.");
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
  limit: RATE_LIMIT_PER_MINUTE,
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

const geminiResponseSchema = {
  type: "OBJECT",
  properties: {
    direction: { type: "STRING", enum: ["bullish", "bearish", "neutral"] },
    strength_score: { type: "INTEGER" },
    priority: { type: "STRING", enum: ["high", "medium", "low"] },
    summary: { type: "STRING" },
    bullish_factors: { type: "ARRAY", items: { type: "STRING" } },
    bearish_factors: { type: "ARRAY", items: { type: "STRING" } },
    risk_factors: { type: "ARRAY", items: { type: "STRING" } },
    invalidation_conditions: { type: "ARRAY", items: { type: "STRING" } }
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

function validateSnapshot(value) {
  if (!value || typeof value !== "object" || Array.isArray(value)) return false;
  if (!["crypto", "iran_stock"].includes(value.market_type)) return false;
  if (typeof value.symbol !== "string" || !/^[\p{L}\p{N}._-]{1,24}$/u.test(value.symbol)) return false;
  if (typeof value.timeframe !== "string" || value.timeframe.length > 12) return false;
  if (!["BUY", "SELL", "HOLD"].includes(value.base_signal)) return false;
  if (!Number.isInteger(value.base_score) || value.base_score < 0 || value.base_score > 100) return false;
  if (!value.indicators || typeof value.indicators !== "object" || Array.isArray(value.indicators)) return false;
  const entries = Object.entries(value.indicators);
  if (entries.length > 40) return false;
  return entries.every(([key, number]) =>
    /^[A-Za-z0-9_]{1,40}$/.test(key) && typeof number === "number" && Number.isFinite(number)
  );
}

function validateAnalysis(value) {
  if (!value || typeof value !== "object" || Array.isArray(value)) return false;
  if (!["bullish", "bearish", "neutral"].includes(value.direction)) return false;
  if (!Number.isInteger(value.strength_score) || value.strength_score < 0 || value.strength_score > 100) return false;
  if (!["high", "medium", "low"].includes(value.priority)) return false;
  if (typeof value.summary !== "string" || value.summary.length > 1600) return false;
  for (const key of ["bullish_factors", "bearish_factors", "risk_factors", "invalidation_conditions"]) {
    if (!Array.isArray(value[key]) || value[key].length > 8 ||
        !value[key].every(item => typeof item === "string" && item.length <= 400)) return false;
  }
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

async function callGemini(snapshot, signal) {
  const endpoint = `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(GEMINI_MODEL)}:generateContent`;
  return fetch(endpoint, {
    method: "POST",
    headers: {
      "x-goog-api-key": process.env.GEMINI_API_KEY,
      "Content-Type": "application/json"
    },
    body: JSON.stringify({
      systemInstruction: { parts: [{ text: instructions }] },
      contents: [{
        role: "user",
        parts: [{ text: JSON.stringify(snapshot) }]
      }],
      generationConfig: {
        responseMimeType: "application/json",
        responseSchema: geminiResponseSchema,
        temperature: 0.2,
        maxOutputTokens: 700
      }
    }),
    signal
  });
}


async function callGroq(snapshot, signal) {
  return fetch("https://api.groq.com/openai/v1/chat/completions", {
    method: "POST",
    headers: {
      "Authorization": `Bearer ${process.env.GROQ_API_KEY}`,
      "Content-Type": "application/json"
    },
    body: JSON.stringify({
      model: GROQ_MODEL,
      messages: [
        { role: "system", content: instructions },
        { role: "user", content: JSON.stringify(snapshot) }
      ],
      response_format: { type: "json_object" },
      temperature: 0.2,
      max_tokens: 700
    }),
    signal
  });
}

async function callOpenAI(snapshot, signal) {
  return fetch("https://api.openai.com/v1/responses", {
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
        content: [{ type: "input_text", text: JSON.stringify(snapshot) }]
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
    signal
  });
}

async function extractProviderText(responseBody) {
  if (AI_PROVIDER === "groq") {
    const content = responseBody.choices?.[0]?.message?.content;
    return typeof content === "string" ? content : "";
  }
  if (AI_PROVIDER === "gemini") {
    return (responseBody.candidates?.[0]?.content?.parts || [])
      .filter(part => typeof part.text === "string")
      .map(part => part.text)
      .join("");
  }
  return (responseBody.output || [])
    .flatMap(item => item.content || [])
    .filter(item => item.type === "output_text" && typeof item.text === "string")
    .map(item => item.text)
    .join("");
}

app.get("/health", (_req, res) => {
  res.status(200).json({
    status: "ok",
    service: "trademaster-ai-gateway",
    provider: AI_PROVIDER,
    model: ACTIVE_MODEL
  });
});

app.post("/v1/analyze", limiter, verifyAppCheck, async (req, res) => {
  if (AI_PROVIDER === "disabled") {
    return res.status(503).json({ error: "تحلیل هوش مصنوعی ابری فعلاً غیرفعال است؛ از تحلیل الگوریتمی برنامه استفاده کنید." });
  }
  if (!validateSnapshot(req.body)) {
    return res.status(400).json({ error: "ساختار اطلاعات تحلیل معتبر نیست." });
  }

  const snapshot = req.body;
  const controller = new AbortController();
  const timeout = setTimeout(() => controller.abort(), 25000);

  try {
    const upstream = AI_PROVIDER === "gemini"
      ? await callGemini(snapshot, controller.signal)
      : AI_PROVIDER === "groq"
        ? await callGroq(snapshot, controller.signal)
        : await callOpenAI(snapshot, controller.signal);

    const upstreamBody = await upstream.json().catch(() => ({}));
    if (!upstream.ok) {
      const status = upstream.status === 429 ? 503 : 502;
      return res.status(status).json({
        error: upstream.status === 429
          ? "سهمیه یا ظرفیت سرویس هوش مصنوعی موقتاً تکمیل است."
          : upstream.status === 403
            ? "دسترسی این پروژه به سرویس هوش مصنوعی تأیید نشده است."
            : "دریافت تحلیل هوش مصنوعی ناموفق بود."
      });
    }

    const outputText = await extractProviderText(upstreamBody);
    if (!outputText) {
      return res.status(502).json({ error: "پاسخ ساختاریافته‌ای از هوش مصنوعی دریافت نشد." });
    }

    let analysis;
    try {
      analysis = JSON.parse(outputText);
    } catch {
      return res.status(502).json({ error: "قالب پاسخ هوش مصنوعی معتبر نیست." });
    }

    if (!validateAnalysis(analysis)) {
      return res.status(502).json({ error: "ساختار تحلیل دریافتی معتبر نیست." });
    }

    // Server-side guard: AI cannot upgrade a weak, neutral, or opposing base signal.
    if (snapshot.base_signal === "HOLD" || snapshot.base_score < 65) {
      analysis.priority = "low";
    } else if (snapshot.base_score < 85 && analysis.priority === "high") {
      analysis.priority = "medium";
    }
    if (snapshot.base_signal === "BUY" && analysis.direction !== "bullish") {
      analysis.priority = "low";
    }
    if (snapshot.base_signal === "SELL" && analysis.direction !== "bearish") {
      analysis.priority = "low";
    }

    return res.status(200).json({
      symbol: snapshot.symbol,
      market_type: snapshot.market_type,
      provider: AI_PROVIDER,
      model: ACTIVE_MODEL,
      analysis
    });
  } catch (error) {
    const timedOut = error?.name === "AbortError";
    return res.status(timedOut ? 504 : 502).json({
      error: timedOut
        ? "زمان پاسخ هوش مصنوعی به پایان رسید."
        : "ارتباط با سرویس هوش مصنوعی برقرار نشد."
    });
  } finally {
    clearTimeout(timeout);
  }
});

app.use((error, _req, res, _next) => {
  if (error?.type === "entity.too.large") {
    return res.status(413).json({ error: "حجم اطلاعات درخواست بیش از حد مجاز است." });
  }
  return res.status(400).json({ error: "درخواست قابل پردازش نیست." });
});

app.listen(PORT, "0.0.0.0", () => {
  console.log(`TradeMaster AI gateway listening on ${PORT} (provider: ${AI_PROVIDER}, model: ${ACTIVE_MODEL})`);
});
