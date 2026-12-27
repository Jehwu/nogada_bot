from lib import *
S=32; ys,xs=np.mgrid[0:S,0:S].astype(float); q=math.sqrt(.5)
U=((xs-1.5)+(30.5-ys))*q; V=((xs-1.5)-(30.5-ys))*q   # U: 손잡이→끝, V: 왼쪽 위(-)→오른쪽 아래(+)
# 외곽, 어둠, 중간, 밝음, 빛, 포인트
M={'wooden':['#2e1d10','#6b4524','#94652f','#bd8a47','#e0b672','#6fbf4a'],
 'stone':['#24262b','#565a63','#7e838d','#a5abb4','#d0d5da','#7fd1c4'],
 'copper':['#3d1a12','#a24a2c','#cf6d43','#ee9667','#ffc9a0','#4fd3ae'],
 'iron':['#23272f','#7a8593','#aab5c1','#d6dee6','#ffffff','#5aa7ff'],
 'golden':['#4f2a08','#c07a14','#f0b322','#ffdc5c','#fff8c8','#ff3d5a'],
 'diamond':['#0b2e3f','#1787a0','#35c4d0','#83f0ea','#eaffff','#b18cff'],
 'netherite':['#120d12','#2c2429','#443a40','#66585e','#9a858a','#ff7a26']}
M={k:[hexc(c) for c in v] for k,v in M.items()}
WOOD=[hexc(c) for c in('#23150c','#4c2f19','#6f4725','#94653a','#b88a55')]
LEATH=[hexc(c) for c in('#1c1216','#3c2530','#5e3844','#83525c','#a87478')]
class Art:
    def __init__(s,size=S): s.a=np.zeros((S,S,4))
    def fill(s,m,c):
        m=np.asarray(m,bool); c=np.asarray(c,float)
        s.a[m,:3]=c[m] if c.ndim==3 else c; s.a[m,3]=255
    def ramp(s,m,v,r):
        """v 0..1 → 색 단계"""
        r=np.array(r); i=np.clip((np.asarray(v)*len(r)).astype(int),0,len(r)-1); s.fill(m,r[i])
    def outline(s,c):
        m=s.a[...,3]>0; n=np.zeros_like(m); n[1:]|=m[:-1];n[:-1]|=m[1:];n[:,1:]|=m[:,:-1];n[:,:-1]|=m[:,1:]
        s.fill(n&~m,c)
        # 본체에서 떨어진 점 지우기
        m=s.a[...,3]>0; seen=np.zeros_like(m); seen[np.unravel_index(np.argmax(m*(1-abs(U-20)/60-abs(V)/60)),m.shape)]=1
        for _ in range(130):
            k=seen.copy()
            for ax,d in((0,1),(0,-1),(1,1),(1,-1)): k|=np.roll(seen,d,ax)
            seen=k&m
        s.a[~seen]=0
        # 끝에 삐져나온 외곽선 한 칸 정리
        m=s.a[...,3]>0; nb=sum(np.roll(m,d,ax).astype(int) for ax,d in((0,1),(0,-1),(1,1),(1,-1))); s.a[m&(nb<=1)]=0
def grip(s,u0,u1,mat,w=1.05):
    m=(U>=u0)&(U<=u1)&(abs(V)<=w); band=(np.floor(U/1.45)%2)*.3
    s.ramp(m,.62-V*.28-band+.08,mat)
def orb(s,u,v,r,ram):
    d=np.hypot(U-u,V-v); s.ramp(d<=r,.55-(V-v)/r*.3-((U-u)/r)*-.12,ram)
def blade(s,m,w,p,ridge=.55):
    """양쪽 날: 왼쪽 위가 빛을 받음"""
    e=np.where(w>0,V/np.maximum(w,.01),0)
    v=np.where(V<-ridge,.72+.24*(-e),np.where(V>ridge,.44-.26*e,.2))
    s.ramp(m,v,[p[1],p[1],p[2],p[3],p[4]])
def sword(k):
    p=M[k]; s=Art(); f=[p[1],p[2],p[3],p[4]]; L=40.2
    t=np.clip((U-13)/(L-13),0,1)
    if k=='wooden':
        w=np.where(t<.82,1.9+1.0*np.sin(t*math.pi*.9),(1-t)/.18*2.45); blade(s,(U>12)&(U<L-3)&(abs(V)<=w),w,p,.45)
        guard=(abs(U-11.8+abs(V)*.12)<1.1)&(abs(V)<5); s.ramp(guard,.6-V*.05,f); grip(s,2.6,11,WOOD); orb(s,2.2,0,1.7,f)
        for u,v in((14.5,-1.4),(16,1.2),(19,-1.8),(9,-4.2),(14,4.4),(22,1.6)): s.fill(np.hypot(U-u,V-v)<.85,p[5])
    if k=='stone':
        jag=np.where((np.floor(U/2.1)%3)==0,-.8,.35); w=np.where(t<.85,2.7+jag,(1-t)/.15*2.7); blade(s,(U>12)&(U<L-1.5)&(abs(V)<=w),w,p,.4)
        s.fill((abs(V-np.sin(U*.9)*.8)<.42)&(U>17)&(U<33),p[1]); guard=(abs(U-11.6)<1.7)&(abs(V)<4.6); s.ramp(guard,.6-V*.09,f)
        grip(s,2.6,10.4,LEATH); orb(s,2.3,0,2,f); s.fill(np.hypot(U-11.6,V)<1.1,p[5])
    if k=='copper':
        bend=np.sin(t*math.pi)*-1.8; V0=V-bend; w=np.where(t<.7,2.1+t*1.6,(1-t)/.3*3.2)
        m=(U>12)&(U<L)&(V0<=w*.8)&(V0>=-w); s.ramp(m,np.where(V0<-w+1.0,.95,np.where(V0<.2,.66,.42-.1*V0/np.maximum(w,.1))),[p[1],p[2],p[3],p[4]])
        for u in(18,23,28): s.fill(np.hypot(U-u,V-(bend+.9))<.8,p[5])
        guard=(abs(U-11.6-V*.22)<1.15)&(abs(V)<5.2); s.ramp(guard,.62-V*.06,f); grip(s,2.6,10.4,LEATH); orb(s,2.2,0,1.9,[p[5]*.6,p[5]*.8,p[5],mix(p[5],hexc('#ffffff'),.6)])
    if k=='iron':
        w=np.where(t<.86,2.35-.35*t,(1-t)/.14*2.0); blade(s,(U>12)&(U<L+.4)&(abs(V)<=w),w,p,.5)
        guard=(abs(U-11.6-(abs(V)/6.5)**2*1.8)<1.05)&(abs(V)<6.6); s.ramp(guard,.66-V*.06,f); orb(s,13.0,-6.0,1.2,f);orb(s,13.0,6.0,1.2,f)
        grip(s,3.4,10.4,LEATH); orb(s,2.4,0,2,f); s.fill(np.hypot(U-11.7,V)<1.0,p[5]); s.fill(np.hypot(U-12.2,V+.5)<.5,p[4])
    if k=='golden':
        w=np.where(t<.84,2.0+.75*np.sin(U*.95),(1-t)/.16*2.2); blade(s,(U>12)&(U<L)&(abs(V)<=w),w,p,.5)
        wing=(U>10.4+(abs(V)*.42))&(U<12.6+abs(V)*.62)&(abs(V)<7.6); s.ramp(wing,.72-V*.05-(np.floor(abs(V))%2)*.22,f)
        grip(s,3.4,10.4,[hexc(c) for c in('#4a0f22','#7c1a33','#a92a46','#d4536a')]); orb(s,2.4,0,2.1,f)
        orb(s,12.2,0,1.75,[p[5]*.45,p[5]*.75,p[5],hexc('#ffc6cf')])
    if k=='diamond':
        w=np.where(t<.62,2.0+t*1.7,(1-t)/.38*3.05); m=(U>12)&(U<L+.6)&(abs(V)<=w); facet=((np.floor((U+V*1.3)/4.4)+np.floor((U-V*1.3)/4.4))%2)*.17
        s.ramp(m,np.where(V<0,.80,.42)-facet+np.where(abs(V)>w-.95,.22,0),[p[1],p[2],p[3],p[3],p[4]]); s.fill((abs(V)<.5)&(U>14.5)&(U<33),p[4])
        guard=(U>9.9+abs(V)*.3)&(U<12.4+abs(V)*.75)&(abs(V)<6.6); s.ramp(guard,.66-V*.06,f)
        for sg in(-1,1): s.fill(np.hypot(U-15.4,V-sg*6)<1.0,p[4])
        grip(s,3.4,10.0,[hexc(c) for c in('#1b1838','#2f2a63','#4a4391','#6f67bd')]); orb(s,2.4,0,2,f); orb(s,11.6,0,1.7,[p[5]*.5,p[5]*.78,p[5],hexc('#f2e9ff')])
    if k=='netherite':
        notch=np.where((V>0)&((np.floor(U/3.3)%2)==0),-.9,0); w=np.where(t<.76,3.0+notch,(1-t)/.24*3.0); w=np.where(t<.06,2.2,w)
        m=(U>12)&(U<L+.6)&(V<=w)&(V>=-np.where(t<.76,3.0,(1-t)/.24*3.0)); s.ramp(m,np.where(V<-1.9,.92,np.where(V<-.6,.62,np.where(V<.8,.2,.42))),[p[1],p[2],p[3],p[4]])
        guard=(U>9.8+abs(V)*-.05)&(U<12.6-abs(V)*.42+(abs(V)>4.4)*3.4)&(abs(V)<6.9); s.ramp(guard,.7-V*.06,f)
        grip(s,3.4,10.0,[hexc(c) for c in('#160b0b','#331616','#552222','#7c3330')]); s.fill((abs(U-2.6)+abs(V)<2.5),p[2]); s.fill((abs(U-2.8)+abs(V+.4)<1.2),p[4])
    s.outline(p[0]); return s
def ember(a,frames=12):
    p=M['netherite'][5]; out=[]
    crack=(abs(V-np.sin(U*1.15)*.75)<.6)&(U>14.5)&(U<36)&(a[...,3]>0); gem=np.hypot(U-11.4,V)<1.3; spur=(abs(abs(V)-6)<.8)&(U>12.4)&(a[...,3]>0)
    for f in range(frames):
        b=a.copy(); th=math.tau*f/frames; k=(.62+.38*np.sin(U*.45-th))
        for m in(crack,gem): b[m,:3]=(mix(hexc('#8e1d0c'),p,np.clip(k*1.5,0,1)[...,None])+np.clip(k-.72,0,1)[...,None]*np.array([0,330,300]))[m]
        b[spur,:3]=mix(hexc('#5a140c'),p,.5+.4*math.sin(th)); out.append(b)
    return np.vstack(out)
def shine(a,frames=14,c='#ffffff',gem=None):
    """빛줄기가 날을 타고 지나감"""
    out=[]; m=a[...,3]>0; dark=a[...,:3].sum(-1)<190
    for f in range(frames):
        b=a.copy(); pos=10+f*(44/(frames-1)); k=np.exp(-((U+V*.5-pos)/1.7)**2)*(U>12.8)*m*~dark
        if f in(0,frames-1):k=k*0
        b[...,:3]=mix(a[...,:3],hexc(c),(k*.85)[...,None]); out.append(b)
    return np.vstack(out)
def head(s,m,v,p): s.ramp(m,v,[p[1],p[2],p[3],p[4]])
def haft(s,k,u1):
    p=M[k]; grip(s,2.4,u1,WOOD if k in('wooden','stone','copper','iron') else [hexc(c) for c in({'golden':('#3a1a10','#6b2f1c','#92482a','#bd6d42'),'diamond':('#1b1838','#2f2a63','#4a4391','#6f67bd'),'netherite':('#160b0b','#331616','#552222','#7c3330')}[k])],1.0)
    if k!='wooden': s.ramp((U<4.2)&(U>1.4)&(abs(V)<1.6),.6-V*.2,p[1:5]); s.ramp((abs(U-u1+3)<.9)&(abs(V)<1.5),.6-V*.2,p[1:5])
def pickaxe(k):
    p=M[k]; s=Art(); haft(s,k,31); c=32.6-(V/13.2)**2*9.5; th=np.clip(2.75*(1-(abs(V)/14)**1.6),0,3)
    m=(abs(U-c)<=th)&(abs(V)<12.6); head(s,m,.55+(U-c)*.17-(V>0)*.16,p); s.ramp((abs(U-31.6)<2.9)&(abs(V)<2.1),.68-V*.16,p[1:5])
    if k!='wooden': s.fill(np.hypot(U-31.8,V)<1.05,p[5])
    s.outline(p[0]); return s
def axe(k):
    p=M[k]; s=Art(); haft(s,k,35.5); W=-V
    e=9.2-((U-29)/8.6)**2*3.2; half=2.6+np.clip(W,0,12)*.62
    m=(W>.4)&(W<e)&(abs(U-29.2)<half); head(s,m,np.where(W>e-1.5,.97,.62-(29-U)*.035-(W<2.4)*.2),p)
    m2=(V>.6)&(V<4.6)&(abs(U-29.2)<2.6-V*.42); head(s,m2,.34*np.ones_like(U),p); s.ramp((abs(U-29.2)<2.8)&(abs(V)<1.9),.6-V*.16,p[1:5])
    if k!='wooden': s.fill(np.hypot(U-29.2,V)<1.05,p[5])
    s.outline(p[0]); return s
def shovel(k):
    p=M[k]; s=Art(); haft(s,k,27); t=(U-26)/12.6; w=np.where(t<.25,2.4+t*8,np.sqrt(np.clip(1-((t-.25)/.76)**2,0,1))*4.4)
    m=(t>0)&(t<1.02)&(abs(V)<w); head(s,m,np.where(abs(V)<.6,.25,np.where(V<0,.8,.5))+np.where(t>.85,.2,0),p); s.outline(p[0]); return s
def hoe(k):
    p=M[k]; s=Art(); haft(s,k,34.5); W=-V; c=33.6-np.clip(W-3,0,20)**1.45*.30
    m=(W>-2.6)&(W<10.6)&(abs(U-c)<2.05-np.clip(W-6,0,9)*.2); head(s,m,.55+(U-c)*.2,p); s.outline(p[0]); return s
def spear(k,long):
    p=M[k]; s=Art(); L=41 if long else 40; h=30 if long else 27
    m=(U>1)&(U<h)&(abs(V)<(.75 if long else 1)); s.ramp(m,.6-V*.3-(np.floor(U/2.2)%2)*.12,WOOD)
    t=np.clip((U-h)/(L-h),0,1); w=np.where(t<.3,1.1+t*7.5,(1-t)/.7*3.3); blade(s,(U>=h)&(U<L)&(abs(V)<=w),w,p,.45)
    s.ramp((abs(U-h+.6)<1.3)&(abs(V)<2),.6-V*.2,p[1:5]); 
    for sg in(-1,1): s.fill((abs(U-(h-3.4))<2.3)&(abs(V-sg*(1.8+(h-1.2-U)*.25))<.75),p[5])
    s.outline(p[0]); return s
for k in M:
    a=sword(k).a
    if k=='netherite': save(ember(a),f'item/{k}_sword',{"animation":{"frametime":3,"interpolate":True}})
    elif k in('diamond','golden','iron'): save(shine(a),f'item/{k}_sword',{"animation":{"frametime":1,"frames":[{"index":0,"time":{'diamond':50,'golden':64,'iron':90}[k]}]+list(range(1,14))}})
    else: save(a,f'item/{k}_sword')
    for n,f in(('pickaxe',pickaxe),('axe',axe),('shovel',shovel),('hoe',hoe)): save(f(k).a,f'item/{k}_{n}')
    save(spear(k,0).a,f'item/{k}_spear'); save(spear(k,1).a,f'item/{k}_spear_in_hand')
    js({"parent":"minecraft:item/wild_sword","textures":{"layer0":f"minecraft:item/{k}_sword"}},f'models/item/{k}_sword')
# 칼은 손에 들면 더 크고 길게
js({"parent":"minecraft:item/handheld","display":{
 "thirdperson_righthand":{"rotation":[0,-90,55],"translation":[0,6.0,1.4],"scale":[1.18,1.18,1.0]},"thirdperson_lefthand":{"rotation":[0,90,-55],"translation":[0,6.0,1.4],"scale":[1.18,1.18,1.0]},
 "firstperson_righthand":{"rotation":[0,-90,25],"translation":[-0.5,3.4,0.2],"scale":[.62,.62,.62]},"firstperson_lefthand":{"rotation":[0,90,-25],"translation":[-0.5,3.4,0.2],"scale":[.62,.62,.62]}}},'models/item/wild_sword')
# 활
def bow(pull):
    s=Art(); g=M['golden']; tipv=1.4+pull*2.6; u0,u1=4.2+pull*1.6,37.0-pull*1.6; um=20.6; hw=(u1-u0)/2; x=(U-um)/hw
    c=tipv-(1-np.abs(x)**2.1)*(9.2+pull*2.2); c=c-np.exp(-((abs(x)-1)/.09)**2)*-1.1
    th=1.65-.75*abs(x); m=(abs(V-c)<=th)&(abs(x)<=1.02); s.ramp(m,.62-(V-c)*.25,WOOD[1:]+[hexc('#dcb27a')])
    for sg in(-1,1): s.fill(m&(abs(x-sg*.55)<.05),g[3]); s.fill(m&(abs(x-sg*.97)<.07),g[3])
    s.ramp((abs(x)<.17)&(abs(V-c)<2.1),.62-(V-c)*.2,LEATH[1:]); 
    for sg in(-1,1): s.fill(np.hypot(U-um-sg*4.6,V-c)<1.0,hexc('#6fd05a'))
    s.outline(WOOD[0])
    mid=tipv+[0,3.2,6.4,9.4][pull]*1.0; st=tipv+(mid-tipv)*(1-abs(x)); s.fill((abs(V-st)<.55)&(abs(x)<.97)&(s.a[...,3]==0),hexc('#f4ecd8'))
    if pull:
        tip=mid-19.5; ar=(abs(U-um)<.62)&(V<mid)&(V>tip); s.fill(ar,hexc('#e8c98a')); hd=(V<tip+3.4)&(V>tip-1.2)&(abs(U-um)<(V-tip+1.2)*.62); s.fill(hd,hexc('#dff3ff')); s.fill(hd&(U>um),hexc('#8fb0c4'))
        s.fill((V>mid-3.4)&(V<mid-.4)&(abs(abs(U-um)-1.2)<.6),hexc('#ff6f61'))
    return s.a
for i,n in enumerate(('bow','bow_pulling_0','bow_pulling_1','bow_pulling_2')): save(bow(i),'item/'+n)
# 철퇴
s=Art(); grip(s,2.2,24,LEATH,1.2); g=M['golden'];n_=M['iron']; orb(s,2.4,0,2.1,g[1:5])
d=np.hypot(U-29.5,V); an=np.arctan2(V,U-29.5); spike=(d<8.6-3.0*np.abs(np.sin(an*4))**.6); s.ramp(spike,.58-V*.05+(np.abs(np.sin(an*4))<.35)*.16,[hexc(c) for c in('#3b4256','#59627a','#8088a0','#adb5c9')])
orb(s,29.5,0,3.6,g[1:5]); orb(s,29.5,0,1.9,[hexc(c) for c in('#1a6b8f','#2fa8d8','#7fe0ff','#efffff')]); s.ramp((abs(U-22.5)<1.2)&(abs(V)<2.4),.6-V*.15,g[1:5]); s.outline(hexc('#191c28')); save(s.a,'item/mace'); js({"parent":"minecraft:item/wild_sword","textures":{"layer0":"minecraft:item/mace"},"display":{"firstperson_righthand":{"rotation":[0,-90,25],"translation":[-0.5,5.8,0.2],"scale":[.62,.62,.62]},"firstperson_lefthand":{"rotation":[0,90,-25],"translation":[-0.5,5.8,0.2],"scale":[.62,.62,.62]}}},'models/item/mace')
# 휩쓸기 자국: 초승달 빛
ys2,xs2=np.mgrid[0:64,0:64]; X=(xs2-31.5)/32;Y=(ys2-31.5)/32
for f in range(8):
    t=f/7; r=np.hypot(X,Y*1.9+.35); an=np.arctan2(Y*1.9+.35,X); prog=np.clip((an/math.pi),0,1); front=1-min(1,t*1.5); 
    band=np.exp(-((r-.80)/(.055+.09*np.sin(np.clip(prog,0,1)*math.pi)))**2)*(an>0); tail=np.clip((prog-front+.05)*5,0,1)*np.clip(1-(prog-front)*(1.0+t*1.4),0,1)
    k=band*tail*(1-max(0,t-.55)/.5); a=np.zeros((64,64,4)); a[...,:3]=mix(hexc('#9fd8ff'),hexc('#ffffff'),np.clip(k*1.4,0,1)[...,None]); a[...,3]=np.clip(k*1.25,0,1)*255; save(a,f'particle/sweep_{f}')
