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
        n=[x for x in nodes() if (x[1] if desc else x[0]).startswith(t) and x[2][3]>x[2][1] and x[2][1]<(2400 if last else 2200)]
        if n:
            b=n[-1 if last else 0][2]; S(f'input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}'); time.sleep(1.2); return True
        S('input swipe 540 1700 540 1000 300'); time.sleep(.6)
    print('NICHT GEFUNDEN',t); pic('fehlt_'+re.sub(r'\W','',t)); return False
def pic(n):
    open(f'test/out/{n}.png','wb').write(sp.run(['adb','exec-out','screencap','-p'],capture_output=True).stdout)
    f=S('logcat -d -s AndroidRuntime:E')
    if 'FATAL' in f: print('ABSTURZ bei',n,f[-3000:]); S('logcat -c')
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
runs=[run(36e5,3.55),run(40e5,3.7),f"{int(now-42e5)}|110.0|S100_0:2.9:0.05:41.8|{','.join(f'{x:.1f}' for x in br)}|NaN",run(90e6,3.8),run(200e6,4.0),run(5e6,5.2)+'|{"demo":true,"guest":0}']
runs=[re.sub(r'^(\d+)\.0',r'\1',r) for r in runs]
xml='<?xml version="1.0" encoding="utf-8" standalone="yes" ?>\n<map><string name="language">de</string><string name="list">'+escape('\n'.join(runs)).replace('\n','&#10;')+'</string></map>'
def seed(): S(f'run-as {A} sh -c "mkdir -p shared_prefs && cat > shared_prefs/runs.xml"',xml.encode())
S(f'am start -W -n {A}/.MainActivity'); time.sleep(6); pic('00_a'); tap('Next',scroll=0); pic('00_b'); tap('Next',scroll=0); tap('Next',scroll=0); pic('00_c'); tap('Let',scroll=0); pic('00_d')
S(f'am start -W -n {A}/.MainActivity'); time.sleep(3); S(f'am force-stop {A}'); seed()
S(f'am start -W -n {A}/.MainActivity'); time.sleep(5); pic('01_messen_gast')
sh('push','test/foto.jpg','/sdcard/Pictures/foto.jpg'); S('am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Pictures/foto.jpg'); S('content call --uri content://media --method scan_volume --arg external_primary')
falsch=0
def drive():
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
        v=max(0,v+a*dt); G.state.update(v=v,lat=lat); lat+=v*dt/111320
        say(f'sensor set acceleration 0:{a:.3f}:9.81'); 
        if t>=nextg:
            say(f'geo fix 11.42 {lat:.6f} {370+(lat-48.76)*111320*.01:.2f} 10 {(v+falsch*(v>0))*1.94384:.3f}'); say(f'sensor set pressure {970-(lat-48.76)*111320*.01/8.3:.3f}'); nextg+=1
        time.sleep(.02)
    s.close()

def zahnrad(): tap('Einstellungen',desc=True,scroll=0)
def demo(name,wait,shots=(),ziel=None):
    zahnrad()
    for _ in range(4): S('input swipe 540 1900 540 300 200')
    time.sleep(.6); tap('Demo im Stand',scroll=1)
    n=[x for x in nodes() if x[0]==name][0][2]; S(f'input tap {(n[0]+n[2])//2} {(n[1]+n[3])//2}'); t=time.time()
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
    def wahl(t):
        S(f'am force-stop {A}'); x=S(f'run-as {A} cat shared_prefs/runs.xml'); x=re.sub(r'\s*<string name="signal">\w+</string>','',x).replace('</map>',f'<string name="signal">{t}</string></map>')
        S(f'run-as {A} sh -c "cat > shared_prefs/runs.xml"',x.encode()); S(f'am start -W -n {A}/.MainActivity'); time.sleep(4)
    def lang(t,minY=300):
        n=[x for x in nodes() if x[0].startswith(t) and x[2][1]>minY]
        if not n: print('FEHLT',t); return
        b=n[0][2]; x,y=b[0]+10,b[1]+5; S(f'input swipe {x} {y} {x} {y} 900'); time.sleep(1)
    def seite(x):
        n=[y for y in nodes() if y[1].startswith(x)]
        if n: b=n[0][2]; S(f'input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}'); time.sleep(1.5)
        else: print('FEHLT',x)
    def skip(n): print('skip',n,S(f'run-as {A} am start-foreground-service --user 0 -n {A}/.MeasureService -a TEST --ei skip {n}').strip()[-200:]); time.sleep(1.2)
    zahnrad(); tap('Externes GPS'); time.sleep(1); pic('09a'); back(); tap('OBD-Adapter'); time.sleep(1); pic('09b'); back()
    tap('Ziel und',scroll=8); pic('09c'); back(); tap('Start und Ende',scroll=8); pic('09d'); back(); tap('Design, Sprache',scroll=8); pic('09e'); tap('Dunkel'); time.sleep(3); pic('10v'); back(); time.sleep(1); back(); time.sleep(1); pic('10'); S('input swipe 100 1700 100 1100 400'); time.sleep(1); pic('10a'); S('input swipe 100 900 100 1900 300')
    demo('Aus dem Stand',2,shots=[(1,'10b')]); skip(1); pic('11'); time.sleep(3.5); skip(1); time.sleep(3.5); skip(-1); pic('11b'); time.sleep(14); pic('12')
    tap('Analyse',last=True); pic('13'); S('input swipe 100 1900 100 900 400'); time.sleep(1); pic('13b'); tap('Werkzeuge',scroll=0); pic('13c'); tap('Fahrt',scroll=0); tap('Live',last=True); time.sleep(1); pic('14')
    tap('Fahrten',last=True); time.sleep(1); hoch()
    n=[x for x in nodes() if '\u2013' in x[0] and 'km/h' in x[0] and x[2][1]>900]; b=n[0][2]; S(f'input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}'); time.sleep(2)
    pic('15'); S('input swipe 900 700 150 700 250'); time.sleep(1); pic('15b'); S('input swipe 900 700 150 700 250'); time.sleep(1); pic('15c')
    for k in range(9):
        n=[x for x in nodes() if x[0].startswith('Zeiten in 10er')]
        if n and n[0][2][1]<900: break
        S('input swipe 200 1950 200 1400 500'); time.sleep(.8)
    pic('16')
    if n: y=n[0][2][1]+350; S(f'input swipe 900 {y} 150 {y} 250'); time.sleep(1); pic('17')
    for k in range(9):
        if [x for x in nodes() if x[0]=='Wertung' and x[2][1]<1000]: break
        S('input swipe 200 1950 200 1400 500'); time.sleep(.8)
    pic('18'); tap('Zur\u00fcck',desc=True,scroll=0)
    zahnrad(); time.sleep(1); pic('18b'); S('input swipe 540 1900 540 900 500'); time.sleep(1); pic('18c'); S('input swipe 540 1900 540 900 500'); time.sleep(1); pic('18d'); [S('input swipe 540 1900 540 300 200') for _ in range(5)]; time.sleep(1); pic('19'); tap('Neu in dieser',scroll=1); pic('20'); back(); back()
    demo('Kurvige Strecke',8,shots=[(7,'21')]); S('input swipe 900 800 150 800 250'); time.sleep(2); pic('22'); S('input swipe 900 800 150 800 250'); time.sleep(12); pic('22a')
    tap('Messen',last=True); time.sleep(1); pic('23'); tap('Messung beenden',scroll=0); time.sleep(1)
    demo('Viertelmeile',29,shots=[(20,'24')]); time.sleep(3); pic('25'); tap('Fahrten',last=True); time.sleep(1); hoch(); pic('26'); tap('0\u2013100',scroll=0); time.sleep(1); pic('26a')
    n=[x for x in nodes() if '\u203a' in x[0]]
    if n: b=n[0][2]; S(f'input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}'); time.sleep(2); pic('26b'); back(); time.sleep(1); hoch()
    n=[x for x in nodes() if '\u2013' in x[0] and 'km/h' in x[0] and x[2][1]>900]; b=n[0][2]; S(f'input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}'); time.sleep(2); pic('27'); S('input swipe 900 700 150 700 250'); time.sleep(1); tap('80\u2013120',scroll=0); time.sleep(1); pic('27a'); S('input swipe 200 1900 200 900 500'); time.sleep(1); pic('27b')
    S('input swipe 200 1900 200 900 500'); time.sleep(1); pic('27c'); S('input swipe 200 700 200 2000 300'); S('input swipe 200 700 200 2000 300'); time.sleep(1); S('input swipe 900 700 150 700 250'); time.sleep(1); tap('Max. Beschl',scroll=0); time.sleep(1); S('input swipe 200 1500 200 1000 500'); time.sleep(1); pic('27d'); S('input swipe 200 700 200 2000 300')
    for k in range(9):
        n=[x for x in nodes() if x[0].startswith('Zeiten in 10er')]
        if n and n[0][2][1]<900: break
        S('input swipe 200 1950 200 1400 500'); time.sleep(.8)
    pic('28'); tap('Zur\u00fcck',desc=True,scroll=0)
    zahnrad(); tap('Design, Sprache',scroll=8); time.sleep(1); pic('29'); tap('Blau',desc=True); time.sleep(1); pic('29a'); back(); back(); tap('Messen',last=True); time.sleep(1); pic('29b')
    zahnrad(); tap('Design, Sprache',scroll=8); tap('Sand',desc=True); tap('Hell'); time.sleep(3); back(); back(); time.sleep(1); pic('29c')
    names=S(f'run-as {A} ls files').split(); names=sorted(x[:-4] for x in names if x.startswith('auto_') and x.endswith('.png')); last=None; k=0
    for x in names:
        t=S(f'run-as {A} cat files/{x}.txt')
        if t!=last and k<40:
            open(f'test/out/{x}.png','wb').write(sp.run(['adb','exec-out','run-as',A,'cat',f'files/{x}.png'],capture_output=True).stdout); print(x,repr(t)); k+=1
        last=t
    print(len(names),'Bilder')
except Exception: traceback.print_exc(); pic('99_fehler'); print([x[:2] for x in nodes()][:40])
print(S('logcat -d -s Nullhundert:* AndroidRuntime:E')[-3000:])
