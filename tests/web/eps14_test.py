# 14.0 «حلقة غلط»: series page with two seasons (same «الحلقة N» text) + sidebar of another show;
# __eplist must keep this season only, __grabinfo must not take a «شاهد الحلقة 7» sidebar link.
import json
from playwright.sync_api import sync_playwright
def ln(slug, n, txt=None): return '<a href="/%s-%d/">%s</a> ' % (slug, n, txt or 'الحلقة %d' % n)
s1 = ''.join(ln('مسلسل-اكس-الموسم-الاول-الحلقة', i) for i in range(1, 11))
s2 = ''.join(ln('مسلسل-اكس-الموسم-الثاني-الحلقة', i) for i in range(1, 9))
side = ''.join(ln('مسلسل-واي-الحلقة', i) for i in (3, 5))
PAGE = lambda title, body: '<html><head><meta charset=utf-8><title>%s</title></head><body><h1>%s</h1>%s</body></html>' % (title, title, body)
EP = PAGE('مسلسل اكس الموسم الثاني الحلقة 4', '<aside>' + side + '<a href="/مسلسل-اكس-الموسم-الثاني-الحلقة-7/watch/">شاهد الحلقة 7</a></aside>'
          '<div>' + s1 + '</div><div>' + s2 + '</div><a href="/مسلسل-اكس-الموسم-الثاني-الحلقة-4/watch/">مشاهدة</a>')
SER = PAGE('مسلسل اكس الموسم الثاني', '<aside>' + side + '</aside><div>' + s2 + '</div><div>' + s1 + '</div>')
INJ = open(__file__.rsplit('/', 3)[0] + '/app/assets/inject.js', encoding='utf-8').read()
with sync_playwright() as p:
    b = p.chromium.launch(executable_path='/opt/google/chrome/chrome'); pg = b.new_page()
    pg.route('https://site.test/**', lambda r: r.fulfill(body=SER if 'series' in r.request.url else EP, content_type='text/html; charset=utf-8'))
    pg.goto('https://site.test/مسلسل-اكس-الموسم-الثاني-الحلقة-4/'); pg.evaluate(INJ)
    l = json.loads(pg.evaluate('__eplist()'))
    print([(e['n'], e['u'][-30:]) for e in l][:3], len(l))
    assert [e['n'] for e in l] == list(range(1, 9)) and all('الثاني' in __import__('urllib.parse').parse.unquote(e['u']) for e in l), l
    gi = json.loads(pg.evaluate('__grabinfo()')); print(gi)
    assert __import__('urllib.parse').parse.unquote(gi['w']).endswith('الحلقة-4/watch/') and gi['n'] == 4, gi
    pg.goto('https://site.test/series/مسلسل-اكس-الموسم-الثاني/'); pg.evaluate(INJ)
    l = json.loads(pg.evaluate('__eplist()'))
    assert [e['n'] for e in l] == list(range(1, 9)) and all('الثاني' in __import__('urllib.parse').parse.unquote(e['u']) for e in l), l
    print('EPS14 OK'); b.close()
