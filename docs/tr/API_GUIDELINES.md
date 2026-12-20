# API Guidelines

## Genel

- Base path: `/api/v1`. Versiyon URL'de (API versioning stratejileri MVC Lab'da karşılaştırılacak).
- JSON, `camelCase`. Tarihler ISO-8601 UTC (`Instant`). Para `{"amount": "12.50", "currency": "TRY"}` değil; sade alanlar: `price` (string-serialize BigDecimal değil, JSON number) + `currency`.
- Entity asla dönülmez; `dto.response` record'ları döner. Request'ler `dto.request` record'ları + Bean Validation.
- Kaynak isimleri çoğul isim: `/products`, `/products/{id}`.

## HTTP semantiği

| İşlem | Method | Başarılı yanıt |
|---|---|---|
| Liste | `GET /products?page=0&size=20&sort=createdAt,desc` | 200 `PageResponse<T>` |
| Detay | `GET /products/{id}` | 200 + `ETag: "v{version}"` |
| Oluştur | `POST /products` | 201 + `Location` |
| Tam güncelle | `PUT /products/{id}` (tüm alanlar + `version`) | 200 |
| Kısmi güncelle | `PATCH /products/{id}` (`application/merge-patch+json` semantiği: sadece gelen alanlar) | 200 |
| Sil | `DELETE /products/{id}` | 204 |

- PUT ve DELETE idempotenttir; POST değildir (idempotency key Phase 7).
- Optimistic concurrency: PUT/PATCH gövdesindeki `version` güncel değilse **409** (`PRODUCT_VERSION_CONFLICT`). `If-Match` desteği BACKLOG'da.

## Pagination yanıtı

```json
{ "content": [...], "page": 0, "size": 20, "totalElements": 42, "totalPages": 3, "first": true, "last": false, "sort": "createdAt,desc" }
```

`size` üst sınırı 100. Sıralama alanları allowlist ile sınırlıdır (`name`, `price`, `createdAt`, `stockQuantity`, `sku`); başka alan → 400.

## Hata formatı — RFC 9457 ProblemDetail

```json
{
  "type": "https://javadeeplab.dev/problems/validation-failed",
  "title": "Validation failed",
  "status": 400,
  "detail": "Request body contains invalid fields",
  "instance": "/api/v1/products",
  "errorCode": "VALIDATION_FAILED",
  "traceId": "c1f0...",
  "timestamp": "2026-12-16T10:00:00Z",
  "fieldErrors": [ { "field": "price", "message": "must be greater than or equal to 0", "rejectedValue": -5 } ]
}
```

| errorCode | HTTP |
|---|---|
| `VALIDATION_FAILED` | 400 |
| `INVALID_SORT_PROPERTY` | 400 |
| `AUTH_INVALID_CREDENTIALS` | 401 |
| `ACCESS_DENIED` | 403 |
| `RESOURCE_NOT_FOUND` | 404 |
| `PRODUCT_SKU_ALREADY_EXISTS` | 409 |
| `PRODUCT_VERSION_CONFLICT` | 409 |
| `DATA_INTEGRITY_VIOLATION` | 409 |
| `INTERNAL_ERROR` | 500 (detay sızdırılmaz) |

`type` URI'leri tanımlayıcıdır, çözümlenebilir olmaları gerekmez.

## Lab header'ları

| Header | Yön | Anlam |
|---|---|---|
| `X-Lab-Session` | request | Trace'in hangi SSE kanalına gideceği |
| `X-Lab-Id`, `X-Lab-Scenario` | request | Trace event'lerine etiket |
| `X-Trace-Id` | response | Bu request'in trace kimliği |

## OpenAPI

- Swagger UI: `/swagger-ui.html`, spec: `/v3/api-docs`. Gruplar: `laboratory-api`, `domain-api`, `identity-api`, `trace-api`.
- Bearer auth şeması tanımlı; Swagger'dan login → "Authorize" ile JWT girilebilir.
- Swagger'dan yapılan istekler `X-Lab-Session` taşımazsa `anonymous` kanalına düşer; frontend'de "Tüm istekleri izle" modu bu kanalı da dinler.
- `prod` profilinde Swagger kapalı (`springdoc.api-docs.enabled=false`).
