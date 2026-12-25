"""loop.py FILM.mkv FIRST.jpg OUT.loop --air snow|specks|sparks [--seconds 12] [--lut F] [--night]: a film of a still camera becomes the menu's moving picture.

FILM has a lead, and from there a round (--round) of three times as many pictures, whose last third blends into the lead. So the loop begins where the lead ends. --group of them make one
picture of the loop, which is a natural blur: 480 in 12 seconds and 2 of them give 20 pictures a second.
FIRST gets the first picture; it is also inside OUT.
--group: so many pictures of the film make one of the loop. --night darkens the middle like scripts/generate_menu_backgrounds.py does. Needs ffmpeg, NumPy, Pillow and Java 17."""
import argparse,io,os,subprocess,sys,tempfile
from pathlib import Path
import numpy as np; from PIL import Image
HERE=Path(__file__).resolve().parent; REPO=HERE.parents[2]; W,H=2560,1440
p=argparse.ArgumentParser(description=__doc__); p.add_argument('film'); p.add_argument('first'); p.add_argument('out'); p.add_argument('--air',required=True); p.add_argument('--seconds',type=float,default=12)
p.add_argument('--lut'); p.add_argument('--night',action='store_true'); p.add_argument('--steps',default='7 1.1 1.3'); p.add_argument('--change',default='1.2'); p.add_argument('--group',type=int,default=2); p.add_argument('--round',type=int,default=480); o=p.parse_args()
ROUND=o.round; OVER=ROUND//3
view=(f"lut3d=file='{o.lut}'," if o.lut else '')+'format=rgb24'
film=subprocess.Popen(['ffmpeg','-v','error','-i',o.film,'-vf',view,'-frames:v',str(ROUND+OVER),'-f','rawvideo','-pix_fmt','rgb24','-'],stdout=subprocess.PIPE)
y,x=np.mgrid[0:H,0:W]; dark=(.32*np.exp(-(((x/W-.5)/.22)**2+((y/H-.5)/.42)**2)))[...,None].astype(np.float32); NIGHT=np.array((11,13,24),np.float32)
def one():
    s=np.zeros((H,W,3),np.uint16)
    for _ in range(o.group): s+=np.frombuffer(film.stdout.read(W*H*3),np.uint8).reshape(H,W,3)
    s=s.astype(np.float32)/o.group
    return s*(1-dark)+NIGHT*dark if o.night else s
n,over=ROUND//o.group,OVER//o.group; whole=lambda a:np.clip(np.round(a),0,255).astype(np.uint8); early=[whole(one()) for _ in range(over)]
middle=[whole(one()) for _ in range(n-over)]; late=[whole(one()) for _ in range(over)]
mix=lambda i:whole(late[i]*(1-(i+.5)/over)+early[i]*((i+.5)/over))
Image.fromarray(middle[0]).save(o.first,quality=92,subsampling=0,optimize=True)
picture=lambda i:middle[i%n] if i%n<n-over else mix(i%n-n+over)
with tempfile.TemporaryDirectory() as t:
    subprocess.run(['javac','--release','17','-d',t,str(REPO/'weave-mods/atw-rebrand/src/main/java/com/atw/rebrand/skin/MovingPicture.java'),str(HERE/'com/atw/rebrand/skin/MovingPictureWriter.java')],check=True)
    w=subprocess.Popen(['java','-Xmx3g','-XX:ActiveProcessorCount=6','-cp',t,'com.atw.rebrand.skin.MovingPictureWriter',o.first,o.out,str(o.seconds),o.air,str(n),*o.steps.split(),o.change],stdin=subprocess.PIPE)
    for i in range(n): w.stdin.write(picture(i)[...,::-1].tobytes())
    w.stdin.close(); sys.exit(w.wait())
