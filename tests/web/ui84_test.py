# 8.4 UI: 🔐 lock chip, 🕵️ privacy sheet, 📊 data sheet, 📵 call blocker card + sheets.
import pathlib
from playwright.sync_api import sync_playwright
IDX = 'file://' + str((pathlib.Path(__file__).parent.parent.parent / 'app/assets/index.html').resolve())
MOCK = r"""
window.__errs=[];window.addEventListener('error',e=>__errs.push(e.message));window.__calls=[];
var cs={on:true,role:true,supported:true,contacts:false,hidden:true,intl:true,unknown:false,count:3,log:[{t:Date.now(),n:'+923001234567',w:'رقم دولي مو بجهات الاتصال'},{t:Date.now(),n:'مخفي',w:'رقم مخفي'}],block:['+234*'],allow:[]};
var known={state:()=>JSON.stringify({on:true,usageOk:true}),stats:()=>'{"days":[],"top":[],"total":0}',appStats:()=>'[]',appsSupported:()=>true,hasPin:()=>true,
 log:()=>'[]',servers:()=>'[]',lists:()=>'[]',custom:()=>'{"allow":[],"block":[]}',schedule:()=>'{"groups":[],"fgroups":[]}',limits:()=>'{}',upd:()=>'{}',version:()=>'8.4',
 apps:()=>JSON.stringify([{pkg:'com.whatsapp',label:'WhatsApp',ex:false,fw:false,fwm:false,lock:false}]),setAppLock:(p,on)=>__calls.push(['lock',p,on]),overlayOk:()=>true,
 privacyScan:()=>setTimeout(()=>onPrivacy({usage:true,kinds:[{id:'cam',label:'📷 الكاميرا'},{id:'loc',label:'📍 الموقع'},{id:'sms',label:'💬 المسجات'}],apps:[{pkg:'a.b',label:'Torch',k:['cam','loc','sms'],score:13,days:45},{pkg:'com.snap',label:'Snap',k:['cam'],score:3,days:0}]}),30),
 dataUsage:(p)=>setTimeout(()=>onData({usage:true,wifi:5e9,mobile:1.2e9,apps:[{pkg:'com.zhiliaoapp.musically',label:'TikTok',wifi:2e9,mobile:9e8,sum:2.9e9},{pkg:'',label:'النظام (أندرويد)',wifi:1e8,mobile:0,sum:1e8}]}),30),
 setWifiOnly:(p,on)=>__calls.push(['fwm',p,on]),appSettings:(p)=>__calls.push(['set',p]),
 csState:()=>JSON.stringify(cs),csSet:(k,v)=>{__calls.push(['cs',k,v]);if(k==='csUnknown')cs.unknown=v},csList:(k,n,a)=>{__calls.push(['csl',k,n,a]);if(a&&k==='csBlock')cs.block.push(n);return n},csContacts:()=>__calls.push(['contacts'])};
window.M=new Proxy({}, {get:(t,k)=>known[k]||(()=>'')});
"""
with sync_playwright() as p:
    b = p.chromium.launch(executable_path='/opt/google/chrome/chrome')
    pg = b.new_page(viewport={'width': 390, 'height': 1200})
    pg.add_init_script(MOCK)
    pg.goto(IDX); pg.wait_for_timeout(500)
    pg.evaluate("show('apps');appsCache=J(M.apps());renderApps()")
    pg.click("#apps >> text=🔐 قفل"); pg.wait_for_timeout(50); assert ['lock', 'com.whatsapp', True] in pg.evaluate('__calls')
    assert 'مقفول' in pg.inner_text('#apps')
    pg.evaluate("privOpen()"); pg.wait_for_timeout(150); s = pg.inner_text('#sheetIn'); print(s)
    assert 'Torch ⚠️' in s and '45 يوم' in s
    pg.screenshot(path='/tmp/t/priv.png')
    pg.click("#sheetIn .chip >> text=المسجات"); assert 'Snap' not in pg.inner_text('#privList')
    pg.click("#privList .row >> nth=0"); assert ['set', 'a.b'] in pg.evaluate('__calls')
    pg.evaluate("dataOpen(0)"); pg.wait_for_timeout(150); s = pg.inner_text('#sheetIn'); print(s)
    assert '1.12 GB' in s and 'TikTok' in s and '2.70 GB' in s
    pg.screenshot(path='/tmp/t/data.png')
    pg.click("#sheetIn >> text=خله واي فاي بس"); assert ['fwm', 'com.zhiliaoapp.musically', True] in pg.evaluate('__calls')
    pg.evaluate("closeSheet();show('dns');refresh()"); pg.wait_for_timeout(200)
    c = pg.inner_text('#csCard'); print(c); assert 'قطع 3' in c and 'جهات الاتصال' in c
    pg.click("#csCard .row >> nth=3 >> .sw"); assert ['cs', 'csUnknown', True] in pg.evaluate('__calls'), pg.evaluate('__calls')
    pg.evaluate("csLogSheet()"); s = pg.inner_text('#sheetIn'); assert '+923001234567' in s
    pg.click("#sheetIn >> text=خله يرن"); assert ['csl', 'csAllow', '+923001234567', True] in pg.evaluate('__calls')
    pg.evaluate("csListSheet()"); pg.fill('#csNum', '+92*'); pg.click("#sheetIn >> text=امنعه"); assert ['csl', 'csBlock', '+92*', True] in pg.evaluate('__calls')
    pg.screenshot(path='/tmp/t/cs.png')
    print('errors', pg.evaluate('__errs')); assert not pg.evaluate('__errs')
    print('OK')
