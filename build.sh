#!/bin/sh
# Compiles the player: sources from src/ to out/, pictures and sounds with them.
# Needs only a JDK (tested with OpenJDK 21). No Ant, no Eclipse.
cd "$(dirname "$0")" || exit 1
rm -rf out && mkdir out || exit 1
javac -nowarn -encoding UTF-8 -d out -cp 'vendor/iamd-ui-orgjson:libs/*' $(find src -name '*.java') || exit 1
(cd src && find . -type f ! -name '*.java' -exec cp --parents {} ../out/ \;) || exit 1
echo "built: $(find out -name '*.class' | wc -l) classes"
