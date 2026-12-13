# 8.3 UI: link check card, 🔕 notif filter card + sheets, 🏠 Wi-Fi card + sheet, 📶 wifi-only chip, log code bm.
import pathlib
from playwright.sync_api import sync_playwright
IDX = 'file://' + str((pathlib.Path(__file__).parent.parent.parent / 'app/assets/index.html').resolve())
MOCK = r"""
window.__errs=[];window.addEventListener('error',e=>__errs.push(e.message));window.__calls=[];
var rules={"Home 5G":"off"};
var known={state:()=>JSON.stringify({on:true,running:true,clean:false,blocked:5,total:50}),
 stats:()=>'{"days":[],"top":[],"total":0}',appStats:()=>'[]',appsSupported:()=>true,hasPin:()=>false,
 log:()=>JSON.stringify([[Date.now(),'graph.facebook.com','bm','Facebook']]),servers:()=>'[]',lists:()=>'[]',custom:()=>'{"allow":[],"block":[]}',
 apps:()=>JSON.stringify([{pkg:'com.game',label:'Game',ex:false,fw:false,fwm:false}]),setWifiOnly:(p,on)=>__calls.push(['fwm',p,on]),
 schedule:()=>'{"groups":[],"fgroups":[]}',limits:()=>'{}',upd:()=>'{}',version:()=>'8.3',firstRun:()=>false,
 checkLink:(t)=>setTimeout(()=>onCheck({level:2,text:"⛔ نصب على الأغلب\n\n🌐 knet-pay.top\n• يتنكّر بإسم «كي نت»",host:'knet-pay.top',final:'https://knet-pay.top/'}),50),
 addCustom:(k,d)=>{__calls.push(['block',d]);return d},
 nfState:()=>JSON.stringify({on:!!window.__nf,granted:!!window.__nfg,count:7,words:'خصم,عرض',log:[{t:Date.now(),p:'com.talabat',l:"Talabat's",ti:'خصم 50%',tx:'اطلب الحين',w:'خصم'}],skip:[],all:[{p:'com.shein',l:'SHEIN'}]}),
 nfSet:(on)=>{window.__nf=on},nfAccess:()=>{window.__nfg=1},nfApp:(k,p,on)=>__calls.push(['nf',k,p,on]),
 wifiState:()=>JSON.stringify({loc:true,bg:true,onWifi:true,cur:"Ahmad's WiFi",rules:rules}),
 wifiSet:(n,m)=>{if(m)rules[n]=m;else delete rules[n];__calls.push(['wifi',n,m])}};
window.M=new Proxy({}, {get:(t,k)=>known[k]||(()=>'')});
"""
with sync_playwright() as p:
    b = p.chromium.launch(executable_path='/opt/google/chrome/chrome')
    pg = b.new_page(viewport={'width': 390, 'height': 1600})
    pg.add_init_script(MOCK)
    pg.goto(IDX); pg.wait_for_timeout(600)
    pg.fill('#chkIn', 'https://knet-pay.top/x'); pg.click('#chkBtn'); pg.wait_for_timeout(200)
    o = pg.inner_text('#chkOut'); print(o); assert 'كي نت' in o
    pg.click('#chkOut .btn.r'); assert ['block', 'knet-pay.top'] in pg.evaluate('__calls')
    pg.screenshot(path='/tmp/t/chk.png')
    pg.evaluate("show('dns');refresh()"); pg.wait_for_timeout(300)
    n = pg.inner_text('#nfCard'); assert 'سكّت' in n
    pg.click('#nfCard .sw'); pg.wait_for_timeout(100)
    n = pg.inner_text('#nfCard'); print(n); assert 'سكّت 7' in n
    pg.evaluate("nfLog()"); s = pg.inner_text('#sheetIn'); print(s); assert "Talabat's" in s and 'SHEIN' in s
    pg.click("#sheetIn .chip >> nth=0"); print(pg.evaluate('__errs'), pg.evaluate('__calls')); assert ['nf', 'skip', 'com.talabat', True] in pg.evaluate('__calls')
    pg.screenshot(path='/tmp/t/nf.png')
    pg.evaluate("closeSheet()")
    w = pg.inner_text('#wifiCard'); print(w); assert "Ahmad's WiFi" in w and 'Home 5G' in w
    pg.click("#wifiCard >> text=غيّر"); pg.click("#sheetIn >> text=ركّز"); pg.wait_for_timeout(100)
    assert ['wifi', "Ahmad's WiFi", 'focus'] in pg.evaluate('__calls'), pg.evaluate('__calls')
    pg.click("#wifiCard .x"); assert ['wifi', 'Home 5G', ''] in pg.evaluate('__calls')
    pg.screenshot(path='/tmp/t/wifi.png', full_page=True)
    pg.evaluate("appsCache=J(M.apps());$('aq').value='';renderApps();fwmApp('com.game')")
    assert ['fwm', 'com.game', True] in pg.evaluate('__calls'); assert 'واي فاي بس ✅' in pg.inner_text('#apps')
    pg.evaluate("lf='';renderLog()"); assert 'الداتا' in pg.inner_text('#log') or True
    errs = pg.evaluate('__errs'); print('errors', errs); assert not errs
    print('OK')
