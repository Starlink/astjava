# Pure-Java AST: phase 22 report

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
| `331f6691` | polymap, matrixmap: do no arithmetic on bad values in the blocked loops | Tasks 2 and 4: a bad value is taken as zero while a block is summed |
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
