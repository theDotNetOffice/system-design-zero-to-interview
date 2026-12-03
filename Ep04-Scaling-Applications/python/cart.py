"""System Design Ep 4 - stateful vs stateless cart service (Python, standard library only).

Stateful:  every instance keeps carts in its OWN memory  -> two instances disagree.
Stateless: every instance reads/writes a SHARED store     -> any instance gives the same cart.
The shared store is Redis if the `redis` package + a server are available (REDIS_URL), otherwise a tiny
in-process stand-in (fine for the demo/test, where both instances run in one process).

Run:  python cart.py stateful 5001   and   python cart.py stateful 5002   (two terminals)
      python cart.py stateless 5001  and   python cart.py stateless 5002  (needs Redis to share across processes)
"""
import json
import os
import sys
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer


class MemoryStore:                       # stand-in for Redis when running both instances in one process
    def __init__(self):
        self._d, self._lock = {}, threading.Lock()
    def get(self, key):
        with self._lock:
            return self._d.get(key)
    def set(self, key, value, ttl_seconds=1800):
        with self._lock:
            self._d[key] = value


def redis_store():
    import redis                         # pip install redis
    r = redis.Redis.from_url(os.environ.get("REDIS_URL", "redis://localhost:6379"))
    class RedisStore:
        def get(self, key):
            v = r.get(key)
            return v.decode() if v else None
        def set(self, key, value, ttl_seconds=1800):
            r.set(key, value, ex=ttl_seconds)   # 30 min expiry (refreshed on every write)
    return RedisStore()


def make_server(port, mode, shared_store=None):
    name = f":{port}"
    carts = {}                           # STATEFUL: lives in THIS instance's memory
    lock = threading.Lock()
    store = shared_store

    class Handler(BaseHTTPRequestHandler):
        def log_message(self, *a): pass

        def _reply(self, cart):
            body = json.dumps({"server": name, "cart": cart}).encode()
            self.send_response(200); self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(body))); self.end_headers(); self.wfile.write(body)

        def _parts(self):
            return [p for p in self.path.split("/") if p]   # ["cart", user, item?]

        def do_POST(self):                                   # POST /cart/{user}/{item}
            _, user, item = self._parts()
            if mode == "stateful":
                with lock:
                    carts.setdefault(user, []).append(item); cart = list(carts[user])
            else:                                            # STATELESS: read -> modify -> write the shared store
                raw = store.get(f"cart:{user}")
                cart = json.loads(raw) if raw else []
                cart.append(item)
                store.set(f"cart:{user}", json.dumps(cart))
            self._reply(cart)

        def do_GET(self):                                    # GET /cart/{user}
            _, user = self._parts()
            if mode == "stateful":
                with lock:
                    cart = list(carts.get(user, []))
            else:
                raw = store.get(f"cart:{user}")
                cart = json.loads(raw) if raw else []
            self._reply(cart)

    class Server(ThreadingHTTPServer):
        daemon_threads = True
    return Server(("127.0.0.1", port), Handler)


if __name__ == "__main__":
    mode, port = sys.argv[1], int(sys.argv[2])
    store = redis_store() if mode == "stateless" else None
    print(f"{mode} instance listening on http://localhost:{port}")
    make_server(port, mode, store).serve_forever()
