# 9.8 server picker: __servers() lists the tabs next to «سيرفرات المشاهدة» (topcinema layout), not episode links;
# grab with __wantSrv clicks that tab on step 1 and tells Java to forget the default server's video (__reset).
import pathlib, json
from playwright.sync_api import sync_playwright
INJ = (pathlib.Path(__file__).parent.parent.parent / 'app/assets/inject.js').read_text()
STUB = "<script>window.__got=[];window.MB={media:function(j,t){__got.push([j,t])},frame:function(){},video:function(){},wall:function(){},skipped:function(){}};window.__autonext=false;</script>"
eps = ''.join('<a href="/x-ep-%d/watch/"><em>%d</em> الحلقة</a>' % (i, i) for i in range(1, 11))
PAGE = ('<html><head><meta charset=utf-8><title>مسلسل اكس الحلقة 6</title>' + STUB + '</head><body>'
        '<a href="/x-ep-6/">عودة للتفاصيل</a><a href="/x-ep-6/download/">تحميل الان</a>'
        '<div class=srv><h2>سيرفرات المشاهدة</h2><ul>'
        '<li onclick="window.__clicked=\'VideoTube\'"><i></i><span>VideoTube</span></li>'
        '<li onclick="window.__clicked=\'UpDown\'"><i></i><span>UpDown</span></li>'
        '<li onclick="window.__clicked=\'Streamtape\'"><i></i><span>Streamtape</span></li>'
        '<li onclick="window.__clicked=\'Mixdrop\'"><i></i><span>Mixdrop</span></li></ul>'
        '<iframe src="about:blank"></iframe>'
        '<div class=season><h3>الموسم 1</h3><div>' + eps + '</div></div></div></body></html>')
with sync_playwright() as p:
    b = p.chromium.launch(executable_path='/opt/google/chrome/chrome')
    pg = b.new_page()
    pg.route('https://site.test/**', lambda r: r.fulfill(body=PAGE, content_type='text/html; charset=utf-8'))
    pg.goto('https://site.test/x-ep-6/watch/'); pg.evaluate(INJ)
    sv = json.loads(pg.evaluate('__servers()')); print(sv)
    assert sv == ['VideoTube', 'UpDown', 'Streamtape', 'Mixdrop'], sv
    pg.evaluate("window.__wantSrv='UpDown';__cmd('grab',1)")
    assert pg.evaluate('window.__clicked') == 'UpDown'
    assert ['[]', '__reset'] in pg.evaluate('__got'), pg.evaluate('__got')
    pg.evaluate("window.__clicked='';__cmd('grab',5)")
    assert pg.evaluate('window.__clicked') == '', 'clicked twice'
    # 11.1: his server gave silent files → next one that isn't on the bad list
    pg.goto('https://site.test/x-ep-6/watch/'); pg.evaluate(INJ)
    pg.evaluate("window.__badSrv=['VideoTube','UpDown'];window.__wantSrv='UpDown';__cmd('grab',1)")
    assert pg.evaluate('window.__clicked') == 'Streamtape', pg.evaluate('window.__clicked')
    assert any(t == '__srvused' for _, t in pg.evaluate('__got')), pg.evaluate('__got')
    # 11.3: nothing found on that server → next untried, not-bad server at step 9
    pg.goto('https://site.test/x-ep-6/watch/'); pg.evaluate(INJ)
    pg.evaluate("window.__badSrv=['VideoTube'];window.__wantSrv='UpDown';__cmd('grab',1)")
    assert pg.evaluate('window.__clicked') == 'UpDown'
    pg.evaluate("window.__clicked='';__cmd('grab',9)")
    assert pg.evaluate('window.__clicked') == 'Streamtape', pg.evaluate('window.__clicked')
    pg.evaluate("window.__clicked='';__cmd('grab',15)")
    assert pg.evaluate('window.__clicked') == 'Mixdrop', pg.evaluate('window.__clicked')
    pg.evaluate("window.__clicked='';window.__found=true;__cmd('grab',21)")
    assert pg.evaluate('window.__clicked') == ''
    print('OK')
    b.close()
