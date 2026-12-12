Vincoli globali, validi per ogni fetta:

- Fork quillpad, solo Note (niente Task/Abitudini/Vault nuovi); Android-first; nessun cambio a `NoteRepository`, backend, DB, protocollo SyncHub o formato file
- UI solo Compose in `ui/compose/`; i fragment XML restano finché la schermata corrispondente non è migrata (cutover per schermata, mai big-bang)
- Verifica per fetta: `compileDebugKotlin` + test della schermata; a fine fetta suite unit verde, APK debug e smoke WebDAV reale
- Nomi file e `SyncId` invariati; una sola dock/navigazione SPA in `MainActivity`

## 1. Shell Compose e tema (MainActivity + dock)

- [ ] 1.1 Convertire `MainActivity` a host Compose con `QuillpadTheme` Miele e navigazione Compose minima (lista note vuota ma navigabile); i fragment XML restano come rotte fallback; verifica: `:app:compileDebugKotlin`
- [ ] 1.2 Dock/navigazione SPA unica in Compose (Note, Taccuini, Tag, Nuova, drawer ridotto senza duplicati); verifica: compilazione + controllo manuale via build debug
- [ ] 1.3 Rimuovere dal layout activity il vecchio `layout_dock_nav` XML una volta che la dock Compose è live; verifica: nessuna duplicazione in `activity_main.xml`

## 2. Lista note in Compose

- [ ] 2.1 Schermata lista (grid/lista, schede, ricerca/ordinamento) su `MainViewModel`/`AbstractNotesViewModel`; selezione multipla e azioni esistenti; verifica: test unit + `:app:testDebugUnitTest`
- [ ] 2.2 Sezioni taccuini/tag/archivio/cestino in Compose; verifica: navigazione tra sezioni senza freccia indietro sulle pagine principali

## 3. Editor note in Compose

- [ ] 3.1 Editor titolo/contenuto/task list su `EditorViewModel` e `NoteEditSerializer`; stato sync in fondo, conflitti risolvibili; verifica: test `NoteEditSerializerTest` + suite
- [ ] 3.2 Allegati essenziali (foto/file/audio) senza perdere i contratti attuali; verifica: compilazione + smoke manuale su build debug

## 4. Impostazioni e sync in Compose

- [ ] 4.1 Impostazioni a card su `SettingsViewModel`; verifica: preferenze lette/scritte identiche a oggi
- [ ] 4.2 Sezione sync embedded in Compose (provider sperimentali marcati, SSID lista, endpoint casa/fuori, verifica animata) su VM sync esistenti; verifica: smoke WebDAV reale + suite

## 5. Chiusura

- [ ] 5.1 Rimozione dei fragment/layout XML sostituiti e dei dialoghi dedicati; verifica: `grep` riferimenti residui = 0
- [ ] 5.2 Suite completa, build debug+release, CI fork-ci con artifact separati e firma persistente; verifica: run CI verde e `apksigner` SHA-256 uguale al keystore
