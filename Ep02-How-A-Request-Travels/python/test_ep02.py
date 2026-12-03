"""Self-test: python test_ep02.py  (no internet needed)"""
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from wsgiref.simple_server import make_server, WSGIRequestHandler

import journey
import middleware


class Quiet(BaseHTTPRequestHandler):
    def do_GET(self):
        self.send_response(200); self.send_header("Content-Length", "2"); self.end_headers(); self.wfile.write(b"ok")
    def log_message(self, *a): pass


srv = ThreadingHTTPServer(("127.0.0.1", 0), Quiet)
threading.Thread(target=srv.serve_forever, daemon=True).start()
r = journey.measure("localhost", srv.server_address[1], use_tls=False)
assert r["status"].startswith("HTTP/1.") and " 200" in r["status"], r
assert r["dns_ms"] >= 0 and r["tcp_ms"] >= 0 and r["http_ms"] >= 0
srv.shutdown()


class QuietWsgi(WSGIRequestHandler):
    def log_message(self, *a): pass


w = make_server("127.0.0.1", 0, middleware.app, handler_class=QuietWsgi)
threading.Thread(target=w.serve_forever, daemon=True).start()
port = w.server_address[1]
r1 = journey.measure("127.0.0.1", port, use_tls=False, path="/aB3x9Kq")
r2 = journey.measure("127.0.0.1", port, use_tls=False, path="/nope123")
assert " 302 " in r1["status"] and " 404 " in r2["status"], (r1, r2)
assert middleware.LOG[:2] == ["--> enter /aB3x9Kq", "<-- leave /aB3x9Kq 302"], middleware.LOG
w.shutdown()
print("all tests passed")
