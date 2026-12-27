from lib import *
import re
R=random.Random(11)
C=lambda s:hexc(s)
OUT,W0,W1,W2,W3,W4=[C(c) for c in('#1f120a','#3b2414','#5a391f','#7c522d','#a2723f','#c9995c')]
P0,P1,P2,P3=[C(c) for c in('#c2a673','#dcc692','#ead9ae','#f7ecd0')]
G0,G1,G2,G3=[C(c) for c in('#7a4c12','#c98f27','#f2c64a','#fff0a8')]
L0,L1,L2=[C(c) for c in('#2c5a22','#4c8f33','#83c14c')]
S0,S1,S2=[C(c) for c in('#8a6a3e','#a88655','#bd9d6b')]
def rect(a,x,y,w,h,c,al=255): a[y:y+h,x:x+w,:3]=c; a[y:y+h,x:x+w,3]=al
def grain(a,x,y,w,h,base,rng,al=255,amp=7):
    for j in range(h):
        o=rng.uniform(-amp,amp)
        for i in range(w):
            if rng.random()<.12:o=rng.uniform(-amp,amp)
            put(a,x+i,y+j,np.clip(base+o,0,255),al)
def leaf(a,x,y,fx=1,fy=1):
    for dx,dy,c in((0,0,L0),(1,0,L1),(2,0,L1),(0,1,L1),(1,1,L2),(2,1,L0),(0,2,L0),(1,2,L0)): put(a,x+dx*fx,y+dy*fy,c)
def frame(a,x,y,w,h,rng):
    """나무 테두리 3칸 + 양피지"""
    rect(a,x,y,w,h,OUT)
    grain(a,x+1,y+1,w-2,h-2,W2,rng); rect(a,x+1,y+1,w-2,1,W4); rect(a,x+1,y+1,1,h-2,W3); rect(a,x+1,y+h-2,w-2,1,W1); rect(a,x+w-2,y+1,1,h-2,W1)
    rect(a,x+4,y+4,w-8,h-8,W0); 
    for j in range(h-10):
        for i in range(w-10):
            e=min(i,j,w-11-i,h-11-j); put(a,x+5+i,y+5+j,mix(P1,P2,min(1,e/5))+rng.uniform(-2.2,2.2))
    for cx,cy,fx,fy in((x,y,1,1),(x+w-1,y,-1,1),(x,y+h-1,1,-1),(x+w-1,y+h-1,-1,-1)):
        a[cy,cx]=0
        for dx,dy,c in((1,1,G3),(2,1,G2),(1,2,G2),(3,1,G1),(1,3,G1),(2,2,G1),(4,1,G0),(1,4,G0),(2,3,G0),(3,2,G0),(3,3,OUT)): put(a,cx+dx*fx,cy+dy*fy,c)
def slot(a,x,y,s=18):
    """x,y 는 테두리 왼쪽 위"""
    rect(a,x,y,s,s,S1); rect(a,x,y,s,1,S0-22); rect(a,x,y,1,s,S0-22); rect(a,x,y+s-1,s,1,P3); rect(a,x+s-1,y,1,s,P3); rect(a,x+1,y+1,s-2,1,S0); rect(a,x+1,y+1,1,s-2,S0)
    put(a,x+s-1,y,S2); put(a,x,y+s-1,S2)
def grid(a,x,y,c,r):
    for j in range(r):
        for i in range(c): slot(a,x+i*18-1,y+j*18-1)
def inv(a,y): 
    for i in range(162): put(a,7+i,y-14,P0)if 0 else None
    grid(a,8,y,9,3); grid(a,8,y+58,9,1)
def arrow(a,x,y,cs,w=22,h=15,upto=99):
    for i in range(w):
        for j in range(h):
            m=h//2; on=(i<w-8 and abs(j-m)<=1) or (i>=w-8 and abs(j-m)<=w-1-i)
            if on and i<upto: put(a,x+i,y+j,cs[0] if j<m else cs[1])
def flame(a,x,y,cs):
    f=["......#.......",".....##.......","....###....#..","....####..##..","..#.####..##..",".##.#####.###.",".##.#########.",".############.","##############","##############","##############",".############.",".############.","..##########.."]
    for j,r in enumerate(f):
        for i,ch in enumerate(r):
            if ch=='#': d=abs(i-6.5)/7+(13-j)/16; put(a,x+i,y+j,cs[0] if d>.95 else cs[1] if d>.55 else cs[2])
def panel(w,h,n=256): a=blank(256); rng=random.Random(w*h); frame(a,0,0,w,h,rng); return a
D=[S0,S1] 
def gui(name,a): save(a,'gui/container/'+name)
a=panel(176,166); grid(a,8,8,1,4); grid(a,77,62,1,1); rect(a,25,7,51,72,OUT); 
for j in range(70):  # 캐릭터 뒤: 해 지는 숲
    t=j/69; c=mix(C('#2b2a4a'),C('#c8704a'),min(1,t*1.5)) if t<.72 else mix(C('#e39a5a'),C('#4a3a34'),(t-.72)/.28)
    rect(a,26,8+j,49,1,c)
for i in range(49):
    h=int(9+4*math.sin(i*.5)+3*math.sin(i*1.3+1)+(i%5==2)*5); rect(a,26+i,78-h,1,h,C('#1d2b26')); 
    h2=int(4+2*math.sin(i*.8+2)); rect(a,26+i,78-h2,1,h2,C('#121b18'))
for sx,sy in((31,12),(40,17),(52,11),(63,19),(69,13),(35,25)): put(a,sx,sy,C('#fff3cf'))
grid(a,98,18,2,2); slot(a,153,27); arrow(a,135,29,D,16,13); inv(a,84); leaf(a,166,8,-1); leaf(a,163,9,-1); gui('inventory',a)
a=panel(176,222); grid(a,8,18,9,6); inv(a,140); gui('generic_54',a)
a=panel(176,166); grid(a,30,17,3,3); slot(a,119,30,26); arrow(a,90,35,D); inv(a,84); gui('crafting_table',a)
for k in('furnace','blast_furnace','smoker'):
    a=panel(176,166); grid(a,56,17,1,1); grid(a,56,53,1,1); slot(a,111,30,26); arrow(a,79,35,D); flame(a,56,36,[S0,S1,S2]); inv(a,84); gui(k,a)
    b=blank(24,16) if 0 else np.zeros((16,24,4)); arrow(b,0,1,[C('#ffb53d'),C('#e8662a')]); save(b,f'gui/sprites/container/{k}/burn_progress')
    b=np.zeros((14,14,4)); flame(b,0,0,[C('#e2401c'),C('#ff9a2e'),C('#ffe88a')]); save(b,f'gui/sprites/container/{k}/lit_progress')
a=panel(176,167); grid(a,8,18,9,3); inv(a,84); gui('shulker_box',a)
a=panel(176,166); grid(a,62,17,3,3); inv(a,84); gui('dispenser',a)
a=panel(176,133); grid(a,44,20,5,1); inv(a,51); gui('hopper',a)
s=blank(18); slot(s,0,0); save(s,'gui/sprites/container/slot')
for n,al in(('back',70),('front',120)):
    s=blank(24)
    if n=='back': rect(s,4,4,16,16,G3,120)
    else:
        for x,y,fx,fy in((3,3,1,1),(20,3,-1,1),(3,20,1,-1),(20,20,-1,-1)):
            for d in range(5): put(s,x+d*fx,y,G2 if d<4 else G1); put(s,x,y+d*fy,G2 if d<4 else G1)
    save(s,'gui/sprites/container/slot_highlight_'+n)
# 제작법 책
a=blank(256); b=blank(256); frame(b,0,0,147,166,R); a[1:167,1:148]=b[:166,:147]
for dx,dy in((3,0),(4,0),(2,1),(5,1),(2,2),(5,2),(3,3),(4,3),(5,4),(6,5)): put(a,11+dx,15+dy,W1); 
save(a,'gui/recipe_book')
for st in('tab','tab_selected'):
    s=np.zeros((27,35,4)); rect(s,1 if 'sel' in st else 3,0,34 if 'sel' in st else 32,27,OUT); x0=2 if 'sel' in st else 4; grain(s,x0,1,35-x0,25,W2 if 'sel' in st else W1,R); rect(s,x0,1,35-x0,1,W4 if 'sel' in st else W3)
    if 'sel' in st: rect(s,x0+3,4,35-x0-3,19,P2); rect(s,x0+1,1,2,25,G1)
    save(s,'gui/sprites/recipe_book/'+st)
for st in('craftable','many_craftable','uncraftable','many_uncraftable'):
    s=blank(25); 
    if 'many' in st: rect(s,2,2,23,23,S0-20); rect(s,3,3,21,21,S1)
    slot(s,0,0,23 if 'many' in st else 25)
    if 'un' in st:
        k=s[...,3]>0; s[k,:3]=mix(s[k,:3],C('#b0402c'),.42)
    save(s,'gui/sprites/recipe_book/slot_'+st)
def book(hl):
    s=np.zeros((18,20,4)); wood(s,0,0,20,18,hl); 
    for i in range(12):
        for j in range(9): put(s,4+i,4+j,P3 if 0<i<11 and i not in(5,6) else P0)
    rect(s,9,4,2,10,W1); rect(s,4,13,12,1,C('#9c2f2a')); 
    for y in(6,8,10): rect(s,6,y,2,1,S0); rect(s,12,y,2,1,S0)
    return s
def wood(a,x,y,w,h,st,rng=None):
    rng=rng or random.Random(w*7+h); base={0:W2,1:mix(W3,W2,.25),-1:C('#4b4038')}[st]
    rect(a,x,y,w,h,G2 if st==1 else OUT); grain(a,x+1,y+1,w-2,h-2,base,rng,255,6)
    rect(a,x+1,y+1,w-2,1,W4 if st==1 else W3 if st==0 else C('#5d5047')); rect(a,x+1,y+1,1,h-2,W3 if st>=0 else C('#5d5047')); rect(a,x+1,y+h-3,w-2,2,W1 if st>=0 else C('#382f29')); rect(a,x+w-2,y+2,1,h-3,W1 if st>=0 else C('#382f29'))
    if w>60:
        for yy in(h//2-1,): 
            for i in range(3,w-3):
                if rng.random()<.72: put(a,x+i,y+yy,base-13)
    if st>=0 and h>=14 and w>=16:
        for xx in(3,w-4):
            for yy in(3,h-6): put(a,x+xx,y+yy,G2 if st else G1); put(a,x+xx,y+yy+1,W0)
save(book(0),'gui/sprites/recipe_book/button'); save(book(1),'gui/sprites/recipe_book/button_highlighted')
W='gui/sprites/widget/'
for n,st in(('button',0),('button_highlighted',1),('button_disabled',-1)):
    s=np.zeros((20,200,4)); wood(s,0,0,200,20,st); save(s,W+n)
    s=s.copy()
    if st>=0: 
        for x in range(8,192,1):
            if (x//2)%7==0: put(s,x,1,L2); put(s,x,2,L1)
    save(s,W+'realms_'+n)
for n,hl in(('slider',0),('slider_highlighted',1)):
    s=np.zeros((20,200,4)); rect(s,0,0,200,20,G2 if hl else OUT); grain(s,1,1,198,18,W0,R,255,4); rect(s,1,1,198,1,OUT); save(s,W+n)
    s=np.zeros((20,8,4)); wood(s,0,0,8,20,hl); rect(s,3,6,2,7,G2); rect(s,3,12,2,1,G0); save(s,W+n.replace('slider','slider_handle'))
for n,hl in(('text_field',0),('text_field_highlighted',1)):
    s=np.zeros((20,200,4)); rect(s,0,0,200,20,G2 if hl else W3); rect(s,1,1,198,18,C('#1c130c')); save(s,W+n)
for sel in(0,1):
    for hl in(0,1):
        s=blank(20); rect(s,0,0,20,20,G2 if hl else OUT); rect(s,1,1,18,18,W2); rect(s,1,1,18,1,W4); rect(s,1,17,18,2,W1); rect(s,4,4,12,12,OUT); rect(s,5,5,10,10,C('#2a1b10'))
        if sel:
            for x,y in((6,10),(7,11),(8,12),(9,11),(10,10),(11,9),(12,8),(13,7)): 
                for d,c in((0,L2),(1,L1),(-1,C('#c4ec8a'))): put(s,x,y+d,c)
        save(s,W+'checkbox'+('_selected' if sel else '')+('_highlighted' if hl else ''))
s=np.zeros((32,6,4)); wood(s,0,0,6,32,0); save(s,W+'scroller'); s=np.zeros((32,6,4)); rect(s,0,0,6,32,OUT); save(s,W+'scroller_background')
for sel in(0,1):
    for hl in(0,1):
        s=np.zeros((24,130,4)); rect(s,0,0 if sel else 2,130,24,G2 if hl else OUT); grain(s,2,2 if sel else 4,126,22 if sel else 20,W2 if sel else W1,R); rect(s,2,2 if sel else 4,126,1,W4 if sel else W2); save(s,W+'tab'+('_selected' if sel else '')+('_highlighted' if hl else ''))
# 툴팁
s=blank(100); rect(s,8,8,84,84,C('#1d130c'),238); save(s,'gui/sprites/tooltip/background')
s=blank(100); 
for i in range(9,91):
    for x,y in((i,9),(i,90),(9,i),(90,i)): put(s,x,y,W3)
for cx,cy,fx,fy in((9,9,1,1),(90,9,-1,1),(9,90,1,-1),(90,90,-1,-1)): put(s,cx,cy,G3)
save(s,'gui/sprites/tooltip/frame')
s=np.zeros((32,160,4)); wood(s,0,0,160,32,0); rect(s,3,3,154,25,W0); rect(s,4,4,152,23,C('#2a1a0f')); rect(s,5,5,22,21,W1); save(s,'gui/sprites/toast/advancement')
s=blank(160); frame(s,0,0,160,32,R); save(s[:32],'gui/sprites/toast/recipe')
# ── HUD
H='gui/sprites/hud/'
s=np.zeros((22,182,4)); rect(s,0,0,182,22,OUT); grain(s,1,1,180,20,W2,R); rect(s,1,1,180,1,W4); rect(s,1,20,180,1,W1)
def hslot(s,x,y):
    rect(s,x,y,16,16,C('#1a110a'),150); 
    for i in range(16): put(s,x+i,y,OUT,215); put(s,x,y+i,OUT,215); put(s,x+i,y+15,W1,170)
for i in range(9): hslot(s,3+i*20,3)
for x in(1,179): 
    for y in(1,19): rect(s,x,y,2,2,G1); put(s,x,y,G3)
for i in range(8): put(s,21+i*20,4,W3); put(s,21+i*20,10,G1); put(s,21+i*20,11,G0)
for x,y in((0,0),(181,0),(0,21),(181,21)): s[y,x]=0
save(s,H+'hotbar')
for sd in('left','right'):
    s=np.zeros((24,29,4)); x=0 if sd=='left' else 7; rect(s,x,1,22,22,OUT); grain(s,x+1,2,20,20,W2,R); rect(s,x+1,2,20,1,W4); hslot(s,x+3,4); save(s,H+'hotbar_offhand_'+sd)
s=np.zeros((23,24,4))
for i in range(24):
    for j in range(23):
        e=min(i,j,23-i,22-j)
        if e<4: s[j,i]=[*([OUT,G2,G1,OUT][e]),255]
rect(s,1,1,22,1,G3); rect(s,1,21,22,1,G0)
for x,y in((0,0),(23,0),(0,22),(23,22)): s[y,x]=0
leaf(s,0,0); leaf(s,23,0,-1); put(s,11,0,G3);put(s,12,0,G3); put(s,11,1,C('#ff6a5a')); put(s,12,1,C('#c2302f')); put(s,11,2,C('#c2302f')); put(s,12,2,C('#7d1420'))
save(s,H+'hotbar_selection')
def bar(cs,empty):
    s=np.zeros((5,182,4)); rect(s,0,0,182,5,OUT)
    if empty: rect(s,1,1,180,3,C('#20160e')); rect(s,1,1,180,1,C('#120b06'))
    else:
        for i in range(180): 
            for j in range(3): put(s,1+i,1+j,cs[j]+(8*math.sin(i*.35+j)))
    for i in range(1,10):
        x=round(i*18.2); rect(s,x,1,1,3,W1 if empty else cs[2]-25)
    for x,y in((0,0),(181,0),(0,4),(181,4)): s[y,x]=0
    return s
for n,cs in(('experience_bar',('#e4ff8a','#a4e04a','#5a9c2c')),('jump_bar',('#ffe3a0','#f2a63c','#b3661c'))):
    save(bar(None,1),H+n+'_background'); save(bar([C(c) for c in cs],0),H+n+'_progress')
HT=["         ","  ## ##  "," ####### "," ####### "," ####### ","  #####  ","   ###   ","    #    ","         "]
FD=["         ","   ###   ","  #####  "," ######  "," ######  ","  ####   ","   ## #  ","      ## ","     ##  "]
SH=["         "," ## # ## "," ####### "," ####### "," ####### ","  #####  ","  #####  ","   ###   ","         "]
def mask(t): return np.array([[c=='#' for c in r.ljust(9)[:9]] for r in t])
def dil(m): n=m.copy(); n[1:]|=m[:-1];n[:-1]|=m[1:];n[:,1:]|=m[:,:-1];n[:,:-1]|=m[:,1:]; return n
def icon(m,cs,part=None,hl=True):
    s=blank(9)
    for y in range(9):
        for x in range(9):
            if m[y,x]:
                d=(x+y-4)/9; c=cs[3] if d<.02 else cs[2] if d<.32 else cs[1] if d<.62 else cs[0]
                if part=='L' and x>4 or part=='R' and x<4: continue
                put(s,x,y,c)
    return s
hm,fm,sm=mask(HT),mask(FD),mask(SH)
def cont(m,line,fill): s=blank(9); o=dil(m); s[o]=[*line,255]; s[m]=[*fill,215]; return s
for hc in('','_hardcore'):
    for bl in('','_blinking'): save(cont(hm,C('#fff3cf') if bl else OUT,C('#3a1a18')),H+'heart/container'+hc+bl)
save(cont(hm,OUT,C('#33231a')),H+'heart/vehicle_container')
HC={'':('#8c1020','#d42434','#ff4f4a','#ffc2b0'),'absorbing':('#a8650e','#eba51c','#ffd84a','#fff7c0'),'frozen':('#3277a8','#63b4e2','#a6e3fb','#ffffff'),'poisoned':('#4c5c12','#7f9a24','#b4cc44','#eaf59a'),'withered':('#17131a','#322b36','#524a58','#85798c'),'vehicle':('#7a3c12','#b9682a','#e89a4c','#ffd9a0')}
for k,cs in HC.items():
    cs=[C(c) for c in cs]
    for hc in(('','hardcore_') if k!='vehicle' else('',)):
        for part,n in((None,'full'),('L','half')):
            for bl in(('','_blinking') if k!='vehicle' else('',)):
                s=icon(hm,[mix(c,C('#ffffff'),.45) for c in cs] if bl else cs,part)
                if hc:
                    for x,y in((3,3),(5,3),(4,5)):
                        if s[y,x,3]: put(s,x,y,cs[0]*.45)
                save(s,H+'heart/'+(k+'_' if k else '')+hc+n+bl)
for hu in('','_hunger'):
    cs=[C(c) for c in(('#6b2f10','#a8551e','#d98a3a','#ffd08a') if not hu else('#3c4412','#64701f','#93a03a','#ccd67c'))]
    save(cont(fm,OUT,C('#33231a') if not hu else C('#2c3316')),H+'food_empty'+hu)
    for part,n in((None,'full'),('R','half')):
        s=icon(fm,cs,part); 
        for x,y in((6,6),(6,7),(7,7),(5,8),(6,8)): put(s,x,y,C('#f6ecd8') if not hu else C('#d5dcae'))
        save(s,H+'food_'+n+hu)
save(cont(sm,OUT,C('#2b241f')),H+'armor_empty')
cs=[C(c) for c in('#5f6f80','#93a5b5','#c9d6df','#ffffff')]; e=cont(sm,OUT,C('#2b241f'))
for part,n in((None,'full'),('L','half')):
    i=icon(sm,cs,part); s=e.copy(); s[i[...,3]>0]=i[i[...,3]>0]; 
    for y in(3,4,5): put(s,4,y,G1 if n=='full' else G0)
    save(s,H+'armor_'+n)
s=blank(9)
for y in range(9):
    for x in range(9):
        d=math.hypot(x-4,y-4)
        if d<4.3: put(s,x,y,C('#e4faff') if d>3.2 else C('#5fc4ee'),255 if d>3.2 else 150)
rect(s,2,2,2,1,C('#ffffff')); put(s,2,3,C('#ffffff')); save(s,H+'air')
s=blank(9)
for x,y in((4,0),(1,1),(7,1),(0,4),(8,4),(1,7),(7,7),(4,8),(3,3),(5,5)): put(s,x,y,C('#e4faff'))
save(s,H+'air_bursting')
s=blank(9)
for y in range(9):
    for x in range(9):
        d=math.hypot(x-4,y-4)
        if 3.2<d<4.3: put(s,x,y,C('#1c2f3a'),150)
save(s,H+'air_empty')
s=blank(15)
for d in range(3,7): 
    for x,y in((7+d,7),(7-d,7),(7,7+d),(7,7-d)): put(s,x,y,C('#ffffff'))
put(s,7,7,C('#ffffff')); save(s,H+'crosshair')
