# Architecture

```mermaid
flowchart TB
    UI[JavaFX window and connection sidebar] --> Accounts[AccountStore: profile discovery and isolation]
    UI --> Setup[ProviderSetup: guided configuration]
    UI --> Registry[MountRegistry: independent controllers and path checks]
    Accounts --> Profiles[Private per-connection metadata and settings]
    Setup --> RCSetup[Temporary authenticated rclone RC server]
    RCSetup --> Browser[OAuth consent and provider choices]
    RCSetup --> Verify[Real directory read]
    Verify --> Credentials[Atomic per-connection rclone.conf]
    Credentials --> Keyring[Secret Service key for rclone config encryption]
    Login[User systemd unit] --> Headless[AutoMountMain]
    Headless --> Registry
    Registry --> A[MountService A]
    Registry --> B[MountService B]
    A --> DA[Independent rclone daemon A]
    B --> DB[Independent rclone daemon B]
    DA --> FA[FUSE mount and cache A]
    DB --> FB[FUSE mount and cache B]
    DA --> Cloud[Google Drive / S3 / OneDrive / Dropbox / WebDAV / SFTP]
    DB --> Cloud
    A --> Status[Authenticated RC: transfers and optional quota]
    B --> Status
    Status --> UI
```

`CloudAccount` is a nonsecret descriptor with a UUID, name, provider and remote folder. `AccountStore` scopes config,
cache and state under that ID. Each scoped config keeps the same internal remote name `cloudmount`; the files and engine
processes are separate, so accounts cannot overwrite one another. The original root Google credentials/settings/state
remain a legacy profile at their existing paths. No automatic data migration or daemon restart occurs.

`Provider` supplies curated forms and validation for seven setup types. Google app-client configuration can be imported
once through `OAuthClientStore`. S3 supports supplied credentials or the AWS credential chain; S3-compatible endpoints
use generic provider/path-style addressing. SFTP requires an existing known-hosts file.

`ProviderSetup` starts a temporary authenticated loopback `rclone rcd` against a staged private config. Setup staging
uses the user runtime directory or `/dev/shm` when available. It drives
`config/create` and `config/update` with rclone's noninteractive state machine, passing answers back from JavaFX
dialogs. Long operations are asynchronous RC jobs. The app handles the local-browser choice and surfaces the allowlisted
loopback URL from `config/oauthstatus`. The bundled response template applies to every OAuth backend. Setup checks an
actual directory read, stops its own setup server, encrypts the config when a desktop keyring is available, and atomically replaces credentials. Cancellation/failure retains the
old config. A fresh cache identity prevents cross-account cache reuse after reconnection.

`MountRegistry` owns one controller per connection. It checks canonical local paths against all saved profiles,
preventing mount overlap and mount/cache nesting even through symlinks. Each `MountService` launches an independent
`rclone mount --daemon`, passing the chosen remote folder and volume name. Its private `MountSession` records settings,
a unique FUSE device, PID and process start time. New sessions store their RC password in the desktop keyring when
available; older session descriptors are migrated on restore. Restoring validates filesystem ownership and process
identity; explicit unmount checks writes and detaches/stops only that verified engine. Closing JavaFX does not signal
mount daemons.

Background operations run on Java virtual threads. Transfer polling is independent per account, bounded to one in-flight
poll per connection, with JavaFX updates through `Platform.runLater`. Quota uses `operations/about`; failure/unsupported
capacity remains unknown without disabling transfer monitoring. `TransferSnapshot` combines active operations, disk
cache state and queued uploads. UI getters do not wait on the mount controller's network-operation lock.

`AutoMountStore` tracks which connections start at login. The packaged user systemd service calls `AutoMountMain`,
which takes the same app lock as the GUI, restores existing mounts and starts only opted-in connections. The GUI also
starts opted-in connections if it wins that lock at login. Failed service starts are retried. No boot-time lingering
is enabled.

`SettingsStore` and `PrivateFiles` write preferences/credentials atomically with owner-only permissions. On desktops
with `secret-tool` and a working Secret Service, `ConfigSecurity` encrypts rclone config files and retrieves their
password without putting it in arguments. Without this service, owner-only plaintext remains a visible fallback.
Secrets are absent from process arguments. The app has a single-window file lock. It never changes the user's global
rclone config. Caches survive unmount, connection removal, errors and restarts.

Contracts: [rclone configuration RC API](https://rclone.org/rc/#config-create), [configuration state machine](https://github.com/rclone/rclone/blob/v1.76.0/fs/backend_config.go), [mount](https://rclone.org/commands/rclone_mount/), [JavaFX](https://openjfx.io/).
The old `GoogleDriveService` remains for compatibility tests; the frontend now uses generic `ProviderSetup`.
