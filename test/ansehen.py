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
    G.start(); time.sleep(8); zahnrad(); tap('Externes GPS',scroll=8); time.sleep(8); pic('20'); tap('RaceBox Mini',scroll=1); time.sleep(8); pic('21'); back(); time.sleep(1); pic('21b')
    if not [x for x in nodes() if x[0].startswith('Messung starten')]: back()
    tap('Live',last=True); time.sleep(4); pic('22l'); tap('Messen',last=True); time.sleep(1); hoch(); pic('22'); th=threading.Thread(target=drive,kwargs=dict(telefon=False)); th.start(); t0=time.time(); tap('Messung starten',scroll=0)
    for at,q in ((14,'23'),(27,'24'),(30,'25'),(41,'26')): time.sleep(max(0,at-(time.time()-t0))); pic(q)
    th.join(); tap('Messung beenden',scroll=1); time.sleep(1); tap('Fahrten',last=True); time.sleep(1); pic('27')
    n=[x for x in nodes() if x[2][1]>900 and x[0]=='0\u00a0-\u00a0112 km/h' and x[2][3]<2150]
    if n: b=n[0][2]; S(f'input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}'); time.sleep(2); pic('28')
    for k in range(6):
        if [x for x in nodes() if x[0].startswith('Beschleunigung gemessen') and x[2][1]<1900]: break
        S('input swipe 200 1950 200 1200 500'); time.sleep(.8)
    pic('29')
    for k in range(6):
        n=[x for x in nodes() if x[0].startswith('N\u00e4chste Messung hier') and x[2][3]<2000]
        if n: break
        S('input swipe 200 1950 200 1200 500'); time.sleep(.8)
    zeile('N\u00e4chste Messung hier',oben=100); pic('91'); tap('Zur\u00fcck',desc=True,scroll=0); tap('Messen',last=True); time.sleep(1); hoch(); pic('92')
    S('input keyevent HOME'); time.sleep(3); S('cmd statusbar expand-notifications'); time.sleep(2); pic('94'); print('DIENST',S('dumpsys activity services de.nullhundert.app')[:1500]); S('cmd statusbar collapse'); S(f'am start -W -n {A}/.MainActivity'); time.sleep(3); pic('95')
    th=threading.Thread(target=drive,kwargs=dict(telefon=False)); th.start(); tap('Messung starten',scroll=0); time.sleep(10); pic('93'); S('input keyevent POWER'); time.sleep(22); S('input keyevent POWER'); S('wm dismiss-keyguard'); time.sleep(2); pic('93b'); th.join(); tap('Messung beenden',scroll=1); time.sleep(2); pic('93c'); tap('Entfernen',scroll=2); hoch()
    zahnrad(); tap('Ziel und',scroll=8); time.sleep(1); pic('30'); tap('Eigenen Abschnitt'); tap('Strecke',scroll=0); time.sleep(1); tap('Strecke ab',scroll=0); type_('5'); tap('Anlegen',scroll=0); pic('31'); S('input keyevent DEL'); type_('300'); pic('31b'); tap('Anlegen',scroll=0); time.sleep(1); tap('Eigenen Abschnitt'); tap('Strecke',scroll=0); tap('Fu\u00df',scroll=0); tap('Strecke ab',scroll=0); type_('1000'); pic('31c'); tap('Anlegen',scroll=0); time.sleep(1); pic('32')
    tap('\u00bc Meile',scroll=2); back(); back()
    demo('Aus dem Stand',24,shots=[(3,'33'),(10,'34'),(14,'34b')]); pic('35'); time.sleep(6); pic('35b')
    S('input swipe 540 1700 540 1000 300'); time.sleep(1); pic('35c')
    tap('Fahrten',last=True); time.sleep(1); hoch(); pic('36'); tap('0\u2013',scroll=1) if False else None
    def erste():
        n=[x for x in nodes() if x[2][1]>900 and re.match(r'^(0\u00a0?-\u00a0?\d+ km/h|\u00bc Meile)$',x[0]) and x[2][3]<2150]
        if not n: print('KEINE FAHRT',[x[0] for x in nodes()][:40]); return
        b=n[0][2]; S(f'input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}'); time.sleep(2)
    erste(); pic('37'); tap('\u00bc Meile',scroll=0); time.sleep(1); S('input swipe 200 1900 200 1150 500'); time.sleep(1); pic('38'); S('input swipe 200 1900 200 1300 500'); time.sleep(1); pic('38a'); n=[x for x in nodes() if x[0]=='Zeit']; print('ZEIT',n)
    if n: b=n[-1][2]; S(f'input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}'); time.sleep(1)
    pic('38b')
    for k in range(12):
        n=[x for x in nodes() if x[0].startswith('Zeiten in 10er')]
        if n and n[0][2][1]<900: break
        S('input swipe 200 1950 200 1400 500'); time.sleep(.8)
        if k==3: pic('38c')
    if n:
        y=n[0][2][1]+350
        for _ in range(2): S(f'input swipe 900 {y} 150 {y} 250'); time.sleep(1)
    pic('39'); tap('Zur\u00fcck',desc=True,scroll=0)
    tap('Messen',last=True); time.sleep(1); hoch(); pic('40'); n=[x for x in nodes() if x[0]=='\u00bc Meile' and x[2][1]<300][0][2]; S(f'input tap {(n[0]+n[2])//2} {(n[1]+n[3])//2}'); time.sleep(1); pic('41'); tap('0\u00a0-\u00a0100 km/h',scroll=0)
    demo('Aus dem Stand',14,shots=[(8,'42')]); pic('43'); time.sleep(5); demo('Aus dem Stand mit RaceBox',18,shots=[(3,'50'),(8,'51')]); pic('52'); time.sleep(5)
    zahnrad(); tap('Optik',scroll=8); time.sleep(1); pic('60'); tap('Dunkel',scroll=0); time.sleep(3); pic('61'); tap('Nur Symbol',scroll=4); tap('0-100',scroll=1); time.sleep(1); pic('62'); back(); back(); time.sleep(1); hoch(); pic('63'); tap('Fahrten',last=True); time.sleep(1); hoch(); pic('64'); tap('Live',last=True); time.sleep(2); pic('65')
    tap('Analyse',last=True); time.sleep(1); pic('70'); [(S('input swipe 200 1900 200 900 500'),time.sleep(.8),pic(f'71_{k}')) for k in range(5)]
    time.sleep(1); pic('72'); hoch()
    for k in range(6):
        n=[x for x in nodes() if x[0]=='Ladedruck' and x[2][3]<1600 and x[2][1]>400]
        if n: break
        S('input swipe 200 1900 200 1200 500'); time.sleep(.8)
    if n:
        y=n[0][2][1]+250
        for k in range(4): S(f'input swipe 900 {y} 150 {y} 250'); time.sleep(1); pic(f'96_{k}')
    hoch(); tap('Vergleich',scroll=0); time.sleep(1.5); pic('90'); [(S('input swipe 200 1900 200 700 600'),time.sleep(.8),pic(f'90_{k}')) for k in range(7)]
    hoch(); tap('Fahrt',scroll=0); time.sleep(1)
    tap('Schaltempfehlung beim',scroll=6); pic('73'); time.sleep(3); pic('73b'); tap('Balken',scroll=0); pic('74'); tap('Schaltempfehlung beim',scroll=0) if False else None; tap('Pfeil',scroll=0); pic('75'); time.sleep(3); hoch()
    tap('Messen',last=True); time.sleep(1); hoch(); demo('Aus dem Stand',14,shots=[(7,'76'),(8,'76b'),(9,'76c'),(10,'76d'),(11,'76e')]); time.sleep(5)
    tap('Fahrten',last=True); time.sleep(1); hoch(); erste()
    for k in range(9):
        if [x for x in nodes() if x[1]=='Fahrt abspielen' and x[2][3]<2150]: break
        S('input swipe 200 1950 200 1250 500'); time.sleep(.8)
    pic('77'); tap('Fahrt abspielen',desc=True,scroll=0); time.sleep(1); pic('77b'); time.sleep(4); tap('Karte gro\u00df',desc=True,scroll=0); time.sleep(5); pic('78'); tap('Fahrt abspielen',desc=True,scroll=0); time.sleep(3); pic('78b'); time.sleep(6)
    tap('Zur\u00fcck',desc=True,scroll=0); time.sleep(1); tap('Zur\u00fcck',desc=True,scroll=0); tap('Analyse',last=True); time.sleep(1); hoch()
    tap('Analyse',last=True); time.sleep(1); pic('44'); tap('Werkzeuge',scroll=0); tap('Korrigierte',scroll=2); time.sleep(1); pic('45')
    tap('Zur\u00fcck',desc=True,scroll=0); tap('Messen',last=True); time.sleep(1); hoch(); zahnrad(); time.sleep(1); pic('80')
    for k in range(3): S('input swipe 540 1900 540 900 500'); time.sleep(.8); pic(f'81_{k}')
    hoch(); tap('Android Auto',scroll=6); time.sleep(.5); pic('82'); time.sleep(4); pic('82b'); print([x[:2] for x in nodes()][:20]); back(); back(); time.sleep(1)
    tap('Fahrten',last=True); time.sleep(1); hoch(); erste(); time.sleep(1); pic('83')
    for k in range(6): S('input swipe 540 1000 540 250 500'); time.sleep(.8); pic(f'84_{k}')
    tap('Zur\u00fcck',desc=True,scroll=0)
    def seiten(q):
        back(); back(); time.sleep(1); tap('Messen',last=True); time.sleep(1); hoch(); pic(q+'a'); tap('Analyse',last=True); time.sleep(1); S('input swipe 200 1900 200 1200 500'); time.sleep(1); pic(q+'b')
        tap('Messen',last=True); time.sleep(1); hoch(); zahnrad(); tap('Optik',scroll=8); time.sleep(1)
    names=S(f'run-as {A} ls files').split(); names=sorted(x[:-4] for x in names if x.startswith('auto_') and x.endswith('.png')); last=None; k=0
    for x in names:
        t=S(f'run-as {A} cat files/{x}.txt')
        if t!=last and k<40:
            open(f'test/out/{x}.png','wb').write(sp.run(['adb','exec-out','run-as',A,'cat',f'files/{x}.png'],capture_output=True).stdout); print(x,repr(t)); k+=1
        last=t
    print(len(names),'Bilder')
except Exception: traceback.print_exc(); pic('99_fehler'); print([x[:2] for x in nodes()][:40])
print(S('logcat -d -s Nullhundert:* AndroidRuntime:E')[-3000:])
