# Ep 04 · Scaling Applications

**Module 1: System Design Foundations** · Vertical scaling, horizontal scaling, stateless vs stateful applications

▶ Video: *System Design Ep 4* on [The DotNet Office](https://www.youtube.com/channel/UC1w8PYnoskwmlKtdlWhg9eQ) · @thedotnetoffice

## What this code shows

| Project | What it does |
|---|---|
| `csharp/CartApi.Stateful` | Cart API that keeps carts in a `ConcurrentDictionary` **inside the server**. Run two instances: each one has its own truth. |
| `csharp/CartApi.Stateless` | Same API, but carts live in **Redis** through `IDistributedCache` (`AddStackExchangeRedisCache`, sliding expiration 30 min). Any instance returns the same cart, even after one is killed. |
| `python/cart.py` | Both modes (`stateful` / `stateless`); uses Redis (`REDIS_URL`) when available. |
| `java/CartApi.java` | Both modes with a `SharedStore` interface (Redis in production, in-memory stand-in in the test). |

## How to run

```bash
# C#: two instances of the stateful version
dotnet run --project csharp/CartApi.Stateful --urls http://localhost:5001
dotnet run --project csharp/CartApi.Stateful --urls http://localhost:5002
# then send csharp/requests.http  -> :5001 has [phone], :5002 has [cover]

# C#: stateless version (needs Redis)
docker run -p 6379:6379 redis
dotnet run --project csharp/CartApi.Stateless --urls http://localhost:5001
dotnet run --project csharp/CartApi.Stateless --urls http://localhost:5002
# -> both return [phone, cover]
```

| Language | Self-test (no Redis needed) |
|---|---|
| Python 3.10+ | `cd python && python test_ep04.py` |
| Java 17+ | `cd java && java CartApi.java --test` |

**Trade-off to notice:** every cart read/write now crosses the network to Redis (~1 ms). The read → modify → write in the stateless POST is simple but not atomic: two simultaneous adds for the same user could lose one. In production use a Redis list (`RPUSH`), a transaction, or optimistic concurrency.

## Architecture (HLD)

```
Users ─▶ Load balancer ─▶ [ stateless app servers × N ]  ◀── autoscaler (CPU > 70 % add, < 30 % remove)
                                │        │        │
                          Redis (sessions)  Blob (files)  Database (data: scale up → read replicas → shard)
```

## Interview questions

**Basic: vertical vs horizontal scaling?** Vertical makes one machine bigger; horizontal adds more machines behind a load balancer.

**Intermediate: what makes an app stateless, and why does it matter?** It keeps no user data in its own memory or disk between requests; state lives in shared stores (Redis, blob storage, database). Then any server can handle any request, so you can add or remove servers freely.

**Advanced: sticky sessions work today. Why move away?** Sessions are lost when a server restarts or scales in, load becomes uneven, and deployments get harder. Externalizing session state makes servers disposable and scaling predictable.

## 🏆 Lead Engineer challenge

A **ticket booking site** runs on **one big server**. Next month a concert sale expects **20× normal traffic for one hour**. Design the move to horizontal scaling: what state must move where, what you autoscale on, and what becomes the next bottleneck.

<details>
<summary>Hint (open after you've tried)</summary>

- State: sessions/carts/seat holds → Redis (with expiry, replicated); uploaded files/tickets (PDFs) → blob storage; bookings/payments → the database; auth → tokens (JWT) or Redis sessions. Remove local disk writes and per-server caches (or make caches safe to be different).
- Autoscale on **requests per second / queue length**, not only CPU, and **pre-scale before the sale** (scheduled scaling) because new instances take minutes; keep a warm buffer; consider a **virtual waiting room / queue** to admit users at a safe rate.
- Next bottleneck: the **database** (connections × instances, hot rows for popular seats). Use connection pooling/proxy, read replicas for browsing, cache the seat map, and keep the booking write path short and strongly consistent (row lock or `UPDATE … WHERE status = 'free'`).
</details>

Post your design in the YouTube comments!
