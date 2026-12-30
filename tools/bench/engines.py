#!/usr/bin/env python3
"""Compare the speed of this library with the Rust port's and the C library's.

    engines.py time -o times.tsv [--runs N] [--sides S,...] [--only name,...] [--rust DIR]
    engines.py tables times.tsv...
    engines.py figure times.tsv... figure.svg
    engines.py values --rust DIR [--only name,...]

The cases are those of the Rust port's crates/ast-bench/engines.txt, and the
method is that of its tools/perf/compare_engines.py, whose functions are used.
`time` runs EnginesBench.java and writes every time. With --rust, a checkout of
the port in which its `ast-bench` and the C library are built as
compare_engines.py says, it runs that in turn with Java, so that a change in
what else the computer is doing falls on all of them. `tables` prints medians as
Markdown and `figure` draws those of the two cameras; both take several files,
such as Java's times and the ones the port published. `values` compares the
coordinates the engines give.

Build the library and its tests first (mvn test-compile). Environment:
JAVA_HOME, the JDK whose javac and java are used.
"""

import argparse
import collections
import datetime
import os
import pathlib
import platform
import subprocess
import sys
import tempfile

ROOT = pathlib.Path(__file__).resolve().parents[2]
RUST = ROOT / "reference/starlink-ast-rs"
sys.path.insert(0, str(RUST / "tools/perf"))
sys.dont_write_bytecode = True
import compare_engines as rust_tool  # noqa: E402

ENGINES = {"java": "Java", "java-into": "Java, reused arrays", "rust": "Rust", "c": "C"}
BUILD = ROOT / "target/bench"
CLASSPATH = os.pathsep.join(str(p) for p in (BUILD, ROOT / "target/classes", ROOT / "target/test-classes"))


def output(*cmd, cwd=ROOT):
    """Run a command and return its output, ending the program if it fails."""
    done = subprocess.run([str(c) for c in cmd], stdout=subprocess.PIPE, text=True, cwd=cwd)
    if done.returncode:
        sys.exit(f"failed: {' '.join(str(c) for c in cmd)}")
    return done.stdout


def java_command():
    """Compile the harness and return the command that runs it."""
    tools = pathlib.Path(os.environ["JAVA_HOME"]) / "bin"
    BUILD.mkdir(parents=True, exist_ok=True)
    output(tools / "javac", "-nowarn", "-d", BUILD, "-cp", CLASSPATH, ROOT / "tools/bench/EnginesBench.java")
    return [tools / "java", "-Xmx8g", "-cp", CLASSPATH, "uk.ac.starlink.ast.EnginesBench", RUST / "crates"]


def fingerprint(java, args):
    """Describe what is timed, and on what."""
    cpu = platform.processor()
    if sys.platform == "darwin":
        cpu = output("sysctl", "-n", "machdep.cpu.brand_string").strip()
    version = subprocess.run([str(java), "-version"], stderr=subprocess.PIPE, text=True, check=True).stderr
    lines = [
        "commit: " + output("git", "describe", "--always", "--dirty", "--exclude=*").strip(),
        "date: " + datetime.date.today().isoformat(),
        f"machine: {cpu}; {platform.platform()}",
        "java: " + "; ".join(version.splitlines()),
        f"load average: {os.getloadavg()[0]:.1f} before",
    ]
    if args.rust:
        info = (args.rust / "target/perf/c/release/build-info.txt").read_text().split("\n")
        lines.append("rust: " + output("git", "describe", "--always", "--dirty", "--exclude=*", cwd=args.rust).strip())
        lines.append("c: " + "; ".join(line for line in info if line))
    return lines


def time(args):
    """Time every case, and write each time taken."""
    pick = ["--only", args.only] if args.only else []
    java = java_command()
    commands = [java + ["--sides", args.sides] + pick]
    if args.rust:
        native = [args.rust / "target/release/ast-bench", "engines", "--engine", "both"]
        commands.append(native + ["--sides", args.sides] + pick)
    with open(args.output, "w") as out:
        out.writelines(f"# {line}\n" for line in fingerprint(java[0], args))
        out.write(rust_tool.COLUMNS + "\n")
        for run in range(1, args.runs + 1):
            for command in commands:
                for line in output(*command).splitlines():
                    out.write(f"{run}\t{line}\n")
            out.flush()
            print(f"run {run} done", file=sys.stderr)


def read_times(paths):
    """Return the median time of each key over all the files, in seconds per call."""
    times = {}
    for path in paths:
        times.update(rust_tool.read_times(path))
    return times


def table(title, first, rows):
    """Print rows of values by engine, with Java's divided by the others'."""
    print(f"\n## {title}\n")
    ratios = [("java", "rust"), ("java", "c")]
    head = [first, *ENGINES.values()] + [f"{ENGINES[a]} / {ENGINES[b]}" for a, b in ratios]
    print(f"| {' | '.join(head)} |\n| --- |{' ---: |' * (len(head) - 1)}")
    for name, row in rows:
        cells = ["-" if row.get(e) is None else rust_tool.number(row[e]) for e in ENGINES]
        cells += [f"{row[a] / row[b]:.2f}" if row.get(a) and row.get(b) else "-" for a, b in ratios]
        print(f"| {name} | {' | '.join(cells)} |")


def per_point(times, case, way, points):
    """Return each engine's nanoseconds a point, for calls of up to `points`."""
    row = {}
    for engine in ENGINES:
        n = rust_tool.nearest(times, case, way, engine, points)
        if n is not None:
            row[engine] = times[rust_tool.Key(case, way, n, engine)] / n * 1e9
    return row


def tables(args):
    """Print the medians as Markdown tables."""
    times = read_times(args.times)
    ways = ("forward", "inverse")
    rows = []
    for case, (title, pixels) in rust_tool.CAMERAS.items():
        for way in ways:
            row = per_point(times, case, way, 1 << 24)
            rows.append((f"{title}, {way}", {e: v * pixels * 1e-9 for e, v in row.items()}))
    table("Seconds for every pixel of a detector", "Camera", rows)
    for case, (title, _) in rust_tool.CAMERAS.items():
        for way in ways:
            by_points = collections.defaultdict(dict)
            for key, seconds in times.items():
                if key[:2] == (case, way):
                    by_points[key.n][key.engine] = seconds / key.n * 1e9
            table(f"{title}, {way}: nanoseconds a point", "Points", sorted(by_points.items()))
    names = rust_tool.read_cases()
    for image, title in ((True, "Images"), (False, "Mappings")):
        for way in ways:
            rows = [(c, per_point(times, c, way, 65536)) for c, kind in names.items() if kind == image]
            table(f"{title}, {way}: nanoseconds a point of a 256 x 256 grid", "Case", rows)
    one = [(f"{c}, {w}", {e: v / 1e3 for e, v in per_point(times, c, w, 1).items()}) for c in names for w in ways]
    table("Microseconds for a call with one point", "Case", one)
    load = [(c, {e: v / 1e6 for e, v in per_point(times, c, "load", 1).items()}) for c, i in names.items() if i]
    table("Milliseconds to read an image and simplify its Mapping", "Case", load)


def figure(args):
    """Draw the speed of the two cameras' transforms."""
    rust_tool.SERIES = {"java": ("Java", "#8e44ad"), "rust": ("Rust", "#1757ac"), "c": ("C", "#f47230")}
    times = read_times(args.times)
    rust_tool.read_times = lambda _: times
    rust_tool.figure(argparse.Namespace(times=None, figure=args.figure))


def values(args):
    """Compare the coordinates of the images with the C library's and the port's."""
    names = args.only.split(",") if args.only else [c for c, image in rust_tool.read_cases().items() if image]
    java = java_command()
    with tempfile.TemporaryDirectory() as where:
        pick = ["--only", ",".join(names), "--values", where]
        output(args.rust / "target/release/ast-bench", "engines", "--engine", "both", *pick)
        output(*java, *pick)
        print("| Case | Direction | rust - c | java - c | java - rust |\n| --- | --- | ---: | ---: | ---: |")
        for case in names:
            naxes = 3 if case == "cube" else 2
            for way, unit in (("forward", "arcsec"), ("inverse", "pixels")):
                got = {}
                for engine in ("c", "rust", "java"):
                    path = pathlib.Path(where) / f"{case}-{way}-{engine}.f64"
                    axes = rust_tool.read_values(path, naxes)
                    got[engine] = axes[:2] if case == "cube" and way == "forward" else axes
                cells = []
                for one, two in (("rust", "c"), ("java", "c"), ("java", "rust")):
                    largest, unmatched = rust_tool.largest_difference(got[one], got[two], way == "forward")
                    cells.append(f"{largest:.1e}" + (f" ({unmatched} unmatched)" if unmatched else ""))
                print(f"| {case} | {way}, {unit} | {' | '.join(cells)} |")


def main():
    """Read the command line and do what it says."""
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    commands = parser.add_subparsers(dest="command", required=True)
    one = commands.add_parser("time")
    one.add_argument("-o", "--output", required=True)
    one.add_argument("--runs", type=int, default=5)
    one.add_argument("--sides", default=rust_tool.SIDES)
    one.add_argument("--only")
    one.add_argument("--rust", type=lambda p: pathlib.Path(p).resolve())
    one.set_defaults(run=time)
    one = commands.add_parser("tables")
    one.add_argument("times", nargs="+")
    one.set_defaults(run=tables)
    one = commands.add_parser("figure")
    one.add_argument("times", nargs="+")
    one.add_argument("figure")
    one.set_defaults(run=figure)
    one = commands.add_parser("values")
    one.add_argument("--rust", type=lambda p: pathlib.Path(p).resolve(), required=True)
    one.add_argument("--only")
    one.set_defaults(run=values)
    args = parser.parse_args()
    args.run(args)


if __name__ == "__main__":
    main()
