# Vault

**Your documents. Your device. Your control.**

A local-first document management MVP. Keep PDFs, images and text files, organize paperwork, track expiry and find missing documents without an account or mandatory cloud service.

> **Experimental software. Use synthetic documents only.** Encryption is implemented but has not had an independent security audit; this is not a production-ready password or document vault.

## Windows desktop installer (experimental)

The [Windows installer workflow](https://github.com/ashwynee/vault/actions/workflows/windows-installer.yml) builds a Windows x64 per-user EXE and checksum. A successful run provides the `Vault-Windows-x64-experimental` artifact. Extract its ZIP, run `Vault-Setup-0.6.0-x64.exe`, and start Vault from the Start menu or shortcut. No separate Java, Maven, Node or OCR installation is intended. The native launcher starts the existing browser UI, not an embedded webview. Use **Lock and exit** to stop Vault.

This installer is an unsigned experimental test build; the workflow must succeed before an executable is available. Export a backup and stop older Vault instances first. See [installer instructions, build prerequisites and verification checklist](desktop/README.md).

## Run from source on Windows (normal Command Prompt)

Prerequisites: Git, JDK 21, Maven 3.9+, Node.js 22+ and npm. Initial build downloads dependencies (no paid services).

```cmd
git clone https://github.com/ashwynee/vault.git
cd vault
build.cmd
start-vault.cmd
```

Open **http://127.0.0.1:8765** when Spring Boot finishes starting. After building once, run only `start-vault.cmd` to start offline. Stop the server with Ctrl+C. On Linux/macOS use `sh build.sh` and `sh start-vault.sh`.

**Upgrading from an earlier release:** export an encrypted backup first, stop the running server with Ctrl+C, then run:

```cmd
git pull --ff-only origin main
build.cmd
start-vault.cmd
```

Check that the launcher reports v0.6.0 and refresh the browser (Ctrl+F5). Existing password-only vaults unlock as before. In Settings, enable key file protection to migrate the existing encrypted container; first save the generated key file separately (preferably on a removable drive), select it and re-enter your current passphrase. Test locking and unlocking with both factors, then export a new encrypted backup. Old backups remain password-only and should be protected accordingly. Do not delete the original data or backup during migration.

The app serves its built React UI and API from the same loopback origin. Do not expose its port to a network or host it on the internet. The Vite-only dev server is not a supported path for the real vault.

## Features

- Create/unlock/lock a local vault protected by a passphrase and a separate random 32-byte key file (required for new vaults); inactivity lock after five minutes
- AES-256-GCM authenticated encryption of one complete snapshot, including file bytes, metadata, notes, extracted text and duplicate hashes
- Argon2id (64 MiB, 3 iterations, one lane), per-vault random salt, new random GCM nonce each save
- PDF, PNG, JPEG and UTF-8 text import (8 MiB each, 32 MiB source bytes in total, 200 records maximum)
- Classification by title/extracted text, custom document types, searchable custom tags, editing, relationships, duplicate detection and text search
- Mandatory local text extraction: TXT is built in; PDFBox extracts PDF text in a bounded child JVM (first 20 pages). Images and scanned PDFs use Tesseract English OCR on PATH (scanned PDFs: first three pages). New imports with no readable text or extraction failure are rejected. Existing documents remain accessible and can use Extract again. Text is capped.
- In-app text, image and paginated PDF previews; image/PDF pages are rasterized in a bounded headless child JVM, never rendered as the original PDF. Expand preview without exporting.
- Expiry dashboard, example checklists, original file export, encrypted backup export and restore to an empty vault
- **Applications:** paste a public HTTPS application URL and explicitly read its HTML/text, or paste requirements text offline. Review rule-based suggested documents and edit formats, size ranges and dimensions; manually add any missing items. Saved application checklists are encrypted in the vault. Suggested matches use types, titles and tags and omit expired documents; they are not eligibility or acceptance checks.
- **Convert / resize for upload:** locally prepare JPG, PNG or PDF copies of stored images/PDFs or temporary input files up to 8 MiB. Set minimum/maximum KB (1 KB = 1,000 bytes), exact image dimensions (up to 1600 × 1600 px with white padding to preserve content), and PDF page for image conversion. Select a matching document in an application checklist to prefill the settings. A copy is only exported if its format and byte range can be met; original is unchanged. TXT only supports TXT export.

**Application preparation limitations:** importing still requires readable text. Use temporary conversion for photos/signatures without text; input is not added to Vault. Converted downloads are plaintext. PDF compression rasterizes up to 20 pages, removing selectable text, signatures, forms and links; inspect the output before submitting. Conversion cannot guarantee every requested range, visual quality, exact paper size or site acceptance. Vault does not upload files or submit applications.

Public link reading is the only new online feature, invoked explicitly. It sends the URL to the public site, not documents, cookies or credentials. Do not enter private/token-bearing URLs. It supports static public HTTPS HTML/text, public IPv4, bounded responses and redirects; JavaScript-only, login-protected, PDF instructions and blocked pages require pasting requirements text. Local suggestions recognize common document terms and size patterns and may be incomplete or wrong. No AI API or paid service. Verify the actual application requirements.

Existing vaults and backups from older releases remain readable. After saving changes in v0.5, older versions may not understand the new checklist metadata; keep a pre-upgrade backup and do not downgrade the active container.

Import `samples/synthetic-transcript.txt` or `samples/synthetic-internship.txt` first. Originals exported from Vault are plaintext; source files remain untouched.

## Storage and security

Default storage: `%USERPROFILE%\.vault-local\vault.bin` on Windows, `~/.vault-local/vault.bin` on Linux/macOS. Override with JVM property `-Dvault.home=...` before `-jar` to use another empty directory. No plaintext document database or uploaded files are written by Vault itself. Operating system memory, crash dumps, external parser processes or downloaded originals may still expose plaintext. Neither the passphrase nor the key file can be recovered. Keep a secure backup of both the encrypted container and the separate key file; losing either factor permanently prevents access to version 2 vaults. The key file is generated locally and used as an Argon2id secret, not merely checked by the UI. Keep it off the same disk as the encrypted vault. This is not hardware-backed MFA and cannot protect against a compromised device or theft of both factors.

The snapshot design is deliberately small-scale. Each write re-encrypts the whole container with an authenticated header and atomic replacement. POSIX file permission tightening is best-effort; Windows ACLs inherit from the user's folder. The local HTTP API uses a process capability and a separate unlock-session token (memory only); a new unlock invalidates earlier tab sessions. Closing or refreshing a tab attempts to lock; idle timeout remains the fallback. Strict loopback Host/Origin checks, CSP, no-store and no CORS are enforced. Malware or other local programs with user permissions remain out of scope. Child processes have time, size and Java heap limits, but no OS-level sandbox. No claim of secure deletion, compliance or professional security audit.

## Tests

```sh
cd frontend
npm ci
npm run build
cd ../backend
mvn test
```

CI builds the combined application and runs `python3 tests/smoke.py` against the packaged JAR using synthetic data in temporary folders. The Windows installer build uses jpackage with a bundled Java runtime and private English OCR. The native lifecycle window opens the same local browser interface; Tauri and embedded webview packaging remain future work. No SQLCipher, cloud sync, AI model, notification daemon, password recovery mechanism or production update mechanism is shipped.

See [architecture](docs/architecture.md), [threat model](docs/threat-model.md), [desktop feasibility](desktop/README.md), [roadmap](docs/roadmap.md), [contributing](CONTRIBUTING.md), and [security policy](SECURITY.md).

## License

AGPL-3.0-only. Third-party dependencies retain their own licenses. Review dependency notices, redistribution and platform requirements before shipping compiled distributions.
