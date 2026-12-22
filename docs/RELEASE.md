# Publish Zwielicht RSS on GitHub

## 1.1.0 distribution files

Publish only `Zwielicht-RSS-1.1.0-arm64.apk` signed by the production identity and its matching `.apk.sha256` file. The unsigned build is signing input. The separately signed preview exists for in-place testing. Both have version code 24.

## Updating a repository that already contains 1.0.0

Keep your signing identity, Git history and release configuration. With a clean working tree based on the maintenance commit on main, place the patch one directory above the repository. Check the patch before applying it. If you customized the same files, reconcile the differences with the complete source ZIP first.

```powershell
git status --short
git apply --check ../Zwielicht-RSS-1.1.0.patch
git apply --index ../Zwielicht-RSS-1.1.0.patch
git diff --cached --check
git diff --cached --stat
```

Follow the README build and test steps. Commit the reviewed changes and push the branch when ready. Skip sections 1 and 2. The tag for this release is `v1.1.0`. Keep the earlier v1.0.0 tag intact.

## 1. Create an empty repository

| Field | Value |
| --- | --- |
| Owner | `Licht-Kreis` |
| Repository | `Zwielicht-RSS` |
| Description | A Rust-powered RSS and Atom reader for Android with Metro and Fluent themes, media galleries, offline reading, and resizable home-screen widgets. |
| Homepage | https://licht-kreis.github.io/archive/ |
| Visibility | Public for public releases and the built-in update checker |
| Branch | `main` |
| Topics | `android`, `rss`, `atom`, `feed-reader`, `rust`, `kotlin`, `metro-ui`, `fluent-design`, `offline-first`, `android-widget`, `foldables` |
| Add README | Off. A complete README with screenshots is in the source package. |
| Add .gitignore | None. The source includes one. |
| License | None until the owner chooses licensing terms. A public repository alone does not grant a general reuse license. |

Use the **source ZIP only**. Extract it to a new folder. The root should contain `Cargo.toml`, `app`, `.github`, `gradle`, `scripts` and `README.md`. Keep APKs, patches, unencrypted backups, signing credentials, SDKs and unrelated workspace files outside the folder. Use Git to preserve hidden files.

## 2. Push the source

In Windows PowerShell, run these commands from the extracted root. They assume an empty remote and a configured Git identity. Check the staged list before committing.

```powershell
git init -b main
git add .
git update-index --chmod=+x gradlew
git status --short
git commit -m "Prepare Zwielicht RSS 1.1.0"
git remote add origin https://github.com/Licht-Kreis/Zwielicht-RSS.git
git push -u origin main
```

Open **Actions → Android checks and release**. Main pushes and pull requests run tests and compile the app. A main push alone does not publish an APK. Review the checks before proceeding. If GitHub requires a workflow permission for your credential, use a GitHub sign-in authorized to push workflow files.

## 3. Protect signing

Use a dedicated RSS signing key. Keep the keyboard signing identity separate. If you have already shipped `org.lichtkreis.rss`, recover the original signing identity before publishing an update.

Install Python 3.10 or later and JDK 17. Make `keytool` available through `JAVA_HOME` or PATH. Run the following only for a new production identity.

```powershell
python scripts/release.py init
python scripts/release.py fingerprint
```

The tool prompts locally for a password and creates `%USERPROFILE%\.zwielicht\rss-release.p12` outside the project. Store encrypted backups of the keystore and password separately. Record the public SHA-256 certificate fingerprint. Never commit credentials or send them through chat.

### Option A. GitHub Actions signing

1. In repository **Settings → Environments**, create `production`. Restrict deployments to tags matching `v*`. Restrict who may create or modify release tags in repository rulesets. Where available, require a trusted reviewer. Review changes to workflows before approving releases.
2. Install GitHub CLI, authenticate with `gh auth login`, and verify the account with `gh auth status`. It needs permission to manage this repository's environment secrets and variables.
3. Run the command below only if you want GitHub-hosted signing. It asks for the repository name before sending credentials to the production environment.

```powershell
python scripts/release.py configure-github
```

The script sets `RSS_KEYSTORE_BASE64`, `RSS_KEY_ALIAS`, `RSS_STORE_PASSWORD` and `RSS_KEY_PASSWORD` as environment secrets. It sets `RSS_CERT_SHA256` as a public environment variable containing 64 hex characters without colons. The PKCS12 alias is `zwielicht-rss`. The key and store use the same password. If using an existing key with another alias, configure the four secrets and fingerprint manually.

### Option B. Sign locally

The repository also supports keeping the private key exclusively on your machine. Install Android Build Tools 35.0.0. From the project root, pass the full path to the unsigned production APK or omit `--apk` after building an unsigned release locally.

```powershell
python scripts/release.py sign --apk "C:\Releases\Zwielicht-RSS-1.1.0-arm64-unsigned.apk"
```

The script validates the package and version, signs it and verifies the signing certificate and alignment. It writes the APK and its SHA-256 checksum next to the input. Check the certificate independently before distributing. For manual releases disable the automated publish job before pushing tags, for example by replacing its job-level `if` condition with `if: false`. Create a stable release for tag `v1.1.0`, use the text in [1.1.0.md](1.1.0.md), and attach only the signed APK and its matching checksum. Mark it as the latest release.

## 4. Publish 1.1.0 when ready

With Option A configured and the reviewed commit checked out, run the following only when you intend to publish. A pushed tag starts the production workflow.

```powershell
git tag -a v1.1.0 -m "Zwielicht RSS 1.1.0"
git push origin v1.1.0
```

The workflow checks the Git tag against Gradle and Cargo, builds and tests without signing secrets, then signs in the production environment. It checks the certificate against the pinned fingerprint, verifies the application ID, version and alignment, and uploads the APK and checksum. RC tags are marked **Pre-release** with Latest disabled. Verify both assets and their hashes from the finished release. Use the migration guide for preview installations.

For this release use version code 24. The workflow uses the [1.1.0 notes](1.1.0.md) and marks the stable release as Latest. After publishing, check the signed APK on a fresh device and restore a preview backup in the production app. The optional updater checks stable releases only. For the next release increase the version code, update Gradle, Cargo, the in-app version and network user agent, and add the matching release notes.

## References

[Android app signing](https://developer.android.com/studio/publish/app-signing) · [APK verification](https://developer.android.com/tools/apksigner) · [GitHub environment secrets](https://cli.github.com/manual/gh_secret_set) · [GitHub prereleases](https://cli.github.com/manual/gh_release_create)
