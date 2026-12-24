"""smooth.py FLIGHT...: where the camera's own way has kinks: the change of its speed from picture to picture, in blocks and degrees."""
import importlib,sys,numpy as np
for name in sys.argv[1:]:
    F=importlib.import_module(name).F; parts,e=F.way(60,1); p=np.array([q for r in parts for q in r]+list(e)); p[:,3]=np.degrees(np.unwrap(np.radians(p[:,3])))
    n=len(parts[0]); a=np.diff(p,2,axis=0); mark=[i for i in range(len(a)) if abs((i+2)%n)>2 or i>len(parts)*n]
    for k,w in enumerate(('x','y','z','yaw','pitch','roll','fov')):
        v=np.abs(a[mark,k]); m=np.array([np.median(v[max(0,i-15):i+16]) for i in range(len(v))]); bad=[(mark[i],round(float(v[i]),3)) for i in np.argsort(-v)[:3] if v[i]>.02 and v[i]>6*m[i]]; print(name,w,'most',round(float(v.max()),4),'kinks',bad)
