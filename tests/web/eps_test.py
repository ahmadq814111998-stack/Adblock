# 8.7 📚 all episodes: __eplist picks the series list (not sidebar shows / pagination), __grabinfo finds watch + file links,
# __cmd('grab') clicks a "server" tab, then plays the cross-origin player muted and reports its src via MB.media(..,'__src').
# usage: python3 eps_test.py v.mp4
import sys, pathlib, json
from playwright.sync_api import sync_playwright
INJ = (pathlib.Path(__file__).parent.parent.parent / 'app/assets/inject.js').read_text()
VID = pathlib.Path(sys.argv[1]).read_bytes()
STUB = "<script>window.__got=[];window.MB={media:function(j,t){__got.push([JSON.parse(j)[0],t])},frame:function(){},video:function(){},wall:function(){},skipped:function(){}};window.__autonext=false;</script>"
eps = ''.join('<a href="/series/x-ep-%d/">الحلقة %d</a> ' % (i, i) for i in range(1, 13))
side = ('<aside><a href="/other-show-ep-5/">مسلسل ثاني الحلقة 5</a><a href="/third-ep-9/">مسلسل ثالث الحلقة 9</a>'
        '<a href="/page/2/">page 2</a><a href="https://ads.example.net/x-ep-3">الحلقة 3</a></aside>')
SERIES = '<html><head><meta charset=utf-8><title>مسلسل اكس</title></head><body><h1>مسلسل اكس</h1>' + side + '<div class=eps>' + eps + '</div></body></html>'
EP = ('<html><head><meta charset=utf-8><title>مسلسل اكس الحلقة 4</title>' + STUB + '</head><body><h1>مسلسل اكس الحلقة 4</h1>'
      '<a href="/series/x-ep-4/watch/">مشاهدة</a> <a href="/files/x4.mp4">تحميل</a>'
      '<ul><li onclick="document.getElementById(\'box\').innerHTML=\'<iframe src=https://player.test/embed/4 width=400 height=240></iframe>\'">سيرفر 1</li></ul><div id=box></div>'
      + side + '<div class=eps>' + eps + '</div></body></html>')
PLAYER = ('<html><head>' + STUB.replace('window.__got=[];', '') .replace('__got.push', 'parent.postMessage({rep:[JSON.parse(j)[0],t]},"*");void') + '<script>' + INJ + '</script></head><body style=margin:0>'
          '<video id=v playsinline src="https://player.test/media/ep4.mp4" width=400></video><div class="vjs-big-play-button">▶</div></body></html>')
with sync_playwright() as p:
    b = p.chromium.launch(executable_path='/opt/google/chrome/chrome', args=['--autoplay-policy=document-user-activation-required'])
    pg = b.new_page()
    def site(r):
        u = r.request.url
        r.fulfill(body=SERIES if u.endswith('/series/') else EP, content_type='text/html; charset=utf-8')
    def player(r):
        u = r.request.url
        if u.endswith('.mp4'): r.fulfill(body=VID, content_type='video/mp4')
        else: r.fulfill(body=PLAYER, content_type='text/html; charset=utf-8')
    pg.route('https://site.test/**', site); pg.route('https://player.test/**', player)

    pg.goto('https://site.test/series/'); pg.evaluate(INJ)
    l = json.loads(pg.evaluate('__eplist()'))
    print(len(l), l[0], l[-1])
    assert [e['n'] for e in l] == list(range(1, 13)), l
    assert all('/series/x-ep-' in e['u'] for e in l), l

    pg.goto('https://site.test/series/x-ep-4/'); pg.evaluate(INJ)
    pg.evaluate("window.addEventListener('message',function(e){if(e.data&&e.data.rep)__got.push(e.data.rep)})")
    l2 = json.loads(pg.evaluate('__eplist()')); assert len(l2) == 12, l2
    gi = json.loads(pg.evaluate('__grabinfo()')); print(gi)
    assert gi['w'].endswith('/series/x-ep-4/watch/') and gi['f'][0].endswith('/files/x4.mp4'), gi
    got = None
    for step in range(1, 12):
        pg.evaluate('__cmd("grab", %d)' % step); pg.wait_for_timeout(700)
        got = pg.evaluate('__got')
        if any(t == '__src' for _, t in got): break
    print('step', step, got)
    assert any(u.endswith('/media/ep4.mp4') and t == '__src' for u, t in got), got
    fr = [f for f in pg.frames if 'player.test' in f.url][0]
    st = fr.evaluate("({m: v.muted, vol: v.volume, p: !v.paused})"); print(st)
    # 11.1: not muted (some players then skip the sound track) but silent: volume 0
    assert (not st['m']) and st['vol'] == 0 and st['p'], st
    print('EPS OK')
    b.close()
