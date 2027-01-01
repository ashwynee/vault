# Vault

**Your documents. Your device. Your control.**

Vault is an experimental, offline-first document intelligence desktop project. Its goal is to let people organize, search and manage important paperwork without uploading it to a server.

## Status: development prototype

This starter shows a synthetic document catalog, search and checklist readiness, plus a loopback-only Spring Boot demo API. **It does not yet implement a secure vault, import, encryption, OCR, or desktop installer. Never use actual identity, medical, financial or other private documents in this version.**

## Run locally

Prerequisites: JDK 21, Maven 3.9+, Node.js 22+ and npm. Initial dependency installation requires internet; the demo itself requires no external service.

Terminal 1:

```sh
cd backend
mvn spring-boot:run
```

Terminal 2:

```sh
cd frontend
npm ci
npm run dev
```

Open http://127.0.0.1:5173. The dev server proxies the read-only API to 127.0.0.1:8765. No private information should be entered. To test: `cd backend && mvn test`; `cd frontend && npm run build`.

## Roadmap

- [x] Synthetic catalog and checklist prototype
- [ ] Authenticated, encrypted local document store and key management
- [ ] Offline OCR and text extraction with isolated parsers
- [ ] Encrypted metadata and search index
- [ ] Document relationships, expiry reminders and versioning
- [ ] Encrypted backup and tested recovery
- [ ] Tauri desktop integration, packaging, security review

Read [architecture](docs/architecture.md), [threat model](docs/threat-model.md), [desktop packaging](desktop/README.md), [contributing](CONTRIBUTING.md) and [security policy](SECURITY.md).

## License

GNU Affero General Public License v3.0 only (AGPL-3.0-only), proposed for this initial public release. Third-party dependencies retain their own licenses; distribution compatibility and notices must be assessed before packaging. See LICENSE.
