# Pure-Java AST Phase 22 (sync with upstream block evaluation) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task.
> Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Move C to `b8c42f7b` and Rust to `6c9bf0b0`, and give Java their faster PolyMaps, ChebyMaps and MatrixMaps with no result changed.

**Architecture:** PolyMap's block loop gets its powers from an overridable method, so ChebyMap can use it.
The iterative inverses evaluate one table of terms holding the polynomial and its derivatives.
MatrixMap gets its own block loop.

**Tech Stack:** Java 8 (`--release 8`), Maven, JUnit 5, Error Prone, Checkstyle, PMD, Spotless; JDK 21 to build.

**Spec:** `docs/superpowers/specs/2026-12-25-pure-java-ast-phase22-sync-design.md`.
Branch `u/timj/phase22-sync-blocks`, off `main` at `7f14f9cc`.

## Global Constraints

- No result changes, not even in its last bit: for each point, C's operations in C's order.
- Java 8 language and API; no runtime dependencies; no new public API.
- No transform slower than before at 1, 16, 256 or 65,536 points, beyond the scatter of repeated runs.
- Expected values come from C at `b8c42f7b`, or from the same map called with fewer than 16 points.
- Nothing in `reference/` changes but the two pins.
- `mvn -B verify` on JDK 21 passes at the end of every task.
- British spelling, one sentence per line in Markdown, comments describe the code as it is.
- Never push; fixups use `git commit --fixup`.

## Review Focus

1. A block in which one point is bad and the rest are good: only the outputs that use the bad input are bad (Tasks 2 and 4).
2. A position exactly on the edge of a ChebyMap's box whose normalised value rounds to just outside [-1, 1]: good in a block, as it is alone (Task 2).
3. An infinite input, or terms that overflow, among good points: the same bits in a block as alone, NaN or bad included (Tasks 2 and 4).
4. An iterative inverse in which some points have no solution, or a bad target, while their neighbours converge (Task 3).
5. Coefficients replaced by `polyTran` after an iterative inverse has been used: the next inverse uses the new ones (Task 3).

---

### Task 1: Move the pins and record the timings to beat

**Files:** the two submodules; `OracleFileTest`, `TransformOracleTest`, `InfinityOracleTest`, `SimplifyRegressionTest`, `YamlRoundTripTest`, `FixtureReadWarningsOracleTest`, `SerialisationCorpusTest` (counts); `deferred/rust-tests.txt`; create `tools/bench/RomanBench.java`, `docs/reports/2026-12-25-phase22-report.md`.

- [ ] Check out both commits.
  `git -C reference/starlink-ast-rs ls-tree HEAD reference/starlink-ast` prints `b8c42f7b`.
- [ ] Run the suite.
  Expected: 12 failures, all counts.
  Raise each by the three new fixtures (six oracle sections): 1720 to 1726, 2576 to 2582, 1986 to 1992, 1007 to 1013, 521 to 524, 1089 to 1092, 1432 to 1435, 884 to 887.
- [ ] Remove the two `test_polymap_simd` lines from the deferred list, since Rust has deleted that file.
  `PolyMapSimdTest` and `NanInputParityTest` stay, since what they check still holds; their Javadoc says so without naming a file that is gone.
- [ ] Write `RomanBench`: the maps of `crates/ast-bench/fixtures/roman`, `drand48` inputs from seed 42, 1, 16, 256 and 65,536 points, through `tranP`, best of several batches; `run.sh` gains a way to start it, and a whole run takes about a minute.
- [ ] Record three runs before any change, and C's `perf/bench_transform` at the pin on the same machine, for the report.
- [ ] Start the report with one row for each C and Rust commit in the ranges: ported in Task N, already so, or not applicable.
- [ ] Rerun all probes with `tools/probes.sh`, and every reproducer of `docs/c-library-bugs/` on the sanitiser build.
  Expected: no output changes but line numbers and times.
- [ ] Run `mvn -B verify`: PASS.
  Commit `Move the reference pins to C b8c42f7b and Rust 6c9bf0b0`.

### Task 2: ChebyMap in blocks

**Files:** `PolyMap.java`, `ChebyMap.java`; create `testsupport/BlockCheck.java`, `PolyMapBlockTest.java`, `ChebyMapBlockTest.java`.
**Produces:** in PolyMap, `int polyPowersBlock(double[][][] rows, int[] maxPows, double[][] in, int start, int len, boolean forward, boolean[] redo)`, which fills `rows[axis][power][0..len)` for powers 1 up, flags in `redo` each point to evaluate alone, and returns how many it flagged.
`BlockCheck.agree(String what, Mapping map, double[][] in, boolean forward, int chunk)` transforms in one call and in calls of `chunk` points, asserts equal bits (`doubleToLongBits`), through both `transformInto` and `transformIntoNan`, and returns the outputs of the one call.

- [ ] Translate `testpolymapblock.c` and `testchebymapblock.c`, with Rust's extra cases `not_finite`, `iterative_inverse_of_many_points`, `rounded_edges` and `iterative_inverse_with_unsolved_points`.
  C's uniform generator is `seed = seed*6364136223846793005 + 1442695040888963407`, from 42.
  C's in-place cases and its checks of floating-point exceptions have no counterpart in Java; the report says so.
- [ ] Run them.
  Expected: PASS, since both loops already agree.
  Add `aChebyMapFormsItsPowersForABlock`, which calls `polyPowersBlock` on a ChebyMap and compares each row with `polyPowers` for that point, and the flags with the points outside the box.
  Expected: does not compile.
- [ ] Add `polyPowersBlock` to PolyMap (plain powers; flags a bad input and uses zero in its place) and to ChebyMap (`clampRoundOff` as in `polyPowers`; flags a bad input or one outside the box; PolyMap's when there is no box).
- [ ] Make the block loop use it for every PolyMap, evaluate flagged points with `evalPoint`, and send a block whose points are all flagged straight there.
  Remove `isMonomial`.
- [ ] Add each term of up to three powers in one pass, `acc[k] += c * a[k] * b[k] * d[k]`, and longer ones through `term` as now.
- [ ] Run the block tests, then `mvn -B verify`: PASS.
  Run `RomanBench`: `cheby3_fwd` is faster at 16 points and above, and nothing is slower.
  Commit `Evaluate ChebyMaps in blocks of points`.

### Task 3: A polynomial with its derivatives

**Files:** `PolyMap.java`, `ChebyMap.java`; `PolyMapBlockTest`, `ChebyMapBlockTest`, `ChebyInverseCTest`.
**Consumes:** the block loop of Task 2, which takes a table of terms.
**Produces:** in PolyMap, `final Terms withDerivatives()`: the forward terms of outputs 0 to n-1, then at output `n + n*i + j` the terms of the derivative of output `i` with respect to input `j`, taken in order from `getJacobian()`; kept with the Jacobian and dropped with it.

- [ ] Write `theDerivativesAreThoseOfTheJacobian` for a PolyMap and a ChebyMap of three axes, one input unused by one output: the outputs of the table equal, bit for bit, the map's own and those of each PolyMap of `getJacobian()`.
  Write Review Focus 5 for both classes, comparing with a fresh map made from the new coefficients.
  Record the inverse of 3,000 points by the present code for the PolyMap and ChebyMap of the block tests, unsolved points included, as a hash that canonicalises NaN, from a run made before the change.
  Run: FAIL, as the table does not exist.
- [ ] Build the table, and use it in `PolyMap.iterInverse` in place of the calls for the polynomial and for each derivative.
- [ ] Use it in `ChebyMap.iterInverse` and `iterSteps`: a trial evaluates the whole table, and an accepted trial stores its derivatives as well as its values, so only the first iteration and a moved position evaluate every point.
- [ ] Run the tests, then `mvn -B verify`: PASS, the hashes unchanged.
  Run `RomanBench`: `poly2_inv` and `cheby3_inv` are faster and nothing is slower.
  Commit `Evaluate a polynomial and its derivatives together in iterative inverses`.

### Task 4: Full MatrixMaps in blocks

**Files:** `MatrixMap.java`; create `MatrixMapBlockTest.java`.

- [ ] Translate `testmatrixmapblock.c`, with Rust's `one_block_with_a_bad_input`.
  Run: PASS, since the one loop there is agrees with itself; the tests hold the change that follows.
- [ ] Give `transformInto` C's `TransformLoopBlocked` for 16 points or more: count the bad inputs of a block of 256; with none, sum each output from `0.0 + m*x` over the inputs in order; with some, take each as zero and then make bad the outputs whose element for it is not zero.
  A NaN sum is bad, as now.
  Fewer points use the present loop.
- [ ] Give `transformIntoNan` the same blocks if `RomanBench` finds `pipe_fwd` faster for it, and otherwise leave it.
- [ ] Break the block loop by hand in one place (skip a zero element) and see `infinite` fail, then put it back.
- [ ] Run `mvn -B verify`: PASS.
  Run `RomanBench`: `matfull2_fwd` and `matfull3_fwd` are faster at 256 points and above, and nothing is slower.
  Commit `Apply a full MatrixMap to blocks of points`.

### Task 5: Report

**Files:** the report; `docs/rust-c-differences.md`; the phase 21 report is left as it is.

- [ ] Finish the report: the commit table, timings before and after and C's, what was not translated and why, and any speed-up left out with its timings.
- [ ] Record in `docs/rust-c-differences.md` that Java and Rust share the derivatives and C does not, with equal results.
- [ ] Run `mvn -B verify` on JDK 21 and the tests on JDK 27, the second in a copy of the tree so that both run at once; run `prek run --all-files`.
  Expected: PASS.
  Commit `Report phase 22`.
- [ ] Review the whole branch with a fresh reviewer on the most capable model.
