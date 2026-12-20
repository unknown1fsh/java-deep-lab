English · [Türkçe](SECURITY.tr.md)

# Security policy

## Supported versions

We provide security fixes for `main` and the latest release.

## Report a vulnerability

Use [GitHub private vulnerability reporting](https://github.com/unknown1fsh/java-deep-lab/security/advisories/new). Describe the affected version, behavior, and impact without including credentials or personal data. Keep the report private while it is being assessed.

We aim to acknowledge reports within three business days and provide an initial assessment within seven business days. Remediation timing depends on severity. When a fix ships, we can credit you in the advisory with your permission.

## Scope

Reports may cover backend authentication, authorization and validation, exposure of sensitive data in traces or exports, frontend content handling, and vulnerable dependencies.

Demo accounts and demo login are designed for the local `education` profile. Intentionally demonstrated lab failures and attacks requiring physical or administrative access to a user's machine are outside this policy's scope.

Use the `education` profile on a local machine. Keep `.env`, real credentials, and `LAB_JWT_SECRET` out of version control.
