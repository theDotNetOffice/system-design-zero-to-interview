# Ep 03 · System Design Fundamentals

**Module 1: System Design Foundations** · Latency, throughput, bandwidth, availability, reliability, scalability

▶ Video: *System Design Ep 3* on [The DotNet Office](https://www.youtube.com/channel/UC1w8PYnoskwmlKtdlWhg9eQ) · @thedotnetoffice

## What this code shows

| Project | What it does |
|---|---|
| `csharp/WorkApi` | ASP.NET Core minimal API with `GET /work`: waits a random 20–60 ms, and 1 request in 50 waits 300 ms (a slow outlier). Run with `--lock=true` to let only **one** request work at a time (a shared bottleneck). |
| `csharp/LoadTester` | Console load tester: 1,000 requests, a `SemaphoreSlim` concurrency limit, every request timed with a `Stopwatch` → **avg, P50, P95, P99** and **throughput** (req/s). |
| `python/fundamentals.py` | Same API (`serve [--lock]`) and load tester (`test <concurrency>`). |
| `java/Fundamentals.java` | Same API and load tester with the JDK HTTP server and `HttpClient`. |

## How to run

| Language | Run | Self-test |
|---|---|---|
| C# (.NET 8) | `cd csharp/WorkApi && dotnet run` (add `-- --lock=true` for the bottleneck) · `cd csharp/LoadTester && dotnet run -- 10` then `-- 50` | — |
| Python 3.10+ | `python fundamentals.py serve` · `python fundamentals.py test 10` | `python test_ep03.py` |
| Java 17+ | `java Fundamentals.java serve` · `java Fundamentals.java test 10` | `java Fundamentals.java --test` |

What you should see (exact numbers depend on your machine):

| Run | avg | P50 | P99 | throughput |
|---|---|---|---|---|
| concurrency 10 | ~50 ms | ~40 ms | ~300 ms | ~200 req/s |
| concurrency 50 | ~50 ms | ~40 ms | ~300 ms | ~1,000 req/s (5×) |
| concurrency 50 + lock | seconds | seconds | seconds | ~20 req/s |

## Key ideas

- **Latency** = time for one request · **throughput** = work completed per second · **bandwidth** = size of the pipe.
- Never trust the average: use **percentiles** (P50, P95, **P99**).
- **Little's law:** requests in flight = throughput × latency (1,000 req/s × 0.2 s = 200 in flight).
- **Availability** in nines: 99.9 % ≈ 8 h 45 min/year, 99.99 % ≈ 52 min/year, 99.999 % ≈ 5 min/year. Dependencies multiply: 0.999³ ≈ 99.7 %.
- **Reliability** = correct results over time. Availability ≈ MTBF / (MTBF + MTTR): shrink MTTR with monitoring, rollbacks and failover.
- **Scalability** = latency stays flat as load grows when you add resources.

## Interview questions

**Basic: latency vs throughput?** Latency is how long one request takes; throughput is how many requests the system completes per second.

**Intermediate: why P99 instead of the average?** The average hides slow outliers. P99 shows what the slowest 1 % of users feel, and pages that make many calls often hit those slow requests.

**Advanced: three dependencies at 99.9 % each. What can you promise, and how do you improve it?** About 99.7 % at best, because availabilities multiply. Improve with redundancy, timeouts and fallbacks, caching, and making some calls asynchronous.

## 🏆 Lead Engineer challenge

A **payments API** must handle **5,000 requests/s** with **P99 < 200 ms** and **99.99 %** availability. Use Little's law to estimate how many requests are in flight, list what you would measure, and design for four nines.

<details>
<summary>Hint (open after you've tried)</summary>

- In flight = 5,000 × 0.2 s = **1,000** at the P99 latency (≈ 5,000 × typical latency on average). Size thread pools, DB connection pools and memory for that, with headroom (e.g. 2×).
- Measure: P50/P95/P99 per endpoint and per dependency, error rate, saturation (CPU, pool usage, queue length), and availability per region. Alert on P99 and error budget burn.
- Four nines = ~52 min/year **including deployments**: at least 2 zones (better 2 regions) active-active, no single point of failure (DB with synchronous replica + automatic failover), blue-green / canary deploys, timeouts + retries with backoff + idempotency keys (payments must not be charged twice), circuit breakers around third-party processors, and a tested runbook to keep MTTR in minutes.
</details>

Post your answer in the YouTube comments!
