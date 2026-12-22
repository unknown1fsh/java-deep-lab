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
- Servlet container'ın iç işleyişi (Tomcat connector, HTTP ayrıştırma, worker thread devri): uygulama kodundan önce olduğu için ölçülemez. TE-07 ile `TraceFilter` her trace'in başına `CONTAINER` katmanında iki `NOTE` event'i ekler; ikisi de `SIMULATED` olarak işaretlidir ve yalnızca içlerindeki worker thread adı gerçektir. Yürütme grafiği tüm event'leri simülasyon olan katmanı noktalı mor kenarlık ve **Simülasyon** rozetiyle çizer (çıkarım katmanları kesikli, gözlemlenenler düz kenarlıklıdır); Inspector adımın ölçülmediğini belirten bir not gösterir.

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

### OpenTelemetry köprüsü ve Jaeger (TE-04)

Learning trace öğretmek için tasarlandı. Production araçları ise OpenTelemetry konuşur. `otel` profili ikisini birleştirir: her istek ayrıca bir OpenTelemetry trace'i olur ve OTLP/HTTP ile gönderilir. Learning trace de **aynı trace id'yi** kullanır. Inspector bu durumda trace id'nin yanında **Jaeger'da aç** bağlantısını gösterir.

```bash
# Jaeger all-in-one (jaegertracing.io'dan tek dosya, Docker gerekmez): OTLP 4318'de, arayüz 16686'da
./mvnw spring-boot:run -Dspring-boot.run.profiles=education,otel
```

| Ayar | `otel` ile varsayılan |
|---|---|
| `LAB_OTLP_TRACES_ENDPOINT` | `http://localhost:4318/v1/traces` |
| `LAB_JAEGER_URL` | `http://localhost:16686` |

- **Varsayılan olarak kapalı.** Profil yokken `management.opentelemetry.enabled` ve `management.tracing.export.enabled` false olur. SDK no-op çalışır, exporter yoktur, dışarıya hiçbir şey gönderilmez. Collector veya Jaeger gerekmez. `GET /api/v1/traces/links` `{"jaegerTraceUrl": null}` döner ve Inspector bağlantı göstermez.
- **Id'ler nasıl eşleşir?** `TraceFilter`, Spring Boot'un `ServerHttpObservationFilter`'ı içinde çalışır. İsteğin server span'i o anda zaten aktiftir. Learning trace onun trace id'sini alır, böylece `X-Trace-Id` Jaeger'ın gösterdiği id olur.
- **Gelen `traceparent`.** Çağıranın trace'ini sürdüren bir istekte OpenTelemetry çağıranın id'sini korur; dağıtık tracing'de olması gereken budur. Learning trace ise yeni bir id alır. Trace store trace id'ye göre tutulduğu için, çağıranın seçtiği bir id başka bir oturumun trace'inin üzerine yazabilirdi.
- Yalnızca span'ler gönderilir; OTLP metrik veya log yoktur. Eşleşen id'leri `OpenTelemetryBridgeIntegrationTest` bellek içi bir exporter ile, varsayılanı `ProductCrudLabIntegrationTest#openTelemetryBridgeIsOffByDefault` test eder.

### Lab kontrol kanalı (TE-05)

Concurrency lab'larında öğrenci gerçek thread'leri adım adım ilerletir. Tarayıcı `/api/v1/lab-control` adresinde bir WebSocket açar ve JSON komutlar gönderir. Sunucu her komuta run'ın son durumuyla cevap verir.

| İstemci gönderir | Sunucu cevaplar |
|---|---|
| *(bağlanınca)* | `{"type":"ready","scenarios":["lost-update"],"idleTimeoutSeconds":120}` |
| `{"type":"start","scenario":"lost-update"}` | `state`: her thread ilk adımında bekler |
| `{"type":"step","runId":"…","thread":"A"}` | `state`: A thread'i tam olarak bir adım çalıştıktan sonraki durum |
| `{"type":"cancel","runId":"…"}` | `cancelled` |
| | `expired`: terk edilen run temizlendi |
| | `error` (ör. `RUN_NOT_FOUND`), bağlantı açık kalır |

Her run gerçek platform thread'leridir ve her thread `Checkpoint.reach(step)` içinde bir semaphore'da bekler. Bu yüzden snapshot'taki `jvmState` thread'in gerçek `Thread.State` değeridir: beklerken `WAITING`, bitince `TERMINATED`. Referans senaryo `lost-update`, iki thread'de `counter++` çalıştırır. `A:read, B:read, A:write, B:write` sırası `counter = 1` ve `LOST_UPDATE` sonucuyla biter.

- **Sahiplik:** run, onu başlatan WebSocket bağlantısına aittir. Başka bir bağlantı (aynı lab oturumundan bile) `RUN_NOT_FOUND` alır. Bu, var olmayan run için verilen cevapla aynıdır, böylece run id'leri yoklanamaz. Handshake yalnızca CORS origin'lerini ve sayfanın kendi origin'ini kabul eder.
- **Temizlik:** bağlantı kapanınca run'ları hemen durur. `lab.stepper.idle-timeout` (2 dakika) boyunca komut almayan run durdurulur, thread'leri interrupt edilir ve istemciye `expired` gider. Biten run hemen serbest bırakılır. `lab.stepper.step-timeout` (2 saniye) içinde bitmeyen adım run'ı kalıcı olarak durdurur. Adım, iptal ve süre dolması aynı kilitten geçtiği için run hiçbir zaman bir adımın ortasında durdurulmaz.
- **Limitler:** `lab.stepper.max-runs-per-connection` (3) ve `lab.stepper.max-runs` (sunucu genelinde 40). Her run gerçek thread kullandığı için bu limitler var. Ayrıca `lab.stepper.max-starts-per-minute` (bağlantı başına dakikada 20, aşılırsa `RATE_LIMITED`) başlat-iptal döngüsüyle sürekli thread açılmasını engeller.

STOMP yerine düz WebSocket kullanılır. Her run'ın tek bir istemcisi vardır ve yayılacak bir topic yoktur, bu yüzden broker yalnızca fazladan bir protokol katmanı getirirdi. Tipli istemci `frontend/src/lib/labControl.ts` dosyasındadır. Timeout ve sahiplik kuralları `StepperServiceImplTest` ve `LabControlWebSocketIntegrationTest` ile test edilir.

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
