# Architecture

## Prototype (implemented)
React + TypeScript + Vite -> local dev proxy -> Java 21 Spring Boot read-only synthetic catalog.
No storage, upload, OCR, account, external API, analytics, or cloud. Java binds IPv4 loopback. The API is not an authentication boundary; it serves only fictional metadata.

## Target (not implemented)
Tauri webview -> narrow Rust command bridge -> local Java process (prefer authenticated stdio RPC; alternatively ephemeral loopback port plus per-launch random capability and strict Origin/Host validation) -> vault service.

Separate modules: document ingestion, cryptography/key lifecycle, encrypted metadata/index, relationship/rules, reminders and backup. Use a versioned encrypted blob format, random opaque file IDs and SQLCipher for searchable metadata only after validating native Java/desktop packaging. Use Tika and Tesseract in isolated processes with CPU/time/memory limits; never trust parsed content as executable instructions. Local notifications should avoid revealing document names on lock screens.

## Security design
Generate a random vault data key with a cryptographically secure RNG. Derive a wrapping key from a master passphrase using Argon2id, unique random salt and versioned calibrated parameters; wrap the data key with authenticated encryption. Use AES-256-GCM with fresh unique 96-bit nonces per encryption under a key; authenticate format/version/object identity; reject tampering. Use established reviewed libraries. Encrypt metadata, indexes, thumbnails and backups; do not log extracted content. Password changes rewrap the data key; recovery requires an explicitly configured recovery secret. No password reset backdoor.

Lock clears accessible keys and decrypted UI state on idle/lock; process memory wiping is best effort. Original files outside the vault are unaffected by import. No secure deletion guarantees on SSDs. Backup format must authenticate contents and support tested restore. File writes should be atomic and recoverable.

## Rules and relationships
Versioned JSON templates identify document types and eligibility predicates, with source and last reviewed date. Readiness is advisory, not official eligibility. Link documents using explicit relation types and user-confirmed metadata. Avoid exposing raw IDs or extracting more than needed.

## Release gates
Local-only behavior verified with network denied, malicious input and tamper tests, encrypted persistence/backup, no plaintext files or logs, signed/reproducible packaging where feasible, dependency inventory and licensing review. A security audit is not implied by open source.
