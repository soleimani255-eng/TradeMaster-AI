# TradeMaster AI

Native Android assistant for cryptocurrency market monitoring, technical analysis, risk calculations, trade journaling, and historical strategy testing.

## Cryptocurrency capabilities

- Public Binance spot-market candlestick data and 24-hour ticker statistics (change, high/low, and quote volume).
- Multi-asset scanning across BTC, ETH, BNB, SOL, XRP, ADA, DOGE, LINK, AVAX, and LTC.
- Multi-timeframe analysis: 15m, 1h, 4h, 1d, 1w, and 1M.
- Technical analysis using RSI, MACD, SMA/EMA, ADX, directional movement (DI), ATR, Bollinger Bands, and approximate recent support/resistance.
- Signal confirmation across timeframes and an independent 1-hour analysis.
- ATR-based stop-loss and take-profit estimates.
- Background opportunity monitoring using Android JobScheduler and notifications, subject to Android scheduling and battery restrictions.
- Position sizing and risk/reward calculations.
- Trade journal with realized performance, profit factor, open exposure, and planned open risk summaries.
- Walk-forward backtesting with fees, slippage, conservative stop-first handling when both stop and target occur in the same candle, and configurable starting capital and risk percentage.

## Important limitations

- Market analysis is informational and does not guarantee future results.
- The market-data connection uses public Binance spot candles; exchange outages, regional network restrictions, rate limits, or stale data can affect availability.
- Background jobs are not guaranteed to run at exact intervals. Android controls their execution and may defer them.
- Backtest results are estimates. Funding rates, liquidation rules, order-book depth, partial fills, and exchange-specific contract rules are not modeled. Short trades are simulated and may not represent the risks of a particular derivatives venue.
- No broker or exchange order execution is implemented. No trade is placed automatically; all trading decisions and any external execution remain manual.

## Build APK using GitHub Actions

1. Open the repository's Actions tab.
2. Select Build TradeMaster AI APK or open the latest successful run.
3. Scroll to Artifacts and download the TradeMaster-AI-Signed artifact.
4. Extract the ZIP and install the APK on Android.

Pushes to the main branch and the active crypto-completion branch trigger an APK build.


## Contextual help
Secondary explanations are available through compact, labeled help controls on relevant screens. Critical risk and safety warnings remain visible.
