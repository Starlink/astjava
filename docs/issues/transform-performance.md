# Pending work: transform performance

Speed-ups found by the benchmark of 2026-12-04 ([report](../reports/2026-12-04-transform-performance.md), raw timings in [`docs/perf`](../perf/2026-12-04-macos-aarch64-bench.tsv)), none of which changes a result.
Each item gives the measurement that found it, so that the change can be timed against it with `tools/bench/run.sh` and `tools/bench/compare.py`.

## 1. Allocate two-dimensional arrays one row at a time

Status: open.

`new double[a][b]` with sizes that are not compile-time constants is a call into HotSpot's runtime (`multianewarray`), which took 120 ns on JDK 21 for a 2 × 1 array, where allocating the outer array and then each row took 10 ns.
`Mapping.transform` allocates its output this way, so a one-point `tranP` through a ZoomMap takes 144 ns, of which the transform itself is 14 ns and the public call's checks 7 ns.
With the output allocated one row at a time, checks, allocation and transform together took 27 ns, against the Rust port's 35 and C's 540.

The library has 85 such allocations in 42 files (`rg 'new double\[[^]]+\]\[[^]]+\]' src/main/java`).
The ones on every transform call come first: `Mapping.transform` and `Mapping.transformNanProtocol`, and CmpMap's intermediate arrays for a series (`CmpMap.java` 777 to 785), which every FrameSet transform goes through, so FrameSets at small N should gain several times 120 ns per call.

Approach: one package-private helper that allocates the outer array and each row, used at every site, with a test that the helper gives the shape and zeros `new double[a][b]` gives.

## 2. Transform into arrays the caller supplies

Status: open.

C's `astTranN`, `astTranP` and `astTran2` write their results into arrays the caller supplies (`astTranN( this, npoint, ncoord_in, indim, in, forward, ncoord_out, outdim, out )`, mapping.c), where jniast's `tranN`, `tranP` and `tran2` return new arrays.
Overloads that take the output arrays, as C's calls do, would let a caller that transforms the same number of points again and again, such as a display following the mouse from pixel to sky coordinates, reuse its arrays and make no garbage.
After item 1, they would save about 15 ns of a 30 ns one-point call; the larger gain is the allocation they avoid at large N and in tight loops.

These follow C's API, so they are not Java-only and need no separate discussion.
The internal `Mapping.transformInto` already transforms into supplied arrays; the overloads would add the public call's checks (`validateMapping`, the dimension checks with C's `AST__DIMIN` messages for an output that is too short) in front of it.

## 3. A FrameSet's Mapping on every transform

Status: open.

`FrameSet.transformInto` calls `getMapping(AST__BASE, AST__CURRENT)` on every call, which copies each Mapping on the path from the base Frame to the current Frame and joins them in CmpMaps.
C's FrameSet `Transform` does the same, so the cost is C's too, but at small N it is most of a FrameSet call: the Rubin LSST FrameSet takes 5 184 ns for one point forward in Java, 120 ns per point at a million points.
Keeping the joined Mapping until the FrameSet changes (a node, a Frame, Base, Current or a Mapping on the path) would remove the copies; any such cache must be invalidated by every change C's `astGetMapping` would see, and must not be shared with a caller who changes it.
Measure after item 1, which removes part of the same cost.

## 4. Cheap linear Mappings at large N

Status: open.

At a million points, UnitMap and PermMap take 1.3 to 1.5 ns per point in Java against 0.3 in C and 0.5 in Rust; ShiftMap, WinMap and ZoomMap 1.5 against 0.5; a CmpMap in series 3.7 against 1.2; a linear MathMap 10.4 against C's 4.0.
Writing into a reused output array saves only about 0.2 ns of this, so the cost is in the loops.
The Rust port made such loops branchless so that they vectorise (its `docs/perf/README.md`, "Branchless kernels"); the Java loops test each value for `AST__BAD` with a branch.
Whether HotSpot's C2 vectorises a branchless form on every runtime the library supports (Java 8 to 25) needs measuring before any change.

## 5. Classes slower than C at large N

Status: open, to investigate.

At a million points, forward: SplineMap 293 ns per point against C's 188 and Rust's 169; ChebyMap 56 against 40 and 33; and the DSS, ACSIS cube and `timj.ast` FrameSets 1.6 to 1.8 times C.
Profile each before deciding whether the gap is in the class's own arithmetic or in item 3 or 4.

The block code of C 9.7.0 has closed part of it ([report of 2026-12-30](../reports/2026-12-30-performance-java-rust-c.md), another computer and another C).
For 65536 points, a SplineMap now takes 1.5 times as long as C forward and 2.1 times inverse, a ChebyMap 1.2 and 1.6, and the DSS and cube images 1.1 to 1.4.

## 6. The projections of a WcsMap in blocks

Status: open.

The Rust port works out the trigonometry of a WcsMap's projections for many points at once, where C and Java do one point at a time.
A TAN projection from the sky takes 12 ns a point in Rust, 25 in C and 26 in Java, and an image with a plain TAN projection takes 28 ns a point to pixels in Rust, 42 in C and 51 in Java ([report](../reports/2026-12-30-performance-java-rust-c.md)).
The block sines, cosines and arctangents that SphMap uses here could serve.
Results would then differ from C's in the last digits, since C calls its mathematical library for each point, so this needs a decision first.
