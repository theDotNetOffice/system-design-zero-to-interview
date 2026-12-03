# Ep 01 · Introduction to System Design

**Module 1: System Design Foundations** · HLD, LLD, functional and non-functional requirements, trade-offs

▶ Video: *System Design Ep 1* on [The DotNet Office](https://www.youtube.com/channel/UC1w8PYnoskwmlKtdlWhg9eQ) · @thedotnetoffice

## What this code shows

A tiny **link shortener** that makes the two kinds of requirements visible in code:

| Requirement | Kind | Where in the code |
|---|---|---|
| `POST /shorten` returns a short code | Functional | `MapPost("/shorten")` / `_post` / `handle` |
| `GET /{code}` redirects (302) or returns 404 | Functional | `MapGet("/{code}")` / `_get` |
| Every request's latency is measured and logged | Non-functional (latency) | timing middleware |
| Max 100 requests per minute, then **429 Too Many Requests** | Non-functional (availability) | fixed-window rate limiter |

Notice that the non-functional requirements add **no new endpoint**: they make the same features measurable and protected.

**Trade-off on purpose:** links live in an in-memory dictionary. It is very fast, but every link is lost on restart and two servers can't share it. In production you'd use Redis + a database (see the architecture in the video).

## How to run

| Language | Run | Self-test |
|---|---|---|
| C# (.NET 8) | `cd csharp && dotnet run` (or F5 in Visual Studio), then send `requests.http` | use `requests.http` in VS / VS Code |
| Python 3.10+ | `cd python && python app.py` | `python test_app.py` |
| Java 17+ | `cd java && java UrlShortener.java` | `java UrlShortener.java --test` |

All three listen on `http://localhost:5000`. Try it:

```bash
curl -i -X POST localhost:5000/shorten -H "Content-Type: application/json" -d '{"url":"https://learn.microsoft.com/aspnet"}'
curl -i localhost:5000/<code-from-above>
```

## Architecture from the video (HLD)

```
Browser ─▶ DNS
   │
   ▼
Load balancer ─▶ App servers (stateless, x3) ─┬─▶ Cache (Redis)        read-heavy, < 100 ms
                                               ├─▶ Database (SQL / KV)  code → long URL
                                               └─▶ Message queue ─▶ Analytics worker ─▶ Analytics store
```

Back-of-the-envelope: 100 M new links/month ≈ 40 writes/s · 100 reads per write ≈ 4,000 reads/s · 6 B records × 500 B ≈ 3 TB over 5 years.

## Interview questions

**Basic: what is the difference between HLD and LLD?**
HLD defines the major components and how they interact (servers, cache, database, queues). LLD defines the inside of one component: classes, methods, schema and API contracts.

**Intermediate: "the system must handle 10,000 requests per second": functional or non-functional?**
Non-functional. It says how well the system performs, not which feature it provides.

**Advanced: read-heavy system, strict latency, data must never be stale. What trade-off, and how do you handle it?**
A cache improves latency but risks stale data. Update or invalidate the cache on every write, use short TTLs, or read critical data from the primary database, accepting more latency and load in exchange for correctness.

## 🏆 Lead Engineer challenge

Design a **ticket booking system for movie theatres**:
1. Write 5 functional and 5 non-functional requirements.
2. Draw a high-level design.
3. Two people try to book the **last seat** at the same moment. Which trade-off do you make?

<details>
<summary>Hint (open after you've tried)</summary>

- FR: browse shows, see the seat map, hold seats, pay, get a ticket, cancel. NFR: no double booking (consistency!), seat map < 200 ms, survive opening-night spikes, payments secure, 99.9 % uptime.
- HLD: clients → load balancer → booking service + show/seat service → a relational DB (transactions) for seats/bookings, cache for show listings and seat maps, queue for e-mails/tickets.
- Last seat: choose **consistency over availability** for the booking step. Use a short **seat hold** (e.g. 5–10 min) created with a unique constraint or `UPDATE … WHERE status = 'free'` (optimistic concurrency). Exactly one user wins; the other gets "seat just taken". It's fine for the *seat map view* to be slightly stale (cached), but the *booking write* must be strongly consistent.
</details>

Post your design in the YouTube comments!
