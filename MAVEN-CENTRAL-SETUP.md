# Maven Central publishing: one-time setup

A record of how publishing to Maven Central was set up on 2026-12-18 for this repo (see
[#1](https://github.com/svene/2026-12-18_tta-libs/issues/1)). It is written so the setup can be checked later or
done again, also for another project. How a release is made is in [RELEASING.md](RELEASING.md).

Nothing secret is in this file. The secrets themselves are in three places only: `~/.m2/settings.xml`, the GitHub
repository secrets, and Bitwarden.

## Overview

| Piece | Where it lives | Used for |
|---|---|---|
| Central Portal account, namespace `io.github.svene` | https://central.sonatype.com | owning the `groupId` |
| User token | `~/.m2/settings.xml` (server id `central`), GitHub secrets `CENTRAL_TOKEN_USERNAME` / `CENTRAL_TOKEN_PASSWORD` | uploading deployments |
| GPG key `7B0FDAE100BADE384211AF92A2FFF1A8F46FACDE` | `~/.gnupg`, GitHub secrets `GPG_PRIVATE_KEY` / `GPG_PASSPHRASE`, Bitwarden | signing the artifacts |
| Public key | keyserver.ubuntu.com | Central checks the signatures against it |
| Revocation certificate | `~/.gnupg/openpgp-revocs.d/`, Bitwarden | invalidating the key if it leaks |

## 1. Central Portal account and namespace

The account on https://central.sonatype.com owns the namespace `io.github.svene`, verified 2026-12-18. A
namespace `io.github.<github-user>` is verified with the GitHub account: either by signing up through GitHub, or by
creating a temporary public repository whose name is the verification key the Portal shows. Any other namespace
(a domain of your own) is verified through a DNS TXT record instead.

The same account and namespace cover every future artifact under `io.github.svene`. Only a new namespace needs a
new verification.

## 2. User token

The build does not log in with the account's password. It uses a user token.

1. Sign in at https://central.sonatype.com and open https://central.sonatype.com/usertoken (Account, then
   "Generate User Token").
2. The token is a username and password pair, **shown only once**. Copy both before closing the dialog.
3. Put them in `~/.m2/settings.xml`, readable only by you (`chmod 600 ~/.m2/settings.xml`):

   ```xml
   <settings>
     <servers>
       <!-- The id must stay "central": central-publishing-maven-plugin looks for it by default. -->
       <server>
         <id>central</id>
         <username>TOKEN_USERNAME</username>
         <password>TOKEN_PASSWORD</password>
       </server>
     </servers>
   </settings>
   ```

4. Put the same pair into the repository's GitHub secrets (see [step 5](#5-github-repository-secrets)).

To replace the token, generate a new one, then update `settings.xml` and both secrets. Generating a new token
invalidates the old one.

## 3. GPG signing key

Central rejects artifacts without a valid signature (`.asc` next to every file).

- GnuPG 2.4.4, key RSA 4096, valid 3 years.
- Fingerprint `7B0FDAE100BADE384211AF92A2FFF1A8F46FACDE` (long key id `A2FFF1A8F46FACDE`), primary key `[SC]`
  plus an encryption subkey `[E]`. Both expire **2029-12-17**.
- The fingerprint is the key's unique name: a hash of the public key, not a secret. Commands and keyservers refer
  to the key by it.

Choose the passphrase **before** starting: the interactive `gpg --full-generate-key` timed out while the
passphrase prompt was open (nothing was left behind; it just had to be started again). The non-interactive command
asks only for the passphrase:

```
gpg --quick-generate-key "Full Name <email>" rsa4096 default 3y
gpg --list-secret-keys --keyid-format=long      # shows the fingerprint
```

Generating the key also writes a revocation certificate to
`~/.gnupg/openpgp-revocs.d/<fingerprint>.rev`.

## 4. Publish the public key

```
gpg --keyserver hkps://keyserver.ubuntu.com --send-keys 7B0FDAE100BADE384211AF92A2FFF1A8F46FACDE
```

Check that it arrived (it can take a minute):
https://keyserver.ubuntu.com/pks/lookup?op=index&search=0x7B0FDAE100BADE384211AF92A2FFF1A8F46FACDE

## 5. GitHub repository secrets

The release workflow of a repo needs four repository secrets (GitHub: Settings → Secrets and variables →
Actions → New repository secret, or `gh secret set`, which prompts for the value so it never lands in the shell
history):

| Secret | Value |
|---|---|
| `CENTRAL_TOKEN_USERNAME` | the token's username |
| `CENTRAL_TOKEN_PASSWORD` | the token's password |
| `GPG_PRIVATE_KEY` | the armored secret key |
| `GPG_PASSPHRASE` | the key's passphrase |

```
gh secret set CENTRAL_TOKEN_USERNAME -R svene/<repo>
gh secret set CENTRAL_TOKEN_PASSWORD -R svene/<repo>
gpg --armor --export-secret-keys 7B0FDAE100BADE384211AF92A2FFF1A8F46FACDE | gh secret set GPG_PRIVATE_KEY -R svene/<repo>
gh secret set GPG_PASSPHRASE -R svene/<repo>
gh secret list -R svene/<repo>                  # names only, values are never shown
```

Set in this repo on 2026-12-18.

## 6. Backup in Bitwarden

The key exists on one machine only, so it is backed up in Bitwarden, as three items:

1. A note (German UI: **Neu → Notiz**) with the armored secret key, from `-----BEGIN PGP PRIVATE KEY BLOCK-----` to
   the END line. Export it straight to the terminal, so no file is written:
   `gpg --armor --export-secret-keys 7B0FDAE100BADE384211AF92A2FFF1A8F46FACDE`.
2. A second note with the **whole** revocation certificate, including the explanation at the top and the leading
   colon in `:-----BEGIN PGP PUBLIC KEY BLOCK-----`. The colon is there on purpose so that an accidental import
   does not revoke the key.
3. The passphrase.

Two notes, not one: a Bitwarden note holds at most 10,000 characters after encryption, and the key alone is
about 7 KB. Don't use the item type "SSH-Schlüssel": it is for SSH keys only.

If a key file was exported to disk, delete it afterwards with `shred -u <file>`.

## Doing it again

- **Another repo under `io.github.svene`**: reuse the token and the key. Only [step 5](#5-github-repository-secrets)
  is needed for the new repo.
- **Another machine**: import the key from Bitwarden (`gpg --import`, paste the armored block), and copy
  `~/.m2/settings.xml`.
- **A new namespace**: verify it on the Portal ([step 1](#1-central-portal-account-and-namespace)); token and key
  stay the same.

## Upkeep

- **Before 2029-12-17**, extend the key instead of making a new one:

  ```
  gpg --quick-set-expire 7B0FDAE100BADE384211AF92A2FFF1A8F46FACDE 3y
  gpg --quick-set-expire 7B0FDAE100BADE384211AF92A2FFF1A8F46FACDE 3y '*'   # the subkey
  gpg --keyserver hkps://keyserver.ubuntu.com --send-keys 7B0FDAE100BADE384211AF92A2FFF1A8F46FACDE
  ```

  Then update `GPG_PRIVATE_KEY` in every repo and the key note in Bitwarden: the old copies still carry the old
  expiry date.
- **If the key leaks**: remove the colon from the revocation certificate, `gpg --import` it, send the key to the
  keyserver again, then make a new key and repeat steps 3 to 6.
- **If the token leaks**: generate a new one ([step 2](#2-user-token)).
