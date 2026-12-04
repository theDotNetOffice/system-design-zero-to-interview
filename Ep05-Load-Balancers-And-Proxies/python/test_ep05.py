"""Self-test for Ep 05: python test_ep05.py"""
import collections, concurrent.futures as cf, urllib.request
from balancer import LoadBalancer, start_backend, start_proxy

ports = (5101, 5102, 5103)
backs = {p: start_backend(p, delay=0.3 if p == 5102 else 0) for p in ports}
urls = [f"http://127.0.0.1:{p}" for p in ports]

# 1. round robin: 1,2,3,1,2,3
lb = LoadBalancer(urls)
start_proxy(lb, 8181)
got = [urllib.request.urlopen("http://127.0.0.1:8181/").read().decode().split()[2] for _ in range(6)]
assert got == [":5101", ":5102", ":5103"] * 2, got
print("round robin      ", got)

# 2. least connections: the slow server (5102) gets fewer requests under load
lb2 = LoadBalancer(urls, policy="least")
start_proxy(lb2, 8182)
with cf.ThreadPoolExecutor(8) as ex:
    res = list(ex.map(lambda _: urllib.request.urlopen("http://127.0.0.1:8182/").read().decode().split()[2], range(30)))
c = collections.Counter(res)
assert c[":5102"] < c[":5101"] and c[":5102"] < c[":5103"], c
print("least connections", dict(c))

# 3. health checks: stop 5103 -> unhealthy after 3 failed checks -> no traffic
backs[5103].shutdown(); backs[5103].server_close()
for _ in range(3): lb.check_once(timeout=0.3)
assert [d.healthy for d in lb.dests] == [True, True, False]
got = {urllib.request.urlopen("http://127.0.0.1:8181/").read().decode().split()[2] for _ in range(6)}
assert got == {":5101", ":5102"}, got
print("server 3 down    ", sorted(got))

# ... and back after 2 good checks
backs[5103] = start_backend(5103)
for _ in range(2): lb.check_once(timeout=0.3)
assert all(d.healthy for d in lb.dests)
got = {urllib.request.urlopen("http://127.0.0.1:8181/").read().decode().split()[2] for _ in range(6)}
assert got == {":5101", ":5102", ":5103"}, got
print("server 3 back    ", sorted(got))

# 4. X-Forwarded-For reaches the backend
body = urllib.request.urlopen("http://127.0.0.1:8181/").read().decode()
assert "client 127.0.0.1" in body, body
print("all Ep 05 checks passed ✔")
