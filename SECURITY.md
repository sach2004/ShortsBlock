# Security policy

## Reporting a vulnerability

Please report security issues privately through GitHub's **Security → Report a vulnerability** on this repository, not in a public issue. Include steps to reproduce and the app version (shown at the bottom of the app's main screen).

## Scope

In scope:
- Anything that lets ShortsBlock read, store or transmit data beyond what README → *Privacy, verified* describes
- Ways for another app to control or abuse the accessibility service or its overlays
- Weaknesses in the release pipeline that could produce or publish a tampered APK

Out of scope:
- The inherent capability of Accessibility Services (documented in README → *Known residual risks*)
- Detection breaking after a YouTube or Instagram update (that's a bug, please open an issue)

## Signing key

Releases are signed with a single long-lived key held only as GitHub Actions secrets and an offline backup. The signing certificate's SHA-256 fingerprint is printed on every release page. If it ever changes without an announcement in this repository, do not install that build.
