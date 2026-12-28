#!/usr/bin/env python3
"""Run res/raw/page_downloads.js in headless Chrome against the ways DSH Web saves files.

Usage: page_downloads_test.py [chrome-binary]. Serves one page on 127.0.0.1; contacts nothing else.
"""
import json
import shutil
import subprocess
import sys
import tempfile
import threading
from http.server import BaseHTTPRequestHandler, HTTPServer
from pathlib import Path

SCRIPT = Path(__file__).resolve().parent.parent / "res/raw/page_downloads.js"
PAGE = r"""<!doctype html><meta charset="utf-8"><body><script>
const script = SCRIPT_TEXT
const evaluate = text => (0, eval)(text)   // what WebView.evaluateJavascript does
const bytesOf = n => Uint8Array.from({ length: n }, (_, i) => (i * 31 + (i >> 8)) & 255)
const tick = () => new Promise(resolve => setTimeout(resolve, 5))
let nextId = 0

async function pull(url) {                 // the polling loop of PageDownload.java
  const id = 'id' + nextId++
  const call = (method, args) => evaluate(`window.__dshRemoteDownloads?window.__dshRemoteDownloads.${method}(${args}):'X'`)
  call('open', JSON.stringify(id) + ',' + JSON.stringify(url))
  let meta = null, pieces = []
  for (let i = 0; i < 4000; i++) {
    const answer = call('read', JSON.stringify(id)), kind = answer[0]
    if (kind === 'M') meta = JSON.parse(answer.slice(1))
    else if (kind === 'C') pieces.push(Uint8Array.from(atob(answer.slice(1)), c => c.charCodeAt(0)))
    else if (kind === 'W') await tick()
    else return { kind, meta, count: pieces.length, bytes: new Uint8Array(await new Blob(pieces).arrayBuffer()),
      after: call('read', JSON.stringify(id)) }
  }
  return { kind: 'timeout' }
}
const same = (a, b) => a.length === b.length && a.every((v, i) => v === b[i])
function link(url, name) { const a = document.createElement('a'); a.href = url; a.download = name; return a }

const cases = {
  async 'attached anchor, three pieces (ui-file-actions)'() {
    const data = bytesOf(2000001), url = URL.createObjectURL(new Blob([data], { type: 'application/pdf' }))
    const a = link(url, 'report final.pdf'); document.body.append(a); a.click(); a.remove()
    const r = await pull(url)
    return r.kind === 'D' && r.count === 3 && same(r.bytes, data) && r.meta.name === 'report final.pdf'
      && r.meta.type === 'application/pdf' && r.after === 'X'
  },
  async 'detached anchor, URL revoked at once (timeline export)'() {
    const data = new TextEncoder().encode('{"title":"\u062e\u0637"}')
    const url = URL.createObjectURL(new Blob([data], { type: 'application/json' }))
    link(url, 'plan.timeline.json').click(); URL.revokeObjectURL(url)
    const r = await pull(url)
    return r.kind === 'D' && same(r.bytes, data) && r.meta.name === 'plan.timeline.json'
  },
  async 'tap on an element inside a link'() {
    const url = URL.createObjectURL(new Blob(['x'])), a = link(url, 'a.txt'), span = document.createElement('span')
    a.append(span); document.body.append(a)
    span.dispatchEvent(new MouseEvent('click', { bubbles: true, cancelable: true })); a.remove()
    const r = await pull(url)
    return r.kind === 'D' && r.meta.name === 'a.txt' && r.bytes.length === 1
  },
  async 'blob without a remembered click'() {
    const r = await pull(URL.createObjectURL(new Blob(['hello'], { type: 'text/plain' })))
    return r.kind === 'D' && r.meta.name === '' && r.meta.type === 'text/plain' && r.bytes.length === 5
  },
  async 'data URL'() {
    const r = await pull('data:text/plain;base64,aGk=')
    return r.kind === 'D' && new TextDecoder().decode(r.bytes) === 'hi'
  },
  async 'empty file'() {
    const r = await pull(URL.createObjectURL(new Blob([])))
    return r.kind === 'D' && r.count === 0 && r.bytes.length === 0
  },
  async 'exact piece boundary'() {
    const data = bytesOf(786432 * 2), r = await pull(URL.createObjectURL(new Blob([data])))
    return r.kind === 'D' && r.count === 2 && same(r.bytes, data)
  },
  async 'same-origin server file'() { const r = await pull('/file'); return r.kind === 'D' && r.bytes.length === 4 },
  async 'server error is a failure, not a saved error page'() { return (await pull('/missing')).kind === 'E' },
  async 'revoked blob is a failure'() {
    const url = URL.createObjectURL(new Blob(['x'])); URL.revokeObjectURL(url)
    return (await pull(url)).kind === 'E'
  },
  async 'page clicks still reach their own handlers once'() {
    let clicks = 0; const a = link(URL.createObjectURL(new Blob(['x'])), 'n'); a.onclick = e => { e.preventDefault(); clicks++ }
    a.click(); return clicks === 1
  },
}
addEventListener('load', async () => {
  const results = {}
  results['answers X before the script is installed'] = (await pull('data:,x')).kind === 'X'
  results['evaluates twice without error'] = evaluate(script) === undefined && evaluate(script) === undefined
  for (const [name, run] of Object.entries(cases)) {
    try { results[name] = await run() } catch (error) { results[name] = String(error) }
  }
  await fetch('/results', { method: 'POST', body: JSON.stringify(results) })
})
</script>"""


def main():
    chrome = sys.argv[1] if len(sys.argv) > 1 else shutil.which("google-chrome") or shutil.which("chromium")
    if not chrome:
        sys.exit("Chrome or Chromium is required")
    page = PAGE.replace("SCRIPT_TEXT", json.dumps(SCRIPT.read_text("utf-8")).replace("</", "<\\/"))
    results, finished = {}, threading.Event()

    class Handler(BaseHTTPRequestHandler):
        def answer(self, status, body, kind="text/html; charset=utf-8"):
            self.send_response(status)
            self.send_header("content-type", kind)
            self.send_header("content-length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)

        def do_GET(self):
            if self.path == "/":
                self.answer(200, page.encode())
            elif self.path == "/file":
                self.answer(200, b"\0\1\2\3", "application/octet-stream")
            else:
                self.answer(404, b"not found")

        def do_POST(self):
            results.update(json.loads(self.rfile.read(int(self.headers["content-length"]))))
            self.answer(204, b"")
            finished.set()

        def log_message(self, *_):
            pass

    server = HTTPServer(("127.0.0.1", 0), Handler)
    threading.Thread(target=server.serve_forever, daemon=True).start()
    with tempfile.TemporaryDirectory(ignore_cleanup_errors=True) as profile:
        # Root cannot use the Chrome sandbox; the only page loaded is the one above.
        browser = subprocess.Popen(
            [chrome, "--headless=new", "--no-sandbox", "--disable-gpu", "--no-first-run",
             "--disable-background-networking", f"--user-data-dir={profile}",
             f"http://127.0.0.1:{server.server_port}/"],
            stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        try:
            completed = finished.wait(60)
        finally:
            browser.terminate()
            browser.wait(15)
    server.shutdown()
    if not completed:
        sys.exit("Chrome reported no results within 60 seconds")
    for name, result in results.items():
        print(("ok    " if result is True else f"FAIL ({result})  ") + name)
    sys.exit(0 if all(result is True for result in results.values()) else 1)


if __name__ == "__main__":
    main()
