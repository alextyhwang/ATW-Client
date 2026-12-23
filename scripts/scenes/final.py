"""final.py KEY SHOT [contrast saturation brightness [red green blue]]: a 4K shot scaled to 2560 x 1440 in final/, about 0.5 to 1.5 MB."""
import os,sys; from PIL import Image,ImageEnhance
S=os.environ['SCENES_LAB']; k,s=sys.argv[1:3]; n=[float(x) for x in sys.argv[3:]]+[1]*6
i=Image.open(f'{S}/shots/{s}.png').convert('RGB').resize((2560,1440),Image.LANCZOS)
for e,v in ((ImageEnhance.Contrast,n[0]),(ImageEnhance.Color,n[1]),(ImageEnhance.Brightness,n[2])):
    if v!=1: i=e(i).enhance(v)
if n[3:6]!=[1,1,1]: i=Image.merge('RGB',[c.point(lambda x,m=m:min(255,round(x*m))) for c,m in zip(i.split(),n[3:6])])
p=f'{S}/final/{k}.jpg'
for q in (92,90,87,84,80):
    i.save(p,quality=q,subsampling=0,optimize=True)
    if os.path.getsize(p)<1.6e6: break
print(k,'from',s,'quality',q,os.path.getsize(p)>>10,'KB')
