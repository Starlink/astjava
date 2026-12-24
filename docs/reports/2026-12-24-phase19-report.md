# Pure-Java AST: phase 19 report

## Summary

Phase 19 made `YamlChan` write ASDF, following the plan [`2026-12-24-pure-java-ast-phase19-yamlchan-asdf-write.md`](../superpowers/plans/2026-12-24-pure-java-ast-phase19-yamlchan-asdf-write.md) and the design of all three YamlChan phases, [`2026-12-23-pure-java-ast-phase17-yamlchan-design.md`](../superpowers/specs/2026-12-23-pure-java-ast-phase17-yamlchan-design.md).
A FrameSet is written as a GWCS `wcs`, and a Frame or Mapping alone as what a `wcs` would hold for it.
An Object that ASDF cannot hold is not written: the write gives 0, sends nothing to the sink and is no error, as in C, whose one exception is listed with its bugs.
With it `YamlChan` does all that C's does.
The reference pins did not move: C `68ece4ad`, Rust `5b504981`.
`mvn verify` passes on JDK 21 with 6,428 tests, which pass on the JDK 27 runtime too.
Java 8 and x86-64 have not been run; CI covers both once the branch is pushed.

## What was done

| Task | Commit | What |
| --- | --- | --- |
| 1 | Write a tree of KeyMaps as an ASDF document | The layout, tags and numbers of C's documents |
| 2 | Write the Frames of ASDF | Frames and SkyFrames, with times and Earth locations |
| 3 | Write each class of Mapping as an ASDF transform | Each class that ASDF has a transform for |
| 4 | Write the sequences of Mappings that make one ASDF transform | `affine`, `rotate3d`, `divide` and `fitswcs_imaging` found among the Mappings of a CmpMap |
| 5 | Write a FrameSet as a GWCS wcs | The steps, and the scalings between degrees and radians merged into them |
| 6 | Test writing ASDF as C's program does, and reading it back | The writing parts of `testyamlchan.c`, and every document read back |
| 7 | Test ASDF writing at its limits and on threads | Each limit, large Objects, and eight threads |

## Comparison with C

All 650 cases of the write captures are written as C writes them: 60 Frames, 198 Mappings and 392 FrameSets, of which 561 give a document and the rest nothing or an error.
Documents that hold a `rotate3d` or an Earth location are compared within rounding, and every other is the same, byte for byte.
Each of the 561 documents is then read back as C reads it, but for a chain of 120 CmpMaps, which is over the reader's limit on nesting.
The 351 FrameSets read back transform points as those that were written.

Once, and not kept as a test, the 1,534 Native dumps of the test data and of C's fixtures were written as ASDF by both.

| Outcome | Dumps |
| --- | --- |
| The same, 653 of them documents | 1,477 |
| One or two numbers differ by one in the last place, from a sine or cosine | 24 |
| The class is not in this library: Plot3D, MocChan or StcsChan | 31 |
| C overflows the stack, and Java refuses a ShiftMap of 65,536 axes | 1 |
| The dump was read differently, a bug here that is now fixed | 1 |

The bug is older than this phase: quotes in the middle of a value of a Native dump were kept, where C removes them.
No Channel writes such a value.

## C library bugs

`docs/c-library-bugs.md` gains eleven, all shown by `yamlchan_asdf_write.c`.
Six of them give wrong positions with no error.

- A TranMap of one Mapping used twice is written with its forward transformation inverted.
- The explicit inverse of a projection, a SphMap or a `rotate3d` is written between scalings to degrees, though it takes radians.
- Two conversions between degrees and radians beside another scaling lose a factor of 57.3.
- A matrix that is not 2 by 2 can be written as an `affine`.
- A ChebyMap with an output of no terms is read back with the wrong domain.
- A bad element of a matrix beside a SkyFrame is written as a number.

The others are the empty name given to every `wcs`, the overwritten Proxy, the stack overflow for many axes, the null pointer reported for a SphMap whose inverse cannot be written, and a check of locks, outside YamlChan, whose time doubles with each TranMap holding one Mapping twice.
Rust's quirks file has the name and the Proxy.
Java has the inverse between scalings, the lost factor, the ChebyMap, the bad element, the empty name and the null pointer, as C does, and none of the other five.
None has been sent upstream by this work.

## Differences from C and Rust

`docs/rust-c-differences.md` gains five: the limits on what is written, what a write changes for a time, a matrix inverted after its CmpMap was made, the inverse of an exactly singular matrix, and the quotes inside a value of a dump, which Rust keeps as Java did.

## Limits

A write is refused with `AST__YAML` for transforms nested more than 132 deep, for a step that nests more than 138 deep when its transform is simplified, and for a polynomial that needs a table of more than 1,000,000 coefficients.
These are Rust's limits; C has none.
What is within them is written on a thread with a 512 KiB stack.
The reader refuses YAML nested more than 131 deep, and each `compose` in another takes two levels.
So a Mapping of more than 64 others joined one at a time in series is written, but neither Java nor Rust reads the document back, though C does.

## Threads

Several threads may write the same Object at once, each with a YamlChan of its own.
C cannot allow that, since it changes the Object while it writes it.
The test of this found one place where Java changed it too, the matrix of a MatrixMap, which is now read from a copy.

## What the three phases leave

- Nothing in `deferred/rust-tests.txt` waits for YamlChan: each of Rust's YamlChan tests is translated or has its own reason not to be.
- To be sent upstream, to C: the 22 bugs of `docs/c-library-bugs.md` that the three phases found: two in phase 17, one of them in XmlChan, nine in phase 18 and eleven in this one.
- To be sent upstream, to Rust: the quotes inside a value of a Native dump, and the other YamlChan differences of `docs/rust-c-differences.md`.
- What ASDF holds that C does not handle, such as spectral and temporal frames and a `wcs` below the top level, waits for a change made in C, Rust and Java together.

## The review of the branch

A review of the whole branch compared 20,500 more Objects with C, and 2,400 documents that were read, changed and written again.
It found nothing critical, and one departure from C, which was fixed: a WcsMap whose explicit inverse ASDF cannot hold was an error, where C writes nothing.
It also found seven of the C bugs above, and three minor points here, which were fixed.

- The IDs of Mappings within an inverted CmpMap were left out of its document; they are now written, as in C.
- The time to write doubled with each TranMap holding one Mapping twice; 131 of them are now written at once.
- A matrix that is not 2 by 2 was written as an `affine` as C does, or was an error if it had fewer than four elements; now neither is written.

The Objects of the review were then compared again: of 24,657 documents, 15 differ from C by more than a last digit.
For 13 of them C finds an inverse for an exactly singular matrix, and does not when it is built without fused multiply-add; for the other two C reads past the end of a matrix of two elements.
