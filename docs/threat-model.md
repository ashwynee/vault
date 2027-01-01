# Initial threat model

Scope: planned single-user, local-first desktop vault. Prototype processes synthetic metadata only.

Assets: document bytes, extracted text, search index, metadata, vault keys, master password, backups, and integrity of document relationships.

| Threat | Planned mitigation | Residual risk / verification |
|---|---|---|
| Stolen disk or copied vault | Authenticated encryption; Argon2id; protected key wrapping | Offline password guessing; test with locked vault |
| Malicious local page calling API | Avoid TCP where possible; capability token, origin/host validation, narrow IPC | Same-user malware, compromised renderer; test origin rebinding and token failures |
| Corrupt or modified ciphertext | AEAD authentication and format validation | Rollback/replay requires a separate strategy; tamper and truncation tests |
| Malicious PDF/image | Isolated parsing, limits, deny network, safe rendering | Parser zero-days; fuzz inputs |
| Plaintext leakage | Encrypt metadata, logs redacted, avoid disk temps; clear previews | OS swap, screenshots, crash dumps; inspect artifacts |
| Path traversal / overwritten files | Opaque IDs, canonicalized paths, no symlink traversal, atomic writes | Local administrator can modify filesystem; adversarial path tests |
| Weak password / lost password | Argon2id, password guidance, optional recovery key | No recovery without key; document restore exercises |
| Compromised dependency or update | Review dependency provenance, lock versions, SBOM, authenticated updates | Supply-chain attacks remain possible |
| Data loss and interrupted writes | Authenticated backups, atomic commit, recovery | Lost keys or destroyed backups; crash and restore tests |
| Unauthorized export | Explicit export, clearly warn that exported files may be plaintext | Cannot control copies after export |

Out of scope: defending against an administrator or malware controlling an unlocked device, coercion, and guaranteed secure deletion on SSDs. No cloud sync until a separate threat model exists.

Release blockers: encryption/key lifecycle, parser isolation, IPC authentication, encrypted metadata and backup, adversarial tests, dependency review and platform-specific packaging. Do not store real documents before these are addressed.
