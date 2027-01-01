# Windows desktop packaging — Vault 0.6

## Install a test build

The Windows installer workflow creates an unsigned x64 per-user installer. Download the **Vault-Windows-x64-experimental** artifact from the successful [Windows installer workflow](https://github.com/ashwynee/vault/actions/workflows/windows-installer.yml), extract the ZIP and run `Vault-Setup-0.6.0-x64.exe`. Check the accompanying SHA-256 checksum against the executable before running. This is an experimental build, not a signed production release; stop if Windows or your organization's security policy does not allow it.

1. Export an encrypted backup from an existing Vault; keep the passphrase and key file secure.
2. Stop any old CMD-launched instance with Ctrl+C before opening the installed app.
3. Start Vault from the Start menu or desktop shortcut. A small native window starts the local service and opens the existing browser UI.
4. Use **Lock and exit** (or close the native window) when finished. Simply closing the browser is not the same as stopping the launcher.
5. The same encrypted storage path is used: `%USERPROFILE%\.vault-local\vault.bin`. Uninstalling program files is intended not to remove this user data. Verify backups before upgrading or uninstalling; do not delete the vault directory yourself unless deliberately deleting data.

No separate Java, Node, Maven, Python, WiX or Tesseract installation is intended for the end user. The package includes a Java 21 runtime, local UI, and private English OCR executable/data. It does not download these components at application startup. Public website analysis still requires internet access on request. Existing source-build CMD workflow remains supported.

The desktop launcher does **not** embed the React UI in a native webview. It opens the existing default-browser UI served on loopback, with a native lifecycle window. It never opens the browser on a failed service startup. An existing Vault instance or occupied port requires closing the other process, not deleting data. Native GUI, installer/uninstaller and Windows ACL behavior must still be verified on a clean Windows machine.

## Build the installer on Windows x64

Build machine prerequisites: JDK 21 with jpackage and jlink, Maven 3.9+, Node.js 22+, Python 3.12, WiX 3 (candle/light on PATH), and MSYS2 UCRT64. In the MSYS2 UCRT64 terminal, install:

```sh
pacman -Syu
pacman -S --needed mingw-w64-ucrt-x86_64-tesseract-ocr mingw-w64-ucrt-x86_64-tesseract-data-eng mingw-w64-ucrt-x86_64-binutils
```

Then, in normal CMD from the repository root, ensure any running Vault instance is stopped (smoke tests need port 8765):

```cmd
package-windows.cmd C:\msys64\ucrt64
```

Adjust the MSYS2 prefix if installed elsewhere. The script builds the Java/React application, stages only the OCR executable and required DLL closure, copies English data and license/package inventory, creates a jpackage app image with the Java executable retained for document workers, runs synthetic HTTP smoke tests against the private runtime and OCR, and builds the Windows EXE. Output: `desktop\dist\installer\Vault-Setup-0.6.0-x64.exe` and its SHA-256 file. Build files are ignored by Git. GitHub Actions uses the same script in a Windows runner and uploads a test artifact only after successful tests.

## Distribution and validation

No paid services, signing certificate or auto-update service. Do not publish a production installer until the exact dependency notices and corresponding source obligations are reviewed, the binary is tested on a clean Windows 10/11 x64 system, and independent security review is complete. See [component inventory](THIRD-PARTY.md) and [security policy](../SECURITY.md).

Manual acceptance checklist:

- Install as a standard user, with no development tools on PATH.
- Start Vault from the shortcut, verify the browser opens only after startup, and confirm the v0.6.0 UI.
- Import synthetic text, PDF and PNG; check mandatory OCR, preview, and conversion with network disconnected.
- Create and unlock an experimental vault, save an application checklist, export backup, lock and exit. Confirm port 8765 is closed.
- Launch twice; the second instance must report startup failure, not open the browser or replace the running vault.
- Restore a synthetic backup in an isolated test vault. Upgrade/uninstall and reinstall; verify the existing encrypted data is retained. Test only on a disposable Windows profile or machine.
- Inspect the actual installer and application inventory, licenses, Java runtime, and unsigned file warnings.

## Tauri feasibility

Tauri 2 supports sidecar binaries, but a private Spring Boot child, runtime packaging, webview permissions, lifecycle and IPC security require additional Windows-specific work. jpackage reuses the current Java code and avoids a new Rust/WebView2 dependency in this milestone. A native embedded UI remains a future option. References: https://docs.oracle.com/en/java/javase/21/jpackage/manage-installation.html and https://v2.tauri.app/develop/sidecar/.
