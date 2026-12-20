# Deployment preparation — NOT deployed

This document is preparation only. No Cloud Run service, API key, billing account, or paid provider is activated by these files.

## Safe default

The gateway defaults to `AI_PROVIDER=disabled`. The app's algorithmic scanner continues to operate and no model API is called.

## Before any deployment

1. Confirm whether Cloud Run hosting costs are acceptable; a disabled model provider does not make hosting automatically free.
2. Keep the provider disabled for initial infrastructure checks.
3. Configure a dedicated Cloud Run service account and Firebase App Check verification permissions.
4. Keep Firebase App Check enforcement disabled until a released app has been verified.
5. Do not create or upload provider keys until the user explicitly approves a paid provider.

## Paid provider activation — explicit approval only

For OpenAI, create a key, store it in Secret Manager, and set `AI_PROVIDER=openai`, `OPENAI_MODEL`, and the secret binding. API billing is separate from ChatGPT subscriptions.

For Gemini in EEA distribution/use, use only a paid Google AI service with billing enabled; the Gemini Developer API free tier must not be used for an API client made available to EEA users.

Never commit service-account credentials or provider keys. Configure spending limits, provider quotas, Cloud Run maximum instances, and budget alerts before enabling a paid provider.

## Safety checks

- `GET /health` reports `provider: disabled` before any paid provider is enabled.
- `POST /v1/analyze` returns a controlled 503 while disabled.
- Invalid/missing Firebase App Check tokens are rejected.
- There is no automatic fallback to OpenAI or another billable provider.
- The algorithmic scanner remains usable if the gateway is unavailable.
