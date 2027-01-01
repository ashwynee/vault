# Security policy

Vault 0.3 is an experimental MVP, not a production-supported release. Use only synthetic documents until independent review and platform security testing.

Implemented: authenticated encrypted snapshot, Argon2id, lock, local capability plus rotating per-unlock session, bounded child preview/extraction, stronger response headers, no mandatory external service, encrypted backup/restore. Not guaranteed: protection against malware or a compromised/unlocked device, secure memory erasure, secure deletion, OS-level parser sandbox, password recovery, backup rollback protection, installer integrity, any regulatory compliance.

Report vulnerabilities privately through GitHub Security > Report a vulnerability if enabled, or ask for a private reporting channel without posting secrets or exploit details publicly. Include version and fictional reproduction. No bug bounty. Do not test on another person's device.
