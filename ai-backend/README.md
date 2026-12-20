# TradeMaster AI — Multi-provider AI Gateway

This service is the secure server-side bridge between the Android app and an AI provider. The provider is selected on the server; the APK never contains provider credentials.

## Provider modes

### Free-first mode (default)

Set:

- `AI_PROVIDER=gemini`
- `GEMINI_MODEL=gemini-3.5-flash-lite` (default)
- `GEMINI_API_KEY` as a server secret
- `AI_RATE_LIMIT_PER_MINUTE=5` (default for Gemini)

Gemini API projects may have a free tier, but eligibility and quotas are determined by Google and are not guaranteed for every account or project. Check the project's AI Studio usage and rate-limit pages before enabling live traffic. Free-tier data handling may differ from paid-tier handling; review Google's current terms before sending any data.

### Paid mode (only after explicit approval)

Set:

- `AI_PROVIDER=openai`
- `OPENAI_MODEL=gpt-4o-mini` (default)
- `OPENAI_API_KEY` as a server secret
- `AI_RATE_LIMIT_PER_MINUTE=12` (default for OpenAI)

Switching provider is a server configuration change. No Android APK change is required. The gateway does not automatically fall back from Gemini to OpenAI, so exhausting a free quota can never unexpectedly create paid API usage.

## Security model

- Provider keys are read only from the hosting platform's secret manager.
- Never put a provider key, service-account JSON, or reusable gateway secret in the Android APK, GitHub source, build arguments, or chat.
- Every analysis request requires a valid Firebase App Check token in `X-Firebase-AppCheck`.
- Optionally set `FIREBASE_APP_ID` to allow only the registered Android app.
- Requests are size-limited and rate-limited.
- For production, configure hosting maximum instances, request limits, provider quotas, and budget alerts.

## Required configuration

Always required:

- `AI_PROVIDER`: `gemini` (default) or `openai`.
- `FIREBASE_PROJECT_ID`: Firebase project ID used by Firebase Admin SDK.
- `FIREBASE_APP_ID`: optional exact Android Firebase App ID.
- `AI_RATE_LIMIT_PER_MINUTE`: optional integer from 1 to 60.

Provider-specific:

- Gemini mode: `GEMINI_API_KEY`; optional `GEMINI_MODEL`.
- OpenAI mode: `OPENAI_API_KEY`; optional `OPENAI_MODEL`.

The Cloud Run service account must use Application Default Credentials and have permission to verify Firebase App Check. Do not upload a service-account JSON file to this repository.

## Endpoints

- `GET /health`: health check and active provider/model.
- `POST /v1/analyze`: accepts a compact market snapshot and returns a structured AI review. Requires Firebase App Check.

The request contains market type, symbol, timeframe, deterministic scanner signal and score, and indicator evidence. The model must not invent price levels or override weak/neutral deterministic signals.

## Local development

Use Node.js 22 or later. Set only the secrets for the provider selected by `AI_PROVIDER`, plus `FIREBASE_PROJECT_ID`, then run:

```bash
npm install
AI_PROVIDER=gemini GEMINI_API_KEY=... FIREBASE_PROJECT_ID=... npm start
```

For local tests, use Firebase App Check debug tokens only in a private development environment. Never ship debug tokens in a release APK.

## Safety and scope

The AI review is advisory. Its strength score is a qualitative model rating, not a probability of profit. The deterministic market engine remains responsible for entry/stop/target calculations, and all order execution remains manual. If AI is unavailable, the deterministic scanner must continue to work without AI enrichment.
