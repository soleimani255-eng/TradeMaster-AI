# TradeMaster AI Cloudflare Worker Gateway

This Worker is a Cloudflare-compatible replacement for the Node/Express gateway. It verifies Firebase App Check tokens using Firebase's rotating JWKS public keys and keeps provider credentials in Worker secrets.

## Safe defaults

- `AI_PROVIDER=disabled` by default; no AI provider calls or charges are made.
- Groq is the only provider implemented in this Worker version.
- No Groq key is included in source, GitHub, or the Android APK.
- AI output remains secondary to the deterministic scanner. It cannot upgrade weak, HOLD, or opposing signals.
- The strength score is qualitative, not a probability of profit.
- `/health` is public and does not expose secrets.
- `/v1/analyze` requires a valid Firebase App Check token and the configured Android App ID.

## Cloudflare dashboard setup

When importing this repository, set the Root directory to `cloudflare-worker`. The Wrangler configuration is in that directory. Use `npx wrangler deploy` as the build/deploy command, or leave the detected command if Cloudflare selects it automatically.

Do not deploy until the Worker source has passed review and the user explicitly approves deployment. Deployment itself is not a provider charge, but Cloudflare account limits and any usage beyond the Free plan must be monitored.

After a first deployment (with provider disabled), add `GROQ_API_KEY` as a Worker Secret only after the user creates a Groq key and explicitly chooses to enable the free provider. Never put it in `wrangler.toml`, GitHub, or app code. Keep `AI_PROVIDER=disabled` until that separate approval.

To enable Groq later, set the Worker variable `AI_PROVIDER=groq` and add secret `GROQ_API_KEY`. Do not enable a paid provider or upgrade a provider account without explicit approval.

## Firebase App Check

Verification follows Firebase's documented procedure:
- JWKS: https://firebaseappcheck.googleapis.com/v1/jwks
- Algorithm: RS256
- Issuer: `https://firebaseappcheck.googleapis.com/681651230655`
- Audience: `projects/681651230655`
- Subject: `1:681651230655:android:9f38321172ad2601aa330a`

Firebase public keys are rotated and cached by the `jose` remote JWK set helper. Tokens are not accepted based on decoding alone; their signature and claims are verified.

## Operational note

The included in-memory per-isolate request guard is only a best-effort safeguard and is not a distributed rate limit. Configure Cloudflare account-level rate limiting before production traffic. The Worker has no persistent database and does not execute trades.
