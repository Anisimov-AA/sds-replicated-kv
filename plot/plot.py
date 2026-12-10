"""Graphs and a summary table from the load tester CSVs.

    py plot/plot.py [results-dir] [plots-dir]

For every config (leader-w5r1, leader-w1r5, leader-w3r3, leaderless) it draws three figures,
each with one panel per write ratio:
  <config>-reads.png     distribution of read latency  (log y, so the long tail is visible)
  <config>-writes.png    distribution of write latency
  <config>-intervals.png distribution of the time between a read and a write of the same key
and writes summary.md with latency percentiles and stale-read counts for all 16 runs
(stale = the assignment check, strict = write finished before the read, plus reads that
overlapped a write of the same key and got the old value).
"""
import csv
import glob
import os
import re
import sys
from collections import defaultdict

import matplotlib

matplotlib.use("Agg")
import matplotlib.pyplot as plt  # noqa: E402

RESULTS = sys.argv[1] if len(sys.argv) > 1 else "results"
PLOTS = sys.argv[2] if len(sys.argv) > 2 else "plots"
CONFIGS = ["leader-w5r1", "leader-w1r5", "leader-w3r3", "leaderless"]
TITLES = {
    "leader-w5r1": "Leader-Follower W=5 R=1",
    "leader-w1r5": "Leader-Follower W=1 R=5",
    "leader-w3r3": "Leader-Follower W=3 R=3",
    "leaderless": "Leaderless W=5 R=1",
}


def load(path):
    with open(path, newline="") as f:
        return list(csv.DictReader(f))


def pct(values, p):
    if not values:
        return 0
    s = sorted(values)
    return s[min(len(s) - 1, max(0, int(round(p / 100 * len(s))) - 1))]


def find_runs():
    runs = defaultdict(dict)  # config -> write% -> rows
    for path in glob.glob(os.path.join(RESULTS, "*.csv")):
        m = re.match(r"(.+)-w(\d+)\.csv$", os.path.basename(path))
        if m:
            runs[m.group(1)][int(m.group(2))] = load(path)
    return runs


def histogram_figure(config, by_ratio, select, value, xlabel, name, log_y=True, clip_pct=None):
    ratios = sorted(by_ratio)
    fig, axes = plt.subplots(1, len(ratios), figsize=(4 * len(ratios), 3.4), squeeze=False)
    for ax, ratio in zip(axes[0], ratios):
        rows = [r for r in by_ratio[ratio] if select(r)]
        vals = [value(r) for r in rows if value(r) is not None]
        if clip_pct and vals:
            limit = pct(vals, clip_pct)
            vals = [v for v in vals if v <= limit]
        if vals:
            ax.hist(vals, bins=50, color="#4a78b5")
            ax.axvline(pct(vals, 50), color="#2b8a3e", lw=1, label=f"p50 {pct(vals, 50):.0f}")
            ax.axvline(pct(vals, 99), color="#c92a2a", lw=1, label=f"p99 {pct(vals, 99):.0f}")
            ax.legend(fontsize=8)
        else:
            ax.text(0.5, 0.5, "no data", ha="center", va="center", transform=ax.transAxes)
        if log_y:
            ax.set_yscale("log")
        ax.set_title(f"{ratio}% writes / {100 - ratio}% reads (n={len(vals)})", fontsize=9)
        ax.set_xlabel(xlabel)
        ax.grid(alpha=0.3)
    axes[0][0].set_ylabel("requests" + (" (log)" if log_y else ""))
    fig.suptitle(f"{TITLES.get(config, config)}: {name}")
    fig.tight_layout()
    out = os.path.join(PLOTS, f"{config}-{name.split()[0]}.png")
    fig.savefig(out, dpi=130)
    plt.close(fig)
    return out


def ok(r):
    return r["status"] in ("200", "201", "404")


def in_window_reads(reads, writes):
    """Reads that ran at the same time as a write of the same key and still got an older version.

    Counted after the run from the CSV, because during the run the client cannot know the
    version a write still in flight will get. With W=N (W=5, leaderless) this is the only
    place the inconsistency window shows: the client gets 201 only after every node has it.
    """
    by_key = defaultdict(list)
    for w in writes:
        if w["status"] == "201":
            start = int(w["start_ms"])
            by_key[w["key"]].append((start, start + int(w["latency_ms"]), int(w["version"])))
    count = 0
    for r in reads:
        r_start = int(r["start_ms"])
        r_end = r_start + int(r["latency_ms"])
        version = int(r["version"])
        if any(ws < r_end and we > r_start and wv > version for ws, we, wv in by_key[r["key"]]):
            count += 1
    return count


def summary_row(config, ratio, rows):
    reads = [r for r in rows if r["type"] == "READ" and ok(r)]
    writes = [r for r in rows if r["type"] == "WRITE" and ok(r)]
    rl = [int(r["latency_ms"]) for r in reads]
    wl = [int(r["latency_ms"]) for r in writes]
    stale = sum(r["stale"] == "1" for r in reads)
    strict = sum(r["stale_strict"] == "1" for r in reads)
    window = in_window_reads(reads, writes)
    errors = sum(not ok(r) for r in rows)
    span = (max(int(r["start_ms"]) + int(r["latency_ms"]) for r in rows) - min(int(r["start_ms"]) for r in rows)) / 1000
    share = lambda n: f"{n} ({100 * n / len(reads):.1f}%)" if reads else "0"
    return (f"| {TITLES.get(config, config)} | {ratio}/{100 - ratio} | {len(rows) / span:.0f} | "
            f"{pct(rl, 50)} / {pct(rl, 99)} | {pct(wl, 50)} / {pct(wl, 99)} | "
            f"{share(stale)} | {share(strict)} | {share(window)} | {errors} |")


def main():
    os.makedirs(PLOTS, exist_ok=True)
    runs = find_runs()
    if not runs:
        sys.exit(f"no <config>-w<NN>.csv files in {RESULTS}")
    lines = [
        "| config | writes/reads % | req/s | read p50 / p99 ms | write p50 / p99 ms "
        "| stale reads | strict stale | old value during a write | errors |",
        "|---|---|---|---|---|---|---|---|---|",
    ]
    for config in [c for c in CONFIGS if c in runs] + [c for c in runs if c not in CONFIGS]:
        by_ratio = runs[config]
        is_read = lambda r: r["type"] == "READ" and ok(r)
        is_write = lambda r: r["type"] == "WRITE" and ok(r)
        latency = lambda r: int(r["latency_ms"])
        gap = lambda r: int(r["gap_ms"]) if int(r["gap_ms"]) >= 0 else None
        print(histogram_figure(config, by_ratio, is_read, latency, "read latency (ms)", "reads latency"))
        print(histogram_figure(config, by_ratio, is_write, latency, "write latency (ms)", "writes latency"))
        print(histogram_figure(config, by_ratio, ok, gap, "ms between a read and a write of the same key",
                               "intervals read-write", log_y=False, clip_pct=99))
        for ratio in sorted(by_ratio):
            lines.append(summary_row(config, ratio, by_ratio[ratio]))
    with open(os.path.join(PLOTS, "summary.md"), "w") as f:
        f.write("\n".join(lines) + "\n")
    print("\n".join(lines))


if __name__ == "__main__":
    main()
