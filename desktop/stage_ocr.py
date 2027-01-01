"""Stage the Windows UCRT64 Tesseract executable, DLL closure and English data.

Run on the Windows build machine only, with the MSYS2 package prefix.
No downloads and no installation on the end user's machine.
"""
import argparse
import os
from pathlib import Path
import re
import shutil
import subprocess

def stage(prefix: Path, dest: Path):
    bindir = prefix / "bin"
    if not (bindir / "tesseract.exe").is_file() or not (bindir / "objdump.exe").is_file():
        raise SystemExit("Install the UCRT64 Tesseract and binutils packages first.")
    data = prefix / "share" / "tessdata" / "eng.traineddata"
    if not data.is_file():
        raise SystemExit("Install the UCRT64 English Tesseract language package.")
    system = Path(os.environ["SystemRoot"]) / "System32"
    dest.mkdir(parents=True, exist_ok=True)
    dlls = {p.name.lower(): p for p in bindir.iterdir() if p.is_file() and p.suffix.lower() == ".dll"}
    queue = [bindir / "tesseract.exe"]
    included = set()
    while queue:
        f = queue.pop()
        if f.name.lower() in included:
            continue
        included.add(f.name.lower())
        shutil.copy2(f, dest / f.name)
        output = subprocess.check_output([str(bindir / "objdump.exe"), "-p", str(f)], text=True, errors="replace")
        for name in re.findall(r"DLL Name:\s*(\S+)", output, re.IGNORECASE):
            lower = name.lower()
            if lower in dlls:
                queue.append(dlls[lower])
            elif not (system / name).is_file() and not lower.startswith(("api-ms-win-", "ext-ms-win-")):
                raise SystemExit(f"Missing OCR dependency: {name}")
    (dest / "tessdata").mkdir(exist_ok=True)
    shutil.copy2(data, dest / "tessdata" / data.name)
    # Preserve package notices and exact installed package inventory for review.
    licenses = prefix / "share" / "licenses"
    if not licenses.is_dir():
        raise SystemExit("MSYS2 package license directory missing.")
    shutil.copytree(licenses, dest / "licenses", dirs_exist_ok=True)
    pacman = prefix.parent / "usr" / "bin" / "pacman.exe"
    inventory = subprocess.check_output([str(pacman), "-Q"], text=True, errors="replace")
    (dest / "msys2-packages.txt").write_text(inventory, encoding="utf-8")
    (dest / "bundled-files.txt").write_text("\n".join(sorted(included)) + "\neng.traineddata\n", encoding="utf-8")
    env = dict(os.environ)
    env["PATH"] = str(dest) + os.pathsep + str(system)
    env.pop("TESSDATA_PREFIX", None)
    subprocess.run([str(dest / "tesseract.exe"), "--version"], cwd=dest, env=env, check=True)
    result = subprocess.check_output([str(dest / "tesseract.exe"), "--list-langs", "--tessdata-dir", str(dest / "tessdata")], cwd=dest, env=env, text=True)
    if "eng" not in result.splitlines():
        raise SystemExit("Bundled Tesseract cannot load English data.")
    print(f"Staged {len(included)} OCR executable/DLL files and English language data.")

if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("prefix", type=Path)
    parser.add_argument("destination", type=Path)
    args = parser.parse_args()
    stage(args.prefix.resolve(), args.destination.resolve())
