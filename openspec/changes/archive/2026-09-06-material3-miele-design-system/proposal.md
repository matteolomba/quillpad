## Why

L'app usa ancora il tema M2 (`Theme.MaterialComponents`, libreria `material:1.12.0`) con componenti e geometrie incoerenti, mentre il design system Miele è già definito e approvato nelle demo (`design/design-system.html`). Passare a Material 3 con i token Miele unifica aspetto, riduce il debito UI e abilita dynamic color senza rewrite di logica.

## What Changes

- Tema base View da `Theme.MaterialComponents.DayNight.NoActionBar` a `Theme.Material3.DayNight.NoActionBar` con overlay dynamic color (API 31+, fallback token statici sotto).
- Token Miele in `themes.xml` chiaro/scuro: canvas espresso, superfici opache, primario miele, testi cream; nessun gradiente, nessun glow, focus solo bordo.
- BottomAppBar + FAB ancorato sostituiti da dock M3 flottante compatto (icone 24px, label 10px, blur leggero) con azione Nuova integrata a destra; stessi id menu, stessa logica `MainFragment`.
- Card nota, dialoghi (`MaterialAlertDialogBuilder`, `BottomSheetDialogFragment`), input (`TextInputLayout`), chip, checkbox, slider migrati a stili M3 via soli `styles.xml` e attributi layout; nessun rename di id, nessun cambio ViewModel/Adapter/DB.
- Font Jakarta + Roboto Flex in bundle `res/font` con lo stesso meccanismo di `inter_font_family.xml`; fallback Roboto di sistema se il bundle viene scartato.
- Set icone 34 VectorDrawable stile outlined stroke 1.8 che sostituisce i drawable datati con swap `srcCompat` 1:1.

## Capabilities

### New Capabilities

- `m3-theme`: tema M3, token Miele chiaro/scuro, shape, dynamic color, regole no-glow.
- `m3-navigation`: dock di navigazione compatto con glassmorphism leggero e azione Nuova integrata.
- `m3-components`: bottoni, card, dialoghi, input, chip, checkbox, slider, switch in stile M3 Miele.
- `m3-typography`: scale caratteri Jakarta + Roboto Flex e pesi per ogni ruolo.

### Modified Capabilities

- Nessuna: `openspec/specs/` non esiste ancora, tutte le capability sono nuove.
