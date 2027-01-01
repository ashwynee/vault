# Security policy

Vault 0.6 is an experimental MVP, not a production-supported release. Use only synthetic documents until independent review and platform security testing.

Implemented: authenticated encrypted snapshot, Argon2id with a required separate random key file for new vaults (legacy vaults can migrate), lock, local capability plus rotating per-unlock session, bounded child preview/extraction, stronger response headers, no mandatory external service; explicit public website retrieval with pinned public IPv4 and bounded HTTPS response (not independently reviewed), encrypted backup/restore. The Windows EXE is an unsigned experimental build, not a production release. Bundle provenance, corresponding-source obligations and Windows install/uninstall behavior must be reviewed. Not guaranteed: protection against malware or a compromised/unlocked device, secure memory erasure, secure deletion, OS-level parser sandbox, passphrase or key-file recovery, backup rollback protection, installer integrity, any regulatory compliance.

Report vulnerabilities privately through GitHub Security > Report a vulnerability if enabled, or ask for a private reporting channel without posting secrets or exploit details publicly. Include version and fictional reproduction. No bug bounty. Do not test on another person's device.
