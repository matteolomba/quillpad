[![Gitter](https://badges.gitter.im/quillpad/community.svg)](https://gitter.im/quillpad/community?utm_source=badge&utm_medium=badge&utm_campaign=pr-badge)
[![Android Build Release](https://github.com/quillpad/quillpad/actions/workflows/android.yml/badge.svg?branch=master)](https://github.com/quillpad/quillpad/actions/workflows/android.yml)
# Quillpad
Quillpad is fully free and open-source. It will never show you ads, ask you for unnecessary permissions or upload your notes anywhere without you knowing.

Take beautiful markdown notes whenever you feel inspired. Place them in notebooks and tag them accordingly. Stay organized by making task lists, set reminders and keep everything in one place by attaching related files.

## Available at

<a href="https://f-droid.org/packages/io.github.quillpad">
<img alt="Get it on F-Droid" src="https://fdroid.gitlab.io/artwork/badge/get-it-on.png" height="80"></a>

<a href='https://play.google.com/store/apps/details?id=io.github.quillpad'>
<img alt='Get it on Google Play' src='https://play.google.com/intl/en_us/badges/static/images/badges/en_badge_web_generic.png' height="80"/></a>

## Features
With Quillpad, you can:

- Take notes with Markdown support
- Make task lists
- Pin your favorite notes to the top
- Hide notes you do not want others to see
- Set reminders for events you do not want to miss
- Add voice recordings and other file attachments
- Group related notes in notebooks
- Add tags to notes
- Archive notes you want out of your way
- Search through notes
- Sync notes to the file system (store notes as markdown files in a local or cloud folder)
- Sync with Nextcloud (experimental, requires the Nextcloud Notes app installed on the Nextcloud server used for syncing)
- Sync with WebDAV (file-based, works with Synology DSM, OpenMediaVault, TrueNAS, Nextcloud WebDAV, nginx/apache) — configurable home/away URLs + auto-detection via ping host + certificate modes (system / ignore self-signed / pinned SHA-256)
- Sync with SMB (native, no WebDAV needed) — direct share `smb://host/share/path` via SMB2/3, same file mapping and conflict handling
- Backup your notes to a zip file which you can restore at a later time
- Toggle between Light and Dark mode
- Choose between multiple color schemes

### WebDAV Sync (fork feature — branch `webdav-support`)

Questo fork aggiunge un backend WebDAV nativo che salva ogni nota come file `.md` in una cartella remota, con ETag e risoluzione conflitti identica a Nextcloud (tolleranza 1 s).

**Configurazione (Impostazioni → Sincronizzazione → WebDAV):**

- **URL WebDAV (casa):** es. `https://nas.local:5006/notes/` o `https://192.168.1.10:8080/webdav/notes/` — base collection (con `/` finale).
- **URL WebDAV completo:** incolla l\'URL collezione intero per compilare casa in un colpo solo (la cartella si azzera da sola, niente duplicati).
- **URL WebDAV (fuori casa):** opzionale, es. `https://nas.example.com/notes/` — usato quando il rilevamento fallisce.
- **Host rilevamento rete locale:** es. `192.168.1.10` o `nas.local` — l'app prova `InetAddress.isReachable` + TCP connect su porte 80/443/5006/8080 con timeout 1.5 s; se raggiungibile → usa URL casa, altrimenti URL fuori casa. Se vuoto → sempre URL casa.
- **Username:** Basic Auth WebDAV (campo separato, salvato cifrato in EncryptedSharedPreferences).
- **Password:** campo separato, mai mostrata dopo il salvataggio (solo "Password impostata"); salvata cifrata, mai scritta nei log.
- **Verifica connessione:** prova subito le impostazioni attuali (bypassa la cache 30 s) e mostra l'errore esatto (auth fallita, host irraggiungibile, cartella mancante, errore SSL/pin).
- **Modalità certificato:**
  - `Sistema (sicuro)` — trust store di sistema (default)
  - `Ignora (self-signed)` — `TrustAll` + `hostnameVerifier` permissivo (per certificati autofirmati interni)
  - `Pinned (SHA-256)` — verifica fingerprint del certificato foglia o SPKI. Formati accettati: `AA:BB:CC...` (hex con `:`), `aabbcc...` (hex continuo), `sha256/<base64>` (formato OkHttp). Se il pin matcha, il cert è accettato anche se non trusted dal sistema.
- **Impronta certificato:** valorizzato solo in modalità Pinned.

**Esempi NAS comuni:**

- **Synology DSM:** abilita WebDAV in Pannello di controllo → File Services → WebDAV, poi usa `https://<nas>:5006/notes/` (HTTPS, porta 5006) o `http://<nas>:5005/notes/` (HTTP). Cartella condivisa già esistente.
- **OpenMediaVault:** plugin `openmediavault-webdav` o nginx con `dav` su `/webdav/`, usa `https://<nas>/webdav/notes/`.
- **TrueNAS:** Services → WebDAV su porta 8080/8443, root `/mnt/pool/notes`, URL `http://<nas>:8080/notes/`.
- **Nextcloud WebDAV puro:** `https://<nextcloud>/remote.php/dav/files/<user>/Notes/` (alternativa alle API Notes).

**Avvertenze:**

- Risoluzione conflitti: timestamp con tolleranza 1 s (come Nextcloud). L'ultima modifica vince; modifiche contemporanee entro 1 s → nessuna azione.
- Alcuni server rispondono `200` invece di `207 Multi-Status` a `PROPFIND` — gestito (accetta entrambi).
- `If-Match` con ETag su `PUT`; se `412 Precondition Failed` → retry senza `If-Match` (overwrite).
- Performance: `getAll()` fa `PROPFIND Depth:1` + `GET` per file — ok fino a centinaia di note; oltre valuta paginazione.
- Taccuini: assegnazioni salvate in `.quillpad-meta.json` nella stessa cartella (mappa nome-file → nome taccuino, match per nome tra dispositivi); file nascosto, ignorato dal sync, non cancellarlo.

**Troubleshooting:**

- `401/403 Authentication failed` → verifica username/password e permessi cartella.
- `404 Collection not found` → tenta `MKCOL` automatico; se fallisce crea manualmente la cartella sul NAS.
- `SSL error / pin mismatch` → verifica modalità certificato; con `Pinned` stampa `Expected <hex>, got <hex>` in logcat (`adb logcat -s WebDavBackend`).
- `Cannot reach WebDAV host` → verifica URL, porta, firewall e che `Host rilevamento` sia pingabile (prova `ping nas.local` o `nc -zv nas.local 5006`).
- Log: `adb logcat -s WebDavBackend SyncSettingsFragment`

### SMB Sync (fork feature — branch `webdav-support` / `smb-support`)
Backend SMB nativo via `smbj 0.13.0` (SMB2/3, pure Java, BouncyCastle) — nessuna dipendenza nativa.

**Configurazione (Impostazioni → Sincronizzazione → SMB):**

- **URL SMB (casa):** es. `smb://nas.local/notes` — con `host:porta` se mappata
- **URL SMB (fuori casa):** opzionale, es. `smb://nas.example.com/notes` — usato quando il rilevamento fallisce
- **Host rilevamento rete locale:** es. `192.168.1.10` o `nas.local` — stessa logica auto-switch di WebDAV (stesso helper `HomeAway`); se vuoto → sempre URL casa
- **Username:** campo separato, salvato cifrato in EncryptedSharedPreferences.
- **Password:** campo separato, mai mostrata dopo il salvataggio (solo "Password impostata"); salvata cifrata, mai scritta nei log. Domain NTLM opzionale (default host).
- **Verifica connessione:** prova subito gli URL/credenziali attuali (bypassa la cache 30 s) e mostra l\'errore esatto (auth fallita, share non trovata, host irraggiungibile).

**Esempi NAS:**

- **Synology DSM:** Cartella condivisa `notes` → `URL smb://nas.local/notes`, utente DSM con permessi R/W
- **OpenMediaVault:** SMB/CIFS → Condivisioni → `notes` su `/srv/.../notes`, `URL smb://192.168.1.10/notes`
- **TrueNAS:** Sharing → SMB → `notes` path `/mnt/pool/notes`, `URL smb://truenas.local/notes`

**Note:**

- Tutte le sezioni (Nextcloud, File, WebDAV, SMB) hanno la stessa struttura: campi → **Verifica connessione** → cancella credenziali. La verifica usa sempre un backend fresco e mostra l\'errore esatto.
- SMB esistenti con host/share/percorso singoli continuano a funzionare: vengono migrati logicamente a URL casa finché non compili i nuovi campi.
- ETag = `lastModifiedSeconds:size`, risoluzione conflitti timestamp 1 s come WebDAV/Nextcloud
- Taccuini: stesso file `.quillpad-meta.json` di WebDAV nella share (match per nome); la verifica connessione controlla anche scrittura/lettura/cancellazione
- Testato con container `dperson/samba` e `smbprotocol` Python; unit test `SmbBackendTest` fa CRUD reale su `127.0.0.1:445` (skip se server non disponibile)
- Log: `adb logcat -s SmbBackend`

**Solo certi Wi-Fi (vale per tutti i backend):** con modalità `Wi-Fi` puoi limitare la sincronizzazione a SSID specifici (es. casa), separati da virgola; vuoto = qualsiasi rete. Richiede permesso posizione per leggere l\'SSID; senza, la sincronizzazione resta permessa.

**Build APK:**

```bash
./gradlew :app:assembleDebug  # output: app/build/outputs/apk/debug/app-debug.apk
```

Sideload: `adb install app/build/outputs/apk/debug/app-debug.apk`

### Support

If you like the work and would like to support me,

<a href="https://buymeacoffee.com/quillpad" target="_blank">
<img src="https://cdn.buymeacoffee.com/buttons/default-orange.png" alt="Buy Me A Coffee" height="41" width="174" />
</a>

### Matrix
Join the conversation at [Matrix](https://matrix.to/#/#quillpad_community:gitter.im)
or [Gitter](https://gitter.im/quillpad/community?utm_source=badge&utm_medium=badge&utm_campaign=pr-badge)

### Fork Info

Quillpad is a fork of an original app called [Quillnote](https://github.com/msoultanidis/quillnote). The development
stopped on the original app and PR backlogs were not cleared up. The community showed much interest in the app for
continued development and so this fork was
created. https://github.com/msoultanidis/quillnote/issues/177 https://github.com/msoultanidis/quillnote/issues/209

<img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" width="256"/><img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" width="256"/><img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4.png" width="256"/>

## Migration
Backups from [Notally](https://github.com/OmGodse/Notally) can be converted into Quillpad compatible backups using this [python script](https://gist.github.com/nWestie/224d14a6efd00661b5c93040c7511816)

Notes from [Google Keep](https://www.google.com/keep/) can be converted to Quillpad compatible backups using [gk2qp](https://github.com/l0f3n/gk2qp).

## Translations

Please see the [Contributing Guidelines](.github/CONTRIBUTING.md#translations) for information on how to help translate Quillpad!
