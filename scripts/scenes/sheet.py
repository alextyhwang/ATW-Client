"""sheet.py: all finished pictures, 16:9 with the launcher's band beside each, as sheet.jpg."""
import importlib.util,os,sys; from pathlib import Path; from PIL import Image,ImageDraw,ImageFont
S=Path(os.environ['SCENES_LAB']); src=(Path(__file__).parent/'look.py').read_text().split('for p in sys.argv')[0]; exec(src)
order='26.4 26.3 26.2 26.1 1.21.11 1.21.9 1.21.6 1.21.5 1.21.4 1.21.3 1.21 1.20.5 1.20.3 1.20 1.19 1.18 1.17 1.16'.split(); have=[k for k in order if (S/f'final/{k}.jpg').exists()]
W,H=640,360; B=640; cw,ch=W+B+16,H+34; cols=2; o=Image.new('RGB',(cw*cols,ch*-(-len(have)//cols)),(18,18,20)); d=ImageDraw.Draw(o); f=ImageFont.truetype('arial.ttf',20)
for n,k in enumerate(have):
    i=Image.open(S/f'final/{k}.jpg').convert('RGB'); x,y=n%cols*cw,n//cols*ch; d.text((x+6,y+5),k,font=f,fill='white'); o.paste(i.resize((W,H),Image.LANCZOS),(x+4,y+30)); o.paste(band(i,B),(x+W+10,y+30))
o.save(S/'sheet.jpg',quality=88); print(len(have),'pictures; missing:',' '.join(k for k in order if k not in have))
