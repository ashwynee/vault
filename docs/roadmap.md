# Roadmap

## 0.2 experimental MVP
Encrypted local snapshot, master passphrase, document import, search, classification, metadata editing, duplicate detection, links, expiry dashboard, example checklists, encrypted backup/restore, local UI, CI and launch scripts.

## 0.3 preview and session hardening
In-app raster previews, mandatory extraction, PDFBox isolated worker, optional Tesseract scanned-PDF OCR, rotating unlock sessions and response hardening. Existing encrypted container unchanged.

## 0.4 key-file protection and custom organization
Required separate key file for new vaults, explicit migration for legacy vaults, user-defined types and searchable custom tags.

## 0.5 application preparation
Local PDF/image conversion and size constraints, temporary file conversion, opt-in public link analysis and offline pasted instructions, encrypted editable application checklists with possible document matches.

## 0.6 desktop packaging
Windows x64 jpackage installer workflow with private Java/English OCR runtime, native lifecycle window and versioned test artifacts. Windows installation and independent review are release gates.

## Next quality milestone
Backend and integration test confirmation, Windows runtime and browser testing, parser sandbox, security review, supply-chain and license review, better exception handling, automated frontend behavior tests and performance evaluation.

## Future
Tauri shell with private IPC, encrypted per-document storage and search indexing, version history and rotation, password changes/recovery key, local notifications, full-document OCR, export bundles, user templates and signed native releases. Cloud sync deliberately deferred.
