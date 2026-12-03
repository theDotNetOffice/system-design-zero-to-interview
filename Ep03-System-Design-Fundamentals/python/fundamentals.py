"""System Design Ep 3 - measure latency percentiles and throughput (Python, standard library only).

work_api():  GET /work waits 20-60 ms (1 in 50 waits 300 ms).  --lock lets only ONE request work at a time.
load_test(): sends N requests with a concurrency limit and prints avg, P50, P95, P99 and req/s.

Run:  python fundamentals.py serve [--lock]        (API on http://localhost:5000)
      python fundamentals.py test 10               (load test with 10 concurrent requests)
"""
import math
import random
import sys
import threading
import time
import urllib.request
from concurrent.futures import ThreadPoolExecutor
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer


def make_api(port=5000, use_lock=False, scale=1.0):
    gate = threading.Semaphore(1)

    class Handler(BaseHTTPRequestHandler):
        def log_message(self, *a): pass

        def do_GET(self):
            ms = 300 if random.randint(1, 50) == 1 else random.randint(20, 60)
            if use_lock:
                with gate:                      # a lock: only ONE request at a time
                    time.sleep(ms * scale / 1000)
            else:
                time.sleep(ms * scale / 1000)
            body = f'{{"ms": {ms}}}'.encode()
            self.send_response(200); self.send_header("Content-Length", str(len(body))); self.end_headers(); self.wfile.write(body)

    class Server(ThreadingHTTPServer):
        daemon_threads = True
        request_queue_size = 256        # big accept backlog, so the OS doesn't drop connections under load

    return Server(("127.0.0.1", port), Handler)


def percentile(sorted_times, p):
    return sorted_times[math.ceil(p / 100 * len(sorted_times)) - 1]


def load_test(url, total=1000, concurrency=10):
    times = []
    lock = threading.Lock()

    def one(_):
        t = time.perf_counter()
        urllib.request.urlopen(url).read()
        with lock:
            times.append((time.perf_counter() - t) * 1000)

    start = time.perf_counter()
    with ThreadPoolExecutor(max_workers=concurrency) as pool:   # concurrency limit
        list(pool.map(one, range(total)))
    elapsed = time.perf_counter() - start
    times.sort()
    return {"avg": sum(times) / len(times), "p50": percentile(times, 50), "p95": percentile(times, 95),
            "p99": percentile(times, 99), "rps": total / elapsed}


if __name__ == "__main__":
    if len(sys.argv) > 1 and sys.argv[1] == "serve":
        print("Now listening on: http://localhost:5000")
        make_api(use_lock="--lock" in sys.argv).serve_forever()
    else:
        c = int(sys.argv[2]) if len(sys.argv) > 2 else 10
        r = load_test("http://localhost:5000/work", 1000, c)
        print(f"concurrency {c}: avg {r['avg']:.0f} ms")
        print(f"P50 {r['p50']:.0f} ms | P95 {r['p95']:.0f} ms | P99 {r['p99']:.0f} ms")
        print(f"throughput {r['rps']:.0f} req/s")
