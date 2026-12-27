#!/bin/sh
# Builds dist/cassette-retro-player_<version>-1_all.deb, for Debian 13 (trixie) and what follows it.
# Needs dpkg-deb and a JDK. Run ./build.sh before.
set -e
cd "$(dirname "$0")/.."
version="$(packaging/version.sh)"
[ -n "$version" ] || { echo "no version found in Main.java" >&2; exit 1; }
work="$(mktemp -d "${TMPDIR:-/tmp}/cassette-deb.XXXXXX")"
trap 'rm -rf "$work"' EXIT
root="$work/root"

packaging/stage.sh "$root"

doc="$root/usr/share/doc/cassette-retro-player"
# Debian keeps the licence text in the file "copyright" and the list of changes compressed
{
    printf 'Format: https://www.debian.org/doc/packaging-manuals/copyright-format/1.0/\n'
    printf 'Upstream-Name: Cassette Retro Player (fork)\n'
    printf 'Source: https://github.com/ro0tf1sh/cassette-retro-player\n'
    printf 'Comment: The full notice is in the file NOTICE next to this one.\n\n'
    printf 'Files: *\nCopyright: 2020-2021 Ismael Aguilera (original program)\n 2026 ro0tf1sh (fork)\nLicense: Apache-2.0\n\n'
    printf 'Files: usr/share/cassette-retro-player/lib/*\n'
    printf 'Copyright: 2000-2021 the authors of each library, see NOTICE\n'
    printf 'License: various\n Each library stays under its own licence, as listed in NOTICE.\n\n'
    printf 'License: Apache-2.0\n On Debian systems the full text of the Apache License, Version 2.0\n is in /usr/share/common-licenses/Apache-2.0.\n'
} > "$doc/copyright"
rm "$doc/LICENSE"
# the list of changes of the program itself is "changelog" there
gzip -9n < "$doc/CHANGES.md" > "$doc/changelog.gz"
rm "$doc/CHANGES.md"
{
    printf 'cassette-retro-player (%s-1) unstable; urgency=low\n\n' "$version"
    printf '  * Version %s of the fork. See CHANGES.md.\n\n' "$version"
    printf ' -- ro0tf1sh <174520349+ro0tf1sh@users.noreply.github.com>  %s\n' "$(date -R -u -d "@${SOURCE_DATE_EPOCH:-$(git log -1 --format=%ct 2>/dev/null || date +%s)}")"
} | gzip -9n > "$doc/changelog.Debian.gz"

chmod -R u=rwX,go=rX "$root"
install -d "$root/DEBIAN"
size="$(du -sk --exclude=DEBIAN "$root" | cut -f1)"
cat > "$root/DEBIAN/control" <<EOF
Package: cassette-retro-player
Version: $version-1
Section: sound
Priority: optional
Architecture: all
Depends: default-jre (>= 2:1.21) | java21-runtime, ffmpeg
Recommends: python3-gi, pulseaudio-utils
Installed-Size: $size
Maintainer: ro0tf1sh <174520349+ro0tf1sh@users.noreply.github.com>
Homepage: https://github.com/ro0tf1sh/cassette-retro-player
Description: your music as mixtapes, on a tape deck that behaves like one
 Drag a handful of songs into the window and you get a cassette with two
 sides, a label you can design and a tape that remembers where you stopped.
 .
 The deck has a tape counter, VU meters, auto reverse, track search and
 recording, and plays MP3, Opus, FLAC, M4A, Ogg Vorbis and WAV.
 .
 This is a fork of Cassette Retro Player 0.1.2 by Ismael Aguilera.
EOF

mkdir -p dist
dpkg-deb --root-owner-group -Zxz --build "$root" "dist/cassette-retro-player_${version}-1_all.deb" > /dev/null
echo "built: dist/cassette-retro-player_${version}-1_all.deb"
