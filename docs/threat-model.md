# Threat model — experimental local MVP

Assets: document bytes, metadata, search text, relationships, passphrase, separate key file, in-memory key, encrypted backup. User is the owner of an ordinary local computer; active malware, malicious admin and compromised OS/browser are out of scope.

| Threat | Implemented control | Residual risk |
|---|---|---|
| Stolen disk / copied vault | Argon2id key derivation, AES-256-GCM of full snapshot, fresh salt and nonce | Version 2 also requires a random key file; version 1 remains vulnerable to offline password guessing. Both factors may be stolen together. |
| Tampered ciphertext | AEAD authenticates header and contents | Rollback of old valid container not detected |
| Malicious webpage | Loopback-only bind, strict Host/Origin/Sec-Fetch-Site, ephemeral process capability plus per-unlock session token, no CORS, restrictive CSP, no-store and same-origin resource policy | Other local programs, compromised browser, XSS remain possible |
| Unattended session | 5-minute inactivity lock, manual lock, best-effort tab-close lock, earlier sessions revoked on new unlock, UI clears on authorization failure/polling | Short polling delay; JVM memory copies and unlocked OS exposure |
| Malicious PDFs/images | Mandatory extraction, bounded child JVM parsing, PNG raster previews; local Tesseract without shell, time/output limits; no original PDF embedding | No OS sandbox; external parsers can have vulnerabilities or leak data |
| Plaintext leakage | Single encrypted file, no app plaintext temp files, no browser persistence | Original input/export files, OS swap, browser/process memory, crash dumps; external tool behavior |
| Corrupt writes | Encrypted temp file, forced write, atomic replacement, single process file lock | Power loss/directory metadata and unsupported filesystem behavior |
| Unauthorized export | Explicit export button, download attachment warning | Copies no longer protected after export |
| Lost passphrase, key file or device | Encrypted backup and restore into empty vault | Loss of either required factor is unrecoverable; old backups remain password-only, keep separate key-file backups |
| Public website retrieval | Explicit user action, HTTPS hostname verification, pinned public IPv4, revalidated redirects, response and worker time limits; no cookies, documents or subresources | Network routing, DNS/TLS trust, unreviewed fetch implementation; public site learns IP and requested URL; private links must not be pasted |
| Incorrect application suggestions or converted copies | Reviewable source snippets, editable requirements, byte/format validation, originals unchanged | Rule-based matches are incomplete; PDFs may lose signatures, links and text; no guarantee of submission acceptance |
| Compromised updates | Source available, CI, npm lockfile | No signing or professional audit, dependencies must be reviewed |

Security gates: independent crypto and HTTP review; fuzz input and parser isolation; verify encrypted backups and restore on target OS, harden installer/update, test Windows file ACL and crash behavior, review dependencies. Do not handle genuine sensitive records until those gates pass. Report issues privately per SECURITY.md.
