#!/bin/sh
# Starts the player. Run ./build.sh once before.
#
# The library of cassettes is ~/.cassettelibrary.json. The original Cassette Retro Player 0.1.2 uses the
# same file but cannot read what this fork writes: keep a copy if you want to go back.
# To try the player without touching your library:   PROBE=/some/empty/folder ./run.sh
#
# Options of your own (see README, "Settings") go into a file run.local next to this script, one per line:
#   -Dcassette.record.folder=/home/me/Music/Tapes
#   -Dcassette.tapemachine=/home/me/tapemachine
cd "$(dirname "$0")" || exit 1
export PIPEWIRE_PROPS='{ application.name = "Cassette Retro Player" application.id = "cassette-retro-player" }'
# what "Start when I log in" starts. A trial with a folder of its own is never started that way.
[ -n "$PROBE" ] || export CASSETTE_LAUNCHER="$PWD/run.sh"
classes="${CLASSES:-out}"
[ -f "$classes/iamd/cassetteplayer/Main.class" ] || { echo "$classes/ is missing: run ./build.sh first" >&2; exit 1; }
local_options=""
[ -f run.local ] && local_options="$(grep -v '^[[:space:]]*#' run.local | tr '\n' ' ')"
# Java refines its own machine code while the player starts, on all processors and for longer than the start
# takes. The player does not need that: it starts faster without, and playing costs hardly more.
# shellcheck disable=SC2086
exec java -XX:TieredStopAtLevel=1 ${PROBE:+-Duser.home="$PROBE"} -Dawt.useSystemAAFontSettings=on $local_options -cp "$classes:vendor/iamd-ui-orgjson:libs/*" iamd.cassetteplayer.Main "$@"
