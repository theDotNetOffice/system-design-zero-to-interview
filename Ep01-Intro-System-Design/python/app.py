"""System Design Ep 1 - functional vs non-functional requirements (Python, standard library only).

Functional:      POST /shorten -> short code,  GET /<code> -> 302 redirect (or 404)
Non-functional:  latency logged for every request, fixed-window rate limit (100 requests / minute -> 429)
Run:  python app.py            then  POST http://localhost:5000/shorten  {"url": "https://example.com"}
"""
import json
import secrets
import string
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlparse

PORT = 5000
PERMIT_LIMIT = 100          # NFR: availability - max requests per window
WINDOW_SECONDS = 60

store: dict[str, str] = {}  # FR: short code -> long URL (in memory for now)
lock = threading.Lock()


class FixedWindowLimiter:
    def __init__(self, limit: int, window: float):
        self.limit, self.window = limit, window
        self.start, self.count = time.monotonic(), 0
        self._lock = threading.Lock()

    def allow(self) -> bool:
        with self._lock:
            now = time.monotonic()
            if now - self.start >= self.window:
                self.start, self.count = now, 0
            if self.count >= self.limit:
                return False
            self.count += 1
            return True


limiter = FixedWindowLimiter(PERMIT_LIMIT, WINDOW_SECONDS)
ALPHABET = string.ascii_letters + string.digits


def new_code(length: int = 7) -> str:
    return "".join(secrets.choice(ALPHABET) for _ in range(length))


def is_valid_url(url) -> bool:
    if not isinstance(url, str):
        return False
    p = urlparse(url)
    return p.scheme in ("http", "https") and bool(p.netloc)


class Handler(BaseHTTPRequestHandler):
    def log_message(self, *args):        # silence the default access log; we log latency ourselves
        pass

    def _send(self, status, body=None, headers=None):
        data = json.dumps(body).encode() if body is not None else b""
        self.send_response(status)
        for k, v in (headers or {}).items():
            self.send_header(k, v)
        if body is not None:
            self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)
        self._status = status

    def _timed(self, handler):
        started = time.perf_counter()                 # NFR: latency - measure every request
        if not limiter.allow():                       # NFR: availability - rate limit
            self._send(429, {"error": "Too Many Requests"})
        else:
            handler()
        ms = (time.perf_counter() - started) * 1000
        print(f"{self.command} {self.path} -> {self._status} in {ms:.0f} ms", flush=True)

    def do_POST(self):
        self._timed(self._post)

    def do_GET(self):
        self._timed(self._get)

    def _post(self):                                  # FR 1: create a short link
        if self.path != "/shorten":
            return self._send(404, {"error": "Not Found"})
        try:
            length = int(self.headers.get("Content-Length", 0))
            url = json.loads(self.rfile.read(length) or b"{}").get("url")
        except (ValueError, AttributeError):
            url = None
        if not is_valid_url(url):
            return self._send(400, {"error": "Invalid URL"})
        with lock:
            code = new_code()
            while code in store:                      # edge case: collision check + retry
                code = new_code()
            store[code] = url
        self._send(201, {"shortUrl": f"http://localhost:{PORT}/{code}"}, {"Location": f"/{code}"})

    def _get(self):                                   # FR 2: redirect
        code = self.path.lstrip("/")
        url = store.get(code)
        if url is None:
            return self._send(404, {"error": "Not Found"})
        self._send(302, None, {"Location": url})


def make_server(port: int = PORT) -> ThreadingHTTPServer:
    return ThreadingHTTPServer(("127.0.0.1", port), Handler)


if __name__ == "__main__":
    print(f"Now listening on: http://localhost:{PORT}")
    make_server().serve_forever()
