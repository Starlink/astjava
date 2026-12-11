# Pure-Java AST: phase 14 report

## Summary

Phase 14 ported AST's XmlChan in its NATIVE and QUOTED formats, with jniast's `XAstReader`, `XAstWriter` and `AstPackage`, on 10 and 11 December 2026, following the plan [`2026-12-10-pure-java-ast-phase14-xmlchan.md`](../superpowers/plans/2026-12-10-pure-java-ast-phase14-xmlchan.md) and its design [`2026-12-10-pure-java-ast-phase14-xmlchan-design.md`](../superpowers/specs/2026-12-10-pure-java-ast-phase14-xmlchan-design.md).
The references moved: C from `8f08a9bd` to `bd21b6d2`, Rust from `dc75e748` to `f3d1870c`, the commit that pins `bd21b6d2`.
An XmlChan reads and writes every Object a Channel does, through a tokenizer of Java's own that reads by XML 1.0 (Fifth Edition) and Namespaces in XML 1.0 (Third Edition), an element reader ported from Rust's `tree.rs`, and an Object reader and writer ported from Rust's `read.rs` and `write.rs`.
Where C and Rust depart from the standard Java follows the standard, giving C's status and message where C refuses the document too, but in the few cases `docs/rust-c-differences.md` names; elsewhere it follows C, and Rust's deliberate departures from C as the design lists them.
Every one of the corpus's 112 object documents is read to C's dump and written to C's bytes, its 18 rejected documents fail with C's status and message, and 1,060 native fixtures round-trip through an XmlChan in seven settings.
The phase recorded seven new C bugs, all candidates to send upstream: one entry gathering 70 cases in which C's XML departs from the standard, and six faults of C's reader and writer, of which three crash the program, one reads freed memory, one reads past the end of a heap buffer and one passes a null pointer for `%s`.
Against `main` (`91b80b0`), before the squash, the branch adds 4,562 lines of main code and 8,514 of tests and test resources, and removes 46 and 33; `mvn verify` passes with 5,943 tests on JDK 25 (5,670 on `main`, as the phase 13 report gives it), and so does `mvn test` on the JDK 27 runtime.
The CI run on Java 8, 21 and 25 (x86-64 Linux) is the user's to make.

## What was done

Each task's review fixes are `fixup!` commits, squashed into its commits when the branch is.

| Task | Commits | What |
| --- | --- | --- |
| 1 | Move the pins to C bd21b6d2 and Rust f3d1870c | Both submodules moved; `NativeWriter.use` and `writesIsA` and `NativeStream.hasLoader` (C's loader table, `LoaderTableTest`) for the XML reader and writer; `Channel.readLine`, `writeLine` and `flushSinkFile` package-private; the fixture counts of `FixtureReadWarningsOracleTest` and `FuzzDriverTest` raised for the corpus's 20 new files |
| 2 | Add XmlChan's attributes, dump and load | `XmlChan` with XmlFormat, XmlLength and XmlPrefix, its Comment, Full and Indent defaults, dump and load, as Rust's `c392493f` and `7c5102c5`; the probe `xmlchan_attrib_probe`; `XmlChanAttributesTest` |
| 3 | Add XmlChan's tokenizer | `XmlInput`, `XmlToken` and `XmlTokenizer`: XML 1.0's grammar, with C's message where C refuses too, worked out by following C's `ReadContent` states; the cases file `xmlchan_read_cases.txt` (`c-`, `std-` and later `obj-` cases) and the probe `xmlchan_read_probe`; `XmlTokenizerTest`, `XmlTokenizerErrorsTest`, `XmlReadCasesTest` |
| 4 | Report xml.c's departures from the XML standard; Report xml.c's crashes on badly formed XML | The conformance entry of `docs/c-library-bugs.md` and `xml_conformance.c`; three entries for `ReadContent`'s faults and the prologue crash, with `xml_readcontent_crashes.c` |
| 5 | Add XmlChan's element reader | `XmlReader`, `XmlElement` and `XmlReadContext` from Rust's `tree.rs`: one usable element per read, the rest of the line and the open wrappers kept for the next, Skip, the prologue rules and the namespace rules; `XmlReaderTest` |
| 6 | Read Objects through XmlChan | `XmlObjectReader` from Rust's `read.rs` and `XmlChan.read`: values, nested Objects, `_isa`, leftovers, the IntraMap registry and the format default; `XmlChanReadTest`, `XmlChanCorpusTest` (reading), `XmlChanReadErrorsTest` |
| 7 | Write Objects through XmlChan | `XmlWriter` from Rust's `write.rs`, `OutputText` as `f5a2a1cb` fixed it; the probe `xmlchan_write_probe`; `XmlChanWriteTest`, `XmlWriterTest`, `XmlChanCTest` (`testxmlchan.c`, `testxmllength` included), `XmlChanCorpusTest` (writing) |
| 8 | Round-trip every native fixture through XmlChan | `XmlRoundTripCorpusTest`: 1,060 fixtures in Rust's seven settings, 7,420 round trips, none failing |
| 9 | Add XAstReader, XAstWriter and AstPackage | The package `uk.ac.starlink.ast.xml` with jniast's DOM bridge on the JDK's parser, external entities and DTDs refused (`SecureXml`); `AstPackage`; jniast's `XmlChanTest` and `XAstTest` translated (`XmlChanJniastTest`, `XAstTest`), and the XmlChan part of `testMapping` |
| 10 | Report xml.c's last departures and two XmlChan bugs; Run XmlChan cases through the Rust port; Report phase 14 | The C bug report brought up to date (below); `tools/xmlchan-rust`, which runs the cases through Rust's XmlChan; the XmlChan section of `docs/rust-c-differences.md`; this report |
| Final review | Join a line cut inside a UTF-8 character with the next | `Channel`'s line readers of the input stream and of a SourceFile carry the start of a character a line does not finish over to the next line, so that C's lines cut at XmlLength read back; the review's other fixes are `fixup!` commits of the tasks' commits |
| Follow-up | `fixup!` commits of the tasks' commits | The deferred minor findings of the task reviews and the final review's residuals: C's refusals worked out in a class of their own, `XmlCRefusals`; a test of its own for each `std-` case; six probe cases; `AST__INTER` where a check cannot fail; the tests' JDK parsers hardened; the Rust runner built where `mvn clean` leaves it; a character cut at a line end joined whatever line end follows; and the writer cutting a line only where XML ignores a line break (`XmlLengthCutsTest`) |

Tasks 3, 4, 6 and 7 had one fix round each, and Tasks 1, 2, 5, 8 and 9 none, Task 5 after two rounds of fixups for rulings made before its review.
Task 10 corrected the design and the plan where the tasks found them wrong: the empty-prefix sentence, the section of Namespaces in XML that NSC Prefix Declared is in, `GetNextChar`'s line, the XmlPrefix check as a Rust departure, the probe's `.json` output, and a top-level Axis, SkyAxis or PointSet read as C reads it; the follow-up brought their C line numbers to `bd21b6d2`, and the design's writing goal and rule to the cuts only where XML ignores a line break.

New public API: `XmlChan` (jniast's), `AstPackage`, and `uk.ac.starlink.ast.xml.XAstReader` and `XAstWriter`, each as jniast has it; `JniastApiTest` now holds every jniast class.

## The pin ranges

### C, `8f08a9bd..bd21b6d2`

| Commit | Outcome |
| --- | --- |
| `a5f6decd` Add the XML corpus and its checker | Ported: `XmlChanCorpusTest` reads each object document to its native dump, writes each Object to the XML of each setting, fails each rejected document with its `.error` file and reads the wrapped documents in turn, the checks of `check_xml_corpus.c`; the `stcschan` row is deferred (`deferred/xml-corpus.txt`, needs StcsChan) |
| `684946f7` Round-trip every native fixture through an XmlChan as well | Ported: `XmlRoundTripCorpusTest`, in the settings of Rust's counterpart, `1e3f6879` |
| `f5a2a1cb` XmlChan: break a long line where the current line allows, not for ever | Ported: `XmlWriter.outputText` cuts after the last `>` as the fixed `OutputText` does, and `XmlChanCTest.testxmllength` is its new test; recorded: the fixed `OutputText` reads past the end of its text when a cut falls there, a new C bug |
| `bd21b6d2` Merge pull request #130 | A merge, with nothing of its own |

### Rust, `dc75e748..f3d1870c`

| Commit | Outcome |
| --- | --- |
| `660eb8e3` Add the XmlChan design and implementation plan | Not applicable: Rust's documents, read for the design |
| `98106f04` Drop the unreachable Skip-zero wrapper row from the XmlChan plan | Not applicable: Rust's plan |
| `dd5820ef` Add the XML corpus and move the pin to u/timj/xml-corpus | The corpus is C's `a5f6decd`; the intermediate pin is superseded by `0f5aff4c`'s; the audit files are Rust's own |
| `7c5102c5` Add the Channel Comment default and the loader table | Ported in Tasks 1 and 2 (`NativeStream.hasLoader`, `XmlChan.getComment`) |
| `c392493f` Add the XmlChan type with its three attributes | Ported in Task 2 |
| `eae1379c` Add the XML element tree and the source adapter for XmlChan | Ported in Task 5, on Java's tokenizer of Task 3 where Rust has quick-xml; the differences are recorded |
| `17cb4ca0` Read NATIVE and QUOTED XML through XmlChan | Ported in Task 6; its tests translated, but for `relaxed_messages_still_differ` and `relaxed_cases_still_differ`, which test quick-xml's messages and are on `deferred/rust-tests.txt` as Rust-only API |
| `14122f8a` Write NATIVE and QUOTED XML through XmlChan and port testxmlchan.c | Ported in Task 7; its quirks entries recorded |
| `0e68d9c4` Document XmlChan: guide section, ledger, changelog and tracker | Not applicable: Rust's guide and records; its quirks entries are recorded in `docs/rust-c-differences.md` |
| `e41ebfa5` Plan the sync to bd21b6d2 for XmlChan | Not applicable: Rust's plan |
| `0f5aff4c` Move the pin to bd21b6d2 and split XML lines as the fixed OutputText does | Ported in Tasks 1 and 7 (`XmlWriterTest` from `write.rs`'s tests) |
| `bb28e300` Read IntraMap's Purp, Auth and Cntact and PolyMap's IterInv as the C loaders do | Not applicable to the code: Java's IntraMap reads the three whether or not the function is registered, and PolyMap reads a set IterInv only, as C does; its tests translated (`XmlChanWriteTest.anIntramapReadsBackThroughAnXmlchan`, `aDefaultIterinvStaysUnsetOnReadingAFullDump`) |
| `1e3f6879` Round-trip every native fixture through an XmlChan and port testxmllength | Ported in Tasks 7 and 8 |
| `f3d1870c` Merge pull request #41 | A merge, with nothing of its own |

## Tests

| Test | Tests | What it holds |
| --- | --- | --- |
| `XmlTokenizerTest` | 84 | the grammar: a test of its own for each of the 68 `std-` cases (`eachStdCaseHasItsOwnTest`, which fails a case's test unless it reads both Java's outcome and C's from the probe), and 15 others |
| `XmlTokenizerErrorsTest` | 9 | every `c-` case's status and messages from the probe |
| `XmlReaderTest` | 47 | Rust's `tree.rs` tests, and the namespace and prologue rules |
| `XmlChanReadTest`, `XmlChanReadErrorsTest` | 26, 6 | reading Objects; every probe case read through an XmlChan, the 78 `c-` cases and 20 of the 21 `obj-` cases as C reads them, the other as Rust's departure has it, and the 68 `std-` cases as the standard says |
| `XmlChanWriteTest`, `XmlWriterTest`, `XmlChanCTest` | 27, 7, 2 | writing, against the probe's lines wherever C cuts a line where XML ignores a line break, and `testxmlchan.c` |
| `XmlLengthCutsTest` | 2 | the corpus's and the probe's Objects and the 1,060 native fixtures, their lines cut at every XmlLength from 1 to 80 as an XmlChan writes them, at Indent 0 and 1 with comments, and parsed as a file by the JDK's hardened parser to the elements and attributes of the whole text; at XmlLength 1, 2, 3, 40 and 80 written through an XmlChan and read back to the same Object |
| `XmlChanCorpusTest`, `XmlRoundTripCorpusTest` | 8, 4 | C's corpus, and 7,420 round trips |
| `XmlChanAttributesTest` | 18 | the attributes, against `xmlchan_attrib_probe` |
| `XmlChanJniastTest`, `XAstTest`, `AstPackageTest` | 4, 15, 1 | jniast's tests, and the DOM bridge refusing external DTDs and entities and writing nothing to standard error |
| `ChannelTest` (two of its tests) | 2 | the line readers of the input stream and the SourceFile, joining a line cut inside a UTF-8 character with the next |

`mvn verify` gives 5,943 tests, 0 failures, on JDK 25.0.5.1; `mvn test -Djvm=/opt/homebrew/opt/openjdk@27/bin/java` gives the same on JDK 27.0.1.

### Deferred entries added

- `deferred/xml-corpus.txt` (new): `stcschan | needs StcsChan`, with a check that the row still fails for want of it.
- `deferred/read-warnings.txt`: `./xml/stcschan.native | needs StcsChan`, the corpus's native file of the same row.
- `deferred/xml-round-trip.txt` (new): empty, with a check that any entry still fails; every native fixture a Channel reads round-trips.
- `deferred/rust-tests.txt`: the two Rust tests of quick-xml's messages, as above.

## Notes

- `plot_frame_methods_probe.out`'s `time_unit_h_iso` rows depend on the date the probe runs (`timeframe.c` `CurrentTime` reads `time(NULL)`), so a rerun of the probes on another day differs there; the committed output was kept.
- jniast's `XAstTest.testDefault` reads a PcdMap with no inputs, which C at the pin refuses (`mapping.c` `astCheckLoadedCoords`, AST__LDERR, through `pcdmap.c:3227`), so the translated test gives the PcdMap its `Nin` and an `_isa` element, its assertions unchanged.
- `tools/probes.sh` now reads and compares probe output with `newline=""`, so that a probe may print a raw carriage return, as `xmlchan_read_probe` does for `std-cr-in-refused-markup`; that probe's output is JSON for the same reason.
- A top-level Axis, SkyAxis or PointSet is read as C reads it, where the plan, following Rust, had it refused.
- An XmlChan drops one carriage return that ends a source line, as part of the line end, so that a value cut at XmlLength reads back from a SourceFile with CRLF line ends; `std-line-ends`, whose first line ends in a carriage return, reads `cd` where C reads `c`, a line feed and `d`.
- An XmlChan passes over a byte order mark that starts its source, and refuses text its source ends in, where C refuses the one and drops the other (`std-bom`, `std-text-at-end`).
- `Channel`'s line readers, of the input stream and of a SourceFile, decode UTF-8 across line ends, whatever line end follows the cut, so that the lines C's XmlChan cuts inside a character read back as C reads them; each keeps its own line ends.
- With XmlLength set, the writer cuts a line only where a line break is white space XML ignores, never inside a value, a name or a character, all of which C's `OutputText` cuts inside; where C's cut is at such a place, as each of the 141 XmlLength cuts is in the 28 `len60` and `len60-indent` files `XmlChanCorpusTest` writes (the corpus's 30 but StcsChan's two, which are deferred), Java's lines are C's, and a line holding a stretch of markup longer than XmlLength with no place where XML ignores a line break, such as an attribute or a name, is longer than XmlLength.

## C bugs for upstream

For the user to send; none is sent.
Each has an entry in `docs/c-library-bugs.md` and a reproducer under `docs/c-library-bugs/` (listed in its README), run on the sanitiser build of `bd21b6d2`.

1. **XmlChan reads and writes XML that breaks XML 1.0 and Namespaces in XML** (`xml.c` `ReadContent` and what it calls, `Format`, `xmlchan.c` `WriteBegin`, `WriteEnd` and `OutputText`); reproducer `xml_conformance`.
   62 reading and 8 writing cases, each with the standard's rule, C's lines and a fix: documents C refuses that the standard allows, documents C reads that the standard refuses, values C reads otherwise, strings C writes that no conforming parser reads back as written, and lines cut at XmlLength inside a value, a name or a character.
2. **`ReadContent` formats a null string in two messages** (`xml.c` 6556, 6788); reproducer `xml_readcontent_crashes`.
3. **`ReadContent` uses an element it failed to make**; same reproducer.
4. **`ReadContent` counts the dashes that open a comment as dashes that close it**: `<!-->` crashes, and `<!--->` writes before its buffer; same reproducer.
5. **The XML reader crashes on a comment, processing instruction or DOCTYPE before the document has a prologue** (also in Rust's quirks file); same reproducer.
6. **A read after one that returned an element written as an empty-element tag starts from the freed element** (`ReadContent`'s early return, 6201-6207, leaving the document's current element on the element `Remove` frees); reproducer `xml_empty_element_reread`.
   C's own XmlChan writes a default Axis that way, so C cannot read on after it; Rust's quirks file has the case of an element inside a wrapper only.
7. **`OutputText` reads past the end of its text when a cut falls there** (`xmlchan.c` 6100, 6180-6182); reproducer `xml_outputtext_overread`.
   A heap-buffer-overflow at XmlLength 7, 12 and 24 on the one-line FrameSet of `testxmlchan.c`, and, with Indent 1 at XmlLength 12, lines C cannot read back.

`docs/c-library-bugs.md` has 59 open entries, where `main` has 52.

## Discrepancies for the Rust port

`docs/rust-c-differences.md`, "XmlChan", has each with C's, Rust's and Java's behaviour; these are the ones the Rust port may want to change.

- **Departures from C without a reason given**: a top-level Axis, SkyAxis or PointSet is refused; messages quote attribute values and character data decoded; `&#32;` outside every element is taken as white space; the wrapper of `c-element-in-open-element` is quoted ending `/>`; an end tag whose name is not a name gets one message of C's two; and `node_from_element`'s eager checks give other errors than C's for an unread `_isa` element, an Object named as a value, a value named as an Object, a nested Object of an unknown class (AST__LDERR where C gives AST__OCLUK), an unregistered IntraMap (the message on one line naming `astLoadIntraMap(IntraMap)`), and a value element without a value before an `_isa` element without a class.
- **quick-xml's messages**, in 25 of the probe's cases where C refuses too and in six where C reads the document.
- **Departures from the standard as well as from C**, from what quick-xml does not check: names (`1p:name`, `xmlns:1p`, `Ax/is`), `--` in a comment, a PI target `XML` or none, and a DOCTYPE with text after its name or subset, each of which C and the standard refuse and Rust reads; every carriage return kept, against C's `CleanText` and XML 1.0 §2.11, where the module documentation (`mod.rs:164-165`) speaks only of one before a line feed; and a byte order mark passed over wherever a read starts, where the standard allows one only at the start of the text and C refuses it.
- **Cases where Rust shares C's departure** and Java follows the standard: the namespace rules, attribute-value white space, `&#1;` decoded and read, the internal subset, a CDATA section outside every element at Skip 1, text the source ends in dropped, the writer's tab, line feed and carriage return, characters XML forbids, and an XmlPrefix that is not a name, which C refuses and Rust writes, `a:b` and white space then not reading back.
- **Lines cut inside a UTF-8 character**: Rust decodes each line of a SourceFile or standard input on its own, reading a cut character as U+FFFD (`channel/base.rs:113-124`), and its `FileSource` ends the text at such a line (`channel/source_sink.rs:105-121`), so neither reads back the lines C's XmlChan writes with XmlLength set, as C does.
- **Lines cut inside values and names**: `output_text` cuts where C's `OutputText` cuts, but after a character a cut would fall inside (`channel/xmlchan/write.rs:303`, 387-389), so that its lines, given as a file, are read as other values or refused, as C's are (`write-cut-inside-value`, `write-cut-inside-name`).
- **Quirks file**: the top-level case of the empty-element read and the `OutputText` over-read are not in it.

## What the STC-X phase will need

- **Rust's STC-X reader**, from which Java's will be ported: C's IVOA format, about 35 functions of `xmlchan.c` from `MakeAstFromIVOA` down, building Stc Regions, Frames and AstroCoords KeyMaps; Java has the Stc classes, AstroCoords and the Regions they hold.
- **C's `ivoa` corpus rows**, added after the pin (`2294a388` to `9b7bba62`: `teststc`'s, jniast's and `testcorruptinput`'s STC-X documents), and so a pin move to `9b7bba62` or later.
- **The hooks left for it**: `XmlChan.isUsable` already takes an element in an IVOA namespace as unusable and sets the format default to IVOA, and `XmlChan.read` in the IVOA format gives C's AST__INTER `MakeAstFromIVOA does not support IVOA class` for every element; the reader will replace that branch, on this phase's tokenizer and element reader, which read only conforming XML.
- **jniast's `StcTest.testReads` and `testChandra`**, which `StcTest`'s Javadoc leaves for that phase.
- **A decision** on whether STC-X documents are validated against the STC-X schema, which the design leaves to that phase.
- **StcsChan** is a separate class and phase; the corpus's `stcschan` row waits for it.

## Checks run

| Check | Result |
| --- | --- |
| `mvn verify` on JDK 25.0.5.1 (Error Prone, Checkstyle, PMD, tests, Spotless) | BUILD SUCCESS, 5,943 tests, 0 failures, 0 errors, 0 skipped |
| `mvn test -Djvm=/opt/homebrew/opt/openjdk@27/bin/java` (27.0.1) | BUILD SUCCESS, 5,943 tests, 0 failures, 0 errors, 0 skipped |
| `prek run --all-files` | every hook passed |
| `tools/probes.sh run` of `xmlchan_read_probe` on the builds of `bd21b6d2` that `tools/probes.sh build` makes | every earlier case unchanged and in its order, the cases Task 10 and the follow-up added among them, and `std-text-at-end` and `std-bom` added last of the `std-` cases but for the follow-up's two `std-cr-line-end-` cases |
| Each reproducer of the phase on the sanitiser, default and unsanitised builds of `bd21b6d2` | as each entry records |
| A trial `git rebase -i --autosquash` of the branch onto `main` | applied cleanly, the tree the same as the branch's |
| Java 8 | not run locally (no Java 8 runtime); the library is compiled `--release 8` |

## Gaps and risks

- **Java refuses a DOCTYPE with an internal subset**, where the standard would have its entity declarations applied; no AST or STC-X document carries one.
- **The deferred minor findings** of the task reviews were all fixed in the follow-up.
- **`GrfBackendsTest`**, outside this phase, parses SVG with a JDK factory that is not hardened.
