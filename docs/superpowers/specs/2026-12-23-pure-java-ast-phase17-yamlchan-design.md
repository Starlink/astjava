# Phases 17 to 19: YamlChan

Status: approved by the user on 2026-12-23, with the calls Claude made, after a builder check.

## Intent

YamlChan writes AST Objects as YAML and reads them back, in two encodings: ASDF, the format of the GWCS descriptions that Roman files hold, and NATIVE, a transliteration of AST's own text dump.
C and Rust have it and Java does not.

The user wants it for two reasons (2026-12-23):

- **A standard interface between a backend and a frontend.**
  Firefly's Java backend should be able to extract the WCS from an ASDF file and pass a standard AST FrameSet to the web frontend, which has the Rust library.
  The Rust library's JavaScript interface gives other tools, such as CARTA and Aladin, the same opportunity.
- **C, Java and Rust complete with each other**, so that nobody has to remember which feature is missing from which.

Nothing is urgent: the Firefly team does not need this tomorrow, so the order of the work is chosen for its tests and not for its delivery.

## Goals

1. **The class whole**: `YamlChan`, a `Channel`, with its three attributes, its own Native dump and load, and both encodings read and written.
2. **NATIVE as C has it**: any Object Java can dump is written byte for byte as C writes it, and any NATIVE document C reads gives the Object C gives, or C's error.
3. **ASDF reading as C has it**: every reader of `yamlchan.c`, giving the FrameSet C gives, or C's error, for every document of C's YAML corpus and of Rust's read captures.
4. **ASDF writing as C has it**: byte for byte what C writes for every case of Rust's write captures, and nothing, with no error, for an Object ASDF cannot hold.
5. **The round trip the user asked for**: Native text read, written as NATIVE YAML, read back and dumped as Native text, compared with the first dump, over every native fixture, as `XmlRoundTripCorpusTest` does for XmlChan.
6. **The backend's path shown to work**: a test reads an ASDF document, writes the FrameSet through a `Channel`, reads that text back, and gets the same dump and the same transformed points.

## Non-goals

- **ASDF that C does not handle**: a WCS nested below the top level, spectral and temporal frames, binary blocks as array sources, `$ref`.
  In particular the reader looks for a `gwcs/wcs` object only among the entries of the top-level mapping, as C does.
  A Roman file keeps its WCS below a `roman` key, and C's corpus holds the refusal (`rejected/nested-wcs`).
  The user will improve ASDF handling in C, Rust and Java in step, later (2026-12-23).
- **A new public API for parsing an ASDF file.**
  The caller gives the YAML text through `source` or an `InputStream`, as for any Channel; the read stops at the end of the WCS, so binary blocks after the YAML do no harm.
- **SnakeYAML's object layer** (constructors, representers, resolvers), which can instantiate classes named by a document.
- **The layout of a C library built with libfyaml.** Java matches the libyaml build, as Rust does.
- **Upstream reports.** Bugs found in C, and departures of Rust, are recorded here; sending them is the user's to do.

## Anti-goals

- A runtime dependency.
- Output that is valid YAML or ASDF but not C's bytes.
- A reader or writer derived from the ASDF schemas instead of from C's.
- An expected value taken from running the Rust port.
- A comparator that normalises layout, or a tolerance with no analogue in the original.
- An unchecked failure, a stack overflow or an endless loop on a bad document: a backend feeds this code files from the network.

## Decisions made with the user

All 2026-12-23.

- **SnakeYAML is embedded, in a directory tree of its own, with minor local modifications.**
- **Java stays the same as C**, the top-level limit included; improvements to ASDF are made in all three in step.
- **NATIVE comes first**, read and write, since its round trip is a well-defined test.

## Approaches

### The YAML parser and emitter

1. **Embed the low-level part of SnakeYAML 2.7** (chosen by the user).
   It is under the Apache License 2.0, which LGPL-3.0-or-later code may include, has no runtime dependencies, runs on Java 8, and has libyaml's design: a stream of events in both directions.
   The cost is that its later fixes are taken by hand.
2. **Port libyaml.**
   It would give libyaml's own messages, for some 5,000 lines to write and maintain.
   The trial below shows no gain in the output.
3. **SnakeYAML's jar, shaded or as a dependency.**
   A dependency breaks the rule that astjava ships alone, and an unmodified emitter does not write C's bytes.

The trial, a throwaway program, read each file and wrote its events again with SnakeYAML 2.7, and compared the bytes with C libyaml 0.2.7 doing the same.

| Files | Unmodified | With the two modifications |
| --- | --- | --- |
| ASDF that C wrote (Rust's write captures) | 290 of 561 | 561 of 561 |
| NATIVE that C wrote (Rust's native captures) | 35 of 36 | 36 of 36 |
| C's corpus, documents read | 5 of 99 | 98 of 99 |
| C's corpus, documents refused | 6 of 48 | 46 of 48 |

The three that still differ are refused by both parsers, with different text.
The trial used SnakeYAML's own events and default settings, at an indent of 2; other indents, and events the port builds, are held by the captures.

### The order and size of the work

1. **NATIVE, then reading ASDF, then writing it, as three stacked pull requests** (chosen by the user).
   NATIVE is small, and proves the YAML layer both ways before the ASDF code is laid on it.
2. **Reading ASDF first**, as Rust did, gives Firefly its part sooner, which is not needed.
3. **One pull request** would hold some 16,000 lines of Rust's code ported at once, too much to review.

## The three phases

| Phase | Branch | Delivers |
| --- | --- | --- |
| 17 | `u/timj/phase17-yamlchan` | SnakeYAML embedded; `YamlChan`, its attributes, dump and load; the YAML layer; NATIVE read and written; the round trip |
| 18 | `u/timj/phase18-asdf-read` | Every ASDF reader; the corpus; the backend's path |
| 19 | `u/timj/phase19-asdf-write` | Every ASDF writer; the write captures; `testyamlchan.c` complete |

Each is planned, reviewed and reported on its own, and starts from the one before.
This document is the design of all three; what a phase learns that changes it is recorded here as a dated revision.

Until phase 18 a read that selects the ASDF encoding, and until phase 19 a write that does, fails with `AST__NOYAML` and a message that says that the ASDF encoding cannot yet be read, or written.
ASDF is C's default encoding, so in phase 17 a new YamlChan writes only once YamlEncoding is set to NATIVE.
A read selects NATIVE by itself, from the document's tags, when YamlEncoding is not set.

## Constraints

- The pins stay at C `68ece4ad` and Rust `5b504981`; neither has moved.
- `CLAUDE.md` holds: Java 8, no runtime dependency, no heuristic, C as the source of expected values, British spelling, Markdown with one sentence per line.
- Code is ported from Rust (`channel/yamlchan/`) with `yamlchan.c` as the final reference.
- A bug found in C goes in `docs/c-library-bugs.md` with a reproducer, and Java follows C unless C crashes, hangs or reads memory it should not.
  A difference between the three goes in `docs/rust-c-differences.md`.
- Public names follow what jniast's generator would give, as they do for the other classes jniast lacks.

## Design

### SnakeYAML

- **Where**: a source root of its own, `src/snakeyaml/java`, compiled into the same jar, under the package `uk.ac.starlink.ast.snakeyaml`, so that it cannot meet an application's own SnakeYAML.
- **What**: the reader, scanner, parser, emitter, events, tokens and errors, and the few classes those need.
  Nothing of the constructor, representer, resolver, serialiser, composer or introspector.
- **Modifications**, each marked in the source with a comment that says what differs and why, and listed in a `README.md` beside the source with the version, the origin and how to take a newer one:
  1. the package name;
  2. a plain scalar with a tag is written plain where its text allows, as libyaml writes it (`!unit/unit-1.0.0 deg`), and not quoted;
  3. the hexadecimal digits of an escape are upper case, as libyaml writes them;
  4. whatever cutting out the unused layers needs.
- **Licence**: every file keeps its header, modified files say that they are modified, as the licence requires, and the licence's text goes in the source tree and in the jar's `META-INF`.
  `README.md` and the POM name it.
- **Lint**: the tree is exempt from the project's formatter, Checkstyle, PMD, Error Prone, doclint and codespell, by path, so that it stays comparable with its origin.
  The rules for the project's own code do not change.
- **Settings**: `allowUnicode` false; the limit SnakeYAML puts on a document's size (3 million characters) is lifted, since C has none and an ASDF file can hold long arrays inline.

### YamlChan

- **Constructors**: `YamlChan(InputStream in, OutputStream out)` and the protected `YamlChan()` for a subclass that overrides `source` and `sink`, as XmlChan has.
- **Attributes**, through `set`, `getC`, `test` and `clear` too:

  | Attribute | Java | Default |
  | --- | --- | --- |
  | YamlEncoding | `String`, `"ASDF"` or `"NATIVE"`, in any case | ASDF; a read with it unset sets it to the encoding the document's tags show |
  | VerboseRead | `boolean` | false |
  | PreserveName | `boolean` | false |

  The defaults YamlChan gives Channel's own attributes, and the values of Indent it refuses, are C's.
- **Dump and load**: `VerboseRead`, `PreserveName` and `YamlEnc`, byte for byte.
- **Classes**: package-private beside the others in `uk.ac.starlink.ast`, named `Yaml...`, one for each subject, as the `Xml...` classes are.
  Only one of them names SnakeYAML.

### The YAML layer

- **Reading** gives the parser one line at a time, as C's `AstYamlReader` does: empty lines dropped, a newline added to each, an echo to standard output with VerboseRead.
  The parser is never given a line past the one it needs, and no event is asked for once the WCS has ended.
  So what follows the YAML is not read.
- **The tree** is C's tree of `KeyMap`s, with C's keys, sort orders, scalar types and handling of anchors and aliases (Rust's `tree.rs`).
  The readers lean on KeyMap's conversions, and each stays comparable with C's.
- **Writing** gives the emitter C's events and settings, and C's `FmtDouble`.
  The sink gets whole lines.
- **A parser's refusal** is `AST__LYAML`, as in C.
  C's first line names libyaml ("libyaml parse error:"); Java's names SnakeYAML in its place, since libyaml would be false, and SnakeYAML's own text and position follow.
  Tests of these compare the status alone.
  Every other error has C's status and text.
- **Limits**: Rust's, with its values and its `AST__YAML` refusals: the nesting of the YAML and of the Mappings, the number of Mappings, the values aliases copy, the values given to simplifications, the axes of a frame, and the writer's own.
  C has none, and overflows its stack or runs for minutes on small documents.
  A limit that guards Rust's stack is checked against Java's on the smallest stack the tests use, and is lowered only if a document within it overflows.

### NATIVE

- **Writing** walks the `NativeNode` a class dumps to, as `NativeWriter` and `XmlWriter` do, so no class needs code of its own.
  C's rules for Full, for the `IsA` marks and for quoting are Rust's `native/write.rs`.
- **Reading** gives the entries of the tree to `NativeStream` as its `DataSource`, C's `GetNextData`, so the loading, the warnings, Strict and ReportLevel, and the errors of a corrupt description are Channel's own.
  `NativeStream` reads a whole description before it loads any of it, so when a loader fails it does not report the items that the classes loaded before the failure left unread, as C does.
  That is a known difference of every Java Channel, and of Rust, stated in `NativeStream`'s Javadoc; this phase does not change it.

### ASDF

- **Reading**: one method for each C reader, with the same name in Java's style, building Mappings in the shape C builds them.
- **Writing**: C's KeyMap tree, then the emitter.
  `write` changes nothing in the Object it is given, where C leaves marks in the Proxy of a CmpMap.
- `astFrameChain`'s and `astMtrEuler`'s Java counterparts are ported with the reader or writer that first needs them.

## Tests

Expected values are C's.
C's corpus is read from the C submodule, as the other fixtures are.
Rust's captures of C are copied into `src/test/resources`, each phase copying the directory it needs, with a README that names the Rust commit, as `simplify_trnnd_oracle` is.
CI does not check out the Rust submodule, and the build does not come to need it.
The three directories hold 6.7 MB, about 1 MB compressed.

### Phase 17

1. **The round trip**: all 1,072 native fixtures C's `testchanroundtrip.c` sweeps, exact, with Full at -1, 0 and 1.
   A fixture Java's Channel cannot read is already deferred, with its reason, and is the only kind left out.
   The test asserts its count.
2. **Rust's native captures**: the 36 files C wrote, byte for byte, and what C reads back; the hand-written documents, with C's result, error, encoding and warnings.
   The warning of one, `truncated-in-object`, is the difference described under NATIVE: it is deferred by name, as Rust excludes it, with a test that it still differs.
3. **The embedded parser and emitter**: every YAML file of the captures and the corpus is read and written again, and must be libyaml's bytes, which a small C program captures once.
4. `testyamlchan.c`'s NATIVE and dump tests, and Rust's tests of the attributes and of NATIVE.
5. Limits and damaged documents, for the YAML layer and NATIVE.
6. Two threads or more reading and writing through YamlChans of their own, in `ThreadsTest`.

### Phase 18

1. **C's corpus**: 99 documents read and 48 refused.
2. **Rust's read captures**, `step_shape`, `reader_branches` and `c_written`.
3. The reading tests of `testyamlchan.c`, and the backend's path (Goal 6).
4. Rust's mutation test: each document damaged many ways gives an Object or an `AstException`, in bounded time.

### Phase 19

1. **Rust's write captures**: all 561 ASDF files byte for byte, the cases that write nothing, the errors, and what C reads back from each.
2. The rest of `testyamlchan.c`.
3. FrameSets read back transform points as those written do.

Numbers that pass through `Math`'s functions can differ from C's in the last digit, and between runtimes; a test allows that only by the rules the other corpora have.
A case that cannot match is deferred by name with its reason, with a test that it still fails, and the aim is that none is.

## Done, for each phase

- `mvn verify` passes on JDK 21, the tests pass on the newest JDK, and CI passes on Java 8 and x86-64.
- No other class's transforms or dumps change.
- The report in `docs/reports/` lists what was done, the rulings, and what is left; `deferred/rust-tests.txt` lists each Rust test not translated, with its reason.
- `CLAUDE.md` and `README.md` say that SnakeYAML is embedded, where, and that it is not to be reformatted.

## Left to the builder

- How the second source root is compiled and exempted from the lint.
- Which extra SnakeYAML classes the low-level part needs.
- The names and the split of the `Yaml...` classes.
- How the libyaml bytes of phase 17's third test are captured and kept.

## Calls made in writing this, for the user to check

- Three phases, 17 to 19, under this one design.
- The package `uk.ac.starlink.ast.snakeyaml` and the source root `src/snakeyaml/java`.
- `AST__NOYAML` for the ASDF encoding until its phase.
- Parser errors that name SnakeYAML, compared by status alone.
- Rust's limits, which C does not have.
- Rust's captures copied into this repository.
- The warning C gives when a read fails partway left as it is in the other Channels.
