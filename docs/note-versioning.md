# Versioni locali delle note + conflitti sync

## Rilevamento conflitti (implementato)

- Ogni sync convergente (push riuscita, pull applicata, import TITLE) registra
  nella mapping `lastSyncedHash` (SHA-256 titolo + contenuto) e `lastSyncedAt`.
- Al sync successivo, remoto più nuovo + hash locale diverso + remoto cambiato
  dopo l'ultimo sync → `NoteAction.Conflict`: snapshot del locale, nessuno
  overwrite, stato CONFLICT nel tracker (con lato remoto in memoria).
- Mapping senza hash (pre-upgrade) → comportamento precedente, mai falsi conflitti.
- Risoluzione dal dialog nota: Tieni mia (push), Usa remota (pull), Tieni
  entrambe (duplica locale + pull remota). Perso il tracker in memoria, il
  conflitto si ri-rileva al sync dopo.
- Limite noto: remoto-cancellato vs locale-modificata va nel cestino (con snapshot),
  senza dialog. Da valutare.

## Versioni locali (implementato)

- Snapshot prima di overwrite/delete sync e prima di ogni restore (`LOCAL_UPDATE` /
  `LOCAL_DELETE`), cap 5 per nota, prune a ogni insert.
- Lista nel dialog stato sync con data e origine; tap → anteprima → ripristino
  (push immediato). Lo snapshot non fa mai fallire la sync.
- Niente più cascata: delete definitiva e svuotamento cestino lasciano le versioni,
  che restano 30 giorni (`RETENTION_DAYS`) con purge best-effort a ogni sync e
  delete. Delete vince sempre (decisione 2026-09-06): niente resurrezioni.
  Ripristino da versione di nota sparita: possibile ma senza UI (prossimo passo).

## Taccuini via metadata + garanzie local-first (implementato)

- Assegnazioni in `.quillpad-meta.json` (nome-file → nome taccuino), match per
  nome normalizzato (trim, max 128, mai vuoti); taccuini mancanti creati al pull.
- Il sync non cancella MAI organizzazione locale: voce assente o nome vuoto
  nel meta → assegnazione locale intatta; meta cancellato sul server →
  ricostruito dal locale (self-healing); FK `SET_NULL`, niente dangling.
- Asimmetria nota e voluta: togliere una nota dal taccuino qui rimuove la voce
  remota, ma gli altri dispositivi tengono la loro assegnazione finché non
  la cambiano (sicuro contro perdite, mai contro divergenze temporanee).
- Note nuove: i taccuini viaggiano dal sync successivo al push (mapping prima).

## Ancora aperto
1. Export versioni; retention 30 giorni attiva (purge a ogni sync/delete).

## Audit sicurezza sync (2026-09-04, verificato sul codice)
| Area | Esito |
|---|---|
| Parsing PROPFIND XXE | Fix: `DocumentBuilderFactory` con `disallow-doctype-decl`, entità esterne off, XInclude off. Test: `WebDavSecurityTest` (DOCTYPE rifiutato, XML valido parsato). |
| Traversal via titolo nota | Fix: filename WebDAV/SMB con `/ \ ..` neutralizzati; SMB già sanificava `:*?"<>|`. |
| Credential leak via href assoluti | Fix: `resolveHref` accetta href assoluti solo same-origin (protocollo/host/porta); gli altri vengono ripiegati sotto la collection. Test dedicato. |
| Auth SMB mai eseguita | Fix: `withShare` chiamava `connect` ma mai `connection.authenticate(ac)` — `session` restava null e ogni operazione falliva. Ora autentica, poi azzera il char[] password. |
| Segreti in memoria/log | `WebDavConfig`/`SmbConfig.toString()` con password `[REDACTED]`; password SMB usata come `CharArray` azzerato dopo l'auth; credenziali lette da `getEncryptedString`. |
| TLS | Default system trust; trust-all e fingerprint solo su scelta esplicita (`WebDavTrustMode`); `HttpLoggingInterceptor` senza body (verificato in `WebDavClientProvider`). |
| Conflitti (412 overwrite) | Superato: rilevamento hash + UI risoluzione (vedi sopra). Snapshot restano come rete di sicurezza. |
