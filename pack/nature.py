from lib import *
R=random.Random(7); N=np.random.default_rng(7)

# ── 색감: 따뜻한 풀밭, 진한 숲, 서늘한 눈밭
def colormap(corners,name):
    hot_dry,hot_wet,cold,mid=[hexc(c) for c in corners]
    a=np.zeros((256,256,3))
    for y in range(256):
        for x in range(256):
            t=1-x/255; r=min(1-y/255,t); w=r/max(t,1e-3)
            warm=mix(hot_dry,hot_wet,min(1,w*1.0)**0.75)
            # 평원 언저리(온도 0.8, 습도 0.4)는 따로 살림
            k=math.exp(-((t-.78)**2/.03+(w-.45)**2/.06))
            c=mix(cold,warm,min(1,t/0.85)**0.9); a[y,x]=mix(c,mid,k*.8)
    save(a,'colormap/'+name)
colormap(['#d9b95a','#69b545','#86bba0','#98c455'],'grass')
colormap(['#c2a83f','#559c36','#659f7c','#7aad3c'],'foliage')
colormap(['#c98a3c','#a8702f','#a07a58','#c4843a'],'dry_foliage')

# ── 잎
def leafsheet(size,density,rng,edge,shape):
    """겹겹이 쌓인 잎. 뒤는 어둡고 앞은 밝게. edge면 둥근 덤불 모양"""
    a=blank(size); n=int(size*size*density)
    g=noise(size,size,3 if not edge else 5,3 if not edge else 5,np.random.default_rng(rng.randrange(9999)))
    for i in range(n):
        t=i/n
        if edge:
            ang=rng.random()*math.tau; rr=(rng.random()**.55)*size*.47
            wob=1+.13*math.sin(ang*3+1)+.08*math.sin(ang*7+2)
            x=size/2+math.cos(ang)*rr*wob; y=size/2+math.sin(ang)*rr*wob
        else: x=rng.random()*size; y=rng.random()*size
        # 위쪽에서 빛
        light=(1-y/size)*.35 if edge else .16
        v=(112 if edge else 100)+62*t+light*(46 if edge else 20)+(g[min(size-1,int(max(y,0)))][min(size-1,int(max(x,0)))]-.4)*58+rng.uniform(-7,7)
        for dx,dy,s in shape[rng.randrange(len(shape))]:
            X=int(x+dx);Y=int(y+dy)
            if not edge: X%=size;Y%=size
            put(a,X,Y,[min(255,v+s)]*3)
    return a
broad=[[(0,0,18),(1,0,4),(0,1,2),(1,1,-26)],[(0,0,12),(1,0,16),(2,1,-22),(1,1,-4)],[(1,0,16),(0,1,6),(1,1,-4),(2,1,-26),(1,2,-30)]]
needle=[[(0,0,20),(1,1,0),(2,2,-24)],[(2,0,20),(1,1,0),(0,2,-24)],[(0,0,16),(0,1,-4),(0,2,-26)]]
small=[[(0,0,16),(1,0,-4),(0,1,-18)],[(0,0,14),(1,1,-16)],[(1,0,12),(0,1,-10),(1,1,-20)]]
def tint(a,ramp):
    r=[hexc(c) for c in ramp]; o=a.copy(); v=np.clip((a[...,0]-80)/175,0,.999)*(len(r)-1); i=v.astype(int); f=(v-i)[...,None]; R_=np.array(r+[r[-1]])
    o[...,:3]=R_[i]*(1-f)+R_[i+1]*f; return o
kinds={ # 모양, 색(없으면 마크가 칠함), 꽃
 'oak':(broad,None,None),'dark_oak':(broad,None,None),'jungle':(broad,None,None),'acacia':(small,None,None),'mangrove':(broad,None,None),
 'birch':(small,None,None),'spruce':(needle,None,None),
 'cherry':(small,['#b8578c','#e07fae','#f6a9c9','#ffd3e4','#fff0f6'],None),
 'azalea':(broad,['#3d5a26','#5b7d30','#7d9f3f','#a5c255'],None),
 'flowering_azalea':(broad,['#3d5a26','#5b7d30','#7d9f3f','#a5c255'],['#c44fc0','#ea86dd','#ffd0f5']),
 'pale_oak':(broad,['#6c7570','#8f9a93','#b4beb6','#dde4dc'],None),
 'orange_poplar':(small,['#a8481c','#d8702a','#f29a3c','#ffc765'],None),
 'red_poplar':(small,['#7d1f22','#b1322c','#dc5239','#f58a5a'],None),
 'yellow_poplar':(small,['#a87a14','#d6a321','#f3c83c','#ffe77c'],None)}
def blossoms(a,cols,n,rng,wrap):
    c=[hexc(k) for k in cols]; s=a.shape[0]
    for _ in range(n):
        x=rng.randrange(s);y=rng.randrange(s)
        for dx,dy,k in[(0,0,2),(1,0,1),(-1,0,1),(0,1,0),(0,-1,1)]:
            X,Y=x+dx,y+dy
            if wrap: X%=s;Y%=s
            if 0<=X<s and 0<=Y<s and (wrap or a[y,x,3]>0): put(a,X,Y,c[k])
for k,(shape,ramp,bl) in kinds.items():
    rng=random.Random(k)
    cube=leafsheet(16,1.15 if k!='spruce' else 1.0,rng,False,shape); bush=leafsheet(32,.52 if shape is not small else .7,rng,True,shape)
    # 속이 비치지 않게 안쪽은 어둡게 채움
    hole=cube[...,3]==0; cube[hole]=[96,96,96,255]
    if ramp: cube,bush=tint(cube,ramp),tint(bush,ramp)
    if bl: blossoms(cube,bl,5,rng,True); blossoms(bush,bl,16,rng,False)
    m={"texture":{"mipmap_strategy":"dark_cutout"}}
    save(cube,f'block/{k}_leaves',m); save(bush,f'block/{k}_leaves_bush',m)
    faces=lambda *f:{d:{"uv":[0,0,16,16],"texture":"#bush","tintindex":0} for d in f}
    vs=[]
    for i,(ang,off,sz) in enumerate(((45,0,19),(28,1.5,18.5),(-32,-1.5,19.5))):
        lo,hi=8-sz,8+sz; o=[8+off,8,8-off]
        js({"parent":"minecraft:block/block","textures":{"particle":"#all","all":f"minecraft:block/{k}_leaves","bush":f"minecraft:block/{k}_leaves_bush"},
          "elements":[{"from":[0,0,0],"to":[16,16,16],"faces":{d:{"uv":[0,0,16,16],"texture":"#all","tintindex":0,"cullface":d} for d in("down","up","north","south","west","east")}},
           {"from":[max(-16,lo),lo+off,8-off],"to":[min(32,hi),hi+off,8-off],"shade_direction_override":"up","rotation":{"origin":o,"axis":"y","angle":ang},"faces":faces("north","south")},
           {"from":[8+off,lo-off,max(-16,lo)],"to":[8+off,hi-off,min(32,hi)],"shade_direction_override":"up","rotation":{"origin":o,"axis":"y","angle":ang},"faces":faces("west","east")}]},f'models/block/{k}_leaves'+(f'_{i}' if i else ''))
        for y in(0,90,180,270): vs.append({"model":f"minecraft:block/{k}_leaves"+(f'_{i}' if i else ''),**({"y":y} if y else {})})
    js({"variants":{"":vs}},f'blockstates/{k}_leaves')

# ── 풀
def blades(n,rng,hmin,hmax,w=32,h=32,lean=.35,base=112,top=246):
    a=blank(w,h); bl=[]
    for i in range(n):
        x=w/2+rng.gauss(0,w*.24) if i%3 else rng.uniform(3,w-3); hh=rng.uniform(hmin,hmax)*(1-abs(x-w/2)/w*.55); bl.append((min(w-3,max(2,x)),hh,(x-w/2)/w*lean*1.6+rng.uniform(-lean,lean)*.55,rng.uniform(-16,16)))
    for x0,hh,l,dv in sorted(bl,key=lambda b:-b[1]):
        for j in range(int(hh)):
            t=j/hh; x=x0+l*hh*t**1.8; v=mix(base,top,t**.75)+dv
            put(a,x,h-1-j,[np.clip(v,60,255)]*3)
            if t<.62: put(a,x+1,h-1-j,[np.clip(v-26,55,255)]*3)
    return a
def flowers(rng,cols,n,ys):
    a=blank(16)
    for _ in range(n):
        x=rng.randint(2,13);y=rng.randint(*ys);c,cc=[hexc(k) for k in rng.choice(cols)]
        for dx,dy in((1,0),(-1,0),(0,1),(0,-1)): put(a,x+dx,y+dy,c)
        put(a,x,y,cc)
    return a
cut={"texture":{"mipmap_strategy":"strict_cutout"}}
def cross(tex,over=None,angles=(45,),ext=1.2):
    lo,hi=-ext,16+ext; el=[]
    for t,ti in((tex,True),(over,False)):
        if not t: continue
        key="#cross" if ti else "#over"
        f=lambda d:{"uv":[0,0,16,16],"texture":key,**({"tintindex":0} if ti else {})}
        e=0 if ti else .02
        el+=[{"from":[lo,0,8-e],"to":[hi,16,8+e],"rotation":{"origin":[8,8,8],"axis":"y","angle":45},"shade_direction_override":"up","faces":{"north":f(0),"south":f(0)}},
             {"from":[8-e,0,lo],"to":[8+e,16,hi],"rotation":{"origin":[8,8,8],"axis":"y","angle":45},"shade_direction_override":"up","faces":{"west":f(0),"east":f(0)}}]
    t={"particle":"#cross","cross":"minecraft:block/"+tex}
    if over: t["over"]="minecraft:block/"+over
    return {"ambientocclusion":False,"textures":t,"elements":el}
rng=random.Random(3)
W=[('#ffffff','#ffd95a'),('#fff4b0','#f2a62e'),('#d9c6ff','#fff2a8'),('#ffc4dc','#fff2a8')]
vs=[]
for i in range(4):
    nm='short_grass' if i==0 else f'short_grass_{i}'
    save(blades(20-i*2,rng,11+i%2*4,[25,31,20,28][i]),'block/'+nm); js(cross(nm),'models/block/'+nm); vs.append({"model":"minecraft:block/"+nm,"weight":5})
for i in range(3):
    save(flowers(rng,[W[0:1],W[1:2],W[2:4]][i],3,(4,9)),f'block/short_grass_flower_{i}',cut)
    js(cross('short_grass_%d'%(i+1),f'short_grass_flower_{i}'),f'models/block/short_grass_f{i}'); vs.append({"model":f"minecraft:block/short_grass_f{i}","weight":1})
js({"variants":{"":vs}},'blockstates/short_grass')
t=blades(22,rng,34,63,32,64,.17)
save(t[:32],'block/tall_grass_top'); save(t[32:],'block/tall_grass_bottom')
for h in('top','bottom'): js(cross('tall_grass_'+h),'models/block/tall_grass_'+h)
def fern(h,size_h):
    a=np.zeros((size_h,16,4))
    for fx,lean,hh in((8,0,h),(5,-.45,h*.75),(11,.45,h*.75)):
        for j in range(int(hh)):
            t=j/hh; x=fx+lean*8*t*t; y=size_h-1-j; w=int(round((1-t)*3.4)) if t>.12 else 0; v=80+150*t
            put(a,x,y,[v]*3)
            if j%2==0:
                for k in range(1,w+1): put(a,x-k,y+(k//2)*-1,[v+12-k*4]*3); put(a,x+k,y+(k//2)*-1,[v-10-k*4]*3)
    return a
save(fern(14,16),'block/fern'); js(cross('fern'),'models/block/fern')
f=fern(27,32); save(f[:16],'block/large_fern_top'); save(f[16:],'block/large_fern_bottom')
for h in('top','bottom'): js(cross('large_fern_'+h),'models/block/large_fern_'+h)

# ── 풀 블록
for i in range(3):
    n=noise(16,16,4,4,N)*.5+noise(16,16,8,8,N)*.3+N.random((16,16))*.35
    v=150+n*62; a=blank(16); a[...,:3]=v[...,None]; a[...,3]=255
    for _ in range(16):
        x=R.randrange(16);y=R.randrange(16);a[y,x,:3]=228;a[(y+1)%16,x,:3]=205;a[(y+2)%16,x,:3]=140
    nm='grass_block_top' if i==0 else f'grass_block_top_{i}'; save(a,'block/'+nm)
    if i: js({"parent":"minecraft:block/grass_block","textures":{"top":"minecraft:block/"+nm}},f'models/block/grass_block_{i}')
o=blank(16)
for x in range(16):
    h=[5,3,6,4,7,3,5,8,4,6,3,5,7,4,6,3][x]
    for y in range(h): put(o,x,y,[208-y*15+R.randint(-10,10)]*3)
save(o,'block/grass_block_side_overlay')
js({"variants":{"snowy=false":[{"model":"minecraft:block/grass_block"+s,"y":y} for s in('','_1','_2') for y in(0,90,180,270)],"snowy=true":{"model":"minecraft:block/grass_block_snow"}}},'blockstates/grass_block')

# ── 꽃: 한 송이가 아니라 무더기로
G=[hexc(c) for c in('#2f6b2a','#4a8f36','#74b84a')]
def bloom(a,x,y,kind,c):
    P=lambda dx,dy,k,al=255:put(a,x+dx,y+dy,c[k],al)
    if kind=='star':
        for d in((1,0),(-1,0),(0,-1)):P(*d,1)
        P(0,1,0);P(0,0,3)
    if kind=='daisy':
        for dx in(-1,0,1):
            for dy in(-1,0,1):P(dx,dy,2 if dy<0 else 1)
        P(-2,0,1);P(2,0,0);P(0,-2,2);P(0,2,0);P(0,0,3)
    if kind=='cup':
        for dx in(-1,0,1):P(dx,0,1);P(dx,1,0)
        P(-1,-1,2);P(1,-1,1);P(0,-1,3);P(0,2,0)
    if kind=='poppy':
        for dx in(-2,-1,0,1,2):P(dx,0,1)
        for dx in(-1,0,1):P(dx,-1,2);P(dx,1,0)
        P(0,0,3);P(-1,-1,2);P(1,0,0)
    if kind=='ball':
        for dx in range(-2,3):
            for dy in range(-2,3):
                if dx*dx+dy*dy<6:P(dx,dy,2 if dx+dy<-1 else 0 if dx+dy>1 else 1)
        P(-1,-1,3)
    if kind=='bell':
        P(0,0,2);P(1,0,1);P(0,1,1);P(1,1,0)
def clump(kind,c,spots,leaf=True):
    a=blank(16); c=[hexc(k) for k in c]
    for x,y in spots:
        for j in range(y+1,16):
            put(a,x+(0 if j>11 else 0),j,G[1 if j<12 else 0])
        if leaf:
            put(a,x-1,13,G[1]);put(a,x-2,12,G[2]);put(a,x+1,12,G[1]);put(a,x+2,11,G[2]);put(a,x+1,14,G[0])
    for x,y in spots: bloom(a,x,y,kind,c)
    return a
T=[(4,5),(8,3),(12,6)]
fl={'dandelion':('daisy',['#d98a12','#f6bb22','#ffe15a','#fff3a6'],[(4,8),(9,5),(12,10)]),
 'poppy':('poppy',['#8e1420','#d4252c','#ff5a4a','#2a0f14'],[(4,6),(10,4),(12,10)]),
 'blue_orchid':('star',['#1673b8','#2fa6e8','#8fdcff','#fffbe0'],[(5,4),(8,7),(11,3),(4,9),(12,8)]),
 'allium':('ball',['#7d3fa8','#b066d8','#d79cf2','#f6e0ff'],[(5,4),(11,7)]),
 'azure_bluet':('star',['#c9d6e6','#eef4fb','#ffffff','#ffd84f'],[(3,7),(6,4),(9,8),(12,5),(13,10)]),
 'red_tulip':('cup',['#9c1626','#dd2c36','#ff6f61','#ff9c86'],T),'orange_tulip':('cup',['#b9510f','#ee7f1f','#ffb04f','#ffd38a'],T),
 'white_tulip':('cup',['#b9c4cf','#e9eff3','#ffffff','#ffffff'],T),'pink_tulip':('cup',['#c2608f','#ee93bb','#ffc4da','#ffe4ef'],T),
 'oxeye_daisy':('daisy',['#c3ccd4','#eef2f5','#ffffff','#f7c12c'],[(4,6),(11,4),(10,11)]),
 'cornflower':('star',['#233fae','#3f68e6','#86a6ff','#1f2c78'],[(3,6),(7,3),(11,5),(13,9),(6,9)]),
 'lily_of_the_valley':('bell',['#bcd0c6','#eaf5ee','#ffffff','#ffffff'],[(4,4),(6,6),(9,3),(11,5),(12,8),(3,8)])}
for k,(kind,c,s) in fl.items(): save(clump(kind,c,s),'block/'+k,cut)

# ── 물: 햇빛이 일렁이는 잔물결
def water(w,h,frames,flow):
    out=[]; ys,xs=np.mgrid[0:h,0:w]; 
    waves=[(1,0,1),(0,1,-1),(1,1,1),(-1,2,1),(2,-1,-1),(2,1,2),(-2,1,1),(1,-3,2)]; ph=[R.random()*math.tau for _ in waves]
    for f in range(frames):
        s=np.zeros((h,w)); 
        for (kx,ky,s_),p in zip(waves,ph): s+=np.sin(math.tau*(kx*xs/w+ky*ys/h+(s_*f/frames if not flow else -abs(ky)*f/frames*2))+p)
        c=1-np.abs(s)/3.2; c=np.clip(c,0,1)**5
        a=np.zeros((h,w,4)); a[...,:3]=(168+c*87)[...,None]; a[...,3]=122+c*70; out.append(a)
    return np.vstack(out)
save(water(16,16,32,False),'block/water_still',{"animation":{"frametime":3,"interpolate":True}})
save(water(32,32,32,True),'block/water_flow',{"animation":{"frametime":2}})

# ── 하늘
def soft(a): return a+N.random(a.shape[:2])[...,None]-.5
S=256; ys,xs=np.mgrid[0:S,0:S]; dx=(xs-S/2+.5)/(S/2);dy=(ys-S/2+.5)/(S/2); r=np.hypot(dx,dy); an=np.arctan2(dy,dx)
fade=np.clip(1-r,0,1)
halo=fade**2.6*.62; ray=(np.cos(an*6)**24*.5+np.cos(an*6+math.pi/2)**24*.22+np.cos(an*3+.5)**40*.2)*fade**2.2*np.clip(r*5,0,1)
ring=np.exp(-((r-.52)/.05)**2)*.05
core=np.clip((.2-r)/.02,0,1); glow=np.exp(-(r/.23)**2)*.75
sun=(halo[...,None]*hexc('#ff9a4a')+ray[...,None]*hexc('#ffd59a')+ring[...,None]*hexc('#ffb27a')+glow[...,None]*hexc('#ffcf7a'))
sun=np.maximum(sun*(1-core[...,None]),0)+core[...,None]*mix(hexc('#fffdf0'),hexc('#ffe9a8'),np.clip(r/.2,0,1)[...,None])
save(soft(sun),'environment/celestial/sun')
S=128; ys,xs=np.mgrid[0:S,0:S]; dx=(xs-S/2+.5)/(S/2);dy=(ys-S/2+.5)/(S/2); r=np.hypot(dx,dy); Rm=.40
z=np.sqrt(np.clip(1-(r/Rm)**2,0,1)); surf=.82+.18*noise(S,S,14,14,N)-.26*np.clip(noise(S,S,7,7,N)*1.6-.65,0,1)
for _ in range(26):
    cx,cy=R.uniform(-.34,.34),R.uniform(-.34,.34);cr=R.uniform(.015,.06);d=np.hypot(dx-cx,dy-cy)/cr
    surf-=.13*(d<.85); surf+=.12*np.exp(-((d-1)/.18)**2)
disc=np.clip((Rm-r)/.018,0,1)
for name,ph in dict(full_moon=0,waning_gibbous=1,third_quarter=2,waning_crescent=3,new_moon=4,waxing_crescent=5,first_quarter=6,waxing_gibbous=7).items():
    th=ph*math.pi/4; lx,lz=-math.sin(th),math.cos(th); lit=np.clip((dx/Rm*lx+z*lz)*3.2+.15,0,1)
    if ph==0: lit=np.ones_like(lit)
    frac=(1+math.cos(th))/2
    m=(disc*surf*(lit*.97+.05))[...,None]*hexc('#f4f1ff'); g=(np.clip(1-r,0,1)**2.4*.5*frac*(1-disc))[...,None]*hexc('#9db8ff')
    save(soft(m+g)*(np.clip(1-r,0,1)>0)[...,None],'environment/celestial/moon/'+name)
c=noise(256,256,14,14,N)*.62+noise(256,256,34,34,N)*.28+noise(256,256,80,80,N)*.14
a=np.zeros((256,256,4)); a[c>np.quantile(c,.70)]=255; save(a,'environment/clouds')
a=np.zeros((256,64,4))
for _ in range(46):
    x=R.randrange(64);y=R.randrange(256);l=R.randint(14,38);k=R.uniform(.35,1)
    for j in range(l): a[(y+j)%256,x]=[190,215,245,150*k*(j/l)]
save(a,'environment/rain')
a=np.zeros((256,64,4))
for _ in range(120):
    x=R.randrange(64);y=R.randrange(256);k=R.uniform(.5,1);big=R.random()<.3
    for ddx,ddy,q in[(0,0,1)]+([(1,0,.6),(-1,0,.6),(0,1,.6),(0,-1,.6)] if big else []): a[(y+ddy)%256,(x+ddx)%64]=[255,255,255,240*k*q]
save(a,'environment/snow')
# ── 반딧불이
ys,xs=np.mgrid[0:16,0:16]; d=np.hypot(xs-7.5,ys-7.5)/8; a=blank(16); a[...,:3]=mix(hexc('#c9ff5a'),hexc('#fffde0'),np.clip(1-d*2.2,0,1)[...,None]); a[...,3]=np.clip(1-d,0,1)**1.6*255
save(a,'particle/firefly')
