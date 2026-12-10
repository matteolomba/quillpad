# Tasks

Vincoli globali, validi per ogni fetta:

- Lingua: codice e commenti in inglese; stringhe UI in italiano tramite le risorse esistenti. Nessun segreto in log o `toString` (pattern già usato da `WebDavConfig`).
- Contratto del server: change `backend-sync-unico` nel repo `sync-hub` (API `/v1/quillpad/...`); i payload seguono `schemaVersion` 1 definito nel design sopra.
- Timeout espliciti su ogni chiamata HTTP (valore dalle preferenze sync esistenti), retry con backoff solo su operazioni idempotenti tramite `Idempotency-Key`.
- Verifica del modulo: `./gradlew :app:testDebugUnitTest --tests "*SyncHub*"` per le fette, suite unitaria completa prima del merge. Questo fork è sul branch `webdav-support`: lavorare lì senza toccare il comportamento dei provider esistenti.

## 1. Schema Room e identità

- [ ] 1.1 Migrazione Room 9→10: `uid`, `modifiedAt`, `deletedAt` su note/reminder/tag/notebook con backfill UUID e test di migrazione su fixture v9 reale; verifica: test migrazione verde e dati della fixture intatti dopo l'upgrade
- [ ] 1.2 Tabella `sync_outbox` (type, uid, operazione, hash payload, timestamp) con DAO di inserimento, lettura ordinata e rimozione su conferma server; verifica: unit test del DAO con inserimento, drain simulato e rimozione

## 2. Client HTTP e backend note

- [ ] 2.1 `SyncHubConfig` da preferenze cifrate (URL base, token, etichetta, cursore) e provider HTTP con timeout tipizzati sul pattern di `WebDavClientProvider`; verifica: test di costruzione config e redazione del token in `toString`
- [ ] 2.2 `SyncHubBackend : ISyncBackend`: documenti `note` con payload completo in `extra`, revisioni in `cloud_ids.extras`, `409` mappato sullo snapshot/conflitto esistente; verifica: test contro server finto per create/update/delete e conflitto 409

## 3. Push con outbox e conflitti

- [ ] 3.1 Hook nel repository (`insert/update/moveToBin/restore/delete`) che accodano in `sync_outbox` le operazioni hub e drenano la coda con chiave di idempotenza stabile per riga; verifica: test di restart simulato, la scrittura accodata viene inviata una sola volta dopo il riavvio
- [ ] 3.2 Risoluzione `409` per le note: snapshot `NoteVersion`, dialogo KEEP_LOCAL (forza con revision corrente) / KEEP_REMOTE, registro di sync per gli esiti; verifica: test del percorso di conflitto con server finto che risponde 409

## 4. Pull delta e tombstone

- [ ] 4.1 Lettura `changes?since=<cursor>` paginata, applicazione in ordine `seq` di create/update/delete, salvataggio del cursore solo a batch applicato; verifica: test con delta misto e tombstone che diventa soft-delete/rimozione corretta
- [ ] 4.2 Rientro da `410`: sostituzione dei mapping dallo snapshot senza cancellare le righe outbox mai inviate e mai toccare le note `isLocalOnly`; verifica: test di snapshot con outbox piena e nota locale-only presente

## 5. Entità extra e impostazioni

- [ ] 5.1 Documenti `reminder`, `tag`, `note_tag`, `notebook` in push e pull, notebook risolto per `uid` mai per nome; verifica: test round-trip nota con reminder/tag/notebook su server finto, nessun duplicato al secondo pull
- [ ] 5.2 Documento `settings` da `SyncSettingsIo.export` (mai password/token/URL): pull a inizio sync, push se hash diverso; verifica: test che il payload non contiene chiavi segrete e che le chiavi locali correnti sopravvivono al pull

## 6. Blob allegati

- [ ] 6.1 Push: sha256 in streaming dei file allegato, `HEAD` preventivo, upload dei soli blob mancanti prima del `PUT` nota; verifica: test con server finto, secondo push della stessa nota senza ricaricare blob già presenti
- [ ] 6.2 Pull: download in file temporaneo, verifica sha256, sostituzione atomica del file locale; su errore allegato in attesa e retry alla sync successiva; verifica: test di download corrotto/fallito con file locale precedente intatto

## 7. UI e primo sync

- [ ] 7.1 Valore `CloudService.SYNC_HUB`, schermata di configurazione speculare a WebDAV (URL, token, etichetta, test di connessione con errori azionabili, invalidazione mapping su cambio URL/utente); verifica: test del ViewModel su URL/token invalidi e salvataggio su successo
- [ ] 7.2 Primo sync hub: caricamento di note/reminder/tag/notebook/allegati esistenti come documenti nuovi, senza deduzione per titolo e senza modificare file o mapping WebDAV; verifica: test con database popolato, numero documenti creati atteso e nessun duplicato al secondo sync

## 8. Verifica e documentazione

- [ ] 8.1 Suite unitaria del fork sulle parti toccate (backend, migrazione, outbox, ViewModel) più build debug compilata; verifica: `./gradlew :app:testDebugUnitTest :app:assembleDebug` verdi
- [ ] 8.2 Aggiornare `docs/FLOWS.md` (flusso sync-hub) e `CHANGELOG.md`; verifica: rilettura dei due documenti contro il comportamento implementato, nessun riferimento a comportamenti non presenti
