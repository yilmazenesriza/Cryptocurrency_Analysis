#!/usr/bin/env sh
set -e
cd "$(dirname "$0")"
echo "==> Frontend build"
cd frontend
[ -d node_modules ] || npm ci
npm run build
cd ..
echo "==> docker compose up --build"
docker compose up --build "$@"
