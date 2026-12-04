"""Self-test for Ep 07: python test_ep07.py — the numbers from the video."""
from dataclasses import replace
from capacity import Assumptions, estimate, fmt_bytes, fmt_n

r = estimate(Assumptions())
assert round(r["avg_reads_s"]) == 5_000 and round(r["peak_reads_s"]) == 15_000
assert fmt_n(r["concurrent_peak"]) == "208.3K"
assert fmt_bytes(r["storage"]) == "2.2 PB"
assert round(r["gbps_peak"]) == 60 and r["servers"] == 18
print("photo app    : 15K peak reads/s · 2.2 PB · 60 Gbps · 18 servers ✔")

r2 = estimate(replace(Assumptions(), reads=100))
assert round(r2["peak_reads_s"]) == 30_000 and round(r2["gbps_peak"]) == 120 and r2["servers"] == 33
print("feed 100×/day: 30K/s · 120 Gbps · 33 servers ✔")

r3 = estimate(replace(Assumptions(), years=5))
assert fmt_bytes(r3["storage"]) == "11 PB"
print("keep 5 years : 11 PB ✔")

# quiz: 100 M requests per day
assert round(100_000_000 / 86_400) == 1157            # ≈ 1,200 RPS
print("100 M/day    : ≈ 1,200 RPS ✔")
print("all Ep 07 checks passed ✔")
