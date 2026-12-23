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

## Public demo

Never expose the `education` profile to the internet. An internet-facing demo runs the `public-demo` profile alone (`--spring.profiles.active=public-demo`). Weaknesses of this profile are in scope.

| Protection | Setting |
| --- | --- |
| Only the synthetic demo users exist (`admin`, `manager`, `customer`, `auditor`, `locked.user`); there are no real accounts | `lab.security.demo.*` |
| Visitors cannot reset lab data. Every resettable lab returns to its seed data every 15 minutes | `lab.public-demo.data-reset-interval`, `LAB_DEMO_RESET_INTERVAL` |
| Trace isolation: a visitor reads only traces of their own `X-Lab-Session`, a 128-bit random id per tab. Shared channels (`all`, `anonymous`) and ids shorter than 24 characters are refused. Another session's trace answers 404, like a missing one. Exports leave without the session id and the UI shows only its first characters. The trace store keeps 200 traces for 10 minutes; replay buffers are kept for the 200 most recent sessions | `lab.trace.session-isolation`, `lab.trace.max-traces`, `lab.trace.retention` |
| Rate limits on `/api/**` per client IP (120/min) and per lab session (120/min); password logins limited to 5/min per IP. Excess requests get `429` with `Retry-After` | `lab.public-demo.rate-limit.*` |
| Protection mode against floods and distributed attacks: when the whole site sees more than 3,000 requests, 300 `429` answers, 25 rate-limited IPs or 60 failed logins in one minute, every request except `/actuator/health` gets `503` with `Retry-After` (a maintenance page for browsers, a `PROTECTION_MODE` problem for the API) until 10 minutes after the last minute that crossed a limit. It reopens by itself and logs a warning when it trips | `lab.public-demo.shield.*` |
| Request bodies over 16 KiB get `413` | `lab.public-demo.max-request-bytes` |
| Swagger UI and OpenAPI docs are off; Actuator exposes only `health` without details | `springdoc.*`, `management.*` |
| Security headers: `Content-Security-Policy`, `Strict-Transport-Security` on HTTPS, `X-Content-Type-Options`, `X-Frame-Options`, `Referrer-Policy`, `Permissions-Policy` | `lab.security.content-security-policy` |

Behind a reverse proxy the profile trusts `X-Forwarded-For` and `X-Forwarded-Proto` only from internal proxy addresses (`server.forward-headers-strategy=native`). Tomcat treats every private and loopback address as an internal proxy; if other hosts share that network, pin the proxy range with `SERVER_TOMCAT_REMOTEIP_INTERNALPROXIES` and make the ingress overwrite `X-Forwarded-For`. Rate limits are kept in memory per instance. CI runs an OWASP ZAP baseline scan against this profile and fails on any high-risk alert.
