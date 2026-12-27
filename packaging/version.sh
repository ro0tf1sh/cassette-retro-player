#!/bin/sh
# Prints the version of the player, read from the source so it stands in one place only.
cd "$(dirname "$0")/.."
sed -n 's/.*String VERSION = "\([^"]*\)".*/\1/p' src/iamd/cassetteplayer/Main.java
