"""look.py OUT.jpg PICTURE...: each picture as the menu shows it (16:9), beside it the launcher's band with its fade and LAUNCH button.

The band is 572 x 215: the full width, from 15 percent of the height down to about 82."""
import sys; from PIL import Image,ImageDraw
GRAY=(30,31,34); rows=[]
def band(i,w):
    top=round(i.height*.15); b=i.crop((0,top,i.width,top+round(i.width*215/572))).resize((w,round(w*215/572)),Image.LANCZOS); h=b.height
    fade=Image.new('L',(1,h)); [fade.putpixel((0,y),max(0,min(255,round(255*(y-h/2)/(h/2))))) for y in range(h)]
    b.paste(Image.new('RGB',b.size,GRAY),(0,0),fade.resize(b.size))
    ImageDraw.Draw(b).rounded_rectangle((w*.22,h/3,w*.78,h*.72),8,fill=(52,54,60),outline=(120,122,128)); return b
for p in sys.argv[2:]:
    i=Image.open(p).convert('RGB'); h=540 if len(sys.argv)>3 else 860; a=i.resize((round(i.width*h/i.height),h),Image.LANCZOS); b=band(i,a.width*4//5)
    r=Image.new('RGB',(a.width+b.width+8,h)); r.paste(a,(0,0)); r.paste(b,(a.width+8,0)); ImageDraw.Draw(r).text((8,8),p.replace('\\','/').split('/')[-1],fill='white',stroke_width=2,stroke_fill='black'); rows.append(r)
o=Image.new('RGB',(max(r.width for r in rows),sum(r.height+6 for r in rows))); y=0
for r in rows: o.paste(r,(0,y)); y+=r.height+6
o.save(sys.argv[1],quality=88)
