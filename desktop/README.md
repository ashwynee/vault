# Tauri feasibility spike

Tauri 2 supports platform-specific external executable sidecars: https://v2.tauri.app/develop/sidecar/

A Spring Boot JAR is not itself a native sidecar. Options:
1. Bundle a Java runtime + JAR with an OS-specific launcher executable, built for each OS/architecture.
2. Build a GraalVM native executable after checking OCR, reflection and native database bindings.
3. Use JavaFX if a single JVM package is more practical.

Recommended spike: Windows x64 first, launch and stop a private Java child from Rust, pass an ephemeral capability via stdio if HTTP is used, avoid exposing unrestricted shell or filesystem capabilities to the webview. Prefer framed stdio RPC to avoid a listening network socket. Bundle Tesseract binaries/language data only after verifying licenses and distribution dependencies. Tauri needs Rust and the target's platform build tools/WebView runtime. Verify runtime availability, installer size, startup/shutdown, crash behavior, update signing, offline install/use and permission boundaries.

This folder deliberately contains no untested Tauri configuration or installer. Native packaging remains unvalidated. The browser-based dev UI is a synthetic-only stepping stone.
