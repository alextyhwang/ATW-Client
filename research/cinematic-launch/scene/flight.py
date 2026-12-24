"""flight.py: the camera's way through rooms that lead into each other, and the ending at the menu's camera. Used by rooms.py and reef.py.

A gap stands every U blocks along x, the last one at x = last; all gaps are the same blocks, and at the change-over the camera sees nothing
else. The film is: the rooms, each from gap to gap, then the ending. Coordinates are the scene's; origin is where it is stamped."""
import math,sys
from pathlib import Path
import numpy as np
U,SWITCH,SPEED=64,2.0,6.6                     # SWITCH: how far behind a gap's start (blocks) the film may change over
def smooth(x): x=np.clip(x,0,1); return x*x*x*(x*(6*x-15)+10)
def bezier(p,t): a,b,c,d=(np.array(q,float) for q in p); return a*(1-t)**3+3*b*t*(1-t)**2+3*c*t*t*(1-t)+d*t**3
class Flight:
    def __init__(s,origin,last,rooms,final,middle,level,leave,reach=(17,14),end_seconds=9.0,film=None):
        """last: the last gap; final: the menu's camera; middle and level: the passage's z and y; leave: x where the way turns to the final camera."""
        s.origin,s.last,s.rooms,s.final,s.middle,s.level,s.end_seconds=origin,last,rooms,final,middle,level,end_seconds; s.film=range(rooms) if film is None else film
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
    def poses(s,qs,ks):
        fin=np.array(s.final,float); o=[]
        for q,k in zip(qs,ks):
            here=s.at(q); d=s.at(q+8)-here; d/=np.linalg.norm(d)
            yaw=math.degrees(math.atan2(-d[0],d[2])); pitch=-math.degrees(math.asin(d[1]))*.7
            a,c=s.at(max(q-4,0)),s.at(q+4); u,v=here-a,c-here; turn=math.atan2(u[0]*v[2]-u[2]*v[0],u[0]*v[0]+u[2]*v[2]) if np.linalg.norm(v)>1e-6 else 0
            yaw=fin[3]+((yaw-fin[3]+180)%360-180)*(1-k); o.append(np.array([*here,yaw,fin[4]*k+pitch*(1-k),math.degrees(turn)*.16*(1-k),76+(fin[5]-76)*k]))
        return o
    def way(s,rate=60,sub=1):
        """Pictures of the film's rooms, each from gap to gap, and of the ending from the last gap to the menu's camera."""
        gap=[s.along(s.last+SWITCH-U*(s.rooms-k)) for k in range(s.rooms+1)]; n=round((gap[1]-gap[0])/SPEED*rate)*sub
        parts=[s.poses(gap[k]+(gap[k+1]-gap[k])*np.arange(n)/n,np.zeros(n)) for k in s.film]
        m=round(s.end_seconds*rate)*sub; t=np.arange(m)/(m-1); total=float(s.s[-1])-gap[-1]; v=SPEED*s.end_seconds/total
        f=v*t+(10-6*v)*t**3+(-15+8*v)*t**4+(6-3*v)*t**5; e=s.poses(gap[-1]+total*f,smooth((t-.35)/.65)); e[-1]=np.array([*s.final[:5],0,s.final[5]]); return parts,e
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
