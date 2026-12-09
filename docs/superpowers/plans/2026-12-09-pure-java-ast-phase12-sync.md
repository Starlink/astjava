# Pure-Java AST Phase 12 (sync with upstream C and Rust) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task.
> Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Move `reference/starlink-ast` to `8f08a9bd`, `reference/starlink-ast-rs` to `dc75e748` and `reference/starjava` to `e3eab2b2`, and bring every class Java has up to the C and Rust at those commits.

**Architecture:** One pin move (Task 1), after which every test the move breaks is on a deferred list with a `pin 8f08a9bd` reason.
Then one task per area, each porting the C changes and Rust changes that the surveys assign to it and clearing its deferred entries, then the report.
Rust's sync records are the checklist (`docs/superpowers/plans/2026-12-07-sync-c-f1473813.md`, `2026-12-07-sync-c-73965fec.md`, `2026-12-09-sync-c-8f08a9bd.md`, `docs/superpowers/specs/2026-12-07-sync-73965fec-chebymap-inverse-design.md`, `CHANGELOG.md` `Unreleased`, the changed entries of `docs/issues/c-library-quirks.md`); the C commits are the authority.
Their "Decisions" sections give the C function each Rust function ports and the exact constants; read the matching section before each task.

**Tech Stack:** as phases 1 to 11: Java 8 (`--release 8`), Maven, JUnit 5, Jackson (test scope), Error Prone, Checkstyle, PMD, Spotless; JDK 21 to build.

**Spec:** `docs/superpowers/specs/2026-12-09-pure-java-ast-phase12-sync-design.md` (approved 2026-12-09); the phase 10 design and the phase 1 spec still apply where it does not change them.
Branch `u/timj/phase12-sync`, off `main` at `173b262`.
The surveys go in the plan's workspace, `.superpowers/sdd/2026-12-09-pure-java-ast-phase12-sync/`: `survey-c.md` (every C library commit in `51123135..8f08a9bd` outside StcsChan, Moc and YamlChan, as numbered rows by area), `survey-rust.md` (every Rust commit in `c767069a..dc75e748` touching code Java has, and every new or changed Rust test of those classes) and `survey-java.md` (what in Java depends on the pins).
Each task's brief names the survey rows it owns; check each row against the source before acting on it.

## Global Constraints

- Every Global Constraint of the phase 10 plan applies with the pins changed to C `8f08a9bd` and Rust `dc75e748`: Java 8, no runtime dependencies, jniast signatures, `default` and final `else` throw `AST__INTER`, `MODERN-JAVA` tags, no heuristics the original lacks, share where C calls `astClone` and copy where C calls `astCopy`, British spelling, one sentence per line in Markdown.
- Expected values come from C at `8f08a9bd`: the fixtures, the C test programs' assertions, probes rebuilt at the pin, and Rust tests whose values were taken from C.
- Java follows the new C; Java follows Rust where Rust deliberately departs from C outside simplification; simplification never changes away from C and Rust; where they differ inside simplification Java follows C (the inverted WinMap with a subnormal scale keeps C's NaN and infinite terms).
- Every constant, tolerance and iteration count in ported code has its C analogue, cited in a `// C:` comment: `astEQUALREL`'s `1.0E5 * (|a|+|b|) * DBL_EPSILON`, `1.0E-12` in `SameMatrix`, `1E-15` in `WinWin`'s scale snap, `3*size` and `(nin-2)*size` in `astMtrTranShift`, `MASK_CHUNK` 262144, ChebyMap `NiterInverse` default 10 and `TolInverse` default 1e-6.
- No new public API: `jniast-api.txt` and `astjava-api.txt` do not change; ChebyMap and PolyMap attributes stay reachable through `set`/`get`/`test`/`clear` as now.
- No change to the reference submodules except the pin move in Task 1; anything taken from the Rust repository (converted tables, golden files) is copied into `src/test/resources` with its source path and commit.
- A deferred entry that exists because of the pin move has a reason starting `pin 8f08a9bd:` and naming the task that clears it; at the end of Task 9 there are none.
- C builds at `8f08a9bd` live in the session scratchpad, made with `tools/probes.sh build 8f08a9bd <dir>`; probes run only through `tools/probes.sh run`.
- Tolerances come from a derived error bound, never from drift seen on AArch64; a row differing because C contracted a multiply-add goes on `oracle-rows.txt` with that reason, shown by the two builds.
- A C bug found goes in `docs/c-library-bugs.md` with a reproducer; every C behaviour that changes is updated in `docs/rust-c-differences.md` in the same task, with the upstream commit.
- Each task translates the new and changed Rust tests for its classes (`survey-rust.md`), or adds them to `deferred/rust-tests.txt` with a valid reason; tests of StcsChan, Moc, YamlChan and the plot demo are listed as out-of-scope classes.
- Each task's report has the rows of its survey area with an outcome each (ported, already so in Java, not applicable with the reason, or deferred with the task that takes it); Task 10 assembles them into the account table.
- `mvn verify` passes at the end of every task; no pushing; fixups to this branch's commits use `git commit --fixup`.

## Review Focus

1. A forward-only ChebyMap read from a dump written before `73965fec` now has an inverse: transforming a point whose inverse lies outside the forward box gives `AST__BAD` on every axis and no exception (Task 7, `anOldDumpOfAForwardOnlyChebyMapInvertsWithBadOutsideTheBox`).
2. A copy of a ChebyMap whose inverse has been used, then refitted with `polyTran`: the copy's inverse follows its new coefficients and the original's is unchanged (Task 7, `aRefittedCopyDropsTheCachedInverse`).
3. A PolyMap dump recording `NiterInverse = -1`, `TolInverse = 0` or `IterInverse = 1` with no forward coefficients loads with that attribute unset, while setting the same value through `set` raises `AST__ATTIN` (Task 6, `unusableIterationControlsInADumpLoadUnset`).
4. A GrismMap with no dispersion (`k2 == 0`) followed by its own inverse is not simplified to a UnitMap, and its inverse rate is 0 within `[-1, 1]` (Task 4, from `testgrismmap.c` `check_simplify_undefined` and `check_rate`).
5. `RegionMask` with the outside mode on a Region whose bounding box spans more than 262144 pixels gives the same array as the same Region masked over a box of one chunk, value for value (Task 8, from `testmaskboundary.c` at scale 180).

---

## Shared Design

### Deferred lists during the phase

Task 1 runs the whole suite at the new pins with `-Dast.writeDeferred=true`, then writes by hand a reason for each new entry: `pin 8f08a9bd: Task <N> (<survey row or commit>)`.
A test that does not read a deferred list and fails at the new pins (a hard-coded count in `OracleFileTest`, `TransformOracleTest`, `SimplifyRegressionTest` or a fixture gate) has its count updated to C's new value in Task 1 if the count is all that changed; a probe-backed assertion keeps the old probe output until the task that ports the behaviour behind it regenerates the output, in its own commit.

### Probes

Task 1 runs `tools/probes.sh run <dir> --all` into a scratch directory against the `8f08a9bd` builds and records in the ledger which outputs change and the survey row that explains each; `grismmap_probe`, `chebymap_probe`, `equal_probe` and the Plot and SkyFrame probes are the likely ones (GrismMap rate, ChebyMap inverse, relative equality, precession).
Each later task regenerates, in its own commit, the outputs whose change it ports.

### Converted Rust tables

`CasesToJson` reconverts the changed tables the Java port has (`channel_dump`, `fixture_full_dump`, `fixture_read_warnings`, `hardening`, `integrity`, `poly_bad`, `region_mask`, `sky_convert`, `sky_use_defs`) and the ERFA/PAL golden `golden/erfa_pal_roots.tsv` from Rust's `tests/erfa_pal_golden/roots.tsv`, each in the task that owns its behaviour (listed in the tasks below), updating the source commit in the file's header or README.

---

### Task 1: Move the pins, the surveys and the deferrals

**Survey rows:** writes all three surveys.

- [ ] Move the submodules (`git -C reference/starlink-ast checkout 8f08a9bd`, `git -C reference/starlink-ast-rs checkout dc75e748`, `git -C reference/starjava checkout e3eab2b2`); check `git -C reference/starlink-ast-rs ls-tree HEAD reference/starlink-ast` prints `8f08a9bd` and `git -C reference/starjava diff --stat dd47cb4a e3eab2b2 -- jniast` is empty.
- [ ] Build the C libraries at `8f08a9bd` with `tools/probes.sh build`; run `--all` into scratch and record the changed outputs (Shared Design, "Probes").
- [ ] Write the three surveys. `survey-c.md` areas: 2 oracle tooling (`check_transform_oracle.c`, `transform_oracle_util.c`, `test_oracle_util.c`, the `# axes:` line), 3 equality and linear merging, 4 GrismMap and grism FITS, 5 precession, 6 PolyMap, 7 ChebyMap, 8 Regions; `survey-rust.md` assigns each Rust commit and new or changed test (the per-file counts: `test_chebymap.rs` 39 to 58, `test_chebyinverse.rs` 6, `test_winmap.rs` 31 to 40, `test_grismmap.rs` 22 to 30, `test_maskboundary.rs` 4, `test_polymap.rs` 54 to 57, `test_polymapinv.rs` 7 to 8, `test_slamap.rs` 41 to 43, `test_fitschan_wcs_write.rs` 14 to 17, `test_transform_oracle.rs` 28 to 33, `test_tran_definedness.rs`, `test_corruptinput.rs`, `test_nesting_limits.rs`, `test_channel_dump_oracle.rs`, `card_list.rs`, `skyframe.rs`) to an area or to "out of scope" with the reason.
- [ ] Run the suite, record the failures (RED), update the hard-coded counts that are all that changed, defer every other failure (Shared Design, "Deferred lists"); run until green.
- [ ] Rerun every reproducer in `docs/c-library-bugs/` against the sanitiser build; mark the entries `8f08a9bd` fixes as fixed with the commit, keeping the text ("A ChebyMap is written as SIP coefficients of powers", `6014bc3b`, at least; check the ChebyMap `astChebyDomain` and PolyMap `NiterInverse` entries against `73965fec`); the Java behaviour they describe changes in Tasks 6 and 7.
- [ ] Commit: `Move the reference pins to C 8f08a9bd, Rust dc75e748 and starjava e3eab2b2`.

### Task 2: Oracle tooling

**Survey rows:** `survey-c.md` area 2; `survey-rust.md` rows for `test_transform_oracle.rs` (5 new tests) and Rust's `oracle_axis_atol`, `compare_equiv`, override parsing.
**Tests:** `OracleFileTest.anAxesLineAfterASectionIsReadAsItsAxisKinds` (a section followed by `# axes:` parses, and the kinds and units it names are available to the caller); `TransformOracleTest` translations of the five Rust tests, among them the per-axis tolerance (`atol*scale` when `0 < scale < 1`, else `atol`, `scale` the largest finite non-bad recorded `|value|` on the axis), an unlisted `.map`/`.simp` disagreement failing, a listed row that agrees failing as stale, a pair with fewer than 2 distinct valued inputs needing `equiv off`, and `parsesCommittedOverridesFile` pinning every line of `transform_oracle_overrides.txt` by name and reason.

- [ ] Write the tests; RED.
- [ ] Port the checker's rules from `check_transform_oracle.c` and `transform_oracle_util.c` at `8f08a9bd` into `OracleFile`, `OracleSection` and `TransformOracleTest`: the `# axes:` line, per-axis absolute tolerance for golden, equivalence and round trip, equivalence at every row, the `equiv-rows`, `equiv-tol <rtol> <atol>`, `equiv off` and `values off` overrides, pair-shape and pair-input mismatches as failures, and NOSECTION for a fixture with a transform and no section.
- [ ] Move the section and check counts to what the regenerated oracles hold, each read from the file; failures that are library changes stay deferred to their task.
- [ ] GREEN; clear this task's deferred entries; commit `Read the new oracle format and compare as the C checker now does`.

### Task 3: Equality and linear merging (PR #101)

**Survey rows:** `survey-c.md` area 3 (`object.h.in` `astEQUALREL`, `winmap.c`, `matrixmap.c`/`.h`, `shiftmap.c`, `zoommap.c`); Rust's sync plan `f1473813`, Decisions "Equal ports", "`astMtrTranShift`", "`winmap.rs` `from_corners`", "`winmap_merge.rs`", "`matrix_merge.rs`".
**Tests:** `WinMapCTest`, one test per `testwinmap.c` check (`checkSmallShift`, `checkJoules`, `checkDistinctShifts`, `checkResidue`, `checkIdentityChain`, `checkMatrixSwap`, `checkExactDifference`, `checkCorners` with its 936-case sweep, `checkSmallTerms`) with C's values and tolerances; the new `test_winmap.rs` tests; the WinMap, ShiftMap, ZoomMap and MatrixMap simplify fixtures; `anInvertedWinMapWithASubnormalScaleKeepsCsTerms`.

- [ ] Write the tests; RED.
- [ ] Add `MappingHelpers.astEqualRel(double a, double b)` with `astEQUALREL`'s body; `astEqual` stays for the C uses that remain.
- [ ] Port `Equal` in `ShiftMap`, `WinMap`, `ZoomMap` (`astEqualRel(zoom, 1.0/that.zoom)` when the Invert flags differ) and `MatrixMap` (a `sameMatrix(int nrow, int ncol, double[] a, double[] b)` with C's `SameMatrix` body over the expanded matrices); the uniform-diagonal test in `MatrixMapMerge` uses `astEqualRel`.
- [ ] Port `astMtrTranShift` as package-private `double[] MatrixMap.mtrTranShift(double[] shifts, boolean forward)` and call it where `WinMapMerge` moves a shift through a MatrixMap (C's `MatWin` and `WinMat`).
- [ ] Port `astInitWinMap`'s corner snap in the `WinMap` corner constructor, and `MergeSeries`, `MergeClass`, `MergePair` and `WinWin`'s cancel test in `WinMapMerge`, removing the three snaps C removed; check every snap left has a C counterpart at `8f08a9bd`.
- [ ] GREEN; regenerate `equal_probe` if it changed; clear this task's deferred entries; `rust-c-differences.md` entry for the subnormal-scale WinMap (Java follows C, Rust stores bad); commit `Compare linear Mapping terms with a relative tolerance and track rounding in WinMap merges`.

### Task 4: GrismMap and grism FITS axes (PR #101)

**Survey rows:** `survey-c.md` area 4 (`grismmap.c`, the grism parts of `fitschan.c`); Rust's sync plan `f1473813`, Decisions "`GrismMap::rate`", "`GrismMap::try_merge`", "FitsChan".
**Tests:** `GrismMapCTest`, one test per `testgrismmap.c` check (`checkAttributes`, `checkTransform`, `checkBad`, `checkConstantInverse`, `checkRate`, `checkSimplify`, `checkSimplifyUndefined`, `checkCopyEqualDump`) over the three dispersers with `rate_tol = 16*DBL_EPSILON/cos²`; `GrismMapTest`'s tests that assert the old cancel rule replaced by `checkSimplify`; `FitsChanWcsWriteTest` translations of the three new `test_fitschan_wcs_write.rs` tests (the WAVE-GRI round trip, `CDELT1 = 1e-11`, `PV1_0 = 3e5`, 10000 pixels, five pixels at 1e-9 relative; the undiffracted grism `GrismG = 4.5E5, GrismM = 1, GrismAlpha = 0.47, GrismWaveR = 1e-5` writing no header); the five new `wcsconv` grism headers through the wcsconv gate.

- [ ] Write the tests; RED.
- [ ] Port `GrismMap`'s analytic `Rate`, `SameGrism` (used by `equals`) and `CanMerge`'s cancel rule (`inv1 != inv2`, same grism, `k1`, `k2`, `k3` not bad, `k2 != 0`).
- [ ] Port `GrismRate` into `FitsWcsSpectral` and use it and `-tan(GrismTheta)` at the two FitsChan sites (`FitsWcsSpectral` on read, `FitsSpectralAxes` on write); on write give up the grism axis when the rate is bad or 0, so `-TAB` is tried.
- [ ] GREEN; regenerate `grismmap_probe`; clear this task's deferred entries; commit `Give GrismMap an exact rate and cancel only an identical grism`.

### Task 5: Precession (PR #101)

**Survey rows:** `survey-c.md` area 5 (`pal/pal.c` `palPrec`, `9000ab94`).
**Tests:** `SlaMapTest.precIncludesTheFrameBias` (the four epoch pairs of `testslamap.c` `check_prec`) and `SlaMapTest.eqeclAtMjd58849` (input `(1.0, 0.5)`, 1e-14); the reconverted `sky_convert` and `sky_use_defs` tables and `golden/erfa_pal_roots.tsv`; the wcsconv, framesets and headers oracle rows that move.

- [ ] Write the tests and reconvert the tables; RED.
- [ ] `internal/pal/Prec.java`: `prec(ep0, ep1)` is `eraPmat06(ep1) · transpose(eraPmat06(ep0))` always, as the new `palPrec`.
- [ ] GREEN; regenerate the SkyFrame, FitsChan and Plot probes whose outputs move; clear this task's deferred entries; commit `Leave the frame bias out of precession as the corrected palPrec does`.

### Task 6: PolyMap and PolyTran (PR #81)

**Survey rows:** `survey-c.md` area 6 (`polymap.c`, `polymap.h`); Rust's sync plan `73965fec` and its design, the PolyMap parts.
**Tests:** translations of the new tests in `test_polymap.rs`, `test_polymapinv.rs`, `test_tran_definedness.rs`, `test_corruptinput.rs`, `test_channel_dump_oracle.rs` and `test_nesting_limits.rs` that are PolyMap's; `PolyMapInvCTest` additions from `testpolymapinv.c`; `unusableIterationControlsInADumpLoadUnset`; the reconverted `poly_bad`, `channel_dump` and `hardening` tables.

- [ ] Write the tests; RED.
- [ ] `PolyMap`: setting `IterInverse` non-zero with no forward transformation, `TolInverse` not positive and finite, or `NiterInverse` negative raises `AST__ATTIN` with C's message; the loader treats such dumped values as unset.
- [ ] `PolyMap`: a Jacobian column with no terms has a zero derivative, so an inverse with a singular Jacobian gives bad positions rather than `AST__TRNND`; the iterative inverse is split into the overridable hooks C made protected virtual (Jacobian, initial guess, the iteration), package-private, for Task 7.
- [ ] `PolyTran`: sample the Mapping it was called on at every order (`7f589a2c`, `36a41126`), accept a descending ChebyMap box, refuse three or more axes with `AST__BADNI`, size the bounding box by the number of axes.
- [ ] GREEN; clear this task's deferred entries; commit `Validate PolyMap iteration controls and sample the caller in PolyTran`.

### Task 7: ChebyMap iterative inverse (PR #81)

**Survey rows:** `survey-c.md` area 7 (`chebymap.c`, the SIP exclusion in `fitschan.c` `6014bc3b`); Rust's `docs/superpowers/specs/2026-12-07-sync-73965fec-chebymap-inverse-design.md` and the ChebyMap parts of the `73965fec` plan.
**Interfaces:** consumes the PolyMap hooks of Task 6.
**Tests:** `ChebyInverseCTest`, one test per `testchebyinverse.c` check (the solver against closed-form cubic and shear inverses, the singular-seed nudge, the evaluable domain, the hooks); translations of the 19 new `test_chebymap.rs` tests and the 6 of `test_chebyinverse.rs`, among them a target with a bad or non-finite axis giving a bad position, a rectangular ChebyMap having no iterative inverse and refusing `IterInverse=1`, a degenerate axis falling back to the unbounded inverse, and Review Focus 1 and 2; `FitsChanSipokOracleTest` or `SipHeadersTest` for a FrameSet holding a ChebyMap writing no SIP.

- [ ] Write the tests; RED.
- [ ] Remove `ChebyMap.getIterInverse`'s "always false" and port C's ChebyMap overrides: default iterative inverse for a square map with forward coefficients and no inverse coefficients, `NiterInverse` default 10 when the forward series has a Chebyshev normalisation, `TolInverse` relative to each input's half-width, the bounded Newton iteration in the forward box with batch trial evaluation, the analytic first-kind Jacobian on the canonical box, the affine seed and the one nudge off a singular seed, and unsolved positions bad.
- [ ] Port the optional forward normalisation (a ChebyMap loaded without forward scale cards is an ordinary polynomial with PolyMap's algorithm and defaults), `chebyDomain`'s reconstruction of the bounds through one evaluable-domain helper, and the cache invalidation on copy and refit.
- [ ] Keep ChebyMaps out of FitsChan SIP output (`FitsSipIntWorld`).
- [ ] GREEN; regenerate `chebymap_probe` and `chebymap_probe_nocontract`; clear this task's deferred entries; update the ChebyMap class Javadoc; commit `Give ChebyMap a bounded iterative inverse as the C library now does`.

### Task 8: Regions (PR #126 and Rust)

**Survey rows:** `survey-c.md` area 8 (`region.c` `Mask<X>`); Rust's sync plan `8f08a9bd`, Decisions "`region_mask_x`", and its CmpRegion finding.
**Tests:** `MaskBoundaryCTest`, one test per `testmaskboundary.c` scale and the sky Polygon case; `RegionHardeningCTest`'s two changed expectations; the changed `test_masking.rs` tests and `test_regions.rs` CmpRegion tests (C's box from a centre and a corner); the reconverted `region_mask` table; `aNegatedAndOfClosedRegionsHoldsTheirBoundary`.

- [ ] Write the tests and reconvert the table; RED.
- [ ] `RegionMask`: port the new `Mask<X>`: rows outside the bounding box set when on the masked side; the box classified a chunk of at most `MASK_CHUNK` (262144) pixels at a time by resampling zeros through the Region as supplied with a bad value of one; the Region simplified once when there is more than one chunk; no whole-array copy and no negated copy.
- [ ] `CmpRegion`: a negated CmpRegion applies Negated through negated copies of its components, as C's `Transform` does.
- [ ] GREEN; regenerate the region probes that moved; clear this task's deferred entries; commit `Mask inside a Region by its Closed attribute, a chunk at a time`.

### Task 9: Rust's own fixes

**Survey rows:** `survey-rust.md` rows not taken by Tasks 2 to 8.
**Tests:** translations of the Rust tests for each fix: `anIntegerCardRewrittenWithTheSameFloatKeepsItsComment` (`PV1_1 = 1 / Diffraction order` rewritten as 1.0 keeps its comment, as 2.0 takes the new one); `SkyFrameTest.anUnknownSystemIsGivenInMixedCase`; the SpecFrame label case; `aRegionDumpWithActiveUnitReadsWithoutWarning`; the reconverted `fixture_full_dump`, `fixture_read_warnings` and `integrity` tables.

- [ ] Write the tests and reconvert the tables; RED.
- [ ] `FitsCardList`: decide whether an overwritten card keeps its comment by converting the old value to the new value's type and comparing as C's `SetFits` does (Rust `same_value_as_written`).
- [ ] `SkyFrame`: `System` for `AST__UNKNOWN` is `Unknown` everywhere C's `SystemString` gives it.
- [ ] `SpecFrame`: the system name in the label is lower case, as C's `SystemLabel` gives it.
- [ ] The Region loader reads `ActUnt` from the Region's own Frame part silently.
- [ ] Any other survey row, each with its test.
- [ ] GREEN; no `pin 8f08a9bd` entry remains on any deferred list; commit `Port the Rust fixes made since c767069a`.

### Task 10: Report

- [ ] `docs/reports/2026-12-<dd>-phase12-report.md` and `-rulings.md`: the account table (every `survey-c.md` and `survey-rust.md` row with its outcome and commit), the rulings made, the CI run handed to the user.
- [ ] `docs/rust-c-differences.md` and `docs/c-library-bugs.md` checked against the tasks' changes; the ChebyMap class and package Javadoc describe the inverse as it is.
- [ ] `mvn verify` on JDK 21; `mvn test -Djvm=<newest JDK>/bin/java`; both green.
- [ ] Commit `Report phase 12`.
