# Phase 22: sync with upstream block evaluation of polynomials and matrices

Status: approved 2026-12-25.

## Intent

C has made its PolyMaps, ChebyMaps and full MatrixMaps faster by working through many points a block at a time, and Rust has followed and gone further.
Java takes the same speed-ups, so that its pins are level with Rust's before Moc is ported on top of them.

This phase was to have been Moc and MocChan, which becomes phase 23; StcsChan becomes phase 24 and Plot3D phase 25.

## The pins

| Submodule | From | To |
| --- | --- | --- |
| `reference/starlink-ast-rs` | `a9052bf4` | `6c9bf0b0` (upstream `main` on 2026-12-25) |
| `reference/starlink-ast` | `c0962e3d` | `b8c42f7b`, the commit Rust pins |
| `reference/starjava` | `e3eab2b2` | unchanged |

The C range is pull requests 121 and 128.
C's `master` is one pull request further, 140, on units strings, which Rust does not have.

## Where Java stands

A trial move of the pins fails 12 of the 6,587 tests, all of them counts of fixtures.
C's three new fixtures already give C's values.

Java's PolyMap already evaluates 16 points or more in blocks of 256.
ChebyMap does not, a full MatrixMap tests every value of every point, and an iterative inverse forms the same powers once for the polynomial and once more for each of its derivatives.

Nanoseconds per point through `tranP`, for the maps of C's `perf/bench_transform.c`, on an Apple M1 Ultra with other work running:

| Transform | 1 point | 16 | 256 | 65,536 |
| --- | --- | --- | --- | --- |
| PolyMap, degree 1 | 235 | 31 | 7.9 | 5.6 |
| PolyMap, degree 2 | 250 | 42 | 12 | 9.4 |
| PolyMap, degree 5 | 401 | 93 | 32 | 27 |
| PolyMap, degree 2, iterative inverse | 1216 | 258 | 105 | 95 |
| ChebyMap, degree 3 | 269 | 66 | 54 | 53 |
| ChebyMap, degree 3, iterative inverse | 2100 | 461 | 395 | 404 |
| MatrixMap, full 2×2 | 154 | 15 | 6.3 | 5.5 |
| MatrixMap, full 3×3 | 186 | 22 | 12 | 11 |

## What changes

1. **ChebyMap in blocks** (C `90f80f94`, `416341f7`).
   A method beside `polyPowers` forms the powers of a block and flags the points that must be evaluated alone, and ChebyMap overrides it with its Chebyshev polynomials.
2. **A block with no good point** goes straight to the per-point loop (C `f22f07b1`).
3. **Full MatrixMaps in blocks** (C `95ee75cf`, `331f6691`), testing a block for bad values once.
4. **Each term added in one pass** over the block when it uses up to three powers (Rust `9461d0dc`).
5. **A polynomial evaluated together with its derivatives** in the iterative inverses of PolyMap and ChebyMap (Rust `ff574c97`).
   ChebyMap keeps the derivatives of each accepted trial position, so the separate evaluation of the Jacobian goes.

C has neither 4 nor 5; Rust records both as proposals for it.

## Goals

1. Both pins are moved, and every C and Rust commit between them is accounted for in the report.
2. C's `testpolymapblock.c`, `testchebymapblock.c` and `testmatrixmapblock.c` are translated, with the cases Rust's versions add.
3. One large call gives the bits of many small ones, for every case of those tests.
4. The five changes above are in, with timings before and after in the report, beside C's on the same machine.
5. Every committed probe and every reproducer of `docs/c-library-bugs/` is run again at the new pin.
6. `mvn verify` passes on JDK 21 and the tests pass on JDK 27; CI covers Java 8 and x86-64.

## Non-goals

- C's pull request 140.
- The fixed cost of a call with few points, most of which is allocating the output, and is not in polynomials or matrices.
- The Vector API, which Java 8 does not have.
- Rust's loops specialised by the number of axes, which rest on its compiler's inlining.

## Anti-goals

- Any result that changes, even in its last bit.
- A transform that is slower than before at any of the four numbers of points in the table.
- New public API.

## Constraints

Those of the main design.
A bad value and a NaN stay distinct inside an iterative inverse, as they are in C, so Rust's use of NaN for the powers of a bad input does not carry over: Java flags such a point and evaluates it alone, as C does.

## Approaches

- **Take C's and Rust's speed-ups (chosen).**
  Java stays level with both, and ChebyMap stops being the slow one.
- **Move the pins only.**
  Correct at once, since no result changes upstream, but ChebyMap stays slow.

## Left to the builder

The names of the methods, and the shape of the loops so long as they are C's operations in C's order for each point.
