# Built by packaging/build-rpm.sh, which hands over the version and the folder with the staged files.
Name:           cassette-retro-player
Version:        %{player_version}
Release:        1%{?dist}
Summary:        Your music as mixtapes, on a tape deck that behaves like one
License:        Apache-2.0
URL:            https://github.com/ro0tf1sh/cassette-retro-player
BuildArch:      noarch

Requires:       java >= 1:21
Requires:       /usr/bin/ffmpeg
Requires:       /usr/bin/ffprobe
Recommends:     python3-gobject
Recommends:     pulseaudio-utils

%description
Drag a handful of songs into the window and you get a cassette with two
sides, a label you can design and a tape that remembers where you stopped.

The deck has a tape counter, VU meters, auto reverse, track search and
recording, and plays MP3, Opus, FLAC, M4A, Ogg Vorbis and WAV.

This is a fork of Cassette Retro Player 0.1.2 by Ismael Aguilera. The
libraries in /usr/share/cassette-retro-player/lib stay under their own
licenses, as listed in the file NOTICE.

%install
cp -a %{staged}/. %{buildroot}/
# the licence goes where rpm keeps licences
install -D -m 644 %{buildroot}%{_docdir}/%{name}/LICENSE %{buildroot}%{_licensedir}/%{name}/LICENSE
install -m 644 %{buildroot}%{_docdir}/%{name}/NOTICE %{buildroot}%{_licensedir}/%{name}/NOTICE
rm %{buildroot}%{_docdir}/%{name}/LICENSE %{buildroot}%{_docdir}/%{name}/NOTICE

%files
%license %{_licensedir}/%{name}
%doc %{_docdir}/%{name}
%{_bindir}/cassette-retro-player
%{_datadir}/cassette-retro-player
%{_datadir}/applications/cassette-retro-player.desktop
%{_datadir}/icons/hicolor/*/apps/cassette-retro-player.png
%{_mandir}/man1/cassette-retro-player.1*

%changelog
* %{player_date} ro0tf1sh <174520349+ro0tf1sh@users.noreply.github.com> - %{player_version}-1
- Version %{player_version} of the fork. See CHANGES.md.
