#!/usr/bin/env bash
# Builds a few short test songs (tones) with real tags and cover art.
set -e
mkdir -p songs covers
mk() { # file title artist album genre year f1 f2 colour1 colour2
  ffmpeg -loglevel error -y -f lavfi -i "gradients=s=600x600:c0=$9:c1=${10}:x0=0:y0=0:x1=600:y1=600:duration=1" -frames:v 1 "covers/$1.png"
  ffmpeg -loglevel error -y -f lavfi -i "sine=frequency=$7:duration=48" -f lavfi -i "sine=frequency=$8:duration=48" \
    -filter_complex "[0][1]amix=inputs=2,volume=0.5" -ar 44100 "songs/$1.wav"
  ffmpeg -loglevel error -y -i "songs/$1.wav" -i "covers/$1.png" -map 0 -map 1 -c:a libmp3lame -b:a 128k -c:v png \
    -id3v2_version 3 -metadata title="$2" -metadata artist="$3" -metadata album="$4" -metadata genre="$5" -metadata date="$6" \
    -metadata:s:v title="Album cover" -metadata:s:v comment="Cover (front)" -disposition:v attached_pic "songs/$1.mp3"
  rm "songs/$1.wav"
}
mk "Night Drive"   "Night Drive"   "Lumen Coast" "Neon Hours"   "Synthwave" 2021 220 330 0x6a3fd0 0x2ec5ff
mk "Glass Rain"    "Glass Rain"    "Lumen Coast" "Neon Hours"   "Synthwave" 2021 247 370 0x3fd0c0 0x1a2a6c
mk "Monsoon Letter" "Monsoon Letter" "Tara Veda"  "Ink and Rain" "Indie"     2019 262 392 0xf2709c 0xff9472
mk "Paper Lanterns" "Paper Lanterns" "Tara Veda"  "Ink and Rain" "Indie"     2019 294 440 0xf7b733 0xfc4a1a
mk "Low Orbit"     "Low Orbit"     "Kite Theory" "Low Orbit"    "Electronic" 2024 196 294 0x00c6ff 0x0072ff
mk "Slow Tide"     "Slow Tide"     "Kite Theory & Tara Veda" "Low Orbit" "Electronic" 2024 175 262 0x8e2de2 0x4a00e0
cp "songs/Night Drive.mp3" songs/night-drive-link.mp3
cat > songs/glass-rain.lrc <<'LRC'
[00:00.50]Light falls through the window
[00:04.00]Every drop a tiny lens
[00:08.00]Bending all the city colours
[00:12.00]Into places I have been
[00:16.00]Glass rain, glass rain
[00:20.00]Hold the light a little longer
[00:24.00]Glass rain, glass rain
[00:28.00]Till the morning comes again
LRC
ls -la songs
