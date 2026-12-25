# Pure-Java AST: phase 20 survey of upstream commits

Every commit, merges left out, between the pins of phase 16 and those of phase 20, with the task of [the plan](../superpowers/plans/2026-12-24-pure-java-ast-phase20-sync.md) that takes it or the reason none does.
Subjects are given in this repository's spelling.

## What the move changed

- 20 of 6,428 tests failed.
  Twelve held only a number of fixtures, or a table of C's output for the fixtures that C had captured again.
  The rest are deferred by task: eight headers, twenty rows of the `wcsconv` corpus, three full dumps and two tests of `FitsChanWcsTest`.
- Of the C probes, nine outputs changed.
  Each is committed again, with the tables converted from Rust that changed, in the task that ports the change, so that each test fails before its port and passes after it.

| Probe | Task |
| --- | --- |
| `overflow_steps_probe`, `splinemap_probe` (both builds) | 2 |
| `fitschan_header_roundtrip_probe` (both builds), `fitslog_probe`, `grismmap_probe` | 7 |
| `yamlchan_asdf_probe` | found by the first task that changes its test |
| `plot_frame_methods_probe` | none: only the rows that print the current time |

- Of the reproducers in `docs/c-library-bugs`, those of `IsMapLinear` with small units and of the PolyMap inverse of a bad target no longer show their bugs.
  Two of the fuzz inputs no longer take long: the dump of a PolyMap with an `NiterInverse` of two thousand million, whose matrix is now found singular, and the spectral header of 40 axes, which is no longer written.
  The others behave as before.

## C, `68ece4ad..c0962e3d`

| Commit | Subject | Outcome |
| --- | --- | --- |
| `c4ce45c9` | test: add an integral-field header to the fixture tree | Task 2: the `ifu.head` fixture |
| `bdc810fc` | Invert a matrix whatever the units of its axes | Tasks 2 and 7: port |
| `4546554c` | Check the transform oracle for a missing section in each direction | Not applicable: C's own checker of the oracle; `TransformOracleTest` already counts the sections it gates |
| `e256cf92` | Solve every matrix without regard to the units of its axes | Task 2: port |
| `bf82358f` | Solve two or three equations directly in the iterative inverses | Task 2: port |
| `d715256c` | Count the output pixels correctly when astRebinSeq normalises | Not applicable: `astRebinSeq`, which Java does not have |
| `5a7e2bde` | Use the rounding errors to decide whether a matrix is singular | Task 2: port |
| `66d0ad2f` | Remove rounding errors from the zeros of an inverse matrix | Task 2: port |
| `7a839528` | Keep the contribution of a constant when simplifying a MatrixMap | Task 3: port |
| `e2e05a95` | Keep the rest frame of a spectral axis that is not quite linear | Task 7: port |
| `e8880df5` | Describe spectral axes with very small or closely spaced values | Task 7: port |
| `377df83d` | Write any array that has fewer pixel axes than world axes | Task 7: port |
| `160edd7b` | Shift a CAR image into range whatever its orientation | Task 5: port |
| `bf6b2f43` | Do not write a header if one pixel axis changes the effect of another | Task 7: port |
| `949100a2` | Write look-up tables with any order of the axes | Task 7: port |
| `73c0a06a` | Check the headers written by testfitsaxes against wcslib | Not applicable: a comparison with wcslib made in Python |
| `a99cad4e` | Avoid a compiler warning from GCC 15 | Not applicable: a compiler warning |
| `09e784dc` | Take an axis beyond NAXIS to have a single pixel | Task 7: port |
| `6887f6ec` | Avoid integer overflow when scaling a PolyMap | Task 7: check (`ScalePolyInputs`) |
| `9bdb5c6d` | docs/issues: record the faults found while checking FITS-WCS headers | Not applicable: records of open faults, which Java has as C does |
| `8abdf2d5` | Keep very small rotations in a MatrixMap | Task 3: port |
| `a06c8a2f` | Correct the XPH projection at its poles and at native longitude 180 | Task 4: port |
| `ca623e22` | Ignore unused projection parameters when a WcsMap cancels with an inverse | Tasks 4 and 8: port |
| `941b08e9` | Find LONPOLE correctly if the reference point is at a celestial pole | Task 8: port |
| `85498339` | Use the right parameter to see if an SZP projection is zenithal | Task 4: port |
| `7216d4b6` | Return the old attribute values from the PLplot graphics module | Not applicable: the PLplot graphics module |
| `028091c9` | ast_tester: add headers with a shifted fiducial point | Tasks 5 and 8: the fixtures |
| `158a0161` | FitsChan: read AIPS GLS with a non-zero reference latitude correctly | Tasks 5 and 9: port |
| `b067b9ba` | Do not write an older encoding for a shifted fiducial point | Task 8: port |
| `0f212d31` | Read a CAR image of the whole sky that does not give its size | Task 5: port |
| `6d7ba3b5` | Find LONPOLE for a zenithal projection with a shifted fiducial point | Task 8: port |
| `4163188e` | docs/issues: record two more faults in the handling of FITS headers | Not applicable: records of open faults, which Java has as C does |
| `3ad6a14e` | Do not write LONPOLE if the celestial and native poles coincide | Task 8: port |
| `71f88758` | Read GLS as SFL in headers from IRAF and in the FITS-PC encoding | Task 5: port |
| `b4ad1a35` | SUN/210: say how LONPOLE is chosen if the fiducial point is moved | Task 8: the Javadoc, if it says how LONPOLE is chosen |
| `e5ffdda6` | Use the AIPS definition of GLS for CLASS headers with no projection code | Task 5: port |
| `d47a59d2` | docs/issues: record that few GLS images can be written as FITS-AIPS or FITS-CLASS | Not applicable: a record of a fault that `bab5a638` fixes |
| `93bb7f99` | Refuse a shifted fiducial point in every encoding that cannot describe it | Task 8: port |
| `bab5a638` | Write the GLS projection in FITS-AIPS and FITS-CLASS headers | Task 9: port |
| `f8e8fc3a` | Replace a FITS-CLASS header correctly in the FitsChan it was read from | Tasks 6 and 9: port |
| `0abd763a` | Find the frequency axis and source velocity of a FITS-CLASS header correctly | Task 6: port |
| `2357efdd` | Write the rest frame of a source that has no velocity | Task 7: port |
| `6f420448` | docs/issues: record four more findings about FITS headers | Not applicable: records of open faults, which Java has as C does |
| `4fd33fb0` | Count the failures in five test programs that clear the status | Not applicable: the exit status of C's test programs |

## Rust, `5b504981..a9052bf4`

| Commit | Subject | Outcome |
| --- | --- | --- |
| `800db148` | Read PVi_0, PVi_3 and PVi_4 of a longitude axis as C does | Task 5: check with the fiducial probe |
| `eb0e822e` | Count the output pixels correctly when rebin_seq normalises | Not applicable: `astRebinSeq`, which Java does not have |
| `0f7be038` | Invert matrices whatever the units of their axes | Tasks 2 and 7: port |
| `6260eaba` | Judge the elements of a matrix by the terms they come from | Tasks 2 and 3: port |
| `968ab3b4` | Cancel WcsMaps whose projections are the same | Task 4: port |
| `879f8745` | Give each axis of a PermMap its own constant when merging it | Task 3: check; Java reads the permutation with `PermGet`, as C does |
| `a027d84f` | Follow C in writing FITS headers and reading GLS projections | Tasks 5 to 10: port |
| `11586e5d` | Move the reference pin to c0962e3d | Not applicable: the pin and documents |
| `ea150942` | Record that two of C's GLS tests overwrite the wrong cards | Tasks 5 and 9: the quirk of C's two GLS tests |
| `714e7245` | Satisfy the lints of Clippy 1.101.0 | Not applicable: lints |

## New tests

| C test | Rust test | Task |
| --- | --- | --- |
| `testmatrixinv.c`, Mappings and flux | `test_matrixinv.rs` | 2 and 3 |
| `testmatrixinv.c`, headers | `test_matrixinv.rs` | 7 |
| `testmapmerge.c`, additions | `test_mapmerge.rs` | 3 |
| `testalign.c`; `testwcsmap.c`, additions | `test_align.rs`, `test_wcsmap.rs` | 4 |
| `testfitsaxes.c` | `test_fitsaxes.rs` | 5, 7 and 8 |
| `testfitschan.c`, additions | `test_fitschan_projections.rs` | 5, 6, 8 and 9 |
| `testrebinseq.c`, `testgrfplplot.c`, additions | `test_rebinseq.rs` | none: not in Java |
| `testkeymap.c`, `testmocchan.c`, `testtable.c`, `testtime.c` | none | none: only their exit status |
| | `test_fitschan_fiducial_oracle.rs` | 5 |
| | `test_fitschan_corpus_write_oracle.rs` | 10 |
