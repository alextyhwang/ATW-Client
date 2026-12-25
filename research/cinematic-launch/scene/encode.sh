#!/bin/bash
# encode.sh NAME VERSION STARTS [LUT]: rooms.mkv and ending.mkv, or all.mkv in one take, of SCENES_LAB/flight/NAME (240 pictures a second) become the film of a version in NAME/film:
# 60 a second, each the mean of three of four, which is a natural blur; H.265 in 1440 lines, packed by pack.py; the launcher's picture at each of STARTS (seconds, "7,28,32"; the first in the first room, the others for faster starts); the menu's picture.
here=$(cd "$(dirname "$0")" && pwd -W 2>/dev/null || pwd); cd "$SCENES_LAB/flight/$1" || exit 1; v=$2; S=${3%%,*}; mkdir -p film; lut=${4:+lut3d=file=$4,}
count() { ffprobe -v error -count_packets -show_entries stream=nb_read_packets -of csv=p=0 "$1"; }
one() { ffmpeg -v error -i "$1" -vf "select=eq(n\,$2),scale=320:180,format=rgb24" -frames:v 1 -f rawvideo -; }
light() { python -c "import numpy as np;a,b=(np.fromfile(f,np.uint8).reshape(-1,3).mean(0) for f in ('a.rgb','b.rgb'));print('r=val*%.4f:g=val*%.4f:b=val*%.4f'%tuple(a/b))"; }
# takes: a.mkv, b.mkv and e.mkv, each filmed for itself with a lead of 480: every one takes over the light of the one before and has its own after a second.
e=2160; if [ -f a.mkv ]; then R=$(count a.mkv); r=$((2*(R-480))); e=$(($(count e.mkv)-480)); in="-i a.mkv -i b.mkv -i e.mkv"; cut="[0:v]trim=start_frame=480,setpts=N/240/TB,format=gbrp[w0]"
  one a.mkv $((R-1)) > a.rgb; one b.mkv 480 > b.rgb; g1=$(light); one b.mkv $((R-1)) > a.rgb; one e.mkv 480 > b.rgb; g2=$(light); echo "light $g1 $g2"
  # j.mkv, a second ending at the server's spawn, comes behind it all. It follows the last room as well, so it takes over that one's light.
  n="1 2"; w=; all=5; J=0; if [ -f j.mkv ]; then J=$(($(count j.mkv)-480)); in="$in -i j.mkv"; one j.mkv 480 > b.rgb; g3=$(light); n="1 2 3"; w="[w3][z3]"; all=7; fi
  for k in $n; do g=g$k; cut="$cut;[$k:v]trim=start_frame=480,setpts=N/240/TB,format=gbrp,split=3[p$k][q$k][t$k];[p$k]trim=end_frame=240[x$k];[q$k]trim=end_frame=240,lutrgb=${!g}[y$k];[t$k]trim=start_frame=240,setpts=PTS-STARTPTS[z$k];[y$k][x$k]blend=all_expr='A+(B-A)*N/240'[w$k]"; done
  cut="$cut;[w0][w1][z1][w2][z2]${w}concat=n=$all"
elif [ -f all.mkv ]; then R=$(count all.mkv); r=$(((R-e)/2740*2740)); in="-i all.mkv"; cut="[0:v]trim=start_frame=$((R-e-r)),setpts=N/240/TB"
else R=$(count rooms.mkv); E=$(count ending.mkv); r=$((R/2740*2740)); in="-i rooms.mkv -i ending.mkv"; 
  # Filmed apart, the ending can begin a little brighter or darker than the last room ends: it takes over the room's light and has its own after a second.
  one rooms.mkv $((R-1)) > a.rgb; one ending.mkv $((E-e)) > b.rgb; g=$(light)
  echo "light $g"; cut="[0:v]trim=start_frame=$((R-r)),setpts=N/240/TB,format=gbrp[a];[1:v]trim=start_frame=$((E-e)),setpts=N/240/TB,format=gbrp,split=3[p][q][t];[p]trim=end_frame=240[x];[q]trim=end_frame=240,lutrgb=$g[y];[t]trim=start_frame=240,setpts=PTS-STARTPTS[z];[y][x]blend=all_expr='A+(B-A)*N/240'[w];[a][w][z]concat=n=3"; fi
# What is more than whole rooms is the lead, in which the shaders get used to the light.
one=$(python -c "print($r/480)"); end=$(python -c "print($r/240)"); all=$(python -c "print(round(($r+$e)/240-.017,3))"); more=; keys=; J=${J:-0}
if [ $J -gt 0 ]; then more=$(python -c "print(', \"spawn\": %s, \"spawnEnd\": %s'%(($r+$e)/240,round(($r+$e+$J)/240-.017,3)))"); keys=,$(python -c "print(($r+$e)/240)"); fi
[ -f master.mkv ] || ffmpeg -v error -y $in -filter_complex "$cut,tmix=frames=3:weights='1 1 1',select='eq(mod(n\,4)\,2)',setpts=N/60/TB,${lut}format=yuv444p10le" -r 60 -an -c:v libx264 -preset ultrafast -crf 5 -threads 12 master.mkv
# Every place the film can be entered at begins a closed group. 1440 lines only: the graphics card makes it smaller where the screen is.
# NIGHT=1 for a version whose menu picture generate_menu_backgrounds.py darkens in the middle: the film does the same during its last stretch, or the light would drop when the menu comes.
last=(); see="[0:v]null[v]"; if [ -n "$NIGHT" ]; then python "$here/night.py" night.png; at=$(python -c "print($all-4.2)"); last=(-loop 1 -framerate 60 -i night.png); see="[1:v]format=rgba,fade=in:st=$at:d=3.9:alpha=1[n];[0:v]format=gbrp[w];[w][n]overlay=format=gbrp:shortest=1:enable='between(t,$at,$all+.002)'[v]"; fi
ffmpeg -v error -y -i master.mkv "${last[@]}" -an -filter_complex "$see;[v]scale=in_color_matrix=bt601:out_color_matrix=bt709[out]" -map "[out]" -threads 8 -c:v libx265 -preset slower -crf ${Q:-28} -x265-params "log-level=error:info=0:keyint=900:open-gop=0:ref=4:bframes=6:aq-mode=3:aq-strength=0.8:pools=8" \
  -forced-idr 1 -pix_fmt yuv420p -force_key_frames "$(python -c "import sys;print(','.join(map(str,sorted({float(x) for x in sys.argv[1].split(',')}))))" "0,$3,$one,$end$keys")" -color_primaries bt709 -color_trc bt709 -colorspace bt709 -color_range tv -f hevc part.hevc || exit 1
python "$here/pack.py" part.hevc part.film $(python -c "print(round($S*60)+26)") && mv part.film film/$v-1440.film || exit 1
for at in ${3//,/ }; do to=film/$v-$at.jpg; [ $at = $S ] && to=film/$v.jpg; ffmpeg -v error -y -ss $at -i master.mkv -frames:v 1 cover.png; magick cover.png -quality 88 -sampling-factor 4:4:4 $to; done
ffmpeg -v error -y -ss $(python -c "print($all-.001)") -i master.mkv -frames:v 1 home.png
magick home.png -quality 92 -sampling-factor 4:4:4 menu-$v.jpg
echo "{\"starts\": [${3//,/, }], \"start\": $S, \"rooms\": [0, $one], \"ending\": $end, \"end\": $all$more}" > film/$v.json; cat film/$v.json; ls -la film
