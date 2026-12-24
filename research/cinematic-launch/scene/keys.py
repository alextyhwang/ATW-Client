"""keys.py: takes the pictures for the projected flight out of the film (one every 4 blocks), and the curve that brings the film's
last picture to the brightness of the menu's picture. Both as files in the lab."""
import os,subprocess,numpy as np; from pathlib import Path; from PIL import Image
S=Path(os.environ['SCENES_LAB']); H=S/'flight/hq'; K=S/'layers/keys'; K.mkdir(parents=True,exist_ok=True)
rows=[l.split() for l in (H/'all.txt').read_text().splitlines()]; p=np.array([[float(q) for q in r[:3]] for r in rows]); loop=len((H/'loop.txt').read_text().splitlines())
pick=[0]
for i in range(1,len(p)):
    if i==loop or np.linalg.norm(p[i]-p[pick[-1]])>=4: pick.append(i)
if pick[-1]!=len(p)-1: pick.append(len(p)-1)
(K/'keys.txt').write_text('\n'.join(' '.join(rows[i]) for i in pick)+'\n'); (K/'frames.txt').write_text(' '.join(map(str,pick)))
# curve
a=np.asarray(Image.open(H/'m455.png').convert('RGB').resize((640,360))); b=np.asarray(Image.open(S.parent/'scenes/final/26.4.jpg').convert('RGB').resize((640,360)))
def match(x,y):
    q=np.linspace(0,100,41); u,v=np.percentile(x,q),np.percentile(y,q); u=np.maximum.accumulate(u+np.arange(41)*1e-3); return np.interp(np.arange(256),np.r_[0,u,255],np.r_[0,v,255])
c=np.stack([match(a[...,k],b[...,k]) for k in range(3)],1); c=.35*np.arange(256)[:,None]+.65*c
for k in range(3): c[:,k]=np.convolve(np.pad(c[:,k],12,mode='edge'),np.ones(25)/25,'valid')
c=np.maximum.accumulate(np.clip(c,0,255),0); np.save(S/'flight/curve.npy',c)
lines=['LUT_3D_SIZE 33']; g=np.linspace(0,255,33)
for B in g:
    for G in g:
        for R in g: lines.append(' '.join('%.5f'%(np.interp(v,np.arange(256),c[:,k])/255) for k,v in enumerate((R,G,B))))
(S/'flight/menu.cube').write_text('\n'.join(lines))
sel='+'.join(f'eq(n\\,{i})' for i in pick)
subprocess.run(['ffmpeg','-v','error','-y','-i',str(H/'all.mkv'),'-vf',f"select='{sel}',lut3d=file=menu.cube",'-fps_mode','passthrough','-q:v','3','-pix_fmt','yuvj444p',str(K/'color_%03d.jpg')],cwd=S/'flight',check=True)
print(len(pick),'pictures,',sum(i<loop for i in pick),'in the loop,',sum(f.stat().st_size for f in K.glob('*.jpg'))>>20,'MB')
