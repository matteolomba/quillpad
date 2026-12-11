## Purpose

Unica barra di navigazione dell'app, ospitata dall'activity e visibile su tutte le pagine principali, con azione Nuova integrata.

## Requirements

### Requirement: Single App-Wide Dock

La navigazione inferiore SHALL essere una sola istanza (`layout_dock_nav.xml`, ospitata da `MainActivity` in `activity_main.xml`) e SHALL restare visibile su tutte le pagine principali: Note, singolo taccuino, Taccuini, Tag, Archivio, Cestino. SHALL essere nascosta solo nelle schermate immersive (editor, ricerca) e durante la selezione multipla. Voci: Note, Taccuini, Tag più azione Nuova a destra; nessun duplicato della searchbar.

#### Scenario: Cambio pagina

- **WHEN** si passa da Note a Tag e poi ad Archivio
- **THEN** la stessa barra resta visibile con la voce attiva aggiornata (Note, Tag, nessuna per Archivio), senza che la schermata "sembri cambiare sezione"

#### Scenario: Rotazione o rientro

- **WHEN** l'app viene ruotata o riaperta dalle recenti
- **THEN** la barra è la stessa istanza dell'activity, senza duplicati sovrapposti

### Requirement: Clean Back Stack

La navigazione tra destinazioni di primo livello SHALL usare `navigateTopLevel`: `popUpTo` sulla destinazione iniziale e `singleTop`, così il tasto indietro non rientra in una sezione già lasciata. Le destinazioni con argomenti (taccuini) SHALL non usare `singleTop`, per non riusare argomenti vecchi.

#### Scenario: Indietro dopo il cambio sezione

- **WHEN** si va Note → Tag → Note e si preme indietro
- **THEN** si esce dall'app o si torna alla pagina precedente reale, mai di nuovo in Tag

### Requirement: Integrated New Action

L'azione Nuova SHALL essere un tondo miele 44px integrato nel dock a destra; SHALL aprire gli stessi flussi del FAB rimosso (nota testo, lista, allega, foto, audio) da un solo punto, `MainActivity`, con il contesto del taccuino corrente ricavato dalla destinazione. Nessun FAB separato SHALL restare visibile.

#### Scenario: Creazione nota dal dock

- **WHEN** si tocca Nuova da qualsiasi pagina principale, anche dentro un taccuino
- **THEN** si apre lo sheet con le 5 azioni e la nuova nota finisce nel taccuino corrente

### Requirement: Reduced Drawer

Il drawer SHALL contenere solo ciò che la dock non copre: Archivio, Cestino, singoli taccuini, Impostazioni, Informazioni. Note, Taccuini e Tag non SHALL essere duplicati nel drawer.

#### Scenario: Drawer da una pagina senza dock

- **WHEN** si apre il drawer dall'editor o dalla ricerca
- **THEN** non compaiono voci duplicate della dock, e ogni voce presente naviga a una destinazione reale

### Requirement: Dock Labels Setting

L'utente SHALL poter nascondere le etichette della dock da Impostazioni (`DockLabels`), lasciando le icone centrate.

#### Scenario: Etichette nascoste

- **WHEN** si imposta "Etichette nella barra di navigazione" su No
- **THEN** la dock mostra solo le icone, senza cambiare dimensioni o tocco delle voci
