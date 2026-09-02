# Changelog

Tutte le modifiche notevoli a questo progetto sono documentate qui.

Formato basato su [Keep a Changelog](https://keepachangelog.com/it/1.0.0/),
versionamento [Semantic Versioning](https://semver.org/lang/it/).

## [Unreleased]

### Added
- Backend WebDAV nativo (`WebDavBackend`) su `ISyncBackend`: `PROPFIND` list, `GET`/`PUT`/`DELETE` file `.md`, ETag + `Last-Modified`, tolleranza conflitti 1 s, `MKCOL` auto
- Configurazione dual-URL (casa/fuori) con rilevamento host locale via `NetworkReachability` (isReachable + TCP 80/443/5006/8080, timeout 1.5 s)
- Modalità certificato WebDAV: `SYSTEM` / `TRUST_ALL` (self-signed) / `PINNED` SHA-256 (hex, `:` o `sha256/<base64>`)
- Backend SMB nativo (`SmbBackend`) via `smbj 0.13.0` + `bouncycastle` (SMB2/3, pure Java): `list`/`openFile` read/write/delete, `lastModified:size` come ETag
- `SmbConfig` con host/share/path/username/password/domain, `effectivePath` e `smbUrl`
- UI sync: sezioni WebDAV e SMB in `SyncSettingsFragment`, dialog per URL/host/share/path/account, `WebDavViewModel` + `SmbViewModel`
- `CloudService.WEBDAV` + `SMB` + `WebDavTrustMode` enum, chiavi `PreferenceRepository` cifrate (`SMB_HOST/SHARE/PATH/...`)
- `WebDavClientProvider` con cache client e `HttpLoggingInterceptor`; `SmbBackend` con `SMBClient` per-operazione e `withShare` helper
- Test: `WebDavBackendTest` + `SmbBackendTest` con CRUD reale su `wsgidav` (8181) e `dperson/samba` (445), `Assume` se server non disponibile, `isReturnDefaultValues=true` per `Log`
- Docs: README sezioni WebDAV + SMB con esempi Synology/OMV/TrueNAS/Nextcloud e troubleshooting

### Changed
- `BackendProvider` ora combina `WebDavConfig` + `SmbConfig` via `Quad` + `combine`; `SynchronizeNotes` mappa `WEBDAV`/`SMB` via `storageUri`; `ConnectionManager` considera entrambi come servizi di rete
- `MainActivity` drawer header gestisce `WEBDAV` e `SMB`
## [1.5.13] - 2026-09-01
- Versione upstream
