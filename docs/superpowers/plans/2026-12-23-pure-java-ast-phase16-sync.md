# Pure-Java AST Phase 16 (sync with upstream C and Rust, without YamlChan) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task.
> Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Move Rust to `5b504981` and C to `68ece4ad`, and give every class Java has the behaviour of C and Rust at those commits.

**Architecture:** One move of both pins, with what breaks deferred to a named task, then one task per area.
C is the authority for values; Rust's commits and sync records (`PLAN.md`, `CHANGELOG.md`, `docs/issues/c-library-quirks.md`) are the checklist.

**Tech Stack:** Java 8 (`--release 8`), Maven, JUnit 5, Error Prone, Checkstyle, PMD, Spotless; JDK 21 to build.

**Spec:** `docs/superpowers/specs/2026-12-23-pure-java-ast-phase16-sync-design.md`, approved 2026-12-23.
Branch `u/timj/phase16-sync`, off `main` at `3c51bc8d`.

## The pins since the design was approved

- Rust's pin is `5b504981`, which has the ChebyMap fix of C's pull request 139; the design first named `a8851cb5`.
- C's pin is `68ece4ad`, the commit Rust pins and C's `master`: 27 more commits than `7e348462`, from pull requests 139, 93 and 138.
- Of those, Rust's record finds that only the ChebyMap fix needs porting; Task 1 checks that for Java, and Task 10 tests threads.
- starjava stays at `e3eab2b2`.

## Global Constraints

- Java 8 language and API; no runtime dependencies; no new public API (`jniast-api.txt` and `astjava-api.txt` do not change).
- Expected values come from C at `68ece4ad`: fixtures, C test programs, probes.
  Never from running Rust.
- Simplified results never differ from C and Rust.
  Elsewhere Java follows Rust's deliberate departures.
- No tolerance is widened to absorb a changed value; no heuristic the original lacks.
- A NaN result is made bad inside the kernel that writes it, not in a later pass, except where Rust keeps one (SlaMap, TimeMap, SplineMap inverse).
- Nothing in `reference/` changes but the two pins.
- A deferral caused by the move starts `pin 68ece4ad: Task <N>`; none remains after Task 9.
  YamlChan's are listed as out of scope.
- `docs/rust-c-differences.md` and `docs/c-library-bugs.md` are updated in the task that changes the behaviour.
- British spelling, one sentence per line in Markdown, comments describe the code as it is.
- `mvn -B verify -DforkCount=6 -DreuseForks=true` on JDK 21 passes at the end of every task.
  Never push; fixups use `git commit --fixup`.

## Review Focus

1. A box end that rounds outside [-1,1] in a ChebyMap's **inverse** series, not only its forward one: it is inside the box (Task 2).
2. An infinite coordinate beside good ones in one array: only its own point is affected, whatever the number of points (Task 3).
3. An infinity through a CmpMap, where stages use the NaN protocol: the same bits as transforming stage by stage (Task 4).
4. Changing the associated KeyMap of a copy: the original's is unchanged (Task 6).
5. A nested, not top-level, `Begin =` item: `AST__BADIN` with "Missing "Begin"", and no crash (Task 8).

---

### Task 1: Move the pins, survey, defer

**Files:** the two submodules; the spec; `src/test/resources/deferred/*`; create `docs/superpowers/plans/2026-12-23-pure-java-ast-phase16-sync.md` (this plan) and `docs/reports/2026-12-23-phase16-survey.md`.
**Produces:** the survey, one row per commit; C builds in `<scratch>/c-68ece4ad`, used by every later task.

- [ ] Copy this plan into the repository, and bring the spec's pins, its ChebyMap paragraph and its status up to date.
  Commit `Plan phase 16, with the pins at Rust 5b504981 and C 68ece4ad`.
- [ ] Check out both commits; `git -C reference/starlink-ast-rs ls-tree HEAD reference/starlink-ast` prints `68ece4ad`.
- [ ] Run `tools/probes.sh build 68ece4ad <scratch>/c-68ece4ad`, then `run <dir> --all`; record each output that changed and the C commit behind it.
- [ ] Write the survey over C `25a8d20c..68ece4ad` and Rust `f152fb0f..5b504981`: ported in Task N, already so, not applicable, or YamlChan phase, each with a reason.
  Include changed tests, `testunit.c`, `testregions.c` and `testmocchan.c` among them.
- [ ] Rerun every reproducer in `docs/c-library-bugs/` on the sanitiser build; list the bugs now fixed upstream.
- [ ] Run the suite; correct counts that are all that changed, defer the rest by task, run until green.
  Commit `Move the reference pins to C 68ece4ad and Rust 5b504981`.

### Task 2: The ends of a ChebyMap's box

**Files:** `ChebyMap.java` (`polyPowers`, line 511); `ChebyMapTest.java`.
**Produces:** `private static double clampRoundOff(double x, double offset)`.

- [ ] Write `theEndsOfTheBoxAreInsideIt` from C's errors 710 to 713: T1 over boxes [0, 10], [1, 6], [-6, -1] and [1e8, 1e8+9]. `lo` gives a value in [-1, -0.99999999), `hi` one in (0.99999999, 1]; `lo - 1e-5` and `hi + 1e-5` give `AST__BAD`.
- [ ] Write `valuesBeyondTheRoundingAllowanceAreOutsideTheBox`: box [-1, 1], both directions, inputs `1 + eps`, `1 + 2 eps`, `1 + 3 eps`, infinity give `1, 1, AST__BAD, AST__BAD`, and the negatives likewise.
  Confirm the values with a C program.
- [ ] Write the same end-of-box check for an inverse-only series over [1, 6] (Review Focus 1).
  Run: FAIL.
- [ ] Implement C's rule: if `|x| > 1`, `x` is finite and `|x| - 1 <= 2 * DBL_EPSILON * (1 + |offset|)`, return `copySign(1, x)`, otherwise `x`.
  Apply it after scaling.
  `axisBounds` keeps its strict test, as in C and Rust.
- [ ] Run: PASS.
  Commit `Keep the ends of a ChebyMap's box inside it`.

### Task 3: Infinity is a number: the rule and the linear Mappings

**Files:** `Mapping.java`; `WinMap`, `ShiftMap`, `ZoomMap`, `PermMap`, `MatrixMap`, `LutMap`, `UnitNormMap`, `SelectorMap`; create `InfinityOracleTest.java`, `probes/infinity_probe.c` and `.out`.
**Produces:** `static boolean isBad(double v)`: `v == AST__BAD || Double.isNaN(v)`. `static boolean isBadOrNonFinite(double v)`: today's rule, C's `astISBAD`.

- [ ] Add `isBadOrNonFinite` and move every existing caller of `Mapping.isBad` to it, so nothing changes yet; then redefine `isBad`.
  `PixelArray.isBad` is a different method and stays.
  Suite green; commit `Name the test for a bad or non-finite value`.
- [ ] Convert Rust's `infinity_probe.c` as the existing probes are, and capture its output from C.
- [ ] Write `InfinityOracleTest` for these classes: each case through the transform, the NaN protocol and the simplified Mapping, bit for bit.
  Add `anInfinitePointLeavesItsNeighboursAlone` for 1, 7 and 1000 points (Review Focus 2).
  Run: FAIL.
- [ ] Move each kernel, rate and merge site to `isBad` after reading its C function, noting the function in the survey.
  A NaN result is written as bad.
- [ ] Keep `isBadOrNonFinite` where C tests so: WinMap corners, MatrixMap and LutMap elements, MatrixMap `MapSplit`.
- [ ] UnitNormMap: an input equal to an infinite centre, every other offset zero, gives a norm of 0 and a bad unit vector (Rust `9943dcde`).
  Translate the new `test_unitnormmap.rs` and `test_winmap.rs` cases.
- [ ] Time these classes with `tools/bench/run.sh` before and after; a slowdown over 5 per cent is found and removed.
  Run: PASS.
  Commit `Take an infinite value to be a number in the linear Mappings`.

### Task 4: Infinity in the other Mappings

**Files:** `SphMap`, `SlaMap`, `TimeMap`, `SpecMap`, `PcdMap`, `GrismMap`, `DssMap`, `SplineMap`, `WcsMap`, `XphMap`, `MathMap`, `IntraMap`, `PolyMap`, `Rate`, `LinearApprox`, the quadratic fit and `tranGrid`; `InfinityOracleTest.java`, `NanProtocolTest.java`.

- [ ] Extend `InfinityOracleTest` to the probe's remaining classes and to `astTranGrid`, `astQuadApprox` and `astMapBox`.
  Add the corpus check: no NaN output, and agreement with the NaN protocol, inside CmpMaps too (Review Focus 3).
  Run: FAIL.
- [ ] Move each site to `isBad` against its C function, one class at a time.
- [ ] WcsMap: CAR and CEA give a good X beside a bad Y for an infinite latitude; the inverse keeps a latitude beside a NaN longitude that is not range-checked (Rust `0d66d521`).
- [ ] PolyMap's iterative inverse gives C's minus infinity for a bad target; reconvert `poly_iter_inverse.json` from the changed probe.
- [ ] Resample, rebin and the fits C indexes by `int` pixel keep `isBadOrNonFinite`.
- [ ] Benchmark as in Task 3.
  Run: PASS.
  Commit `Take an infinite value to be a number in every Mapping`.

### Task 5: Infinity outside the Mappings

**Files:** `Region`, `Box`, `Interval`, `PointList`, `Polygon`, `RegionMask`, `Plot`, `Axis`, `SkyAxis`, `TimeFrame`, `FitsMakeIntWorld` (`nearestPix`), `FitsIsMapLinear`; `RegionInfiniteTest.java`, `IntervalTest.java`.

- [ ] Translate the new `test_interval.rs` cases (an infinite limit gives an empty Interval with infinite bounds) and Rust's Region cases of `0769c947`.
  Run: FAIL, or note as already so.
- [ ] Check each remaining `isBadOrNonFinite` caller against C, and change those where C tests only `AST__BAD`.
  Axis formatting still gives `<bad>`, Rust's deliberate departure.
- [ ] `nearestPix` rounds an infinite pixel coordinate as C's `round` does (Rust `a95f404e`).
  SkyAxis `axIn` returns false for an infinite angle, where C never returns; record that bug with a reproducer.
- [ ] Rewrite "Infinite input coordinates" in `docs/rust-c-differences.md`.
  Run: PASS.
  Commit `Follow C for infinities in Regions, Frames and FITS`.

### Task 6: The KeyMap of associated data

**Files:** `AstObject.java` and any class whose copy, dump or loader bypasses it; create `AssocKeyMapTest.java`, `probes/assoc_keymap_probe.c` and `.out`.
**Produces:** package-private `KeyMap assocKeyMap()` (C's `astGetKeyMap`: created when first asked for, and the live KeyMap, not a copy) and `boolean hasAssocKeyMap()`.

- [ ] Convert the probe and write `AssocKeyMapTest` over its 24 cases: reads, copies, inversion, simplification, splits, `astEqual`, XmlChan and FitsChan NATIVE.
- [ ] Add `aCopyHasItsOwnKeyMap` (Review Focus 4), `anEmptyKeyMapIsNotWritten` and `equalityIgnoresTheKeyMap`.
  Run: FAIL.
- [ ] Keep the KeyMap the loader now discards; deep copy it in `copy`; write it after `Nobj` as item `KeyMap`, comment "KeyMap of associated data", only when it has an entry.
- [ ] Follow C for Axis and PointSet parts; where Rust drops a KeyMap that C keeps, record the difference.
- [ ] Run: PASS.
  Commit `Keep the KeyMap of associated data an Object carries`.

### Task 7: Plot

**Files:** `PlotLabels.java` (`overlap`, `gvec`); `PlotDrawTest.java`.

- [ ] Write `aLabelThatIsNotDrawnOverlapsNothing` (no text; a bad position; a zero up vector) and `gvecNeedsBothTangentComponents` (`dx` good, `dy` bad: the shorter step's estimate is used).
- [ ] `overlap` already does this, so only its comment changes.
  In `gvec`, test `d[0] != BAD && d[1] != BAD` and drop the comment about C's repeated test.
  Run: PASS.
- [ ] Rerun the Plot probes; translate the `test_plot.rs` changes and the `test_plot_forward.rs` cases for 2D Plots.
  Java has no Plot3D, so its tests and probe are not applicable.
- [ ] Remove the empty-label bug entry and its reproducer.
  Commit `Follow C's two Plot fixes`.

### Task 8: Channel items and text

**Files:** `NativeStream.java` (`read`), `Channel.java`; `CorruptInputTest.java`, `ChannelTest.java`.

- [ ] Write `aBeginItemGivenAnObjectIsAMissingBegin`, top-level and nested as MapA (Review Focus 5): `AST__BADIN`, message containing `Missing "Begin"`.
  It replaces `aBeginItemGivenAnObjectNamesNoClass`, whose `AST__OCLUK` was Rust's old choice.
- [ ] Write `anIsAOrEndItemGivenAnObjectIsAnItem` from `testchannel.c` errors 9 and 10: `AST__LDERR`, "The first component Mapping is missing".
  Run: the Begin test FAILS.
- [ ] In `read`, treat a `begin` datum with a null value as a missing Begin.
- [ ] Test that a source file with a Latin-1 byte in a comment is read to its end (Rust `97d35ce0`).
- [ ] Update the fuzz regression expectations; remove the fixed bug entries and reproducers; rewrite the two entries in `docs/rust-c-differences.md`.
  Run: PASS.
  Commit `Report a Begin item that holds an Object as C does`.

### Task 9: Merges, dumps and messages to verify

**Files:** create `MergeRulesOracleTest.java`, `probes/merge_rules_probe.c` and `.out`; then only what differs among `TranMap`, `ZoomMap`, `PermMap`, `MatrixMap`, `Mapping`, `FrameSet`.

- [ ] Convert `merge_rules_probe` and write the oracle test, comparing whole dumps with their `IsSimp` cards.
- [ ] Translate the changed cases of `test_permmap.rs`, `test_tranmap.rs`, `test_matrixmap.rs`, `test_lutmap.rs`, `test_map_split_oracle.rs`, `test_keymap.rs`, `test_nesting_limits.rs` and `test_corruptinput.rs`.
- [ ] Add tests for the absent `Nin` of a Mapping with no inputs, an infinite MatrixMap element stored as bad, C's two `addFrame` messages, and C's zero ZoomMap messages.
- [ ] Fix each difference from the C function, not the Rust one; record each that already agreed in the survey.
- [ ] Clear the last `pin 68ece4ad` deferrals.
  Run: PASS.
  Commit `Check merges, dumps and messages against C 68ece4ad`.

### Task 10: Threads

**Files:** create `ThreadsTest.java` and `ThreadsStartChild.java` (the program a new JVM runs).
The rule tested is the one the package documents: an Object may pass between threads, but no two use it at once.
What could break it in Java is state shared by the process or kept for a thread, not the Objects: the static tables, `IntraRegistry`, the escape flag, the random seed, and the `ThreadLocal` caches.

- [ ] `manyThreadsCanStartTheLibraryTogether`: in new JVMs, 8 threads released together each make their first use of a different class (SkyFrame, FitsChan, Plot, TimeFrame, MathMap, Region, KeyMap, Channel).
  All finish inside a time limit with the results one thread gives.
  This catches class initialisers that wait for each other.
- [ ] `threadsReadingHeadersTogetherReadTheSameFrameSet`: C's `MJD-OBS` header, 8 threads, 5 reads each, dumps equal; and a thread still alive with its FrameSet does not hold up another.
- [ ] `anObjectOutlivesTheThreadThatMadeIt` and `aCopyOutlivesTheOriginalAndBothTheirThreads`, from `testthreadexit.c`: a Galactic SkyFrame converts to ICRS with the same bits.
- [ ] `anErrorInAPooledThreadLeavesNothingForItsNextUse`: a pool thread whose simplification, header read or transform throws then gives the results of a fresh thread.
- [ ] Do not repeat what `ThreadCopyTest` and `ResampleThreadsTest` cover.
  C's memory cache, locks and unloading have no counterpart; the survey says so.
- [ ] These should pass at once, so prove each can fail: break what it guards in a scratch change, see it fail, and restore.
  A real failure is fixed in the library.
  Commit `Test Objects and shared tables across threads`.

### Task 11: Report

- [ ] Write `docs/reports/<date>-phase16-report.md`: the survey with outcomes, rulings, benchmark figures, and what waits for YamlChan (`astMtrGet`, `astFrameChain`).
- [ ] Rerun every probe with `tools/probes.sh`; check that both difference documents cite the new pins.
- [ ] Run `mvn verify` on JDK 21 and the tests on JDK 27 with `-Djvm`.
  Java 8 and x86-64 are left to CI, after you push.
- [ ] Request a review of the whole branch, fix what it finds, and commit `Report phase 16`.
