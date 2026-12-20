[English](LOCAL_SETUP.md) · Türkçe

# Local Setup — IntelliJ IDEA (backend) + VS Code (frontend)

Önerilen yerel düzen: **backend IntelliJ IDEA'dan**, **frontend VS Code'dan** çalışır. Tarayıcı yalnızca Vite'a
(`http://127.0.0.1:5173`) bağlanır; Vite `/api` isteklerini Spring Boot'a (`http://localhost:8080`) proxy'ler, bu yüzden
geliştirmede CORS ve SSE sorunu yaşanmaz.

```
Tarayıcı ──▶ Vite :5173 (VS Code) ──/api──▶ Spring Boot :8080 (IntelliJ) ──▶ PostgreSQL 18 :5432 (yerel kurulum)
```

## Gereksinimler

| Araç | Sürüm | Not |
|---|---|---|
| JDK | **25+** önerilir (JDK 26 ile doğrulandı); JDK 21 de çalışır | JDK < 25 ile Maven profili `jdk-below-25` otomatik devreye girer ve `release 21` derler (ADR-003) |
| PostgreSQL | 18 (yerel kurulum) | `localhost:5432`; Docker gerekmez. Sadece Testcontainers testleri Docker ister |
| Node.js | 24 LTS (npm 11) | Frontend |
| IntelliJ IDEA | 2025.3+ | Lombok ve Maven desteği yerleşik |
| VS Code | güncel | Önerilen eklentiler `frontend/.vscode/extensions.json` içinde |

## 0. Veritabanı — yerel PostgreSQL

Bir kez, PostgreSQL açıkken:

```powershell
.\scripts\setup-db.ps1                 # Windows PowerShell
scripts/setup-db.sh                    # Git Bash, Linux, macOS
```

Betik `postgres` süper kullanıcı parolasını ekrana basmadan sorar (otomasyon için `PGPASSWORD` tanımlıysa onu
kullanır). `JDL_DB_*` değişkenlerindeki rol ve veritabanı yoksa oluşturur, varsa dokunmaz; kaç kez çalıştırılırsa
çalıştırılsın sonuç aynıdır. Rol daha önce başka bir parolayla oluşturulduysa `-ResetPassword`
(bash: `--reset-password`) parolayı `JDL_DB_PASSWORD` ile eşitler. Hiçbir parola ekrana, loga veya dosyaya yazılmaz.

Elle kurmak istersen eşdeğer SQL:

```sql
CREATE ROLE javadeeplab LOGIN PASSWORD 'javadeeplab';
CREATE DATABASE javadeeplab OWNER javadeeplab ENCODING 'UTF8';
```

### Ortam doktoru

Bir şey çalışmıyorsa önce doktoru çalıştır:

```powershell
.\scripts\doctor.ps1                   # Windows PowerShell
scripts/doctor.sh                      # Git Bash, Linux, macOS
```

Her kontrol ✔ / ✖ / ! ve bir çözüm önerisiyle gelir: JDK ve Node sürümü, psql, PostgreSQL'e erişim (kapalıysa
başlatma komutu), `javadeeplab` girişi ve Flyway durumu, 8080 ve 5173 portlarını kimin tuttuğu, backend ayarlarını
ezen `SPRING_DATASOURCE_*` değişkenleri. Çıkış kodu bulunan sorun sayısıdır (0 = hazır).

Tablolar backend açılışında Flyway ile kurulur. Her çalışmadan önce PostgreSQL servisinin açık olduğundan emin ol
(`postgresql-x64-18` servisi ya da `pg_ctl -D "C:\Program Files\PostgreSQL\18\data" start`). Farklı host/port/parola
için `JDL_DB_HOST`, `JDL_DB_PORT`, `JDL_DB_NAME`, `JDL_DB_USER`, `JDL_DB_PASSWORD` ortam değişkenleri kullanılır.

> Değişkenler bilerek `JDL_` önekli: başka projeler için tanımlanmış global `DB_PASSWORD` gibi değişkenler bu
> projeyi etkilemez. Varsayılanlar yerel kurulumla birebir uyumlu olduğundan hiçbirini ayarlaman gerekmez.

## 1. Backend — IntelliJ IDEA

1. **File → Open → `java-deep-lab/backend`** klasörünü aç (repo kökünü değil; Maven projesi `backend/pom.xml`).
   IntelliJ Maven projesini kendisi içe aktarır.
2. **Project SDK**: *File → Project Structure → Project → SDK* → JDK 25 veya üstü (IntelliJ'nin indirdiği
   `openjdk-26` uygundur). JDK 21 seçersen proje Java 21 hedefiyle derlenir; davranış aynıdır.
3. **Annotation processing** (Lombok + MapStruct): Maven import ile otomatik açılır. Kapalıysa
   *Settings → Build → Compiler → Annotation Processors → Enable annotation processing*.
4. Sağ üstteki run configuration listesinde hazır gelen konfigürasyonlar (`backend/.run/` altında, repoda paylaşılır):

| Run configuration | Ne yapar |
|---|---|
| **Backend (education)** | `JavaDeepLabApplication`'ı `education` profiliyle yerel PostgreSQL'e (`localhost:5432`) bağlanarak başlatır. Debug (🐞) ile de çalışır. |
| **Backend tests** | `com.javadeeplab` paketindeki tüm testler (unit + ArchUnit + Testcontainers entegrasyon). Docker açık olmalı. |
| **Backend tests (local DB)** | Aynı testler `-Dtest.db=local` ile: Testcontainers yerine `javadeeplab_test` veritabanı, Docker gerekmez (issue #5). |

5. **Backend (education)** → Run. Log'da `Started JavaDeepLabApplication` görünce hazırdır.
   - Swagger UI: http://localhost:8080/swagger-ui.html
   - Health: http://localhost:8080/actuator/health

> Not: PostgreSQL kapalıysa backend "Connection to localhost:5432 refused" hatasıyla durur. Servisi başlatıp tekrar çalıştır.

Komut satırı alternatifi: `cd backend` → `./mvnw spring-boot:run` (Windows: `.\mvnw.cmd spring-boot:run`).

## 2. Frontend — VS Code

1. **File → Open Folder → `java-deep-lab/frontend`**.
2. İlk sefer: terminalde `npm ci` (lockfile'daki birebir sürümleri kurar).
3. **Run and Debug** (Ctrl+Shift+D) menüsünden birini seç → F5:

| Launch configuration | Ne yapar |
|---|---|
| **Frontend: npm run dev** | Vite dev server'ı VS Code terminalinde başlatır |
| **Frontend: Vite + Edge (debug)** | `frontend: dev` görevini başlatır, Vite hazır olunca Edge'i açar; `.tsx` dosyalarında breakpoint çalışır |
| **Frontend: Vite + Chrome (debug)** | Aynısı, Chrome ile |

4. Uygulama: **http://127.0.0.1:5173**

Görevler (*Terminal → Run Task*): `frontend: dev`, `frontend: test` (Vitest), `frontend: typecheck`, `frontend: build`.

Backend farklı bir adresteyse: `VITE_BACKEND_URL=http://host:port npm run dev`.

## 3. İlk laboratuvar

1. http://127.0.0.1:5173 → **İlk laboratuvar: Product CRUD Lab**.
2. Soldan bir senaryo seç (ör. *PATCH: kısmi güncelleme + dirty checking*) → **Senaryoyu çalıştır** (Ctrl+Enter).
3. Senaryo gerçek HTTP istekleri gönderir; her isteğin trace'i üst şeritte belirir. Execution graph katmanları yakar,
   timeline event'leri listeler.
4. **Replay** ile adım adım ilerle (Space oynat/duraklat, ←/→ adım). Sağda Inspector, SQL, Kaynak (gerçek kaynak kod,
   ilgili method vurgulu), Mentor, Teori, Mülakat sekmeleri.
5. Veriyi başlangıç durumuna döndürmek için senaryo listesinin üstündeki **Reset**.

## Demo kullanıcılar (sadece `education` profili, sentetik)

| Kullanıcı | Rol | Not |
|---|---|---|
| `admin` | ADMIN | Tüm ürün yetkileri, lab reset |
| `manager` | MANAGER | Ürün oluştur/güncelle, silemez (403 senaryosu) |
| `customer` | CUSTOMER | Sadece okuma |
| `auditor` | AUDITOR | Sadece okuma |
| `locked.user` | CUSTOMER | Kilitli hesap (login reddedilir) |

Parola varsayılan `DeepLab!2026`; `LAB_DEMO_PASSWORD` ortam değişkeniyle değiştirilebilir (IntelliJ: run configuration →
*Environment variables*). Senaryolar token'ı parolasız `demo-login` endpoint'iyle alır; bu endpoint `prod` profilinde kapalıdır.

## Portlar

| Servis | Adres |
|---|---|
| Frontend (Vite) | http://127.0.0.1:5173 |
| Backend | http://localhost:8080 |
| PostgreSQL | localhost:5432 (db/kullanıcı/parola: `javadeeplab`, sadece yerel geliştirme) |

`docker-compose.yml` ileriki fazlardaki isteğe bağlı servisler (Redis, Kafka, gözlemlenebilirlik) için duruyor; günlük
çalıştırma için gerekmez.
