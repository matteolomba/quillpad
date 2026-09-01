# Changelog

Tutte le modifiche notevoli a questo progetto sono documentate qui.

Formato basato su [Keep a Changelog](https://keepachangelog.com/it/1.0.0/),
versionamento [Semantic Versioning](https://semver.org/lang/it/).

## [Unreleased]

### Added
- Backend WebDAV nativo (`WebDavBackend`) su `ISyncBackend`: `PROPFIND` list, `GET`/`PUT`/`DELETE` file `.md`, ETag + `Last-Modified`, tolleranza conflitti 1 s, `MKCOL` auto
- Configurazione dual-URL (casa/fuori) con rilevamento host locale via `NetworkReachability` (isReachable + TCP 80/443/5006/8080, timeout 1.5 s)
- Modalità certificato WebDAV: `SYSTEM` / `TRUST_ALL` (self-signed) / `PINNED` SHA-256 (hex, `:` o `sha256/<base64>`)
- UI sync: sezione WebDAV in `SyncSettingsFragment`, dialog per URL casa/fuori, host rilevamento, account, cartella, pin, clear; `WebDavViewModel`
- `CloudService.WEBDAV` + `WebDavTrustMode` enum, chiavi `PreferenceRepository` cifrate
- `WebDavClientProvider` con cache client e `HttpLoggingInterceptor`
- Docs: README sezione WebDAV con esempi Synology/OMV/TrueNAS/Nextcloud e troubleshooting

### Changed
- `BackendProvider` ora combina anche `WebDavConfig`; `SynchronizeNotes` mappa `WEBDAV` via `storageUri`; `ConnectionManager` considera `WEBDAV` come servizio di rete
- `MainActivity` drawer header gestisce `WEBDAV`

## [1.5.13] - 2026-09-01
- Versione upstream
