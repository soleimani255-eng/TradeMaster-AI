# Deployment preparation (Google Cloud Run)

This guide prepares a secure deployment in `europe-west3` (Frankfurt). It does not deploy anything and does not create billable resources by itself.

## Before deployment

1. Confirm the Google Cloud billing account and understand that Cloud Run hosting may incur charges even when the Gemini model's API tier is free.
2. Create a Gemini API key in Google AI Studio. Do not send it in chat, add it to GitHub, or put it in the APK.
3. Store the key in Google Secret Manager as `gemini-api-key`.
4. Choose a dedicated Cloud Run service account and grant it the Firebase App Check token-verification permission required by Firebase Admin SDK for project `trademaster-ai-70308`.
5. Confirm the Android app is registered in Firebase App Check with Play Integrity. Keep App Check enforcement disabled until a real request from the released app is verified.

## Deploy only after explicit approval

From the repository root:

```bash
gcloud run deploy trademaster-ai-gateway \
  --source ai-backend \
  --region europe-west3 \
  --allow-unauthenticated \
  --service-account YOUR_CLOUD_RUN_SERVICE_ACCOUNT \
  --set-env-vars AI_PROVIDER=gemini,GEMINI_MODEL=gemini-3.5-flash-lite,FIREBASE_PROJECT_ID=trademaster-ai-70308,FIREBASE_APP_ID=1:681651230655:android:9f38321172ad2601aa330a,AI_RATE_LIMIT_PER_MINUTE=5 \
  --set-secrets GEMINI_API_KEY=gemini-api-key:latest \
  --min 0 \
  --max 1 \
  --concurrency 5 \
  --timeout 30
```

Replace the service-account placeholder locally. Never commit a service-account key file. The Cloud Run runtime should use its attached identity (Application Default Credentials).

The gateway itself verifies Firebase App Check on every `POST /v1/analyze` request. The Cloud Run endpoint is publicly reachable so the Android client can connect, but requests without a valid App Check token are rejected. Do not enable Firebase App Check enforcement for other Firebase services as part of this deployment.

## Verify

After deployment, check:

- `GET https://YOUR_CLOUD_RUN_URL/health` reports the selected provider/model.
- A valid Android release request succeeds with a Play Integrity App Check token.
- Missing or invalid App Check tokens are rejected.
- Gemini quota exhaustion returns a controlled error and does not switch to OpenAI.
- The Cloud Run maximum instance count, Gemini quota, and Google Cloud budget alerts are configured.

Only after these checks should the gateway URL be entered in the app's AI settings.

## Switch to paid OpenAI later

Only after explicit approval, create an `openai-api-key` secret and update the Cloud Run service configuration:

- `AI_PROVIDER=openai`
- `OPENAI_MODEL=gpt-4o-mini`
- `OPENAI_API_KEY` from Secret Manager
- Set a conservative `AI_RATE_LIMIT_PER_MINUTE` and an API spending limit.

No Android APK change is required. There is deliberately no automatic Gemini-to-OpenAI fallback, preventing unexpected paid usage.

## Cost boundaries

- Gemini API free-tier availability and quotas are determined by Google and can change. A free model does not make Cloud Run hosting free.
- Keep Cloud Run at zero minimum instances and one maximum instance initially.
- Configure Google Cloud budget alerts and provider quotas before production use.
- The app sends AI requests only for up to two top-ranked, confirmed opportunities in a manual scan. Automatic scans remain algorithmic to limit requests.
