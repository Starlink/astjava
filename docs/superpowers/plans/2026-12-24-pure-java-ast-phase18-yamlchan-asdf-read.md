# Phase 18: YamlChan reads ASDF — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task.
> Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** a `YamlChan` that reads the GWCS `wcs` object of an ASDF document into the FrameSet C gives, or fails with C's error.

**Architecture:** `YamlTree` already builds C's tree of KeyMaps from the document.
Six package-private classes read that tree, one for each subject: `YamlAsdfClass` (what a mapping is), `YamlAsdfGet` (one property), `YamlAsdfValues` (arrays, quantities, times, positions), `YamlAsdfSimple` and `YamlAsdfCompound` (transforms) and `YamlAsdfFrames` (the wcs, its steps and frames), with `YamlAsdfReader` holding the state of a read, its limits and the choice of transform reader.
Mappings are shared, inverted and simplified where C does so, which gives C's dumps without the adjustments Rust needs.

**Tech Stack:** Java 8 (`--release 8`), JUnit 5, Maven on JDK 21; the C library at the pin for probes.

**Spec:** `docs/superpowers/specs/2026-12-23-pure-java-ast-phase17-yamlchan-design.md`, sections "ASDF", "Limits" and "Phase 18"

## Global Constraints

- Everything in `CLAUDE.md`: Java 8 language and APIs, no runtime dependency, every `switch` with a `default`, no heuristics, British spelling, one sentence per line in Markdown, comments that describe the code as it is.
- The pins stay at C `68ece4ad` and Rust `5b504981`.
  Port from `reference/starlink-ast-rs/crates/starlink-ast/src/channel/yamlchan/asdf/` (called `$A` below; its `write/` is phase 19); `yamlchan.c` is the final reference, and each ported method carries `// C: yamlchan.c <Function>`.
- Expected values come from C: the corpus, the captures or a probe; never from running Rust.
  An assertion of a Rust unit test is used only once the probe of Task 3 has given the same from C.
- Every error has C's status and its whole text, context lines included; only `AST__LYAML` is compared by status alone.
- An `IOException` from `source` reaches the caller unchanged.
- The wcs is looked for only among the entries of the top-level mapping and the elements of its sequences, as C does.
- A write in ASDF keeps failing with `AST__NOYAML`, `astWrite(YamlChan): The ASDF encoding cannot yet be written.`
- Work on `u/timj/phase18-asdf-read`, which starts from `u/timj/phase17-yamlchan` at `09cd8526`; never push; fixes to an earlier commit of this branch use `git commit --fixup <sha>`; commits end `Co-Authored-By: Claude Opus 5.6 <noreply@anthropic.com>`.
- Build: `export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home`.
  A task ends with `mvn -B -o verify -DforkCount=6 -DreuseForks=true` passing.

## Review Focus

1. **A file written by a newer gwcs, such as `wcs-1.5.0`**: refused with C's message, which names the class and the version, not as a document with no wcs (Task 3, `aNewerWcsIsRefusedByItsVersion`).
2. **An ASDF file with large binary blocks after the YAML, given as an `InputStream`**: the read ends at the end of the wcs and asks for no line past it (Task 3, `nothingAfterTheWcsIsAskedFor`).
3. **A backend running in a locale whose lower case differs, such as Turkish**: tags and class names are recognised as in any other (Task 1, `classNamesDoNotDependOnTheLocale`).
4. **A second `read` of a YamlChan that has given its wcs**: what C gives (Task 3, probe case `second-read`).
5. **A document with large inline arrays beside the wcs**: read in time proportional to its length (Task 7, `aLongInlineArrayReadsQuickly`).

---

### Task 1: The class of a mapping and its properties

**Files:**
- Create: `src/main/java/uk/ac/starlink/ast/YamlAsdfClass.java`, `YamlAsdfGet.java`
- Modify: `KeyMap.java`, `YamlTree.java` (the two tag prefixes package-private), `Ast.java`
- Test: `src/test/java/uk/ac/starlink/ast/YamlAsdfClassTest.java`, `YamlAsdfGetTest.java`; `testsupport/YamlText.java`

**Interfaces:**
- Consumes: `YamlTree(YamlEventReader).build()`, `YamlTree.ASDF_CLASS`, `ANON_TYPE`, `SEQ_TYPE`.
- Produces:
  - `Ast.reportAfter(AstException e, int status, String text)`: an error with `e`'s text, then `text`, under `status`.
  - `YamlAsdfClass`: `static String of(KeyMap)` (C `GetAsdfClass`, `""` for a mapping without a tag); `static Result test(KeyMap, String cls)` and `static boolean isA(KeyMap, String cls)` (C `IsA`); `static void expect(KeyMap, String cls, UnaryOperator<String> text)`; `static AstException error(KeyMap, int status, UnaryOperator<String> text)`, with an overload that takes the routine's name.
    `Result` has `boolean passed` and `AstException error` (null if none), since C's test of a matching class whose version it refuses reports an error and is still true.
  - `YamlAsdfGet`, with C's names: `get0A(km, name, usedef, cls)`, `get0C(km, name, usedef, def)`, `get0D(km, name, usedef, def)`, `get0I(km, name, usedef, def)`, `get1A`, `get1C`, `get1D`, `get1I` `(km, name, usedef, mxval)`; null for an absent property where `usedef`; a negative `mxval` asks for exactly that many.
  - `KeyMap`: package-private `double[] mapGet1D(String key, int mxval)`, `int[] mapGet1I(String key, int mxval)`, `String[] mapGet1CMax(String key, int mxval)`, which convert the first `mxval` values only, as C's do.
  - `YamlText.tree(String)`: the KeyMap of a document given without its header, `!s!` standing for `tag:stsci.edu:` and `!a!` for `tag:astropy.org:`.

`get0D` of a property that holds a mapping needs `getQuantity`, which is Task 2's; until then it is a call to a method of `YamlAsdfValues` that Task 2 fills, and its test is there.
Class names are compared with `CScan.toLower`, never `String.toLowerCase()`.
Every class and version of `$A/class.rs` 160 to 236 goes in one table, whose order within each family is C's.

- [ ] **Step 1: Write the failing tests**: the 15 of `class.rs`, by the same names in Java's style, and:
  - `classNamesDoNotDependOnTheLocale`: with the default locale set to `tr`, `isA` is true for `asdf/transform/IDENTITY-1.2.0` as `identity`; the locale is put back in a `finally`.
  - `laterValuesThanAskedForAreNotConverted`: a KeyMap holding `{"1", "x"}` gives `mapGet1D("k", 1)` = `{1.0}`.
- [ ] **Step 2: Run** `mvn -o test -Dtest='YamlAsdf*Test'`; expect a compilation failure.
- [ ] **Step 3: Implement** the two classes, the KeyMap overloads and `Ast.reportAfter`.
- [ ] **Step 4: Run** again; expect PASS.
- [ ] **Step 5: Commit** "Test the ASDF class of a YAML mapping and read its properties".

### Task 2: Arrays, quantities, times and positions

**Files:**
- Create: `src/main/java/uk/ac/starlink/ast/YamlAsdfValues.java`, `internal/erfa/Gc2gd.java`, `internal/erfa/Eform.java`
- Modify: `internal/erfa/Erfa.java`
- Test: `src/test/java/uk/ac/starlink/ast/YamlAsdfValuesTest.java`, the existing test of ERFA's routines

**Interfaces:**
- Consumes: Task 1's classes; `Units.unitMapper(String, String)` (null if there is none).
- Produces, in `YamlAsdfValues`:
  - `static final class NdArray { double[] values; int[] dims; }`, the first axis varying fastest; no dims for a scalar.
  - `getQuantity(km, name, unit, usedef, def)`; `NdArray getQuantityV(km, name, unit, usedef, mxdim)`; `NdArray readNdArray(km, mxdim)`; `NdArray readSequence(km, name, mxdim)`; `NdArray getSequence(km, name, usedef, mxdim)`; `double getTime(km, name, Frame frm)` (a TDB MJD); `void readEarthLocation(km, SkyFrame frm)`.
  - `static final int MXDIM = 10`.
  - `Erfa.gc2gd(int n, double[] xyz)`, with ERFA's -1e9 for each value on failure.

`readSequence` keeps C's `int` indices and lengths and its `size_t` count, wrapping where C wraps, so that a document claiming more elements than fit gets C's message.
It copies the rows in the order of their indices, and does not change the KeyMap's SortBy.
`getTime` tests the format, not the value, for the letters `B`, `J`, `JD` and `MJD`, as C does, so a numeric `byear`, `jyear` or `jd` is read as an MJD.

- [ ] **Step 1: Write the failing tests**: the 12 of `values.rs`; `gc2gd` against the values of ERFA's own `t_erfa_c.c` for its three ellipsoids and its refusal of a fourth.
- [ ] **Step 2: Run** `mvn -o test -Dtest='YamlAsdfValuesTest'`; expect a compilation failure.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** again; expect PASS.
- [ ] **Step 5: Commit** "Read the arrays, quantities, times and positions of ASDF".

### Task 3: The wcs, its steps and its frames

**Files:**
- Create: `src/main/java/uk/ac/starlink/ast/YamlAsdfReader.java`, `YamlAsdfFrames.java`
- Create: `src/test/resources/yamlchan_read_oracle/` (the 192 documents and their expectations, with a README that names the Rust commit), `src/test/resources/probes/yamlchan_asdf_{cases.txt,probe.c,probe.json}`
- Modify: `YamlChan.java`, `.codespellrc` (`skip`, which names each oracle directory; the hooks' `exclude` covers it already)
- Test: `src/test/java/uk/ac/starlink/ast/YamlCorpusTest.java`, `YamlAsdfTest.java`

**Interfaces:**
- Consumes: Tasks 1 and 2.
- Produces:
  - `YamlAsdfReader(boolean preserveName)`; `FrameSet read(KeyMap wcs)`; `Nested readTransform(KeyMap)` (C `ReadTransform`); `void simplifying(KeyMap, Mapping)`; `static void checkNcoord(String cls, long nin, long nout)`.
  - `YamlAsdfReader.Size` (`depth`, `count`, `ONE`, `of(Mapping)`, `wrap(Size, Size)`, `holding(Size...)`, `checked()`) and `YamlAsdfReader.Nested` (`Mapping map`, `Size size`, `leaf(Mapping)`).
  - The limits, each refused with `AST__YAML` and Rust's text: `MAX_YAML_MAPPING_NESTING = NativeStream.MAX_NATIVE_NESTING - 1`, `MAX_YAML_MAPPINGS` the same, `MAX_YAML_SIMPLIFIED_VALUES = 20_000`, `MAX_YAML_FRAME_AXES = 10_000`.
  - `YamlAsdfFrames`: `readWcs`, `readStep`, `readFrame`, `readCelestialFrame`, `readBaseFrame`, `getUcd`, as C's.

This task reads `identity` alone of the transforms; any other gives C's "is not currently supported by AST" until its task.

Where Java does as C does and Rust cannot:

- The name of a wcs is set with `vset("ID=", name)`, or `"Ident="`, so text after a newline in it is applied as another setting, as C's `astFrameSet( frame, "ID=%s", name )` applies it.
- A step's Mapping is a CmpMap that shares the unit scaling: invert it, build the CmpMap, invert it back.

Where C reads a value it never set, a `rad` axis beside a scaled one, Java refuses the document with Rust's error.

`yamlchan_asdf_probe.c` reads each document of `yamlchan_asdf_cases.txt` twice, and records for each read the dump or the status and every message, and then YamlEncoding.
Each case is a name, the settings of the YamlChan, and the document.

- [ ] **Step 1: Copy the captures**: `step_shape/` (4 documents), `reader_branches/` (186) and `c_written/` (2).
- [ ] **Step 2: Write the probe and its cases**, and run it with `tools/probes.sh`.
  The cases are the documents of Rust's `test_yamlchan.rs` from `a_read_sets_an_unset_encoding` to `a_time_of_an_unsupported_version_ends_as_a_time_error` in the phase 18 list of `deferred/rust-tests.txt`, the documents its unit tests in `$A` build, each put in a wcs, and `newer-wcs` (`wcs-1.5.0`), `second-read`, `encoding-native-set`, `name-with-newline`.
- [ ] **Step 3: Write the failing tests.**
  - `YamlCorpusTest`: a test for each kind of row, `rowsReadAsTheirExpectations` (99) and `rejectedRowsFailAsCDoes` (48), and one for each directory of the captures, with their counts asserted.
    A dump is compared exactly, but for the documents of a list `RUNTIME_MATH`, compared by `CValues.nativeStringsWithinLibmRounding` as `FitsChanEncodingsOracleTest` does; a document is on the list because the reader takes a sine, cosine or arc tangent for it (`rotate2d`, `rotate3d`, `rotate_sequence_3d`, `fitswcs_imaging`, an earth location), not because it differed.
    `malformed-flow` and `bad-indent`, the rows whose `.error` is `AST__LYAML`, are compared by status.
    YamlEncoding is `ASDF` and set after each object row.
    A list `WAITING` names each document that needs a transform of Task 4 or 5; each is asserted not to match yet, so a list left too long fails.
  - `YamlAsdfTest`: every case of the probe that needs no other transform, and
    `aNewerWcsIsRefusedByItsVersion` (status `AST__BASDF`, text as the probe has it);
    `nothingAfterTheWcsIsAskedFor` (a `source` that throws `IOException` if asked for a line after the last of the wcs that the parser needs; the read gives the FrameSet);
    `radiansBesideAScaledUnitAreRefused`; `readingLeavesTheDocumentsFramesIndependent` (two reads of one text give FrameSets with equal dumps, and changing one leaves the other).
- [ ] **Step 4: Run** `mvn -o test -Dtest='YamlCorpusTest,YamlAsdfTest'`; expect failures with `AST__NOYAML`.
- [ ] **Step 5: Implement**, and take the `AST__NOYAML` of a read out of `YamlChan.read` and its Javadoc, which says what an ASDF read looks for, gives and refuses.
- [ ] **Step 6: Run** again; expect PASS, and move the tests of phase 17 that expect `AST__NOYAML` from a read to what C gives.
- [ ] **Step 7: Commit** the captures alone as "Copy C's ASDF read captures from the Rust port", then "Read the wcs, steps and frames of ASDF".

### Task 4: The transforms that hold no other

**Files:**
- Create: `src/main/java/uk/ac/starlink/ast/YamlAsdfSimple.java`
- Modify: `YamlAsdfReader.java` (the table of readers), `YamlCorpusTest.java` (`WAITING`)
- Test: `YamlAsdfTest.java`

**Interfaces:**
- Consumes: Tasks 1 to 3; `Pal.deuler`, `Erfa.rx`, `ry`, `rz`; `Mapping.setAllowSimplify`.
- Produces: `static Mapping readScale(KeyMap)`, and so for `MultiplyScale`, `Shift`, `RemapAxes`, `Constant`, `Linear1d`, `Planar2d`, `Rotate2d`, `Rotate3d`, `RotateSequence3d`, `SphericalCartesian`; `readAffine(YamlAsdfReader, KeyMap)`; `readSkyProjection(KeyMap, boolean degIn, boolean degOut)`; `matrixMap(int nin, int nout, double[])`, which stores a value that is not finite as bad and refuses a matrix of nothing else as C does.

`readRotate3d` for `native2celestial` and `celestial2native` goes through a FitsChan, as C's does.
`readRotateSequence3d` has C's own `Deuler`, which passes over a character that names no axis, where `Pal.deuler` stops at one.
The Mapping that rotates the sphere holds the same CmpMap at both ends, inverted between the two uses, as C's does.

- [ ] **Step 1: Take the rows** of these transforms and of the projections out of `WAITING`; add the probe's cases for them to `YamlAsdfTest`.
- [ ] **Step 2: Run** `mvn -o test -Dtest='YamlCorpusTest,YamlAsdfTest'`; expect each to fail with "is not currently supported by AST".
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** again; expect PASS.
- [ ] **Step 5: Commit** "Read the simple ASDF transforms and the sky projections".

### Task 5: The transforms that hold others, the polynomials and the inverses

**Files:**
- Create: `src/main/java/uk/ac/starlink/ast/YamlAsdfCompound.java`
- Modify: `YamlAsdfReader.java`, `YamlCorpusTest.java`
- Test: `YamlAsdfTest.java`

**Interfaces:**
- Consumes: Tasks 1 to 4; `PolyMap.polyCoeffs(boolean)`, `ChebyMap.chebyDomain(boolean)`, `PermMap.storedOutPerm()`, `CmpMap.mapList`, `AstObject.assocKeyMap()`.
- Produces: `static Nested readCompose(YamlAsdfReader, KeyMap)`, and so for `Concatenate`, `FixInputs`, `Divide`; `static Mapping readPolynomial(YamlAsdfReader, KeyMap)`, `readOrthoPolynomial`, `readFitswcsImaging`; `Nested isPolyMap(Nested)`; the keys that phase 19 reads from the associated KeyMap, as constants: `PROXY_TYPE`, `DIVIDE_MAPA`, `DIVIDE_MAPB`, `FITSWCS_CRPIX`, `FITSWCS_CRVAL`, `FITSWCS_CDELT`, `FITSWCS_PC`, `FITSWCS_PROJ`, and the Ident `fitswcs_imaging`.

`readTransform` gains the explicit `inverse`: two PermMaps, two PolyMaps or two ChebyMaps become one, an inverse equal to the forward transform's is dropped, and any other pair becomes a TranMap.
A divide's operands are held by its associated KeyMap as C holds them, shared with the CmpMap that applies them, and are counted in its `Size`.
An `ortho_polynomial` whose window is not [-1, 1] loses its domain, as in C.

- [ ] **Step 1: Empty `WAITING` and delete it**; add the probe's remaining cases, and `divideSharesItsOperands` (the dump of `c_written/divide-handbuilt`, and of a copy of the FrameSet, are equal).
- [ ] **Step 2: Run** `mvn -o test -Dtest='YamlCorpusTest,YamlAsdfTest'`; expect the rows of these transforms to fail.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** again; expect PASS for all 99, 48, 4, 186 and 2 documents.
  A document that cannot match is deferred by name with its reason and a test that it still differs; Rust has one, `rotate3d-phi-zero`, which Java should not need.
- [ ] **Step 5: Commit** "Read the compound ASDF transforms, polynomials and inverses".

### Task 6: C's program, and the backend's path

**Files:**
- Test: `src/test/java/uk/ac/starlink/ast/YamlChanProgramTest.java`

- [ ] **Step 1: Translate the reading parts of `testyamlchan.c`**, one test for each, with its values and tolerances: `test_asdf_header`, the reading half of `test_imaging_wcs_roundtrip` and of `test_fitswcs_imaging_roundtrip`, `test_ndarray_without_data`, `test_time_equinox`, `test_quantity`, `test_transforms_1d`, `test_transforms_2d`, `test_earthlocation`, `test_corrupt_asdf`, `test_zenithal_perspective_fixture`, `test_hex_number`, `test_quoted_special`, `test_read_class_names`, `test_read_constant_dimensions`.
  A test whose document C writes first, with no fixture, waits for phase 19 and is listed in Task 8.
- [ ] **Step 2: Write the backend's path**, `anAsdfWcsReachesAFrontendAsAFrameSet`: `imaging_wcs.asdf` followed by 1 MB of bytes that are not UTF-8, read by `new YamlChan(in, null)`; the FrameSet written by a `Channel`; that text read by another.
  The two dumps are equal, and a grid of 25 pixels transforms to the same bits both ways, and to the sky positions `check_imaging_wcs` expects.
- [ ] **Step 3: Run** `mvn -o test -Dtest=YamlChanProgramTest`; expect PASS.
  Change one expected value and one digit of the document, and see the tests fail.
- [ ] **Step 4: Commit** "Test reading ASDF as C's program does, and passing it on".

### Task 7: Limits, damaged documents and threads

**Files:**
- Modify: `YamlMutationTest.java`, `ThreadsTest.java`
- Test: `src/test/java/uk/ac/starlink/ast/YamlAsdfLimitsTest.java`

- [ ] **Step 1: Test each limit** at the limit and one past it, with the status `AST__YAML` and the text: nested `compose` (on a thread of 512 KiB, `NestingLimitsTest.onSmallStack`), Mappings combined, simplified values, `naxes`, and axes taken from a transform; `aliased concatenates` nested so that a small document would simplify for minutes.
  See each fail with its limit raised.
- [ ] **Step 2: Test the time taken**: `manyTopLevelKeysReadQuickly` and `manyAnchorsReadQuickly` (20,000 each), and `aLongInlineArrayReadsQuickly` (1,000,000 numbers under a key before the wcs), each within 10 s.
- [ ] **Step 3: Damage the documents**: `damagedAsdfDocumentsAreRefused` becomes `damagedAsdfDocumentsAreReadOrRefused` over the corpus and the read captures, 339 documents, with 200 mutations each if the class then runs within 20 s, and otherwise as many as do.
  An `AST__INTER` is allowed only where a probe shows C giving it for the same document.
- [ ] **Step 4: Compare 5,000 of the damaged documents with C once**, as phase 17 did, and explain each difference in the document that records it.
- [ ] **Step 5: Add reading ASDF to `ThreadsTest`**: eight threads each read ten corpus documents through YamlChans of their own, and every dump is the expectation's.
- [ ] **Step 6: Commit** "Test ASDF reading at its limits, on damaged documents and on threads".

### Task 8: Records and the report

**Files:**
- Modify: `docs/c-library-bugs.md` and its directory, `docs/rust-c-differences.md`, `src/test/resources/deferred/rust-tests.txt`, `CLAUDE.md`, `README.md`
- Create: `docs/reports/<date>-phase18-report.md`

- [ ] **Step 1: Record C's bugs**, each with a reproducer: an `arcsec` axis scaled as `arcmin`; the unset scale of a `rad` axis beside a scaled one; a numeric `byear`, `jyear` or `jd` read as an MJD; the domain an `ortho_polynomial` loses; every `ortho_polynomial` read as Chebyshev; the minor version refused as too old when it is too new; the two numbers swapped in the wrong length message; and any that Tasks 1 to 7 find.
- [ ] **Step 2: Record the differences**: the limits, the refused `rad`, the newline in a name, and any other met.
- [ ] **Step 3: Update `rust-tests.txt`**: no line says `needs ASDF reading (phase 18)`; a test left out has its own reason.
- [ ] **Step 4: Run the whole suite** on JDK 21 and, with `-Djvm=/opt/homebrew/opt/openjdk@27/libexec/openjdk.jdk/Contents/Home/bin/java`, on JDK 27; run `prek run --all-files`.
- [ ] **Step 5: Write the report**, as phase 17's, and say in `README.md` that ASDF is read and not yet written.
- [ ] **Step 6: Commit** "Report phase 18".
