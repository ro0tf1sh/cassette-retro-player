<p align="center"><img src="docs/hero.png" alt="Cassette Retro Player: a cassette in the deck, counter, VU meters and the keys of the front panel" width="100%"></p>

# Cassette Retro Player

**Your music as mixtapes, on a deck that behaves like one.**

Drag a handful of songs into the window and you get a cassette with two sides, a label you can design and
a tape that remembers where you stopped. No shuffle, no endless queue. You pick a tape, press play and
listen to it the way it was put together.

This is a fork of [Cassette Retro Player 0.1.2](https://sourceforge.net/projects/cassette-retro-player/)
by Ismael Aguilera. The original gave the idea and the lovely cassettes; this fork adds the tape deck
around them and plays modern formats.

## What the deck can do

| | |
|---|---|
| **Plays what you have** | Opus, FLAC, M4A/AAC, Ogg Vorbis, WAV and MP3, straight from where the files are. Nothing is copied or converted. `.m3u` and `.m3u8` playlists become cassettes, a pair "… Side A / … Side B" becomes one tape. |
| **Counter and time** | A three-digit tape counter with reset and memory stop, plus played and remaining time of the side. |
| **Auto reverse** | Off, once, or loop. |
| **Track search** | Winds to the start of the next or the previous track, like the search keys of a good deck. |
| **VU meters** | Two needles that follow the music. |
| **Same loudness** | Every track is measured once (EBU R 128) and played at the same level, so a quiet song from 1975 does not drown next to a loud one from 2015. Never turned up into clipping. |
| **Find** | `Ctrl+F` searches artist, title, album and cassette names across the whole shelf and winds the right tape to the right place. |
| **Record** | The REC key records what the computer is playing, or the microphone, as a new track at the end of the side (FLAC). |
| **Media keys** | Play/pause, stop, next and previous on your keyboard, headset and desktop media applet (MPRIS). |
| **The case** | Flip the case open for the track list of both sides. |
| **A big shelf** | The shelf scrolls, the cassettes keep a readable size however many you own. |
| **Mechanism** | Quiet motor, door and head noises, if you like them. One key turns them off. |
| **Moved your music?** | "Find missing files" looks for moved or converted files and puts the tapes right. |

<p align="center"><img src="docs/shelf.png" alt="The shelf with eight cassettes in different designs" width="100%"></p>
<p align="center"><img src="docs/case.png" alt="The opened case with the track list of both sides" width="100%"></p>

The cassettes and tracks in the pictures are made up.

## Requirements

- Linux with PulseAudio or PipeWire. Developed and tested on Debian 13 with KDE Plasma. The original ran on
  Windows too; this fork has **not** been tested there.
- A JDK, tested with OpenJDK 21.
- `ffmpeg` and `ffprobe` for everything except plain MP3 playback (other formats, levelling, recording).
- Optional: `python3` with GLib bindings (`python3-gi`) for the media keys, `pactl` for recording.

Whatever is missing switches its own feature off; the player still starts.

## Build and run

```bash
./build.sh
```

```bash
./run.sh
```

To try it without touching an existing library, give it an empty folder as its home:

```bash
PROBE=/tmp/cassette-try ./run.sh
```

The library is one file, `~/.cassettelibrary.json`. **The original 0.1.2 uses the same file but cannot read
what this fork writes.** Keep a copy if you want to go back.

## Keys

| Key | |
|---|---|
| `Space` | play / stop |
| `←` `→` | rewind / fast forward |
| `Page Up` `Page Down` | track search back / forward |
| `Ctrl+F` | find a track in all cassettes |
| `I` | open or close the case |
| `R` | record |
| `0` | counter reset |
| `Esc` `Backspace` | stop, then back to the shelf |

## Settings

Options go on the command line of `run.sh` or, one per line, into a file `run.local` next to it.

| Option | |
|---|---|
| `-Dcassette.record.folder=<folder>` | where recordings are stored (default `~/Cassette recordings`) |
| `-Dcassette.record.source=<name>` | a PulseAudio/PipeWire source to record from |
| `-Dcassette.record.maxminutes=<n>` | a recording ends by itself after this time (default 60) |
| `-Dcassette.mediakeys=off` | do not show the player to the desktop |
| `-Dcassette.language=en` or `de` | language of menus and tips (default: that of the system; English and German exist) |
| `-Dcassette.ffmpeg=<path>`, `-Dcassette.ffprobe=<path>` | other ffmpeg binaries |
| `-Dcassette.tapemachine=<folder>` | see below |

### The TAPE MACHINE keys

The keys TAPE MACHINE, TAPE (I, II, IV) and DOLBY NR are a remote control for a tape simulation **that is
not part of this project**. Without one they stay dark and everything else works.

If you run your own (for example a PipeWire filter chain with a tape plugin), the player expects a folder
with two executables, `band-an` (on) and `band-aus` (off), and optionally a settings file
`einstellung.conf` with lines like `Saturation = 25`, in which the tape type keys change the values
`Tape Type`, `Saturation`, `Lowpass Frequency`, `Noise Amount` and `Noise Enabled`. Point the player to it
with `-Dcassette.tapemachine=<folder>`. The player never touches the sound system itself.

## Tests

```bash
test/run.sh
```

About 190 checks without a window and without audible sound, each run in its own temporary home and on its
own D-Bus session, so nothing of yours is touched. One bench reads a copy of your library if you have one.
The names and the output of the benches are German.

## State of things

This fork was built for one person's daily listening and is shared as it is. What the test benches cover
works; a few things only a human can judge (how the levelling sounds, the mechanism noises, dialogs on
other desktops) have seen little testing so far. Bug reports are welcome.

## Credits and licence

- Original program, cassette designs and artwork: **Ismael Aguilera**, Cassette Retro Player 0.1.2,
  published on SourceForge under the Apache License 2.0.
- This fork: the same licence, see [LICENSE](LICENSE). What changed is listed in [CHANGES.md](CHANGES.md),
  bundled third-party code in [NOTICE](NOTICE).
