# 8.5 UI: ✅ health card (settings + home banner) and 🐞 crash prompt.
import pathlib
from playwright.sync_api import sync_playwright
IDX = 'file://' + str((pathlib.Path(__file__).parent.parent.parent / 'app/assets/index.html').resolve())
MOCK = r"""
window.__errs=[];window.addEventListener('error',e=>__errs.push(e.message));window.__calls=[];
var H=[{id:'vpn',label:'🛡️ المانع شغّال',ok:true,why:'',fix:'vpn'},{id:'battery',label:'🔋 البطارية ما توقّف المانع',ok:false,why:'توفير البطارية ممكن يطفّي المانع',fix:'battery'},
 {id:'usage',label:'📊 إذن الاستخدام',ok:false,why:'يحتاجه استهلاك النت',fix:'usage',need:false},{id:'nf',label:'🔕 إذن قراءة الإشعارات',ok:false,why:'الفلتر ما يشتغل',fix:'nf'}];
var known={state:()=>JSON.stringify({on:true}),stats:()=>'{"days":[],"top":[],"total":0}',appStats:()=>'[]',appsSupported:()=>true,hasPin:()=>false,
 log:()=>'[]',servers:()=>'[]',lists:()=>'[]',custom:()=>'{"allow":[],"block":[]}',schedule:()=>'{"groups":[],"fgroups":[]}',limits:()=>'{}',upd:()=>'{}',version:()=>'8.5',
 health:()=>JSON.stringify(H),fix:(id)=>{__calls.push(['fix',id]);H.forEach(x=>{if(x.id===id)x.ok=true})},crashState:()=>JSON.stringify({n:2,at:Date.now(),isNew:!window.__seen}),
 crashSeen:()=>{window.__seen=1},sendReport:(h,t)=>__calls.push(['rep',h,t])};
window.M=new Proxy({}, {get:(t,k)=>known[k]||(()=>'')});
"""
with sync_playwright() as p:
    b = p.chromium.launch(executable_path='/opt/google/chrome/chrome')
    pg = b.new_page(viewport={'width': 390, 'height': 900})
    pg.add_init_script(MOCK)
    pg.goto(IDX); pg.wait_for_timeout(500); pg.evaluate("refresh()"); pg.wait_for_timeout(200)
    h = pg.inner_text('#hcHome'); print(h); assert 'طفى قبل شوي' in h and '2 أشياء' in h and 'إذن الاستخدام' not in h
    pg.screenshot(path='/tmp/t/hchome.png')
    pg.click("#hcHome >> text=انسخ التقرير"); r = [c for c in pg.evaluate('__calls') if c[0] == 'rep'][0]; print(r[2]); assert r[1] == 'copy' and '❌ 🔋' in r[2]
    pg.click("#hcHome >> text=لاحقاً"); assert 'طفى' not in pg.inner_text('#hcHome')
    pg.click("#hcHome >> text=صلّحه >> nth=0"); assert ['fix', 'battery'] in pg.evaluate('__calls')
    pg.evaluate("show('dns');__hc=null;refresh()"); pg.wait_for_timeout(200)
    c = pg.inner_text('#hcCard'); print(c); assert '⚪' in c and 'طفى 2 مرة' in c
    pg.screenshot(path='/tmp/t/hc.png')
    print('errors', pg.evaluate('__errs')); assert not pg.evaluate('__errs'); print('OK')
