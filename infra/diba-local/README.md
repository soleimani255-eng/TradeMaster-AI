# TradeMaster local Diba inference server

This folder provisions a self-hosted **Diba-Base Q4_K_M** model behind an HTTPS + HTTP Basic Auth gateway. Run it on a server physically hosted in Iran if in-country inference is required. The model process itself does not need internet access after the model and container images have been downloaded.

## What this provides

- Diba-Base, approximately 4B parameters, using the publisher's GGUF quantization and Ollama Modelfile.
- A small FastAPI adapter exposing the TradeMaster `/v1/analyze` response envelope, backed by Ollama locally.
- Caddy HTTPS termination and Basic Auth; Ollama's port 11434 is not published to the host.
- Persistent model/runtime volumes.
- No Cloudflare, Groq, or Firebase dependency for inference requests.

The model is published by Dibachain under Apache-2.0. Review the upstream model card and terms before redistribution or commercial use: https://huggingface.co/Dibachain/Diba-Base

## Requirements

- Linux server with Docker Engine and Docker Compose plugin.
- At least 8 GB RAM recommended for initial CPU testing; actual memory and speed depend on context length and concurrent requests. More RAM/CPU or a compatible GPU-backed runtime may be needed for production.
- A domain whose DNS A/AAAA records point to the server, with inbound TCP 80/443 available for automatic TLS. If the service must remain reachable only over an Iranian private network, deploy behind an approved VPN/private network and use an internal certificate authority instead of exposing it publicly.
- Outbound access during installation to download Docker images and the model. Once downloaded, inference can run without internet access.

## Install

From the repository root:

```bash
cd infra/diba-local
cp .env.example .env.example.backup
chmod +x setup.sh
./setup.sh
```

The script asks for the domain, contact email, API username, and a strong password. It downloads the official GGUF and Modelfile, creates a password hash, writes a private `.env` file with mode 600, and starts the services.

Do not commit or share `.env`. Do not publish Ollama's port 11434. Restrict access to the gateway with firewall rules or a VPN allowlist wherever possible.

## Test

After DNS and HTTPS become active:

```bash
curl --fail --user 'YOUR_USER:YOUR_PASSWORD' https://YOUR_DOMAIN/health
```

TradeMaster-compatible analysis request:

```bash
curl --fail --user 'YOUR_USER:YOUR_PASSWORD' \
  https://YOUR_DOMAIN/v1/analyze \
  -H 'Content-Type: application/json' \
  -d '{
    "market_type": "iran_stock",
    "symbol": "فولاد",
    "timeframe": "1d",
    "base_signal": "HOLD",
    "base_score": 50,
    "indicators": {
      "last_price": 1000,
      "sma20": 990,
      "sma50": 980,
      "macd": 1.2,
      "macd_signal": 1.4,
      "momentum_5d_percent": -0.5,
      "volume_ratio_20d": 0.8,
      "trade_volume": 100000,
      "trade_count": 120
    }
  }'
```

The adapter validates the snapshot, requests schema-constrained JSON from local Diba, validates the response, and applies conservative base-signal and liquidity priority gates.

## Offline operation

After the first successful installation and model creation, inference does not require Hugging Face, Groq, Cloudflare, or Firebase. The host still needs power and local network connectivity. The initial setup needs internet access to obtain the container images and model. Save the images and model files if you need to rebuild in a fully disconnected environment.

**Important:** offline model inference does not make Iranian exchange quotes available offline. TradeMaster still needs a market-data source reachable on the local network or a previously cached dataset.

## TradeMaster integration status

This is the isolated inference layer only. The Android app currently expects the TradeMaster `/v1/analyze` response contract and Firebase App Check; this server exposes Ollama's `/v1/chat/completions` contract with Basic Auth. A dedicated authenticated adapter is still required before connecting the app. Do not put this server password in the APK.

The model is a secondary Persian-language reviewer, not a source of prices or trading signals. The deterministic scanner and risk controls remain authoritative. Live broker order execution is out of scope and must remain disabled.

## Operations

```bash
docker compose ps
docker compose logs -f ollama
docker compose logs -f gateway
docker compose down
```

Do not use `docker compose down -v` unless you intend to delete the persistent Ollama model volume.
