"""check.py: maps of the passage with the camera's way, and whether the way is clear of blocks."""
import gzip,struct,os,sys; from pathlib import Path; import numpy as np; from PIL import Image
sys.path.insert(0,str(Path(__file__).parent)); from passage import way
B=Path(os.environ['SCENES_LAB'])/'built'
def load(n):
    f=gzip.open(B/(n+'.vox')); k=struct.unpack('>i',f.read(4))[0]; names=['']+[f.read(struct.unpack('>H',f.read(2))[0]).decode() for _ in range(k)]; x,y,z=struct.unpack('>3i',f.read(12)); return names,np.frombuffer(f.read(),np.uint8).reshape(y,z,x)
world=np.full((84,116,216+150),'',dtype=object); 
for n,x0 in (('passage',0),('ice',208)):
    names,a=load(n); v=np.array(names,dtype=object)[a]; part=world[:,:,x0:x0+a.shape[2]]; m=a>0; part[m]=v[m]
soft=np.vectorize(lambda b:b=='' or any(k in b for k in ('air','light[','water','snow[')))(world)
loop,ending=way(sub=1); bad=0; near=[]
for i,f in enumerate(loop+ending):
    x,y,z=f[0]+208,f[1],f[2]; c=soft[int(y),int(z),int(x)]
    if not c: bad+=1; print('blocked',i,[round(q,1) for q in f[:3]],world[int(y),int(z),int(x)])
col=np.zeros((116,366,3),np.uint8)
for x in range(366):
    for z in range(116): b=world[19,z,x]; col[z,x]=(20,20,30) if b=='' else (200,220,255) if 'air' in b or 'light' in b else (40,90,200) if 'blue' in b else (110,150,220) if 'packed' in b else (255,160,40) if 'lantern' in b else (240,240,240)
for f in loop: col[int(f[2]),int(f[0]+208)]=(0,255,0)
for f in ending: col[int(f[2]),int(f[0]+208)]=(255,0,0)
im=Image.fromarray(col).resize((1464,464),0)
sec=np.zeros((84,366,3),np.uint8)
for x in range(366):
    z=int(58+9*np.sin(2*np.pi*(x-208+16)/64)) if x<200 else int(58+7*np.sin((x-208)/24))
    for y in range(84): b=world[y,z,x]; sec[83-y,x]=(20,20,30) if b=='' else (200,220,255) if 'air' in b or 'light' in b else (40,90,200) if 'blue' in b else (110,150,220) if 'packed' in b else (30,60,255) if 'water' in b else (240,240,240)
o=Image.new('RGB',(1464,464+340)); o.paste(im,(0,0)); o.paste(Image.fromarray(sec).resize((1464,336),0),(0,468)); o.save(sys.argv[1]); print('blocked frames',bad)
