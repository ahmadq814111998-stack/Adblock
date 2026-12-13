# 8.1: YouTube "Video paused. Continue watching?" gets answered and the video plays again.
import sys, pathlib
from playwright.sync_api import sync_playwright
INJ = (pathlib.Path(__file__).parent.parent.parent / 'app/assets/inject.js').read_text()
VID = pathlib.Path(sys.argv[1]).read_bytes()
HTML = '''<html><body><video id=v muted playsinline width=320></video>
<script>fetch("/v.mp4").then(r=>r.blob()).then(b=>{v.src=URL.createObjectURL(b)});
function showDlg(){var d=document.createElement('yt-confirm-dialog-renderer');d.style.cssText='position:fixed;top:10px;left:10px;display:block;background:#fff';
d.innerHTML='<div>Video paused. Continue watching?</div><div id=confirm-button><button onclick="window.__yes=1;this.closest(\\'yt-confirm-dialog-renderer\\').remove()">Yes</button></div>';document.body.appendChild(d);v.pause()}</script></body></html>'''
with sync_playwright() as p:
    b = p.chromium.launch(executable_path='/opt/google/chrome/chrome', args=['--autoplay-policy=no-user-gesture-required'])
    pg = b.new_page()
    pg.route('https://www.youtube.com/**', lambda r: r.fulfill(body=VID, content_type='video/mp4') if r.request.url.endswith('/v.mp4') else r.fulfill(body=HTML, content_type='text/html'))
    pg.goto('https://www.youtube.com/watch?v=abcdefghijk')
    pg.wait_for_function("document.getElementById('v').readyState>=1")
    pg.evaluate("window.MB={sb:()=>0,skipped:()=>0}"); pg.evaluate(INJ)
    pg.evaluate("v.play()"); pg.wait_for_timeout(500)
    pg.evaluate("showDlg()"); pg.wait_for_timeout(3800)
    r = pg.evaluate("({yes: window.__yes||0, paused: v.paused, lact: Date.now()-(window._lact||0)})"); print(r)
    assert r['yes'] == 1 and not r['paused'] and r['lact'] < 4000, r
    print('CONTINUE OK'); b.close()
