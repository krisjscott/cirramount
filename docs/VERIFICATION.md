# Verification

## v0.3.0 release (2026-12-06)

The Maven suite passed with local loopback access: 41 tests passed and two opt-in FUSE tests were skipped. The amd64 Debian package passed checksum and metadata checks and launched under isolated Xvfb with a captured 1280×900 screenshot. The published package includes the login mount systemd unit and keyring dependency. Live cloud sign-in, hardware FUSE mounting, arm64 and RPM packaging were not exercised for this release.

## Keyring, login mount and packaging source update (2026-11-29)

`mvn -q test` passed when run with permission for the test suite's local loopback sockets. The focused `ConfigSecurityTest` exercised rclone config encryption, keyring command retrieval, reopening the encrypted config and removal of the synthetic keyring entries. `AutoMountStoreTest` exercised per-account preferences and rollback when systemd enable fails. The headless `./run.sh --mount-enabled` command exited successfully with isolated empty XDG directories. `systemd-analyze verify packaging/cirramount-automount.service` passed.

The amd64 Debian package built with the new unit and `libsecret-tools` dependency. Its archive metadata and contents were inspected; an isolated Xvfb smoke run reached the UI. RPM and arm64 builds remain unverified because this host has no `rpmbuild` or arm64 builder. The host also lacks `/dev/fuse`, so a live auto-mounted FUSE connection was not tested. A production Google OAuth client and Google's verification are still outstanding.

The host has no installed `secret-tool` or desktop Secret Service for a real keyring exchange. The keyring integration test used a synthetic `secret-tool` executable; a real GNOME Keyring/KWallet session remains to be tested. The test fallback deliberately leaves plaintext configs on systems without the keyring tool, and the UI reports that state.

Validated on this Linux Mint amd64 host with Java 25.0.2, JavaFX 25.0.2 and bundled rclone 1.76.0.

## Multi-connection release

The Maven package build passed **33 tests with zero failures, errors or skips**, including the opt-in FUSE suite (`-Dcloudmount.test.fuse=true`). Tests use temporary directories and synthetic credentials; no real cloud account is touched.

- Multiple accounts receive separate profile, settings, credentials, cache and recovery paths. Legacy Google discovery preserves original credential and session bytes.
- Canonical mount/cache overlap checks catch nested paths and symlinks across connections. Removal refuses an owned mount session.
- Real rclone RC configuration commits a local alias only after a successful directory read, preserves previous credentials on failure, and removes setup staging directories.
- A local WebDAV HTTP fixture verifies actual PROPFIND and Basic authentication and checks stored password obscuring. A local S3 fixture verifies the selected bucket path and signed requests using the supplied test key.
- Real rclone guided configuration for Google Drive, OneDrive and Dropbox reaches the local browser consent endpoint. A synthetic denial renders the custom page and retains previous credentials. These tests do not exchange a real authorization code or access provider APIs.
- Two simultaneous real FUSE mounts read different local backends. Unmounting one leaves the other running and readable; a new registry reconnects to the survivor.
- Another real mount test launches from a separate JVM, waits for that creator JVM to exit, then reconnects, reads/writes, waits for upload, verifies filesystem capacity, refuses busy/open files and safely unmounts.
- Existing tests cover authenticated control API rejection, retained startup descriptors, stale PID reuse, credential replacement, token parsing, transfer queues/cache errors, settings permissions, argument boundaries, timeouts and Google client JSON validation.

An isolated Xvfb walkthrough used **eight synthetic profiles**, including two Google accounts, and opened all seven provider forms. Account switching, the Add storage dialog, all provider choices, minimum-width layout and normal window close passed. The selected-account view, setup form and Add dialog were visually inspected. These screenshot profiles are UI fixtures, not connected user accounts. All XDG config/cache/state directories were isolated from the user's real data. The empty-state preview also uses fresh app directories.

The previous single-provider browser success/error template was checked at desktop/narrow widths. Real local OAuth failure callbacks verify escaped provider text. The current wording is provider-neutral.

## AWS sign-in source update

The current source build adds an Amazon S3 console sign-in route using AWS CLI v2.32+, followed by a bucket picker. A synthetic AWS CLI fixture verifies version gating, bucket parsing, Region selection, private profile-only rclone configuration, and rejection of a bucket that cannot be read. The full Maven suite passes: 41 tests, zero failures or errors, with two opt-in FUSE tests skipped.

AWS CLI is not installed on this test host, so a real browser login, AWS profile refresh, live bucket listing and live S3 mount have not been exercised. The published 0.2.0 Debian package predates this source update. Real use requires an AWS identity with local-development and S3 permissions.

The S3-compatible setup now labels its fields for the non-AWS provider and requires that provider's explicit API key pair and endpoint. It no longer offers the AWS credential chain or profile in that form. The local S3-compatible HTTP fixture still passes with its own synthetic keys; saved connections are not rewritten.

## Boundaries

Real Google, Microsoft and Dropbox consent/token exchange, actual cloud transfers, AWS IAM permissions, arbitrary S3-compatible endpoints and live SFTP host-key/authentication behavior require user accounts/servers and were not exercised. SFTP fields and host-key-file validation are implemented; the seven forms do not expose every rclone advanced option.

The existing user's configuration and daemon were not used by these earlier tests or migrated. The legacy account remains at its original paths. At the time of this earlier release, there was no automatic mount-at-login/systemd mode or distribution installer.

Quota is shown only when the provider reports it. S3 commonly has no fixed account capacity. FUSE filesystem values on an unsupported provider must not be treated as measured cloud quota. Nemo 6.6.3 explicitly disables sidebar bars for no-volume mounts; the optional source patch applies to that version but has not been built or installed.
