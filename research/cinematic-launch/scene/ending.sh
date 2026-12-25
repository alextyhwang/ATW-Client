#!/bin/bash
# ending.sh NAME TAKE LEAD SOURCESECONDS TIGHT A GAINS [LUT] [NIGHT] [LIMIT]: an ending at 240 pictures a second. From second TIGHT on it goes faster and faster, 1 + A times at its end: there the camera hardly moves.
# LEAD: pictures before the ending begins; GAINS: lutrgb of its first second (encode.sh prints "light"), or 1; NIGHT: 1 with night.png beside the take; KEYS: seconds where it can be entered; Q: quality.
n=$1 take=$2 lead=$3 E=$4 S=$5 A=$6 g=$7 lut=$8 night=$9 limit=${10}; cd "$SCENES_LAB/flight/$n" || exit 1
read U <<< $(python -c "import math;print(round($S+($E-$S)/$A*math.log(1+$A),6))")
pics=$(python -c "print(int(round($U*240)))"); at=$(python -c "print(round($U-3.0,3))"); in=(); last="null"
warp="if(lt(T,$S),T,$S+($E-$S)/$A*log(1+$A*(T-$S)/($E-$S)))/TB"
[ "$night" = 1 ] && { in=(-loop 1 -framerate 240 -i night.png); see="[1:v]format=rgba,fade=in:st=$at:d=2.8:alpha=1[n];[w][n]overlay=format=gbrp:shortest=1:enable='gte(t,$at)'[v]"; } || see="[w]null[v]"
gain="format=gbrp"; [ "$g" != 1 ] && gain="format=gbrp,split=2[p][q];[p]trim=end_frame=240,split=2[x][k];[k]lutrgb=$g[y];[y][x]blend=all_expr='A+(B-A)*N/240'[a];[q]trim=start_frame=240,setpts=PTS-STARTPTS[z];[a][z]concat=n=2"
ffmpeg -v error -y -i $take "${in[@]}" -an -frames:v ${limit:-$pics} -filter_complex "[0:v]trim=start_frame=$lead,setpts=N/240/TB,$gain,setpts=N/240/TB,setpts='$warp',fps=240:round=near,tmix=frames=3:weights='1 1 1'${lut:+,lut3d=file=$lut},format=gbrp[w];$see;[v]scale=in_color_matrix=bt601:out_color_matrix=bt709[out]" -map "[out]" -r 240 -threads 8 \
 -c:v libx265 -preset ${PRESET:-slow} -crf ${Q:-28} -x265-params "log-level=error:info=0:temporal-layers=3:bframes=3:b-adapt=0:ref=4:keyint=9000:min-keyint=1:scenecut=0:open-gop=0:aq-mode=3:aq-strength=0.8:pools=${POOLS:-8}" -forced-idr 1 -force_key_frames "$KEYS" -pix_fmt yuv420p \
 -color_primaries bt709 -color_trc bt709 -colorspace bt709 -color_range tv -f hevc end240.hevc || exit 1
echo "$n $U s, $pics pictures"; ls -la end240.hevc | awk '{print $5}'
