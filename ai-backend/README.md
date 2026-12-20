# TradeMaster AI — Secure multi-provider AI gateway

This backend is an optional server-side bridge. The Android APK contains no provider credentials.

## Free mode (initial option)

The gateway supports GroqCloud's Free tier using the `openai/gpt-oss-20b` model:

- Set `AI_PROVIDER=groq`.
- Store `GROQ_API_KEY` only in the hosting platform's secret manager.
- Groq's Free tier has model-specific request and token limits. The exact limits are shown in the Groq console and can change.
- Stay on Groq's Free plan. Do not add a payment method or upgrade to the Developer tier unless the user explicitly approves paid usage.
- When the free quota is reached, the gateway returns a controlled error. It never switches automatically to a paid provider.

For EEA availability, review Groq's current Services Agreement and regional terms before production distribution. The agreement permits API integration into a customer application, but Groq's cloud services are developer/business services rather than consumer services. Confirm the account's eligibility and intended app distribution with Groq before public rollout.

## Default safe mode

The repository and deployment examples default to `AI_PROVIDER=disabled`. In this mode:

- No Gemini, Groq, or OpenAI API is called.
- The app continues to use its deterministic scanner and technical analysis.
- No model API charges can occur.

There is currently no approved, verified free Gemini Developer API configuration for distribution to EEA users. Google's terms require paid services when an API client is made available to users in the EEA, Switzerland, or UK. Do not use Gemini's free tier for that purpose.

## Optional paid AI modes (explicit approval required)

### OpenAI

Set `AI_PROVIDER=openai`, `OPENAI_MODEL` and store `OPENAI_API_KEY` only in the hosting platform's secret manager. API billing is separate from ChatGPT subscriptions. Configure provider-side spending limits and conservative rate limits before enabling.

### Gemini paid tier

Set `AI_PROVIDER=gemini`, `GEMINI_MODEL` and store `GEMINI_API_KEY` only in the hosting platform's secret manager. For EEA distribution/use, use a paid Google AI service with billing enabled and review the current terms.

There is no automatic fallback between providers. The gateway never silently switches from free mode to a billable provider.

## Security model

- Provider keys are read only from the hosting platform's secret manager.
- Never put a provider key, service-account JSON, or reusable gateway secret in the Android APK, GitHub source, build arguments, or chat.
- Every analysis request requires a valid Firebase App Check token in `X-Firebase-AppCheck`.
- Optionally set `FIREBASE_APP_ID` to allow only the registered Android app.
- Requests are size-limited, time-limited, and rate-limited.
- For production, configure hosting maximum instances, request limits, provider quotas, and budget alerts.

## Configuration

Required for a deployed gateway:

- `AI_PROVIDER`: `disabled` (default), `groq`, `openai`, or `gemini`.
- `FIREBASE_PROJECT_ID`: Firebase project ID used by Firebase Admin SDK.
- `FIREBASE_APP_ID`: optional exact Android Firebase App ID.
- `AI_RATE_LIMIT_PER_MINUTE`: optional integer from 1 to 60.

Provider-specific secrets are required only when that provider is explicitly enabled.

## Endpoints

- `GET /health`: health check and active provider/model.
- `POST /v1/analyze`: accepts a compact market snapshot and returns a structured AI review. Requires Firebase App Check. Returns HTTP 503 while provider mode is disabled.

The request contains market type, symbol, timeframe, deterministic scanner signal and score, and indicator evidence. The model must not invent price levels or override weak/neutral deterministic signals.

## Local development

Use Node.js 22 or later. For the default no-AI mode, set `AI_PROVIDER=disabled` and `FIREBASE_PROJECT_ID`. Provider testing requires a key stored outside source control.

## Safety and scope

The AI review is advisory. Its strength score is a qualitative model rating, not a probability of profit. The deterministic market engine remains responsible for entry/stop/target calculations, and all order execution remains manual. If AI is unavailable, the deterministic scanner must continue to work without AI enrichment.
