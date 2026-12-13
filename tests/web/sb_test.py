# SponsorBlock skip test: a fake www.youtube.com/watch page (routed locally), MB stub returns a segment 2s–8s.
import sys, pathlib
from playwright.sync_api import sync_playwright
INJ = (pathlib.Path(__file__).parent.parent.parent / 'app/assets/inject.js').read_text()
VID = pathlib.Path(sys.argv[1]).read_bytes()
HTML = '<html><body><video id=v muted playsinline width=320></video><script>fetch("/v.mp4").then(r=>r.blob()).then(b=>{v.src=URL.createObjectURL(b)})</script></body></html>'
with sync_playwright() as p:
    b = p.chromium.launch(executable_path='/opt/google/chrome/chrome', args=['--autoplay-policy=no-user-gesture-required'])
    pg = b.new_page()
    def route(r):
        if r.request.url.endswith('/v.mp4'): r.fulfill(body=VID, content_type='video/mp4')
        else: r.fulfill(body=HTML, content_type='text/html')
    pg.route('https://www.youtube.com/**', route)
    pg.goto('https://www.youtube.com/watch?v=abcdefghijk')
    pg.evaluate("""() => { window.__asked=[]; window.__skips=0;
      window.MB = { sb: id => { __asked.push(id); setTimeout(() => __sbSet(id, [[2,8],[15,15.5]]), 50); }, skipped: () => __skips++ };
      window.__sb = true; }""")
    pg.wait_for_function("document.getElementById('v').readyState>=1")
    pg.evaluate(INJ)
    pg.evaluate("document.getElementById('v').play()")
    pg.wait_for_timeout(4500)
    r = pg.evaluate("({t: document.getElementById('v').currentTime, asked: __asked, skips: __skips})")
    print(r)
    assert r['asked'] == ['abcdefghijk'], r
    assert r['skips'] == 1 and r['t'] >= 8, r
    # turned off → no skipping after seeking back to a new segment
    pg.evaluate("window.__sb=false; __sbSet('abcdefghijk', [[9,14]]); document.getElementById('v').currentTime=9.5")
    pg.wait_for_timeout(1200)
    r2 = pg.evaluate("({t: document.getElementById('v').currentTime, skips: __skips})")
    print(r2); assert r2['skips'] == 1 and r2['t'] < 14, r2
    # non-youtube host: never asks
    pg2 = b.new_page()
    pg2.route('https://example.com/**', route)
    pg2.goto('https://example.com/watch?v=abcdefghijk')
    pg2.evaluate("() => { window.__asked=[]; window.MB={sb:id=>__asked.push(id), skipped:()=>0}; }")
    pg2.wait_for_function("document.getElementById('v').readyState>=1"); pg2.evaluate(INJ); pg2.evaluate("document.getElementById('v').play()"); pg2.wait_for_timeout(1500)
    assert pg2.evaluate("__asked.length") == 0
    print('SB OK')
    b.close()
