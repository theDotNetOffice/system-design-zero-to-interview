"""Ep 07 · Capacity Estimation — back-of-the-envelope calculator (stdlib only).

    python capacity.py                       # the photo-app example from the video
    python capacity.py reads=100 years=5     # what-if: change any assumption
"""
import math, sys
from dataclasses import dataclass, replace

SECONDS_PER_DAY = 100_000        # ≈ 86,400, rounded like on a whiteboard


@dataclass(frozen=True)
class Assumptions:
    daily_users: int = 10_000_000
    reads: float = 50                # feed loads per user per day
    writes: float = 0.1              # uploads per user per day (10 % upload 1 photo)
    read_bytes: int = 500_000        # 500 KB feed response
    write_bytes: int = 2_000_000     # 2 MB photo
    peak: float = 3                  # peak = 3 × average
    replicas: int = 3
    years: int = 1
    session_min: float = 10
    per_server_rps: float = 1_000    # measured by a load test at safe CPU
    spare: int = 3


def avg_rps(per_day): return per_day / SECONDS_PER_DAY
def peak_rps(per_day, peak): return avg_rps(per_day) * peak
def concurrent(dau, minutes): return dau * minutes / 1_440                    # Little's law
def storage_bytes(writes_day, size, years, replicas): return writes_day * size * 365 * years * replicas
def gbps(rps, size): return rps * size * 8 / 1e9
def servers(peak, per_server, spare): return math.ceil(peak / per_server) + spare


def fmt_bytes(b):
    for unit, v in (("PB", 1e15), ("TB", 1e12), ("GB", 1e9), ("MB", 1e6)):
        if b >= v:
            x = b / v                    # ≥ 10 → whole number (10.95 → "11"), else one decimal
            return (f"{x:.0f}" if x >= 10 else f"{x:.1f}".rstrip("0").rstrip(".")) + " " + unit
    return f"{b:.0f} B"


def fmt_n(n):
    for unit, v in (("M", 1e6), ("K", 1e3)):
        if n >= v: return f"{n / v:.1f}".rstrip("0").rstrip(".") + unit
    return f"{n:.0f}"


def estimate(a: Assumptions):
    reads_day = a.daily_users * a.reads
    p = peak_rps(reads_day, a.peak)
    return {
        "avg_reads_s": avg_rps(reads_day),
        "peak_reads_s": p,
        "peak_writes_s": peak_rps(a.daily_users * a.writes, a.peak),
        "concurrent_peak": concurrent(a.daily_users, a.session_min) * a.peak,
        "storage": storage_bytes(a.daily_users * a.writes, a.write_bytes, a.years, a.replicas),
        "gbps_peak": gbps(p, a.read_bytes),
        "servers": servers(p, a.per_server_rps, a.spare),
    }


def report(a):
    r = estimate(a)
    print(f"peak reads/s : {fmt_n(r['peak_reads_s'])}   concurrent (peak): {fmt_n(r['concurrent_peak'])}")
    print(f"storage      : {fmt_bytes(r['storage'])}   bandwidth (peak): {r['gbps_peak']:.0f} Gbps")
    print(f"servers      : {r['servers']}")


if __name__ == "__main__":
    a = Assumptions()
    for arg in sys.argv[1:]:
        k, v = arg.split("=")
        a = replace(a, **{k: type(getattr(a, k))(float(v))})
    report(a)
