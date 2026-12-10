# Design

## Contesto verificato (audit, non supposizioni)

- Scope VM: `SyncSettingsFragment` usa `activityViewModel()` per `SettingsViewModel` ma `viewModel()` per Nextcloud/WebDav/Smb/SyncHub; tutti i dialoghi usano `activityViewModel()`. Risultato: istanze diverse, `testState` del probe automatico non osservato dalla schermata. `SettingsFragment` usa `viewModel()` mentre `SyncSsidDialog` usa activity.
- Duplicati: `SmbUsernameDialog`/`WebDavUsernameDialog` e `SmbPasswordDialog`/`WebDavPasswordDialog` differiscono solo per package, ViewModel e stringa titolo.
- Tema: `ui/theme` mantiene palette generate con schemi medio/alto contrasto mai applicati e `dynamicColor = true`, in conflitto con il requisito esistente "Dynamic Color Deferred". `Ds.kt` è un oggetto vuoto senza riferimenti.
- Stringhe senza riferimenti in codice+risorse: 31 (verifica con script prima della rimozione, una per una).
- Righe `PreferenceView` e voci di menu: tutte risultano legate a handler (audit automatico, nessun morto lì).

## Approccio

1. **Scope unico**: tutti i ViewModel condivisi tra fragment e dialoghi diventano `activityViewModel()` (`SettingsFragment`, `SyncSettingsFragment`). Nessun cambio di API: le istanze sono create da Koin allo stesso modo, cambia solo lo store.
2. **Dialog singolo campo**: nuovo `TextValueDialog` parametrizzato (titolo, hint, iniziale, `password: Boolean`, validatore, callback). I quattro dialog legacy vengono sostituiti da chiamate; stesso binding layout, stessa pulizia del campo password in `onDestroyView`.
3. **Tema Compose**: `Theme.kt` ridotto a light/dark Miele statici dai valori di `themes.xml`; rimossi schemi di contrasto, `ColorFamily` morto e default dynamic. `Color.kt` ridotto ai soli colori usati (o inline in `Theme.kt` se più semplice: una sola fonte).
4. **Titoli di sezione**: nuovo `TextAppearance.Ds.SectionTitle` in `styles.xml`, applicato al posto degli override inline in `fragment_settings.xml` e `fragment_sync_settings.xml`.
5. **Welcome**: indicatore vettoriale (pallino DS color primario) al posto dell'emoji; rimosso override `30.sp` duplicato del tipo.
6. **Morto**: rimozione `Ds.kt`, stringhe verificate una a una, varianti `BaseResult` mai costruite solo se nessun `when` esaustivo le consume.

## Alternative scartate

- **Tabella coda persistente**: il DB è già il record durevole (`modifiedDate` vs `lastSyncedAt`); il sync all'avvio riconcilia. Una tabella in più duplicherebbe lo stato.
- **Suffisso id nel nome file**: sporca i nomi per sempre; rinviato, la collisione titoli uguali è ora rifiutata senza perdita dati.

## Rischi e verifica

- Scope VM: rischio basso (stesso grafo Koin, store più ampio). Verifica: test esistenti + audit grep "nessun `by viewModel()` residuo in settings/sync".
- Dialog generico: rischio comportamento password. Verifica: test unit sul callback e ispezione che il campo non venga mai precompilato.
- Tema: rischio solo visivo sulla Welcome. Verifica: compilazione + build APK.
- Rimozione stringhe: rischio riferimenti dinamici. Mitigazione: rimozione solo dopo grep esaustivo codice+risorse+enum, poi build (il linking risorse non fallisce su stringhe morte, quindi il grep è la prova).

## Gate misurabili

- `openspec validate --specs` verde.
- `./gradlew :app:testDebugUnitTest` verde senza nuovi fallimenti.
- `./gradlew :app:assembleDebug` verde.
- Audit script: 0 mismatch scope, 0 emoji nelle schermate, 0 classi morte note, conteggio stringhe morte = 0.
