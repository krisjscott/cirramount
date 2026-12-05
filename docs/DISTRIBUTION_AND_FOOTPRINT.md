# Distribution and footprint

The Debian script builds on x86_64 (`amd64`) or aarch64 (`arm64`) hosts and verifies that the bundled rclone binary matches the host. `scripts/setup-rclone.sh` fetches the pinned engine for either CPU. The RPM script targets Fedora-compatible package names on the same two architectures and requires `rpmbuild`. ARM and RPM artifacts need native builders and installation checks before publishing; neither was available on the current x86_64 Debian host. The v0.3.0 release is amd64 Debian only.

An AppImage remains a prototype candidate. CirraMount needs `/dev/fuse` for its host-visible mount, and many AppImage environments also need FUSE to run the image. Flatpak needs a separate host-mount feasibility test because its sandbox limits filesystem and device access. AUR packaging can follow once native artifacts are stable.

## Current measurement

On this Linux Mint x86_64 host, the newly built Debian package was 67 MiB. Unpacked under `/opt/cirramount`, it used about 153 MiB: 82 MiB rclone, 61 MiB linked Java runtime, 11 MiB dependency jars and 128 KiB app jar (rounded filesystem sizes). An isolated Xvfb smoke run reached the screenshot after 5.6 seconds with a configured two-second capture delay and had about 306 MiB peak RSS. These are single-run measurements, not a cross-distribution benchmark. No connected mount was started, so rclone daemon memory is excluded.

`jlink` already trims the runtime. A trial module list derived from `jdeps` reduced its unpacked size from about 61 MiB to 59 MiB, so that experiment was not adopted. Before considering a toolkit rewrite, measure normal interactive startup, idle JavaFX RSS, one and multiple mounted rclone processes, and file-transfer load on supported distributions.
