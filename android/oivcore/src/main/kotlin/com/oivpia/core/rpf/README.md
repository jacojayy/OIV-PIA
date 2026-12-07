# RPF engine (com.oivpia.core.rpf)

Pure Kotlin/JVM port of CodeWalker's RPF7 archive engine. No Android APIs.

## Files

- `RpfModel.kt` — `RpfEncryption`, entry hierarchy, `RpfResourcePageFlags`, JenkHash.
- `RpfFile.kt` — header read/write, extraction, lookup, create/delete/rename,
  child-archive support, AES/NG header encryption, deflate.
- `io/DataIo.kt` — `DataReader` / `DataWriter` (C# primitive semantics).
- `GtaKeys.kt` — runtime key recovery from the user's executable (SHA1 search).
- `GtaCrypto.kt` — AES-256-ECB/NoPadding and NG block cipher (decrypt).
- `GtaKeyHashes.kt` — SHA1 hashes only; **no key bytes are stored in this repo**.

## Public API (DESIGN.md)

`RpfEncryption`, `RpfEntry`, `RpfDirectoryEntry`, `RpfFileEntry`,
`RpfBinaryFileEntry`, `RpfResourceFileEntry`, `RpfFile` (with companion
`createNew`, `createDirectory`, `createFile`, `deleteEntry`, `findChildArchive`,
`ensureValidEncryption`, `setEncryptionType`, `compressBytes`), and `GtaKeys`.

Extra helpers: `RpfFile.createNew(dir, name, encryption)` for nested archives,
`RpfFile.createFileFromSource(...)` for streaming large payloads,
`RpfFile.renameEntry/renameArchive`, `RpfFile.isValidEncryption`, `close()`.

## Known gaps

- NG **encryption** (writing NG headers) is intentionally unsupported; call
  `ensureValidEncryption(file)` to convert to OPEN. NG decryption is supported.
- Resource payloads are returned as raw decompressed RSC data; no PSO/XML
  decompile/recompile lives here (belongs to the engine layer).
- Entry data is byte-array based except `createFileFromSource`, which streams
  payloads >16 MiB uncompressed (matching CodeWalker's >0xFFFFFF fallback).
