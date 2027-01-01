#!/bin/sh
# Cuts one continuous tone into two files per format, for GaplessTest.
set -eu

out="$(dirname "$0")/../core/playback/src/androidTest/assets/gapless"
mkdir -p "$out"

make_half() {
    name=$1 rate=$2 start=$3
    shift 3
    ffmpeg -hide_banner -loglevel error -y \
        -f lavfi -i "sine=frequency=997:sample_rate=$rate:duration=2" \
        -af "atrim=start_sample=$start:end_sample=$((start + rate)),asetpts=PTS-STARTPTS" \
        -map_metadata -1 -fflags +bitexact -flags:a +bitexact "$@" "$out/$name"
}

for half in 1 2; do
    make_half "mp3_$half.mp3" 44100 $(((half - 1) * 44100)) -c:a libmp3lame -b:a 128k
    make_half "m4a_$half.m4a" 44100 $(((half - 1) * 44100)) -c:a aac -b:a 128k
    make_half "flac_$half.flac" 44100 $(((half - 1) * 44100)) -c:a flac
    make_half "wav_$half.wav" 44100 $(((half - 1) * 44100)) -c:a pcm_s16le
    make_half "opus_$half.ogg" 48000 $(((half - 1) * 48000)) -c:a libopus -b:a 96k
done
