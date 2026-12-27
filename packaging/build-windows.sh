#!/bin/sh
# Builds dist/cassette-retro-player-<version>-windows-x64.zip: the player, a Java runtime and a starter
# CassetteRetroPlayer.exe in one folder. Nothing has to be installed on Windows to run it.
#
#   packaging/build-windows.sh <windows-jre.zip> <launch4j-folder>
#
# <windows-jre.zip>   a Java 21 runtime for Windows x64, for example the JRE zip of Eclipse Temurin
# <launch4j-folder>   an unpacked Launch4j 3.50 for the machine this script runs on (it holds launch4j.jar)
#
# Needs a JDK, unzip and zip. Run ./build.sh before.
set -e
cd "$(dirname "$0")/.."
jre="$1"
launch4j="$2"
[ -f "$jre" ] && [ -f "$launch4j/launch4j.jar" ] || { echo "usage: packaging/build-windows.sh <windows-jre.zip> <launch4j-folder>" >&2; exit 2; }
[ -f out/iamd/cassetteplayer/Main.class ] || { echo "out/ is missing: run ./build.sh first" >&2; exit 1; }
for tool in jar unzip zip java; do
    command -v "$tool" > /dev/null || { echo "$tool is missing" >&2; exit 1; }
done
version="$(packaging/version.sh)"
[ -n "$version" ] || { echo "no version found in Main.java" >&2; exit 1; }
jre="$(realpath "$jre")"
launch4j="$(realpath "$launch4j")"

work="$(mktemp -d "${TMPDIR:-/tmp}/cassette-win.XXXXXX")"
trap 'rm -rf "$work"' EXIT
name="cassette-retro-player-$version-windows-x64"
root="$work/$name"
mkdir -p "$root/app/lib" "$root/runtime" "$root/doc"

# The libraries, and the compiled helper classes the original came with as one more of them
cp libs/*.jar "$root/app/lib/"
jar --create --file "$root/app/lib/iamd-ui-orgjson.jar" -C vendor/iamd-ui-orgjson .

# The player itself. Its manifest names the libraries, so that "java -jar" is all it takes to start it.
{
    printf 'Main-Class: iamd.cassetteplayer.Main\n'
    printf 'Class-Path:'
    for library in "$root"/app/lib/*.jar; do printf ' lib/%s' "$(basename "$library")"; done
    printf '\n'
} > "$work/manifest"
jar --create --file "$root/app/cassette-retro-player.jar" --manifest "$work/manifest" -C out .

# The runtime: the zip holds one folder, its content becomes runtime/
unzip -q "$jre" -d "$work/jre"
set -- "$work"/jre/*
[ "$#" -eq 1 ] && [ -f "$1/bin/java.exe" ] || { echo "$jre does not look like a Java runtime for Windows" >&2; exit 1; }
cp -R "$1"/. "$root/runtime/"

# The starter. It runs the runtime next to it and nothing else, so a Java that is installed plays no part.
numbers="$(printf '%s' "$version" | tr -c '0-9.' '.' | awk -F. '{ printf "%d.%d.%d.%d", $1, $2, $3, $4 }')"
cat > "$work/launch4j.xml" <<EOF
<?xml version="1.0" encoding="UTF-8"?>
<launch4jConfig>
  <dontWrapJar>true</dontWrapJar>
  <headerType>gui</headerType>
  <jar>app\\cassette-retro-player.jar</jar>
  <outfile>$root/CassetteRetroPlayer.exe</outfile>
  <errTitle>Cassette Retro Player</errTitle>
  <chdir>.</chdir>
  <priority>normal</priority>
  <stayAlive>false</stayAlive>
  <restartOnCrash>false</restartOnCrash>
  <icon>$PWD/src/iamd/cassetteplayer/ui/cassette.ico</icon>
  <jre>
    <path>runtime</path>
    <requiresJdk>false</requiresJdk>
    <requires64Bit>true</requires64Bit>
    <minVersion>21</minVersion>
    <opt>-Dawt.useSystemAAFontSettings=on</opt>
  </jre>
  <versionInfo>
    <fileVersion>$numbers</fileVersion>
    <txtFileVersion>$version</txtFileVersion>
    <fileDescription>Cassette Retro Player</fileDescription>
    <copyright>Ismael Aguilera, ro0tf1sh. Apache License 2.0</copyright>
    <productVersion>$numbers</productVersion>
    <txtProductVersion>$version</txtProductVersion>
    <productName>Cassette Retro Player</productName>
    <internalName>CassetteRetroPlayer</internalName>
    <originalFilename>CassetteRetroPlayer.exe</originalFilename>
    <language>ENGLISH_US</language>
  </versionInfo>
</launch4jConfig>
EOF
(cd "$launch4j" && java -Djava.awt.headless=true -cp "launch4j.jar:lib/*" net.sf.launch4j.Main "$work/launch4j.xml") > "$work/launch4j.log" 2>&1 \
    || { cat "$work/launch4j.log" >&2; exit 1; }
[ -f "$root/CassetteRetroPlayer.exe" ] || { cat "$work/launch4j.log" >&2; echo "Launch4j made no exe" >&2; exit 1; }

cp README.md CHANGES.md NOTICE LICENSE "$root/doc/"
cp "$launch4j/LICENSE.txt" "$root/doc/LICENSE-launch4j.txt"
# Windows editors want lines that end in CR LF
sed 's/$/\r/' > "$root/README-Windows.txt" <<EOF
Cassette Retro Player $version for Windows (64 bit)

Start: double click CassetteRetroPlayer.exe. Keep the folders "app" and "runtime" next to it.
Nothing is installed. To remove the player, delete this folder.

Music: MP3 plays as it is. Opus, FLAC, M4A, Ogg Vorbis and WAV need ffmpeg. Put ffmpeg.exe and
ffprobe.exe on the PATH, or name them in the options (see below).

Options: lines in a file CassetteRetroPlayer.l4j.ini next to the exe, one option per line, for example
  -Dcassette.language=en
  -Dcassette.ffmpeg=C:\\tools\\ffmpeg\\bin\\ffmpeg.exe
  -Dcassette.ffprobe=C:\\tools\\ffmpeg\\bin\\ffprobe.exe
All options are listed in doc\\README.md under "Settings".

Not on Windows: recording, the media keys of the desktop and the external tape simulation. They are
built on parts of the Linux desktop.

What is in this folder
  app      the player (Apache License 2.0) and its libraries, each under its own licence: doc\\NOTICE
  runtime  a Java runtime, unchanged, with its licences in runtime\\legal
  CassetteRetroPlayer.exe  a starter made with Launch4j: doc\\LICENSE-launch4j.txt

This is a fork of Cassette Retro Player 0.1.2 by Ismael Aguilera.
https://github.com/ro0tf1sh/cassette-retro-player
EOF

mkdir -p dist
rm -f "dist/$name.zip"
(cd "$work" && zip -q -r -X "$OLDPWD/dist/$name.zip" "$name")
echo "built: dist/$name.zip"
