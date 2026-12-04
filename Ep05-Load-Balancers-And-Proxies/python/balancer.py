"""Ep 05 · Load Balancers and Proxies — a tiny HTTP load balancer (stdlib only).

    python balancer.py                 # 3 backends (:5001-5003) + LB on :8080 (round robin)
    python balancer.py least           # least-connections policy

Shows: reverse proxy, round robin / least connections, active health checks,
X-Forwarded-For, and "3 failures -> unhealthy, 2 successes -> healthy again".
"""
import itertools, sys, threading, time, urllib.request
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer


# ---------------------------------------------------------------- backend
def start_backend(port, delay=0.0):
    class H(BaseHTTPRequestHandler):
        def do_GET(self):
            if self.path == "/health":
                body = b"healthy"
            else:
                time.sleep(delay)
                client = self.headers.get("X-Forwarded-For", self.client_address[0])
                body = f"Hello from :{port} · client {client}".encode()
            self.send_response(200); self.send_header("Content-Length", str(len(body))); self.end_headers()
            self.wfile.write(body)
        def log_message(self, *a): pass
    srv = ThreadingHTTPServer(("127.0.0.1", port), H)
    threading.Thread(target=srv.serve_forever, daemon=True).start()
    return srv


# ---------------------------------------------------------------- load balancer
class Destination:
    def __init__(self, url):
        self.url, self.healthy, self.active, self.fails, self.oks = url, True, 0, 0, 0


class LoadBalancer:
    def __init__(self, urls, policy="round_robin", fail_threshold=3, ok_threshold=2):
        self.dests = [Destination(u) for u in urls]
        self.policy, self.fail_threshold, self.ok_threshold = policy, fail_threshold, ok_threshold
        self._rr = itertools.count()
        self._lock = threading.Lock()

    def healthy(self):
        return [d for d in self.dests if d.healthy]

    def pick(self):
        with self._lock:
            pool = self.healthy()
            if not pool:
                raise RuntimeError("no healthy destinations")
            if self.policy == "least":
                d = min(pool, key=lambda d: d.active)        # least connections
            else:
                d = pool[next(self._rr) % len(pool)]          # round robin
            d.active += 1
            return d

    def done(self, d):
        with self._lock:
            d.active -= 1

    def check_once(self, timeout=1.0):
        """Active health check: GET /health on every destination."""
        for d in self.dests:
            try:
                ok = urllib.request.urlopen(d.url + "/health", timeout=timeout).status == 200
            except Exception:
                ok = False
            if ok:
                d.fails, d.oks = 0, d.oks + 1
                if not d.healthy and d.oks >= self.ok_threshold:
                    d.healthy = True; print(f"[lb] {d.url} -> Healthy")
            else:
                d.oks, d.fails = 0, d.fails + 1
                if d.healthy and d.fails >= self.fail_threshold:
                    d.healthy = False; print(f"[lb] {d.url} -> Unhealthy")

    def start_health_checks(self, interval=5.0):
        def loop():
            while True:
                self.check_once(); time.sleep(interval)
        threading.Thread(target=loop, daemon=True).start()

    def forward(self, path, client_ip):
        d = self.pick()
        try:
            req = urllib.request.Request(d.url + path, headers={"X-Forwarded-For": client_ip})
            return urllib.request.urlopen(req, timeout=5).read()
        finally:
            self.done(d)


def start_proxy(lb, port=8080):
    class H(BaseHTTPRequestHandler):
        def do_GET(self):
            try:
                body, code = lb.forward(self.path, self.client_address[0]), 200
            except Exception as e:
                body, code = f"502 Bad Gateway: {e}".encode(), 502
            self.send_response(code); self.send_header("Content-Length", str(len(body))); self.end_headers()
            self.wfile.write(body)
        def log_message(self, *a): pass
    srv = ThreadingHTTPServer(("127.0.0.1", port), H)
    threading.Thread(target=srv.serve_forever, daemon=True).start()
    return srv


if __name__ == "__main__":
    policy = "least" if "least" in sys.argv else "round_robin"
    for p in (5001, 5002, 5003):
        start_backend(p, delay=0.5 if (policy == "least" and p == 5002) else 0)
    lb = LoadBalancer([f"http://127.0.0.1:{p}" for p in (5001, 5002, 5003)], policy)
    lb.start_health_checks(5)
    start_proxy(lb, 8080)
    print(f"LB on http://127.0.0.1:8080 ({policy}) · Ctrl+C to stop")
    for _ in range(6):
        print(urllib.request.urlopen("http://127.0.0.1:8080/").read().decode())
    try:
        while True: time.sleep(1)
    except KeyboardInterrupt:
        pass
