"""System Design Ep 2 - measure every hop of one request: DNS, TCP, TLS, HTTP (Python, standard library only).

Run:   python journey.py learn.microsoft.com          (HTTPS, port 443)
       python journey.py localhost --port 8080 --plain (plain HTTP, no TLS)
"""
import argparse
import socket
import ssl
import time


def measure(host: str, port: int = 443, use_tls: bool = True, path: str = "/") -> dict:
    timings = {}
    t = time.perf_counter()
    # 1. DNS: name -> IP
    ip = socket.getaddrinfo(host, port, proto=socket.IPPROTO_TCP)[0][4][0]
    timings["dns_ms"] = (time.perf_counter() - t) * 1000
    timings["ip"] = ip

    # 2. TCP: three-way handshake
    t = time.perf_counter()
    sock = socket.create_connection((ip, port), timeout=10)
    timings["tcp_ms"] = (time.perf_counter() - t) * 1000

    # 3. TLS: certificate + shared key
    if use_tls:
        t = time.perf_counter()
        ctx = ssl.create_default_context()
        sock = ctx.wrap_socket(sock, server_hostname=host)
        timings["tls_ms"] = (time.perf_counter() - t) * 1000
        timings["tls_version"] = sock.version()
        timings["cert_valid_to"] = sock.getpeercert().get("notAfter")

    # 4. HTTP: send GET, read the status line
    t = time.perf_counter()
    sock.sendall(f"GET {path} HTTP/1.1\r\nHost: {host}\r\nConnection: close\r\n\r\n".encode())
    status = sock.makefile("rb").readline().decode(errors="replace").strip()
    timings["http_ms"] = (time.perf_counter() - t) * 1000
    timings["status"] = status
    sock.close()
    return timings


if __name__ == "__main__":
    ap = argparse.ArgumentParser()
    ap.add_argument("host", nargs="?", default="learn.microsoft.com")
    ap.add_argument("--port", type=int)
    ap.add_argument("--plain", action="store_true", help="plain HTTP (no TLS)")
    a = ap.parse_args()
    r = measure(a.host, a.port or (80 if a.plain else 443), not a.plain)
    print(f"DNS  {r['dns_ms']:5.0f} ms  -> {r['ip']}")
    print(f"TCP  {r['tcp_ms']:5.0f} ms")
    if "tls_ms" in r:
        print(f"TLS  {r['tls_ms']:5.0f} ms  {r['tls_version']}, valid to {r['cert_valid_to']}")
    print(f"HTTP {r['http_ms']:5.0f} ms  {r['status']}")
