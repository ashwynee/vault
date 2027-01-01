# Threat model — experimental local MVP

Assets: document bytes, metadata, search text, relationships, password, in-memory key, encrypted backup. User is the owner of an ordinary local computer; active malware, malicious admin and compromised OS/browser are out of scope.

| Threat | Implemented control | Residual risk |
|---|---|---|
| Stolen disk / copied vault | Argon2id key derivation, AES-256-GCM of full snapshot, fresh salt and nonce | Offline password guessing; weak password fails security |
| Tampered ciphertext | AEAD authenticates header and contents | Rollback of old valid container not detected |
| Malicious webpage | Loopback-only bind, strict Host/Origin/Sec-Fetch-Site, ephemeral capability, no CORS, CSP | Other local programs, compromised browser, XSS remain possible |
| Unattended session | 5-minute inactivity lock, manual lock, UI clears on polling | Short polling delay; JVM memory copies and unlocked OS exposure |
| Malicious PDFs/images | Import byte/size checks, extraction off by default, optional local commands without shell and with time/output limits, no inline PDF rendering | No OS sandbox; external parsers can have vulnerabilities or leak data |
| Plaintext leakage | Single encrypted file, no app plaintext temp files, no browser persistence | Original input/export files, OS swap, browser/process memory, crash dumps; external tool behavior |
| Corrupt writes | Encrypted temp file, forced write, atomic replacement, single process file lock | Power loss/directory metadata and unsupported filesystem behavior |
| Unauthorized export | Explicit export button, download attachment warning | Copies no longer protected after export |
| Lost password or device | Encrypted backup and restore into empty vault | Password loss unrecoverable; no recovery key |
| Compromised updates | Source available, CI, npm lockfile | No signing or professional audit, dependencies must be reviewed |

Security gates: independent crypto and HTTP review; fuzz input and parser isolation; verify encrypted backups and restore on target OS, harden installer/update, test Windows file ACL and crash behavior, review dependencies. Do not handle genuine sensitive records until those gates pass. Report issues privately per SECURITY.md.
