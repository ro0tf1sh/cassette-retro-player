#!/bin/sh
# Puts the built player into a folder the way a package installs it:
#   packaging/stage.sh <folder>
# Run ./build.sh before. Used by build-deb.sh and build-rpm.sh.
set -e
cd "$(dirname "$0")/.."
root="$1"
[ -n "$root" ] || { echo "usage: packaging/stage.sh <folder>" >&2; exit 2; }
[ -f out/iamd/cassetteplayer/Main.class ] || { echo "out/ is missing: run ./build.sh first" >&2; exit 1; }
command -v jar > /dev/null || { echo "jar is missing: it comes with the JDK" >&2; exit 1; }

share="$root/usr/share/cassette-retro-player"
doc="$root/usr/share/doc/cassette-retro-player"
install -d "$share/lib" "$root/usr/bin" "$root/usr/share/applications" "$doc"

# The classes of the player and the compiled helper classes it came with, each as one archive
jar --create --file "$share/cassette-retro-player.jar" -C out .
jar --create --file "$share/lib/iamd-ui-orgjson.jar" -C vendor/iamd-ui-orgjson .
install -m 644 libs/*.jar "$share/lib/"

install -m 755 packaging/cassette-retro-player "$root/usr/bin/cassette-retro-player"
install -m 644 packaging/cassette-retro-player.desktop "$root/usr/share/applications/cassette-retro-player.desktop"

for size in 48 128 256; do
    install -D -m 644 "packaging/icons/$size.png" "$root/usr/share/icons/hicolor/${size}x${size}/apps/cassette-retro-player.png"
done

install -m 644 README.md CHANGES.md NOTICE LICENSE "$doc/"

install -d "$root/usr/share/man/man1"
gzip -9n < packaging/cassette-retro-player.1 > "$root/usr/share/man/man1/cassette-retro-player.1.gz"

# the same rights whatever the umask of the one who builds
chmod -R u=rwX,go=rX "$root"
