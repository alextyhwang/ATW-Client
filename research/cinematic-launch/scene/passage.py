"""passage.py: the ice passage that leads into the ice cave of 26.4, as a voxel file for the mod's "stamp" step and for the
block renderer, and the camera's way through it.

The passage repeats every 64 blocks. A camera that has moved 64 blocks sees the same picture again, so its flight can
be repeated for as long as the game needs. The bends are wider than the passage, so the end is never in sight before it is wanted.
Scene coordinates are those of ice.vox (stamp at 4000 90 4000); the passage lies at x < 0 and starts at x = -208."""
import json,math,os,sys
from pathlib import Path
import numpy as np
sys.path.insert(0,str(Path(__file__).resolve().parents[3]/'scripts/scenes'))
from build import Scene,drips
P,LONG,START=64,208,-208
R=6.2                       # half the width of the passage
FINAL=(34,23,80,-105,2,74)  # the camera of the 26.4 picture

def zc(x): return 58+9*np.sin(2*np.pi*(x+16)/P)
def yc(x): return 18+1.2*np.sin(2*np.pi*(x+16)/P*2+1)

def tile():
    """One period, x from -16-64 to -16, as Scene of 64 x 84 x 116 with noise that wraps in x."""
    s=Scene(P,84,116,7); X=s.X+START; Y,Z=s.Y,s.Z
    def noise(size,octaves=3,flat=1.0):
        t=np.zeros(s.n,np.float32); amp=1; total=0
        for _ in range(octaves):
            cells=max(1,round(P/size)); g=[]
            for n,c in zip(s.n[:2],(size/flat,size)): p=np.arange(n)/c; i=p.astype(int); f=p-i; g.append((i,i+1,f*f*(3-2*f),i.max()+2))
            p=np.arange(P)*cells/P; i=p.astype(int); f=p-i; g.append((i,(i+1)%cells,f*f*(3-2*f),cells))
            v=s.r.uniform(-1,1,(g[0][3],g[1][3],g[2][3])).astype(np.float32)
            for axis,(a,b,f,_n) in enumerate(g): sh=[1,1,1]; sh[axis]=-1; f=f.reshape(sh).astype(np.float32); v=np.take(v,a,axis)*(1-f)+np.take(v,b,axis)*f
            t+=v*amp; total+=amp; amp*=.5; size/=2
        return t/total*1.6
    phase=(X+16)%P
    zz,yy=zc(X),yc(X); side=np.cos(np.arctan(9*2*np.pi/P*np.cos(2*np.pi*(X+16)/P)))      # the bend makes a cut across look wider
    rib=np.minimum(phase%16,16-phase%16)           # rings of blue ice every 16 blocks
    r=R+1.6*np.sin(2*np.pi*phase/32)+noise(9,3)*1.9-1.9*(rib<1.2)
    d=np.sqrt(((Z-zz)*side/r)**2+((Y-yy)/(r*1.12))**2)
    hull=np.sqrt(((Z-zz)*side)**2+((Y-yy)*.9)**2)<15+noise(12,2)*2
    solid=hull; air=hull&(d<1)
    # Two shafts in each period, cut along the sun's direction at 1500 ticks (Complementary tilts its path by 40 degrees), so its light reaches the floor.
    for at,wide in ((9,3.0),(41,3.4)):
        for turn_ in (-P,0,P):
            h=Y-yc(at-16)-1; cx=at-16-P+turn_+3.15*h; cz=zc(at-16)+.84*h
            air|=hull&(h>0)&(h<17)&(((X-cx)/(3.15*wide*.85))**2+((Z-cz+noise(6,2)*1.2)/wide)**2<1)
    band=noise(20,3,2.2)
    s.a[solid]=s.id('packed_ice'); s.put(solid&(band>.15),'blue_ice'); s.put(solid&(np.abs(band+.4)<.04),'calcite'); s.put(solid&(np.abs(band-.62)<.06),'snow_block')
    s.put(solid&(rib<1.2),'blue_ice')
    s.put(air,'air')
    floor=13; bed=np.abs((Z-zz)*side+noise(16,2)*1.6)
    fill=air&(Y<floor)&(Y<yy); s.put(fill,'snow_block'); s.put(fill&(bed<2.0)&(Y==floor-1),'water'); s.put(fill&(bed<2.0)&(Y==floor-2),'packed_ice'); s.put(fill&(bed>=2.0)&(bed<2.7),'packed_ice')
    def faces():
        open_=s.a==s.id('air'); rock=~open_&(s.a!=s.id('water'))&(s.a!=0); up=np.zeros_like(rock); up[:-1]=rock[:-1]&open_[1:]; dn=np.zeros_like(rock); dn[1:]=rock[1:]&open_[:-1]; return open_,rock,up,dn
    open_,rock,up,dn=faces()
    # Spikes from the roof and the floor, close to the way but never on it.
    for y,z,x in np.argwhere(dn&(Y<30)&(Y>18)&(s.r.random(s.n)<.045)):
        for k in range(int(s.r.integers(1,4))): s.one(x,y-1-k,z,'blue_ice' if k%2 else 'packed_ice')
    open_,rock,up,dn=faces()
    for y,z,x in np.argwhere(dn&(Y<34)&(Y>16)&(s.r.random(s.n)<.17)): drips(s,'icicle',x,y-1,z,int(s.r.integers(1,5)),-1)
    side_=np.zeros_like(rock);
    for y,z,x in np.argwhere(up&(bed>3.2)&(s.r.random(s.n)<.05)):
        h=int(s.r.integers(1,5))
        for k in range(h): s.one(x,y+1+k,z,'blue_ice' if k<h-1 else 'packed_ice')
    open_,rock,up,dn=faces(); patch=noise(8,2)
    for y,z,x in np.argwhere(up&(Y<20)&(patch>.05)&(s.r.random(s.n)<.3)): s.one(x,y+1,z,'ice_crystal[facing=up,waterlogged=false]')
    for way_,name in ((-1,'south'),(1,'north')):
        side=rock&np.roll(open_,way_,1)
        for y,z,x in np.argwhere(side&(patch>.25)&(Y>13)&(Y<27)&(s.r.random(s.n)<.16)):
            q=z+(1 if way_<0 else -1)
            if s.at(x,y,q)==s.id('air'): s.one(x,y,q,f'ice_crystal[facing={name},waterlogged=false]')
    # Warm lights against the blue: a lantern on a post beside the way, and hanging ones.
    for at,sgn in ((22,-1),(54,-1)):
        x=(at-16-START)%P; x=int(x); cz=float(zc(x+START)); c=float(np.cos(np.arctan(9*2*np.pi/P*np.cos(2*np.pi*(x+START+16)/P))))
        z=round(cz+sgn*4.1/c); col=[y for y in range(10,24) if s.at(x,y,z)!=s.id('air') and s.at(x,y+1,z)==s.id('air')]
        if col: y=col[0]; s.one(x,y+1,z,'spruce_fence'); s.one(x,y+2,z,'spruce_fence'); s.one(x,y+3,z,'lantern[hanging=false,waterlogged=false]')
    for at in (30,62):
        x=int((at-16-START)%P); z=round(float(zc(x+START))+(-3 if at%4 else 3)); y=next((y for y in range(19,34) if s.at(x,y,z)!=s.id('air')),0)
        if y:
            for k in range(1,3): s.one(x,y-k,z,'iron_chain[axis=y,waterlogged=false]')
            s.one(x,y-3,z,'lantern[hanging=true,waterlogged=false]')
    lay=s.r.integers(1,4,s.n); open_=s.a==s.id('air')
    for k in (1,2,3): s.put(open_&np.roll(s.a==s.id('snow_block'),1,0)&(lay==k)&(Y>=floor)&(Y<26),f'snow[layers={k}]')
    s.put((s.a==s.id('air'))&(np.abs(Y-yy)<3)&(d<.6)&(s.r.random(s.n)<.004),'light[level=9,waterlogged=false]')
    return s

def passage():
    t=tile(); s=Scene(LONG+8,84,116,11); s.names=list(t.names); s.a[:]=0
    for k in range(4):
        x0=k*P; n=min(P,LONG-x0)
        if n>0: s.a[:,:,x0:x0+n]=t.a[:,:,:n]
    # The mouth: from x = -16 the passage opens into the cave, inside a wall that closes the cave's own open end.
    X,Y,Z=s.X+START,s.Y,s.Z; zz,yy=zc(np.minimum(X,0)),yc(np.minimum(X,0)); go=((X+16)/16).clip(0,1); n=s.noise(8,3)
    r=R+go**2*9+n*1.6; d=np.sqrt(((Z-zz)/r)**2+((Y-yy)/(r*1.05))**2); part=X>=-16
    wall=part&(np.sqrt((Z-58)**2+((Y-20)*1.0)**2)<17+go*13+n*2)&(Y<60); band=s.noise(20,3,2.2)
    s.a[part]=0; s.put(wall,'packed_ice'); s.put(wall&(band>.18),'blue_ice'); s.put(wall&(np.abs(band+.45)<.04),'calcite')
    open_=wall&(d<1); s.put(open_,'air'); s.put(open_&(Y<13),'snow_block'); s.put(open_&(Y==12)&(np.abs(Z-zz+n)<2.2),'water'); s.put(open_&(Y==11)&(np.abs(Z-zz+n)<2.2),'packed_ice')
    s.a[(X>=0)&(s.a!=s.id('packed_ice'))&(s.a!=s.id('blue_ice'))]=0; s.a[(X>=0)]=0
    s.save('passage')

def bezier(p,t): a,b,c,d=(np.array(q,float) for q in p); return a*(1-t)**3+3*b*t*(1-t)**2+3*c*t*t*(1-t)+d*t**3
def line():
    """The middle of the way as points about 0.05 blocks apart, from x = -208 to the final camera."""
    pts=[(x,float(yc(x))+.6,float(zc(x))) for x in np.arange(-206,-10,.05)]
    a=np.array(pts[-1]); d=np.array(pts[-1])-np.array(pts[-2]); d/=np.linalg.norm(d); f=np.array(FINAL[:3],float); y=math.radians(FINAL[3]); look=np.array([-math.sin(y),0,math.cos(y)])
    pts+= [tuple(bezier((a,a+d*17,f-look*14+np.array([0,.5,0]),f),t)) for t in np.linspace(0,1,1100)[1:]]
    p=np.array(pts); s=np.concatenate([[0],np.cumsum(np.linalg.norm(np.diff(p,axis=0),axis=1))]); return p,s
def smoothstep(x): x=np.clip(x,0,1); return x*x*x*(x*(6*x-15)+10)
def way(seconds_loop=4.0,seconds_end=3.6,rate=60,sub=1):
    """Frames of the loop and of the ending: x y z yaw pitch roll fov."""
    p,s=line(); at=lambda q:np.array([np.interp(q,s,p[:,k]) for k in range(3)])
    s0,s1=(float(np.interp(x,p[:,0],s)) for x in (-60-P,-60)); end=float(s[-1]); speed=(s1-s0)/seconds_loop
    fin=np.array(FINAL,float)
    def pose(q,k):
        here=at(q); ahead=at(min(q+7,end)) if q+7<end else None
        if ahead is None or np.linalg.norm(ahead-here)<1e-6: d=np.array([-math.sin(math.radians(fin[3])),0,math.cos(math.radians(fin[3]))])
        else: d=ahead-here; d/=np.linalg.norm(d)
        yaw=math.degrees(math.atan2(-d[0],d[2])); pitch=-math.degrees(math.asin(d[1]))
        a,b,c=at(max(q-3,0)),at(q),at(min(q+3,end)); u,v=b-a,c-b; turn=math.atan2(u[0]*v[2]-u[2]*v[0],u[0]*v[0]+u[2]*v[2]) if np.linalg.norm(v)>1e-6 else 0
        roll=math.degrees(turn)*.32
        return np.array([*here,yaw,pitch*.8,roll*(1-k),84+(fin[5]-84)*k])
    def poses(qs,ks):
        o=[pose(q,k) for q,k in zip(qs,ks)]
        for i,(q,k) in enumerate(zip(qs,ks)):       # the last stretch turns into exactly the picture's camera
            yaw=(o[i][3]-fin[3]+180)%360-180; o[i][3]=fin[3]+yaw*(1-k); o[i][4]=fin[4]*k+o[i][4]*(1-k)
        return o
    n=round(seconds_loop*rate)*sub; loop=poses(s0+speed*np.arange(n)/(rate*sub),np.zeros(n))
    # The ending starts with the loop's speed and place, hurries, and comes to rest.
    m=round(seconds_end*rate)*sub; t=np.arange(1,m+1)/m; T=seconds_end; total=end-s1; v0=speed*T/total
    # quintic with f(0)=0 f'(0)=v0 f''(0)=0 f(1)=1 f'(1)=0 f''(1)=0
    c3,c4,c5=10-6*v0,-15+8*v0,6-3*v0; f=v0*t+c3*t**3+c4*t**4+c5*t**5
    ending=poses(s1+total*f,smoothstep((t-.30)/.70)); ending[-1]=np.array([*fin[:5],0,fin[5]])
    fov=lambda t:0
    return loop,ending
if __name__=='__main__':
    what=sys.argv[1]
    if what=='blocks': passage()
    else:
        out,rate,sub=Path(sys.argv[2]),int(sys.argv[3]),int(sys.argv[4]); loop,ending=way(rate=rate,sub=sub)
        for name,frames in (('loop',loop),('ending',ending)):
            (out/f'{name}.txt').write_text('\n'.join('%.4f %.4f %.4f %.4f %.4f %.4f %.3f'%(f[0]+4000,f[1]+90,f[2]+4000,*f[3:]) for f in frames)+'\n')
        print(len(loop),len(ending)); p,s=line(); print('speed',(np.interp(-60,p[:,0],s)-np.interp(-124,p[:,0],s))/4,'rest',s[-1]-np.interp(-60,p[:,0],s))
