## Context

L'app Quillpad (fork) rende tutta la UI View con tema `Theme.MaterialComponents.DayNight.NoActionBar` (libreria `material:1.12.0`, `minSdk 24`, `targetSdk 37`). I componenti M2 usati nei layout sono: `BottomAppBar` + `FloatingActionButton` (`fragment_main.xml`, wiring in `MainFragment.setupBottomAppBar/setupFab`), `NavigationView` + drawer (`activity_main.xml`, wiring in `MainActivity`), `MaterialCardView` (card nota e allegati), `MaterialButton` (dialoghi reminder e sync), `TextInputLayout/EditText` (tutti i dialoghi di inserimento e credenziali), `ChipGroup` (tag), `MaterialCheckBox` (`layout_task.xml`), `Slider` (solo player in `activity_media.xml`), `BottomSheetDialogFragment` (`BottomSheet.kt`), `MaterialAlertDialogBuilder` (`BaseDialog.kt` e `showPreferenceDialog`). Le righe impostazioni sono custom (`PreferenceView` + `layout_about_item`), non `PreferenceFragmentCompat`. I font Inter sono già in bundle (`res/font/inter_font_family.xml`): il meccanismo di bundling è stabilito. Compose M3 esiste solo per launcher/welcome (`QuillpadTheme`, dynamic color già attivo). Il design system Miele è approvato nelle demo (`design/design-system.html`, solo miele).

## Goals / Non-Goals

**Goals:**

- Tutta la UI View sotto tema M3 con token Miele chiaro/scuro e dynamic color dove disponibile.
- Dock di navigazione compatto con vetro leggero e azione Nuova integrata, senza duplicati rispetto alla home.
- Componenti (bottoni, card, dialoghi, input, chip, checkbox, slider, switch, segmented) conformi alla galleria, riusando i widget M3 della libreria, senza toccare logica.
- Font Jakarta + Roboto Flex in bundle con fallback Roboto.

**Non-Goals:**

- Rewrite Compose delle schermate; refactor ViewModel/Adapter/DB/sync/editor markdown.
- Redesign widget, notifiche, player ExoPlayer oltre il tema automatico.
- Nuove funzioni o nuove destinazioni di navigazione.
- Solo-dark: entrambe le modalità restano supportate.

## Decisions
- **Dynamic color rinviato, Miele resta identità.** Lo scheme overlay (`BLUE` default via `theme.applyStyle` in `BaseActivity`) coprirebbe qualsiasi palette dinamica; dynamic richiede una futura opzione scheme "Sistema". PR1 non chiama `DynamicColors`.
- **M3 via libreria View, non via Compose.** Perché: 30+ layout, binding e wiring già testati restano intatti; il cambio è tema + stili + attributi. Alternativa scartata: rewrite Compose (blast radius su adapter, editor, widget, mesi di lavoro).
- **Parent `Theme.Material3.DayNight.NoActionBar`, bump libreria solo se serve.** `material:1.12.0` include già i temi M3; se un componente espressivo View richiede versione maggiore si alza il `version.ref` dopo verifica a registro. Fallback senza bump: stessi shape via `shapeAppearanceOverlay`. Alternativa scartata: restare su M2 con overlay cosmetici (incoerenze permanenti).
- **Dock custom compatto invece di `NavigationBar` M3.** Il componente `NavigationBar` impone ~80dp e voci top-level fisse; la spec chiede dock compatto (icone 24px, label 10px, vetro leggero) con azione Nuova integrata. Voci Note/Taccuini/Tag: Attività non esiste come destinazione (nessun fragment), Tag è standalone con `noteId` default. Il dock riusa gli id esistenti e lo stesso `navigateSafely` del drawer in `MainFragment`; FAB e `BottomAppBar` rimossi, le 5 azioni creazione in sheet `BottomSheet`. Alternativa scartata: `NavigationBar` standard (altezze fuori spec).
- **Dialoghi invariati nel codice.** `BaseDialog` + `MaterialAlertDialogBuilder` e `BottomSheetDialogFragment` ereditano lo stile M3 dal tema; si ritoccano solo shape overlay e righe opzione. Perché: 10+ dialoghi sync/editor restano funzionanti senza rewrite.
- **Font in bundle come Inter, solo Jakarta.** Roboto Flex scartato: solo variabile da 1.8MB senza istanze statiche reperibili (+6% APK ingiustificato). Jakarta VF 176KB con variation settings per peso; display in Jakarta 700/800; fallback Roboto di sistema (licenza OFL verificata: entrambi i font sono SIL OFL dal repo google/fonts).
- **No-glow come regola di review.** Niente drawable gradiente, niente halo/ombre colorate, focus solo bordo: checklist nella spec `m3-theme`, non lint custom (costo ingiustificato).
- **5 PR separate revertibili.** Tema, font, dock, componenti/settings-sync, icone. Ognuna con screenshot chiaro/scuro e rollback = revert.

## Risks / Trade-offs

- **Formato:** ogni rischio sotto `Rischio → Impatto → Mitigazione`.
- **Rischio →** il parent M3 cambia lo stile di default di ogni widget anche dove non previsto (dialoghi di sistema, popup, widget RemoteViews parzialmente). **Impatto →** regressioni visive diffuse. **Mitigazione →** PR1 solo tema con screenshot matrice di tutte le schermate prima/dopo.
- **Rischio →** versione libreria per componenti espressivi View non verificata a registro. **Impatto →** bump imprevisto o fallback ridotto. **Mitigazione →** verifica versione in apply, fallback `shapeAppearance` già previsto.
- **Rischio →** rimozione `BottomAppBar`/FAB tocca il wiring `MainFragment` e gli stati di selezione. **Impatto →** regressione creazione nota. **Mitigazione →** stessi id menu e stessi handler, test tap critici in ogni PR.
- **Rischio →** font bundle +~500KB APK (stima non verificata). **Impatto →** APK più pesante. **Mitigazione →** misura in apply, fallback Roboto se oltre soglia concordata.
- **Rischio →** dynamic color assente sotto API 31. **Impatto →** device vecchi vedono solo Miele statico. **Mitigazione →** accettato: Miele è l'identità, dynamic è bonus.
