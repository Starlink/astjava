# Pure-Java AST Phase 9 (the Mappings jniast lacks) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task.
> Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** C's public `NormMap`, `UnitNormMap`, `ChebyMap` and `SplineMap`, and the protected `XphMap`, construct, transform, compare, simplify, dump and load as C's do, with a public API made by the rule jniast's generator applies to C, so that every C fixture and Rust test still deferred for these classes runs, `lsst2.ast` included.

**Architecture:** Port the Rust port's `src/mappings/normmap.rs`, `unitnormmap.rs`, `xphmap.rs`, `chebymap.rs` and `splinemap.rs` onto the phase 1 to 8 Mapping machinery, with C (`reference/starlink-ast/src/normmap.c`, `unitnormmap.c`, `xphmap.c`, `chebymap.c`, `splinemap.c`, and the ChebyMap branch of `polymap.c`) as the authority wherever the two differ.
`ChebyMap` extends `PolyMap`, as C's structure and vtab do; the others extend `Mapping`.

**Tech Stack:** as phases 1 to 8: Java 8 (`--release 8`), Maven, JUnit 5, Jackson (test scope), Error Prone, Checkstyle, PMD, Spotless; JDK 21 to build.

**Spec:** `docs/superpowers/specs/2026-11-02-pure-java-ast-design.md` ("Later phases", item 9, first part; Goals: "Classes that are in AST but not jniast ... added later following jniast's conventions").
This branch, `u/timj/phase9-nonjniast`, is stacked on phase 8 (`u/timj/phase8-stc`, `f0af84f`).
The earlier plans' Shared Design sections and the rulings in `docs/reports/2026-11-*-phase*-rulings.md` still apply where this plan does not change them.
The scope survey this plan was written from covers all of item 9; later parts are Table, FitsTable and FitsChan `-TAB` (9b), Moc and MocChan (9c), and the newer functions on jniast's classes (9d).

## Global Constraints

- Every Global Constraint of the phase 1 plan applies unchanged (Java 8, no runtime dependencies, jniast signatures for jniast's classes, C at `3d3f255f`, `default` and final `else` throw `AST__INTER`, `MODERN-JAVA` tags, no heuristics the original lacks, expected values from C only, share where C calls `astClone` and copy where C calls `astCopy`, British spelling, one sentence per line in Markdown).
- Public API of a class jniast lacks: what jniast's generator (`reference/starjava/jniast/src/perl/JMaker.pm`) makes from the C prologue (Shared Design, "The API rule"), and nothing else; exactly:
  - `NormMap(Frame frame)`.
  - `UnitNormMap(int ncoord, double[] centre)`.
  - `ChebyMap(int nin, int nout, int ncoeff_f, double[] coeff_f, int ncoeff_i, double[] coeff_i, double[] lbnd_f, double[] ubnd_f, double[] lbnd_i, double[] ubnd_i)`, `double[][] chebyDomain(boolean forward)` (lower bounds then upper bounds, as jniast's `Region.getRegionBounds`).
  - `SplineMap(int kx, int ky, int nx, int ny, double[] tx, double[] ty, double[] cu, double[] cv)`; `getInvNiter()`/`setInvNiter(int)`, `getInvTol()`/`setInvTol(double)`, `getOutUnit()`/`setOutUnit(boolean)`, `getSplineKx()`, `getSplineKy()`, `getSplineNx()`, `getSplineNy()` (read-only, `int`); `double[] splineKnots(int axis)`, `double[] splineCoeffs(int axis)` (the whole array C would fill).
  - `XphMap` is package-private, as C's constructor is protected.
- No public member is added to a jniast class in this phase.
- Before porting a class, read Rust `docs/porting-hazards.md` (H4, H7, H9 above all) and every entry naming the class in `docs/issues/c-library-quirks.md`, and this repository's `docs/rust-c-differences.md` and `docs/c-library-bugs.md`.
- Rust comments cite older C line numbers; find each C function by name in the pinned source.
- Values must match C to the oracle tolerances; when one does not, find the C function that computes it before touching the arithmetic (H7).
- Tolerances for values that pass through `java.lang.Math` come from an error bound worked out from the computation, never from the drift seen on this machine: CI runs on x86-64 Linux with Java 8, 21 and 25.
- A row whose C value differs because the C build contracted a multiply-add goes on `src/test/resources/deferred/oracle-rows.txt` with that reason, as the spec's Java version section says; the cause is shown, not assumed.
- C probes go in `src/test/resources/probes/` with the build recipe in the header, built against the pinned C in `scratchpad/build-ast`, values printed with `%.17g`; source and output are committed.
- A C library bug found goes in `docs/c-library-bugs.md` with a reproducer in `docs/c-library-bugs/`; a C quirk that changes behaviour also gets its `docs/rust-c-differences.md` entry.
- Classes still absent after this phase: Table, FitsTable, Moc, MocChan, Plot and its Grf classes, Plot3D, XmlChan, YamlChan, StcsChan.

## Review Focus

1. A NormMap of a SkyFrame, of a CmpFrame holding a SkyFrame, and of a plain Frame, given longitudes outside 0 to 2π, latitudes past a pole and points bad on one axis: the normalised values C gives, the same in both directions, and C's simplification of the NormMap of a plain Frame to a UnitMap (test in Task 1, from `normmap_probe.c`).
2. A UnitNormMap given its own centre, a point one ulp from it, a bad coordinate, and 1-D and 3-D centres: the unit vector and norm C gives, the zero-norm case included, with any row that depends on C's multiply-add contraction shown to and listed as Global Constraints say (test in Task 1, from the probe).
3. A ChebyMap given points outside its bounding box, a ChebyMap with no inverse coefficients (iterative inverse, `IterInverse` set and unset), and a ChebyMap next to a PolyMap and a WinMap in a CmpMap: bad outside the domain, C's iterative inverse, and C's `MapMerge` result (test in Task 3, from `chebymap_probe.c`).
4. A SplineMap given points outside the knot range and points whose inverse does not converge within `InvNiter`, with `OutUnit` set and unset and `InvTol` changed: C's values, and `IsSimple` cleared when any of the three changes as C's setters clear it (test in Task 4, from `spline_inverse_oracle` and `splinemap_probe.c`).
5. Each new class dumped, read back, copied, compared with `equals`, inverted and put in a FrameSet read from a file (`lsst2.ast`): C's dump text, `equals` as C's `Equal` (ChebyMap compares bounds and both coefficient sets), and the transform oracle's values (tests in Tasks 1 to 4, from the fixtures and the oracles).

---

## Shared Design

### The API rule

The spec asks for classes jniast lacks to follow jniast's conventions; jniast's classes were generated from the C prologues by `JMaker.pm`, so its rules are the convention:

- A constructor takes the C constructor's arguments without `options`, in C order, with C's names and explicit counts beside arrays (`PolyMap(int nin, int nout, int ncoeff_f, double[] coeff_f, int ncoeff_i, double[] coeff_i)`).
- A function `astFoo(this, ..., status)` becomes `foo(...)`; C out-parameter arrays that the caller sizes from the object's own attributes become a returned array (`Region.getRegionBounds()` returns `double[][]`); a C boolean argument is a Java `boolean`.
- A public attribute gets `get<Name>()` and, unless read-only, `set<Name>(value)`, typed as C's synopsis says (Integer `int`, Floating point `double`, Boolean `boolean`, String `String`); test and clear go through `AstObject.test(String)` and `clear(String)`, as in jniast.
- Constants are `public static final` fields on the class whose C header defines them.
- Javadoc is drawn from the C prologue, with `@throws AstException` as jniast's.

Task 1 records this rule in the spec (a new paragraph under "Decisions already made", marked as the user's to confirm in the phase report), and adds the check: `src/test/resources/astjava-api.txt`, in the format of `jniast-api.txt`, lists every public and protected member of each public class jniast lacks, and `JniastApiTest` fails on a public class that is in neither file, on a member of such a class that is not listed, and on a listed member that does not exist.

### Where the code goes

- `NormMap`, `UnitNormMap`, `XphMap`, `ChebyMap`, `SplineMap`: one file each, registered in `ObjectRegistry` (class name, loader, `isA` chain); `NativeStream.parentOf` already names their parents.
- Simplification goes where each class's `MapMerge` is: the class's own `mapMerge` override, and the ChebyMap branch of `polymap.c`'s `MapMerge` in `PolyMap.java` (the branch `PolyMap.java:1015-1016` says is absent).
- `ChebyMap extends PolyMap`: its state (the bounds of each direction) and its `PolyTran`, `Equal`, `Copy` and `Dump` overrides; the per-input scaling PolyMap applies to a ChebyMap comes from `chebymap.c`, not from Rust's composition.
- C's `astMAKE_ISA(ChebyMap,Mapping)` names Mapping, not PolyMap, as the parent: Task 3's probe prints `astIsAPolyMap` of a ChebyMap and the `Class` and `IsA` lines of its dump, and Java's `isA` follows what C prints.

### Taken from C rather than Rust

1. **Constructors check their arguments as C's do**, with C's status and message (`AST__BADNI`, `AST__BDPAR` and the rest from each `astInit<Class>_`), not Rust's errors; a null array or Frame is a `NullPointerException` naming the argument, as phase 6 ruled for jniast arguments.
2. **Copy and share follow C**: NormMap copies its Frame at construction (`normmap.c` `astInitNormMap_`); each class's Copy and Dump follow its C file.
3. **Loaders follow C where C's result is usable** and raise `AST__LDERR` where C would store a null and fail later (H9).
4. **Attribute setters clear `IsSimple` where C's do** (SplineMap's `InvNiter`, `InvTol`, `OutUnit`, and PolyMap's inherited attributes on a ChebyMap).

### Gates and deferred lists

- Each Rust test file becomes a Java test class as before (`test_normmap.rs` → `NormMapTest`, `test_unitnormmap.rs` → `UnitNormMapTest`, `test_xphmap.rs` → `XphMapTest`, `test_chebymap.rs` → `ChebyMapTest`, `test_splinemap.rs` → `SplineMapTest`, `test_splinemap_c_api.rs` → `SplineMapCApiTest`); the `xphmap_oracle` and `spline_inverse_oracle` `cases.rs` files are converted to `src/test/resources/oracle/*.json` with `CasesToJson`.
- The tests of other Rust files that name these classes (survey: `test_equal.rs`, `test_numeric_rate.rs`, `test_poly_bad.rs`, `test_map_split_oracle.rs`, `test_object_id_oracle.rs`, `test_nan_protocol.rs`, `test_bulk_kernels.rs`, `test_constructor_checks.rs`, `test_attr_test_clear_oracle.rs`, `test_clear_on_set.rs`, `test_transform_oracle.rs`, `test_fitschan_wcs_write.rs` and others) are translated into the existing Java classes for those files, and the in-test skips that name these classes are removed (`AttrTestClearOracleTest`, `ClearOnSetTest`, `FitsChanWcsWriteTest` (`lsst2`), `PolyBadTest`, `NumericRateTest`, `EqualTest`, `TransformOracleTest` (`tnx-cheb`), `MapSplitOracleTest`, `ObjectIdOracleTest`, `RemoveRegionsOracleTest` (its two NormMap cases), `BulkKernelsTest`, `NanOutputsTest`).
- Each task removes from the deferred lists the entries whose only missing class is now present (`mvn test -Dast.writeDeferred=true`, then check that the diff removes only entries naming the task's classes); counts from the survey are given per task as the expected order of size, and a difference is explained in the task report.
- `rust-tests.txt` does not list every Rust test of these classes (survey section 5); each task's sweep finds the unlisted ones in its files.

---

### Task 1: The API rule, NormMap and UnitNormMap

**Files:**
- Create: `NormMap.java`, `UnitNormMap.java`, `src/test/resources/astjava-api.txt`, `src/test/resources/probes/normmap_probe.c` and its output
- Modify: `docs/superpowers/specs/2026-11-02-pure-java-ast-design.md` (the API rule), `JniastApiTest.java`, `ObjectRegistry.java`, and the Java tests named in Gates whose skips name NormMap or UnitNormMap
- Test: `NormMapTest` (`test_normmap.rs`, 13), `UnitNormMapTest` (`test_unitnormmap.rs`, 32), `NormMapProbeTest` (Review Focus 1 and 2), `JniastApiTest` (a public class in neither API file fails; a missing or extra member fails)

**Interfaces:**
- Produces: `public class NormMap extends Mapping`, `public class UnitNormMap extends Mapping`; `astjava-api.txt` and its check, which Tasks 3 and 4 extend.

- [ ] **Step 1: Write the probe** `normmap_probe.c` (Review Focus 1 and 2: each input printed with `%.17g`, forward and inverse; `astSimplify` of a NormMap of a plain Frame, of a NormMap between two other Mappings, and of a UnitNormMap next to a ShiftMap and a WinMap, as dumps; `testnormmap.c` and `testunitnormmap.c` cases), build it and commit source and output; for each UnitNormMap row, also build the probe with `-ffp-contract=off` and record which rows change.
- [ ] **Step 2: Write the failing tests** named under Files, and the API-file check.
- [ ] **Step 3: Run** `mvn test -Dtest='NormMap*Test,UnitNormMapTest,JniastApiTest'` — Expected: FAIL (classes missing).
- [ ] **Step 4: Implement** from `normmap.c` (`Transform`, `Equal`, `MapMerge`, `MapSplit`, `Rate`, `RemoveRegions`, `Dump`, loader) and `unitnormmap.c` (`Transform`, `Equal`, `MapMerge`, `Dump`, loader), with Rust's files as the guide; add the API rule to the spec and both classes to `astjava-api.txt`.
- [ ] **Step 5: Run** the Step 3 command, `mvn test -Dast.writeDeferred=true` and then `mvn -q test` — Expected: PASS; the list diff removes only NormMap and UnitNormMap entries (about 15 and 27 in each fixture list, 6 and 39 in `rust-tests.txt`).
- [ ] **Step 6: Commit** `Add NormMap and UnitNormMap`, and the list changes as `Run the NormMap and UnitNormMap fixtures`.

### Task 2: XphMap

**Files:**
- Create: `XphMap.java`, `src/test/resources/oracle/xphmap.json`
- Modify: `ObjectRegistry.java`
- Test: `XphMapTest` (`test_xphmap.rs`, 6, and the 8 `xphmap_oracle` cases), `NanProtocolTest` (its XphMap cases)

**Interfaces:**
- Produces: package-private `final class XphMap extends Mapping` with a package-private constructor taking `astInitXphMap_`'s `order` and `type` arguments, for Moc in phase 9c.

- [ ] **Step 1: Convert** `xphmap_oracle/cases.rs` with `CasesToJson`, and write the failing tests.
- [ ] **Step 2: Run** `mvn test -Dtest='XphMapTest,NanProtocolTest'` — Expected: FAIL.
- [ ] **Step 3: Implement** from `xphmap.c` (`Transform`, `Equal`, `MapMerge`, `Dump`, loader), with Rust `xphmap.rs` as the guide.
- [ ] **Step 4: Run** the Step 2 command, `mvn test -Dast.writeDeferred=true` and then `mvn -q test` — Expected: PASS; the list diff removes only XphMap entries (about 7 in each fixture list, 1 in `rust-tests.txt`).
- [ ] **Step 5: Commit** `Add XphMap`.

### Task 3: ChebyMap

**Files:**
- Create: `ChebyMap.java`, `src/test/resources/probes/chebymap_probe.c` and its output
- Modify: `PolyMap.java` (the ChebyMap branch of `MapMerge`, and whatever hooks `ChebyMap` needs, package-private), `ObjectRegistry.java`, `astjava-api.txt`, and the Java tests named in Gates whose skips name ChebyMap
- Test: `ChebyMapTest` (`test_chebymap.rs`, 39), `ChebyMapProbeTest` (Review Focus 3, `testchebymap.c`'s cases, and the `isA` question of Shared Design), `TransformOracleTest` (`tnx-cheb` inverse), `PolyBadTest`, `NumericRateTest`, `EqualTest` (2 ChebyMap cases)

**Interfaces:**
- Consumes: phase 5's `PolyMap` (`polyTran`, the iterative inverse, `IterInverse`, `NiterInverse`, `TolInverse`).
- Produces: `public class ChebyMap extends PolyMap`.

- [ ] **Step 1: Write the probe** `chebymap_probe.c` (Review Focus 3; `astChebyDomain` of each direction, of an inverted ChebyMap, and of one with no inverse coefficients; `astIsAPolyMap` and the dump of a ChebyMap; `astSimplify` of a ChebyMap with a PolyMap, a WinMap and its own inverse in series), build it and commit source and output.
- [ ] **Step 2: Write the failing tests** named under Files.
- [ ] **Step 3: Run** `mvn test -Dtest='ChebyMap*Test,TransformOracleTest,PolyBadTest,NumericRateTest,EqualTest'` — Expected: FAIL.
- [ ] **Step 4: Implement** from `chebymap.c` and the ChebyMap branch of `polymap.c` `MapMerge`, with Rust `chebymap.rs` as the guide; add the class to `astjava-api.txt`.
- [ ] **Step 5: Run** the Step 3 command, `mvn test -Dast.writeDeferred=true` and then `mvn -q test` — Expected: PASS; the list diff removes only ChebyMap entries (about 6 or 7 in each fixture list, 6 in `rust-tests.txt`).
- [ ] **Step 6: Commit** `Add ChebyMap`.

### Task 4: SplineMap

**Files:**
- Create: `SplineMap.java`, `src/test/resources/oracle/spline_inverse.json`, `src/test/resources/probes/splinemap_probe.c` and its output, `src/test/resources/splinemap/` (the `ast_tester/fixtures/programs/testsplinemap` data the C-API test reads, if it is not read in place)
- Modify: `ObjectRegistry.java`, `astjava-api.txt`, and the Java tests named in Gates whose skips name SplineMap
- Test: `SplineMapTest` (`test_splinemap.rs`, 21, and the unit test in `splinemap.rs`), `SplineMapCApiTest` (`test_splinemap_c_api.rs`, 7), `SplineMapProbeTest` (Review Focus 4, from the oracle and the probe), `AttrTestClearOracleTest`, `ClearOnSetTest`, `ConstructorChecksTest`, `FitsChanWcsWriteTest` (`lsst2`), the `lsst2.ast` rows of `framesets.txt` and `wcsconv.txt`

**Interfaces:**
- Produces: `public class SplineMap extends Mapping`.

- [ ] **Step 1: Write the probe** `splinemap_probe.c` (Review Focus 4: points outside the knots, a non-converging inverse with `OutUnit` set and unset, `InvTol` changed, `IsSimple` after each setter; `astSplineKnots` and `astSplineCoeffs` of each axis; `astSimplify` of a SplineMap with its inverse and with a WinMap; an inverted SplineMap's `Rate`), build it and commit source and output; convert `spline_inverse_oracle/cases.rs`.
- [ ] **Step 2: Write the failing tests** named under Files.
- [ ] **Step 3: Run** `mvn test -Dtest='SplineMap*Test,AttrTestClearOracleTest,ClearOnSetTest,ConstructorChecksTest,FitsChanWcsWriteTest'` — Expected: FAIL.
- [ ] **Step 4: Implement** from `splinemap.c` (`Transform` with C's `Dbvalu` and the Newton-Raphson inverse, `Rate`, `MapMerge`, `Equal`, the attributes, `astSplineKnots`, `astSplineCoeffs`, `Dump`, loader), with Rust `splinemap.rs` as the guide; Rust specialises `Dbvalu` per spline order, a speed-up that must give C's values exactly (c-library-quirks "SplineMap's `Dbvalu` loops to the spline order at run time"); add the class to `astjava-api.txt`.
- [ ] **Step 5: Run** the Step 3 command, `mvn test -Dast.writeDeferred=true` and then `mvn -q test` — Expected: PASS; the list diff removes only SplineMap entries (about 5 or 6 in each fixture list, `lsst2.ast` in `framesets.txt` and `wcsconv.txt`, 9 in `rust-tests.txt`).
- [ ] **Step 6: Commit** `Add SplineMap`, and the list changes as `Run the SplineMap fixtures`.

### Task 5: Sweep and report

**Files:**
- Modify: the deferred lists, the Javadoc deferral notes that remain (`PolyMap`, `NativeStream`, `ObjectRegistry`, the tests named in Gates), `docs/rust-c-differences.md`, `docs/c-library-bugs.md`
- Create: `docs/reports/2026-11-20-phase9-report.md`, `docs/reports/2026-11-20-phase9-rulings.md`

- [ ] **Step 1: Sweep:** `rg` the Rust `tests/` directory and the Java test sources for NormMap, UnitNormMap, XphMap, ChebyMap and SplineMap; each Rust test is translated or listed in `rust-tests.txt` with a reason, including the files the survey found listed nowhere (`test_chebymap.rs`, `test_splinemap.rs`, `test_splinemap_c_api.rs`, `test_normmap.rs`, `test_xphmap.rs`); `mvn test -Dast.writeDeferred=true` changes nothing.
- [ ] **Step 2: Write the report** in the layout of `docs/reports/2026-11-19-phase8-report.md`: what was ported, the API rule and the spec change for the user to confirm, the gates and their counts, the deferred-list changes, the C bugs found (in `docs/c-library-bugs.md`), the gaps, and what the next phase takes (9b: Table, FitsTable and FitsChan `-TAB`, with the KeyMap public-API question it raises); and the rulings file, citing commits by subject.
- [ ] **Step 3: Run** `mvn -q verify` and `mvn -q test -Djvm=/opt/homebrew/opt/openjdk@27/libexec/openjdk.jdk/Contents/Home/bin/java` — Expected: PASS.
- [ ] **Step 4: Commit** `Sweep the deferred lists after phase 9` and `Report phase 9`.
