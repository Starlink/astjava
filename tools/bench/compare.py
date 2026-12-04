"""Summarise ast-bench timings of C, Rust and Java as Markdown tables.

Usage: python3 tools/bench/compare.py TSV [TSV ...]

Each TSV is ast-bench's (engines c, rust, rust-cols) or tools/bench/JavaBench's (engine java)
output, or a record joining them such as docs/perf/2026-12-04-macos-aarch64-bench.tsv.
Rust is taken as rust-cols at N <= 100 and rust above, as Rust's own reports take it.
"""

import csv
import math
import sys
from collections import defaultdict

NS = [1, 10, 100, 100000, 1000000]


def read(path):
    rows = {}
    with open(path, encoding="utf-8") as f:
        lines = [line for line in f if not line.startswith("#")]
    for r in csv.DictReader(lines, delimiter="\t"):
        rows[(r["case"], r["dir"], int(r["n"]), r["engine"])] = float(r["median_ns"])
    return rows


def gmean(xs):
    return math.exp(sum(math.log(x) for x in xs) / len(xs)) if xs else float("nan")


def main(paths):
    d = {}
    for path in paths:
        d.update(read(path))
    keys = sorted({(c, dr, n) for (c, dr, n, e) in d})
    table = defaultdict(dict)
    for c, dr, n in keys:
        for e in ("c", "rust", "rust-cols", "java"):
            if (c, dr, n, e) in d:
                table[(c, dr, n)][e] = d[(c, dr, n, e)]
    print("## Geometric means over rows timed by all engines")
    print("| N | rows | Java/C | Java/Rust | Rust/C | C ns/pt (gm) | Rust ns/pt (gm) | Java ns/pt (gm) |")
    print("|---|---|---|---|---|---|---|---|")
    for n in NS:
        rust_eng = "rust-cols" if n <= 100 else "rust"
        rows = [t for (c, dr, nn), t in table.items() if nn == n and {"c", rust_eng, "java"} <= t.keys()]
        jc = gmean([t["java"] / t["c"] for t in rows])
        jr = gmean([t["java"] / t[rust_eng] for t in rows])
        rc = gmean([t[rust_eng] / t["c"] for t in rows])
        print(
            f"| {n} | {len(rows)} | {jc:.2f} | {jr:.2f} | {rc:.2f} | "
            f"{gmean([t['c'] for t in rows]):.1f} | {gmean([t[rust_eng] for t in rows]):.1f} | "
            f"{gmean([t['java'] for t in rows]):.1f} |"
        )
    for n in (1, 1000000):
        rust_eng = "rust-cols" if n <= 100 else "rust"
        rows = sorted(
            ((t["java"] / (t[rust_eng] if n == 1 else t["c"]), c, dr, t) for (c, dr, nn), t in table.items()
             if nn == n and {"c", rust_eng, "java"} <= t.keys()),
        )
        print(f"\n## N={n}: Java/" + ("Rust" if n == 1 else "C") + ", best and worst")
        print("| case | dir | C | Rust | Java | ratio |")
        print("|---|---|---|---|---|---|")
        sel = rows[:6] + rows[-8:] if len(rows) > 14 else rows
        for ratio, c, dr, t in sel:
            print(f"| {c} | {dr} | {t['c']:.1f} | {t[rust_eng]:.1f} | {t['java']:.1f} | {ratio:.2f} |")
    print("\n## Real-world FrameSets and Mappings (ns per point, forward / inverse)")
    print("| case | N | C | Rust | Java | Java/C |")
    print("|---|---|---|---|---|---|")
    for (c, dr, n), t in sorted(table.items()):
        if "/" in c and n in (1, 100, 1000000) and {"c", "java"} <= t.keys():
            rust_eng = "rust-cols" if n <= 100 else "rust"
            print(f"| {c} {dr} | {n} | {t['c']:.1f} | {t.get(rust_eng, float('nan')):.1f} | {t['java']:.1f} | {t['java']/t['c']:.2f} |")
    missing = [(c, dr, n) for (c, dr, n), t in table.items() if "java" not in t]
    print(f"\nrows without a Java timing: {len(missing)}")
    for m in missing[:20]:
        print("  ", m)


if __name__ == "__main__":
    main(sys.argv[1:])
