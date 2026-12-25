[English](README.md) · **Türkçe**

# Java Deep Lab

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/images/banner-tr-dark.svg">
  <img src="docs/images/banner-tr-light.svg" alt="Java Deep Lab, istekten veritabanına" width="100%">
</picture>

Gerçek Spring Boot isteklerini çalıştır, Servlet katmanından PostgreSQL’e kadar adım adım izle ve SQL’in ne zaman çalıştığını gör.

[![CI](https://github.com/unknown1fsh/java-deep-lab/actions/workflows/ci.yml/badge.svg)](https://github.com/unknown1fsh/java-deep-lab/actions/workflows/ci.yml) [![MIT](https://img.shields.io/badge/license-MIT-blue)](LICENSE) [![Canlı demo](https://img.shields.io/badge/canl%C4%B1%20demo-javadeeplab.dev-2ea44f)](https://javadeeplab.dev)

**Canlı dene:** [javadeeplab.dev](https://javadeeplab.dev). Herkese açık demo verilerini 15 dakikada bir sıfırlar.

<!-- section:demo -->
## Bir isteği çalışırken izle

![Product CRUD Lab’de PATCH, SQL incelemesi ve trace replay](docs/images/demo-tr.gif)

<!-- section:audience -->
## Kimler için

Framework davranışını inceleyen deneyimli Java geliştiricileri, teknik mülakata hazırlanan senior ve lead adayları ve sentetik veriyle olay teşhisi pratiği yapan ekipler için.

<!-- section:evidence -->
## Neleri inceleyebilirsin

| 🧭 Yürütme grafiği | ⏯ Trace replay | 🧾 SQL ve entity durumu |
| --- | --- | --- |
| Tek bir isteği uygulama katmanları boyunca izle. | Kaydedilen olayları adım adım ilerlet ve hangi katmanın devreye girdiğini gör. | Gerçek sorguları, güvenle gösterilebilen parametreleri ve entity değişikliklerini incele. |

| Kanıt | Anlamı |
| --- | --- |
| 🟢 `OBSERVED` | Olay çalışma zamanındaki bir hook tarafından kaydedildi. |
| 🟡 `INFERRED` | Olay kaydedilen kanıttan çıkarıldı. |
| 🔵 `SIMULATED` | Olay öğretim amacıyla canlandırıldı. |

<!-- section:scenarios -->
## Kır, anla, düzelt

| Kır · 403 | Anla · 409 ve rollback | Düzelt · PATCH ve dirty checking |
| --- | --- | --- |
| ![403](docs/images/forbidden-tr.png) | ![409](docs/images/rollback-tr.png) | ![PATCH](docs/images/patch-tr.png) |

Yetki reddinin SQL’den önce geldiğini gör. Ardından benzersizlik kısıtının rollback’e yol açtığı örneği incele ve yalnızca fiyatı değiştiren PATCH isteğini çalıştır.

<!-- section:architecture -->
## Nasıl çalışır

![İstek akışı](docs/images/request-flow.svg)

```mermaid
flowchart LR
    UI["React çalışma alanı"] -->|REST| API["Spring Boot"]
    API -->|JPA / JDBC| DB[("PostgreSQL")]
    API -->|SSE| UI
```

```mermaid
flowchart LR
    A["Çalışma zamanı hook’u"] --> B["Trace olayı"]
    B --> C["Trace deposu"]
    C --> D["Canlı akış ve replay"]
```

<!-- section:catalog -->
## Laboratuvar kataloğu

| Alan | Çalıştırılabilir lab’lar |
| --- | --- |
| Spring MVC ve CRUD | 🟢 Product CRUD (DTO eşleme, güvenlik ve sürüm çakışmaları dahil) |
| Java Core | 🟢 Pass-by-value, String pool ve Integer cache, BigDecimal ile para hesabı, equals ve hashCode |
| Koleksiyonlar | 🟢 HashMap’in iç yapısı, ArrayList kapasitesi |
| Modern Java | 🟢 Stream pipeline, Java 21–25 özellikleri |
| JVM ve eşzamanlılık | 🟢 İzole JVM’de OOM ve GC, race condition zaman çizelgesi, virtual ve platform thread karşılaştırması |
| Spring Core | 🟢 Bean bağımlılık grafiği, self-invocation tuzağı, MapStruct’ın ürettiği kod, özel doğrulama |
| JPA ve Hibernate | 🟢 Entity yaşam döngüsü, N+1 sorguları, dinamik sorgu oluşturucu |
| Transaction ve kilitleme | 🟢 Propagation, isolation, rollback kuralları, optimistic locking |
| Güvenlik mühendisliği, arka plan işleri, önbellek, dağıtık sistemler ve üretim olayları | ⚪ Planlanıyor |

**23 lab ve 116 çalıştırılabilir senaryo**, tamamı İngilizce ve Türkçe. Veritabanı ve Transaction fazı devam ediyor. Tüm senaryolar için [kataloğa](docs/LABORATORY_CATALOG.tr.md), faz ve issue durumları için [yol haritasına](https://github.com/unknown1fsh/java-deep-lab/issues/32) bak.

<!-- section:setup -->
## Hızlı başlangıç

Önce PostgreSQL 18’i başlat. JDK 25 (veya 21) ve Node.js 24 kurulu olmalı. İlk komutu repo kökünde, sonraki ikisini ayrı terminallerde çalıştır.

```bash
bash scripts/setup-db.sh
(cd backend && ./mvnw spring-boot:run -Dspring-boot.run.profiles=education)
(cd frontend && npm ci && npm run dev)
```

Windows PowerShell’de veritabanı için `./scripts/setup-db.ps1` ve backend için `mvnw.cmd` kullan. Kurulumu denetlemek için `bash scripts/doctor.sh` veya `./scripts/doctor.ps1`.

Tarayıcıda [http://127.0.0.1:5173](http://127.0.0.1:5173) adresini aç. Ayrıntılar → [Yerel kurulum](docs/LOCAL_SETUP.tr.md).

<!-- section:comparison -->
## Araçlar arasındaki farklar

| Biçim | Nerede işe yarar? |
| --- | --- |
| Öğretici | Bir kavramı yönlendirmeli anlatımla öğrenmek. |
| APM | Yayındaki servislerde gecikmeleri, hataları ve bağımlılıkları gözlemlemek. |
| Java Deep Lab | Kontrollü senaryolar çalıştırıp gerçek kanıtları Spring, Hibernate ve SQL davranışlarıyla ilişkilendirmek. |

<!-- section:faq -->
## Sık sorulan sorular

**Docker gerekiyor mu?** Yerel PostgreSQL yeterli. Backend testleri için `backend` dizininden `./mvnw verify -Plocal-db` çalıştır.

**Demo hesapları neler?** Yerel eğitim profili `admin`, `manager`, `customer` ve `auditor` hesaplarını oluşturur. Sentetik parola `DeepLab!2026`.

**Bu profili herkese açık sunucuda çalıştırabilir miyim?** `education` profilini yerel eğitim için kullan. [javadeeplab.dev](https://javadeeplab.dev) adresindeki canlı demo, güvenliği sıkılaştırılmış `public-demo` profilini kullanır.

<!-- section:contribute -->
## Katkı

[Katkı rehberi](CONTRIBUTING.tr.md) · [Doküman dizini](docs/README.md) · [Katkıcılar](https://github.com/unknown1fsh/java-deep-lab/graphs/contributors)

[![GitHub yıldız geçmişi](https://api.star-history.com/svg?repos=unknown1fsh/java-deep-lab&type=Date)](https://www.star-history.com/#unknown1fsh/java-deep-lab&Date)

<!-- section:license -->
## Lisans

[MIT](LICENSE)
