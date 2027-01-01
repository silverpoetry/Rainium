"""Loopback-only Chromium smoke fixtures. No repository files served except viewport-edges."""
from __future__ import annotations

import hashlib
import json
import re
import secrets
import threading
from contextlib import contextmanager
from http.cookies import SimpleCookie
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import parse_qs, urlsplit

VIEWPORT = (Path(__file__).resolve().parents[1] / "fixtures" / "viewport-edges.html").read_bytes()
FILE = (b"Rainium authenticated attachment\n" + bytes(range(256))) * 1024
DIGEST = hashlib.sha256(FILE).hexdigest()
TILE = b"""<svg xmlns="http://www.w3.org/2000/svg" width="240" height="180" viewBox="0 0 240 180">
<rect width="240" height="180" fill="#125261"/><circle cx="120" cy="90" r="52" fill="#ffd575"/></svg>"""
PICTURE = b"""<!doctype html><meta charset=utf-8>
<meta name=viewport content="width=device-width,initial-scale=1"><title>Rainium image check</title>
<h2>Long press image</h2><img src="/lab/rainium-tile.svg" alt="test tile">"""
INPUTS = b"""<!doctype html><meta charset=utf-8>
<meta name=viewport content="width=device-width,initial-scale=1"><title>Rainium inputs</title>
<style>body{margin:0}form{margin:0}input,select,button,a,output{box-sizing:border-box;
display:block;height:56px;width:100%;font:17px/54px system-ui;text-align:center}</style>
<select onchange="out.value=this.value"><optgroup label="Demo">
<option>First</option><option disabled>Locked</option><option>Second</option></optgroup></select>
<input type=date value="2026-03-26" onchange="out.value=this.value">
<input type=time value="16:30" onchange="out.value=this.value">
<input type=color value="#ffaa00" list="palette" onchange="out.value=this.value">
<datalist id=palette><option value="#366aa2">Blue</option></datalist>
<button onclick="out.value=prompt('Type a value','Rainium')">Web prompt</button>
<form method=post action="/lab/land?kind=form"><input type=hidden name=proof value=one>
<button>Submit then reload</button></form>
<a href="/lab/login">HTTP login</a>
<button onclick="navigator.usb.requestDevice({filters:[]}).catch(()=>out.value='cancelled')">USB request</button>
<output id=out>Waiting</output>
<select multiple onchange="out.value=Array.from(this.selectedOptions,o=>o.value).join()">
<option selected>First</option><option selected disabled>Locked</option><option>Second</option></select>"""
# Fixed light margins let the screenshot check distinguish a clipped toolbar
# shadow from website content. Visit the dark link and go back to show Forward.
TOOLBAR = b"""<!doctype html><meta charset=utf-8>
<meta name=viewport content="width=device-width,initial-scale=1"><meta name=theme-color content="#f7f8fa">
<title>Rainium | Toolbar contrast</title>
<style>html{background:#f7f8fa;font:18px system-ui;color:#222}body{height:660vh;margin:0}
h3{margin:0;padding:24vh 18vw}a{display:block;color:#4880bf;font-size:1rem;padding:2em 0}</style>
<h3>Rainium<a href="/lab/toolbar-dark">Details</a></h3>"""
SELECTION = """<!doctype html><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>Rainium | Selection</title>
<style>
body { margin:0; color:#171717; background:white; font:18px/28px sans-serif }
p,input { position:absolute; margin:0; left:40px }
p { right:0 }
input { font:18px/28px sans-serif; top:431px; width:70%; padding:8px }
a { color:inherit }
output { position:absolute; top:132px; left:24px; padding:6px; font:14px/21px monospace;
         background:#eee; pointer-events:none; user-select:none; white-space:pre }
</style>
<p style="top:8px">There is a browser window</p>
<p style="top:66px;left:0">Rainium 文字选择和复制</p>
<output></output>
<p style="top:231px">Rainium browser selection</p>
<p style="top:310px;left:17px">地址栏和<a href="/lab/next">标签页的导航工具</a>示例<br>跨行选择，拖动右边手柄。</p>
<p style="bottom:2px">Bottom browser selection</p>
<input value="Sample editing">
<script>
const report = document.querySelector("output");
let touches = 0;
function update() {
    const text = getSelection().toString().trim();
    const expected = ["browser", "Rainium browser", "browser selection", "Rainium browser selection"];
    const colors = ["#fed75b", "#31b590", "#eb9350", "#9955ab"];
    report.style.background = colors[expected.indexOf(text)] || "#eeeeee";
    report.textContent = innerWidth + "x" + innerHeight + " touches=" + touches +
        "\\nLength " + text.length + " " + text.slice(0, 20);
}
document.addEventListener("selectionchange", update);
document.addEventListener("touchstart", () => { ++touches; update(); }, {passive:true});
window.addEventListener("resize", update);
update();
</script>""".encode("utf-8")

# A canvas-only colour change must damage the part below the layout
# viewport even while the GPU is swapping frames for an unrelated animation.
CANVAS_EDGE = b"""<!doctype html><meta charset=utf-8>
<meta name=viewport content="width=device-width,initial-scale=1">
<title>Rainium | Root canvas</title>
<style>
html{background:black}
html.lit{background:white}
body{margin:0;height:100vh}
html.long body{height:200vh}
html.locked,html.locked body{height:100%;overflow:hidden}
i{position:absolute;top:24%;left:42%;width:48px;height:48px;border:6px solid #1f93dd;
  border-right-color:transparent;border-radius:50%;will-change:transform;animation:rotate .9s linear infinite}
@keyframes rotate{to{transform:rotate(360deg)}}
</style><i></i>
<script>
const root=document.documentElement;
const layout=new URLSearchParams(location.search).get('layout');
if(layout==='long'||layout==='locked')root.classList.add(layout);
setTimeout(()=>root.classList.add('lit'),1000);
setTimeout(()=>root.classList.remove('lit'),2650);
setTimeout(()=>root.classList.add('lit'),2900);
</script>"""

THEME_EDGE = b"""<!doctype html><meta charset=utf-8>
<meta name=viewport content="width=device-width,initial-scale=1">
<meta name=theme-color content="#fafafa"><title>Rainium | Web appearance</title>
<style>
body{margin:0;font:18px system-ui;background:#fafafa;color:#151515;min-height:300vh}
button{margin:4px;padding:12px;border:0;border-radius:20px}
footer{position:fixed;inset:auto 0 0;height:60px;background:#fafafa;color:#222}
body.dark footer,body.dark{background:#121212;color:#fff}
html[data-darkreader-mode] body{color:#f2f2f2;background:#20384c}
</style>
<button id=pulse>Pulse</button><button id=change>Theme</button>
<button id=reader>Reader</button><button id=bar>Bar</button>
<p>System theme and fixed footer</p><output></output>
<footer>Home &nbsp; Explore &nbsp; Messages</footer>
<script>
const root=document.documentElement,body=document.body,meta=document.querySelector('meta[name=theme-color]');
const out=document.querySelector('output');
function show(){out.textContent=(matchMedia('(prefers-color-scheme: dark)').matches?'Night':'Day')+' / '+innerHeight}
show();onresize=show;
function theme(){
 const dark=body.classList.toggle('dark');
 meta.content=dark?'#121212':'#fafafa';
}
const footer=document.querySelector('footer');
const barPulse=new URLSearchParams(location.search).get('pulse')==='bar';
if(barPulse)footer.style.cssText='background:#121212;color:white';
function toggleBar(){footer.hidden=!footer.hidden}
document.querySelector('#change').onclick=theme;
document.querySelector('#pulse').onclick=e=>{
 e.target.disabled=true;let n=0;
 const t=setInterval(()=>{if(barPulse)toggleBar();else theme();if(++n===24){clearInterval(t);e.target.disabled=false}},115)
};
document.querySelector('#reader').onclick=()=>{
 if(root.hasAttribute('data-darkreader-mode'))root.removeAttribute('data-darkreader-mode');
 else root.setAttribute('data-darkreader-mode','dynamic');
};
document.querySelector('#bar').onclick=toggleBar;
</script>"""

WINDOW_EDGE = b"""<!doctype html><meta charset=utf-8>
<meta name=viewport content="width=device-width,initial-scale=1">
<title>Rainium | Window geometry</title>
<style>
*{box-sizing:border-box}body{margin:0;font:18px system-ui}
header{height:180px;background:linear-gradient(90deg,#176c88 10%,#74c5c6 65%,#edbb75)}
button{border:none;background:#cf3569;width:90px;height:40px;padding:0;color:white}
main{height:300vh;background:repeating-linear-gradient(#a2ebd5 0 42px,#529ed8 42px 84px)}
footer{position:fixed;bottom:0;right:0}output{position:fixed;left:15%;bottom:20%;background:white;color:black}
body.stuck header{position:sticky;top:0;height:68px}
</style>
<header><button id=first>Top</button></header><main></main>
<footer><button id=last>Bottom</button></footer><output></output>
<script>
if(location.search=='?sticky')document.body.className='stuck';
const label=document.querySelector('output');
function show(name){label.textContent=name+' '+innerWidth+' x '+innerHeight+' @ '+scrollY}
for(const button of document.querySelectorAll('button'))button.onclick=()=>{
  button.style.background='#289753';show(button.id)
};
show('Ready');onscroll=()=>show('Scroll');
</script>"""
APP_LINKS = b"""<!doctype html><meta charset=utf-8>
<meta name=viewport content="width=device-width,initial-scale=1"><title>App link checks</title>
<style>body{margin:0}a,button{box-sizing:border-box;display:block;width:100%;height:64px;
font:18px/64px system-ui;text-align:center;border:0;border-bottom:1px solid #bbb}</style>
<a href="http://localhost:PORT/lab/only">Website with matching apps</a>
<a href="rainiumcheck://demo/one">Two matching apps</a>
<a href="rainiumonly://demo/two">Single matching app</a>
<a href="intent://demo/three#Intent;scheme=rainiumcheck;package=org.example.rainium.appchecktwo;end">Named app</a>
<a href="intent://demo/four#Intent;scheme=rainiumcheck;package=org.example.rainium.missing;S.browser_fallback_url=http%3A%2F%2F127.0.0.1%3APORT%2Flab%2Fonly;end">Missing app with fallback</a>
<a href="rainiummissing://demo/test">Missing app</a>
<a href="rainiumcheck://demo/tab" target="_blank">App from child</a>
<a href="http://localhost:PORT/lab/apps">Other site</a>
<a href="http://localhost:PORT/lab/only" target="_blank">Website from child</a>
<script>setTimeout(()=>{location.href="rainiumonly://demo/automatic"},400)</script>"""
LINKS = b"""<!doctype html><meta charset=utf-8>
<meta name=viewport content="width=device-width,initial-scale=1"><title>Window links</title>
<style>body{margin:0}a,button{box-sizing:border-box;display:block;width:100%;height:64px;
font:18px/64px system-ui;text-align:center;border:0;border-bottom:1px solid #bbb}form{margin:0}</style>
<a href="/lab/land?kind=same">Same tab</a>
<a href="/lab/land?kind=blank" target="_blank">New tab</a>
<a href="/lab/land?kind=noopener" target="_blank" rel="noopener noreferrer">No opener</a>
<button onclick="window.open('/lab/land?kind=script','_blank')">New window</button>
<button onclick="const w=window.open('about:blank'); if(w)w.location='/lab/land?kind=late'">Blank then navigate</button>
<form method=post action="/lab/land?kind=form" target="_blank">
<input type=hidden name=proof value=one><button>POST in new tab</button></form>
<a href="/lab/redirect" target="_blank">Cross-site redirect</a>
<button onclick="window.open('/lab/land?kind=popup','demo','popup,width=360,height=420')">Popup</button>
<a href="/lab/land?kind=opener" target="_blank" rel="opener">With opener</a>
<script>window.open('/lab/land?kind=automatic','_blank');</script>"""
HTML = b"""<!doctype html><meta charset=utf-8>
<meta name=viewport content="width=device-width,initial-scale=1">
<title>Rainium local check</title>
<style>body{margin:2rem;font:18px system-ui}a,button{padding:.75rem;display:block;margin:1rem 0}</style>
<h1>Rainium</h1><p id=result></p><a id=next href="/lab/next">Next page</a>
<a id=edges href="/lab/edges?top=fixed&amp;bottom=fixed&amp;fit=cover">Viewport</a>
<a id=save href="/lab/protected">Authenticated attachment</a>
<form action="/lab/post" method=post><input type=hidden name=proof value=one>
<button id=post>Download once by POST</button></form>
<button id=blob>Save blob</button><button id=dnr>Check extension rule</button>
<script>
const statusLabel = document.getElementById('result');
statusLabel.textContent = 'JS ' + location.pathname;
document.getElementById('blob').onclick = () => {
  const a = document.createElement('a');
  const url = URL.createObjectURL(new Blob(['Rainium local blob\\n'], {type:'application/octet-stream'}));
  a.href = url; a.download = 'rainium-lab-blob.bin'; a.click();
  setTimeout(() => URL.revokeObjectURL(url), 30000);
};
document.getElementById('dnr').onclick = async () => {
  try { statusLabel.textContent = 'HTTP ' + (await fetch('/lab/dnr-test')).status; }
  catch { statusLabel.textContent = 'Request blocked'; }
};
requestAnimationFrame(() => requestAnimationFrame(() => {
  document.body.dataset.ready = 'yes';
  let before = 'blocked';
  try {
    const marker = localStorage.getItem('rainium-synthetic-probe');
    before = ['normal', 'private'].includes(marker) ? marker : 'empty';
    const seed = new URLSearchParams(location.search).get('seed');
    if (['normal', 'private'].includes(seed)) localStorage.setItem('rainium-synthetic-probe',seed);
  } catch {}
  fetch('/lab/ready', {method:'POST', body:location.pathname + ':' + before});
}));
</script>"""


# Collect the fixture's existing settled measurements on this isolated origin only.
MEASURED = VIEWPORT.replace(b'records.push(entry);', b"""
      records.push(entry);
      fetch('/lab/metrics', {method:'POST',body:JSON.stringify(entry)});
""")
METRICS = {'event','y','inner','layout','visual','svh','lvh','dvh','safe','top','bottom','last'}


VIDEO = b"""<!doctype html><meta charset="utf-8">
<meta name=viewport content="width=device-width,initial-scale=1">
<title>Rainium AVC test</title>
<style>body{margin:0;background:#f1f5fb;color:#12333c;font:18px system-ui}
header{background:#087667;padding:12px;color:white}video{display:block;width:100%}p{margin:16px}</style>
<header>Rainium &middot; H.264</header>
<video id=v controls playsinline loop muted autoplay title="Test pattern" src="/lab/avc.mp4"></video>
<p id=report>Waiting for decoded frames</p>
<button onclick="alert('Dialog test')">Dialog</button>
<script>
const v=document.querySelector('video');
const component=new URLSearchParams(location.search).get('component');
if(component==='closed'||component==='open'){
  const host=document.createElement('div');
  v.replaceWith(host);
  v.style.width='100%';
  host.attachShadow({mode:component}).append(v);
  if(typeof globalThis.__rainiumShadowVideos!=='undefined') throw Error('Unexpected page binding');
}
function report(state) {
  document.getElementById('report').textContent=state;
  fetch('/lab/playback', {method:'POST', body:state});
}
v.addEventListener('error',()=>report('error '+v.error.code));
let count = 0;
function presented(now, meta) {
  count++;
  if ([1,15,45].includes(count)) report('frame '+count+' '+meta.width+' '+meta.height+' '+Math.round(meta.mediaTime*1000));
  if (count < 45) v.requestVideoFrameCallback(presented);
}
v.requestVideoFrameCallback(presented);
</script>"""


class LabSite:
    def __init__(self, clip=None):
        self.clip = clip
        self.token = secrets.token_hex(16)
        self.events = []
        self._lock = threading.Lock()

    def record(self, method, path, status, size, details):
        with self._lock:
            self.events.append(dict(method=method, path=path, status=status, size=size, **details))

    def snapshot(self):
        with self._lock:
            return self.events.copy()

    def handler(self):
        site = self

        class Request(BaseHTTPRequestHandler):
            def log_message(self, *_):
                pass

            def _respond(self, code, body=b"", mime="text/plain", headers=()):
                site.record(self.command, self.resource, code, len(body), self.details)
                self.send_response(code)
                self.send_header("Content-Type", mime)
                self.send_header("Content-Length", str(len(body)))
                self.send_header("Cache-Control", "no-store")
                self.send_header("X-Content-Type-Options", "nosniff")
                for name, value in headers:
                    self.send_header(name, value)
                self.end_headers()
                self.wfile.write(body)

            def do_GET(self):
                self._handle()

            def do_POST(self):
                self._handle()

            def _handle(self):
                url = urlsplit(self.path)
                self.resource = "<unmatched>"
                self.details = {}
                if self.headers.get("Host") not in self.server.hosts:
                    return self._respond(400)
                if not re.fullmatch(r"/lab/(index|next|edges|protected|post|ready|metrics|dnr-test|media|avc[.]mp4|playback|picture|toolbar|toolbar-dark|theme-edge|canvas-edge|window-edge|selection|apps|only|inputs|login|links|land|redirect|file-review|sample[.](?:apk|txt|dex|jar|sh|dng)|rainium-tile[.]svg)", url.path):
                    return self._respond(404)
                self.resource = url.path
                is_post = self.command == "POST"
                if url.path != "/lab/land" and is_post != (url.path in ("/lab/post", "/lab/ready", "/lab/metrics", "/lab/playback")):
                    return self._respond(405)
                data = b""
                if is_post:
                    raw = self.headers.get("Content-Length", "")
                    if not raw.isdigit() or len(raw) > 4 or int(raw) > 1024:
                        return self._respond(413)
                    data = self.rfile.read(int(raw))
                if url.path == "/lab/playback":
                    if not re.fullmatch(rb"(frame [0-9]{1,3} [0-9]{1,4} [0-9]{1,4} [0-9]{1,6}|error [1-4])", data):
                        return self._respond(400)
                    self.details = {"playback": data.decode("ascii")}
                    return self._respond(204)
                if url.path == "/lab/canvas-edge":
                    return self._respond(200, CANVAS_EDGE, "text/html; charset=utf-8")
                if url.path == "/lab/theme-edge":
                    return self._respond(200, THEME_EDGE, "text/html; charset=utf-8")
                if url.path == "/lab/media" and site.clip:
                    return self._respond(200, VIDEO, "text/html; charset=utf-8")
                if url.path == "/lab/avc.mp4" and site.clip:
                    size = len(site.clip)
                    headers = (("Accept-Ranges", "bytes"),)
                    requested = self.headers.get("Range")
                    if not requested:
                        return self._respond(200, site.clip, "video/mp4", headers)
                    parts = re.fullmatch(r"bytes=([0-9]{1,10})-([0-9]{0,10})", requested)
                    if not parts:
                        return self._respond(416)
                    first, last = int(parts[1]), min(int(parts[2] or size), size - 1)
                    if first > last:
                        return self._respond(416)
                    return self._respond(206, site.clip[first:last + 1], "video/mp4",
                                         headers + (("Content-Range", f"bytes {first}-{last}/{size}"),))
                if url.path in ("/lab/media", "/lab/avc.mp4"):
                    return self._respond(404)
                if url.path == "/lab/ready":
                    if not re.fullmatch(rb"/lab/(index|next)(:(normal|private|empty|blocked))?", data):
                        return self._respond(400)
                    path, _, profile = data.decode("ascii").partition(":")
                    self.details = {"document": path, "before": profile}
                    return self._respond(204)
                if url.path == "/lab/metrics":
                    try:
                        metrics = json.loads(data)
                    except (ValueError, UnicodeError, RecursionError):
                        return self._respond(400)
                    if not isinstance(metrics, dict) or set(metrics) != METRICS:
                        return self._respond(400)
                    self.details = {"geometry": metrics}
                    return self._respond(204)
                if url.path == "/lab/inputs":
                    return self._respond(200, INPUTS, "text/html; charset=utf-8")
                if url.path == "/lab/login":
                    return self._respond(401, headers=(("WWW-Authenticate", 'Basic realm="Rainium lab"'),))
                if url.path == "/lab/selection":
                    return self._respond(200, SELECTION, "text/html; charset=utf-8")
                if url.path == "/lab/window-edge":
                    return self._respond(200, WINDOW_EDGE, "text/html; charset=utf-8")
                if url.path in ("/lab/toolbar", "/lab/toolbar-dark"):
                    body = TOOLBAR
                    if url.path.endswith("-dark"):
                        body = body.replace(b"#f7f8fa", b"#23313c").replace(b"#222", b"#ddd")
                    return self._respond(200, body, "text/html; charset=utf-8")
                if url.path == "/lab/apps":
                    port = self.headers["Host"].rsplit(":", 1)[1].encode("ascii")
                    return self._respond(200, APP_LINKS.replace(b"PORT", port), "text/html; charset=utf-8")
                if url.path == "/lab/only":
                    return self._respond(200, b'<meta name=viewport content="width=device-width">'
                                         b'<h1>Stayed on the web</h1>', "text/html; charset=utf-8")
                if url.path == "/lab/links":
                    return self._respond(200, LINKS, "text/html; charset=utf-8")
                if url.path == "/lab/redirect":
                    port = self.headers["Host"].rsplit(":", 1)[1]
                    return self._respond(302, headers=(("Location", f"http://localhost:{port}/lab/land?kind=cross"),))
                if url.path == "/lab/land":
                    kind = parse_qs(url.query).get("kind", [""])[0]
                    if (kind not in {"same", "blank", "noopener", "script", "late", "form", "cross",
                                     "popup", "opener", "automatic"} or is_post != (kind == "form")
                            or (is_post and data != b"proof=one")):
                        return self._respond(400)
                    self.details = {"kind": kind}
                    body = f"""<!doctype html><meta name=viewport content="width=device-width">
                        <title>Opened {kind}</title><body style="background:#13675c;color:white;font:22px system-ui">
                        <h1>{kind}</h1>{self.command}<p id=status></p>
                        <script>document.getElementById('status').textContent=window.opener?'opener':'isolated'</script>
                        <button style="padding:22px" onclick="window.close()">Close child</button></body>"""
                    return self._respond(200, body.encode(), "text/html; charset=utf-8")
                if url.path == "/lab/file-review":
                    return self._respond(200, b"""<!doctype html><meta name=viewport content="width=device-width">
                        <style>body{margin:0}a{display:block;padding:28px;font:22px sans-serif}</style>
                        <a href="/lab/sample.apk">File review</a>
                        <a href="/lab/sample.txt">Plain attachment</a>
                        <a href="/lab/sample.dex">DEX file</a>
                        <a href="/lab/sample.jar">JAR file</a>
                        <a href="/lab/sample.sh">Shell file</a>
                        <a href="/lab/sample.dng">DNG file</a>""", "text/html; charset=utf-8")
                if url.path.startswith("/lab/sample."):
                    # Inert test bytes. Only the disposition and MIME type differ.
                    suffix = url.path.rsplit(".", 1)[1]
                    name = f"rainium-hold-{site.token[:8]}.{suffix}"
                    mime = {"apk": "application/vnd.android.package-archive", "txt": "text/plain",
                            "jar": "application/java-archive", "sh": "application/x-sh"}.get(
                                suffix, "application/octet-stream")
                    return self._respond(200, FILE, mime, (
                        ("Content-Disposition", f'attachment; filename="{name}"'),
                    ))
                if url.path == "/lab/picture":
                    return self._respond(200, PICTURE, "text/html; charset=utf-8")
                if url.path == "/lab/rainium-tile.svg":
                    headers = (("Content-Disposition", f'inline; filename="rainium-tile-{site.token[:8]}.svg"'),)
                    return self._respond(200, TILE, "image/svg+xml", headers)
                if url.path == "/lab/dnr-test":
                    return self._respond(200, b"control")
                if url.path == "/lab/edges":
                    return self._respond(200, MEASURED if parse_qs(url.query).get("measure") == ["1"] else VIEWPORT,
                                         "text/html; charset=utf-8")
                if url.path in ("/lab/protected", "/lab/post"):
                    cookie = SimpleCookie(self.headers.get("Cookie", "")).get("lab-session")
                    if not cookie or cookie.value != site.token:
                        return self._respond(403)
                    if is_post and data != b"proof=one":
                        return self._respond(400)
                    kind = "post" if is_post else "protected"
                    name = f"rainium-{kind}-{site.token[:8]}.bin"
                    return self._respond(200, FILE, "application/octet-stream", (
                        ("Content-Disposition", f'attachment; filename="{name}"'),
                    ))
                headers = ()
                if url.path == "/lab/index":
                    headers = (("Set-Cookie", f"lab-session={site.token}; Path=/lab/; HttpOnly; SameSite=Strict"),)
                return self._respond(200, HTML, "text/html; charset=utf-8", headers)

        return Request


@contextmanager
def serve(device_port, host_port=0, clip=None):
    site = LabSite(clip)
    http = ThreadingHTTPServer(("127.0.0.1", host_port), site.handler())
    http.hosts = {f"{host}:{port}" for host in ("127.0.0.1", "localhost")
                  for port in (device_port, http.server_port)}
    thread = threading.Thread(target=http.serve_forever, daemon=True)
    thread.start()
    try:
        yield site, http.server_port
    finally:
        http.shutdown()
        thread.join()
        http.server_close()
