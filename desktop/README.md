# Desktop packaging feasibility

Vault 0.5 currently runs as a loopback-only Spring Boot JAR with a bundled React UI, started via Windows CMD or shell scripts. No native installer is shipped.

Tauri 2 supports platform-specific external binaries (https://v2.tauri.app/develop/sidecar/). A Spring Boot JAR needs a Java runtime plus platform launcher, or an evaluated GraalVM native executable. The preferred native design launches Java as a private child from Rust and uses narrow authenticated IPC; avoid exposing unrestricted shell/filesystem commands to the webview. Test process shutdown, package runtime dependencies, offline install, platform ACLs, signed updates and local parser isolation before distributing. Tauri is feasible in principle, but not implemented or verified in this version.
