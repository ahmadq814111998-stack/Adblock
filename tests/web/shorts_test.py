# 8.0: Shorts hidden + /shorts/ID → /watch, tracking params removed from the address bar.
import pathlib
from playwright.sync_api import sync_playwright
INJ = (pathlib.Path(__file__).parent.parent.parent / 'app/assets/inject.js').read_text()
FEED = '''<html><body><ytm-pivot-bar-item-renderer id=piv><div class="pivot-shorts">Shorts</div></ytm-pivot-bar-item-renderer>
<ytm-reel-shelf-renderer id=shelf>shorts shelf</ytm-reel-shelf-renderer>
<ytm-video-with-context-renderer id=sv><a href="/shorts/abcdefghijk">a short</a></ytm-video-with-context-renderer>
<ytm-video-with-context-renderer id=nv><a href="/watch?v=abcdefghijk">normal</a></ytm-video-with-context-renderer></body></html>'''
with sync_playwright() as p:
    b = p.chromium.launch(executable_path='/opt/google/chrome/chrome')
    pg = b.new_page()
    pg.route('https://m.youtube.com/**', lambda r: r.fulfill(body=FEED, content_type='text/html'))
    pg.goto('https://m.youtube.com/?utm_source=x&si=abc&keep=1')
    pg.evaluate("window.__nosh=true"); pg.evaluate(INJ); pg.wait_for_timeout(1800)
    vis = pg.evaluate("['piv','shelf','sv','nv'].map(i=>getComputedStyle(document.getElementById(i)).display!=='none')")
    print(vis, pg.url); assert vis == [False, False, False, True]
    assert pg.url == 'https://m.youtube.com/?keep=1', pg.url
    pg.goto('https://m.youtube.com/shorts/abcdefghijk')
    pg.evaluate("window.__nosh=true"); pg.evaluate(INJ); pg.wait_for_timeout(800)
    print(pg.url); assert pg.url == 'https://m.youtube.com/watch?v=abcdefghijk'
    # toggle off → nothing hidden
    pg.goto('https://m.youtube.com/'); pg.evaluate(INJ); pg.wait_for_timeout(300)
    assert pg.evaluate("getComputedStyle(document.getElementById('shelf')).display") != 'none'
    print('SHORTS OK'); b.close()
