# Phase 13: rulings

These are the decisions made while executing the phase 13 plan ([`2026-12-09-pure-java-ast-phase13-fitstable.md`](../superpowers/plans/2026-12-09-pure-java-ast-phase13-fitstable.md)) where the plan was wrong, unclear or silent, or where the port departs from Rust, C or jniast or keeps a C quirk.
They are copied from the execution ledger (the user's decisions and the controller's rulings) and from each task's report (the implementer's decisions), grouped by task; within a task the implementer's come first, in the order of the report, fix rounds included, then the controller's.
Each ruling gives what was decided, why, and what it costs if wrong.
A later ruling can reverse or amend an earlier one; a ruling that a later one replaced carries a bracketed note saying so.
There are 6 decisions of the user, and 49 rulings: 4 by the controller, 43 by the implementers of Tasks 1 to 5, fix rounds included, and 2 in Task 6.
The deferred minor findings of the task reviews follow the rulings, each under its own heading, with how it ended.
The phase report is [`2026-12-09-phase13-report.md`](2026-12-09-phase13-report.md).

## Decisions of the user

The first four were made with the design ([`2026-12-09-pure-java-ast-phase13-fitstable-design.md`](../superpowers/specs/2026-12-09-pure-java-ast-phase13-fitstable-design.md)); the fifth was a call of the design that the user approved with it; the sixth was made during Task 2.

- Decision: **read and write** `-TAB` axes, not read alone — writing makes round-trip tests possible and removes the two places where a Java FITS write threw "needs FitsTable" where C writes a `-TAB` header — cost if wrong: Task 5's code and tests.
- Decision: **column data as typed overloads**, `putColumnData(String, double[])` and overloads for `float[]`, `long[]`, `int[]`, `short[]` and `byte[]`, with `putColumnData(String, int len, String[])` for strings, one getter per type, and `AST__BADTYP` for an array of the wrong type — these are the arrays nom-tam-fits's `BinaryTable.getFlattenedColumn` returns, so a caller passes them on with a cast; a Rust-style `ColumnData` class and a single `putColumnData(String, Object)` were considered — cost if wrong: seven public overloads and seven getters to replace.
- Decision: **the table source in Rust's form**, the `TableSource` interface whose one method takes `EXTNAME`, `EXTVER` and `EXTLEVEL` and returns the FitsTable or null, usable as a lambda on Java 8 — simpler than C's callback that stores the table itself with `astPutTable`, and it lets the FitsChan check what it gets — cost if wrong: one public interface.
- Decision: **no GitHub issue** is needed before porting a class that C and Rust have and jniast lacks — Table, FitsTable and their API have C counterparts — cost if wrong: none.
- Decision: **KeyMap's whole C interface is public**: every package-private KeyMap method with a C counterpart (`mapPut0/1` and `mapGet0/1` for `B`, `S`, `K` and `F`, `mapPutElem` and `mapGetElem` for every type, `mapPutU`, `mapDefined`, `mapCopy`, `mapCopyEntry`, `mapRename`, `mapGetC`, `mapLenC`) — Table needs the typed ones and Java already implemented them — cost if wrong: 39 public members, each a C function.
- Decision: **public `mapGetElemA(String key, int elem)` returns the AstObject**, null when the entry is absent, undefined or holds null, like `mapGet0A(String)`; the boolean form with an out-array stays package-private — an out-array is unlike the rest of the public API — cost if wrong: one public signature.
  Done as fixups of Tasks 1 and 2 (KeyMap, and Table's override with the API lists).

## Pre-flight

### Controller

- Ruling 1: Task 3's tests of a column array of part cells must assert C's `PutColumnData` message with both byte sizes, and its test of Fortran-order array cells must assert the `TDIM1` card of `getTableHeader` — the plan text describes both, and leaving them as comments would make the tests assert less than claimed — cost if wrong: two extra assertions.
- Ruling 2: Task 4's tests of a table source returning null and of a 2-D `-TAB` read take their expected outcomes from the converted oracle cases `source_without_table`, `no_table` and `two_dimensional_coords` where those cover them, and otherwise from a committed probe — expected values come from C — cost if wrong: none.

## Task 1: KeyMap's full C interface

### Implementer

- Ruling: `mapGet0A(String, AstObject[])`, `mapGet1C(String)`, `mapSzForDump`, `mapIterate` and `mapComment` stay package-private — they have no exact C counterpart in `keymap.h`, and the public `mapGet0A(String)` and `mapGet1C(String, int)` already cover them — cost if wrong: none.
- Ruling: `mapGetElemA(String, int, AstObject[])` is made public with its out-array signature, the brief saying to keep signatures — cost if wrong: one public signature. [replaced by the user's decision on `mapGetElemA`]
- Ruling: checks of C functions that `testkeymap.c` never calls (`astMapPut0B`, `astMapPut1B`, `astMapPut1F`, the S, B and F element puts and gets) write a value and read it back, and the B checks use the low-8-bit wrap and the saturation of `Get0B` from `testkeymap.c` lines 536 and 545 — C has no test to translate — cost if wrong: weaker checks of four functions.

### Controller

- Ruling: the `Co-Authored-By` trailer naming the model that wrote a subagent's commit is accepted, where the brief named another — it names the model that wrote the commit — cost if wrong: trailer text only.

## Task 2: Table

### Implementer

- Ruling: `KeyMap.AST__FLOATTYPE`, `AST__SINTTYPE`, `AST__UNDEFTYPE`, `AST__BYTETYPE` and `AST__KINTTYPE` are made public and listed in `jniast-api-additions.txt` — a Table column of those types cannot otherwise be added through the public API — cost if wrong: five public constants, each C's.
- Ruling: a column of `AST__POINTERTYPE` is refused, as in Rust — Java has no pointers — cost if wrong: none.
- Ruling: `astjava-api.txt` lists Table's overrides of KeyMap methods — `JniastApiTest` counts an override as a member of Table — cost if wrong: none.
- Ruling: `TableTest` holds Rust's unit test and the `table/mod.rs` doc example with the Java-only checks — Rust's `test_table.rs` holds only the `testtable.c` port, which `TableCTest` translates — cost if wrong: a test class name.
- Ruling: `mapPutElem<X>` raises Nrow before the virtual `mapPut1<X>`, in C's order, so a refused element put in an empty cell of a vector column leaves Nrow raised; Rust puts first — C is the authority where Rust's order is not a recorded departure — cost if wrong: Nrow after a failed put.
- Ruling: a cell key whose row index an `int` cannot hold is an invalid key (`AST__BADKEY`), not wrapped — C's `%d` is undefined for it, Rust reads an `i64`, and Java's Nrow is an `int` — cost if wrong: one error path.
- Ruling: a Table read for the `Columns` or `Params` item of a dump is kept as C keeps it, where Rust keeps its KeyMap part; an absent item gives an empty KeyMap, as Rust — C's behaviour for a malformed but loadable dump, Rust's where C leaves a null pointer — cost if wrong: the load of a malformed dump.
- Ruling: `NativeClassesTest` takes `YamlChan` as its example of a class that cannot be loaded — Table now loads — cost if wrong: none.
- Ruling: `purgeRows` refuses a key whose row index is below 1 with `AST__INTER`, as it refuses one beyond the last row; C counts it before the start of its array (`AST__PTRIN`, a new C bug recorded with the reproducer `table_purge_row_zero`) and Rust panics — no Java exception but `AstException`, and C's memory error is no behaviour to copy — cost if wrong: one error status.
- Ruling (fix round 1): `docs/rust-c-differences.md` gets a "Tables" section with five entries (the purge, the element put, the row index beyond an `int`, and the two parts of the loaded definitions) — the review found the Table differences unrecorded — cost if wrong: none.

## Task 3: FitsTable

### Implementer

- Ruling: `columnNull` is `ColumnNull columnNull(String column, boolean set, long newval, boolean checkNulls)`, not the plan's `int columnNull(String, boolean, int)`: a `long`, since C's public `astColumnNullK` (the 64-bit form of the deprecated `astColumnNull`, and the one `testfitstable.c` calls) and Rust's `column_null` take 64 bits and a `K` column's null value (9223372036854775807 in the C test) does not fit an `int`; `checkNulls`, since C's optional `hasnull` pointer changes the work done and the result, as Rust's `check_nulls` does — cost if wrong: one public signature.
- Ruling: `ColumnNull.hasNull()` is a `boolean`, false when the column was not checked, where Rust gives `None` — Java 8 has no primitive optional worth the wrapper — cost if wrong: an unchecked column reads as having no null.
- Ruling: `getColumnData<X>` of a column of another type raises `AST__BADTYP` with a Java-only message — the getter counterpart of the put check of the typed overloads — cost if wrong: one error path.
- Ruling: `getColumnDataC` gives the strings without C's null padding to ColumnLenC, cut to ColumnLenC as C cuts them, and an element of an empty cell is `""`; a null element given to `putColumnData(String, int, String[])` is taken as `""` — a Java `String` has no terminator — cost if wrong: callers comparing padded strings.
- Ruling: a negative `maxRows` or `len` raises `IllegalArgumentException` — C's `size_t` counts cannot be negative — cost if wrong: one exception class.
- Ruling: a `TFORMn` repeat count or `TDIMn` product beyond the `int` range is refused with `AST__BDFTS` ("Keyword ... has unsupported value ..."), naming `TDIMn` or else `TFORMn` — C's `%d` and `int` product are undefined there, Rust reads `i64` and makes a column of that length, and a Java Table column length is an `int` — cost if wrong: such a header is refused where Rust reads it.
- Ruling: two test identifiers that codespell rejects are renamed — the hook fails otherwise — cost if wrong: none.
- Ruling: `docs/rust-c-differences.md` gets a "FitsTables" section: the null values given to `astGetColumnData` (C's `AST__NAN` sentinels, Java and Rust NaN itself), TFORM and TDIM values beyond `int`, long values in error messages (whole, as Rust), cells holding fewer values than the column length (zero padded, as Rust), and the type of the data (refused, as Rust) — cost if wrong: none.
- Ruling (fix round 1): the entry "The null value of a 64-bit integer column" is removed and `columnNull`'s comment and Javadoc name `astColumnNullK` — `astColumnNullK` is public in `fitstable.h` and Rust's `column_null` is it, so there is no difference — cost if wrong: none.

### Controller

- Ruling: `columnNull` is accepted as `ColumnNull columnNull(String, boolean set, long newval, boolean checkNulls)` — it ports C's public `astColumnNullK` and C's optional `hasnull` pointer, and the reviewer confirmed it — cost if wrong: one public signature change before release.

## Task 4: FitsChan's tables, the table source and the `-TAB` read

### Implementer

- Ruling: a read asks the table source every time a `-TAB` axis needs a table, and a table the source supplies replaces a stored one, where the brief said to ask only when the named table is not already stored — neither C's `GetNamedTable` nor Rust's `TabReader::named_table` checks first, and C's prologue says the source's table replaces a stored one — cost if wrong: a source asked twice for two axes sharing an extension (oracle `shared_table`), as C asks it.
- Ruling: the test of a 2-D `-TAB` read asserts `AST__INTER` with C's message and `MakeColumnMap` context, where the review focus asked for C's Mapping — C cannot read a 2-D coordinate array, and the `two_dimensional_coords` oracle case records that error (Ruling 2) — cost if wrong: none while C cannot read it.
- Ruling: the table a source returns is stored as a copy — C's `astPutTable` copies; Rust moves it — cost if wrong: one copy per table read.
- Ruling: an `AstException` from the source inside an alternate description with IgnoreBadAlt is swallowed with a `badalt` warning, as C clears the status there; any other exception always propagates — C's handling of an error in an alternate description — cost if wrong: a source error hidden behind a warning.
- Ruling: the read's decode catches any `RuntimeException`, so an exception from the source goes through the end-of-read handling (warnings stored, cards restored as C's `FixUsed` does) and is rethrown unchanged, with a PMD suppression giving the reason — the design requires the caller to get the source's exception, and the cards C leaves — cost if wrong: none.
- Ruling: a copied FitsChan drops its table source and copies its tables — C's `Copy` (fitschan.c:44847-44848) clears the source and copies the table KeyMap — cost if wrong: a copy that no longer reads `-TAB` axes without its source being set again.
- Ruling: `removeTables` splits its argument at commas with a port of C's `astChrSplitC` (`\,` an escaped comma), and the read removes each table it used through it, as C's `TabMapping` does, where Rust removes the whole name — C's public behaviour of `astRemoveTables` — cost if wrong: a table whose extension name holds a comma is not removed after a read.
- Ruling: the CTYPE value of a `-TAB` axis is cut to 20 characters, as C's buffer cuts it, where Rust keeps it whole — C's result, recorded in `docs/rust-c-differences.md` — cost if wrong: a CTYPE of more than 20 characters with `-TAB`.
- Ruling: a stored entry that is not a FitsTable gives `AST__NOTAB`, as Rust — C reads whatever Object the entry holds, which can fail in other ways — cost if wrong: one error status.
- Ruling: Rust's `PROBE_STAMP_LICENSED` IsSimp card for the `mixed` oracle case is not used — Java reproduces C's stamp — cost if wrong: none.
- Ruling: the `mixed` oracle case is licensed under `RUNTIME_MATH`, since `Math.sin(-120°)` is 1 ulp from C's libm on AArch64 (`StrictMath.sin` matches libm) — cost if wrong: a last-bit difference excused. [amended in fix round 1]
- Ruling (fix round 1): the `mixed` licence covers only the `M<n>` and `IM<n>` lines of a MatrixMap dump, which must match in key, comment and layout, with values within an absolute `61 * ulp(1.0)`; every other line is compared exactly — 61 is derived through the three `mtrRot` rotations (6u per rotation element, 25.8u after the second rotation, 60.1u after the third), and rotation-matrix elements are at most 1 in magnitude, so an absolute bound is the right metric — cost if wrong: a rotation matrix differing by up to 61 ulp passes.

## Task 5: the `-TAB` write

### Implementer

- Ruling: the text "needs FitsTable" stays in the dated records under `docs/reports/` and `docs/superpowers/` — they are never overwritten — cost if wrong: none.
- Ruling: `FitsWriteUnsupportedTest` is renamed `FitsWriteTabOkTest` and asserts that a write with TabOK positive gives `WORL-TAB` with a stored table — its premise, that the write throws, no longer holds — cost if wrong: a class name.
- Ruling: `FitsWriteCTest.twoAxesThatDependOnOnePixelAxis` expects C's 0, as Rust's test does — C's own result now that the write does not throw — cost if wrong: none.
- Ruling: the FITS axis order of a `-TAB` axis gives a bad value for an index past the last and for an output no world axis feeds, as Rust does — C writes past the end of its `outperm` array and leaves an element uninitialised (a new C bug, reproducer `tab_wperm_past_end`), so C's value is undefined — cost if wrong: none while C's value is undefined.
- Ruling: the `sparse` oracle case is licensed under `RUNTIME_MATH` for the `OBSGEO-X/Y/Z` cards and the read-back ObsLat and ObsAlt, since `Math.sin(0.34602606900014399)` is 1 ulp below libm (`StrictMath.sin` gives C's value), with bounds derived from the operation count of `eraGd2gce` — cost if wrong: a last-bit difference excused. [amended in fix round 1]
- Ruling: `HardeningOracleTest` loses its four exclusions `testcorruptinput#24`, `#25`, `#26` and `#120` — they pass now — cost if wrong: none.
- Ruling (fix round 1): the outcome of a write with ForceTab on a plain Frame, and the other TabOK cases of `FitsWriteTabOkTest` and `FitsOtherAxesTest`, come from the committed probe `fitschan_tabok_probe` (eight cases, built without contraction against the pin), compared line for line — a value from an uncommitted C program cannot be an oracle — cost if wrong: none; Java and C already agreed.
- Ruling (fix round 1): the probe's output is `fitschan_tabok_probe.json`, not `.out` — codespell rejects C's hyphenated spelling of "coordinate" in a text file, and JSON output is the repository's convention for that — cost if wrong: none.
- Ruling (fix round 1): the `sparse` licence also covers ObsLon, and its bounds are derived by propagating the error through the code: OBSGEO within 26 ulp, ObsLon within 4.5e-15 rad (atan2 of X and Y each within 13e), ObsLat within 1.5e-14 rad (98e on the tangent, counted through `eraGc2gde` step by step) and ObsAlt within 3e-7 m (158u·a on each side); the earlier 1.3e-14 rad and 1e-7 m were below the bounds — cost if wrong: an observer position differing within those bounds passes.

## Task 6: report

- Ruling: the package Javadoc (`package-info.java`), which listed no classes, gains a paragraph naming Table, FitsTable and TableSource and the `-TAB` read and write — the plan asked for them to be named, and there was no list to add them to — cost if wrong: one paragraph.
- Ruling: the Firefly sketch in the report uses nom-tam-fits names from its public API without adding the dependency or compiling the sketch — the design keeps astjava free of runtime dependencies and the adapter belongs to the caller — cost if wrong: a reader adjusts a method name for their nom-tam-fits version.

## Final review

- Ruling: `putColumnData(String, int len, String[])` refuses `len` 0 with strings to store, with `IllegalArgumentException` as for a negative `len` — C is given its buffer's size in bytes, 0 for strings of length 0, so it cannot be given such strings, and Java would otherwise clear the column without an error; Rust clears it; its Javadoc says `len` is the FITS field width, not `getColumnLenC` — cost if wrong: one argument check.
- Ruling: the report's Firefly sketch passes the field width, the first `TDIMn` dimension or else the `TFORMn` repeat count, as `len`, and reads the HDUs once, before the source is registered — `getColumnLenC` is 0 for a FitsTable just built from a header, and nom-tam-fits's `Fits.read()` reads on from where the stream is — cost if wrong: a sketch to adjust.
- Ruling: `removeTables(null)` removes every table, as C's `astChrLen( NULL )` is 0 — cost if wrong: one null check.
- Ruling: `addColumn` takes a null unit as blank — C's `AddColumn` crashes on a NULL unit (checked against the default build at the pin), and its documentation asks for a blank unit for none — cost if wrong: one null check.
- Ruling: `addColumn` refuses axis lengths whose product an `int` cannot hold with `AST__DIMIN` — C's `int` product overflows, a new C bug (`docs/c-library-bugs.md`, reproducer `table_column_length_overflow`), and Rust's `i32` product panics or wraps — cost if wrong: one error path.
- Ruling: the `AST__BADTYP` messages of Table's puts name the type put as C's macros do (`#Xtype`: `unsigned char`, `const char *`, `const unsigned char` and so on), with texts checked against the C library at the pin, where Rust names C's `TypeString` names — cost if wrong: message text.
- Ruling (re-review): `FitsTable(FitsChan)` refuses a field whose `TDIMn` dimensions each fit in an `int` but whose product, matching `TFORMn`, does not, with `AST__BDFTS` naming `TDIMn`, as `docs/rust-c-differences.md` says of such lengths — cost if wrong: none; `addColumn` refused it before with `AST__DIMIN`.
- Ruling (re-review): the public `astMapPut1A`, which skips a Table's checks of the cell because `keymap.h` maps it to KeyMap's own `astMapPut1AId_`, is a new C bug (`docs/c-library-bugs.md`, reproducer `table_put1a_bypass`, checked at the pin); Java's `mapPut1A` checks as Rust's does — cost if wrong: none.
- Ruling (re-review): a Table read refuses, with `AST__LDERR`, a column whose `Shape` has a length below 1 or a product an `int` cannot hold, or whose stored `Length` is not that product (1 with no `Shape`) — a limit C does not have, as for the column name; nothing `addColumn` makes is refused, and the overflow is the C bug above — cost if wrong: a corrupt dump refused rather than loaded.
- Ruling (re-review): `docs/rust-c-differences.md` records that `putColumnData` refuses strings of width 0 where Rust clears the column.
- Ruling: `docs/rust-c-differences.md` records the unpadded strings of `getColumnDataC`, the column length overflow and the `AST__BADTYP` type names; `mapPutElemB` and `mapGetElemB` give the byte range in their Javadoc as the other byte methods do.
- After the review, at the user's request: the public `astMapGet0A`, `astMapGet1A` and `astMapGetElemA`, which `keymap.h` also maps to KeyMap's own `...Id_` functions, skip a Table's checks of the key, a new C bug (`docs/c-library-bugs.md`, reproducer `table_get_a_bypass`, checked at the pin); Java's getters check the key as Rust's do.

## Deferred minor findings

Each is a finding of a task review that was recorded and not fixed in its task.

### Task 1: `KeyMapPublicApiTest` cites `testkeymap.c` lines loosely

Lines 1330, 1646 and 1659 are cited for checks they support only in part.
Not fixed.

### Task 1: public `mapGetElemA` with an out-array

Ended: the user's decision; the public form returns the AstObject.

### Task 1: the byte methods' Javadoc should state 0 to 255 and the low-8-bit wrap

Ended: the Javadoc of `mapPut0B`, `mapPut1B` and `mapPutElemB` says the low 8 bits are stored, and that of `mapGet0B`, `mapGet1B` and `mapGetElemB` gives the values as unsigned bytes, 0 to 255.

### Task 2: Nrow after a failed put to an empty cell is untested

Ended: Task 2's fix round 1 asserts it (`TableTest.anElementOfAnEmptyCellIsAVectorOfOne`), from reading C's code.

### Task 2: the `AST__BADTYP` message names type codes, as Rust does

C's message names the types; the difference is not recorded in `docs/rust-c-differences.md`.
Ended: fixed in the final review (see below).

### Task 2: `TableCTest` error 33 does not pin `bval` 246

Not fixed.

### Task 3: `ColumnNull.hasNull()` is false when the column was not checked

Rust gives `None`; recorded as an implementer ruling above.
Not fixed.

### Task 3: the unpadded strings of `getColumnDataC` are noted only in Javadoc

The departure from C's and Rust's null padding has no `docs/rust-c-differences.md` entry.
Ended: fixed in the final review (see below).

### Task 3: the review-focus tests show "unchanged" only for an empty table

The tests that a refused `putColumnData` leaves the table unchanged start from an empty table.
Not fixed.

### Task 3: `Math.multiplyExact` can throw `ArithmeticException`, undocumented

The getters size their arrays with `Math.multiplyExact`.
Not fixed.

### Task 4: removing used tables by splitting at commas is likely a C bug

C's `TabMapping` passes an extension name to `astRemoveTables`, which splits it at commas; Java does as C does, and the entry in `docs/rust-c-differences.md` records it as a difference, not a C bug.
Not fixed.

### Task 4: the three `-TAB` read entries do not say why Java chose C or Rust

"Removing the tables a read used", "The CTYPE value of a `-TAB` axis" and "A stored table that is not a FitsTable" give each side's behaviour and Java's, but not the reason for Java's choice.
Not fixed.

### Task 4: no quirk note on a 2-D `-TAB` axis failing with `AST__INTER`

Ended: the phase report records the C limitation; no `docs/rust-c-differences.md` entry, since Java, Rust and C agree.

### Task 4: out-of-range casts

Ended: the review found no change needed.

### Task 4: `removeTables(null)` throws `NullPointerException`, undocumented

Ended: fixed in the final review (see below).

### Task 4: the `mixed` licence Javadoc says the angles come "without trigonometry"

`wcsNatPole` takes the pole as the fiducial point with no trigonometry, but the test's own derivation overlooks the `Math.sin(theta0)` on the way.
Not fixed.

### Task 5: three lines over 120 columns

Ended: fixed in Task 5's fix round 1.

### Task 5: the output of `tab_wperm_past_end.c` does not show the bug

The reproducer prints `written 0` and `status 0`.
Ended: the `docs/c-library-bugs.md` entry says so and gives the debugger session that shows the write past the end.

### Task 5: `checkTab2` copies `mm` where C shares it

`FitsChanTabTest` builds `new CmpMap(mm, (Mapping) mm.copy(), false)` where C passes the same Mapping twice.
Not fixed.
