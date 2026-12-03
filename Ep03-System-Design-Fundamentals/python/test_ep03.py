"""Self-test: python test_ep03.py  (runs a local API, ~10 s)"""
import random
import threading

import fundamentals as f

assert f.percentile(list(range(1, 101)), 50) == 50
assert f.percentile(list(range(1, 101)), 99) == 99
random.seed(1)

def run(lock, conc, total):
    api = f.make_api(port=0, use_lock=lock)
    threading.Thread(target=api.serve_forever, daemon=True).start()
    r = f.load_test(f"http://127.0.0.1:{api.server_address[1]}/work", total, conc)
    api.shutdown(); return r

r10 = run(False, 10, 200)
r40 = run(False, 40, 400)
rl = run(True, 40, 60)
print({k: round(v) for k, v in r10.items()}, {k: round(v) for k, v in r40.items()}, {k: round(v) for k, v in rl.items()})
assert r40["rps"] > 2 * r10["rps"], "more concurrency should raise throughput"
assert r40["p50"] < 2 * r10["p50"], "...without raising latency much (Little's law)"
assert rl["rps"] < r10["rps"] / 3 and rl["p50"] > 5 * r10["p50"], "one lock = bottleneck"
print("all tests passed")
