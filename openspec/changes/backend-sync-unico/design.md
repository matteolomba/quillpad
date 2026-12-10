# Design

## Context

Quillpad persistente su Room v9 con 7 entità. La sync WebDAV è file-shaped: un `<titolo>.md` per nota, `syncId` random a 8 hex nel frontmatter, mapping locale↔remoto in `cloud_ids` (ETag in `extras`, URL in `storageUri`), motore `SynchronizeNotes` che confronta `modifiedDate` con l'mtime remoto e usa hash SHA-256 titolo+contenuto per rilevare conflitti veri, con snapshot `NoteVersion` locale e dialogo KEEP_LOCAL/KEEP_REMOTE. Solo titolo/contenuto/taskList viaggiano: reminder, tag e allegati non sono sincronizzati, i flag di una nota importata si perdono, `creationDate` nasce «ora» sul device che importa.

Il backend `sync-hub` (change gemella nel repo `sync-hub`) offre documenti revisionati per `(app, type, id)`, delta `changes?since=<seq>`, tombstone e blob sha256. Questa change aggancia quel contratto riusando il più possibile motore e UI esistenti.

## Goals / Non-Goals

**Goals:**

- Il 100% dei dati utente sincronizzabile viaggia su sync-hub: note complete di tutti i campi, reminder, tag e collegamenti, notebook, allegati come blob, impostazioni senza segreti.
- Conflitti espliciti via `409` del server, risolti con l'infrastruttura già presente (snapshot `NoteVersion`, dialogo di risoluzione) invece dell'mtime.
- Nessuna perdita dati al primo sync né nei conflitti: snapshot locale prima di ogni overwrite remoto, file allegato locale intatto finché il blob remoto non è scaricato e verificato.
- Sopravvivenza al kill dell'app: outbox persistente per le scritture, cursore delta salvato, resume senza full sync.

**Non-Goals:**

- Rimozione di WebDAV o degli altri provider: per questa change sync-hub è un provider in più, selezionato dalle impostazioni.
- Cifratura end-to-end: il server conserva i payload in chiaro dietro TLS (decisione presa in `sync-hub`).
- Merge per-campo del contenuto nota: il documento è l'unità di risoluzione, come oggi.
- Sync delle credenziali: URL e token del provider non entrano mai nel documento `settings` (regola già valida per l'export esistente).

## Decisions

- **Nuovo backend dietro `ISyncBackend`, non un fork del motore**: `SyncHubBackend` implementa le sei operazioni esistenti mappando le note su documenti `type=note` il cui `payload` (JSON, `schemaVersion` 1) contiene tutti i campi. Il DTO `SyncNote` resta il confine col motore `SynchronizeNotes`; i campi extra viaggiano nel campo `extra` come JSON, stesso trucco già usato per ETag e mapping. Alternativa scartata: un secondo motore parallelo row-level (più codice, doppia manutenzione dei conflitti).
- **Identità nuova per entità senza `syncId`**: migrazione Room v10 che aggiunge `uid` UUID univoco a note, reminder, tag e notebook, più `modifiedAt` e `deletedAt` dove mancano; backfill con UUID casuali per le righe esistenti. Il `syncId` a 32 bit resta per WebDAV e non è la chiave hub. Notebook smette di essere appaiato per nome normalizzato: l'`uid` è la chiave, il nome è un campo del payload.
- **Outbox persistente dedicata al provider hub**: tabella `sync_outbox` (type, uid, operazione, hash payload, timestamp) alimentata dagli stessi hook del repository che oggi alimentano la coda in memoria; il drain avviene in `syncNotes()` e dopo ogni mutazione locale, con retry/backoff esistente. La coda in memoria resta per gli altri provider.
- **Revisioni in `cloud_ids.extras`**: come oggi per l'ETag, la conferma server (`rev`, `seq`) si salva nel mapping del provider `SYNC_HUB`; il cursore delta vive nelle preferenze cifrate accanto alle credenziali.
- **Conflitto `409` → flusso esistente**: snapshot `NoteVersion` + dialogo utente già implementati. KEEP_LOCAL forza il `PUT` con la revision corrente del server; KEEP_REMOTE applica il documento remoto. Per reminder/tag/notebook (modifiche concorrenti rare e piccole) la risoluzione è KEEP_LOCAL con registrazione nel log di sync: compromesso dichiarato, il payload soccombente resta recuperabile solo finché nessuno forza.
- **Allegati prima del documento**: in push si calcolano gli sha256 dei file (streaming, mai in memoria), si caricca ogni blob mancante con `HEAD` preventivo, poi si scrive il documento con i riferimenti. In pull si scaricano i blob mancanti in un percorso temporaneo, si verifica lo sha256 e solo allora si sostituisce il file locale; un fallimento lascia la nota applicata con allegato «in attesa» e il download riparte al sync successivo.
- **Impostazioni come documento, pull prima del push**: all'avvio della sync si applica il documento `settings` remoto (chiavi assenti localmente o più vecchie per `modifiedAt` del payload), poi si pubblica l'export locale se diverso. URL/token/password non sono mai nell'export (già garantito da `SyncSettingsIo`).

## Contratto payload (schemaVersion 1)

Documento `note`: `{uid, title, content, isList, taskList[{id,content,isDone}], isArchived, isPinned, isHidden, isMarkdownEnabled, isCompactPreview, screenAlwaysOn, color, creationDate, modifiedDate, isDeleted, deletionDate, notebookUid, attachments[{sha256,fileName,type,description,size}]}`.
Documento `reminder`: `{uid, noteUid, name, date, modifiedAt}`. Documento `tag`: `{uid, name, modifiedAt}`. Documento `note_tag`: `{noteUid, tagUid}` con id composto `noteUid:tagUid`. Documento `notebook`: `{uid, name, modifiedAt, deletedAt}`. Documento `settings`: mappa chiave→valore dell'export esistente.

In pull il delta si applica in ordine di `seq`; le tombstone diventano soft-delete locali o cancellazione definita a seconda del tipo, mai prima di aver salvato lo snapshot quando la nota locale differisce.

## Risks

- La migrazione v10 tocca tutte le tabelle utente: un backfill errato duplicherebbe le note al primo sync hub. Mitigazione: test di migrazione con fixture v9 reale e primo sync hub dietro creazione mapping esplicita, mai deduzione per titolo.
- Conflitti KEEP_LOCAL silenziosi su reminder/tag: una modifica concorrente remota può andare persa. Mitigazione dichiarata nel design; il rischio è accettato perché le modifiche concorrenti a reminder/tag da due device sono rare e il contenuto nota (il dato critico) usa il dialogo.
- Allegati grandi su rete mobile: upload multipli al primo sync. Mitigazione: `HEAD` prima di ogni blob (niente ricaricamenti), timeout da preferenza esistente, rispetto del gating rete/pausa già presente in `BackendProvider`.
