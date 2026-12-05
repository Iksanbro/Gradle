"""Изометрический рендер блочных моделей Minecraft (JSON): элементы, грани, UV, поворот граней и элементов,
composite (children), наследование parent/textures. Z-буфер по точкам граней."""
import json, math, os, numpy as np
from PIL import Image
ROOTS={}   # namespace -> [assets dirs]
def add_root(ns,path): ROOTS.setdefault(ns,[]).append(path)
def res(kind,rl,ext):
    ns,p=(rl.split(':',1)+[''])[:2] if ':' in rl else ('minecraft',rl)
    for root in ROOTS.get(ns,[]):
        f=os.path.join(root,kind,p+ext)
        if os.path.exists(f): return f
    return None
_tex={}
def tex(rl):
    if rl not in _tex:
        f=res('textures',rl,'.png')
        if f is None: print('missing texture',rl); im=Image.new('RGBA',(16,16),(255,0,255,255))
        else:
            im=Image.open(f).convert('RGBA')
            if im.height>im.width: im=im.crop((0,0,im.width,im.width))  # анимация — первый кадр
        _tex[rl]=np.asarray(im).astype(np.float32)
    return _tex[rl]
def load_model(rl_or_dict):
    m=rl_or_dict if isinstance(rl_or_dict,dict) else json.load(open(res('models',rl_or_dict,'.json')))
    chain=[m]
    while 'parent' in chain[-1] and chain[-1]['parent'] not in ('block/block','minecraft:block/block','block/cube','item/generated'):
        f=res('models',chain[-1]['parent'],'.json')
        if not f: break
        chain.append(json.load(open(f)))
    textures={}; elements=None; children=None
    for mm in reversed(chain):
        textures.update(mm.get('textures',{}))
        if 'elements' in mm: elements=mm['elements']
        if 'children' in mm: children=mm['children']
    return textures,elements,children
def resolve(textures,ref):
    seen=0
    while ref.startswith('#') and seen<10:
        ref=textures.get(ref[1:],'minecraft:missingno'); seen+=1
    return ref
FACE_SHADE={'up':1.0,'down':0.5,'north':0.8,'south':0.8,'east':0.6,'west':0.6}
def rotmat(axis,ang):
    a=math.radians(ang); c,s=math.cos(a),math.sin(a)
    if axis=='x': return np.array([[1,0,0],[0,c,-s],[0,s,c]])
    if axis=='y': return np.array([[c,0,s],[0,1,0],[-s,0,c]])
    return np.array([[c,-s,0],[s,c,0],[0,0,1]])
def face_quad(f,t,face):
    x0,y0,z0=f; x1,y1,z1=t
    # углы в порядке: (u0,v0) (u1,v0) (u1,v1) (u0,v1) по соглашению MC
    return {
     'up':    [(x0,y1,z0),(x1,y1,z0),(x1,y1,z1),(x0,y1,z1)],
     'down':  [(x0,y0,z1),(x1,y0,z1),(x1,y0,z0),(x0,y0,z0)],
     'north': [(x1,y1,z0),(x0,y1,z0),(x0,y0,z0),(x1,y0,z0)],
     'south': [(x0,y1,z1),(x1,y1,z1),(x1,y0,z1),(x0,y0,z1)],
     'west':  [(x0,y1,z0),(x0,y1,z1),(x0,y0,z1),(x0,y0,z0)],
     'east':  [(x1,y1,z1),(x1,y1,z0),(x1,y0,z0),(x1,y0,z1)],
    }[face]
def default_uv(f,t,face):
    x0,y0,z0=f; x1,y1,z1=t
    return {'up':[x0,z0,x1,z1],'down':[x0,16-z1,x1,16-z0],'north':[16-x1,16-y1,16-x0,16-y0],
            'south':[x0,16-y1,x1,16-y0],'west':[z0,16-y1,z1,16-y0],'east':[16-z1,16-y1,16-z0,16-y0]}[face]
def render(models, size=512, yaw=225, pitch=30, zoom=1.0, bg=None, block_rot_y=0, extra_light=True, quads=()):
    """models: список (model_rl_or_dict, y_rot). Вид как в инвентаре (iso)."""
    S=size; zbuf=np.full((S,S),-1e9,np.float32); img=np.zeros((S,S,4),np.float32)
    if bg: img[...]=bg
    V=rotmat('x',pitch)@rotmat('y',yaw)
    scale=S/30.0*zoom
    for (mdl,yrot) in models:
        textures,elements,children=load_model(mdl)
        parts=[]
        if children:
            for ch in children.values():
                t2=dict(textures); t2.update(ch.get('textures',{}))
                if 'elements' in ch: parts.append((t2,ch['elements']))
                elif 'parent' in ch:
                    tt,ee,_=load_model(ch); t3=dict(tt); t3.update(t2); parts.append((t3,ee or []))
        else: parts.append((textures,elements or []))
        BR=rotmat('y',-yrot)
        for (tx,els) in parts:
            for e in els:
                f=np.array(e['from'],float); t=np.array(e['to'],float)
                R=np.eye(3); org=np.zeros(3)
                if 'rotation' in e and e['rotation'].get('angle',0):
                    r=e['rotation']; R=rotmat(r['axis'],r['angle']); org=np.array(r['origin'],float)
                for face,fd in e.get('faces',{}).items():
                    tref=resolve(tx,fd['texture']); T=tex(tref); th,tw=T.shape[:2]
                    uv=fd.get('uv',default_uv(f,t,face)); u0,v0,u1,v1=uv
                    q=np.array(face_quad(f,t,face),float)
                    rot=fd.get('rotation',0)//90
                    qq=(q-8)@BR.T@V.T
                    span=max(np.ptp(qq[:,0]),np.ptp(qq[:,1]),1e-3)*scale
                    n=int(min(400,max(6,span*1.6)))
                    s_,t_=np.meshgrid(np.linspace(0.005,0.995,n),np.linspace(0.005,0.995,n))
                    P=(q[0][None,None,:]*((1-s_)*(1-t_))[...,None]+q[1][None,None,:]*(s_*(1-t_))[...,None]
                       +q[2][None,None,:]*(s_*t_)[...,None]+q[3][None,None,:]*((1-s_)*t_)[...,None])
                    ss,tt=s_,t_
                    for _ in range(rot%4): ss,tt=tt,1-ss
                    U=u0+(u1-u0)*ss; W=v0+(v1-v0)*tt
                    tu=np.clip((U/16*tw).astype(int),0,tw-1); tv=np.clip((W/16*th).astype(int),0,th-1)
                    col=T[tv,tu]
                    P=(P-org)@R.T+org
                    P=(P-8)@BR.T
                    Q=P@V.T
                    sx=(S/2+Q[...,0]*scale).astype(int); sy=(S/2-Q[...,1]*scale).astype(int); z=Q[...,2]
                    # нормаль для освещения
                    nrm=np.cross(q[1]-q[0],q[3]-q[0]); nrm=nrm/ (np.linalg.norm(nrm)+1e-9)
                    nrm=BR@(R@nrm); vn=V@nrm
                    if vn[2]>0.0001 and not fd.get('cull_back',False):
                        pass
                    # освещение как в MC по мировой нормали
                    wy=nrm[1]; wx=abs(nrm[0]); wz=abs(nrm[2])
                    shade=FACE_SHADE[face]
                    a=col[...,3]>10
                    sx=sx[a];sy=sy[a];z=z[a];c=col[a]
                    ok=(sx>=0)&(sx<S)&(sy>=0)&(sy<S); sx,sy,z,c=sx[ok],sy[ok],z[ok],c[ok]
                    # depth: ближе к зрителю — больше z (вид вдоль -z)
                    for k in range(len(z)):
                        pass
                    order=np.argsort(z)
                    sx,sy,z,c=sx[order],sy[order],z[order],c[order]
                    cur=zbuf[sy,sx]; m=z>=cur-1e-6
                    zbuf[sy[m],sx[m]]=z[m]; cc=c[m].copy(); cc[:,:3]*=shade; img[sy[m],sx[m]]=cc
    # произвольные текстурированные четырёхугольники (провод, штекеры): (4 точки, 4 uv 0..1, текстура[H,W,4], оттенок rgb, яркость)
    for (q,uvq,T,tint,shade) in quads:
        q=np.array(q,float); uvq=np.array(uvq,float); th,tw=T.shape[:2]
        qq=(q-8)@V.T
        span=max(np.ptp(qq[:,0]),np.ptp(qq[:,1]),1e-3)*scale
        n=int(min(600,max(4,span*2.0)))
        s_,t_=np.meshgrid(np.linspace(0.0,1.0,n),np.linspace(0.0,1.0,n))
        w=[(1-s_)*(1-t_),s_*(1-t_),s_*t_,(1-s_)*t_]
        Pp=sum(q[i][None,None,:]*w[i][...,None] for i in range(4))
        UV=sum(uvq[i][None,None,:]*w[i][...,None] for i in range(4))
        tu=np.clip((UV[...,0]*tw).astype(int),0,tw-1); tv=np.clip((UV[...,1]*th).astype(int),0,th-1)
        col=T[tv,tu].copy(); col[...,:3]*=np.array(tint,float)[None,None,:]/255.0*shade
        Q=(Pp-8)@V.T
        sx=(S/2+Q[...,0]*scale).astype(int); sy=(S/2-Q[...,1]*scale).astype(int); z=Q[...,2]
        a=col[...,3]>10; sx,sy,z,c=sx[a],sy[a],z[a],col[a]
        ok=(sx>=0)&(sx<S)&(sy>=0)&(sy<S); sx,sy,z,c=sx[ok],sy[ok],z[ok],c[ok]
        order=np.argsort(z); sx,sy,z,c=sx[order],sy[order],z[order],c[order]
        cur=zbuf[sy,sx]; m=z>=cur-1e-6
        zbuf[sy[m],sx[m]]=z[m]; img[sy[m],sx[m]]=c[m]
    out=Image.fromarray(np.clip(img,0,255).astype(np.uint8),'RGBA')
    return out
