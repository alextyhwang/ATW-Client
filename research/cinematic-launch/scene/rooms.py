"""rooms.py: the slow flight. Four different ice rooms with the same narrow gap between them, then the ice cave of 26.4.

In a gap the camera sees only the gap, and all gaps are the same blocks. So the film may go on from any gap to any room, or to
the ending: rooms do not repeat before all four were seen, and nobody waits for the end of a long round.
Scene coordinates are those of ice.vox (stamp at 4000 90 4000). rooms.py blocks | way FOLDER RATE SUB | check"""
import math,os,sys
from pathlib import Path
import numpy as np
sys.path.insert(0,str(Path(__file__).resolve().parents[3]/'scripts/scenes'))
from build import Scene,drips
U,ROOMS,START,LAST=64,4,-344,-44      # a gap every 64 blocks; the last one stands at x = -44
SWITCH=2.0                            # where in a gap (blocks behind its start) the film may change over
GAP=(-1,27)                           # what is the same in every gap
FINAL=(34,23,80,-105,2,74)            # the camera of the 26.4 picture
SPEED,END_SECONDS=6.6,9.0
AIR='air'
def ph(x): return (x-LAST)%U
def zc(x): return 58+9*np.sin(2*np.pi*(x-LAST)/U)
def yc(x): return 18+.7*np.sin(2*np.pi*(x-LAST)/U*2+1)
def cut(x): return np.cos(np.arctan(9*2*np.pi/U*np.cos(2*np.pi*(x-LAST)/U)))     # a bend makes a cut straight across look wider

def build():
    s=Scene(-START,84,116,23); X,Y,Z=s.X+START,s.Y,s.Z; P=ph(X); room=np.clip(((X-LAST)//U).astype(int)+ROOMS,-1,ROOMS)   # 0..3, then the mouth
    wide=np.array([8.2,8.8,11.,8.6,3.6,3.6])[room]; tall=np.array([1.05,.95,1.5,1.15,1,1])[room]
    swell=np.where((P>27)&(P<63),np.sin(np.pi*np.clip((P-27)/36,0,1))**.65,0); swell=np.where(room>=ROOMS,0,swell)
    n1,n2,n3=s.noise(10,3),s.noise(14,2),s.noise(7,2); r=3.7+(wide-3.7)*swell+n1*(.7+1.5*swell); zz,yy,c=zc(X),yc(X),cut(X); h=1.12+(tall-1.12)*swell
    side=(Z-zz)*c; d=np.sqrt((side/r)**2+((Y-yy)/(r*h))**2); hull=np.sqrt(side**2+((Y-yy)/np.maximum(1,h*.9))**2)<r+8+n2*2
    go=((X+20)/20).clip(0,1); mouth=X>=-20; r2=3.7+go**1.6*12+n3*(.8+go); dm=np.sqrt(((Z-zc(np.minimum(X,-6)))/r2)**2+((Y-yc(np.minimum(X,-6)))/(r2*1.05))**2); d=np.where(mouth,dm,d)
    hull=np.where(mouth,(np.sqrt((Z-58)**2+(Y-20)**2)<17+go*13+n2*2)&(Y<60),hull); air=hull&(d<1)
    band=s.noise(20,3,2.2); s.put(hull,'packed_ice'); s.put(hull&(band>.15),'blue_ice'); s.put(hull&(np.abs(band+.4)<.04),'calcite'); s.put(hull&(np.abs(band-.62)<.06),'snow_block')
    # Light from above into the third room, along the sun at 1500 ticks, and a round hole to the sky.
    x3=LAST-U*2+46; k=Y-yc(x3)-4
    hole=hull&(k>0)&((((X-x3-2.2*k)/7)**2+((Z-zc(x3)-.6*k)/4.2)**2<1+n3*.3)|(((X-x3)/4.5)**2+((Z-zc(x3)+2)/4.5)**2<1+n3*.3)); air|=hole
    s.put(air,AIR); floor=13; bed=np.abs(side+s.noise(16,2)*1.4); inside=air&(Y<floor)&(Y<yy+2)
    s.put(inside,'snow_block'); s.put(inside&(bed<1.5)&(Y==floor-1),'water'); s.put(inside&(bed<1.5)&(Y==floor-2),'packed_ice'); s.put(inside&(bed>=1.5)&(bed<2.1),'packed_ice')
    pool=inside&(room==2)&(P>32)&(P<60)&(np.abs(side)<8.4+n3); s.put(pool&(Y==floor-1),'water'); s.put(pool&(Y<floor-1),'packed_ice'); s.put(pool&(Y==floor-2)&(s.r.random(s.n)<.05),'sea_lantern')
    s.put(pool&(Y==floor-1)&(n1>.35),'snow_block')
    def faces():
        o=s.a==s.id(AIR); rock=~o&(s.a!=s.id('water'))&(s.a!=0); up=np.zeros_like(rock); up[:-1]=rock[:-1]&o[1:]; dn=np.zeros_like(rock); dn[1:]=rock[1:]&o[:-1]; return o,rock,up,dn
    clear=lambda x,z:abs((z-zc(x))*cut(x))
    o,rock,up,dn=faces(); rnd=s.r.random(s.n)
    # Blue ribs in the fourth room.
    rib=(room==3)&(np.abs((P-31)%8-4)<.8)&(P>29)&(P<62); s.put(rib&(d>.80)&(d<1)&(Y>floor),'blue_ice')
    o,rock,up,dn=faces()
    for y,z,x in np.argwhere(dn&(Y>19)&(Y<36)&(rnd<.03)&(np.abs(side)>2.4)):
        for q in range(int(s.r.integers(1,4+3*(room[y,z,x]==2)))): s.one(x,y-1-q,z,'blue_ice' if q%2 else 'packed_ice')
    o,rock,up,dn=faces(); rnd=s.r.random(s.n)
    for y,z,x in np.argwhere(dn&(Y>18)&(Y<38)&(rnd<.15)): drips(s,'icicle',x,y-1,z,int(s.r.integers(1,5)),-1)
    for y,z,x in np.argwhere(up&(bed>3.4)&(np.abs(side)>3.2)&(rnd<.04)&(room!=1)):
        for q in range(int(s.r.integers(1,5))): s.one(x,y+1+q,z,'blue_ice' if q%2 else 'packed_ice')
    # Pillars around the pool.
    for at,off,rad in ((36,6.5,1.6),(43,-7.5,2.1),(54,7.2,1.8),(58,-5.6,1.3)):
        cx=LAST-2*U+at; cz=zc(cx)+off/cut(cx); q=np.sqrt((X-cx)**2+(Z-cz)**2); s.put(hull&(q<rad+.9*np.abs(Y-22)/10)&(Y>floor-2),'packed_ice'); s.put(hull&(q<rad*.6)&(Y>floor-2),'blue_ice')
    o,rock,up,dn=faces(); patch=s.noise(8,2); rnd=s.r.random(s.n); much=np.array([.34,.03,.12,.05,.10,.10])[room]
    for y,z,x in np.argwhere(up&(Y<20)&(patch>-.05)&(rnd<much)&(np.abs(side)>1.6)): s.one(x,y+1,z,'ice_crystal[facing=up,waterlogged=false]')
    for w,name in ((-1,'south'),(1,'north')):
        face=rock&np.roll(o,w,1)
        for y,z,x in np.argwhere(face&(patch>.15)&(Y>14)&(Y<27)&(rnd<much*.5)):
            q=z-w
            if s.at(x,y,q)==s.id(AIR): s.one(x,y,q,f'ice_crystal[facing={name},waterlogged=false]')
    ground=lambda x,z:next((y for y in range(24,8,-1) if s.at(x-START,y,z) not in (s.id(AIR),0)),None)
    roof=lambda x,z:next((y for y in range(19,44) if s.at(x-START,y,z)!=s.id(AIR)),None)
    def put(x,y,z,n): s.one(x-START,y,z,n)
    # Second room: a small camp on the outer side of the bend. Warm light in all the blue.
    cx=LAST-3*U+47; cz=round(zc(cx)-5.2)
    for x in range(cx-7,cx+8):
        for z in range(cz-4,cz+4):
            if clear(x,z)>2.3 and s.at(x-START,floor,z)!=0:
                put(x,floor-1,z,'spruce_planks' if abs(x-cx)<5 and z<cz+2 else 'snow_block')
                for y in range(floor,floor+7): put(x,y,z,AIR)
    for x in range(cx-4,cx+1):                                          # the tent, open towards the camera
        for q in range(4):
            for z in (cz-3+q,cz+3-q): put(x,floor+q,z,'orange_wool' if x%2 else 'white_wool')
    for x,z,n in ((cx+3,cz+1,'campfire[facing=north,lit=true,signal_fire=false,waterlogged=false]'),(cx+5,cz-2,'barrel[facing=up,open=false]'),(cx+5,cz-1,'barrel[facing=south,open=false]'),(cx+6,cz-2,'spruce_log[axis=x]'),(cx-6,cz+2,'spruce_log[axis=z]')): put(x,floor,z,n)
    put(cx+5,floor+1,cz-2,'lantern[hanging=false,waterlogged=false]'); put(cx-2,floor,cz,'lantern[hanging=false,waterlogged=false]')
    for x,z in ((cx-6,cz+3),(cx+6,cz+3)):
        for q in range(3): put(x,floor+q,z,'spruce_fence')
        put(x,floor+3,z,'lantern[hanging=false,waterlogged=false]')
    def hang(at,off,name,long,k):
        x=LAST-k*U+at; z=round(zc(x)+off/cut(x)); y=roof(x,z)
        if y:
            for q in range(1,long): put(x,y-q,z,'iron_chain[axis=y,waterlogged=false]')
            put(x,y-long,z,name+'[hanging=true,waterlogged=false]')
    for at,off,long in ((33,3,3),(37,-4,4),(41,4,2),(46,-3.4,3),(50,4,4),(55,-3,2),(59,2.6,3)): hang(at,off,'soul_lantern',long,1)
    hang(36,3.2,'lantern',3,4); hang(52,-4,'lantern',3,4); hang(38,-4,'lantern',2,3)
    o=s.a==s.id(AIR); lay=s.r.integers(1,4,s.n)
    for q in (1,2,3): s.put(o&np.roll(s.a==s.id('snow_block'),1,0)&(lay==q)&(Y>=floor)&(Y<26)&(s.r.random(s.n)<.8),f'snow[layers={q}]')
    s.put((s.a==s.id(AIR))&(np.abs(Y-yy)<4)&(d<.6)&(s.r.random(s.n)<.005),'light[level=9,waterlogged=false]')
    # One gap, five times. A lantern hangs behind the bend, so every gap glows from within.
    x0=LAST+GAP[0]-START; long=GAP[1]-GAP[0]; gate=s.a[:,:,x0:x0+long].copy()
    for name in ('sea_lantern',): gate[gate==s.id(name)]=s.id('packed_ice')
    for y in range(24,10,-1): pass
    gx=16-GAP[0]; gz=round(zc(LAST+16)+1.6); col=[y for y in range(17,30) if gate[y,gz,gx]!=s.id(AIR)]
    if col: gate[col[0]-1,gz,gx]=s.id('lantern[hanging=true,waterlogged=false]')
    for k in range(ROOMS+1): a=x0-k*U; s.a[:,:,a:a+long]=gate
    for x in np.arange(START+8,-2,.5):                                  # the camera's own way stays free
        zi,yi=zc(x),yc(x)+.6
        for dy in (-1,0,1):
            for dz in (-1,0,1):
                if s.at(int(x-START),int(yi+dy),int(zi+dz)) not in (s.id(AIR),0): s.one(int(x-START),int(yi+dy),int(zi+dz),AIR)
    s.save('rooms')

def bezier(p,t): a,b,c,d=(np.array(q,float) for q in p); return a*(1-t)**3+3*b*t*(1-t)**2+3*c*t*t*(1-t)+d*t**3
def line():
    pts=[(x,float(yc(x))+.6,float(zc(x))) for x in np.arange(START+6,-14,.05)]
    a=np.array(pts[-1]); d=np.array(pts[-1])-np.array(pts[-2]); d/=np.linalg.norm(d); f=np.array(FINAL[:3],float); y=math.radians(FINAL[3]); look=np.array([-math.sin(y),0,math.cos(y)])
    pts+=[tuple(bezier((a,a+d*17,f-look*14+np.array([0,.5,0]),f),t)) for t in np.linspace(0,1,1100)[1:]]
    p=np.array(pts); return p,np.concatenate([[0],np.cumsum(np.linalg.norm(np.diff(p,axis=0),axis=1))])
def smooth(x): x=np.clip(x,0,1); return x*x*x*(x*(6*x-15)+10)
LINE=line()
def at(q): return np.array([np.interp(q,LINE[1],LINE[0][:,k]) for k in range(3)])
def along(x): return float(np.interp(x,LINE[0][:,0],LINE[1]))
def poses(qs,ks):
    end=float(LINE[1][-1]); fin=np.array(FINAL,float); o=[]
    for q,k in zip(qs,ks):
        here=at(q); ahead=at(min(q+8,end))
        if q+8>=end or np.linalg.norm(ahead-here)<1e-6: d=np.array([-math.sin(math.radians(fin[3])),0,math.cos(math.radians(fin[3]))])
        else: d=ahead-here; d/=np.linalg.norm(d)
        yaw=math.degrees(math.atan2(-d[0],d[2])); pitch=-math.degrees(math.asin(d[1]))*.7
        a,c=at(max(q-4,0)),at(min(q+4,end)); u,v=here-a,c-here; turn=math.atan2(u[0]*v[2]-u[2]*v[0],u[0]*v[0]+u[2]*v[2]) if np.linalg.norm(v)>1e-6 else 0
        yaw=fin[3]+((yaw-fin[3]+180)%360-180)*(1-k); o.append(np.array([*here,yaw,fin[4]*k+pitch*(1-k),math.degrees(turn)*.16*(1-k),76+(fin[5]-76)*k]))
    return o
def way(rate=60,sub=1):
    """Pictures of the four rooms, each from gap to gap, and of the ending from the last gap to the menu's camera."""
    gap=[along(LAST+SWITCH-U*(ROOMS-k)) for k in range(ROOMS+1)]; n=round((gap[1]-gap[0])/SPEED*rate)*sub; parts=[poses(gap[k]+(gap[k+1]-gap[k])*np.arange(n)/n,np.zeros(n)) for k in range(ROOMS)]
    m=round(END_SECONDS*rate)*sub; t=np.arange(m)/(m-1); total=float(LINE[1][-1])-gap[-1]; v=SPEED*END_SECONDS/total
    f=v*t+(10-6*v)*t**3+(-15+8*v)*t**4+(6-3*v)*t**5; e=poses(gap[-1]+total*f,smooth((t-.35)/.65)); e[-1]=np.array([*FINAL[:5],0,FINAL[5]]); return parts,e
if __name__=='__main__':
    if sys.argv[1]=='blocks': build()
    elif sys.argv[1]=='way':
        out,rate,sub=Path(sys.argv[2]),int(sys.argv[3]),int(sys.argv[4]); out.mkdir(parents=True,exist_ok=True); parts,e=way(rate,sub)
        w=lambda name,f:(out/f'{name}.txt').write_text('\n'.join('%.4f %.4f %.4f %.4f %.4f %.4f %.3f'%(p[0]+4000,p[1]+90,p[2]+4000,*p[3:]) for p in f)+'\n')
        w('rooms',[p for q in parts for p in q]); w('ending',e); print('each room',len(parts[0])/rate/sub,'s, ending',len(e)/rate/sub,'s')
