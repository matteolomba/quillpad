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

La navbar inferiore SHALL essere una sola (`DockNavHelper` nel dock) e SHALL essere una scorciatoia della home. Il drawer SHALL restare la navigazione completa: ogni destinazione di primo livello raggiungibile anche quando il dock non è visibile (Archivio, Cestino, Taccuini, Tag, Impostazioni, Informazioni). Report sync SHALL stare in fondo alla nota, mai in alto.

#### Scenario: Navigazione coerente

- **WHEN** si naviga tra Note, Taccuini, Tag e Impostazioni, e si apre il drawer da una pagina senza dock
- **THEN** una sola evidenziazione attiva nel dock quando è visibile, nessuna destinazione irraggiungibile dal drawer, stato sync visibile in fondo alla nota


#### Scenario: Credenziali e slider sync

- **WHEN** si compilano URL/credenziali e si muove lo slider dimensione testo
- **THEN** focus miele, errori terracotta con messaggio, valore slider sempre visibile, salvataggi invariati

### Requirement: Single Field Credential Dialog

I dialoghi a singolo campo per credenziali e valori di sync (username, password e analoghi) SHALL passare da un unico componente parametrizzato (titolo, hint, valore iniziale, variante password, validazione, callback di salvataggio). La password SHALL non essere mai precompilata né restare nel campo dopo la chiusura. Nessuna classe duplicata per provider.

#### Scenario: Salvataggio credenziali da dialog

- **WHEN** si apre il campo username o password di un provider e si salva
- **THEN** il valore è lo stesso di prima, la password non compare mai a schermo né resta nel campo, e il salvataggio arriva al ViewModel condiviso con la schermata

### Requirement: Shared Sync ViewModel Scope

La schermata di sincronizzazione e i suoi dialoghi SHALL condividere la stessa istanza dei ViewModel di provider, con scope activity unico per i ViewModel usati sia da `SettingsFragment` sia da `SyncSettingsFragment` e i loro dialoghi. Nessun componente SHALL osservare uno stato prodotto da un'istanza diversa.

#### Scenario: Auto-probe dopo salvataggio

- **WHEN** si salva un campo da un dialog di sync con configurazione completa
- **THEN** il probe automatico aggiorna lo stato osservato dalla schermata (test/subText), senza istanze duplicate

### Requirement: Section Title Token

I titoli di sezione in impostazioni e sincronizzazione SHALL usare un unico stile token (tipografia, colore primario, padding) invece di override inline ripetuti per schermata.

#### Scenario: Schermate impostazioni

- **WHEN** si scorrono impostazioni e sincronizzazione
- **THEN** i titoli di sezione hanno stesso peso, colore e ritmo verticale ovunque

### Requirement: No Emoji Iconography

Le schermate dell'app SHALL usare icone vettoriali o indicatori DS, mai emoji come segnaposto iconografici.

#### Scenario: Welcome

- **WHEN** si apre la Welcome
- **THEN** gli elenchi novità usano un indicatore vettoriale, nessuna emoji
