"""build.py SCENE...: the built scenes as voxel files for the mod's "stamp" step, in the lab's folder built/.

Every scene looks along +x (yaw -90): z grows to the right, y up. Cell 0 means "leave what is there"."""
import gzip,os,struct,sys
from pathlib import Path
import numpy as np
OUT=Path(os.environ['SCENES_LAB'])/'built'
class Scene:
    def __init__(s,x,y,z,seed): s.n=(y,z,x); s.a=np.zeros(s.n,np.uint8); s.names=[]; s.r=np.random.default_rng(seed); s.Y,s.Z,s.X=np.indices(s.n,dtype=np.float32)
    def id(s,name):
        name=name if ':' in name else 'minecraft:'+name
        if name not in s.names: s.names.append(name)
        return s.names.index(name)+1
    def put(s,where,name): s.a[where]=s.id(name)
    def one(s,x,y,z,name):
        x,y,z=int(x),int(y),int(z)
        if 0<=x<s.n[2] and 0<=y<s.n[0] and 0<=z<s.n[1]: s.a[y,z,x]=s.id(name)
    def box(s,x1,y1,z1,x2,y2,z2,name): s.a[max(0,y1):y2+1,max(0,z1):z2+1,max(0,x1):x2+1]=s.id(name)
    def at(s,x,y,z):
        x,y,z=int(x),int(y),int(z)
        return s.a[y,z,x] if 0<=x<s.n[2] and 0<=y<s.n[0] and 0<=z<s.n[1] else 0
    def noise(s,size,octaves=3,flat=1.0):
        """Smooth noise from about -1 to 1; flat > 1 makes layers."""
        t=np.zeros(s.n,np.float32); amp=1; total=0
        for _ in range(octaves):
            out=None; g=[]
            for k,(n,c) in enumerate(zip(s.n,(size/flat,size,size))):
                p=np.arange(n)/max(c,1); i=p.astype(int); f=(p-i).astype(np.float32); g.append((i,f*f*(3-2*f),i.max()+2))
            v=s.r.uniform(-1,1,(g[0][2],g[1][2],g[2][2])).astype(np.float32)
            for axis,(i,f,_n) in enumerate(g):
                sh=[1,1,1]; sh[axis]=-1; f=f.reshape(sh); v=np.take(v,i,axis)*(1-f)+np.take(v,i+1,axis)*f
            t+=v*amp; total+=amp; amp*=.5; size/=2
        return t/total*1.6
    def save(s,name):
        OUT.mkdir(parents=True,exist_ok=True)
        with gzip.open(OUT/(name+'.vox'),'wb',4) as f:
            f.write(struct.pack('>i',len(s.names)))
            for n in s.names: b=n.encode(); f.write(struct.pack('>H',len(b))+b)
            y,z,x=s.n; f.write(struct.pack('>3i',x,y,z)); f.write(s.a.tobytes())
        used=np.bincount(s.a.ravel(),minlength=len(s.names)+1); print(name,'size',s.n[2],s.n[0],s.n[1],'blocks',int((s.a>0).sum()),'kinds',{n[10:40]:int(c) for n,c in zip(s.names,used[1:]) if c})
def smooth(x,points): xs,ys=zip(*points); return np.interp(x,xs,ys)
def spike(s,x,y,z,length,radius,way,pick,lean=0,power=1.15):
    """A cone from (x,y,z) down (way -1) or up (1)."""
    ang=s.r.uniform(0,6.28)
    for k in range(int(length)):
        r=radius*(1-k/length)**power; cx,cz=x+np.cos(ang)*lean*k,z+np.sin(ang)*lean*k; q=int(r+1)
        for dx in range(-q,q+1):
            for dz in range(-q,q+1):
                if dx*dx+dz*dz<=r*r+.3: s.one(round(cx)+dx,y+way*k,round(cz)+dz,pick(k,dx*dx+dz*dz,r))
    return round(x+np.cos(ang)*lean*length),y+way*int(length),round(z+np.sin(ang)*lean*length)
def drips(s,name,x,y,z,n,way):
    """Pointed blocks, thick at the root."""
    d='down' if way<0 else 'up'
    for k in range(n):
        t='tip' if k==n-1 else 'frustum' if k==n-2 else 'base' if k==0 else 'middle'
        if s.at(x,y+way*k,z)!=s.id('air'): return
        s.one(x,y+way*k,z,f'{name}[{"attached=false," if name=="icicle" else ""}thickness={t},vertical_direction={d},waterlogged=false]')
def cave(s,shape,hull):
    """shape < 1 is open; the hull is where rock is kept at all."""
    s.a[hull]=255; s.a[shape<1]=254
    return s.a==255,s.a==254
def ground(open_,solid):
    """Rock with air above, rock with air below."""
    up=np.zeros_like(solid); up[:-1]=solid[:-1]&open_[1:]; dn=np.zeros_like(solid); dn[1:]=solid[1:]&open_[:-1]; return up,dn
def ice():
    s=Scene(150,84,116,264); X,Y,Z=s.X,s.Y,s.Z; mid=58+7*np.sin(X/24)
    w=smooth(X,[(0,17),(20,30),(55,40),(85,30),(104,21),(118,30),(150,70)]); h=smooth(X,[(0,20),(25,31),(60,38),(88,28),(104,22),(120,40),(150,90)]); cy=smooth(X,[(0,18),(60,22),(104,21),(150,24)])
    n=s.noise(26,4); d=((Z-mid)/w)**2+((Y-cy)/h)**2+n*.42+s.noise(8,2)*.07
    hull=(X<106+6*s.noise(20,2)+(40-np.abs(Y-10))*.12)&(Y<82)|(Y<9+3*s.noise(18,2))
    # Ice towers outside, in front of the sky.
    for x,z,top,r in ((130,30,58,9),(141,83,70,11),(122,92,40,7),(146,55,34,8)): hull|=(((X-x)**2+(Z-z)**2)**.5<r*(1-(Y/top).clip(0,1))**.8+1.2*s.noise(7,1))&(Y<top); d=np.where((((X-x)**2+(Z-z)**2)**.5<r*(1-(Y/top).clip(0,1))**.8),2,d)
    solid,air=cave(s,d,hull); level=11
    band=s.noise(20,3,2.2); s.a[solid]=s.id('packed_ice'); s.put(solid&(band>.18),'blue_ice'); s.put(solid&(np.abs(band+.45)<.035),'calcite'); s.put(solid&(np.abs(band-.62)<.05),'snow_block')
    s.put(air,'air'); lake=air&(Y<=level); s.put(lake,'water'); s.put(lake&(Y<level-6),'packed_ice')
    floe=s.noise(9,2); s.put(lake&(Y==level)&(floe>.42),'packed_ice'); s.put(lake&(Y==level)&(floe>.55),'snow_block')
    open_=s.a==s.id('air'); rock=~open_&(s.a!=s.id('water'))&(s.a!=0); up,dn=ground(open_,rock)
    s.put(up&(Y>level-1)&(s.noise(12,2)>-.35),'snow_block')
    # Great icicles, thick at the roof, away from the open middle.
    tops=[(y,z,x) for y,z,x in np.argwhere(dn) if y>30 and 8<x<108]; s.r.shuffle(tops); done=[]
    for y,z,x in tops:
        side=abs(z-(58+7*np.sin(x/24)))
        if len(done)>=46 or any((x-a)**2+(z-b)**2<34 for a,b in done): continue
        length=s.r.uniform(9,26)*(1.15 if side>10 else .5); r=length*s.r.uniform(.13,.2)
        ex,ey,ez=spike(s,x,y+3,z,length+3,r,-1,lambda k,q,r0:'blue_ice' if q<r0*r0*.45 or k%7<2 else 'packed_ice',s.r.uniform(0,.06)); done.append((x,z)); drips(s,'icicle',ex,ey,ez,int(s.r.integers(2,5)),-1)
    open_=s.a==s.id('air'); rock=~open_&(s.a!=s.id('water'))&(s.a!=0); up,dn=ground(open_,rock)
    for y,z,x in np.argwhere(dn&(s.r.random(s.n)<.13)&(Y>16)): drips(s,'icicle',x,y-1,z,int(s.r.integers(1,6)),-1)
    for y,z,x in np.argwhere(up&(Y>=level)&(X>6)&(s.r.random(s.n)<.012)):
        if y<34: spike(s,x,y,z,s.r.uniform(4,11),s.r.uniform(1,2.4),1,lambda k,q,r0:'blue_ice' if k%3 else 'packed_ice',.12)
    open_=s.a==s.id('air'); rock=~open_&(s.a!=s.id('water'))&(s.a!=0); up,dn=ground(open_,rock); patch=s.noise(8,2)
    for y,z,x in np.argwhere(up&(Y>=level)&((patch>.35)&(s.r.random(s.n)<.35)|(s.r.random(s.n)<.02))): s.one(x,y+1,z,'ice_crystal[facing=up,waterlogged=false]')
    side=np.zeros_like(rock); side[:,1:]=rock[:,:-1]&open_[:,1:]
    for y,z,x in np.argwhere(side&(patch>.45)&(s.r.random(s.n)<.2)): s.one(x,y,z,'ice_crystal[facing=south,waterlogged=false]')
    lay=s.r.integers(1,4,s.n)
    for k in (1,2,3): s.put((s.a==s.id('air'))&np.roll((s.a==s.id('snow_block')),1,0)&(lay==k)&(Y>level),f'snow[layers={k}]')
    s.save('ice')
def sulfur():
    s=Scene(140,80,116,262); X,Y,Z=s.X,s.Y,s.Z; mid=58+6*np.sin(X/21+1)
    w=smooth(X,[(0,20),(20,32),(60,44),(95,38),(120,20),(140,14)]); h=smooth(X,[(0,20),(25,32),(65,42),(100,36),(125,24),(140,16)]); cy=smooth(X,[(0,22),(60,28),(140,30)])
    d=((Z-mid)/w)**2+((Y-cy)/h)**2+s.noise(24,4)*.42+s.noise(8,2)*.08
    # The roof has fallen in at the far end: that is where the sun comes from.
    for x,y,z,r in ((104,60,66,17),(118,66,58,18),(88,68,44,9)): d=np.minimum(d,(((X-x)/1.3)**2+((Y-y)*.8)**2+(Z-z)**2)/r**2+s.noise(9,2)*.2)
    d=np.where((X>104)&(Y>46+(X-104)*.2),np.minimum(d,(np.abs(Z-62)/(13+6*s.noise(9,2)))),d)
    solid,air=cave(s,d,(Y<79)&(Y>=0)); band=s.noise(22,3,3.0)
    s.a[solid]=s.id('sulfur'); s.put(solid&(band<-.16),'cinnabar'); s.put(solid&(np.abs(band+.1)<.06),'tuff'); s.put(solid&(band>.62),'cinnabar'); s.put(solid&(np.abs(band-.35)<.04),'potent_sulfur'); s.put(air,'air')
    # Terraces of water, each with a rim, stepping down to the middle.
    base=smooth(X,[(0,6),(40,8),(80,13),(110,20),(140,30)])+np.abs(Z-mid)*.30+s.noise(17,3)[0:1]*4.2; step=3; q=np.floor(base/step)*step+1; f=base/step-np.floor(base/step)
    fill=(s.a==s.id('air'))&(Y<=q); s.put(fill,'sulfur'); s.put(fill&(Y==q)&(f>.2),'sulfur'); s.put(fill&(Y==q-1),'potent_sulfur')
    pool=(s.a!=s.id('air'))&(Y==q)&(f>.22)&(f<.93)&fill; s.put(pool,'water'); 
    # A pool needs a rim: no water beside air or below open air.
    for _ in range(3):
        wa=s.a==s.id('water'); ai=s.a==s.id('air'); leak=np.zeros_like(wa)
        for axis in (1,2):
            for k in (1,-1): leak|=wa&np.roll(ai,k,axis)
        s.put(leak,'polished_sulfur' if _ else 'sulfur')
    open_=s.a==s.id('air'); rock=~open_&(s.a!=s.id('water'))&(s.a!=0); up,dn=ground(open_,rock); done=[]
    tops=[t for t in np.argwhere(dn) if t[0]>34 and 6<t[2]<112]; s.r.shuffle(tops)
    for y,z,x in tops:
        side=abs(z-58)
        if len(done)>=34 or any((x-a)**2+(z-b)**2<44 for a,b in done): continue
        length=s.r.uniform(8,24)*(1.1 if side>12 else .45); ex,ey,ez=spike(s,x,y+3,z,length+3,length*s.r.uniform(.13,.2),-1,lambda k,q,r0:'cinnabar' if (k//4)%3==0 else 'sulfur',.03); done.append((x,z)); drips(s,'sulfur_spike',ex,ey,ez,int(s.r.integers(2,5)),-1)
    open_=s.a==s.id('air'); rock=~open_&(s.a!=s.id('water'))&(s.a!=0); up,dn=ground(open_,rock)
    for y,z,x in np.argwhere(up&(X>10)&(Y<30)&(s.r.random(s.n)<.006)): spike(s,x,y,z,s.r.uniform(5,16),s.r.uniform(1.2,3),1,lambda k,q,r0:'cinnabar' if (k//3)%3==0 else 'sulfur',.05)
    open_=s.a==s.id('air'); rock=~open_&(s.a!=s.id('water'))&(s.a!=0); up,dn=ground(open_,rock); patch=s.noise(8,2)
    for y,z,x in np.argwhere(dn&(s.r.random(s.n)<.10)&(Y>18)): drips(s,'sulfur_spike',x,y-1,z,int(s.r.integers(1,5)),-1)
    for y,z,x in np.argwhere(up&(X>4)&((patch>.3)&(s.r.random(s.n)<.22)|(s.r.random(s.n)<.02))): drips(s,'sulfur_spike',x,y+1,z,int(s.r.integers(1,4)),1)
    # Unseen light in the pools and over the terraces, so the cave glows by itself.
    wa=s.a==s.id('water'); s.put(wa&(s.r.random(s.n)<.20),'light[level=15,waterlogged=true]')
    ai=s.a==s.id('air'); over=ai&np.roll(~ai,2,0)&(Y<44); s.put(over&(s.r.random(s.n)<.012),'light[level=14,waterlogged=false]')
    s.put(ai&np.roll(~ai,-3,0)&(Y>=40)&(s.r.random(s.n)<.006),'light[level=12,waterlogged=false]')
    s.save('sulfur')
def geode():
    s=Scene(110,70,100,117); X,Y,Z=s.X,s.Y,s.Z; mid=50+4*np.sin(X/17)
    w=smooth(X,[(0,20),(20,30),(50,36),(80,30),(110,16)]); h=smooth(X,[(0,20),(25,28),(55,32),(85,27),(110,14)])
    n=s.noise(20,3); d=((Z-mid)/w)**2+((Y-28)/h)**2+n*.28+s.noise(7,2)*.08; solid,air=cave(s,d,Y<69)
    s.a[solid]=s.id('smooth_basalt'); s.put(solid&(d<1.55),'calcite'); s.put(solid&(d<1.30),'amethyst_block'); s.put(solid&(d<1.3)&(s.noise(5,2)>.5),'budding_amethyst'); s.put(air,'air')
    level=9; bank=s.noise(13,3)[0:1]*5+np.abs(Z-mid)*.34+3.5; fill=air&(Y<=bank); s.put(fill,'calcite'); s.put(fill&(Y>bank-1.5),'moss_block'); s.put(fill&(Y>bank-1.5)&(s.noise(9,2)[0:1]>.45),'clay')
    lake=(s.a==s.id('air'))&(Y<=level); s.put(lake,'water')
    # Giant crystals, six-sided, leaning out of floor, walls and roof.
    def crystal(x,y,z,dx,dy,dz,length,r):
        v=np.array([dx,dy,dz],float); v/=np.linalg.norm(v); P=np.stack([X-x,Y-y,Z-z]); t=np.tensordot(v,P,1); u=np.cross(v,[0,1,.01] if abs(v[1])<.9 else [1,0,0]); u/=np.linalg.norm(u); q=np.cross(v,u); a=np.tensordot(u,P,1); b=np.tensordot(q,P,1)
        hexa=np.maximum(np.abs(a),np.maximum(np.abs(a*.5+b*.866),np.abs(a*.5-b*.866))); rad=np.where(t>length*.72,r*(length-t)/(length*.28),r); body=(t>-6)&(t<length)&(hexa<rad); s.put(body,'amethyst_block'); s.put(body&(hexa>rad-1.05)&(s.noise(4,1)>.15),'purple_stained_glass'); s.put(body&(hexa<rad*.35)&(t>0)&(t<length*.66),'pearlescent_froglight[axis=y]')
    for c in ((30,6,24,.25,1,.35,27,3.6),(35,5,17,-.1,1,.7,20,2.8),(26,7,30,.5,1,-.3,13,2.0),(44,6,82,.1,1,-.45,31,4.2),(38,6,88,-.35,1,-.25,21,3.0),(52,6,76,.4,1,.15,14,2.2),(66,8,22,.1,1,.5,24,3.4),(74,9,74,-.2,1,-.6,25,3.6),(88,10,46,-.3,1,.3,22,3.4),(92,9,58,-.1,1,-.35,17,2.6),(34,58,30,.2,-1,.4,19,2.8),(52,60,70,.1,-1,-.35,22,3.2),(70,60,36,-.1,-1,.2,17,2.6),(24,54,66,.4,-1,-.1,15,2.2)): crystal(*c)
    buds=s.noise(9,2); open_=s.a==s.id('air'); am=(s.a==s.id('amethyst_block'))|(s.a==s.id('budding_amethyst')); sizes=['amethyst_cluster','amethyst_cluster','large_amethyst_bud','medium_amethyst_bud']
    for f,(axis,k) in dict(up=(0,1),down=(0,-1),south=(1,1),north=(1,-1),east=(2,1),west=(2,-1)).items():
        for y,z,x in np.argwhere(open_&np.roll(am,k,axis)&(s.r.random(s.n)<.02+.16*(buds>.35))): s.one(x,y,z,f'{sizes[s.r.integers(4)]}[facing={f},waterlogged=false]')
    moss=np.zeros_like(open_); moss[1:]=(s.a[:-1]==s.id('moss_block')); free=(s.a==s.id('air'))&moss; r=s.r.random(s.n)
    s.put(free&(r<.18),'moss_carpet'); s.put(free&(r>.18)&(r<.34),'short_grass'); s.put(free&(r>.34)&(r<.37),'flowering_azalea'); s.put(free&(r>.37)&(r<.40),'azalea')
    roof=np.zeros_like(open_); roof[:-1]=(s.a[1:]==s.id('calcite'))|(s.a[1:]==s.id('amethyst_block'))
    for y,z,x in np.argwhere((s.a==s.id('air'))&roof&(s.r.random(s.n)<.012)&(Y>30)):
        n=int(s.r.integers(3,14))
        for k in range(n):
            if s.at(x,y-k,z)!=s.id('air'): break
            s.one(x,y-k,z,f'cave_vines{"" if k==n-1 else "_plant"}[berries={"true" if s.r.random()<.4 else "false"}]')
    ai=s.a==s.id('air'); over=ai&np.roll(~ai,2,0)&(Y<26)&(X<80); s.put(over&(s.r.random(s.n)<.02),'light[level=11,waterlogged=false]'); s.put((s.a==s.id('water'))&(s.r.random(s.n)<.03),'light[level=13,waterlogged=true]')
    s.save('geode')
def hall():
    """Trial chamber: a great tuff and copper nave with galleries, bulbs under the grates and a round light at the end."""
    s=Scene(96,40,52,121); X,Y,Z=s.X,s.Y,s.Z; old=s.noise(14,3); wx=lambda n:'waxed_'+n
    s.a[:]=s.id('tuff_bricks'); s.put(old>.35,'polished_tuff'); s.put(old<-.42,'cobbled_deepslate' if False else 'tuff')
    c=26; F=6; inside=(X>1)&(X<86)&(np.abs(Z-c)<=20)&(Y>F)&((Y<31)|((np.abs(Z-c)/12)**2+((Y-31)/6)**2<1)); s.put(inside,'air')
    # Floor: a copper way with grates over light, tuff at the sides.
    lay=lambda w,a,b,k: (s.put(w&(old<=k),a),s.put(w&(old>k),b))
    fl=(Y==F)&(X>1)&(X<86)&(np.abs(Z-c)<=20); s.put(fl,'polished_tuff'); s.put(fl&((X.astype(int)+Z.astype(int))%4==0),'chiseled_tuff'); lay(fl&(np.abs(Z-c)<=6),wx('cut_copper'),wx('exposed_cut_copper'),.05); s.put(fl&(np.abs(Z-c)<=2.2),wx('oxidized_cut_copper')); s.put(fl&(np.abs(Z-c)<=6)&(X.astype(int)%13==1),'chiseled_tuff_bricks'); s.put(fl&(np.abs(np.abs(Z-c)-6)<.5),wx('cut_copper'))
    gr=fl&(np.abs(np.abs(Z-c)-3.5)<1)&(X.astype(int)%8<5); s.put(gr,wx('oxidized_copper_grate')); s.put(np.roll(gr,-1,0),'air'); s.put(np.roll(gr,-2,0),wx('copper_bulb')+'[lit=true]')
    for x in range(8,86,13):
        for side in (-1,1):
            z=c+side*12
            for y in range(F+1,31):
                m='chiseled_tuff_bricks' if y in(F+2,F+9,F+17) else wx('oxidized_copper') if y in (F+1,F+18) else 'tuff_bricks'
                s.box(x-1,y,z-1,x+1,y,z+1,m)
            s.box(x-2,F+1,z-2,x+2,F+1,z+2,wx('exposed_cut_copper')); s.box(x-2,F+19,z-2,x+2,F+20,z+2,'chiseled_tuff')
            if side>0: s.one(x,F+6,z-side,wx('copper_bulb')+'[lit=true]'); s.one(x,F+14,z-side,wx('exposed_copper_bulb')+'[lit=true]'); s.one(x-1,F+6,z,wx('copper_bulb')+'[lit=true]')
            else:
                for dx,dz in ((-3,0),(0,-side*3)): s.one(x+dx,F+1,z+dz,'chiseled_tuff'); s.one(x+dx,F+2,z+dz,'soul_campfire[lit=true,signal_fire=false]')
                s.one(x-2,F+9,z,wx('oxidized_copper_grate')); s.one(x-2,F+10,z,'soul_lantern[hanging=false]'); s.one(x,F+9,z-side*2,wx('oxidized_copper_grate')); s.one(x,F+10,z-side*2,'soul_lantern[hanging=false]')
            # Arches along the nave and ribs over it.
            for k in range(1,12):
                a=abs(k-6.5); y=F+15+int(3.2*(1-(a/6.5)**2)**.5*1.2); s.box(min(x+k,85),y,z-1,min(x+k,85),F+20,z+1,'tuff_bricks'); s.one(x+k,y,z-side,'chiseled_tuff_bricks')
        for z in range(c-12,c+13):
            y=31+int(6*max(0,1-((z-c)/12)**2)**.5); s.box(x-1,y-2,z,x+1,y+1,z,wx('oxidized_cut_copper') if (z-c)%4 else wx('copper_block'))
        for k in range(0,9): s.one(x+6,35-k,c,'iron_chain[axis=y]')
        for dx,dz in ((0,0),(1,0),(-1,0),(0,1),(0,-1)): s.one(x+6+dx,26,c+dz,wx('copper_grate') if dx or dz else wx('copper_bulb')+'[lit=true]')
        for dx,dz in ((2,0),(-2,0),(0,2),(0,-2)): s.one(x+6+dx,26,c+dz,wx('copper_bulb')+'[lit=true]')
    # Galleries over the aisles, with rails.
    for side in (-1,1):
        z1,z2=sorted((c+side*14,c+side*20)); s.box(2,F+13,z1,85,F+13,z2,wx('weathered_copper_grate')); s.box(2,F+13,c+side*13,85,F+13,c+side*13,wx('cut_copper')); 
        for x in range(2,86):
            if s.at(x,F+14,c+side*13)==s.id('air'): s.one(x,F+14,c+side*13,wx('exposed_copper_bars')+'[east=true,west=true]')
        for x in range(14,86,13):
            z=c+side*20; f='north' if side>0 else 'south'; s.box(x-2,F+1,z,x+2,F+8,z+side*2,'air'); s.box(x-2,F+1,z+side*2,x+2,F+8,z+side*2,wx('oxidized_chiseled_copper')); s.one(x,F+1,z,'chiseled_tuff'); s.one(x,F+2,z,f'vault[facing={f},ominous={"true" if (x//13)%2 else "false"},vault_state=active]'); s.one(x-2,F+7,z,'soul_lantern[hanging=false]' if (x//13)%2 else wx('copper_bulb')+'[lit=true]'); s.one(x+2,F+6,z+side,wx('copper_bulb')+'[lit=true]')
    for side in (-1,1):
        z=c+side*20
        for x in range(2,86):
            k=x%13
            for y in range(F+1,31):
                if s.at(x,y,z)==s.id('air') and k in (3,4,11,12): s.one(x,y,z,'chiseled_tuff_bricks' if y%6==0 else wx('weathered_cut_copper' if side>0 else 'oxidized_cut_copper'))
                if s.at(x,y,z)==s.id('air') and y in (F+11,F+12,F+22): s.one(x,y,z,wx('chiseled_copper') if side>0 else wx('oxidized_chiseled_copper'))
    # The far wall: steps, a ring of light, a dark heart.
    R=((Y-20)**2+(Z-c)**2)**.5
    wall=(X>=85)&(X<92)&(np.abs(Z-c)<=20)&(Y>F)&(Y<37); s.put(wall&(X>=86),'tuff_bricks'); s.put(wall&(X>=85)&(X<88)&(R<11.5)&(R>8.5),wx('oxidized_cut_copper')); s.put((X==85)&(R<8.5),'air'); s.put((X==86)&(R<8.5),'air'); s.put((X==87)&(R<8.5),wx('weathered_copper')); s.put((X==87)&(R<7.5)&(R>5.2),wx('copper_bulb')+'[lit=true]'); s.put((X==87)&(R<4.2),wx('oxidized_chiseled_copper')); s.put((X==87)&(R<1.5),wx('copper_bulb')+'[lit=true]')
    for k in range(7): s.box(84-(6-k),F+1,c-9+k,84,F+1+k//2,c+9-k,wx('cut_copper') if k%2 else 'polished_tuff')
    for x,z in ((30,c),(56,c)): s.box(x-2,F,z-2,x+2,F,z+2,wx('chiseled_copper')); s.one(x,F+1,z,'trial_spawner[ominous=true,trial_spawner_state=active]')
    for x,z in ((20,c+9),(41,c-9),(47,c+8),(64,c-8)): s.one(x,F+1,z,'decorated_pot[facing=west]')
    s.save('hall')
def copper():
    """A small copper town at dusk, laid over the land: a clock tower to the right, the workshop to the left, golems between."""
    s=Scene(100,64,84,1219); X,Y,Z=s.X,s.Y,s.Z; G=12; old=s.noise(10,3); c=42; wx=lambda n:'waxed_'+n
    edge=((X-46)/52)**2+((Z-c)/43)**2+s.noise(16,2)[0:1]*.12; land=edge<1; s.put(land&(Y<=G)&(Y>G-12*(1.05-edge)),'dirt'); s.put(land&(Y>G)&(edge<.96),'air'); s.put(land&(Y==G),'grass_block')
    w=5.2+1.2*np.sin(X/9); way=land&(Y==G)&(np.abs(Z-c-3*np.sin(X/18))<w); s.put(way,wx('cut_copper')); s.put(way&(old>.1),wx('exposed_cut_copper')); s.put(way&(old>.42),wx('weathered_cut_copper')); s.put(way&(old<-.4),'polished_tuff')
    def house(x1,z1,x2,z2,h,roof,age,front):
        s.box(x1,G,z1,x2,G+h,z2,'mud_bricks'); s.box(x1+1,G+1,z1+1,x2-1,G+h,z2-1,'air')
        for x in (x1,x2):
            for z in (z1,z2): s.box(x,G,z,x,G+h+1,z,wx(age+'copper' if age else 'copper_block'))
        for y in (G,G+h): s.box(x1,y,z1,x2,y,z1,wx(age+'cut_copper')); s.box(x1,y,z2,x2,y,z2,wx(age+'cut_copper')); s.box(x1,y,z1,x1,y,z2,wx(age+'cut_copper')); s.box(x2,y,z1,x2,y,z2,wx(age+'cut_copper'))
        for x in range(x1+2,x2-1,4):
            s.box(x,G+3,front,x+1,G+5,front,'orange_stained_glass'); s.box(x,G+3,front+(1 if front==z1 else -1),x+1,G+3,front+(1 if front==z1 else -1),wx('copper_bulb')+'[lit=true]'); s.box(x,G+6,front,x+1,G+6,front,wx(age+'copper_grate'))
        for z in range(z1+3,z2-2,4): s.box(x1,G+3,z,x1,G+5,z+1,'orange_stained_glass'); s.one(x1+1,G+4,z,wx('copper_bulb')+'[lit=true]')
        m=(z1+z2)/2; half=(z2-z1)/2+2
        for k in range(int(half)+1):
            y=G+h+1+int(k*roof)
            for z in (z1-2+k,z2+2-k): s.box(x1-2,y,int(z),x2+2,y+max(0,int(roof+.6)-1),int(z),wx(age+'cut_copper') if (k%3) else wx(age+'copper' if age else 'copper_block')); 
            s.box(x1,G+h+1,int(z1-1+k),x1,y,int(z1-1+k),'mud_bricks'); s.box(x1,G+h+1,int(z2+1-k),x1,y,int(z2+1-k),'mud_bricks')
    house(22,6,42,24,9,1.0,'oxidized_',24); house(50,10,66,25,12,1.0,'weathered_',25); house(58,60,78,76,9,1.0,'exposed_',60)
    # Clock tower to the right.
    x,z=40,64; s.box(x-5,G,z-5,x+5,G+26,z+5,'tuff_bricks'); s.box(x-4,G+1,z-4,x+4,G+25,z+4,'air')
    for dx in (-5,5):
        for dz in (-5,5): s.box(x+dx,G,z+dz,x+dx,G+28,z+dz,wx('weathered_copper'))
    for y in (G+1,G+9,G+17,G+26): s.box(x-6,y,z-6,x+6,y,z+6,wx('oxidized_cut_copper')); s.box(x-4,y,z-4,x+4,y,z+4,'air')
    for y in (G+4,G+12):
        s.box(x-5,y,z-1,x-5,y+3,z+1,'orange_stained_glass'); s.box(x-1,y,z-5,x+1,y+3,z-5,'orange_stained_glass'); s.box(x-4,y,z-1,x-4,y,z+1,wx('copper_bulb')+'[lit=true]'); s.box(x-1,y,z-4,x+1,y,z-4,wx('copper_bulb')+'[lit=true]')
    r=((Y-(G+21.5))**2+(Z-z)**2)**.5; s.put((X==x-5)&(r<4.3),wx('copper_block')); s.put((X==x-5)&(r<3.4),'ochre_froglight[axis=x]'); s.box(x-6,G+21,z,x-6,G+24,z,wx('oxidized_copper_bars')); s.box(x-6,G+21,z,x-6,G+21,z+2,wx('oxidized_copper_bars')+'[north=true,south=true]')
    r=((Y-(G+21.5))**2+(X-x)**2)**.5; s.put((Z==z-5)&(r<4.3),wx('copper_block')); s.put((Z==z-5)&(r<3.4),'ochre_froglight[axis=z]')
    for k in range(8): s.box(x-7+k,G+27+k*2,z-7+k,x+7-k,G+28+k*2,z+7-k,wx('oxidized_cut_copper') if k%2 else wx('oxidized_copper'))
    s.box(x,G+42,z,x,G+45,z,wx('oxidized_lightning_rod'))
    for i,x in enumerate(range(8,92,11)):
        for side in (-1,1):
            z=int(c+3*np.sin(x/18)+side*8)
            if s.at(x,G+1,z)!=s.id('air'): continue
            s.box(x,G+1,z,x,G+5,z,'tuff_brick_wall'); s.one(x,G+6,z,wx('copper_grate')); s.one(x,G+6,z-side,wx('copper_grate')); s.one(x,G+5,z-side,wx('copper_lantern')+'[hanging=true]'); s.one(x,G+7,z,wx('copper_lantern')+'[hanging=false]')
    for x,z,f in ((14,32,'west'),(27,33,'west'),(24,51,'west'),(47,51,'north')): s.one(x,G+1,z,wx('copper_chest')+f'[facing={f}]')
    for x,z,p in ((18,31,'standing'),(33,51,'star'),(56,33,'sitting'),(70,34,'running')): s.one(x,G+1,z,'polished_tuff'); s.one(x,G+2,z,wx('oxidized_copper_golem_statue')+f'[facing=west,copper_golem_pose={p}]')
    top=(s.a==s.id('air'))&np.roll(s.a==s.id('grass_block'),1,0); q=s.r.random(s.n)
    s.put(top&(q<.22),'short_grass'); s.put(top&(q>.22)&(q<.25),'orange_tulip'); s.put(top&(q>.25)&(q<.27),'torchflower'); s.put(top&(q>.27)&(q<.285),'bush')
    s.save('copper')
def pots():
    """A buried potter's vault: brick arches, shelves of pots, a hole in the roof."""
    s=Scene(58,34,46,1203); X,Y,Z=s.X,s.Y,s.Z; old=s.noise(9,3); c=23; F=5
    s.a[:]=s.id('packed_mud'); s.put(old>.1,'terracotta'); s.put(old<-.3,'coarse_dirt')
    v=(np.abs(Z-c)/16)**2+(((Y-F-9)/14).clip(0))**2; room=(v<1)&(Y>F)&(X>1)&(X<52); shell=(((np.abs(Z-c)/18.2)**2+(((Y-F-9)/16.2).clip(0))**2)<1)&(X<54); s.put(shell,'mud_bricks'); s.put(shell&(old>.35),'bricks'); s.put(shell&(old<-.4),'packed_mud'); s.put(room,'air')
    s.put((Y==F)&(X<54)&(np.abs(Z-c)<18),'mud_bricks'); s.put((Y==F)&(old>.0)&(X<54),'smooth_sandstone'); s.put((Y==F)&(old>.4),'sand'); s.put((Y==F)&(np.abs(Z-c)<2.6)&(X<54),'red_nether_bricks' if False else 'bricks')
    for x in range(6,53,11):
        rib=(np.abs(X-x)<1.6)&(((np.abs(Z-c)/14.4)**2+(((Y-F-9)/12.4).clip(0))**2)>1)&shell&(Y>F); s.put(rib,'bricks'); s.put(rib&(np.abs(X-x)<.6),'chiseled_sandstone')
        for side in (-1,1): s.one(x,F+8,c+side*13,'lantern[hanging=true]'); s.one(x,F+9,c+side*13,'iron_chain[axis=y]')
    # The roof has a hole; earth and roots hang in, sand lies below it.
    hole=((X-37)/9)**2+((Z-c-8)/6.5)**2+old*.4<1; s.put(hole&(Y>F+14),'air'); heap=(((X-29)/7)**2+((Z-c+4)/6)**2+((Y-F)/4.5)**2+old*.3)<1; s.put(heap&(Y>F)&room,'sand'); s.put(heap&(Y>F)&room&(old>.3),'suspicious_sand[dusted=2]')
    kinds='angler archer arms_up blade brewer burn danger explorer flow friend guster heart heartbreak howl miner mourner plenty prize scrape sheaf shelter skull snort'.split(); cmds=[]
    def pot(x,y,z,f):
        if s.at(x,y,z)!=s.id('air'): return
        k=[f'{q}:{{id:"minecraft:{kinds[i]}_pottery_sherd"}}' for q,i in zip(('back','left','right','front'),s.r.integers(0,len(kinds),4))]; cmds.append(f'setblock {{{x}}} {{{y}}} {{{z}}} minecraft:decorated_pot[facing={f}]{{sherds:{{{",".join(k)}}}}}'.replace('{'+str(x)+'}','~'+str(x),1).replace('{'+str(y)+'}','~'+str(y),1).replace('{'+str(z)+'}','~'+str(z),1))
    for x in range(8,51):
        if x%11 in (5,6,7): continue
        for side in (-1,1):
            f='north' if side>0 else 'south'
            for y,z in ((F+1,14),(F+4,14),(F+7,14)):
                s.box(x,y-1 if y>F+1 else y,c+side*z,x,y-1 if y>F+1 else y,c+side*(z+1),'spruce_planks' if y>F+1 else 'mud_brick_slab[type=bottom]')
                if s.r.random()<.72: pot(x,y if y>F+1 else y+1,c+side*z,f)
    for x,z in ((11,14),(12,13),(14,33),(16,32),(15,34),(21,12),(24,34),(28,33),(30,12),(12,34),(10,12),(19,33),(40,33),(43,12)): pot(x,F+1,z,'west')
    for y,z,x in np.argwhere((s.a==s.id('air'))&np.roll((s.a==s.id('mud_bricks'))|(s.a==s.id('packed_mud')),-1,0)&(s.r.random(s.n)<.05)&(Y>F+9)): s.one(x,y,z,'hanging_roots[waterlogged=false]')
    for x,z in ((9,15),(18,14),(17,31),(26,13),(33,33)): 
        if s.at(x,F+1,z)==s.id('air'): s.one(x,F+1,z,'candle[candles=3,lit=true]')
    s.save('pots'); (OUT/'pots.txt').write_text('\n'.join(cmds)); print(len(cmds),'pots')
def city():
    """Deep dark: a temple with the great frame, soul fire in basins, sculk over everything."""
    s=Scene(120,70,112,119); X,Y,Z=s.X,s.Y,s.Z; c=56; F=9
    w=smooth(X,[(0,26),(20,38),(60,50),(95,48),(120,40)]); d=((Z-c)/w)**2+((Y-24)/38)**2+s.noise(22,4)*.34+s.noise(7,2)*.07; solid,air=cave(s,d,Y<69)
    s.a[solid]=s.id('deepslate'); b=s.noise(16,3,2); s.put(solid&(b>.45),'tuff'); s.put(air,'air'); floor=air&(Y<=F+1.5*np.clip(s.noise(15,2)[0:1]+(np.abs(Z-c)-24)/9,0,6)); s.put(floor,'deepslate')
    old=s.noise(8,3); path=(Y==F)&(np.abs(Z-c)<9)&(X<92); s.put(path,'deepslate_tiles'); s.put(path&(old>.2),'cracked_deepslate_tiles'); s.put(path&(np.abs(np.abs(Z-c)-8)<.6),'polished_deepslate'); s.put((Y>F)&(np.abs(Z-c)<9)&(X<92)&(Y<40)&(s.a!=s.id('air')),'air'); s.put(path&(np.abs(Z-c)<1.2),'gray_wool')
    # Steps up to the frame.
    for k in range(9): s.box(66+k*2,F+1,c-26+k,96,F+1+k,c+26-k,'deepslate_tiles' if k%2 else 'deepslate_bricks')
    top=F+9; fr=lambda x:x
    # The frame: its hollow is full of cold fire.
    s.box(84,top+1,c-23,90,top+33,c+23,'deepslate_bricks'); s.put((X>=84)&(X<=90)&(Y>top)&(Y<=top+33)&(np.abs(Z-c)<=23)&(old>.3),'cracked_deepslate_bricks'); s.put((X>=84)&(X<=90)&(Y>top+20+9*s.noise(6,2))&(Y<=top+34)&(np.abs(Z-c)>14+5*s.noise(9,2)),'air')
    s.box(82,top+1,c-17,90,top+26,c+17,'reinforced_deepslate'); s.box(82,top+3,c-15,90,top+24,c+15,'air')
    for z in range(c-15,c+16):
        s.one(88,top+2,z,'soul_soil'); s.one(88,top+3,z,'soul_fire'); s.one(86,top+2,z,'soul_soil'); s.one(86,top+3,z,'soul_fire') if z%2 else None
        for y in range(top+5,top+24,4):
            if (z+y)%5==0: s.one(89,y,z,'soul_lantern[hanging=false]')
    # Two rows of pillars with fire basins, and broken ones behind.
    for i,x in enumerate((16,32,48,64)):
        for side in (-1,1):
            z=c+side*(15+i); h=int((30,34,27,36)[i]+(side*3))
            for y in range(F-2,F+h):
                r=3 if y<F+3 or y>F+h-4 else 2; s.box(x-r,y,z-r,x+r,y,z+r,'polished_deepslate' if (y-F)%7==0 else 'deepslate_bricks' if s.r.random()<.75 else 'cracked_deepslate_bricks')
            s.box(x-3,F+h,z-3,x+3,F+h,z+3,'chiseled_deepslate'); y=F+11; s.box(x-3,y,z-side*3,x+3,y,z-side*5,'deepslate_tiles'); s.box(x-2,y,z-side*4,x+2,y,z-side*4,'soul_soil'); s.box(x-2,y+1,z-side*4,x+2,y+1,z-side*4,'soul_fire')
            for dx in (-6,6): s.one(x+dx,F+1,c+side*9,'polished_deepslate_wall'); s.one(x+dx,F+2,c+side*9,'soul_lantern[hanging=false]')
    # Sculk spreads from the foot of the frame and from the walls.
    open_=s.a==s.id('air'); hard=~open_&(s.a!=0)&(s.a!=s.id('soul_fire'))&(s.a!=s.id('soul_soil'))&(s.a!=s.id('reinforced_deepslate')); near=np.zeros_like(hard)
    for axis in (0,1,2):
        for k in (1,-1): near|=hard&np.roll(open_,k,axis)
    sk=s.noise(13,3); lit=near&((sk>.12)|((X>74)&(sk>-.05))); s.put(lit,'sculk'); up=np.zeros_like(lit); up[1:]=lit[:-1]; up&=open_; r=s.r.random(s.n)
    s.put(up&(r<.012),'sculk_catalyst[bloom=true]'); s.put(up&(r>.012)&(r<.028),'sculk_sensor[sculk_sensor_phase=active]'); s.put(up&(r>.03)&(r<.038),'sculk_shrieker[can_summon=true]'); s.put(up&(r>.04)&(r<.055),'soul_lantern[hanging=false]')
    for side in (-1,1):
        for x,z in ((9,c+side*10),(22,c+side*11),(26,c+side*10),(40,c+side*11)): s.one(x,F+1,z,'sculk'); s.one(x,F+2,z,'sculk_shrieker[can_summon=true]' if x%2 else 'sculk_sensor[sculk_sensor_phase=active]')
    s.save('city')
def reef():
    """A warm reef under the sea, for the nautilus. The water reaches the top cell."""
    s=Scene(110,34,96,1211); X,Y,Z=s.X,s.Y,s.Z; c=48; bed=4+s.noise(24,3)[0:1]*4+np.clip((np.abs(Z-c)-14)/5,0,7)+np.clip((X-60)/14,0,4); s.a[:]=s.id('water'); s.put(Y<=bed,'sand'); s.put((Y<=bed)&(s.noise(9,2)>.35),'gravel'); s.put(Y<bed-3,'sandstone')
    kinds=['tube','brain','bubble','fire','horn']; tops=[]
    def surface(x,z):
        for y in range(33,-1,-1):
            if s.at(x,y,z) not in (0,s.id('water')): return y
        return 0
    for i in range(74):
        x,z=int(s.r.integers(6,108)),int(s.r.integers(3,93)); k=kinds[i%5]; b=f'{k}_coral_block'; side=abs(z-c)
        if side<9 and x<70: continue
        y=surface(x,z); form=s.r.random()
        if form<.45:
            r=s.r.uniform(2.2,5.5 if side>16 else 3.4); h=r*s.r.uniform(.7,1.5); m=((X-x)/r)**2+((Z-z)/r)**2+((Y-y)/h)**2+s.noise(4,1)*.45<1; s.put(m,b); s.put(m&(s.noise(5,1)>.55),f'{kinds[(i+2)%5]}_coral_block')
        elif form<.8:
            h=int(s.r.integers(5,15 if side>16 else 8)); s.box(x,y,z,x+(h>9),y+h,z+(h>9),b)
            for q in range(5):
                a=s.r.uniform(0,6.28); yy=y+int(h*s.r.uniform(.4,1)); L=s.r.uniform(3,6)
                for t in range(int(L)): s.box(round(x+np.cos(a)*t),yy+t//2,round(z+np.sin(a)*t),round(x+np.cos(a)*t)+(t<2),yy+t//2,round(z+np.sin(a)*t),b)
        else:
            h=int(s.r.integers(5,12)); s.box(x,y,z,x+1,y+h,z+1,b); r=s.r.uniform(3,5.5); s.put(((X-x)**2+(Z-z)**2<r*r)&(np.abs(Y-y-h)<=(1 if r>4 else .5)),b)
    # An arch of rock and coral over the left side.
    a=((X-52)/2.0/2.4)**2; m=(np.abs(((Z-30)**2+((Y-6)*1.05)**2)**.5-17)<2.6+s.noise(6,2)*1.4)&(np.abs(X-56)<5+s.noise(6,2)*2); s.put(m,'stone'); s.put(m&(s.noise(5,2)>-.1),'horn_coral_block'); s.put(m&(s.noise(5,2)>.25),'fire_coral_block')
    wa=s.a==s.id('water'); cor=np.zeros_like(wa)
    for k in kinds: cor|=s.a==s.id(f'{k}_coral_block')
    up=np.zeros_like(wa); up[1:]=cor[:-1]; up&=wa; r=s.r.random(s.n); pick=s.r.integers(0,5,s.n)
    for i,k in enumerate(kinds):
        s.put(up&(r<.30)&(pick==i),f'{k}_coral[waterlogged=true]'); s.put(up&(r>.30)&(r<.5)&(pick==i),f'{k}_coral_fan[waterlogged=true]')
        for f,(axis,d) in dict(south=(1,1),north=(1,-1),east=(2,1),west=(2,-1)).items(): s.put(wa&(s.a==s.id('water'))&np.roll(cor,d,axis)&(s.r.random(s.n)<.045),f'{k}_coral_wall_fan[facing={f},waterlogged=true]')
    s.put(up&(r>.5)&(r<.6),'sea_pickle[pickles=4,waterlogged=true]')
    flo=np.zeros_like(wa); flo[1:]=(s.a[:-1]==s.id('sand')); flo&=s.a==s.id('water'); s.put(flo&(r<.10),'seagrass'); s.put(flo&(r>.10)&(r<.125),'sea_pickle[pickles=3,waterlogged=true]')
    for y,z,x in np.argwhere(flo&(s.r.random(s.n)<.02)&(np.abs(Z-c)>17)):
        h=int(s.r.integers(6,20))
        for k in range(h):
            if y+k>31 or s.at(x,y+k,z)!=s.id('water'): break
            s.one(x,y+k,z,'kelp_plant' if k<h-1 else 'kelp[age=20]')
    s.save('reef')
def camp():
    """An adventurers' camp in the snow at night."""
    s=Scene(56,34,56,1213); X,Y,Z=s.X,s.Y,s.Z; c=28; G=8; e=((X-24)/23)**2+((Z-c)/24)**2+s.noise(12,2)[0:1]*.18; land=e<1; low=s.noise(11,2)[0:1]
    s.put(land&(Y>G)&(e<.95),'air'); s.put(land&(Y<=G)&(Y>G-8*(1.05-e)),'dirt'); s.put(land&(Y==G),'snow_block'); s.put(land&(Y==G)&(((X-25)**2+(Z-c)**2)**.5<6+2*low),'coarse_dirt'); s.put(land&(Y==G)&(((X-25)**2+(Z-c)**2)**.5<3.4+low),'gravel')
    def tent(x,z,L,h,a,b,way):
        """A ridge tent of two wools, open towards the fire; way is the side it opens to in z."""
        for k in range(h+1):
            for t in range(L):
                m=a if (t//2)%2 else b; zz=z+t*way
                for sx in (-1,1): s.one(x+sx*(h-k),G+1+k,zz,m); s.one(x+sx*(h-k),G+k,zz,m) if k else None
        for k in range(h):
            for dx in range(-(h-k-1),h-k): s.one(x+dx,G+1+k,z+(L-1)*way,b)
        for t in range(1,L-1):
            for dx in range(-(h-1),h): s.one(x+dx,G,z+t*way,'spruce_planks')
        s.one(x,G+h-1,z+way,'lantern[hanging=true]'); s.box(x-1,G+1,z+(L-3)*way,x-1,G+1,z+(L-3)*way,'barrel[facing=up]'); s.one(x+1,G+1,z+(L-3)*way,'chest[facing=north]' if way>0 else 'chest[facing=south]')
    tent(22,40,8,5,'red_wool','white_wool',1); tent(36,39,8,5,'light_blue_wool','white_wool',1); tent(18,15,7,4,'yellow_wool','orange_wool',-1); tent(34,16,8,5,'purple_wool','magenta_wool',-1)
    for x,z in ((25,28),): s.box(x-1,G+1,z-1,x+1,G+1,z+1,'cobblestone_slab[type=bottom]'); s.one(x,G+1,z,'campfire[lit=true,signal_fire=true]')
    for x1,z1,x2,z2,ax in ((20,24,20,31,'z'),(30,24,30,32,'z'),(22,22,28,22,'x')): s.box(x1,G+1,z1,x2,G+1,z2,f'stripped_spruce_log[axis={ax}]')
    for x,z in ((13,24),(13,34),(42,23),(43,34),(28,13),(29,45)): s.box(x,G+1,z,x,G+3,z,'spruce_fence'); s.one(x,G+4,z,'lantern[hanging=false]')
    for x,z,b in ((16,29,'barrel[facing=up]'),(16,30,'barrel[facing=west]'),(16,31,'crafting_table'),(40,28,'cartography_table'),(40,29,'chest[facing=west]'),(31,36,'barrel[facing=up]'),(14,17,'chest[facing=west]')): s.one(x,G+1,z,b)
    up=(s.a==s.id('air'))&np.roll(s.a==s.id('snow_block'),1,0); r=s.r.random(s.n); s.put(up&(r<.5),'snow[layers=1]'); s.put(up&(r>.5)&(r<.68),'snow[layers=2]')
    s.save('camp')
def blob(s,x,y,z,rx,ry,name,rough=.35,keep=1.0,over=('air',)):
    """A leafy crown."""
    a,b=int(max(0,x-rx-2)),int(min(s.n[2],x+rx+3)); c,d=int(max(0,z-rx-2)),int(min(s.n[1],z+rx+3)); e,f=int(max(0,y-ry-2)),int(min(s.n[0],y+ry+3))
    cut=(slice(e,f),slice(c,d),slice(a,b)); X,Y,Z=s.X[cut],s.Y[cut],s.Z[cut]; m=((X-x)/rx)**2+((Z-z)/rx)**2+((Y-y)/ry)**2+s.r.uniform(-rough,rough,X.shape)<1; part=s.a[cut]; free=np.zeros_like(m)
    for o in over: free|=part==s.id(o)
    part[m&free&(s.r.random(X.shape)<keep)]=s.id(name)
def pale():
    """The pale garden at dusk: great pale oaks, hanging moss, eyeblossoms along a way into the fog."""
    s=Scene(100,46,90,1214); X,Y,Z=s.X,s.Y,s.Z; c=45; s.a[:]=s.id('air'); way=c+5*np.sin(X/15); hill=8+s.noise(18,3)[0:1]*2.6+np.clip((np.abs(Z-way)-6)/7,0,5); g=np.floor(hill); s.put(Y<=g,'dirt'); s.put(Y==g,'pale_moss_block'); s.put((Y==g)&(np.abs(Z-way)<2.4+s.noise(6,2)[0:1]),'coarse_dirt'); s.put((Y==g)&(np.abs(Z-way)<2.4)&(s.noise(4,1)[0:1]>.3),'gravel')
    top=lambda x,z:int(np.broadcast_to(g,s.n)[0,min(89,max(0,int(z))),min(99,max(0,int(x)))]); L='pale_oak_leaves[persistent=true]'; done=[]
    spots=[(16,31),(14,60),(26,63),(29,29),(40,34),(41,60)]
    for _ in range(900):
        x,z=int(s.r.integers(3,97)),int(s.r.integers(3,87)); w=c+5*np.sin(x/15)
        if abs(z-w)>(9 if x<45 else 6) and all((x-a)**2+(z-b)**2>62 for a,b in done+spots): done.append((x,z))
    trees=spots+done
    for n,(x,z) in enumerate(trees):
        y=top(x,z); h=int(s.r.integers(12,20)); big=n<6; wd=2 if big else 1; s.box(x,y,z,x+wd,y+h,z+wd,'pale_oak_log[axis=y]')
        for k in range(5 if big else 3):
            a=s.r.uniform(0,6.28); q=int(s.r.integers(2,5)); [s.one(round(x+wd/2+np.cos(a)*t),y+(t<2),round(z+wd/2+np.sin(a)*t),'pale_oak_wood') for t in range(1,q)]
        for k in range(3):
            a=s.r.uniform(0,6.28); yy=y+int(h*s.r.uniform(.55,.8)); t2=int(s.r.integers(4,7)); [s.one(round(x+np.cos(a)*t),yy+t//2,round(z+np.sin(a)*t),'pale_oak_wood') for t in range(t2)]; blob(s,x+np.cos(a)*t2,yy+t2//2+1,z+np.sin(a)*t2,3.4,1.9,L)
        blob(s,x+.5,y+h,z+.5,s.r.uniform(5,7),s.r.uniform(2.4,3.4),L); s.box(x,y,z,x+wd,y+h-1,z+wd,'pale_oak_log[axis=y]')
        if n in (0,1,3): s.one(x,y+3,z+(wd if z<c else 0),'creaking_heart[axis=y,creaking_heart_state=awake,natural=true]'); [s.one(x-1,y+k,z+int(s.r.integers(0,2)),'resin_clump[east=true]') for k in (2,3,5)]
    lv=s.a==s.id(L); under=np.zeros_like(lv); under[:-1]=lv[1:]; under&=s.a==s.id('air')
    for y,z,x in np.argwhere(under&(s.r.random(s.n)<.17)):
        n=int(s.r.integers(1,7)); [s.one(x,y-k,z,f'pale_hanging_moss[tip={"true" if k==n-1 else "false"}]') for k in range(n) if s.at(x,y-k,z)==s.id('air')]
    up=np.zeros_like(lv); up[1:]=s.a[:-1]==s.id('pale_moss_block'); up&=s.a==s.id('air'); r=s.r.random(s.n); patch=s.noise(7,2)[0:1]; near=np.abs(Z-way)<7
    s.put(up&(r<.22),'pale_moss_carpet[bottom=true]'); s.put(up&(r>.22)&(r<.40),'short_grass'); s.put(up&(r>.4)&(r<.43),'leaf_litter[segment_amount=3]'); s.put(up&(r>.44)&(r<.47+.26*(patch>.15)*near),'open_eyeblossom'); s.put(up&(r>.9)&(patch>.15)&near&(r<.91),'light[level=9,waterlogged=false]')
    s.save('pale')
def spring():
    """A birch wood in spring with a pond, flowers and fallen petals."""
    s=Scene(100,44,90,1215); X,Y,Z=s.X,s.Y,s.Z; c=45; s.a[:]=s.id('air'); px,pz=33,47; pond=((X-px)/17)**2+((Z-pz)/9)**2+s.noise(9,2)[0:1]*.35; hill=9+s.noise(20,3)[0:1]*2+np.clip((np.abs(Z-c)-16)/6,0,5)+np.clip((X-62)/9,0,4); g=np.where(pond<1.35,9,np.floor(hill)); g=np.maximum(g,9)
    s.put(Y<=g,'dirt'); s.put(Y==g,'grass_block'); wet=pond<1; depth=np.clip((1-pond)*6,1,4); s.put(wet&(Y<=9)&(Y>9-depth),'water'); s.put(wet&(Y<=9-depth),'clay'); s.put((Y==9)&~wet&(pond<1.18)&(s.noise(4,1)[0:1]>-.1),'mud'); s.put((Y==9)&~wet&(pond<1.18)&(s.noise(4,1)[0:1]>.4),'moss_block')
    G=np.broadcast_to(g,s.n)[0]; top=lambda x,z:int(G[min(89,max(0,int(z))),min(99,max(0,int(x)))]); done=[]; spots=[(13,27),(19,24),(15,66),(23,70),(30,27),(44,64)]
    for _ in range(1200):
        x,z=int(s.r.integers(2,98)),int(s.r.integers(2,88)); q=((x-px)/17)**2+((z-pz)/9)**2
        if q>1.9 and not(x<40 and 30<z<63) and all((x-a)**2+(z-b)**2>30 for a,b in done+spots): done.append((x,z))
    for n,(x,z) in enumerate(spots+done):
        y=top(x,z); kind=s.r.random(); h=int(s.r.integers(9,15)); cherry=kind>.88 and n>5; log='cherry_log' if cherry else 'birch_log'; leaf=('cherry_leaves' if cherry else 'birch_leaves')+'[persistent=true]'
        blob(s,x,y+h-1,z,s.r.uniform(2.8,3.9),s.r.uniform(2.8,4),leaf); blob(s,x+int(s.r.integers(-1,2)),y+h-4,z,s.r.uniform(2.6,3.4),1.6,leaf,keep=.8); s.box(x,y+1,z,x,y+h,z,log+'[axis=y]')
    s.box(20,10,35,20,10,40,'birch_log[axis=z]'); [s.one(20,11,z,'red_mushroom' if z%2 else 'brown_mushroom') for z in (36,39)]
    gr=np.zeros(s.n,bool); gr[1:]=(s.a[:-1]==s.id('grass_block'))|(s.a[:-1]==s.id('moss_block')); gr&=s.a==s.id('air'); r=s.r.random(s.n); p1,p2,p3=s.noise(9,2)[0:1],s.noise(8,2)[0:1],s.noise(7,2)[0:1]; shore=(pond<1.6)
    for f,k in zip(('north','south','east','west'),range(4)): s.put(gr&(p1>.05)&(r>k*.13)&(r<k*.13+.12),f'wildflowers[facing={f},flower_amount={4 if k%2 else 3}]'); s.put(gr&(p1<-.35)&(r>k*.1)&(r<k*.1+.09),f'leaf_litter[facing={f},segment_amount={2+k%3}]')
    s.put(gr&(s.a==s.id('air'))&(r>.55)&(r<.72),'short_grass'); s.put(gr&(r>.72)&(r<.72+.2*(p2>.2)),'pink_tulip'); s.put(gr&(r>.80)&(r<.86)&(p2>.2),'orange_tulip'); s.put(gr&(r>.93)&(r<.96),'oxeye_daisy'); s.put(gr&(r>.96)&(r<.98),'lily_of_the_valley'); s.put(gr&(r>.98)&(r<.992),'bush'); s.put(gr&shore&(r>.88)&(r<.93),'firefly_bush')
    wt=np.zeros(s.n,bool); wt[1:]=s.a[:-1]==s.id('water'); wt&=s.a==s.id('air'); s.put(wt&(p3>.25)&(s.r.random(s.n)<.4),'lily_pad'); s.put(wt&(p3>.55)&(s.r.random(s.n)<.05),'lily_pad')
    s.save('spring')
if __name__=='__main__':
    for n in sys.argv[1:]: globals()[n]()
