# Nachgebildete Geräte über das virtuelle Bluetooth des Emulators (netsim): RaceBox, dragy und ein OBD-Adapter
import asyncio, struct, threading, time, random, traceback
from bumble.core import AdvertisingData
from bumble.device import Device
from bumble.gatt import Characteristic, CharacteristicValue, Service
from bumble.hci import Address
from bumble.transport import open_transport
state=dict(v=0.0,a=0.0,lat=48.76,log=[]); T0=time.time()
def note(x): state['log'].append(f'{time.time()-T0:.1f} {x}'); print('GERÄT',x,flush=True)
def frame(kind):
    r=kind=='racebox'; d=bytearray(80 if r else 92); s,c,g=(48,52,56) if r else (60,64,68)
    struct.pack_into('<I',d,0,int((time.time()-T0+300000)*1000)); d[20]=3; d[21]=1; d[23]=17
    for at,x in ((24,11.42e7),(28,state['lat']*1e7),(36,370e3),(40,500),(44,900),(s,max(0,state['v']+(random.gauss(0,.03) if state['v'] else 0))*1000),(c,0),(g,50)): struct.pack_into('<i',d,at,int(x))
    if r: struct.pack_into('<3h',d,68,*(int(1000*(x+random.gauss(0,.004))) for x in (-state['a']/9.80665,0.02,0.99)))
    b=(b'\xff\x01' if r else b'\x01\x07')+struct.pack('<H',len(d))+d; x=y=0
    for q in b: x=(x+q)&255; y=(y+x)&255
    return b'\xb5\x62'+bytes(b)+bytes([x,y])
P=Characteristic.Properties; U=lambda s:f'0000{s}-0000-1000-8000-00805F9B34FB'
async def device(name,addr,build):
    t=await open_transport('android-netsim'); d=Device.with_hci(name,Address(addr),t.source,t.sink); uuid,chars,loop=build(d); d.add_service(Service(uuid,chars)); await d.power_on()
    ad=AdvertisingData([(AdvertisingData.FLAGS,bytes([6]))]); d.advertising_data=bytes(ad); d.scan_response_data=bytes(AdvertisingData([(AdvertisingData.COMPLETE_LOCAL_NAME,name.encode())]))
    d.on('connection',lambda c:note(f'{name} verbunden')); d.on('disconnection',lambda *_:note(f'{name} getrennt'))
    await d.start_advertising(auto_restart=True); note(f'{name} sichtbar'); await loop()
def gps(kind,rate):
    def build(d):
        ok=[kind=='racebox']; tx=Characteristic('6E400003-B5A3-F393-E0A9-E50E24DCCA9E' if ok[0] else U('FD02'),P.NOTIFY,Characteristic.READABLE,b''); chars=[tx]
        def shake(c,v): ok[0]=bytes(v)==bytes([0x12,0x34,0x26,0x10]); note(f'dragy Antwort {bytes(v).hex()} {"richtig" if ok[0] else "FALSCH"}')
        if kind=='dragy': chars.append(Characteristic(U('FD03'),P.READ|P.WRITE,Characteristic.READABLE|Characteristic.WRITEABLE,CharacteristicValue(read=lambda c:b'\x12\x34',write=shake)))
        async def loop():
            n=0
            while True:
                n+=1; await asyncio.sleep(max(0,T0+n/rate-time.time()))
                if ok[0] and d.connections:
                    try: await d.notify_subscribers(tx,frame(kind))
                    except Exception as e: note(f'{kind} {e!r}')
        return ('6E400001-B5A3-F393-E0A9-E50E24DCCA9E' if ok[0] else U('FD00')),chars,loop
    return build
hits=[]
def elm(d):
    q=asyncio.Queue(); tx=Characteristic(U('FFF1'),P.NOTIFY,Characteristic.READABLE,b''); rx=Characteristic(U('FFF2'),P.WRITE|P.WRITE_WITHOUT_RESPONSE,Characteristic.WRITEABLE,CharacteristicValue(write=lambda c,v:q.put_nowait(bytes(v))))
    def val():
        k=state['v']*3.6; r=max(850,k/98*6900 if k<95 else k/145*6900); L=state.get('lehre'); r=0 if L else r; ped=state.get('ped',38) if L else (204 if k>3 else 38)
        return {0x0c:struct.pack('>H',int(r*4)),0x62:bytes([125+(95 if k>3 else 5)]),0x63:struct.pack('>H',500),0x0b:bytes([235 if k>3 else 40]),0x33:bytes([97]),0x5c:bytes([132]),0x05:bytes([128]),0x49:bytes([ped])}
    def answer(c):
        if c=='ATZ': return '\r\rELM327 v2.2\r\r>'
        if c=='ATDPN': return 'A6\r\r>'
        if c.startswith('AT'): return 'OK\r\r>'
        p=bytes.fromhex(c[2:]); V=val()
        if len(p)==1 and p[0]%32==0:
            m=bytearray(4)
            for x in [*V,0x20,0x40,0x60]:
                if p[0]<x<=p[0]+32: m[(x-p[0]-1)>>3]|=128>>((x-p[0]-1)&7)
            return ('SEARCHING...\r' if p[0]==0 else '')+'41'+(p+m).hex().upper()+'\r\r>'
        b=b'\x41'+b''.join(bytes([x])+V[x] for x in p if x in V)
        if len(b)<=7: return b.hex().upper()+'\r\r>'
        s=f'{len(b):03X}\r0:{b[:6].hex().upper()}\r'
        for i in range((len(b)-6+6)//7): s+=f'{i+1}:{b[6+7*i:13+7*i].ljust(7,b"\xaa").hex().upper()}\r'
        return s+'\r>'
    async def loop():
        buf=''; n=0
        while True:
            buf+=(await q.get()).decode()
            while '\r' in buf:
                c,buf=buf.split('\r',1); n+=1; hits.append(time.time())
                if n<14: note(f'ELM {c}')
                a=answer(c.strip()).encode(); await asyncio.sleep(.03)
                for i in range(0,len(a),20): await d.notify_subscribers(tx,a[i:i+20])
    return U('FFF0'),[tx,rx],loop
def start():
    async def main():
        for r in await asyncio.gather(device('RaceBox Mini 3241000001','F0:F1:F2:F3:F4:01',gps('racebox',25)),device('DRG70-C 0815','F0:F1:F2:F3:F4:02',gps('dragy',10)),device('VEEPEAK','F0:F1:F2:F3:F4:03',elm),return_exceptions=True): note('ENDE '+''.join(traceback.format_exception(r))[-900:])
    threading.Thread(target=lambda:asyncio.run(main()),daemon=True).start()
