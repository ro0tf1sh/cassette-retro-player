# Changes to Cassette Retro Player 0.1.2

This fork starts from the last published source of the original
(SourceForge, commit 1406bde of 2021-02-02) and changes the following.

## Added

- Playback of Opus, FLAC, M4A/AAC, Ogg Vorbis and WAV through ffmpeg, next to the built-in MP3 player.
- `.m3u` / `.m3u8` playlists can be dropped; "Side A" / "Side B" pairs become one cassette.
- Deck panel: tape counter with reset and memory stop, time played and remaining, VU meters, auto reverse
  (off, once, loop), track search, mechanism noises, track display.
- The case of the cassette with the track list of both sides.
- Recording of the computer's output, the microphone, or both mixed, as a new track (FLAC). The key next to
  REC chooses: PC, MIC, P+M (0.67).
- Blank cassettes: a right click on the shelf puts an empty C46, C60, C90 or C120 there, to record on
  without having a music file first (0.67).
- Tape sound built into the player, a model of a cassette deck: saturation with hysteresis, treble that
  saturates first, head bump, wow and flutter, hiss that rises with the music, dropouts, crosstalk, noise
  reduction, tape types I, II and IV. On the keys TAPE MACHINE, TAPE and DOLBY NR, on by default (0.68).
- A setup program for Windows that brings a Java runtime and FFmpeg along, and recording from the sound
  inputs of Windows (0.68).
- The same loudness from track to track (EBU R 128, measured once per file in the background).
- Search across all cassettes.
- Media keys and desktop media applet through MPRIS.
- "Find missing files" for music that was moved or converted.
- Optional remote control for an external tape simulation.
- German translation of menus, tips and dialogs.
- A scrolling shelf with cassettes of a fixed, readable size.
- Test benches (`test/`), build and start scripts.
- Packages for Debian and Fedora (`packaging/`), and a version number of its own: this is 0.66 of the fork.
- A look taken from Cassette Retro Player 0.2.0, the author's new version: transport keys with symbol, name
  and a light bar, every cassette of the shelf in a tile of its own with its name underneath, and a fader
  for the volume on the deck. Drawn anew for this fork, nothing of its code is used (0.69).
- SLEEP key: the deck stops when the music of the side ends, whatever auto reverse says. The last half
  minute fades out and the stop makes no noise; the key switches itself off (0.70).
- "Not on a cassette yet": a window that lists the music of a music folder that is on no cassette, to
  make cassettes of it. The player asks for the folder the first time and only reads in it. In the same
  window "Mixtape of the week" draws a cassette of 2 x 45 minutes from that music, the same one for the
  whole week. Both are reached by a click on the tile after the last cassette, which now opens the menu
  of the shelf (0.70).
- MP3 files whose length the library knows are no longer read as a whole when they are opened, and going on
  in the middle of a track of constant bit rate reads only from that place on. Both took long on a network
  drive. A file that was replaced is counted through as before (0.71).
- "Change the songs" has keys to add, move and remove songs. They could only be reached with the right mouse key, which did
  nothing on Linux. Long lists scroll, an empty side takes songs, and the name of the cassette no longer gets lost (0.71).
- The player can start minimized after logging in (menu of the shelf, Linux) (0.71).
- A second start brings the window of the running player to the front. Two players at once used to overwrite each
  other's library (0.71).
- Cassettes can be put into the deck with NFC cards on a card reader (PC/SC). Cards laid on one after the other
  play in that order, each with both sides (0.71).
- The length of a new MP3 is told from its beginning and its end, all of it is read only if that leaves a
  doubt. Drawing a mixtape from music on a network drive took minutes because of it (0.71).
- Faster start: the shelf is drawn once instead of three times and its cassettes at the same time, a cassette is
  drawn anew only if something on it changed, and the design editor is built when it is first needed. The track
  the tape stands at is opened when the cassette is put in, not when PLAY is pressed (0.71).
- The window opens without waiting for the files of the library. Whether they are there and unchanged is
  looked up in the background afterwards (0.71).
- The tile for new cassettes stands first on the shelf instead of last. Its menu says under every entry what
  it does. The menu of a cassette holds only what concerns that cassette. Making a cassette, looking for
  missing files and putting cassettes right no longer stop the window while they read files (0.71).
- "Your year on tape": the player counts what is listened to, in a file in the home folder that never
  leaves the computer, and a window adds up a year: hours, days, months, the tracks heard most often, the
  cassettes heard longest, and a cassette of the most played. The counting can be switched off there
  (0.70).
- Mini player: the key MINI of the deck, or `M`, makes the window small and keeps it on top of the others,
  with the cassette, two level meters, the track and small transport keys (0.70).
- TUBE, a fifth position of the TAPE switch: only what warms the sound, as a valve stage does. The saturation
  and the lift in the bass of type I, and nothing that hisses, wavers or drops out; the treble runs to the
  top. The player always makes it itself: where an external tape machine is used, TUBE switches that machine
  off and puts the user's own sound back into its settings file (0.70).
- A script that builds a folder for Windows with the player, a Java runtime and a starter exe
  (`packaging/build-windows.sh`). On Windows the REC key says that recording is not available there.

## Changed

- The library stores the full data of every track, so it opens in about a second instead of reading every
  music file. The original cannot read this format.
- Both sides of a cassette are equally long in time (the original made them equal in frames, which is the
  same only for MP3 at one sample rate).
- The background is anthracite instead of turquoise; the tape and the window of the cassette were redrawn
  so the amount of tape is visible on it.
- The cassette and the front panel are drawn with light and depth: a case with grain, bevelled edges and
  a shadow, a tinted field that shows both windings and the reel discs, hubs with the spindle of the drive
  in them, cross-head screws, a label that lies recessed. The panel is brushed metal with glass in front of
  the meters, a glowing display and keys that sit in the plate. All of it is made once and then copied;
  a running tape paints the two reels and the needles only.
- The Windows look and feel is only asked for on Windows.
- "Open file location" opens the file manager of the system.
- No debug output on the terminal.

## Fixed

- Files dragged in from a file manager were refused, all of them, when the name of one held square brackets
  (0.66.1). The player now reads the list of dragged files itself (`FileDropZone`).
- MP3 playback could stand still while the deck showed PLAY, after a track was stopped and started again in
  the same moment (a late end-of-track notice stopped the new run).
- The design editor crashed on a cassette with a single label colour.
- Tracks could be skipped after a cassette was rebuilt (duplicate end-of-track listeners).
- The context menu of a cassette did not open on Linux.
- A track whose file is missing keeps its place on the tape and is skipped, instead of an error.
- A cassette that was played while its music folder was missing plays again once the folder is back, and the tape
  stays where it stood (0.71).
- The LEVEL AUTO key works at once in the running track, not only from the next track on.
- Messages of the TAPE MACHINE keys are translated.
- The mechanism noises are much quieter (22 percent of before) and their level can be set. The click of the
  transport keys is as quiet as they are and is switched off by the SND key too.
- A running tape needed a whole processor core for painting. The background is rendered once per window
  size, and while the tape runs only the reels, the tape window, the counter and the meters are painted again.
  The front panel is made in memory and copied to the screen instead of being painted straight onto it.
  The meters are painted 20 times a second and the reels of a playing tape 17 times, which is as much as the
  eye follows. Winding keeps the full rate.
- Putting a cassette into the deck sounds like two soft clicks, no longer like a signal.
- The cassette and the front panel are put together from finished layers: the shell with its label is one
  picture with holes, each reel hub a small picture per position, the faces of the meters one picture. While a
  tape runs, a new picture is a few copies and a few lines.
- The noises of the mechanism held six lines to the sound card open as long as the program ran, each with a
  thread of its own. A line is now open only while a noise sounds.
- The noise of blank tape is loaded once instead of once for every ten seconds of blank tape of every cassette.
- Timers no longer work when nothing moves: the still part of the front panel and the cassette are painted
  again only when they show something else, the winding timer stops at the end of the tape, the state for the
  media keys is only put together when a desktop listens, and a key of the deck no longer walks through every
  file of the library.
- An MP3 file is read from the disk while it plays. Every MP3 that was opened once used to stay in memory as
  a whole for as long as the program ran.
- The next track is opened in the background while the current one plays. Opening it (tags, length, for
  everything but MP3 a call of ffprobe) used to happen in the moment of the change, in the thread of the
  window.
- The shelf is painted again when the mouse is over another cassette, not at every movement of the mouse.
- Blocks that existed several times are one helper each (volume on a line, ending a take, leaving an editor);
  the unused debug output of the tracks is removed.
- "Cancel" in the colour dialog of the design editor keeps the colour, and the dialog cannot open a second
  time when the focus comes back. The correction follows the one the original author made in his helper
  library IamdUI.
- A library file that cannot be read is no longer taken for an empty library and overwritten: the player says
  so and keeps the file as a copy before it stores anything.
- A failure inside a playing track is reported and stops the deck; it used to leave the deck standing in PLAY.
- Tracks of an hour or more showed their minutes as 00.
- Removing a cassette from the shelf could silently put its neighbour into the deck.
- Volume, status and the commands of the tape machine are safe to use from the playing threads and the window
  at the same time.

## Removed

- The unfinished 3D export of the original, which did not compile without files that were never published.
