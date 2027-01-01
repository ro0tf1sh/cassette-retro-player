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

# Zehn Minuten MP3 fuer den Stand mp3: feste Bitrate mit und ohne Kopf, wechselnde Bitrate. Rauschen, damit kein Rahmen dem anderen gleicht.
for name, extra in [("lang-fest.mp3", ["-b:a", "192k"]), ("lang-ohne-kopf.mp3", ["-b:a", "128k", "-write_xing", "0"]), ("lang-wechselnd.mp3", ["-q:a", "4"])]:
    r = subprocess.run(["ffmpeg", "-nostdin", "-v", "error", "-y", "-f", "lavfi", "-i", "anoisesrc=duration=600:sample_rate=44100:seed=7:amplitude=0.01",
                        "-af", "volume='0.2+0.8*mod(floor(t/7),2)':eval=frame,aformat=channel_layouts=stereo", "-c:a", "libmp3lame", "-metadata", "artist=Lang", "-metadata", f"title={name}"] + extra + [f"{ziel}/{name}"],
                       stdin=subprocess.DEVNULL, capture_output=True, text=True)
    print(name, r.returncode, r.stderr.strip()[:150])

# Stille an den Raendern, dazwischen Rauschen, wechselnde Bitrate und kein Kopf: Anfang und Ende sehen aus wie feste Bitrate
r = subprocess.run(["ffmpeg", "-nostdin", "-v", "error", "-y", "-f", "lavfi", "-i", "anoisesrc=duration=400:sample_rate=48000:seed=7:amplitude=0.3",
                    "-af", "volume='between(t,8,392)':eval=frame,aformat=channel_layouts=stereo", "-c:a", "libmp3lame", "-q:a", "2", "-write_xing", "0",
                    "-metadata", "artist=Rand", "-metadata", "title=Rand", f"{ziel}/stille-raender.mp3"], stdin=subprocess.DEVNULL, capture_output=True, text=True)
print("stille-raender.mp3", r.returncode, r.stderr.strip()[:150])
# Kurze Stuecke, die der Stand mp3 von vorn bis zum Ende spielt
for name, extra in [("kurz-fest.mp3", ["-b:a", "192k"]), ("kurz-ohne-kopf.mp3", ["-b:a", "128k", "-write_xing", "0"]), ("kurz-wechselnd.mp3", ["-q:a", "4"])]:
    r = subprocess.run(["ffmpeg", "-nostdin", "-v", "error", "-y", "-f", "lavfi", "-i", "anoisesrc=duration=4:sample_rate=44100:seed=7:amplitude=0.01",
                        "-af", "aformat=channel_layouts=stereo", "-c:a", "libmp3lame", "-metadata", "artist=Kurz", "-metadata", f"title={name}"] + extra + [f"{ziel}/{name}"],
                       stdin=subprocess.DEVNULL, capture_output=True, text=True)
    print(name, r.returncode, r.stderr.strip()[:150])
