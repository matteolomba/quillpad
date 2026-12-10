## MODIFIED Requirements

### Requirement: Dynamic Color Deferred

Miele statico SHALL restare l'identità su tutti i device, inclusa la schermata Compose della Welcome; il dynamic color SHALL restare disattivato finché non esiste un'opzione scheme "Sistema", perché gli overlay applicati in `BaseActivity` coprirebbero comunque la palette dinamica. Gli schemi di contrasto (medio/alto) mai applicati SHALL essere rimossi invece di mantenuti come codice morto.

#### Scenario: Device vecchio e nuovo

- **WHEN** l'app gira su API 24 e su API 34+
- **THEN** si vede Miele statico in entrambi i casi, senza crash e senza rami dedicati

#### Scenario: Welcome coerente col tema

- **WHEN** si avvia l'app e appare la Welcome su API 24 e su API 34+
- **THEN** i colori sono gli stessi token Miele di `values/themes.xml` (chiaro/scuro), nessun colore dinamico di sistema

### Requirement: Miele Color Tokens

I ruoli M3 SHALL mappare Miele: dark canvas `#1D2021`, superfici `#282828/#32302F/#3C3836`, primario `#FABD2F` con inchiostro `#1D2021`, testi cream; light carta calda con primario leggibile. Nessun gradiente né alone in nessun drawable di tema. La palette Compose usata dalla Welcome SHALL derivare dagli stessi valori, in un'unica fonte senza copie divergenti.

#### Scenario: Contrasto testi

- **WHEN** si apre qualsiasi schermata in chiaro o scuro
- **THEN** titoli, corpo e meta rispettano i rapporti misurati in fase di apply (AA per testi, loggati nella PR)

#### Scenario: Welcome e app stessa palette

- **WHEN** si passa dalla Welcome alla home
- **THEN** non cambia l'identità cromatica percepita tra le due schermate
