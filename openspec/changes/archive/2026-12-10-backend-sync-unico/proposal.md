# Proposal

## Why

Quillpad oggi sincronizza con WebDAV un solo file Markdown per nota: `syncId` a 32 bit, metadati persi in importazione (colore, archiviata, data di creazione), e reminder, tag, notebook e allegati non viaggiano affatto. Il backend unico `sync-hub` raccoglie tutti i dati dell'app con revisioni server e delta: questo fork lo implementa come nuovo provider di sync al 100% dei dati, senza perdere il motore di conflitto e versioning già presente.

## What Changes

- Nuovo backend `SyncHubBackend` che implementa `ISyncBackend` parlando con l'API `/v1/quillpad/...` di sync-hub: documenti JSON per nota con tutti i campi (titolo, contenuto, task list, flag, colore, date, notebook, cestino), revisioni server con `409` espliciti al posto del confronto mtime.
- Migrazione Room v9→v10: `uid` UUID, `modifiedAt` e `deletedAt` su reminder, tag e notebook (notebook oggi identificato solo per nome), `uid` anche sulle note; tabella `sync_outbox` persistente per le scritture da inviare (la coda attuale è in memoria e si perde al kill).
- Reminder, tag (con collegamenti nota↔tag) e notebook diventano documenti sincronizzati propri; gli allegati viaggiano come blob sha256 caricati prima del documento nota e scaricati al pull, senza mai cancellare i file locali se un download fallisce.
- Impostazioni sincronizzate come documento `settings` ottenuto dall'export esistente (mai password o token), con cursore delta persistente e rientro da snapshot su `410`.
- UI di configurazione dedicata (URL base, token device, etichetta) speculare a quella WebDAV, credenziali solo in preferenze cifrate; le note `isLocalOnly` restano escluse per scelta dell'utente.
- WebDAV resta disponibile come provider alternativo; questa change non rimuove codice esistente.

## Capabilities

### New Capabilities

- `sync-hub-client`: il client Quillpad per sync-hub, dai documenti nota completi ai blob allegati, fino a cursore delta, conflitti e migrazione del primo sync.

### Modified Capabilities

- Nessuna spec esistente di sync in `openspec/specs/` (solo m3-*): nessuna modifica a capability già specificate.

## Impact

- Codice: `sync/` (nuovo backend, config, provider), `data/model` e migrazioni Room, `data/repo` (hook outbox), `preferences` (nuovo `CloudService.SYNC_HUB` e chiavi cifrate), UI impostazioni sync.
- Dipendenza runtime: un'istanza `sync-hub` raggiungibile in HTTPS con un token device con scope `quillpad`.
- Test: unit test del backend contro server finto, idempotenza e restart, migrazione Room 9→10 con dati esistenti preservati.
