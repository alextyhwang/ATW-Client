#!/bin/bash
# encode.sh NAME VERSION START [LUT]: rooms.mkv and ending.mkv, or all.mkv in one take, of SCENES_LAB/flight/NAME (240 pictures a second) become the film of a version in NAME/film:
# 60 a second, each the mean of three of four, which is a natural blur; H.264 in 1440 and 1080 lines; the launcher's picture at START; the menu's picture.
cd "$SCENES_LAB/flight/$1" || exit 1; v=$2; mkdir -p film; lut=${4:+lut3d=file=$4,}
count() { ffprobe -v error -count_packets -show_entries stream=nb_read_packets -of csv=p=0 "$1"; }
e=2160; if [ -f all.mkv ]; then R=$(count all.mkv); r=$(((R-e)/2740*2740)); in="-i all.mkv"; cut="[0:v]trim=start_frame=$((R-e-r)),setpts=N/240/TB"
else R=$(count rooms.mkv); E=$(count ending.mkv); r=$((R/2740*2740)); in="-i rooms.mkv -i ending.mkv"; 
  # Filmed apart, the ending can begin a little brighter or darker than the last room ends: it takes over the room's light and has its own after a second.
  one() { ffmpeg -v error -i "$1" -vf "select=eq(n\,$2),scale=320:180,format=rgb24" -frames:v 1 -f rawvideo -; }
  one rooms.mkv $((R-1)) > a.rgb; one ending.mkv $((E-e)) > b.rgb; g=$(python -c "import numpy as np;a,b=(np.fromfile(f,np.uint8).reshape(-1,3).mean(0) for f in ('a.rgb','b.rgb'));print('r=val*%.4f:g=val*%.4f:b=val*%.4f'%tuple(a/b))")
  echo "light $g"; cut="[0:v]trim=start_frame=$((R-r)),setpts=N/240/TB,format=gbrp[a];[1:v]trim=start_frame=$((E-e)),setpts=N/240/TB,format=gbrp,split=3[p][q][t];[p]trim=end_frame=240[x];[q]trim=end_frame=240,lutrgb=$g[y];[t]trim=start_frame=240,setpts=PTS-STARTPTS[z];[y][x]blend=all_expr='A+(B-A)*N/240'[w];[a][w][z]concat=n=3"; fi
# What is more than whole rooms is the lead, in which the shaders get used to the light.
one=$(python -c "print($r/480)"); end=$(python -c "print($r/240)"); all=$(python -c "print(round(($r+$e)/240-.017,3))")
[ -f master.mkv ] || ffmpeg -v error -y $in -filter_complex "$cut,tmix=frames=3:weights='1 1 1',select='eq(mod(n\,4)\,2)',setpts=N/60/TB,${lut}format=yuv444p10le" -r 60 -an -c:v libx264 -preset ultrafast -crf 5 -threads 12 master.mkv
x="aq-mode=3:aq-strength=0.8:ref=5:bframes=6:keyint=900:rc-lookahead=60:deblock=0,0"; c="scale=in_color_matrix=bt601:out_color_matrix=bt709"
enc() { ffmpeg -v error -y -i master.mkv -an -vf "$1" -threads $4 -c:v libx264 -preset slower -tune film -x264-params $x -pix_fmt yuv420p -crf $2 -force_key_frames "0,$3,$one,$end" -color_primaries bt709 -color_trc bt709 -colorspace bt709 -color_range tv -movflags +faststart part-$5.mp4 && mv part-$5.mp4 film/$v-$5.mp4; }
enc "$c" ${Q1440:-26} $3 8 1440 & enc "scale=1920:1080:flags=lanczos:in_color_matrix=bt601:out_color_matrix=bt709" ${Q1080:-26} $3 6 1080 & wait
ffmpeg -v error -y -ss $3 -i master.mkv -frames:v 1 cover.png; ffmpeg -v error -y -sseof -0.03 -i master.mkv -update 1 -frames:v 1 home.png
magick cover.png -quality 90 -sampling-factor 4:4:4 film/$v.jpg; magick home.png -quality 92 -sampling-factor 4:4:4 menu-$v.jpg
echo "{\"start\": $3, \"rooms\": [0, $one], \"ending\": $end, \"end\": $all}" > film/$v.json; cat film/$v.json; ls -la film
