"""place.py SCENE "ox oy oz" YMAX: reads lines "x z mob yaw nbt" and prints summon steps on the floor (or water surface with "w:mob") under YMAX."""
import gzip,os,struct,sys
import numpy as np
f=gzip.open(os.environ['SCENES_LAB']+'/built/'+sys.argv[1]+'.vox').read(); p=4; names=['']
for _ in range(struct.unpack('>i',f[:4])[0]): n=struct.unpack('>H',f[p:p+2])[0]; names.append(f[p+2:p+2+n].decode()); p+=2+n
x,y,z=struct.unpack('>3i',f[p:p+12]); a=np.frombuffer(f,np.uint8,x*y*z,p+12).reshape(y,z,x); o=[float(v) for v in sys.argv[2].split()]
soft=('air','leaves','_moss[','wildflowers','daisy','tulip','valley','bush','eyeblossom','litter','light[','snow[','ice_crystal','icicle','_spike','short_grass','tall_grass','carpet','cluster','_bud[','cave_vines','azalea')
for l in sys.stdin:
    if not l.strip(): continue
    w=l.split(None,4); px,pz=float(w[0]),float(w[1]); water=w[2].startswith('w:'); k=int(sys.argv[3])
    while k>0 and any(s in names[a[k,int(pz),int(px)]] for s in soft) or (not water and k>0 and names[a[k,int(pz),int(px)]].startswith('minecraft:water')): k-=1
    print(f'execute positioned {o[0]+px} {o[1]+k+(.35 if water else 1)} {o[2]+pz} run summon {w[2].removeprefix("w:")} ~ ~ ~ {{NoAI:1b,PersistenceRequired:1b,Rotation:[{w[3]}f,0f],Tags:["sc"]{","+w[4].strip() if len(w)>4 else ""}}}')
