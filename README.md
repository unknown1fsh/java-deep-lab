# Java Deep Lab

Bir Spring Boot isteğinin Servlet Filter'dan PostgreSQL commit'ine kadar **gerçekten** nereden geçtiğini canlı izleten
etkileşimli Java/Spring öğrenme platformu. Ekrandaki event'ler backend'in o an ürettiği gerçek gözlemlerdir
(`OBSERVED`); doğrudan ölçülemeyen adımlar `INFERRED` olarak ayrıca işaretlenir.

- **Backend:** Spring Boot 4.2 · Java 25 (JDK 21 uyumlu) · PostgreSQL 18 · Flyway · Spring Security (JWT) · Learning Trace Engine (SSE)
- **Frontend:** React 19 · TypeScript · Vite 8 · Tailwind CSS 4 · TanStack Query · Zustand · React Flow · Monaco (yerel)

## Hızlı başlangıç

Ayrıntılı adımlar: **[docs/LOCAL_SETUP.md](docs/LOCAL_SETUP.md)**

1. Docker Desktop'ı aç.
2. **IntelliJ IDEA** → `backend/` klasörünü aç → run configuration **Backend (education)** → Run
   (PostgreSQL'i Docker Compose ile kendisi başlatır).
3. **VS Code** → `frontend/` klasörünü aç → `npm ci` → Run and Debug → **Frontend: npm run dev** (F5).
4. http://127.0.0.1:5173 → *Product CRUD Lab*.

| | |
|---|---|
| Frontend | http://127.0.0.1:5173 |
| Swagger UI | http://localhost:8080/swagger-ui.html |
| Demo kullanıcılar | `admin`, `manager`, `customer`, `auditor` — parola `DeepLab!2026` (sadece yerel, sentetik) |

## Testler

```bash
cd backend && ./mvnw test        # unit + ArchUnit + Testcontainers (Docker gerekir)
cd frontend && npm test          # Vitest
```

## Dokümanlar

Mimari, ADR'ler, trace engine, güvenlik, laboratuvar kataloğu ve yol haritası: [docs/](docs/).
