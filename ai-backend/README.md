# TradeMaster AI — Secure AI Gateway

This service is the server-side bridge between the Android app and the OpenAI Responses API.

## Security model

- The OpenAI API key is read only from the server environment / Secret Manager.
- The Android APK must never contain the OpenAI key or a reusable gateway secret.
- Every analysis request requires a valid Firebase App Check token in `X-Firebase-AppCheck`.
- Optionally set `FIREBASE_APP_ID` to allow only the registered Android app.
- Requests are size-limited and rate-limited. For production, also configure Cloud Run maximum instances, budget alerts, and provider spend limits.

## Required server configuration

- `OPENAI_API_KEY`: OpenAI project API key, stored in the hosting platform's secret manager.
- `OPENAI_MODEL`: optional model name; defaults to `gpt-4o-mini`.
- `FIREBASE_PROJECT_ID`: Firebase project ID used by Firebase Admin SDK.
- `FIREBASE_APP_ID`: optional exact Android Firebase App ID.

The Cloud Run service account must have permission to access the configured secrets. Use Application Default Credentials; do not put a service-account JSON file in this repository.

## Endpoints

- `GET /health`: service health check.
- `POST /v1/analyze`: accepts a compact market snapshot and returns a structured AI review. Requires Firebase App Check.

The request contains market type, symbol, timeframe, deterministic scanner signal and score, and indicator evidence. The model is explicitly instructed not to invent price levels or override weak/neutral deterministic signals.

## Local development

Use Node.js 22 or later:

```bash
npm install
export OPENAI_API_KEY="..."
export FIREBASE_PROJECT_ID="..."
npm start
```

For local tests, use Firebase App Check debug tokens only in a private development environment. Never ship debug tokens in a release APK.

## Deployment prerequisites

Before connecting the Android client, create a Firebase project, register the Android app, enable App Check with Play Integrity for release builds, and deploy this service to a private/controlled Cloud Run service. Configure the OpenAI key as a Cloud Run secret, not as a build argument or repository file.

ChatGPT subscriptions and API usage are billed separately. Set provider budget alerts and a hard spend limit before enabling live analysis.

## Safety and scope

The AI review is advisory. Its strength score is not a probability of profit. The deterministic market engine remains responsible for entry/stop/target calculations, and all order execution remains manual.
