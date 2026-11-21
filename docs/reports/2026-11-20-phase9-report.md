# Pure-Java AST: phase 9 report

## Summary

Phase 9 ported the Mappings that C has and jniast lacks on 20 November 2026, following the plan [`2026-11-20-pure-java-ast-phase9-mappings.md`](../superpowers/plans/2026-11-20-pure-java-ast-phase9-mappings.md); it is the first part of the spec's "Later phases" item 9, AST classes that are not in jniast.
`NormMap`, `UnitNormMap`, `ChebyMap` and `SplineMap` (public) and `XphMap` (package-private, as C's constructor is protected) now construct, transform, compare, simplify, dump and load as C's do; `ChebyMap extends PolyMap`, as C's structure does and as the user confirmed at plan review.
Their public members are those the API rule gives, which jniast's generator would make from the C prologues; the rule is now in the spec as a settled decision, since the user approved it at plan review, and `src/test/resources/astjava-api.txt` with its check in `JniastApiTest` holds every public class of the package to it.
Every fixture of C's corpora that holds one of these classes now reads, writes and simplifies as C's does, `lsst2.ast` included, and no deferred list names one of them; of the Rust port's tests naming these classes, all are translated except three meta-tests of the Rust port's own files.
Four new C probes (one also built against the hardening PR's library) and three converted oracle files give the expected values.
The work found 7 defects in the C library that are still present at the tip of the upstream pull request that hardens it, all now in `docs/c-library-bugs.md` with a reproducer.
Against the plan commit `1ff5584` the work adds 3,252 lines of main code and 8,685 lines of tests, and removes 70 and 470; `mvn verify` passes with 4,913 tests on JDK 21 (4,649 at the end of phase 8), and the tests pass on the JDK 27 runtime.

## What was ported

| Task | What | Main lines | Test lines |
| --- | --- | ---: | ---: |
| 1 | The API rule (spec, `astjava-api.txt`, `JniastApiTest`); `NormMap` (normmap.c: Transform, Equal, MapMerge, MapSplit, Rate, RemoveRegions, Copy, Dump and load) and `UnitNormMap` (unitnormmap.c: Transform, Equal, MapMerge, Copy, Dump and load) | 786 | 2,616 |
| 2 | `XphMap` (xphmap.c: every HPX variant of Transform, Equal, IsLinear, MapMerge, Dump and load) | 514 | 806 |
| 3 | `ChebyMap` (chebymap.c: the constructor, `chebyDomain`, PolyPowers, PolyTran's fit, Equal, Copy, Dump and load) and the ChebyMap branch of polymap.c's MapMerge | 704 | 2,616 |
| 4 | `SplineMap` (splinemap.c: the constructor, the attributes, `Db2val`, `Dbvalu` and `Dintrv`, the iterative inverse, Rate, Equal, MapMerge, Copy, Dump and load) and the shared `Mapping.cancelWithOppositeNeighbour` | 1,327 | 2,616 |
| 5 | Three fixes carried over from the reviews, the sweep and this report | 14 | 125 |

Lines are those each task's commits add, the fix commits included; Task 5's fixes are fixup commits of `Add SplineMap` and `Add ChebyMap`.
The test lines include the probe sources and outputs and the converted oracle files.
Each task was done by one implementer subagent, reviewed by a second, and verified in the controlling session before it was recorded.
The reviews found no Critical problem and six Important ones, each fixed in one round: the NormMap and UnitNormMap loader refusals unrecorded and overstating what C does (Task 1); an XphMap Javadoc that said off-grid positions are refused where C's truncation accepts them (Task 2); `chebyDomain` of an inverted ChebyMap with different numbers of inputs and outputs, where C reads beyond its arrays, and the SIP writer taking a ChebyMap as a polynomial of powers (Task 3); a claim that the pinned C gives bad outside the range a SplineMap covers, where it combines bad values arithmetically, and a SplineMap merge that broke the project's Invert-restore convention (Task 4).
The second reviews raised three minor points, fixed in Task 5: a SplineMap whose covered range along X has zero width gave infinite and NaN rates, two entries labelled the same C defect differently, and a C result the SIP entry stated was not in committed code.
The review of the whole branch found one Important problem, that simplifying a CmpMap left a cancelled PolyMap, ChebyMap or SplineMap the caller holds with the merge list's Invert value, so that it transformed the other way, and six minor ones; that problem, five of the minor ones and the two minor findings of Task 5's review are fixed in a final pass of fixup commits, and the sixth, which predates phase 9, is listed under Future work.
The tasks were committed between 15:18 (Add NormMap and UnitNormMap) and 17:54 on 20 November, after the plan at 12:55.

New main classes: `NormMap`, `UnitNormMap`, `XphMap`, `ChebyMap`, `SplineMap`.
New test classes, with their tests: `NormMapTest` (14), `UnitNormMapTest` (33), `NormMapProbeTest` (20), `MappingBadTest` (1), `XphMapTest` (24), `ChebyMapTest` (41), `ChebyMapProbeTest` (29), `SplineMapTest` (23), `SplineMapCApiTest` (7), `SplineMapProbeTest` (31).
Existing test classes gained the cases held back for these classes: `JniastApiTest`, `TransformOracleTest`, `MapSplitTest`, `MapSplitOracleTest`, `ObjectIdOracleTest`, `RemoveRegionsOracleTest`, `BulkKernelsTest`, `NanProtocolTest`, `NanOutputsTest`, `ConstructorChecksTest`, `NativeRoundTripTest`, `FrameEqualityTest`, `PolyBadTest`, `NumericRateTest`, `EqualTest`, `TranDefinednessTest`, `AttrTestClearOracleTest`, `ClearOnSetTest`, `FitsChanWcsWriteTest`, `FitsSipIntWorldTest` and `NativeClassesTest`.
New probes: `normmap_probe.c` (53 cases), `xphmap_probe.c` (18), `chebymap_probe.c` (49) and `splinemap_probe.c` (35, and 37 against the hardening PR's library); converted oracles: `mapping_bad.json`, `xphmap.json` and `spline_inverse.json`.
`docs/rust-c-differences.md` has 23 new entries (six NormMap and UnitNormMap, three XphMap, seven ChebyMap, seven SplineMap), and its PolyMap and DssMap entries on cancelled Invert attributes now point to the shared C bug entry.

## Departures from the plan

The [rulings](2026-11-20-phase9-rulings.md) give each with its reason and cost; these change what later work builds on.

- **The API rule is settled in the spec**, not marked for the user to confirm as the plan's Shared Design said, since the user approved it at plan review after being asked about it.
- **NormMap shares the Frame it is given.**
  The plan's "Taken from C" item 2 said it copies it; `astInitNormMap_` calls `astClone`, and the `object_id` oracle shows the Frame's ID in C's dump.
- **The C probes are built against Release libraries**, with and without `-ffp-contract=off`, not only against the phase 8 build, which is unoptimised and never contracts a multiply-add; see Tolerances.
- **`oracle-rows.txt` has two new forms**: `probes/<probe>/<case> <forward|inverse|other> <rows>`, for the rows of a C probe's output that differ only by contraction, with `other` counting lines that are not transformed points (fitted coefficients, dumps, domains, rates); `TransformOracleTest.PROBE_ROW_TESTS` names the test that reads each probe's rows.
- **Where the pinned C misbehaves and the hardening PR (Starlink/ast #104, at `1d0714fb`) does not, Java follows the PR**: XphMap's indices far from the grid, the loaders' checks, and SplineMap's `Db2val` and `Dbvalu`, ported as the PR has them; see "Departures from C and from Rust".
- **Simplifying leaves the Mappings the caller holds unchanged**: the plan and phases 2 and 5 followed C in leaving a cancelled PolyMap, or the WinMap a DssMap absorbs, with the Invert value the merge list applied it with; the final review found that this flips a Mapping the caller holds, so PolyMap, ChebyMap, SplineMap and DssMap now set it back, as PR #104 does for PolyMap.
- **No sweep commit**: Tasks 1 to 4 removed every deferred entry and deferral note for their classes, and rewriting the lists changed nothing.

## Gates

| Gate | Before | After |
| --- | --- | --- |
| `rust-tests.txt` entries | 283 | 222: 61 removed as translated (NormMap 6, UnitNormMap 39, XphMap 1, ChebyMap 6, SplineMap 9), none added |
| `simplify.txt` entries | 60 | 0 (NormMap 15, UnitNormMap 27, XphMap 7, ChebyMap 6, SplineMap 5) |
| `simplify-cases.txt` entries | 48 | 0 (12, 19, 6, 6, 5) |
| `full-dumps.txt`, `read-warnings.txt`, `serialisation.txt` entries | 62, 64, 63 | 0, 2, 2 (NormMap and UnitNormMap 42, XphMap 7, ChebyMap 7, SplineMap 6, 6 and 5); the two left need MocChan |
| `framesets.txt`, `wcsconv.txt` entries | 1, 1 | 0, 0 (`lsst2.ast`, `lsst2_fits-wcs`) |
| `headers.txt` entries | 0 | 0 |
| `oracle-rows.txt` entries | 0 | 29, all C probe rows that contraction changes: `normmap_probe` 5 (7 rows), `chebymap_probe` 17 (66 lines), `splinemap_probe` 7 (84 lines) |
| `map_split` oracle cases run | 60 | 66 (6 NormMap) |
| `remove_regions` oracle cases run | 9 of 11 | 11 of 11 |
| `object_id.json` cases run | 26 | 27 (`normmap`), every case of the file |
| `poly_bad` oracle cases run | 4 | 6 (ChebyMap) |
| `attr_test_clear` probe cases run | 18 | 20 (SplineMap) |
| `mapping_bad`, `xphmap`, `spline_inverse` oracles | not converted | 7 cases, 8 cases, 40 values (bit for bit) |
| Tests | 4,649 | 4,913 |

Every oracle and probe test asserts the number of cases it ran, and each probe test checks that it reads every case of its output.
The sweep listed every test of the Rust port that names one of these classes (160 in 22 files, `src/` included) and matched each against the Java test methods and `rust-tests.txt`: every test of `test_normmap.rs`, `test_unitnormmap.rs`, `test_xphmap.rs`, `test_chebymap.rs`, `test_splinemap.rs` and `test_splinemap_c_api.rs` (the five files the survey found listed nowhere among them) is translated, those that assert a Rust-only refusal as C's behaviour (the rulings name them); the tests naming these classes in 13 other files, `src/mappings/splinemap.rs`'s unit test among them, are translated into the existing Java classes for those files.
Three tests are neither translated nor listed (see Gaps and risks).
Rewriting the lists with `-Dast.writeDeferred=true` changes nothing.
`mvn verify` passes on JDK 21 (4,913 tests, Error Prone, Checkstyle and PMD clean), and the tests pass on the JDK 27 runtime; no Java 8 runtime is installed on this machine.

## Tolerances

Every value Java computes against a C probe is compared exactly, as text printed with `%.17g`, and the `xphmap` and `spline_inverse` oracles bit for bit; the Rust tests' tolerances are kept only where they compare with exact analytic values, and `testsplinemap_c.c`'s where they come from C.

### Fused multiply-adds

Apple clang contracts `a*b + c` into a fused multiply-add when it optimises, and Java never does.
The phase 8 C build is unoptimised and so never contracts, which hides the effect; Task 1 built two Release libraries at the pin, one with the compiler's default flags and one with `-ffp-contract=off`, and Task 4 a third, the hardening PR's library at `1d0714fb`, Release with `-ffp-contract=off`.
Each probe is built against the first two: its default-flags output is committed as `<probe>.json` and its unfused output as `<probe>_nocontract.json`, and the unoptimised build gives the unfused output exactly.
A line on which the two differ is listed in `oracle-rows.txt` with its cause, shown by emulating the fusion or by the fused instructions in the object file (`otool -tV`), and compared with the unfused line; each probe test's `contractionRowsAreThoseListed` checks that the two outputs differ in exactly the listed lines.

| Probe | Entries | Lines | Contracted arithmetic |
| --- | ---: | ---: | --- |
| `normmap_probe` | 5 | 7 | unitnormmap.c's inverse `in*norm + centre` (once defeating the next UnitNormMap's zero-norm guard), and winmap.c's `x*b + a` |
| `xphmap_probe` | 0 | 0 | none: xphmap.c's Transform has no floating-point multiplication |
| `chebymap_probe` | 17 | 66 | chebymap.c's `PolyPowers` (`x*scale + offset`, `2.0*x*Tn - Tn-1`), `FitPoly1DInit` and `FitPoly2DInit`, cminpack's `lmder`, and winmap.c's inverse |
| `splinemap_probe` | 7 | 84 | splinemap.c's `Dbvalu` (`work[jj+1]*dm + work[jj]*dp`) and the iterative inverse's `2*u - a` and `x*x + y*y` |

The Rust port's `spline_inverse_oracle` equals the unfused build's values (the default build differs in 8 of its 40), and the `xphmap_oracle` cannot depend on contraction; both are compared bit for bit.

## Departures from C and from Rust

Each is an entry of [`docs/rust-c-differences.md`](../rust-c-differences.md), under "Mappings".

The rule the phase settled on: **Java follows the pinned C, except where the pinned C reads or writes out of bounds, gives arithmetic garbage, or changes a Mapping the caller holds; there Java follows PR #104 where the PR fixes it, and otherwise gives the corrected result and records the C bug** in `docs/c-library-bugs.md`.

- **C's quirks are kept** where C's result is defined: UnitNormMap merges compare with unitnormmap.c's own `EQUAL` macro, not `astEQUAL`; a ChebyMap keeps its input box only with forward coefficients, and accepts no inputs or outputs; `chebyDomain` throws the error `astMapBox` reports, despite C's prologue; a ChebyMap with IterInverse set dumps `IterInv = 1`; a linear ChebyMap reduces to a Mapping that transforms points outside its box; SplineMaps compare without InvNiter, InvTol or OutUnit; a SplineMap's constructor takes SciPy's coefficient order, and `splineKnots` and `splineCoeffs` take any axis other than 1 as the second.
- **C bugs whose result is defined are followed**: a ChebyMap cancels with an inverted PolyMap of the same coefficients; an XphMap accepts positions up to a facet off its grid.
- **Where C reads or writes beyond its arrays, or changes a Mapping the caller holds, and PR #104 does not fix it, Java gives the corrected result**: a UnitNormMap with a bad centre gives bad outputs; `chebyDomain` of an inverted ChebyMap with different numbers of inputs and outputs gives the box C chooses with that box's own axes; simplifying a CmpMap sets a cancelled SplineMap, and the WinMap a DssMap absorbs, back to its own Invert value, where C leaves the list's value (the simplified Mapping is C's).
- **Java follows the hardening PR (Starlink/ast #104, at `1d0714fb`) where the pinned C misbehaves**: XphMap holds its grid indices in doubles, as the PR does, so positions beyond the `int` range are bad; the NormMap, UnitNormMap, XphMap and SplineMap loaders refuse counts, orders and knots the pinned C stores and later overruns with, with the PR's messages; a SplineMap gives the default value outside the range its knots cover, where the pinned C combines bad values arithmetically or reads beyond its arrays, finds a position on the upper Y limit among the knots up to it (so a spline with a single knot interval along Y has a value there, where the pinned C gives bad), makes the result bad for a bad column, and gives bad on a covered range of zero width along X, where the pinned C divides 0 by 0 (or, for order 1, gives its first coefficient); a cancelled PolyMap or ChebyMap is set back to its own Invert value, as the PR's polymap.c does.
  Each of these leaves Java unchanged when the pin moves past PR #104.
- **Java departs from C where C writes a misleading result**: the SIP writer passes over a ChebyMap, as Rust does, so it is never written as SIP coefficients, where C writes its Chebyshev coefficients as SIP's coefficients of powers; with no other PolyMap the FrameSet is not written, as C does not write it with a MathMap of the same transformation, and a plain PolyMap later in the Mapping, which C would not reach, is taken instead.
- **Non-finite coordinates are bad**, by the library's rule, where C tests `AST__BAD` only (UnitNormMap, NormMap's Frame, XphMap, SplineMap).
- **Merges set Invert attributes back as they were**, set or unset, where C's `astSetInvert` leaves them set, so where C sets them back the two differ only in what `test("Invert")` gives afterwards.

## Defects found in the C library

The tasks and the final review found 7 defects in the pinned C library (`3d3f255f`) that are still present at `1d0714fb`, the tip of the upstream pull request (PR #104) the C library is being hardened in; each is in `docs/c-library-bugs.md` with a reproducer in `docs/c-library-bugs/`:

| Entry | Reproducer | Java |
| --- | --- | --- |
| A UnitNormMap with a bad centre writes outside its output | `unitnormmap_bad_centre` | every output bad |
| An XphMap accepts positions up to a facet left of or below its grid (a comment at `1d0714fb` says Moc relies on it) | `xphmap_off_grid` | as C |
| A ChebyMap cancels with a PolyMap of the same coefficients | `chebymap_polymap_cancel` | as C |
| `astChebyDomain` of an inverted ChebyMap with different numbers of inputs and outputs | `chebymap_inverted_domain` | the box with its own axes |
| A ChebyMap is written as SIP coefficients of powers | `chebymap_sip` | not written |
| Simplifying a CmpMap changes the Invert attribute of a component it holds (SplineMap and DssMap; PolyMap's case is fixed at `1d0714fb`) | `merge_invert` | the component the caller holds is unchanged |
| Comparing two CmpMaps that share a component gives a wrong answer and changes the component | `cmpmap_equal_shared` | as C |

The pinned C's other defects found here, the XphMap `int` conversion far from the grid, the unchecked NormMap, UnitNormMap, XphMap and SplineMap loaders, and SplineMap's reads beyond its arrays outside the range its knots cover, are fixed by PR #104, so they are recorded only in `docs/rust-c-differences.md`, where Java follows the PR.

## Gaps and risks

- **For the user to decide: following C's wrong ChebyMap cancellation.**
  A ChebyMap and an inverted PolyMap of the same coefficients simplify to a UnitMap in Java as in C, although they are different transformations, by the rule that Java follows C where C's result is defined (precedent `WinDiagMat`, phase 2).
  Java departs from C for `chebyDomain`, where C reads beyond its arrays, and for the SIP writer, where C writes a header that other software would read as true; the cancellation is a simplification result, as `WinDiagMat`'s is, so it was left as C's.
- **For the user to decide: following PR #104 rather than the pinned C.**
  Java gives PR #104's results for XphMap positions far from the grid, the four loaders, SplineMap's `Db2val` and `Dbvalu` (positions outside the range its knots cover, the upper Y limit of a single knot interval, and a covered range of zero width, which for an order-1 spline replaces a value the pinned C defines), and a cancelled PolyMap's Invert attribute; these change nothing when the pin moves past PR #104.
- **The pin will change some results.**
  When the pin moves past PR #104, the rows `SplineMapProbeTest.PR104_ROWS` names take the pinned C's values unchanged, the loader messages already are the PR's, and the PolyMap part of the Invert bug entry is fixed.
- **Runtimes.**
  The tests ran on JDK 21 and the JDK 27 runtime on AArch64 macOS only; the paths phase 9 adds, SkyFrame's normalisation for NormMap included, use only `abs`, `min`, `max`, `floor`, `ceil`, `ulp` and `sqrt` of `java.lang.Math`, which give the same bits on every platform, so the exact comparisons are not expected to differ on CI's x86-64 Linux runtimes.
- **Another C bug changes a Mapping the caller holds.**
  cmpmap.c's `Equal`, comparing a CmpMap whose two components are one object, compares it equal to itself whatever Invert values the two lists apply it with, and leaves it with the first list's value (`docs/c-library-bugs.md`, "Comparing two CmpMaps that share a component gives a wrong answer and changes the component"; `docs/rust-c-differences.md`, "A CmpMap comparison changes a shared component's Invert attribute"; `simplify/brad.map` changes its WcsMap's Invert from 1 to 0, recorded in `brad.simp`); Java follows C there, which the rule above would now correct; it is left for a later phase, since it changes a fixture's recorded result.
- **`rust-tests.txt` has no automated checker.**
  The sweep matched each Rust test naming these classes against the Java test methods by name and checked each mismatch by hand.
  Three tests are neither translated nor listed: `src/serial/object_text.rs::every_class_name_matches_the_class_its_dump_names`, `tests/test_mapmerge_audit.rs::no_checklist_is_orphaned` and `tests/test_simplify_regression.rs::drift_licence_lapses_outside_the_bound` (which names ChebyMap only in a comment beside it); they test the Rust port's own files and licences, as phases 7 and 8 found for such meta-tests.
  `tests/test_verification_ledger.rs` repeats the claim, corrected in `TransformOracleTest`, that the `tnx-cheb` fixture's inverse is bad because it builds a ChebyMap; it has no Java translation.
- **A UnitNormMap whose input differs from its centre by more than `DBL_MAX`** gives NaN outputs, as C's arithmetic and Rust do; the library's convention of no NaN output is not enforced on that overflow path.

## Future work

- **A checker for `rust-tests.txt`**, so that a Rust test file neither translated nor listed fails a test.
- **Moving the C pin past PR #104**, after which the PolyMap part of the Invert bug entry is removed, and `SplineMapProbeTest`'s pinned and PR outputs become one.
- **Floating-point attributes formatted with 15 digits**: `PolyMap` (TolInverse, `PolyMap.java:1179`), `SphMap` (PolarLong, `SphMap.java:226`), `Region` (FillFactor, `Region.java:629`) and `WcsMap` (`WcsMap.java:913-923`) format their values with `%.15g` in `getAttrib`, where C uses `AST__DBL_DIG`, 17 digits; a ChebyMap's `getC("TolInverse")` gives `1e-06` where C gives `9.9999999999999995e-07`.
  This predates phase 9 and is not fixed here.

## What the next phase takes

The next part of item 9, phase 9b, is **Table, FitsTable and FitsChan's `-TAB` support**: `Table` (table.c, a KeyMap whose entries are cells keyed `COLUMN(row)`, with its column and parameter functions), `FitsTable` (fitstable.c, a Table with a FITS binary-table header and column data), and FitsChan's table store (`astPutTable`, `astPutTables`, `astRemoveTables`, `astTableSource`, a public `getTables`) and its reading and writing of `-TAB` headers, which now throw `UnsupportedOperationException` naming FitsTable.
It raises a **KeyMap public-API question** for the user: Table is a KeyMap in C and in Java, and its columns may hold the types jniast's KeyMap does not make public (C's byte, short, 64-bit integer and float types, `astMapPutU`, and the type constants `AST__BYTETYPE`, `AST__SINTTYPE`, `AST__KINTTYPE`, `AST__FLOATTYPE` and `AST__UNDEFTYPE`); this phase's rule adds no public member to a jniast class, so either KeyMap gains those members publicly (listed in `jniast-api-additions.txt` with the reason), or Table's cells of those types are reachable only through the package.
Moc and MocChan (9c, which build on XphMap) and the newer functions on jniast's classes (9d) follow.

## Rulings

Every decision made while executing the plan where it was wrong, unclear or silent, every departure from Rust, C or jniast and every C quirk kept is in [`2026-11-20-phase9-rulings.md`](2026-11-20-phase9-rulings.md), with its reason and its cost if wrong: 95 rulings, 9 from the plan's Shared Design, 3 by the controller before Task 1, 53 by the implementers of Tasks 1 to 4, 11 by the controller during them, 9 in Task 5, and 10 in the final fix pass.
