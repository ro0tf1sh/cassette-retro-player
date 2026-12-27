import subprocess, sys
ziel = sys.argv[1]
basis = ["ffmpeg", "-nostdin", "-v", "error", "-y", "-f", "lavfi", "-i", "sine=frequency=440:duration=6:sample_rate=48000",
         "-af", "volume=-60dB,aformat=channel_layouts=stereo", "-metadata", "artist=Pruef Kuenstler", "-metadata", "title=Pruef Titel",
         "-metadata", "date=1999-05-01", "-metadata", "album=Pruef Album"]
for name, extra in [("ton.opus", ["-c:a", "libopus", "-b:a", "96k"]), ("ton.flac", ["-ar", "44100", "-c:a", "flac"]),
                    ("ton.m4a", ["-c:a", "aac", "-b:a", "128k"]), ("ton.ogg", ["-c:a", "libvorbis"]), ("ton.wav", []),
                    ("hoch.flac", ["-ar", "96000", "-sample_fmt", "s32", "-c:a", "flac"]),
                    ("ton.mp3", ["-ar", "44100", "-c:a", "libmp3lame", "-b:a", "192k"])]:
    r = subprocess.run(basis + extra + [f"{ziel}/{name}"], stdin=subprocess.DEVNULL, capture_output=True, text=True)
    print(name, r.returncode, r.stderr.strip()[:150])

# Fuer die Lautstaerke-Angleichung: derselbe Ton laut und leise. Die Quelle liefert -18 dBFS, also Spitze -6 und -26 dBFS.
for name, pegel, extra in [("laut.opus", 12, ["-c:a", "libopus", "-b:a", "96k"]), ("leise.opus", -8, ["-c:a", "libopus", "-b:a", "96k"]),
                           ("laut.mp3", 12, ["-ar", "44100", "-c:a", "libmp3lame", "-b:a", "192k"])]:
    r = subprocess.run(["ffmpeg", "-nostdin", "-v", "error", "-y", "-f", "lavfi", "-i", "sine=frequency=440:duration=6:sample_rate=48000",
                        "-af", f"volume={pegel}dB,aformat=channel_layouts=stereo", "-metadata", "artist=Pegel", "-metadata", f"title={name}"] + extra + [f"{ziel}/{name}"],
                       stdin=subprocess.DEVNULL, capture_output=True, text=True)
    print(name, r.returncode, r.stderr.strip()[:150])
