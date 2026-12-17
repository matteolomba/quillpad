# compose-ui Specification

## Purpose
TBD - created by archiving change compose-gui-notes. Update Purpose after archive.

## Requirements

### Requirement: Compose presentation over existing data

La GUI SHALL essere Compose Material 3 e SHALL leggere i dati solo dai ViewModel e repository esistenti (`NoteRepository`, `MainViewModel`, `EditorViewModel`, `SettingsViewModel`, VM sync). Nessun cambio a DB, migrazioni, backend o formato file.

#### Scenario: Lista note reale

- **WHEN** l'app si apre sulla lista
- **THEN** le note mostrate sono quelle di `NoteRepository.getNonDeletedOrArchived` e l'apertura porta all'editor Compose

### Requirement: Single SPA navigation

Dock e drawer SHALL essere un'unica navigazione coerente: le pagine principali non mostrano freccia indietro, solo editor e ricerca sono gerarchici. La sezione sync sta dentro Impostazioni, un solo punto d'ingresso.

#### Scenario: Cambio sezione senza confusione

- **WHEN** si passa tra Note, Taccuini, Tag e Impostazioni
- **THEN** una sola evidenziazione attiva, heartbeat del drawer coerente, stato sync in fondo alla nota

### Requirement: Existing behaviors preserved

Salvataggio rapido senza perdita, serializzazione modifiche, conflitti, `SyncId` nel frontmatter, guardie di collisione e preferenze esistenti SHALL restare invariati.

#### Scenario: Nota senza perdita alla digitazione rapida

- **WHEN** si scrive velocemente titolo e contenuto
- **THEN** al salvataggio e alla riapertura il testo è completo, spazi finali compresi
