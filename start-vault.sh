#!/usr/bin/env sh
set -eu
cd "$(dirname "$0")"
echo 'Open http://127.0.0.1:8765 after startup. Ctrl+C stops Vault.'
exec java -jar backend/target/vault-api-0.2.0-SNAPSHOT.jar
