"""Quick self-test: python test_app.py"""
import http.client
import json
import threading

import app

app.limiter = app.FixedWindowLimiter(5, 60)       # small limit for the test
srv = app.make_server(5055)
threading.Thread(target=srv.serve_forever, daemon=True).start()


def call(method, path, body=None):
    c = http.client.HTTPConnection("127.0.0.1", 5055)
    c.request(method, path, json.dumps(body) if body else None, {"Content-Type": "application/json"})
    r = c.getresponse()
    return r.status, r.getheader("Location"), r.read()


s, loc, body = call("POST", "/shorten", {"url": "https://learn.microsoft.com/aspnet"})
assert s == 201, s
code = loc.lstrip("/")
assert len(code) == 7
s, loc, _ = call("GET", "/" + code)
assert s == 302 and loc == "https://learn.microsoft.com/aspnet", (s, loc)
assert call("GET", "/nope123")[0] == 404
assert call("POST", "/shorten", {"url": "not-a-url"})[0] == 400
assert call("GET", "/" + code)[0] == 302            # 5th request: still allowed
assert call("GET", "/" + code)[0] == 429            # 6th request in the window -> rate limited
print("all tests passed")
srv.shutdown()
