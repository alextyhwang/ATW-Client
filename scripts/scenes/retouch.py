"""retouch.py SHOT OUT X Y W H DX DY: covers a spot (in 2560 x 1440 pixels) of a 4K shot with the pixels DX, DY beside it, soft at the edge."""
import os,sys; from PIL import Image,ImageDraw,ImageFilter
S=os.environ['SCENES_LAB']+'/shots/'; a,b=sys.argv[1:3]; x,y,w,h,dx,dy=[round(float(v)*1.5) for v in sys.argv[3:9]]
i=Image.open(S+a+'.png').convert('RGB'); m=Image.new('L',i.size); ImageDraw.Draw(m).rectangle((x,y,x+w,y+h),fill=255); m=m.filter(ImageFilter.GaussianBlur(7))
from PIL import ImageChops; i.paste(ImageChops.offset(i,-dx,-dy),(0,0),m); i.save(S+b+'.png')
