## Purpose

Tema Material 3 con token Miele chiaro/scuro, shape unificati e regole no-glow.

## Requirements

### Requirement: M3 Theme Parent

L'app SHALL usare `Theme.Material3.DayNight.NoActionBar` come parent del tema in `values/` e `values-night/`, con gli stessi attributi custom esistenti (`colorBackground`, `colorNote*`, drawer, task) preservati come alias verso i ruoli M3.

#### Scenario: Avvio app con tema M3

- **WHEN** l'app si avvia in modalità chiara o scura
- **THEN** ogni schermata eredita superfici, bordi e stati dal tema M3 senza crash di inflating su `minSdk 24`

### Requirement: Miele Color Tokens

I ruoli M3 SHALL mappare Miele: dark canvas `#1D2021`, superfici `#282828/#32302F/#3C3836`, primario `#FABD2F` con inchiostro `#1D2021`, testi cream; light carta calda con primario leggibile. Nessun gradiente né alone in nessun drawable di tema.

#### Scenario: Contrasto testi

- **WHEN** si apre qualsiasi schermata in chiaro o scuro
- **THEN** titoli, corpo e meta rispettano i rapporti misurati in fase di apply (AA per testi, loggati nella PR)

### Requirement: Dynamic Color Deferred

Miele statico SHALL restare l'identità su tutti i device; il dynamic color SHALL restare disattivato finché non esiste un'opzione scheme "Sistema", perché gli overlay applicati in `BaseActivity` coprirebbero comunque la palette dinamica.

#### Scenario: Device vecchio e nuovo

- **WHEN** l'app gira su API 24 e su API 34+
- **THEN** si vede Miele statico in entrambi i casi, senza crash e senza rami dedicati

### Requirement: Shape Scale and No-Glow

La scala SHALL essere unica: pill 999px per bottoni/chip/dock, sheet 32px, card 20px, input 16px, tile tondi, checkbox 6px. La profondità SHALL usare solo toni e bordi; ombre neutre solo su elementi flottanti; focus solo bordo miele.

#### Scenario: Review visiva

- **WHEN** si revisiona una schermata migrata
- **THEN** nessun raggio fuori scala, nessun glow, nessun gradiente; le difformità bloccano la PR
