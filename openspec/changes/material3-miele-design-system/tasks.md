## 1. PR1 Tema M3 Miele

- [x] 1.1 Verificare a registro la versione minima di `material` per i componenti View usati e alzare `version.ref` solo se serve, con fallback shape invariato
- [x] 1.2 Cambiare parent in `Theme.Material3.DayNight.NoActionBar` in `values/themes.xml` e `values-night/themes.xml`, mappando gli attributi custom esistenti sui ruoli M3
- [ ] 1.3 Inserire i token Miele chiaro/scuro, la scala shape e le regole no-glow secondo `m3-theme`
- [ ] 1.4 Dynamic color RINVIATO a follow-up: richiede opzione scheme "Sistema", gli overlay coprono tutto (vedi design)

## 2. PR2 Font Jakarta e Roboto Flex

- [ ] 2.1 Verificare licenza OFL e aggiungere i ttf in `res/font` con famiglie XML come `inter_font_family.xml`
- [ ] 2.2 Applicare la scala `m3-typography` in `Type.kt` (Compose) e negli stili View, con fallback Roboto
- [ ] 2.3 Misurare peso APK e confermare o scartare il bundle secondo soglia concordata
- [ ] 2.4 Verificare nessun testo funzionale sotto 12px su home, editor, ricerca, impostazioni e sync

## 3. PR3 Dock di navigazione

- [ ] 3.1 Sostituire `BottomAppBar` e FAB in `fragment_main.xml` con dock compatto (icone 24px, label 10px, vetro leggero) e Nuova integrata a destra
- [ ] 3.2 Collegare le voci Note, Taccuini e Attività allo stesso `navigateSafely` del drawer e Nuova agli handler di creazione esistenti
- [ ] 3.3 Esercitare i tap critici (crea nota, crea lista, allega, foto, audio) e la navigazione da dock senza regressioni

## 4. PR4 Componenti e schermate

- [ ] 4.1 Migrare bottoni, card nota, chip, checkbox, switch e slider agli stili M3 secondo `m3-components` senza rename di id
- [ ] 4.2 Migrare righe `PreferenceView` e sezioni impostazioni e sync (gruppi, radio-card protocollo, input etichettati, verifica) senza toccare ViewModel
- [ ] 4.3 Migrare dialoghi `BaseDialog` e `BottomSheet` a shape M3 con grab, radio 22px e righe 52px senza cambi di callback
- [ ] 4.4 Eseguire audit misurati (zero overflow, bordi a ritmo unico, capsule allineate) su ogni schermata migrata

## 5. PR5 Icone VectorDrawable

- [ ] 5.1 Disegnare le 34 icone outlined stroke 1.8 in `res/drawable` con stessi nomi d'uso e contentDescription
- [ ] 5.2 Sostituire gli `srcCompat` datati icona per icona e verificare ogni schermata chiaro/scuro
- [ ] 5.3 Eseguire suite unit, build release e aggiornare `CHANGELOG.md` con voce user-facing
