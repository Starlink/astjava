# Phase 15: XmlChan's STC-X reader, and jniast in starjava — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task.
> Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** XmlChan reads STC-X V1.20 documents to the Stc Regions C reads, with C's warnings and errors, and starjava's jniast tests, SPLAT and astgui run on the `starlink-ast` jar.

**Architecture:** Rust's `channel/xmlchan/ivoa/` module (Rust `f152fb0f`), itself one function per C reader of `xmlchan.c`, is ported function for function into package-private classes beside `XmlChan`, plugged into the IVOA branch phase 14 left in `XmlChan.isUsable` and `XmlChan.makeObject`, on phase 14's tokenizer and `XmlElement` tree.
The C corpus's `ivoa` rows gate the readers; Rust's tests, `teststc.c`, `testcorruptinput.c`'s STC-X cases and jniast's `StcTest` are translated; a shell script runs jniast's own tests and builds SPLAT and astgui in `../starjava` on the jar.

**Tech Stack:** Java 8 (`--release 8`), JUnit 5, Maven on JDK 21 to 26; Ant and starjava's JUnit 3 for the integration check; bash.

**Spec:** `docs/superpowers/specs/2026-12-11-pure-java-ast-phase15-stcx-design.md`

## Global Constraints

- Everything in `CLAUDE.md`: Java 8 language and APIs, no runtime dependencies, every `switch` with a `default`, every `instanceof`/`if` chain standing in for a Rust `match` ending in an `else` that throws `AstException` with `AST__INTER`, `// MODERN-JAVA(<version>):` where a later Java would simplify, British spelling, one sentence per line in Markdown.
- Rust at `f152fb0f` is the source to port from; C at `25a8d20c` is the authority; every ported function carries `// C: xmlchan.c <Function> (:<lines>)` provenance at the `25a8d20c` line numbers.
- Expected test values come from C (corpus files, `teststc.c`'s checks, probe output) or, for Rust's in-module tests, from the value Rust's test states with its provenance comment kept; never from running Rust.
- No new STC-X test documents are written to raise coverage; only the corpus's documents and the documents inline in Rust's tests are used.
- The V1.30 refusal (namespace containing `stc-v1.30`) is AST__BADIN with Rust's text, read from `ivoa/mod.rs` `v1_30_refusal`, before any reader runs.
- No tracked file in `../starjava` is modified by the integration script; jniast's jar is always restored.
- Build: `export JAVA_HOME=/opt/homebrew/opt/openjdk@25/libexec/openjdk.jdk/Contents/Home` (no JDK 21 on this machine); `mvn verify` must pass at every commit.
- Fixes to an earlier commit on the branch use `git commit --fixup <sha>`; branch `u/timj/stcx`; never push.

## Review Focus

1. **A document read with Skip 1 that holds an STC-X element after an AST one, or the reverse**: each read returns the next Object and the format default follows the element read (pinned in Task 2's `ivoaThenNativeAtSkip1ReadsBoth`).
2. **A warning-only document read twice through one XmlChan**: the second read's warnings are its own, not appended to the first's (Task 2, `warningsAreClearedBetweenReads`).
3. **A Strict read that fails**: the XmlChan's format default is restored as phase 14 restores it on any failed read, and the next read works (Task 2, `aFailedStrictReadLeavesTheChannelUsable`).
4. **An STC-X document arriving through `XAstReader.makeAst(Element)`**: jniast's helper sets the AST namespace on the copy it serialises; an STC element must still read as STC-X (Task 9, `xastReaderReadsAnStcElement`, expected Object the corpus's `teststc-eg1.native`).
5. **An Stc read from STC-X written back through a Channel and read again**: the dump read back is the C library's (Task 9, `everyIvoaRowRoundTripsThroughAChannel`, comparing with the output of the probe `src/test/resources/probes/stcx_roundtrip_probe.c`), not the row's `.native`, since C's round trip does not give the `.native` either: `stc.c` `Load` stores each AstroCoords Region again with its comment, adding `Com` items and raising `MemCnt`, and `polygon.c` `Load` reads `teststc-eg10`'s Polygon back negated with its vertices reversed.

---

### Task 1: Move the pins, and MathMap transforming in place

**Files:**
- Modify: `reference/starlink-ast` (submodule, to `25a8d20c`), `reference/starlink-ast-rs` (to `f152fb0f`)
- Modify: `src/main/java/uk/ac/starlink/ast/MathMap.java` (`transformInto`, `:838`) if the test fails
- Test: `src/test/java/uk/ac/starlink/ast/MathMapTest.java`
- Modify: any existing test that reads a teststc document by its old extension-less name (none found by `rg teststc src/test`; recheck after the move)

**Interfaces:**
- Produces: nothing new; later tasks read fixtures at `25a8d20c`.

- [ ] **Step 1: Move both submodules** (`git -C reference/starlink-ast checkout 25a8d20c`, `git -C reference/starlink-ast-rs checkout f152fb0f`), and confirm `git -C reference/starlink-ast-rs ls-tree HEAD reference/starlink-ast` prints `25a8d20c…`.
- [ ] **Step 2: Run** `mvn verify`; expect PASS (the existing XML corpus test must ignore or not yet see `kind=ivoa` rows; if it fails on parsing `kind=ivoa` or `strict=`, make it list those rows as pending with the reason "STC-X reader, Task 8" so the build stays green, and remove the listing in Task 8).
- [ ] **Step 3: Write the failing tests**: translate `testmathmap`'s in-place cases from `ast_tester/testmathmap.c` at `25a8d20c` (added by `69fd1e7b`) into `MathMapTest` as `inPlaceTransformsMatchOutOfPlace…` tests: `tran1` with the same array for in and out for a MathMap whose expressions hold constants (both directions), the MathMap `convert` gives between Frames with active units `deg deg` → `rad` (both directions), a MathMap with an intermediate result; `tranN` in place for two inputs and two outputs each using both inputs (both directions); `tran2` with the first output array the second input array, and with the two outputs the two inputs swapped; each asserting the in-place result equals the out-of-place one exactly.
- [ ] **Step 4: Run** `mvn test -Dtest=MathMapTest`; if they pass, Java has no aliasing bug: record that in the phase report and go to Step 6.
- [ ] **Step 5: Port C's fix** to `MathMap.transformInto`: evaluate each output array that is also an input array into workspace and copy it after every function is evaluated (C `69fd1e7b`, `mathmap.c` `Transform`); run Step 4 again, expect PASS.
- [ ] **Step 6: Commit** "Move the pins to C 25a8d20c and Rust f152fb0f" (with the MathMap tests, and the fix if needed, as a separate commit "MathMap: give the same results when transforming in place").

### Task 2: The `ivoa` corpus kind and the `strict` field

**Files:**
- Modify: `src/test/java/uk/ac/starlink/ast/XmlChanCorpusTest.java`
- Test: same file

**Interfaces:**
- Consumes: the corpus grammar in `ast_tester/fixtures/xml/README.md` at `25a8d20c`: `<name> kind=object|rejected|wrapped|ivoa [skip=0|1] [strict=0|1] [format=native|quoted|ivoa] [n=<count>]`; an `ivoa` row's files are `ivoa/<name>.xml`, `.native`, `.warnings`.
- Produces: `Kind.IVOA`; `Row.strict` (`Integer`, null when the row does not give it, and then Strict is not set); a list `IVOA_PENDING` of (row, reason), every row listed with reason "STC-X reader, Task 8" until Task 8 empties it; `IVOA_EXCLUDED`, empty, with a companion test that each entry has a reason and an existing row.

- [ ] **Step 1: Write the tests**: `everyIvoaDocumentReadsToItsDumpAndWarnings` (for each non-pending `ivoa` row: an XmlChan with the row's Skip, Strict and format reads `ivoa/<name>.xml` to one Object, whose dump through a default Channel equals `<name>.native` by the corpus comparison the object rows use, `String.join` of `warnings()` texts each followed by `\n` equals `<name>.warnings` exactly, and the next read returns null with no error); extend `everyRowHasItsFilesAndEveryFileItsRow` to `ivoa/`; `rejected` rows honour `strict`; `ivoaThenNativeAtSkip1ReadsBoth`, `warningsAreClearedBetweenReads` and `aFailedStrictReadLeavesTheChannelUsable` (Review Focus 1–3), disabled with `@Disabled("STC-X reader, Task 8")` until Task 8, using `teststc-eg1.xml` (whose `.warnings` has five lines) and `zoommap.plain.xml` for the AST element.
- [ ] **Step 2: Run** `mvn test -Dtest=XmlChanCorpusTest`; expect PASS with every `ivoa` row pending and the four new `rejected` rows (`teststc-eg1-strict`, `stc-long-unit`, `stc-long-timescale`, `stc-long-time`) pending too.
- [ ] **Step 3: Commit** "Read the ivoa rows and the strict field of the XML corpus".

### Task 3: Dispatch, Report and the shared helpers

**Files:**
- Create: `src/main/java/uk/ac/starlink/ast/IvoaReader.java` (Rust `ivoa/mod.rs`: `StcxVersion`, `IvoaClass`, `findIvoaClass`, `noReader`, `v130Refusal`, `report`, `fail`, `getTag`, `scanIvoaElement`, `findElement`, `attrValueD/I/B`, `elemValueD`, `elemListD`, `fillAndLims`), `src/main/java/uk/ac/starlink/ast/IvoaScan.java`
- Modify: `src/main/java/uk/ac/starlink/ast/XmlElement.java` (the queries Rust added to `tree.rs` in `f3d1870c..f152fb0f`: `attribute(String)`, `childElements()`, `text()`, `nitem()`, `item(int)`, `format()` for an item, `isWhite()`/`isBlack()` for a character-data item, and `tag()` if not already present), `XmlObjectReader.java` (`isIvoaNamespace` moves into `IvoaReader`), `XmlChan.java` (`isUsable`, `makeObject`), `Channel.java` (`addWarning` taking the class name, as Rust's `channel/base.rs` `add_warning`)
- Test: `src/test/java/uk/ac/starlink/ast/IvoaReaderTest.java`

**Interfaces:**
- Produces:
  - `enum StcxVersion { V1_20, V1_30 }` nested in `IvoaReader`; `static StcxVersion stcxVersion(String uri)` returning null for a non-IVOA URI.
  - `interface IvoaReader.Reader { AstObject read(XmlChan chan, XmlElement elem); }` and `static final class IvoaClass { final boolean ivoa; final StcxVersion version; final Reader reader; }` (reader null for a name without one).
  - `static IvoaClass findIvoaClass(XmlElement elem)`, mapping the ten names of Rust's table to readers Tasks 4 and 8 provide; until then the table holds the names with readers that throw `noReader(elem)`.
  - `enum Severity { WARNING, FAILURE }`; `void XmlChan.report(XmlElement elem, IvoaReader.Severity severity, String msg)` and `AstException XmlChan.fail(XmlElement elem, String msg)` with C's two formats (`astRead(XmlChan): Warning whilst reading <article> <name> element: <msg>`; AST__BADIN `astRead(XmlChan): Failed to read <tag> element: <msg>`), the 199-byte message and 200-byte tag cuts of Rust's `c_buffer` and `truncate_bytes`.
  - `IvoaScan scanIvoaElement(XmlChan chan, XmlElement elem, String[] names, int[] min, int[] max)` with `List<XmlElement> get(int i)`; the helpers with Rust's parameters, C's out-parameters as return values.
  - `XmlChan.isUsable`: usable when `findIvoaClass` gives a reader, format default IVOA whenever `ivoa`; `makeObject`: V1_30 → `throw v130Refusal(uri)`, a reader → its Object with the element treated as consumed (no leftover report), no reader → phase 14's AST__INTER text unchanged.

- [ ] **Step 1: Write the failing tests**: translate every `#[test]` of Rust `ivoa/mod.rs` (`stcx_version_of_the_three_v1_20_uris_and_the_loose_match` … `items_format_as_c_formats_them`) into `IvoaReaderTest`, same assertions and texts; and the IVOA tests of Rust `tests/test_xmlchan.rs` `mod ivoa` that need no reader (`a_native_document_read_as_ivoa_is_still_an_internal_error`, both V1.30 refusals at Skip 0 and Skip 1 using `ivoa/teststc-eg4.xml` with the namespace replaced as Rust does).
- [ ] **Step 2: Run** `mvn test -Dtest=IvoaReaderTest`; expect compile failure.
- [ ] **Step 3: Implement** as the Interfaces block says, porting from Rust `ivoa/mod.rs` and the `tree.rs`, `base.rs` and `xmlchan/mod.rs` changes of `f3d1870c..f152fb0f`.
- [ ] **Step 4: Run** `mvn verify`; expect PASS, phase 14's XmlChan tests unchanged.
- [ ] **Step 5: Commit** "Dispatch IVOA elements by name and version, with Report and the STC-X helpers".

### Task 4: AstroCoordSystem and the Time, Space, Spectral and Redshift frames

**Files:**
- Create: `src/main/java/uk/ac/starlink/ast/IvoaFrames.java` (Rust `ivoa/frames.rs`)
- Modify: `IvoaReader.findIvoaClass` table (AstroCoordSystem, TimeFrame, SpaceFrame, SpectralFrame, RedshiftFrame)
- Test: `src/test/java/uk/ac/starlink/ast/IvoaFramesTest.java`

**Interfaces:**
- Consumes: Task 3's helpers and `report`/`fail`.
- Produces: `static Frame astroCoordSystemReader(XmlChan, XmlElement)` (a CmpFrame of the frames present), `static TimeFrame timeFrameReader(...)`, `static String timeScaleReader(...)` returning the TimeScale name, `static SkyFrame spaceFrameReader(...)`, `static String specSys(XmlChan, XmlElement, String unit)` (SpecFrame System), `static SpecFrame spectralFrameReader(...)`, `static SpecFrame redshiftFrameReader(...)`, `static String redshiftSys(...)`; each top-level `*Object` wrapper is the `Reader` in the table.

- [ ] **Step 1: Write the failing tests**: translate every `#[test]` of Rust `frames.rs` (`eg1_time_frame_is_tt` … `an_astro_coord_system_with_no_frames_fails`), reading documents from `ast_tester/fixtures/xml/ivoa/` as Rust's `fixture` helper does.
- [ ] **Step 2: Run** `mvn test -Dtest=IvoaFramesTest`; expect compile failure.
- [ ] **Step 3: Implement** from Rust `frames.rs`; any SpecFrame or SkyFrame setter the readers need and Java lacks is added package-private.
- [ ] **Step 4: Run** `mvn verify`; expect PASS.
- [ ] **Step 5: Commit** "Read STC-X AstroCoordSystem and its Time, Space, Spectral and Redshift frames".

### Task 5: The Region readers

**Files:**
- Create: `src/main/java/uk/ac/starlink/ast/IvoaRegions.java` (Rust `ivoa/regions.rs`: `regionReader`, `stcRegionReader`, `allSkyReader`, `boxReader`, `circleReader`, `constraintReader`, `convexReader`, `coord2VecIntervalReader`, `coord3VecIntervalReader`, `coordScalarIntervalReader`, `ellipseReader`, `intersectionReader`, `negationReader`, `polygonReader`, `vertexReader`, `positionIntervalReader`, `sphereReader`, `unionReader`, `timeIntervalReader`, `spectralIntervalReader`, `redshiftIntervalReader`)
- Test: `src/test/java/uk/ac/starlink/ast/IvoaRegionsTest.java`

**Interfaces:**
- Consumes: Task 3, Task 4's frames.
- Produces: `static Region regionReader(XmlChan chan, XmlElement elem, Frame frm)` and each reader with Rust's parameters, a Region (or for `vertexReader` a `double[]` of `{shape, lon, lat}` as Rust's tuple), the Frame passed in.

- [ ] **Step 1: Write the failing tests**: translate every `#[test]` of Rust `regions.rs` (`eg1_time_interval_bounds` … `ungated_coord3vec_interval`), each with Rust's inline documents and its provenance comment.
- [ ] **Step 2: Run** `mvn test -Dtest=IvoaRegionsTest`; expect compile failure.
- [ ] **Step 3: Implement** from Rust `regions.rs`.
- [ ] **Step 4: Run** `mvn verify`; expect PASS.
- [ ] **Step 5: Commit** "Read STC-X Regions".

### Task 6: AstroCoordArea

**Files:**
- Create: `src/main/java/uk/ac/starlink/ast/IvoaCoordArea.java` (Rust `ivoa/coord_area.rs`)
- Modify: `src/main/java/uk/ac/starlink/ast/SpecFrame.java` (a package-private `setRestFreq(double value, String unit)` from Rust's `set_rest_freq_in` and `rest_freq_hz` if `setRestFreq(String)` does not already share that code path; refactor so both share one conversion)
- Create: `src/test/resources/probes/stcx_refpos_probe.c`, `stcx_unit_list_probe.c` (from Rust `tools/oracle_fixtures/`, with the recipe block `tools/probes.sh` reads) and their recorded `.out` files
- Test: `src/test/java/uk/ac/starlink/ast/IvoaCoordAreaTest.java`

**Interfaces:**
- Consumes: Tasks 3–5.
- Produces: `static Region astroCoordAreaReader(XmlChan chan, XmlElement elem, Frame frm, Region[][] ancs, int nanc)` with Rust's semantics (a Prism of the component intervals, or a NullRegion when absent), and `static String fmtG(double)`.

- [ ] **Step 1: Run the probes**: `tools/probes.sh build 25a8d20c <dir>` then `tools/probes.sh run <dir> stcx_refpos_probe stcx_unit_list_probe`; record their `.out`.
- [ ] **Step 2: Write the failing tests**: translate every `#[test]` of Rust `coord_area.rs`, and assert `a_single_sky_position_far_from_the_origin_is_the_reference_position`'s RefRA and RefDec against the recorded `stcx_refpos_probe.out`.
- [ ] **Step 3: Run** `mvn test -Dtest=IvoaCoordAreaTest`; expect compile failure.
- [ ] **Step 4: Implement** from Rust `coord_area.rs`.
- [ ] **Step 5: Run** `mvn verify`; expect PASS.
- [ ] **Step 6: Commit** "Read STC-X AstroCoordArea".

### Task 7: AstroCoords and its position, time, spectral and redshift values

**Files:**
- Create: `src/main/java/uk/ac/starlink/ast/IvoaCoords.java` (Rust `ivoa/coords.rs`: `astronTimeReader`, `makeMjd`, `posAngleReader`, `astroCoordsReader`, `makePos2d`, `position2dReader`, `error2paReader`, `timeReader`, `spectralReader`, `redshiftReader`, `reCentreAnc`)
- Test: `src/test/java/uk/ac/starlink/ast/IvoaCoordsTest.java`

**Interfaces:**
- Consumes: Tasks 3–6; `Stc`'s AstroCoords KeyMap keys (`Stc.AST__STCNAME`, `AST__STCVALUE`, `AST__STCERROR`, `AST__STCRES`, `AST__STCSIZE`, `AST__STCPIXSZ`).
- Produces: `static KeyMap astroCoordsReader(XmlChan chan, XmlElement elem, Frame frm, Region[][] ancs, int nanc)` and `static void reCentreAnc(Region region, int nanc, Region[][] ancs)`.

- [ ] **Step 1: Write the failing tests**: translate every `#[test]` of Rust `coords.rs` (`eg1_start_time_sets_the_time_origin` … `a_lone_time_frame_takes_the_system_and_time_origin`), with `a_spectral_unit_of_300_characters_fails_as_badin` and `a_time_of_300_characters_fails_as_badin` asserting C's messages.
- [ ] **Step 2: Run** `mvn test -Dtest=IvoaCoordsTest`; expect compile failure.
- [ ] **Step 3: Implement** from Rust `coords.rs`.
- [ ] **Step 4: Run** `mvn verify`; expect PASS.
- [ ] **Step 5: Commit** "Read STC-X AstroCoords and their values".

### Task 8: The Stc readers, and the corpus gate

**Files:**
- Create: `src/main/java/uk/ac/starlink/ast/IvoaStc.java` (Rust `ivoa/stc.rs`: `stcMetadataReader`, `obsDataLocationReader`, `observatoryLocationReader`)
- Modify: `StcObsDataLocation.java` (package-private setter of its observatory PointList, Rust's `StcBuilder::obs`, C's `astStcSetObs`, if Java lacks one); `IvoaReader.findIvoaClass` table (STCResourceProfile, SearchLocation, CatalogEntryLocation, ObservationLocation → `stcMetadataReader`; ObsDataLocation → `obsDataLocationReader`); `XmlChanCorpusTest` (empty `IVOA_PENDING`, enable Task 2's disabled tests; add `IVOA_READERS_GATED` and `IVOA_READERS_UNGATED` copied from Rust `tests/test_xmlchan_corpus.rs:138-200` with the test that scans every corpus `.xml` for element names and fails when an ungated reader's element appears or a gated reader's element is absent); `XmlChan.java` Javadoc (IVOA is read; Strict and ReportLevel; V1.30 refused where C reads it)
- Test: `src/test/java/uk/ac/starlink/ast/IvoaStcTest.java`, `XmlChanCorpusTest.java`

**Interfaces:**
- Consumes: Tasks 3–7.
- Produces: `static AstObject stcMetadataReader(XmlChan, XmlElement)` returning the Stc subclass named by the element; `static AstObject obsDataLocationReader(XmlChan, XmlElement)` returning an `StcObsDataLocation`.

- [ ] **Step 1: Write the failing tests**: translate every `#[test]` of Rust `stc.rs`, and the remaining IVOA tests of Rust `tests/test_xmlchan.rs` `mod ivoa` (`an_stc_resource_profile_without_an_astro_coord_system_fails_as_c_fails` and the rest); empty `IVOA_PENDING`.
- [ ] **Step 2: Run** `mvn test -Dtest='IvoaStcTest,XmlChanCorpusTest,XmlChan*'`; expect failures.
- [ ] **Step 3: Implement** from Rust `stc.rs`, and wire the table.
- [ ] **Step 4: Run** `mvn verify`; expect PASS with all 13 `ivoa` rows and the four new `rejected` rows passing and nothing pending or excluded; a row that fails is diagnosed against Rust and C, never listed.
- [ ] **Step 5: Commit** "Read STC-X documents into Stc Regions and hold them to the IVOA corpus".

### Task 9: teststc, testcorruptinput, jniast's StcTest and the remaining Rust tests

**Files:**
- Create: `src/test/java/uk/ac/starlink/ast/TestStcCTest.java` (translation of `ast_tester/teststc.c` at `25a8d20c`)
- Modify: `src/test/java/uk/ac/starlink/ast/CorruptInputTest.java` (STC-X cases of `testcorruptinput.c:1359-1500`), `StcTest.java` (`testReads`, `testChandra`, class Javadoc), `src/test/java/uk/ac/starlink/ast/xml/XAstTest.java` (Review Focus 4), `XmlChanCorpusTest.java` (Review Focus 5)
- Modify: main code only where a test exposes a defect

**Interfaces:**
- Consumes: the public API only (`XmlChan`, `Stc` subclasses, `Region`, `Channel`).

- [ ] **Step 1: Write the tests**:
  - `TestStcCTest`: every check of `teststc.c` (252 `stopit` checks and 9 `checkdump` calls across Examples 1–5, 1b and `misc`), reading `ast_tester/fixtures/programs/teststc/teststc_eg<N>.xml`, each check's expected value as `teststc.c` states it; use Rust `tests/test_stc.rs` (39 functions) for structure only.
  - `CorruptInputTest`: Rust `test_corruptinput.rs`'s `stc_*` tests, which read `ivoa/corruptinput-stc.xml` and the three `rejected/stc-long-*.xml` documents, asserting the `.error` messages.
  - `StcTest.testReads` and `testChandra` from jniast `StcTest.java:41-120`, reading `reference/starjava/jniast/src/testcases/uk/ac/starlink/ast/ChandraSTCResource.xml` and `M81KPNO.xml`.
  - `XAstTest.xastReaderReadsAnStcElement`: parse `ivoa/teststc-eg1.xml` with the JDK, `new XAstReader().makeAst(doc.getDocumentElement())`, dump equals `ivoa/teststc-eg1.native`.
  - `XmlChanCorpusTest.everyIvoaRowRoundTripsThroughAChannel`: each `ivoa` row's Object written through a Channel and read back dumps as C's does, the output of the probe `stcx_roundtrip_probe.c` (Review Focus 5 says why that is not `<name>.native`).
- [ ] **Step 2: Run** `mvn test -Dtest='TestStcCTest,CorruptInputTest,StcTest,XAstTest,XmlChanCorpusTest'`; fix each failure in main code against C and Rust; a C bug found goes in `docs/c-library-bugs.md` with a reproducer.
- [ ] **Step 3: Run** `mvn verify`; expect PASS.
- [ ] **Step 4: Commit** "Port teststc, the STC-X corruption cases and jniast's StcTest".

### Task 10: The starjava integration check

**Files:**
- Create: `tools/starjava-check.sh`
- Modify: `CLAUDE.md` (one line under "Environment and commands" naming the script and its three modes)

**Interfaces:**
- Produces: `tools/starjava-check.sh [check | run splat | run astgui] [starjava-dir]`, default `check` and `../starjava`.

- [ ] **Step 1: Write the script**: `set -euo pipefail`; build the jar with `mvn -q -DskipTests package` (JAVA_HOME as Global Constraints); in starjava, build util, jniast, splat, astgui and their dependencies with Ant as their `build.xml` files require (work out the list and order from `ant -p` and their classpath sections; `star.dir` defaults to `${basedir}/../../`, so pass `-Dstar.dir=<starjava-dir>/..`-style overrides only if the build needs them); save `jniast/lib/jniast/jniast.jar` to a temporary file and install a `trap` that restores it on `EXIT`; copy `target/starlink-ast-*.jar` over it.
  `check` then compiles `jniast/src/testcases` into a temporary directory with `javac -cp <astjava jar>:<util jar>:<junit jar>` and runs every class matching `*Test*` except `uk/ac/starlink/TestCase` with `junit.textui.TestRunner`, `-Djava.awt.headless=true`, printing each class's result and exiting non-zero if any fails; then runs Ant's build for splat and astgui against the swapped jar.
  `run splat|astgui` starts the application from its built tree with the swapped jar on the classpath, in the foreground, and the trap restores the jar when it exits.
  Shellcheck clean.
- [ ] **Step 2: Run** `tools/starjava-check.sh check`; record each jniast test class's result.
- [ ] **Step 3: Fix** each failure in astjava (with a translated test here pinning it), unless it is one of the design's two exceptions (a JNI-only facility; an expectation contradicted by C at `25a8d20c` or by a recorded departure), which is noted with its evidence for the report; rerun until only exceptions remain; confirm `git -C ../starjava status --porcelain` shows nothing the script left behind (the untracked `java-ast-port-evidence.md` predates it).
- [ ] **Step 4: Commit** "Add the starjava integration check" (and each astjava fix as its own commit before it).
- [ ] **Step 5: Hand over to the user** with the commands `tools/starjava-check.sh run splat` and `tools/starjava-check.sh run astgui`, and wait for what they find; each defect it shows is fixed here with a test, or named as follow-up work if large.

### Task 11: The discrepancies and the phase report

**Files:**
- Modify: `docs/rust-c-differences.md` (the V1.30 refusal; each other departure of Rust's IVOA reader from C that Java follows, by reference to Rust's entries; each Java–Rust discrepancy found), `docs/c-library-bugs.md` (any C bug found)
- Create: `docs/reports/2026-12-11-phase15-report.md`

- [ ] **Step 1: Write the entries** in `docs/rust-c-differences.md`.
- [ ] **Step 2: Write the report** in the form of `docs/reports/2026-12-10-phase14-report.md`: what was ported; the account of C `bd21b6d2..25a8d20c` and Rust `f3d1870c..f152fb0f` commit by commit with its outcome (ported, not applicable with the reason, or recorded); the MathMap finding; the test counts; the gated and ungated readers; the starjava check (each jniast test class's result, the exceptions with evidence, SPLAT's and astgui's builds and the user's hand run); the gaps.
- [ ] **Step 3: Run** `prek run --all-files`, `mvn verify`, and `mvn test -Djvm=/opt/homebrew/opt/openjdk@27/bin/java`; expect PASS.
- [ ] **Step 4: Commit** "Report phase 15".

### Task 12: jniast's getAstConstantI, getAstConstantD and getAstConstantC

The user decided (2026-12-11) that these jniast members are retained: `getAstConstantI` is public jniast API.

**Files:**
- Modify: `src/main/java/uk/ac/starlink/ast/AstObject.java`
- Modify: `src/test/resources/jniast-api-exclusions.txt` (remove the `AstObject.getAstConstantI(String)` line), and whatever API list `JniastApiTest` uses so the method is in scope (`src/test/resources/astjava-api.txt` if it lists public API)
- Modify: `tools/starjava-check.sh`, delete `tools/starjava-check/JniastConstants.java`, and update `tools/starjava-check/expected-failures.txt` (the script no longer rewrites calls; tests that failed only for want of these methods must now pass and leave the list)
- Modify: `docs/reports/2026-11-13-phase1-rulings.md` is history and is NOT edited; record the reversal in the phase 15 report instead (one line under its decisions)
- Test: `src/test/java/uk/ac/starlink/ast/AstConstantsTest.java` (new)

**Interfaces:**
- `public static int getAstConstantI(String constname)`, `static double getAstConstantD(String constname)`, `static String getAstConstantC(String constname)` on `AstObject`, with jniast's Javadoc (reference/starjava/jniast/src/main/uk/ac/starlink/ast/AstObject.java:125-153), British spelling.
- Each name in jniast's table (`reference/starjava/jniast/src/jni/AstObject.c`, the `TRY_CONST` lists in the three functions: 102 for I plus the D and C lists) returns the value astjava holds for that constant (the existing `static final` fields across the classes, e.g. `AstObject.AST__BAD`, `AST__TUNULL`, `WcsMap.AST__AIR`, status codes in `AstException`); never a second copy of a value — refer to the field.
- `AST_MAJOR_VERS`, `AST_MINOR_VERS`, `AST_RELEASE` give the AST version astjava reports in `reportVersions()` (9, 5, 0); `JNIAST_MAJOR_VERS`, `JNIAST_MINOR_VERS`, `JNIAST_RELEASE` give the jniast version whose API astjava matches (5, 1, 0) — check jniast's `JNIAST_JAVA_VERSION` in its AstObject.java and use that.
- An unknown name throws `IllegalArgumentException` whose message contains the name, as jniast's C does (read its message text and match it).
- A name in jniast's table whose constant astjava does not have is a gap to fix (add the constant where jniast has it) or, if it cannot exist in pure Java, report it.

- [ ] Step 1: Write `AstConstantsTest`: every name in jniast's three tables returns the field's value (table-driven, the names copied from AstObject.c); jniast's `AstTest.testAstConstants` absent-name cases (IllegalArgumentException containing "ABSENT_CONSTANT" for I, D and C); `AstObject.AST__BAD == getAstConstantD("AST__BAD")`.
- [ ] Step 2: Run it; expect compile failure.
- [ ] Step 3: Implement as a switch on the name (Java 8 string switch, default throws).
- [ ] Step 4: Update the starjava check (drop the shim and the sed rewrite; prune expected-failures.txt), run `tools/starjava-check.sh check` against ../starjava and confirm the getAstConstant-related failures are gone and nothing new fails; `mvn verify`; shellcheck.
- [ ] Step 5: Commit "Add jniast's getAstConstantI, getAstConstantD and getAstConstantC" (and the check update as its own commit).

### Task 13: starjava on starlink-ast: the `ast` package, the dependents, SPLAT's NDFJ, jniast's tests

User decisions (2026-12-11): starjava replaces jniast with a new `ast` package that ships astjava's jar; the jniast package is removed; the jniast tests relevant to the pure-Java library move into the `ast` package as its tests (astjava's own suite is NOT moved); SPLAT's NDFJ passes the WCS as text.
If starjava's maintainer later prefers the jar elsewhere, that is changed later.

**Where:** `/Users/timj/work/starjava` (a separate git repository, currently on `master`).
Create branch `u/timj/starlink-ast` from its current HEAD. Commit there; NEVER push; do not touch the untracked `java-ast-port-evidence.md`.
Commits in starjava end `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. astjava changes (the check script) are committed in /Users/timj/work/astjava on branch `u/timj/stcx`.

**Files (starjava):**
- Create: `ast/build.xml` and the package files starjava packages have (model it on a package that only ships a third-party jar from `src/lib`, e.g. look at `cdf/`, `ecsv/`, `feather/`, and on `jniast/build.xml` for the names dependents and the top-level build expect: `name`, the jar install path, `jars`/`build`/`install`/`test` targets, the `.properties`/manifest conventions).
Its jar is `ast/src/lib/starlink-ast.jar` (built from astjava: `mvn -DskipTests package`, copied from `target/starlink-ast-<version>.jar`; record the astjava commit it was built from in the starjava commit message).
The package installs that jar so dependents find it at `${star.jar.dir}/ast/...` and `${star.build.dir}/ast/lib/ast/...` (choose the exact install name consistent with starjava conventions; the dependents are then repointed to it).
- Create: `ast/src/testcases/...` — jniast's test cases (`jniast/src/testcases`) that test the library's behaviour, moved (git mv where possible), with: JNI-only tests removed (native library, versions of the native layer, object lifetimes/finalisation); assertions that fail only because astjava departs on purpose (listed with evidence in astjava `tools/starjava-check/expected-failures.txt` and its phase 15 report, `docs/reports/2026-12-11-phase15-report.md`) changed to assert astjava's behaviour with a one-line comment naming the departure. `ant test` in `ast/` must pass.
- Modify: the top-level `build.xml` (and any package lists such as in `ant_import`, `scripts`, or `README*` that enumerate packages) to build `ast` in place of `jniast`.
- Modify: the jniast references in `astgui`, `datanode`, `frog`, `hdx`, `ndx`, `oldfits`, `sog`, `splat` `build.xml` files (`rg -n jniast --glob '*/build.xml'`), and any other references (`rg -n jniast` outside `jniast/`, e.g.
JNLP files, manifests, launch scripts, docs) — update each sensibly; list in the report any you leave and why.
- Delete: the `jniast/` package (git rm) after its tests are moved.
- Modify: `splat/src/main/uk/ac/starlink/splat/imagedata/NDFJ.java` — `getAst` reads the FrameSet through `nGetAstArray` and SPLAT's `ASTChannel` (as the commented-out code at :653-662 does; remove the commented-out block and the pointer path), `setAst` always writes through `nSetAstArray`; remove the `nGetAst`/`nSetAst` native declarations; delete `NDFJFrameSet.java`.
Update the comments to describe the text path.
The native `splat_libs.jar` is not rebuilt (it already exports nGetAstArray/nSetAstArray).
- Remove the native-library path additions for jniast in splat's build.xml (`-ljniast`, `jniast.share`, the `java.library.path` entry for jniast) if they exist only for jniast; keep anything splat's own native code needs.

**Files (astjava):**
- Modify: `tools/starjava-check.sh` to work with a starjava tree on this branch (no jar swap needed when the `ast` package exists: it builds the jar, copies it to `ast/src/lib/starlink-ast.jar` only in a temporary/ignored way or verifies it matches, runs `ant test` in `ast`, builds the dependents) — or, simpler and acceptable: keep supporting a plain master checkout as now, and add a mode for the branch.
Decide, document in the script header and CLAUDE.md line, keep shellcheck clean, and never modify tracked starjava files from the script.

**Checks:**
- In starjava on the branch: `ant` build of `ast`, `ant test` in `ast` passes; astgui, ndx, hds, oldfits, datanode, frog, hdx, sog build (report any blocked by environment, e.g.
JAI for sog/splat, with the exact error); splat compiles when JAI, JAXB and javax.activation are on CLASSPATH — use the Starlink 2025A install's prebuilt jsky.jar and the JAXB/javax.activation API jars in ~/.m2 for a trial compile as Task 10 did, and report that `NDFJFrameSet`/`pointer` errors are gone and no other astjava API error remains.
- `git -C /Users/timj/work/starjava status --porcelain` clean apart from the pre-existing untracked file; `git -C /Users/timj/work/starjava log --oneline master..u/timj/starlink-ast`.
- astjava: `mvn verify`, shellcheck.

**Commits (starjava), in order:** add the `ast` package; move jniast's tests into it (adapted); repoint the dependents and the top-level build; SPLAT reads and writes NDF WCS as text; remove the jniast package.
