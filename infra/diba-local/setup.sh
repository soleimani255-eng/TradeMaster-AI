#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")"

command -v docker >/dev/null 2>&1 || {
  echo "Docker is required. Install Docker Engine and the Compose plugin first."
  exit 1
}
docker compose version >/dev/null 2>&1 || {
  echo "Docker Compose plugin is required."
  exit 1
}
command -v curl >/dev/null 2>&1 || {
  echo "curl is required."
  exit 1
}

if [[ -f .env ]]; then
  echo ".env already exists. Keep it; remove it only if you intend to recreate credentials."
  exit 1
fi

read -r -p "Domain pointing to this server (e.g. ai.example.ir): " domain
read -r -p "ACME contact email: " email
read -r -p "API username [trademaster]: " username
username="${username:-trademaster}"
read -r -s -p "Strong API password (minimum 20 characters): " password
echo

[[ "$domain" =~ ^[A-Za-z0-9.-]+$ ]] || { echo "Invalid domain."; exit 1; }
[[ "$email" == *@*.* ]] || { echo "Invalid email."; exit 1; }
[[ "$username" =~ ^[A-Za-z0-9._-]{3,40}$ ]] || { echo "Invalid username."; exit 1; }
[[ ${#password} -ge 20 ]] || { echo "Password must contain at least 20 characters."; exit 1; }

mkdir -p models/diba
echo "Downloading the official Diba-Base Q4_K_M model and Modelfile..."
curl --fail --location --retry 3 \
  "https://huggingface.co/Dibachain/Diba-Base/resolve/main/diba-base-q4_k_m.gguf?download=true" \
  --output models/diba/diba-base-q4_k_m.gguf
curl --fail --location --retry 3 \
  "https://huggingface.co/Dibachain/Diba-Base/resolve/main/Modelfile?download=true" \
  --output models/diba/Modelfile

grep -q "diba-base-q4_k_m.gguf" models/diba/Modelfile || {
  echo "Downloaded Modelfile does not reference the expected GGUF file."
  exit 1
}

echo "Generating a password hash..."
password_hash="$(docker run --rm caddy:2-alpine caddy hash-password --plaintext "$password")"
unset password

umask 077
cat > .env <<EOF
DIBA_DOMAIN=$domain
ACME_EMAIL=$email
DIBA_USER=$username
DIBA_PASSWORD_HASH=$password_hash
EOF
chmod 600 .env

echo "Starting the local model service..."
docker compose up -d ollama gateway

echo "Waiting for Ollama..."
for _ in $(seq 1 60); do
  if docker compose exec -T ollama ollama list >/dev/null 2>&1; then
    break
  fi
  sleep 5
done

docker compose exec -T ollama sh -lc 'cd /models/diba && ollama create diba -f Modelfile'

echo
echo "Diba-Base is installed. API base URL: https://$domain/v1"
echo "Model name: diba"
echo "Credentials are stored only in infra/diba-local/.env (permissions 600)."
echo "Keep port 11434 private; only the authenticated HTTPS gateway is published."
echo "Before production use, run the TradeMaster compatibility and historical-market evaluation."
