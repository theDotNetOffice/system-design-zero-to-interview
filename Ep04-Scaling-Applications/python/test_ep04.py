"""Self-test: python test_ep04.py  (two instances in one process)"""
import json
import threading
import urllib.request

import cart


def call(method, port, path):
    req = urllib.request.Request(f"http://127.0.0.1:{port}{path}", method=method)
    return json.loads(urllib.request.urlopen(req).read())


def two_instances(mode, store=None):
    a, b = cart.make_server(0, mode, store), cart.make_server(0, mode, store)
    for s in (a, b): threading.Thread(target=s.serve_forever, daemon=True).start()
    return a, b, a.server_address[1], b.server_address[1]

# stateful: two servers, two different truths
a, b, p1, p2 = two_instances("stateful")
call("POST", p1, "/cart/priya/phone"); call("POST", p2, "/cart/priya/cover")
assert call("GET", p1, "/cart/priya")["cart"] == ["phone"]
assert call("GET", p2, "/cart/priya")["cart"] == ["cover"]
a.shutdown(); b.shutdown()

# stateless: same cart from any server, even after one instance dies
a, b, p1, p2 = two_instances("stateless", cart.MemoryStore())
call("POST", p1, "/cart/priya/phone"); call("POST", p2, "/cart/priya/cover")
assert call("GET", p1, "/cart/priya")["cart"] == ["phone", "cover"]
a.shutdown()                                   # kill instance 1
assert call("GET", p2, "/cart/priya")["cart"] == ["phone", "cover"]
b.shutdown()
print("all tests passed")
