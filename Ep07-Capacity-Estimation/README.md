# Ep 07 · Capacity Estimation

**Module 1: System Design Foundations** · QPS, RPS, concurrent users, storage, bandwidth, peak traffic estimation

▶ Video: *System Design Ep 7* on [The DotNet Office](https://www.youtube.com/channel/UC1w8PYnoskwmlKtdlWhg9eQ) · @thedotnetoffice

## What this code shows

| Project | What it does |
|---|---|
| `csharp/CapacityCalculator` | `record Assumptions` + `static class Estimate`: average/peak RPS, concurrent users (Little's law), storage, bandwidth in Gbps, servers needed, readable formatting. Change one assumption, run again. |
| `python/capacity.py` | Same calculator; what-ifs from the command line: `python capacity.py reads=100 years=5`. |
| `java/Capacity.java` | Same in plain JDK, with a `--test` self-test of the video's numbers. |

## How to run

```bash
dotnet run --project csharp/CapacityCalculator
# peak reads/s : 15K   concurrent (peak): 208.3K
# storage      : 2.2 PB   bandwidth (peak): 60 Gbps
# servers      : 18
```

| Language | Self-test |
|---|---|
| Python 3.10+ | `cd python && python test_ep07.py` |
| Java 17+ | `cd java && java Capacity.java --test` |

## The method (5 steps + servers)

| Step | Formula |
|---|---|
| ① Assumptions | DAU, actions per user, read:write ratio, object sizes — **say them out loud** |
| ② Traffic | requests/day = DAU × actions · avg RPS = requests/day ÷ 86,400 (≈ 100,000) · peak = avg × 2–3 (more for events) |
| ③ Concurrent users | Little's law: concurrent = arrival rate × time spent ≈ DAU × session minutes ÷ 1,440 |
| ④ Storage | writes/day × item size × 365 × years × replicas (often 3) |
| ⑤ Bandwidth | out = read RPS × response size · in = write RPS × upload size · × 8 for bits |
| → Servers | peak RPS ÷ RPS one server handles at safe CPU (load test!) + spares |

Handy numbers: 1 M/day ≈ 12/s · 100 M/day ≈ 1,200/s · KB → MB → GB → TB → PB, ×1000 each. Round hard; the **order of magnitude** is what matters.

## Worked example: photo app, 10 M DAU

| | Calculation | Result |
|---|---|---|
| Reads | 10 M × 50 = 500 M/day ÷ 100 K s | 5,000/s avg · **15,000/s peak** |
| Writes | 10 % × 10 M = 1 M/day ÷ 86,400 | ≈ 12/s · 35 peak → read-heavy (≈ 500:1) |
| Concurrent | 10 M × 10 min ÷ 1,440 | ≈ 70 K avg · 200 K peak |
| Storage | 1 M × 2 MB = 2 TB/day × 365 × 3 | 730 TB/yr → **≈ 2.2 PB** → object storage |
| Bandwidth | 5,000/s × 500 KB × 8 | 20 Gbps avg · **60 Gbps peak** → CDN (Ep 6) |
| Servers | 15,000 ÷ 1,000 + 3 spare | **≈ 18** |
| Database | 15,000 × 3 queries | 45,000 QPS → cache + read replicas |

## Interview questions

**Basic: 100 million requests per day — average RPS?** About 1,200 (100 M ÷ 86,400), or roughly 1,000 with the 100,000-seconds shortcut.

**Intermediate: daily active users vs concurrent users?** Daily users counts everyone who used the app that day; concurrent users counts people active at the same moment — use Little's law: arrival rate × time spent.

**Advanced: 15,000 RPS at peak → how many servers?** Load test one server to find the RPS it handles at a safe CPU level, divide the peak by that, then add spare capacity for failures, deployments and growth.

## 🏆 Lead Engineer challenge

A **chat app**: **50 M DAU**, each sends **40 messages/day**, **1 KB** per message, messages kept **5 years**. Estimate the peak messages per second, the storage and the number of open connections — then say which number worries you most.

<details>
<summary>Hint (open after you've tried)</summary>

- Messages: 50 M × 40 = 2 B/day ÷ ~86,400 ≈ **23 K/s avg**, ×3 peak ≈ **70 K/s** (and each message fans out to every recipient's connection — group chats multiply deliveries).
- Storage: 2 B × 1 KB = 2 TB/day → × 365 × 5 ≈ 3.65 PB → × 3 replicas ≈ **11 PB** (+ indexes, attachments stored separately).
- Connections: if users are online ~1 hour/day spread unevenly, concurrent ≈ 50 M × 60 ÷ 1,440 ≈ 2 M avg, **~5–6 M at peak** open WebSockets. At ~50–100 K connections per gateway server that's ~60–120 gateway servers.
- The scary number is usually the **open connections** (memory, sticky long-lived sockets, reconnect storms after a deploy/outage) — and the per-message fan-out writes, not the raw storage.
</details>

Post your numbers in the YouTube comments!
