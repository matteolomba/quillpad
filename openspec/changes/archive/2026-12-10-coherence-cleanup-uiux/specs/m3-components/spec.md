## ADDED Requirements

### Requirement: Single Field Credential Dialog

I dialoghi a singolo campo per credenziali e valori di sync (username, password e analoghi) SHALL passare da un unico componente parametrizzato (titolo, hint, valore iniziale, variante password, validazione, callback di salvataggio). La password SHALL non essere mai precompilata né restare nel campo dopo la chiusura. Nessuna classe duplicata per provider.

#### Scenario: Salvataggio credenziali da dialog

- **WHEN** si apre il campo username o password di un provider e si salva
- **THEN** il valore è lo stesso di prima, la password non compare mai a schermo né resta nel campo, e il salvataggio arriva al ViewModel condiviso con la schermata

### Requirement: Shared Sync ViewModel Scope

La schermata di sincronizzazione e i suoi dialoghi SHALL condividere la stessa istanza dei ViewModel di provider, con scope activity unico per i ViewModel usati sia da `SettingsFragment` sia da `SyncSettingsFragment` e i loro dialoghi. Nessun componente SHALL osservare uno stato prodotto da un'istanza diversa.

#### Scenario: Auto-probe dopo salvataggio

- **WHEN** si salva un campo da un dialog di sync con configurazione completa
- **THEN** il probe automatico aggiorna lo stato osservato dalla schermata (test/subText), senza istanze duplicate

### Requirement: Section Title Token

I titoli di sezione in impostazioni e sincronizzazione SHALL usare un unico stile token (tipografia, colore primario, padding) invece di override inline ripetuti per schermata.

#### Scenario: Schermate impostazioni

- **WHEN** si scorrono impostazioni e sincronizzazione
- **THEN** i titoli di sezione hanno stesso peso, colore e ritmo verticale ovunque

### Requirement: No Emoji Iconography

Le schermate dell'app SHALL usare icone vettoriali o indicatori DS, mai emoji come segnaposto iconografici.

#### Scenario: Welcome

- **WHEN** si apre la Welcome
- **THEN** gli elenchi novità usano un indicatore vettoriale, nessuna emoji
