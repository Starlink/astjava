# Pure-Java AST: phase 18 report

## Summary

Phase 18 made `YamlChan` read ASDF, following the plan [`2026-12-24-pure-java-ast-phase18-yamlchan-asdf-read.md`](../superpowers/plans/2026-12-24-pure-java-ast-phase18-yamlchan-asdf-read.md) and the design of all three YamlChan phases, [`2026-12-23-pure-java-ast-phase17-yamlchan-design.md`](../superpowers/specs/2026-12-23-pure-java-ast-phase17-yamlchan-design.md).
The first GWCS object of an ASDF file is read as a FrameSet, which any Channel can then write for a program that knows nothing of ASDF.
Writing ASDF is phase 19; until then it fails with `AST__NOYAML`.
The reference pins did not move: C `68ece4ad`, Rust `5b504981`.
`mvn verify` passes on JDK 21 with 6,299 tests, which pass on the JDK 27 runtime too.
Java 8 and x86-64 have not been run; CI covers both once the branch is pushed.

## What was done

| Task | Commit | What |
| --- | --- | --- |
| 1, 2 | Read the classes, properties and values of ASDF mappings | Class names and versions, typed properties, arrays, quantities, times and Earth locations |
| 3 to 5 | Copy C's ASDF read captures from the Rust port; Read the wcs, frames and transforms of ASDF | Every frame and transform that C reads |
| 4 | End a YAML tag where libyaml does | A change to the embedded SnakeYAML, found by comparing damaged documents with C |
| 6 | Test reading ASDF as C's program does, and passing it on | The reading parts of `testyamlchan.c`, and an ASDF file with 1 MB of binary data after its YAML passed on as a FrameSet |
| 7 | Test ASDF reading at its limits, on damaged documents and on threads | Each limit, large documents, and eight threads |

## Comparison with C

All 339 ASDF documents of the corpus and the captures, and the 386 cases of `yamlchan_asdf_cases.txt`, are read or refused as C reads or refuses them, but for two.
Those two have an axis in radians beside one in degrees, which C scales by a value it never sets; Java refuses them, as Rust does.
Documents that hold a `rotate3d`, a `fitswcs_imaging` or an Earth location are compared within rounding, as their values pass through sines and cosines; every other dump is the same, exactly.

## Damaged documents

Each of the 339 documents was damaged in 200 ways, and each of the 67,800 results is read, or refused with an `AstException`.
20,340 damaged documents were also read once through C and each outcome compared.
What differs is the YAML the two parsers accept, rounding, and the further messages that C adds after an error.
That comparison is not kept as a test.

## C library bugs

`docs/c-library-bugs.md` gains nine, all shown by `yamlchan_asdf_read.c`.
Rust's quirks file already has eight of them; the ninth is a second, wrong message after a time with no `scale`.
Java gives C's results for seven, and departs for the unset scale and the second message.
Four of them give wrong positions or dates with no error: `arcsec` axes 60 times too large, epochs given as numbers read as MJDs, a polynomial with a window evaluated at the wrong place, and Legendre and Hermite polynomials read as Chebyshev ones.
Upstream pull request #91, open when the Rust port last recorded it, changes two of the nine: the epochs, and the message about a version that is too new.
None has been sent upstream by this work.

## Differences from C and Rust

`docs/rust-c-differences.md` gains four: the limits on size, the refused `rad`, a newline in the name of a `wcs`, and the messages after the first error.

## Limits

A document is refused with `AST__YAML` if it nests Mappings more than 129 deep, combines more than 129 in one, simplifies more than 20,000 values, or gives a frame more than 10,000 axes from its transform or `naxes`.
These are Rust's limits; C has none.

## The review of the branch

A review of the whole branch found nothing critical and two things that were fixed.

- A tag with a `/` after its version, such as `shift-1.2.0/x`, which C reads, ended the read with a `StringIndexOutOfBoundsException`; six probe cases now cover it.
- A PolyMap copied all its coefficients to add each one, so a polynomial of 1,000 by 1,000 took minutes; the time is now in proportion to the number.

Four smaller things that it found were fixed too.

- An ASDF file with no wcs was read on into its binary blocks for one line, and 400 MB of zeros exhausted a 512 MB heap; a Channel now keeps nothing of a line after its first NUL, where C's line ends.
- A time that is infinite, or one at an Earth location that is infinite or not a number, gave an Epoch of 1858.877; it is now NaN, as in C.
- A `rotate3d` with an angle that is not a number gave another rotation than C's, because FitsChan took a bad value in a card for a number; it now takes the keyword as one that is not there, as C does, and `fitschan_bad_value_probe.c` compares 31 headers.
- An `affine` of 1,400 by 1,400 was inverted, in 5 seconds, before the limit on simplification refused it; its values are now counted first.

## What waits for phase 19

- `deferred/rust-tests.txt` lists 133 Rust tests that need ASDF to be written.
- In `testyamlchan.c`, the tests that write: the header, the round trips, the Earth location, and the write halves of the tests translated here.
- `YamlEmitter` writes NATIVE documents only.
