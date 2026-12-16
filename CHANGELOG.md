# Changelog

Tutte le modifiche notevoli a questo progetto sono documentate qui.

Formato basato su [Keep a Changelog](https://keepachangelog.com/it/1.0.0/),
versionamento [Semantic Versioning](https://semver.org/lang/it/).

## [Unreleased]

### Added
- GUI rifatta in Compose sul fork quillpad (change `compose-gui-notes`, ramo `feat/compose-gui-notes`): dock/navigation bar unica dell'app in Compose in `MainActivity` (drawer, back handler e sheet crea invariati, transizione `editor_create` conservata); lista note in Compose su `MainViewModel`/`AbstractNotesViewModel` con schede, task, tag, allegati e selezione che guida la stessa toolbar XML esistente; corpo dell'editor in Compose (titolo senza trim sul contenuto, task list, allegati, data, tag, stato sync in fondo) sopra `EditorViewModel` e `NoteEditSerializer`, toolbar/FAB/dialoghi markdown invariati; corpo di Impostazioni e sezione sync embedded in Compose sopra gli stessi ViewModel e gli stessi dialoghi (provider sperimentali marcati, SSID in lista, endpoint casa/fuori, verifica connessione). Dati, DB, backend (Nextcloud, File, WebDAV, SMB, Sync Hub), formato file e `SyncId` invariati. Archivio, Cestino e Ricerca restano XML finché non migrano anch'essi
- Navigazione SPA: tutte le pagine aperte da dock o drawer (Taccuini, Tag, Impostazioni, Informazioni inclusi) sono di primo livello, quindi l'app bar mostra il menu del drawer invece della freccia indietro; il tasto indietro su una pagina principale apre il drawer (sulla home esce)
- Le impostazioni di sincronizzazione tornano dentro la pagina Impostazioni come sezione (`SyncSettingsFragment` in `fragment_sync_section.xml`): rimossi la pagina separata, la riga dedicata e il bottone sync nell'header del drawer
- Navigazione unica: la dock (`layout_dock_nav.xml`) è ospitata da `MainActivity` e resta visibile su Note, taccuino, Taccuini, Tag, Archivio e Cestino, aggiornando la voce attiva a ogni cambio pagina; nascosta solo in editor, ricerca e selezione multipla. Il drawer contiene solo ciò che la dock non copre (Archivio, Cestino, singoli taccuini, Impostazioni, Informazioni)
- Nuova opzione "Etichette nella barra di navigazione" (`DockLabels`): nasconde le etichette lasciando le icone centrate
- L'azione Nuova della dock è ora unica in `MainActivity` e mantiene il contesto del taccuino corrente

### Fixed
- Cambio pagina dalla dock/drawer: `navigateTopLevel` con `popUpTo` e `singleTop`, niente back stack accumulato
- WebDAV e SMB marcati "sperimentale" nella scelta provider e con avviso nella pagina sync (funzionamento invariato); Sync Hub indicato come backend consigliato
- Chiusura spec: change `backend-sync-unico` verificata (16/16 task, test hub e migration verdi) e archiviata, spec `sync-hub-client` promossa nelle principali. Corrette tre derive tra spec M3 e codice: label dock (spec diceva 10px, codice 12sp via `ds_label_dock`), scala shape (spec diceva sheet 32/input 16, codice usa i token `ds_dimens`: dock 32dp, dialoghi 28dp, card 20dp, input 4dp), rimozione `BottomAppBar` (il menu `main_bottom.xml` non esiste più). Nessuna change attiva residua. Le 31 stringhe morte sono rimosse anche da tutte le traduzioni (210 occorrenze), altrimenti `lintVitalRelease` le rifiutava come `ExtraTranslation`
- Provider di sincronizzazione Sync Hub (`CloudService.SYNC_HUB`): backend personale unico (`sync-hub`) con documenti versionati per nota, reminder, tag, taccuini, allegati (blob) e impostazioni; token per dispositivo, conflitti espliciti con snapshot locale, migrazione database v10 con identità stabili (uid) e coda outbox persistente
- Sincronizzazione in pagina dedicata a card (`SyncSettingsFragment` + `fragment_sync_settings`): Servizio, Rete e pausa, Opzioni e backup, card per provider con titoli; Impostazioni resta una riga con riepilogo
- Design system documentato (`ui.ds.Ds` + `DockNavHelper`, `ds_dimens`): curvature uniche pill/20/28 senza glow, righe 60dp con tile 40dp, colori solo da ruoli M3, icone lock/shield/check outlined 1.8
- Impostazioni con sezione sync collassabile (riepilogo provider) contro pagina infinita; label dock 12sp via token `ds_label_dock`; titolo "Connessione fallita" nel dialog verify
- Reti Wi-Fi come lista: aggiungi manuale, aggiungi rete attuale, elimina per riga; sezione visibile solo con provider di rete attivo
- Endpoint casa/fuori in un unico dialog con toggle "URL diverso fuori casa": una riga URL WebDAV e una SMB, detection host solo col toggle; icone password=lock e certificati=shield
- Pausa sync solo con provider attivo (nascosta con sync disabilitato); header drawer `text_view_brand` e menu drawer senza duplicati Note/Taccuini/Tag; stato sync in fondo alla nota
- Set icone outlined 1.8 coerente (31 drawable) e label accessibili nel dock
- Card nota 20dp, righe impostazioni 60px con tile, dialoghi M3 28dp e grab negli sheet
- Dock di navigazione compatto con vetro leggero (Note, Taccuini, Tag, Nuova integrata); le 5 azioni di creazione in sheet
- Font Jakarta in bundle per titoli e corpo (display in Jakarta Bold), fallback Roboto (+12KB APK debug)
- Token Miele (miele/espresso/cream) chiaro/scuro, shape M3 unificati e nuovo schema colore Miele di default
- Tema base passato a Material 3 (parent `Theme.Material3.DayNight.NoActionBar`), stessi colori e overlay esistenti — base per token Miele
- Backend WebDAV nativo (`WebDavBackend`) su `ISyncBackend`: `PROPFIND` list, `GET`/`PUT`/`DELETE` file `.md`, ETag + `Last-Modified`, tolleranza conflitti 1 s, `MKCOL` auto
- Configurazione dual-URL (casa/fuori) con rilevamento host locale via `NetworkReachability` (isReachable + TCP 80/443/5006/8080, timeout 1.5 s)
- Modalità certificato WebDAV: `SYSTEM` / `TRUST_ALL` (self-signed) / `PINNED` SHA-256 (hex, `:` o `sha256/<base64>`)
- Backend SMB nativo (`SmbBackend`) via `smbj 0.13.0` + `bouncycastle` (SMB2/3, pure Java): `list`/`openFile` read/write/delete, `lastModified:size` come ETag
- `SmbConfig` con host/share/path/username/password/domain, `effectivePath` e `smbUrl`
- UI sync: sezioni WebDAV e SMB in `SyncSettingsFragment`, dialog per URL/host/share/path/account, `WebDavViewModel` + `SmbViewModel`
- `CloudService.WEBDAV` + `SMB` + `WebDavTrustMode` enum, chiavi `PreferenceRepository` cifrate (`SMB_HOST/SHARE/PATH/...`)
- `WebDavClientProvider` con cache client e `HttpLoggingInterceptor`; `SmbBackend` con `SMBClient` per-operazione e `withShare` helper
- Test: `WebDavBackendTest` + `SmbBackendTest` con CRUD reale su `wsgidav` (8181) e `dperson/samba` (445), `Assume` se server non disponibile, `isReturnDefaultValues=true` per `Log`
- Verifica connessione: righe "Verifica connessione" per WebDAV e SMB con `ValidateWebDav`/`ValidateSmb` su backend fresco (bypassa cache 30 s), esito con Toast + motivo errore esatto
- Timeout SMB limitati (5 s connect / 15 s operazioni): host irraggiungibili falliscono in fretta; supporto `host:port` e campo URL singolo `smb://host/share/percorso`
- Filtro SSID: con modalità Wi-Fi la sync parte solo sugli SSID elencati (vuoto = tutte); lettura best-effort con fail-open senza permesso posizione
- i18n: nuove stringhe in inglese in `values/` + italiano in `values-it/` (prima erano solo in italiano nel default)
- Home/away condiviso (`HomeAway`): anche SMB ha URL casa/fuori + host rilevamento con migrazione dai vecchi host/share/percorso; WebDAV ha riga URL completo; mapping che cambiano rete restano validi
- Verifica connessione per tutti i backend (Nextcloud, File, WebDAV, SMB) con sezioni uniformi campi → test → clear; riga server Nextcloud di nuovo cliccabile
- Verifica permessi WebDAV/SMB: la "Verifica connessione" scrive, rilegge e cancella un file sonda invisibile al sync (`.quillpad-probe-*.probe`) — cartelle in sola lettura segnalate subito con motivo esatto
- Versioni locali: snapshot automatico prima che la sync sovrascriva/cestini una nota (`note_versions`, cap 5/nota, migration 5→6); conteggio nel dialog stato sync
- Rilevamento conflitti veri: `lastSyncedHash`/`lastSyncedAt` per mapping (migration 6→7); remoto+locale modificati → stato CONFLICT senza overwrite, risoluzione Tieni mia / Usa remota / Tieni entrambe dal dialog
- Restore versioni: lista nel dialog nota con anteprima, snapshot del corrente prima del restore, push immediato, cascata su delete definitiva
- Dialog stato sync per-nota dall'editor con retry manuale; indicatore chip nell'editor e riga nel drawer (ok/pending/errore/conflitto)
- Recupero versioni da GUI: voce nel menu cestino → elenco istantanee orfane con anteprima e ripristino come nuova nota (con storia riattaccata); migration 7→8 (`isList`)
- Taccuini su WebDAV/SMB: assegnazioni in `.quillpad-meta.json` (match per nome, creato se manca), merge e potatura a ogni sync, mai fatale
- Taccuini local-first: nomi normalizzati (trim, max 128, mai vuoti); il sync non rimuove mai assegnazioni locali, meta cancellato ricostruito dal locale

### Fixed
- Navigazione: la pagina Tag era raggiungibile solo dal dock, e il drawer non la conteneva (Taccuini sì): da Tag si poteva solo tornare indietro. Aggiunta Tag al drawer, così ogni destinazione di primo livello resta raggiungibile anche dove il dock non è visibile
- Traduzioni ceco e ucraino: le voci plurali "other"/"few"/"many" erano vuote (o senza `%d`), quindi `getQuantityString` restituiva una stringa vuota e il conteggio spariva ("+ item" invece di "+3 item"). Riempiti con il default inglese che conserva il placeholder, senza inventare traduzioni non verificabili
- Rimosse 11 stringhe senza alcun riferimento (147 occorrenze) da tutte le locale, rientrate col merge upstream
- Editor: ogni battuta lanciava una coroutine che rileggeva la nota dal DB e riscriveva l'intera riga senza serializzazione; due battute rapide potevano leggere lo stesso stato e la scrittura più lenta sovrascriveva la più veloce, perdendo caratteri. Ora `NoteEditSerializer` serializza le scritture sulla nota (test con 50 modifiche concorrenti, nessuna persa)
- Editor: il contenuto veniva `trim()`ato a ogni battuta, perdendo spazi finali e righe vuote del markdown; ora è salvato verbatim (il titolo resta trim)
- Navigazione: dock e drawer accumulavano il back stack (Note → Tag → Note lasciava Tag sotto Note, e il tasto indietro dalla home rientrava in Tag). Ora `navigateTopLevel` fa `popUpTo` sulla destinazione iniziale con `singleTop`: una sola pagina sopra la home
- Ultima nota coperta dal dock: il padding della lista era 56dp contro gli 84dp occupati dal dock; ora token `ds_dock_reserved_space`
- Icona sbagliata: "Dimensione carattere" usava `ic_search`, ora `ic_text_size` outlined 1.8
- Mappature contese: se più note locali puntano allo stesso file remoto, la più vecchia lo tiene e le altre vengono trattate come non mappate (file nuovo) invece di combattersi — ripara le installazioni già corrotte
- `ProcessRemoteActions.updateRemote` con mappatura assente non faceva nulla ma tornava successo: la nota non veniva mai spinta e risultava "sincronizzata". Ora crea la nota remota (caso: app chiusa durante il push, o nota creata a backend spento) — questo è il bug di "chiuso e riapro"
- Stato "in sospeso" non più appeso a vita: se un'operazione viene abbandonata (pausa, backend irraggiungibile, backend disattivato) lo stato viene ripulito invece di restare "in attesa" per sempre
- `restoreNotes` passa dalla coda standard (debounce + retry con backoff) invece di chiamare `createNote` direttamente: un errore non lascia più la nota ripristinata senza mappatura per sempre
- Note senza titolo: il nome file era sempre `Untitled.md`, quindi due note vuote si sovrascrivevano e le mappature (chiave = URI remoto) collassavano — la sync entrava in ping-pong e perdeva note. Ora il titolo vuoto genera `Untitled-<id>` univoco e stabile (`SyncFileName`, usato da Storage/WebDAV/SMB) e il decoding lo riporta a vuoto
- Identità stabile della nota: ogni nota ha un id casuale (`syncId`, colonna `notes.syncId`, migration 8→9 con backfill) scritto in frontmatter `quillpad-id:` dentro il file sui backend Storage/WebDAV/SMB. Il nome file resta il titolo leggibile; l'id sopravvive a rinomine e device diversi. Nextcloud non è toccato (l'id è già quello del server)
- Rinomina con file orfano: se il `DELETE` del vecchio file falliva, l'errore veniva ignorato e il file vecchio (stesso `quillpad-id`) veniva reimportato come nota duplicata. Ora il fallimento fa fallire il retry e un file senza mappatura ma con id noto viene riconosciuto come orfano e cancellato invece che duplicato
- Sync all'avvio dell'app: non esisteva (solo resume della lista note, swipe e worker orario). Ora un one-time job unico reconcile a ogni avvio, così un edit spinto poco prima della morte del processo non resta indietro. I push transitori ora ritentano (`Result.retry`) invece di essere scartati
- Titoli identici senza cambiare i nomi: la PUT di una seconda nota omonima sovrascriveva il file dell'altra, distruggendone la copia remota. Ora prima di scrivere i backend controllano il `quillpad-id` del file di destinazione: se appartiene a un'altra nota la scrittura viene rifiutata (`RemoteNameCollisionException`, non retryabile) e l'errore dice di rinominare la nota. Nessun file esistente cambia nome
- SMB: `withShare` non autenticava mai la sessione (`session` restava null) — ora `connection.authenticate(ac)` con password azzerata dopo l'uso
- WebDAV: parser PROPFIND indurito contro XXE (niente DOCTYPE/entità esterne); href assoluti accettati solo same-origin (niente leak Basic-auth); nomi file con `/ \ ..` neutralizzati; stesso guard `..` su SMB
- `RetryPolicy`: `UnknownHostException` ora retryable (DNS transient); `fragment_editor.xml` riavvolto nel `LinearLayout` originale (era rimasto rotto dall'inserimento chip)
- Test sicurezza WebDAV (`WebDavSecurityTest`: XXE rifiutato, XML valido ok, same-origin, href relativi)
- Ripristinati `authenticationHeaders` (Nextcloud) e `authHeaders` (WebDAV) rimossi per errore durante redazione `toString`

### Changed
- `BackendProvider` ora combina `WebDavConfig` + `SmbConfig` via `Quad` + `combine`; `SynchronizeNotes` mappa `WEBDAV`/`SMB` via `storageUri`; `ConnectionManager` considera entrambi come servizi di rete
- `MainActivity` drawer header gestisce `WEBDAV` e `SMB`

## [1.5.13] - 2026-09-01
- Versione upstream
