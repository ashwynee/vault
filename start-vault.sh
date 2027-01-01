#!/usr/bin/env sh
set -eu
cd "$(dirname "$0")"
echo 'Starting Vault v0.6.0. Open http://127.0.0.1:8765 after startup. Ctrl+C stops Vault.'
exec java -jar backend/target/vault-api-0.6.0-SNAPSHOT.jar
