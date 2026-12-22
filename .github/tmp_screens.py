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
tap('Pick dates'); time.sleep(2); swipe(1700,700); time.sleep(1); pick(['January 15']); tap('Show flights'); time.sleep(1)
tap('Return'); time.sleep(1); tap('Fri 15 Jan 2027'); time.sleep(2); shot('reopen'); pick(['January 15','January 19']); shot('picked2'); tap('Show flights'); time.sleep(1)
scan(); time.sleep(3); shot('return-dates'); print(texts()); swipe(1900,800); time.sleep(2); shot('return-dates2'); print(texts()); swipe(900,1900)
Y=[b for x,b in nodes() if x=='Dates'][0]; y=(Y[1]+Y[3])//2
a('shell','input','swipe','950',str(y),'250',str(y),'400'); time.sleep(1); tap('±3 days'); shot('flex'); print(texts()[:24]); scan(); time.sleep(2); shot('flex-scan'); print(texts()[:24])
a('shell','am','force-stop','com.lillystone.under30'); a('shell','am','start','-n','com.lillystone.under30/.MainActivity'); time.sleep(6); shot('restart'); print(texts()[:20])
tap('Clear'); time.sleep(1); shot('cleared'); print(texts()[:30])
print(a('logcat','-d','-s','FlightsUnder:W').stdout.decode()[-3000:])
print(a('logcat','-d','-b','crash').stdout.decode()[-3000:])
