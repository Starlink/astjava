# Phase 17: YamlChan and its NATIVE encoding — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task.
> Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** a Java `YamlChan` that writes any Object as NATIVE YAML byte for byte as C does, and reads it back as C does, on an embedded SnakeYAML.

**Architecture:** the low-level part of SnakeYAML 2.7 is compiled from a source root of its own into the same jar.
`YamlChan` extends `Channel`; `YamlEmitter` and `YamlEventReader` are the only classes that name SnakeYAML.
Writing walks the `NativeNode` of an Object; reading builds C's tree of `KeyMap`s (`YamlTree`) and offers its entries to `NativeStream` as a `DataSource`.

**Tech Stack:** Java 8 (`--release 8`), SnakeYAML 2.7 (source, Apache-2.0), JUnit 5, Maven on JDK 21; C and libyaml 0.2.7 for captures.

**Spec:** `docs/superpowers/specs/2026-12-23-pure-java-ast-phase17-yamlchan-design.md`

## Global Constraints

- Everything in `CLAUDE.md`: Java 8 language and APIs, no runtime dependency, every `switch` with a `default`, British spelling, one sentence per line in Markdown, comments that describe the code as it is.
- The pins stay at C `68ece4ad` and Rust `5b504981`.
  Port from `reference/starlink-ast-rs/crates/starlink-ast/src/channel/yamlchan/` (called `$Y` below); `yamlchan.c` is the final reference, and each ported method carries `// C: yamlchan.c <Function>`.
- Expected values come from C: the captures, the corpus or a probe; never from running Rust.
- SnakeYAML's source is changed only as Task 1 lists, each change marked in the source; the lint rules for the project's own code do not change.
- Until phase 18 a read in the ASDF encoding, and until phase 19 a write in it, fails with `AST__NOYAML`: `astRead(YamlChan): The ASDF encoding cannot yet be read.` and `astWrite(YamlChan): The ASDF encoding cannot yet be written.`
- An `IOException` from `source` or `sink` reaches the caller unchanged, as from any Java Channel.
- Work on `u/timj/phase17-yamlchan`; never push; fixes to an earlier commit of the branch use `git commit --fixup <sha>`; commits end `Co-Authored-By: Claude Opus 5.6 <noreply@anthropic.com>`.
- Build: `export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home`.
  A task ends with `mvn -B -o verify -DforkCount=6 -DreuseForks=true` passing.

## Review Focus

1. **A `source` that throws an `IOException` part way through a document**: the caller gets that same exception, not an `AstException` or SnakeYAML's own (Task 4, `aSourceFailureIsPassedOnUnchanged`).
2. **A document larger than SnakeYAML's default limit of 3 million characters**: it reads (Task 4, `aDocumentLongerThanSnakeYamlsLimitIsRead`).
3. **A small document whose aliases expand to millions of values, or whose nesting is thousands deep**: `AST__YAML` at once, with no stack overflow (Tasks 5 and 8).
4. **A failed read followed by another read of the same YamlChan**: the second starts afresh, with its own warnings, and YamlEncoding is as C leaves it (Task 6, `two-documents` of the captures, and `aReadAfterAFailedReadStartsAfresh`).
5. **An application with its own SnakeYAML on the class path**: astjava's jar holds no class outside `uk.ac.starlink.ast` (Task 1, `everyClassIsInThePackage`).

---

### Task 1: Embed SnakeYAML

**Files:**
- Create: `src/snakeyaml/java/uk/ac/starlink/ast/snakeyaml/**`, `src/snakeyaml/README.md`, `src/main/resources/META-INF/licenses/snakeyaml/LICENSE`
- Create: `src/test/resources/yamlchan_native_oracle/`, `src/test/resources/yamlchan_write_oracle/*.asdf`, each with a `README.md` note of its origin
- Create: `src/test/resources/yamlchan_libyaml/reemit.c`, `reemit.txt`, `README.md`
- Modify: `pom.xml`, `.pre-commit-config.yaml` (`exclude`), `.codespellrc` (`skip`), `README.md`, `CLAUDE.md`
- Test: `src/test/java/uk/ac/starlink/ast/SnakeYamlTest.java`

**Interfaces:**
- Produces: `uk.ac.starlink.ast.snakeyaml.{LoaderOptions, DumperOptions}`, `.reader.StreamReader`, `.parser.{Parser, ParserImpl}`, `.emitter.Emitter`, `.events.*`, `.error.{YAMLException, MarkedYAMLException}`, with SnakeYAML's own signatures.

The source is `snakeyaml-2.7-sources.jar` from Maven Central, SHA-256 `f7b972dfc3d51ad08af2f6a6e828b4ed449c718ab6b57673238e6d0460a1a626`.
Keep `LoaderOptions`, `DumperOptions` and the packages `comments`, `emitter`, `error`, `events`, `external`, `parser`, `reader`, `scanner`, `tokens`, with `nodes/Tag`, `util/ArrayStack` and `util/UriEncoder`; leave out any class of these that nothing kept refers to.

The changes, each marked `// Modified for astjava: <what and why>`, and a line under each changed file's header saying that the file is modified:

1. The package `org.yaml.snakeyaml` becomes `uk.ac.starlink.ast.snakeyaml`.
2. `Emitter.chooseScalarStyle`: `if ((ev.isPlain() || ev.isJson()) && (ev.getTag() != null || ev.getImplicit().canOmitTagInPlainScalar()))`.
3. `Emitter`, the `\x` and `\u` escapes: `Integer.toString(ch, 16).toUpperCase(Locale.ROOT)`.
4. `DumperOptions` loses its anchor generator, and `LoaderOptions` its tag inspector, with what only they used.

No change is needed to `StreamReader`: 5.7 million damaged documents gave the same events read whole and a line at a time.

- [ ] **Step 1: Copy the captures** from the Rust submodule: all of `tests/yamlchan_native_oracle/`, and the 561 `.asdf` files of `tests/yamlchan_write_oracle/`.
  Add `src/snakeyaml/java/.*` and `src/test/resources/yamlchan_[a-z_]+_oracle/.*` to the hooks' `exclude`, and the same directories to codespell's `skip`.
- [ ] **Step 2: Capture libyaml's output.**
  `reemit.c` parses each file and emits its events again with `yaml_emitter_set_break(YAML_LN_BREAK)` at each Indent from 1 to 10; `reemit.txt` has a line for each file, `<sha256 of the ten outputs joined> <set>/<file>`, or `refused <set>/<file>` where libyaml refuses it.
  The sets are `native` (36), `docs` (39), `write` (561), `corpus` (99) and `rejected` (48), the last two read from the C submodule.
  The README gives the compile and run commands.
- [ ] **Step 3: Write the failing tests** in `SnakeYamlTest`:
  - `everyFileIsEmittedAsLibyamlEmitsIt`: for each line of `reemit.txt`, parse with a `LoaderOptions` whose code point limit is `Integer.MAX_VALUE`, emit with `setAllowUnicode(false)` and an indent of 2 for an Indent outside 2 to 9, compare the hash, and assert `783` files compared; a `refused` file throws `YAMLException`.
    `corpus/binary-trailer` is compared as refused.
  - `everyClassIsInThePackage`: every `.class` below the directory that holds `AstObject.class`'s package root starts `uk/ac/starlink/ast/`.
  - `theLicenceIsInTheJar`: `/META-INF/licenses/snakeyaml/LICENSE` is a resource whose text contains `Apache License` and `Version 2.0`.
- [ ] **Step 4: Run** `mvn -o test -Dtest=SnakeYamlTest`; expect a compilation failure (no package `snakeyaml`).
- [ ] **Step 5: Add the source and the POM execution**, which a trial showed to build, to rebuild incrementally, and to leave Checkstyle, PMD and Spotless not seeing the tree:

```xml
<execution>
  <id>compile-snakeyaml</id>
  <phase>process-resources</phase>
  <goals><goal>compile</goal></goals>
  <configuration>
    <compileSourceRoots>
      <compileSourceRoot>${project.basedir}/src/snakeyaml/java</compileSourceRoot>
    </compileSourceRoots>
    <compilerArgs combine.self="override"><arg>-Xlint:none</arg><arg>-nowarn</arg></compilerArgs>
    <annotationProcessorPaths combine.self="override"/>
    <showWarnings>false</showWarnings>
    <useIncrementalCompilation>false</useIncrementalCompilation>
    <proc>none</proc>
  </configuration>
</execution>
```

- [ ] **Step 6: Run** the test again; expect PASS.
  Undo change 2, then change 3, and see `everyFileIsEmittedAsLibyamlEmitsIt` fail each time.
- [ ] **Step 7: Document**: `src/snakeyaml/README.md` (version, origin and hash, the four changes, how to take a newer version); a line in `README.md` and the POM's `<licenses>` comment; `CLAUDE.md` says that the tree is not to be reformatted or linted.
- [ ] **Step 8: Verify and commit** "Embed the low-level part of SnakeYAML 2.7" (the captures in a commit of their own before it).

### Task 2: The YamlChan class, its attributes, dump and load

**Files:**
- Create: `src/main/java/uk/ac/starlink/ast/YamlChan.java`
- Modify: `ObjectRegistry.java` (loader), `src/test/resources/astjava-api.txt`, `testsupport/NativeClassesTest.java` (use `StcsChan` as the class that cannot be loaded)
- Test: `src/test/java/uk/ac/starlink/ast/YamlChanTest.java`

**Interfaces:**
- Produces: `public class YamlChan extends Channel` with `YamlChan(InputStream, OutputStream)`, `protected YamlChan()`, package-private `YamlChan(NativeNode)`; `getYamlEncoding()/setYamlEncoding(String)`, `getVerboseRead()/setVerboseRead(boolean)`, `getPreserveName()/setPreserveName(boolean)`; package-private `enum Encoding { ASDF, NATIVE }` and `Encoding encoding()`.

- [ ] **Step 1: Write the failing tests**, translated from `test_yamlchan.rs` lines 93 to 275 and `load_long_item_name`, one Java test for each Rust test, with its expected text.
  The values that matter: defaults ASDF, false, false and Indent 2; `set("YamlEncoding=fits")` is `AST__BADAT`; Indent 0 or 11 is `AST__ATSER` with `astSetIndent(YamlChan): Supplied Indent value (11) is illegal for a YamlChan.` then `Indent must be in the range 1 to 10 inclusive.`, leaving Indent as it was; the class comment `YAML I/O Channel`; items `VerboseRead`, `PreserveName`, `YamlEnc`; `YamlEnc = "UNKNOWN"` loads as unset, `"unknown"` and `"FITS"` are `AST__RDERR`; a dump with Indent 0 loads.
  Add `attributesWorkByName`: `set`, `getC`, `test` and `clear` of the three names in mixed case.
- [ ] **Step 2: Run** `mvn -o test -Dtest=YamlChanTest`; expect a compilation failure.
- [ ] **Step 3: Implement**, in the form of `XmlChan`.
  `setIndent` checks the range; the loader stores Indent without the check, as C's does.
  The messages for a bad encoding name are read from `yamlchan.c` `SetAttrib`.
  `read()` and `write(AstObject)` throw `AST__NOYAML` for either encoding for now.
- [ ] **Step 4: Run** `YamlChanTest`, `JniastApiTest`, `LoaderTableTest`, `NativeClassesTest`; expect PASS.
- [ ] **Step 5: Verify and commit** "Add YamlChan with its attributes, dump and load".

### Task 3: Write the NATIVE encoding

**Files:**
- Create: `YamlEmitter.java`, `YamlNativeWriter.java`
- Modify: `YamlChan.java` (`write`)
- Test: `YamlNativeOracleTest.java`, `YamlEmitterTest.java`

**Interfaces:**
- Consumes: `NativeWriter.use`, `NativeWriter.writesIsA`, `NativeWriter.formatDoubleG`, `Channel.writeLine`.
- Produces: `final class YamlEmitter` with `YamlEmitter(LineSink sink, int indent, YamlChan.Encoding encoding)`, `interface LineSink { void write(String line) throws IOException; }`, `void startDocument()`, `void endDocument()`, `void startMapping(String key, String tag)`, `void endMapping()`, `void string(String key, String value, boolean quote)`, `void number(String key, double value, boolean exact)`, `void number(String key, long value)`, `static String fmtDouble(double value, boolean exact)`; `YamlNativeWriter.write(NativeNode node, YamlEmitter out, int full)`.

- [ ] **Step 1: Write the failing tests.**
  - `YamlNativeOracleTest.everyObjectWritesAsCWrites`: each `write` and `write-read-error` row of `cases.txt`, at its Full, byte for byte; asserts 36 compared.
    `double-infinite` is built as `new ShiftMap(new double[] {inf, -inf})`, as in Rust's test.
  - `writtenObjectsAreUnchanged`: the Object's dump is the same before and after, and a second write gives the same text.
  - `YamlEmitterTest.fmtDoubleGivesCsText`: the cases of `$Y/emit.rs` `fmt_double_gives_c_text` and `fmt_double_exact_keeps_every_digit`, with their provenance.
  - `aSinkFailureIsPassedOnUnchanged`: a `sink` that throws an `IOException` on its third line; the same exception reaches the caller of `write`.
  - `YamlChanTest.anAsdfWriteIsNotYetSupported`: `AST__NOYAML`, nothing sent to the sink.
- [ ] **Step 2: Run** them; expect failures with `AST__NOYAML`.
- [ ] **Step 3: Port** `$Y/emit.rs` (the document, the mapping, the scalars, `fmt_double`; not `write_values` or the vectors, which phase 19 needs) and `$Y/native/write.rs`.
  A Writer splits the emitter's text into whole lines for the sink; text left at the end is a last line.
  An unset Object item is not written, with the comment of `write.rs` on why C cannot reach it.
  An emitter refusal is `AST__LYAML`: `astWrite(YamlChan): Failed to emit YAML event.` with the emitter's text after it.
- [ ] **Step 4: Complete `YamlChan.write`** with `channelize`, `unChannelize`, cleared warnings and `flushSinkFile`, as `XmlChan.write` has them.
- [ ] **Step 5: Run** the tests; expect PASS. **Verify and commit** "Write the NATIVE encoding of YamlChan".

### Task 4: Read YAML events

**Files:**
- Create: `YamlEventReader.java`, `YamlEvent.java`
- Test: `YamlEventReaderTest.java`

**Interfaces:**
- Consumes: `NativeStream.LineSource`.
- Produces: `final class YamlEvent` with `enum Kind { STREAM_START, STREAM_END, DOCUMENT_START, DOCUMENT_END, MAPPING_START, MAPPING_END, SEQUENCE_START, SEQUENCE_END, SCALAR, ALIAS }`, `kind`, `anchor`, `tag`, `value`, `quoted`, `String cName()`; `YamlEventReader(NativeStream.LineSource source, boolean verbose)` with `YamlEvent next() throws IOException`.

- [ ] **Step 1: Write the failing tests**, from the tests of `$Y/events.rs`: events of a small document, lazy reading (a counting source shows no line read beyond the one needed), the end asked for once, tags resolved in full, empty lines dropped, CRLF and a byte order mark, `AST__LYAML` for a parse error, an event past the end `AST__INTER`, anchors named as written.
  Rust's tests of its character log have no Java counterpart, as SnakeYAML gives an anchor's name; list them in `deferred/rust-tests.txt`.
  Add:
  - `aSourceFailureIsPassedOnUnchanged`: the `IOException` thrown on line 5 is the one `next()` throws.
  - `aDocumentLongerThanSnakeYamlsLimitIsRead`: 4 million characters over many lines give the expected number of events.
  - `verboseReadEchoesEachLine`: standard output has each line kept.
- [ ] **Step 2: Run**; expect a compilation failure.
- [ ] **Step 3: Implement.**
  A `Reader` hands SnakeYAML one line at a time and keeps an `IOException` it meets, which `next()` throws in place of SnakeYAML's.
  The message of a refusal is `astRead(YamlChan): SnakeYAML parse error:` with SnakeYAML's text after it.
- [ ] **Step 4: Run** `YamlEventReaderTest`; expect PASS. **Verify and commit** "Read YAML events for YamlChan".

### Task 5: Build the KeyMap tree

**Files:**
- Create: `YamlTree.java`
- Test: `YamlTreeTest.java`

**Interfaces:**
- Consumes: `YamlEventReader`, `KeyMap`, `CScan`, `AstObject.chrMatch`.
- Produces: `final class YamlTree` with `YamlTree(YamlEventReader events)`, `KeyMap build() throws IOException`, and `YamlChan.Encoding defaultEncoding()`, null if no tag showed one and still valid after `build` has failed; constants `ASDF_CLASS`, `ANON_TYPE`, `SEQ_TYPE`, `SOURCE_TEXT`, `MAX_YAML_NESTING = NativeStream.MAX_NATIVE_NESTING + 1`, `MAX_YAML_COPIED_VALUES = 100_000`.

- [ ] **Step 1: Write the failing tests**: every test of `$Y/tree.rs`, with its expected values: scalar typing, number spellings, hexadecimal, quoted scalars and their kept text, integers beyond `int`, renamed keys, sequences as vectors, repeated keys, aliases, anchors that collide, the stop at the `gwcs/wcs-` mapping with garbage after it, the encoding from the tags, the errors of the five states, the copy limit, the nesting limit at and past 131, and the binary trailer through a file.
  The deepest tree is built on the 512 KiB stack `NestingLimitsTest` uses for its small stack.
- [ ] **Step 2: Run**; expect a compilation failure.
- [ ] **Step 3: Port** `$Y/tree.rs`, one method for each C function.
  `astChr2Double` is ported beside its caller as `CScan.chr2Double(String)`, with the two tests of `text.rs`.
- [ ] **Step 4: Run**; expect PASS. **Verify and commit** "Build the KeyMap tree of a YAML document".

### Task 6: Read the NATIVE encoding

**Files:**
- Create: `YamlNativeReader.java`
- Modify: `YamlChan.java` (`read`)
- Test: `YamlNativeOracleTest.java`, `YamlChanTest.java`; `src/test/resources/probes/yamlchan_parser_probe.c` and its output

**Interfaces:**
- Consumes: `NativeStream.DataSource`, `NativeStream.Datum`, `Channel.readObject(NativeStream, IntConsumer)`, `YamlTree`.
- Produces: `final class YamlNativeReader implements NativeStream.DataSource` with `YamlNativeReader(KeyMap km, String cls)`, and `static String nativeClass(KeyMap km)`, null for a mapping that is not an AST Object.

- [ ] **Step 1: Write the failing tests** in `YamlNativeOracleTest`, from `test_yamlchan_native.rs`:
  - `everyWrittenDocumentReadsBackAsCReadsIt` (36): dump or error, and YamlEncoding `NATIVE` after.
  - `everyDocumentReadsAsCReadsIt`: the 38 document cases, with the error's messages, `.encoding` and `.warnings`.
    `truncated-in-object`'s warnings are excluded by name, and `excludedDocumentWarningsStillDiffer` holds that they do; `encoding-asdf` expects `AST__NOYAML` until phase 18, by name.
    Where C's message is the parser's own (`AST__LYAML`), the status alone is compared.
  - `everyDocumentStreamReadsAsCReadsIt`: `two-documents`, three reads.
  - `stringsThatLookTypedKeepTheirText`, `encodingSelectsWhatIsRead`.
  And in `YamlChanTest`, `testyamlchan.c`'s NATIVE tests as Rust has them (`native_encoding_roundtrip` through files, `native_item_after_isa`, `native_quoted_text`, the round trips of `native_double_digits`, `native_untagged_object`, `native_large_integer`, `native_isa_end_object`, the NATIVE half of `source_text_key`), and:
  - `aReadAfterAFailedReadStartsAfresh`: a source that gives a document with an unread item, then nothing; the second read fails with C's error for an empty stream and leaves no warning of the first.
  - `anAsdfReadIsNotYetSupported`: the corpus's `shift.asdf` gives `AST__NOYAML` and leaves YamlEncoding `ASDF`.
- [ ] **Step 2: Run**; expect failures with `AST__NOYAML`.
- [ ] **Step 3: Port** `$Y/native/read.rs` and, from `$Y/mod.rs` and `$Y/asdf/mod.rs`, `read_object` and the NATIVE half of `yaml_to_ast`.
  Each item is a `Datum` whose value is `NativeNode.Value.ofString(text)`, as the loaders scan an item's text as C's do.
  `mark()` is constant and nothing is handed back to the source.
  An error gains the context `Error occurred when reading a native AST object.`
  The encoding a read finds is set even when the read then fails, as in C.
- [ ] **Step 4: Run** these; expect PASS.
- [ ] **Step 5: Compare what the parsers accept.**
  The probe reads each case through a C YamlChan and prints the status and the dump.
  Each case is a NATIVE document with one change, with the unchanged document as the control: an unknown directive, `%YAML 0.0`, `1.2` and `2.0`, two `%TAG` lines for one handle, `>` in a flow sequence, an anchor followed by a colon on a value and on a key, an anchor with characters outside letters, digits, `_` and `-`, a tab as indentation, a key longer than 1024 characters, a control character, U+0085 and U+2028 in a scalar, a byte that is not UTF-8, a mapping before the directives.
  `YamlChanTest.parserAcceptanceMatchesC` compares each case's status and dump; a case that differs is a row of the test with its reason, and together they make one entry in `docs/rust-c-differences.md`.
- [ ] **Step 6: Verify and commit** "Read the NATIVE encoding of YamlChan".

### Task 7: The round trip of every native fixture

**Files:**
- Test: `src/test/java/uk/ac/starlink/ast/YamlRoundTripTest.java`; `src/test/resources/deferred/yaml-round-trip.txt` only if a fixture fails

- [ ] **Step 1: Write the test.**
  Every `.map`, `.simp` and `.ast` file below the fixture root (1,072), read through a Channel with `FixtureIntraTransformers` registered, is written through a YamlChan in the NATIVE encoding, read back through a new one, and dumped; the dump equals that of the Object first read, exactly.
  It runs at Full -1, 0 and 1 as three tests, and each asserts the files found, those `deferred/serialisation.txt` lists as not readable, and those compared.
- [ ] **Step 2: Run** `mvn -o test -Dtest=YamlRoundTripTest`.
  A failure is a bug to find by comparing with C (`testchanroundtrip.c` lists none): fix it with a test of its own.
- [ ] **Step 3: See the test fail** for a value lost: make `YamlEmitter.number` write 15 digits, run, and undo it.
- [ ] **Step 4: Verify and commit** "Round-trip every native fixture through YamlChan".

### Task 8: Damaged documents, limits and threads

**Files:**
- Modify: `NestingLimitsTest.java`, `CorruptInputTest.java`, `ThreadsTest.java`
- Create: `YamlMutationTest.java`

- [ ] **Step 1: Write the tests.**
  - `NestingLimitsTest`: CmpMaps nested 130 deep write and read back through NATIVE on the small stack; 131 are refused with `AST__YAML` and `YAML nested more than 131 deep cannot be read.`; mappings nested 3,000 deep are refused with the same.
  - `CorruptInputTest`: `native_yaml_truncated_at_each_line` and `native_yaml_corrupted_at_each_byte`, with Rust's replacement bytes and time limits.
  - `YamlMutationTest`: from `test_yamlchan_mutation.rs`, over the 36 native captures and the documents of `docs/`, 200 mutations each from a fixed seed, on a 1 MiB stack: an Object, or an `AstException` and nothing else, each within 10 seconds.
  - `ThreadsTest.yamlChansOnThreadsGiveWhatOneThreadGives`: eight threads each write and read back the native captures through YamlChans of their own; every text and dump equals the one a single thread gave.
- [ ] **Step 2: Run**; fix what fails, each fix with its own failing test first.
  A stack overflow at the limit means the limit is lowered for Java and recorded, not the stack raised.
- [ ] **Step 3: Verify and commit** "Test YamlChan on damaged documents, at its limits and on threads".

### Task 9: Records and the report

**Files:**
- Modify: `docs/rust-c-differences.md`, `docs/c-library-bugs.md` (only for a bug found), `src/test/resources/deferred/rust-tests.txt`, `CLAUDE.md`, `README.md`
- Create: `docs/reports/<date>-phase17-report.md`

- [ ] **Step 1: List the Rust tests**: each test of `test_yamlchan*.rs` and of `$Y` that is not translated goes in `rust-tests.txt` with `needs ASDF reading (phase 18)`, `needs ASDF writing (phase 19)` or its own reason.
- [ ] **Step 2: Record the differences** from C and Rust met: parser messages, what the parsers accept, and any other.
- [ ] **Step 3: Run the whole suite** on JDK 21, and with `-Djvm=/opt/homebrew/opt/openjdk@27/libexec/openjdk.jdk/Contents/Home/bin/java` on JDK 27; run `prek run --all-files`.
  CI covers Java 8 and x86-64 once the user pushes.
- [ ] **Step 4: Write the report**, as phase 16's: what was done, the rulings with their costs, what waits for phases 18 and 19.
- [ ] **Step 5: Commit** "Report phase 17".
