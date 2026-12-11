# Phase 15: XmlChan's STC-X (IVOA) reader, and jniast in starjava

Status: draft for the user's review, after a builder check.

## Intent

XmlChan's IVOA format is the last part of jniast's behaviour astjava lacks.
With it ported, starjava's applications that use jniast can be built and run on astjava's jar in place of jniast's, with no native library, and jniast's own test suite passes against that jar.
SPLAT is the one that matters: it is in current use and is the only starjava application that uses jniast to its potential; astgui is checked as well.
Every other jniast class is already present, as `JniastApiTest` confirms, so the IVOA format is the only behaviour left to add.
The Rust port now reads STC-X (PR 42, merged as `57feac99`), held to an `ivoa` kind of C's XML corpus (C `9b7bba62`, and `25a8d20c` for the MathMap fix two of its rows need), so this phase ports Rust's reader.

STC-X V1.20 is read because C reads it, not because any user is expected to hold a V1.20 document.
It is a draft of the schema; the adopted standard is STC-X 1.33, whose schema namespace is `http://www.ivoa.net/xml/STC/stc-v1.30.xsd`.
Reading 1.33 would be the long-term goal, but it needs work in C first, and STC-X was never widely adopted, so it may never be worth doing.

## Goals

1. **The STC-X reader**: every one of C's 39 IVOA readers and the helpers they share, ported from Rust's `channel/xmlchan/ivoa/` (Rust `f152fb0f`), function for function, each with its `// C: xmlchan.c` provenance; an STC-X document reads to the Stc Region C reads, with C's warnings and errors.
2. **The deliberate departures Rust makes, followed**: a document whose namespace names V1.30 (`stc-v1.30`) is refused with Rust's single AST__BADIN message before any reader runs, at Skip 0 and Skip 1; the dispatch records the version its namespace names, so a later 1.33 reader has a place to go; every other departure Rust lists for the IVOA reader, taken from its module documentation, `docs/issues/c-library-quirks.md` and its design.
3. **Report and the warnings**: C's `Report` with its WARNING and FAILURE severities and its two message formats, honouring Strict and ReportLevel, the warnings in C's text and order through jniast's `Channel.getWarnings()`.
4. **The pins move**: C from `bd21b6d2` to `25a8d20c`, the commit Rust pins, and Rust from `f3d1870c` to `f152fb0f`; each change in both ranges ported or recorded with its reason.
5. **Tests in this repository** (A of the conversation): the corpus's `ivoa` rows and the `strict` field; `teststc.c` translated; the STC-X cases of `testcorruptinput.c`; jniast's `StcTest.testReads` and `testChandra`; the V1.30 refusal; the ungated readers listed and kept honest.
6. **The artifact is `uk.ac.starlink:starlink-ast`**, so the jar is `starlink-ast-<version>.jar` (done, `9543eec`).
7. **The starjava integration check** (B and C of the conversation): a script `tools/starjava-check.sh` that builds astjava's jar, puts it in `../starjava` where jniast's jar goes, compiles and runs jniast's own test sources against the jar, builds SPLAT and astgui against it, and starts either on it for the user to drive by hand; its results go in the phase report.

## Non-goals

- **Reading STC-X 1.30 or 1.33**: C cannot, and there is no oracle.
- **Writing STC-X**: C has no writer; a write with XmlFormat IVOA stays NATIVE.
- **Schema validation**: neither C nor Rust validates against the STC-X schema; the reader reads what it understands and reports the rest as C does.
- **StcsChan**: not in jniast; the corpus's `stcschan` row stays deferred.
- **A starjava package for astjava**: the check puts the jar where jniast's goes because that is the path starjava's build files name; giving it a package of its own is for when starjava adopts it.
- **Scripted driving of SPLAT and astgui**: the user drives them by hand.
- **STC-X fixtures written to raise coverage** (Decisions).
- **The other starjava packages that use jniast** (Decisions).

## Anti-goals

- **A heuristic, tolerance or fallback** with no analogue in `xmlchan.c`; where C fails Java fails with C's message, where C warns Java warns with C's text.
- **Expected values from Rust**: the corpus `.native` and `.warnings` files and `teststc.c`'s checks are C's; Rust's `test_stc.rs` is a guide to structure, not an oracle.
- **starjava dependencies in this repository**: jniast's tests are never copied here or put on this build's classpath; they run in `../starjava`.
- **Changes left behind in `../starjava`**: the script modifies no tracked file there, and restores jniast's jar when it ends, whether it succeeds or fails.
- **A jniast test passed by weakening astjava** or skipped without a reason.

## Decisions made with the user

- **Verification in this repository is by translated tests**, as in every phase; jniast's own tests and the applications are integration checks run in `../starjava`, with no starjava dependency added here (2026-12-11).
- **The user drives SPLAT and astgui by hand**; the script builds them on astjava's jar and says how to start them (2026-12-11).
- **The artifact is renamed `starlink-ast`**, matching the C repository and the Rust crate; the groupId stays `uk.ac.starlink` (2026-12-11).
- **V1.20 is read for parity with C**; 1.33 is a possible later project that needs C work first and may never be worth it (2026-12-11).
- **Approach: port Rust's reader** (Approaches) (2026-12-11).
- **No test fixtures are added to raise coverage**, as in the Rust port: no STC-X documents are written to reach the readers the corpus does not reach, since they would correspond to no STC standard (2026-12-11).
  Every test Rust has for the IVOA reader is translated, the tests of the ungated readers among them, and so is any STC-X test code jniast has.
- **SPLAT defines done for the applications**, with astgui also built and started; the other starjava packages that name jniast's jar (datanode, frog, hdx, ndx, oldfits, sog) are not part of the check, since they see little or no current use and jniast's API was already audited class by class (2026-12-11).

## Approaches considered

1. **Port Rust's `ivoa/` module function for function (chosen)**, on phase 14's element tree, into the IVOA branch phase 14 left in `XmlChan`.
   Rust's readers are themselves one function per C function with C's control flow, so Java gets C's structure and Rust's departures together, as phase 14 did for the NATIVE reader.
2. **Port `xmlchan.c`'s readers directly**, with Rust as a cross-check.
   Not chosen: the departures from C that Java follows by the phase 10 and 12 rulings (the V1.30 refusal among them) would be re-derived inside C's code, and Java's reader would diverge in shape from Rust's.
3. **A reader driven by the STC-X schema, or the JDK's XML parser**: ruled out; it accepts and refuses other documents than C does, and the JDK parser was ruled out for XmlChan in phase 14.

## Constraints

- `CLAUDE.md` and the phase 1 design: Java 8, no runtime dependencies, every `switch` with a `default`, British spelling, `// C:` provenance, expected values from C only, share where C clones and copy where C copies.
- Rust at `f152fb0f` is the source to port from and C at `25a8d20c` the authority.
- Phase 14's tokenizer and element reader are used as they are; the readers need only read-only queries on `XmlElement`, added as Rust added them to `tree.rs` (`f3d1870c..f152fb0f`).
- jniast's public API is already complete in astjava; `JniastApiTest` and `src/test/resources/astjava-api.txt` change only if a method the readers need is public in jniast and missing here.

## Design

### The reader

- **Dispatch**: `XmlObjectReader.isIvoaNamespace` grows into a port of Rust's `find_ivoa_class`, giving whether the element is IVOA, the version its namespace names (V1_20 for `stc-v1.20`, `STCcoords/v1.20`, `STCregion/v1.20` and, as C's loose acceptance, any other URI holding C's four substrings; V1_30 for `stc-v1.30`), and the reader for its name, C's ten top-level names mapping to seven readers.
  `XmlChan.isUsable`'s IVOA branch becomes C's: usable when there is a reader, the format default IVOA whenever the element is IVOA, a V1_30 element with a known name usable so that it is refused rather than passed over.
  The IVOA branch of `read` refuses V1_30, calls the reader otherwise, and treats the element as consumed, as C's deletion of its items does; C's AST__INTER message stays for a name with no reader.
- **The readers**: package-private classes beside `XmlChan`, split by subject as Rust splits `ivoa/` (the dispatch with `Report` and the shared helpers; the Frame readers; the Region readers; AstroCoordArea; AstroCoords and the value readers; the Stc readers); names and split are the builder's.
  C's out-parameters become return values, as Rust's do.
  `ScanIVOAElement` returns its scan as a value.
  `MakePos2D` builds a `Position2D` element from a `Position3D` as C does.
- **Report**: ports C's `Report` (`xmlchan.c:9017`) as Rust does, including Rust's note that Strict makes a warning condition an error at any ReportLevel; the warnings go through `Channel.addWarning`, cleared at the start of each read as now.
- **What the readers call**: every Frame, Region and Mapping class they build exists in Java.
  Rust added supporting API in the range (a RestFreq set from a value with units, `SpecFrame::set_rest_freq_in`, and changes to `regions/stc.rs`, `channel/base.rs` and `mappings/mod.rs`); each is ported where Java lacks it, as package-private API unless jniast has it public.
- **MathMap transforming in place**: C's `25a8d20c` fixes a MathMap that overwrote its input when transforming in place, which C's `CircleReader` does and which changed `teststc-eg7` and `teststc-eg8`.
  The builder checks Java's `MathMap.transformInto` with aliased input and output arrays, ports C's fix if Java has the bug, and translates `testmathmap`'s in-place cases either way.

### Tests in this repository

- **The corpus**: `XmlChanCorpusTest` reads the `ivoa` kind and the `strict` field as C's `check_xml_corpus.c` at `25a8d20c` defines them (`ast_tester/fixtures/xml/README.md`): each of the 13 `ivoa` rows reads `xml/ivoa/<name>.xml` to one Object whose Channel dump equals `<name>.native` under the corpus's comparison rule, with warnings equal to `<name>.warnings` exactly, and the read after gives nothing; the new `rejected` rows (Strict, and the three long-text refusals) give their AST__BADIN messages.
  The row inventory test covers `xml/ivoa/`.
  Any row excluded needs a reason and a companion test, as phase 14's exclusions do; the target is none, as Rust has none.
- **The ungated readers**: Rust's `IVOA_READERS_UNGATED` (readers no corpus document reaches) and `IVOA_READERS_GATED`, ported with the test that fails when a corpus document starts naming an ungated reader's element, or a gated reader's element is no longer named.
- **Rust's tests, all translated**: the 73 tests in `channel/xmlchan/ivoa/` (the ungated readers' among them, such as `ungated_ellipse` and `ungated_sphere`, whose inline documents and expected values Rust worked out from C's code, as each test's comment records), the IVOA tests of `test_xmlchan.rs` and `test_xmlchan_corpus.rs`, `test_stc.rs` and the STC-X cases of `test_corruptinput.rs`.
  A translated test keeps Rust's provenance comment for its expected values; none comes from running Rust.
  Rust's two C probes, `tools/oracle_fixtures/stcx_refpos_probe.c` and `stcx_unit_list_probe.c`, join `src/test/resources/probes` with their recipes, run by `tools/probes.sh` at the pin, their output the oracle for the tests that use them.
- **`teststc.c`** translated whole (252 `stopit` checks and 9 `checkdump` calls), reading `fixtures/programs/teststc/teststc_eg<N>.xml` from the C submodule.
- **`testcorruptinput.c`'s STC-X cases** (`:1359-1500`): the document read and the three refusals.
- **jniast's STC-X tests**, `StcTest.testReads` and `testChandra` (its only test code that reads STC-X), reading `ChandraSTCResource.xml` and `M81KPNO.xml` from the starjava submodule, and `StcTest`'s Javadoc no longer saying they are left out.
- **The V1.30 refusal**: `teststc_eg4` with the `stc-v1.30.xsd` namespace, refused at Skip 0 and Skip 1 with the one message; Java's own test, since C reads that document with its V1.20 readers.
- **Unit tests** for the dispatch (both versions, the loose match, a name without a reader) and `Report` (both severities, Strict on and off, ReportLevel 0), among the Rust tests translated.
- `XmlChan`'s Javadoc says IVOA is read, what it produces, the Strict and ReportLevel behaviour, and that a V1.30 document is refused where C would read it with the V1.20 readers.

### The starjava integration check

`tools/starjava-check.sh [check | run splat | run astgui] [starjava-dir]`, default `check` and `../starjava`, needing the JDK of `CLAUDE.md` for astjava and the JDK and Ant starjava's build needs.

`check`:

1. `mvn -DskipTests package` here, giving `target/starlink-ast-<version>.jar`.
2. In starjava, builds the packages the check needs (util, jniast, splat, astgui and those they depend on, which the builder works out from their `build.xml` files) with jniast built from its own sources as now.
3. Saves jniast's built jar, `jniast/lib/jniast/jniast.jar` (the path splat's and astgui's `built.jarpath` name), and puts astjava's jar in its place.
4. Compiles `jniast/src/testcases` against astjava's jar with starjava's util and JUnit 3 jars, outside jniast's `build/` tree, and runs every test class `run-tests` would run (`**/*Test*`, less `TestCase.java`), headless, reporting each failure.
5. Rebuilds splat and astgui against astjava's jar, failing on a compile error.
6. Restores jniast's jar, by a trap so that it is restored on failure too.

`run splat` and `run astgui` (Claude's call, from the builder check): swap astjava's jar in as in step 3, start the application on it for the user to drive, and restore jniast's jar when the application exits, by the same trap; the script never drives the application.

How it drives Ant (targets, property overrides such as `star.build.dir`, or plain `javac` and JUnit's text runner for step 4) is the builder's, under the anti-goal that no tracked starjava file is changed.

A jniast test that fails is a defect in astjava to fix in this phase, with two exceptions, each listed in the phase report with its evidence and none skipped otherwise (Claude's call, from the builder check):
- the test checks something only a JNI wrapper has (a native library, a C pointer, native memory or object lifetimes);
- its expectation is contradicted by C at the pin (jniast's tests were written against an older C AST) or by a departure from C that `docs/rust-c-differences.md` or `docs/c-library-bugs.md` records, the V1.30 refusal among them.

A compile error in splat or astgui against astjava's jar is not expected, since jniast's API has been audited; one is a missing or mismatched jniast API, fixed here, with `JniastApiTest` extended to catch what its audit missed.
The user then starts SPLAT and astgui by hand; what they find is recorded in the report, and any defect it shows is fixed in this phase or, if it is large, named as follow-up work.

### Documentation

- `docs/rust-c-differences.md`: the V1.30 refusal and any other place the IVOA reader departs from C, and any Java–Rust discrepancy found.
- `docs/c-library-bugs.md`: any C bug found in the readers, with a reproducer.
- The phase report, `docs/reports/2026-12-11-phase15-report.md`: what was ported, the account of both pin ranges commit by commit, the test counts, the ungated readers, the starjava check's results with each jniast test outcome and the applications' smoke run, and the gaps.

## The pins

| Submodule | From | To |
| --- | --- | --- |
| `reference/starlink-ast-rs` | `f3d1870c` | `f152fb0f` (Rust `main`, with the STC-X reader merged) |
| `reference/starlink-ast` | `bd21b6d2` | `25a8d20c`, the commit Rust pins |
| `reference/starjava` | `e3eab2b2` | unchanged |

- **C, `bd21b6d2..25a8d20c`**: the `ivoa` corpus kind, its 13 documents and their variants (`2294a388` to `9b7bba62`); the teststc documents given the `.xml` extension (`971ad06d`); the MathMap in-place fix with `testmathmap` (`69fd1e7b`, `20f60219`), and `acf3ee2c` documenting when `astTran` may transform in place.
- **Rust, `f3d1870c..f152fb0f`**: the STC-X reader and its supporting API (PR 42); the code-scanning and coverage commits, recorded as not applicable unless they change library behaviour, which the builder checks.

## Left to the builder

- The Java classes and method signatures of the readers and helpers.
- How the script drives Ant.
- The order of the tasks, and how the readers are split across commits.

## Risks

- `teststc.c` and the jniast documents may expose Stc, Region or Frame behaviour the port has not met; those are defects to fix here.
- jniast's tests have never run against astjava: tests outside STC (threading, finalisation, `Ast` constants, Plot with Grf) may fail for reasons that are not about this phase; each is fixed here or listed in the report with its reason, so the phase may grow.
- About a third of the readers are reached by no corpus document, only by Rust's inline unit tests, whose expected values were read from C's code rather than run in C.
- starjava has not been built on this machine; its build may need tools or settings the script has to discover.
