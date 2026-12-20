[English](LOCAL_POSTGRES.md) · Türkçe

# Yerel PostgreSQL — başlatma notu

Backend, Docker'sız olarak bu bilgisayardaki **PostgreSQL 18**'e bağlanır. Servis **elle başlatılır**
(başlangıç türü: *Manual / DEMAND_START*); bilgisayar açılınca kendiliğinden çalışmaz.
**Backend'i çalıştırmadan önce PostgreSQL'i başlat**, yoksa uygulama
`Connection to localhost:5432 refused` hatasıyla durur.

| | |
|---|---|
| Servis adı | `postgresql-x64-18` |
| Kurulum | `C:\Program Files\PostgreSQL\18` |
| Adres | `localhost:5432` |
| Proje veritabanı | db `javadeeplab`, kullanıcı `javadeeplab`, parola `javadeeplab` (sadece yerel) |
| Test veritabanı | db `javadeeplab_test` (Docker'sız backend testleri için; `setup-db` oluşturur) |

## Başlatma

### Yol 1 — Windows servisi (önerilen)

**Yönetici olarak** açılmış PowerShell'de:

```powershell
Start-Service postgresql-x64-18     # başlat
Get-Service  postgresql-x64-18     # durum: Running olmalı
Stop-Service postgresql-x64-18     # durdur
```

Arayüzden: `Win + R` → `services.msc` → **postgresql-x64-18** → sağ tık → **Başlat**.

### Yol 2 — pg_ctl (yönetici yetkisi gerekmez)

Normal PowerShell'de:

```powershell
& "C:\Program Files\PostgreSQL\18\bin\pg_ctl.exe" -D "C:\Program Files\PostgreSQL\18\data" start
& "C:\Program Files\PostgreSQL\18\bin\pg_ctl.exe" -D "C:\Program Files\PostgreSQL\18\data" status
& "C:\Program Files\PostgreSQL\18\bin\pg_ctl.exe" -D "C:\Program Files\PostgreSQL\18\data" stop
```

> ⚠️ pg_ctl ile başlatılan sunucu, başlatıldığı terminal oturumuna bağlı kalır. O terminali (veya IDE terminalini)
> kapatırsan PostgreSQL bir süre sonra `0xC0000142` hatasıyla çöker. Uzun süre açık kalacaksa Yol 1'i (servis) kullan.
>
> İki yolu karıştırma: pg_ctl ile başlattığın sunucuyu pg_ctl ile, servisle başlattığını servisle durdur.
> Biri çalışırken diğeriyle başlatmaya çalışırsan "port zaten kullanımda" hatası alırsın.

## Çalıştığını kontrol et

```powershell
Test-NetConnection localhost -Port 5432      # TcpTestSucceeded : True
```

## Sonra backend

IntelliJ → run configuration **Backend (education)** → Run. Log'da `Started JavaDeepLabApplication` görünce hazırdır.
Tabloları Flyway kendisi kurar.

- Health: http://localhost:8080/actuator/health
- Swagger: http://localhost:8080/swagger-ui.html

## Docker olmadan backend testleri

`./mvnw test` varsayılan olarak entegrasyon testlerini Testcontainers ile çalıştırır (Docker ister).
Docker yoksa aynı testler yerel PostgreSQL'deki **`javadeeplab_test`** veritabanında çalışır:

```powershell
.\scripts\setup-db.ps1          # bir kez: rol + javadeeplab + javadeeplab_test oluşturur
cd backend
./mvnw test -Plocal-db          # Docker gerekmez
```

- IntelliJ'de hazır run configuration: **Backend tests (local DB)**.
- Test veritabanı her test çalışmasında baştan kurulur (Flyway clean + migrate) — içindeki her şey silinir.
- Koruma: profil yalnızca `*_test` sonefli ve uygulama veritabanından farklı bir ad kabul eder; `javadeeplab`
  geliştirme veritabanını hedefleyemez.
- CI, Docker'lı Testcontainers yolunu kullanmaya devam eder.

## Sık karşılaşılanlar

| Hata | Neden / çözüm |
|---|---|
| `Connection to localhost:5432 refused` | PostgreSQL kapalı → yukarıdaki adımlarla başlat |
| `password authentication failed for user "javadeeplab"` | `javadeeplab` rolü yok ya da parolası farklı → aşağıdaki SQL'i çalıştır. Proje yalnızca `JDL_DB_*` değişkenlerini okur; global `DB_PASSWORD` gibi değişkenler etkilemez |
| `Start-Service` "açılamıyor" hatası | PowerShell yönetici olarak açılmamış → yönetici olarak aç ya da Yol 2'yi kullan |
| `Port 8080 already in use` | 8080'i başka bir uygulama tutuyor → onu kapat ya da run configuration'a `SERVER_PORT=8090` ekle |

Teşhis için önce `.\scripts\doctor.ps1` çalıştır: PostgreSQL kapalıysa, giriş başarısızsa ya da port doluysa
nedenini ve çözümünü söyler.

Veritabanını sıfırdan kurmak gerekirse `.\scripts\setup-db.ps1` (idempotent) ya da `postgres` süper kullanıcısıyla, bir kez:

```sql
CREATE ROLE javadeeplab LOGIN PASSWORD 'javadeeplab';
CREATE DATABASE javadeeplab OWNER javadeeplab ENCODING 'UTF8';
CREATE DATABASE javadeeplab_test OWNER javadeeplab ENCODING 'UTF8';  -- Docker'sız testler için
```
