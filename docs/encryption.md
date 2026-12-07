# Encryption

What FluidTV encrypts, how, and where the keys live. The code is in
`app/src/main/java/io/github/lin8x/fluidtv/data/Cipher.kt` (backups and sync),
`data/Crypto.kt` (this TV) and `feature/Keys.kt` (keys). FluidTV hasn't been independently
audited. All primitives come from BouncyCastle 1.87 and Android's own crypto; FluidTV implements
none itself. `./scripts/test.sh unit` checks them against published test vectors (NIST, RFC 8452,
RFC 9106, RFC 7748, RFC 7914).

## On this TV

- FluidTV's settings and secrets are encrypted at rest with **AES-256-GCM**, using a
  non-exportable key in the **Android Keystore**, in **StrongBox** (a separate security chip)
  when the box has one, otherwise the TEE.
- PINs and passwords are never stored, only a salted PBKDF2-HMAC-SHA256 hash.

## On your FluidTV server

- Backups and sync changes arrive already encrypted (below); the server can't open them.
- What the server keeps about you itself (linked devices' names and addresses, the sync group's TV
  list, crash reports, and the shared folder's file names and contents) is encrypted at rest with
  AES-256-GCM, a new HKDF-SHA256 key per file, in 64 KiB chunks. The master key can live outside
  the data folder ([self-hosting.md](self-hosting.md#whats-stored)).
- Each linked device proves it holds its own signing key (ECDSA P-256, in the Android Keystore on
  a TV) by signing a one-time challenge on connect.

## Backups and sync: three choices

**Settings › Privacy and security › Encryption › Backups and sync.** The choice applies to new
backups and sync changes. Every file and change records which one it used, so anything made
earlier still opens.

| | Off | Standard (default) | Strong |
| --- | --- | --- | --- |
| Cipher | none (zstd compression only) | AES-256-GCM, 96-bit random nonce | AES-256-GCM-SIV (nonce-misuse resistant), with a new random key for every file |
| PIN stretching (for the optional PIN wrap) | n/a | PBKDF2-HMAC-SHA256, 120,000 rounds | Argon2id, tuned to about 1 second on the box: 32, 64 or 128 MiB depending on its RAM, then passes |
| A new TV gets the group key | sealed with a key from the six words (PBKDF2, 200,000 rounds), through a one-time ticket on your server | same as Off | sealed to the new TV's hybrid **X25519 + ML-KEM-768** key *and* the six words, with AES-256-GCM-SIV |

Strong is slower on small boxes, mostly when you set a PIN (Argon2id) and when a TV joins.

## Keys

- **Group key:** 32 random bytes shared by all your TVs. Backups and sync changes are encrypted with
  it before they leave the TV. On each TV it is sealed with the Keystore key (`files/group.key`).
- **Recovery key:** the same 32 bytes written as 32 words from a 256-word list. Shown after your PIN
  in **Show recovery key**. It opens your backups on a new TV if you forget the PIN.
- **PIN wrap:** with **Protect backups with my PIN** on, each backup also carries the group key
  encrypted with a key stretched from your PIN, stored as `kdf|salt|wrapped|mode`. Older files used
  `salt.wrapped` with PBKDF2 and still open.
- **Device keys (Strong):** each TV has a hybrid key pair (X25519 + ML-KEM-768), sealed with the
  Keystore in `files/device.keys`.
- **Key ID:** HMAC-SHA256 of the label `fluidtv-key-id` under the group key, first 16 hex digits.
  It lets FluidTV tell whether a backup belongs to this group without trying to open it.

### Hybrid key exchange (Strong)

The joining TV sends its public key (32 bytes X25519 + 1184 bytes ML-KEM-768). The other TV makes
an ephemeral X25519 key and an ML-KEM encapsulation, and both sides derive

`HKDF-SHA256(ikm = x25519_secret || mlkem_secret, salt = SHA-256(ciphertext || public key), info = "fluidtv-hybrid-v1")`.

An attacker has to break both X25519 and ML-KEM-768 to learn the secret. The new TV's setup,
including the group key, then travels sealed with `HKDF-SHA256(secret || key from the six words,
info = "fluidtv-join-v2")`, so it stays safe even if someone overheard the words. The one-time
ticket on your server lasts 10 minutes, and the server never sees the key.

## The `.fluidbak` format

Version 2:

```
"FLUIDBAK"  8 bytes
version     1 byte  (2)
mode        1 byte  (0 Off, 1 Standard, 2 Strong)
flags       1 byte  (bit 0: PIN wrap present, bit 1: wrapped file key present)
key ID      UTF string (Java modified UTF-8, 2-byte length)
[PIN wrap]  UTF string
[file key]  2-byte length + AES-GCM-SIV(group key, file key, aad = "FLUIDBAK")
body        Off: the zstd payload
            Standard: AES-256-GCM(group key, payload), aad = the whole header
            Strong: AES-256-GCM-SIV(file key, payload), aad = the whole header
```

Ciphertexts are `nonce (12 bytes) || ciphertext || tag (16 bytes)`. The header is authenticated, so
changing any byte of it, or of the body, makes the file refuse to open.

Version 1 files (`"FLUIDBAK" 1 flags keyID [PIN wrap] AES-GCM(group key, body)`) still open. A file
from a newer FluidTV says so instead of guessing.

## Sync changes

Each change is `e<mode>:` followed by base64 of the sealed JSON, with the key
`HKDF-SHA256(group key, info = "fluidtv-sync-v2")`. Changes without a prefix are from older versions
(AES-GCM with the group key) and still open. Changes carry a hybrid logical clock stamp, so TVs agree
on the order even when their clocks are off.

## What isn't encrypted

- With **Off**, backups and sync changes are only compressed. Use it only for places you control.
- The server sees file sizes, when each TV syncs, TV names you give it, and the files you share with
  your PC through its shared folder.
- Plain FTP sends the place's login unencrypted (the backup is still encrypted). Use FTPS or SFTP.
- The phone remote page is served over plain HTTP on your home network, protected by the pairing
  code.

## Known gaps

- Not audited by a third party.
- Removing a TV from your TVs stops it syncing but doesn't change the group key. To cut a lost TV
  off completely, use **Make a new key** (under the recovery key) and add your other TVs again.
  Old backups keep needing the old key.
