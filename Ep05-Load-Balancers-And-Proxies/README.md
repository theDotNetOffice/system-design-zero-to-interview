# Ep 05 · Load Balancers and Proxies

**Module 1: System Design Foundations** · L4/L7, reverse proxy, forward proxy, algorithms, health checks

▶ Video: *System Design Ep 5* on [The DotNet Office](https://www.youtube.com/channel/UC1w8PYnoskwmlKtdlWhg9eQ) · @thedotnetoffice

## What this code shows

| Project | What it does |
|---|---|
| `csharp/Backend` | Minimal API that answers `Hello from <its URL>` and has a `/health` endpoint. `UseForwardedHeaders` so it sees the **real client IP** from `X-Forwarded-For`. Optional `--delayMs 500` makes one copy slow. |
| `csharp/LoadBalancer` | **YARP** reverse proxy: two lines in `Program.cs`; route, cluster, `LoadBalancingPolicy` and **active health checks** in `appsettings.json`. |
| `python/balancer.py` | Stdlib load balancer: round robin / least connections, active health checks (3 fails → out, 2 oks → back), `X-Forwarded-For`. |
| `java/LoadBalancer.java` | Same in plain JDK (`HttpServer` + `HttpClient`). |

## How to run

```bash
# three backends
dotnet run --project csharp/Backend --urls http://localhost:5001
dotnet run --project csharp/Backend --urls http://localhost:5002
dotnet run --project csharp/Backend --urls http://localhost:5003
# the load balancer on :8080
dotnet run --project csharp/LoadBalancer
# send csharp/requests.http a few times → :5001, :5002, :5003, :5001, …
```

Try it:
1. Change `"LoadBalancingPolicy"` to `"LeastRequests"` and start copy 2 with `--delayMs 500` → under load it gets fewer requests.
2. Stop copy 3 → after a few health checks YARP logs it as unhealthy and stops sending traffic. Start it again → it comes back.

| Language | Self-test |
|---|---|
| Python 3.10+ | `cd python && python test_ep05.py` |
| Java 17+ | `cd java && java LoadBalancer.java --test` |

Other policies in YARP: `PowerOfTwoChoices` (default), `FirstAlphabetical`, `Random`, `RoundRobin`, `LeastRequests`. Passive health checks: `"Passive": { "Enabled": true }` + `app.MapReverseProxy(p => p.UsePassiveHealthChecks())`.

## Architecture (HLD)

```
Users ─▶ DNS ─▶ L4 load balancer (fast, any TCP/UDP)
                    │
          ┌─────────┴─────────┐
     L7 proxy (active)   L7 proxy (standby)      TLS termination · routing by path/header
          │   /api            │ /auth          /*
     [API pool × N]     [auth service]    [web pool × N]     each server: /health
```

| Where | Layer 4 | Layer 7 |
|---|---|---|
| Azure | Azure Load Balancer | Application Gateway · Front Door |
| AWS | Network Load Balancer | Application Load Balancer |
| Self-hosted | HAProxy (TCP mode) · Nginx stream | Nginx · HAProxy · Envoy · YARP · K8s ingress |

Forward proxies (for clients): Squid, Zscaler; in .NET `new HttpClientHandler { Proxy = new WebProxy("http://proxy:8080") }`.

## Interview questions

**Basic: forward proxy vs reverse proxy?** A forward proxy acts for the clients and hides them from the internet; a reverse proxy acts for the servers and hides them from the clients.

**Intermediate: when choose layer 4 over layer 7?** When you need raw speed and huge connection volume, or the traffic isn't HTTP (databases, game servers). Choose layer 7 for routing by path/header, TLS termination or retries.

**Advanced: your deep health check calls the database. What can go wrong?** A short database blip marks every server unhealthy at the same time and the load balancer has nowhere to send traffic. Keep the health check shallow and handle dependency failures inside the app.

## 🏆 Lead Engineer challenge

An API runs on **10 servers**. Most requests take **10 ms**, but **report exports take 30 seconds**. Users complain that simple requests are sometimes slow. Design the load balancing: which algorithm, which pools, which health checks?

<details>
<summary>Hint (open after you've tried)</summary>

- Round robin is the problem: a fast request can land behind long exports on the same server. Use **least connections / least requests** (or power-of-two-choices) so busy servers get fewer new requests.
- Better: **separate pools** with an L7 route — `/exports/*` → a small export pool (or better, make exports **async**: queue a job, return 202, notify/download later), everything else → the fast API pool. Now slow work can't starve fast work.
- Health checks: a shallow `/health` (process alive, not overloaded) for both pools; for the export pool add **timeouts** that fit 30 s work, and connection draining on deploys so running exports aren't cut. Don't make the API pool's health depend on the export workers.
</details>

Post your design in the YouTube comments!
