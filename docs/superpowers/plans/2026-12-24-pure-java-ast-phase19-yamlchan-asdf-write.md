# Phase 19: YamlChan writes ASDF — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task.
> Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** a `YamlChan` that writes a FrameSet, Frame or Mapping as the ASDF document C writes, byte for byte, or writes nothing, with no error, where ASDF cannot hold it.

**Architecture:** the writers build C's tree of KeyMaps, one KeyMap for each ASDF object, and only a whole tree is given to the emitter, so an Object that cannot be written sends nothing to the sink.
Seven package-private classes do it, one for each subject: `YamlAsdfEmitter` (tree to YAML), `YamlAsdfTree` (tags and entries), `YamlAsdfLeaf` (one ASDF object from numbers), `YamlAsdfMappings` (each class of Mapping), `YamlAsdfPatterns` (the sequences that make one transform), `YamlAsdfSimplify` (a step's transform) and `YamlAsdfSteps` (Frames and FrameSets), with `YamlAsdfWriter` holding the state of a write and its limits.
Nothing in the Object written is changed, not even for a moment: a Mapping needed with another Invert is copied, and what C notes in an Object's Proxy travels beside the Mapping.

**Tech Stack:** Java 8 (`--release 8`), JUnit 5, Maven on JDK 21; the C library at the pin for probes.

**Spec:** `docs/superpowers/specs/2026-12-23-pure-java-ast-phase17-yamlchan-design.md`, sections "The YAML layer", "ASDF" and "Phase 19"

## Global Constraints

- Everything in `CLAUDE.md`: Java 8 language and APIs, no runtime dependency, every `switch` with a `default`, no heuristics, British spelling, one sentence per line in Markdown, comments that describe the code as it is.
- The pins stay at C `68ece4ad` and Rust `5b504981`.
  Port from `reference/starlink-ast-rs/crates/starlink-ast/src/channel/yamlchan/asdf/write/` (called `$W` below) and `emit.rs` beside it; `yamlchan.c` is the final reference, and each ported method carries `// C: yamlchan.c <Function>`.
- Expected values come from C: the write captures or a probe; never from running Rust.
- Every error has C's status and its whole text; only `AST__LYAML` is compared by status alone.
- An `IOException` from `sink` reaches the caller unchanged, as in the NATIVE encoding.
- `write` returns 1 if it wrote a document, and 0, with nothing sent to the sink and no error, for an Object ASDF cannot hold, one that is not a Mapping included.
- The limits are Rust's, with its `AST__YAML` refusals: `MAX_YAML_WRITE_NESTING` = `MAX_YAML_MAPPING_NESTING + 3`, `MAX_YAML_WRITE_STEP_DEPTH` = `MAX_YAML_WRITE_NESTING + 6`, `MAX_YAML_WRITE_POLYNOMIAL_VALUES` = 1,000,000.
- Work on `u/timj/phase19-asdf-write`, which starts from `u/timj/phase18-asdf-read` at `41c0bfe6`; never push; fixes to an earlier commit of this branch use `git commit --fixup <sha>`; commits end `Co-Authored-By: Claude Opus 5.6 <noreply@anthropic.com>`.
- Build: `export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home`.
  A task ends with `mvn -B -o verify -DforkCount=6 -DreuseForks=true` passing.

## Review Focus

1. **Two threads writing one FrameSet at once, as a server that keeps its FrameSets would**: each gives the document one thread gives, and the FrameSet is unchanged (Task 7, `oneFrameSetIsWrittenByManyThreads`).
2. **A FrameSet ASDF cannot hold, such as one with a SpecFrame, written to a file or stream**: 0, no error, and no partial document; a SinkFile is left as C leaves it (Task 5, `whatAsdfCannotHoldWritesNothing`).
3. **A default locale such as Turkish or German**: the same bytes, `domain` in lower case and the decimal points included (Task 5, `aDocumentDoesNotDependOnTheLocale`).
4. **A sink that throws `IOException` part way**: that exception reaches the caller, and the next write to the same YamlChan gives a whole document (Task 1, `aSinkFailureLeavesTheChannelUsable`).
5. **A FrameSet read from an ASDF file, changed by the caller, then written**: the document describes the FrameSet as it now is, not the file it came from (Task 6, `aChangedFrameSetIsWrittenAsItIs`).

---

### Task 1: The captures, and a tree written as YAML

**Files:**
- Create: `src/main/java/uk/ac/starlink/ast/YamlAsdfEmitter.java`
- Modify: `YamlEmitter.java`; `src/test/resources/yamlchan_write_oracle/` (`cases.txt`, `inputs/`, `*.readback.native`, `*.readback.error`, `*.error`, `README.md`)
- Test: `src/test/java/uk/ac/starlink/ast/YamlAsdfEmitterTest.java`

**Interfaces:**
- Consumes: `YamlEmitter`, `YamlEmitter.fmtDouble(double, boolean)`, `KeyMap.sortedKeys()`, `mapType`, `mapGet1A`.
- Produces:
  - `YamlEmitter`: `startAsdfDocument()` (the line `#ASDF 1.0.0`, then YAML 1.1 with `!` for `tag:stsci.edu:`), and what `emit.rs` needs to write a tagged string, a sequence and a key of any tag; the text of a NATIVE document does not change.
  - `YamlAsdfEmitter.write(YamlEmitter out, String key, KeyMap tree)` (C `WriteValues`): the document, its root tagged `tag:stsci.edu:asdf/core/asdf-1.1.0`.
  - The names of the entries that say something about others: `YAMLTAG`, `YAMLSEQ`, `QUOTE_SUFFIX` = `_QUOTE`, `TAG_SUFFIX` = `_TAG`, `SEQ_SUFFIX` = `_SEQ`.

The 100 inputs of the corpus and of `testyamlchan` are the same bytes in the C submodule as in Rust's repository, and are read from there with `Fixtures.root()`, not copied.
C gives `AST__LYAML` after the error of a sink that fails; Java lets the exception through, as the NATIVE write does.

- [ ] **Step 1: Copy the captures** and give the directory's README the files it now holds.
- [ ] **Step 2: Write the failing tests**: those of `emit.rs` from `fmt_double_matches_the_value_oracle` to `sequences_short_tags_and_node_keys_match_libyaml`, by the same names in Java's style, each building its tree by hand and comparing with a capture, and
  `aSinkFailureLeavesTheChannelUsable`, a sink that throws at the third line and then accepts: the same `IOException` object, then a whole document.
- [ ] **Step 3: Run** `mvn -o test -Dtest='YamlAsdfEmitterTest'`; expect a compilation failure.
- [ ] **Step 4: Implement.**
- [ ] **Step 5: Run** `mvn -o test -Dtest='Yaml*Test'`; expect PASS, the NATIVE captures included.
- [ ] **Step 6: Commit** the captures alone as "Copy the rest of C's ASDF write captures from the Rust port", then "Write a tree of KeyMaps as an ASDF document".

### Task 2: The entries of a tree, and Frames

**Files:**
- Create: `YamlAsdfTree.java`, `YamlAsdfLeaf.java`, `YamlAsdfSteps.java`, `YamlAsdfWriter.java`
- Modify: `YamlChan.java`
- Test: `src/test/java/uk/ac/starlink/ast/YamlWriteOracleTest.java`, `YamlAsdfTreeTest.java`

**Interfaces:**
- Consumes: Task 1; `YamlAsdfFrames.getUcd`; `Erfa.gc2gd` and the reader's constants for tags.
- Produces:
  - `YamlAsdfTree`: `startKeyMap(String tag, boolean isSeq)` (sorted `AGE_DOWN`), `startTransform(YamlAsdfWriter w, String tag, String name, Object inverse)`, `store0C(km, key, quote, value, tag)`, `store1C`, `store0D`, `store0I`, `store1D`, `store1I`, `KeyMap storeKeyMap(KeyMap parent, String key, KeyMap child)`, `getName(YamlAsdfWriter w, String name, Mapping map)`, and the tags of `$W/tree.rs` as constants.
    A KeyMap that is null stands for what ASDF cannot hold: storing into it does nothing, and storing it makes its parent null.
  - `YamlAsdfWriter(boolean preserveName)`; `static KeyMap frame(Frame)`; the nested `MapRef` (`Mapping map`, `Proxy proxy`) and `enum Proxy { UNSET, NO_INV, NOT_ASDF }`; an inverse is null, a `MapRef` or a `KeyMap`, and anything else is `AST__INTER`.
  - `YamlAsdfLeaf`: `ndArray`, `quantity`, `earthLocation`, `time`.
  - `YamlAsdfSteps.writeFrame(Frame)`.

C puts one KeyMap in two places where Rust copies it; Java shares it, as C does.
Only a SkyFrame and a basic Frame are written, by exact class as `$W/frames.rs` tests them; a CmpFrame, SpecFrame, TimeFrame or Region gives null.
The Domain is made lower case with `CScan.toLower`.

`YamlWriteOracleTest` reads `cases.txt`, and for each case writes its Object through `MemoryYamlChan` with the case's settings and compares the document, or 0 and no text, or the status and messages.
Documents are compared exactly, but for the cases of a list `RUNTIME_MATH`, compared by `CValues.nativeStringsWithinLibmRounding`, which are there because the writer takes a sine, cosine or arc tangent for them (`rotate3d`, an earth location), not because they differed.
A list `WAITING` says which roots and classes wait for a later task, and each is asserted not to match yet.

- [ ] **Step 1: Write the failing tests**: `YamlAsdfTreeTest` (the unit tests of `$W/tree.rs`), and in `YamlWriteOracleTest` `framesAreWrittenAsCDoes` (50 documents and 10 that write nothing).
- [ ] **Step 2: Run** `mvn -o test -Dtest='YamlWriteOracleTest,YamlAsdfTreeTest'`; expect a compilation failure.
- [ ] **Step 3: Implement**, and take the `AST__NOYAML` out of `YamlChan.write`; until Task 5 a Mapping or FrameSet gives 0.
- [ ] **Step 4: Run** again; expect PASS.
- [ ] **Step 5: Commit** "Write the Frames of ASDF".

### Task 3: Each class of Mapping

**Files:**
- Create: `YamlAsdfMappings.java`
- Modify: `YamlAsdfLeaf.java`, `YamlAsdfWriter.java`; `MathMap.java`, `CmpMap.java`, `TranMap.java`, `MatrixMap.java` where a package-private accessor is missing
- Test: `YamlWriteOracleTest.java`, `src/test/java/uk/ac/starlink/ast/YamlAsdfLeafTest.java`

**Interfaces:**
- Consumes: Task 2; `ShiftMap.getShifts()`, `WinMap.winTerms()`, `PolyMap.polyCoeffs(boolean)`, `ChebyMap.chebyDomain(boolean)`, `PermMap.storedInPerm()`, `storedOutPerm()`, `WcsMap.getPV(int, int)`; the reader's `PROXY_TYPE`, `DIVIDE_MAPA`, `FITSWCS_CRPIX` and the rest.
- Produces:
  - `YamlAsdfWriter`: `KeyMap writeMapping(MapRef map, Object inverse, String name)`, `writeMappingAtSameLevel`, `writeMappingBelow(int levels, ...)`, `checkNesting(int levels)`; `static Mapping oriented(Mapping map, boolean invert)`, `map` itself if its Invert is `invert`, else a copy with that Invert and `map`'s ID.
  - `YamlAsdfLeaf`: a method for each `write_asdf_*` of `$W/leaf.rs`, and `wcsMapClass(int type)`, whose parameters are in the order of C's hash table.
  - `YamlAsdfMappings`: a writer for UnitMap, ZoomMap, ShiftMap, WinMap, MatrixMap, PermMap, PolyMap, ChebyMap, WcsMap, SphMap, TranMap and CmpMap, for the four kinds of `PROXY_TYPE`, and `addR2D`.

The transform of a PolyMap or ChebyMap whose inverse is iterative, and the size of its table, are as `write_polymap` and `write_asdf_polynomial` decide them; the table's size is found in `long` before it is made.
Rust's `Part::Written` exists to save stack in a chain of TranMaps, and is ported only if Task 7 finds that Java needs it.

- [ ] **Step 1: Write the failing tests**: `YamlAsdfLeafTest` (the unit tests of `$W/leaf/tests.rs`), and in `YamlWriteOracleTest` `mappingsAreWrittenAsCDoes`, the 198 cases of `root=mapping` (159 documents, 35 that write nothing, 4 errors), those whose CmpMap holds a sequence left in `WAITING`.
- [ ] **Step 2: Run** `mvn -o test -Dtest='YamlWriteOracleTest,YamlAsdfLeafTest'`; expect a compilation failure.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** again; expect PASS.
- [ ] **Step 5: Commit** "Write each class of Mapping as an ASDF transform".

### Task 4: Sequences that make one transform

**Files:**
- Create: `YamlAsdfPatterns.java`
- Modify: `YamlAsdfMappings.java` (the CmpMap), `MatrixMap.java`
- Test: `YamlWriteOracleTest.java`, `src/test/java/uk/ac/starlink/ast/YamlAsdfPatternsTest.java`, the existing test of MatrixMap

**Interfaces:**
- Consumes: Task 3; `CmpMap.mapList(boolean, boolean, List, List)`, `Mapping.doNotSimplify()`.
- Produces:
  - `MatrixMap.mtrEuler(String order)`, for `"xzx"` and `"xyz"`: the three angles, or null if the matrix is not a rotation (C `astMtrEuler`).
  - `YamlAsdfPatterns.find(CmpMap map, Proxy proxy)`, which gives nothing, the one CmpMap standing in for the whole, or the chain that the Mappings and the sequences among them make; `findRotate3d`, `findAffine` and `findDivide`, tried in that order.
  - `YamlAsdfPatterns.writeChain(...)`, in a loop, its levels counted with `writeMappingBelow`.

C gives a second appearance of a Mapping in the list a copy of its own; `oriented` leaves no need of it.
After a failed match only the components whose Mappings were in the list searched are written with `NOT_ASDF`.

- [ ] **Step 1: Write the failing tests**: the unit tests of `$W/patterns.rs` and of `mtr_euler` in `mappings/matrix.rs`, whose angles are those the matrix was made from; take the Mappings out of `WAITING`.
- [ ] **Step 2: Run** `mvn -o test -Dtest='YamlWriteOracleTest,YamlAsdfPatternsTest,MatrixMap*Test'`; expect the cases of `affine`, `rotate3d` and `divide` to fail.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** again; expect PASS for all 198.
- [ ] **Step 5: Commit** "Write the sequences of Mappings that make one ASDF transform".

### Task 5: FrameSets, and their steps simplified

**Files:**
- Create: `YamlAsdfSimplify.java`
- Modify: `YamlAsdfSteps.java`, `FrameSet.java`, `YamlChan.java`
- Test: `YamlWriteOracleTest.java`, `YamlChanTest.java`

**Interfaces:**
- Consumes: Tasks 2 to 4.
- Produces:
  - `FrameSet.frameChain()`: a new FrameSet of copies of the Frames on the path from the base to the current Frame, each joined to the next (C `astFrameChain`), with neither ID nor Ident.
  - `YamlAsdfSimplify.simplify(YamlAsdfWriter w, KeyMap transform)` (C `SimplifyAsdf`, `ExpandAsdf`, `MergeAsdf`): the KeyMap simplified, or the one given if nothing was; what it changes is a KeyMap of its own, except where C changes a shared one.
  - `YamlAsdfSteps.writeFrameSet(YamlAsdfWriter w, FrameSet fs)`.

- [ ] **Step 1: Write the failing tests**: in `YamlWriteOracleTest`, `WAITING` emptied and deleted, and `frameSetsAreWrittenAsCDoes` (352 documents and 40 that write nothing) with the total asserted to be 650; in `YamlChanTest`:
  - `whatAsdfCannotHoldWritesNothing`: a FrameSet with a SpecFrame, a Circle and a KeyMap each give 0 and no text; with SinkFile set, the file is what a probe finds C leaves.
  - `aDocumentDoesNotDependOnTheLocale`: with the default locale `tr` and then `de`, the document of a FrameSet whose Domains are `PIXEL` and `WORLD` is the same; the locale is put back in a `finally`.
  - `theEncodingDecidesWhatIsWritten`, and the test that expects `AST__NOYAML` from a write now expecting C's result.
- [ ] **Step 2: Run** `mvn -o test -Dtest='YamlWriteOracleTest,YamlChanTest'`; expect the 352 to fail.
- [ ] **Step 3: Implement**, and make the Javadoc of `YamlChan` and `write` say what is written, what gives 0 and what is refused.
- [ ] **Step 4: Run** again; expect PASS for all 650 cases.
  A case that cannot match is deferred by name with its reason and a test that it still differs; Rust has none.
- [ ] **Step 5: Commit** "Write a FrameSet as a GWCS wcs".

### Task 6: What was written read back, and C's program

**Files:**
- Test: `YamlWriteOracleTest.java`, `YamlChanProgramTest.java`

- [ ] **Step 1: Read back the 561 documents** in `documentsReadBackAsCReadsThem`: 352 give C's dump and 209 give `AST__NOTMP`.
  `size-chain-120` nests 243 deep and is refused by the reader's limit of 131, as in Rust; it is the one exception, and is asserted to give `AST__YAML`.
- [ ] **Step 2: Transform points** in `framesetsReadBackTransformPointsAsWritten`: 351 FrameSets, three points each, forward within 1e-12 of `1 + |value|` and backward within the same or the tolerance of `TRANSFORM_INVERSE_RELAXED`, whose 11 cases and reasons come over; each relaxed case is asserted to need it.
- [ ] **Step 3: Write each Object twice** in `writtenObjectsAreUnchanged`: both writes give the same, and the dump of the Object, with Full at 1, is the same before and after.
- [ ] **Step 4: Translate the writing tests of `testyamlchan.c`**, one for each `write_*`, `*_roundtrip` and other test that `deferred/rust-tests.txt` lists for this phase, with C's values and tolerances.
  Where Rust departs from C because a CmpMap of its own owns its components (`write_divide_hidden_inversion`, `write_component_affine`, `write_repeated_mapping`), Java's shares them, and the test follows C.
- [ ] **Step 5: Add** `aChangedFrameSetIsWrittenAsItIs`: read the corpus documents `divide` and `fitswcs_imaging`, then for each remap the current Frame with a ZoomMap of factor 2 and, in a second copy, invert the FrameSet; each is written, read back, and transforms 25 points as the changed FrameSet does.
- [ ] **Step 6: Run** `mvn -o test -Dtest='YamlWriteOracleTest,YamlChanProgramTest'`; expect PASS, and see a test of each kind fail when one digit of its expectation is changed.
- [ ] **Step 7: Commit** "Test writing ASDF as C's program does, and reading it back".

### Task 7: Limits and threads

**Files:**
- Modify: `ThreadsTest.java`
- Test: `src/test/java/uk/ac/starlink/ast/YamlAsdfWriteLimitsTest.java`

- [ ] **Step 1: Test each limit** at the limit and one past it, with `AST__YAML`, Rust's text and nothing written: the 11 `..._is_refused` tests of `test_yamlchan_write.rs` and `a_polynomial_table_is_bounded`, those at the limit on a thread of 512 KiB (`NestingLimitsTest.onSmallStack`).
  See each fail with its limit raised.
  A limit is lowered only if a Mapping within it overflows that stack.
- [ ] **Step 2: Test the time taken**, each within 10 s: a FrameSet of 2,000 Frames in a chain, a MatrixMap of 1,000 by 1,000, and a polynomial table of 1,000,000 coefficients.
- [ ] **Step 3: Test threads**: `oneFrameSetIsWrittenByManyThreads`, eight threads writing the same FrameSets, `corpus-imaging_wcs`, `corpus-divide` and `tyc-lsst`, 20 times each through YamlChans of their own, every document the capture's; and writing ASDF joins the mixed work of `ThreadsTest`.
  See it fail with `oriented` changed to set and restore Invert in place.
- [ ] **Step 4: Compare with C beyond the captures, once**: write the FrameSets of every native fixture and the 99 of the corpus as ASDF with C and with Java, and explain each difference in the document that records it.
- [ ] **Step 5: Commit** "Test ASDF writing at its limits and on threads".

### Task 8: Records and the report

**Files:**
- Modify: `docs/c-library-bugs.md` and its directory, `docs/rust-c-differences.md`, `src/test/resources/deferred/rust-tests.txt`, `CLAUDE.md`, `README.md`, the spec if the phase changed it
- Create: `docs/reports/<date>-phase19-report.md`

- [ ] **Step 1: Record C's bugs** that Tasks 1 to 7 find, each with a reproducer, and the differences: the three limits, a sink's failure, and any other met.
- [ ] **Step 2: Update `rust-tests.txt`**: no line says `needs ASDF writing (phase 19)`; a test left out has its own reason.
- [ ] **Step 3: Run the whole suite** on JDK 21 and then, with `-Djvm=/opt/homebrew/opt/openjdk@27/libexec/openjdk.jdk/Contents/Home/bin/java`, on JDK 27, one after the other; run `prek run --all-files`.
- [ ] **Step 4: Write the report**, as phase 18's, with what the three phases leave: the reader's and writer's shared limits, and what is to be sent upstream; say in `README.md` and `CLAUDE.md` that ASDF is read and written.
- [ ] **Step 5: Commit** "Report phase 19".
