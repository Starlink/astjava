# Transform performance: Java against Rust and C

Timings of this library's transforms against the Rust port and the reference C library, on the Rust port's benchmark cases, on one machine on 2026-12-04.

## Summary

- For few points per call, Java is about three times faster than C and about twice as slow as Rust: C's fixed cost of about 540 ns per call dominates there.
- For many points, Java takes 1.4 times C's time and 1.8 times Rust's per point (geometric means over 94 case-directions).
- Where the work is per-point arithmetic (NormMap, PolyMap, the WcsMap projections, SphMap, SlaMap), Java is close to Rust and often faster than C; the worst ratios are on Mappings that do almost nothing per point, where Java's loop costs about 1 ns per point more.
- The Rubin LSST FrameSet transforms at 120 ns per point forward at a million points, against C's 212 and Rust's 83.
- About 120 ns of Java's 165 ns cost for a single-point call is one allocation, `new double[nout][npoint]`, which HotSpot makes through a slow runtime call because its sizes are not constants; allocating the rows one by one costs 10 ns, and writing into a reused buffer the transform itself takes 19 ns, against Rust's 35.

## Method

The cases, inputs and timing rule are those of the Rust port's `ast-bench` (`reference/starlink-ast-rs/crates/ast-bench`), so that the Java timings stand beside its C and Rust timings.

- The set is ast-bench's `bench` set: one plain Mapping of each class, then the real-world FrameSets and Mappings of the core fixtures (LSST, DSS, the JCMT ACSIS cube and others), 48 entries and 94 case-directions.
- The inputs are each case's oracle rows: at 100 points or fewer, only rows that are good in every input and output; above, all rows, repeated.
- Calls are repeated until a sample takes at least 1 ms, and samples are taken until a budget has passed (1 s at a million points, 200 ms otherwise) and at least seven were taken; the median time per point is reported.
- C is the pinned library (`51123135`) built `-O3 -ffp-contract=off` by `tools/perf/build_c_engine.sh` and called through `astTranN`.
- Rust is the pinned port (`c767069a`) in its release build, timed through per-axis arrays (`rust-cols`) at 100 points or fewer and through its own point views (`rust`) above, as the Rust port's own reports take it.
- Java is this library at `b23d6bf` on OpenJDK 21.0.13.1, timed through the public `Mapping.tranP` after 300 ms of warm-up per case so that the JIT has compiled it.
- `tranP` allocates new output arrays on every call, where C and Rust write into arrays the caller owns; `-Dbench.into=true` times the transform into an output array made once, on ten cases, to separate the two costs.
- The machine was an Apple M1 Ultra (20 cores) on macOS, the machine of the Rust port's records; the engines ran one after another, at a load average of 4 to 8, so absolute times are approximate and the ratios are the steadier figure.
- The rows repeat at large N, which suits branch prediction better than real data; the bias is the same for every engine.

The Rust/C ratios of this run (0.15, 0.22, 0.39, 0.80 and 0.78 at the five point counts) agree with the Rust port's record of 2026-10-30 (0.150, 0.220, 0.397, 0.812 and 0.792), so this run reproduces that comparison.

The raw timings of all five engines are in [`docs/perf/2026-12-04-macos-aarch64-bench.tsv`](../perf/2026-12-04-macos-aarch64-bench.tsv).

## Time per point

Geometric means over the 94 case-directions, in ns per point.

| Points per call | C | Rust | Java | Java / C | Java / Rust | Rust / C |
| --- | --- | --- | --- | --- | --- | --- |
| 1 | 1207 | 177 | 407 | 0.34 | 2.30 | 0.15 |
| 10 | 158 | 34.1 | 70.7 | 0.45 | 2.07 | 0.22 |
| 100 | 37.7 | 14.8 | 28.2 | 0.75 | 1.90 | 0.39 |
| 100 000 | 14.4 | 11.5 | 20.9 | 1.45 | 1.82 | 0.80 |
| 1 000 000 | 15.0 | 11.7 | 21.0 | 1.40 | 1.79 | 0.78 |

## The cost of one call

A one-point transform through a ZoomMap, in ns per call.

| Engine | ns per call |
| --- | --- |
| C, `astTranN` | 540 |
| Rust, per-axis arrays | 35 |
| Java, `tranP` | 164 |
| Java, into a reused output array | 19 |

The same holds for the other plain Mappings: through `tranP`, every one-point call of a cheap Mapping costs 130 to 170 ns in Java, against 28 to 40 ns in Rust and about 540 ns in C.

The parts of the `tranP` call, timed one at a time on the same ZoomMap with JDK 21 (fastest of 15 samples of two million calls):

| Part | ns |
| --- | --- |
| `tranP`, the whole public call | 144 |
| `Mapping.transform`, which allocates the output with `new double[nout][npoint]` | 135 |
| `new double[nout][npoint]` alone, sizes not constant | 120 |
| the same output allocated one row at a time | 10 |
| the public call's checks (`validateMapping`) | 7 |
| the transform's checks and loop, into a reused output array | 14 |
| checks, rows allocated one at a time, and the transform | 27 |

So the public API needs no change to be fast for single points: allocating its output one row at a time would take a one-point `tranP` from about 145 ns to about 30 ns.
The library allocates 85 such arrays with sizes that are not constants, in 42 files, among them the intermediate arrays of every CmpMap in series, which every FrameSet transform goes through.

## Real-world FrameSets

Forward transform, in ns per point.

| FrameSet | C, N=1 | Rust, N=1 | Java, N=1 | C, 1M | Rust, 1M | Java, 1M | Java / C, 1M |
| --- | --- | --- | --- | --- | --- | --- | --- |
| Rubin LSST (`wcsconv/inputs/lsst.ast`) | 19 098 | 7 162 | 5 184 | 212 | 83 | 120 | 0.57 |
| LSST with a SplineMap distortion (`lsst2.ast`) | 20 990 | 8 070 | 8 835 | 417 | 253 | 495 | 1.19 |
| DSS plate solution (`dss.ast`) | 8 408 | 2 075 | 2 692 | 93 | 94 | 167 | 1.79 |
| Celestial (`timj.ast`) | 12 401 | 2 348 | 3 083 | 114 | 96 | 193 | 1.69 |
| JCMT ACSIS cube (`a20070718_00010_02_cube.ast`) | 15 843 | 2 766 | 3 384 | 60 | 57 | 102 | 1.71 |
| 3-d spectral cube (`wcsconv/expected/jan.ast`) | 9 149 | 1 781 | 2 244 | 56 | 51 | 90 | 1.61 |

Inverse at a million points, the LSST FrameSet takes 417 ns per point in Java against C's 886 (0.47); the others are 0.90 to 1.34 times C.

## By Mapping class at a million points

Forward transform, in ns per point.

| Mapping | C | Rust | Java | Java / C |
| --- | --- | --- | --- | --- |
| NormMap | 33.0 | 6.3 | 6.4 | 0.20 |
| PolyMap, degree 5 | 59.9 | 11.4 | 15.6 | 0.26 |
| WcsMap TAN | 61.2 | 24.3 | 36.3 | 0.59 |
| WcsMap SIN | 51.1 | 24.6 | 31.3 | 0.61 |
| SphMap | 42.2 | 16.7 | 28.0 | 0.66 |
| SlaMap, equatorial to galactic | 51.9 | 54.6 | 44.9 | 0.87 |
| MatrixMap, full 3×3 | 12.1 | 3.4 | 11.1 | 0.92 |
| ChebyMap, degree 3 | 40.2 | 33.4 | 56.3 | 1.40 |
| SplineMap, 5×5 cubic | 188 | 169 | 293 | 1.56 |
| MathMap, linear | 4.0 | 7.8 | 10.4 | 2.6 |
| CmpMap in series | 1.2 | 1.1 | 3.7 | 3.1 |
| ShiftMap, WinMap, ZoomMap | 0.5 | 0.5 | 1.5 | 3.1 |
| UnitMap, PermMap | 0.3 | 0.5 | 1.3 to 1.5 | 4.0 to 4.8 |

For the cheap Mappings at the bottom of the table, writing into a reused output array saves only about 0.2 ns per point (1.5 to 1.3 for ShiftMap), so their extra nanosecond is in the transform loop, not in the allocation.

## Where Java could be faster

- A single-point call spends about 120 ns allocating its output with `new double[nout][npoint]`, a slow runtime call in HotSpot when the sizes are not constants, against 10 ns for the same rows allocated one at a time; the 85 such allocations, CmpMap's among them, are most of Java's small-N gap to Rust.
- A FrameSet's transform builds its base-to-current Mapping on every call, copying each Mapping on the path, which adds to the small-N cost of every FrameSet.
- The cheap linear Mappings cost about 1 ns per point more than in C and Rust, which matters only where they dominate a pipeline.

## Reproducing

Java, from this repository's root, with the `reference/starlink-ast-rs` submodule checked out:

    export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home
    mvn -q test-compile
    tools/bench/run.sh java.tsv
    tools/bench/run.sh java-into.tsv cases.txt -Dbench.into=true

where `cases.txt` holds the lines of the `bench` set to time that way.

C and Rust, in a copy of the Rust port made with `git archive` (so that the submodule is not modified), with this repository's `reference/starlink-ast` exported into its `reference/starlink-ast` as a git repository:

    sh tools/perf/build_c_engine.sh bench
    cargo build --release -p ast-bench --features c-oracle
    target/release/ast-bench run --set bench --engine both --format tsv > rc.tsv

Then `python3 tools/bench/compare.py rc.tsv java.tsv` prints the tables above.
