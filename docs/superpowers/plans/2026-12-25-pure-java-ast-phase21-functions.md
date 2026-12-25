# Pure-Java AST Phase 21 (the public functions Java lacks) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task.
> Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make every documented public C function of the classes Java has callable from Java, but for those the spec leaves out.

**Architecture:** Functions already ported become public with checked arguments; the others are ported from Rust with C as the final reference.
Polygon's pixel code and the quadratic fit get package-private classes of their own, and `rebinSeq` is built into `Rebin` and `RebinSpreaders`, so that it and `rebin` share one implementation as in C.

**Tech Stack:** Java 8 (`--release 8`), Maven, JUnit 5, Error Prone, Checkstyle, PMD, Spotless; JDK 21 to build; the C library at the pin for probes.

**Spec:** `docs/superpowers/specs/2026-12-25-pure-java-ast-phase21-functions-design.md`.
Branch `u/timj/phase21-functions`, off `main` at `6c6ba08f`.

## Global Constraints

- Java 8 language and API; no runtime dependencies; no existing public signature changes.
- The pins stay at C `c0962e3d` and Rust `a9052bf4`; nothing in `reference/` changes.
- Expected values come from C: Rust's committed captures, C's test programs, or new probes.
  Never from running Rust or Java.
- No tolerance is widened to make a test pass; no heuristic C lacks.
- Java follows C's code, even where its prologue disagrees, unless C reads or writes memory it should not; that case gives an `AstException`.
- Every new public member gets full Javadoc with `@throws`, and a line in `jniast-api-additions.txt`, or in `astjava-api.txt` for a class jniast lacks.
- A public method given a null or short array follows its class's existing rule and never throws `ArrayIndexOutOfBoundsException`.
- `docs/rust-c-differences.md` and `docs/c-library-bugs.md` are updated in the task that finds the matter.
- A translated test's line leaves `src/test/resources/deferred/rust-tests.txt` in the same commit.
- British spelling, one sentence per line in Markdown, comments describe the code as it is.
- Tests come first and are watched failing.
  `mvn -B verify` on JDK 21 passes at the end of every task.
- Never push; fixups use `git commit --fixup`.

## Review Focus

1. An array with too few elements for its bounds, or bounds whose pixel count overflows an `int`: `AST__DIMIN`, or C's `AST__EXSPIX` where `rebinSeq` counts too many pixels, with no `ArrayIndexOutOfBoundsException` and nothing written past what C writes (Tasks 4 and 6).
2. A sequence whose calls use different Mappings, one of which misses the output grid: the other calls' sums are kept (Task 6).
3. `long` pixel values above 2^53, and NaN in a `float` or `double` image: selected as C's comparison in that type selects them (Task 4).
4. A Region that is negated, unbounded, or crosses zero longitude: disc and mesh are C's, and the Region is unchanged afterwards (Task 3).
5. A returned array or FrameSet that the caller then changes: the object it came from is unaffected (Tasks 1 and 3).

---

### Task 1: Make the ported functions public

**Files:**
- Modify: `Mapping`, `CmpMap`, `NormMap`, `Frame`, `CmpFrame`, `FrameSet`, `SkyFrame`, `PolyMap`, `ChebyMap`, `Region`, `FitsChan`, `Escapes` in `src/main/java/uk/ac/starlink/ast/`, and every other override of these methods
- Modify: `src/test/resources/jniast-api-additions.txt`, `astjava-api.txt`
- Test: create `src/test/java/uk/ac/starlink/ast/PublicFunctionsTest.java`

**Interfaces, produced:**

| Class | Public methods |
| --- | --- |
| `Mapping` | `Mapping removeRegions()`; `Frame` returns `Frame` |
| `Frame` | `int[] matchAxes(Frame frm2)`, `void axNorm(int axis, int oper, double[] values)`, `double[][] normPoints(int npoint, int ncoordIn, double[][] in, boolean contig, int ncoordOut)` |
| `SkyFrame` | `Mapping skyOffsetMap()` |
| `FrameSet` | `void addVariant(Mapping map, String name)`, `void mirrorVariants(int iframe)` |
| `PolyMap`, `ChebyMap` | `double[] polyCoeffs(boolean forward)`, `PolyMap polyTran(boolean forward, double acc, double maxacc, int maxorder, double[] lbnd, double[] ubnd)` |
| `Region` | `boolean pointInRegion(double[] point)` |
| `FitsChan` | `emptyFits()`, `readFits()`, `writeFits()`, `setFitsK(String, long, String, boolean)`, `setFitsU(String, String, boolean)`, `setFitsCM(String, boolean)`, `Double getFitsF`, `Integer getFitsI`, `Long getFitsK`, `Boolean getFitsL`, `String getFitsS`, `String getFitsCN`, `double[] getFitsCF`, `int[] getFitsCI`, each getter taking `String name` |
| `Escapes` | `static String stripEscapes(String text)`, renamed from `strip` |

- [ ] **Step 1: Write the failing tests.**
  Add the API lines, so that `JniastApiTest` fails, and write `PublicFunctionsTest` for what the existing tests of these methods do not cover:
  - `pointInRegion(new double[1])` on a 2-dimensional Region gives `AST__DIMIN`;
  - `normPoints` with `ncoordIn` or `ncoordOut` not equal to Naxes gives `AST__DIMIN`, and with `npoint` above a coordinate's length gives `AST__DIMIN`;
  - `setFitsCM(null, false)` stores a card of 80 spaces, and `setFitsU("KEY", null, false)` stores `KEY` with no value;
  - `getFitsI("ABSENT")` is null, and `getFitsI(null)` reads the current card;
  - changing the array `polyCoeffs(true)` returns does not change a second call's result;
  - `polyTran` returns null when `maxacc` is 0 for a cubic with `maxorder` 2, and null bounds give `AST__NODEF` on a PolyMap;
  - each FitsChan setter given a null name gives the exception the public `setFits` does.
- [ ] **Step 2:** `mvn -B test -Dtest='PublicFunctionsTest,JniastApiTest'`.
  Expected: `PublicFunctionsTest` does not compile, for want of the new `normPoints`.
  With that signature alone in place, `JniastApiTest` fails naming each listed member that is not public.
- [ ] **Step 3:** Widen the methods, give `normPoints` its new arguments and change its callers, and write the Javadoc from C's prologues.
  Correct the ChebyMap class Javadoc on `astPolyTran`, and say in `removeRegions` that the result can be this object itself.
- [ ] **Step 4:** the same command passes, then `mvn -B verify` passes.
- [ ] **Step 5:** Commit `Make public the ported functions C has public`.

### Task 2: hasAttribute, getRegionFrameSet, showFits, bBuf and eBuf

**Files:**
- Modify: `AstObject.java`, `Region.java`, `FitsChan.java`, `Grf.java`, `Plot.java`, the two API lists
- Create: `src/test/resources/probes/has_attribute_probe.{c,json}`, `show_fits_probe.{c,out}`
- Test: create `HasAttributeProbeTest.java`; modify `FitsChanCInlineTest.java`, `RegionsTest.java`, `PlotTest.java` or the Plot test that uses a recording `Grf`

**Interfaces, produced:** `boolean AstObject.hasAttribute(String attrib)`, `FrameSet Region.getRegionFrameSet()`, `void FitsChan.showFits()`, `void Plot.bBuf()`, `void Plot.eBuf()`, `default void Grf.bBuf()`, `default void Grf.eBuf()`.

- [ ] **Step 1: Write the probes and run them on the pinned C library.**
  `has_attribute_probe.c` makes one object of each class Java has and prints `astHasAttribute` for a fixed list: every attribute name in C's documentation of the classes Java has, `Epoch(1)`, `Label(1)`, `Label(9)`, `NoSuch`, the empty string and ` Naxes `.
  `show_fits_probe.c` shows a FitsChan of five cards, one of them consumed by a read, and prints `Card` before and after.
  Each ends with its build recipe, as the others do.
- [ ] **Step 2: Write the failing tests.**
  `HasAttributeProbeTest` compares every class and name with the probe.
  `FitsChanCInlineTest.showFitsSucceeds` translates Rust's `show_fits_succeeds`, and another test captures `System.out` and compares it with the probe, with `Card` unchanged.
  `getRegionFrameSet`: for a Circle in ICRS remapped to FK5, the base Frame has System `ICRS` and the current Frame `FK5`, and setting the result's System does not change the Region.
  `bBuf` and `eBuf`: a recording `Grf` sees one call of each in order, and a `Grf` that does not define them works.
- [ ] **Step 3:** Run them.
  Expected: they do not compile for want of the methods.
- [ ] **Step 4:** Port from C (`object.c` `HasAttribute`, `region.c` `GetRegionFrameSet`, `fitschan.c` `ShowFits`, `plot.c` `BBuf` and `EBuf`).
  `hasAttribute` is true when getting the attribute succeeds; it catches `AstException` only, not a programming error.
- [ ] **Step 5:** Tests pass; `mvn -B verify` passes.
- [ ] **Step 6:** Commit `Add hasAttribute, getRegionFrameSet, showFits and graphics buffering`.

### Task 3: The Region functions

**Files:**
- Modify: `Region.java`, `Circle.java`, `Ellipse.java`, the additions list
- Create: `src/test/resources/oracle/region_disc.json`, `region_ellipsepars.json`; `src/test/resources/probes/region_mesh_circle_pars_probe.{c,out}`
- Test: create `RegionDiscOracleTest.java`, `RegionEllipseParsOracleTest.java`, `RegionMeshProbeTest.java`; modify `CircleTest`, `IntervalTest`, `PolygonTest`, `RegionsTest`, `RegionsCTest`

**Interfaces, produced:** `double[][] Region.getRegionDisc()` as `{centre, {radius}}`, `double[][] Region.getRegionMesh(boolean surface)` as `[naxes][npoint]`, `double[][] Circle.circlePars()` as `{centre, {radius}, p1}`, `double[][] Ellipse.ellipsePars()` as `{centre, {a, b, angle}, p1, p2}`.

- [ ] **Step 1:** Convert Rust's `region_disc_oracle` and `region_ellipsepars_oracle` captures to JSON in the form of `oracle/rebin.json`, with its `source`, `generator` and `rustCommit` fields.
- [ ] **Step 2:** Write and run the probe: `astGetRegionMesh`, both surface values, for a Box, a sky Circle over zero longitude, a negated Circle, a Region mapped by a ZoomMap, a 3-dimensional Box and an unbounded Interval; and `astCirclePars` for a 2-dimensional, a sky, a 1-dimensional and a remapped Circle.
- [ ] **Step 3: Write the failing tests.**
  - The oracle and probe tests, with Rust's tolerances for the same captures (`test_region_disc_oracle.rs`, `test_region_ellipsepars_oracle.rs`).
  - The deferred Rust tests that wait for these four functions: lines 147 to 156, 158, 167 and 168 of `rust-tests.txt`.
    One that uses Rust's `with_integrity`, which has no counterpart, is translated through `set` where that makes the same change, and otherwise keeps its line with that reason.
  - The blocks of `testregions.c` at lines 125, 800, 1498, 1511, 2108, 2120, 2767 and 3244, `testcmpframe.c:119` and `testregionhardening.c:120`, `133` and `583`, where a Java test does not already hold the same check.
  - A half-plane gives `{{AST__BAD, AST__BAD}, {AST__BAD}}`; a 3-dimensional Region gives `AST__INVAR`; a mesh of an unbounded Region gives `AST__MBBNF` with C's message.
  - The Region's dump is the same before and after each call, and changing a returned array does not change the next call's result.
- [ ] **Step 4:** Run them.
  Expected: they do not compile for want of the methods.
- [ ] **Step 5:** Port `region_disc` (`regions/mod.rs:2468`), `region_mesh` and `region_grid`, `circle_pars` and `ellipse_pars`, checking each against C.
  The mesh is `regMesh()` or `regGrid()` normalised as one group, as C's `GetRegionMesh` does.
- [ ] **Step 6:** Tests pass; `mvn -B verify` passes.
- [ ] **Step 7:** Commit `Add getRegionDisc, getRegionMesh, circlePars and ellipsePars`.

### Task 4: Polygon's downsize, convex and outline

**Files:**
- Create: `src/main/java/uk/ac/starlink/ast/PolygonPixels.java` (pixel selection, hull and trace), `PolygonDownsize.java` (vertex removal)
- Modify: `Polygon.java`, the additions list
- Create: `src/test/resources/oracle/region_convex.json`, `region_outline.json`
- Test: create `RegionConvexOracleTest.java`, `RegionOutlineOracleTest.java`; modify `RegionsTest`, `RegionsCTest`

**Interfaces, produced:**

```java
public static final int AST__LT = 11, AST__LE = 2, AST__EQ = 3, AST__GE = 4, AST__GT = 5, AST__NE = 6;
public Polygon downsize(double maxerr, int maxvert)
public static Polygon convexD(double value, int oper, double[] array, int[] lbnd, int[] ubnd, boolean starpix)
public static Polygon outlineD(double value, int oper, double[] array, int[] lbnd, int[] ubnd,
        double maxerr, int maxvert, int[] inside, boolean starpix)
```

with `B`, `S`, `I`, `L` and `F` alike, and `convex` and `outline` taking `Number value` and `Object array`.

- [ ] **Step 1:** Convert the two captures to JSON.
- [ ] **Step 2: Write the failing tests.**
  - The oracle tests of `test_region_convex_oracle.rs` and `test_region_outline_oracle.rs`, every type but the unsigned ones, compared as Rust's tests compare them.
  - `convexHullBasic`, and `testregions.c:3105`.
  - No pixel selected: `convexD` returns null, `outlineD` gives `AST__NONIN`.
  - `oper` 1 gives `AST__OPRIN`, and 11 selects as `<`.
  - An array one element short, `ubnd` below `lbnd`, and bounds of `{0, 0}` to `{Integer.MAX_VALUE, 1}` each give `AST__DIMIN`.
  - `convexL` with `AST__EQ` and 2^53 + 1 does not select 2^53, and a NaN pixel is selected only by `AST__NE`.
  - The generic form gives the same dump as `convexF`, and `IllegalArgumentException` for a value whose class does not match the array.
- [ ] **Step 3:** Run them.
  Expected: they do not compile for want of the methods.
- [ ] **Step 4:** Port `regions/polygon.rs` `PixelSelection`, `convex`, `outline`, `downsize` and `downsize_poly`, checked against `polygon.c`.
  Each type compares in its own type; `long` never goes through `double`.
- [ ] **Step 5:** Tests pass; `testhuge`'s line keeps only Moc as its reason; `mvn -B verify` passes.
- [ ] **Step 6:** Commit `Add Polygon's downsize, convex and outline`.

### Task 5: quadApprox

**Files:**
- Create: `src/main/java/uk/ac/starlink/ast/QuadApprox.java`, `src/test/resources/probes/quad_approx_probe.{c,out}`
- Modify: `Mapping.java`, the additions list, `oracle/tran_grid.json` only if it lacks `QUADS`
- Test: create `QuadApproxTest.java`; modify `MatrixInvTest.java`

**Interfaces, produced:** `double[][] Mapping.quadApprox(double[] lbnd, double[] ubnd, int nx, int ny)`, `{fit, {rms}}`, or null where C returns zero without an error.

- [ ] **Step 1:** Write and run a probe of where C returns zero: a Mapping bad everywhere, one whose second output only is bad, and a box of no width.
  It prints the return value, the status, `fit` and `rms`.
- [ ] **Step 2: Write the failing tests.**
  - `quadraticFitsMatchC` and `quadraticFitNeedsTwoInputs` from `test_tran_grid_oracle.rs`, and `a_quadratic_fit_does_not_depend_on_the_size_or_origin_of_the_region` from `test_matrixinv.rs`.
  - `testresample.c`'s test 10: the PolyMap `2 + 3x + 4y + 5xy + 6x² + 7y²` gives those coefficients in the order 2, 3, 4, 5, 6, 7, within C's own tolerance there.
  - The probe's cases, and `nx` of 1 giving the result of 3.
  - A bound with one value gives `AST__DIMIN`.
- [ ] **Step 3:** Run them.
  Expected: they do not compile for want of the method.
- [ ] **Step 4:** Port `mappings/quad_approx.rs`, checked against `mapping.c` `QuadApprox`, with the matrix solver Java already has.
- [ ] **Step 5:** Tests pass; `mvn -B verify` passes.
- [ ] **Step 6:** Commit `Add quadApprox`.

### Task 6: rebinSeq

**Files:**
- Create: `src/main/java/uk/ac/starlink/ast/RebinFlags.java`, `src/test/resources/oracle/rebinseq.json`, `src/test/resources/probes/rebinseq_null_input_probe.{c,out}`, `docs/c-library-bugs/rebinseq_null_input_init.c`
- Modify: `Rebin.java`, `RebinSpreaders.java`, `Mapping.java`, the two API lists, `docs/c-library-bugs.md`
- Test: create `RebinSeqOracleTest.java`, `RebinSeqTest.java`, `RebinFlagsTest.java`; modify `RebinOracleTest.java`, `RebinArgumentsTest.java`

**Interfaces, produced:**

- `RebinFlags()` with `set` and `get` for `RebinInit`, `RebinEnd`, `UseBad`, `UseVar`, `GenVar`, `VarWgt`, `DisVar`, `NoNorm`, `ParWgt` and `ConserveFlux`, `setInputWeight(double)`, `getInputWeight()` (1 unless set) and `int getFlagsInt()`.
- `Mapping.rebinB`, as `rebinI` with `byte`.
- `Mapping.rebinSeqD`, with the signature the spec gives, `rebinSeqF`, `rebinSeqI` and `rebinSeqB` alike, and `rebinSeq` with `Object` arrays and a `Number` bad value.

- [ ] **Step 1:** Time `rebinD` before any change: linear and sinc-sinc spreading of a 2000 by 2000 image through a ShiftMap and through a TAN projection, the best of 10 after warming up, with a harness in the scratchpad.
  Record the four times.
- [ ] **Step 2:** Convert the `rebinseq_oracle` captures.
  Write and run the probe: a null input with `AST__REBININIT`, with `AST__REBINEND`, and with both, on arrays that hold 7; and with null `weights` and `nused`.
- [ ] **Step 3: Write the failing tests.**
  - `RebinSeqOracleTest`: `sequences_match_c` and `errors_match_c`, every case but the `UB` ones, by the same hash and samples as `RebinOracleTest`.
  - `RebinSeqTest`: the 13 tests of `test_rebinseq.rs`, which hold those of `testrebinseq.c`, and the probe's cases.
    With a null input and RebinInit every element is still 7.
  - `RebinOracleTest` runs the `B` cases that `rebin.json` holds.
  - `RebinFlagsTest`: each flag alone gives C's value (`RebinInit` 128, `RebinEnd` 256, `UseBad` 32, `UseVar` 16, `GenVar` 512, `VarWgt` 1024, `ConserveFlux` 64, `DisVar` 4096, `NoNorm` 8192, `ParWgt` 16384), and all of them the sum.
  - Arguments: bounds of `{0, 0}` to `{Integer.MAX_VALUE, 1}` give `AST__EXSPIX`; weights one short, or not twice the output with GenVar, gives `AST__DIMIN`; null weights without NoNorm gives `AST__BDPAR`; `nused` of length 0 gives `AST__DIMIN`; UseVar with GenVar gives `AST__BDPAR`.
  - With `wlim` 0, a sequence of three calls whose second Mapping puts its input outside the output grid ends as the sequence without that call does.
- [ ] **Step 4:** Run them.
  Expected: they do not compile for want of the methods.
- [ ] **Step 5:** Port `rebin_seq` (`mappings/rebin/mod.rs`) and the flag tests of `spread.rs`, checked against `MAKE_REBINSEQ`, `RebinAdaptively`, `RebinSection` and the spreading functions of `mapping.c`.
  Replace the comments in `RebinSpreaders` that say a flag is only `astRebinSeq<X>`'s with the tests themselves.
- [ ] **Step 6:** The new tests pass, and every existing rebin test passes unchanged.
  Repeat Step 1's times: none may be more than 3% slower than before, beyond the spread between runs of the old code.
  If one is, find the cause and cure it before going on.
- [ ] **Step 7:** Record in `docs/c-library-bugs.md` that C's prologue promises initialisation with a null input and its code does not do it, with the reproducer.
- [ ] **Step 8:** `mvn -B verify` passes.
  Commit `Add rebinSeq and the byte form of rebin`.

### Task 7: Check completeness, and report

**Files:** create `docs/reports/2026-12-25-phase21-report.md`; modify `README.md`, `docs/rust-c-differences.md`, the spec if a ruling changed it.

- [ ] **Step 1:** List every function whose C prologue is of type "Public function" or "Public virtual function" in the sources of the classes Java has, and match each to a public Java member or to a row of the spec's "What is left out".
  Expected: none is unmatched.
  Put the table in the report.
- [ ] **Step 2:** `rg` for each function of this phase in `src/test/resources/deferred/`.
  Expected: only lines that also name Moc, StcsChan, Plot3D or a Rust-only API.
- [ ] **Step 3:** Write the report: what was added, the captures and probes, the times before and after, rulings, and what C and Rust should hear of.
  Correct the entry for `astHasAttribute` in `docs/rust-c-differences.md`: Java has it now.
- [ ] **Step 4:** `mvn -B verify` on JDK 21, then the tests on JDK 27, then `prek run --all-files`.
  Expected: no failure and no skipped test.
- [ ] **Step 5:** Commit `Report phase 21`.
