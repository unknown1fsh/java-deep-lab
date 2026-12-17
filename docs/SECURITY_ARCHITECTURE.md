# Security Architecture

## 1. Model

- **Authentication:** Stateless JWT (HS256). `POST /api/v1/auth/login` → `AuthenticationManager` (`DaoAuthenticationProvider` + `UserDetailsService` + BCrypt) → access token (15 dk).
- **Token doğrulama:** Spring Security OAuth2 Resource Server (`BearerTokenAuthenticationFilter` + `JwtAuthenticationProvider`). Custom JWT filter yazılmadı (ADR-006).
- **Authorization:** RBAC + permission. Token `roles` ve `permissions` claim'leri taşır; `JwtAuthenticationConverter` bunları `ROLE_*` ve permission `GrantedAuthority`'lerine çevirir. Endpoint seviyesinde `@PreAuthorize("hasAuthority('PRODUCT_CREATE')")`.
- **Session:** `STATELESS`. CSRF stateless bearer API için kapalı (gerekçe Security Lab'da öğretilecek; cookie tabanlı senaryoda açık tutulacak).
- **CORS:** Sadece `lab.cors.allowed-origins` (varsayılan `http://localhost:5173`).

## 2. Security Filter Chain (education profili, gerçek yapılandırma)

```mermaid
flowchart LR
  req[HTTP] --> tf[TraceFilter<br/>servlet filter, Security'den önce]
  tf --> dfp[DelegatingFilterProxy → FilterChainProxy]
  dfp --> sch[SecurityContextHolderFilter]
  sch --> cors[CorsFilter]
  cors --> lo[LogoutFilter]
  lo --> bt[BearerTokenAuthenticationFilter]
  bt --> rc[RequestCacheAwareFilter]
  rc --> scha[SecurityContextHolderAwareRequestFilter]
  scha --> an[AnonymousAuthenticationFilter]
  an --> sm[SessionManagementFilter]
  sm --> et[ExceptionTranslationFilter]
  et --> az[AuthorizationFilter]
  az --> ds[DispatcherServlet]
```

Liste uygulama açılışında loglanır ve `GET /api/v1/security/filter-chain` ile frontend'e **gerçek bean'den** okunarak verilir
(her filtrenin her request'te çalıştığı varsayılmaz; trace'te sadece observation'ı gelenler görünür).

## 3. Roller ve permission'lar

| Rol | Permission'lar |
|---|---|
| SUPER_ADMIN | Hepsi |
| ADMIN | USER_*, PRODUCT_*, ORDER_*, PAYMENT_REFUND, REPORT_VIEW |
| MANAGER | PRODUCT_READ, PRODUCT_CREATE, PRODUCT_UPDATE, ORDER_READ, ORDER_APPROVE, REPORT_VIEW |
| EMPLOYEE | PRODUCT_READ, ORDER_READ |
| CUSTOMER | PRODUCT_READ, ORDER_READ, ORDER_CANCEL |
| AUDITOR | USER_READ, PRODUCT_READ, ORDER_READ, REPORT_VIEW, AUDIT_VIEW |
| SUPPORT | USER_READ, PRODUCT_READ, ORDER_READ |
| GUEST | PRODUCT_READ |

## 4. Demo kullanıcılar (sadece `education` profili)

| Kullanıcı | Rol | Amaç |
|---|---|---|
| `admin` | ADMIN | Tüm CRUD |
| `manager` | MANAGER | Create/update var, **delete yok** → 403 senaryosu |
| `customer` | CUSTOMER | Sadece okuma |
| `locked.user` | CUSTOMER, hesap kilitli | Locked account senaryosu (Phase 5) |

Parolalar `application-education.yml` içinde `lab.demo.password` (env `LAB_DEMO_PASSWORD` ile override). Bunlar sentetik,
sadece lokal eğitim parolalarıdır; `prod` profilinde seeder çalışmaz.

## 5. Hata sözleşmesi

| Durum | HTTP | Kaynak |
|---|---|---|
| Token yok / geçersiz / süresi dolmuş | 401 + `WWW-Authenticate: Bearer` | `BearerTokenAuthenticationEntryPoint` |
| Authenticated ama yetkisiz | 403 ProblemDetail | `AccessDeniedHandler` / `@PreAuthorize` |
| Hatalı kullanıcı adı/parola | 401 ProblemDetail (`AUTH_INVALID_CREDENTIALS`) — kullanıcı var/yok ayrımı **yapılmaz** | `AuthController` |

## 6. Gizli değerler

- `LAB_JWT_SECRET` (≥ 32 byte). Yoksa education profilinde rastgele üretilir, **loglanmaz**. `prod` profilinde zorunlu; yoksa uygulama başlamaz.
- Repository'de gerçek secret yoktur. `.env.example` sadece placeholder içerir.

## 7. Planlanan (Phase 5)

Refresh token rotation + reuse detection, logout/revocation, brute-force koruması (LoginAttempt), rate limiting, OAuth2/OIDC,
Role-Permission Matrix ekranı, Security Scenario Playground, `unsafe-lab` OWASP laboratuvarları.
