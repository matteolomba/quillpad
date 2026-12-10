# sync-hub-client Specification

## Purpose
Il client Quillpad per il backend unico sync-hub: tutte le note e i loro dati collegati (reminder, tag, notebook, allegati, impostazioni) viaggiano come documenti revisionati verso un solo server personale, con conflitti espliciti, sopravvivenza al kill e nessun dato perso al primo sync.

## Requirements

### Requirement: Configurazione del provider sync-hub

Il sistema SHALL offrire `sync-hub` come valore di `CloudService` selezionabile nelle impostazioni di sync, con URL base, token device ed etichetta salvati solo nelle preferenze cifrate esistenti. Un test di connessione SHALL verificare `GET /healthz` e una lettura delta autenticata prima di salvare, e SHALL mostrare un errore azionabile per rete, TLS e token rifiutato. Cambiare URL o utente SHALL invalidare i mapping del provider come già avviene per WebDAV.

#### Scenario: Configurazione valida

- **WHEN** l'utente inserisce URL e token di un'istanza sync-hub raggiungibile e avvia il test
- **THEN** il test riesce, la configurazione viene salvata e la prima sync parte senza richiedere altro

#### Scenario: Token rifiutato

- **WHEN** il server risponde `401` al test di connessione
- **THEN** la schermata dichiara che il token non è valido e nessuna configurazione viene salvata

### Requirement: Migrazione schema con identità stabili

La migrazione Room v9→v10 SHALL aggiungere `uid` UUID, `modifiedAt` e `deletedAt` a note, reminder, tag e notebook, con backfill casuale per le righe esistenti e conservazione di tutti i dati attuali. Ogni entità sincronizzata SHALL avere identità stabile cross-device: il nuovo `uid`, mai il titolo del file né l'id autoincrementale locale. Le note con `isLocalOnly` SHALL restare escluse dalla sync hub come da ogni altra.

#### Scenario: Upgrade con app già in uso

- **WHEN** l'app aggiornata si apre su un database v9 popolato
- **THEN** note, reminder, tag, notebook e allegati locali sono intatti e ciascuno ha un `uid` stabile

#### Scenario: Nota solo locale

- **WHEN** una nota ha `isLocalOnly=true`
- **THEN** nessun documento hub viene creato per essa e il pull remoto non la sovrascrive mai

### Requirement: Documenti nota completi con conflitti espliciti

Ogni nota SHALL viaggiare come documento `type=note` con payload completo (titolo, contenuto, task list, flag, colore, date, cestino, notebook per `uid`, allegati per sha256). Il client SHALL inviare `baseRevision` e, su `409`, SHALL salvare uno snapshot `NoteVersion` e proporre KEEP_LOCAL/KEEP_REMOTE, senza sovrascrizioni silenziose. La revision confermata SHALL finire nel mapping del provider.

#### Scenario: Nota nuova su due device

- **WHEN** una nota viene creata sul primo device e sincronizzata, poi il secondo device sincronizza
- **THEN** il secondo device mostra la nota con tutti i campi originali, data di creazione inclusa

#### Scenario: Modifiche concorrenti alla stessa nota

- **WHEN** due device modificano la stessa nota partendo dalla stessa revision
- **THEN** la seconda scrittura riceve `409`, lo snapshot locale viene salvato e l'utente sceglie quale versione tenere

### Requirement: Reminder, tag, notebook e impostazioni sincronizzati

Reminder, tag con i loro collegamenti alle note, notebook e impostazioni SHALL essere documenti hub propri (`reminder`, `tag`, `note_tag`, `notebook`, `settings`), applicati in pull nell'ordine del delta. Le impostazioni SHALL derivare dall'export esistente senza mai includere password, token o URL del provider. Una cancellazione SHALL propagarsi come tombstone del server e diventare soft-delete locale o rimozione definita a seconda del tipo.

#### Scenario: Reminder e tag su un altro device

- **WHEN** una nota ha reminder e tag e viene sincronizzata
- **THEN** sul secondo device la stessa nota mostra reminder e tag collegati, senza duplicati

#### Scenario: Notebook rinominato

- **WHEN** un notebook viene rinominato su un device e sincronizzato
- **THEN** l'altro device aggiorna quel notebook per `uid`, anche se le note contenevano il nome vecchio

### Requirement: Allegati come blob verificati

Prima di scrivere un documento nota il client SHALL caricare su sync-hub ogni allegato il cui sha256 non è già presente sul server (`HEAD` preventivo). In pull SHALL scaricare i blob mancanti, verificarne lo sha256 e solo allora sostituire i file locali corrispondenti. Un download fallito SHALL lasciare intatto il file locale precedente, marcare l'allegato come in attesa e ritentare alla sync successiva, senza bloccare l'applicazione del documento nota.

#### Scenario: Allegato arriva sull'altro device

- **WHEN** una nota con un allegato viene sincronizzata e un secondo device fa pull
- **THEN** il file allegato è presente e leggibile sulla nota del secondo device, con byte identici

#### Scenario: Download interrotto

- **WHEN** il download di un blob si interrompe a metà
- **THEN** il file locale precedente resta intatto, l'allegato risulta in attesa e viene ritentato al prossimo sync

### Requirement: Outbox persistente, cursore delta e rientro da 410

Ogni mutazione hub SHALL essere registrata in `sync_outbox` prima del ritorno al chiamante: un kill non perde scritture. Il client SHALL conservare il cursore `seq` e scaricare solo i delta successivi; su `410` SHALL ripartire dallo snapshot senza cancellare dati locali non caricati. Al primo sync le note esistenti SHALL diventare documenti nuovi, mai dedotte per titolo né toccando i file WebDAV.

#### Scenario: Kill durante l'upload

- **WHEN** l'app viene uccisa mentre una scrittura è in coda
- **THEN** alla riapertura la scrittura viene inviata una sola volta, grazie alla riga outbox e alla chiave di idempotenza

#### Scenario: Primo sync con note esistenti

- **WHEN** l'utente collega sync-hub a un'app con note, reminder e allegati già presenti
- **THEN** tutto viene caricato sul backend come documenti nuovi e nessuna nota viene duplicata o persa

### Requirement: Verifica nel fork

Il fork SHALL includere test unitari del backend contro un server HTTP finto (happy path, 409, 410, errori di rete tipizzati), test di migrazione Room 9→10 su fixture reale, e test di idempotenza/restart della coda outbox. `docs/FLOWS.md` SHALL descrivere il flusso sync-hub e il `CHANGELOG.md` SHALL registrare la novità per l'utente.

#### Scenario: Suite del modulo sync verde

- **WHEN** si eseguono i test unitari del modulo sync del fork
- **THEN** backend, migrazione e outbox risultano verdi senza server reale
