# JAVA DEEP LAB — Product Vision

> **Don't just write Java. Understand what happens underneath.**

## Neden var?

Deneyimli bir Java geliştiricisi `@Transactional`'ı, `save()`'i, `SecurityFilterChain`'i yıllarca kullanır;
ama bir mülakatta ya da gece 03:00'teki bir production incident'ında şu sorular gelir:

- Bu request hangi filtrelerden geçti, nerede reddedildi?
- `UPDATE` neden `save()` çağırmadığım hâlde çalıştı?
- Transaction ne zaman başladı, neden rollback oldu?
- Bu SQL'i kim, hangi thread'de, kaç milisaniyede çalıştırdı?

JAVA DEEP LAB bu soruların cevabını **teoriden değil, gerçek çalışan koddan** gösterir.

## Ürün tanımı

Kişisel, local-first çalışan bir **mühendislik laboratuvarı**:

| Bileşen | Rolü |
|---|---|
| Spring Boot backend | Gerçek domain'ler (e-ticaret, bankacılık, ...) üzerinde gerçek iş kuralları |
| Learning Trace Engine | Backend'de gerçekten gerçekleşen olayları (filter, security, controller, proxy, transaction, SQL, Hibernate event) yakalar ve canlı akıtır |
| React frontend | Olayları execution graph, timeline, SQL console, data inspector ve kaynak kod paneliyle görselleştirir |
| Laboratuvar kataloğu | Learn → Visualize → Execute → Observe → Break → Diagnose → Fix → Compare → Challenge → Interview → Remember modelinde içerik |

## Hedef kullanıcı

Tek bir birincil persona: **Senior Full Stack Java Developer** — bilgisini tazelemek, derinleştirmek,
Lead/Architect mülakatlarına hazırlanmak ve production problemlerini güvenli ortamda deneyimlemek istiyor.

## Ürün ilkeleri

1. **Gerçek gözlem > güzel animasyon.** Her trace event'i `OBSERVED`, `INFERRED` veya `SIMULATED` olarak etiketlenir; ikisi asla karıştırılmaz.
2. **Önce bir dikey dilim tamamen çalışsın**, sonra aynı altyapı genişletilsin.
3. **Dürüst ilerleme.** Planlanan özellik "planlandı" olarak görünür; placeholder başarı mesajı yoktur.
4. **Local-first, düşük kaynak.** Temel laboratuvarlar sadece PostgreSQL ile çalışır; Redis/Kafka/observability Compose profilleriyle eklenir.
5. **İngilizce varsayılan, Türkçe birinci sınıf.**
6. **Güvenli deney.** Kasıtlı olarak hatalı implementasyonlar izole profillerde ve sentetik veriyle çalışır.

## Başarı ölçütleri (nihai)

Kapsamın tamamı [PRD.md](PRD.md) ve [PRODUCT_ROADMAP.md](PRODUCT_ROADMAP.md) içindedir. Gerçek durum her zaman GitHub
[milestone'larında](https://github.com/unknown1fsh/java-deep-lab/milestones) ve
[#32 · Yol haritası issue'sunda](https://github.com/unknown1fsh/java-deep-lab/issues/32) tutulur.
