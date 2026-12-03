# Ep 02 · How a Request Travels

**Module 1: System Design Foundations** · Browser, DNS, TCP, TLS, HTTP, server, middleware, database

▶ Video: *System Design Ep 2* on [The DotNet Office](https://www.youtube.com/channel/UC1w8PYnoskwmlKtdlWhg9eQ) · @thedotnetoffice

## What this code shows

| Project | What it does |
|---|---|
| `csharp/RequestJourney` | Console app that times each hop of one HTTPS request: **DNS** (`Dns.GetHostAddressesAsync`), **TCP** (`TcpClient.ConnectAsync`), **TLS** (`SslStream.AuthenticateAsClientAsync`, prints TLS version + certificate expiry) and **HTTP** (status line). |
| `csharp/MiddlewarePipeline` | ASP.NET Core minimal API showing the **middleware order** (exception handler → HTTPS redirect → routing → authentication → authorization → endpoint), an "onion" logger (`--> enter` / `<-- leave`) and a **pooled** database read. Without a `Links` connection string it uses demo data, so it runs without SQL Server. |
| `python/journey.py`, `python/middleware.py` | Same hop timer (socket + ssl) and the onion as WSGI middleware. |
| `java/RequestJourney.java` | Same hop timer with `InetAddress`, `Socket`, `SSLSocket`. |

## How to run

| Language | Run | Self-test |
|---|---|---|
| C# (.NET 8) | `cd csharp/RequestJourney && dotnet run -- learn.microsoft.com` · `cd csharp/MiddlewarePipeline && dotnet run` then `requests.http` | — |
| Python 3.10+ | `python journey.py learn.microsoft.com` · `python middleware.py` | `python test_ep02.py` (offline) |
| Java 17+ | `java RequestJourney.java learn.microsoft.com` | `java RequestJourney.java --test` (offline) |

## The journey (HLD)

```
Browser ─(cache?)─▶ DNS (browser → OS → resolver → root → TLD → authoritative)
   │  TCP handshake (1 RTT) + TLS 1.3 handshake (+1 RTT; TLS 1.2: +2)
   ▼
Edge / CDN (static files) ─▶ Load balancer (TLS termination) ─▶ App server
                                                             Kestrel → middleware → endpoint ─▶ Cache (Redis) / DB (pooled)
```

With a 100 ms round trip, TCP + TLS cost 200–300 ms before the request even starts. Reuse connections (keep-alive, HTTP/2, HTTP/3/QUIC) and move the edge closer (CDN).

**Middleware order note:** in a minimal API, `UseRouting()` is added automatically at the start if you don't call it. When you call it yourself, put it **before** `UseAuthentication()` / `UseAuthorization()` so they know which endpoint was matched.

## Interview questions

**Basic: what does DNS do?** Translates a domain name into an IP address through a chain of caches and name servers: browser, OS, recursive resolver, root, TLD, authoritative.

**Intermediate: why is the first request to a new server slower?** It pays for the DNS lookup, the TCP handshake and the TLS handshake. Later requests reuse the cached DNS answer and the open connection.

**Advanced: far-away users say the site is slow. What do you do?** Measure each hop first. Then bring the edge closer (CDN), terminate TLS near the user, reuse connections (HTTP/2, HTTP/3), cache static content, and consider another region.

## 🏆 Lead Engineer challenge

Your **login page takes 4 s for users in Europe** and 0.4 s in India, where the servers and database are. Explain which hops add the delay, and design **three changes** that bring Europe under 1 second **without moving the database**.

<details>
<summary>Hint (open after you've tried)</summary>

- Measure first: Europe ↔ India RTT is roughly 120–150 ms. A login page that opens several new connections (DNS + TCP + TLS each) plus chatty API calls (5–10 sequential round trips) quickly adds up to seconds.
- Change 1: put a **CDN / edge** (e.g. Azure Front Door, CloudFront) in Europe: static files come from Europe, and TLS terminates near the user; the edge keeps **warm, reused connections** to the origin.
- Change 2: **cut round trips**: HTTP/2 or HTTP/3, one connection, combine sequential API calls into one, preconnect, longer DNS TTL for stable records.
- Change 3: make the **server side shorter**: cache session/profile lookups (Redis), add the missing index, return the token in one call. Optionally run **stateless app servers in Europe** that talk to the India DB only when needed (read-through cache).
</details>

Post your answer in the YouTube comments!
