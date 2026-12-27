import sys
from PIL import Image
k=int(sys.argv[2]); fs=sys.argv[3:]; cols=int(sys.argv[1]); ims=[Image.open('/home/claude/wild/pack/assets/minecraft/textures/'+f+'.png').convert('RGBA') for f in fs]
ims=[i.crop((0,0,i.width,min(i.height,i.width*2))) for i in ims]
ims=[i.resize((k*i.width//(max(i.width,1)//16*16//16 or 1)//1 if 0 else k, k*i.height//i.width),0) for i in ims]
rh=max(i.height for i in ims); o=Image.new('RGBA',(cols*(k+6),(len(ims)+cols-1)//cols*(rh+6)),(96,120,140,255))
for n,i in enumerate(ims): o.alpha_composite(i,(n%cols*(k+6),n//cols*(rh+6)))
o.convert('RGB').save('/home/claude/m.png'); print(o.size)
