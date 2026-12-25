# Phase 20: sync with upstream matrix solving, projections and FITS headers

Status: approved 2026-12-24.

## Intent

C and Rust have fixed how matrices are solved, how several projections behave, and how many FITS headers are read and written.
Java takes the same fixes, so that the three libraries agree again.

## The pins

| Submodule | From | To |
| --- | --- | --- |
| `reference/starlink-ast-rs` | `5b504981` | `a9052bf4` (upstream `main` on 2026-12-24) |
| `reference/starlink-ast` | `68ece4ad` | `c0962e3d`, the commit Rust pins |
| `reference/starjava` | `e3eab2b2` | unchanged |

C's `master` is ahead of it by pull requests 121 and 128, which evaluate PolyMaps, MatrixMaps and ChebyMaps in blocks for speed.
Rust does not have them yet, so they are the next sync.

## What changes

All of the C range is pull request 136.
Rust follows it in five commits, and fixes some faults of its own.

### To port

1. **Matrix solving** (C `bdc810fc`, `e256cf92`, `bf82358f`, `5a7e2bde`, `66d0ad2f`; Rust `0f7be038`, `6260eaba`).
   `astMtrSolve` and `astMtrSolveVec` replace `palDmat` everywhere: MatrixMap, PolyMap, ChebyMap, SplineMap, resampling and the FITS writer.
   Whether a matrix is singular depends on rounding error, not on the units of its axes.
   `Dmat` goes when nothing calls it.
   An iterative inverse gives bad values for a bad target.
2. **Small elements of a MatrixMap** (C `7a839528`, `8abdf2d5`; Rust `6260eaba`).
   Constants and very small rotations are kept.
3. **WcsMap and XPH** (C `ca623e22`, `85498339`, `a06c8a2f`; Rust `968ab3b4`).
   WcsMaps whose projections are the same cancel, SZP is tested for being zenithal by its third parameter, and XPH is right at its poles and at native longitude 180.
4. **Writing FITS-WCS headers** (Rust `a027d84f`).
   `MakeIntWorld` works from the rounding error expected on each axis (`AddColumns`, `AxisError`), replacing `OrthVectorSet` and `MakeInvertable`.
   The celestial, spectral, tabular and other axes follow it, as do LONPOLE and LATPOLE, and the refusals of FrameSets a header cannot describe.
5. **GLS, FITS-CLASS and the older encodings** (Rust `a027d84f`).
   GLS is read as the AIPS projection unless the header has a CD or PC matrix.
   The velocity, rest frequency and reference channel of a FITS-CLASS header are read and written correctly.
   An encoding is not used for a shifted fiducial point it cannot describe.
6. **CAR images** far from the reference pixel, or of the whole sky with no size given (C `160edd7b`, `0f212d31`).

### To verify, and fix if they differ

Rust found these faults in itself, by comparing with C.
Java was ported with C as the final reference and may not have them.

- `PVi_0`, `PVi_3` and `PVi_4` of a longitude axis (`800db148`).
- A constant shared by two axes of a PermMap (`879f8745`).
- What every encoding writes for each description of the corpus (`a027d84f`).

### Not applicable

`astRebinSeq` and `astQuadApprox`, which Java does not have; the PLplot graphics module; C's build and compiler warnings; Rust's lints and guide.

## What a trial move of the pins showed

20 of the 6,428 tests fail, most of them because a count of fixtures has changed.
The real differences are in reading GLS and FITS-CLASS headers, in inverting the matrices of `ifu.head` and `crota-3d.head`, and in one WcsMap simplification.
Nine of the committed probe outputs change.
That is less than the work, because the old fixtures say little about writing.
Most of the changed behaviour is held only by C's new tests, so translating those comes first in each task.

## Goals

1. The two pins are moved, and the suite runs against the new fixtures.
2. Every C and Rust commit in the two ranges is accounted for in the report: ported, already so, or not applicable, with the reason.
3. C's new tests for what Java has are translated: `testmatrixinv.c`, `testalign.c`, `testfitsaxes.c` and the additions to `testfitschan.c`, `testwcsmap.c` and `testmapmerge.c`.
   A case that cannot be is listed in `deferred/rust-tests.txt` with a reason.
4. Rust's three new C probes (`mtr_solve_probe`, `fitschan_fiducial_probe`, `fitschan_corpus_write_probe`) are converted and pass, and every committed probe is rechecked at the new pin.
5. ASDF and native YAML output are compared with C again, since both use the matrices.
   The 13 singular matrices on which C and Java differed in phase 19 are among them.
6. `docs/c-library-bugs.md` and `docs/rust-c-differences.md` match the new pins.
   Every reproducer is rerun.
   Two bugs are already seen to be fixed: `IsMapLinear` with small units, and the PolyMap inverse of a bad target.
7. No deferred entry exists because of the sync.
8. `mvn verify` passes on JDK 21 and the tests pass on JDK 27; CI covers x86-64 and Java 8.

## Non-goals

- C's pull requests 121 and 128.
- The four ASDF writing bugs that give wrong positions, which pull request 136 does not touch.
- Faults C has recorded as open in `docs/issues`: Java does as C does.
- A new `starlink-ast.jar` for starjava, which follows the merge.

## Anti-goals

- A simplified result that differs from C and Rust.
- A tolerance widened to absorb a changed value.
- Expected values taken from Rust rather than C.
- Iterative inverses slower than C's, or slower than before for two or three axes.
  For four or more, C's general method does more work than the one it replaces, and C itself is slower.

## Approaches

- **One move of the pins, then one task for each area (recommended)**, as in phases 10, 12 and 16.
  What breaks is deferred to a named task, and the matrix work comes first because everything else rests on it.
- **Two phases, matrices and then FITS.**
  Each review is smaller, but Rust moved its pin only once, after all of it, so the first phase would have no C pin that Rust shares.
- **Follow C's 45 commits in turn.**
  Several rewrite what an earlier one added, so code would be ported and then thrown away.

## Order of work

Pins and survey; matrix solving; MatrixMap; WcsMap and XPH; reading (GLS, CAR, FITS-CLASS); `MakeIntWorld` and its axes; LONPOLE and the choice of encoding; writing FITS-CLASS and AIPS; the corpus comparison; report.
The split into tasks is left to the plan.
