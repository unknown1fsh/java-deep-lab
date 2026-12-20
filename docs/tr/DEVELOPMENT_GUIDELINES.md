# Development Guidelines

## Backend

- Package-by-feature; feature içinde `controller / service / service.impl / repository / entity / dto.request / dto.response / mapper / exception`.
- Constructor injection (Lombok `@RequiredArgsConstructor` serbest). Field injection sadece karşılaştırma lab'larında.
- Lombok kontrollü: entity'lerde `@Getter/@Setter` var, **`@Data` ve `@EqualsAndHashCode` entity'de yasak** (equals/hashCode lab'ı nedeni anlatır). DTO'lar `record`.
- `@Transactional` service implementasyonunda; okuma method'ları `readOnly = true`. Controller'da transaction yok.
- İş hataları `BusinessException(ErrorCode, message)`; teknik hatalar global handler'da `INTERNAL_ERROR` olarak maskelenir.
- Konfigürasyon `@ConfigurationProperties` record'ları (`lab.*`); hardcoded değer yok.
- Utility class'lar business logic barındırmaz; stateless ve küçük.
- Yeni lab: `laboratories/labs/<id>.json` + gerekiyorsa feature modülünde senaryo endpoint'i + test + catalog'da durum.
- Her yeni instrumentation noktası `observationType` doğru etiketlenmeli ve [LEARNING_TRACE_ENGINE.md](../LEARNING_TRACE_ENGINE.tr.md)'ye eklenmeli.

## Frontend

- TypeScript strict. Sunucu durumu TanStack Query, istemci/UI durumu Zustand. Trace stream tek bir `useTraceStream` hook'unda.
- API tipleri `src/api/types.ts`; backend DTO'larıyla birebir.
- Bileşenler `src/components/ui` (primitive) ve `src/features/<feature>` (feature) altında.
- Renk/ölçü sadece design token'larıyla ([FRONTEND_DESIGN_SYSTEM.md](FRONTEND_DESIGN_SYSTEM.md)).

## Git

- Conventional commits (`feat(trace): ...`). Her commit'te testler yeşil.
- Secret, `.env` commit edilmez; `.env.example` placeholder içerir.

## Definition of Done (lab)

Bölüm 57: backend + frontend + gerçek API + trace görselleştirme + eğitim içeriği + SQL/TX gözlemi + BREAK + FIX + compare +
unit + integration + security kontrolü + edge case + doküman + mülakat soruları + challenge + reset + izolasyon + gerçek çalışma doğrulaması.
