#!/bin/sh
# Builds dist/cassette-retro-player-<version>-1.<dist>.noarch.rpm, for Fedora.
# Needs rpmbuild and a JDK, so it is best run on Fedora itself. Run ./build.sh before.
set -e
cd "$(dirname "$0")/.."
version="$(packaging/version.sh)"
[ -n "$version" ] || { echo "no version found in Main.java" >&2; exit 1; }
command -v rpmbuild > /dev/null || { echo "rpmbuild is missing (Fedora: dnf install rpm-build)" >&2; exit 1; }
work="$(mktemp -d "${TMPDIR:-/tmp}/cassette-rpm.XXXXXX")"
trap 'rm -rf "$work"' EXIT

packaging/stage.sh "$work/staged"

LC_ALL=C rpmbuild -bb --quiet \
    --define "_topdir $work/rpm" \
    --define "player_version $version" \
    --define "player_date $(LC_ALL=C date -u -d "@${SOURCE_DATE_EPOCH:-$(git log -1 --format=%ct 2>/dev/null || date +%s)}" '+%a %b %d %Y')" \
    --define "staged $work/staged" \
    packaging/cassette-retro-player.spec

mkdir -p dist
cp "$work"/rpm/RPMS/noarch/*.rpm dist/
echo "built: $(ls dist/cassette-retro-player-"$version"-*.noarch.rpm)"
