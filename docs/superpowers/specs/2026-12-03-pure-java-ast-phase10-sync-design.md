# Phase 10: sync with upstream C and Rust — design

Move the two reference submodules to current upstream and bring the Java port up to date with every fix made there since the current pins, for the classes Java already has.

## Intent

Since phase 1 the port has followed C at `3d3f255f` and Rust at `10f61689`.
Upstream has since merged the C hardening work (Starlink/ast PR #103 and #104, then #107, #112, #113, #115, #117, #118), and the Rust port has synced to it in four steps and fixed defects of its own.
Rust also now has Plot and Plot3D.

The next phases (Plot first) should start from a baseline where Java, Rust and C agree.
Porting Plot from the new Rust on top of a Java that still follows the old C would mix two kinds of change in every review.
So this phase syncs everything Java already has, and nothing else.

## Decisions already made

These are the user's.

- **Plot and Plot3D wait for a later phase.**
  This phase covers only what Java already has.
- **One pin move, then the work by area.**
  Both pins move once, to their final commits.
  The tests that the move breaks go on the deferred lists, each with its reason, so the suite stays green.
  Later tasks each take one area and clear its entries.
  Stepping through Rust's five pin moves was rejected: almost all of C's non-Plot change is in the first step, so the later steps would add churn for little gain.
- **Hostile input: follow Rust's goal, which is stronger than C's.**
  No file or string handed to Java may make it throw anything but an `AstException`, allocate memory out of proportion to the input, run for a time out of proportion to it, or recurse without bound.
  Java mirrors Rust's port-only limits, with the same values, status codes and message text, and has its own fuzz tests.
- **Hostile inputs that Rust has not fixed either are open findings, not new limits.**
  Some inputs still run or allocate out of proportion in Rust, and sometimes in C.
  Rust keeps them in `fuzz/open/`; examples are a nine-axis header whose write takes seconds, a PolyMap with NiterInverse of two billion, and three Frames of 65536 axes written back.
  Where C refuses such an input, Java refuses it as C does.
  Otherwise Java invents no limit that Rust and C lack: each such input, and each one Java's fuzz driver finds, is an open finding in `docs/c-library-bugs.md`, with a reproducer.
  The replay test reads the open findings as a named list and checks that each one still behaves as recorded, so the list cannot go stale.
- **Where Rust deliberately departs from C, Java follows Rust.**
  This applies outside simplification, which matches both.
  The first case is FITS writing: Rust refuses to make a card holding a character that is not printable ASCII, with `AST__BDFTS`, as the FITS standard, astropy and other FITS writers do.
  For FITS the rule is to be lenient on read and compliant on write.
  Each departure Java takes has its `docs/rust-c-differences.md` entry saying so.
  The expected values in these tests are C's values with Rust's documented departure applied: an error where Rust raises one, and otherwise C's value.
- **Simplification must not change away from C and Rust.**
  A C bug that changes what simplification gives stays as C, and is recorded in `docs/c-library-bugs.md`, until upstream changes C.
  This covers the CmpMap `Equal` shared-component bug and the ChebyMap/inverted PolyMap cancel.

## The pins

| Submodule | From | To |
| --- | --- | --- |
| `reference/starlink-ast-rs` | `10f61689` | `c767069a` (upstream `main` on 2026-12-03) |
| `reference/starlink-ast` | `3d3f255f` | `51123135`, the commit Rust pins |
| `reference/starjava` | `dd47cb4a` | unchanged: jniast has not changed upstream |

C's `main` has three merges past `51123135` (#119, #120, #122).
They are not taken, because the C pin must equal the commit the Rust port pins (`CLAUDE.md`).

## Where the change is

Recon on 2026-12-03:

- **C, `3d3f255f..fe26cc9b`** (PR #103 and #104): 76 non-Plot source files, nearly every class Java has.
  `ast.news` at the pin describes the fixes under "Bug fixes".
- **C, `fe26cc9b..4029b011`** (PR #107 and #112): of the non-Plot sources, only `cmpframe.c`, `skyframe.c` and `xphmap.c` matter to Java; Java has no Moc.
- **C, `4029b011..51123135`**: nothing outside Plot, Grf and SVG.
- **C tests**: new or extended programs in `ast_tester`, such as `testcorruptinput.c`, `testloaderhardening.c`, `testframeperm.c`, `testframesetload.c`, `testregionhardening.c`, `testmapmerge.c`, `testcast.c`, `testcmpframe.c`, `testregions.c`, `testregionlogic.c`, `testxphmap.c`, `testsplinemapedge.c`, `testpolymapinv.c`, `testdssmap.c`, `testfields.c` and `testfitswrite.c`.
  They also bring changed fixtures, in `oracle/framesets.oracle`, `oracle/headers.oracle`, `oracle/simplify_fixtures.oracle`, `simplify/cap_xphmap_03.*`, the `wcsconv` zero-CDELT files and three new `wcsconv` inputs.
- **Rust, `10f61689..c767069a`**: 335 commits.
  Outside Plot they touch 216 source files.
  Most of that is the sync, but Rust also made fixes of its own, including a MapMerge audit (`docs/audits/mapmerge/`) and changes to `mappings/simplify.rs`, `regions/cmpregion.rs`, `serial/` and `units/`.
- **Rust's sync records**, which are the checklist for this phase:
  - designs: `docs/superpowers/specs/2026-11-22-upstream-sync-fe26cc9b-design.md` and `2026-11-27-upstream-sync-4029b011-design.md`;
  - plans: `docs/superpowers/plans/2026-11-2*-upstream-sync-*` and `2026-11-29-sync-c-d471b8a1.md`, `2026-11-30-sync-c-51123135.md`;
  - quirks: the `RESOLVED (upstream <hash>)` entries in `docs/issues/c-library-quirks.md`.
- **Changes already known to be waiting**, all in `docs/rust-c-differences.md` or the phase reports:
  - a zero CDELT becomes 1.0E-6 of CRVAL (`45ae1bd8`), where Java's `FitsSpecTrans.zeroCdelt` uses 1.0;
  - MakeFitsFrameSet no longer passes on a null FrameSet (`5a3e23e3`);
  - DATE-OBS is left out for an MJD that has no calendar date (`bd9ffbfc`);
  - C's `Cast` refuses a class the object is not (`55cd143d`), which changes the SpecFluxFrame and CmpFrame casts.

## Goals

1. Both pins are moved, and every test that reads `reference/` runs against the new fixtures and oracle files.
2. Every behavioural C fix in `3d3f255f..51123135` that touches code Java has is either ported or recorded as not applicable, with the reason.
   Valid reasons are:
   - a C memory-safety fix with no Java counterpart;
   - a limit that exists only because C has a fixed-size buffer, decided as Rust decided it (below);
   - a class Java does not have.
3. Every C behaviour Java copies that upstream fixed is inverted, and its `docs/rust-c-differences.md` entry says so, with the upstream commit.
   Every `docs/c-library-bugs.md` entry fixed by the new pin is marked fixed, with the commit, and its reproducer is rerun at the new pin.
   Entries still present stay open.
4. Every Rust change in `10f61689..c767069a` to code Java has ported, outside Plot, is either ported or recorded with the reason it is not.
   This covers Rust's deliberate departures from C, which Java follows (above).
   Valid reasons not to port a change are:
   - it depends on something Java does not have;
   - it is Rust-specific, such as ownership, panics, or `usize` overflow;
   - it changes simplification away from C.
5. Each new or extended C test program for classes Java has gets a Java counterpart, usually by translating the Rust counterpart.
   If something is missing, it gets a deferred-list entry naming what blocks it.
   The hostile-input programs (`testcorruptinput.c`, `testloaderhardening.c`, `testframeperm.c`, `testframesetload.c`, `testregionhardening.c`) need parity in both the error code and the message text, as Rust's do.
6. **Hostile input**, as decided above:
   - Java mirrors each of Rust's port-only limits, with the same name in Java's style, value, status code and message.
     Known so far are `MAX_NATIVE_NESTING` (130, `AST__LDERR`), `MAX_EXPRESSION_NESTING` (100, `AST__MIOPA`) and `MAX_UNIT_NESTING` (100, `AST__BADUN`).
     The survey finds the rest.
   - A test replays Rust's fuzz regression inputs (`crates/starlink-ast/tests/regressions/`, 27 files) through the readers Java has, each with a time limit.
   - A Java fuzz driver covers those same readers.
     Every input it finds that breaks the goal is committed as a regression case and fixed.
     If C behaves the same way on that input, it becomes an open finding instead (above).
7. Every committed C probe output under `src/test/resources/probes/` is regenerated at the new pin, from the fused build and the `-ffp-contract=off` build.
   `src/test/resources/deferred/oracle-rows.txt` is rechecked.
   A committed script rebuilds the C library at a given commit and reruns every probe, so the next pin move takes one command.
8. When the phase ends, no deferred-list entry exists because of the sync.
   Each remaining entry has a reason unrelated to it.
   The open hostile-input findings are not deferrals.
   They are recorded C and Rust behaviour, checked by the replay test.
9. `mvn verify` passes on JDK 21, and the tests pass on the JDK 27 runtime (`-Djvm=`).
   No Java 8 runtime is installed here, and CI's x86-64 runs (Java 8, 21 and 25) need a push only the user makes.
   So the report hands the CI run to the user to confirm (Claude's call; installing a JDK 8 locally was not chosen).
10. A dated report and rulings file go in `docs/reports/`.
    The report includes an account table: every C fix commit in the range (non-Plot) and every relevant Rust fix commit, each marked ported, not applicable or deferred, with the reason.

## Non-goals

- Plot, Plot3D, Grf and SVG, including their C fixes, which wait for the Plot phase.
- Moc, MocChan, XmlChan, YamlChan and StcsChan, and their fixes: Java does not have these classes.
- C commits after `51123135`.
- Any change to simplification results away from C and Rust.
- Java-only fixes for C bugs still present at `51123135`.
  They stay recorded in `docs/c-library-bugs.md`.
- Matching message text outside the hostile-input cases.
- A committed differential fuzzer that runs Java against the C build, as earlier phases' final reviewers did in throwaway code.
  It is deferred to a later phase.
- New public API.
  The limits are package-private constants, and jniast's API is unchanged.

## Anti-goals

- A tolerance widened to absorb a value the pin move changed.
  The value is regenerated from C, or the reason it differs is found.
- A deferred entry with no reason, or a test that passes without comparing anything.
- A port-only limit with no name, no status code, no message, or no entry in `docs/rust-c-differences.md` saying C has no such limit.
- Catching `StackOverflowError` or `OutOfMemoryError` as the way to meet the hostile-input goal.
  The limits must stop the input before the JVM runs out.
- Copying a limit that exists only because C has a fixed-size buffer.
  Java's strings grow as Rust's do, so there is no 200-character Label or Symbol and no cut error messages; `AST__MXAXES` and other documented limits are mirrored.
  This follows Rust's fe26cc9b decision.

## Constraints

- Everything in `CLAUDE.md` and the phase 1 spec still applies:
  - Java 8;
  - no runtime dependencies;
  - expected values from C only;
  - British spelling;
  - one sentence per line;
  - no pushing.
- The fuzz driver is test code with no new dependency (Claude's call).
  It is a seeded, deterministic mutation loop over seed inputs, with Rust's `fuzz/dict/` token lists.
  A short run happens in the normal suite, and a long run on demand through a system property.
  Its seeds are the fixtures and Rust's regression inputs.
- The four C builds (unoptimised, default with fusing, `-ffp-contract=off`, sanitiser) are rebuilt at `51123135` in the session scratchpad.
  Reproducers in `docs/c-library-bugs/` run against the sanitiser build.
- Tolerances come from error bounds derived for them, never from drift observed on AArch64.
- Branch `u/timj/phase10-sync` off `main` at `ea94bcc`.

## Approaches considered

- **Pin move (chosen: one jump).**
  The alternative was stepping through Rust's pin moves (`fe26cc9b`, `4029b011`, `6691f492`, `d471b8a1`, `51123135`).
  It gives smaller steps, but the steps after `4029b011` are Plot only, and Rust's in-between commits carry half-finished Plot code.
- **Hostile input (chosen: Rust's goal).**
  The alternative was to fail only where the fixed C fails.
  That leaves nesting and huge count fields able to exhaust the JVM, and Rust and Java would disagree on those inputs.
- **Inputs Rust has not fixed (chosen: open findings).**
  The alternative was Java-only limits, which would mean new names, codes and messages, and Java differing from both Rust and C.
- **Rust's deliberate departures from C (chosen: follow Rust).**
  The alternative was to follow C everywhere outside the limits.
  The user chose Rust, because Rust's FITS departure matches the standard and other FITS writers.

## Work areas

The builder settles the task split.
This list and its order are Claude's proposal.

1. **Pin move.**
   - Move both pins and rebuild C.
   - Commit the probe script and regenerate the probes.
   - Rerun the `docs/c-library-bugs/` reproducers.
   - Put every broken test on the deferred lists with a reason naming its area.
   - Write the survey: each C fix commit and Rust fix mapped to a Java file and an area.
2. **Loaders and hostile input.**
   - The PR #103 and #104 loader checks, with C's error codes and messages.
   - Frame permutation validation.
   - Rust's limits.
   - The regression replay and the fuzz driver.
3. **Simplification and MapMerge.**
   - `testmapmerge.c`, `testpolymapinv.c` and `testsplinemapedge.c`.
   - The simplify fixtures, `cap_xphmap_03` included.
   - Rust's MapMerge audit.
4. **Regions.**
   - `testregions.c`, `testregionlogic.c` and `testregionhardening.c`.
   - The overlap, Polygon, Prism and CmpRegion fixes.
5. **FITS reading and writing.**
   - Zero CDELT, DATE-OBS and MakeFitsFrameSet.
   - `testfitswrite.c` and `testfields.c`.
   - The `wcsconv`, `headers` and `framesets` oracles.
   - The `wcslib/proj.c` set-up fix.
6. **Frames, casting and units.**
   - The new `Cast` rule, CmpFrame and SkyFrame (`4029b011`).
   - TimeFrame and SpecFrame validation.
   - The unit parser.
7. **The remaining Mappings**: XphMap (`4029b011`), DssMap, and the other per-class fixes.
8. **Rust's own fixes**: whatever the survey finds that no earlier area covered.
9. **Report**: the account table, the rulings, and the `rust-c-differences.md` and `c-library-bugs.md` updates, kept current by each task.

## Left to the builder

- The exact task split and its order, as long as the pin-move task comes first.
- How the probe script finds and builds each probe.
- What the fuzz driver mutates, and how long it runs.
- Where each Rust limit is checked in Java.
  It should be where Rust checks it, or C's equivalent place.
