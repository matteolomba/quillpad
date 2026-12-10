## Purpose

Scala caratteri Jakarta con ruoli e pesi fissi.

## Requirements

### Requirement: Jakarta Bundle

I font Jakarta (corpo/label/display) SHALL stare in bundle `res/font` con famiglie XML, con lo stesso meccanismo di `inter_font_family.xml`; fallback Roboto di sistema se il bundle viene scartato per peso. Roboto Flex è escluso (solo variabile 1.8MB).

#### Scenario: Avvio senza font

- **WHEN** i font in bundle mancano o non caricano
- **THEN** l'app usa Roboto di sistema senza crash e senza layout rotti

### Requirement: Type Scale Roles

Ogni ruolo SHALL usare scala e peso fissi: headline 28/34 Jakarta 800, titoli appbar/dialoghi 18/24 Jakarta 700, titoli nota 16/22 e 15/21 Jakarta 600, corpo 14/20 e 13/19 Jakarta 400, label 12/16, eyebrow 11/14 maiuscolo +1.5px, label dock 12sp (token `ds_label_dock`). Minimo 11px per eyebrow e 12px altrove, label dock incluse.

#### Scenario: Coerenza schermate

- **WHEN** si confrontano home, editor, ricerca, impostazioni e sync migrate
- **THEN** ogni ruolo tipografico ha la stessa misura ovunque e nessun testo funzionale scende sotto 11px (eyebrow) e 12px altrove, label dock incluse
