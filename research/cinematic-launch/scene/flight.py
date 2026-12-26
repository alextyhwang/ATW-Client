"""flight.py: the camera's way through rooms that lead into each other, and the ending at the menu's camera. Used by rooms.py and reef.py.

A gap stands every U blocks along x, the last one at x = last; all gaps are the same blocks, and at the change-over the camera sees nothing
else. The film is: the rooms, each from gap to gap, then the ending. Coordinates are the scene's; origin is where it is stamped."""
import math,sys
from pathlib import Path
import numpy as np
U,SWITCH,SPEED=64,2.0,5.4                     # SWITCH: how far behind a gap's start (blocks) the film may change over
TILT=0                                        # the camera slides: one tilt for the whole film and never a roll. The lens opens to that of the menu's picture during the ending
SLOW=.62                                      # the share of the ending's time in which the camera comes to rest
AHEAD,SOFT=8,9                                # it looks where the way is AHEAD blocks on, evened out over SOFT blocks to both sides
def smooth(x): x=np.clip(x,0,1); return x*x*x*(x*(6*x-15)+10)
def smoothstep(x): x=np.clip(x,0,1); return x*x*(3-2*x)
def bezier(p,t): a,b,c,d=(np.array(q,float) for q in p); return a*(1-t)**3+3*b*t*(1-t)**2+3*c*t*t*(1-t)+d*t**3
class Flight:
    def __init__(s,origin,last,rooms,final,middle,level,leave,reach=(17,14),end_seconds=9.0,film=None,lens=None):
        """last: the last gap; final: the menu's camera; middle and level: the passage's z and y; leave: x where the way turns to the final camera."""
        s.lens=lens or final[5]; s.origin,s.last,s.rooms,s.final,s.middle,s.level,s.end_seconds=origin,last,rooms,final,middle,level,end_seconds; s.film=range(rooms) if film is None else film
        pts=[(x,float(s.yc(x))+.6,float(s.zc(x))) for x in np.arange(last-U*rooms-20,leave,.05)]
        a=np.array(pts[-1]); d=a-np.array(pts[-2]); d/=np.linalg.norm(d); f=np.array(final[:3],float); y=math.radians(final[3]); look=np.array([-math.sin(y),0,math.cos(y)])
        pts+=[tuple(bezier((a,a+d*reach[0],f-look*reach[1]+np.array([0,.5,0]),f),t)) for t in np.linspace(0,1,1100)[1:]]
        s.p=np.array(pts); s.s=np.concatenate([[0],np.cumsum(np.linalg.norm(np.diff(s.p,axis=0),axis=1))]); s.look=look
    def ph(s,x): return (x-s.last)%U
    def zc(s,x): return s.middle+9*np.sin(2*np.pi*(x-s.last)/U)
    def yc(s,x): return s.level+.7*np.sin(2*np.pi*(x-s.last)/U*2+1)
    def cut(s,x): return np.cos(np.arctan(9*2*np.pi/U*np.cos(2*np.pi*(x-s.last)/U)))    # a bend makes a cut straight across look wider
    def at(s,q):
        """Beyond the end the way goes straight on, so that looking ahead never turns suddenly."""
        return np.array([np.interp(q,s.s,s.p[:,k]) for k in range(3)])+s.look*max(0,q-float(s.s[-1]))
    def along(s,x): return float(np.interp(x,s.p[:,0],s.s))
    def heading(s):
        if not hasattr(s,'yaw'):
            q=np.arange(0,float(s.s[-1])+30,.1); at=lambda d:np.stack([np.interp(np.minimum(q+d,s.s[-1]),s.s,s.p[:,k])+s.look[k]*np.maximum(0,q+d-s.s[-1]) for k in (0,2)],-1)
            a,b=at(AHEAD-4),at(AHEAD+4); yaw=np.degrees(np.unwrap(np.arctan2(-(b-a)[:,0],(b-a)[:,1]))); w=np.hanning(2*SOFT*10+1)
            s.along_,s.yaw=q,np.convolve(np.pad(yaw,SOFT*10,'edge'),w/w.sum(),'valid')
        return s.along_,s.yaw
    def poses(s,qs,ks,ls=None):
        fin=np.array(s.final,float); o=[]
        for q,k,yaw,l in zip(qs,ks,np.interp(qs,*s.heading()),ks if ls is None else ls):
            o.append(np.array([*s.at(q),fin[3]+((yaw-fin[3]+180)%360-180)*(1-k),fin[4]*k+TILT*(1-k),0,s.lens+(fin[5]-s.lens)*l]))
        return o
    def way(s,rate=60,sub=1):
        """Pictures of the film's rooms, each from gap to gap, and of the ending from the last gap to the menu's camera."""
        gap=[s.along(s.last+SWITCH-U*(s.rooms-k)) for k in range(s.rooms+1)]; n=round((gap[1]-gap[0])/SPEED*rate)*sub
        parts=[s.poses(gap[k]+(gap[k+1]-gap[k])*np.arange(n)/n,np.zeros(n)) for k in s.film]
        # From the rooms' speed to the one that is needed, then slower and slower, and to rest.
        m=round(s.end_seconds*rate)*sub; t=np.arange(m)/(m-1); total=float(s.s[-1])-gap[-1]; down=smoothstep((t-1+SLOW)/SLOW); more=smooth(t*s.end_seconds/3)
        whole=lambda v:np.concatenate([[0],np.cumsum((v[1:]+v[:-1])/2)])*s.end_seconds/(m-1); one,two=whole(SPEED*(1-more)*(1-down)),whole(more*(1-down))
        q=one+two*(total-one[-1])/two[-1]; e=s.poses(gap[-1]+q,smooth((q/q[-1]-.2)/.8),smooth((t-.22)/.78)); e[-1]=np.array([*s.final[:5],0,s.final[5]]); return parts,e
    def lead(s,before,seconds,rate,sub):
        """Pictures before a part, on the way there: the shaders get used to the light in them. encode.sh cuts them off."""
        n=round(seconds*rate)*sub; q=s.along(s.last+SWITCH-U*before); return s.poses(q-SPEED*np.arange(n,0,-1)/(rate*sub),np.zeros(n))
    def write(s,out,rate,sub):
        out=Path(out); out.mkdir(parents=True,exist_ok=True); parts,e=s.way(rate,sub); o=s.origin
        w=lambda name,f:(out/f'{name}.txt').write_text('\n'.join('%.4f %.4f %.4f %.4f %.4f %.4f %.3f'%(p[0]+o[0],p[1]+o[1],p[2]+o[2],*p[3:]) for p in f)+'\n')
        w('rooms',s.lead(s.rooms-s.film[0],2,rate,sub)+[p for q in parts for p in q]); w('ending',s.lead(0,2,rate,sub)+e)
        if s.film[-1]==s.rooms-1: w('all',s.lead(s.rooms-s.film[0],2,rate,sub)+[p for q in parts for p in q]+e)      # the ending follows by itself: one take; print('each room',len(parts[0])/rate/sub,'s, ending',len(e)/rate/sub,'s')
    def main(s,build):
        if sys.argv[1]=='blocks': build()
        elif sys.argv[1]=='way': s.write(sys.argv[2],int(sys.argv[3]),int(sys.argv[4]))
