"""Ep 06 · CDN and Edge Computing — an origin + a tiny edge cache (stdlib only).

    python cdn.py      # starts the origin (200 ms away) and runs the edge simulation

Shows: Cache-Control (public / s-maxage / max-age / private / no-store), cache keys,
hits vs misses, ETag + 304 revalidation, and the freshness trade-off of a TTL.
"""
import hashlib, json, threading, time, urllib.error, urllib.request
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

PRICES = {"phone": 499, "cover": 19, "charger": 29}


def start_origin(port=5600, delay=0.2):
    class H(BaseHTTPRequestHandler):
        def do_GET(self):
            time.sleep(delay)                                   # the origin is far away
            if self.path.startswith("/static/"):
                body, cc, etag = b"/* logo / css / js */", "public, max-age=31536000, immutable", None
            elif self.path == "/prices":
                body = json.dumps(PRICES).encode()
                cc = "public, s-maxage=60"
                etag = '"' + hashlib.sha256(body).hexdigest()[:16] + '"'
                if self.headers.get("If-None-Match") == etag:
                    self.send_response(304); self.send_header("ETag", etag); self.send_header("Cache-Control", cc)
                    self.end_headers(); return
            elif self.path == "/cart":
                body, cc, etag = b'{"items":["phone","cover"]}', "private, no-store", None
            else:
                self.send_response(404); self.end_headers(); return
            self.send_response(200); self.send_header("Cache-Control", cc)
            if etag: self.send_header("ETag", etag)
            self.send_header("Content-Length", str(len(body))); self.end_headers(); self.wfile.write(body)
        def log_message(self, *a): pass
    srv = ThreadingHTTPServer(("127.0.0.1", port), H)
    threading.Thread(target=srv.serve_forever, daemon=True).start()
    return srv


def parse_cache_control(value):
    out = {}
    for part in (value or "").split(","):
        part = part.strip().lower()
        if not part: continue
        k, _, v = part.partition("=")
        out[k] = int(v) if v.isdigit() else True
    return out


class EdgeCache:
    """A shared cache, like one CDN edge server."""
    def __init__(self, origin, clock=time.monotonic):
        self.origin, self.clock = origin, clock
        self.store = {}                     # key -> (body, expires, etag)
        self.hits = self.misses = self.revalidated = 0

    def key(self, path):                    # cache key = host + path (+ query)
        return self.origin + path

    def get(self, path):
        k, now = self.key(path), self.clock()
        entry = self.store.get(k)
        if entry and entry[1] > now:
            self.hits += 1
            return entry[0], "HIT"
        self.misses += 1
        headers = {"If-None-Match": entry[2]} if entry and entry[2] else {}
        try:
            res = urllib.request.urlopen(urllib.request.Request(self.origin + path, headers=headers))
            body, status = res.read(), res.status
        except urllib.error.HTTPError as e:
            if e.code != 304: raise
            res, body, status = e, entry[0], 304
        cc = parse_cache_control(res.headers.get("Cache-Control"))
        ttl = cc.get("s-maxage", cc.get("max-age"))
        if not cc.get("private") and not cc.get("no-store") and isinstance(ttl, int):
            self.store[k] = (body, now + ttl, res.headers.get("ETag"))
        if status == 304:
            self.revalidated += 1
            return body, "REVALIDATED (304)"
        return body, "MISS"


if __name__ == "__main__":
    start_origin()
    edge = EdgeCache("http://127.0.0.1:5600")
    for path, n in (("/static/logo.png", 100), ("/cart", 20), ("/prices", 10)):
        edge.hits = edge.misses = 0
        t0 = time.perf_counter(); edge.get(path); first = (time.perf_counter() - t0) * 1000
        t0 = time.perf_counter()
        for _ in range(n - 1): edge.get(path)
        rest = (time.perf_counter() - t0) * 1000 / max(1, n - 1)
        print(f"{path:18} first {first:6.1f} ms · then avg {rest:6.1f} ms · hit ratio {edge.hits * 100 // n} % · origin saw {edge.misses}")
