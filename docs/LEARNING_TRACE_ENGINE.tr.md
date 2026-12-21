[English](LEARNING_TRACE_ENGINE.md) · Türkçe

# Learning Trace Engine

Projenin çekirdek mimari bileşeni. Amaç: backend'de **gerçekten** olan şeyi, olduğu sırayla, olduğu thread'de,
hassas veri sızdırmadan frontend'e akıtmak.

## 1. Event modeli (`com.javadeeplab.trace.model.TraceEvent`)

| Alan | Açıklama |
|---|---|
| `id` | Stream içinde monoton artan global id (SSE `id:` ve replay için) |
| `traceId` | Bir HTTP request'i (veya lab çalıştırması) için kimlik; response header `X-Trace-Id` |
| `spanId` / `parentSpanId` | İç içe çağrı ağacı (ör. controller → service → repository) |
| `sequence` | Trace içi sıra numarası |
| `labSessionId` | Frontend'in ürettiği oturum kimliği (`X-Lab-Session`); yoksa `anonymous` kanalı |
| `laboratoryId`, `scenarioId` | `X-Lab-Id`, `X-Lab-Scenario` header'larından |
| `eventType` | `HTTP_REQUEST`, `SECURITY`, `HANDLER`, `METHOD_ENTER`, `METHOD_EXIT`, `TX_BEGIN`, `TX_COMMIT`, `TX_ROLLBACK`, `SQL`, `ENTITY_EVENT`, `BODY_READ`, `SERIALIZATION`, `VALIDATION`, `EXCEPTION`, `HTTP_RESPONSE`, `NOTE` |
| `layer` | `SERVLET`, `SECURITY`, `DISPATCHER`, `CONTROLLER`, `VALIDATION`, `MAPPER`, `SERVICE`, `TRANSACTION`, `REPOSITORY`, `HIBERNATE`, `JDBC`, `DATABASE`, `SERIALIZATION` |
| `className`, `methodName` | Gerçek sınıf/method (proxy değil hedef sınıf) |
| `timestamp`, `durationMicros` | Başlangıç zamanı ve (varsa) süre |
| `threadName` | Event'i üreten thread |
| `inputSummary`, `outputSummary` | Kısaltılmış, sanitize edilmiş özetler |
| `status` | `STARTED`, `SUCCESS`, `FAILED`, `INFO` |
| `annotation` | İlgili annotation (ör. `@Transactional(readOnly=true)`) |
| `transactionId`, `transactionStatus` | Transaction adı/sayacı ve `ACTIVE/COMMITTED/ROLLED_BACK` |
| `sqlStatement`, `queryParameters` | JDBC seviyesinde gözlenen SQL ve parametreler (maskelenmiş) |
| `explanation`, `educationalNote` | Türkçe kısa açıklama ve öğretici not |
| `sourceReference` | `className#methodName` (kaynak kod paneli için) |
| `observationType` | `OBSERVED`, `INFERRED`, `SIMULATED` |
| `data` | Ek yapılandırılmış veri (ör. entity before/after, değişen alanlar) |

## 2. Instrumentation noktaları

| Kaynak | Mekanizma | Ürettiği event | Tip |
|---|---|---|---|
| `TraceFilter` | `OncePerRequestFilter`, Security'den önce (`HIGHEST_PRECEDENCE + 10`) | `HTTP_REQUEST`, `HTTP_RESPONSE` | OBSERVED |
| `SecurityObservationHandler` | Micrometer `ObservationHandler` — Spring Security'nin kendi observation'ları (`spring.security.filterchains`, `spring.security.authentications`, `spring.security.authorizations`) | `SECURITY` | OBSERVED |
| `TraceHandlerInterceptor` | `HandlerInterceptor.preHandle/afterCompletion` | `HANDLER` (DispatcherServlet → HandlerMapping sonucu) | OBSERVED |
| `TraceRequestBodyAdvice` | `RequestBodyAdviceAdapter.afterBodyRead` | `BODY_READ` (Jackson deserialization) | OBSERVED |
| Validation | Controller method'una girildiyse `@Valid` geçmiştir | `VALIDATION` (success) | INFERRED |
| `GlobalExceptionHandler` | `MethodArgumentNotValidException` | `VALIDATION` (failed) | OBSERVED |
| `LayerTracingAspect` | Spring AOP `@Around` (controller, mapper, service, repository bean'leri) | `METHOD_ENTER/EXIT` | OBSERVED |
| `TraceTransactionListener` | Spring 6.1+ `TransactionExecutionListener` | `TX_BEGIN`, `TX_COMMIT`, `TX_ROLLBACK` | OBSERVED |
| `JdbcTraceListener` | datasource-proxy `QueryExecutionListener` | `SQL` (+ süre, satır sayısı, batch) | OBSERVED |
| `HibernateEntityEventListener` | Hibernate `PostInsert/PostUpdate/PostDelete` listener | `ENTITY_EVENT` (+ dirty alanlar, before/after) | OBSERVED |
| `HikariPoolTraceListener` | datasource-proxy lifecycle callback'leri + HikariCP pool MBean | `JDBC`/`POOL` layer: bağlantı ödüünc alma/geri verme, bekleme ve tutma süresi, connectionId, havuz anlık görüntüsü (TE-06) | OBSERVED |
| `TraceResponseBodyAdvice` | `ResponseBodyAdvice.beforeBodyWrite` | `SERIALIZATION` (seçilen message converter) | OBSERVED |

### Gözlemlenemeyenler (bilerek)

- Private method'lar ve aynı sınıf içi çağrılar (self-invocation): proxy'den geçmez → event yok. Bu, AOP lab'ının öğretim konusudur.
- Servlet container'ın iç işleyişi (Tomcat connector, thread pool kuyruğu): şimdilik event yok; `NOTE` olarak SIMULATED anlatım Phase 2'de.

## 3. Trace context ve thread sınırları

`TraceContextHolder` bir `ThreadLocal<TraceContext>` tutar. Filter request başında oluşturur, `finally` içinde **mutlaka** temizler
(thread pool'da sızıntıyı önlemek için). Async/thread pool (`TaskDecorator`), reactive (Reactor Context) ve Kafka header propagasyonu
ilgili fazlarda eklenecek; ThreadLocal'ın bu ortamlardaki sınırı Concurrency lab'ında **bilerek kırılarak** gösterilecek.

## 4. Streaming

```
Instrumentation → TraceRecorder (sanitize, sequence) ─┬→ TraceStore (son N trace, TTL)
                                                      └→ TraceStreamService queue (bounded) → dispatcher thread → SseEmitter'lar
```

- `GET /api/v1/traces/stream?session={labSessionId}` — `session=all` tüm kanalları dinler (Swagger isteklerini izlemek için).
- Bağlanınca `ready` event'i gönderilir; frontend işlem butonunu ancak `ready` sonrası aktif eder.
- Her event `id` taşır; tarayıcı reconnect'te `Last-Event-ID` gönderir, server o session'ın replay buffer'ından eksikleri tekrar yollar.
- 15 sn'de bir heartbeat comment'i; kopan emitter'lar temizlenir.
- Request thread'i asla SSE yazımı için beklemez: kuyruk doluysa en eski event düşer ve `lab.trace.events.dropped` metriği artar.
- Event kaybeden oturuma, toplam kaybı taşıyan bir `dropped` mesajı gönderilir (en fazla 500 ms'de bir); lab ekranı trace'in eksik olduğu uyarısını gösterir.

### Motorun kendi sağlığı (TE-08)

Giriş yapmış kullanıcılar `/actuator/metrics/{ad}` üzerinden okur:

| Metrik | Anlamı |
|---|---|
| `lab.trace.events.produced` | Üretilen event sayısı (düşürülenler dahil) |
| `lab.trace.events.dropped` | `reason` etiketine göre kayıp: `stream_queue` (kuyruk dolu; replay için store'da durur), `trace_limit` (trace başına limit doldu), `trace_gone` (trace istek sürerken silindi) |
| `lab.trace.stream.emitters` | Canlı akışa bağlı tarayıcı sayısı |
| `lab.trace.stream.queue.size` / `.capacity` | Akış kuyruğunun doluluğu |
| `lab.trace.store.traces` / `.capacity` | Trace store'un doluluğu |

## 5. Güvenlik ve sanitization

- `Authorization`, `Cookie`, `Set-Cookie` header'ları hiç kaydedilmez.
- Request/response gövdelerinde `password`, `token`, `accessToken`, `refreshToken`, `secret` anahtarları `***` olarak maskelenir.
- `app_user` tablosuna ya da `password` kolonuna dokunan SQL'lerin parametreleri maskelenir.
- `/api/v1/auth/**` gövdeleri hiç özetlenmez.
- `prod` profilinde stream endpoint'i kapalıdır.

## 6. Retention ve limitler (`lab.trace.*`)

| Property | Varsayılan |
|---|---|
| `lab.trace.enabled` | `true` (education) |
| `lab.trace.max-traces` | 300 |
| `lab.trace.max-events-per-trace` | 1000 |
| `lab.trace.retention` | 30m |
| `lab.trace.replay-buffer-size` | 2000 event / session |
| `lab.trace.stream-queue-capacity` | 10000 |

## 7. Execution Player (frontend)

Live mode: event'ler geldikçe graph node'ları aktive olur. Replay mode: aynı trace üzerinde pause, resume, step ±1, speed (0.25×–4×),
timeline scrubber. Pause/step **sadece görsel oynatmayı** kontrol eder; backend transaction'ı asla UI'da bekletilmez.
Filtreler: layer, thread, status, observationType.

### Export / import (TE-02)

`GET /api/v1/traces/{id}/export` bir trace'i JSON dosyası olarak indirir (`java-deep-lab-trace/v1`: format, summary,
events) — issue'ya eklemek, mentorla tartışmak ya da sabit örnek tutmak için. Player'daki içe aktar düğmesi böyle bir
dosyayı geri yükler: trace sözleşmesine göre doğrulanır (format dizisi, enum alanları, tek trace) ve başarılıysa replay
modunda, aynı graph ve timeline ile açılır; trace şeridi içe aktarılanları işaretler. Reddedilen dosya sorunu adıyla
belirten bir hata gösterir ve timeline'a hiç dokunmaz.

Maskeleme event kaydedilirken yapılır, export sırasında asla — dolayısıyla bir export ancak canlı akışın zaten
gösterdiğini içerebilir. Bunu `ProductCrudLabIntegrationTest#traceExportCarriesEveryStoredEventAndStaysMasked` korur.
