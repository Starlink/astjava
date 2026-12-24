# Pure-Java AST: phase 17 report

## Summary

Phase 17 added `YamlChan` and its NATIVE encoding, following the plan [`2026-12-23-pure-java-ast-phase17-yamlchan-native.md`](../superpowers/plans/2026-12-23-pure-java-ast-phase17-yamlchan-native.md) and the design of all three YamlChan phases, [`2026-12-23-pure-java-ast-phase17-yamlchan-design.md`](../superpowers/specs/2026-12-23-pure-java-ast-phase17-yamlchan-design.md).
Any Object can be written as YAML, byte for byte as C writes it, and read back.
Reading and writing ASDF are phases 18 and 19; until then each fails with `AST__NOYAML`.
The reference pins did not move: C `68ece4ad`, Rust `5b504981`.
`mvn verify` passes on JDK 21 with 6,229 tests, which pass on the JDK 27 runtime too.
Java 8 and x86-64 have not been run; CI covers both once the branch is pushed.

## What was done

| Task | Commit | What |
| --- | --- | --- |
| 1 | Copy C's YamlChan captures from the Rust port; Embed the low-level part of SnakeYAML 2.7 | 70 source files in a package and a source tree of their own, compiled into the same JAR |
| 2 | Add YamlChan with its attributes, dump and load | YamlEncoding, PreserveName and VerboseRead, as in C |
| 3 | Write the NATIVE encoding of YamlChan | The 36 captures of C's output, and 407 strings at every Indent, are matched byte for byte |
| 4 | Read YAML events for YamlChan | SnakeYAML's events, read a line at a time, so that nothing after the YAML is read |
| 5 | Build the KeyMap tree of a YAML document | C's tree, with Rust's limits on nesting and on what aliases copy |
| 6 | Read the NATIVE encoding of YamlChan | The captures and 37 further documents read as C reads them; 226 small documents compare the parsers |
| 7 | Round-trip every native fixture through YamlChan | 1,070 fixtures, at each of the three settings of Full |
| 8 | Test YamlChan on damaged documents, at its limits and on threads | 29,400 damaged documents, a 512 KiB stack, and eight threads |

## The round trip

Every `.map`, `.simp` and `.ast` fixture of the C library but the two that hold a MocChan is read from native text, written as YAML, read back and written as native text, which is the same, exactly.
No fixture needed an exception.

## Damaged documents

A read of a damaged document gives an Object or an `AstException`, within a time limit and on a 1 MiB stack.
The 15,000 damaged NATIVE documents were also read once through C, and each outcome compared.
Beyond what the two parsers accept, every difference is one that a plain Channel shows as well.
That comparison is not kept as a test.

## C library bugs

`docs/c-library-bugs.md` gains two: the XmlChan loader crashes on an `XmlLen` that is not an integer, in any dump, and a YamlChan crashes on an Object in an entry called `SOURCE_TEXT`.
Neither has been sent upstream by this work.

## Differences from C and Rust

`docs/rust-c-differences.md` has a section for YamlChan.
The one most likely to be met is the parser: Java reads ten of the 226 documents that libyaml refuses, and refuses one that it reads.

## What waits for phases 18 and 19

- `deferred/rust-tests.txt` lists 107 Rust tests that need ASDF to be read and 133 that need it to be written.
- `YamlEmitter` writes NATIVE documents only; phase 19 gives it the forms ASDF needs.
- The 147 ASDF documents of the C library's corpus are read as damaged ones only.

## The review of the branch

A review of the whole branch found nothing critical and three things that were fixed.

- A double-quoted string that passed column 80 was folded as SnakeYAML does, not as libyaml does, and the digits of a `\U` escape were in lower case; the text read back was right, but the bytes were not C's.
- A document that repeats two keys in turn took a time that grew as the square of its length, 20 seconds for 200 KB, as in C; it is now in proportion to the length.

Two minor points older than this phase were fixed as well: an item called `IsA` that holds an Object discarded the items of its class, in every Channel, and an error of a Table's entry with no usable type code named the class KeyMap where C names Table.

## Rulings

- Task 1: added theDefaultCodePointLimitRefusesALongDocument beyond the plan — shows why the limit is lifted — nothing if wrong.
- Task 2: an unset YamlEncoding is ASDF, also after a read's value is cleared (C's astMAKE_GET); Rust falls back to the last document's encoding — C and the design agree — if wrong, a caller that clears it after a NATIVE read writes ASDF.
- Task 3: YamlEmitter takes no Encoding; it writes NATIVE documents only until phase 19 adds ASDF — unused code otherwise — phase 19 adds a parameter.
- Task 4: theSourceIsReadLazily and anchors_are_named_as_written follow Rust, with q.2 as an anchor name changed to q_2 — libyaml and SnakeYAML both refuse the dot, saphyr takes it — none, Task 6 probes it against C.
- Task 5: onSmallStack of NestingLimitsTest is made package-private so YamlTreeTest can share it — none.
- Task 6: the parser comparison is a class of its own, YamlParserTest, with 223 cases rather than the 15 or so the plan named — the wider set found a crash (NumberFormatException on "\UFFFFFFFF") — none.
- Task 6: five changes to the embedded ScannerImpl (tab as separator, tab after a tag, ? inside a flow scalar, escapes \/ and tab, surrogate or too large codes) rather than only listing the cases as differences — the user wants Java the same as C, and refusing what C reads could reject a real document — each must be carried to a newer SnakeYAML; README lists them.
- Task 6: a scalar's text ends at a NUL, as C's string does; Rust keeps it — a "\0" escape is otherwise lost — trivial.
- Task 8: compared the outcome of the 15,000 damaged NATIVE documents with C as well as checking they are read or refused (not in the plan) — nothing YamlChan-specific differs beyond the parsers; it found a C crash (XmlLen) and differences recorded in docs — costs nothing in the suite, the comparison is not kept as a test.
- Task 8: AST__INTER is allowed for a key repeated with a sequence, as C and Rust give it for the same documents — a misleading "internal" message for a damaged document, if upstream changes it Java must follow.
- Task 8: mappings nested 3,000 deep as the plan has it, flow sequences 100,000 deep — an indented document grows as the square of its depth.
- After the review: an anchor or alias name has only libyaml's characters, a sixth change to the embedded ScannerImpl, beyond the reviewer's findings — with a % in a name a freed key could make repeated keys slow again or be given out of order, and C refuses such names — if wrong, a document with an accented or dotted anchor is refused, as C refuses it.
- After the review: the C crash and the two differences that the reviewer rated minor are recorded in the documents, no code changed — CLAUDE.md asks for every C bug and difference met — none.
- After the review: the reviewer's declined list stands (ASDF left to phases 18 and 19; a new YamlChan cannot write until YamlEncoding is set; one document to a stream; unChannelize not called when a write fails; line breaks in a Title; VerboseRead and PreserveName not read back through a plain Channel; parser message wording; Java 8 and x86-64 left to CI) — each is C's behaviour, the design's, or that of every other Channel here — if wrong, the first two are what a user meets first.
- After the review: very long Titles that C cuts in the middle of a character and Java at a character stay as they are — the cut is in the Frame's code, not in YamlChan's — if wrong, one garbled character in C only.
