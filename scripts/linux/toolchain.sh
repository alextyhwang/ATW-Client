#!/bin/bash
# Everything the Linux build needs, unpacked into one folder: Ubuntu 22.04 with its compiler, Qt 6.8.3 as Qt gives it out, and the small
# libraries the package brings along. Installs nothing, needs no root; only bubblewrap (bwrap), bsdtar, curl, python3 and zstd.
#
#   scripts/linux/toolchain.sh FOLDER
#
# Ubuntu 22.04, because programs built there start with glibc 2.34 (src/util/olderglibc.h), which Lunar's own files need as well.
set -euo pipefail
HERE=$(dirname "$(realpath "$0")"); B=$(realpath -m "$1"); mkdir -p "$B"/{dl/debs/partial,root,qt,home,libraries}; cd "$B/dl"
UBUNTU=https://cdimage.ubuntu.com/ubuntu-base/releases/22.04/release BASE=ubuntu-base-22.04.5-base-amd64.tar.gz
QT=https://download.qt.io/online/qtsdkrepository/linux_x64/desktop/qt6_683/qt6_683/qt.qt6.683.linux_gcc_64/6.8.3-0-202503201345

cat > "$B/in.sh" <<'C'
#!/bin/bash
# in.sh COMMAND...: runs it in the unpacked Ubuntu. FAKEROOT=1 for apt.
B=$(dirname "$(realpath "$0")"); id=(); [ -n "${FAKEROOT:-}" ] && id=(--uid 0 --gid 0)
exec bwrap --unshare-user "${id[@]}" --unshare-pid --bind "$B/root" / --dev /dev --proc /proc --tmpfs /tmp --bind "$B/dl/debs" /debs --ro-bind /etc/resolv.conf /etc/resolv.conf \
  --bind "$B" "$B" --setenv HOME "$B/home" --setenv PATH /usr/bin:/usr/sbin:/bin:/sbin --setenv LANG C.UTF-8 --die-with-parent "$@"
C
chmod +x "$B/in.sh"

if [ ! -x "$B/root/usr/bin/patchelf" ]; then
  [ -f $BASE ] || curl -fsSO $UBUNTU/$BASE
  curl -fsS $UBUNTU/SHA256SUMS | grep " \*\?$BASE\$" | sha256sum -c
  rm -rf "$B/root"; mkdir "$B/root"; tar -xzf $BASE -C "$B/root" --no-same-owner
  APT="apt-get -o APT::Sandbox::User=root -o Dir::Cache::archives=/debs -y --no-install-recommends"
  FAKEROOT=1 "$B/in.sh" bash -c "mkdir -p /debs; $APT update -qq && $APT --download-only install g++ make cmake ninja-build python3 patchelf file zlib1g-dev libgl-dev libegl-dev libopengl-dev \
    libxkbcommon-dev libxkbcommon-x11-0 libxcb-cursor0 libxcb-icccm4 libxcb-image0 libxcb-keysyms1 libxcb-randr0 libxcb-render-util0 libxcb-shape0 libxcb-shm0 libxcb-sync1 libxcb-util1 \
    libxcb-xfixes0 libxcb-xinerama0 libxcb-xkb1 libx11-dev libx11-xcb1 libxext-dev libxcb1-dev libfontconfig1 libfreetype6 libdbus-1-3 libglib2.0-0 libgssapi-krb5-2 \
    libwayland-client0 libwayland-cursor0 libwayland-egl1 x11-xserver-utils"
  # dpkg wants to hand files to other users, which this user cannot. Unpacking is all that is needed.
  for deb in debs/*.deb; do
    inner=$(bsdtar -tf "$deb" | grep '^data.tar')
    bsdtar -xOf "$deb" "$inner" | bsdtar -xf - --no-same-owner -C "$B/root" --keep-newer-files 2>/dev/null || bsdtar -xOf "$deb" "$inner" | tar --zstd -xf - -C "$B/root" --keep-directory-symlink --no-same-owner
  done
  "$B/in.sh" bash -c 'ln -sf gcc /usr/bin/cc; ln -sf g++ /usr/bin/c++; ldconfig'
fi

if [ ! -f "$B/qt/lib/libicudata.so.73" ]; then
  for part in {qtbase,qtsvg,qtwayland}-Linux-RHEL_8_10-GCC-Linux-RHEL_8_10-X86_64.7z icu-linux-Rhel8.6-x86_64.7z; do
    curl -fsSL "$QT$part" -o "$part"
    echo "$(curl -fsSL "$QT$part.sha1" | cut -c1-40)  $part" | sha1sum -c
    bsdtar -xf "$part" -C "$B/qt"
  done
  mv "$B"/qt/libicu*.so* "$B/qt/lib/"
fi

# The package's small libraries need one another, so each looks beside itself first.
libs="$B/root/usr/lib/x86_64-linux-gnu"
names=$(python3 -B -c 'import sys; sys.path.insert(0, sys.argv[1]); import create_linux_package as p; print(*p.SMALL)' "$HERE/..")
for name in $names; do
  cp -L "$libs/$name" "$B/libraries/$name"; "$B/in.sh" patchelf --set-rpath '$ORIGIN' "$B/libraries/$name"
done
cp "$B/root/usr/bin/xrandr" "$B/libraries/"; "$B/in.sh" patchelf --set-rpath '$ORIGIN/../lib' "$B/libraries/xrandr"
"$B/in.sh" bash -c 'g++ --version | head -1; cmake --version | head -1'
echo "ready in $B"
