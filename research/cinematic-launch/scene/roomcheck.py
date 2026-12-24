"""roomcheck.py OUT.png: a map of the rooms, blocks in the camera's way, and whether every gap shows the same blocks at the change-over."""
import gzip,os,struct,sys; from pathlib import Path; import numpy as np; from PIL import Image
sys.path.insert(0,str(Path(__file__).parent)); from rooms import *
B=Path(os.environ['SCENES_LAB'])/'built'
def load(n):
    f=gzip.open(B/(n+'.vox')); k=struct.unpack('>i',f.read(4))[0]; names=['']+[f.read(struct.unpack('>H',f.read(2))[0]).decode()[10:] for _ in range(k)]; x,y,z=struct.unpack('>3i',f.read(12)); return names,np.frombuffer(f.read(),np.uint8).reshape(y,z,x)
W=np.full((84,116,-START+150),'',dtype=object)
for n,x0 in (('rooms',0),('ice',-START)): names,a=load(n); v=np.array(names,dtype=object)[a]; q=W[:,:,x0:x0+a.shape[2]]; m=a>0; q[m]=v[m]
W[19:28,76:86,-START+20:-START+32]='air'
soft=np.vectorize(lambda b:b=='' or b=='air' or b[:5] in('light','water','snow['))(W); solid=np.vectorize(lambda b:b in('packed_ice','blue_ice','snow_block','calcite'))(W)
parts,e=way(rate=20); bad=[(round(p[0]),W[int(p[1]),int(p[2]),int(p[0]-START)]) for q in parts+[e] for p in q if not soft[int(p[1]),int(p[2]),int(p[0]-START)]]; print('blocked',len(bad),sorted(set(bad))[:12])
seen=[]
for k in range(ROOMS+1):
    p=(parts[k] if k<ROOMS else e)[0]; yaw,pit=np.radians(p[3]),np.radians(p[4]); fw=np.array([-np.sin(yaw)*np.cos(pit),-np.sin(pit),np.cos(yaw)*np.cos(pit)]); rt=np.array([-np.cos(yaw),0,-np.sin(yaw)]); up=np.cross(rt,fw); h=np.tan(np.radians(p[6]/2)); got={}; far=0
    for v in np.linspace(-h,h,90):
        for u in np.linspace(-h*16/9,h*16/9,160):
            d=fw+rt*u+up*v; d/=np.linalg.norm(d); c=p[:3].copy()
            for t in np.arange(0,160,.25):
                i=(p[:3]+d*t); j=(int(i[1]),int(i[2]),int(i[0]-START))
                if not(0<=j[0]<84 and 0<=j[1]<116 and 0<=j[2]<W.shape[2]): break
                if W[j] not in('','air'): got[(j[0],j[1],j[2]-(k*U))]=W[j]
                if solid[j]: break
            far=max(far,t*abs(d[0]))
    seen.append(got); print('gap',k,'blocks seen',len(got),'farthest along the way %.0f'%far)
for k in range(1,ROOMS+1):
    a,b=seen[0],seen[k]; diff=[q for q in set(a)|set(b) if a.get(q)!=b.get(q)]; print('gap 0 and',k,'differ in',len(diff),'of',len(a),'beyond' if diff else '', min((q[2]+START-(LAST-U*ROOMS) for q in diff),default=''))
col={'':(20,20,30),'air':(205,220,250),'blue_ice':(40,90,200),'packed_ice':(110,150,220),'water':(30,60,255)}
c=lambda b:col.get(b) or ((255,150,30) if 'lantern[' in b and 'soul' not in b or 'campfire' in b else (60,230,220) if 'soul' in b else (150,240,255) if 'crystal' in b else (190,110,60) if any(w in b for w in('spruce','wool','barrel')) else (240,240,240))
n=W.shape[2]; o=np.zeros((116+84+116,n,3),np.uint8)
for x in range(n):
    zz=int(zc(x+START)) if x+START<0 else 65
    for z in range(116): o[z,x]=c(W[18,z,x]); o[200+z,x]=c(W[14,z,x])
    for y in range(84): o[116+83-y,x]=c(W[y,zz,x])
for q in parts+[e]:
    for p in q: o[int(p[2]),int(p[0]-START)]=(0,255,0)
Image.fromarray(o).resize((n*4,316*4),0).save(sys.argv[1])
