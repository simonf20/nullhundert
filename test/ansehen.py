import sys; sys.path.insert(0,'test'); import geraete as G
import subprocess as sp, time, re, os, math, socket, threading, traceback
from xml.sax.saxutils import escape
os.makedirs('test/out',exist_ok=True); A='de.nullhundert.app'
def sh(*a,inp=None): return sp.run(['adb',*a],input=inp,capture_output=True).stdout.decode(errors='replace')
def S(c,inp=None): return sh('shell',c,inp=inp)
def nodes():
    for _ in range(4):
        S('uiautomator dump /sdcard/u.xml'); x=S('cat /sdcard/u.xml')
        if '<node' in x: break
        time.sleep(1)
    r=[]
    for m in re.finditer(r'<node [^>]*>',x):
        g=lambda k:re.search(rf' {k}="([^"]*)"',m[0])
        b=[int(v) for v in re.findall(r'\d+',g('bounds')[1])]
        r.append((g('text')[1],g('content-desc')[1],b,g('class')[1]))
    return r
def tap(t,last=False,desc=False,scroll=6,field=False):
    for i in range(scroll+1):
        n=[x for x in nodes() if re.sub(r'[\s\u2060]','',x[1] if desc else x[0]).startswith(re.sub(r'\s','',t)) and x[2][3]>x[2][1] and x[2][1]<(2400 if last else 2200)]
        if n:
            b=n[-1 if last else 0][2]; S(f'input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}'); time.sleep(1.2); return True
        S('input swipe 540 1700 540 1000 300'); time.sleep(.6)
    print('NICHT GEFUNDEN',t); pic('fehlt_'+re.sub(r'\W','',t)); return False
def pic(n):
    open(f'test/out/{n}.png','wb').write(sp.run(['adb','exec-out','screencap','-p'],capture_output=True).stdout)
    f=S('logcat -d -s AndroidRuntime:E')
    if 'FATAL' in f: print('ABSTURZ bei',n,f[-9000:]); S('logcat -c')
def type_(s): S(f'input text "{s}"'); time.sleep(.5)
def back(): S('input keyevent BACK'); time.sleep(1)
S('settings put global hide_error_dialogs 1'); time.sleep(25)
sh('install','-r','-g','test/app.apk'); S(f'pm grant {A} android.permission.POST_NOTIFICATIONS')
now=int(time.time()*1000)
def run(ago,k,v0=165):
    c=[v0*(1-math.exp(-i/10/k)) for i in range(200)]; c=[x for x in c if x<118]+[117.8,116.5]
    t=lambda v:-k*math.log(1-v/v0)
    return f"{now-ago}|118.2|S0_50:{t(50):.3f}:0.04:NaN,S0_100:{t(100):.3f}:0.04:NaN|{','.join(f'{x:.1f}' for x in c)}|0.21"
br=[110-i*3.3 for i in range(34)]+[0,0]
CAR='|{"car":{"id":"rs3","make":"Audi","model":"RS3","stock":{"kw":294,"nm":500,"kg":1575}}}'
WAY='"track":[' + ','.join(f'[{i/2},{48.76+i*3e-4:.6f},{11.42+(i*i)*1e-5:.6f}]' for i in range(40)) + ']'
CAR=CAR[:-1]+','+WAY+'}'
runs=[run(36e5,3.55)+CAR,run(40e5,3.7)+CAR,f"{int(now-42e5)}|110.0|S100_0:2.9:0.05:41.8|{','.join(f'{x:.1f}' for x in br)}|NaN",run(90e6,3.8),run(200e6,4.0),run(5e6,5.2)+'|{"demo":true,"guest":0}']
runs=[re.sub(r'^(\d+)\.0',r'\1',r) for r in runs]
xml='<?xml version="1.0" encoding="utf-8" standalone="yes" ?>\n<map><string name="language">de</string><string name="list">'+escape('\n'.join(runs)).replace('\n','&#10;')+'</string><string name="cars">'+escape('[{"id":"rs3","make":"Audi","model":"RS3","ccm":2480,"fuel":"B","drive":"A","width":185,"height":144,"stock":{"kw":294,"nm":500,"kg":1575}}]')+'</string><string name="car">rs3</string><boolean name="exactSpeed" value="true" /></map>'
def seed(): S(f'run-as {A} sh -c "mkdir -p shared_prefs && cat > shared_prefs/runs.xml"',xml.encode())
S(f'am start -W -n {A}/.MainActivity'); time.sleep(6); 
pic('t0')
for k in range(4): tap('Next',scroll=0); time.sleep(1); pic(f't{k+1}')
tap('Done',scroll=0); time.sleep(2); pic('p0')
for k in range(3): tap('Next',scroll=0); time.sleep(1); pic(f'p{k+1}')
tap('Done',scroll=0); time.sleep(1); pic('p4')
S(f'am start -W -n {A}/.MainActivity'); time.sleep(3); S(f'am force-stop {A}'); seed()
S(f'am start -W -n {A}/.MainActivity'); time.sleep(5); pic('01_messen_gast')
sh('push','test/foto.jpg','/sdcard/Pictures/foto.jpg'); S('am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Pictures/foto.jpg'); S('content call --uri content://media --method scan_volume --arg external_primary')
falsch=0
def drive(telefon=True):
    s=socket.create_connection(('localhost',5554)); s.settimeout(.01)
    def say(x):
        s.sendall((x+'\n').encode())
        try: s.recv(9999)
        except OSError: pass
    say('auth '+open(os.path.expanduser('~/.emulator_console_auth_token')).read().strip())
    t0=time.time(); v=0; lat=48.76; nextg=0; last=t0
    while time.time()-t0<48:
        t=time.time()-t0; dt=time.time()-last; last=time.time()
        a=9*math.exp(-(t-25)/4) if 25<t<33 else (-2 if t>=33 and v>0 else 0)
        v=max(0,v+a*dt); G.state.update(v=v,lat=lat,a=a); lat+=v*dt/111320
        say(f'sensor set acceleration 0:{a if telefon else 0:.3f}:9.81'); 
        if t>=nextg:
            say(f'geo fix 11.42 {lat:.6f} {370+(lat-48.76)*111320*.01:.2f} 10 {(v+falsch*(v>0))*1.94384:.3f}'); say(f'sensor set pressure {970-(lat-48.76)*111320*.01/8.3:.3f}'); nextg+=1
        time.sleep(.02)
    s.close()

def zahnrad(): [x for x in nodes() if x[1]=='Settings'] and tap('Settings',desc=True,scroll=0) or tap('Einstellungen',desc=True,scroll=0)
def demo(name,wait,shots=(),ziel=None,extra=(),shot=None):
    zahnrad()
    for _ in range(4): S('input swipe 540 1900 540 300 260')
    time.sleep(.6)
    if not [x for x in nodes() if x[0].startswith('Demo starten')]: back(); zahnrad(); [S('input swipe 540 1700 540 500 400') for _ in range(5)]; time.sleep(1)
    tap('Demo starten',scroll=1)
    time.sleep(1); tap(name)
    for x in extra: tap(x,scroll=3)
    if shot: pic(shot)
    S('input swipe 540 1700 540 700 400'); time.sleep(.5); tap('Demo starten',scroll=3); t=time.time()
    for at,q in shots:
        time.sleep(max(0,at-(time.time()-t)))
        if q.startswith('>'): b=[x for x in q[1:].split(',')]; S(f'input tap {b[0]} {b[1]}')
        else: pic(q)
    time.sleep(max(0,wait-(time.time()-t)))
def main(split):
    tap('Messen',last=True); n=[x for x in nodes() if '–' in x[0] and x[2][1]<300][0][2]; S(f'input tap {(n[0]+n[2])//2} {(n[1]+n[3])//2}'); time.sleep(1); tap(split,scroll=0)
def speichern(name,was=None):
    if not tap('Speichern',desc=True,scroll=0): return
    if was: tap(was,scroll=0)
    time.sleep(4); pic('speichern_'+name)
    n=[x for x in nodes() if x[0].upper() in ('SPEICHERN','SAVE')]
    if n: b=n[-1][2]; S(f'input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}'); time.sleep(3)
    else: print('KEIN SPEICHERN',name,[x[:2] for x in nodes()][:30])
def einlesen(datei,bild):
    tap('Fahrten',last=True); 
    for _ in range(6): S('input swipe 540 1900 540 400 200')
    tap('Datei einlesen',scroll=1); time.sleep(4)
    if not [x for x in nodes() if x[0]==datei]:
        tap('Show roots',desc=True,scroll=0); tap('Downloads',scroll=0); time.sleep(2)
    if not tap(datei,scroll=3): print([x[:2] for x in nodes()][:40]); back(); return
    time.sleep(4); pic(bild)

def zeile(t,oben=900):
    n=[x for x in nodes() if x[0].startswith(t) and oben<x[2][1]<2050]
    if not n: print('KEINE ZEILE',t); return pic('zeile_fehlt')
    b=n[0][2]; S(f'input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}'); time.sleep(1.5)
def hoch(): [S('input swipe 540 700 540 2000 200') for _ in range(4)]; time.sleep(1)
def runter(): S('input swipe 540 1900 540 600 500'); time.sleep(1.5)
try:
    def erste():
        n=[x for x in nodes() if x[2][1]>900 and re.match(r'^(0\u00a0?-\u00a0?\d+ km/h|\u00bc Meile)$',x[0]) and x[2][3]<2150]
        if not n: print('KEINE FAHRT',[x[0] for x in nodes()][:40]); return
        b=n[0][2]; S(f'input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}'); time.sleep(2)
    def hol(p,ziel):
        n=S(f'run-as {A} ls cache/teilen').split(); print('teilen',n)
        for x in n: open(f'test/out/{ziel}','wb').write(sp.run(['adb','exec-out','run-as',A,'cat',f'cache/teilen/{x}'],capture_output=True).stdout)
    def zu():
        S('input keyevent BACK'); time.sleep(1.5)
    wisch=lambda: (S('input swipe 850 900 200 900 200'),time.sleep(1))
    reiter=lambda x: (S(f'input tap {x} 2230'),time.sleep(1.5))
    def rolle(n,k):
        for i in range(k): S('input swipe 540 1900 540 500 600'); time.sleep(1.2); pic(f'{n}_{i+1}')
    def gang(p,tabs,rows):
        for i,(x,k) in enumerate(zip((135,405,675,945),(1,1,4,1))): reiter(x); hoch(); time.sleep(.5); pic(f'{p}t{i}'); rolle(f'{p}t{i}',k)
        reiter(675); hoch()
        for i,t in enumerate(tabs): tap(t,scroll=0); pic(f'{p}u{i}'); rolle(f'{p}u{i}',2 if i==0 else 0); hoch()
        reiter(135); hoch(); zahnrad(); pic(f'{p}v0'); rolle(f'{p}v',3); hoch()
        for i,(t,k) in enumerate(rows):
            if tap(t,scroll=5): pic(f'{p}w{i:02d}'); rolle(f'{p}w{i:02d}',k); back()
            hoch()
        back()
    def teile(n,ziel):
        tap('Teilen',desc=True,scroll=0); pic(n); tap('PDF',scroll=0); time.sleep(9); hol('e',ziel); zu()
    def nimm(t,k,ziel,w):
        n=[x for x in nodes() if x[0].startswith(t)]; b=n[k][2]; S(f'input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}'); time.sleep(w); hol('v',ziel); zu()
    def medien(n): open(f'test/out/{n}.txt','w').write(S('dumpsys media_session | grep -iE "description|metadata|state="'))
    def auto(p):
        reiter(135); hoch(); zahnrad(); hoch(); tap('Geräte',scroll=5); pic(p+'0'); tap('Android Auto',scroll=4); pic(p+'1'); rolle(p+'1',2)
    auto('c')
    reiter(135); S('input keyevent BACK'); S('input keyevent BACK'); S(f'am start -n {A}/.MainActivity'); time.sleep(2)
    def film(n):
        zahnrad(); hoch(); [S('input swipe 540 1700 540 500 400') for _ in range(5)]; time.sleep(1); tap('Demo starten',scroll=2); time.sleep(1); pic(n+'_d'); tap('Beschleunigung',scroll=2); S('input swipe 540 1700 540 700 400'); time.sleep(.5); tap('Demo starten',scroll=3); t=time.time()
        for k in range(9): time.sleep(2.2); medien(f'{n}_{k}')
        pic(n+'_ende')
    def tacho(n,kind,ab,k):
        zahnrad(); hoch(); [S('input swipe 540 1700 540 500 400') for _ in range(5)]; time.sleep(1); tap('Demo starten',scroll=2); time.sleep(1); tap(kind,scroll=2); S('input swipe 540 1700 540 700 400'); time.sleep(.5); tap('Demo starten',scroll=3); t=time.time(); time.sleep(1); reiter(405)
        for i in range(k): time.sleep(max(0,ab+i*1.0-(time.time()-t))); pic(f'{n}_{i}')
        time.sleep(4); reiter(135); tap('Messung beenden',scroll=0); time.sleep(1)
    tacho('r','Aus der Fahrt',2,9); tacho('b','Vollbremsung',2,9)
    names=S(f'run-as {A} ls files').split(); names=sorted(x[:-4] for x in names if x.startswith('auto_') and x.endswith('.png')); last=None; k=0
    for x in names:
        t=S(f'run-as {A} cat files/{x}.txt')
        if t!=last and k<40:
            open(f'test/out/{x}.png','wb').write(sp.run(['adb','exec-out','run-as',A,'cat',f'files/{x}.png'],capture_output=True).stdout); print(x,repr(t)); k+=1
        last=t
    print(len(names),'Bilder')
except Exception: traceback.print_exc(); pic('99_fehler'); print([x[:2] for x in nodes()][:40])
print(S('logcat -d -s Nullhundert:* AndroidRuntime:E')[-9000:])
