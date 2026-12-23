import { createRemoteJWKSet, jwtVerify } from "jose";

const JWKS = createRemoteJWKSet(
  new URL("https://firebaseappcheck.googleapis.com/v1/jwks"),
  { cacheMaxAge: 6 * 60 * 60 * 1000 }
);

const INSTRUCTIONS = [
  "You are the secondary market-research assistant inside TradeMaster AI.",
  "IMPORTANT: Write every user-facing string in fluent, natural Persian (Farsi). This includes summary and every item in all factor arrays. Keep only standard indicator names/tickers such as RSI, MACD, SMA20, SMA50 and numeric values in Latin characters when useful. Never answer in English.",
  "Analyze only the supplied snapshot. Do not claim to have live market access or access to data not included in the snapshot.",
  "Do not invent prices, entry levels, stop losses, targets, news, fundamentals, or indicators. Do not infer missing data.",
  "The deterministic scanner is the primary signal source. You are a secondary reviewer, not an order engine.",
  "If indicators conflict, data is insufficient, or the base signal is HOLD, choose neutral and low priority. Never upgrade a weak or HOLD base signal.",
  "Use high priority only when base signal is BUY or SELL, base_score is at least 85, and multiple supplied indicators strongly agree without material contradiction.",
  "strength_score is a qualitative model rating, NOT a calibrated probability or chance of profit. State this clearly in Persian in the summary.",
  "Classify positive evidence as bullish_factors and negative evidence as bearish_factors. Put uncertainty, liquidity, data-quality and market-structure concerns in risk_factors.",
  "CRITICAL SEMANTIC RULE: invalidation_conditions must contain ONLY observable conditions that would invalidate the CURRENT assessment or its underlying directional thesis. Do not put bullish confirmations, bearish confirmations, or ordinary indicator improvements in this field.",
  "For a bullish assessment, possible invalidation examples (only if supported by supplied indicators) include a close below SMA20/SMA50, MACD crossing below its signal line, or momentum turning negative. For a bearish assessment, the inverse may apply. For a neutral assessment, describe only what would invalidate the neutral/sideways thesis, such as a clear confirmed breakout supported by momentum and volume; do not label that breakout itself as a bullish risk.",
  "A move of MACD above its signal line, positive momentum, or rising volume is generally bullish confirmation, not invalidation of a bullish thesis. A move below the signal line, negative momentum, or weakening volume may be bearish evidence, depending on the current assessment.",
  "Do not mechanically list every indicator. Mention only facts actually present in the snapshot and explain conflicts accurately. If a condition cannot be grounded in supplied data, omit it.",
  "Never promise returns and never instruct automatic execution. Return only the required JSON object."
].join(" ");

const responseShape = {
  direction: ["bullish", "bearish", "neutral"],
  priority: ["high", "medium", "low"]
};

function json(data, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store" }
  });
}

function validateSnapshot(v) {
  if (!v || typeof v !== "object" || Array.isArray(v)) return false;
  if (!["crypto", "iran_stock"].includes(v.market_type)) return false;
  if (typeof v.symbol !== "string" || !/^[\p{L}\p{N}._-]{1,24}$/u.test(v.symbol)) return false;
  if (typeof v.timeframe !== "string" || v.timeframe.length > 12) return false;
  if (!["BUY", "SELL", "HOLD"].includes(v.base_signal)) return false;
  if (!Number.isInteger(v.base_score) || v.base_score < 0 || v.base_score > 100) return false;
  if (!v.indicators || typeof v.indicators !== "object" || Array.isArray(v.indicators)) return false;
  const entries = Object.entries(v.indicators);
  return entries.length <= 40 && entries.every(([k, n]) =>
    /^[A-Za-z0-9_]{1,40}$/.test(k) && typeof n === "number" && Number.isFinite(n)
  );
}

function validateAnalysis(v) {
  if (!v || typeof v !== "object" || Array.isArray(v)) return false;
  if (!responseShape.direction.includes(v.direction)) return false;
  if (!Number.isInteger(v.strength_score) || v.strength_score < 0 || v.strength_score > 100) return false;
  if (!responseShape.priority.includes(v.priority)) return false;
  if (typeof v.summary !== "string" || v.summary.length > 1600) return false;
  for (const key of ["bullish_factors", "bearish_factors", "risk_factors", "invalidation_conditions"]) {
    if (!Array.isArray(v[key]) || v[key].length > 8 ||
        !v[key].every(x => typeof x === "string" && x.length <= 400)) return false;
  }
  return true;
}

async function verifyAppCheck(request, env) {
  const token = request.headers.get("X-Firebase-AppCheck");
  if (!token || token.length > 8192) return false;
  try {
    const { payload, protectedHeader } = await jwtVerify(token, JWKS, {
      algorithms: ["RS256"],
      issuer: `https://firebaseappcheck.googleapis.com/${env.FIREBASE_PROJECT_NUMBER}`,
      audience: `projects/${env.FIREBASE_PROJECT_NUMBER}`,
      clockTolerance: 5
    });
    return protectedHeader.typ === "JWT" &&
      payload.sub === env.FIREBASE_APP_ID &&
      typeof payload.iat === "number" &&
      payload.iat <= Math.floor(Date.now() / 1000) + 5;
  } catch {
    return false;
  }
}

async function callGroq(snapshot, env, signal) {
  return fetch("https://api.groq.com/openai/v1/chat/completions", {
    method: "POST",
    headers: {
      authorization: `Bearer ${env.GROQ_API_KEY}`,
      "content-type": "application/json"
    },
    body: JSON.stringify({
      model: env.GROQ_MODEL || "openai/gpt-oss-20b",
      messages: [
        { role: "system", content: INSTRUCTIONS },
        { role: "user", content: JSON.stringify(snapshot) }
      ],
      response_format: {
        type: "json_schema",
        json_schema: {
          name: "trademaster_ai_review",
          strict: true,
          schema: {
            type: "object",
            properties: {
              direction: { type: "string", enum: ["bullish", "bearish", "neutral"] },
              strength_score: { type: "integer" },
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
            ],
            additionalProperties: false
          }
        }
      },
      temperature: 0.2,
      max_tokens: 1200
    }),
    signal
  });
}

// Best-effort per-isolate guard. Configure Cloudflare's account-level rate limiting
// before production use; this in-memory guard is not a distributed quota.
const requestBuckets = new Map();

function rateLimited(request, env) {
  const now = Date.now();
  const ip = request.headers.get("CF-Connecting-IP") || "unknown";
  const limit = Math.max(1, Math.min(60, Number(env.AI_RATE_LIMIT_PER_MINUTE || 5)));
  const current = requestBuckets.get(ip);
  if (!current || now - current.startedAt >= 60_000) {
    requestBuckets.set(ip, { startedAt: now, count: 1 });
    if (requestBuckets.size > 2000) {
      for (const [key, value] of requestBuckets) {
        if (now - value.startedAt >= 60_000) requestBuckets.delete(key);
      }
    }
    return false;
  }
  current.count += 1;
  return current.count > limit;
}

function buildIranStockInvalidation(direction, indicators) {
  const keys = ["last_price", "sma20", "sma50", "macd", "macd_signal", "momentum_5d_percent", "volume_ratio_20d"];
  if (!indicators || !keys.every(key => typeof indicators[key] === "number" && Number.isFinite(indicators[key]))) {
    return null;
  }
  const i = indicators;
  const aboveBoth = i.last_price > i.sma20 && i.last_price > i.sma50;
  const belowBoth = i.last_price < i.sma20 && i.last_price < i.sma50;
  const macdBullish = i.macd > i.macd_signal;
  const macdBearish = i.macd < i.macd_signal;
  const momentumBullish = i.momentum_5d_percent > 0;
  const momentumBearish = i.momentum_5d_percent < 0;
  const volumeConfirmed = i.volume_ratio_20d >= 1;

  if (direction === "neutral") {
    const conditions = [];
    if (!(aboveBoth && macdBullish && momentumBullish && volumeConfirmed)) {
      conditions.push("خروج از وضعیت خنثی به سمت صعود: قیمت بالاتر از SMA20 و SMA50 تثبیت شود، MACD بالاتر از خط سیگنال قرار گیرد، مومنتوم ۵روزه مثبت باشد و نسبت حجم به میانگین ۲۰روزه حداقل ۱ شود.");
    }
    if (!(belowBoth && macdBearish && momentumBearish && volumeConfirmed)) {
      conditions.push("خروج از وضعیت خنثی به سمت نزول: قیمت پایین‌تر از SMA20 و SMA50 تثبیت شود، MACD پایین‌تر از خط سیگنال بماند، مومنتوم ۵روزه منفی باشد و نسبت حجم به میانگین ۲۰روزه حداقل ۱ شود.");
    }
    return conditions;
  }
  if (direction === "bullish") {
    return aboveBoth || (macdBullish && momentumBullish)
      ? ["سناریوی صعودی با بسته‌شدن قیمت پایین‌تر از SMA20، همراه با قرارگرفتن MACD زیر خط سیگنال و منفی‌شدن مومنتوم ۵روزه، بی‌اعتبار می‌شود."]
      : ["برای تأیید سناریوی صعودی، هم‌جهتی قیمت، MACD و مومنتوم باید حفظ شود؛ داده فعلی برای تعیین شرط دقیق‌تر کافی نیست."];
  }
  if (direction === "bearish") {
    return belowBoth || (macdBearish && momentumBearish)
      ? ["سناریوی نزولی با بسته‌شدن قیمت بالاتر از SMA20، همراه با قرارگرفتن MACD بالای خط سیگنال و مثبت‌شدن مومنتوم ۵روزه، بی‌اعتبار می‌شود."]
      : ["برای تأیید سناریوی نزولی، هم‌جهتی قیمت، MACD و مومنتوم باید حفظ شود؛ داده فعلی برای تعیین شرط دقیق‌تر کافی نیست."];
  }
  return [];
}

async function handleAnalyze(request, env) {
  if (rateLimited(request, env)) {
    return json({ error: "تعداد درخواست‌ها زیاد است؛ کمی بعد دوباره تلاش کنید." }, 429);
  }
  if (!(await verifyAppCheck(request, env))) {
    return json({ error: "اعتبارسنجی امنیتی برنامه ناموفق بود." }, 401);
  }

  if ((env.AI_PROVIDER || "disabled").toLowerCase() === "disabled") {
    return json({ error: "تحلیل هوش مصنوعی ابری فعلاً غیرفعال است؛ از تحلیل الگوریتمی برنامه استفاده کنید." }, 503);
  }

  const provider = (env.AI_PROVIDER || "disabled").toLowerCase();
  if (provider !== "groq") {
    return json({ error: "ارائه‌دهنده تنظیم‌شده در این نسخه Worker پشتیبانی نمی‌شود." }, 503);
  }
  if (!env.GROQ_API_KEY) {
    return json({ error: "کلید سرویس هوش مصنوعی روی سرور تنظیم نشده است." }, 503);
  }

  const contentLength = Number(request.headers.get("content-length") || 0);
  if (contentLength > 32 * 1024) return json({ error: "حجم درخواست بیش از حد مجاز است." }, 413);

  let snapshot;
  try {
    const raw = await request.text();
    if (new TextEncoder().encode(raw).byteLength > 32 * 1024) {
      return json({ error: "حجم درخواست بیش از حد مجاز است." }, 413);
    }
    snapshot = JSON.parse(raw);
  } catch {
    return json({ error: "قالب درخواست معتبر نیست." }, 400);
  }
  if (!validateSnapshot(snapshot)) return json({ error: "ساختار اطلاعات تحلیل معتبر نیست." }, 400);

  const controller = new AbortController();
  const timeout = setTimeout(() => controller.abort(), 25_000);
  try {
    const upstream = await callGroq(snapshot, env, controller.signal);
    const body = await upstream.json().catch(() => ({}));
    if (!upstream.ok) {
      return json({
        error: upstream.status === 429
          ? "سهمیه یا ظرفیت سرویس هوش مصنوعی موقتاً تکمیل است."
          : "دریافت تحلیل هوش مصنوعی ناموفق بود."
      }, upstream.status === 429 ? 503 : 502);
    }

    const output = body.choices?.[0]?.message?.content;
    if (typeof output !== "string" || !output) {
      return json({ error: "پاسخ ساختاریافته‌ای از هوش مصنوعی دریافت نشد." }, 502);
    }

    let analysis;
    try { analysis = JSON.parse(output); }
    catch { return json({ error: "قالب پاسخ هوش مصنوعی معتبر نیست." }, 502); }
    if (!validateAnalysis(analysis)) {
      return json({ error: "ساختار تحلیل دریافتی معتبر نیست." }, 502);
    }

    // The AI reviewer cannot upgrade a weak, neutral, or opposing base signal.
    if (snapshot.base_signal === "HOLD" || snapshot.base_score < 65) {
      analysis.priority = "low";
    } else if (snapshot.base_score < 85 && analysis.priority === "high") {
      analysis.priority = "medium";
    }
    if (snapshot.base_signal === "BUY" && analysis.direction !== "bullish") analysis.priority = "low";
    if (snapshot.base_signal === "SELL" && analysis.direction !== "bearish") analysis.priority = "low";

    // Iranian-stock priority is gated by observable liquidity, independently of the technical quality score.
    // Missing or zero quote volume / trade count means high priority is not permitted.
    if (snapshot.market_type === "iran_stock") {
      const tradeVolume = snapshot.indicators.trade_volume;
      const tradeCount = snapshot.indicators.trade_count;
      const liquidityUnavailable =
        typeof tradeVolume !== "number" || tradeVolume <= 0 ||
        typeof tradeCount !== "number" || tradeCount <= 0;
      if (liquidityUnavailable) {
        analysis.priority = "low";
        const liquidityWarning = "به‌دلیل صفر یا نامشخص بودن حجم معاملات یا تعداد معاملات، نقدشوندگی تأیید نشده و اولویت معاملاتی به پایین محدود شده است.";
        if (!analysis.risk_factors.includes(liquidityWarning)) {
          analysis.risk_factors.push(liquidityWarning);
        }
      }
    }

    // For Iranian stocks, derive invalidation/neutral-resolution conditions deterministically from the exact supplied indicators.
    if (snapshot.market_type === "iran_stock") {
      const groundedConditions = buildIranStockInvalidation(analysis.direction, snapshot.indicators);
      if (groundedConditions !== null) analysis.invalidation_conditions = groundedConditions;
    }

    return json({
      symbol: snapshot.symbol,
      market_type: snapshot.market_type,
      provider: "groq",
      model: env.GROQ_MODEL || "openai/gpt-oss-20b",
      analysis
    });
  } catch (error) {
    return json({
      error: error?.name === "AbortError"
        ? "زمان پاسخ هوش مصنوعی به پایان رسید."
        : "ارتباط با سرویس هوش مصنوعی برقرار نشد."
    }, error?.name === "AbortError" ? 504 : 502);
  } finally {
    clearTimeout(timeout);
  }
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (request.method === "GET" && url.pathname === "/health") {
      return json({
        status: "ok",
        service: "trademaster-ai-gateway",
        provider: (env.AI_PROVIDER || "disabled").toLowerCase()
      });
    }
    if (request.method === "POST" && url.pathname === "/v1/analyze") {
      return handleAnalyze(request, env);
    }
    return json({ error: "مسیر درخواست پیدا نشد." }, 404);
  }
};
