# Releasing

All modules are released together to Maven Central (namespace `io.github.svene`, verified) through the Central
Portal with `central-publishing-maven-plugin`. Deployments are uploaded and validated, but **not** published
automatically (`autoPublish=false`): you publish them on https://central.sonatype.com/publishing/deployments.

## One-time setup

1. **Central user token**: on https://central.sonatype.com, open Account, then "Generate User Token". Put it in
   `~/.m2/settings.xml`:

   ```xml
   <settings>
     <servers>
       <server>
         <id>central</id>
         <username>TOKEN_USERNAME</username>
         <password>TOKEN_PASSWORD</password>
       </server>
     </servers>
   </settings>
   ```

2. **GPG key**: generate one, then publish the public key to a keyserver that Central checks:

   ```
   gpg --full-generate-key
   gpg --list-secret-keys --keyid-format=long
   gpg --keyserver keyserver.ubuntu.com --send-keys <KEY_ID>
   ```

3. **CI secrets**: the release workflow uses these repository secrets:
   - `CENTRAL_TOKEN_USERNAME` and `CENTRAL_TOKEN_PASSWORD`: the user token.
   - `GPG_PRIVATE_KEY`: the output of `gpg --armor --export-secret-keys <KEY_ID>`.
   - `GPG_PASSPHRASE`: the key's passphrase.

## Before a release: try the snapshot in the Scaffolder

A version on Maven Central can't be changed, so first try the change in the
[Scaffolder](https://github.com/svene/2026-11-29_tta-scaffolder) as a local snapshot:

1. Here, `mvn install` puts the current `X.Y.Z-SNAPSHOT` into `~/.m2`.
2. In the Scaffolder, run each state that the change affects against it:

   ```
   MAVEN_ARGS="-Dtta-libs.version=X.Y.Z-SNAPSHOT" bin/matrix <state>
   ```

   Generated projects take the version of all the libraries from the property `tta-libs.version`, so no template
   changes.
3. If something is missing, fix it here and repeat.
4. Release only once those states pass.

`~/.m2` holds one build per snapshot version: if two branches install the same one, the last wins.

## A release

```
mvn versions:set -DnewVersion=0.1.0 -DgenerateBackupPoms=false
git commit -am "Release 0.1.0" && git tag v0.1.0
mvn -Prelease deploy            # or push the tag: .github/workflows/release.yml runs the same
mvn versions:set -DnewVersion=0.2.0-SNAPSHOT -DgenerateBackupPoms=false
git commit -am "Next development version" && git push && git push --tags
```

Then publish the validated deployment on the Central Portal. The `release` profile adds sources, javadoc and
signatures. `tta-validation-processor-it`, `tta-validation-dev-it` and the modules `*-native-it` are excluded from the upload.

To check the profile without signing or uploading: `mvn -Prelease verify -Dgpg.skip`.
