#!/bin/bash
# All test benches of the fork, without a window and without audible sound. (Names and output are German.)
# Alle Pruefstaende des Forks, ohne Fenster und ohne hoerbaren Ton.
# Nichts davon fasst die echte Bibliothek, die echten Einstellungen oder die echte Bandmaschine an:
# jeder Lauf bekommt einen eigenen Probeordner als Heimatverzeichnis und eine Attrappe der Bandmaschine.
# Die Aufnahme nimmt einen von ffmpeg erzeugten Testton auf, nie den echten Ton des Rechners.
#   test/run.sh            alle Staende
#   test/run.sh ton deck   nur die genannten (regal, ton, mp3, deck, band, aufnahme, ordner, jahr, menue, karte, start, lieder)
set -u
hier="$(cd "$(dirname "$0")/.." && pwd)"
cd "$hier" || exit 2
arbeit="$(mktemp -d "${TMPDIR:-/tmp}/cassette-pruefen.XXXXXX")"
trap 'chmod -R u+rwX "$arbeit" 2>/dev/null; rm -rf "$arbeit"' EXIT
cp='test/out:out:vendor/iamd-ui-orgjson:libs/*'
staende="${*:-regal ton mp3 deck band aufnahme ordner jahr menue karte start lieder}"

./build.sh > "$arbeit/out.log" 2>&1 || { cat "$arbeit/out.log"; echo "BAU FEHLGESCHLAGEN"; exit 2; }
mkdir -p test/out
javac -nowarn -encoding UTF-8 -d test/out -cp "$cp" test/*.java > "$arbeit/javac.log" 2>&1 || { cat "$arbeit/javac.log"; echo "PRUEFSTAENDE NICHT UEBERSETZBAR"; exit 2; }

mkdir -p "$arbeit/attrappe" "$arbeit/ton" "$arbeit/bilder"
printf '#!/bin/sh\nd="$(dirname "$0")"\necho an >> "$d/protokoll"\n[ -f "$d/kaputt" ] && exit 3\ntouch "$d/laeuft"\n' > "$arbeit/attrappe/band-an"
printf '#!/bin/sh\nd="$(dirname "$0")"\necho aus >> "$d/protokoll"\nrm -f "$d/laeuft"\n' > "$arbeit/attrappe/band-aus"
chmod +x "$arbeit/attrappe/band-an" "$arbeit/attrappe/band-aus"
cat > "$arbeit/attrappe/einstellung.conf" <<'CONF'
# Attrappe fuer den Pruefstand
Tape Type = 0             # 0 Type 456 (warm), 1 GP9, 2 Type 911, 3 Type 250
Saturation = 25           # Werk 4
Lowpass Frequency = 16000 # nimmt den glasigen Hochton weg
Noise Enabled = 0
Noise Amount = 5          # ganz leises Bandrauschen
Wow = 7                   # langsame Tonhoehenschwankung
Flutter = 3
CONF
python3 test/tonbau.py "$arbeit/ton" > "$arbeit/tonbau.log" 2>&1

lauf() {  # Name, Klasse, Argumente...
    local name="$1" klasse="$2"; shift 2
    mkdir -p "$arbeit/heim-$name"
    [ "$name" = regal ] && cp "$arbeit/bibliothek.json" "$arbeit/heim-$name/.cassettelibrary.json"
    # Die Medientasten brauchen einen Sitzungsbus. Jeder Lauf bekommt seinen eigenen, damit der Pruefstand
    # nie auf dem echten Schreibtisch als Player erscheint. Ohne dbus-run-session bleiben sie aus.
    local bus="" tasten="-Dcassette.mediakeys=off"
    if command -v dbus-run-session > /dev/null 2>&1 && command -v gdbus > /dev/null 2>&1; then bus="dbus-run-session --"; tasten="-Dcassette.mediakeys=on"; fi
    timeout 600 env -u XDG_CONFIG_HOME -u CASSETTE_LAUNCHER $bus java -Djava.awt.headless=true -Dcassette.silent=true -Dcassette.language=en $tasten \
        -Duser.home="$arbeit/heim-$name" -Djava.util.prefs.userRoot="$arbeit/heim-$name/prefs" \
        -Dcassette.tapemachine="$arbeit/attrappe" -Dcassette.tapemachine.state="$arbeit/attrappe/laeuft" \
        -Dcassette.record.input="-readrate 1 -readrate_initial_burst 0.02 -f lavfi -i sine=frequency=440:sample_rate=48000" \
        -cp "$cp" "$klasse" "$@" > "$arbeit/$name.log" 2>&1
    local rc=$?
    grep -E '^FEHLER' "$arbeit/$name.log"
    [ -n "${PROTOKOLL:-}" ] && mkdir -p "$PROTOKOLL" && cp "$arbeit/$name.log" "$PROTOKOLL/$name.log"
    local ergebnis
    ergebnis="$(grep -E '^Ergebnis' "$arbeit/$name.log")"
    printf '%-6s %s\n' "$name" "${ergebnis:-ABBRUCH (Ende des Protokolls folgt)}"
    [ -z "$ergebnis" ] && tail -15 "$arbeit/$name.log"
    return $rc
}

gesamt=0
for stand in $staende; do
    case "$stand" in
        regal)
            # Braucht eine Bibliothek mit mehr Kassetten als auf einen Schirm passen: eine Kopie der echten,
            # sonst wird der Stand uebersprungen.
            if [ -f "$HOME/.cassettelibrary.json" ]; then
                cp "$HOME/.cassettelibrary.json" "$arbeit/bibliothek.json"
                lauf regal Pruefstand "$arbeit/bilder" || gesamt=1
            else
                echo "regal  uebersprungen (keine Bibliothek zum Kopieren)"
            fi ;;
        ton)  lauf ton PruefstandTon "$arbeit/ton" || gesamt=1 ;;
        mp3)  lauf mp3 PruefstandMp3 "$arbeit/ton" || gesamt=1 ;;
        deck) lauf deck PruefstandDeck "$arbeit/ton" "$arbeit/bilder" || gesamt=1 ;;
        band)
            printf '#EXTM3U\nton.opus\nton.flac\nton.m4a\nton.ogg\n' > "$arbeit/ton/Probe - Seite A.m3u8"
            printf '#EXTM3U\nton.wav\nton.mp3\n' > "$arbeit/ton/Probe - Seite B.m3u8"
            liste="$arbeit/ton/Probe - Seite A.m3u8"
            lauf band PruefstandBand "$arbeit/attrappe" "$arbeit/bilder" "$liste" || gesamt=1 ;;
        aufnahme) lauf aufnahme PruefstandAufnahme "$arbeit/ton" "$arbeit/bilder" || gesamt=1 ;;
        ordner) lauf ordner PruefstandOrdner "$arbeit/ton" "$arbeit/bilder" || gesamt=1 ;;
        jahr) lauf jahr PruefstandJahr "$arbeit/ton" "$arbeit/bilder" || gesamt=1 ;;
        menue) lauf menue PruefstandMenue "$arbeit/ton" "$arbeit/bilder" || gesamt=1 ;;
        karte) lauf karte PruefstandKarte "$arbeit/ton" || gesamt=1 ;;
        start) mkdir -p "$arbeit/start"; lauf start PruefstandStart "$arbeit/start" || gesamt=1 ;;
        lieder) lauf lieder PruefstandLieder "$arbeit/ton" || gesamt=1 ;;
        *) echo "unbekannter Stand: $stand"; gesamt=2 ;;
    esac
done
[ -n "${BILDER:-}" ] && mkdir -p "$BILDER" && cp "$arbeit"/bilder/*.png "$BILDER"/ 2>/dev/null
[ "$gesamt" = 0 ] && echo "ALLE BESTANDEN" || echo "NICHT ALLE BESTANDEN"
exit "$gesamt"
