import subprocess as s,time,re,os
import xml.etree.ElementTree as ET
os.makedirs('shots',exist_ok=True); n=0
def a(*c,**k): return s.run(['adb',*c],capture_output=True,**k)
def shot(name):
    global n; n+=1; open(f'shots/{n:02d}-{name}.png','wb').write(a('exec-out','screencap','-p').stdout)
def nodes():
    a('shell','uiautomator','dump','/sdcard/u.xml'); x=a('exec-out','cat','/sdcard/u.xml').stdout
    try: return [(e.get('text') or e.get('content-desc') or '',[int(i) for i in re.findall(r'\d+',e.get('bounds'))]) for e in ET.fromstring(x).iter('node')]
    except Exception as e: print('dump',e); return []
def texts(): return [t for t,_ in nodes() if t]
def tap(t,last=False):
    m=[b for x,b in nodes() if x==t]
    print('tap',t,len(m))
    if m: b=m[-1 if last else 0]; a('shell','input','tap',str((b[0]+b[2])//2),str((b[1]+b[3])//2)); time.sleep(2)
def swipe(y1,y2): a('shell','input','swipe','540',str(y1),'540',str(y2),'500'); time.sleep(1.5)
def scan():
    tap('Scan now'); time.sleep(1); shot('scanning')
    for _ in range(120):
        t=texts()
        if 'Stop scan' not in t: break
        time.sleep(2)
    print([x for x in t if 'Ryanair' in x or 'reach' in x])
print(a('install','flights/build/outputs/apk/debug/flights-debug.apk').stdout)
a('shell','pm','grant','com.lillystone.under30','android.permission.POST_NOTIFICATIONS')
a('shell','am','start','-n','com.lillystone.under30/.MainActivity'); time.sleep(15)
shot('deals-oneway'); print(texts())
def pick(days):
    for d in days:
        m=[(x,b) for x,b in nodes() if d in x]; print('day',d,m[:2])
        if m: b=m[0][1]; a('shell','input','tap',str((b[0]+b[2])//2),str((b[1]+b[3])//2)); time.sleep(1.5)
tap('£60'); tap('Pick dates'); time.sleep(2); shot('picker'); print(texts())
swipe(1700,700); time.sleep(1); print(texts()); pick(['January 15']); shot('picked1'); tap('Show flights'); time.sleep(2); shot('oneway-day'); print(texts()[:45])
scan(); time.sleep(3); shot('oneway-day-scan'); print(texts())
tap('±3 days'); shot('oneway-flex'); print(texts()[:16])
tap('Return'); m=[x for x in texts() if 'Jan' in x]; print(m)
m=[x for x,b in nodes() if 'Jan' in x and '→' not in x]
if m: tap(m[0]); time.sleep(2); shot('picker-return'); pick(['January 15','January 19']); shot('picked2'); tap('Show flights')
tap('Exact'); time.sleep(1); scan(); time.sleep(3); shot('return-dates'); print(texts()); swipe(1900,800); shot('return-dates2'); print(texts())
a('shell','am','force-stop','com.lillystone.under30'); a('shell','am','start','-n','com.lillystone.under30/.MainActivity'); time.sleep(6); shot('restart'); print(texts()[:20])
tap('Clear'); time.sleep(1); shot('cleared'); print(texts()[:30])
print(a('logcat','-d','-s','FlightsUnder:W').stdout.decode()[-3000:])
print(a('logcat','-d','-b','crash').stdout.decode()[-3000:])
