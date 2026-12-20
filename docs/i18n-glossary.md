# Lab terminology · Laboratuvar terimleri

Keep code identifiers and event names such as `@Version`, `PostUpdate`, and `TX_ROLLBACK` unchanged in both languages.

| English | Türkçe | Meaning |
| --- | --- | --- |
| Persistence context | Persistence context (kalıcılık bağlamı) | Scope in which JPA tracks managed entities. |
| Managed entity | Managed entity (yönetilen entity) | Entity whose state is tracked by the persistence context. |
| Dirty checking | Dirty checking (değişiklik tespiti) | Detection of changes to managed entity state. |
| Flush | Flush (değişiklikleri veritabanına gönderme) | Synchronizes pending persistence changes with the database inside the transaction. |
| Write-behind | Write-behind (ertelenmiş yazma) | Queues writes until flush when the operation allows it. |
| Commit / rollback | Commit / rollback (onaylama / geri alma) | Finalizes or discards transaction changes. |
| Optimistic locking | Optimistic locking (iyimser kilitleme) | Uses a version check to detect concurrent changes. |
| Lost update | Lost update (kayıp güncelleme) | An update that overwrites another writer’s change. |
| Unique constraint | Unique constraint (benzersizlik kısıtı) | Database rule that prevents duplicates. |
| Authentication / authorization | Kimlik doğrulama / yetkilendirme | Establishes identity and checks permissions, respectively. |
| Allowlist | Allowlist (izin listesi) | Explicit set of allowed inputs. |
| Trace | Trace (yürütme izi) | Recorded events for a request. |
