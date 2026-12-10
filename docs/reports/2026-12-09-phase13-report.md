# Pure-Java AST: phase 13 report

## Summary

Phase 13 ported AST's Table and FitsTable classes and FitsChan's reading and writing of `-TAB` axes (FITS-WCS paper III) on 9 December 2026, following the plan [`2026-12-09-pure-java-ast-phase13-fitstable.md`](../superpowers/plans/2026-12-09-pure-java-ast-phase13-fitstable.md) and its design [`2026-12-09-pure-java-ast-phase13-fitstable-design.md`](../superpowers/specs/2026-12-09-pure-java-ast-phase13-fitstable-design.md).
The motivation is IPAC's Firefly, whose Java server will build FrameSets from FITS headers with `-TAB` axes, reading the binary tables with nom-tam-fits; a sketch of that use is under "For the user".
The references are unchanged from phase 12: C at `8f08a9bd`, Rust at `dc75e748`.
KeyMap's whole C interface is now public, so a single cell of a Table column of any type can be read and written.
A FitsChan holds FitsTables (`putTable`, `putTables`, `getTables`, `removeTables`) and asks a `TableSource`, which can be a lambda, for a table a `-TAB` header names; a write with TabOK positive writes `-TAB` cards and stores the table, which `getTables` returns, where it used to throw "needs FitsTable".
The two "needs Table" and five "needs FitsTable" entries of `deferred/rust-tests.txt` and the four `HardeningOracleTest` exclusions waiting for the classes now pass; no new deferral was added.
The phase recorded five new C bugs, all candidates to send upstream, and one C limitation: C cannot read a `-TAB` axis whose coordinate array has two dimensions, and Java, like Rust, gives C's `AST__INTER`.
Two oracle cases are compared within tolerances derived from the arithmetic, since `java.lang.Math.sin` differs from macOS AArch64's libm in the last bit; x86-64 CI must confirm them.
Against `main` (`cfe6367`), with the final review's fixups, the branch adds 4,515 lines of main code and 4,259 of tests and test resources, and removes 352 and 176; `mvn verify` passes with 5,670 tests on JDK 21 (5,614 on `main`), and the tests passed on the JDK 27 runtime before the final review's fixups.
The CI run on Java 8, 21 and 25 (x86-64 Linux) is the user's to make; see "For the user".

## What was done

Each task is one commit; its review fixes are squashed into it.

| Task | Commit | What |
| --- | --- | --- |
| 1 | `e2df7bc` Make the rest of KeyMap's C interface public | 39 KeyMap methods with C counterparts made public, each Javadoc naming its C function; `mapGetElemA(String, int)` returning the AstObject; `KeyMapPublicApiTest` |
| 2 | `00fb8d8` Port Table | `Table extends KeyMap` from C `table.c` and Rust `table/`: columns, parameters, rows, the KeyMap overrides that enforce cell types and the `COLUMN(row)` key, attributes, dump and load; five KeyMap type constants public; `TableCTest` (`testtable.c`), `TableOracleTest`, `TableTest` |
| 3 | `098a4b4` Port FitsTable | `FitsTable extends Table` from C `fitstable.c` and Rust `fitstable/`: built from a header FitsChan, typed `putColumnData` overloads and `getColumnData<X>` getters, `columnNull`, `columnSize`, `getTableHeader`, `putTableHeader`, dump, load, copy and Equal; `FitsTableCTest` (`testfitstable.c`), `FitsTableOracleTest`, `FitsTableTest` |
| 4 | `797bda2` Read -TAB axes with FitsTables from a FitsChan or a table source | `TableSource`; FitsChan's table store and source; `FitsWcsTab` from Rust `wcs_tab.rs` (C `TabMapping`, `MakeColumnMap`, `GetNamedTable`) wired into the FITS-WCS read, celestial `-TAB` axes included; `FitsChanTabReadOracleTest`, `FitsChanTablesOracleTest`, `FitsChanTableSourceTest` |
| 5 | `e71e0de` Write -TAB axes with FitsTables | The `-TAB` branches of `FitsOtherAxes`, `FitsSpectralAxes` and `FitsCelestialAxes` from Rust `fset_to_store` (`map_tab`, `TABEXTNAME`, the table version from TabOK); the table stored under `WCS-TAB`; `FitsChanTabWriteOracleTest`, `FitsChanTabTest`, `FitsWriteTabOkTest`; the probe `fitschan_tabok_probe` |
| 6 | Report phase 13 | This report and its rulings; the package Javadoc |

Tasks 2 to 5 had one fix round each.
The final whole-branch review had two fix rounds, squashed into the commits of tasks 1 to 4 and this report; its rulings are in the rulings file under "Final review".
Each task was done by one implementer subagent, reviewed by a second, and checked in the controlling session before it was recorded.
The reviews found no Critical problem and six Important ones, each fixed in one round: no `docs/rust-c-differences.md` entries for Table (Task 2); a false entry on the null value of a 64-bit column, since C's `astColumnNullK` is public (Task 3); the `mixed` oracle licence chosen rather than derived (Task 4); and, in Task 5, a stale class Javadoc, two tests asserting outcomes of an uncommitted C program (now the committed probe `fitschan_tabok_probe`), and the `sparse` licence missing ObsLon with an undercounted ObsLat bound.

New public API: the classes `Table`, `FitsTable` (with `FitsTable.ColumnNull`) and `TableSource`, listed in `astjava-api.txt`; on jniast's classes, 39 KeyMap methods, five KeyMap type constants and six FitsChan methods (`putTable`, `putTables`, `getTables`, `removeTables`, `setTableSource`, `clearTableSource`), listed in `jniast-api-additions.txt`.
The package-private `FitsWcsTab` holds the read; `FitsMapTab` the write.

## Decisions of the user

The [rulings](2026-12-09-phase13-rulings.md) give each with its reason and cost.

- **Read and write**, not read alone: writing makes round trips testable and removes the two "needs FitsTable" throws of the FITS write.
- **Column data as typed overloads**: `putColumnData(String, double[])` and overloads for `float[]`, `long[]`, `int[]`, `short[]` and `byte[]`, and `putColumnData(String, int len, String[])`; one getter per type (`getColumnDataD`, `F`, `K`, `I`, `S`, `B`, `C`), each with an optional row limit; a wrong array type fails with `AST__BADTYP`, and an array that is not a whole number of cells with `AST__BADSIZ` and C's message giving both sizes in bytes, neither changing the table.
  A `byte[]` is FITS's unsigned byte: -1 stores 255, `getColumnDataB` gives back the same bits, and `mapGet0B` of the cell gives 255.
- **The table source in Rust's form**: `TableSource.readTable(String extname, int extver, int extlevel)` returns the FitsTable, or null when it cannot supply it.
- **KeyMap's whole C interface public**, every package-private method with a C counterpart.
- **`mapGetElemA(String key, int elem)` returns the AstObject**, null when absent, undefined or holding null, like `mapGet0A(String)`.
- **`columnNull` as C's `astColumnNullK`**: `ColumnNull columnNull(String column, boolean set, long newval, boolean checkNulls)`, 64-bit as `astColumnNullK` and Rust's `column_null`, with `checkNulls` standing for C's optional `hasnull` pointer, which changes the work done; the plan's `int` form could not hold a `K` column's null value.
  The controller ruled it, the reviewer confirmed it, and it is the user's to confirm before a release.

## Departures from the plan

- **The source is asked every time** a `-TAB` axis needs a table, and the table it returns replaces a stored one, as C's `GetNamedTable` and Rust's `TabReader` do; the plan said to ask only for a table not already stored.
- **A 2-D `-TAB` read gives C's error, not a Mapping**: see "C quirks and limitations".
- **`columnNull`'s signature**, as above.
- **Four Table differences, five FitsTable differences, four `-TAB` read differences and one `-TAB` write difference** are recorded in `docs/rust-c-differences.md` (sections "Tables", "FitsTables", "FitsChan -TAB reads", "FitsChan -TAB writes").
- **`FitsWriteUnsupportedTest` became `FitsWriteTabOkTest`**, since the write no longer throws.

## Tests and oracle cases

| Source | Java test | Cases |
| --- | --- | --- |
| `ast_tester/testtable.c` | `TableCTest` | every check, citing its C line |
| `ast_tester/testfitstable.c` | `FitsTableCTest` | every check (errors 1 to 42, `checkbytes`, `checkints`, `checkreals`) |
| Rust `table` oracle | `TableOracleTest` | 24, exact |
| Rust `fitstable` oracle | `FitsTableOracleTest` | 24, exact |
| Rust `fitschan_tab_read` oracle | `FitsChanTabReadOracleTest` | 26, exact but for `mixed`'s rotation matrix |
| Rust `fitschan_tables` oracle | `FitsChanTablesOracleTest` | 13, exact |
| Rust `fitschan_tab_write` oracle | `FitsChanTabWriteOracleTest` | 15, exact but for `sparse`'s observer position |
| Probe `fitschan_tabok_probe` (new) | `FitsWriteTabOkTest`, `FitsOtherAxesTest` | 8 TabOK and ForceTab write transcripts, line for line |
| Rust `test_fitschan_tab.rs` | `FitsChanTabTest` | 5 tests, with the C and Rust tolerances |
| Rust unit tests and Java checks | `TableTest` (14), `FitsTableTest` (11), `FitsChanTableSourceTest` (7), `KeyMapPublicApiTest` (5) | the review focus of the plan |

The 102 oracle cases were converted with `CasesToJson` from Rust `dc75e748`, each recording the Rust commit; every expected value comes from C.
`FitsChanTableSourceTest` covers a source returning null (C's `AST__NOTAB` and the cards unchanged), an `AstException` or other exception from the source reaching the caller unchanged, a source asked only for the tables the header names, the 2-D read, a copied FitsChan holding copies of its tables and dropping its source, as C's `Copy` does, `removeTables(null)` removing every table, and tables surviving a dump and load.
`FitsTableTest` covers array cells in Fortran order (a 2 × 3 × 4 cell read back element for element, with `TDIM1 = '(2,3,4)'` and `TFORM1 = '24D'` in `getTableHeader`), wrong types and part cells, strings of width 0 refused, unsigned bytes, and dimensions beyond the `int` range.

### Deferrals cleared

| List | Before | After |
| --- | --- | --- |
| `deferred/rust-tests.txt` | 239 | 232 |
| `HardeningOracleTest` exclusions | 4 | 0 |

- "needs Table": `test_size_limits.rs::a_table_of_too_many_rows_is_refused` (`SizeLimitsTest.aTableOfTooManyRowsIsRefused`) and `test_corruptinput.rs::long_table_column_name` (`CorruptInputTest.longTableColumnName`).
- "needs FitsTable": `test_fitschan_tab.rs::tab_spectrum`, `check_tab`, `check_tab_sparse`, `check_tab2` and `strict_sweep_error_asks_no_table_source` (`FitsChanTabTest`).
- `HardeningOracleTest`: `testcorruptinput#24`, `#25` and `#120` ("needs Table") and `#26` ("needs FitsTable").

No read or write path throws `UnsupportedOperationException` for want of a table any more.

## C quirks and limitations

Java follows Rust where Rust deliberately departs from C, and C elsewhere; each case is in `docs/rust-c-differences.md`.

- **As Rust**: the null values given to `astGetColumnData` are taken as given, so NaN is NaN rather than C's `AST__NAN` sentinel; cells holding fewer values than the column length are padded; data of another type than the column's are refused rather than stored byte for byte; long values in messages are given whole; a stored entry that is not a FitsTable gives `AST__NOTAB`; the FITS axis order of a `-TAB` axis gives a bad value where C's is undefined.
- **As C**: Table's `Equal` compares only class names, and its read-only column attributes are not recognised by `set` (both in Rust's quirks file); `mapPutElem<X>` raises Nrow before the put that may fail; a loaded `Columns` item that is a Table is kept; the read removes the tables it used through `removeTables`, which splits at commas; the CTYPE value of a `-TAB` axis is cut to 20 characters.
- **As C, where Rust differs**: the `AST__BADTYP` messages of Table's puts name the C type put (`unsigned char`, `const char *`), where Rust names C's `TypeString` names.
- **Neither**: a Table row index beyond the `int` range is an invalid key, a `TFORMn` or `TDIMn` length beyond it is refused with `AST__BDFTS`, `addColumn` refuses axis lengths whose product is beyond it with `AST__DIMIN`, and a Table read refuses such a column, or a stored length its shape does not give, with `AST__LDERR`, since a Java Table's Nrow and column length are `int`s; `getColumnDataC` gives strings without C's and Rust's null padding; `putColumnData` refuses strings of width 0, which Rust stores by clearing the column.

**A `-TAB` axis whose coordinate array has two dimensions cannot be read.**
C's `MakeColumnMap` fails with `AST__INTER` for a 2-D coordinate array at `8f08a9bd`, and the `two_dimensional_coords` oracle case records that; Java and Rust give the same error with C's message.
FITS-WCS paper III allows such arrays (two `-TAB` axes sharing one table), so a Firefly file using one will fail to read until C supports it; it is not recorded as a C bug, since C reports it rather than computing a wrong result.

## C bugs for upstream

For the user to send; none is sent.
Each has an entry in `docs/c-library-bugs.md` and a reproducer under `docs/c-library-bugs/` (listed in its README).

1. **`PurgeRows` counts a value of row 0 before the start of its array** (`table.c` `PurgeRows`, 3699, the write at 3778, at `8f08a9bd`); reproducer `table_purge_row_zero`.
   A key whose row index is 0 or negative, made with `astMapRename`, is not refused, so its count is written before the start of the array, and `astFree` reports `AST__PTRIN` on the default and sanitiser builds.
   Java refuses such a key with `AST__INTER`, as C refuses one beyond the last row; Rust would panic.
2. **The FITS axis order of a `-TAB` axis is built from a FITS axis past the last** (`fitschan.c` `OtherAxes`, `SpectralAxes` and `CelestialAxes`, `outperm[ wperm[ i ] ] = i`); reproducer `tab_wperm_past_end`.
   When two world axes depend on one pixel axis, `WorldAxes` gives one a FITS axis past the last, so the loop writes one element past the end of `outperm` and leaves another uninitialised; the arrays are over-allocated, so the sanitisers do not see it, and the reproducer shows it under a debugger.
   Java and Rust give a bad value there.
3. **The length of a Table column whose element count an `int` cannot hold overflows** (`table.c` `GetColumnLength`, the product at 1502, at `8f08a9bd`); reproducer `table_column_length_overflow`.
   `AddColumn` checks only that each axis length is at least 1, so lengths of 65536 and 65536 overflow the `int` product, which UndefinedBehaviorSanitizer reports, and give a ColumnLength of 0.
   A dump reaches it too, since `astLoadTable` takes the column definitions as they are.
   Java refuses such a shape with `AST__DIMIN`, and such a column read from a dump with `AST__LDERR`; Rust's `i32` product panics or wraps.
4. **The public `astMapPut1A` skips a Table's checks of the cell** (`keymap.h` 590 maps it to `astMapPut1AId_`, `keymap.c` 5278, KeyMap's own store, not the virtual `MapPut1A` `table.c` overrides); reproducer `table_put1a_bypass`.
   A C program can store a vector of Objects of any length in an int column, with no error, and a cell beyond the last row that Nrow does not count.
   Java and Rust check the cell as for the other types.
5. **The public `astMapGet0A`, `astMapGet1A` and `astMapGetElemA` skip a Table's checks of the key** (`keymap.h` 588-591 map them to KeyMap's own `astMapGet0AId_`, `astMapGet1AId_` and `astMapGetElemAId_`, not the virtual getters `table.c` overrides); reproducer `table_get_a_bypass`.
   With KeyError set, a key that is not a cell of a column is reported with `AST__MPKER` where the other getters give `AST__BADKEY`, a cell beyond Nrow gives `AST__MPKER` where the other getters give no value, and a cell beyond Nrow that `astMapPut1A` stored is read.
   Java and Rust check the key as for the other types.

`docs/c-library-bugs.md` has 52 open entries, where `main` has 47.

## Tolerances

Two oracle cases are compared exactly except in a few values, each within a bound derived from the arithmetic, not chosen; both bounds are in the tests' Javadoc.
On macOS AArch64 `Math.sin` of each case's angle is 1 ulp from the libm the C oracle used (`StrictMath.sin` gives C's value), on JDK 21 and JDK 27 alike.

- **`mixed` (read)**: the `M<n>` and `IM<n>` elements of one MatrixMap dump, within an absolute `61 * ulp(1.0)`, derived through the three `mtrRot` rotations that build the matrix; every other line, SRef, WinMap terms and LutMap entries included, is exact.
- **`sparse` (write)**: the `OBSGEO-X/Y/Z` cards within 26 ulp (the operations of `eraGd2gce`), and the read-back ObsLon within 4.5e-15 rad, ObsLat within 1.5e-14 rad and ObsAlt within 3e-7 m, each from the error propagated step by step through ERFA's geodetic conversion.

On x86-64 `Math.sin` may agree with libm, which the bounds allow, or differ by more ulp than measured here, which they may not; CI must confirm them.

## Checks run

Before each, `target/surefire-reports` was cleared.

| Check | Result |
| --- | --- |
| `mvn verify` on JDK 21 (Homebrew OpenJDK 21; Error Prone, Checkstyle, PMD, tests, Spotless) | BUILD SUCCESS, 5,662 tests, 0 failures, 0 errors, 0 skipped |
| `mvn test -Djvm=<JDK 27 java>` (27.0.1.1) | BUILD SUCCESS, 5,662 tests, 0 failures, 0 errors, 0 skipped; `Math.sin` and `Math.cos` of the two licensed angles have the same bits as on JDK 21 |
| `tools/probes.sh run` of `fitschan_tabok_probe` on the unfused build of `8f08a9bd` | the committed output (Task 5) |
| Java 8 | not run locally (no Java 8 runtime); the library is compiled `--release 8` |

## For the user

### The CI run

Please run CI on Java 8, 21 and 25 on x86-64 Linux and tell me what fails; the tests were run here on macOS AArch64 only.
Things that can differ:

- **The two derived tolerances** above (`FitsChanTabReadOracleTest` `mixed`, `FitsChanTabWriteOracleTest` `sparse`): they depend on how `java.lang.Math.sin` and `cos` round on x86-64 and Java 8.
- **The rest of the `-TAB` oracles are exact**, and LutMap and WinMap values go through no trigonometry, so a difference there would be a port error rather than a runtime one.
- **`FitsChanTabTest`** uses the tolerances of C's and Rust's tests.

### To send upstream

The five C bugs above, and, as a question, whether C should read 2-D `-TAB` coordinate arrays.

### Firefly: a FitsChan read with a table source

Firefly reads the file with nom-tam-fits, and astjava never reads FITS bytes, so the program gives the FitsChan two things: the cards of the image header, and a `TableSource` that builds a FitsTable from a binary-table extension when the read asks for it.
The source finds the extension by the `EXTNAME`, `EXTVER` and `EXTLEVEL` the header's `PSi_0` cards name, copies the extension's header cards into a FitsChan, and makes a FitsTable from it with `new FitsTable(header)`, which creates one empty column per `TTYPEn` with its type, shape (`TDIMn`), unit and null value, in the order of the header.
A header with a column of a type FitsTable lacks (logical, bit, complex or variable-length) is refused there with `AST__BDFTS`, as C refuses it, so a `-TAB` extension should hold only the coordinate and index columns or columns of the types below.
It then fills each column with the array nom-tam-fits's `BinaryTable.getFlattenedColumn` returns, which holds the cells row after row with each cell's elements in Fortran order, as `putColumnData` expects; the cast picks the overload, and an array of the wrong type fails with `AST__BADTYP`.
A string column also needs the width of its fixed-length strings, the first `TDIMn` dimension or else the `TFORMn` repeat count; `getColumnLenC` will not do, since it is the length of the longest string already stored, 0 for a table just built, and `putColumnData` refuses a width of 0 with strings to store.
The HDUs are read once, before the source is registered, since the source may be asked for more than one table and nom-tam-fits's `Fits.read()` reads on from where the stream is.
Returning null when the extension is missing makes the read fail as C's does when no table is found (`AST__NOTAB`), and an exception thrown by the source ends the read and reaches the caller unchanged.
TabOK must be positive for the read to use `-TAB` axes (jniast has no `setTabOK`, so it is set with `set`).
The sketch below is not compiled here and astjava does not depend on nom-tam-fits; the nom-tam-fits names are from its public API and may need adjusting to the version in use.

```java
import nom.tam.fits.BasicHDU;
import nom.tam.fits.BinaryTable;
import nom.tam.fits.BinaryTableHDU;
import nom.tam.fits.Fits;
import nom.tam.fits.FitsException;
import nom.tam.fits.Header;
import nom.tam.fits.HeaderCard;
import nom.tam.util.Cursor;
import uk.ac.starlink.ast.FitsChan;
import uk.ac.starlink.ast.FitsTable;
import uk.ac.starlink.ast.FrameSet;

static FrameSet readWcs(Fits fits, Header imageHeader) throws FitsException {
    // Read the HDUs once: Fits.read() reads on from where the stream is, and the source may be
    // asked for more than one table.
    BasicHDU<?>[] hdus = fits.read();
    FitsChan fc = cards(imageHeader);
    fc.set("TabOK=1");
    fc.setTableSource((extname, extver, extlevel) -> {
        try {
            BinaryTableHDU hdu = findTable(hdus, extname, extver, extlevel);
            if (hdu == null) {
                return null; // the read fails with AST__NOTAB, as C's does
            }
            FitsTable table = new FitsTable(cards(hdu.getHeader()));
            BinaryTable data = hdu.getData();
            for (int i = 1; i <= table.getNcolumn(); i++) {
                // Column i of the FitsTable is column i - 1 of the extension.
                putColumn(table, i, hdu.getHeader(), data.getFlattenedColumn(i - 1));
            }
            return table;
        } catch (FitsException e) {
            throw new IllegalStateException(e); // reaches the caller of read() unchanged
        }
    });
    return (FrameSet) fc.read();
}

static FitsChan cards(Header header) {
    FitsChan fc = new FitsChan();
    for (Cursor<String, HeaderCard> it = header.iterator(); it.hasNext(); ) {
        fc.putFits(it.next().toString(), false);
    }
    fc.clear("Card"); // rewind, so the read sees every card
    return fc;
}

static void putColumn(FitsTable table, int col, Header header, Object column) {
    String name = table.columnName(col);
    if (column instanceof double[]) {
        table.putColumnData(name, (double[]) column);
    } else if (column instanceof float[]) {
        table.putColumnData(name, (float[]) column);
    } else if (column instanceof long[]) {
        table.putColumnData(name, (long[]) column);
    } else if (column instanceof int[]) {
        table.putColumnData(name, (int[]) column);
    } else if (column instanceof short[]) {
        table.putColumnData(name, (short[]) column);
    } else if (column instanceof byte[]) {
        table.putColumnData(name, (byte[]) column); // FITS's unsigned bytes, bit for bit
    } else if (column instanceof String[]) {
        // The field width of each string, not getColumnLenC, which is 0 for a table just built.
        table.putColumnData(name, fieldWidth(header, col), (String[]) column);
    }
}

static int fieldWidth(Header header, int col) {
    // The first TDIMn dimension of an A column, or else its TFORMn repeat count ("20A", or "A" for 1).
    String tdim = header.getStringValue("TDIM" + col);
    String width = tdim != null
            ? tdim.replaceAll("[()\\s]", "").split(",")[0]
            : header.getStringValue("TFORM" + col).trim().replaceAll("A.*", "");
    return width.isEmpty() ? 1 : Integer.parseInt(width);
}

static BinaryTableHDU findTable(BasicHDU<?>[] hdus, String extname, int extver, int extlevel) {
    // Match EXTNAME, EXTVER (default 1) and EXTLEVEL (default 1) of each binary-table extension.
    for (BasicHDU<?> hdu : hdus) {
        if (hdu instanceof BinaryTableHDU) {
            Header h = hdu.getHeader();
            String name = h.getStringValue("EXTNAME");
            if (name != null
                    && extname.equals(name.trim())
                    && h.getIntValue("EXTVER", 1) == extver
                    && h.getIntValue("EXTLEVEL", 1) == extlevel) {
                return (BinaryTableHDU) hdu;
            }
        }
    }
    return null;
}
```

A program that already holds the tables can store them with `putTable` before the read instead of registering a source; the source is asked first, and a stored table is used when it returns null.
After a read, the tables it used are removed from the FitsChan, as C removes them.
A write with TabOK positive goes the other way: `getTables` returns a KeyMap holding the FitsTable under `WCS-TAB`, whose `getTableHeader` and `getColumnData<X>` give what a program needs to write the extension with nom-tam-fits.

## Gaps and risks

- **2-D `-TAB` coordinate arrays** cannot be read, as in C.
- **The two derived tolerances** are untested on x86-64 and Java 8.
- **The deferred minor findings** of the task reviews, 19 in all, are listed in the rulings file with how each ended: ten ended, three of them in the final review, and nine (an undocumented `ArithmeticException`, the reasons of three `docs/rust-c-differences.md` entries not written, weak or loose test citations, and a test copying a Mapping C shares, among others) are left.
- **`columnNull`'s public signature** departs from the plan; it is C's `astColumnNullK`, and is the user's to confirm before a release.

## Rulings

[Phase 13 rulings](2026-12-09-phase13-rulings.md) give every decision of the user and ruling with its cost, and the deferred minor findings of the task reviews, each under its own heading.
