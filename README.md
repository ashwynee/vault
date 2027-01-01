# Vault

**Your documents. Your device. Your control.**

A local-first document management MVP. Keep PDFs, images and text files, organize paperwork, track expiry and find missing documents without an account or mandatory cloud service.

> **Experimental software. Use synthetic documents only.** Encryption is implemented but has not had an independent security audit; this is not a production-ready password or document vault.

## Run on Windows (normal Command Prompt)

Prerequisites: Git, JDK 21, Maven 3.9+, Node.js 22+ and npm. Initial build downloads dependencies (no paid services).

```cmd
git clone https://github.com/ashwynee/vault.git
cd vault
build.cmd
start-vault.cmd
```

Open **http://127.0.0.1:8765** when Spring Boot finishes starting. After building once, run only `start-vault.cmd` to start offline. Stop the server with Ctrl+C. On Linux/macOS use `sh build.sh` and `sh start-vault.sh`.

The app serves its built React UI and API from the same loopback origin. Do not expose its port to a network or host it on the internet. The Vite-only dev server is not a supported path for the real vault.

## Features

- Create/unlock/lock a passphrase-protected local vault; inactivity lock after five minutes
- AES-256-GCM authenticated encryption of one complete snapshot, including file bytes, metadata, notes, extracted text and duplicate hashes
- Argon2id (64 MiB, 3 iterations, one lane), per-vault random salt, new random GCM nonce each save
- PDF, PNG, JPEG and UTF-8 text import (8 MiB each, 32 MiB source bytes in total, 200 records maximum)
- Classification by title/extracted text, editing, relationships, duplicate detection and text search
- Optional local extraction: TXT built in, PDF uses `pdftotext` (Poppler), images use `tesseract` if installed on PATH; unsupported/failed extraction still allows importing. PDF extraction processes first 20 pages; text is capped. Scanned-PDF OCR is not implemented.
- Expiry dashboard, example checklists, original file export, encrypted backup export and restore to an empty vault

Import `samples/synthetic-transcript.txt` or `samples/synthetic-internship.txt` first. Originals exported from Vault are plaintext; source files remain untouched.

## Storage and security

Default storage: `%USERPROFILE%\.vault-local\vault.bin` on Windows, `~/.vault-local/vault.bin` on Linux/macOS. Override with JVM property `-Dvault.home=...` before `-jar` to use another empty directory. No plaintext document database or uploaded files are written by Vault itself. Operating system memory, crash dumps, external parser processes or downloaded originals may still expose plaintext. The password cannot be recovered; keep an encrypted backup and remember the passphrase.

The snapshot design is deliberately small-scale. Each write re-encrypts the whole container with an authenticated header and atomic replacement. POSIX file permission tightening is best-effort; Windows ACLs inherit from the user's folder. The local HTTP API has an ephemeral capability, strict loopback Host/Origin checks and no CORS. Malware or other local programs with user permissions remain out of scope. No claim of secure deletion, compliance, parser isolation or professional security audit.

## Tests

```sh
cd frontend
npm ci
npm run build
cd ../backend
mvn test
```

CI builds the combined application and runs `python3 tests/smoke.py` against the packaged JAR using synthetic data in temporary folders. The desktop shell is a future step; currently Vault launches as a local browser interface, not a native Tauri installer. No SQLCipher, cloud sync, AI model, notification daemon, scanned PDF OCR, password recovery key or production update mechanism is shipped.

See [architecture](docs/architecture.md), [threat model](docs/threat-model.md), [desktop feasibility](desktop/README.md), [roadmap](docs/roadmap.md), [contributing](CONTRIBUTING.md), and [security policy](SECURITY.md).

## License

AGPL-3.0-only. Third-party dependencies retain their own licenses. Review dependency notices, redistribution and platform requirements before shipping compiled distributions.
