<p align="center"><img src="docs/deck.webp" alt="Cassette Retro Player playing: the reels turn, the counter runs and the two VU needles follow the music" width="100%"></p>

# Cassette Retro Player

**Your music as mixtapes, on a deck that behaves like one.**

Drag a handful of songs into the window and you get a cassette with two sides, a label you can design and
a tape that remembers where you stopped. No shuffle, no endless queue. You pick a tape, press play and
listen to it the way it was put together.

This is a fork of [Cassette Retro Player 0.1.2](https://sourceforge.net/projects/cassette-retro-player/)
by Ismael Aguilera. The original gave the idea and the lovely cassettes; this fork adds the tape deck
around them and plays modern formats. The look of the transport keys, of the tiles of the shelf and of the
volume fader follows his new version, [Cassette Retro Player 0.2.0](https://github.com/iams83/CassetteRetroPlayer).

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
| **Record** | The REC key records what the computer is playing, the microphone, or both together, as a new track at the end of the side (FLAC). |
| **Media keys** | Play/pause, stop, next and previous on your keyboard, headset and desktop media applet (MPRIS). |
| **The case** | Flip the case open for the track list of both sides. |
| **A big shelf** | The shelf scrolls, the cassettes keep a readable size however many you own. Every cassette sits in a tile of its own with its name underneath. |
| **Mechanism** | Quiet motor, door and head noises, if you like them. One key turns them off. |
| **Music you forgot** | "Choose songs myself" lists the music of your music folder that is on no cassette yet, and "Have a mixtape drawn" makes a cassette of 2 x 45 minutes from it. |
| **Your year on tape** | The player counts what you listen to, on your computer only, and adds up a year: hours, months, the tracks heard most often, and a cassette of them. |
| **Sleep** | The SLEEP key stops the deck at the end of the side, with a fade. |
| **Mini player** | One key makes the window small and keeps it on top of the others. |
| **Tape sound** | A model of a cassette deck: saturation, wow and flutter, hiss, noise reduction, tape types I, II and IV, or TUBE for the warmth alone. |
| **Moved your music?** | "Repair cassettes" looks for moved or converted files and puts the tapes right. |

<p align="center"><img src="docs/shelf.png" alt="The shelf with eight cassettes in different designs, the dashed tile in front opens the menu" width="100%"></p>
<p align="center"><img src="docs/mini.png" alt="The mini player: the cassette, two level meters, the track and small transport keys" width="380"></p>
<p align="center"><img src="docs/case.png" alt="The opened case with the track list of both sides" width="100%"></p>

The cassettes and tracks in the pictures are made up.

## First steps

A walk through the player in ten minutes. Everything here is explained in full further down.

1. **Make a cassette.** Drag a handful of music files or a playlist from your file manager onto the
   shelf. The files stay where they are, the cassette only notes
   where they lie.
2. **Play it.** Click on the cassette; it goes into the deck. Press Play, or the space bar. Flip turns
   the tape over to the other side, Eject brings you back to the shelf.
3. **Tell the player where your music is.** Click on the first tile of the shelf, **New cassette and more**, and choose
   **Choose songs myself**. The first time the player asks for your music folder and proposes
   the one most of your cassettes come from. It only reads in that folder. After that the window lists the
   music that is on no cassette.
4. **Let it suggest a tape.** **Have a mixtape drawn**, in the same menu, draws 2 x 45 minutes from that
   music. **Another one** draws again, **Take it** puts the cassette on the shelf.
5. **Choose the sound.** With a cassette in the deck, TAPE MACHINE switches the tape sound on and off, and
   TAPE walks through the tape types I, II, IV and TUBE. TUBE is the warmth without hiss and flutter.
6. **Fall asleep to it.** SLEEP stops the deck when the music of the side ends. The last half minute fades
   out.
7. **Make it small.** MINI, or the key `M`, shrinks the window to a small player that stays on top of the
   other windows. The same key brings the whole player back.
8. **Look back.** After a few days, **What I listened to this year**, in the same menu, shows it.
   The counting happens in a file in your home folder that never leaves the computer, and it can be
   switched off in that window.

There are no settings to make before you start. Whatever the player needs to know, it asks when it needs
it; what can be adjusted beyond that is in [Settings](#settings).

## The controls, one by one

<p align="center"><img src="docs/deck.png" alt="The front panel of the deck with the row of transport keys below it" width="100%"></p>

Every key shows a tip when the mouse rests on it.

### The shelf

<p align="center"><img src="docs/menu.png" alt="The menu of the shelf, with a line under every entry that says what it does" width="100%"></p>

| | |
|---|---|
| Drag music files or a playlist onto the shelf | makes a new cassette. The files are split over side A and side B so that both sides play equally long. |
| **New cassette and more**, the first tile of the shelf | opens the menu for everything that has to do with the whole shelf; under every entry stands what it does |
| **Blank tape to record on**, in that menu | puts an empty C46, C60, C90 or C120 on the shelf, to record on. No music file is needed. Both sides are blank tape of half that length; what you record lands at the start of the side, the rest stays blank. |
| Right click on the free part of the shelf | opens the same menu |
| **Choose songs myself**, in that menu | lists the music of your music folder that is on no cassette. Type to narrow the list, select files and make a cassette of them, or drag them onto the shelf or into a track list. The first time the player asks for the folder and suggests the one most of your cassettes come from; it only reads in it. The folder is searched each time the window opens, nothing runs in the background. |
| **Have a mixtape drawn**, in that menu | draws a cassette of 2 x 45 minutes from the music that is on no cassette yet, both sides about equally long. The same week gives the same suggestion, **Another one** draws again, **Take it** puts it on the shelf as "Week 53 / 2026". Tracks longer than 18 minutes are left out. |
| **Your year on tape** | what you listened to in a year: how long and on how many days, month by month, the tracks heard most often and the cassettes heard longest. **Make a cassette of the most played** puts the top tracks on a cassette "Best of 2026", as many as fit on 2 x 45 minutes. For this the player writes down every track that played for half a minute (or half of a shorter track), one line each in `~/.cassettelibrary.plays.tsv`. The file stays on your computer; **Count what I listen to** in that window switches the counting off, and deleting the file forgets everything. |
| Left click on a cassette | puts it into the deck |
| Right click on a cassette | **Change the songs**, **Change look and label**, **NFC card**, **Delete this cassette** |
| **NFC card** | lay a card on the reader and it belongs to this cassette, see below |
| **Music moved? Repair cassettes**, in the menu of the shelf | checks whether every music file of every cassette is in its place. If some are not, it asks for the folder where the music is now and puts the cassettes right |
| **Start when I log in**, in the menu of the shelf | (Linux) the player starts minimized when you log in, so that an NFC card plays at any time without opening anything. The system settings show the same entry under autostart |
| Mouse wheel | scrolls the shelf |
| `Ctrl` + mouse wheel | more or fewer cassettes in a row |
| `←` `→` `↑` `↓`, `Enter` | choose a cassette, put it into the deck |

### Cassettes as NFC cards

With an NFC card reader on USB a cassette can be a real card in your hand: lay it on the reader and it plays,
side A and then side B. Lay on more cards while it plays and they wait in that order. The cassettes that come
next are shown above the deck. EJECT ends the row.

Right click on a cassette, **NFC card**, and lay the card on. An unknown card can also simply be laid on
once cards are in use: the player then asks for its cassette. One card may play several cassettes, one after the other.

The player only reads the number that every card has from the factory. Nothing is written to a card, so NTAG213
cards, stickers and key tags all do. Phones do not work, their number changes each time. The reader has to
speak PC/SC, as the usual USB readers do. On Linux the package `pcscd` is needed. So far this was tested with
a simulated reader only. The first time the
window asks whether the reader it found is yours. The player speaks to no other device, so a security key such
as a YubiKey is left alone. A card that lies on the reader when the player starts does not play until it is laid on anew.
`-Dcassette.cards=off` switches all of this off.

**Change the songs** shows the two sides as lists, with keys below each to add, move, put on the other side and remove songs, and the name of the cassette above. Files and playlists can also be dragged into a list. A right click on a song offers the same and shows its file in the file manager. A file that is on the cassette already is not added again.

<p align="center"><img src="docs/songs.png" alt="Change the songs: both sides of the cassette as lists with keys to add, move and remove songs" width="100%"></p>

**Change look and label** changes the design of the label (three designs), the colours of case, label, text and reels, the fonts, and what is written in the header line and the body of the label.

### The transport keys

The row at the bottom, from left to right. A small light on the key is on while it is down: green for play
and winding, amber for pause.

| Key | |
|---|---|
| **Eject** | stops and goes back to the shelf |
| **Stop** | stops. The tape stays where it is, also when the program is closed. |
| **Rewind**, **Fast forward** | wind the tape, with the sound of the motor |
| **Play** | plays from where the tape stands |
| **Pause** | holds the tape, pressed again it runs on |
| **Flip** | turns the cassette over to the other side, at the same place of the tape |

The fader **VOL** at the right end of the front panel sets the volume: drag it, or turn the mouse wheel over
it. The mouse wheel over the cassette does the same.

### The front panel, left: counter and meters

| | |
|---|---|
| **COUNTER** | a three-digit tape counter. It counts turns of the reel like a real one, so it is not a clock: it runs faster at the start of a side than at the end. |
| **RESET** (round key) | sets the counter to 000 at this place of the tape |
| **MEM** | memory stop: rewinding stops by itself where the counter reads 000 |
| **TIME**, **REMAINING** | time played and time left on this side |
| **VU** L and R | the level of the left and the right channel. The red lamp lights when the needle goes beyond +3. |

### The front panel, right: display and keys

| | |
|---|---|
| Display | side, number of the track on this side, artist and title |
| **AUTO REVERSE** OFF / ONCE / LOOP | what happens at the end of a side: stop, play the other side and stop, or turn at every end until you stop it |
| **SLEEP** ZZZ | for falling asleep: the deck stops when the music of this side ends, whatever auto reverse says. The last half minute fades out, the stop makes no noise, and the key switches itself off |
| **TRACK SEARCH** back / forward | winds to the start of this track (pressed again: the one before) or of the next track, and plays |
| **SIZE** MINI | the mini player: the window becomes small and stays on top of the others. It shows the cassette with its turning reels, two level meters, the track, the time, and the transport keys in small. The last key, or `M`, brings the whole player back; so does EJECT. The small window comes back where you left it. |
| **MECH** SND | the noises of the mechanism on or off: the click of the keys, motor while winding, the cassette door, the head |
| **LEVEL** AUTO | the same loudness from track to track. Every file is measured once in the background; the tip of the key says how many are still to be measured. Works at once, also in the middle of a track. |
| **CASE** LIST | opens the case with the track list of both sides, the running track is marked. A click on the case closes it. |
| FIND | searches artist, title, album and cassette names in all cassettes. Several words narrow the search. `Enter` or a double click winds the tape to the track and plays. |
| **RECORD** REC | records onto this side as a new track at its end. Pressed again (or Stop) ends the take. The lamp is red while recording, counter, time and reels run along. |
| PC / MIC / P+M | what REC records: what the computer is playing, the microphone, or both mixed into one take. In a call, PC is the others and P+M is the others and you. |
| **TAPE MACHINE**, **TAPE**, **DOLBY NR** | the tape sound: on and off, tape type I, II or IV or TUBE (warmth only), noise reduction. See [below](#the-tape-machine-keys). |

## Requirements

- Linux with PulseAudio or PipeWire, or Windows 10 or 11 (64 bit). Developed on Debian 13 with KDE Plasma,
  the packages are tried on Debian 13, Fedora 45 and Windows 11.
- A JDK, tested with OpenJDK 21.
- `ffmpeg` and `ffprobe` for everything except plain MP3 playback (other formats, levelling, recording).
- Optional: `python3` with GLib bindings (`python3-gi`) for the media keys, `pactl` for recording.

Whatever is missing switches its own feature off; the player still starts.

## Install

Version 0.71 comes as a package for Debian 13 (trixie) and for Fedora 45 and as a setup program for
Windows, on the [releases page](https://github.com/ro0tf1sh/cassette-retro-player/releases). All of them
bring the Java runtime and ffmpeg along and put "Cassette Retro Player" into the menu of the desktop.

Debian and what is built on it:

```bash
sudo apt install ./cassette-retro-player_0.71-1_all.deb
```

Fedora:

```bash
sudo dnf install ./cassette-retro-player-0.71-1.fc45.noarch.rpm
```

Windows 10 or 11 (64 bit): run `cassette-retro-player-0.71-windows-x64-setup.exe`. It installs for you
alone, asks for no administrator rights, and is removed again under "Apps" in the settings of Windows. The
file is not signed, so Windows shows "Windows protected your PC" first: "More info", then "Run anyway".

On Windows REC records from a sound input, the microphone or the line input. What the computer itself is
playing can be recorded only where the sound card offers an input for it ("Stereo Mix"). The media keys of
the desktop are not there on Windows.

The packages are built with `packaging/build-deb.sh`, `packaging/build-rpm.sh` and
`packaging/build-windows.sh`. The Windows package holds a Java runtime and FFmpeg (LGPL build), both unchanged.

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
| `I` or `Insert` | open or close the case |
| `M` | mini player and back |
| `R` | record |
| `0` | counter reset |
| `Esc` `Backspace` | stop, then back to the shelf |
| `←` `→` `↑` `↓`, `Enter` | on the shelf: choose a cassette, put it into the deck |
| media keys | play/pause, stop, next and previous track |

## Settings

Options go on the command line of `run.sh` or, one per line, into a file `run.local` next to it. Installed
from a package, the file is `~/.config/cassette-retro-player/options`.

| Option | |
|---|---|
| `-Dcassette.record.folder=<folder>` | where recordings are stored (default `~/Cassette recordings`) |
| `-Dcassette.record.source=<name>` | a PulseAudio/PipeWire source to record from |
| `-Dcassette.record.maxminutes=<n>` | a recording ends by itself after this time (default 60) |
| `-Dcassette.mechanic.volume=<0..100>` | how loud the mechanism noises are (default 22) |
| `-Dcassette.mediakeys=off` | do not show the player to the desktop |
| `-Dcassette.language=en` or `de` | language of menus and tips (default: that of the system; English and German exist) |
| `-Dcassette.ffmpeg=<path>`, `-Dcassette.ffprobe=<path>` | other ffmpeg binaries |
| `-Dcassette.tapemachine=<folder>` | an external tape simulation, see below |

### The TAPE MACHINE keys

The player has a tape sound of its own, a model of a cassette deck. TAPE MACHINE switches it on and off
within the music that is playing, TAPE chooses the kind of tape and DOLBY NR the noise reduction.

What the model does: the tape saturates, and it remembers where its magnetisation came from (hysteresis).
Treble is lifted before the tape and lowered after it, as a cassette recorder does, so loud treble is
squeezed long before loud bass. The head lifts the bass a little around 90 Hz and the treble ends early.
The tape speed wanders (wow and flutter, each with a regular and a random part). The tape hisses, more
so under loud music, a short dropout comes now and then, and a little of each channel is heard in the other.

| | Type I (normal) | Type II (chrome) | Type IV (metal) |
|---|---|---|---|
| Loud tone at 8 kHz is squeezed by | 2.4 dB | 0.7 dB | 0.1 dB |
| Third harmonic of a loud tone at 1 kHz | 31 dB below it | 33 dB | 37 dB |
| Level at 15 kHz | -6.2 dB | -2.8 dB | -1.4 dB |
| Hiss without noise reduction (RMS, full scale) | -60 dB | -63 dB | -65 dB |
| Largest deviation of the pitch | 0.19 % | 0.16 % | 0.13 % |

Noise reduction takes 10 dB of the hiss away above 1.5 kHz. Music of ordinary loudness comes out as loud as
it went in. Switched off, the sound is untouched, bit for bit. These numbers are measured by `test/run.sh`.

**TUBE** is a fifth position of TAPE for those who like the warmth and not the wear: the saturation and the
lift in the bass of type I, and nothing else of the tape. No hiss, no wow and flutter, no dropouts, no
crosstalk, and the treble runs to the top. The noise reduction has nothing to do there. TUBE always comes
from the player itself: with an external tape machine (see below) the key switches that machine off, and
any other tape type switches it on again.

The same keys can instead be a remote control for a tape simulation **that is not part of this project**.
Where one is found, the built-in tape sound stays off, so that the music never passes two tapes.

If you run your own (for example a PipeWire filter chain with a tape plugin), the player expects a folder
with two executables, `band-an` (on) and `band-aus` (off), and optionally a settings file
`einstellung.conf` with lines like `Saturation = 25`, in which the tape type keys change the values
`Tape Type`, `Saturation`, `Lowpass Frequency`, `Noise Amount` and `Noise Enabled`. Point the player to it
with `-Dcassette.tapemachine=<folder>`. The player never touches the sound system itself.

## Tests

```bash
test/run.sh
```

More than 500 checks without a window and without audible sound, each run in its own temporary home and on its
own D-Bus session, so nothing of yours is touched. One bench reads a copy of your library if you have one.
The names and the output of the benches are German.

## State of things

This fork was built for one person's daily listening and is shared as it is. What the test benches cover
works; a few things only a human can judge (how the levelling sounds, the mechanism noises, dialogs on
other desktops) have seen little testing so far. Bug reports are welcome.

## Credits and licence

- Original program, cassette designs and artwork: **Ismael Aguilera**, Cassette Retro Player 0.1.2,
  published on SourceForge under the Apache License 2.0. He now keeps the original at
  [iams83/CassetteRetroPlayer](https://github.com/iams83/CassetteRetroPlayer) and its helper library at
  [iams83/IamdUI](https://github.com/iams83/IamdUI), both under the same licence.
- This fork: the same licence, see [LICENSE](LICENSE). What changed is listed in [CHANGES.md](CHANGES.md),
  bundled third-party code in [NOTICE](NOTICE).
