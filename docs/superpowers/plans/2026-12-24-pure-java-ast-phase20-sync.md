# Pure-Java AST Phase 20 (sync with upstream matrix solving, projections and FITS headers) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task.
> Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Move Rust to `a9052bf4` and C to `c0962e3d`, and give Java the behaviour of C's pull request 136.

**Architecture:** One move of both pins, with what breaks deferred to a named task, then one task per area, matrices first because the FITS writer rests on them.
C is the authority for behaviour and values; Rust's five commits are the guide to structure.

**Tech Stack:** Java 8 (`--release 8`), Maven, JUnit 5, Error Prone, Checkstyle, PMD, Spotless; JDK 21 to build.

**Spec:** `docs/superpowers/specs/2026-12-24-pure-java-ast-phase20-sync-design.md`.
Branch `u/timj/phase20-sync`, off `main` at `abba55cd`.

## Changes since the design

- **C's 121 and 128 are the next sync**, once Rust has them.
  Both are out of scope here, and the spec will say so.
- **Java has no `astQuadApprox`**, so that part of the matrix work does not apply.
  The design wrongly listed it.

## Global Constraints

- Java 8 language and API; no runtime dependencies; no new public API (`jniast-api.txt` and `astjava-api.txt` do not change).
- Expected values come from C at `c0962e3d`: fixtures, C test programs, probes.
  Never from running Rust.
- Simplified results never differ from C and Rust.
- No tolerance is widened to absorb a changed value; no heuristic the original lacks.
- Faults C lists as open in its `docs/issues` are kept as C has them.
- Nothing in `reference/` changes but the two pins.
- A deferral caused by the move starts `pin c0962e3d: Task <N>`; none remains after Task 10.
- `docs/rust-c-differences.md` and `docs/c-library-bugs.md` are updated in the task that changes the behaviour.
- British spelling, one sentence per line in Markdown, comments describe the code as it is.
- Tests come first: translate C's, watch them fail, then port.
  `mvn -B verify` on JDK 21 passes at the end of every task.
- Never push; fixups use `git commit --fixup`.

## Review Focus

1. A matrix that is singular in exact arithmetic but not after rounding: no inverse at any scale of its axes (Task 2).
2. A bad value on one axis of an iterative inverse, among good points: only that point is bad, on every axis (Task 2).
3. Writing a FrameSet to a FitsChan that still holds the header it was read from, in another encoding: no stale cards (Tasks 6 and 9).
4. A header with no NAXIS cards: the writer must not take an unknown size for a single pixel (Task 7).
5. A FrameSet that a header cannot describe: the write returns 0, leaves the FitsChan as it was and gives no error (Tasks 7 and 8).

---

### Task 1: Move the pins, survey, defer

**Files:** the two submodules; the spec; `src/test/resources/{probes,deferred}/*`; create `docs/superpowers/plans/2026-12-24-pure-java-ast-phase20-sync.md` (this plan) and `docs/reports/2026-12-24-phase20-survey.md`.

- [ ] Copy this plan in; mark the spec approved and correct its two points above.
  Commit `Plan phase 20`.
- [ ] Check out both commits.
  `git -C reference/starlink-ast-rs ls-tree HEAD reference/starlink-ast` prints `c0962e3d`.
- [ ] Write the survey: one row for each of C's 45 commits and Rust's 11, as ported in Task N, already so, or not applicable, with the reason.
  List each new C and Rust test beside its task.
- [ ] Rerun all probes with `tools/probes.sh`.
  Nine outputs change; name the C commit behind each.
- [ ] Rerun every reproducer in `docs/c-library-bugs/` on the sanitiser build and list what C has fixed.
- [ ] Run the suite (20 failures expected before the probes are updated).
  Correct counts, defer the rest by task, run until green.
  Commit `Move the reference pins to C c0962e3d and Rust a9052bf4`.

### Task 2: Matrix solving

**Files:** create `MtrSolve.java`, `MtrSolveOracleTest.java`, `MatrixInvTest.java`, `probes/mtr_solve_probe.{c,out}`; modify `MatrixMap`, `PolyMap` (`iterInverse`), `ChebyMap`, `SplineMap`, `Resample`, `FitsMakeIntWorld`; delete `internal/pal/Dmat.java`, `Pal.dmat`, `Pal.dmatDet` and their golden cases.
**Produces:** `static double mtrSolve(int n, double[] a, double[] y)`, giving the determinant, or `AST__BAD` if singular (a determinant may underflow to zero without the matrix being singular), with `y` null when not wanted; `static boolean mtrSolveVec(int n, double[] a, double[] y)`, true if solved.

- [ ] Convert Rust's `mtr_solve_probe.c` and write `MtrSolveOracleTest`, bit for bit.
  Run: FAIL.
- [ ] Port `SolveMatrix`, `astMtrSolve` and `astMtrSolveVec` from C's `matrixmap.c`, operation for operation.
  Run: PASS.
- [ ] Translate the parts of `testmatrixinv.c` on MatrixMap, PolyMap, ChebyMap, SplineMap and flux in resampling and rebinning, with Review Focus 1 and 2.
  Run: FAIL.
- [ ] Move each caller over, reading its C function; an iterative inverse marks a point with a bad offset or Jacobian bad.
- [ ] `FitsOrth` still needs a solver until Task 7: give it `mtrSolve`.
- [ ] Remove the bug entry "A PolyMap's iterative inverse gives minus infinity for a bad target" and its reproducer.
- [ ] Time the iterative inverses with `tools/bench/run.sh` before and after; none may be slower.
  Run: PASS.
  Commit `Solve matrices whatever the units of their axes`.

### Task 3: Small elements of a MatrixMap

**Files:** `MatrixMap.java` (`compressMatrix`), `MatrixMapMerge.java`, `WinMapMerge.java` (`permGet` users); `MatrixInvTest`, `MatrixMapTest`.

- [ ] Translate `a_very_small_rotation_is_kept`, `simplifying_a_matrixmap_fed_with_a_constant_keeps_its_contribution`, `a_matrix_cancels_with_its_inverse_whatever_its_units` and `testmapmerge.c`'s additions.
  Run: FAIL.
- [ ] Port C `8abdf2d5` (limit of 1e3 epsilon of the row and column; elements of a product judged by their terms) and `7a839528` (a constant passes only exact zeros).
- [ ] Add `twoAxesOfAPermMapSharingAConstantKeepTheirOwnValues`, for MatrixMap and WinMap (Rust's fault `879f8745`); Java uses C's `PermGet`, so it should pass at once.
- [ ] Run: PASS.
  Commit `Judge the elements of a MatrixMap by the terms they come from`.

### Task 4: WcsMap and XPH

**Files:** `WcsMapMerge.java` (`canMerge`), `WcsMap.java` (`isZenithal`), `internal/wcslib/Healpix.java`; create `AlignTest.java`; `WcsMapTest`, `XphMapTest`, the wcslib golden values.

- [ ] Translate `testalign.c` and the additions to `testwcsmap.c`; take the wcslib golden values of `c0962e3d`.
  Run: FAIL.
- [ ] Port C `ca623e22` (compare defaults; ignore the longitude axis's parameters except for TPN), `85498339` (SZP's parameter 3) and `a06c8a2f` (XPH poles and longitude 180).
- [ ] Rewrite "Cancelling WcsMaps whose projection parameters differ".
  Run: PASS.
  Commit `Cancel WcsMaps whose projections are the same`.

### Task 5: Reading GLS and CAR

**Files:** `FitsSpecTrans`, `FitsWcsRead`, `FitsWcsCelestial`; create `FitsProjectionsTest.java`, `FitsFiducialOracleTest.java`, `probes/fitschan_fiducial_probe.{c,out}`.

- [ ] Translate the reading halves of `testgls` and `testglssfl`, and `car` and `carsize` of `testfitsaxes.c`; convert the fiducial probe (119 headers).
  Run: FAIL.
- [ ] Port C `158a0161`, `71f88758`, `e5ffdda6` (GLS is AIPS's unless the header has a CD or PC matrix), and `160edd7b`, `0f212d31` (`ShiftCAR`).
- [ ] Fix any fault the fiducial probe shows in PVi_0, PVi_3 or PVi_4 (Rust `800db148`).
  Run: PASS.
  Commit `Read GLS and CAR headers as C does`.

### Task 6: Reading FITS-CLASS

**Files:** `FitsSpecTrans`, `FitsCardList`, `FitsWcsSpectral`; `FitsProjectionsTest`, `FitsChanClassTest`.

- [ ] Translate the reading halves of `testclassref` and `testclassaxes`, and Review Focus 3 for DELTAV, VLSR and VELO-LSR.
  Run: FAIL.
- [ ] Port `ClassTrans` of C `0abd763a` (rest frequency, source velocity, axis order) and the clean-up of `f8e8fc3a`.
  Run: PASS.
  Commit `Read the frequency axis of a FITS-CLASS header correctly`.

### Task 7: Pixel axes and intermediate coordinates

**Files:** create `FitsAddColumns.java`, `FitsAxisError.java`, `FitsAxesTest.java`; modify `FitsMakeIntWorld`, `FitsIsMapLinear`, `FitsWorldAxes`, `FitsFsetToStore`, `FitsCelestialAxes`, `FitsSpectralAxes`, `FitsOtherAxes`, `FitsMapTab`, `FitsWcsDecompose`; delete `FitsOrth`, `FitsInvertable` and their tests.
**Produces:** `static double[][] addColumns(int nout, int nin, double[][] in, int lonax, int latax, int[] wperm, double[] value, double[] rnderr)`, null if the columns are dependent; `static double axisError(Frame fr, int iax, String unit, double crval, double iwc)`; `isMapLinear` gains `double err` after `coordOut`; `private static boolean isFwdLinear(Mapping map, double[] lbndIn, double[] ubndIn, int coordOut, double err)`.

- [ ] Translate `testfitsaxes.c` but for `car`, `carsize`, `projections`, `nearpole` and `fiducial`, and the header cases of `testmatrixinv.c`.
  Its comparison with wcslib is Python, so instead check the headers C writes.
  Add Review Focus 4 and 5.
  Run: FAIL.
- [ ] Port `AddColumns`, `AxisError`, `IsFwdLinear` and `CrossOK`, then `MakeIntWorld` (C `377df83d`, `bf6b2f43`, `09e784dc`).
- [ ] Port the axis writers: outputs in the order of the WCS axes, algorithms chosen by rounding error (C `e8880df5`, `e2e05a95`, `949100a2`), and `2357efdd`.
- [ ] Remove the bug entry on `IsMapLinear` and small values, with its reproducer, and the difference about `OrthVector`.
  Run: PASS.
  Commit `Write headers for any arrangement of pixel and WCS axes`.

### Task 8: LONPOLE and shifted fiducial points

**Files:** `FitsSkyPole`, `FitsNativePole`, `FitsFiducial`, `FitsStore` (`isShifted`), `FitsEncAips`, `FitsEncPc`, `FitsEncIraf`, `FitsEncDss`, `FitsWcsWrite`; `SkyPoleOracleTest`, `FitsAxesTest`, `FitsProjectionsTest`.
**Produces:** `boolean isShifted(int axlon, int axlat)` and `boolean isGls(int axlon, int axlat)` on `FitsStore`.

- [ ] Translate `testshifted`, `testequator`, and `projections`, `nearpole` and `fiducial` of `testfitsaxes.c`.
  Run: FAIL.
- [ ] Port C `941b08e9`, `6d7ba3b5`, `3ad6a14e`, `b067b9ba`, `93bb7f99`.
- [ ] Rewrite "The pole of a non-zenithal projection in `SkyPole`".
  Run: PASS.
  Commit `Find LONPOLE at the poles and for shifted fiducial points`.

### Task 9: Writing GLS and FITS-CLASS

**Files:** `FitsEncClass`, `FitsEncAips`, `FitsStore`, `FitsWcsWrite`; `FitsEncClassTest`, `FitsProjectionsTest`.

- [ ] Translate `testclass` and the writing halves of `testgls`, `testglssfl`, `testclassref` and `testclassaxes`, with Review Focus 3.
  Run: FAIL.
- [ ] Port `CLASSFromStore` and the GLS code of `bab5a638`, and the writing side of `f8e8fc3a`.
  Run: PASS.
  Commit `Write GLS and FITS-CLASS headers as C does`.

### Task 10: Compare everything with C

**Files:** create `FitsCorpusWriteOracleTest.java`, `probes/fitschan_corpus_write_probe.{c,out}`.

- [ ] Convert Rust's corpus write probe: every encoding, for each description of the wcsconv corpus.
  Fix each difference from the C function, including any of those Rust found in itself (`a027d84f`).
- [ ] Compare ASDF and native YAML output with C again, the 13 singular matrices of phase 19 among them, and update that difference entry.
- [ ] Clear the last `pin c0962e3d` deferrals.
  Run: PASS.
  Commit `Compare every FITS encoding of the corpus with C`.

### Task 11: Report

- [ ] Write `docs/reports/<date>-phase20-report.md`: the survey with outcomes, rulings, timings, and C 121 and 128 as the next sync.
- [ ] Rerun every probe and reproducer; check that both difference documents cite the new pins, and update `CLAUDE.md` if a class it names has gone.
- [ ] Run `mvn verify` on JDK 21, then the tests on JDK 27.
  Java 8 and x86-64 are left to CI, after you push.
- [ ] Request a review of the whole branch, fix what it finds, and commit `Report phase 20`.
