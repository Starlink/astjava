# Pure-Java AST: phase 22 report

## Summary

Phase 22 made the evaluation of polynomials and matrices faster, following C's pull requests 121 and 128 and what Rust added to them, by the plan [`2026-12-25-pure-java-ast-phase22-sync.md`](../superpowers/plans/2026-12-25-pure-java-ast-phase22-sync.md) and its design, [`2026-12-25-pure-java-ast-phase22-sync-design.md`](../superpowers/specs/2026-12-25-pure-java-ast-phase22-sync-design.md).
The pins moved from C `c0962e3d` to `b8c42f7b` and from Rust `a9052bf4` to `6c9bf0b0`; starjava stays at `e3eab2b2`.
No result changed, and neither did the public API.
`mvn verify` passes on JDK 21 with 6,631 tests, none skipped, which pass on the JDK 27 runtime too.
Java 8 and x86-64 have not been run; CI covers both once the branch is pushed.

## What was done

| Task | Commit | What |
| --- | --- | --- |
| 1 | Move the reference pins | The pins, three new fixtures and `tools/bench/run.sh roman`, which times the transforms of C's `perf/bench_transform.c` |
| 2 | Evaluate ChebyMaps in blocks of points | `polyPowersBlock` in PolyMap and ChebyMap; each term of up to three powers is added in one pass |
| 3 | Evaluate a polynomial and its derivatives together in iterative inverses | One table of terms for a polynomial and its Jacobian; the terms of a transformation are kept between calls |
| 4 | Apply a full MatrixMap to blocks of points | C's `TransformLoopBlocked` |

## Timings

Nanoseconds a point on an Apple M1 Ultra with other work running, through `tranP` on JDK 21 and through `astTranP` of the build with the default flags.
Each entry is Java before, Java after and C at the pin; Java's are the fastest of three runs each, and C's the fastest of five repetitions.

| Transform | 1 point | 16 | 256 | 65,536 |
| --- | --- | --- | --- | --- |
| `sphmap_fwd` | 178, 175, 496 | 27.6, 28.4, 44.8 | 18.0, 17.9, 16.1 | 45.7, 45.4, 52.9 |
| `sphmap_inv` | 178, 175, 516 | 24.4, 24.4, 41.5 | 15.7, 15.5, 13.6 | 29.6, 29.5, 18.7 |
| `poly2_fwd` | 261, 196, 581 | 43.9, 24.3, 46.0 | 12.0, 11.5, 7.76 | 9.56, 4.69, 5.28 |
| `poly2_inv` | 1207, 869, 3269 | 255, 134, 271 | 107, 69.1, 58.4 | 95.0, 67.5, 45.7 |
| `poly1_fwd` | 238, 180, 575 | 31.6, 17.9, 42.0 | 7.80, 4.26, 4.85 | 5.78, 2.90, 2.24 |
| `poly5_fwd` | 403, 280, 631 | 97.7, 57.0, 67.4 | 32.0, 20.0, 24.9 | 27.6, 13.5, 22.1 |
| `cheby3_fwd` | 259, 197, 586 | 60.6, 27.5, 47.5 | 45.5, 9.39, 10.0 | 45.3, 6.57, 7.15 |
| `cheby3_inv` | 1979, 1452, 4969 | 411, 244, 424 | 342, 157, 109 | 348, 165, 102 |
| `matdiag2_fwd` | 146, 149, 478 | 10.5, 10.5, 30.2 | 2.09, 2.16, 2.12 | 1.43, 1.47, 0.26 |
| `matfull2_fwd` | 152, 156, 478 | 15.3, 13.4, 31.7 | 6.30, 3.60, 2.52 | 5.76, 3.03, 0.78 |
| `matfull3_fwd` | 185, 189, 501 | 22.7, 18.4, 34.6 | 12.3, 6.00, 3.28 | 11.4, 5.28, 1.56 |
| `pipe_fwd` | 707, 591, 2068 | 126, 83.0, 163 | 44.3, 27.7, 34.0 | 40.3, 20.8, 26.3 |

- `poly2_fwd` at 256 points usually took about 12 ns in these runs of the whole set, as before the change.
  In a process that ran nothing else it took 6.8 to 7.0 ns in six runs of six.
  The cause has not been looked for beyond that.
- Blocks were tried in `MatrixMap.transformIntoNan` too, which the stages of a CmpMap use, and left out: `pipe_fwd` took 82.6, 26.9 and 20.9 ns at 16, 256 and 65,536 points with them and 84.0, 26.2 and 20.5 ns without.

### Points that are bad or outside the box

Nanoseconds a point through `transformInto`, before and after, with the points that are bad, or outside the box of a ChebyMap, scattered at random.

| Map | Points affected | 16 points | 256 | 65,536 |
| --- | --- | --- | --- | --- |
| Full 2×2 matrix | 0.1% | 6.44, 5.43 | 5.44, 3.62 | 5.30, 3.48 |
| Full 2×2 matrix | 10% | 6.78, 7.83 | 5.52, 5.54 | 7.15, 7.36 |
| Full 2×2 matrix | 50% | 7.98, 7.83 | 4.37, 5.32 | 13.8, 5.34 |
| Full 2×2 matrix | 90% | 4.40, 7.47 | 3.15, 5.44 | 4.97, 7.30 |
| Full 3×3 matrix | 10% | 12.0, 14.7 | 11.4, 10.5 | 12.1, 12.7 |
| ChebyMap, degree 3 | 10% | 80.0, 31.4 | 73.8, 15.1 | 73.0, 15.1 |
| ChebyMap, degree 3 | 50% | 57.9, 47.9 | 50.9, 30.3 | 50.7, 36.8 |
| ChebyMap, degree 3 | 75% | 49.5, 55.7 | 42.9, 39.8 | 43.1, 41.9 |
| ChebyMap, degree 3 | 90% | 39.5, 51.4 | 32.9, 47.0 | 33.6, 45.4 |
| PolyMap, degree 3 | 90% | 73.8, 39.0 | 40.4, 35.4 | 38.0, 33.0 |

- Some of these are slower than before, which the design rules out: a matrix by up to 3 ns a point, and a ChebyMap with most of its points outside its box by up to 14 ns.
  The old loops stopped at the first bad value of a point; the new ones must look at a whole block before they know what it holds.
- A block in which an input is bad throughout, as in a blank part of an image, does no arithmetic for the outputs that use it.
- A block of a polynomial of which at least four fifths of the points must be evaluated alone is evaluated so throughout, where C does this only if all must be.

## How the results were compared

- The block tests of C are translated in `PolyMapBlockTest`, `ChebyMapBlockTest` and `MatrixMapBlockTest`, with the cases Rust adds: one large call gives the bits of many small ones, with bad values as `AST__BAD` and as NaN.
  Those that need no new method also passed on the code before each change.
- The iterative inverses of 5,000 positions of a PolyMap and 6,000 of two ChebyMaps, unsolved ones included, have the hash they had before the change.
- 4,000 random sets of coefficients, each a PolyMap, a ChebyMap and a MatrixMap of one to four axes, with bad, NaN, infinite and huge inputs and some bad coefficients, gave the same bits before and after in all of 92 million values.
  That comparison is not kept as a test, since it needs the old classes.

## What was not translated

- C's checks that one call raises no floating-point exception that small calls do not, since Java cannot read those flags.
- C's transforms in place, since the Java API writes to new arrays.
- Rust's NaN for the powers of a bad input, since Java keeps bad and NaN apart inside an iterative inverse, as C does; such a point is evaluated alone.
- Rust's loops for a constant number of axes, which rest on its compiler.

## Upstream commits

Every commit, merges left out, between the pins of phase 20 and those of this phase, with the task of [the plan](../superpowers/plans/2026-12-25-pure-java-ast-phase22-sync.md) that takes it or the reason none does.
Subjects are given in this repository's spelling.

### C, `c0962e3d..b8c42f7b` (pull requests 121 and 128)

| Commit | Subject | Outcome |
| --- | --- | --- |
| `af244270` | perf: add a transform benchmark program | Task 1: `tools/bench/RomanBench.java` times the same transforms |
| `95bf7506` | polymap: evaluate the polynomials over blocks of points, points innermost | Already so in Java |
| `c7371faf` | polymap: name the point argument of the astPolyPowers macro | Not applicable |
| `0d2a87c9` | perf: compare bench_transform against a baseline run | Not applicable |
| `a33c9904` | ast_tester: check that a PolyMap gives the same bits however many points it transforms at once | Task 2: `PolyMapBlockTest` |
| `6aca3ad5` | polymap: allocate the per-point workspace as the original loop did | Not applicable |
| `55cd6f94` | docs: design note and news fragment for the blocked PolyMap evaluation | Not applicable |
| `95ee75cf` | matrixmap: apply a full matrix to blocks of points, points innermost | Task 4: port |
| `355b0316` | ast_tester: check that a MatrixMap gives the same bits however many points it transforms at once | Task 4: `MatrixMapBlockTest` |
| `4290dd8d` | perf: add a 3x3 full MatrixMap to bench_transform | Task 1: `RomanBench` |
| `41cc2494` | docs: add the blocked MatrixMap evaluation to the design note and news fragment | Not applicable |
| `9d3788aa` | Note why ChebyMap still evaluates one point at a time and what blocking it would take | Not applicable |
| `af3b65d0` | newsfragments: name the fragment after pull request 121 | Not applicable |
| `4fe4e120` | Call the benchmark's ten-term PolyMap degree 2, not degree 5 | Task 1: `RomanBench` has the name |
| `7edf0911` | perf: time a degree-5 PolyMap and a series CmpMap pipeline | Task 1: `RomanBench` |
| `d5b9085c` | perf: copy benchmark labels without strncpy | Not applicable |
| `331f6691` | polymap, matrixmap: do no arithmetic on bad values in the blocked loops | Task 2: a bad value is taken as zero while a block is summed; for a matrix Java has no need of this, having no floating-point exceptions |
| `8ff4ca7b` | PLAN: describe testmatrixmapblock separately from testpolymapblock | Not applicable |
| `9a8403aa` | docs/issues: the block transformations are no longer only in a pull request | Not applicable |
| `88f772c9` | docs: design note for the ChebyMap speed-up | Not applicable |
| `a25d5b6c` | docs: implementation plan for the ChebyMap speed-up | Not applicable |
| `f37a527a` | perf: time the ChebyMap iterative inverse as cheby3_inv | Task 1: `RomanBench` |
| `5d39d0de` | oracle: record converged iterative inverses of a ChebyMap and a PolyMap | Task 1: the three new fixtures give C's values unchanged |
| `f092d44e` | polymap: move the blocked-evaluation history entry into the file history | Not applicable |
| `90f80f94` | polymap: form the powers of a block through a protected virtual method | Task 2: port |
| `416341f7` | chebymap: form the Chebyshev powers of a block, so a ChebyMap uses the blocked loop | Task 2: port |
| `fbee8950` | polymap: skip the per-input tests for a point whose powers are all good | Task 2: port |
| `a7fecd81` | docs/issues: ChebyMap now evaluates in blocks and the per-point loop is branch-free | Not applicable |
| `4d009185` | newsfragments: the ChebyMap speed-up | Not applicable |
| `f22f07b1` | polymap: evaluate a block with no good point one point at a time | Task 2: port |
| `1faa4d88` | ci: ask for the macOS jobs only once for each change | Not applicable |

### Rust, `a9052bf4..6c9bf0b0`

| Commit | Subject | Outcome |
| --- | --- | --- |
| `7e0ef299` | Follow the C library's transform benchmark in ast-bench roman | Task 1: `RomanBench` reads its dumps |
| `b30c3782` | Move the reference pin to b8c42f7b | Task 1 |
| `9461d0dc` | Evaluate ChebyMap in blocks and make PolyMap and MatrixMap faster | Tasks 2 and 4 |
| `6ba1ceba` | Record the sync to b8c42f7b and its timings | Not applicable |
| `bd7bf9b4` | Remove the simd-eval prototype of PolyMap | Task 1: its two tests leave the deferred list |
| `ff574c97` | Evaluate a polynomial and its derivatives together in iterative inverses | Task 3: port |
| `3eb66044` | Record the shared derivatives and what C could take from the port | Not applicable |

## What the move of the pins changed

- 12 of 6,587 tests failed, each holding a number of fixtures.
- Of the C probes, two outputs changed: the rows of `plot_frame_methods_probe` that print the current time, and two uninitialised values that C prints in `yamlchan_asdf_probe`.
  Neither was committed again.
- All 122 runs of the reproducers in `docs/c-library-bugs` behave as they did at `c0962e3d`, but for the line numbers of `polymap.c` and for times.
