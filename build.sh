#!/usr/bin/env sh
set -eu
cd "$(dirname "$0")"
(cd frontend && npm ci --no-audit --no-fund && npm run build)
(cd backend && mvn -B clean package)
printf '%s\n' 'Build complete. Run sh start-vault.sh.'
