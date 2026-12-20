# Frontend Design System — "Deep Lab"

Hedef his: IDE + observability konsolu + interaktif akademi. Admin paneli değil.

## 1. Tokens (CSS variables, `frontend/src/styles/index.css`)

| Token | Dark | Light | Kullanım |
|---|---|---|---|
| `--bg` | `#0b0e14` | `#f7f8fa` | Uygulama zemini |
| `--surface` | `#11151d` | `#ffffff` | Paneller |
| `--surface-2` | `#171c26` | `#f0f2f5` | Panel başlığı, hover |
| `--border` | `#232a37` | `#dfe3ea` | 1px çizgiler |
| `--text` | `#e6e9ef` | `#151a23` | Ana metin |
| `--muted` | `#8b94a7` | `#5d6678` | İkincil metin |
| `--accent` | `#f89820` | `#d9730d` | Java turuncusu: seçili durum, birincil aksiyon |
| `--accent-2` | `#5ab0ff` | `#1f6fd1` | Bilgi, link |
| `--ok` | `#3fcf8e` | `#13915a` | SUCCESS, COMMIT |
| `--warn` | `#f5c451` | `#a77300` | INFERRED, uyarı |
| `--err` | `#ff6b6b` | `#cc2f2f` | FAILED, ROLLBACK |
| `--sim` | `#b48cff` | `#7445d6` | SIMULATED |

### Katman renkleri (execution graph + timeline)
`SERVLET` slate · `SECURITY` red-orange · `DISPATCHER` blue · `CONTROLLER` sky · `VALIDATION` amber · `MAPPER` teal ·
`SERVICE` violet · `TRANSACTION` orange · `REPOSITORY` green · `HIBERNATE` lime · `JDBC/DATABASE` emerald · `SERIALIZATION` pink.

### Observation type görsel dili (kritik)
- `OBSERVED`: düz çizgi, dolu nokta ●
- `INFERRED`: kesikli çizgi, içi boş nokta ○, sarı rozet
- `SIMULATED`: noktalı çizgi, mor rozet ve "simülasyon" etiketi

Asla sadece renkle ayrım yapılmaz (erişilebilirlik): rozet metni + çizgi stili.

## 2. Tipografi

- UI: `Inter`, sistem fallback. Kod/SQL/trace değerleri: `JetBrains Mono`, `ui-monospace` fallback (fontlar self-host edilmedi; sistemde yoksa fallback çalışır).
- Ölçek: 12 / 13 (varsayılan yoğun UI) / 14 / 16 / 20 / 28.

## 3. Bileşenler

shadcn/ui yaklaşımı: bileşenler repoda (`src/components/ui`), `cva` + `tailwind-merge`. `components.json` mevcut; yeni bileşen `npx shadcn@latest add` ile eklenebilir.

| Bileşen | Not |
|---|---|
| `AppShell` | Daraltılabilir sidebar, üst bar (bağlantı göstergesi, kullanıcı, tema), command palette (Ctrl+K) |
| `LabWorkspace` | Yeniden boyutlandırılabilir paneller (`react-resizable-panels`) |
| `ScenarioPanel` | Senaryo seçimi, parametreler, kullanıcı seçimi, Run/Reset |
| `ExecutionGraph` | React Flow; node'lar gerçek event geldikçe aktive olur |
| `TraceTimeline` + `PlayerControls` | Live/Replay, pause, step, speed, scrubber, filtreler, export |
| `SqlConsole` | SQL, parametre, süre, query sayısı |
| `DataInspector` | Hibernate before/after, değişen alanlar, response body |
| `SourcePanel` | Monaco (read-only, local bundle, CDN yok); seçili event'in sınıfı/method'u |
| `MentorPanel` | Ne oldu / neden / arka planda / alternatif / production riski / mülakat |

## 4. Hareket

- Animasyonlar bilgi taşır: node aktivasyonu (pulse 400 ms), edge akışı. Süs animasyonu yok.
- `prefers-reduced-motion: reduce` → tüm geçişler kapatılır, pulse yerine çerçeve rengi.

## 5. Klavye

`Ctrl+K` command palette · `Space` play/pause (replay) · `←/→` step · `Ctrl+Enter` senaryoyu çalıştır · `[` sidebar.

## 6. Erişilebilirlik

Odak halkası her zaman görünür, kontrast WCAG AA, tüm ikon butonlarında `aria-label`, canlı event sayacı `aria-live="polite"`.
