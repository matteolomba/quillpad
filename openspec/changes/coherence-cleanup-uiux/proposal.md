# Proposal

## Why

Il fork è cresciuto per aggiunte successive: lo stesso comportamento (dialoghi credenziali singolo campo, stati di test connessione, titoli di sezione) è duplicato tra provider e schermate, e il perimetro non è più verificato come un insieme. Risultano incoerenze osservate: ViewModel di sync con scope diversi tra schermata e dialoghi (lo stato del test automatico dopo un salvataggio non arriva alla schermata), tema Compose della Welcome fuori palette Miele con dynamic color (contro la spec `m3-theme`), emoji nella Welcome, codice morto (oggetto `Ds` vuoto, schemi di contrasto Compose mai usati, varianti `BaseResult` mai costruite, stringhe senza riferimenti).

## What Changes

- Scope ViewModel unico per le schermate di impostazioni/sync: fragment e dialoghi condividono la stessa istanza activity-scoped, così salvataggi, auto-probe e `testState` sono visibili dove servono.
- Dialoghi credenziali deduplicati: un solo componente per campo di testo/password riutilizzato da SMB, WebDAV e dove serve, al posto di quattro classi quasi identiche.
- Tema Compose allineato a Miele: via dynamic color e via schemi di contrasto morti in `Theme.kt`/`Color.kt`, palette unica coerente con `values/themes.xml`; Welcome senza emoji, con indicatore DS.
- Titoli di sezione con uno stile token unico (`TextAppearance.Ds.SectionTitle`) in impostazioni e sync, al posto di `TextView` ripetuti con override inline di font e padding.
- Rimozione del morto verificabile: `Ds.kt` vuoto, stringhe senza riferimenti in codice e risorse, varianti `BaseResult` mai costruite (solo se nessun `when` esaustivo le richiede).
- **Nessun cambio** a: nomi file sync, frontmatter `quillpad-id`, comportamento dei backend, schema DB, chiavi preferenze.
- Audit ripetibile: script di verifica (scope, riferimenti, stringhe) eseguito prima e dopo, esiti nel changelog.

## Capabilities

### New Capabilities

- Nessuna: le superfici toccate esistono già come capability M3.

### Modified Capabilities

- `m3-theme`: il tema Compose deve restare Miele statico anche nella Welcome (niente dynamic color, niente palette generate fuori scala).
- `m3-components`: dialoghi singolo campo deduplicati in un componente, titoli di sezione da un token unico, schermata Welcome senza emoji.

## Impact

- Codice: `ui/settings`, `ui/sync` (scope VM e dialoghi), `ui/theme`, `ui/launcher`, `ui/ds`, `values/styles.xml`, layout impostazioni/sync, `values/strings.xml` (+ traduzioni da ripulire solo dove la stringa è rimossa).
- Rischio contenuto: nessuna migration, nessun cambio a sync o persistenza; i test esistenti più i nuovi coprono scope e round-trip identità.
- Fuori scope: archiviazione della change `backend-sync-unico` (completa ma non archiviata: follow-up separato), etichette `ColorScheme` upstream, migrazione Compose completa dell'app.
