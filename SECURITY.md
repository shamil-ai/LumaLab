# Security Policy

## Supported Versions

Security updates and bug fixes are actively provided for the following releases of **LumaLab**:

| Version | Supported | Notes |
| --- | --- | --- |
| `v1.0.x` | :white_check_mark: Active | Current stable release line |
| `< v1.0.0` | :x: Unsupported | Pre-release snapshots |

---

## Reporting a Vulnerability

**Please do not open public GitHub Issues for undisclosed security vulnerabilities.**

If you discover a security issue in LumaLab (such as unsafe intent/URI handling, malicious file-parser crashes in `.psd`/`.psb`/`.ai`/`.eps`/`.svg`/`.plp`, path traversal in project archives, or memory/native crashes in OpenCV/Tesseract), report it privately:

1. Use **GitHub Private Vulnerability Reporting** (`Security` tab → `Advisories` → `Report a vulnerability`) at `https://github.com/shamil-ai/LumaLab/security/advisories/new`.
2. If Private Vulnerability Reporting is unavailable, open a minimal issue titled `[SECURITY] Request private contact` without disclosing exploit details, and the maintainer (`shamil-ai`) will establish a private channel.

When reporting, please include:
- LumaLab version (e.g., `v1.0.0`) and Android device / ABI (`arm64-v8a`)
- Steps to reproduce or minimal sample payload (`.svg`, `.psd`, `.plp`, etc.)
- Impact assessment and any suggested remediation

---

## Response Timeline

| Stage | Target SLA |
| --- | --- |
| Initial Acknowledgment | Within **48 hours** |
| Triage & Severity Classification | Within **5 business days** |
| Fix & Patch Verification | **7–21 days** (depending on severity) |
| Public Advisory & Release | Coordinated with reporter after patch release |

---

## Severity Levels

| Level | Examples | Target Resolution |
| --- | --- | --- |
| **Critical** | Arbitrary code execution via malformed project/vector file, unauthorized external storage overwrite | Immediate hotfix (`<= 7 days`) |
| **High** | Zip-slip path traversal in `.plp`/`.lb` archive extraction, XXE/entity expansion in SVG parsing, FileProvider exposure | Next patch release (`<= 14 days`) |
| **Medium** | Deterministic DoS / OOM via crafted file headers, insecure temporary cache file permissions | Next minor/patch release (`<= 21 days`) |
| **Low** | Non-exploitable crash diagnostics, minor UI spoofing | Scheduled maintenance |

---

## Offline & Local Security Architecture

LumaLab is designed as a **privacy-first, offline-capable** studio:

- **Zero Cloud Telemetry / Local Canvas Processing:** Canvas rendering, layer compositing, OpenCV image adjustments, background segmentation (ML Kit Selfie Segmentation / OpenCV), SVG vectorization, and Tesseract OCR (`tessdata`) run **100% locally on-device**. No artwork, project files, fonts, or OCR text are uploaded to external servers during local editing.
- **Optional BYOK Cloud AI:** External AI API calls only occur if the user explicitly configures their own API key inside the optional AI Studio settings; keys remain in local app storage.
- **XML / SVG Hardening:** `SvgEpsImporter` disables external DTDs and external XML entities (`disallow-doctype-decl`, `external-general-entities`, `external-parameter-entities`) to prevent XXE attacks.
- **Atomic Exports & Read-Only Legacy Isolation:** All exports write via temporary staged files with validation before replacing targets, and legacy `/PixelLab/` directories are strictly read-only.
- **Scoped File Sharing:** Outgoing shares use `androidx.core.content.FileProvider` (`${applicationId}.fileprovider`) with temporary `FLAG_GRANT_READ_URI_PERMISSION` grants.
