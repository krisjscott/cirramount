# CirraMount

CirraMount provides Linux desktop cloud mounts built with Java 25, JavaFX and rclone/FUSE. Keep multiple connections mounted together: Google Drive, Amazon S3, S3-compatible storage, Microsoft OneDrive, Dropbox, WebDAV and SFTP.

## Install on Linux amd64

Download `cirramount_0.2.0_amd64.deb` and its `.sha256` file from [GitHub Releases](https://github.com/krisjscott/cirramount/releases), then verify and install:

```bash
sha256sum -c cirramount_0.2.0_amd64.deb.sha256
sudo apt install ./cirramount_0.2.0_amd64.deb
cirramount
```

The package bundles Java 25, JavaFX and rclone. A desktop launcher is also installed. `apt` installs the declared Linux libraries, `fuse3` and `libsecret-tools`. The published 0.2.0 package predates the AWS browser sign-in, keyring protection and auto-mount changes described below; use a current source build for those flows.

## Run from source

```bash
cd /home/krisjscott/Documents/Program/Java/CirraMount
./run.sh
```

The delivered folder includes compiled classes, runtime dependencies and the verified Linux amd64 rclone engine. JDK 25 or newer is required. Launch/build scripts select a compatible installation without changing the system Java default. For an explicit choice:

```bash
CLOUDMOUNT_JAVA_HOME=/usr/lib/jvm/jdk-25.0.2-oracle-x64 ./run.sh
```

An `Unsupported major.minor version 67.0` error means an older Java runtime is loading JavaFX. IDE project SDK, run configuration and Maven runner must also use JDK 25+. Rebuild changes with `./build.sh`; Maven and internet access are needed for a clean build.

The host needs `/dev/fuse` and `fusermount3` (the distribution's `fuse3` package on Debian/Ubuntu/Mint). Run CirraMount as your normal user.

To build a Debian package on x86_64 or arm64, run `scripts/package-deb.sh 0.2.0`. On a Fedora-compatible build host with `rpmbuild`, run `scripts/package-rpm.sh 0.2.0`. Use `scripts/setup-rclone.sh` to install the matching rclone binary first. Set `CIRRAMOUNT_RUNTIME_DIR` to an existing matching Java 25 runtime to bundle that runtime; otherwise the scripts create one with `jlink`. Packages and checksums are written to `target/release/`. Only the amd64 Debian path has been built and smoke tested here; see [distribution and footprint](docs/DISTRIBUTION_AND_FOOTPRINT.md).

## Add connections

1. Select **Add storage**, give the connection a name and choose a provider. Multiple connections can use the same provider.
2. For Amazon S3, choose **Sign in with AWS, then choose a bucket** or turn it off to enter a bucket/prefix such as `backups/laptop` and configure access keys or an existing credential profile. S3-compatible storage requires a bucket and its provider endpoint. For other providers the remote folder is optional.
3. Connect through the provider form. OAuth providers open browser consent; additional provider choices appear in a dialog when needed. Setup can be cancelled and has a five-minute timeout per engine operation.
4. Choose an empty local mount folder and a separate cache folder. Save settings, then **Mount**.
5. Select another connection to configure or mount it. Each connection has its own credentials, settings, cache namespace, transfer statistics and recovery state.

| Provider | Connection details |
| --- | --- |
| Google Drive | A Google Desktop app OAuth client, then browser consent. Use **Google app setup…** to import downloaded client JSON once. The sign-in button opens browser consent directly. |
| Amazon S3 | Browser sign-in through AWS CLI, followed by bucket selection; or bucket/prefix, region and access key/secret. Leave both keys blank to use an existing AWS credential profile or role. |
| Other S3-compatible storage | Bucket/prefix, HTTP(S) endpoint, optional region, and the API key pair issued by that storage provider. Uses rclone's generic `Other` provider and path-style addressing; it never loads an AWS credential profile by default. |
| Microsoft OneDrive | Browser authorization, then the account/drive choices returned by rclone. Optional custom app client. |
| Dropbox | Browser authorization; optional custom app client. |
| WebDAV | URL, vendor (`other`, `nextcloud`, `owncloud`), username and password/app password as required by the server. |
| SFTP | Host, port, username, password or private key, optional key passphrase, and an existing `known_hosts` file containing the verified server key. |

Provider policies, permissions and endpoint compatibility still apply. This release offers these seven setup types; it does not expose every backend or advanced flag available in rclone. S3-compatible services with special signing/addressing requirements may need additional integration. SFTP authentication and host verification must already be valid for that server.

### Amazon S3 browser sign-in

The source build's **Sign in with AWS** option uses [AWS CLI v2.32+ browser login](https://docs.aws.amazon.com/cli/latest/userguide/cli-configure-sign-in.html). The AWS identity needs permission for local development (`SignInLocalDevelopmentAccess` for IAM users/roles), `s3:ListAllMyBuckets` to show owned buckets in the picker, and `s3:ListBucket` plus object permissions to use the selected bucket. Buckets shared from another account may need the manual path. The CLI opens the browser and stores a short-lived session under `~/.aws`; CirraMount stores only the generated profile name and chosen bucket in its connection. Use **Sign in with AWS** again if the session expires. CirraMount's Remove/Delete local data actions do not remove AWS CLI profiles or its shared sign-in cache.

Amazon S3 is AWS's object storage. S3-compatible storage is another service or server implementing the S3 API, such as a private S3 server. It needs that service's endpoint and credentials; AWS console sign-in does not authorize it.

Do not enter an AWS root or IAM console password into CirraMount. For Amazon S3, choose the **Amazon S3** provider and complete AWS's own browser sign-in; AWS returns temporary credentials to its CLI profile. The **Other S3-compatible storage** form accepts only that provider's S3 API endpoint and key pair.

### Google app setup

Create a Google Cloud project, enable Drive API, configure consent and create an OAuth client of type **Desktop app**. If in testing, add each signing-in Google account to the test-user list. See the [official client guide](https://rclone.org/drive/#making-your-own-client-id).

Import the downloaded JSON with **Google app setup…**. Only `installed` Desktop credentials are accepted. Alternatively provision `CLOUDMOUNT_GOOGLE_CLIENT_ID` and `CLOUDMOUNT_GOOGLE_CLIENT_SECRET`. The sign-in button uses environment credentials, private `google-oauth.json`, an optional client bundled by the package builder, or the client from the legacy Google account, in that order, with the selected account client as a fallback. It does not open client ID/secret fields. The publisher can bundle a Desktop client using `CIRRAMOUNT_GOOGLE_OAUTH_JSON` during packaging. No publisher client is currently supplied, so this source build still requires one-time app setup. Google verification of the website alone does not fill these values. See [Google OAuth release preparation](docs/GOOGLE_OAUTH_RELEASE.md).

Full Drive scope enables ordinary file reads, uploads, renames and deletes. No real account credentials ship with the app. OneDrive and Dropbox can use rclone's built-in client or custom app credentials.

### Existing Google connection

The original root `rclone.conf`, settings and mount-session descriptor are discovered as a **Google Drive** legacy connection. Their paths and running daemon are preserved; opening the new interface does not migrate or restart that mount. Close the old window and run `./run.sh` again. A file lock prevents two windows from managing the same app data.

## Background mounts, cache and transfers

Closing the window leaves all mounted connections and uploads running. Reopen the app to reconnect to them. **Unmount** affects only the selected connection. Current packages install a user systemd unit; the **Mount at login** control enables it for chosen connections. It starts after user login and retries failures, including a locked keyring. It does not mount before login or enable systemd lingering. The published 0.2.0 package does not contain this unit.

New connections default to a unique `~/Cloud/<name>-<id>` mount folder, a private cache base, 20 GiB cache budget, 72-hour unused age and five-second write-back delay. `full` VFS caching stages writes locally, then uploads after file close and the delay. Cache size is a target, not a hard limit: pending/open files can exceed it. Keep local free space available; rclone also targets 1 GiB minimum free space.

Mount folders must be empty. Mount/cache paths cannot contain one another or overlap another connection's mount/cache location. Canonical path checks include symlinks. Preferences and credentials are locked while a mount is owned. Each successful setup gets a fresh cache identity; old caches are retained and never automatically uploaded to a newly connected account.

The app polls each active mount's `core/stats`, `vfs/stats` and `vfs/queue` every two seconds. The selected connection shows speed, bytes transferred during this mount, queued uploads, cache use and progress. Activity messages identify the connection. Quota is queried about every 30 seconds when mounted; providers without a quota API show it as unavailable. A failed status poll never implies uploads completed.

Unmount refuses pending uploads, transfers, cache errors or insufficient-space states. It uses normal `fusermount3 -u` only on its verified mount, then stops only its verified daemon. Busy files must be closed first. There is no force/lazy-unmount button or process-name-wide kill command. A local save can precede cloud upload: close files and wait for **No transfers pending**.

If a daemon stops unexpectedly, keep its cache and recovery state. Do not kill all rclone processes or delete caches. Detach only the affected mount after closing its files, and recover with the same credentials and cache settings. A detached filesystem is not proof that writes reached the provider. A mount is not a complete offline mirror or a multi-writer conflict-resolution system.

## Credentials and local files

| Location under XDG directories | Contents |
| --- | --- |
| `config/cloudmount/accounts/<id>/account.json` | Name, provider and remote folder; no credentials |
| `config/cloudmount/accounts/<id>/rclone.conf` | That connection's provider credentials/tokens; encrypted when desktop keyring integration succeeds |
| `config/cloudmount/accounts/<id>/settings.json` | Mount/cache preferences |
| `state/cloudmount/accounts/<id>/mount-session.json` | Mount path and verified engine identity; new sessions keep their RC password in the keyring when available |
| `state/cloudmount/accounts/<id>/rclone.log` | Private engine log, rotated at 2 MiB |
| `cache/cloudmount/accounts/<id>/` or chosen cache folder | Retained file data and pending writes, separated by cache identity |
| `config/cloudmount/google-oauth.json` | Optional shared Google Desktop app client |
| `config/cloudmount/auto-mount.json` | Connections opted into login mounting |
| `config/cloudmount/app.lock` | Single-window lock |

Here `config`, `cache` and `state` mean `XDG_CONFIG_HOME`, `XDG_CACHE_HOME` and `XDG_STATE_HOME`, defaulting to `~/.config`, `~/.cache` and `~/.local/state`. Relative XDG values are ignored. The legacy account retains its original files directly under `cloudmount/` in each directory. Existing `cloudmount` data paths, environment variables and test properties remain unchanged for compatibility.

Configuration directories use `0700`, files use `0600`, and replacement writes are atomic. When `/usr/bin/secret-tool` and an unlocked desktop Secret Service are available, new rclone configs are encrypted with rclone's config encryption; its password lives in the keyring. Existing unmounted configs are encrypted on app startup, while active mounts are left running and can be migrated after unmount and reopen. New mount control passwords also live in the keyring. The connection panel reports if a config is still unencrypted. Without keyring tools, the app retains the prior owner-only plaintext format; this is a visible fallback, not equivalent protection. Temporary provider tokens use the user runtime directory or `/dev/shm` where available. Cloud file cache contents are not encrypted by this feature. The app does not change `~/.config/rclone/rclone.conf` or AWS CLI's files under `~/.aws`. Keys/passwords are sent to setup through authenticated loopback RC, never as process arguments. Process PID/start time and FUSE device identity are verified before stopping a saved engine.

**Remove connection** is available only while unmounted and removes its saved credentials/profile. Cloud files and local cache stay intact. Revoke provider authorization separately if needed. Failed/cancelled setup leaves previous credentials untouched; replacement happens only after a real directory read succeeds.

**Delete local data** is available while unmounted. It removes the selected connection, credentials, settings, recovery state and its private cache. For a custom cache folder, it deletes only the current connection's UUID cache directory; unrelated files and older cache namespaces may remain. This can discard unuploaded local changes. Cloud provider files and the local mount folder are not deleted.

## Browser consent page

All OAuth providers use the bundled success/error response page through rclone's configuration template. It has no external assets, escapes provider error text, removes callback query parameters from browser history and sets a no-referrer policy. The response confirms receipt of the callback; the desktop app still finishes verification before offering the mount. Previously opened response tabs are not updated.

## File-manager storage bars

The app displays a quota bar when the provider reports capacity. FUSE also exposes filesystem statistics, but providers without quota support may return synthetic filesystem sizes; these are not a measured cloud quota. Nemo 6.6.3 suppresses sidebar bars for no-volume mounts including these FUSE mounts. The optional version-specific patch in `integrations/nemo/` was checked against upstream source but is not built or installed.

## Tests and limits

```bash
mvn test
mvn -Dcloudmount.test.fuse=true test
```

Tests use synthetic credentials, local HTTP fixtures and temporary local FUSE backends, never real cloud accounts. They verify S3 signing/bucket paths, WebDAV authentication/password obscuring, atomic credential replacement, OAuth denial, independent mounts, reconnection, busy-file refusal, transfer/error parsing, settings permissions and legacy discovery. See `docs/VERIFICATION.md` for the tested boundaries. Real provider consent, uploads and server-specific compatibility require the user's accounts.

An isolated UI preview must set all three XDG paths:

```bash
xvfb-run -a env XDG_CONFIG_HOME=/tmp/cirramount-preview/config \
  XDG_CACHE_HOME=/tmp/cirramount-preview/cache XDG_STATE_HOME=/tmp/cirramount-preview/state \
  ./run.sh --smoke-output=/tmp/cirramount-preview.png
```

## Engine provenance

`tools/rclone` in this checkout is official rclone 1.76.0 Linux amd64, MIT licensed (`tools/RCLONE-LICENSE.txt`). The archive SHA-256 matched published HTTPS SHA256SUMS: `b00f00b3266c3764413afe599d3ec316f6f43b3e0ea8a0bc1d186d2133e46df7`. `scripts/setup-rclone.sh` fetches the pinned release for the current supported CPU. [rclone documentation](https://rclone.org/).
