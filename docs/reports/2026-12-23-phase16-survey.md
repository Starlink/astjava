# Pure-Java AST: phase 16 survey of upstream commits

Every commit, merges left out, between the pins of phase 15 and those of phase 16, with the task of [the plan](../superpowers/plans/2026-12-23-pure-java-ast-phase16-sync.md) that takes it or the reason none does.
Subjects are given in this repository's spelling.
"YamlChan phase" is a commit that changes only YamlChan, its documents or its tests, or adds to a shared file a function only YamlChan calls.

## What the move changed

- Two tests failed, both on the number of fixtures: C gained 99 native fixtures under `ast_tester/fixtures/yaml`.
  One of them, `value-nan-inf.native`, holds infinite shifts, which C writes and refuses to read; Java refuses it with C's status.
- Of the C probes, `chebymap_probe` changed, by the ChebyMap fix (Task 2), and `plot_frame_methods_probe` changed only in the rows that print the current time.
- Of the reproducers in `docs/c-library-bugs`, those of the `IsA`, `End` and `Begin` items and of the empty label no longer show their bugs; the others behave as before.

## C, `25a8d20c..68ece4ad` (156 commits)

| Commit | Subject | Outcome |
| --- | --- | --- |
| `7894e1e9` | Design the compiler warnings gate that supersedes PR 102 | Not applicable: compiler warnings, build or notes; no result changes |
| `29ca3d6e` | Disable warnings in Fortran tests unless AST_ENABLE_WARNINGS | Not applicable: compiler warnings, build or notes; no result changes |
| `e66a88c2` | Fix misc string formatting-related warnings in tests | Not applicable: compiler warnings, build or notes; no result changes |
| `b4f0be1b` | Fix warnings from missing or misused status arguments in some tests | Not applicable: compiler warnings, build or notes; no result changes |
| `ad02b19d` | More misc Fortran literal type warnings | Not applicable: compiler warnings, build or notes; no result changes |
| `0817a251` | Suppress warnings building messgen | Not applicable: compiler warnings, build or notes; no result changes |
| `4cc0f903` | ci: annotate compiler diagnostics from GCC's SARIF output | Not applicable: compiler warnings, build or notes; no result changes |
| `7b55980e` | CMake: trim the warning profile and add AST_WARNINGS_AS_ERRORS | Not applicable: compiler warnings, build or notes; no result changes |
| `f45e7516` | ast_tester: fix the warnings in the test programs | Not applicable: compiler warnings, build or notes; no result changes |
| `e754a114` | Fix pedantic, unused and prototype warnings in the library sources | Not applicable: compiler warnings, build or notes; no result changes |
| `0099fbca` | F77 interface: give callbacks and PGPLOT entry points full prototypes | Not applicable: compiler warnings, build or notes; no result changes |
| `c505babc` | Fix -Wsign-compare warnings | Not applicable: compiler warnings, build or notes; no result changes |
| `2a29d9ab` | Add the implementation plan for the compiler warnings gate | Not applicable: compiler warnings, build or notes; no result changes |
| `b0cc78eb` | Remove variables that are set but never read | Not applicable: compiler warnings, build or notes; no result changes |
| `2c253dbd` | Fix format-string warnings and guard a null %s argument | Not applicable: warnings; the `SpecTrans` ZPN read gives the same value |
| `7fd12f07` | Unit: astUnitAnalyser returns ten powers, not nine | Java already as C: `UnitsTest.dimAnalGivesTenPowers` |
| `4f168ed3` | Fix string-operation warnings | Not applicable: warnings; output unchanged |
| `9c91c803` | Fix defects exposed by the uninitialised-variable warnings | Not applicable: Moc and MocChan |
| `bf232f65` | Initialise variables the compilers cannot prove assigned | Task 7: `Overlap` already so in Java, checked by a test; the other initialisations have no effect on a result |
| `69e8b431` | Fix the warnings only the non-threaded build reports | Not applicable: compiler warnings, build or notes; no result changes |
| `6957ebe0` | ast_tester: give plplotutil.c its own prototypes | Not applicable: compiler warnings, build or notes; no result changes |
| `29a793ac` | ci: build every job with the warning profile and gate two on zero warnings | Not applicable: compiler warnings, build or notes; no result changes |
| `5d92c7e0` | Document the warnings gate and survey the next flags | Not applicable: compiler warnings, build or notes; no result changes |
| `6d8461fa` | YamlChan: write and read the AZP projection as zenithal_perspective | YamlChan phase |
| `9d9e61e4` | Plot: test both vector components for AST__BAD | Task 7: port |
| `81eb8af8` | Record the ASDF write crash for unsupported projections in docs/issues | Not applicable: compiler warnings, build or notes; no result changes |
| `f1c7f6ec` | Record the experimental CmpMap Rate implementation in docs/issues | Not applicable: compiler warnings, build or notes; no result changes |
| `43e81f07` | FitsChan: size formatted keyword name buffers like the rest of the file | Not applicable: compiler warnings, build or notes; no result changes |
| `abaf203b` | Merge each file's December 2026 history entries into one | Not applicable: compiler warnings, build or notes; no result changes |
| `a7aad87a` | fixup! Fix format-string warnings and guard a null %s argument | Not applicable: compiler warnings, build or notes; no result changes |
| `62bf98b3` | axis, channel: format with snprintf into the size of the buffer | Not applicable: compiler warnings, build or notes; no result changes |
| `d37e1a54` | docs/issues: record the remaining sprintf calls for conversion to snprintf | Not applicable: compiler warnings, build or notes; no result changes |
| `ab71e918` | Add a YAML corpus of ASDF documents and its checker | YamlChan phase |
| `44e03396` | Report an error for a step with a null transform that is not the last | YamlChan phase |
| `804806f0` | Add YAML corpus rows for a step with a null transform | YamlChan phase |
| `497b4692` | Stop reading a compose or concatenate whose forward list cannot be read | YamlChan phase |
| `150f74c0` | Report an error for a fix_inputs key that is repeated or out of range | YamlChan phase |
| `f06d3ec1` | Report an error for a polynomial with more coefficient rows than fit | YamlChan phase |
| `25dd6630` | Do not read beyond the inperm array when folding an inverse PermMap | YamlChan phase |
| `00149d35` | Test only the window bounds that are set for a one-input polynomial | YamlChan phase |
| `ad35a285` | Fix further crashes on invalid ASDF documents | YamlChan phase |
| `36790646` | Add YAML corpus rows for the compound reader and other read fixes | YamlChan phase |
| `e6c2ca6a` | Stop reading a sky projection whose version the class test refuses | YamlChan phase |
| `8a8f7e80` | Add a YAML corpus row for a fitswcs_imaging projection of an unsupported version | YamlChan phase |
| `832521a7` | Remove the element a failed astMapPutElem<X> added | Already so: `KeyMap.putElem` converts the value before it adds an element |
| `4202290b` | Add a YAML corpus row for a repeated key that changes its value's type | YamlChan phase |
| `77f751b4` | Read the rows of a YAML array in the order of their indices | YamlChan phase |
| `e8281a16` | Add a YAML corpus row for a polynomial with twelve rows of coefficients | YamlChan phase |
| `6888bf3b` | Report an error for a divide of transforms with no outputs | YamlChan phase |
| `a88e7cae` | Add a YAML corpus row for a divide of transforms with no outputs | YamlChan phase |
| `ef9e3c8f` | Declare check_yaml_corpus's fail as taking a printf format | YamlChan phase |
| `2b02adc3` | Leave the YAML corpus out of the default distribution | YamlChan phase |
| `b431c141` | Write an identity step between SkyFrames as an ASDF identity | YamlChan phase |
| `e33f29e2` | Initialise the component transforms of an ASDF compose or concatenate | YamlChan phase |
| `9dfab813` | Make a step whose Mapping cannot be written unwritable | YamlChan phase |
| `9588edc3` | Write an inverted PermMap with the permutation it uses | YamlChan phase |
| `05c6b26e` | Write a PermMap output that is bad for want of constants | YamlChan phase |
| `7bce633c` | Give a YamlChan's sink whole lines only | YamlChan phase |
| `c601f99a` | Write and read numbers as YAML spells them | YamlChan phase |
| `23bdd0a9` | Describe the rows of the YAML corpus that read the spellings of numbers | YamlChan phase |
| `e199c00f` | Write an inverted ZoomMap with the factor it applies | YamlChan phase |
| `8cf7887c` | Read a hexadecimal number with a fraction as a floating point value | YamlChan phase |
| `b76a9990` | Read a quoted YAML spelling of NaN or infinity as a string | YamlChan phase |
| `b39a7deb` | Add a YAML corpus row of hexadecimal numbers | YamlChan phase |
| `4b58fac5` | Name an inverted angle-conversion ZoomMap from its Zoom attribute | YamlChan phase |
| `b0c6ee06` | Say that reading 1e+20 as a number is an extension of YAML 1.1 | YamlChan phase |
| `80092066` | Give a YamlChan a copy constructor | YamlChan phase |
| `f20cccc8` | Describe all that SimplifyAsdf does | YamlChan phase |
| `34475bc7` | Write the mapping of a remap_axes with one output as a sequence | YamlChan phase |
| `a70e9e06` | Write a PermMap with constant outputs as astropy writes the same model | YamlChan phase |
| `efc8ced3` | Do not write a divide whose numerator or denominator cannot be written | YamlChan phase |
| `f61c467a` | Do not write a divide whose inverse cannot be written | YamlChan phase |
| `3e1b5c5c` | Write the operands of a divide in the directions the divide uses them | YamlChan phase |
| `86c640e6` | Do not write an inverted Mapping as a divide | YamlChan phase |
| `d1d070fb` | Do not write a MatrixMap that has no matrix in the direction used | YamlChan phase |
| `1341fe18` | Write a Frame of more than ten axes without overrunning an array | YamlChan phase |
| `459ccd91` | Do not write the components of a CmpMap after a pattern match fails | YamlChan phase |
| `d8a3dc34` | Merge a conversion from degrees to radians with the right factor | YamlChan phase |
| `8cb7dc41` | Merge a conversion into the custom inverse of a scale or affine | YamlChan phase |
| `a51acc7c` | Keep the name and inverse of a compose simplified to one transform | YamlChan phase |
| `ac2ba6c5` | Use each Mapping's own direction in astFrameChain | YamlChan phase: `astFrameChain`, a protected function only YamlChan calls |
| `e6288bd7` | Check the permutations of a divide's PermMaps before writing it | YamlChan phase |
| `faf09a6f` | Write nothing, without an error, for a SkyFrame ASDF cannot describe | YamlChan phase |
| `c6568f2f` | Write nothing, without an error, for a PolyMap with an empty output | YamlChan phase |
| `3e094d2f` | Read an ASDF frame of any number of axes | YamlChan phase |
| `507074af` | Return NULL from astMtrGet for a matrix that does not exist | YamlChan phase: outside YamlChan only WinMap's merge calls `astMtrGet`, and only the diagonal matrix it can use, which always exists, reaches its result |
| `38140f2e` | Do not write a matrix whose bad value stands for a lost inverse | YamlChan phase |
| `95bf93f0` | Read a celestial_frame whose latitude axis comes first | YamlChan phase |
| `7683f234` | Read the healpix and healpix_polar projections | YamlChan phase |
| `0bd2b965` | Read the barycentricmeanecliptic reference frame | YamlChan phase |
| `ed58908c` | Match an affine or rotate3d only among Mappings in series | YamlChan phase |
| `a5263afb` | Check a CmpMap again for an ASDF transform once it is inverted | YamlChan phase |
| `d7ab7ea1` | Flag only the CmpMaps a failed ASDF match searched | YamlChan phase |
| `543e5e81` | Keep the custom inverse of a conversion or identity in an ASDF step | YamlChan phase |
| `ce4a698a` | Test a conversion that cannot be merged into a custom inverse | YamlChan phase |
| `4cddbd61` | Write each Frame axis's own default Symbol, Unit and Label as ASDF | YamlChan phase |
| `b8663202` | Write a vector of one element as an ASDF sequence | YamlChan phase |
| `90911314` | Give an ASDF frame's number of axes when nothing else does | YamlChan phase |
| `b49dac6d` | Fold a PermMap with its custom inverse's own permutation | YamlChan phase |
| `2e257883` | Write a WcsMap's axes in its own order as ASDF | YamlChan phase |
| `734d68ef` | Match the whole of an ASDF class name, not its start | YamlChan phase |
| `f74e35c9` | Search the Mappings in an ASDF CmpMap that has an Ident | YamlChan phase |
| `55315278` | Write a Mapping held twice by an ASDF CmpMap in each direction | YamlChan phase |
| `227c7ef9` | Leave an unset Invert attribute unset after an ASDF write | YamlChan phase |
| `3701da26` | Annul a concatenate's first transform only if it has one | YamlChan phase |
| `d819f35a` | Correct two YamlChan news fragments | YamlChan phase |
| `90f49376` | Mark the unused input YamlChan in Copy | YamlChan phase |
| `a58d9e63` | Say what gwcs does with an ASDF frame's naxes | YamlChan phase |
| `1b2e691f` | Round-trip the Native fixtures through XmlChan and YamlChan | XmlChan half held by `XmlRoundTripCorpusTest`; the rest is for the YamlChan phase |
| `9207be24` | Keep the item after a NATIVE Object's second IsA | YamlChan phase |
| `1244193a` | Read a NATIVE item from its quoted text or at full precision | YamlChan phase |
| `91e1655f` | Write a NATIVE double with all its significant digits | YamlChan phase |
| `2fcc107d` | Mark the end of a dump in testchanroundtrip's difference | YamlChan phase |
| `37b056e8` | Keep the source text of a NATIVE item's first value only | YamlChan phase |
| `97075067` | Do not crash loading a YamlChan dump with a long item name | YamlChan phase |
| `f1061cc8` | Refuse an untagged mapping as the value of a NATIVE item | YamlChan phase |
| `fb22aae3` | Read a NATIVE 64-bit integer item from its text | YamlChan phase |
| `b224219e` | Read an IsA or End item holding an Object as an Object item | Task 8: check, Java reads the item as C now does |
| `ebe5f3ce` | Read a document with an item named SOURCE_TEXT | YamlChan phase |
| `26c2896f` | Say that the PutIntoKeyMap fix also affects ASDF documents | YamlChan phase |
| `f5ba2a05` | Tidy the comments of the NATIVE YAML changes | YamlChan phase |
| `bb3ac386` | Annul the transforms MergeAsdf takes from a concatenate | YamlChan phase |
| `e9432507` | Store a TranMap's results in the PointSet its parent made | Not applicable: a memory leak |
| `3b77396e` | Name an affine, rotate3d or divide that is a whole CmpMap | YamlChan phase |
| `00f67d1c` | Report a missing Begin for a Begin item that holds an Object | Task 8: port |
| `fe0bef7f` | Refuse an ASDF constant whose dimensions is not a number of inputs | YamlChan phase |
| `469ea120` | Give the number of documents the YAML corpus reads as ninety-nine | YamlChan phase |
| `243068e3` | Name the news fragments after pull request 134 | YamlChan phase |
| `fc28fc07` | Size testyamlchan's attribute buffer for any five integers | YamlChan phase |
| `6a5b283a` | Use 64-bit HEALPix indices even with 32-bit pointers | Not applicable: Moc |
| `5f61a946` | Account for x87 excess precision in two numerical tests | Not applicable: tolerances of C tests for x87 arithmetic |
| `38fcbb18` | Match the AST and CNF argument and return types in the tests | Not applicable: portability of C tests, or documentation |
| `4887c259` | Use byte counts for the standalone PRM constants | Not applicable: portability of C tests, or documentation |
| `45bce9c9` | Allow for round-off at the ChebyMap domain boundaries | Task 2: port |
| `8eee8ede` | Avoid writing before the buffer for an empty unit string | Already so: a write before a C buffer, which a Java String cannot make |
| `a867ac16` | Use a fixed word order for Moc range bounds in AST Channels | Not applicable: Moc |
| `79b23a96` | Build fixture paths without relying on PATH_MAX | Not applicable: portability of C tests, or documentation |
| `ce00c081` | Add detailed description of the PR | Not applicable: portability of C tests, or documentation |
| `030c3039` | Record the portability fixes in the prologues | Not applicable: portability of C tests, or documentation |
| `a1807475` | Describe the portability fixes in news fragments | Not applicable: portability of C tests, or documentation |
| `9aceca39` | refactor: change how astMAKE_INITGLOBALS macro works | Not applicable: C's per-thread globals and locks; Task 10 tests Java's own shared state |
| `ccd825fb` | fix: memory leak of thread-specific AstGlobals structures and vtabs | Not applicable: C's per-thread globals and locks; Task 10 tests Java's own shared state |
| `4c1babfe` | perf: speed up ChangeThreadVtab | Not applicable: C's per-thread globals and locks; Task 10 tests Java's own shared state |
| `1a3daf12` | refactor: define macros naming these ManageLock return statuses | Not applicable: C's per-thread globals and locks; Task 10 tests Java's own shared state |
| `254f55d6` | ast_tester: forgot ASAN_OPTIONS=detect_leaks=1 only works on Linux | Not applicable: C's per-thread globals and locks; Task 10 tests Java's own shared state |
| `e7e82dce` | object: low-hanging fruit from review comments | Not applicable: C's per-thread globals and locks; Task 10 tests Java's own shared state |
| `118fc27e` | fix: several class-specific process globals that were not thread-safe | Not applicable: C's per-thread globals and locks; Task 10 tests Java's own shared state |
| `721ac2bc` | docs: add testthreadexit to the PLAN.md test inventory | Not applicable: C's per-thread globals and locks; Task 10 tests Java's own shared state |
| `7485af0e` | fix: do not use the global data of an exited thread that left an Object locked | Not applicable: C's per-thread globals and locks; Task 10 tests Java's own shared state |
| `590c0b2f` | fix: keep libast loaded so that threads can exit safely | Not applicable: C's per-thread globals and locks; Task 10 tests Java's own shared state |
| `42467915` | docs: say that returned strings are freed when a thread exits | Not applicable: C's per-thread globals and locks; Task 10 tests Java's own shared state |
| `6e999b56` | docs: add news fragments for pull request 93 | Not applicable: C's per-thread globals and locks; Task 10 tests Java's own shared state |
| `38378698` | Call LT_INIT after STAR_DEFAULTS | Not applicable: the autotools build |
| `e8450acd` | Link the test programs with -no-install | Not applicable: the autotools build |
| `c13fb1fd` | Add new version to component.xml | Not applicable: the autotools build |
| `8b63b3b2` | Add a news fragment for pull request 138 | Not applicable: the autotools build |

## Rust, `f152fb0f..5b504981` (143 commits)

| Commit | Subject | Outcome |
| --- | --- | --- |
| `edc686c8` | Design a test of what Plot and Plot3D forward to their FrameSet | Not applicable: plans, records, dependencies or a pin move |
| `62186c06` | Plan the test of what Plot and Plot3D forward to their FrameSet | Not applicable: plans, records, dependencies or a pin move |
| `896fc8ec` | Give a Plot3D's FrameSet as Plot gives a Plot's | Not applicable: Plot3D, which Java does not have |
| `61bfbd66` | Test that a Plot and a Plot3D do what their FrameSet does | Task 7: translate the 2-D Plot cases |
| `85af56cb` | Compare a Plot3D's inner Plots after a Frame attribute is set with C's | Not applicable: Plot3D, which Java does not have |
| `e1fac20e` | Group every update of the fuzz targets into one weekly pull request | Not applicable: plans, records, dependencies or a pin move |
| `61fe96bb` | Bump Swatinem/rust-cache | Not applicable: plans, records, dependencies or a pin move |
| `2e02fbae` | Bump smallvec | Not applicable: plans, records, dependencies or a pin move |
| `a28c17d4` | Bump ndarray from 0.16.1 to 0.17.2 | Not applicable: plans, records, dependencies or a pin move |
| `434bac44` | Add the plan for the sync to f0b825e2 | Not applicable: plans, records, dependencies or a pin move |
| `a7d3e484` | Let check_probes_fresh.sh link probes under macOS's bash 3.2 | Not applicable: plans, records, dependencies or a pin move |
| `a2b5a812` | Port the two Plot changes of Starlink/ast PR 132 and its new checks | Task 7: port |
| `a90f4513` | Move the reference/starlink-ast pin to f0b825e2 (Starlink/ast PR 132) | Not applicable: plans, records, dependencies or a pin move |
| `36746ad1` | fixup! Port the two Plot changes of Starlink/ast PR 132 and its new checks | Task 7: port |
| `170b4790` | Follow the move to f0b825e2: fixtures, citations, probe pin line | Not applicable: plans, records, dependencies or a pin move |
| `875d50e7` | Record the sync to f0b825e2 (Starlink/ast PR 132) | Not applicable: plans, records, dependencies or a pin move |
| `7cb9641c` | Mark the f0b825e2 sync plan done and qualify two of its steps | Not applicable: plans, records, dependencies or a pin move |
| `c3e14e51` | Share the expected transform oracle section count | Not applicable: plans, records, dependencies or a pin move |
| `7341f127` | Add the YamlChan design: the class and reading ASDF | YamlChan phase |
| `dd383585` | Add the implementation plan for reading ASDF through a YamlChan | YamlChan phase |
| `563cd856` | Mirror the C library's YAML corpus | YamlChan phase |
| `5845f1fc` | Add the YamlChan type, its attributes, and its Native dump and load | YamlChan phase |
| `8fe27a71` | Add the YamlChan event layer over saphyr-parser | YamlChan phase |
| `41cd650e` | Build the YamlChan KeyMap tree from the YAML events | YamlChan phase |
| `3e3da374` | Move the C reference to the null-transform fix and mirror its corpus rows | YamlChan phase |
| `00716213` | Read the ASDF wcs, its frames and identity transforms in YamlChan | YamlChan phase |
| `ab150596` | Check YamlChan reads against the YAML corpus | YamlChan phase |
| `b6aeabc1` | Write a PermMap entry naming a missing coordinate as bad in its dump | Java already as C: `MappingStateCTest.permMapsWithoutACoordinate` |
| `3dd77449` | Read the ASDF transforms that hold no other transform in YamlChan | YamlChan phase |
| `5e8018e1` | Report C's messages when add_frame's Mapping does not fit | Java already as C: `MappingStateCTest.refusalsHaveTheMessagesOfC` |
| `c4c94b2f` | Check the YamlChan transform readers' other branches against C | YamlChan phase |
| `083973cc` | Keep a MatrixMap's simplified record when a ZoomMap merges into it | Java already as C: `MappingStateCTest.aZoomedMatrixMapKeepsItsState` |
| `a7820cb8` | Leave Nin out of the dump of a Mapping with no inputs | Java already as C: `MappingStateCTest.permMapsWithoutACoordinate` |
| `8bfe3250` | Read the ASDF compose, concatenate, fix_inputs and polynomial transforms | YamlChan phase |
| `841e76a1` | Check the new YamlChan readers' other branches against C | YamlChan phase |
| `dd74d04f` | Port the remaining read checks of testyamlchan.c and bound compose's stack | YamlChan phase |
| `71bce7a3` | Move the C reference to the compound-reader fixes and mirror their corpus rows | YamlChan phase |
| `d4624cc1` | Follow the C library's fixes to the YamlChan compound readers | YamlChan phase |
| `5bb62535` | Capture more YamlChan reader branches against C | YamlChan phase |
| `6d135d16` | Bound how deep the Mappings a YamlChan reads may nest | YamlChan phase |
| `0430591c` | Record that a YamlChan read within every limit can take minutes | YamlChan phase |
| `4629bd99` | Compare the YAML parser's refusals by their code | YamlChan phase |
| `6a5d9963` | Port the YamlChan parser-error and repeated-long-key tests | YamlChan phase |
| `ba3aca5a` | Read 200 mutations of every YamlChan document without a panic | YamlChan phase |
| `97d35ce0` | Read a file line that is not UTF-8 rather than end the text there | Task 8: check |
| `23e11783` | Port the corrupt-ASDF and zenithal-perspective fixture tests of testyamlchan.c | YamlChan phase |
| `bad13037` | Document what a YamlChan reads, its limits and what it does not yet do | YamlChan phase |
| `68a22944` | Add a guide section on reading ASDF WCS descriptions with a YamlChan | YamlChan phase |
| `46c316e5` | Record where the YamlChan implementation departed from its design | YamlChan phase |
| `50966f7a` | Bring PLAN.md, the changelog and the testyamlchan.c tracker up to date with YamlChan | YamlChan phase |
| `45fe85c5` | Report a class whose version is refused as the C class tests do | YamlChan phase |
| `556cebd0` | Join the Mappings of the steps of a wcs with the C library's CmpMap message | YamlChan phase |
| `10bf2f84` | Merge the YamlChan reader's duplicate helpers and make its copy limit public | YamlChan phase |
| `7074493a` | Move the C reference to the sky projection fix and mirror its corpus row | YamlChan phase |
| `1c955180` | Record the YamlChan reader's mirrored C behaviour and correct its documents | YamlChan phase |
| `4a39ba2a` | Move the C reference to the KeyMap append fix and mirror its corpus row | YamlChan phase |
| `2f48c3c1` | Record that C reports a frame with no version number twice | YamlChan phase |
| `6593b94e` | Move the C reference to the YAML row-order fix and follow it in the reader | YamlChan phase |
| `3d89f951` | Record that C's oblique Galactic grids abort in a build without contraction | Not applicable: plans, records, dependencies or a pin move |
| `5f182d8b` | Carry C's KeyMap of associated data on every Object | Task 6: port |
| `c5e4d81d` | Plan walking compound Mappings without recursion | Not applicable: plans, records, dependencies or a pin move |
| `334fddeb` | Move the C reference to the divide fix and mirror its corpus row | YamlChan phase |
| `94c283de` | Read ASDF divide transforms | YamlChan phase |
| `4b081680` | Read ASDF fitswcs_imaging transforms | YamlChan phase |
| `098355fc` | Move the C reference to the corpus checker's format declaration | YamlChan phase |
| `a564b96c` | Ask whether YamlChan should read a celestial frame of mixed units | YamlChan phase |
| `495ac530` | Read the ASDF the C library writes for the hand-built FrameSets | YamlChan phase |
| `fd1976ea` | Bound the work and memory of a YamlChan read | YamlChan phase |
| `223f604b` | Record the WinMap merge's choice of neighbouring CmpMap as a question for C | Java already as C, whose choice of neighbour `WinMapMerge` follows |
| `1d41319b` | Leave the YAML corpus out of the crate archive, as the C distribution does | Not applicable: plans, records, dependencies or a pin move |
| `c5a1592d` | Design and plan writing ASDF with YamlChan | YamlChan phase |
| `5dae3c15` | Capture what the C library writes as ASDF through a YamlChan | YamlChan phase |
| `f80e0d67` | Move the C reference to the YamlChan writer's crash fixes | YamlChan phase |
| `ea33e092` | Move the C reference to YamlChan's line, number and ZoomMap fixes | YamlChan phase |
| `407e1378` | Recapture the YamlChan write oracle from the fixed C writer | YamlChan phase |
| `a150185c` | Add libyaml-safer, the emitter of a YamlChan write | YamlChan phase |
| `e89a8d93` | Port the emission layer of the YamlChan ASDF writer | YamlChan phase |
| `3bf64dd4` | Add a check that the ASDF the C YamlChan writes loads in gwcs | YamlChan phase |
| `fa22079c` | Move the C reference to YamlChan's PermMap, hex, quoted-scalar and copy fixes | YamlChan phase |
| `9303b951` | Emit YamlChan keys and one-element sequences with C's flags | YamlChan phase |
| `3bc50b32` | Port the YamlChan ASDF tree builders and leaf writers | YamlChan phase |
| `2cfe365d` | Write Mappings through a YamlChan as ASDF transforms | YamlChan phase |
| `3e7cf4a9` | Move the C reference to the YamlChan divide writer fixes | YamlChan phase |
| `0bc90703` | Write every Mapping a YamlChan read admits within a 512 KiB stack | YamlChan phase |
| `5dd55840` | Move the C reference to the YamlChan MatrixMap writer fix | YamlChan phase |
| `e08a72b7` | Write CmpMaps matched as affine, rotate3d and divide transforms | YamlChan phase |
| `ffe52902` | Store a MatrixMap's infinite elements as bad, as C does | Java already as C: `MappingStateCTest.infiniteMatrixElementsAreStoredAsBad` |
| `87c70a67` | Write Frames and FrameSets as ASDF, as C's YamlChan does | YamlChan phase |
| `07aa9008` | Move the C reference to the YamlChan Frame axes and CmpMap error fixes | YamlChan phase |
| `2ec7b6e6` | Add YamlChan write cases for FrameSet paths, variants and one-transform composes | YamlChan phase |
| `8b85fe54` | Follow the reference branch's YamlChan defect fixes | YamlChan phase |
| `92c16dc6` | Read the YamlChan write oracle back and port the C writing tests | YamlChan phase |
| `12df1031` | Follow the reference branch's second round of YamlChan fixes | YamlChan phase |
| `802fcf52` | Merge the run of PermMaps and UnitMaps as C's PermMap MapMerge does | Java already as C: `MergeRulesOracleTest` |
| `3f26dc94` | Treat an infinite WinMap term or coordinate as a number, as C does | Task 3: port |
| `d43276b5` | Absorb a ZoomMap into its neighbour as C's ZoomMap MapMerge does | Java already as C: `MergeRulesOracleTest` |
| `90aa1321` | License the IsSimp card of a TranMap merge probe and pin each read-back difference | YamlChan phase |
| `f1211f41` | Record the read-back after the PermMap, ZoomMap and WinMap fixes | YamlChan phase |
| `0769c947` | Take an infinite value to be a number in every Mapping, as C does | Tasks 3, 4 and 5: port |
| `b2ab9e0d` | Compare a PermMap merge's arrays as C does and drop its unreachable merges | Java already as C: `MergeRulesOracleTest` |
| `748110b7` | Carry the records a TranMap merge writes on its components, as C keeps them | Java already as C: `MappingStateCTest.componentsKeepTheRecordOfTheirSimplification` |
| `5da8796b` | Hold the ZoomMap absorption and PermMap run merges to C-captured dumps | Converted: `MergeRulesOracleTest` |
| `9efa97ff` | Make a NaN bad inside the WcsMap and UnitNormMap kernels, not in a pass after | Tasks 3 and 4: port |
| `6a52d5cf` | Search a YamlChan CmpMap with an Ident for its sequences | YamlChan phase |
| `47b2c5d8` | Bound the polynomial table a YamlChan writes | YamlChan phase |
| `0d66d521` | Follow C for infinities in WcsMap, UnitNormMap, IntraMap and the grid fits | Task 4: port |
| `a95f404e` | Audit the is_bad sites outside the Mappings against C | Task 5: port |
| `cd6d6d87` | Fold the NaN-to-bad passes into the kernels that allow it | Tasks 3 and 4: port |
| `667011b9` | Record the review's minor findings and give C's messages and docs | Java already as C: `MappingStateCTest.refusalsHaveTheMessagesOfC` |
| `2038fb79` | Record the PolyMap iterative inverse of a bad target as an open quirk | Task 4: port |
| `5113f691` | Compare the hex and quoted-special corpus rows in the write oracle | YamlChan phase |
| `b59f098a` | Bring the YamlChan records up to the final review | YamlChan phase |
| `9943dcde` | Give a zero norm where an infinite centre meets an equal input | Task 3: port |
| `be1cf9da` | Compare the error of writing a one-axis WinMap of zero scale with C's | YamlChan phase |
| `9894229a` | Record the follow-up timing findings in PLAN | Not applicable: plans, records, dependencies or a pin move |
| `0eab119a` | Compare the infinity oracle's GrismMap case to libm rounding off macOS | Task 4: the GrismMap case of the oracle |
| `255329ac` | Add the design for YamlChan's NATIVE encoding | YamlChan phase |
| `f732404d` | Add the implementation plan for YamlChan's NATIVE encoding | YamlChan phase |
| `3880bc55` | Follow the reference branch's NATIVE round-trip fixes | YamlChan phase |
| `e7bc593c` | Keep the text of quoted YAML scalars beside their values | YamlChan phase |
| `3e1f2770` | Follow the reference branch's fix to a repeated NATIVE item's kept text | YamlChan phase |
| `b7a24c5b` | Follow the reference branch's NATIVE reading fixes | YamlChan phase |
| `bfadbbaa` | Capture what the C library writes and reads in YamlChan's NATIVE encoding | YamlChan phase |
| `fcad8e76` | Write any Object in YamlChan's NATIVE encoding as C writes it | YamlChan phase |
| `4e8cad20` | Read a YamlChan's NATIVE encoding as C reads it | YamlChan phase |
| `e1480926` | Round-trip every Native fixture through YamlChan and XmlChan NATIVE | YamlChan phase |
| `8c5e88b8` | Port testyamlchan.c's test_native_encoding_roundtrip | YamlChan phase |
| `6ac99b16` | Capture C's warnings and more reader branches in the NATIVE oracle | YamlChan phase |
| `063f319a` | Hold a YamlChan NATIVE read to its limits and to corrupt input | YamlChan phase |
| `c779d250` | Port testyamlchan.c's six NATIVE test functions | YamlChan phase |
| `21911464` | Document YamlChan's NATIVE encoding in the guide and the API docs | YamlChan phase |
| `299e6c32` | Record YamlChan's NATIVE encoding in the plan, specs and issue notes | YamlChan phase |
| `ecc9a9da` | Move the reference pin to f5ba2a05 | YamlChan phase |
| `49f746bc` | Read an IsA or End item holding an Object as an Object item | Task 8: check |
| `935330f3` | Record that a NATIVE YamlChan's sink holds one Object | YamlChan phase |
| `3d7c6029` | Follow C in reading a mapping with an item named SOURCE_TEXT | YamlChan phase |
| `c8eead5b` | Copy only the scalar texts a YamlChan read may keep | YamlChan phase |
| `f6a651f3` | Tidy small text of the NATIVE encoding's documentation | YamlChan phase |
| `61b00b8d` | Move the reference pin to 243068e3 and follow its three fixes | Task 8: the Begin item; the rest is YamlChan or line citations |
| `9c947337` | Move the reference pin to 7e348462, the upstream merge of the YamlChan fixes | Not applicable: plans, records, dependencies or a pin move |
| `293d8ce3` | Keep the ends of a ChebyMap's box inside it, and test threads | Task 2: port; Task 10: threads |
| `0d580646` | Move the reference pin to 68ece4ad | Not applicable: plans, records, dependencies or a pin move |
| `f3ba52e3` | Record the sync to 68ece4ad, and correct the shim's thread safety | Not applicable: plans, records, dependencies or a pin move |
