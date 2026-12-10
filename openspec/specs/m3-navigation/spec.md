## Purpose

Dock di navigazione compatto con vetro leggero e azione Nuova integrata.

## Requirements

### Requirement: Compact Glass Dock

La home SHALL mostrare un dock flottante compatto con vetro leggero (superficie traslucida, bordo cream, ombra neutra; niente blur nativo), altezza contenuta, icone 24px e label 12sp (token `ds_label_dock`) con margine minimo. Voci: Note, Taccuini, Tag più azione Nuova integrata a destra; niente voce Opzioni e niente duplicati della searchbar. (Attività non esiste come destinazione: Tag è standalone.)

#### Scenario: Navigazione dal dock

- **WHEN** si tocca una voce del dock
- **THEN** si naviga con lo stesso `navigateSafely` del drawer verso la stessa destinazione, e l'indicatore capsula miele marca la voce attiva

### Requirement: Integrated New Action

L'azione Nuova SHALL essere un tondo miele 44px integrato nel dock a destra con etichetta "Nuova"; SHALL aprire gli stessi flussi del FAB rimosso (nota testo, lista) senza duplicare handler.

#### Scenario: Creazione nota dal dock

- **WHEN** si tocca Nuova nel dock
- **THEN** si apre uno sheet con le 5 azioni di prima (testo, lista, allega, foto, audio) e nessun FAB separato resta visibile nella home

### Requirement: BottomAppBar Removal

`BottomAppBar` e FAB SHALL uscire da `fragment_main.xml`; il menu `main_bottom.xml` è rimosso e il wiring `MainFragment` SHALL riusare gli stessi id e handler del dock (`DockNavHelper`).

#### Scenario: Regressione creazione nota

- **WHEN** si esercitano crea nota, crea lista, allega, foto, audio dopo la migrazione
- **THEN** ogni azione apre lo stesso flusso di prima senza regressioni
