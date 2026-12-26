"""steps.py FOLDER: writes the picture game's steps for a version's takes. FOLDER/plan.json: world, pack, time, dimension (when it is not the overworld), takes: {name: {stamps: [[file, x, y, z]], biome, at: [x, y, z], mobs: [[x, y (null: on the ground), z, kind, yaw, more]], more: [..], time}}.
open.txt opens the world for the rooms, open-e.txt the one where the menu's picture was taken, for the ending; base-NAME.txt places a take, look-NAME.txt films single places small, film-NAME.txt the whole take, film-loop.txt the menu's moving picture, with the place put there again ("loop": steps before it, such as alive)."""
import json,sys,gzip,struct
from pathlib import Path
F=Path(sys.argv[1]); p=json.loads((F/'plan.json').read_text()); L=F.parents[1]; rel=F.relative_to(L).as_posix(); Q='-c:v libx264 -preset ultrafast -crf 12 -pix_fmt yuv444p'
def size(n):
    f=gzip.open(L/f'built/{n}.vox'); k=struct.unpack('>i',f.read(4))[0]
    for _ in range(k): f.read(struct.unpack('>H',f.read(2))[0])
    return struct.unpack('>3i',f.read(12))
for name_,world_ in (('open',p.get('world','drops')),('open-e',p.get('ending world','orig'))): (F/f'{name_}.txt').write_text(f"""wait 3
open {world_}
wait 3
press I Know
inworld
gamemode spectator @a
gamerule advance_time false
gamerule spawn_mobs false
gamerule random_tick_speed 0
gamerule advance_weather false
gamerule max_block_modifications 9000000
weather clear
clean
distance {p.get('distance',12)}
time set {p['time']}
""")
for n,t in p['takes'].items():
    b=[f"tp @a {' '.join(map(str,t['at']))}",f"time set {t.get('time',p['time'])}",'wait 4',f'kill @e[tag={n}{F.name}]',*t.get('before',[])]
    for s in t['stamps']:
        b.append('stamp LAB/built/%s.vox %d %d %d'%tuple(s))
        if t.get('biome'):
            x,y,z=size(s[0])
            for i in range(0,x,60):
                for h in range(0,y,40): b.append(f"fillbiome {s[1]+i} {s[2]+h} {s[3]} {s[1]+min(i+60,x)-1} {s[2]+min(h+40,y)-1} {s[3]+z-1} minecraft:{t['biome']}")
    for x,y,z,kind,yaw,extra in t.get('mobs',[]):
        o=t.get('origin',[0,0,0]); b.append((f"execute positioned {o[0]+x} {o[1]+y} {o[2]+z}" if y is not None else f"execute positioned {o[0]+x} 0 {o[2]+z} positioned over motion_blocking_no_leaves")+f" run summon {kind} ~ ~ ~ {{NoAI:1b,Invulnerable:1b,PersistenceRequired:1b,Rotation:[{yaw}f,0f],Tags:[\"{n}{F.name}\"]{','+extra if extra else ''}}}")
    b+=[('execute in minecraft:overworld run ' if m.startswith('place ') else '')+m for m in t.get('more',[])]+['wait 2','kill @e[type=item]']
    if p.get('dimension'):      # commands speak to the overworld unless they are told otherwise
        b=[f"execute in {p['dimension']} "+(m.removeprefix('execute ') if m.startswith('execute ') else 'run '+m) if m.split()[0] in ('tp','execute','kill','fillbiome','setblock','fill') else m for m in b]; t['tp']=f"execute in {p['dimension']} run "
    (F/f'base-{n}.txt').write_text('\n'.join(b)+'\n')
    def film(way,size_,out,rate,stills): return '\n'.join([f"{t.get('tp','')}tp @a {' '.join(map(str,t['at']))}",f"time set {t.get('time',p['time'])}",t.get('pack',p['pack']),'wait 2',f'size {size_}',f"place {(F/way).read_text().splitlines()[0]}",'wait 1','settle 15',f'frames {90 if stills==1 else 30}',*t.get('begin',[]),f'film LAB/{rel}/{way} LAB/{rel}/{out} {rate} {stills} {Q}',*t.get('end',[])])+'\n'
    (F/f'look-{n}.txt').write_text(film(f'{n}-look.txt','960 540',f'{n}-look.mkv',2,12))
    if (F/f'{n}.txt').exists():
        (F/f'film-{n}.txt').write_text(film(f'{n}.txt','2560 1440',f'{n}.mkv',240,1))
        if n=='e':      # the menu in motion: the ending's last place, 640 times
            (F/'loop.txt').write_text((F/'e.txt').read_text().splitlines()[-1].join(['','\n'])*640)
            begin=t.get('begin',[]); t['begin']=begin+t.get('loop',[]); (F/'film-loop.txt').write_text('\n'.join(b)+'\n'+film('loop.txt','2560 1440','loop.mkv',20,2).replace('-crf 12','-crf 8')); t['begin']=begin
