import test from "node:test";
import assert from "node:assert/strict";
import { buildIranStockInvalidation } from "../src/index.js";

const bullish = {
  last_price: 120,
  sma20: 110,
  sma50: 100,
  macd: 2,
  macd_signal: 1,
  momentum_5d_percent: 3,
  volume_ratio_20d: 1.4
};

const bearish = {
  last_price: 80,
  sma20: 90,
  sma50: 100,
  macd: -2,
  macd_signal: -1,
  momentum_5d_percent: -3,
  volume_ratio_20d: 1.4
};

test("bullish assessment gets only a grounded invalidation condition", () => {
  const result = buildIranStockInvalidation("bullish", bullish);
  assert.equal(result.length, 1);
  assert.match(result[0], /پایین‌تر از SMA20/);
});

test("bullish assessment omits invalidation when evidence is not aligned", () => {
  assert.deepEqual(buildIranStockInvalidation("bullish", bearish), []);
});

test("bearish assessment gets only a grounded invalidation condition", () => {
  const result = buildIranStockInvalidation("bearish", bearish);
  assert.equal(result.length, 1);
  assert.match(result[0], /بالاتر از SMA20/);
});

test("bearish assessment omits invalidation when evidence is not aligned", () => {
  assert.deepEqual(buildIranStockInvalidation("bearish", bullish), []);
});

test("neutral assessment describes the opposite confirmed breakout", () => {
  const result = buildIranStockInvalidation("neutral", bullish);
  assert.equal(result.length, 1);
  assert.match(result[0], /خروج از وضعیت خنثی به سمت نزول/);
});

test("missing indicators do not produce invented conditions", () => {
  assert.equal(buildIranStockInvalidation("bullish", { last_price: 100 }), null);
});
