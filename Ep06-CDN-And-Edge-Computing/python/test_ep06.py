"""Self-test for Ep 06: python test_ep06.py"""
from cdn import PRICES, EdgeCache, parse_cache_control, start_origin

assert parse_cache_control("public, s-maxage=60") == {"public": True, "s-maxage": 60}

now = [0.0]                                   # fake clock so we can jump in time
start_origin(5651, delay=0.0)
edge = EdgeCache("http://127.0.0.1:5651", clock=lambda: now[0])

# static: 1 miss, then 99 hits
results = [edge.get("/static/logo.png")[1] for _ in range(100)]
assert results[0] == "MISS" and results[1:] == ["HIT"] * 99
assert edge.misses == 1
print("static   : 1 MISS + 99 HIT ✔")

# private, no-store: never cached
edge.hits = edge.misses = 0
assert {edge.get("/cart")[1] for _ in range(20)} == {"MISS"} and edge.misses == 20
print("cart     : 20 MISS (no-store) ✔")

# public dynamic: cached for 60 s → stale price inside the TTL
body, s = edge.get("/prices"); assert s == "MISS" and b"499" in body
PRICES["phone"] = 449
now[0] = 10; body, s = edge.get("/prices"); assert s == "HIT" and b"499" in body      # stale, within 60 s
now[0] = 61; body, s = edge.get("/prices"); assert s == "MISS" and b"449" in body     # fresh after TTL
print("prices   : stale for ≤ 60 s, then fresh ✔")

# expired but unchanged → revalidate with ETag → 304, no body from origin
now[0] = 200; body, s = edge.get("/prices")
assert s.startswith("REVALIDATED") and b"449" in body
print("prices   : expired + unchanged → 304 Not Modified ✔")
print("all Ep 06 checks passed ✔")
