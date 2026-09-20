## Purpose

Bottoni, card, dialoghi, input, chip e selettori in stile M3 Miele.

## Requirements

### Requirement: M3 Buttons

I bottoni SHALL essere pill 999px nelle varianti primaria miele, tonale, ghost e pericolo, nelle misure 44/52/60px con icone 20px; gli stati disabilitati SHALL usare opacità 38%. I `MaterialButton` esistenti nei dialoghi reminder e sync SHALL adottare gli stili senza cambi di id o handler.

#### Scenario: Azioni dialoghi

- **WHEN** si aprono i dialoghi con bottoni dopo la migrazione
- **THEN** bottoni pill miele/tonali/pericolo con la stessa azione di prima e touch target minimo 44px

### Requirement: M3 Cards and Rows

Card nota e righe impostazioni SHALL seguire la galleria: card 20px con bordo sottile, righe 60px con tile tondo 40px, testi secondari ad alta leggibilità. `NoteCardView` e `PreferenceView` SHALL cambiare solo attributi e drawable, non struttura né API.

#### Scenario: Lista note e impostazioni

- **WHEN** si scorrono home e impostazioni migrate
- **THEN** bordi allineati a ritmo unico, testi leggibili, nessun overflow misurato, adapter e ViewModel invariati

### Requirement: M3 Dialogs and Sheets

`BaseDialog` con `MaterialAlertDialogBuilder` e `BottomSheetDialogFragment` SHALL ereditare shape M3 dal tema; le sheet opzioni SHALL usare grab, radio 22px e righe 52px come da galleria; nessun dialog SHALL cambiare pulsanti o callback.

#### Scenario: Sheet servizio cloud

- **WHEN** si apre la scelta del backend sync
- **THEN** sheet stadium con grab, opzioni radio, chip di stato e conferma pill, stessa selezione di prima

### Requirement: M3 Inputs Chips and Selectors

`TextInputLayout` SHALL avere box 16px, label 12px sopra, focus solo bordo miele ed errore terracotta; chip pill con filtro attivo miele; checkbox 20px, radio 22px, switch 52x32, slider con thumb 22px e valore visibile. Nessun cambio di validazione o binding.

#### Scenario: Input coerenti

- **WHEN** si compila un campo o si usa un selettore dopo la migrazione
- **THEN** focus solo bordo miele, errori terracotta con messaggio, salvataggi e binding invariati

### Requirement: Design System Tokens

Curvature, righe e colori SHALL vivere in token unici: `ds_dimens` (raggi card/dialog/dock/input/header, riga 60dp, tile 40dp, label dock 12sp), shape Miele in `themes.xml`, colori solo da ruoli M3. Nuovi drawable o layout SHALL riusare i token, mai valori hardcoded.

#### Scenario: Nuovo componente

- **WHEN** si aggiunge un componente (card, riga, dialog, icona)
- **THEN** riusa `ds_dimens` e ruoli M3 esistenti, icone outlined 1.8 con `colorControlNormal`

### Requirement: M3 Single Navigation

La navbar SHALL essere una sola (`DockNavHelper` nel dock); il drawer non SHALL duplicare Note, Taccuini o Tag. Report sync SHALL stare in fondo alla nota, mai in alto.

#### Scenario: Navigazione coerente

- **WHEN** si naviga tra Note, Taccuini, Tag e Impostazioni
- **THEN** una sola evidenziazione attiva nel dock, drawer senza duplicati, stato sync visibile in fondo alla nota

#### Scenario: Credenziali e slider sync

- **WHEN** si compilano URL/credenziali e si muove lo slider dimensione testo
- **THEN** focus miele, errori terracotta con messaggio, valore slider sempre visibile, salvataggi invariati
