# Ep 06 · CDN and Edge Computing

**Module 1: System Design Foundations** · CDN, edge caching, static vs dynamic content, cache distribution, edge computing

▶ Video: *System Design Ep 6* on [The DotNet Office](https://www.youtube.com/channel/UC1w8PYnoskwmlKtdlWhg9eQ) · @thedotnetoffice

## What this code shows

| Project | What it does |
|---|---|
| `csharp/CdnDemo` | The **origin**. Static files get `Cache-Control: public, max-age=31536000, immutable` (safe because `asp-append-version` puts a hash in the URL). `/prices` is public-dynamic: `s-maxage=60` + **ETag → 304**. `/cart` is `private, no-store`. Optional `--originDelayMs 200` simulates distance. |
| `csharp/EdgeSimulator` | A tiny **CDN edge** in a console app: dictionary + expiry, reads `Cache-Control` from the origin, prints HIT/MISS, latency and hit ratio. |
| `python/cdn.py` | Origin + `EdgeCache` (stdlib): hits, misses, no-store, TTL staleness, ETag revalidation. |
| `java/EdgeCache.java` | Same in plain JDK. |

## How to run

```bash
dotnet run --project csharp/CdnDemo -- --originDelayMs 200     # origin on :5000
dotnet run --project csharp/EdgeSimulator                      # the edge
```

Expected: `/js/app.js` 1 MISS (~200 ms) then 99 HITs (< 1 ms); `/cart` 100 MISSes (never cached); `/prices` cached for 60 s. Change a price with `POST /prices/phone/449` and watch the edge serve the old price until the TTL ends.

| Language | Self-test |
|---|---|
| Python 3.10+ | `cd python && python test_ep06.py` |
| Java 17+ | `cd java && java EdgeCache.java --test` |

## Cache-Control cheat sheet

| Header | Browser | CDN | Use for |
|---|---|---|---|
| `public, max-age=31536000, immutable` | 1 year | 1 year | versioned static files (`app.3f9a1c.js`, `?v=hash`) |
| `public, max-age=0, s-maxage=60` | revalidate | 60 s | public dynamic: product pages, price lists |
| `public, s-maxage=30, stale-while-revalidate=60` | – | 30 s + serve stale while refreshing | spiky public pages |
| `private, max-age=0` | yes (short) | **never** | per-user pages |
| `no-store` | never | never | carts, balances, anything sensitive |

## Architecture (HLD)

```
Users (everywhere) ─▶ nearest edge (PoP) ─▶ regional shield ─▶ origin
                         │  ƒ edge functions             ├─ blob storage (static files)
                         │  (auth check, geo redirect,   └─ load balancer ─▶ app servers (/api passes through)
                         │   A/B tests, bot blocking)
```

Tech: Azure Front Door · AWS CloudFront (+ CloudFront Functions, Lambda@Edge) · Cloudflare (+ Workers) · Akamai · Fastly. In ASP.NET Core: `UseStaticFiles` + `OnPrepareResponse`, `asp-append-version`, `AddOutputCache`, `AddResponseCaching`.

## Interview questions

**Basic: what problem does a CDN solve?** Distance. It serves content from edge servers near users, which lowers latency and reduces load and bandwidth on the origin.

**Intermediate: how do you update a static file cached for a year?** Don't purge it. Give the new version a new file name (version or hash), so it has a new cache key, and point the HTML to the new name.

**Advanced: dynamic product pages spike during a sale. How can a CDN help?** Cache the public parts with a short `s-maxage` (10–60 s), use `stale-while-revalidate` and an origin shield, and load the private parts (cart, user name) separately with no caching.

## 🏆 Lead Engineer challenge

A **news site** gets most of its traffic in the **first 10 minutes** after a breaking story. Articles can be **corrected** after publishing. Design the caching: which content gets which TTL, how corrections reach readers quickly, and what runs at the edge.

<details>
<summary>Hint (open after you've tried)</summary>

- Assets (CSS/JS/images): versioned names, 1 year, immutable. Article HTML: short `s-maxage` (30–60 s) + `stale-while-revalidate`, browser `max-age=0` — the edge absorbs the spike, readers are at most a minute behind.
- Corrections: **purge by tag / surrogate key** (e.g. `article-123`) from the CMS on publish — one API call invalidates the article page, its AMP/JSON versions and section pages that list it. Short TTL is the safety net if a purge is slow.
- Origin protection: origin shield + request collapsing, so a purge of a hot article doesn't cause a stampede.
- Edge: geo/region redirects, paywall/subscriber token check (cache the public article, gate at the edge), bot blocking, A/B headlines. Personal bits (logged-in name, "saved articles") load client-side from an uncached API.
</details>

Post your design in the YouTube comments!
