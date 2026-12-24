"""compose.py NAME: clips to look at, 1280 x 720 at 60 a second, put together from the flights and pictures of today's launcher and menu.
today: the animation of launchshow.cpp from its own formulas. film, own, laid: the same start with a flight. both: three flights side by side.
A mock-up: the flight, the title, the bar and the menu are laid over each other here; nothing of it runs in the launcher yet."""
import math,os,subprocess,sys; from concurrent.futures import ThreadPoolExecutor; from pathlib import Path
import numpy as np; from PIL import Image,ImageDraw,ImageFilter,ImageFont
S=Path(os.environ['SCENES_LAB']); T=S.parent; O=S/'out'; W,H,R=1280,720,60; s=W/1440
REPO=Path(__file__).resolve().parents[3]
def bez(x1,y1,x2,y2,x):
    if x<=0: return 0.
    if x>=1: return 1.
    lo,hi,t=0.,1.,x; f=lambda a,b,t:3*a*t*(1-t)**2+3*b*t*t*(1-t)+t**3
    for _ in range(20):
        if f(x1,x2,t)<x: lo=t
        else: hi=t
        t=(lo+hi)/2
    return f(y1,y2,t)
out=lambda x:bez(.23,1,.32,1,x); inout=lambda x:bez(.77,0,.175,1,x); mix=lambda a,b,t:a+(b-a)*t
L={'A':"####### ####### ###.### ###.### ####### ####### ###.### ###.### ###.### ###.###",'T':"####### ####### ..###.. ..###.. ..###.. ..###.. ..###.. ..###.. ..###.. ..###..",
'W':"###....### ###....### ###....### ###.##.### ###.##.### ########## ########## ####..#### .###..###. .###..###.",'C':"###### ###### ###... ###... ###... ###... ###... ###... ###### ######",
'L':"###... ###... ###... ###... ###... ###... ###... ###... ###### ######",'I':"### ### ### ### ### ### ### ### ### ###",'E':"####### ####### ###.... ###.... ######. ######. ###.... ###.... ####### #######",
'N':"###..### ###..### ####.### ####.### ######## ######## ###.#### ###.#### ###..### ###..###"}
def title(width):
    cell=max(1,int(width/(61+1.45*10.5)+.25)); gap=(width-61*cell)/10.5; dep=round(cell*2.25); line=max(1,round(cell/2)); m=round(30*s)
    im=Image.new('RGBA',(round(width)+2*m,10*cell+dep+2*m)); blocks=[]; x=m; acc=True
    for c in 'ATW CLIENT':
        if c==' ': x+=2.5*gap; acc=False; continue
        rows=L[c].split()
        for r,row in enumerate(rows):
            for k,q in enumerate(row):
                if q=='#': blocks.append((round(x+k*cell),m+r*cell,r,acc,r==0 or rows[r-1][k]!='#'))
        x+=len(rows[0])*cell+gap
    sh=Image.new('RGBA',im.size); d=ImageDraw.Draw(sh)
    for x,y,*_ in blocks: d.rectangle((x,y,x+cell-1,y+cell+dep-1),fill=(12,13,24,150))
    im.alpha_composite(sh.filter(ImageFilter.GaussianBlur(8*s)),(0,round(5*s))); d=ImageDraw.Draw(im)
    for x,y,*_ in blocks: d.rectangle((x-line,y-line,x+cell+line-1,y+cell+dep+line-1),fill=(21,22,29,255))
    for x,y,r,a,t in blocks: d.rectangle((x,y,x+cell-1,y+cell+dep-1),fill=(45,77,142,255) if a else (107,115,132,255))
    def ramp(v,a,b,c): f=lambda p,q,t:tuple(round(mix(i,j,t)) for i,j in zip(p,q)); return f(a,b,v/.55) if v<.55 else f(b,c,(v-.55)/.45)
    for x,y,r,a,t in blocks:
        for k in range(cell): v=(r*cell+k)/(10*cell-1); d.rectangle((x,y+k,x+cell-1,y+k),fill=ramp(v,*(((133,171,255),(97,144,240),(71,121,216)) if a else ((255,255,255),(241,244,250),(198,206,221))))+(255,))
        if t: d.rectangle((x,y,x+cell-1,y+line-1),fill=(190,210,255,255) if a else (255,255,255,255))
    return im,m
FONT=str(REPO/'res/fonts/Minecraft.ttf')
def text(im,x,y,words,size,alpha=1.,right=False,middle=False):
    f=ImageFont.truetype(FONT,size); w=f.getlength(words); x=x-w if right else x-w/2 if middle else x; la=Image.new('RGBA',im.size); d=ImageDraw.Draw(la)
    d.text((round(x),round(y)+2),words,font=f,fill=(23,23,33,round(204*alpha))); d.text((round(x),round(y)),words,font=f,fill=(255,255,255,round(255*alpha))); im.alpha_composite(la)
def raised(w,h,edge=3):
    y=np.linspace(0,1,h)[:,None]; a,b,c=(np.array(q,float) for q in ((108,155,255),(82,131,233),(66,114,208))); g=np.where(y<.54,a+(b-a)*(y/.54),b+(c-b)*((y-.54)/.46)); i=np.repeat(g[:,None,:].reshape(h,1,3),w,1)
    im=Image.new('RGBA',(w,h+edge),(32,58,112,255)); im.paste(Image.fromarray(i.astype(np.uint8)),(0,0)); return im
# pieces of the real menu (offline test account)
menu=Image.open(T/'lab/logs/allspeed-26.4.1/main.png').convert('RGB').crop((8,31,1928,1111)); k=W/1920
def piece(x0,y0,x1,y1): return menu.crop((x0,y0,x1,y1)).resize((round((x1-x0)*k),round((y1-y0)*k)),Image.LANCZOS).convert('RGBA'),(round(x0*k),round(y0*k))
def edges():
    a=np.asarray(menu).astype(int); col=a[:,900]; return a
BUT=[piece(677,421+round(87.5*i),1244,421+round(87.5*i)+75) for i in range(4)]
TOP=[piece(38,34,247,87)]+[piece(1631+round(66*i),34,1631+round(66*i)+52,87) for i in range(4)]
T1,M1=title(400*s); T2,M2=title(425*s)
def hud(im,p,alpha=1.,arrive=0.,version='26.4.1'):
    """Title and bar while loading; arrive 0..1 turns both into the menu."""
    a=inout(min(1,arrive/.52)); up=H/2-405*s
    t=T1 if a<.5 else T2; tw=mix(T1.width-2*M1,T2.width-2*M2,a); t=t.resize((round(t.width*(tw/(t.width-2*(M1 if a<.5 else M2)))),round(t.height*(tw/(t.width-2*(M1 if a<.5 else M2)))))) if 0<a<1 else t
    y=mix(up+307*s-M1,193-M2,a); l=t if alpha>=1 else Image.blend(Image.new('RGBA',t.size),t,alpha); im.alpha_composite(l,(round(W/2-t.width/2),round(y)))
    left=W/2-290*s
    if a<1:
        la=Image.new('RGBA',im.size); d=ImageDraw.Draw(la); d.rectangle((left,up+469*s,left+580*s,up+497*s),fill=(18,18,22,round(255*alpha*(1-a)))); im.alpha_composite(la)
        if a<.4: text(im,left,up+431*s,'Loading Minecraft' if p<.98 else 'Almost there',16,alpha*(1-a/.4)); text(im,left+580*s,up+431*s,f'{round(p*100)}%',16,alpha*(1-a/.4),right=True)
    b,(bx,by)=BUT[0]; x=mix(left+5*s,bx,a); y=mix(up+474*s,by,a); w=mix(max(16*s,570*s*p),b.width,a); h=mix(15*s,b.height-3,a)
    r=raised(max(1,round(w)),max(1,round(h))); 
    if arrive>=.6: r=Image.blend(r.resize(b.size),b,min(1,(arrive-.6)/.15))
    if alpha<1: r=Image.blend(Image.new('RGBA',r.size),r,alpha)
    im.alpha_composite(r,(round(x),round(y)))
    for i,(q,(x,y)) in enumerate(BUT[1:]+TOP):
        v=out((arrive-.33-.055*min(i,3))/.4)
        if v>0: im.alpha_composite(Image.blend(Image.new('RGBA',q.size),q,v),(x,y+round((1-v)*14*(1 if i<3 else -1))))
    v=out((arrive-.4)/.4); text(im,29,H-51,'Minecraft '+version if arrive<=0 else 'ATW Client '+version,16,alpha)
def frames(path,n=None,w=W,h=H,extra=''):
    p=subprocess.run(['ffmpeg','-v','error','-i',str(path),'-vf',f'{extra}scale={w}:{h}:flags=lanczos','-f','rawvideo','-pix_fmt','rgb24','-'],capture_output=True,check=True,cwd=S/'flight').stdout
    return np.frombuffer(p,np.uint8).reshape(-1,h,w,3)
def save(name,make,n):
    ff=subprocess.Popen(['ffmpeg','-y','-v','error','-f','rawvideo','-pix_fmt','rgb24','-s',f'{W}x{H}','-r',str(R),'-i','-','-c:v','libx264','-preset','medium','-crf','19','-pix_fmt','yuv420p','-movflags','+faststart',str(O/f'{name}.mp4')],stdin=subprocess.PIPE)
    with ThreadPoolExecutor(6) as e:
        for i in range(0,n,48):
            for im in e.map(make,range(i,min(n,i+48))): ff.stdin.write(im.convert('RGB').tobytes())
    ff.stdin.close(); ff.wait(); print(name,n/R,'s',os.path.getsize(O/f'{name}.mp4')>>10,'KB')
def launcher(im,t,scene):
    """The launcher's window growing into the screen, its header showing the version's picture."""
    f=1-out((t-.1)/.25); a=inout((t-.2)/.72); x0,y0,w0,h0=W/2-190,H/2-249,381,499
    x,y,w,h=mix(x0,0,a),mix(y0,0,a),mix(w0,W,a),mix(h0,H,a); sc=max(w/W,h/H); q=scene.resize((max(1,round(W*sc)),max(1,round(H*sc))),Image.BILINEAR); q=q.crop((round((q.width-w)/2),round((q.height-h)/2),round((q.width-w)/2)+max(1,round(w)),round((q.height-h)/2)+max(1,round(h)))); im.paste(q,(round(x),round(y)))
    if f>0:
        la=Image.new('RGBA',im.size); d=ImageDraw.Draw(la); d.rectangle((x,y+143,x+w,y+h),fill=(52,52,53,round(255*f))); d.rectangle((x+15,y+192,x+w-15,y+h-16),fill=(37,37,38,round(255*f)))
        for i in range(4): d.rectangle((x+21+i*86,y+146,x+101+i*86,y+182),fill=((71,121,216) if i==0 else (92,92,96))+(round(255*f),))
        im.alpha_composite(la); b=raised(215,54,4); im.alpha_composite(Image.blend(Image.new('RGBA',b.size),b,f),(round(x+w/2-107),round(y+70))); text(im,x+w/2,y+84,'LAUNCH',24,f,middle=True)
desk=Image.new('RGB',(W,H),(26,30,38))
def start(name,film,loops=2,lut=''):
    a=frames(film,extra=lut); nl=240; loop,end=a[:nl],a[nl:456]; back=.95; t0=.62; total=t0+back+loops*4+3.6+1.6
    e=len(end); bp=loops*4
    def make(i):
        t=i/R; im=Image.new('RGBA',(W,H)); im.paste(desk,(0,0)); u=t-t0
        if u<0: launcher(im,t,Image.fromarray(end[-1])); 
        else:
            if u<back: x=u/back; q=1-(x*x*(3-2*x))**1.15; pic=end[min(e-1,int(q*(e-1)))]     # the same way backwards, quickly
            elif u<back+bp: pic=loop[int((u-back)*R)%nl]
            else: pic=end[min(e-1,int((u-back-bp)*R))]
            pic=Image.fromarray(pic)
            if t<.92: launcher(im,t,pic)
            else: im.paste(pic,(0,0))
        p=min(1,max(0,(t-1)/(back+t0+bp+3.3-1))); p=.62*p+.38*p*p; alpha=out((t-.55)/.4); done=t-(t0+back+bp+3.6-.25)
        if alpha>0: hud(im,p,alpha,max(0,done)/1.0)
        return im
    save(name,make,round(total*R))
def today(name,seconds=13.6):
    P=Path(os.environ['ATW_PACKAGE'])/'branding/scenes'; home,load=(Image.open(P/f'26.4{q}.jpg').convert('RGB').resize((W,H),Image.LANCZOS) for q in ('','-loading')); size=72*s
    def sc(c,r): h=((c*73856093)&0xffffffff)^((r*19349663)&0xffffffff); h^=h>>13; h=(h*1274126177)&0xffffffff; h^=h>>16; return (h&0x7fffffff)/2147483647
    ac,dn=math.ceil(W/2/size),math.ceil(H/2/size); tiles=[(c,r,math.hypot(c+.5,(r+.5)*1.3)/12+sc(c,r)*.42) for r in range(-dn,dn) for c in range(-ac,ac)]; most=max(q[2] for q in tiles); end=1.0+(seconds-1.6-1)
    def make(i):
        t=i/R; im=Image.new('RGBA',(W,H)); im.paste(desk,(0,0))
        if t<1.08: launcher(im,t,home)
        v=1 if t>1.08 else inout((t-.52)/.56)
        p=min(1,max(0,(t-1)/(end-1))); p=.62*p+.38*p*p
        if v>0:
            b=load.copy()
            for c,r,o in tiles:
                a=(p-(.06+o/most*.86))/.075
                if a<=0: continue
                x0,y0,x1,y1=max(0,round(W/2+c*size)),max(0,round(H/2+r*size)),min(W,round(W/2+(c+1)*size)),min(H,round(H/2+(r+1)*size)); g=out(min(1,a)); q=home.crop((x0,y0,x1,y1)); z=mix(.8,1,g); w,h=max(1,round((x1-x0)*z)),max(1,round((y1-y0)*z))
                b.paste(q.resize((w,h)) if z<1 else q,(x0+(x1-x0-w)//2,y0+(y1-y0-h)//2),Image.new('L',(w,h),round(255*g)))
            im=Image.blend(im,b.convert('RGBA'),v)
        alpha=out((t-.55)/.4)
        if alpha>0: hud(im,p,alpha,max(0,t-end))
        return im
    save(name,make,round(seconds*R))
def both(name):
    w,h=640,360; a=frames(S/'flight/hq/master.mkv',w=w,h=h,extra='lut3d=file=menu.cube,'); b=frames(O/'c-raw.mp4',w=w,h=h); c=frames(O/'d-raw.mp4',w=w,h=h); n=min(map(len,(a,b,c)))
    def make(i):
        im=Image.new('RGBA',(W,H),(14,15,20,255)); im.paste(Image.fromarray(a[i]),(0,0)); im.paste(Image.fromarray(b[i]),(640,0)); im.paste(Image.fromarray(c[i]),(320,360))
        for x,y,q in ((12,8,'1  Film from the game with shaders'),(652,8,'2  Own renderer, live'),(332,368,'3  Shader pictures laid over blocks, live')): text(im,x,y,q,16)
        return im
    save(name,make,n)
def flight(name,trace,film,version):
    """The start as the launcher does it now: the picture in its header is where the flight begins, places from FilmPace (a trace, one a picture),
    each blended from the two pictures of the film around it. The film is read once, picture by picture; a jump back opens it again."""
    at=[float(x)*60 for x in Path(trace).read_text().split()]; t0=1.33; n=len(at); path=S/'flight'/film
    ff=subprocess.Popen(['ffmpeg','-y','-v','error','-f','rawvideo','-pix_fmt','rgb24','-s',f'{W}x{H}','-r',str(R),'-i','-','-c:v','libx264','-preset','medium','-crf','19','-pix_fmt','yuv420p','-movflags','+faststart',str(O/f'{name}.mp4')],stdin=subprocess.PIPE)
    reader=None; here=-1; have={}
    def get(k):
        nonlocal reader,here,have
        if k in have: return have[k]
        if reader is None or k<=here or k>here+400:
            if reader: reader.kill()
            reader=subprocess.Popen(['ffmpeg','-v','error','-ss','%.4f'%max(0,k/60-.004),'-i',str(path),'-vf',f'scale={W}:{H}','-f','rawvideo','-pix_fmt','rgb24','-'],stdout=subprocess.PIPE); here=k-1; have={}
        while here<k:
            raw=reader.stdout.read(W*H*3)
            if len(raw)<W*H*3: return have[max(have)]
            here+=1; have[here]=np.frombuffer(raw,np.uint8).reshape(H,W,3).astype(np.float32); have={q:v for q,v in have.items() if q>=here-1}
        return have[k]
    for i in range(round((t0+n/R+2.2)*R)):
        t=i/R; im=Image.new('RGBA',(W,H)); im.paste(desk,(0,0)); x=at[min(n-1,max(0,int((t-t0)*R)))]; k=int(x); u=x-k; q=get(k)
        if u>.004: q=q*(1-u)+get(k+1)*u
        q=Image.fromarray(np.clip(q+.5,0,255).astype(np.uint8))
        if t<.92: launcher(im,t,q)
        else: im.paste(q,(0,0))
        p=min(1,max(0,(t-1)/(n/R+t0-1.2))); p=.75*p+.25*p*p; alpha=out((t-.55)/.4); done=t-(t0+n/R)
        if alpha>0: hud(im,p,alpha,max(0,done),version)
        ff.stdin.write(im.convert('RGB').tobytes())
    ff.stdin.close(); ff.wait(); reader.kill(); print(name,os.path.getsize(O/f'{name}.mp4')>>10,'KB')
LUT='lut3d=file=menu.cube,'
{'today':lambda:today('1-today'),'film':lambda:start('2-film',S/'flight/hq/master.mkv',lut=LUT),'own':lambda:start('3-own',O/'c-raw.mp4'),'laid':lambda:start('4-laid',O/'d-raw.mp4'),'both':lambda:both('5-side-by-side'),'flight':lambda:flight(*sys.argv[2:6])}[sys.argv[1]]()
