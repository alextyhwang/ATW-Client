"""reef.py: the flight for 1.21.11. Under the sea through a coral garden and the ribs of a sunken ship, then out to the reef of the 1.21.11 picture.
Scene coordinates are those of reef.vox (stamp at -2520 29 1650), the sea's surface is y = 33. reef.py blocks | way FOLDER RATE SUB"""
import sys
from pathlib import Path
import numpy as np
sys.path.insert(0,str(Path(__file__).resolve().parents[3]/'scripts/scenes'))
from build import Scene
from flight import Flight,U
ROOMS,LAST=2,-76; START=LAST-U*ROOMS-22; GAP=(-1,27); FINAL=(11.5,17.6,47,-90,-7,75)
F=Flight((-2520,29,1650),LAST,ROOMS,FINAL,48,16,-52,reach=(14,18),end_seconds=13,lens=62); ph,zc,yc,cut=F.ph,F.zc,F.yc,F.cut
BUBBLES=[(-128+34,4.2),(-128+41,-3.6),(-128+47,3.4),(-128+53,-3.2),(-64+31,-3.4),(-64+47,4.6),(-64+59,2.8),(29,-4.2),(34,5.5),(41,-7),(46,4),(52,9)]
KINDS=['tube','brain','bubble','fire','horn']
def build():
    s=Scene(-START+2,34,96,1312); X,Y,Z=s.X+START,s.Y,s.Z; P=ph(X); room=((X-LAST)//U).astype(int)+ROOMS; W='water'
    swell=np.where((P>27)&(P<63)&(room<ROOMS)&(room>=0),np.clip(np.sin(np.pi*np.clip((P-27)/36,0,1)),0,1)**.65,0); wide=np.where(room==1,9.6,9.)
    n1,n2,n3=s.noise(10,3),s.noise(14,2),s.noise(7,2); r=3.8+(wide-3.8)*swell+n1*(.7+1.5*swell); zz,yy,c=zc(X),yc(X),cut(X); side=(Z-zz)*c
    d=np.sqrt((side/r)**2+((Y-yy)/(r*1.02))**2); hull=np.sqrt(side**2+(Y-yy)**2)<r+7+n2*2
    # The mouth: from x = -50 on the walls fall back, and a sandy valley leads to the reef.
    go=((X+52)/22).clip(0,1); mouth=X>=-52; zm=zc(np.minimum(X,-46)); dm=np.sqrt(((Z-zm)/(3.8+go**1.4*20+n3*(.8+go)))**2+((Y-16)/(4+go**1.4*20+n3))**2); d=np.where(mouth,dm,d)
    hull=np.where(mouth,(np.sqrt((Z-zm)**2+(Y-16)**2)<12+go*26+n2*3)&(X<-24+n1*4),hull); open_=hull&(d<1)
    # Plain prismarine changes its colour all the time, and would jump where the film goes on elsewhere.
    band,vein=s.noise(18,3,2.0),s.noise(6,2)
    s.put(hull,'stone'); s.put(hull&(band>.2),'tuff'); s.put(hull&(band<-.3),'prismarine_bricks'); s.put(hull&(np.abs(vein-.5)<.10),'dark_prismarine'); s.put(hull&(np.abs(band+.05)<.05),'calcite')
    s.put(open_|(X>-32)&(s.a==0),W)
    bed=9.5+n2*1.2+np.clip((np.abs(side)-5)/2.5,0,4); s.put(open_&(Y<bed),'sand'); s.put(open_&(Y<bed)&(n1>.45),'gravel')
    reefbed=4+s.noise(24,3)[0:1]*4+np.clip((np.abs(Z-48)-14)/5,0,7); t=((X+34)/34).clip(0,1); valley=(X>-34)&(Y<=np.maximum(9.5*(1-t)+reefbed*t,1)); s.put(valley,'sand'); s.put(valley&(n1>.4),'gravel')
    way=np.zeros(s.n,bool)
    for x in np.arange(START+4,-1,.5):
        q=F.at(F.along(x)); i,j,k=int(q[0]-START),int(q[1]),int(q[2]); way[max(0,j-1):j+2,k-1:k+2,i]=True
    near=np.sqrt(side**2+(Y-yy-.6)**2)<2.6
    water=lambda:s.a==s.id(W)
    def rock(): return ~water()&(s.a!=0)
    def tops(): up=np.zeros(s.n,bool); up[1:]=rock()[:-1]; return up&water()
    # Corals: round ones on the floor and on the walls, rich in the first room and in the valley.
    want=np.where(room==0,.030,np.where(mouth,.010,.006)); face=np.zeros(s.n,bool)
    for ax in (0,1,2):
        for w in (1,-1): face|=np.roll(water(),w,ax)&rock()
    face[[0,-1]]=False; spots=np.argwhere(face&(s.r.random(s.n)<want)&(Y>5)&(Y<29)&((P>28)|mouth)); s.r.shuffle(spots); done=[]
    for y,z,x in spots:
        if any(abs(x-a)+abs(y-b)+abs(z-e)<5 for a,b,e in done): continue
        k=KINDS[int(s.r.integers(5))]; q=s.r.uniform(1.4,3.4); m=np.sqrt((X-START-x)**2+(Z-z)**2+((Y-y)*1.1)**2)<q+vein*1.2; done.append((x,y,z)); s.put(m&~near&(water()|face),f'{k}_coral_block')
    # Fingers of coral standing on the floor.
    for y,z,x in np.argwhere(tops()&(s.r.random(s.n)<.02)&((room==0)&(P>30)|mouth&(X>-40))&(np.abs(side)>3.4)):
        k=KINDS[int(s.r.integers(5))]
        for q in range(int(s.r.integers(2,6))):
            if not near[min(33,y+q),z,x]: s.one(x,y+q,z,f'{k}_coral_block')
    ship(s)
    # Light from the surface into both rooms.
    for i in range(ROOMS):
        x3=LAST-U*(ROOMS-i)+44; k=Y-yc(x3)-3; hole=hull&(k>0)&(((X-x3-.9*k)/7.5)**2+((Z-zc(x3)+.4*k)/4.8)**2<1+n3*.35); s.put(hole,W)
    # Small life: corals and fans, sea pickles that glow, grass and kelp.
    cor=np.zeros(s.n,bool)
    for k in KINDS: cor|=s.a==s.id(f'{k}_coral_block')
    up=np.zeros(s.n,bool); up[1:]=cor[:-1]; up&=water(); r1,pick=s.r.random(s.n),s.r.integers(0,5,s.n)
    for i,k in enumerate(KINDS):
        s.put(up&(r1<.28)&(pick==i),f'{k}_coral[waterlogged=true]'); s.put(up&(r1>.28)&(r1<.5)&(pick==i),f'{k}_coral_fan[waterlogged=true]')
        for f,(axis,w) in dict(south=(1,1),north=(1,-1),east=(2,1),west=(2,-1)).items(): s.put(water()&np.roll(cor,w,axis)&(s.r.random(s.n)<.05)&~near,f'{k}_coral_wall_fan[facing={f},waterlogged=true]')
    s.put(up&water()&(r1>.5)&(r1<.68),'sea_pickle[pickles=4,waterlogged=true]')
    flo=np.zeros(s.n,bool); flo[1:]=(s.a[:-1]==s.id('sand'))|(s.a[:-1]==s.id('gravel')); flo&=water(); s.put(flo&(r1<.12),'seagrass'); s.put(flo&(r1>.12)&(r1<.18),'sea_pickle[pickles=3,waterlogged=true]')
    for y,z,x in np.argwhere(flo&water()&(s.r.random(s.n)<.035)&(np.abs(side)>4.4)):
        h=int(s.r.integers(4,15))
        for k in range(h):
            if y+k>31 or s.at(x,y+k,z)!=s.id(W) or near[y+k,z,x]: break
            s.one(x,y+k,z,'kelp_plant' if k<h-1 else 'kelp[age=20]')
    rr=s.r.random(s.n); s.put(water()&(d<.8)&(rr<.010),'light[level=12,waterlogged=true]'); s.put(water()&(room==1)&(P>27)&(d<.85)&(rr>.010)&(rr<.030),'light[level=14,waterlogged=true]')
    # Coral and pickles also where the wreck's room narrows.
    spots=np.argwhere(tops()&(room==1)&((P<33)|(P>57))&(P>27)&(s.r.random(s.n)<.10)&(np.abs(side)>1.8))
    for y,z,x in spots: s.one(x,y,z,'sea_pickle[pickles=4,waterlogged=true]')
    # Bubble columns over soul sand, as in every warm sea. None in a gap: bubbles would jump where the film goes on elsewhere.
    small=lambda q:any(k in s.names[q-1] for k in ('light[','sea_pickle','seagrass','kelp','_coral[','fan[')) if q else False
    for dx,off in BUBBLES:
        x=round(LAST+dx); z=round(float(zc(min(x,-46)))+(off if x>-46 else off/float(cut(x)))); i=x-START; clear=lambda q:q==s.id(W) or small(q)
        y=next((y for y in range(16,1,-1) if not clear(s.a[y,z,i]) and clear(s.a[y+1,z,i])),None)
        if y is None: continue
        s.one(i,y,z,'soul_sand')
        for q in range(y+1,34):
            if not clear(s.a[q,z,i]): break
            s.one(i,q,z,'bubble_column[drag=false]')
    # One gap, three times, with pickles that light it from within.
    x0=LAST+GAP[0]-START; long=GAP[1]-GAP[0]; gate=s.a[:,:,x0:x0+long].copy(); pk=s.id('sea_pickle[pickles=4,waterlogged=true]'); wa=s.id(W); lit=s.id('light[level=15,waterlogged=true]')
    for gx in (9,15,19):
        for dz in (-3,3):
            gz=round(zc(LAST+GAP[0]+gx)+dz); col=[y for y in range(6,20) if gate[y,gz,gx]==wa and gate[y-1,gz,gx]!=wa]
            if col: gate[col[0],gz,gx]=pk; gate[min(33,col[0]+1),gz,gx]=lit
    for gx,dz,h in ((6,2.6,4),(8,-3.4,6),(12,2.9,5),(17,-3.1,7),(18,3.6,4),(21,-2.7,5),(5,-2.8,1),(11,-2.6,1),(14,3.2,1),(20,2.4,1),(23,2.8,1)):
        gz=round(zc(LAST+GAP[0]+gx)+dz); y=next((y for y in range(7,20) if gate[y,gz,gx]==wa and gate[y-1,gz,gx]!=wa),None)
        if y is None: continue
        for q in range(h):
            if gate[y+q,gz,gx] not in (wa,lit): break
            gate[y+q,gz,gx]=s.id('seagrass') if h==1 else s.id('kelp_plant' if q<h-1 and gate[y+q+1,gz,gx]==wa else 'kelp[age=20]')
    for k in range(ROOMS+1): a=x0-k*U; s.a[:,:,a:a+long]=gate
    s.a[way&rock()]=s.id(W); s.save('reefway')
def ship(s):
    """The second room holds a wreck: the way leads between its ribs, from stern to bow. Lanterns still burn in it."""
    mid=LAST-U+45; wood=lambda:'dark_oak_log[axis=y]' if s.r.random()<.8 else 'stripped_dark_oak_log[axis=y]'
    put=lambda x,y,z,n:s.one(round(x)-START,round(y),round(z),n)
    for x in range(mid-13,mid+14):
        zi,yi=zc(x),yc(x)+.6; wide=5.6*(1-((x-mid)/17)**2)**.5+.4
        put(x,yi-5,zi,'dark_oak_planks')
        for a in np.linspace(-.95,.95,34):                      # planks low at the sides, broken off higher up
            y,z=yi-5.2*np.cos(a*1.75)+.2,zi+wide*np.sin(a*1.5)/cut(x)
            if abs(a)<.62 and s.r.random()<.86-abs(a)*.4 and abs(a)>.12: put(x,y,z,'dark_oak_planks' if s.r.random()<.7 else 'spruce_planks')
        if (x-mid)%4==0:
            for a in np.linspace(-1,1,60):                      # ribs, closed above the way
                y,z=yi-5.4*np.cos(a*np.pi*.93),zi+(wide+.5)*np.sin(a*np.pi*.93)/cut(x)
                if abs(a)<.70 or (x-mid)%8==0: put(x,y,z,wood())
            o=1.6 if (x-mid)%8 else -1.6; put(x,yi+3.6,zi+o,'lantern[hanging=true,waterlogged=true]'); put(x,yi+4.6,zi+o,'dark_oak_planks')
    for dx,dz,n in ((-8,3.2,'barrel[facing=up,open=false]'),(-7,3.6,'barrel[facing=south,open=false]'),(-2,-3.4,'gold_block'),(-1,-3.6,'chest[facing=south,type=single,waterlogged=true]'),(0,-3.2,'raw_gold_block'),(4,3.4,'barrel[facing=up,open=true]'),(6,-3.4,'gold_block')):
        x=mid+dx; z=zc(x)+dz/cut(x); y=next((y for y in range(18,4,-1) if s.at(round(x)-START,y,round(z)) not in (0,s.id('water'))),10); put(x,y+1,z,n)
        if 'gold' in n: put(x,y+2,z,'lantern[hanging=false,waterlogged=true]')
if __name__=='__main__': F.main(build)
