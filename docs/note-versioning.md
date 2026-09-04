# Versioni locali delle note + note di sicurezza sync

## Stato attuale (implementato)

- Prima che la sync sovrascriva (`NoteAction.Update`) o cestini (`NoteAction.Delete`)
  una nota locale, `NoteRepositoryImpl.snapshotVersion()` archivia titolo + contenuto
  in `note_versions` con `origin` = `LOCAL_UPDATE` / `LOCAL_DELETE`.
- Cap di 5 snapshot per nota (`NoteVersion.MAX_PER_NOTE`), prune a ogni insert.
- Lo snapshot non fa mai fallire la sync (try/catch con solo warning in log).
- Il dialog di stato sync della nota mostra il conteggio (`countByNote`).
- Il DAO espone già `listByNote(noteId, limit)` per la futura UI di ripristino.

## Piano versioni (prossima sessione)

1. Lista versioni nel `NoteSyncDialog` (titolo, data, origine) via `listByNote`.
2. Anteprima contenuto + ripristino (sovrascrive la nota locale, marca pending sync).
3. Pulizia a cascata: `deleteByNoteId` quando la nota viene eliminata definitivamente.
4. Decidere retention oltre il cap (es. max 30 giorni) e export nelle impostazioni.

## Audit sicurezza sync (2026-09-04, verificato sul codice)

| Area | Esito |
|---|---|
| Parsing PROPFIND XXE | Fix: `DocumentBuilderFactory` con `disallow-doctype-decl`, entità esterne off, XInclude off. Test: `WebDavSecurityTest` (DOCTYPE rifiutato, XML valido parsato). |
| Credential leak via href assoluti | Fix: `resolveHref` accetta href assoluti solo same-origin (protocollo/host/porta); gli altri vengono ripiegati sotto la collection. Test dedicato. |
| Traversal via titolo nota | Fix: filename WebDAV/SMB con `/ \ ..` neutralizzati; SMB già sanificava `:*?"<>|`. |
| Auth SMB mai eseguita | Fix: `withShare` chiamava `connect` ma mai `connection.authenticate(ac)` — `session` restava null e ogni operazione falliva. Ora autentica, poi azzera il char[] password. |
| Segreti in memoria/log | `WebDavConfig`/`SmbConfig.toString()` con password `[REDACTED]`; password SMB usata come `CharArray` azzerato dopo l'auth; credenziali lette da `getEncryptedString`. |
| TLS | Default system trust; trust-all e fingerprint solo su scelta esplicita (`WebDavTrustMode`); `HttpLoggingInterceptor` senza body (verificato in `WebDavClientProvider`). |
| Conflitti (412 overwrite) | Comportamento noto: last-writer-wins con warning in log. Mitigato dagli snapshot; UI conflitti pianificata (prossima sessione). |
