"""relief.py NAME PICTURE DEPTH: the four files of a picture with depth; the second layer is what lies behind the edges of near things."""
import os,sys,numpy as np; from pathlib import Path; from PIL import Image,ImageFilter
from scipy import ndimage as N
S=Path(os.environ['SCENES_LAB']); n,pic,dep=sys.argv[1:4]; o=S/'layers'/n
c=Image.open(pic).convert('RGB').resize((1920,1080),Image.LANCZOS); a=np.asarray(Image.open(dep).convert('RGB').resize((960,540),Image.NEAREST)).astype(np.float64); d=(a[...,0]*65536+a[...,1]*256+a[...,2])/16777215
save=lambda x,p,flag=0:Image.fromarray(((np.clip(np.round(x*65535),0,65534).astype(np.uint16)&0xFFFE)|flag).astype(np.uint16)).save(p)
d=np.minimum(d,.5); d=np.where(d>.42,.5,d)
# A flat floor or wall is a straight line in 1/distance; a step is not. Steps go into the lowest bit, and the mesh is open there.
q=1/np.maximum(d,1e-4); bend=np.zeros_like(d)
for ax in (0,1): bend=np.maximum(bend,np.abs(np.roll(q,1,ax)-2*q+np.roll(q,-1,ax))/q)
edge=bend>.06; edge[[0,-1]]=0; edge[:,[0,-1]]=0; c.save(f'{o}-color.jpg',quality=88); save(d,f'{o}-depth.png',edge.astype(np.uint16))
r=20; near=N.distance_transform_edt(~edge)<r; far=N.maximum_filter(np.where(edge,d,0),size=2*r+1); step=near&(far>d*1.12)|N.binary_dilation(edge,iterations=2)
idx=N.distance_transform_edt(step,return_distances=False,return_indices=True); b=d[idx[0],idx[1]]; small=np.asarray(c.resize((960,540),Image.LANCZOS)); q=small[idx[0],idx[1]]
bl=np.stack([N.gaussian_filter(q[...,k].astype(float),2.5) for k in range(3)],-1); q=np.where(step[...,None],bl,q); save(np.minimum(np.where(step,np.maximum(b*1.01,d*1.04),d*1.02),.51),f'{o}-backdepth.png'); Image.fromarray(q.astype(np.uint8)).save(f'{o}-back.jpg',quality=80)
print(n,[os.path.getsize(f'{o}{e}')>>10 for e in ('-color.jpg','-depth.png','-back.jpg','-backdepth.png')],'KB')
