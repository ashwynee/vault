# Desktop bundle component inventory

The experimental Windows package includes the Vault AGPL-3.0-only application, Java 21 runtime from the build machine, Spring Boot and its dependencies, PDFBox, Bouncy Castle, React, and MSYS2 UCRT64 Tesseract OCR, English tessdata and transitive native DLLs. Third-party components have their own licenses.

- Java runtime: the runtime's `legal/` directory and `release` file identify its licensing and build. CI uses Eclipse Temurin 21: https://adoptium.net/ and https://github.com/adoptium/temurin21-binaries.
- Maven dependencies: exact versions in `backend/pom.xml` and packaged JAR metadata/notices; sources are available from their upstream projects and Maven repositories.
- React/Vite dependencies: `frontend/package-lock.json` and upstream npm packages.
- OCR: `ocr/msys2-packages.txt`, `ocr/bundled-files.txt` and `ocr/licenses/` record the build inventory and package notices. See https://packages.msys2.org/ and https://github.com/msys2/MINGW-packages for package recipes and source references; Tesseract upstream https://github.com/tesseract-ocr/tesseract, English data https://github.com/tesseract-ocr/tessdata_fast.

The Windows workflow builds an unsigned **test artifact**, not an automatic public release. Before publishing a public binary release, review the exact package inventory and dependency licenses, preserve required notices, provide any required corresponding source for the precise binary versions, and verify native dependency provenance. This inventory does not certify redistribution compliance or security.
