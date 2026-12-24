import json
import math
import os
from typing import Any

import httpx
from fastapi import FastAPI, HTTPException, Request
from pydantic import BaseModel, ConfigDict, Field, field_validator

OLLAMA_URL = os.getenv("OLLAMA_URL", "http://ollama:11434").rstrip("/")
MODEL = os.getenv("DIBA_MODEL", "diba")
MAX_BODY_BYTES = 32 * 1024

app = FastAPI(title="TradeMaster Diba Adapter", docs_url=None, redoc_url=None)

INSTRUCTIONS = """
تو بازبین ثانویه تحلیل بازار در TradeMaster AI هستی. تمام متن‌های خروجی باید فارسی روان باشند.
فقط snapshot داده‌شده را تحلیل کن؛ ادعای دسترسی به قیمت زنده، اخبار یا داده خارج از ورودی نکن.
قیمت، حدضرر، هدف، اندیکاتور یا خبر اختراع نکن. تحلیلگر قطعی برنامه منبع اصلی سیگنال است و تو فقط بازبین هستی، نه موتور سفارش.
اگر داده ناکافی یا اندیکاتورها متناقض‌اند یا base_signal برابر HOLD است، جهت را neutral و اولویت را low انتخاب کن.
اولویت high فقط وقتی مجاز است که سیگنال پایه BUY یا SELL، امتیاز پایه حداقل 85 و چند اندیکاتور ارائه‌شده همسو باشند.
strength_score امتیاز کیفی مدل است، نه احتمال سود؛ این موضوع را در summary روشن کن.
عوامل مثبت را bullish_factors، عوامل منفی را bearish_factors و ابهام/نقدشوندگی/کیفیت داده را risk_factors قرار بده.
invalidation_conditions فقط شرایط قابل مشاهده‌ای باشند که تز فعلی را باطل می‌کنند؛ تأییدهای معمول را به‌عنوان ابطال ننویس.
فقط JSON مطابق schema برگردان.
""".strip()

ANALYSIS_SCHEMA = {
    "type": "object",
    "properties": {
        "direction": {"type": "string", "enum": ["bullish", "bearish", "neutral"]},
        "strength_score": {"type": "integer", "minimum": 0, "maximum": 100},
        "priority": {"type": "string", "enum": ["high", "medium", "low"]},
        "summary": {"type": "string"},
        "bullish_factors": {"type": "array", "items": {"type": "string"}, "maxItems": 8},
        "bearish_factors": {"type": "array", "items": {"type": "string"}, "maxItems": 8},
        "risk_factors": {"type": "array", "items": {"type": "string"}, "maxItems": 8},
        "invalidation_conditions": {"type": "array", "items": {"type": "string"}, "maxItems": 8},
    },
    "required": [
        "direction", "strength_score", "priority", "summary",
        "bullish_factors", "bearish_factors", "risk_factors",
        "invalidation_conditions",
    ],
    "additionalProperties": False,
}


class Snapshot(BaseModel):
    model_config = ConfigDict(extra="forbid")
    market_type: str
    symbol: str = Field(min_length=1, max_length=24, pattern=r"^[\w.\-]+$")
    timeframe: str = Field(min_length=1, max_length=12)
    base_signal: str
    base_score: int = Field(ge=0, le=100)
    indicators: dict[str, float]

    @field_validator("market_type")
    @classmethod
    def valid_market(cls, value: str) -> str:
        if value not in {"crypto", "iran_stock"}:
            raise ValueError("invalid market_type")
        return value

    @field_validator("base_signal")
    @classmethod
    def valid_signal(cls, value: str) -> str:
        if value not in {"BUY", "SELL", "HOLD"}:
            raise ValueError("invalid base_signal")
        return value

    @field_validator("indicators")
    @classmethod
    def valid_indicators(cls, value: dict[str, float]) -> dict[str, float]:
        if len(value) > 40:
            raise ValueError("too many indicators")
        for key, number in value.items():
            if not key.isascii() or not key.replace("_", "").isalnum() or len(key) > 40:
                raise ValueError("invalid indicator name")
            if not math.isfinite(number):
                raise ValueError("indicator must be finite")
        return value


@app.get("/health")
async def health() -> dict[str, str]:
    return {"status": "ok", "service": "trademaster-diba-adapter", "model": MODEL}


@app.post("/v1/analyze")
async def analyze(snapshot: Snapshot, request: Request) -> dict[str, Any]:
    content_length = request.headers.get("content-length")
    if content_length and int(content_length) > MAX_BODY_BYTES:
        raise HTTPException(status_code=413, detail="درخواست بیش از حد بزرگ است.")

    payload = snapshot.model_dump()
    async with httpx.AsyncClient(timeout=35.0) as client:
        try:
            response = await client.post(
                f"{OLLAMA_URL}/api/chat",
                json={
                    "model": MODEL,
                    "messages": [
                        {"role": "system", "content": INSTRUCTIONS},
                        {"role": "user", "content": json.dumps(payload, ensure_ascii=False)},
                    ],
                    "format": ANALYSIS_SCHEMA,
                    "stream": False,
                    "options": {"temperature": 0},
                },
            )
            response.raise_for_status()
            content = response.json().get("message", {}).get("content", "")
            analysis = json.loads(content)
        except (httpx.HTTPError, ValueError, TypeError, json.JSONDecodeError) as exc:
            raise HTTPException(status_code=502, detail="پاسخ مدل دیبا معتبر یا در دسترس نیست.") from exc

    required = set(ANALYSIS_SCHEMA["required"])
    if not isinstance(analysis, dict) or set(analysis) != required:
        raise HTTPException(status_code=502, detail="ساختار پاسخ مدل معتبر نیست.")
    if analysis["direction"] not in {"bullish", "bearish", "neutral"}:
        raise HTTPException(status_code=502, detail="جهت تحلیل معتبر نیست.")
    if analysis["priority"] not in {"high", "medium", "low"}:
        raise HTTPException(status_code=502, detail="اولویت تحلیل معتبر نیست.")
    if not isinstance(analysis["strength_score"], int) or not 0 <= analysis["strength_score"] <= 100:
        raise HTTPException(status_code=502, detail="امتیاز تحلیل معتبر نیست.")
    if not isinstance(analysis["summary"], str) or len(analysis["summary"]) > 1600:
        raise HTTPException(status_code=502, detail="خلاصه تحلیل معتبر نیست.")
    for key in ("bullish_factors", "bearish_factors", "risk_factors", "invalidation_conditions"):
        if not isinstance(analysis[key], list) or len(analysis[key]) > 8:
            raise HTTPException(status_code=502, detail="فهرست عوامل تحلیل معتبر نیست.")
        if not all(isinstance(item, str) and len(item) <= 400 for item in analysis[key]):
            raise HTTPException(status_code=502, detail="متن عوامل تحلیل معتبر نیست.")

    if snapshot.base_signal == "HOLD" or snapshot.base_score < 65:
        analysis["priority"] = "low"
    elif snapshot.base_score < 85 and analysis["priority"] == "high":
        analysis["priority"] = "medium"
    if snapshot.base_signal == "BUY" and analysis["direction"] != "bullish":
        analysis["priority"] = "low"
    if snapshot.base_signal == "SELL" and analysis["direction"] != "bearish":
        analysis["priority"] = "low"

    if snapshot.market_type == "iran_stock":
        volume = snapshot.indicators.get("trade_volume", 0)
        count = snapshot.indicators.get("trade_count", 0)
        if volume <= 0 or count <= 0:
            analysis["priority"] = "low"
            warning = "به‌دلیل نامشخص بودن حجم یا تعداد معاملات، نقدشوندگی تأیید نشده است."
            if warning not in analysis["risk_factors"]:
                analysis["risk_factors"].append(warning)

    return {
        "symbol": snapshot.symbol,
        "market_type": snapshot.market_type,
        "provider": "diba",
        "model": MODEL,
        "analysis": analysis,
    }
