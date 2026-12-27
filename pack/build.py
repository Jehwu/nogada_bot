import subprocess,shutil,os,re,json,zipfile,sys
from PIL import Image,ImageDraw
W='/home/claude/wild/'; shutil.rmtree(W+'pack',ignore_errors=True)
for f in('nature','tools','ui'): subprocess.check_call([sys.executable,W+f+'.py'],cwd=W)
if os.path.exists(W+'extra.py'): subprocess.check_call([sys.executable,W+'extra.py'],cwd=W)
names=open('/home/claude/names.txt').read().split('\n### ')[0].split('\n'); info={}
for l in names:
    m=re.match(r'(textures/\S+\.png(?:\.mcmeta)?) (.*)',l)
    if m: info[m[1]]=m[2]
A=W+'pack/assets/minecraft/'; new=0
for d,_,fs in os.walk(A+'textures'):
    for f in fs:
        if not f.endswith('.png'): continue
        r=os.path.relpath(os.path.join(d,f),A)
        if r not in info: new+=1; continue
        if r+'.mcmeta' in info and not os.path.exists(A+r+'.mcmeta'): open(A+r+'.mcmeta','w').write(info[r+'.mcmeta'])
        w,h=Image.open(A+r).size
        if 'gui/' in r and f'{w}x{h}' not in info[r]: print('크기 다름',r,w,h,info[r])
json.dump({"pack":{"description":"§6벅찬 야생§r - 하늘, 숲, 무기, 화면","min_format":[104,0],"max_format":[104,99]}},open(W+'pack/pack.mcmeta','w'),ensure_ascii=False)
t=A+'textures/'
ic=Image.new('RGB',(128,128))
for y in range(128):
    k=y/127; a,b=((38,34,84),(214,96,84)) if k<.5 else((214,96,84),(255,205,120)); q=k*2%1 if k<1 else 1; ImageDraw.Draw(ic).line((0,y,127,y),fill=tuple(int(a[i]+(b[i]-a[i])*q) for i in range(3)))
sun=Image.open(t+'environment/celestial/sun.png').convert('RGB').resize((190,190)); from PIL import ImageChops
s2=Image.new('RGB',(128,128)); s2.paste(sun,(-31,-12)); ic=ImageChops.add(ic,s2); d=ImageDraw.Draw(ic)
import math
for x in range(128):
    h=26+9*math.sin(x*.07)+(x%11<6)*(6-abs(x%11-5))*3; d.line((x,128-h,x,128),fill=(24,44,38)); d.line((x,128-14-4*math.sin(x*.11+1),x,128),fill=(13,24,22))
sw=Image.open(t+'item/diamond_sword.png').crop((0,0,32,32)).resize((96,96),0); ic.paste(sw,(16,20),sw); ic.save(W+'pack/pack.png')
os.makedirs(W+'out',exist_ok=True); z=zipfile.ZipFile(W+'out/wild.zip','w',zipfile.ZIP_DEFLATED); n=0
for d_,_,fs in os.walk(W+'pack'):
    for f in sorted(fs): z.write(os.path.join(d_,f),os.path.relpath(os.path.join(d_,f),W+'pack')); n+=1
z.close(); print(n,'파일, 새 이름',new,os.path.getsize(W+'out/wild.zip')//1024,'KB')
