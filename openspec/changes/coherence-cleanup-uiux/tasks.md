# Tasks

Vincoli globali:

- Nessun cambio a nomi file sync, frontmatter `quillpad-id`, schema DB o chiavi preferenze.
- Codice/commenti in inglese; stringhe UI via risorse EN+IT esistenti.
- Ogni fetta: `./gradlew :app:testDebugUnitTest :app:assembleDebug` verdi prima del commit della fetta successiva.

## 1. Scope ViewModel unico

- [ ] 1.1 `SettingsFragment` e `SyncSettingsFragment`: tutti i ViewModel condivisi con dialoghi passano a `activityViewModel()`; verifica: grep senza `by viewModel()` residui in `ui/settings` e `ui/sync`, compilazione verde
- [ ] 1.2 Test di regressione scope: stessa istanza osservata da fragment e dialog per almeno un provider; verifica: test verde

## 2. Dialoghi singolo campo deduplicati

- [ ] 2.1 Componente `TextValueDialog` parametrizzato (titolo, hint, iniziale, password, validazione, callback) sullo stesso layout di prima; verifica: test unit su salvataggio e pulizia password
- [ ] 2.2 Migrare SMB e WebDAV (username, password) al componente e rimuovere le 4 classi duplicate; verifica: grep zero riferimenti alle classi rimosse, comportamento invariato

## 3. Tema Compose coerente

- [ ] 3.1 `Theme.kt` Miele statico chiaro/scuro, niente dynamic color, rimossi schemi di contrasto e `ColorFamily` morto; verifica: compilazione e Welcome senza cambi di layout
- [ ] 3.2 Welcome: indicatore vettoriale al posto dell'emoji, rimosso override tipografico duplicato; verifica: grep emoji = 0 nelle schermate

## 4. Coerenza visiva impostazioni

- [ ] 4.1 Stile `TextAppearance.Ds.SectionTitle` in `styles.xml`; verifica: stile referenziato dai layout impostazioni/sync
- [ ] 4.2 Applicare lo stile ai titoli di sezione di `fragment_settings.xml` e `fragment_sync_settings.xml`, rimuovendo gli override inline; verifica: build risorse verde, nessun id cambiato

## 5. Morto verificato

- [ ] 5.1 Rimuovere `Ds.kt` vuoto e le stringhe senza riferimenti (lista verificata una a una su codice+risorse+enum); verifica: script conteggio = 0 dopo la rimozione
- [ ] 5.2 Varianti `BaseResult` mai costruite: rimozione solo se nessun `when` esaustivo le richiede; verifica: compilazione verde

## 6. Verifica e consegna

- [ ] 6.1 `openspec validate --specs` verde; verifica: 4 spec passano
- [ ] 6.2 Suite completa forzata più `assembleDebug`; verifica: 0 failures, conteggio test registrato
- [ ] 6.3 Audit finale rieseguito (scope, emoji, duplicati, stringhe) con esiti nel report; aggiornare `CHANGELOG.md`
