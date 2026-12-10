# Flussi

## Sync (provider in `data/sync/`)

- **Trigger**: avvio app e `SyncWorker` periodico → `NoteRepositoryImpl.syncNotes()` → backend selezionato in `BackendProvider` (Nextcloud, File storage, WebDAV, SMB, Sync Hub).
- **Preconditions**: provider configurato nelle impostazioni sync, rete coerente con `SyncMode`/SSID consentite, account o endpoint raggiungibile.
- **Steps**: il motore confronta note locali e remote (mapping o titolo al primo sync), applica create/update/delete, poi risolve i taccuini. Conflitti veri: snapshot `NoteVersion` locale e scelta dell'utente.
- **Sync Hub**: documenti JSON completi per nota (tutti i campi) su API `/v1/quillpad/...` del backend personale `sync-hub`, con revisioni server e 409 espliciti; reminder, tag e taccuini viaggiano come documenti propri (`HubExtrasSync`), gli allegati come blob sha256, le impostazioni come documento versionato senza segreti. Coda `sync_outbox` persistente per le scritture da inviare (sopravvive al kill). Migrazione Room 9→10 con `uid` UUID per nota/reminder/tag/taccuino.
- **Errors**: backend non disponibile → messaggio in vista e sync rimandata; upload/download allegato fallito → file locale intatto, retry al sync successivo.
- **Test**: unit test dei backend contro server finti (`data/sync/**`), migrazioni, `ProcessRestartRecoveryTest`.
