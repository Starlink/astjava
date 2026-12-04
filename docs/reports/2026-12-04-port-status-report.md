# astjava: Port Status, December 2026

**Reviewed:** 2026-12-04 · **Tree:** `main` @ `b23d6bf` (phase 10 merged, then two dependency updates)
**C reference:** `reference/starlink-ast` at `51123135` (C master, 2026-11-30) · **Rust reference:** `reference/starlink-ast-rs` at `c767069a` (2026-12-02) · **jniast:** `reference/starjava` at `dd47cb4a`
**History:** the ten phase reports listed in [§2](#2-how-it-got-here); the Rust port's own review of the same week is [`2026-12-01-port-progress-report.md`](../../reference/starlink-ast-rs/docs/reports/2026-12-01-port-progress-report.md)

This is the first review of the whole Java port, modelled on the Rust port's progress reports.
It describes the code as it is on the review date; the phase reports hold the history.
Every figure was measured on the tree on the review date, on an Apple M1 Ultra running macOS with JDK 21.0.13.1 and Maven 3.10.2, and each table names the command or file behind it.
Code lines exclude blanks and comments; they were counted with the Rust port's [`count_code_lines.py`](../../reference/starlink-ast-rs/docs/reports/data/count_code_lines.py), which gives the same totals as `scc` on the Java sources, so they compare with the Rust report's figures.

---

## Contents

1. [Where the port stands](#1-where-the-port-stands)
2. [How it got here](#2-how-it-got-here)
3. [What the library covers](#3-what-the-library-covers)
4. [Validation against C](#4-validation-against-c)
5. [What is deferred, and why](#5-what-is-deferred-and-why)
6. [Hostile input](#6-hostile-input)
7. [Performance](#7-performance)
8. [Platforms, build and CI](#8-platforms-build-and-ci)
9. [Status against the design](#9-status-against-the-design)
10. [Open items and next steps](#10-open-items-and-next-steps)
11. [Risks](#11-risks)

---

## 1. Where the port stands

Every class of jniast's public API is ported except Plot and its graphics, XmlChan and its two XML helpers, and the trivial `AstPackage`, and the port also has five AST classes that jniast lacks.
Every C oracle passes for the classes Java has: all 518 rows of C's simplify table, all 194 rows of C's FITS conversion table, every section of the three C transform oracles, and the native corpus read, written and dumped in full, except two MocChan fixtures.
Apart from the 244 Rust tests not translated, the deferred lists hold only those two fixtures, on three lists, and 29 probe-row entries that differ because C's default build fuses a multiply and an add.
What remains is Plot and Plot3D, which the user has deferred to a later phase, the text channels that neither port has, and the classes outside jniast that the Rust port has and Java does not.

| Measure | Now | Command or file |
| --- | ---: | --- |
| Commits on `main` | 221 | `git rev-list --count main` |
| Main code | **85,423** code lines (129,784 lines) in 303 files | `git ls-files 'src/main/*.java'` through `count_code_lines.py`, and `wc -l` |
| of which ERFA, PAL, wcslib and cminpack | 11,962 code lines in 126 files | `src/main/java/uk/ac/starlink/ast/internal` |
| Public classes | 67: 63 of jniast's, 4 that jniast lacks | `JniastApiTest.IN_SCOPE`, `src/test/resources/astjava-api.txt` |
| Package-private source files in `uk.ac.starlink.ast` | 110 | its 177 files less the 67 public classes |
| Test code | **94,091** code lines (121,249 lines) in 420 files | `git ls-files 'src/test/*.java'` |
| Test resources | 287 files, 16 MB | `git ls-files src/test/resources`, `du -sh` |
| Tests | **5,363** in 390 classes: 0 failing, 0 erroring, 0 skipped | `target/surefire-reports/TEST-*.xml` after `mvn -q verify` on JDK 21 (§8) |
| jniast public types provided | 65 of 77 (63 of 75 top-level classes and both nested classes) | `src/test/resources/jniast-api.txt` against `src/main` |
| jniast members of those types | 768 of 775; the other 7 excluded with reasons | `jniast-api.txt`, `jniast-api-exclusions.txt` |
| Simplify rows byte-compared with C | 518 of 518 | `fixtures/simplify/cases.txt`, `SimplifyRegressionTest` |
| FITS conversion rows compared with C | 194 of 194 | `fixtures/wcsconv/cases.txt`, `WcsconvTest` |
| Transform-oracle sections compared with C | 2,265 of 2,265, in 1,152 fixtures | `fixtures/oracle/*.oracle`, `TransformOracleTest` |
| Native corpus round trip | 1,053 of 1,055 | `SerialisationCorpusTest`, `deferred/serialisation.txt` |
| C hardening cases (status and whole message list) | 237 of 261; the 24 others are classes Java lacks | `oracle/hardening.json`, `HardeningOracleTest` |
| C probes | 48, each with its build recipe for `tools/probes.sh` | `src/test/resources/probes/*.c` |
| Converted C probe tables | 115 | `src/test/resources/oracle/*.json` |
| Rust tests not translated | 244, each with a reason | `src/test/resources/deferred/rust-tests.txt` |
| Open C library bugs recorded | 34, and one note for upstream discussion | [`docs/c-library-bugs.md`](../c-library-bugs.md) |
| C and Rust differences recorded | 357 entries, 66 of them marked C quirk or C bug | [`docs/rust-c-differences.md`](../rust-c-differences.md) |
| `MODERN-JAVA` tags | 85 | `rg -c MODERN-JAVA src/main` |
| Runtime dependencies | none | the enforcer rule in `pom.xml` |

### Against the Rust port

The Rust port's `starlink-ast` crate is 131,276 code lines at `c767069a` (`count_code_lines.py crates/starlink-ast/src`).
Of those, 19,533 are in modules Java has no counterpart for:

| Rust module | Code lines |
| --- | ---: |
| `plot/` | 8,907 |
| `regions/moc.rs` | 3,288 |
| `plot3d/` | 3,200 |
| `grf/` (the logging and SVG backends, camera and scene) | 2,065 |
| `table/` | 999 |
| `fitstable/` | 814 |
| `channel/mocchan.rs` | 260 |
| **Total** | **19,533** |

The other 111,743 lines cover what Java has in 85,423, a ratio of 0.76.
The comparison is rough: the Rust count includes its vectorised kernels and its separate attribute-string layer (`attributes/`, 4,143 lines), where Java handles attribute strings in each class and has scalar loops only.

The supporting libraries, ported from the Rust port:

| Package | Files | Code lines | What |
| --- | ---: | ---: | --- |
| `internal.erfa` | 79 | 6,885 | The ERFA routines SkyFrame, SlaMap, TimeFrame and TimeMap reach |
| `internal.wcslib` | 12 | 3,575 | Every wcslib projection and TPN |
| `internal.pal` | 27 | 814 | The PAL routines AST calls |
| `internal.cminpack` | 8 | 688 | The Levenberg-Marquardt solver PolyMap's `polyTran` uses, ported from C |

Each is checked against values captured from C: `PalGoldenTest` reads `src/test/resources/golden/erfa_pal_roots.tsv` and `WcslibGoldenTest` reads `golden/projections.tsv`, both copied from the Rust port, whose capture scripts recompute every output from C.

---

## 2. How it got here

The design was written on 2 November and the work ran in ten phases, each with a plan, a report and a rulings file in this directory.

| Phase | Date | Work | Tests at the end |
| --- | --- | --- | ---: |
| [1](2026-11-13-phase1-report.md) | 12 Nov | The core: 28 jniast classes, Channel, FitsChan reading of FITS-WCS and native, ERFA, PAL, wcslib, cminpack | 2,284 |
| [2](2026-11-13-phase2-report.md) | 13 Nov | The simplifier, with C's per-class `MapMerge` | 2,467 |
| [3](2026-11-16-phase3-report.md) | 15–16 Nov | FitsChan writing, and every FITS encoding but FITS-CLASS | 2,829 |
| [4](2026-11-16-phase4-report.md) | 16 Nov | SpecMap, SpecFrame, DSBSpecFrame, FluxFrame, SpecFluxFrame; FITS-CLASS | 3,229 |
| [5](2026-11-17-phase5-report.md) | 17 Nov | LutMap, MathMap, TranMap, RateMap, GrismMap, PcdMap, SwitchMap, IntraMap, DssMap; `astEqual` | 3,796 |
| [6](2026-11-18-phase6-report.md) | 18 Nov | Resampling and rebinning | 3,845 |
| [7](2026-11-19-phase7-report.md) | 18–19 Nov | Region and its nine shapes | 4,540 |
| [8](2026-11-19-phase8-report.md) | 19 Nov | SelectorMap, AstroCoords, Stc and its four subclasses; `astRemoveRegions` | 4,649 |
| [9](2026-11-20-phase9-report.md) | 20 Nov | NormMap, UnitNormMap, ChebyMap, SplineMap and XphMap, which jniast lacks | 4,913 |
| [10](2026-12-03-phase10-report.md) | 3 Dec | The sync to C `51123135` and Rust `c767069a`; hostile-input limits; fuzz tests | 5,361 |

The tree now runs 5,363 tests, two more than phase 10's report gives.

---

## 3. What the library covers

### jniast's public API

`src/test/resources/jniast-api.txt` lists jniast's 77 public types and their 1,109 public and protected members; `JniastApiTest` fails on a public class that is in neither that file nor `astjava-api.txt`, on a public member of a ported class that jniast lacks and `jniast-api-additions.txt` does not list, and on a listed member that is missing.

| | Types | Members | Classes |
| --- | ---: | ---: | --- |
| Ported | 65 | 775 (768 present, 7 excluded) | The 63 classes of `JniastApiTest.IN_SCOPE`, and `Mapping.Interpolator` and `Mapping.Spreader` |
| Not ported | 12 | 334 | `Plot` (119 members), `Grf` (23), the six classes of `grf` (169: `DefaultGrf`, `DefaultGrfContainer`, `DefaultGrfFontManager`, `DefaultGrfMarker`, `DefaultGrfState`, `GrfEscape`), `XmlChan` (12), `xml.XAstReader` and `xml.XAstWriter` (9), `AstPackage` (2) |

The seven exclusions (`jniast-api-exclusions.txt`) are the JNI wrapper's own: the C pointer, four finalizers, `getAstConstantI`, and the implicit `DssMap()` constructor that made a wrapper with no C object.
The 28 additions (`jniast-api-additions.txt`) are 26 status codes and 2 projection codes of the pinned C library that jniast predates.
No jniast method of a ported class throws `UnsupportedOperationException` for want of code; the only such throws left are seven sites in five FitsChan helper classes, where C would describe an axis with a `-TAB` table and Java would need FitsTable.

### AST classes that jniast lacks

`ChebyMap`, `NormMap`, `SplineMap` and `UnitNormMap` are public, with the API jniast's generator would make from the C prologues (`astjava-api.txt`, 21 members), and `XphMap` is package-private, as its C constructor is protected.

### Against C and the Rust port

| C class or module | C | Rust | Java |
| --- | --- | --- | --- |
| Every class of jniast but Plot and XmlChan | yes | yes | yes |
| NormMap, UnitNormMap, ChebyMap, SplineMap, XphMap | yes | yes | yes |
| Plot | yes | yes | no |
| Plot3D | yes | yes | no |
| Grf backends | PGPLOT, PLplot, logging, null | logging and SVG | none; jniast's `Grf` interface absent |
| Moc, MocChan | yes | yes | no |
| Table, FitsTable | yes | yes | no |
| XmlChan | yes | no | no |
| YamlChan | yes | no | no |
| StcsChan | yes | no | no |

The C list is `reference/starlink-ast/src/*.c` without the Fortran wrappers and support files; the Rust list is `reference/starlink-ast-rs/crates/starlink-ast/src`.
The Rust port reached Plot and Plot3D in November; it has no XmlChan, YamlChan or StcsChan, so those would be ported from C.

---

## 4. Validation against C

Expected values come from C only: the oracle files and fixtures of `reference/starlink-ast/ast_tester/fixtures`, read directly from the pinned submodule, and the output of C probe programs.
No test reads a value computed by the Rust port.

### The C oracles

| Oracle | What is compared | Size | Test | Deferred |
| --- | --- | ---: | --- | ---: |
| `simplify/cases.txt` | C's simplified dump, numbers to 4 ULP, `IsSimp` records included, and `astEqual` | 518 rows | `SimplifyRegressionTest` | 0 |
| `wcsconv/cases.txt` | C's FITS cards or native text for each input and encoding | 194 rows | `WcsconvTest` | 0 |
| `oracle/headers.oracle` | Forward and inverse transforms of 139 FITS headers | 277 sections | `TransformOracleTest` | 0 |
| `oracle/framesets.oracle` | The same for 178 FrameSet dumps | 353 sections | `TransformOracleTest` | 0 |
| `oracle/simplify_fixtures.oracle` | The same for 835 Mapping dumps | 1,635 sections | `TransformOracleTest` | 0 |
| Native corpus (`simplify/*.map` and `*.simp`, `wcsconv/framesets`, `serialisation`, `programs`) | Read and write back, numbers to 4 ULP | 1,055 fixtures | `SerialisationCorpusTest` | 2 |
| The same corpus, `Full = 1` | Hash of C's full dump | 1,057 fixtures | `FixtureFullDumpOracleTest` | 2 |
| The same corpus, read warnings | C's status and warnings for each read | every fixture; 117 with a C warning or error | `FixtureReadWarningsOracleTest` | 2 |
| `wcsconv/inputs/lsst.ast` | The Rubin LSST FrameSet, both directions | 10 positions | `LsstOracleTest` | 0 |
| `oracle/hardening.json` | C's status and whole message list for every corrupt dump of five C test programs | 261 cases | `HardeningOracleTest` | 24 by class |

The transform oracles' tolerances are those their headers state, with C's per-fixture `transform_oracle_overrides.txt`.
The six deferred fixtures are the same two MocChan dumps on three lists.

### C probes

`src/test/resources/probes` holds 48 C programs, each linked against the pinned C library, and their 51 committed outputs; each program carries its build recipe at its end, and `tools/probes.sh build <commit> <dir>` then `tools/probes.sh run <dir> --all` and `tools/probes.sh diff` rebuild the four C builds (unoptimised, default, `-ffp-contract=off`, sanitisers) and check that every output reproduces.
The probes were not rerun for this review; the phase 10 report records the last full run, at `51123135`.
`ProbeScriptTest` checks the recipes.
Beside them, 115 tables in `src/test/resources/oracle` are the Rust port's committed C probe outputs (`tests/*_oracle/cases.rs`), converted to JSON by `testsupport.CasesToJson`.

### C test programs

`reference/starlink-ast/ast_tester` has 82 files named `test*.c`, one of them a helper.
Java test sources name 49 of the other 81 as the C test they, or the Rust test they translate, follow (`rg -o 'test[a-z0-9_]+\.c' src/test/java`); 11 classes named `*CTest` translate a C program directly.

| C test programs | Count | Java |
| --- | ---: | --- |
| Named by a Java test class | 49 | Translated, some in part: `testfields.c` (5 of 26 checks), `testloaderhardening.c` (81 of 109 dumps) and `testcast.c` (23 of 27) leave out the Plot, Plot3D and Moc parts, and `testcorruptinput.c` its Table, Plot3D and text-channel parts (phase 10 report) |
| Covered through a Rust test that does not name them | 3 | `testaxis.c` and `testunitnorm.c` (`FrameTest`, `UnitsTest`), `testissimp.c` (`ClearOnSetTest`) |
| Plot, Plot3D, Grf and the grid | 13 | `testplot3d.c`, `testplot3dattr.c`, `testplot3dlog.c`, `testplotattr.c`, `testplotclip.c`, `testplotcopy.c`, `testplotter.c`, `testgrid.c`, `testgridgap.c`, `testgridgeom.c`, `testgrflog.c`, `testgrf3dlog.c`, `test_bbox_values.c`: wait for the Plot phase |
| Moc and MocChan | 3 | `testmoc.c`, `testmoccds.c`, `testmocchan.c` |
| Table and FitsTable | 2 | `testtable.c`, `testfitstable.c` |
| Text channels | 4 | `testxmlchan.c`, `testyamlchan.c`, `teststcschan.c`, and `teststc.c`, which reads STC through XmlChan |
| C's object, error and thread model | 4 | `testerror.c`, `testimmutable.c`, `testobjectkeymap.c`, `testthreads.c`; Java's errors are exceptions and its objects are not shared between threads |
| Other | 3 | `testrebinseq.c` (`astRebinSeq` is not in jniast), `testhuge.c` (needs `astOutline` and Moc), `testpointset.c` (PointSet is not public in jniast, and the Rust tests that follow it test Rust-only API) |

Of C's three regression harnesses, the simplify harness and `wcsconverter.c` run in Java as `SimplifyRegressionTest` and `WcsconvTest`; the plot and grid harness waits for Plot.

### Translated Rust tests

The Rust port's tests for each class Java has are translated to JUnit as the class is ported.
`src/test/resources/deferred/rust-tests.txt` lists the 244 test functions, in 68 Rust test files, that are not translated, each with its reason:

| Reason | Entries |
| --- | ---: |
| Rust-only API (Points, PointSet, `AnyObject`, call counts, Rust's own exclusion lists and the like) | 80 |
| Moc or MocChan | 55 |
| Hardware SIMD, which Java 8 cannot express | 47 |
| A C method jniast lacks: `astRebinSeq` (14), `astGetRegionDisc` (7), `astCirclePars` (4), `astConvex` (3), `astOutline` (3), `astQuadApprox` (2), `astShowFits`, `astGetRegionMesh`, `astEllipsePars`, `astDownsize` | 37 |
| Plot or Plot3D, among them `RegTrace` and `RegSplit` and `astFields`, `astAbbrev` and `astCentre` | 17 |
| FitsTable | 5 |
| Table | 2 |
| No C value (points on a boundary whose membership the last bit of `sin` and `cos` decides) | 1 |
| **Total** | **244** |

The test files of Plot, Plot3D and the Grf backends, which wait for their phase, are not listed, and no test checks the list against the Rust tree (§10).

### Tolerances beyond C's own

The oracle files' tolerances and the 4-ULP number comparison of the C and Rust dump tests apply throughout.
Beyond them:

- the 29 entries of `deferred/oracle-rows.txt`, rows of the ChebyMap (17), SplineMap (7) and NormMap (5) probes that C's default build computes with a fused multiply-add, each compared with C's `-ffp-contract=off` build instead;
- the LSST inverse, which runs PolyMap's iterative inverse and is compared within the Rust port's bound of 4.5e-10 pixel, since a last-bit difference in Java's `Math` moves where the iteration stops (`LsstOracleTest`);
- the 111 resampling kernel cases whose kernels call `sin`, `cos` or `exp`, compared within a bound worked out for each output pixel (phase 6);
- two values compared to a relative 1e-14 derived in each test (`FrameInfinityTest`, `AttrStringsOracleTest`);
- C probe text from Regions, compared whatever the sign of a NaN, which x86-64 sets and AArch64 clears (`RegionProbeText.checkText`).

---

## 5. What is deferred, and why

Each list in `src/test/resources/deferred` is read by a gate that fails if a listed item starts matching C, so a list cannot keep an entry that no longer applies.

| List | Gate | Entries | Reasons |
| --- | --- | ---: | --- |
| `framesets.txt` | `TransformOracleTest` | 0 | |
| `headers.txt` | `TransformOracleTest` | 0 | |
| `simplify.txt` | `TransformOracleTest` | 0 | |
| `simplify-cases.txt` | `SimplifyRegressionTest` | 0 | |
| `wcsconv.txt` | `WcsconvTest` | 0 | |
| `full-dumps.txt` | `FixtureFullDumpOracleTest` | 2 | needs MocChan (`programs/testmocchan/backcompat_json.ast`, `backcompat_string.ast`) |
| `read-warnings.txt` | `FixtureReadWarningsOracleTest` | 2 | needs MocChan (the same two) |
| `serialisation.txt` | `SerialisationCorpusTest` | 2 | needs MocChan (the same two) |
| `oracle-rows.txt` | the ChebyMap, SplineMap and NormMap probe tests, and `TransformOracleTest`'s gates | 29 | fused multiply-add in C's default build (above); none is a row of the transform oracles |
| `rust-tests.txt` | none | 244 | grouped in §4 |

Outside the lists, `HardeningOracleTest` leaves out 24 of its 261 cases by class (Table 3, FitsTable 1, Plot 7, Plot3D 7, Moc 6), and `FitsWriteCTest.twoAxesThatDependOnOnePixelAxis` expects `needs FitsTable` where C writes nothing.
`DeferredTest.noPinMoveReasonsRemain` fails if any list or test source still holds a reason left by a pin move.

---

## 6. Hostile input

The goal, set in phase 10's design, is the Rust port's: no file or string handed to the library may make it throw anything but an `AstException`, allocate memory or take time out of proportion to the input, or recurse without bound.

### Limits

| Limit | Value | Where | Origin |
| --- | ---: | --- | --- |
| `MAX_NATIVE_NESTING` | 130 | `NativeStream` | Rust port only, with its code and message |
| `MAX_EXPRESSION_NESTING` | 100 | `MathMapParser` | Rust port only |
| `MAX_UNIT_NESTING` | 100 | `UnitsParser` | Rust port only |
| `MXLOADEL` | 9,999,999 | `NativeNode`, checked at six sites | Rust port only |
| `MXAXES` | 65,536 | `Mapping` | C (`AST__MXAXES`) |
| `MXLOADVAL` | 9,999,999 | `PointSet` | C |
| `MXLOADCON` | 99,999 | `PermMap` | C |

C's full-MatrixMap limit and the Format width checks are mirrored too; each port-only limit has its entry in `docs/rust-c-differences.md`.
`NestingLimitsTest` and `SizeLimitsTest` check them.

### Fuzzing

`src/test/resources/fuzz` holds 33 regression inputs (24 for `fitschan_read_write`, 9 for `native_read`), 4 open inputs, and the Rust port's two token dictionaries.
`FuzzRegressionTest` replays each regression within 10 s; `FuzzDriverTest` runs a seeded driver translated from the Rust port's `fuzz_entry` (2,000 inputs per target in the suite, slowest input 43 ms on this run); `OpenFindingsTest` checks each open input still has its entry in `docs/c-library-bugs.md`, and with `-Dast.fuzz.open=true` that it is still slow.
Long runs in phase 10 covered 830,000 `native_read` and 430,000 `fitschan_read_write` inputs.

### Open findings

Six inputs are slow, need gigabytes or overflow the stack in C, the Rust port and Java alike, and are recorded as C bugs rather than given a Java-only limit: a FITS write that takes about eight times as long per WCSAXES axis, a PolyMap `NiterInverse` with no upper limit, a spectral FITS write of some tens of axes, a CD keyword whose last index sets the matrix size, a long chain of FrameSet nodes, and a few kilobytes of large LutMaps that need gigabytes.

### C library bugs

[`docs/c-library-bugs.md`](../c-library-bugs.md) has 34 open entries, each with what C does, what Java does and a reproducer in [`docs/c-library-bugs/`](../c-library-bugs/) rerun against the sanitiser build of `51123135`:

| Area | Entries |
| --- | ---: |
| Resampling and rebinning (conversions of NaN or out-of-range values to integer types, `int` overflow) | 4 |
| Regions (grids, overlaps, Polygons near 1e308 or at infinity, an Ellipse with a NaN axis, `AST__INTER` at infinity) | 8 |
| Mappings and simplification (SelectorMap, SwitchMap, UnitNormMap, ChebyMap, CmpMap, PolyMap's `NiterInverse`) | 8 |
| FITS reading and writing (`-TAB`, a ChebyMap written as SIP, `FitsDigits`, QV cards, slow writes, the CD matrix) | 7 |
| Native reading and writing (IsA, End and Begin items holding an Object, a WcsMap's parameters, `inf` written but refused, LutMap trees) | 5 |
| Frames and FrameSets (a Top that is not a number on a SpecFrame or TimeFrame, a long chain of FrameSet nodes) | 2 |

It also holds a note for upstream, not a bug, asking whether Regions with infinite bounds are what users expect, which lists where C and the Rust port disagree and two Rust-port bugs found while comparing them.
None of the entries links an upstream issue, and the note has not been posted.

---

## 7. Performance

The transform timings are in [`2026-12-04-transform-performance.md`](2026-12-04-transform-performance.md), written beside this review: the Rust port's `ast-bench` cases (94 case-directions of its `bench` set), timed for C, Rust and Java on this machine.
As geometric means of Java's time over the other engine's:

| Points per call | Java / C | Java / Rust |
| ---: | ---: | ---: |
| 1 | 0.34 | 2.30 |
| 10 | 0.45 | 2.07 |
| 100 | 0.75 | 1.90 |
| 100,000 | 1.45 | 1.82 |
| 1,000,000 | 1.40 | 1.79 |

For a few points per call Java beats C, whose fixed cost of about 540 ns per call dominates; for many points Java takes about 1.4 times C's time per point and 1.8 times Rust's.
The Rubin LSST FrameSet, the case the Rust port treats as its condition for adoption, takes 0.57 of C's time forward at a million points.
About 120 ns of Java's 165 ns for a one-point call is HotSpot's slow path for `new double[nout][npoint]` with sizes that are not constants, rather than the transform; allocating the rows one at a time costs 10 ns.
The opportunities that report names are in §10.

---

## 8. Platforms, build and CI

| Item | State | Where |
| --- | --- | --- |
| Language and API level | Java 8 (`maven.compiler.release` 8); no `var`, records, `List.of` or `Math.fma` | `pom.xml` |
| Build JDK | 21 to 26, enforced; JDK 27's formatter fails | `pom.xml` enforcer, `[21,27)` |
| Static analysis | `javac -Xlint:all -Xdoclint -Werror`, Error Prone 2.53.0, Checkstyle 14.4.0, PMD 7.30.0, Spotless 3.12.0 with palantir-java-format 2.103.0 | `pom.xml`, `config/` |
| Test dependencies | JUnit 5.14.5 (JUnit 6 needs Java 17), Jackson 2.23.0 | `pom.xml` |
| Test JVM heap | 2 GB, for the replay that writes back three Frames of 65,536 axes; skipped on Java 8 | `pom.xml` `argLine` |
| CI | `build`: `mvn -B verify` on JDK 21; `runtime`: built with JDK 21, tests run on Java 8 and Java 25; all on x86-64 Linux | [`.github/workflows/ci.yml`](../../.github/workflows/ci.yml) |
| Hooks | prek: whitespace, YAML, XML, JSON, TOML, codespell (British spelling in Markdown, YAML and XML), one sentence per line, format and lint Java | `.pre-commit-config.yaml`, [`.github/workflows/pre-commit.yaml`](../../.github/workflows/pre-commit.yaml) |

**This review's run.**
`mvn -q verify` on JDK 21.0.13.1, with `target/surefire-reports` cleared first, compiled and linted cleanly and ran 5,363 tests with 0 failures, 0 errors and 0 skipped; the test classes report 39 s in all.
The run then stopped at the Spotless check on `tools/bench/JavaBench.java`, the untracked benchmark driver being written on this branch for the performance report, not on any committed file.

**CI on `main`.**
At `b23d6bf` the `build` job ran 5,363 tests with none failing, and the Java 8 job 5,363 with one skipped, the 65,536-axis replay; the Java 25 job failed before compiling, when Maven Central refused to serve `maven-enforcer-plugin` 3.7.0 (HTTP 429).
At `508212e`, the commit before, all three jobs passed.
The pre-commit workflow fails on every push to `main` at the `no-commit-to-branch` hook, which exists to stop commits on `main` and so always fails on its merge commits; every other hook passes.

**Platform differences.**
Java's `Math` is not C's libm, and CI's x86-64 and this machine's AArch64 differ in the last bit of some elementary functions and in the sign of a NaN; tests that depend on either derive their bounds or ignore the sign, as §4 lists.

---

## 9. Status against the design

The design is [`2026-11-02-pure-java-ast-design.md`](../superpowers/specs/2026-11-02-pure-java-ast-design.md).

### Goals

| Goal | Status |
| --- | --- |
| A pure-Java AST whose classes and public signatures match jniast | Met for 63 of jniast's 75 classes, checked mechanically by `JniastApiTest`; Plot, Grf and its implementations, XmlChan and its readers, and `AstPackage` remain |
| Behaviour that matches C at the pin the Rust port pins | Met for every class Java has, on every oracle above; where the Rust port deliberately departs from C (FITS: lenient on read, compliant on write; a NaN input is bad) Java follows the Rust port, and each such case is in `docs/rust-c-differences.md` |
| Classes in AST but not jniast, with the API jniast's generator would give | Five ported (NormMap, UnitNormMap, ChebyMap, SplineMap, XphMap); Moc, MocChan, Table, FitsTable, Plot3D, YamlChan and StcsChan remain |
| First-phase success criteria | All met in phase 1, and now hold for every class |

### Constraints

| Constraint | Status |
| --- | --- |
| Pure Java, no runtime dependencies | Held; the enforcer rule fails the build otherwise |
| Java 8 language and APIs | Held; compiled with `--release 8`, tests run on Java 8 in CI; 85 `MODERN-JAVA` tags mark what a later Java would simplify |
| LGPL-3.0-or-later, no jniast GPL code copied | Held |
| Maven and JUnit 5 | Held |
| `mvn test` runs without the C library or the Rust toolchain | Held; the tests need only the `reference/starlink-ast` submodule's fixtures |
| No locks, no object shared between threads | Held; PMD's multithreading and mutable-static-state rules guard it |
| Expected values from C only | Held |

### The design's later phases

| Item | Status | Phase |
| --- | --- | --- |
| 1 Simplification | Done | 2 |
| 2 FitsChan writing and the other encodings | Done | 3 |
| 3 Spectral and flux frames | Done | 4 |
| 4 The remaining jniast Mappings, and KeyMap | Done | 5 (KeyMap in 1) |
| 5 Resampling and rebinning | Done | 6 |
| 6 Regions and STC | Done | 7, 8 |
| 7 Plot, behind jniast's `Grf` | **Not started**; deferred by the user to a later phase | |
| 8 YamlChan and XmlChan | Not started; neither has a Rust port | |
| 9 AST classes not in jniast | Partly: five Mappings done | 9 |

The design says that Firefly's needs are mostly met by items 1 and 2, which are done, and that SPLAT and astgui can switch once items 1 to 7 are done, so Plot is what they wait for.

---

## 10. Open items and next steps

### 1. Plot and Plot3D

The user deferred Plot and Plot3D to a later phase, and phase 10 covered only what Java already had.
The scale:

- jniast's `Plot` (119 members), the `Grf` interface (23) and its `grf` implementations (169), the last of which are GPL in jniast and so must be written afresh or relicensed by their authors (design, later phase 7);
- the Rust port's `plot/`, `plot3d/` and `grf/`, 14,172 code lines;
- C's 24 grid cases and 146 grid-geometry rows of `fixtures/plot`, the `fixtures/plot3d` cases, and the 13 C test programs of §4;
- what waits for it here: C fix row 6.17 (`astFields`, `astAbbrev`, `astCentre`) with the 21 other checks of `testfields.c`, 17 entries of `rust-tests.txt`, and 14 cases of the hardening table.

### 2. The other absent classes

- **XmlChan** is in jniast, with `xml.XAstReader` and `xml.XAstWriter`, and has no Rust port, so it would be the first AST class ported with only C to follow.
- **YamlChan**, which Firefly wants for Roman's ASDF and GWCS, and **StcsChan** are not in jniast and have no Rust port either.
- **Moc, MocChan, Table and FitsTable** are not in jniast and have a Rust port; they account for 62 entries of `rust-tests.txt`, all the deferred fixtures, 10 hardening cases and the `-TAB` paths in FitsChan that throw `UnsupportedOperationException`.
- **`AstPackage`** is two members of jniast whose `isAvailable()` reports whether the JNI library loaded.

### 3. The user's decisions of phase 10

These are recorded in the [phase 10 report](2026-12-03-phase10-report.md) and stand:

- **Infinite Regions, option A.**
  Box, Circle and Ellipse constructors accept an infinite coordinate, as C does, and every `AST__INTER` that reaches is recorded; a Polygon accepts a vertex at infinity.
  A NaN coordinate stays refused, as in the Rust port, which takes a NaN input to be bad.
  Mapping, masking through a Mapping and the overlap of two such Regions give `AST__NODEF` or `AST__INTER` where C goes on with infinities; in phase 10's sweep of 336 calls, C gives `AST__INTER` in 47 and Java in 93, which only changing that rule for every Mapping would remove.
- **The 2 GB test heap**, kept, with the one 65,536-axis replay skipped on Java 8, where it needs more than the heap leaves the parallel collector.

### 4. Upstream

- The 34 open entries of `docs/c-library-bugs.md` and the note on infinite Region bounds are candidates for Starlink/ast issues or pull requests; none has been filed from here.
- The note names two Rust-port bugs (a `CmpRegion` that panics and an overlap that overflows the stack, both with an infinite Region), and `docs/rust-c-differences.md` records 357 places where the Rust port and C differ, for the Rust port to act on.

### 5. Testing

- **A differential fuzzer** that runs Java against the C build, which earlier phases' final reviews ran in throwaway code, was deferred by phase 10's design to a later phase.
- **`rust-tests.txt` has no checker**: nothing fails when a Rust test appears that is neither translated nor listed, so it is kept by hand at each sync.
- **The CI jobs** run on x86-64 Linux only; a macOS AArch64 job would run the platform the probes and golden values were captured on.

### 6. Performance

From the [performance report](2026-12-04-transform-performance.md), each changing no result; [`docs/issues/transform-performance.md`](../issues/transform-performance.md) tracks them, with overloads that transform into arrays the caller supplies, as C's `astTranN`, `astTranP` and `astTran2` do:

- A one-point call spends about 120 ns in one `new double[nout][npoint]` with sizes that are not constants, which HotSpot makes through a slow runtime call; allocating the rows one at a time costs 10 ns, and the library has 85 such allocations, CmpMap's among them, so replacing them is most of the gap to Rust at small N.
- A FrameSet builds its base-to-current Mapping on every transform call, copying each Mapping on the path.
- The cheap linear Mappings (UnitMap, PermMap, ShiftMap, WinMap, ZoomMap, a CmpMap in series) cost about 1 ns per point more than in C and Rust, which shows only where they dominate a pipeline.

### 7. Documentation

- `README.md`'s Status section still says the first phase is in progress.
- `CLAUDE.md` still names the phase 1 plan as the current work.

---

## 11. Risks

**1 → Plot is the gate for SPLAT and astgui.**
Every other class they use is ported, and Plot is the largest single piece left, with GPL `DefaultGrf` code that cannot be copied.

**2 → Java's `Math` is not C's libm.**
Last-bit differences between Java's elementary functions and C's, and between runtimes and platforms, are handled case by case with derived bounds (§4); a future oracle row on a singularity or projection edge can flip between BAD and finite on one platform only.
CI runs x86-64 and the captures are AArch64, so the two are compared at every push.

**3 → Hostile input that C and the Rust port share.**
The six open findings are slow or large in all three implementations; Java follows the others rather than inventing limits, so it stays exposed to them until C fixes them.

**4 → Public input can reach `AST__INTER`.**
By the infinite-Region decision, calls on Regions with an infinite coordinate give `AST__INTER` in about twice as many cases as C does; this is recorded, but a caller sees an internal error for what is input.

**5 → Memory in proportion to axes, not text.**
The native writer builds an Object's whole description before the text, about 25 items per axis, as the Rust port does; the 65,536-axis replay needs about 1.15 GB under Java 8's collector, where C peaks at 470 MB, which is why the test heap is 2 GB.

**6 → The pins move.**
C master and the Rust port move on; each sync follows the Rust port's pin and its quirks file, as phase 10 did, and the deferred lists and `DeferredTest` keep a pin move from leaving silent gaps.
