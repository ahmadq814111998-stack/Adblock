# 7.9 UI: home (safe search + per-app card + sheet), log app label, DNS page DoH line. Mock M answers everything.
import pathlib
from playwright.sync_api import sync_playwright
IDX = 'file://' + str((pathlib.Path(__file__).parent.parent.parent / 'app/assets/index.html').resolve())
MOCK = r"""
window.__errs=[];window.addEventListener('error',e=>__errs.push(e.message));
var known={state:()=>JSON.stringify({on:true,running:true,clean:false,blocked:5,total:50}),
 stats:()=>JSON.stringify({days:[['2026-12-07',10],['2026-12-08',20],['2026-12-09',5],['2026-12-10',0],['2026-12-11',30],['2026-12-12',40],['2026-12-13',12]],top:[['doubleclick.net',9]],total:117}),
 appStats:()=>JSON.stringify([{pkg:'com.zhiliaoapp.musically',label:'TikTok',asked:900,blocked:320,top:[['ads.tiktok.com',200],['mon.byteoversea.com',120]],allowed:[['api.tiktokv.com',500]],fw:false},{pkg:'com.habby.survivor',label:'Survivor!.io',asked:300,blocked:150,top:[['applovin.com',150]]},{pkg:'x',label:'Clean',asked:20,blocked:0,top:[]}]),
 appsSupported:()=>true, safe:()=>false, doh:()=>true, dohState:()=>'ok', strict:()=>true, hasPin:()=>false,
 log:()=>JSON.stringify([[Date.now(),'ads.tiktok.com','b','TikTok'],[Date.now(),'www.google.com','ss','Chrome'],[Date.now(),'old.com','a']]),
 servers:()=>JSON.stringify([{id:'adguard',name:'AdGuard',ip:'94.140.14.14',on:true,kind:'ads'}]),
 lists:()=>'[]',custom:()=>'{"allow":[],"block":[]}',apps:()=>JSON.stringify([{pkg:'com.game',label:'Game',ex:false,fw:false},{pkg:'com.bank',label:'Bank',ex:true,fw:false}]),setFirewall:(p,on)=>{window.__fw=[p,on]},schedule:()=>JSON.stringify({on:false,from:1380,to:360,active:false,groups:[],focus:window.__foc||0,fgroups:[{id:'tiktok',label:'🎵 تيك توك',on:true},{id:'youtube',label:'▶️ يوتيوب',on:false}]}),startFocus:(m,g)=>{window.__foc=Date.now()+m*60000;window.__fg=[m,g]},limits:()=>JSON.stringify({'com.game':[30,12]}),setLimit:(p,m)=>{window.__lim=[p,m]},adminOn:()=>!!window.__adm,adminEnable:()=>{window.__adm=1},upd:()=>'{}',engine:()=>'{}',version:()=>'7.9',firstRun:()=>false};
window.M=new Proxy({}, {get:(t,k)=>known[k]||(()=>'')});
"""
with sync_playwright() as p:
    b = p.chromium.launch(executable_path='/opt/google/chrome/chrome')
    pg = b.new_page(viewport={'width': 390, 'height': 1400})
    pg.add_init_script(MOCK)
    pg.goto(IDX); pg.wait_for_timeout(800)
    pg.evaluate("refresh()"); pg.wait_for_timeout(300)
    assert pg.is_visible('#appCard'), 'app card'
    txt = pg.inner_text('#appCard'); print(txt)
    assert 'TikTok' in txt and 'Clean' not in txt
    pg.screenshot(path='/tmp/t/home.png', full_page=False)
    pg.click('#appCard .row >> nth=0'); pg.wait_for_timeout(300)
    s = pg.inner_text('#sheetIn'); print(s); assert 'ads.tiktok.com' in s and '36%' in s
    pg.screenshot(path='/tmp/t/sheet.png')
    pg.evaluate("closeSheet();lf='';renderLog()")
    lg = pg.inner_text('#log'); print(lg); assert '📱 TikTok' in lg
    pg.evaluate("renderSrv()"); d = pg.inner_text('#dohLine'); print(d); assert 'مشفّر' in d
    pg.evaluate("appPick(0)"); s2 = pg.inner_text('#sheetIn'); assert 'api.tiktokv.com' in s2 and 'اقطع النت' in s2
    pg.click('#sheetIn .btn.r'); assert pg.evaluate('__fw') == ['com.zhiliaoapp.musically', True]
    pg.evaluate("appsCache=J(M.apps());$('aq').value='';renderApps()")
    pg.evaluate("fwApp('com.game')"); assert pg.evaluate('__fw') == ['com.game', True]
    assert 'النت مقطوع' in pg.inner_text('#apps'), pg.inner_text('#apps')
    f = pg.inner_text('#focusCard'); assert 'ركّز' in f, f
    pg.evaluate("focusSheet()"); pg.click("#sheetIn >> text=ساعة"); assert pg.evaluate('__fg') == [60, '["tiktok"]'], pg.evaluate('__fg')
    pg.evaluate("renderFocus()"); f = pg.inner_text('#focusCard'); print(f); assert 'مركّز لين' in f and 'تيك توك' in f
    pg.screenshot(path='/tmp/t/focus.png')
    pg.evaluate("renderApps()"); ap = pg.inner_text('#apps'); print(ap); assert 'باقي 18 د' in ap
    pg.evaluate("limApp('com.game')"); pg.click("#sheetIn >> text=45 د"); assert pg.evaluate('__lim') == ['com.game', 45]
    sc = pg.inner_text('#statCard'); print(sc); assert 'MB' in sc and 'وفّرتها' in sc
    pg.evaluate("admToggle()"); pg.wait_for_timeout(1700); assert pg.evaluate("$('admSw').classList.contains('on')")
    print('errors', pg.evaluate('__errs')); assert not pg.evaluate('__errs')
    print('UI OK'); b.close()
