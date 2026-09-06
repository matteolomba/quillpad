## ADDED Requirements

### Requirement: Jakarta and Roboto Flex Bundle

I font Jakarta (corpo/label) e Roboto Flex (display/titoli) SHALL stare in bundle `res/font` con famiglie XML, con lo stesso meccanismo di `inter_font_family.xml`; fallback Roboto di sistema se il bundle viene scartato per peso.

#### Scenario: Avvio senza font

- **WHEN** i font in bundle mancano o non caricano
- **THEN** l'app usa Roboto di sistema senza crash e senza layout rotti

### Requirement: Type Scale Roles

Ogni ruolo SHALL usare scala e peso fissi: headline 28/34 Roboto Flex 800, titoli appbar/dialoghi 18/24 Roboto Flex 700, titoli nota 16/22 e 15/21 Jakarta 600, corpo 14/20 e 13/19 Jakarta 400, label 12/16, eyebrow 11/14 maiuscolo +1.5px. Minimo 11px solo per eyebrow e timestamp.

#### Scenario: Coerenza schermate

- **WHEN** si confrontano home, editor, ricerca, impostazioni e sync migrate
- **THEN** ogni ruolo tipografico ha la stessa misura ovunque e nessun testo funzionale scende sotto 12px
