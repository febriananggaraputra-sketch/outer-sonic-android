# Security Policy

## Supported builds

Outer Sonic is under active development. CI Debug APKs are engineering/QA artifacts and are not production releases. The current CI unsigned Release APK is not installable as a trusted production release and must not be redistributed as one.

## Reporting a vulnerability

Please do not publish exploit details, access tokens, signing material, personal data, or reproducible attack steps in a public issue. Use GitHub's private vulnerability reporting flow from the repository Security tab when it is enabled. If private reporting is unavailable, contact the repository maintainer through a private, verified channel before disclosing details publicly.

Include the affected commit/build, Android API level, impact, and a minimal reproduction that does not expose user data.

## Security expectations

No APK is guaranteed to be impossible to reverse engineer or compromise. Security reports are assessed against the current threat model and supported release state. See [docs/security-baseline.md](docs/security-baseline.md) for the current controls and release gates.
