# Builds public/brand from Shelly's own art. Run from this folder.
import json,re,wave
import numpy as np
from PIL import Image
R='../shelly/';B='public/brand/'
logo=Image.open(B+'logo.png').convert('RGBA')
def stamp(im,x0,y0,x1,y1):
    w,h=round(x1-x0),round(y1-y0); im.paste(logo.resize((w,h),Image.LANCZOS),(round(x0),round(y0)),logo.resize((w,h),Image.LANCZOS))
def op(n): return Image.open(R+f'docs/workspace/{n}.png').convert('RGB')
def patch(im,ref,box): # the originals still show the logo from before 0.28.0
    k=im.width/ref.width; im.paste(ref.crop(box).resize((round((box[2]-box[0])*k),round((box[3]-box[1])*k)),Image.LANCZOS),(round(box[0]*k),round(box[1]*k)))
site=lambda n:Image.open(R+f'site/assets/img/{n}.webp').convert('RGB')
home,ref=op('connections'),site('home'); patch(home,ref,(18,33,78,92)); stamp(home,24*4/3,39*4/3,72*4/3,86*4/3); home.save(B+'phone.png')
tab,ref=op('tablet'),site('tablet'); patch(tab,ref,(208,31,266,88)); patch(tab,ref,(50,205,120,275)); stamp(tab,214*1.4,37*1.4,260*1.4,83*1.4); tab.save(B+'tablet.png')
sess,mon=op('terminal-session-previews'),op('monitor-health'); sess.save(B+'phone2.png')
files=site('files').resize((780,1688),Image.LANCZOS)
for n,i,y in(('home',home,0),('sessions',sess,0),('monitor',mon,150),('files',files,240)): i.crop((0,y,780,y+507)).save(B+f'shot-{n}.png')
W=Image.new('RGB',(2440,2110),'#fff')
L=[mon,op('automation'),op('access'),op('tunnels'),op('backup')]
for r in range(2):
    for c in range(5): W.paste(L[(c+r*2)%5].resize((476,1030),Image.LANCZOS),(c*491,r*1045))
W.save(B+'closeup.png')
for c in('home','monitor','sessions','access'): Image.open(R+f'site/assets/crab/{c}.webp').save(B+f'crab-{c}.png')
names=['Terminal','FolderOpen','MonitorHeart','Route','DataObject','History','ArrowUpward']
json.dump({n:re.search(r'<svg[^>]*>(.*)</svg>',open(R+f'icons/ui/{n}.svg').read(),re.S)[1] for n in names},open('src/icons.json','w'))
# The shell on its own as text, for the ASCII scene.
a=np.array(logo.resize((512,512))).astype(int); m=((a[...,0]>205)&(a[...,3]>128))
y,x=np.where(m); m=Image.fromarray((m[y.min():y.max()+1,x.min():x.max()+1]*255).astype('uint8')); C=96;H=round(C*.6*m.height/m.width)
g=np.array(m.resize((C,H),Image.BOX)); t='shelly~$'
json.dump([''.join(t[(i+j*3)%8] if g[j,i]>110 else ' ' for i in range(C)) for j in range(H)],open(B+'ascii.json','w'))
b=json.load(open('src/brand.json'))
b.update(name='Shelly',domain='nullstacks.github.io/shelly',accent='#a96fff',palette={'paper':'#fbf8ff','ink':'#1b1036','accents':['#ffd23f','#3fc4b6']},dark=True,
 headline='Your servers, in your pocket.',shout='Meet Shelly.',footer='nullstacks.github.io/shelly',intro=['Terminal','Files','Tunnels'],prompt='ssh pi@raspberrypi.local',
 chips=['Light','Dim','Dark'],keys=['Ctrl','B'],words=['Terminal','Files','Monitor','Tunnels'],topics=['Terminal','Files','Monitor','Tunnels','Automation','Snippets','tmux','Mosh'],
 ends='for Android',command='ssh pi@raspberrypi.local',
 rows=[dict(title='Keep every shell open',text='Tabs, tmux and Mosh',icon='Terminal'),dict(title='Fix that config file',text='Browse and edit over SFTP',icon='FolderOpen'),
  dict(title='See why the fan is loud',text='Live CPU, memory and disk',icon='MonitorHeart'),dict(title='Reach the dashboard',text='SSH tunnels from your phone',icon='Route')],
 icons=names[:6]+['crab-home.png','crab-monitor.png','crab-access.png'],shots=['shot-sessions.png','shot-monitor.png','shot-home.png','shot-files.png'],screen='tablet.png',closeup='closeup.png',sound='sound.wav')
b['logo']['kind']='badge'
json.dump(b,open('src/brand.json','w'),indent=2)
# Sound: one key press per cut, a low thump on the longer scenes, a warm chord when the name lands.
SR=48000;N=int(SR*422/60);o=np.zeros((N,2));rng=np.random.default_rng(4)
def put(t,s,g=1,pan=0):
    i=int(t*SR);s=s[:N-i]*g;o[i:i+len(s),0]+=s*(1-pan)**.5;o[i:i+len(s),1]+=s*(1+pan)**.5
def key(p):
    t=np.arange(int(.07*SR))/SR;n=rng.standard_normal(len(t));n=np.diff(n,prepend=0)
    return n*np.exp(-t*420)*.35+np.sin(2*np.pi*p*t)*np.exp(-t*85)*.5+np.sin(2*np.pi*p*2.7*t)*np.exp(-t*160)*.2
def thump():
    t=np.arange(int(.35*SR))/SR;return np.sin(2*np.pi*(48*t+3.2*(1-np.exp(-t*28))))*np.exp(-t*11)
def pluck(f,d=2.2):
    t=np.arange(int(d*SR))/SR;return sum(np.sin(2*np.pi*f*k*t)*np.exp(-t*(2.2+k*1.5))/k**1.6 for k in range(1,6))*np.minimum(1,t*300)
cuts=[0,2,4,6,8,10,12,14,16,19,22,25,29,33,37,42,47,52,58,65,72,80,89,98,109,120,133,146,161,177]
sc=[220,247,277,330,370,440,494,554]
for k,c in enumerate(cuts[:-1]):
    put(c/30,key(sc[k%8]*2),.55,.35*(-1)**k)
    if k>=9: put(c/30,thump(),.28+.012*k)
    if k>=20: put(c/30,pluck([220,277.2,329.6,370,440,493.9,554.4,659.3,740][k-20],.9),.17,.25*(-1)**k)
for j in range(9): put(52/30+j*.022,key(700),.2) # typing in the terminal
t=np.arange(int(.5*SR))/SR;n=np.convolve(rng.standard_normal(len(t)),np.ones(12)/12,'same');put(177/30-.5,n*(t/.5)**3,.5)
put(5.9,thump(),.8)
for j,f in enumerate([110,220,277.2,329.6,440,554.4]): put(5.9+j*.035,pluck(f),.26,(j-2.5)/6)
o=np.tanh(o*1.1);o*=.8/abs(o).max()
w=wave.open(B+'sound.wav','wb');w.setparams((2,2,SR,0,'NONE',''));w.writeframes((o*32767).astype('<i2').tobytes());w.close()
