# Phase 13: Table, FitsTable and `-TAB` axes

## Intent

IPAC's Firefly is looking at adopting AST, and its Java server will need to build a FrameSet from a FITS header whose axes use the `-TAB` algorithm (FITS-WCS paper III), with the coordinate arrays held in a binary-table extension.
Today a Java read of such a header stops at the `-TAB` axis, because astjava has no FitsTable to hold the table.
This phase ports AST's Table and FitsTable classes and the FitsChan code that reads and writes `-TAB` axes with them, from the Rust port at `dc75e748`, which matches C at `8f08a9bd`.

Firefly reads FITS files with nom-tam-fits, as TOPCAT does.
The program reading the file reads the binary-table extension itself and gives AST the decoded column values; astjava never reads FITS bytes.
TOPCAT may use astjava later; that is not part of this phase.

Writing `-TAB` axes is included as well as reading: it makes round-trip tests possible, and it removes the two places where a Java FITS write now throws "needs FitsTable" where C writes a `-TAB` header.

## Goals

1. **Table**, a KeyMap whose entries are the cells of named columns and rows, with named parameters, ported from Rust `table/` (C `table.c`), with its attributes (`Ncolumn`, `Nrow`, `Nparameter`, the per-column read-only attributes) and its serialisation.
2. **FitsTable**, a Table that also holds the FITS header of a binary-table extension, ported from Rust `fitstable/` (C `fitstable.c`): built empty or from a header FitsChan, with column data put and got in bulk, `getTableHeader`/`putTableHeader`, `columnNull` and `columnSize`, and its serialisation.
3. **FitsChan's table store and table source**: `putTable`, `putTables`, `getTables`, `removeTables`, and a table source the FitsChan asks for a table during a read (C's `astTableSource`, Rust's `set_table_source`/`clear_table_source`).
4. **Reading `-TAB` axes**: the Rust `fitschan/wcs_tab.rs` read (LutMaps from the `PSi_m`/`PVi_m` cards, index vectors, the coordinate array of 1-D and 2-D tables), wherever C's read builds a `-TAB` Mapping, with the `AXREF` handling Rust records in `docs/issues/fitschan-c-port-gaps.md`.
5. **Writing `-TAB` axes** when TabOK is positive: the paths in `FitsOtherAxes` and `FitsCelestialAxes` that now throw "needs FitsTable" write the `-TAB` cards and store the FitsTable, which `getTables` then returns, as C does.
6. **KeyMap's full C interface**: Java's public KeyMap has jniast's `mapPut0/1` and `mapGet0/1` for `D`, `I`, `C` and `A` only, but a Table column can be byte, short, long or float.
   Java already implements the rest of C's KeyMap interface as package-private methods; every one with a C counterpart is made public: `mapPut0/1` and `mapGet0/1` for `B`, `S`, `K` and `F`, `mapPutElem` and `mapGetElem` for every type, `mapPutU`, `mapDefined`, `mapCopy`, `mapCopyEntry`, `mapRename`, `mapGetC` and `mapLenC`.
   Single cells of every column type can then be read and written.
7. **The deferred checks**: every entry in `src/test/resources/deferred/rust-tests.txt` whose reason is "needs FitsTable" or "needs Table" becomes a passing test.

## Non-goals

- **An adapter to nom-tam-fits**, or to any FITS library: it belongs in the program reading the file, and astjava takes no runtime dependencies.
- **TOPCAT integration**: later work.
- **StcsChan, Moc and MocChan, Plot3D, XmlChan and YamlChan**: later phases.
- **The Fortran-only parts of the C interface.**

## Anti-goals

- **Column data as raw FITS bytes.** Neither C nor Rust takes the bytes of the file; a Java API that did would force every caller to know the binary-table layout and would have no C counterpart.
- **Values that differ from C.** Every LutMap, header card and dump a read or write produces matches C at `8f08a9bd`, with no tolerance widened and no heuristic C lacks.
- **A table source that can be ignored silently.** A source that cannot supply a table returns null, and the read then behaves as C's does when its source supplies none; an exception from the source ends the read and reaches the caller.

## Decisions made with the user

- **Read and write**, not read alone.
- **No GitHub issue** is needed before porting a class that C and Rust have and jniast lacks.
- **Column data as typed overloads.** `putColumnData(String column, double[] data)`, with overloads for `float[]`, `long[]`, `int[]`, `short[]` and `byte[]`, and `putColumnData(String column, int len, String[] data)` for strings of `len` characters.
  They are read back with one getter per type.
  Each array holds the column's cells row after row, each cell's elements in Fortran order, as C and Rust require; an array whose type does not match the column's type fails with `AST__BADTYP`, as Rust's `put_column_data` does with the wrong `ColumnData` variant.
  The arrays are what nom-tam-fits's `BinaryTable.getFlattenedColumn` returns, so a caller passes them on with a cast.
  The alternatives considered were a Rust-style `ColumnData` class with one subclass per type (closest to Rust, but in Java 8 only a wrapper callers must build around the array they already have) and one `putColumnData(String, Object)` that checks the array's type when it runs (shortest to call, but a wrong type is found only at run time).
- **The table source in Rust's form.** A Java interface whose one method takes the extension's `EXTNAME`, `EXTVER` and `EXTLEVEL` and returns the FitsTable, or null when it cannot; usable as a lambda on Java 8.
  C's form, a callback that stores the table itself with `astPutTable`, was considered; returning the table is simpler and lets the FitsChan check what it gets.

## Constraints

- The project rules in `CLAUDE.md` and the design in `docs/superpowers/specs/2026-11-02-pure-java-ast-design.md`: Java 8, no runtime dependencies, every `switch` with a `default`, British spelling, `// C:` provenance for constants.
- The Rust port at `dc75e748` is the source to port from; C at `8f08a9bd` is the authority, and expected values come from C (the C test programs, the Rust oracle cases generated by C probes, and probes of this repository), never from running the Rust port.
- Where the Rust port deliberately departs from C, Java follows Rust; the Table and FitsTable quirks in Rust's `docs/issues/c-library-quirks.md` ("Table's `Equal` compares only class names", "Table's read-only column attributes are not recognised in `astSet`", the `astGetColumnData` string terminator, the non-finite cells `astPutColumnData` skips, and the others under those classes) say which.
- New public API is listed in `src/test/resources/jniast-api-additions.txt` (FitsChan's and KeyMap's new members) and `src/test/resources/astjava-api.txt` as those files require.

## Verification

- **C's own tests**: `ast_tester/testtable.c` and `ast_tester/testfitstable.c`, translated check for check.
- **Rust's tests and C-generated oracles**: `test_table.rs`, `test_fitstable.rs`, `test_fitschan_tab.rs`, `test_probes_table.rs`, and the oracle suites `table_oracle`, `fitstable_oracle`, `fitschan_tab_read_oracle`, `fitschan_tab_write_oracle` and `fitschan_tables_oracle`, whose cases are converted with the `CasesToJson` tool and run by Java oracle tests.
- **The deferred Rust tests** (Goal 7).
- **Round trips**: a FrameSet with `-TAB` axes written with TabOK positive, its tables taken with `getTables`, then read back from the cards with those tables, gives the same Mappings as C.
- `mvn verify` on JDK 21, and the tests on the newest installed JDK with `-Djvm`.

## Stages

1. KeyMap's full C interface.
2. Table.
3. FitsTable.
4. FitsChan's table store, the table source, and the `-TAB` read.
5. The `-TAB` write and the round trips.
6. Report.

## Calls made by Claude, not yet reviewed by the user

- **The class hierarchy follows C**: `FitsTable extends Table extends KeyMap`, as jniast's classes follow C's, so a Table is usable wherever a KeyMap is.
  Rust holds a KeyMap inside a Table because Rust has no inheritance; the Java Table therefore enforces its rules on the KeyMap methods it inherits (a cell's type and shape, the `COLUMN(row)` key form), as C's Table overrides KeyMap's methods.
- **KeyMap's whole C interface becomes public** (Goal 6), since every method has a C counterpart, Table needs the typed ones, and Java already implements them.
- **The getters' names** follow jniast's KeyMap suffixes, one letter per type (`getColumnDataD`, `getColumnDataF`, `getColumnDataK`, `getColumnDataI`, `getColumnDataS`, `getColumnDataB`, `getColumnDataC`); the floating-point getters take C's null replacement value (`fnull`/`dnull`), and every getter takes C's limit on the rows returned as an optional argument, as Rust's `max_rows` does.

## Left to the builder

- How Table hooks KeyMap's put and get methods.
- Whether a copied FitsChan keeps its table source, which follows C.
- The exact order of work inside each stage, the test classes' names, and which oracle cases need probes of this repository beyond the Rust oracle cases.
