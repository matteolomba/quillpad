## Why

La GUI attuale è Views/XML con 39 layout e fragment accoppiati (editor 1338 righe): navigazione incoerente già corretta in superficie, ma fragile da mantenere. I dati sono già esposti come Flow da `NoteRepository`, `MainViewModel`, `EditorViewModel`, `SettingsViewModel`, quindi la presentazione è sostituibile senza riscrivere dati o sync. Ora: rifare la GUI in Compose dentro il fork quillpad, Android-first. Scope scelto: solo Note + rifacimento GUI + SyncHub completo riusato, niente Task/Abitudini/Vault nuovi.

## What Changes

- Shell Compose per MainActivity: Material 3, dock/navigazione SPA unica, tema unificato con CollapseToolbar sostituita da top bar Compose.
- Lista note in Compose (grid/lista, schede, selezione, ordinamento, ricerca) sui Flow esistenti; taccuini/tag/archivio/cestino come sezioni della stessa shell.
- Editor Compose (titolo, contenuto, task list, allegati essenziali, stato sync in fondo, conflitti) sopra `EditorViewModel` esistente e serializzatore già corretto.
- Impostazioni e Sync in Compose (sezioni a card, provider sperimentale marcati, SSID lista, endpoint casa/fuori, verifica connessione animata), sopra `SettingsViewModel` e VM sync esistenti.
- Riusa invariato: `NoteRepository`, `BackendProvider`, `ISyncBackend`, tutti i backend (Nextcloud, File, WebDAV, SMB, SyncHub), DB Room + migrazioni, `SyncId` nel frontmatter, keystore CI.
- Restano fuori: nessuna nuova feature funzionale (Task/Abitudini/Vault non sono inclusi), nessuna app web, nessun cambio a protocollo SyncHub o formato file.

## Acceptance Criteria

- [ ] `assembleDebug` verde e avvio Compose senza crash, con commit su `feat/compose-gui-notes`
- [ ] Lista note mostra le note reali da `NoteRepository.getNonDeletedOrArchived`, con selezione e apertura editor funzionanti
- [ ] Editor salva titolo/contenuto senza perdere testo rapido, con stato sync in fondo alla pagina e conflitti risolvibili come oggi
- [ ] Impostazioni mostra e modifica le stesse preferenze di oggi; la sezione sync embedded è visibile senza pagina separata né ingressi duplicati
- [ ] Dock sempre coerente (una sola evidenziazione) e back gerarchico solo per editor/ricerca, drawer per le pagine principali
- [ ] Sync: unit test verdi più smoke WebDAV reale (round-trip nota, rinomina, collisione titolo)
- [ ] CI fork-ci verde con artifact separati debug/release; release firmata con chiave persistente installabile come aggiornamento
