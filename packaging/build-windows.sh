#!/bin/sh
# Builds the player for Windows (64 bit): the player, a Java runtime, ffmpeg and a starter
# CassetteRetroPlayer.exe in one folder. Two files come out of it:
#
#   dist/cassette-retro-player-<version>-windows-x64-setup.exe   a setup program (if makensis is installed)
#   dist/cassette-retro-player-<version>-windows-x64.zip         the same folder to unpack, nothing is installed
#
#   packaging/build-windows.sh <windows-jre.zip> <launch4j-folder> <ffmpeg.zip>
#
# <windows-jre.zip>   a Java 21 runtime for Windows x64, for example the JRE zip of Eclipse Temurin
# <launch4j-folder>   an unpacked Launch4j 3.50 for the machine this script runs on (it holds launch4j.jar)
# <ffmpeg.zip>        ffmpeg for Windows x64 built under the LGPL, with bin/ffmpeg.exe, bin/ffprobe.exe, the
#                     libraries next to them and LICENSE.txt, for example a "win64-lgpl-shared" zip of the
#                     builds at https://github.com/BtbN/FFmpeg-Builds. A build with --enable-gpl or
#                     --enable-nonfree is refused.
#
# Needs a JDK, unzip and zip, and makensis (NSIS 3) for the setup program, which wants about 500 MB of free
# room for temporary files. Run ./build.sh before.
set -e
cd "$(dirname "$0")/.."
jre="$1"
launch4j="$2"
ffmpeg="$3"
[ -f "$jre" ] && [ -f "$launch4j/launch4j.jar" ] && [ -f "$ffmpeg" ] || { echo "usage: packaging/build-windows.sh <windows-jre.zip> <launch4j-folder> <ffmpeg.zip>" >&2; exit 2; }
[ -f out/iamd/cassetteplayer/Main.class ] || { echo "out/ is missing: run ./build.sh first" >&2; exit 1; }
for tool in jar unzip zip java; do
    command -v "$tool" > /dev/null || { echo "$tool is missing" >&2; exit 1; }
done
version="$(packaging/version.sh)"
[ -n "$version" ] || { echo "no version found in Main.java" >&2; exit 1; }
jre="$(realpath "$jre")"
launch4j="$(realpath "$launch4j")"
ffmpeg="$(realpath "$ffmpeg")"

work="$(mktemp -d "${TMPDIR:-/tmp}/cassette-win.XXXXXX")"
trap 'rm -rf "$work"' EXIT
name="cassette-retro-player-$version-windows-x64"
root="$work/$name"
mkdir -p "$root/app/lib" "$root/runtime" "$root/ffmpeg" "$root/doc"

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

# ffmpeg: the two programs and the libraries they load, unchanged. The player starts them as programs of their own.
unzip -q "$ffmpeg" -d "$work/ffmpeg"
set -- "$work"/ffmpeg/*
[ "$#" -eq 1 ] && [ -f "$1/bin/ffmpeg.exe" ] && [ -f "$1/bin/ffprobe.exe" ] && [ -f "$1/LICENSE.txt" ] \
    || { echo "$ffmpeg does not look like ffmpeg for Windows (bin/ffmpeg.exe, bin/ffprobe.exe, LICENSE.txt)" >&2; exit 1; }
# how it was built stands in the program itself; only the LGPL parts may come along with this package
if LC_ALL=C grep -a -q -e '--enable-gpl' -e '--enable-nonfree' "$1/bin/ffmpeg.exe" "$1"/bin/*.dll; then
    echo "$ffmpeg was built with --enable-gpl or --enable-nonfree: take an LGPL build" >&2; exit 1
fi
head -n 3 "$1/LICENSE.txt" | grep -q 'LESSER GENERAL PUBLIC LICENSE' || { echo "$ffmpeg: LICENSE.txt is not the LGPL" >&2; exit 1; }
cp "$1/bin/ffmpeg.exe" "$1/bin/ffprobe.exe" "$1"/bin/*.dll "$root/ffmpeg/"
cp "$1/LICENSE.txt" "$root/ffmpeg/LICENSE.txt"
ffmpegname="$(basename "$1")"
sed 's/$/\r/' > "$root/ffmpeg/README.txt" <<EOF
FFmpeg, https://ffmpeg.org, under the GNU Lesser General Public License, version 3: LICENSE.txt

These files are unchanged, taken from the build "$ffmpegname" of
https://github.com/BtbN/FFmpeg-Builds. The source code they were built from is linked there and at
https://ffmpeg.org/download.html. You may replace them with any other build of FFmpeg: the player starts
ffmpeg.exe and ffprobe.exe as programs of their own and is not linked with them.
EOF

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
    <opt>-XX:TieredStopAtLevel=1</opt>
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

Start: double click CassetteRetroPlayer.exe. Keep the folders "app", "runtime" and "ffmpeg" next to it.

Music: MP3, Opus, FLAC, M4A, Ogg Vorbis and WAV play as they are. Everything needed is in this folder.

Tape sound: the keys TAPE MACHINE, TAPE I / II / IV and DOLBY NR on the deck switch the tape sound that
is built into the player.

Recording: REC records from a sound input of the computer, the microphone or the line input (key MIC).
What the computer itself is playing (key PC) can only be recorded where the sound card offers an input
for it, usually named "Stereo Mix". Windows has to have it enabled in its sound settings.

Options: lines in a file CassetteRetroPlayer.l4j.ini next to the exe, one option per line, for example
  -Dcassette.language=en
All options are listed in doc\\README.md under "Settings".

Not on Windows: the media keys of the desktop and the external tape simulation. They are built on parts
of the Linux desktop.

What is in this folder
  app      the player (Apache License 2.0) and its libraries, each under its own licence: doc\\NOTICE
  runtime  a Java runtime, unchanged, with its licences in runtime\\legal
  ffmpeg   FFmpeg, unchanged, under the LGPL version 3: ffmpeg\\README.txt
  CassetteRetroPlayer.exe  a starter made with Launch4j: doc\\LICENSE-launch4j.txt

This is a fork of Cassette Retro Player 0.1.2 by Ismael Aguilera.
https://github.com/ro0tf1sh/cassette-retro-player
EOF

mkdir -p dist
rm -f "dist/$name.zip" "dist/$name-setup.exe"
(cd "$work" && zip -q -r -X "$OLDPWD/dist/$name.zip" "$name")
echo "built: dist/$name.zip"

if command -v makensis > /dev/null; then
    makensis -V2 -DVERSION="$version" -DNUMBERS="$numbers" -DSOURCE="$root" -DOUTPUT="$PWD/dist/$name-setup.exe" \
        -DICON="$PWD/src/iamd/cassetteplayer/ui/cassette.ico" packaging/windows-setup.nsi > "$work/nsis.log" 2>&1 \
        || { cat "$work/nsis.log" >&2; exit 1; }
    echo "built: dist/$name-setup.exe"
else
    echo "makensis is missing: no setup program was built" >&2
fi
