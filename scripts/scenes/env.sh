# source env.sh: short names for the picture lab
export SCENES_LAB=${SCENES_LAB:-$(cygpath -m "$TEMP")/atw-mv/scenes} AGENT_DESKTOP=${AGENT_DESKTOP:-$(cygpath -w "$USERPROFILE/.t3/config-repo/agent_desktop.py")}
s() { timeout 110 python scripts/scenes/lab.py run "$1" ${2:-90} | grep -vE 'Locating|Preparing|Unable|Changing|Teleported|Serialization errors|Changed the block|Services are unavailable'; }
v() { o=$1; shift; python scripts/scenes/look.py $SCENES_LAB/shots/$o.jpg $(printf "$SCENES_LAB/shots/%s.png " "$@"); }
CU='SHADOW_QUALITY=3 shadowDistance=256.0 WATER_REFLECT_QUALITY=2 BLOCK_REFLECT_QUALITY=3 LIGHTSHAFT_QUALI_DEFINE=3 SSAO_QUALI_DEFINE=2 FXAA_DEFINE=1 DETAIL_QUALITY=3 CLOUD_QUALITY=3 ANISOTROPIC_FILTER=8 COLORED_LIGHTING=256 WORLD_SPACE_REFLECTIONS=-1 ENTITY_SHADOW=1 RAIN_PUDDLES=2'
UN="pack ComplementaryUnbound_r5.10.1.zip | $CU"
# cam steps: c NAME X Y Z YAW PITCH FOV [WAIT] [FRAMES], relative to O="x y z"
c() { set -- "$1" $(python -c "import sys;o=[float(i) for i in sys.argv[1].split()];print(*[round(float(a)+b,2) for a,b in zip(sys.argv[2:5],o)])" "$O" $2 $3 $4) $5 $6 $7 ${8:-1.5} ${9:-20}; printf 'cam %s %s %s %s %s %s\nwait %s\nsettle 4\nframes %s\nshot %s\n' $2 $3 $4 $5 $6 $7 $8 $9 $1; }
O_ () 
{ 
    echo "execute positioned $1 0 $2 positioned over ${6:-motion_blocking_no_leaves} run summon $3 ~ ~ ~ {NoAI:1b,Invulnerable:1b,PersistenceRequired:1b,Rotation:[$4f,${7:-0}f],Tags:[\"sc\"]${5:+,$5}}"
}
G () 
{ 
    echo "execute positioned $1 $2 $3 run summon $4 ~ ~ ~ {NoAI:1b,NoGravity:1b,Invulnerable:1b,PersistenceRequired:1b,Rotation:[${5}f,${6}f],Tags:[\"sc\"]${7:+,$7}}"
}
B () 
{ 
    echo "execute positioned $1 $2 $3 run summon item_display ~ ~ ~ {Tags:[\"sc\"],billboard:\"vertical\",item:{id:\"minecraft:$4_bundle\"},transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[0f,0f,0f],scale:[$5f,$5f,$5f]}}"
}
