#!/usr/bin/env bash
set -euo pipefail
cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.."
source scripts/java-runtime.sh

version="${1:?Usage: scripts/package-rpm.sh VERSION}"
[[ "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] || { echo 'Use a numeric release version.' >&2; exit 1; }
case "$(uname -m)" in
  x86_64) arch=x86_64; rclone_arch=amd64 ;;
  aarch64|arm64) arch=aarch64; rclone_arch=arm64 ;;
  *) echo 'Build on Linux x86_64 or arm64.' >&2; exit 1 ;;
esac
command -v rpmbuild >/dev/null || { echo 'Install rpm-build to build an RPM.' >&2; exit 1; }
grep -q "<artifactId>cloudmount</artifactId><version>${version}</version>" pom.xml || { echo 'pom.xml version mismatch.' >&2; exit 1; }
[[ -x tools/rclone ]] && tools/rclone version | grep -q "os/arch: ${rclone_arch}" || { echo 'Run scripts/setup-rclone.sh for this CPU.' >&2; exit 1; }

rm -rf target/lib
mvn -q -DskipTests package dependency:copy-dependencies -DincludeScope=runtime -DoutputDirectory=target/lib
scripts/embed-google-client.sh "target/cloudmount-${version}.jar"

mkdir -p target/release
work="$(mktemp -d "target/release/.rpm-${version}.XXXXXX")"
trap 'rm -rf -- "$work"' EXIT
stage="$work/stage"
app="$stage/opt/cirramount"
install -d "$app/lib" "$app/tools" "$stage/usr/bin" "$stage/usr/share/applications" \
  "$stage/usr/share/icons/hicolor/512x512/apps" "$stage/usr/lib/systemd/user"
install -m 644 "target/cloudmount-${version}.jar" "$app/app.jar"
cp target/lib/*.jar "$app/lib/"
install -m 755 tools/rclone "$app/tools/rclone"
install -m 644 tools/RCLONE-LICENSE.txt "$app/tools/RCLONE-LICENSE.txt"
install -m 644 packaging/cirramount.png "$stage/usr/share/icons/hicolor/512x512/apps/cirramount.png"
install -m 644 packaging/cirramount-automount.service "$stage/usr/lib/systemd/user/cirramount-automount.service"
if [[ -n "${CIRRAMOUNT_RUNTIME_DIR:-}" ]]; then
  [[ -x "$CIRRAMOUNT_RUNTIME_DIR/bin/java" ]] || { echo 'CIRRAMOUNT_RUNTIME_DIR must contain bin/java.' >&2; exit 1; }
  cp -a "$CIRRAMOUNT_RUNTIME_DIR" "$app/runtime"
else
  "$JAVA_HOME/bin/jlink" --add-modules java.se,jdk.unsupported,jdk.unsupported.desktop,jdk.crypto.ec \
    --strip-debug --no-header-files --no-man-pages --compress zip-6 --output "$app/runtime"
fi
cat > "$stage/usr/bin/cirramount" <<'LAUNCHER'
#!/usr/bin/env bash
set -euo pipefail
cd /opt/cirramount
modules=(lib/javafx-*-linux*.jar)
printf -v module_path '%s:' "${modules[@]}"
exec runtime/bin/java --enable-native-access=javafx.graphics --module-path "${module_path%:}" \
  --add-modules javafx.controls -cp 'app.jar:lib/*' dev.cloudmount.Launcher "$@"
LAUNCHER
chmod 755 "$stage/usr/bin/cirramount"
cat > "$stage/usr/share/applications/cirramount.desktop" <<'DESKTOP'
[Desktop Entry]
Type=Application
Name=CirraMount
Comment=Mount cloud storage as local folders
Exec=cirramount
Icon=cirramount
Terminal=false
Categories=Utility;FileTools;
DESKTOP

mkdir -p "$work/rpmbuild"/{BUILD,RPMS,SOURCES,SPECS,SRPMS}
cat > "$work/rpmbuild/SPECS/cirramount.spec" <<SPEC
Name: cirramount
Version: ${version}
Release: 1
Summary: Mount cloud storage on the Linux desktop
License: LicenseRef-CirraMount
URL: https://krisjscott.github.io/cirramount-website/
BuildArch: ${arch}
AutoReqProv: no
Requires: fuse3, libsecret, gtk3, mesa-libGL, libX11, libXext, libXi, libXrender, libXtst, freetype, fontconfig

%description
CirraMount manages cloud accounts and local FUSE mounts using rclone.

%install
mkdir -p %{buildroot}
cp -a %{stage}/. %{buildroot}/

%files
/opt/cirramount
/usr/bin/cirramount
/usr/share/applications/cirramount.desktop
/usr/share/icons/hicolor/512x512/apps/cirramount.png
/usr/lib/systemd/user/cirramount-automount.service
SPEC
rpmbuild -bb --define "_topdir $PWD/$work/rpmbuild" --define "stage $PWD/$stage" "$work/rpmbuild/SPECS/cirramount.spec"
output="target/release/cirramount-${version}-1.${arch}.rpm"
cp "$work/rpmbuild/RPMS/$arch/cirramount-${version}-1.${arch}.rpm" "$output"
(cd target/release && sha256sum "$(basename "$output")" > "$(basename "$output").sha256")
echo "Built $output"
