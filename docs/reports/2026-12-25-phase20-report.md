# Pure-Java AST: phase 20 report

## Summary

Phase 20 took the fixes that C and Rust made to how matrices are solved, how several projections behave, and how FITS headers are read and written, following the plan [`2026-12-24-pure-java-ast-phase20-sync.md`](../superpowers/plans/2026-12-24-pure-java-ast-phase20-sync.md) and its design, [`2026-12-24-pure-java-ast-phase20-sync-design.md`](../superpowers/specs/2026-12-24-pure-java-ast-phase20-sync-design.md).
The pins moved from C `68ece4ad` to `c0962e3d` and from Rust `5b504981` to `a9052bf4`; starjava stays at `e3eab2b2`.
All of the C range is pull request 136.
What each upstream commit became is in the [survey](2026-12-24-phase20-survey.md).
`mvn verify` passes on JDK 21 with 6,493 tests, none skipped, which pass on the JDK 27 runtime too.
Java 8 and x86-64 have not been run; CI covers both once the branch is pushed.
The public API has not changed.

## What was done

| Task | Commit | What |
| --- | --- | --- |
| 1 | Move the reference pins | The pins, the survey and the new fixtures |
| 2 | Solve matrices whatever the units of their axes | `astMtrSolve` and `astMtrSolveVec` (`MtrSolve`) in place of `palDmat` everywhere |
| 3 | Judge the elements of a MatrixMap by the terms they come from | Constants and very small rotations are kept when Mappings are simplified |
| 4 | Cancel projections that are the same and correct XPH at its poles | WcsMap parameters that have no effect are ignored, and SZP is known to be zenithal or not |
| 5 | Read GLS and CAR headers as C does | GLS as the AIPS projection, and CAR images far from the reference pixel |
| 6 | Read the frequency axis of a FITS-CLASS header correctly | The axis, the source velocity and the reference frequency |
| 7 | Write headers for any arrangement of pixel and WCS axes | `MakeIntWorld` works from the rounding error of each axis |
| 8 | Find LONPOLE at the poles and for shifted fiducial points | And an encoding is refused if it cannot describe a shifted point |
| 9 | Write GLS and FITS-CLASS headers as C does | GLS at any reference point, and what FITS-CLASS cannot hold is refused |
| 10 | Compare every FITS encoding of the corpus with C | The comparisons below |

## What a user sees

- An image whose axes have very different units, such as a rotated cube with frequencies in Hz, has an inverse and can be written.
- More images can be written: slices of cubes, long slits, and look-up tables with the axes in any order.
- GLS images with a reference latitude other than zero have the right positions; before, they were wrong.
- FITS-CLASS spectra have the right frequencies and source velocity, whatever the order of the axes.
- An image with a shifted fiducial point is no longer written, as a different image, in an encoding that cannot describe it.

## Comparison with C

- Each of the 166 WCS descriptions of the corpus was written in seven encodings.
  All 1,162 writes give C's status, count and cards in C's order.
  Of the numbers, which the committed test leaves out, 7 differ by more than one part in 10^12, and by no more than three parts in 10^11; C's own two builds differ by more.
- 155 headers were written over themselves in six encodings, and what was then read is the same as with C in all 930 cases.
- 3,836 documents of ASDF and native YAML, from the dumps and headers of C's fixtures and from 400 generated matrices, half of them exactly singular, are the same but for last digits.
  The 13 matrices of phase 19 for which C found an inverse of a singular matrix no longer differ, since C now finds that they are singular.
- 137 tables converted from Rust equal a fresh conversion, but for the colours of plots, rows that depend on the date and one case added here.
  All 83 C probes give the committed output, but for the time and for uninitialised values that C prints.

## C library bugs

Three entries of `docs/c-library-bugs.md` are gone, since C has fixed them: `IsMapLinear` with small units, the axis order of a `-TAB` axis, and the iterative inverse of a bad target.
Two are new.

- The inverse of a TPN projection can fail at the reference pixel, depending on the last bit of the position.
- An AIPS GLS image centred on right ascension 180 and declination -90 is not written, though one a millionth of a degree away is.

Java does as C does in both.
Every other reproducer was run again, and shows its bug as before.
None has been sent upstream by this work.

## Differences from C and Rust

Seven entries of `docs/rust-c-differences.md` are gone, since Rust or C changed, and several are rewritten.
Rust records (`ea150942`) that C's `testgls` and `testglssfl` overwrite the wrong cards of their headers; the Java translations make the headers that were meant.

## Rulings

- `FitsFiducialOracleTest` accepts LONPOLE 200 where C has 20 for four headers whose celestial and native poles coincide.
  The last bit of the reference latitude decides, C does the same at other latitudes, and the image is the same.
  One position of another header, `TPN_at_20_35`, is not compared, for the first of the bugs above.
- The tables `plot_border`, `plot_grid_values` and `plot_frame_methods` are kept as they were: C has not changed what they hold, and a fresh conversion differs only in colours and in rows that print the time.
- `IsMapLinear` is not tested for an axis outside the Mapping, where C crashes.
- A fuzz input of nine axes with SIP is an open finding: it is slow in C too, and was before this phase.

## Times

In nanoseconds for each point of an iterative inverse:

| Mapping | Before | After |
| --- | --- | --- |
| PolyMap, 2 axes | 177 | 120 |
| PolyMap, 3 axes | 350 | 209 |
| PolyMap, 4 axes | 619 | 986 |
| PolyMap, 5 axes | 939 | 1,424 |
| SplineMap | 2,952 | 2,907 |
| ChebyMap | 559 | 508 |

Four and five axes are slower because C's general method does more work; C itself goes from 874 to 1,225 and from 1,404 to 1,932.

## What comes next

C's pull requests 121 and 128 evaluate PolyMaps, MatrixMaps and ChebyMaps in blocks for speed.
They are the next sync, once Rust has them.
