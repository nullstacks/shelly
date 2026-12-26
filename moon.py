# In the tall film the moon would sit behind the logo: lift it into the open sky. Run once after beach.mjs.
import numpy as np
from PIL import Image
P='public/brand/beach-night-tall.png';a=np.array(Image.open(P).convert('RGB'))
m=a[:1175,:330].min(2)>150
rows=np.where(m[850:].sum(1)>60)[0]+850;cols=np.where(m[850:].sum(0)>40)[0]
y0,y1,x0,x1=rows[0],rows[-1]+1,cols[0],cols[-1]+1;d=x1-x0
print(x0,x1,y0,y1);assert 180<d<330
top=a[y0:y0+d//2,x0:x1].copy();disc=np.vstack([top,top[::-1]])
yy,xx=np.mgrid[:disc.shape[0],:d];inside=(yy-disc.shape[0]/2)**2+(xx-d/2)**2<(d/2+3)**2
solid=inside&(disc.max(2)>90)
a[y0-4:y1,max(0,x0-4):x1+4]=a[700,700]
t=310;r=a[t:t+disc.shape[0],x0:x1];r[solid]=disc[solid]
Image.fromarray(a).save(P)
