# Architecture

## Current implementation
React/TypeScript builds static assets embedded in the Spring Boot 3 Java 21 JAR. Spring serves both UI and REST API at http://127.0.0.1:8765. No account or cloud. The browser obtains an ephemeral capability from the same origin, sends it in a custom header for API access and stores no key, document or token in browser storage. Loopback host, Origin and Sec-Fetch-Site checks plus CSP defend against ordinary cross-origin webpage access; they are not local OS authentication.

VaultStore synchronizes mutations and owns an OS file lock, key and in-memory document records. Its sole data container is versioned: 6-byte magic/version, 16-byte Argon2id salt, 12-byte nonce, AES-GCM ciphertext with 16-byte tag. The entire header is authenticated. Argon2id derives the 256-bit content key directly from the master passphrase using 64 MiB memory, 3 iterations and one lane. There is no separate key wrapping, verifier or password recovery. Every write uses a new random 96-bit nonce and encrypted temporary file, forces the file and atomically replaces the container or fails. Lock wipes the held key and document byte arrays on a best-effort basis; JVM copies and immutable text cannot be guaranteed erased. A crash can leave an encrypted temporary file.

The snapshot stores data bytes, hashes, notes, metadata, links, and extracted text together. Limits: 200 documents, 8 MiB each, 32 MiB source bytes, 52 MiB ciphertext container. Linear search and full-snapshot rewrites are intentional MVP tradeoffs. Checks use version-in-code example templates and unexpired document type matching; no authoritative eligibility claims.

Optional extraction is opt-in. Text is decoded locally; PDF and image tools run via ProcessBuilder with stdin/stdout, without a shell, with a 12-second time limit and bounded output. No OS sandbox is applied; external tool behavior is not guaranteed. No direct browser PDF rendering. Downloads export plaintext explicitly.

Backup is a copy of the encrypted container, authenticated on restoration with the original password, and only written into an empty vault. Backup rollback is not detected. Imported originals outside Vault remain unaffected.

## Future
Move to a per-document encrypted blob format and SQLCipher metadata when storage size warrants it; add password changes and wrapped recovery keys, authenticated backup rotation, isolated parser processes, local notifications, audit events, Tauri native packaging with private IPC, dependency/SBOM checks and platform-specific signing. Do not ship real-data support before independent security review.

References: https://cheatsheetseries.owasp.org/cheatsheets/Password_Storage_Cheat_Sheet.html and https://cheatsheetseries.owasp.org/cheatsheets/Cryptographic_Storage_Cheat_Sheet.html
