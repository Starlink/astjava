# Pure-Java AST: phase 15 report

## Summary

Phase 15 ported XmlChan's IVOA format, the reader of STC-X V1.20 documents, and added a check that runs starjava's jniast tests and builds the starjava packages that use AST on this library's jar, on 11 December 2026, following the plan [`2026-12-11-pure-java-ast-phase15-stcx.md`](../superpowers/plans/2026-12-11-pure-java-ast-phase15-stcx.md) and its design [`2026-12-11-pure-java-ast-phase15-stcx-design.md`](../superpowers/specs/2026-12-11-pure-java-ast-phase15-stcx-design.md).
The references moved: C from `bd21b6d2` to `25a8d20c`, Rust from `f3d1870c` to `f152fb0f`, the commit that pins `25a8d20c`.
The reader is a port, function for function, of Rust's `channel/xmlchan/ivoa/`, itself one function for each of C's 39 STC-X readers, on phase 14's tokenizer and element reader; an STC-X document reads to the Stc Region or Frame C reads, with C's warnings and errors, but where Rust departs from C on purpose, which Java follows, and in the few places `docs/rust-c-differences.md` names.
A document in the namespace of STC-X 1.30 is refused, as Rust refuses it, where C reads it with its V1.20 readers.
Eight of the corpus's 13 `ivoa` documents read to C's dump and warnings, and the other five, which use the prefix `reg` without declaring it, are refused as Namespaces in XML requires and read to C's dump and warnings once `reg` is declared; the four new rejected documents fail with C's messages, every Object read round-trips through a Channel as C's does, and `teststc.c`'s 252 checks and 9 dumps pass.
Against jniast's own tests, run in jniast's layout, 8 of 13 classes pass and the other 5 fail in 11 tests, every one for a reason this repository records.
On 11 December the user decided that starjava replaces jniast with a new `ast` package that ships this library's jar, so the phase also brought jniast's `getAstConstantI`, `getAstConstantD` and `getAstConstantC` back, moved jniast's 13 test classes into the `ast` package (81 tests, all pass under `ant test`, the 11 failing assertions adapted to the recorded departures) and repointed the packages that use AST; the work is on starjava's branch `u/timj/starlink-ast`, 20 commits, not pushed.
The branch also makes SPLAT work on this Mac: SPLAT's JNI library for NDF is built for arm64 without Fortran, uses C AST only to serialise WCS, and ships as an aarch64 `splat_libs.jar`; and SPLAT no longer uses JSky.
astgui, hdx, ndx, hds, oldfits, datanode, frog and SPLAT build on the jar; SPLAT builds with no JSky and no JAI, needing only JAXB and `javax.activation` on `CLASSPATH` on JDK 11 and later; sog and treeview cannot be built on this machine for want of JAI.
The phase recorded eight C bugs for upstream, one of them a defect of C's test documents, which the user asked to report.
Against `7a2a0d3`, the start of the branch, the phase adds 4,885 lines of main code and 5,120 of tests and test resources, and removes 74 and 36; `mvn verify` passes with 6,058 tests on JDK 25 (5,943 at the start), and so does `mvn test` on the JDK 27 runtime.
`StcTest` reads `jniast-chandra.xml` and `jniast-m81kpno.xml` from the C library's XML corpus (byte-identical to jniast's `ChandraSTCResource.xml` and `M81KPNO.xml`), so no test reads the starjava submodule (`mvn verify` passes with `reference/starjava` moved aside), and the corner licence of `teststc-eg5` and `jniast-m81kpno` names the lines that Java 8 on Linux x86-64 moves by up to 9.3e-13 relative; there is no Java 8 runtime here, so CI is what confirms the licence.
The CI run on Java 8, 21 and 25 (x86-64 Linux) is the user's to make.
The user ran SPLAT and astgui by hand on macOS aarch64: SPLAT opened `splat/src/etc/testdata/test_stand.sdf` through its native NDF library and plotted it in Angstroms with astjava, and astgui's TestPlotConfigFrame showed its 2-D grid and plot configuration controls.

## What was done

Each task's review fixes are `fixup!` commits, squashed into its commits when the branch is.

| Task | Commits | What |
| --- | --- | --- |
| 1 | Move the pins to C 25a8d20c and Rust f152fb0f; Test that MathMap gives the same results when transforming in place | Both submodules moved; the fixture counts of `FixtureReadWarningsOracleTest` and `FuzzDriverTest` raised for the corpus's 13 new `.native` files; five `MathMapTest` cases of `testmathmap`'s in-place transformations, which pass without a change (below) |
| 2 | Read the ivoa rows and the strict field of the XML corpus | `XmlChanCorpusTest`: the `ivoa` kind, the `strict` field, the lists of pending and excluded rows with a test that each has a reason, and the three Review Focus tests |
| 3 | Dispatch IVOA elements by name and version, with Report and the STC-X helpers | `IvoaReader` and `IvoaScan` from Rust's `ivoa/mod.rs`: the version a namespace names, the table of the ten elements that make an Object, the V1.30 refusal, `XmlChan.report` and `fail` with C's two message forms and cuts, `ScanIVOAElement` and the value helpers; the element queries Rust added to `tree.rs`, on `XmlElement`; `Channel.addWarning` with the class name |
| 4 | Read STC-X AstroCoordSystem and its Time, Space, Spectral and Redshift frames | `IvoaFrames` from `frames.rs` |
| 5 | Read STC-X Regions | `IvoaRegions` from `regions.rs`, the 20 Region readers, and the first three functions of `IvoaCoords` |
| 6 | Read STC-X AstroCoordArea | `IvoaCoordArea` from `coord_area.rs`, the settings given to the Regions as C's text, and Rust's two probes, `stcx_refpos_probe` and `stcx_unit_list_probe`, with their output; the reference position formatted as Rust corrects C |
| 7 | Read STC-X AstroCoords and their values | The rest of `IvoaCoords` from `coords.rs`: AstroCoords, the Position2D, Time, Spectral and Redshift values and the recentring of the ancillary Regions |
| 8 | Read STC-X documents into Stc Regions and hold them to the IVOA corpus | `IvoaStc` from `stc.rs`; every reader in the table; `XmlChan`'s Javadoc; the corpus gate, with the gated and ungated readers and the licences of the Box corners |
| 9 | Port teststc, the STC-X corruption cases and jniast's StcTest | `TestStcCTest`; the STC-X cases of `CorruptInputTest`; `StcTest.reads` and `chandra`; `XAstTest.xastReaderReadsAnStcElement`; `XmlChanCorpusTest.everyIvoaRowRoundTripsThroughAChannel` with the probe `stcx_roundtrip_probe` |
| 10 | Add the starjava integration check | `tools/starjava-check.sh` and `tools/starjava-check/expected-failures.txt`; a line in `CLAUDE.md` |
| 11 | Report phase 15 | The STC-X sections of `docs/rust-c-differences.md`, the first five C bug entries with their reproducers, the plan's Review Focus 5, and this report |
| 12 | Add jniast's getAstConstantI, getAstConstantD and getAstConstantC; Run jniast's tests against astjava without the constants stand-in | `AstObject.getAstConstantI` public and `getAstConstantD` and `getAstConstantC` package-private, with jniast's tables, 89, 3 and 7 names, 99 in all (the plan's "102" was wrong); each returns astjava's own constant field, and an unknown name throws jniast's `IllegalArgumentException`; `AstConstantsTest`; the exclusion of `getAstConstantI` removed from `jniast-api-exclusions.txt`; `SlaMap.AST__SOLRAD` added, and `AST__AU` shared by `SlaMap` and `TimeMap`; the version names read `AST_VERSION` and `JNIAST_VERSION`; the check's `JniastConstants` stand-in and its sed rewrite dropped |
| 13 | Run the starjava check on a starjava with the ast package | `tools/starjava-check.sh` detects the `ast` and `jniast` layouts (below), and a line in `CLAUDE.md` |
| 14 | starjava: SPLAT joins NDF and FITS WCS in Java; Build SPLAT's native library on arm64 macOS without Fortran; Add SPLAT's native library for aarch64 | SPLAT's native NDF library on arm64, with C AST used only to serialise WCS (below) |
| 15 | starjava: Build SPLAT without JSky or JAI, and the four commits that remove each use of JSky; astjava: Build SPLAT in the starjava check without JAI when it does not use jsky | SPLAT without JSky (below); the check asks for JAI, and builds jsky, only when `splat/build.xml` still names jsky |

Task 2 and Task 6 had one fix round each, Task 6's to follow Rust's correction of the reference position, which the controller ruled on after the task followed C; Tasks 14 and 15 had one each; the others none.
Two rulings changed the plan: the five documents that use `reg` undeclared are excluded and read with the declaration, by the user's rule that where C breaks a published standard Java follows the standard (the user approved it, and asked for the documents to be reported upstream); and the round trip of Review Focus 5 is compared with C's round trip, since C's own does not give the `.native` file (the plan now says so).
Task 6 took C's signature for `astroCoordAreaReader`, with the uncertainties and the KeyMaps of ancillary Regions, where the plan had guessed another.

The readers add no public API, since every class they make is already public; Task 12 adds `getAstConstantI`, which `JniastApiTest` now expects (its line left `jniast-api-exclusions.txt`), and the package-private `getAstConstantD` and `getAstConstantC`, which it does not list.

## Decisions of 11 December

- SPLAT is fixed in SPLAT, through the text path: its NDFJ passes NDF WCS as text, and `AstObject` has no `pointer` field.
- starjava gets a new `ast` package in place of jniast, shipping this library's jar, and the jniast tests that remain relevant move there, not into this repository's suite.
- `getAstConstantI`, `getAstConstantD` and `getAstConstantC` are kept, which reverses the phase 1 exclusion of them as JNI-only.
- SPLAT's native work is done, with FITS WCS reading and joining moved to Java so that the JNI layer uses C AST only to serialise WCS, an aarch64 `splat_libs.jar` committed, and JSky removed from SPLAT.
- SPLAT's RA and Dec parsing and its resolved-position formatting stay as ports of JSky's rules for now, not AST's `SkyFrame.unformat` and `SkyFrame.format` (below).
- SPLAT stays in its own build group, `call_package_ant_jaxb`, which runs only when JAXB and `javax.activation` are on `CLASSPATH`; moving it to `call_package_ant_nojai` waits on the future work under "Open with the user".
- No change to the library for the CROTA2 last-bit difference from C (below): it is the runtime's `sin`.

## The pin ranges

### C, `bd21b6d2..25a8d20c`

| Commit | Outcome |
| --- | --- |
| `2294a388` Add the ivoa row kind to the XML corpus checker, with teststc's first document | Ported: `XmlChanCorpusTest` reads the `ivoa` kind and the `strict` field as `check_xml_corpus.c` does (Task 2) |
| `971ad06d` Give the teststc STC-X documents the .xml extension | Ported: `TestStcCTest` reads `programs/teststc/teststc_eg<N>.xml`; no earlier test read the old names |
| `8ddbfbcc` Add the teststc, jniast and testcorruptinput STC-X documents to the XML corpus | Ported: the 13 `ivoa` rows gate the readers and the four new `rejected` rows their refusals (Task 8); recorded: five of the documents use `reg` without declaring it, a C bug entry |
| `fc958169` Add the news fragment for the IVOA corpus rows | Not applicable: C's release notes |
| `9b7bba62` Merge pull request #131 | A merge, with nothing of its own |
| `69fd1e7b` MathMap: give the same results when transforming in place | Not needed: Java's `MathMap.transformInto` copies every input into workspace before it evaluates, so an output array that is also an input gives the same results; `testmathmap`'s in-place cases are translated into `MathMapTest` (`inPlaceTransformsMatchOutOfPlace...`) and passed when first run |
| `20f60219` Regenerate the teststc-eg7 and teststc-eg8 XML corpus dumps | Ported: the two rows read to the regenerated dumps, with `reg` declared |
| `edee2cff` Name the MathMap news fragment after its pull request | Not applicable: C's release notes |
| `acf3ee2c` Document when astTran may transform coordinates in place | Not applicable: jniast's `tran` methods return new arrays, so no caller transforms in place, and `transformInto`, which can, gives the same results either way |
| `25a8d20c` Merge pull request #133 | A merge, with nothing of its own |

### Rust, `f3d1870c..f152fb0f`

| Commit | Outcome |
| --- | --- |
| `9d4b55ca` Design and plan the STC-X reader for XmlChan | Not applicable: Rust's documents, read for the design |
| `a92792ab` Move the pin to 9b7bba62 and mirror the IVOA corpus rows, pending their readers | Not applicable: Java reads the corpus from the C submodule, and listed the rows as pending in Tasks 1 and 2 until Task 8 |
| `ca4d9c53` Dispatch IVOA elements by name and version, with Report and the STC-X helpers | Ported in Task 3, with its 17 tests |
| `2e9e7d67` Read STC-X AstroCoordSystem and its Time, Space, Spectral and Redshift frames | Ported in Task 4, with its 9 tests |
| `c483ff12` Read STC-X Regions and AstroCoordArea | Ported in Tasks 5 and 6, with 23 tests; Rust's `set_rest_freq_in`, its `RefValue`, `RefPos`, `EpochText` and `RestFreqText` and its `for_each_spec_frame` have no counterpart, since Java gives the settings to the Regions as C's text, which `Region` and `SpecFrame` already read as C does |
| `601c5430` Read STC-X AstroCoords and their position, time, spectral and redshift values | Ported in Task 7, with its 21 tests and two of Java's own |
| `f98eae35` Read STC-X documents into Stc Regions and hold them to the IVOA corpus | Ported in Task 8, with its 3 tests and the rest of `tests/test_xmlchan.rs`'s `mod ivoa`, the corpus gate and the reader lists |
| `6fa50006` Port teststc and the STC-X hardening cases | Ported in Task 9: `teststc.c` translated from C, with Rust's `tests/test_stc.rs` for its structure, and the four `stc_*` tests of `test_corruptinput.rs` |
| `a3a89df4` Document XmlChan's STC-X reading | Ported to `XmlChan`'s Javadoc (Task 8); the guide and Rust's ledgers are not applicable |
| `04bd0207` Let the relaxation-ledger scanner see pub const lists | Not applicable: Rust's test of its own ledger; Java's `IVOA_READERS_UNGATED` has its test, `ungatedReadersHaveNoDocumentAndGatedReadersHaveOne` |
| `2598e449` Record what C does for the two STC-X upstream candidates | Ported: the two probes, with recipes for `tools/probes.sh` and their output at `25a8d20c` (Task 6); both bugs recorded in `docs/c-library-bugs.md` |
| `89dc6660` Move the pin to 25a8d20c and read teststc-eg7 and teststc-eg8 exactly | Ported: the rows read exactly (Task 8); the note that `transform_into`'s arguments cannot share storage is not applicable to Java's, which can (the MathMap finding) |
| `7021f292` fixup! Read STC-X documents into Stc Regions and hold them to the IVOA corpus | Ported in Task 8: `XML_IVOA_CORNER_LICENSED` and its staleness test, with two more licensed rows for Java (below) |
| `57feac99` Merge pull request #42 | A merge, with nothing of its own |
| `f14a26c3`, `472f2f41` Design and plan the fixes for the open code-scanning alerts | Not applicable: Rust's documents |
| `09e6a58d` Limit the CI workflow's token to reading the repository | Not applicable: Rust's CI |
| `a04050cb` Keep casts to AstPlot out of the Plot3D probe's printf arguments | Not applicable: a Rust probe, whose output is unchanged |
| `a98895f7`, `b15b0fd3` Design and plan test coverage reported to Codecov | Not applicable: Rust's documents |
| `3405479b` Measure test coverage and upload it to Codecov | Not applicable: Rust's CI |
| `f65ac77e` Track the workspace's, the fuzz targets' and the workflows' dependencies | Not applicable: Rust's Dependabot settings |
| `f152fb0f` Merge pull request #43 | A merge, with nothing of its own |

## The MathMap finding

C's `69fd1e7b` fixes a MathMap that overwrote its inputs when it transformed an array into itself, which C's `CircleReader` does and which changed the dumps of `teststc-eg7` and `teststc-eg8`.
Java's `MathMap.transformInto` copies each input into workspace before evaluating, so it never had the fault: the five translated cases (constants, the `deg deg` to `rad` MathMap of a unit conversion, an intermediate result, two inputs and two outputs each using both, and `tran2` with its outputs aliased to its inputs, each in both directions where C tests both) passed when first run, and no fix was ported.
The public `tran` methods return new arrays, so a jniast caller cannot transform in place; the tests call the package-private `transformInto` with aliased arrays.

## Tests

| Test | Tests | What it holds |
| --- | --- | --- |
| `IvoaReaderTest` | 19 | Rust's 17 tests of `ivoa/mod.rs`, and two of `tests/test_xmlchan.rs`: the V1.30 refusal at Skip 0 and 1, and a NATIVE document read as IVOA |
| `IvoaFramesTest` | 9 | Rust's tests of `frames.rs` |
| `IvoaRegionsTest` | 17 | Rust's tests of `regions.rs`, the ungated readers' among them |
| `IvoaCoordAreaTest` | 7 | Rust's 6 tests of `coord_area.rs`, and the probe's four positions |
| `IvoaCoordsTest` | 23 | Rust's 21 tests of `coords.rs`, and two reading corpus documents to C's `.native` values (the uncertainty's TimeOrigin, the rest frequency) |
| `IvoaStcTest` | 6 | Rust's 3 tests of `stc.rs` and the rest of `tests/test_xmlchan.rs`'s `mod ivoa` |
| `XmlChanCorpusTest` | 17 | The corpus, now with the `ivoa` rows, the four new rejected rows, the excluded rows and their companion test, the reader lists, the corner licences, the round trip, and Review Focus 1 to 3 |
| `TestStcCTest` | 8 | `teststc.c`: one test for each of its seven functions, 252 `stopit` checks and 9 `checkdump` calls, and the refusal of the five undeclared documents |
| `CorruptInputTest`, `StcTest`, `XAstTest`, `MathMapTest` | 4, 2, 1, 5 more | `testcorruptinput.c`'s STC-X cases; jniast's `testReads` and `testChandra`, reading their documents from the C library's XML corpus (`jniast-chandra.xml`, `jniast-m81kpno.xml`) so that no test reads the starjava submodule; Review Focus 4; the MathMap cases |

Rust's 73 tests of `channel/xmlchan/ivoa/` are all translated, and so are its IVOA tests of `tests/test_xmlchan.rs`, `tests/test_xmlchan_corpus.rs` and `tests/test_corruptinput.rs`; every expected value is C's, from the corpus, `teststc.c`'s checks or a probe, or the value Rust's test states with its provenance comment kept.

`mvn verify` gives 6,053 tests, 0 failures, on JDK 25.0.5.1; `mvn test -Djvm=/opt/homebrew/opt/openjdk@27/bin/java` gives the same on JDK 27.0.1.1.

### The corpus

| Rows | Result |
| --- | --- |
| `teststc-eg1` to `teststc-eg5`, `jniast-chandra`, `jniast-m81kpno`, `corruptinput-stc` | Read to C's `.native` and `.warnings`, within libm rounding, or the licence of the Box corners (`teststc-eg4`, as Rust's; `teststc-eg5` and `jniast-m81kpno` lines 210 and 211, 322-323, 364-365 and 399-400, Java's own) |
| `teststc-eg6` to `teststc-eg10` | Excluded: refused with AST__XMLNM, as Namespaces in XML requires, and read to C's `.native` and `.warnings` with `reg` declared on the root element (`undeclaredRegRowsAreRefusedAndReadWithTheDeclaration`) |
| `teststc-eg1-strict`, `stc-long-unit`, `stc-long-timescale`, `stc-long-time` | Rejected with C's status and message |

The Box corners: a corner is found through a rotation axis that is the normalised cross product of two nearly equal unit vectors, which turns a last-bit difference of a sine or cosine into one of about 1e-12 relative.
C at the pin built on this Mac with `-ffp-contract=off` reproduces the Linux capture exactly but for `teststc-eg4`'s corners, and built with fused multiply-add contraction, the same libm, moves the corner lines of `teststc-eg4`, `teststc-eg5` and `jniast-m81kpno` by up to 1.1e-12 relative; Java's elementary functions move them by up to 3.7e-13 (`teststc-eg4`) and 2.9e-13 (the other two), within C's own spread.
Java 8 on Linux x86-64, seen in CI, moves lines 322-323, 364-365 and 399-400 of `teststc-eg5` and `jniast-m81kpno` by up to 9.3e-13 relative, so the licence of those two rows names them as well; no Java 8 runtime is available here, and CI is what confirms that this licence is enough.
`docs/rust-c-differences.md`, "Box corners of the STC-X rows", has the evidence.

### The gated and ungated readers

Of C's 39 readers, 29 have an element some `ivoa` document names (`IVOA_READERS_GATED`), and 28 of them are reached by reading a row; `CoordScalarIntervalReader`'s element appears only inside a `PixelSpace`, which no reader reads, and `IvoaRegionsTest.aCoordScalarIntervalFromEg5` holds it.
Ten are reached by no corpus document (`IVOA_READERS_UNGATED`): `ConstraintReader`, `ConvexReader`, `Coord3VecIntervalReader`, `EllipseReader`, `Error2PAReader`, `IntersectionReader`, `NegationReader`, `PosAngleReader`, `SphereReader` and `UnionReader`; Rust's tests of them, whose documents and expected values Rust worked out from C's code, are translated.
`ungatedReadersHaveNoDocumentAndGatedReadersHaveOne` fails when a corpus document starts to name an ungated reader's element or stops naming a gated one.

### The round trip

C does not read back the dump of an Stc read from STC-X to the same dump: `stc.c` `Load` stores each AstroCoords Region again with its comment, adding a `Com` item and raising `MemCnt`, and `polygon.c` `Load` reads `teststc-eg10`'s Polygon back negated with its vertices reversed, the same region.
`everyIvoaRowRoundTripsThroughAChannel` compares Java's round trip of every row with C's, from the new probe `stcx_roundtrip_probe`, and they agree.

## The starjava check

`tools/starjava-check.sh check` was run against a starjava checkout at `../starjava` (master, `776eccff5`), built with its own Ant 1.7.0 on JDK 25; it builds the 29 packages jniast, astgui and SPLAT need, in the order of starjava's `build.xml`, puts astjava's jar in jniast's place (moving jniast's `build/classes` aside too, since every package's classpath puts the class directories first), and restores both on exit, a run killed with SIGKILL being repaired at the start of the next.
A run from a tree with no build output took 47 s; `git -C ../starjava status` shows nothing it left behind.

### jniast's tests

In the jniast layout, a starjava checkout with jniast, jniast's test sources are compiled against the jar and run as the table below gives; `getAstConstantI`, `getAstConstantD` and `getAstConstantC` are in the library, so they are compiled as they stand.
In the `ast` layout, starjava's branch `u/timj/starlink-ast`, the same tests are the `ast` package's own, run by `ant test` (below).

| Class | Result |
| --- | --- |
| `AstroCoordsTest` | OK (2) |
| `AstTest` | 27 run, 3 failures, 1 error, all expected |
| `DecomposeTest` | OK (2) |
| `EscapeTest` | OK (7) |
| `FitsChanTest` | OK (3) |
| `KeyMapTest` | 5 run, 1 failure, expected |
| `RegionTest` | 14 run, 4 errors, expected |
| `ResampleTest` | OK (3) |
| `StcTest` | OK (3) |
| `ThreadTest` | OK (2) |
| `xml.OldXAstTest` | 5 run, 1 error, expected |
| `xml.XAstTest` | 5 run, 1 error, expected |
| `XmlChanTest` | OK (3) |

The eleven expected failures apply to the jniast layout: each is listed in `tools/starjava-check/expected-failures.txt`, which the script holds them to there (it fails on any other failure, and on a listed test that passes).
In the `ast` layout they are adapted assertions in starjava's tests, each with a comment naming its departure, and the tests pass; `xml.XAstTest.testDefault` and `xml.OldXAstTest.testDefault` also give the PcdMap element a `Nin` of 2 after the refusal, so that they go on testing the `Default` attribute.

1. `AstTest.testAstObject`: `getObjSize() > 1`; ObjSize is the memory of the C object, 0 here (phase 1 rulings).
2. `AstTest.testFrame`: `format(1, NaN)` is expected to hold `NAN`; Java gives `<bad>` ("An axis value that is not finite").
3. `AstTest.testAstConstants`: expects `reportVersions()` to name jniast's native and Java versions.
4. `AstTest.testMapping`: `rate` and `mapSplit` given short arrays raise `AstException` (AST__NCPIN, AST__DIMIN), not jniast's `IllegalArgumentException` ("Array arguments shorter than needed").
5. `KeyMapTest.testObjects`: `ao != twin`; `mapGet0A` returns the stored Object, which C's clone is, where jniast makes a new wrapper ("The Object `mapGet0A` gives").
6. to 9. `RegionTest.testCircle`, `testInterval`, `testPointList` and `testMask`: short arrays give AST__DIMIN, and a mask with the wrong dimensions C's AST__NGDIN, before jniast's check of the bound arrays ("Array arguments shorter than needed").
   Two more adaptations are in `testCircle` and `testPointList`: a Circle with an unknown form gives AST__BADIN, and a null element of a PointList's points gives `NullPointerException`, where jniast throws `IllegalArgumentException` for both ("A Circle with an unknown form, and a null element of a PointList's points").
10. and 11. `xml.OldXAstTest.testDefault` and `xml.XAstTest.testDefault`: a PcdMap with no inputs or outputs, which C at the pin refuses (`pcdmap.c:3227`, `astCheckLoadedCoords`).

Run with only the excepted statements neutralised, `AstTest`, `KeyMapTest` and `RegionTest` pass in full, so nothing after a failing assertion fails as well.
No failure needed a fix in this library.

### The ast layout

`tools/starjava-check.sh` takes the `ast` layout when `ast/build.xml` is there, and the jniast layout otherwise.
In the `ast` layout it builds the packages, copies the jar it builds from this repository into `ast/lib/ast` in place of the tracked one, runs `ant test` there (`-Dsrc.jars.dir` names a temporary directory, so no tracked file changes), and restores the tracked jar with `cp -p` on exit or at the next run; it reports whether the tracked `ast/src/lib/starlink-ast.jar` holds the same classes as the jar it built, and has no list of expected failures, since the tests are adapted.
`ant test` in the `ast` package runs 13 classes, 81 tests, with no failure or error; the `ast` package's whole check ran in 26 s.
In the jniast layout the script is as Task 10 made it.

### The applications

- astgui, and ndx, hds, oldfits and datanode, the other packages that use AST, build against the jar with no error, and so does frog (with hapi and topcat built and bsh on its class path).
- SPLAT builds here, with no JSky and no JAI (below), given the JAXB API (`javax.xml.bind`) and `javax.activation` on `CLASSPATH`, which the JDK left out from Java 11 and no JDK here has; the jars come from the local Maven repository.
  The script finds them on `CLASSPATH` when they are there and exits 0 (all 13 `ast` test classes pass, "starjava check passed"); without them it says which are missing and exits 2.
  It asks for JAI, and builds jsky, only for a starjava whose `splat/build.xml` still names jsky; on starjava's master (`git show master:splat/build.xml | grep -c jsky` gives 2) it still does.
- SPLAT's NDFJ passes the WCS as text through `nGetAstArray` and `nSetAstArray`, `NDFJFrameSet`, which read and wrote jniast's `protected long pointer`, the address of the C object, is deleted, and `AstObject.pointer` stays excluded as JNI-only.
- sog and treeview cannot be built here for want of JAI; treeview also needs SPLAT (`treeview/build.xml:429-432` fails with "No Splat available" and it imports `uk.ac.starlink.splat`), and frog needs SPLAT's bsh jar.
- `tools/starjava-check.sh run astgui` starts astgui's `TestPlotConfigFrame`, its only program, and `run splat` starts SPLAT.
  Neither has been run on a display: started headless, `SplatBrowserMain` sets up SAMP and fails with `HeadlessException` in the `SplatBrowser` constructor, with no `NoClassDefFoundError` and no jsky class in the log.

### SPLAT's native NDF library

SPLAT's JNI layer, `NDFJImpl.c`, now uses C AST only to write the FrameSet that `ndfGtwcs` gives (`nGetAstArray`) and to read the one `ndfPtwcs` is given (`nSetAstArray`).
`readFITSWCS` and `joinWCS`, and the choice between the NDF's WCS and the FITS headers', moved to Java in `NDFJ.getAst(int)`: when the NDF has no WCS component but has a FITS extension, the headers are read through a `FitsChan` and joined, and the NDF's FrameSet is returned whether or not the join succeeds, as C did.
The one deliberate difference is on a failure path: where a failed `datMapV` of the FITS block also stopped the following `ndfGtwcs` in C, which wrote an empty array, the plain NDF FrameSet is used.

- **Built without Fortran**: on macOS the archives go to the linker instead of being extracted member by member, so no Fortran object and no `libgfortran` is pulled in, and a missing symbol fails the link (`-undefined dynamic_lookup` is gone); the other platforms keep the extracting link.
- **`aarch64/splat_libs.jar`** holds `libsplat.jnilib`, `libyaml.dylib` and `libgc.1.dylib` (Boehm GC), all with `@loader_path` install names, ad hoc signed, with a macOS 14.0 deployment target (the floors are 11.0 for the Starlink archives, 12.0 for libyaml and 14.0 for libgc), and the licence texts of libyaml 0.2.5, bdwgc 8.2.8 and HDF5 1.10.4, with a section in `LICENSE.txt`.
  libgc never runs, since `NDFJImpl.c` never calls `starMemInit()`, and libyaml is referenced only by AST's YAML channel; they are shipped so that the library links.
  `install` copies the dylibs and licences too.
- **Tests**: all 31 `Java_..._NDFJ_*` functions the header declares are exported; with no `STARLINK`, `DYLD_*` or PATH, the library loads both by `java.library.path` and through `Loader`'s `<starjava>/lib/aarch64`; the data natives give the values KAPPA's `stats` and `ndftrace` give for `test_stand.sdf`; and the old C path (master's `NDFJImpl.c`, built against Starlink 2025A) and the new Java path give the same FrameSets on six NDFs (`cel_nowcs`, `spec_nowcs`, `hri_nowcs`, `test_stand`, `cel_wcs`, `hri_wcs`), 1,402 and 1,403 lines of output, identical for five, and for `cel_nowcs` differing in the last bits only (the CROTA2 finding under "Discrepancies").
- **Starlink 2025A install defects**, for the user to raise with Starlink: `include/star/mem.h` includes `<gc.h>`, which the install does not ship; `ndf_link` names `-lgc`, but `lib/` has only `libgc.1.dylib`, with no `libgc.dylib` and no `libgc.a`, and no `libyaml.a`; `ndf_link` does not name `-lz`, which `libhdf5.a` needs; and `libgc.1.dylib` and `libyaml-0.2.dylib` have `@rpath/lib/...` install names, unusable outside the Starlink tree.
  The build works around the first with an empty `gc.h` in the build directory when the install has none, and the others with the bundled copies and `-lz`.
- **Untested**: the Linux, Solaris and OSF1 branches of `mk` are as they were, and Mac x86_64 now gets `-arch x86_64` with the archive link; none could be built here.
  The prebuilt `splat_libs.jar` of every other architecture is unchanged and still links `libjniast`.

### SPLAT without JSky

Each use of JSky in SPLAT is replaced: `jsky.util.Logger` by `java.util.logging` (one logger named after each class), `jsky.util.SwingWorker` by `javax.swing.SwingWorker` (a thread for each worker, as JSky's, rather than SwingWorker's shared pool of ten, which workers blocked on a failed query would exhaust), `jsky.util.gui.StatusPanel` by a `StatusPanel` of SPLAT's own, `PrintableJTable` by `JTable.getPrintable`, and the dead Skycat catalogue code is deleted.
`splat/build.xml`, `splat/.properties` and the README no longer name jsky.
SPLAT builds with no JSky and no JAI, its `ant test` passes (`NDFJTest`, 1 test, which loads the aarch64 library), and its sources compile with `javac --release 8`.

- **RA and Dec parsing and the resolved-position text are ports of JSky's rules**, in `splat.util.Sexagesimal`, and are kept deliberately, not replaced by AST's `SkyFrame.unformat` and `SkyFrame.format`.
  AST reads a bare RA number such as `150.5` as hours where SPLAT's fields document decimal degrees, and AST's formats cannot pad the declination degrees as JSky did.
  The parser gives the values and exceptions of JSky's `HMS` and `DMS` on 39 edge cases and 400,000 random inputs, and the formatter gives the text of `WorldCoords.format()` on 1,029,315 position pairs, with no difference in either, tested against Starlink 2025A's `jsky.jar`; the JSky quirk of printing 60 seconds is kept, with a comment.
- **Visible differences**: a printed FITS header follows the on-screen table's layout, where JSky printed text only; and loggers of subclasses of `AbstractServerList` and `AbstractServerPanel`, and the `"debug"` and `"TimeUtilities:"` categories, now log under their class's name.
  Cancelling a worker now always suppresses its results, where JSky's still showed them if a query swallowed the interrupt.
- **The build group**: SPLAT needs `javax.xml.bind` and `javax.activation`, which no other starjava package does, so it is in a new `call_package_ant_jaxb` group (`if="jaxb.present"`), run after `call_package_ant_nojai` and before the JAI packages that depend on it, rather than in `call_package_ant_nojai`, where a plain `ant build` on JDK 11 or later without those jars would fail.
  Without the jars the top-level build succeeds and reports that SPLAT was not built; the README says so, and that treeview and frog, which use SPLAT, then do not build even with JAI.
  On Java 8 both APIs are in the JDK, so SPLAT always builds there.
- Nothing was tried with a display: printing, the look of the indeterminate progress bar in Aqua, and real network queries with Stop; the worker, panel and printable logic ran headless in scratch harnesses.

## The starjava branch

starjava's branch `u/timj/starlink-ast`, 20 commits from master `e3eab2b2f`, not pushed, replaces jniast with an `ast` package and makes SPLAT build and its native library work on arm64:

- the `ast` package ships this library's jar as `ast/src/lib/starlink-ast.jar`, built from astjava `5c5204f`, and installs it as `lib/ast/starlink-ast.jar`, as jetty ships its jar;
- jniast's 13 test classes, with their helpers and resources, moved into `ast/src/testcases` with their history, and 11 assertions are adapted to the recorded departures, each with a comment naming its own (ObjSize 0, `<bad>` for NaN, `AstException` for short arrays, the `mapGet0A` identity, the pure-Java `reportVersions`, C's refusal of a PcdMap without two axes, a Circle's unknown form, a PointList's null element);
- the eight dependents astgui, datanode, frog, hdx, ndx, oldfits, sog and splat, and the top-level build, are repointed at the jar;
- SPLAT's NDFJ passes NDF WCS as text through `nGetAstArray` and `nSetAstArray`, and `NDFJFrameSet` is deleted;
- jniast is removed;
- SPLAT joins NDF and FITS WCS in Java (`NDFJ.getAst`), builds its native NDF library on arm64 macOS without Fortran, and ships it as `splat/src/lib/aarch64/splat_libs.jar`;
- SPLAT drops JSky and JAI: logging, `SwingWorker`, sky position parsing and formatting, the status panel and printing are replaced and the dead catalogue code deleted, and SPLAT moves to a `call_package_ant_jaxb` group of the top-level build, with a README note.

The commits, oldest first, as `git log --oneline master..u/timj/starlink-ast` gives them:

```
5799c7d32 Add the ast package, the pure-Java Starlink AST library
85cb3dda3 Move jniast's tests into the ast package
38d4ad4a8 Build the ast package in place of jniast and repoint its dependents
b4290bbec SPLAT reads and writes NDF WCS as text
34232f439 Remove the jniast package
aefd4c0d0 fixup! Add the ast package, the pure-Java Starlink AST library
d04e68ad7 SPLAT joins NDF and FITS WCS in Java
fc708412d Build SPLAT's native library on arm64 macOS without Fortran
2fef31543 Add SPLAT's native library for aarch64
fed904bcc fixup! SPLAT joins NDF and FITS WCS in Java
0e14fc5f9 fixup! Build SPLAT's native library on arm64 macOS without Fortran
ff53daa73 fixup! Add SPLAT's native library for aarch64
a6df7052e SPLAT logs through java.util.logging
b85c69e0b SPLAT uses javax.swing.SwingWorker
4cdcae7c7 SPLAT parses and formats sky positions without JSky
be0c3fa3a SPLAT drops dead JSky catalogue code and its GUI helpers
e71080101 Build SPLAT without JSky or JAI
ff90d94fc fixup! SPLAT parses and formats sky positions without JSky
11ae679b9 fixup! Build SPLAT without JSky or JAI
a2b5b2fd0 fixup! Build SPLAT without JSky or JAI
```

## Open with the user

The question of `AstObject.pointer` is settled (Decisions of 11 December); what is open is this.

- **Future work: remove SPLAT's dependency on JAXB and `javax.activation`**, which JDK 11 and later do not include, so that SPLAT builds on JDK 11 and later with no extra jar and moves from `call_package_ant_jaxb` to `call_package_ant_nojai`.
  The imports in SPLAT's own sources are three: `javax.xml.bind.JAXBException` in `splat/src/main/uk/ac/starlink/splat/vamdc/XSAMSParser.java:10` and `VAMDCLib.java:11`, and `javax.activation.MimeType` in `splat/src/main/uk/ac/starlink/splat/data/SpecDataFactory.java:44`.
  They are not the whole dependency: five of the six VAMDC jars in `splat/src/lib/contrib` (all but `Dictionaries-12.07.jar`) contain compiled references to `javax/xml/bind`, and `XSAMSParser` unmarshals through `org.vamdc.xsams.io.JAXBContextFactory`, so the VAMDC code needs JAXB at run time, and removing the build dependency means replacing or isolating that code, not only the imports.
  Until then SPLAT builds on JDK 11 and later only with the two jars on `CLASSPATH`.
- **The rest of SPLAT by hand**: the user has opened an NDF and seen it plotted (above), and astgui's TestPlotConfigFrame ran; the plan's other checks for SPLAT remain: name resolution filling RA and Dec, RA typed as decimal degrees and as `hh:mm:ss`, Stop during an SSAP query, the line browser's SLAP query, the progress panel's animation and Stop, File > Print of the FITS header viewer, and Customise metadata in the SSAP browser.
  `tools/starjava-check.sh run splat` gives SPLAT starjava's prebuilt native libraries for the machine through `java.library.path`, since a tree run from its build directories has no `lib/<arch>` for `Loader`.
  What it finds is to be fixed with a test, or named as follow-up work if it is large.
- **The Starlink 2025A install defects** (under "SPLAT's native NDF library") are to be raised with Starlink.
- **Other native platforms are untested**: the prebuilt `splat_libs.jar` of every architecture but aarch64 still links `libjniast`, which nothing installs any more, so SPLAT logs "No native NDF support available" there and falls back to NDX and JNIHDS until they are rebuilt with the changed `splat_libraries`, `mk` and makefile; the Linux, Solaris and OSF1 branches of `mk` were not changed in principle and could not be built here.
- **The possible work on Treeview and SOG** in the user's JSky plan (sections 2 and 3) is not done.
  sog and treeview cannot be built here for want of JAI, so the edits to sog are checked by reading only.
- **JSky's rules in SPLAT's sky position parsing and formatting** are kept for now; replacing them with AST's `SkyFrame.format` and `unformat` would change what the fields accept and show (under "SPLAT without JSky").
- **starjava's full Javadoc no longer covers `uk.ac.starlink.ast`**: the `ast` package has no sources, and its `jniast/build/java` packageset is removed from the top-level `build.xml`; this library builds its own Javadoc.

## Discrepancies

`docs/rust-c-differences.md` has a new section, "XmlChan: STC-X", with C's, Rust's and Java's behaviour in each case; these are the ones where Java and Rust differ, or that the Rust port may want to look at.

- **Java departs from Rust to follow C**: `ElemListD` cuts trailing characters with `astChrLen`, as C does, where Rust trims only white space; `BoxReader` makes C's unused copy of the Frame, so it fails where setting the units on the copy fails; the observatory PointList is shared as C's clone, where Rust copies it; the settings the readers give the Regions go as C's text through `regSetAttrib`, which lowercases the name as C's does, where Rust rebuilds them with types of its own; and a processing instruction is quoted as C quotes it.
- **Java departs from both**: the five teststc documents that use `reg` undeclared are refused; `eraGc2gd`'s failure, which cannot happen for WGS84, is AST__INTER, where C ignores it and Rust panics.
- **Rust and Java depart from C alike**: the V1.30 refusal; the reference position formatted on the right axes; the crashes and unset reads not mirrored; the order an Stc reader takes its elements back in, which Rust's `stc.rs` says is C's; the `<Equinox>` text, `definedby` and the cuts before a character.
- **The Java-only Box-corner licences** of `teststc-eg5` and `jniast-m81kpno`, from Java's elementary functions, within C's own spread between builds.
- **jniast**: arrays shorter than needed give `AstException`, and `mapGet0A` returns the stored Object; both now have entries.
- **A FitsChan last-bit difference from C on a CROTA2 TAN header**, found comparing SPLAT's old and new FITS paths on `cel_nowcs` (RA---TAN/DEC--TAN, CRVAL 49.9507 and 41.5117, CROTA2 12): two elements of the 3x3 MatrixMap of `WcsNative`, and their inverse copies, differ from C, M6 being -0.74882039582664717 in C and -0.74882039582664706 in Java, and M2 0.48182587221650836 and 0.48182587221650824, all other elements being identical.
  The cause is `sin(deltap - pi/2)` in `MtrRot`'s second call (`fitschan.c:39615`, `FitsWcsCelestial.java:619`): the argument and the formula agree, and macOS libm's `sin` gives -0x1.7f65630d4e737p-1, 0.56 ulp from the exact value, where Java's `Math.sin` and `StrictMath.sin` give the correctly rounded -0x1.7f65630d4e736p-1, 0.44 ulp from it.
  It is the same cause as `iwc_on_alt` in `FitsChanCursorOracleTest`; there is no library change, since matching the macOS value means replacing `Math.sin`, which C does not do, and no fixture covers a CROTA2 TAN header.
  Rust gives C's value here because it calls the same libm.

The section "Rust's departures from C that Java follows" is brought up to Rust's fifteen.

## C bugs for upstream

For the user to send; none is sent.
Each has an entry in `docs/c-library-bugs.md` and a reproducer listed in `docs/c-library-bugs/README.md`.

1. **Five teststc STC-X documents use the prefix `reg` without declaring it**: `ast_tester/fixtures/programs/teststc/teststc_eg6.xml` to `teststc_eg10.xml`, and their corpus copies `xml/ivoa/teststc-eg6.xml` to `teststc-eg10.xml`, break Namespaces in XML 1.0 §5, NSC Prefix Declared; the fix is to add `xmlns:reg="http://www.ivoa.net/xml/STC/STCregion/v1.20"` to each root element, with which C reads the same Objects.
   Reproducer `teststc_undeclared_reg.sh` (`xmllint`).
   The user asked for this one to be reported.
2. **STC-X `AstroCoordAreaReader` formats the reference position with the value and axis of `astFormat` swapped** (`xmlchan.c:964`, `:969`); reproducer `src/test/resources/probes/stcx_refpos_probe.c` and its output.
3. **The STC-X readers give a per-axis unit list such as `deg deg` to the unit mapper whole**, which changes the Circles of `teststc-eg7` and `teststc-eg8`; reproducer `src/test/resources/probes/stcx_unit_list_probe.c`.
4. **The STC-X readers crash on a `<Name>` with no character data and on an `<Error2PA>` without a `<PosAngle>`**; reproducer `stcx_reader_defects`, new, which reads a corpus document with text replaced, giving a SEGV in each case on the sanitiser build of the pin.
5. **STC-X `RedshiftSys` tests for an angular unit with its `strstr` arguments the other way round**; the same reproducer.
6. **STC-X `AstronTimeReader` takes an `<MJDTime>` or `<JDTime>` in the unit of the `<Time>` that holds it**; reproducer `stcx_reader_values time`.
7. **STC-X `PolygonReader` reads a Polygon across longitude zero as the rest of the band**; reproducer `stcx_reader_values polygon`.
8. **STC-X `AstroCoordsReader` crashes on a name that is not on the first axis**; reproducer `stcx_reader_values name`.

The second to the fifth are in Rust's quirks file too, the first two of them as its upstream candidates; the last three, found in review of the pull request, are not; the smaller oddities it records (the unit given to the first axis only, a NULL unit, message typos) are in `docs/rust-c-differences.md` only.
`docs/c-library-bugs.md` has 67 open entries, where it had 59.

## Checks run

| Check | Result |
| --- | --- |
| `mvn verify` on JDK 25 (Error Prone, Checkstyle, PMD, tests, Spotless) | BUILD SUCCESS, 6,058 tests, 0 failures, 0 errors, 0 skipped; also with `reference/starjava` moved aside |
| `mvn test -Djvm=/opt/homebrew/opt/openjdk@27/bin/java` | BUILD SUCCESS, 6,053 tests, 0 failures, 0 errors, 0 skipped (27.0.1.1) |
| `prek run --all-files` | every hook passed |
| `tools/starjava-check.sh check` (Task 10), jniast layout | exit 2: all passed but SPLAT, not built for want of JAI, JAXB and `javax.activation`; 11 failures, all expected |
| `tools/starjava-check.sh check ../starjava` (Task 15), `ast` layout, JAXB and `javax.activation` on `CLASSPATH` | exit 0, "starjava check passed": all 13 test classes pass, ndx, hds, oldfits, datanode, astgui and SPLAT build against the jar, and it reports that the tracked jar differs from astjava's current jar, which has moved on from `5c5204f` |
| the same without those jars | exit 2: "SPLAT was not built: these are not on CLASSPATH: javax.xml.bind.JAXBContext javax.activation.DataSource" |
| `ant clean build test` in starjava's `ast` | BUILD SUCCESSFUL: 13 classes, 81 tests, 0 failures, 0 errors |
| `ant clean build` in hdx, astgui, ndx, hds, oldfits, datanode and frog | BUILD SUCCESSFUL (frog with hapi and topcat built and bsh on its class path); sog and treeview blocked by JAI |
| `ant clean build` in SPLAT with JAXB and `javax.activation` on `CLASSPATH`, no JSky, no JAI | BUILD SUCCESSFUL, 307 sources, only the existing warnings |
| `ant test` in SPLAT | `NDFJTest`: 1 test, 0 failures, 0 errors |
| top-level `ant build` in starjava, with and without the two jars | BUILD SUCCESSFUL both ways; without them "JAXB or javax.activation not present; SPLAT was not built" |
| SPLAT's sources with `javac --release 8` | exit 0, 0 errors |
| SPLAT's native library: exports, loading with no environment, six NDFs against the old C path | 31 of 31 functions exported; loads both ways; five NDFs identical, `cel_nowcs` last bits only |
| Sky position parser and formatter against JSky 2025A's `jsky.jar` | 0 differences in 39 edge cases and 400,000 random parsings, and 1,029,315 formatted position pairs |
| The phase's reproducers on the sanitiser build of `25a8d20c` | as each entry records |
| Java 8 | not run locally (no Java 8 runtime); the library is compiled `--release 8`; CI confirms the corner licence of `teststc-eg5` and `jniast-m81kpno` |

## Gaps and risks

- **The rest of SPLAT by hand**, the JAXB dependency, the Starlink install defects and the untested native platforms, as "Open with the user" says.
- **The ungated readers** are held only by Rust's tests, whose expected values were read from C's code, not run in C.
- **The staleness check of the corner licences** is macOS aarch64 only; Java 8 on Linux x86-64 moved three more pairs of lines of `teststc-eg5` and `jniast-m81kpno`, now licensed, and another runtime could move others.
- **The CROTA2 header** has no test: no fixture holds one, so the difference from C under "Discrepancies" is covered by no test.
- **SPLAT's output**: the printed FITS header layout and the loggers' names changed, and nothing of SPLAT's GUI was run on a display.
- **Left as they are, by the final review's rulings**:
  - `GetTag`'s removal of `definedby` is not ported, as in phase 14; the NATIVE messages keep the attribute, as Rust's do.
  - The test helper `Ellipse.baseEllipsePars` stays.
  - The ISO time's character count against C's byte count is not told apart.
  - `chrSplit` is shared from `FitsFsetToStore`.
  - The licence comparison of the Box corners has no `LIBM_ATOL` floor and is looser about white space than Rust's.
  - `roundTripMatches` has no check that a dump's trailing newline agrees, because `CValues.lines` drops the final empty line on both sides.
  - The jniast-layout expected failures are listed for each test method, not each assertion.
  - `redshiftSys` and `scanIvoaElement` mix `Report(FAILURE)` with `throw fail`.
  - The AST version constants report 9.5.0, the last release, where C at the pin is a 9.6.0 development version.
- **The `ast` package's jar** is the one built from `5c5204f`; it must be rebuilt and copied into `ast/src/lib` when this library changes.
- **The aarch64 `splat_libs.jar`** is built from Starlink 2025A and ships two third-party dylibs with their licences; the makefile's licence-name `sed` would mangle a future library name containing `-digit` or `.digit`, and the `getAst` fallback's `catch` was not exercised by injection.
- **The starjava branch** is not pushed, and `java-ast-port-evidence.md` in its working tree is untracked and not part of it.
