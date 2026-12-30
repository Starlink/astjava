# Differences between the C library and the Rust port

The Java port takes its code from the Rust port (`reference/starlink-ast-rs`) and its behaviour from the C library (`reference/starlink-ast`, pinned at `77e916f2`, version 9.7.0, the commit the Rust port pins at `508f0f87`).
Porting class by class, with the C source as the final reference, turns up places where the Rust port does not behave as C does.
This document records each one, so that the Rust port can be brought into line with C, and so that the Java and Rust ports stay in agreement.

Each entry says what C does, what Rust does, and what Java does.
"Java" is the behaviour of this repository, which follows C unless the entry says otherwise.
Entries where C itself is at fault are marked **C quirk**; those belong in the Rust repository's `docs/issues/c-library-quirks.md` as well.

The entries are grouped by area, in the order the Java classes were ported.

## Errors and formatting

### `encode_float` documentation says a NaN or an infinity gives `None`

- C: `CheckZero` passes "INF" or "NAN" to `RoundFString`, which finds no non-zero digit and writes the simplest zero, so `EncodeFloat` gives `0.0` (`fitschan.c:6222`, `fitschan.c:26656`).
- Rust: the code does the same as C, but the doc comment of `fitschan/format.rs` `encode_float` says it returns `None` for an infinity or a NaN.
- Java: as C; `FitsFormat.encodeFloat` documents it.

### A Format whose field width or precision makes the result too long

- C: `AxisFormat` (axis.c) formats a value into a 128-character buffer with `snprintf`, which works out the length of the whole result however long it is, and then reports AST__FMTER, "Internal buffer overflow while formatting a coordinate value of 0.5 - result exceeds 127 characters." and "The format string was ...".
  A field width or precision an `int` cannot hold makes `snprintf` fail, and C reports AST__FMTER with the reason `strerror` gives.
- Rust: refuses a conversion whose field width or precision alone makes the result too long before making any of it, with C's message, and gives its own reason, "the field width or precision is too large for an int", for a width or precision past `INT_MAX`; a `%g` precision above 800, more digits than any `double` has, is taken as 800, which gives the same result (`000419ef`).
- Java: as Rust (`CFormat`, `AxisFormat.formatValue`; `SizeLimitsTest`).

### The Format of an axis value

- C: at `3d3f255f` `AxisFormat` (axis.c) gave the Format to `sprintf` as it stood, so a Format of `%s` read a string from wherever the bits of the value pointed and one of `%n` wrote there, and the Format can come from a dump.
  Since `b6d4e160` `ParseAxisFormat` refuses with AST__FMTER ("astFormat: The Format string "%s" cannot be used to format an axis value", and then the rule it breaks) a Format with more than one conversion, or one whose code is not a floating point or integer one (`eEfFgGaAdiuoxXc`, an `l` allowed before a floating point code), or whose field width or precision is not given as digits (`ValidAxisFormat`); text and `%%` are allowed around the conversion.
- Rust: as C.
- Java: as C (`AxisFormat.validAxisFormat`; `FieldsCTest.formats` and `FrameCorruptInputTest.formatAttribute`, against `src/test/resources/probes/frame_checks_probe.c`).
  The `'` flag, which groups digits by the locale and in C's groups none, is accepted, and changes nothing.

### `%a` and `%A` Formats

- C: accepts `%a` and `%A` in an axis Format since `b6d4e160`, and formats them with the C library, whose result C11 leaves partly to the library: the macOS library rounds a tie down.
- Rust: writes them as C11 requires and, where C11 leaves a choice, as the macOS library does, except that a tie is rounded to even (`d4b1c352`; quirks entry "A `%a` Format gives different text on different platforms").
- Java: as Rust (`CFormat.formatHex`; `CFormatHexTest`, the Rust port's 224 cases of the macOS library's results).

### An axis value that is not finite

- C: formats an infinite value as text such as `inf:00:00.1` on a sky axis and `INF` with a plain axis's default `%1.7G`, and gives `<bad>` only for `AST__BAD`.
- Rust: formats any value that is not finite as `<bad>`, on every axis (quirks entry "SkyAxis formats an infinite value as `inf:00:00.1`").
- Java: as Rust (`Axis.axisFormat`, `SkyAxis.dhmsFormat`, `TimeFrame.format`).

### Escape sequences in a value read as a string

- C: `astGetC` passes every value through `astStripEscapes` (plot.c) unless escapes are turned on with `astEscapes`, which this library never does by default: a value with a graphical escape sequence (`%^50+`, `%+`, `%%` and the others) loses them, and is copied into a buffer of 50 characters, so is cut to its first 50. **C quirk.**
  `astFindEscape` reads the digits of a sequence with `sscanf( "%d%n+" )` and takes any result but zero as a match, so where only white space follows the escape character, and `sscanf` returns `EOF`, the escape character and the next character are taken as a sequence: the Title `ab%^ ` reads as `ab`, and `ab%^ \t` as `ab\t`. **C quirk.**
- Rust: as C (`attributes::strip_escapes`), except that `find_escape` takes no match where `sscanf` returns `EOF`, so `ab%^ ` reads as it is; text that is not ASCII is cut before a character that would not fit whole in the 50 bytes.
- Java: as C, the `EOF` case included, and as Rust for text that is not ASCII (`Escapes.strip`, from `AstObject.getC`; `EscapesTest`, `AttrStringsOracleTest`); `GrfEscape.setEscapes` turns the stripping off for the whole program (see "The switch for escape sequences in text is one for the whole program").

### A setting with no value that names a read-only attribute

- C: `SetAttrib` of frame.c and skyframe.c compares the start of a setting with `normunit`, `internalunit`, `islataxis` and `islonaxis`, so a setting without `=` that starts with one of them is AST__NOWRT, "astSet: The setting "normunit" is invalid for a Frame." and "This is a read-only attribute."; any other setting without `=` reaches object.c's AST__BADAT.
  Each AST__NOWRT error of a setting or a clear is two messages.
- Rust: as C.
- Java: as C (`AstObject.checkSettingWithoutValue`, and `badSetting` for the class the AST__BADAT message names; `AttrStringsOracleTest`, whose 47 cases the Rust repository's `attr_strings_probe.c` took from C).

### A Top, Bottom or Direction a SpecFrame or TimeFrame cannot read

- C: SpecFrame's and TimeFrame's `SetAttrib` take `Top`, `Bottom`, `Direction` and other axis names without an index by adding `(1)` and calling the Frame class's `SetAttrib`; a value Frame's cannot read goes to the Axis object, which refuses it, and then through the primary Frame of the axis, the SpecFrame itself, back to SpecFrame's `SetAttrib`, so `astSet( specframe, "Top=x" )` recurses until the stack overflows. **C bug** (`docs/c-library-bugs.md`; the Rust quirks entry "`astSet( specframe, "Top=x" )` recurses until the stack overflows").
- Rust: stops at the second visit and reports the Axis object's error, "astSet: The attribute setting "top=high" is invalid for a Axis.", as both libraries do for a plain Frame of one axis.
- Java: as Rust (`Frame.setOneAxisAttrib`; `AttrStringsOracleTest.anUnreadableAxisValueWithoutAnIndexIsAnError`).

### Text C cuts to fit a fixed buffer

- C: since `2d00a457` `astError` formats a message with `vsnprintf` into 1024 characters, so a longer one, such as one quoting a value of thousands of characters from a dump, is cut to 1023; since `ef779057` the FitsChan code copies a string keyword value, an axis Symbol, Domain or Unit, and the CTYPE values it rewrites, with `snprintf` into buffers of fixed size, cutting a longer one; and since `e809b988` `SkySys` cuts the comment of an offset sky axis to 79 characters.
  Before, each was written with `sprintf` or `strcpy`, beyond the buffer for a long enough text.
- Rust: keeps each text whole and does not mirror the cuts, which exist only to protect the buffers (quirks entries "An error message is cut to 1023 characters", "FitsChan cuts long strings to the buffers it copies them into" and "The comment for an offset sky axis is cut to 79 characters").
  The Rust port's quirks file records two more such cuts, "`astGetAllVariants` fails when the joined Domains pass 200 characters" and "Frame classes cut long default Labels, Symbols, Domains and Titles to their buffers", which it does not mirror either; Java joins the names of AllVariants however long (`FrameSetVariantsTest.allVariantsJoinsNamesBeyondCsBuffer`), and keeps a default Label, Symbol, Domain and Title whole (`FrameCorruptInputTest.longDefaultText`), as Rust does.
- Java: as Rust; a card is still cut at column 80, as in C, and `HardeningOracleTest` compares the two messages C cut (`CUT_BY_C`) as C's text followed by the rest of Java's.

## Channel and native serialisation

### KeyMap entries are dumped in signed rather than unsigned key order

- C: `DumpCmp` compares keys with `strcmp`, which orders bytes as unsigned characters.
- Rust: the dump uses `key_cmp`, which compares signed bytes, so keys containing bytes above 127 are dumped in another order.
- Java: as C.

### KeyMap iteration order with `SortBy` unset

- C: `astMapKey` returns keys in hash-table order, and the dumped `MapSz` depends on the history of insertions.
  The loader makes the table the size the dump's `MapSz` gives, no larger since `8c542c65` than 131072 (`MAX_LOAD_TABLE_SIZE`), and adds the keys to it; it does not size the table from SizeGuess.
- Rust: keys come back in `KeyCmp` order and `MapSz` is computed from the key set.
- Java: as Rust, except that the `MapSz` of a KeyMap read from a dump is worked out from the size its table started with, as C's loader makes it, rather than from SizeGuess; dumps still match C.

### The Object `mapGet0A` gives

- C: `astMapGet0A` returns a clone of the stored Object (`astClone`), a new pointer to the same Object.
- jniast: makes a new Java wrapper for the pointer C returns, so the Object got is not `==` the Object put, though `sameObject` holds; its `KeyMapTest.testObjects` asserts both.
- Rust: returns the stored Object.
- Java: returns the stored Object itself, which is what C's clone is, so `sameObject` holds and so does `==`, and jniast's `KeyMapTest.testObjects` fails on its `ao != twin`, a property of JNI wrappers rather than of AST (`tools/starjava-check.sh` lists it as an expected failure).

### `astWarnings` stores each warning with comment `" "`

- C: each warning text is stored with the comment `" "`, which `DumpEntry` writes as a `Com` line.
- Rust: passes no comment, on the reasoning that the dump layer treats it as absent, which `keymap.c` `DumpEntry` does not.
- Java: as C.

### KeyMap string-to-float conversion

- C: `sscanf("%f")`, which rounds the decimal directly to `float`.
- Rust: parses as `f64` and then narrows to `f32`, which can differ in the last bit.
- Java: as C.

### A failed load at the top level loses C's context message

- C: adds "Error while reading a X from a Channel." to the error.
- Rust: omitted it before `6ccd412a`; adds it now, as C does.
- Java: as C.

### Full dumps omit `RefCnt` and `Nobj`

- C: a dump with `Full` above zero writes the reference count and object count.
- Rust: does not write them.
- Java: as Rust, since neither count exists in Java; this is a difference from C in both ports.

### A string where a dump expects a number

- C: `ReadDouble`, `ReadInt` and `ReadInt64` scan the text of the value with `sscanf`, which must read all of it, and raise AST__BADIN when it cannot; `ReadDouble` also raises it for a value that is not finite (`channel.c` `ReadDouble`, `ReadInt`).
  An integer beyond the range of an `int` (or of a 64-bit integer, for `ReadInt64`) is AST__BADIN too since `57a16d1a` (`astChanStr2Int`, `astChanStr2Int64`), where at `3d3f255f` the result of `sscanf` was undefined (the library on macOS kept the low 32 bits).
  The loader fails with the stream read only to the end of its class's part, so the next read starts there.
- Rust: gave the default for a string and read a NaN or an infinity as it is until `6ccd412a`; as C now.
- Java: as C.

### PointSet accuracies and empty PointSets

- C: `astLoadPointSet` (pointset.c), when the first accuracy item it reads (`AccN`) is for an axis after the first, sets the accuracies of the axes before it to bad; at `3d3f255f` it stopped one short (`i < coord - 1`), leaving the one before it uninitialised, which `Dump` wrote and `Equal` used. **C bug**, fixed in `63c9f42f`.
  A PointSet read with `Empty` set holds no values, and `astGetPoints` gives it values it allocates without initialising, which `Equal` compares. **C bug.**
- Rust: `read_pointset_node` (`serial/mod.rs`) reads neither the accuracies nor `Empty`, so an empty PointSet reads its `X` items, all bad when there are none, and `write_pointset_node` writes no accuracies.
- Java: an axis without an accuracy item has none, as in C since `63c9f42f`; an empty PointSet is read and written as C writes it, and asking for its values, as `Equal` does, raises AST__INTER (`PointSetTest`).

### A dump value with unmatched quotes

- C: `Unquote` (channel.c) fails with AST__UNMQT, "Unmatched quotes in input data: <value>.", when a value's quoted string is not closed.
- Rust: ignored it until `8bec7bfb`; as C now.
- Java: as C (`NativeStream.unquote`).

### A dump value with quotes inside it

- C: `Unquote` (channel.c) removes the quotes of every quoted string in a value, wherever they are, so `Mid"DLE"` is read as `MidDLE` and `"A" b "C"` as `A b C`.
- Rust: `parse_scalar_value` (`serial/native_read.rs`) removes quotes only from the two ends of a value, so it reads `Mid"DLE"` and `A" b "C`.
- Java: as C (`CorruptInputTest.quotesWithinAValueAreRemoved`).
  No Channel writes such a value.

### A NUL in a line of a dump

- C: reads each line of a Channel's source as a C string, which ends at its first NUL.
- Rust: kept the NULs until `29bac25a`; as C now.
- Java: as C (`Channel.readLine`), so an item whose name is all NULs is a blank line.

### A line cut inside a UTF-8 character

- C: reads a line as bytes, from a SourceFile or standard input up to a line feed (`channel.c` `GetNextText`, 1379, the `getc` loop at 1521), and an XmlChan joins its lines with nothing between them (`xmlchan.c` `GetNextChar`, 4939), so the bytes of a character that C's own XmlChan cut at XmlLength (`OutputText`, 6031) meet again: C reads the Title of `frame-utf8-len10` back from its lines (`src/test/resources/probes/xmlchan_write_probe.json`).
- Rust: decodes each line of a SourceFile or standard input on its own, reading the bytes of a cut character on either side of the line end as U+FFFD (`read_text_line`, `channel/base.rs:113-124`, through `String::from_utf8_lossy`), and so does its `FileSource` since `97d35ce0`, which ended the text at such a line before; Rust's own writer never cuts inside a character.
- Java: the input stream's and the SourceFile's line readers decode UTF-8 across line ends, a line whose last bytes start a character that the next line continues leaving them to that line whatever line end follows them, for a SourceFile line ending in a carriage return the bytes before it, and each keeps its line ends, a line feed, a carriage return or both for the input stream, as `BufferedReader.readLine` has them, and a line feed alone for the SourceFile, as C (`Channel.Utf8Lines`): C's lines of `frame-utf8-len10` read back to the Title from either, with line feeds, carriage returns and line feeds, or, from the input stream, carriage returns between them (`XmlChanWriteTest.cLinesCutInsideACharacterReadBack`), and a Native dump reads as before (`ChannelTest.linesAreSplitAtTheirEndsAndJoinedInsideACharacter`, `aNativeDumpOutsideAsciiReadsBack`).
  Bytes that are not UTF-8, such as an accented letter of a Latin-1 comment, are read as U+FFFD, and the text after them is read as usual (`ChannelTest.aLatin1ByteInACommentDoesNotEndASourceFile`).

### An Object read without its End

- C: `Read` (channel.c) checks that the End of an Object was found only after the class loaders have run, so an error a loader raises from what was read comes before "Unexpected end of input (missing end of X)."
- Rust: reported the missing End first until `29bac25a`; as C now.
- Java: as C: the reader reads the whole Object before loading it, so it loads what it read before it reports the missing End (`NativeStream`).

### The class named by the errors of a KeyMap's entries

- C: `astLoadKeyMap` names the class of the Object being read, such as Table, in "No data type code found whilst reading a Table." and "Unknown data type code (99) encountered whilst reading a Table.".
- Rust: names the class KeyMap in the first (`keymap/serial.rs`).
- Java: as C (`KeyMap.loadEntry`; `CorruptInputTest.anEntryOfATableWithNoUsableDataType`).

### An IsA, End or Begin item whose value is an Object

- C: a line `IsA =`, `End =` or `Begin =` reads as an item of that name whose value is an Object.
  Since 9.6.0 an `IsA` or `End` item is an item like any other, and a `Begin` item, which names no class, does not begin an Object, so the read fails with AST__BADIN, "Missing "Begin" when expecting an Object."; before, each crashed the reader.
- Rust: as C.
- Java: as C (`NativeStream`; `CorruptInputTest.anIsAOrEndItemGivenAnObjectIsAnItem`, `CorruptInputTest.theItemsBesideAnIsAItemGivenAnObjectAreRead`, `CorruptInputTest.aBeginItemGivenAnObjectIsAMissingBegin`).

### An Object no loader reads

- C: loads every nested Object as it reads it, so an error loading one that no loader then reads fails the read, after "Failed to read the "<item>" Object value.".
- Rust: failed the read only for an Object of a class with no loader until `82310b7e`; as C now.
- Java: as C (`Channel.load`); an Object of a class this library cannot load is left, as before.
  When a dump has two faults the first reported can differ: Java loads an Object no loader reads after the loaders have run, so a CmpRegion with a damaged Frame and no `IsA Region` item is refused for its missing component, where C reports the Frame.

### An unset value beside a set one, and a number read as a string

- C: the reader ignores a value written as a comment (`# Key = value`), so a loader finds a set value of the same name after it, and `astReadString` gives the text of any value that is not an Object, a number included.
- Rust: as C.
- Java: as C (`NativeNode.get`, `NativeNode.getStringIfSet`); before, a commented value hid a set one of the same name, and a number was not read as a string, so a dump giving `SoR = 1e-320` or `SideBn = 2147483647` loaded as if the item were absent.

### The class of an Object a loader reads as a component

- C: at `3d3f255f` a loader used whatever Object a dump gave for a component without checking its class: an Object's associated KeyMap, a Frame's Axis objects and FrameSet of variant Mappings, a CmpFrame's components, and the components of the Mappings, Regions and Frames listed in their own entries.
  Since `a247426e` and `1e1ae0fe` each is checked with `astCheckLoaded` (object.c), AST__LDERR, "astLoad(<class>): The <item> read for a <class> is a <class found>, which is not a <class needed>.", or, for a component the class needs, "The <item> is missing from the <class> read."
  A component of another class is loaded first, so an error loading it comes first.
- Rust: as C.
- Java: as C (`AstObject.checkLoaded`).

### The KeyMap of associated data an Object carries

- C: any Object can carry a KeyMap that the library keeps with it for its own use (object.c `astGetKeyMap`, protected), which is copied, cast and written with the Object, as the item `KeyMap` when it has an entry, and which `astEqual` ignores.
- Rust: as C for the Objects of its public API (`keymap/assoc.rs`, `5f182d8b`); one on an Axis is dropped, and one that is a Table or a FitsTable is refused with AST__LDERR.
- Java: as C (`AstObject.assocKeyMap`; `AssocKeyMapTest`, against the C values of Rust's probe and `probes/assoc_keymap_probe.c`), an Axis and a Table included; one on the PointSet of a Region is dropped, since a Region holds the coordinates of its points alone.
  C never gives an Axis or a PointSet one, so only an edited dump has it.

### Objects nested deeply in a dump

- C: `Read` (channel.c) reads a nested Object by calling itself, with no limit on the depth, so a dump nested deeply enough overflows the stack; so does a FitsChan's Native encoding, which the same code reads.
- Rust: refuses an Object nested more than `MAX_NATIVE_NESTING` (130) deep, AST__LDERR, "astRead(<Channel class>): Objects nested more than 130 deep cannot be read." (`7d6c843a`, `23ccdecb`; a FitsChan's Native encoding is read by the same reader since `734d7461`).
  A port-only limit: C has none.
- Java: as Rust (`NativeStream.MAX_NATIVE_NESTING`); 130 levels of CmpMap, CmpFrame, CmpRegion, KeyMap, TranMap, SwitchMap and a Region's uncertainty each load on a thread with a 512 KiB stack (`NestingLimitsTest`).
  A FrameSet nests only through its Frames and Mappings, and a SelectorMap only through its Regions; nested Prisms are not tested, as their Frame is CmpFrames nested as deep, whose dump takes time that grows as about the fourth power of the depth, in C as in Java.

### Counts in a dump that need more values than a dump can name

- C: a name in a dump has at most eight characters, so no dump can name more than 9999999 values (`MXLOADEL`).
  `astLoadMatrixMap` refuses a full matrix (since `da7d3330`) and `astLoadPointSet` a PointSet (since `63c9f42f`) that claims more, AST__LDERR, but its other loaders size arrays, or loop, as far as a count read from the dump says: a LutMap's `Nlut`, a PolyMap's or ChebyMap's maximum powers and numbers of coefficients, a SplineMap's `NX` and `NY`, a KeyMap entry's `Nel` and a Region's `MeshSz`.
- Rust: refuses each of those counts that needs more than 9999999 values, AST__LDERR, "<loader>(<class>): <claim>, but a dump cannot hold more than 9999999 values." (`000419ef`).
  A port-only limit: C has none beyond its own.
- Java: as Rust (`NativeNode.MXLOADEL`; `SizeLimitsTest`).
  It finds the items of a large Object through an index, as C's hash table and Rust's `KeyIndex` do, so that the Object loads in time proportional to its size.

### Writing an Object makes its whole description before the text

- C: each class's `Dump` writes its items to the Channel as it makes them (`astWriteInt` and the other `astWrite<type>` functions, channel.c), so a write holds no more than the text it writes; `astToString` keeps that text.
  Reading the 510-byte dump of a FrameSet of three Frames of 65536 axes, using it as the fuzz targets do and writing it to a string peaks at 470 MB resident in the build of the pin with the default flags, on macOS AArch64.
- Rust: makes the description of the whole Object, its `Node` tree, before any text; the FrameSet loads in 50 MB and writing it peaks at 2.1 GB, more than its fuzz targets allow, so the dump is among their open findings (`fuzz/open/native_read/three-frames-of-65536-axes-written-back`).
- Java: as Rust (`NativeNode.of`, then `NativeWriter.render`): the FrameSet takes 15 MB of heap and its description another 0.8 GB, about 25 items and 4 KB for each axis.
  Using it as the fuzz targets do takes about a second, but needs more heap than 1 GB under the parallel collector, Java 8's default (1.15 GB is enough on JDK 21 on macOS AArch64), and 0.9 GB under G1; the tests run with a heap of 2 GB, the Rust port's bound, set in `pom.xml`, so the dump is among the inputs `FuzzRegressionTest` replays (`fuzz/regressions/native_read/three-frames-of-65536-axes-written-back` of `src/test/resources`), on every runtime but Java 8.
  On Java 8, whose parallel collector has an old generation of two thirds of the 2 GB heap, the replay of this input is skipped, and reported as skipped with the reason.
  Writing as C does would need each class's dump to write to the Channel itself.

## Mappings

### An explicit `Nout = 0` in a Mapping dump

- C: `astLoadMapping` keeps it as 0.
- Rust: reads it as Nin.
- Java: as C.

### The number of axes of a Mapping or Frame

- C: since `b3a1143b` a Mapping cannot have more than `AST__MXAXES` (65536) inputs or outputs, nor a Frame more axes: `astInitMapping` raises AST__BADNI or AST__BADNO ("This number should not exceed 65536."), `astInitFrame` and `astInitCmpFrame` AST__NAXIN, and `astLoadMapping`, `astLoadFrame` and `astLoadCmpFrame` refuse a dump that describes more ("... read from the dump is invalid - this number should not exceed 65536.").
  At `3d3f255f` a dump could make a loader allocate for, or loop over, as many as `INT_MAX`.
- Rust: as C (`9c1ae4a0`).
- Java: as C (`Mapping.MXAXES`).

### A full MatrixMap of more elements than can be counted or named

- C: since `da7d3330` `astInitMatrixMap` refuses a full matrix of more elements than an `int` can count (AST__TOOBG), and `astLoadMatrixMap` one of more than a dump can name, 9999999, AST__LDERR, with the rows and columns of the MatrixMap as it is used.
- Rust: as C (`01addba2`); its own limit on the elements of a unit or diagonal MatrixMap was removed in `6752984e`.
- Java: as C.

### Numbers of inputs and outputs a Mapping's class cannot have

- C: at `3d3f255f` the loaders of UnitMap, ZoomMap, ShiftMap, WinMap, LutMap, TimeMap, GrismMap, PcdMap, SlaMap, DssMap, XphMap, SphMap, SpecMap and UnitNormMap kept the numbers of inputs and outputs the Mapping loader read, which their transformations do not check.
  Since `4abd31f2` and `6d87f732` each refuses numbers its class cannot have with AST__LDERR (`astCheckLoadedCoords`, mapping.c, "Invalid numbers of inputs (2) and outputs (3) read for a UnitMap - there should be 2 and 2."); a WcsMap must have as many outputs as inputs (`639232d1`) and a SplineMap two of each.
- Rust: as C.
- Java: as C; an SphMap's own check, AST__BADIN, which C did not have, is replaced by C's.

### The axes of a WcsMap read from a dump

- C: at `3d3f255f` `astLoadWcsMap` stored the `WcsAx<n>` values without checking them.
  Since `639232d1` the axes of a WcsMap with a projection are checked as the constructor checks them (`CheckAxes`, wcsmap.c, AST__WCSAX, naming `astLoadWcsMap`), after the numbers of inputs and outputs are checked to be the same (AST__LDERR); a value that is not a valid axis numbered from 1 becomes -1, so that the subtraction cannot overflow.
  The axes of a WcsMap with no projection are not checked, and are written back as read.
- Rust: as C.
- Java: as C; before, it checked them as the constructor does, naming `astInitWcsMap`, and gave a WcsMap with no projection the axes 1 and 2.

### Projection parameters of a WcsMap axis outside it

- C: a WcsMap with no projection keeps the axes its dump gives, so a WcsMap of one axis has its latitude axis, the second by default, outside it, and a parameter read for its first axis makes `InitPrjPrm` (wcsmap.c) read the number of parameters of the latitude axis from beyond its array. **C bug** (`docs/c-library-bugs.md`, "A WcsMap with no projection whose latitude axis lies outside it reads past its parameters").
- Rust: finds no parameters for an axis outside the WcsMap (`get_pv`).
- Java: as Rust (`WcsMap.axisPV`; `WcsMapTest.aWcsMapWithNoProjectionAndItsLatitudeAxisOutsideIt`; the fuzz regression input `native_read/wcsmap-of-a-bad-type-with-one-axis-and-a-parameter`); a WcsMap with no projection is the identity, so its parameters change no result.

### The powers and counts of a PolyMap read from a dump

- C: at `3d3f255f` `astLoadPolyMap` sized arrays from the maximum powers and numbers of coefficients it read, and stored each coefficient's powers, without checking them.
  Since `2ae11f85` a negative maximum power or number of coefficients is AST__LDERR, and a power outside 0 to its axis's maximum AST__BADPW, before the transformation can index beyond its arrays; a ChebyMap is loaded by the same code.
- Rust: as C.
- Java: as C; before, it took a negative count or power as zero.

### The constants a PermMap read from a dump refers to

- C: at `3d3f255f` `astLoadPermMap` stored the permutations without checking the constants they refer to.
  Since `c6932471` a reference to a constant beyond those read, when any are, is AST__LDERR ("The PermMap read refers to constant number 2, but the number of constants is 1."), as is a reference of `INT_MIN`, whose number cannot be found by negating it, and a count of more than 99999 constants, more than a dump can name (`MXLOADCON`); a PermMap with no constants can still refer to them, each being AST__BAD.
- Rust: as C.
- Java: as C.

### Argument-length errors from the transform functions

- C: an array shorter than `npoint` is AST__DIMIN (`ValidateMapping`, `Transform`, `TranN`).
- Rust: reports AST__NPTIN when the arrays have different lengths.
- Java: as C.

### `tranN` and `tranP` with Report set

- C: every transform function reports the points it transforms.
- Rust: only `tran1` and `tran2` report.
- Java: as C.

### Infinite input coordinates

- C: tests a coordinate only for `AST__BAD`, so an infinite input is a number to every Mapping and Region, and a NaN its arithmetic gives, such as infinity less infinity, is passed on.
  The geometry functions of frame.c, skyframe.c and cmpframe.c (axis distance, offset and norm, `astDistance`, `astAngle`, `astAxAngle`, `astOffset`, `astOffset2`, `astIntersect`, `astResolve`, `astNorm`, the line functions, `astNormBox` and `astFrameGrid`) do the same, so an infinite coordinate is a number there, and so is the NaN arithmetic on it gives.
- Rust: as C for an infinity, since `0769c947`; a NaN given to a Mapping or made by one is bad, so no transformation gives a NaN.
  Its Frame geometry tests only for `AST__BAD`, as C does, since `0573fd06`.
- Java: as Rust: `Mapping.isBad` tests a coordinate for `AST__BAD` and NaN, and each Mapping makes a NaN result bad (`InfinityOracleTest`, whose values are those the Rust port's `infinity_probe.c` captured from C; `RegionInfinitePointTest`, against `src/test/resources/probes/region_infinite_point_probe.c`); Frame geometry tests only for `AST__BAD` (`Mapping.isCBad`; `FrameInfinityTest`, whose values are those of `src/test/resources/probes/frame_checks_probe.c`).
  The values that define a Mapping, such as the elements of a MatrixMap or a LutMap, are tested as C's `astISBAD` tests them, which takes an infinity as bad (`Mapping.isBadOrNonFinite`).
  Formatting gives `<bad>` for a value that is not finite, as Rust's does ("An axis value that is not finite").

### A linear fit whose error is NaN

- C: `LinearApprox` accepts a fit whose error is NaN, as where the Mapping overflows in the box, so `astTranGrid`, `astResample<X>` and `astRebin<X>` with a tolerance take every position in the grid to be NaN (**C bug**, `docs/c-library-bugs.md`, "A linear fit whose error is NaN is accepted").
- Rust: as C.
- Java: refuses the fit, so a grid gives with a tolerance what it gives without, but for the rounding of the fits to its finite sections (`LinearApprox`; `OverflowStepsCTest`).

### PermMap with a null forward permutation and more outputs than inputs

- C: since `e7cb7d95`, `PERMVAL` gives the number of inputs for the surplus outputs, which is neither an input nor a constant, so they are bad, constants or not; before, it gave -1, the first constant.
- Rust: gives them AST__BAD.
- Java: as C.

### `astRate` at a position near zero

- C: since `7de5007a`, `Rate` (`mapping.c`) starts its search for a step at `DBL_MIN` when the fraction of the position it starts from is smaller, as it is for a position below about 1e-301; before, the step was zero, multiplying it by ten never changed it, and the search never ended (a FITS header with a spectral axis and a RESTFRQ of 1e-320 was enough).
- Rust: as C since `93c9a101` (`rate_near_zero_terminates`).
- Java: as C (`Rate`, `Double.MIN_NORMAL`; `NumericRateTest.rateNearZeroTerminates`, and the RESTFRQ case of `FitsCorruptInputTest.fitsSurvives`).

### A merge list whose Mappings do not fit together

- C: since `e6141f23` (with `1bb7a75d`, `ce8a892c` and `45e598ba`), `astMapMerge` (`mapping.c`) counts the inputs and outputs of the list it is given (`ListAxes`, with each Mapping's Invert value in the list) and refuses a list in series whose Mappings do not feed one another with AST__INNCO ("astMapMerge(<class>): The Mappings to be merged in series do not fit together; ..."), before any class's merger sees it; after a merger it reports AST__INTER, naming the class, if the list it returns has other numbers of inputs or outputs or, in series, no longer fits.
  Before, each class's merger read and wrote arrays sized for a list that fits, whatever it was given.
- Rust: as C since `f6ec7f0f`.
- Java: as C (`Simplifier.dispatchMapMerge`; `SimplifierTest.aSeriesListThatDoesNotFitIsRefused`, `aMergerThatChangesTheShapeIsAnInternalError`); the guards against such a list that the MatrixMap, WinMap, PermMap and CmpMap merges had are gone, since no such list reaches them.

### Cancelling TDBTOTCB with TCBTOTDB in a TimeMap

- C: since `8cad1a4f`, `MapMerge` (`timemap.c`) compares the one argument the user supplies; before, it compared three, of which TDBTOTCB and TCBTOTDB store two, so the third comparison read an element its rows did not set.
- Rust: not compared.
- Java: as C.

### Cancelling a PolyMap with its inverse

- C: since `78c0f559`, when `MapMerge` (`polymap.c`) cancels a nominated PolyMap with its inverse it sets the PolyMap's Invert attribute back to the value it had before annulling its pointer, as it does for the neighbour; before, the PolyMap was left with the value the list applied it with (probe `src/test/resources/probes/polymap_cancel_probe.c`, case `inverted_series`, now `after p 0 set 1 q 1 set 1`).
  It sets them back with `astSetInvert`, so an attribute that was unset is left set.
- Rust: not compared.
- Java: as C for the simplified Mapping and the values, but Java sets back both PolyMaps' Invert attributes as they were, set or unset, so neither attribute is left set where it was unset (`PolyMapTest.simplifyingLeavesThePolymapsAsTheyWere`); the two differ only in what `test("Invert")` gives afterwards.

### Cancelling WcsMaps whose projection parameters differ

- C: since `ca623e22`, `CanMerge` (`wcsmap.c`) compares every parameter that either WcsMap holds, one that is not set having its default value, and ignores those of the longitude axis except in a TPN projection, since they have no effect on the WcsMap.
  Between `f0230815` and then it required the two to hold the same number of parameters on each axis, so a projection did not cancel with its inverse if only one of them came from a header with LONPOLE; before `f0230815` it compared the first WcsMap's count with itself, so an AZP WcsMap with no parameters followed by the inverse of one with `PV2_1 = 0.5` simplified to a UnitMap.
- Rust: as C since `968ab3b4`.
- Java: as C (`WcsMapMerge.canMerge`; `MapMergeCTest`, `AlignTest`, `WcsMapTest.aWcsMapDoesNotCancelWithAnInverseHavingParametersItLacks`, `aClearedParameterDoesNotStopWcsMapsCancelling`).

### Swapping a PermMap past a WcsMap

- C: since `f0230815`, `WcsPerm` (`wcsmap.c`) applies a PermMap it keeps with the Invert value the list applied it with; before, it gave it its own Invert attribute, so the inverse of a series CmpMap of a PermMap from 2 to 3 axes and `WcsMap(3, TAN, 1, 2)` simplified to a Mapping of 2 inputs and 3 outputs where the CmpMap has 3 and 2.
- Rust: not compared.
- Java: as C (`WcsMapTest.aPermMapSwappedPastAWcsMapKeepsTheListsInvert`).

### Swapping a parallel CmpMap with a PermMap whose blocks are constant

- C: since `f8c7723e`, `MapMerge` (`cmpmap.c`) swaps a parallel CmpMap with the PermMap before it only when the PermMap has as many inputs and outputs as the CmpMap has inputs, not both of its blocks are constant, and the inverse gives each input that would otherwise feed a constant block a constant or bad value; it reads the components' numbers of axes with the Invert values the CmpMap applies them with, reversed if the list applies the CmpMap inverted.
  Before, a PermMap whose blocks were both constant was swapped, writing past the constants array, leaving permutation entries uninitialised and changing the inverse transformation, and an input copied from an output was an internal error.
- Rust: as C since `6d57f0f7`.
- Java: as C (`MapMergeCTest`, the cases of C's `test_permmap_parallel`; `SimplifierTest.aPermMapOfConstantsKeepsItsInverseBesideTwoWcsMaps`).

### Simplifying a PermMap with no forward permutation and constants

- C: since `e7cb7d95`, `MapMerge` (`permmap.c`) reads each Mapping's null permutation with the number of coordinates its values refer to in the direction the run applies it, and an output with no input is bad, so a series CmpMap of `PermMap(nin = 1, inperm = [-1], nout = 2, outperm = NULL, constant = [9])` and a PermMap swapping two axes maps 5 to (bad, 5) before and after simplification; before, it read with the number of outputs whatever the direction, and the CmpMap mapped 5 to (9, 5) before simplification and (bad, 5) after.
- Rust: merges PermMaps pair by pair, not through C's `MapMerge`; not compared.
- Java: as C (`MapMergeCTest`, the cases of C's `test_permmap`).

### Simplifying a PermMap whose stored permutation is null

- C: since `e7cb7d95`, `MapMerge` (`permmap.c`) compares a new permutation with the one the PermMap holds only if it holds one; before, it dereferenced a null array, so simplifying `PermMap(nin = 2, inperm = NULL, nout = 1, outperm = [-1], constant = [9])` crashed.
- Rust: merges PermMaps pair by pair, not through C's `MapMerge`; not compared.
- Java: as C.

### Simplifying an inverted PermMap with more inputs than outputs

- C: since `e7cb7d95`, `NullPerm` (`permmap.c`) checks each permutation over the length it was stored with, whatever the Invert attribute; before, it used the numbers of inputs and outputs the PermMap reports, so for an inverted PermMap with more inputs than outputs it read past the end of `outperm`.
- Rust: merges PermMaps pair by pair, not through C's `MapMerge`; not compared.
- Java: as C.

### MatrixMap rotation and multiplication

- C: `astMtrRot` and `astMtrMult` rotate the inverse matrix alongside the forward one and re-compress (`ExpandMatrix`, `SMtrMult`).
- Rust: rebuilds the inverse, which can differ in the last bits of the inverse coefficients.
- Java: as C.

### A unit or non-square diagonal MatrixMap beside a WinMap

- C: since `b9cf680b`, a WinMap merges with a neighbouring MatrixMap only if it is unit or diagonal, square, and the matrix it applies in the list has no bad element (`IsSquareDiagonal`, `winmap.c`), and `WinDiagMat` takes a unit matrix as a diagonal of ones, so the merged WinMap has the axes of both Mappings in parallel and the WinMap's direction in series; a MatrixMap merges with a WinMap only if it is diagonal and square (`matrixmap.c` `MapMerge`).
  Before, `WinDiagMat` returned the WinMap itself for a unit MatrixMap and treated a non-square diagonal MatrixMap as square, changing the Mapping's numbers of axes or its transformation.
- Rust: as C since `bedbbe25`.
- Java: as C (`MapMergeCTest`, the cases of C's `test_winmap`).

### MatrixMap merges and swaps that need an undefined matrix

- C: since `b9cf680b`, `MapMerge` (`matrixmap.c`) merges a MatrixMap with a neighbour only if the matrix it applies in the list, and a neighbouring MatrixMap's, is defined and has no bad element (`astMtrUsable`), and only if the product has no element that is not finite (`astMtrProduct`); the swaps `MatWin` and `WinMat` report whether they can be made, which needs the WinMap's terms finite and, with the MatrixMap first, a square matrix with an inverse, and, with the WinMap first, a zero shift and a non-zero scale on each axis a MatrixMap with an inverse discards.
  Before, such a merge or swap reported `AST__MTRML` or `AST__MTRMT`, so a Mapping holding the inverse of a singular matrix could not be simplified, and a swap could change the inverse transformation.
- Rust: as C since `bedbbe25`.
- Java: as C (`MapMergeCTest`, the cases of C's `test_matrixmap` and `test_winmap`; `SimplifyTrnndOracleTest`).

### Simplifying a full MatrixMap whose off-diagonal elements are zero

- C: since `b9cf680b`, `MapMerge` (`matrixmap.c`) replaces a full MatrixMap whose off-diagonal elements are all zero, and whose diagonal elements are not all bad, with a diagonal MatrixMap of its forward diagonal applied in the direction the list applied the full one; before, it applied the replacement forward, so a MatrixMap read with `Invert = 1` and diagonal 2 and 4 mapped (1, 1) to (0.5, 0.25) before simplification and to (2, 4) after.
- Rust: as C.
- Java: as C (`MapMergeCTest`, "inverted full MatrixMap that is diagonal").

### Two infinite or NaN values compared with `astEQUAL`

- C: since `2d9d4449`, `astEQUAL` finds two identical values, or two NaNs, equal before its tolerance test, which never finds an infinite or NaN value equal to anything, itself included; before, a Mapping holding one was not equal to itself, and a ShiftMap with an infinite shift was simplified for ever, since ShiftMap's merge stops when a step leaves the ShiftMap equal to what it was.
- Rust: as C since `93c9a101`.
- Java: as C (`MappingHelpers.astEquals`; `EqualTest.nanAndInfiniteParametersCompareEqual`).

### Simplifying an inverted WinMap with a subnormal scale

- C: an inverted WinMap of scale 1e-320 has an inverse scale too large to represent; followed by a ZoomMap it merges into a WinMap of infinite scale and NaN shift (`WinTerms` gives 1/1e-320 and -0 times that, and `WinZoom`, `winmap.c`, tests only for `AST__BAD`).
  Since `7530e827` the WinMap stays a WinMap, which gives NaN in both directions, where the inverse of the original does not: the last step of WinMap's `MapMerge` compares the scale with one by `astEQUALREL`, which finds an infinite value equal to no finite one.
  Before, it compared by `astEQUAL`, whose tolerance an infinite operand made infinite, and turned the WinMap into a ShiftMap of NaN.
- Rust: departed from C (`compose_linear_terms`, `mappings/winmap.rs`; its quirks entry "Simplifying an inverted WinMap with a subnormal scale gives a WinMap of NaN and infinity"): until `3f26dc94` a term that was not finite was bad, so the merged WinMap held bad terms; since then as Java.
- Java: as C in the simplification: the series merges of a WinMap with a WinMap, ZoomMap, ShiftMap or diagonal MatrixMap make an axis bad only for a bad term, so the result is C's WinMap of NaN shift and infinite scale (`WinMapMerge.badTerm`; `WinMapTest.anInvertedWinMapWithASubnormalScaleKeepsCsTerms`).
  The result gives bad values where C's gives NaN, as no Java transformation gives a NaN ("Infinite input coordinates").

### Terms that carry the units of an axis

- C: since `2c2d387a`, `7530e827` and `39f2484b`, the terms of a WinMap, the shifts of a ShiftMap, the factor of a ZoomMap and the elements of a MatrixMap are compared by `astEQUALREL` (`object.h`), `astEQUAL`'s relative tolerance of 1e5 times `DBL_EPSILON` without its absolute floor of 1e-12: in `Equal` of the four classes, in `WinWin`'s test for two WinMaps that cancel, in WinMap's test for a ShiftMap and in MatrixMap's test for a ZoomMap; WinMap's test for a diagonal MatrixMap takes only an exact zero as no shift.
  MatrixMap's `Equal` compares the matrices by `SameMatrix`, which also finds two elements equal if they differ by no more than 1e-12 times the largest absolute value in the same row of either matrix, or in the same column if that is smaller.
  Before, terms below 1e-12 were all equal to each other and to zero: a WinMap with a shift of 1.5e-14 m simplified to a MatrixMap without it, and a FITS energy axis in joules lost its CRVAL (`wcsconv/inputs/ener-vel.head`).
- Rust: as C since `9bd6c5b7` (`ast_equal_rel`, `mappings/helpers/mod.rs`).
- Java: as C (`MappingHelpers.astEqualRel`, `MatrixMap.sameMatrix`; `WinMapCTest`, the checks of `testwinmap.c`; `MappingHelpersTest`; `EqualTest.zoommapsCompareTheirStoredFactorsAsC`).

### A shift that is zero but for rounding

- C: since `d5bcea0b`, a shift that is zero but for rounding is set to zero where it is formed, if it is no larger than the sum of the absolute values that went into it times `DBL_EPSILON`: when a WinMap is merged in series with its neighbours (`MergeSeries`, `winmap.c`, which merges a run of WinMaps and ShiftMaps in one call so that every value added is counted), when a shift is moved past a full MatrixMap (`astMtrTranShift`, `matrixmap.c`, from `MatWin` and `WinMat`), and when a WinMap's terms are found from the corners of two windows (`astInitWinMap`).
  It replaces `WinWin`'s test against the geometric mean of the two shifts and the `astEQUAL` test of a shift against zero before a WinMap becomes a ShiftMap, so the dump of a simplified Mapping no longer depends on whether the compiler contracted a multiply and an add.
- Rust: as C since `9bd6c5b7` (`merge_series`, `winmap_merge.rs`; `mtr_tran_shift`, `matrix.rs`; `from_corners`, `winmap.rs`).
- Java: as C (`WinMapMerge.mergeSeries`, `MatrixMap.mtrTranShift`, the corner constructor of `WinMap`; `WinMapCTest`).

### Comparing two MatrixMaps changes them

- **C quirk**: `Equal` (`matrixmap.c`) stores both MatrixMaps in full form for the comparison and then compresses them (`CompressMatrix`), which sets to zero each off-diagonal element no larger than sqrt(DBL_EPSILON) times the largest in its row and in its column, and stores a matrix that is then diagonal in diagonal form.
  A MatrixMap that was never compressed, such as one read from a dump, can therefore be changed by being compared, and with it what the merge in the entry above does with it; the recursion guard of `Simplify` (`cmpmap.c`) compares the components of CmpMaps, which may share such a MatrixMap with the Mapping being simplified.
- Rust: `equal` (`mappings/matrix.rs`) compares without changing either MatrixMap.
- Java: as C.

### Array arguments longer than needed

- C and jniast: accept them and use the leading elements (WinMap corners, MatrixMap matrices, PermMap permutations).
- Rust: rejects them.
- Java: as C.

### Array arguments shorter than needed

- C: cannot check the length of an array it is given, and reads past the end of one that is too short.
- jniast: checks the length of each array before calling C (`jniastCheckArrayLength`) and throws `IllegalArgumentException` for one that is too short.
- Rust: has no jniast layer; its functions take slices, and report a short one with an `AstError` where they check it ("Argument-length errors from the transform functions").
- Java: an `AstException` with C's status for the check C makes on the same argument where it has one: AST__DIMIN for a short array of points, corners, bounds or a mask's dimensions (`Circle`, `Interval`, `PointList`, `WinMap`, `MatrixMap`, `mapSplit`, `tranGrid`, `mapBox`), AST__NCPIN for `rate`'s position and `linearApprox`'s bounds, AST__BADNI and AST__BADNO for a PermMap's permutations, and C's AST__NGDIN for a mask whose dimensions are wrong before the length of its bound arrays is checked (the phase 1 rulings, `docs/reports/2026-11-13-phase1-rulings.md`; `JniastRegionTest`, whose Javadoc names the four jniast tests that expect `IllegalArgumentException`).
  jniast's own `AstTest.testMapping` and `RegionTest.testCircle`, `testInterval`, `testPointList` and `testMask` therefore fail against this library, and `tools/starjava-check.sh` lists them as expected failures; no code in SPLAT or astgui catches the `IllegalArgumentException`.
  Resampling and rebinning are the same, with Rust's messages ("Array lengths in resampling", "Array lengths in rebinning").

### A Circle with an unknown form, and a null element of a PointList's points

- C: `astCircle` accepts a form of 0 or 1 and raises AST__BADIN for any other; `astPointList` takes a plain array of arrays, which cannot hold a null element.
- jniast: its native `Circle` constructor checks the form first and throws `IllegalArgumentException` ("Unknown form 2"); its native `PointList` constructor throws `IllegalArgumentException` ("Element 1 of points array is null") for a null element of the array of arrays.
- Rust: has no jniast layer; a Circle is built from a centre with `edge_point` or `radius`, so there is no form number, and a PointList takes `Vec<Vec<f64>>`, which cannot hold a null.
- Java: a Circle with a form other than 0 or 1 is an `AstException` with C's AST__BADIN, the status of the check C makes; a null element of `points` is a `NullPointerException` naming the element (`Objects.requireNonNull(points[i], "points[i]")`), as for any other null argument of Java's API, where jniast makes it an `IllegalArgumentException`.
  jniast's own `RegionTest.testCircle` (the form 2 case) and `testPointList` (the null element) therefore fail against this library at these statements, as they do at the short arrays of the entry above; they are in the same expected failures of `tools/starjava-check.sh` and are adapted in starjava's `ast` package (`JniastRegionTest`'s Javadoc names both).

### A WinMap with no axes

- C: can be created, and raises AST__BADWM when it transforms.
- Rust: refuses it at construction.
- Java: as C.

### A CmpMap, TranMap or RateMap dump with a missing or non-Mapping component

- C: at `3d3f255f` left a NULL component.
  Since `d5fee31d` each component must be there and be a Mapping, AST__LDERR otherwise (`astCheckLoadedMap`, mapping.c), and the numbers of inputs and outputs must be those the components imply: a CmpMap's in series or in parallel, with the outputs of the first in series matching the inputs of the second; a TranMap's the same for both components; a RateMap's those of its Mapping and one output, with axis indices that select an input and an output of it.
  A SwitchMap's route and selector Mappings are checked in the same way.
- Rust: as C.
- Java: as C (`CmpMap`, `TranMap`, `RateMap`, `SwitchMap` loaders; `LoaderHardeningTest`).

### `astMapBox` when no good point is found

- C: `SpecialBounds` returns `slbnd == BAD || subnd == BAD`, so the bounds are refined and AST__MBBNF is raised.
- Rust: inverts that test, returning bad bounds with no error.
- Java: as C.

### `GlobalBounds` carries the bad flag between searches

- C: the `bad` flag set in the minimum search carries into the maximum search.
- Rust: resets it.
- Java: as C.

### CmpMap `MapSplit`

- C: `MapSplit0` over `astMapList`, then `MapSplit1`/`MapSplit2` applied to every component, with each component temporarily given its recorded Invert (left set afterwards).
  `MapSplit2` searches every arrangement of every subset of a component's outputs for one its inverse splits back to the inputs wanted; since `3438acbc`, for a MatrixMap or a WcsMap it tries only the one subset that can work (`astMtrSplitInputs` for a MatrixMap), in the arrangement the search reaches first, so the result is the search's, and a split of one of two coupled axes of many no longer takes time growing faster than the factorial of the number of axes.
- Rust: as C since `ad32c048`.
- Java: as C (`CmpMap.mapSplit2`, `MatrixMap.mtrSplitInputs`; `CorruptInputTest.twoCoupledAxesOfManySplitOffTogetherOnly`).

### WcsMap `MapSplit`

- C: builds a fresh WcsMap and copies the projection parameters and Invert, so LonCheck, FITSProj and TPNTan are not copied.
- Rust: copies the whole WcsMap.
- Java: as C.

### Clearing `ProjP(m)` on a WcsMap

- **C quirk**: `ClearAttrib` tests for "prpjp" instead of "projp" (`wcsmap.c:1228`), so clearing ProjP raises AST__BADAT.
- Rust: clears it.
- Java: as C.

### WcsMap with unusable projection parameters

- C: since `a87d1700`, each wcslib set-up routine (`azpset`, `szpset`, `zpnset`, `airset`, `cypset`, `ceaset`, `copset`, `coeset`, `codset`, `cooset` in `wcslib/proj.c`) records itself as done only after the parameters pass, so every transformation reports the error; and wcsmap.c `LongRange` compares the two positions of its cyclic test only when both project.
  Before, the error was reported only on the first transformation.
- Rust: reports it on every transformation, and `long_range` follows C.
- Java: as C (`Prj` runs the set-up once and keeps its status; `WcsMap.lonRange`).

### PolyMap with all-zero coefficients

- C: the per-output coefficient arrays exist, so the transformation is defined and the IterInverse default follows from it; the iterative inverse of such a PolyMap gives bad positions, as for any singular Jacobian.
  Between `c0603536` and `d518d89d` it wrote through a null pointer in `GetJacobian`, and before that it reported `AST__TRNND`.
- Rust: treats all-zero coefficients as undefined.
- Java: as C (`PolyMapTest.aForwardTransformationWithNoTermsHasABadInverse`).

### An iterative inverse for a PolyMap with no forward coefficients

- C: since `857f4a99`, IterInverse defaults to off for a PolyMap created without forward coefficients, and setting it, through the attribute or the constructor's options, is AST__ATTIN, "astSetIterInverse(PolyMap): Cannot use an iterative inverse because the PolyMap was created without a forward transformation."; the message for unequal numbers of inputs and outputs gains a space after the colon.
  Before, such a PolyMap offered an iterative inverse, which read the missing coefficient arrays.
  From `857f4a99` to `8dd310dd` a dump recording `IterInv = 1` without forward coefficients was refused with the same error; since `8dd310dd` `astLoadPolyMap` loads it with IterInverse unset, so that dumps written by earlier versions still load.
- Rust: as C since `610af2cd`, and loads such a dump with IterInverse unset since `4e8c1829`.
- Java: as C (`PolyMap.getIterInverse`, `PolyMap.setIterInverse`, the loader; `PolyMapInvCTest`, `PolyMapTest.cIterInverseSetAndDumped80348041`).

### PolyMap iteration controls

- C: since `4aae11f8` `SetTolInverse` refuses a value that is not positive and finite, "astSetTolInverse(PolyMap): Invalid value 0 supplied for TolInverse (must be positive and finite).", and `SetNiterInverse` a negative value, "astSetNiterInverse(PolyMap): Invalid value -1 supplied for NiterInverse (must be zero or positive).", both AST__ATTIN and leaving the value as it was; before, any value was accepted.
  Since `03c48a51` `astLoadPolyMap` loads a dump recording such a `TolInv` or `NiterInv` with the attribute unset.
- Rust: as C since `4e8c1829`; its `set_niter_inverse` takes an unsigned count, so a negative value cannot be given.
- Java: as C (`PolyMap.setTolInverse`, `PolyMap.setNiterInverse`, the loader; `PolyMapTest.cIterationControlsAreValidated80428048`, `PolyMapInvCTest.unusableIterationControlsInADumpLoadUnset`).

### A PolyMap Jacobian column with no terms

- C: since `c0603536` `GetJacobian` describes a derivative with no terms by a single zero coefficient, so the iterative inverse of a PolyMap whose outputs all ignore one input gives bad positions; before, the column's PolyMap had no forward transformation and the inverse reported `AST__TRNND`.
- Rust: as C since `4e8c1829`.
- Java: as C (`PolyMap.getJacobian`; `PolyMapTest.cSingularJacobianEverywhereIsBad80498051`, the `neg_polymap_unused_input` simplification fixture).

### Fitting a PolyMap or ChebyMap with `astPolyTran`

- C: since `36a41126` and `7f589a2c` `ReplaceTransformation` samples the caller's PolyMap at every polynomial order, not the copy being refitted, whose normalisation a ChebyMap's set-up for each order changes.
  Since `383732af` ChebyMap's `PolyTran` sizes the bounding box it passes on by the number of axes, so a ChebyMap of three or more axes is refused with AST__BADNI with or without a box, and since `f0ca6396` it puts a descending box rebuilt from the ChebyMap's own bounds into ascending order, where PolyMap's fit refused it with AST__NODEF.
  Since `38114d58` the box it rebuilds is the interval of each axis that the forward evaluator accepts (`AxisBounds`), nudged inside [-1, 1] after rounding, and an axis with no such interval is AST__NOBOX, "The forward (or inverse) transformation has no usable bounding box on axis k."; a bound the caller gives replaces the rebuilt one.
- Rust: as C since `4e8c1829`.
- Java: as C (`PolyTran.replaceTransformation`, `ChebyMap.polyTran`, `ChebyMap.axisBounds`; `ChebyMapTest.cPolyTranTests30013004`, `ChebyMapTest.cDomainBoundsAreEvaluable620622`, `ChebyMapTest.cForwardRefitSamplesTheSuppliedTransformation790795`).

### Values that are not finite in a PolyMap

- C: `astTransform` replaces values that are not finite in its result with AST__BAD only when the environment variable `AST_REPLACE_NAN` is set (`mapping.c:24815`, `pointset.c:1896`); by default a NaN or an infinity a polynomial makes, including one inside `IterInverse`, is kept.
- C: since `e256cf92` `IterInverse` makes a position bad on every axis if its target, or an element of the Jacobian there, is bad on any; before, the bad value ran through the arithmetic as a number.
- Rust: as C since `0f7be038` for a bad value, but `mappings/polymap.rs` writes a NaN output of a polynomial as bad, and replaces each NaN in each set of values inside the iterative inverse with bad (`substitute_nan_to_bad_in_place`), so an infinite target is bad on every axis, where C gives NaN on every axis.
- Java: a NaN output is bad, as in Rust, but the iterative inverse carries a NaN on through its arithmetic as C does and makes it bad in the result, so an infinite target is bad on every axis (`PolyMapInverse`; `OverflowStepsCTest`, `PolyMapTest.polymapBulkNrInverseBadValues`, `MatrixInvTest`, and the C values of `poly_iter_inverse.json`).

### PolyMap `StoreArrays` caches

- C: `StoreArrays` discards the `lintrunc` and Jacobian caches when the arrays are stored again. **C bug**, fixed in `1ac4d2bf`: before, it kept them, so a fitted copy took its initial guess from the coefficients it had replaced.
- Rust: cleared them before the fix as well (`PolyMap::store_terms` at `c767069a`), so Rust and C now agree and no difference remains; the entry records the fixed C bug.
- Java: as C (`PolyMap.storeArrays`; `PolyMapTest.aRefitDiscardsTheLinearGuess`, `ChebyMapProbeTest.aRefittedCopyDropsTheCachedInverse`).

### PolyMap with no inputs or no outputs

- C: `astInitPolyMap` accepts nin = 0 or nout = 0.
- Rust: rejects them (`polymap_nin_zero_rejected`, `polymap_nout_zero_rejected`).
- Java: as C.

### PolyTran fitting

- C: fits with cminpack's `lmder` through `lmder1`, on a grid whose first axis varies slowest, scaling each pair of columns by one joint RMS, with C's initial guess and running unscaling factors, and forming the Jacobian only once (`init_jac`).
- Rust: uses the `levenberg_marquardt` crate, so fitted coefficients can differ from C's.
- Java: as C.

### SlaMap load errors

- C: AST__BADIN with C's messages; since `744ddab4` the conversion steps are read one at a time, so a missing one is reported before any memory is sized from the count.
- Rust: as C.
- Java: as C.

### SlaMap `J2000H` and `HJ2000` with a bad coordinate

- **C quirk**: `J2000H` has no bad-value check, so AST__BAD in gives a finite value out.
- Rust: makes the point bad.
- Java: as Rust.

### The frequency correction factor of a SpecMap's change of rest frame

- C: a 1-dimensional SpecMap works out the factor the first time it transforms points and keeps it in the conversion's last argument slot (`specmap.c` `FrameChange`), so a SpecMap written after it has transformed points carries a `Spec<n><x>` card for it, as the fixtures `simplify/cap_specmap_06.map` and `cap_winmap_01.map` do.
- Rust: keeps the factor in a separate cache (`fcorr`), which is not written.
- Java: as C.

### SpecMap values that are not finite

- C: each conversion that can make a value that is not finite tests for it and writes AST__BAD; ENTOFR, FRTOEN, WNTOFR, FRTOWN, BTTOVL and VLTOBT do not, so an overflow gives an infinity (`specmap.c` `SystemChange`).
  Since `0b2dbab2` the rate of the spectral axis is AST__BAD where it is not finite or the output is AST__BAD (`Rate`), but those six conversions have the same rate at any input, a NaN included.
- Rust: also replaces every value that is not finite with AST__BAD after the last conversion; the rate at a NaN is bad.
- Java: as C, except that a NaN is bad ("Infinite input coordinates"), and so is the rate there.

### SpecMap load errors

- C: a missing or unknown conversion is AST__BADIN with C's messages (`astLoadSpecMap`); since `744ddab4` the steps are read one at a time, as for an SlaMap and a TimeMap.
- Rust: as C.
- Java: as C.

### The SpecMap axis-count message

- **C quirk**: `astInitSpecMap` refuses a number of axes other than 1 or 3 with a message saying "it should be 1 or 2".
- Rust: gives its own message.
- Java: keeps C's message.

### The last value a LutMap transformed

- **C quirk**: `Transform` (`lutmap.c`) keeps the last input and output of each direction in the LutMap, and gives the kept output for the same input in a later call, even after LutInterp has changed; a copy keeps them too, and only the constructor and the loader reset them (probe `src/test/resources/probes/lutmap_probe.c`, cases `cache` and `cache_copy`).
- Rust: keeps nothing, so each transformation uses the current LutInterp (`lutmap_interp_change_applies_to_a_repeated_value`).
- Java: as C.

### A LutMap index that is NaN

- C: an infinite input to a LutMap whose start is infinite, or whose increment is infinite, gives an index that is NaN, which `Transform` (`lutmap.c`) takes to lie past the end of the table: bad for nearest-neighbour interpolation, and NaN for linear interpolation.
- Rust: converts the NaN index with `as i64`, which gives 0, so nearest-neighbour interpolation gives the first entry of the table (`mappings/lutmap.rs`).
- Java: bad for both, as C but for its NaN (`LutMap.forwardInto`).

### Cancelling a LutMap with its inverse

- **C quirk**: `MapMerge` (`lutmap.c`) compares the nominated LutMap, with its own Invert attribute, with the inverse of its neighbour applied as the list says; it does not use the Invert value the list gives the nominated LutMap.
  In an inverted series CmpMap a LutMap followed by an inverted copy of itself is kept, and a LutMap followed by a copy of itself is replaced by a UnitMap, which changes the transformation (probe cases `inverted_cmp_lut_lutinv` and `inverted_cmp_lut_lut`).
- Rust: applies the list's Invert value to both LutMaps before comparing them.
- Java: as C.

### A linear LutMap whose first and last entries are equal

- C: `MapMerge` (`lutmap.c`) tries the cancellation with a neighbouring LutMap only for a table `GetLinear` finds not linear, so a constant table, or one linear within LutEpsilon whose ends are equal, is neither replaced by a WinMap nor cancelled (probe cases `flat_linear_lutinv` and `constant_lutinv`).
- Rust: `linear_equivalent` gives nothing for such a table, and the cancellation is then tried.
- Java: as C.

### The number of entries of a loaded LutMap

- C: `astLoadLutMap` takes 2 entries when the dump has no `Nlut` item.
  Since `cda35a7b` it refuses fewer than two entries (AST__LUTIN) and an increment of zero (AST__LUTII), as the constructor does, and a table with fewer than two good entries has no inverse whatever the dump says.
- Rust: as C.
- Java: as C.

### A CmpMap comparison changes a shared component's Invert attribute

- **C bug** (`docs/c-library-bugs.md`, "Comparing two CmpMaps that share a component gives a wrong answer and changes the component"): `Equal` (`cmpmap.c`), without its expanded lists, saves the Invert attribute of the two components it compares, sets each to the value its list gives, compares, and restores them in the same order.
  When the two components are the same object, the value it saves for the second is the one it has just set for the first, so the object is left with the first (`this`) list's value instead of its own.
  `Simplify` (`cmpmap.c`) compares CmpMaps this way, so simplifying `simplify/brad.map` changes the Invert attribute of its WcsMap, which the simplified CmpMap shares, from 1 to 0 (traced in the pinned library), and `brad.simp` records 0.
  A CmpMap applies each component with the Invert value it recorded when made (`cmpmap.c` `Transform`), so neither the original Mapping nor the simplified one transforms differently: brad.map and brad.simp give the same values in C and in Java.
  The change is seen by anything that uses the WcsMap on its own afterwards, and in dumps.
- Rust: compares owned copies, so nothing changes.
- Java: as C, and the recursion guard of the simplification compares Mappings with `astEqual` as C's does: simplifying `brad.map` gives `brad.simp` and leaves the Mapping read with the WcsMap not inverted (probe `src/test/resources/probes/simplify_input_probe.c`).
  The `brad` row of `simplify/cases.txt` matches C; its gate compares the input's dump after simplification with the one the probe records.
  Java restores each component's Invert attribute as it was, set or unset, where C's `astSetInvert` leaves it set, so for two different objects the two differ only in what `test("Invert")` gives afterwards; for one object shared by both lists Java, like C, leaves it set to the first list's value, and, like C, compares it equal to itself whatever the two lists' values (`astEqual` of one object).

### The status of a MathMap with no outputs

- **C quirk**: `astInitMathMap` reports a bad number of outputs with AST__BADNO and then its second line, "This number should be one or more.", with AST__BADNI, which replaces the status, so a caller sees AST__BADNI (probe `src/test/resources/probes/mathmap_probe.c`, case `count_errors`).
- Rust: reports AST__BADNO, deliberately not mirroring C (its quirks file, "`astInitMathMap` reports AST__BADNI for a bad output count").
- Java: as Rust, AST__BADNO with C's two messages (`MathMap`; `MathMapTest.countErrorsGiveCsMessages`, `MappingCorruptInputTest.mathMapConstructorCounts`).

### The messages of a MathMap's errors

- C: each error names the method and class, quotes the expression up to the character where reading stopped, and adds a line naming the transformation function, as "Error in forward transformation function 3." (probe cases `expression_errors` and `function_errors`).
- Rust: has its own messages, with the same statuses.
- Java: as C.

### The MathMap constant `<dig>`

- C: loads `AST__DBL_DIG`, which is 17 (probe case `evaluate`).
- Rust: loads 15, `DBL_DIG`.
- Java: as C.

### Maths library errors in a MathMap

- C: traps the errors of `exp`, `cosh`, `sinh`, `tan`, `pow` and `ldexp` (in `<<` and `>>`) through `errno`, giving a bad value for an overflow and for an argument outside the domain (a negative number to a fractional power); `csch` and `sech` are then 0.
  The macOS maths library sets no `errno`, so C built there gives the infinity instead, and a later operator acts on it: `!x**2` at 1e300 is 0 there (probe case `evaluate`).
- Rust: gives a bad value for a result that is not finite from finite arguments, as C with a library that sets `errno` (glibc).
- Java: as Rust.

### The second value of a Gaussian pair

- **C quirk**: `Gauss` (mathmap.c) keeps the second value of each pair it makes, and the flag saying it has one, in static variables shared by every MathMap, so the next `gauss` of any MathMap whose generator is active takes it.
  A MathMap and its copy therefore give different Gaussian sequences, and two MathMaps used in turn take each other's values (probe cases `random_copies` and `gauss_two_mathmaps`); two threads using MathMaps at once race on it.
- Rust: keeps the value in each MathMap's random-number context.
- Java: as Rust, so a copy gives its original's sequence and a MathMap's sequence does not depend on other MathMaps; with one MathMap, or MathMaps whose generators are not yet active, the values are C's.

### A MathMap Seed below 1

- **C quirk**: `Rand` makes a seed below 1 positive by adding `LONG_MAX`, which on a 64-bit `long` leaves the generators outside their ranges, so `rand(0,1)` gives values far outside 0 to 1 for several calls (Seed -7 gives -308527335.2 first; probe case `random_seeds`).
- Rust: the same.
- Java: as C.

### A MathMap dump with fewer functions than its outputs or inputs

- C: at `3d3f255f` `astLoadMathMap` compiled with the counts `Nfwd` and `Ninv` it read (defaults the numbers of outputs and inputs), and a smaller count read before the start of the function arrays.
  Since `aa915bed` a count smaller than the number of outputs or inputs is AST__LDERR ("Too few forward transformation functions (n) read for a MathMap - at least m are needed."), and the functions are read one at a time, a missing one being AST__LDERR too.
- Rust: as C.
- Java: as C.

### The precedence of unary operators and `**` in a MathMap

- **C quirk**: the `astMathMap` prologue, and jniast's MathMap Javadoc taken from it, list the unary operators `+ - ! .not.` above `**`, which says that `-x**2` is `(-x)**2`; `EvaluationSort` (mathmap.c) binds `**` tighter, so `-x**2` is `-(x**2)` and `x**-2` is `x**(-2)` (probe `src/test/resources/probes/mathmap_probe.c`, case `evaluate`).
  The difference is in the documentation only.
- Rust: the parser follows the code, and its documentation lists `**` above the unary operators.
- Java: as Rust; MathMap's Javadoc lists `**` above the unary operators, as the code binds them.

### A MathMap expression nested deeply

- C: `EvaluationSort` (mathmap.c) sorts an expression's symbols with a stack of its own and does not recurse, so it compiles an expression nested to any depth.
- Rust: its parser recurses, and refuses an expression nested more than `MAX_EXPRESSION_NESTING` (100) deep, counting parentheses, function arguments, unary operators and the operands of binary operators that bind more tightly than the one before them, such as the right operands of `**`: AST__MIOPA, "astInitMathMap(MathMap): The expression is nested more than 100 deep." (`7d6c843a`).
  A port-only limit: C has none.
- Java: as Rust (`MathMapParser.MAX_EXPRESSION_NESTING`), although its parser, like C's, does not recurse: the nesting Rust counts is the number of symbols other than commas on C's sort stack when a symbol that starts an operand is pushed (`NestingLimitsTest`, for parentheses, `**`, unary minus and nested calls of `sin` and `max`).

### Comparing two MathMaps

- C: `Equal` (mathmap.c) compares the compiled functions of the effective forward and inverse directions: the numbers of functions and of opcodes, each opcode, and the constant each opcode that loads one consumes, to within `astEQUAL`.
  Since `f584a552` it compares every opcode; before, its loop started at element 0, which holds the number of opcodes, and stopped before the last, so `y=x+1` equalled `y=x-1`, and for a function of one operation that loads no constant, such as `y=<pi>`, it read a list of constants that does not exist (probe `src/test/resources/probes/mathmap_simplify_probe.c`, case `equal`).
- Rust: as C since `0ae99bc7`.
- Java: as C (`MapMergeCTest`, the cases of C's `test_mathmap`; `MathMapTest.equalityComparesCompiledOperations`).

### Simplifying a CmpMap clears AlSimp on the components it shares

- C: `Simplify` (cmpmap.c) clears the flag that lets a restricted simplification use a Mapping on each component it joins into a new CmpMap; those components are shared with the input, so the input's components lose the flag too (probe case `simplify_input_after`, from `simplify/cap_restricted_component_flags.map`).
- Rust: copies the components, so the input keeps the flag.
- Java: as C.

### A TranMap whose equal components were inverted when it was made

- **C quirk**: `MapMerge` (`tranmap.c`) replaces a TranMap whose first component, in series with the inverse of its second, simplifies to a UnitMap with a copy of the first component.
  The copy keeps the Invert value recorded when the TranMap was made, but the list entry it replaces stays applied forward, and the list's value is the one the result is given.
  A TranMap of two equal Mappings that were inverted when it was made therefore becomes the first Mapping not inverted, which transforms the other way (probe `src/test/resources/probes/tranmap_probe.c`, cases `simp_equal_inverted_mathmaps`, and `simp_equal_inverted_lutmaps` at 3).
  Two inverted ZoomMaps do not show it, because each simplifies on its own to a ZoomMap of the reciprocal factor first (case `simp_equal_inverted_components`).
- Rust: applies the copy inverted, so the transformation is kept.
- Java: as C.

### Comparing two TranMaps

- C: `Equal` (`tranmap.c`) sets each component to the Invert value its TranMap recorded and compares the components with `astEqual`, the `Equal` of their class.
- Rust: compares them with each class's `equal`.
- Java: as C.

### The directions of a loaded TranMap

- C: `astLoadTranMap` leaves TranForward and TranInverse to the Mapping part of the dump (`Fwd` and `Inv`, which a TranMap never writes, so both are defined).
- Rust: recomputes them from the components and the recorded Invert values.
- Java: as C.

### The series flag of a decomposed TranMap

- C: `Decompose` (`tranmap.c`) does not set the series flag, which its documentation gives as zero for a TranMap; the probe's `decompose` case gets back the value it set beforehand, and jniast's `decompose` passes an uninitialised one.
- Rust: its `Decomposition` has no series flag.
- Java: false.

### The split of a TranMap of all its inputs, permuted

- C: the base `MapSplit` (`mapping.c`) simplifies a PermMap and the TranMap in series; the TranMap's equal components make it a ZoomMap, which `astSimplify` records as simplified, so its dump has `IsSimp = 1` (oracle `map_split.json`, case `tranmap_full_permuted`).
- Rust: as C since `748110b7`.
- Java: as C.

### The orientation in which RateMaps compare their Mappings

- C: `Equal` (`ratemap.c`) sets each encapsulated Mapping to the Invert value its RateMap recorded when it was made and compares them with `astEqual`; `MapMerge` does the same before cancelling a RateMap with a neighbouring RateMap applied the other way.
  A RateMap whose Mapping was inverted after the RateMap was made therefore equals, and cancels with, one made from a Mapping that was not (probe `src/test/resources/probes/ratemap_probe.c`, cases `equal` (`mapping_inverted_after`) and `cancel_mapping_inverted_after`).
- Rust: compares the encapsulated Mappings in their current orientations.
- Java: as C.

### Cancelling a RateMap with its inverse

- **C quirk**: `MapMerge` (`ratemap.c`) replaces a RateMap and a neighbouring RateMap of the same indices and an equal Mapping, applied in series the other way, with two UnitMaps, so that a series CmpMap of the two, which defines neither direction (a RateMap defines only one direction, so the pair defines neither), simplifies to a UnitMap that defines both.
  For a Mapping of two inputs the RateMap followed by its inverse becomes a UnitMap of two axes, and the inverse followed by the RateMap a UnitMap of one (probe cases `cancel_two_inputs_upper` and `cancel_two_inputs_lower`).
- Rust: as C.
- Java: as C.

### A RateMap used in the direction it does not define

- C: at `3d3f255f` `Transform` (`ratemap.c`) went on after the parent method had reported AST__TRNND for the direction a RateMap does not define, which a SwitchMap asks of its routes without checking: an inverted RateMap read the first axis of an output PointSet that had not been made and crashed, and one not inverted replaced AST__TRNND with AST__INTER.
  Since `0f11fe09` it does nothing more after the parent method fails, so the caller sees AST__TRNND (`testcorruptinput.c` `test_mappings`).
- Rust: as C.
- Java: as C (`Mapping.validateTransformInto` refuses the direction before `RateMap.kernel` does any work; `MappingCorruptInputTest.aRateMapRouteReportsTheTransformationItDoesNotDefine`, `RateMapTest`).

### Comparing two ZoomMaps

- **C quirk**: `Equal` (`zoommap.c`) compares the factors as stored, which is zero once the Zoom attribute has been cleared, though the factor is then 1: a ZoomMap whose Zoom is cleared does not equal a ZoomMap of factor 1.
  For ZoomMaps with different Invert attributes it compares one factor with the reciprocal of the other, which for a cleared Zoom is infinite; since `39f2484b` it compares by `astEQUALREL`, which finds an infinite value equal to no finite value, where `astEQUAL` found it equal to any finite value that is not bad (probe `src/test/resources/probes/equal_probe.c`, case `zoommap_cleared_zoom`).
- Rust: compares the factors in use, and, for different Invert attributes, one with the reciprocal of the other.
- Java: as C.

### The attributes of a new GrismMap

- C: `astGrismMap` leaves all eight attributes unset, so a new GrismMap's dump writes each as a comment holding its default; each can be tested and cleared, and setting `AST__BAD` (`INT_MAX` for GrismM) leaves it unset (`grismmap.c`).
  The setters discard the records of simplification only when the value changes, and the loader re-applies each value read through them, so a dumped `IsSimp` card survives a read (probe `src/test/resources/probes/grismmap_probe.c`, case `dump_simplified`).
- Rust: `GrismMap::new` sets all eight attributes, and only `default_map` leaves them unset; there are no test or clear methods, the setters given the unset values acting as a clear.
  Its loader keeps the `IsSimp` card as C's does, though `docs/issues/c-library-quirks.md` ("The `IsSimp` card does not survive being read back") counts GrismMap among the classes whose loaders discard it.
- Java: as C; jniast's constructor makes a GrismMap with no attribute set.

### Comparing two GrismMaps, and when two cancel

- C: since `616364e2`, `Equal` and `CanMerge` (`grismmap.c`) both ask `SameGrism`, which compares the attribute values in use, defaults for those unset, and the constants derived from them, by `astEQUALREL` (GrismM exactly), so a GrismMap with no attribute set equals one with each attribute set to its default (probe `src/test/resources/probes/grismmap_probe.c`, case `equal`, `default_vs_set_to_defaults`).
  `CanMerge` replaces a GrismMap and a GrismMap applied in the opposite direction by a UnitMap only when the two describe the same grism (`eb463414`) and the first gives values: its constants are defined and it has dispersion (`616364e2`).
  Before, `Equal` compared the attributes as stored, `AST__BAD` (or `INT_MAX` for GrismM) when unset, and `CanMerge` compared the attributes by `astEQUAL`, whose absolute floor of 1e-12 finds two wavelengths in metres equal, and required GrismM to differ, so a GrismMap followed by its own inverse was not simplified, and one followed by the inverse of a GrismMap of another order was replaced by a UnitMap.
- Rust: as C since `9bd6c5b7` (`GrismMap::same_grism`, `try_merge`).
- Java: as C (`GrismMap.sameGrism`; `GrismMapCTest`, the checks of `testgrismmap.c`).

### Merging a GrismMap with a ZoomMap whose own Invert attribute is set

- **C quirk**: `CanMerge` (`grismmap.c`) merges a GrismMap applied forward with a following ZoomMap, and a GrismMap applied inverted with a preceding one, scaling GrismG, GrismNRP and GrismWaveR by the ZoomMap's factor.
  It takes the factor as the Zoom attribute, or its reciprocal when the ZoomMap's own Invert attribute differs from (following) or equals (preceding) the Invert value the simplification applies it with, so the factor is the right one only while the ZoomMap's own Invert attribute is unset or zero.
  A GrismMap followed by a ZoomMap of factor 2 that was inverted before the two were combined therefore merges into a GrismMap for wavelengths scaled by 2 rather than by 1/2, and so does a ZoomMap inverted after the CmpMap was made, on either side: the simplified Mapping does not transform as the original (probe `src/test/resources/probes/grismmap_probe.c`, cases `inverted_zoom_after_forward`, `zoom_inverted_after_combining` and `zoom_inverted_after_combining_before`).
  A ZoomMap inverted before it is combined that precedes the GrismMap is merged correctly, because the ZoomMap's own merge, which comes first, replaces it with a ZoomMap that is not inverted (case `inverted_zoom_before_inverted`).
- Rust: `grism_zoom_merge_at` in `mappings/simplify.rs` holds every Mapping of the list with its Invert attribute unset and takes the factor from the list's Invert value alone, so it merges these pairs correctly.
- Java: as C.

### Comparing two PcdMaps

- **C quirk**: `Equal` (`pcdmap.c`) compares Disco and the two PcdCen values as stored, `AST__BAD` when unset, so a PcdMap whose centre is unset does not equal one whose centre is set to zero, though the two transform alike (probe `src/test/resources/probes/pcdmap_probe.c`, case `equal`, `zero_vs_unset` and `small_vs_unset_disco`).
- Rust: compares the values in use.
- Java: as C.

### When a PcdMap's coefficient is zero, and when two PcdMaps cancel

- C: `MapMerge` and `CanMerge` (`pcdmap.c`) compare with the file's own `EQUAL` macro, whose floor is `1e5 * DBL_MIN` (about `2e-303`), not with `astEQUAL`, whose floor is `1e-12`.
  So a PcdMap with a coefficient of `1e-13` is not replaced by a UnitMap (probe `src/test/resources/probes/pcdmap_probe.c`, case `small_disco`), though `astEqual` finds it equal to one with a coefficient of zero (case `equal`, `small_vs_zero_disco`), while one of `1e-310` is replaced (case `tiny_disco`); and PcdMaps applied in opposite directions whose centres differ by `1e-13` do not cancel (case `inverse_small_centre_offset`).
- Rust: `pcd_map_merge` (`mappings/simplify.rs`) and `PcdMap::try_merge` (`mappings/pcdmap.rs`) compare with `ast_equal`, which has `astEQUAL`'s floor, so they replace the PcdMap of coefficient `1e-13` with a UnitMap and cancel the pair whose centres differ by `1e-13`.
- Java: as C.

### A SwitchMap selector value beyond the range of `int`

- C: `GetRoute` and `Transform` (`switchmap.c`) exclude only `AST__BAD` and then take `(int) round( sel ) - 1` as the route index, so a selector value beyond the range of `int`, an infinity or a NaN makes the conversion undefined, and a conversion giving `INT_MIN` makes the `- 1` overflow, a second undefined step.
  C's documented contract is that a nearest integer below 1 or above the number of routes picks no route.
  The pinned library built on macOS aarch64 keeps to that contract for such values: `2147483648.5`, `4294967297`, `4294967298`, `±1e30` and `±DBL_MAX` pick no route, so there is no modular wrap into the routes (probe `src/test/resources/probes/switchmap_probe.c`, case `selector_values`); the probe cannot tell whether the conversion saturates or gives `INT_MIN`.
- Rust: compares the rounded value with 1 and the number of routes before converting, so such a value picks no route by definition.
- Java: converts as C does; Java's conversion is defined, giving 0 for a NaN and the nearest `int` for any other value, and `Integer.MIN_VALUE - 1` wraps to `Integer.MAX_VALUE`, so every such value gives an index outside the routes and picks no route, as the contract says and the probe shows.

### Simplifying a SwitchMap that holds one Mapping twice

- **C quirk**: `MapMerge` (`switchmap.c`) saves the Invert attribute of the forward selector, the inverse selector and each route Mapping in turn while setting each to the value the SwitchMap recorded, and sets them back in the same order, not the reverse.
  When one Mapping is held twice, as when it is both selectors (`testswitchmap.c` section 2) or two routes, the value saved for its second place is the one just set for its first, so it is left with the value recorded for its first place instead of its own: a MathMap held as both selectors and inverted after the SwitchMap was made is no longer inverted after the SwitchMap is simplified (probe cases `simp_section2_shared_selector`, `simp_section2_shared_selector_inverted` and `simp_shared_route`).
  The SwitchMap applies each Mapping with the value it recorded, so it transforms as before; anything that uses the Mapping on its own afterwards sees the change.
- Rust: holds its own copies, so nothing changes.
- Java: as C.
  Java sets back each Invert attribute as it was, set or unset, where C's `astSetInvert` leaves it set, so the two differ only in what `test("Invert")` gives afterwards.

### A SwitchMap round trip when only the forward selector was inverted

- **C bug**: `Dump` (`switchmap.c`) writes `ISInv` with its set flag equal to its value and not as a helpful value, so `Channel` writes `ISInv = 0` not at all at Full 0, and only as a comment, which is never read back, at a higher Full; C's own dump therefore never carries `ISInv = 0`.
  `astLoadSwitchMap` takes an absent `ISInv` to be the value of `FSInv`, so a SwitchMap whose forward selector was inverted when it was made and whose inverse selector was not reloads with its inverse selector inverted, its inverse transformation changed and `astEqual` false (probe `src/test/resources/probes/switchmap_probe.c`, case `dump_fsinv_set_isinv_unset`: the inverse transformation of 1000 is 1 before the round trip and 47.454545454545453 after).
  An absent `RInv<n>` is 0, and a dump without `RMap1` loads a SwitchMap of no route Mappings, which gives bad values everywhere.
- Rust: takes an absent `ISInv` to be 0, so its round trips keep the SwitchMap, and refuses a dump without route Mappings with AST__LDERR.
- Java: as C; a component that is not a Mapping is AST__LDERR, as for a CmpMap, TranMap or RateMap.

### The messages of SwitchMap's constructor

- **C quirk**: `astInitSwitchMap` reports a route Mapping with a different number of outputs from the first with the two numbers of inputs, as "Route Mapping number 2 has 1 output(s) but the first route Mapping has 1 output(s)." (probe case `error_route_nout`).
  The public `astSwitchMap` reports no route Mappings with two spaces after the colon, the library's own with one.
- Rust: has its own messages, with the same statuses.
- Java: as C, the public constructor giving the public function's message.

### SelectorMap's transformation changes its own Regions

- **C quirk**: `Transform` (`selectormap.c`) tests the points against each of its own Regions by negating it and reversing its Closed attribute with `astNegate` and `astSetClosed`, and puts both back the same way, so each Region is left with Negated and Closed set to the values they had.
  A dump made after a transformation writes `Closed = 1` for each Region whose Closed was unset (probe `src/test/resources/probes/selectormap_probe.c`, cases `focus_dump_before` and `focus_dump_after`); `astEqual`, which compares the values, is unchanged (case `focus_equal_after`).
- Rust: transforms a negated copy of each Region, so the SelectorMap is unchanged.
- Java: as C, putting the attributes back even when a transformation fails, where C leaves them changed.

### SelectorMap's simplification of its Regions

- C: `MapMerge` (`selectormap.c`) simplifies each Region and rebuilds the SelectorMap when `astSimplify` returns a different pointer for any of them, whatever its class.
- Rust: `reduced_children` (`mappings/selectormap.rs`) takes a Region as changed when its simplification is not `equal` to it or differs in Invert, and keeps the result only for nine listed Region classes.
- Java: as C, comparing the objects `simplify` returns (probe cases `simplify_unchanged` and `simplify_changed`).

### Two equal 1-D SelectorMaps in series simplify to a UnitMap

- **C bug**: `MapMerge` (`selectormap.c`) inverts the neighbouring SelectorMap, compares it with `Equal`, and replaces the pair with a UnitMap if they are equal; `Equal` compares the numbers of inputs, the Regions and the bad value but not the Invert attributes, so for 1-D SelectorMaps, whose inverse has as many inputs as outputs, it cannot tell a SelectorMap from its inverse.
  Two equal 1-D SelectorMaps both applied forward are replaced with a UnitMap, which changes the transformation: the pair gives 1 for every good point, whatever Region holds it, and the UnitMap gives the point (probe case `series_1d_both_forward`).
- Rust: `try_merge` requires the two Invert flags to differ, so the pair is kept.
- Java: as C.

### Loading a SelectorMap

- C: at `3d3f255f` `astLoadSelectorMap` annulled the first Region's FrameSet pointer after reading the Regions, so a description without `Reg1` failed with AST__OBJIN from `astAnnul` of a null pointer. **C bug**, fixed in `d5fee31d`, after which it is AST__LDERR, "No Regions were read for a SelectorMap.", an Object that is not a Region is AST__LDERR, and the numbers of inputs and outputs must be the Regions' axes and one (probe case `load_no_regions`).
  The Regions' Frames are not compared, and a later Region written without its Frame is given the first Region's FrameSet with `astSetRegFS`, which makes a FrameSet of copies of all its Frames, joining a copy of its base Frame, as the Region's base Frame, to a copy of its current Frame, as the Region's current Frame, with a UnitMap; a first Region whose FrameSet holds another Mapping therefore leaves the later Region as it was written (probe case `load_first_region_mapped`, whose first Region's FrameSet holds a MathMap).
- Rust: gives a later Region two copies of the first Region's current Frame, joined by a UnitMap, so only the base Frame differs from C's; it rebuilds the SelectorMap through its builder, so Regions in different Frames are AST__LDERR.
- Java: as C.

### The messages of SelectorMap's constructor

- C: no Regions is AST__BDPAR "astSelectorMap(SelectorMap): Bad number of Regions (0) specified.", and the first Region whose Frame is not equal to the first Region's is AST__BADNI "astInitSelectorMap(SelectorMap): Region number 2 does not refer to the same coordinate Frame as the first Region." (probe cases `error_no_regions`, `error_naxes`, `error_skyframe`).
- Rust: the same statuses, with its own messages.
- Java: as C; a null array or Region is a NullPointerException naming it, as for jniast's other arguments.

### The directions of a loaded IntraMap

- C: `astLoadIntraMap` leaves TranForward and TranInverse to the Mapping part of the dump (`Fwd` and `Inv`); the registered function's AST__NOFWD and AST__NOINV flags decide them only when an IntraMap is made (`astInitIntraMap`).
- Rust: `has_forward` and `has_inverse` read the transformation's flags each time, so a dump whose `Fwd` or `Inv` disagrees with them reads back with the transformation's directions.
- Java: as C.

### Registering a transformation function a second time

- C: `IntraReg` accepts a second registration of a name only if the numbers of coordinates, the function, the flags and the purpose, author and contact strings are all the same, and otherwise reports AST__MRITF.
  Its table is process-wide.
- Rust: `IntraRegistry::register` accepts a second registration of the same `Arc`, whatever else differs; the registry belongs to a Channel.
- Java: as C, comparing the Transformer object as C compares the function pointer.
  Functions are registered with a Channel for its reads, and the process-wide table holds the Transformer of each IntraMap made in the process, weakly; a read looks in the Channel's first.
  The process-wide names are made from identity hash codes, which two Transformers may share, so where C would refuse a name held by another function, making an IntraMap takes the next free name instead (`#1`, `#2`, ... added); the same Transformer with other details is still AST__MRITF.

### Concurrent calls of an IntraMap's transformation function

- C: `Transform` (`intramap.c`) holds `LOCK_MUTEX2` around each call of a registered function, so no two run at once; jniast's calls were serialised too, through its global `AstLock`.
- Rust: holds no lock, and requires `IntraTransform: Send + Sync`.
- Java: holds no lock; the Javadoc of Transformer and IntraMap says a Transformer must be thread-safe, since copies of an IntraMap share it (a user decision).

### The numbers of coordinates `astLoadIntraMap` checks

- **C quirk**: `astLoadIntraMap` compares the numbers of input and output coordinates the Mapping class's `GetNin` and `GetNout` give, which take account of the Invert attribute already loaded, with those registered.
  An inverted IntraMap of a function with different numbers of inputs and outputs therefore cannot be read back: AST__BADNI (probe `src/test/resources/probes/intramap_load_probe.c`, case `inverted`).
- Rust: `IntraMap::from_node` does not compare the numbers of coordinates with the transformation's.
- Java: as C.

### The status of an error from an IntraMap's transformation function

- C: `Transform` (`intramap.c`) keeps the status the function set; jniast's `tranWrap` sets AST__ITFER for any exception the Transformer throws or any result of the wrong shape.
- Rust: keeps the code of the error the transformation returns.
- Java: AST__ITFER, as jniast, with the Transformer's exception as the cause.

### A NaN from an IntraMap's transformation function

- C: `Transform` (`intramap.c`) and jniast's `tranWrap` (`jni/IntraMap.c`) return the function's values as they are, so a NaN it gives is kept unless the environment variable `AST_REPLACE_NAN` is set (`astTransform`, `pointset.c` `astReplaceNaN`).
  Resampling and rebinning take only AST__BAD to be a bad position, so in C a NaN position reaches the conversion of a coordinate to a pixel index.
- Rust: `IntraMap::transform_into` returns the transformation's values as they are.
- Java: `IntraMap` turns a NaN in the Transformer's result into AST__BAD, as the Mapping class's contract requires of every transformation (no transformation gives a NaN output), so resampling and rebinning treat the position as bad.
  An infinite value is kept, as other Mappings keep one (an overflow in a ZoomMap gives an infinity through `transform`, as C does by default); it lies outside every grid.

### The value of two pi in `platepos`

- C: `platepos` (`dssmap.c`) adds its own `twopi`, 6.28318530717959, to a negative right ascension; it is a little more than the double nearest to two pi, so a wrapped right ascension is about four units in the last place larger (probe `src/test/resources/probes/dssmap_probe.c`, case `tran_pltra_small`, where the round trip through `platepix` comes back 2.4e-10 pixels short).
- Rust: adds `std::f64::consts::TAU`.
- Java: as C.

### The side of a DssMap a WinMap merges from

- C: `MapMerge` (`dssmap.c`) merges only a WinMap applied to the pixel coordinates: before the DssMap when the list applies it forward, after it when the list applies it inverted (probe cases `dssmap_then_winmap_4200` and `winmap_then_inverted_dssmap`, which do not merge).
- Rust (found by reading): `DssMap::try_merge` takes the formula from the DssMap's Invert value alone, and `default_map_merge` offers it the neighbour on either side, so a WinMap after a DssMap applied forward, or before one applied inverted, is folded in as if it were on the other side.
- Java: as C.

### DssMap positions the plate cannot show, and plate values the DSS keywords cannot hold

- C: at `3d3f255f` `platepix` (`dssmap.c`) gave a sky position 90 degrees or more from the plate centre the pixel position of the point on the opposite side of the sky, both directions of `Transform` gave values that were not finite for a position the plate solution cannot evaluate (an enormous pixel position, a pixel size of zero), `MapMerge` converted new pixel offsets to an `int` before checking that they fit, and `astLoadDssMap` took any plate centre and pixel offsets.
  Since `cba0743a` such positions are bad, a WinMap whose shift would give pixel offsets of `INT_MAX - 1` or more in magnitude does not merge, and the loader refuses a plate centre or pixel offsets too large for the integer DSS FITS keywords with AST__LDERR, "astLoad(DssMap): The plate centre or pixel offsets read for a DssMap are too large to be stored in the DSS FITS keywords." (`testdssmap.c`; probe `src/test/resources/probes/dssmap_probe.c`, whose far-side cases are now bad).
- Rust: as C (`d092b226`; quirks entry "RESOLVED (upstream cba0743a): DssMap's inverse gives a far-side sky position a pixel position").
- Java: as C (`DssMap.platepix`, `DssMap.kernel`, `DssMap.mergeWinMap` and the loader; `DssMapCTest`, `DssMapTest`, `HardeningOracleTest` cases `testdssmap#6` to `#9`).

### A DssMap merge leaves the WinMap's Invert attribute changed

- **C bug**: `MapMerge` (`dssmap.c`) sets the WinMap's Invert attribute to the value the list applies it with, and restores it only when the two do not merge, since it annuls the WinMap's pointer before the restore when they do.
  Simplifying the inverse of a series CmpMap of an inverted DssMap and an inverted WinMap merges the two and leaves the WinMap, which the CmpMap shares, with Invert 0 (probe case `invert_attr_both_inverted`; `docs/c-library-bugs.md`, "Simplifying a CmpMap changes the Invert attribute of a component it holds").
- Rust: reads the terms of an owned WinMap, so nothing changes.
- Java: the merged DssMap is C's, but Java sets back the WinMap's Invert attribute as it was, set or unset, whether or not the two merge, so the WinMap keeps Invert 1 (`DssMapTest.aMergeLeavesTheWinmapAsItWas`); after a failed merge the two differ only in what `test("Invert")` gives afterwards.

### A NormMap holds the Frame it is given

- C: `astInitNormMap` (`normmap.c`) takes a clone of the Frame (`astClone`), so a change made later through the caller's pointer changes the NormMap, and the Frame keeps its ID in the NormMap's dump.
- Rust: `NormMap::new` takes ownership of the Frame, so the caller cannot change it afterwards.
- Java: as C; the NormMap holds the Frame and marks it shared (`ObjectIdOracleTest`, case `normmap`, where the Frame's ID is in C's dump).

### Loading a NormMap or UnitNormMap whose numbers of inputs and outputs do not fit

- C: at `3d3f255f` `astLoadNormMap` stored the Frame item and the Nin and Nout the Mapping loader read, with no check, and `astLoadUnitNormMap` refused only a UnitNormMap of no inputs, so a corrupt dump made Mappings that read and wrote beyond their points.
  Since `d5fee31d` and `4abd31f2` (as the hardening PR, Starlink/ast #104, did at `1d0714fb`) a NormMap must have a Frame ("The Frame is missing from the NormMap read, or is not a Frame.") and an input and an output for each of its axes, and a UnitNormMap one more output than inputs, each AST__LDERR otherwise, with `astCheckLoadedCoords`'s message.
- Rust: as C.
- Java: as C.

### The tolerance of UnitNormMap's merges

- C: `MakeMergedMap` (`unitnormmap.c`) compares centres, and a WinMap's scales with 1, with the file's own `EQUAL` macro, `|a - b| <= 1.0E9 * max((|a| + |b|) * DBL_EPSILON, DBL_MIN)`, not `astEQUAL` (1.0E5 epsilons, at least 1.0E-12), which only `Equal` uses.
  A UnitNormMap followed by the inverse of one whose centre is 2.0E-7 away cancels to a UnitMap, and a WinMap of scale 1.00000001 before a UnitNormMap is absorbed into its centre (probe `src/test/resources/probes/normmap_probe.c`, cases `unm_simplify_near_centres` and `unm_simplify_win_near_unit`).
- Rust: `make_merged_map` and `try_merge_into_unitnormmap` compare with `ast_equal`, C's `astEQUAL`, so neither pair merges into what C gives.
- Java: as C.

### A UnitNormMap with a bad centre

- **C bug**: the bad-centre branch of `Transform` (`unitnormmap.c:1017`) indexes its output `ptr_out[ point ][ coord_out ]`, the indices exchanged, so when the numbers of points and outputs differ it reads or writes outside the arrays and leaves outputs unwritten (`docs/c-library-bugs.md`, "A UnitNormMap with a bad centre writes outside its output").
- Rust: every output of every point is bad, which is what the code means.
- Java: as Rust.

### Multiply-adds contracted in a UnitNormMap's arithmetic

- **C quirk**, the Rust repository's "`UnitNormMap`'s zero-norm guard is defeated by compiler multiply-add contraction": a compiler allowed to contract a multiply and an add into a fused multiply-add, as Apple clang is by default at every optimisation level, does so in `unitnormmap.c`'s inverse, `in*norm + centre`, and in `winmap.c`'s `x*b + a`.
  The pinned library built for release on macOS AArch64 then gives values a few units in the last place away from the unfused ones, and, where an inverse reconstructs exactly the centre of the next UnitNormMap (fixture `neg_unitnormmap_inv_fwd_diffcentre` at its zero sample), a unit vector made of the rounding residue where the unfused arithmetic gives a bad unit vector and a zero norm (probe `src/test/resources/probes/normmap_probe.c`, built against both a default and a `-ffp-contract=off` library; the rows that differ are listed in `src/test/resources/deferred/oracle-rows.txt`).
  The library built unoptimised contracts them too (Apple clang's default `-ffp-contract=on` applies at `-O0`); only the library built with `-ffp-contract=off` gives the unfused values.
- Rust: never contracts, so it gives the unfused values.
- Java: never contracts, so it gives the unfused values; the listed probe rows are compared with the library built with `-ffp-contract=off`.

### NormMap and UnitNormMap merges leave Invert attributes set

- C: `MapMerge` (`normmap.c`) sets the nominated NormMap's Invert attribute to the value the list applies it with and puts it back with `astSetInvert( map, map_inv )`; `MapMerge` (`unitnormmap.c`) does the same to both Mappings of each pair it offers to `MakeMergedMap`, before either is annulled.
  Each attribute ends with the value it had, but set, where it may have been unset.
- Rust: holds the Mappings with the attribute unset and passes the list's values alongside.
- Java: NormMap's merge neither reads nor changes the attribute, since nothing in it depends on the direction; UnitNormMap's restores each attribute as it was, set or unset, so the two differ from C only in what `test("Invert")` gives afterwards.

### Loading an XphMap whose order or numbers of inputs and outputs do not fit

- C: at `3d3f255f` `astLoadXphMap` (`xphmap.c`) stored the Order item and the Nin and Nout the Mapping loader read, with no check, where `astInitXphMap` refuses an order outside 0 to `AST__MXORDHPX` (27); `Transform` shifts 1 by the order, which is undefined for a negative order or one of 31 or more, and multiplies the result by up to 9 in an `int`, which overflows from order 28; it reads two inputs and writes two outputs, reading beyond the inputs of an XphMap of one input and leaving the third output of one of three unwritten.
  Since `7f917006` and `4abd31f2`, as the hardening PR (Starlink/ast #104, at `1d0714fb`) did, it refuses such an order, and numbers of inputs and outputs other than two, with AST__LDERR, checking the order before it reads the Type item and the numbers of inputs and outputs after it, so a dump whose Order and Type are both unusable gives the order's error (probe `src/test/resources/probes/xphmap_probe.c`, case `order_and_type_unusable`).
- Rust: refuses each with C's messages since `d092b226`, but checks the numbers of inputs and outputs, then the Type item, before the order.
- Java: as C (`XphMap`; `XphMapTest.probeOrderAndTypeUnusable`, `XphMapCTest.anOrderOutOfRangeIsRefused`).

### XphMap positions far from the grid

- C: at `3d3f255f` `Transform` (`xphmap.c`) converted each position's grid indices, `ceil( x - 1.5 )` and the like, to `int`, which is undefined beyond the range of an `int`, and formed their sums and differences in `int`; a NaN input, which is not `AST__BAD`, was converted in the same way.
  On AArch64 the conversion saturates, so (3e9, 5e9), in the north-polar gore 3 of an XPHN XphMap, had two equal indices and transformed to (4999999998, -2999999989).
  Since `7f917006` the indices are held in doubles, and since `65c31510` a position outside the grid, or not finite, is in no used cell, so every such position is bad (`testxphmap.c` `check_far_positions`).
- Rust: as C (`4f27f0a8`), testing for a NaN input before it looks for a cell.
- Java: as C and Rust (`XphMap.kernel`; `XphMapCTest.farPositionsGiveBadValues`, `XphMapTest.aPositionFarFromTheGridIsBad`).

### The cells of an XphMap grid that hold a position

- C: at `3d3f255f` `Transform` (`xphmap.c`) gave each position to the cell that owns it, a cell owning only its low RA edges, and made it bad if that cell was not used, so a position on the boundary of a used cell whose neighbour on the high RA side is not used (a pole, the meridians between the polar facets of an HPX grid, the edges of the gores of an XPH grid) was bad; a position in the unused copy of a cell of the HPX facet split between the grid's two ends was bad, although sky positions at RA 0 are projected there; the facet index was rounded towards zero, so a position less than a facet left of or below an HPX grid was taken to be in its first facet; and an XPH gore was tested against its sides but not the edge of the grid, so a position beyond the grid in line with a gore was transformed.
  Since `250d9fc0` and `65c31510` a position is transformed by the used cell that holds it, within the cell or on its boundary, a position within the HPX projection's rounding margin (`AST__HPXTOL`, 1e-12 degrees) of the boundary is on it, a position in an unused copy is moved to the used copy in both directions, the facet index is rounded down, and every position outside the grid is bad (`testxphmap.c`; the `cap_xphmap_02` rows of `simplify_fixtures.oracle` change and `cap_xphmap_03` is new; probe `src/test/resources/probes/xphmap_probe.c`).
- Rust: as C (`4f27f0a8`).
- Java: as C (`XphMap.findHpxCell`, `XphMap.findXphCell`; `XphMapCTest`, `XphMapTest`, the `xphmap` oracle, and the XphMap rows of `TransformOracleTest` and `SimplifyRegressionTest`).

### XphMap merges leave Invert attributes set

- C: `MapMerge` (`xphmap.c`) sets the Invert attributes of the two XphMaps it compares to the values the list applies them with, inverts the first and inverts it back around `astEqual`, and puts both back with `astSetInvert`, before either is annulled.
  Each attribute ends with the value it had, but set, where it may have been unset (probe `src/test/resources/probes/xphmap_probe.c`).
- Rust: compares clones in the list's orientations, leaving the Mappings unchanged.
- Java: restores each attribute as it was, set or unset, so Java differs from C only in what `test("Invert")` gives afterwards.

### The bounding boxes a ChebyMap keeps

- C: `astInitChebyMap` (`chebymap.c`) stores the scale and offset onto [-1, 1] of the input box only when there are forward coefficients, and of the output box only when there are inverse coefficients; it reads no bounds array otherwise, so either may be null.
  Since `d06e7d00` a missing box for a direction that has coefficients is AST__NOBOX ("No input bounding box supplied, but the forward transformation is defined.", and the same for the output box and the inverse).
  `astLoadChebyMap` reads a transformation's scales and offsets only when it has coefficients, takes a transformation with none of them as an ordinary polynomial, of the plain powers of its inputs, and refuses one with some but not all (AST__OBJIN).
  It accepts no inputs or no outputs, as `astInitPolyMap` does, and reads only as many bounds as there are axes (probe `src/test/resources/probes/chebymap_probe.c`, cases `ctor_no_axes`, `domain_no_forward`, `load_standard_polynomial`, `load_insufficient` and `load_unused_scales`).
- Rust: `ChebyMap::new` always keeps the input box, refuses no inputs or no outputs and a bounds slice of the wrong length, refuses inverse coefficients without an output box, and its loader refuses a ChebyMap with no forward box.
- Java: as C, a bounds array that is used and null being AST__NOBOX (`ChebyMapTest.cBoxRequiredOnlyWithCoefficients610613`); one shorter than the axes is AST__DIMIN, as jniast checks its arrays.

### A ChebyMap's domain when the other box cannot be mapped

- C: `ChebyDomain` (`chebymap.c`) finds the box of a transformation without one by `astMapBox` of the other transformation's box, and its prologue says that when this fails the bounds are bad and no error is reported; but it does not check or clear the status, so the error `astMapBox` reports reaches the caller (probe case `domain_bad_coefficient`, a forward transformation whose coefficient is bad, where `astMapBox` reports AST__MTRMT from `astInitMatrixMap`).
- Rust: `ChebyMap::domain` ignores the error and gives bad bounds, as the prologue says.
- Java: as C; `chebyDomain` throws the error.

### `astChebyDomain` of an inverted ChebyMap with different numbers of inputs and outputs

- C: since `dc9e1037` `ChebyDomain` (`chebymap.c`) takes the numbers of axes from the ChebyMap as created, so each box has its own number of axes; before, it took them from the ChebyMap as it stands, and for an inverted ChebyMap with different numbers of inputs and outputs read beyond the box.
  Since `38114d58` a box rebuilt from a scale and offset is the interval the forward evaluator accepts (`AxisBounds`), so its upper bound can be a few units in the last place below the box given to the constructor.
- Rust: as C since `4e8c1829`.
- Java: as C (`ChebyMap.chebyDomain`; `ChebyMapProbeTest.givesTheDomainsWithUnequalAxes`, `ChebyMapTest.cDomainOfAnInvertedRectangularChebymap810815`).

### A ChebyMap in a FrameSet written as SIP

- C: since `6014bc3b` `SIPIntWorld` (`fitschan.c`) passes over a ChebyMap when looking for the SIP polynomial; before, it took one as a PolyMap and wrote its Chebyshev coefficients as SIP's coefficients of powers.
- Rust: takes only a PolyMap (`sip_int_world.rs`).
- Java: as C (`FitsSipIntWorld.sipIntWorld`; `FitsSipIntWorldTest.aChebyMapIsNotWrittenAsSip`, `FitsSipIntWorldTest.aChebyMapWithAnIterativeInverseIsNotWrittenAsSip`).

### IterInverse of a ChebyMap in its dump

- C: since `dad380be` a ChebyMap has no `GetIterInverse` of its own, so IterInverse takes PolyMap's default, on for a square ChebyMap with forward coefficients and no inverse ones; `Dump` (`polymap.c`) writes the value held when it is set and the default otherwise (probe case `no_inverse`).
- Rust: as C since `4e8c1829`.
- Java: as C.

### The bounded iterative inverse of a ChebyMap

- C: since `cda4a848` and the commits after it up to `8f08a9bd`, `IterInverse` (`chebymap.c`) solves by Newton's method confined to the forward bounding box, seeded by `LinearGuess` (the affine approximation at the centre of the box, then the linear Chebyshev terms) and clipped into the box, with a Jacobian built from Chebyshev derivatives (`GetJacobian`), batch backtracking of up to 32 halvings (`IterSteps`), one nudge of a quarter of the half-width off a singular point, and NiterInverse defaulting to 10; a position it cannot solve is bad, without an error.
  `GetJacobian` sorts the derivative terms with `qsort`, which need not keep the order of terms that compare equal, so the order in which three or more of them are summed can depend on the C library's `qsort`.
- Rust: as C since `4e8c1829`, with a stable sort.
- Java: as C, with a stable sort as Rust (`ChebyMapInverse`, `ChebyMap.getJacobian`, `ChebyMap.linearGuess`; `ChebyInverseCTest`, the `ChebyMapTest` checks 700 to 803).
  A NaN target or one produced by the forward transformation is bad, as with `AST_REPLACE_NAN` set (see "Values that are not finite in a PolyMap").

### The derivatives in an iterative inverse

- C: since `d518d89d` `GetJacobian` (`polymap.c`, `chebymap.c`) gives one Mapping of `n + n*n` outputs, the polynomial and its derivatives, so `IterInverse` forms the powers once for both, and a ChebyMap keeps the derivatives of each trial position it accepts.
  **C bug**: a Mapping cannot have so many outputs from 256 axes on, so the iterative inverse of such a PolyMap or ChebyMap is an error (`docs/c-library-bugs.md`, "A PolyMap of more than 255 axes has no iterative inverse").
- Rust: evaluates them together since `ff574c97`.
- Java: as C, but the derivatives are terms of polynomials and not a Mapping, so there is no such limit (`PolyMap.getJacobian`, `PolyMapInverse`, `ChebyMapInverse`; `PolyMapBlockTest.inverseOfManyAxes`).

### An iterative inverse whose output arrays are its input arrays

- C: since `023106ef` `IterInverse` (`polymap.c`, `chebymap.c`) copies the targets if the output arrays overlap the input arrays.
  Before, the first estimates replaced them, so the positions were wrong for a PolyMap and bad for a ChebyMap, without an error.
- Java: each block of positions copies its targets before it writes any result, so the output arrays may be the input arrays, in both directions (`PolyMapBlockTest.inverseInPlace`, `PolyMapBlockTest.inPlace`); Java's arrays cannot overlap in part.

### A ChebyMap compared with a PolyMap

- **C bug**: ChebyMap's `Equal` (`chebymap.c`) calls PolyMap's, which compares the coefficients and not the class, and compares the bounding boxes only when the second Object is also a ChebyMap; PolyMap's `Equal` likewise accepts a ChebyMap.
  A ChebyMap and a PolyMap with the same coefficients are therefore equal, and `MapMerge` (`polymap.c`) cancels them when they are applied in opposite directions in series, although they are different transformations (`docs/c-library-bugs.md`, "A ChebyMap cancels with a PolyMap of the same coefficients"; probe case `simp_cheby_poly_same_coeffs`).
- Rust: `ChebyMap::equal` compares only with another ChebyMap, and `try_merge` cancels only two ChebyMaps.
- Java: as C (`ChebyMap.equalTo`, `PolyMap.equalTo`).

### A ChebyMap reduced to a linear Mapping

- C: `MapMerge` (`polymap.c`) replaces a ChebyMap whose terms are all of degree one or less by a MatrixMap and ShiftMap with its normalisation folded in, which transform points outside the ChebyMap's bounding box, where the ChebyMap gives bad values (probe case `simp_linear_win`: the WinMap and ChebyMap pair gives a bad value at 2, outside the box, and the WinMap it simplifies to, 8x - 3, gives 13 there).
- Rust: as C.
- Java: as C.

### The SplineMap constructor

- C: `astSplineMap` (`splinemap.c`, the public `astSplineMapId_` and the internal `astSplineMap_` alike) takes the coefficients with the Y index varying fastest, SciPy's order, and transposes them to CMLIB's, the X index varying fastest, in which they are held and dumped; only the Fortran interface takes CMLIB's order.
  `astInitSplineMap` reports AST__ATTIN with its own messages for an order outside 1 to 6, fewer coefficients than the order and knots that decrease, and reads the arrays for as many elements as its arguments say.
  `astSplineKnots` and `astSplineCoeffs` take any axis other than 1 as the second.
- Rust: `SplineMap::new` takes CMLIB's order and `from_scipy` SciPy's; the errors are AST__ATTIN with its own messages, and an array of the wrong length is refused; `coeffs` refuses an axis other than 1 or 2 with AST__AXIIN.
- Java: the constructor takes SciPy's order, as C's `astSplineMap` does, with C's statuses and messages; a null array is a `NullPointerException` and one shorter than the arguments say AST__DIMIN, as jniast checks its arrays, after C's checks of the orders and numbers of coefficients and before its checks of the knots; numbers of coefficients whose products overflow an `int` are AST__ATTIN with C's message; `splineKnots` and `splineCoeffs` take any axis other than 1 as the second, as C does (probe `src/test/resources/probes/splinemap_probe.c`, cases `ctor_errors` and `knots_coeffs`).

### Loading a SplineMap whose orders, coefficients or knots do not fit

- C: at `3d3f255f` `astLoadSplineMap` (`splinemap.c`) stored the orders, numbers of coefficients and knots it read, and the numbers of inputs and outputs the Mapping loader read, without checking them; with an order or number of coefficients the constructor refuses, knots that decrease, or other than two inputs and two outputs, `Transform` read and wrote beyond its arrays or reported AST__INTER from `Dbvalu`.
  Since `ca7c350e`, as the hardening PR (Starlink/ast #104, at `1d0714fb`) did, it refuses each when loading, with AST__LDERR for the numbers of inputs and outputs and AST__ATTIN, with the constructor's messages naming `astLoadSplineMap`, for the rest.
- Rust: as C.
- Java: as C.

### A SplineMap position the spline does not cover

- C: a spline of order k with n coefficients covers knots k to n + 1 (counting from one), which is the whole range of the knots only when the first k and the last k knots are equal.
  `EvalBlock` (`splinemap.c`) tests that range, in a form a NaN fails, so a position within the knots but outside the range covered, and a NaN, gives the default value (bad, or with OutUnit set the input).
  Before `fd90f3b1` and `0b427150` it tested only the range of the knots, combining bad values arithmetically outside the range covered along X, and reading beyond its arrays along Y and for a NaN.
- C: when the range covered along either axis has zero width (knots k to n + 1 equal), no knot interval has a width and the splines have no value anywhere: the transformation and every rate are bad, whatever the order (probe case `tran_zero_width_x`, for order 2 with knots 0, 1, 1, 2 and order 1 with knots 1, 1).
  Before `e810f6af` the rates of an order-1 spline with respect to its own axis were zero there.
- Rust: as C since `7e541c6f`.
- Java: as C (`VSpline.eval`; probe cases `tran_open_knots_x`, `tran_zero_width_x`, `open_knots_x` and `open_knots_y`; `SplineMapEdgeCTest`, `VSplineTest.axisWithNoWidth`); a NaN input to `transform` or `rate` is bad on both axes even with OutUnit set, as a NaN is for every Mapping.

### A SplineMap on the upper limit of a single knot interval

- C: at the upper limit of the range covered along an axis, `astVsplineInterval` (`vspline.c`) takes the last knot interval of non-zero width, so a spline with a single interval, such as the linear one over [0, 1] with knots 0, 0, 1, 1, gives its value at 1 (probe cases `tran_linear_edges` and `order1`).
  Before `9a598e55` it gave bad there along Y.
- Rust: as C.
- Java: as C (`VSpline.interval`; `SplineMapEdgeCTest`).

### The iterative inverse of a SplineMap

- C: since `e90adc70`, `InverseBlock` (`splinemap.c`) does the iterations of each point as if it were alone, so the inverse of a point does not depend on the others in the call.
  Before, `IterInverse` moved every guess into the domain of the knots at the start of each iteration, those already converged included, so a point that converged outside the domain had a different inverse alone than among others.
- C: since `da258698`, a value whose square overflows has no position, since both sides of the test for convergence are then infinite; before, its inverse was a position on the edge of the area covered.
- Rust: as C since `7e541c6f`.
- Java: as C (`SplineMap.iterInverse`; `InfinityOracleTest.splineInverseOfAnInfiniteTargetIsBadAsInC`, `SplineMapBlockTest`).

### SplineMaps compared without their attributes

- C: `Equal` (`splinemap.c`) compares the Invert attributes, orders, knots and coefficients, but not InvNiter, InvTol or OutUnit, so `MapMerge` cancels a SplineMap with the inverse of one that differs only in those, though OutUnit changes the transformation outside the knots and InvNiter and InvTol the inverse (probe cases `equal` and `simp_outunit_differs`).
- Rust: as C.
- Java: as C.

### SplineMap merges change Invert attributes

- **C bug**: `MapMerge` (`splinemap.c`) sets the nominated SplineMap's Invert attribute to the value the merge list applies it with, and the neighbour's to the same value while it compares them, setting each back with `astSetInvert`, so an attribute that was unset is left set; when the two cancel it annuls its pointer to the nominated SplineMap without setting it back.
  The list holds the Mapping being simplified's own components, so simplifying an inverted CmpMap of a SplineMap and the inverse of an equal one leaves the second SplineMap, which the caller may hold, with its Invert attribute changed, and it then transforms in the other direction (`docs/c-library-bugs.md`, "Simplifying a CmpMap changes the Invert attribute of a component it holds"; probe cases `simp_inverted_cmpmap` and `simp_cmpmap_attrs`).
- Rust: compares the SplineMaps in the list's orientations without changing them.
- Java: the simplified Mapping is C's, but Java sets back both SplineMaps' Invert attributes as they were, set or unset, whether or not they cancel, so a SplineMap the caller holds is unchanged (`SplineMapProbeTest.simplifyingAnInvertedCmpMapLeavesTheSplineMapsAsTheyWere` and `simplifyingLeavesNoInvertAttributeSet`).

### The trigonometry of a SphMap

- C: since `e9d308a2` a SphMap finds sines, cosines and arctangents with the kernels of `vmath.c`, which are within one unit in the last place and give the same bits on every platform; angles beyond 1e6 radians and vectors whose components or their ratios are near the limits of a double still go to the platform's libm.
  WcsMap, SlaMap and the rest of the library use libm.
- Rust: uses its own form of the kernels in SphMap, and also in the projections of WcsMap and the FK4 and FK5 conversions of SlaMap.
- Java: as C, so SphMap uses `internal/vmath/VMath.java` and the other classes `Math`; where C's SphMap calls libm, Java calls `Math`, and the two can differ in the last bit.

### The sign of a zero in a SphMap's longitude

- C: since `e9d308a2` the longitude of a vector is `atan2(y, x)` with the signs of zeros counted, so (-1, -0, 0) has longitude -pi and (1, -0, -0) longitude -0; before, a negative zero counted as positive in the first and gave pi.
- Rust: counts a negative zero as positive, so gives pi and 0.
- Java: as C (`SphMapTest.minusXMeridianWithNegativeZeroYGivesMinusPi`, `SphMapBlockTest`).

### Fused multiply-adds in a SphMap and a SplineMap

- C: `vmath.c`, which `sphmap.c` uses, and `vspline.c`, which `splinemap.c` uses, call `fma` by name on a processor that has the instruction, whatever the compiler's options, and otherwise use a separate multiply and add, so the results of the two classes differ between processors by a few units in the last place.
  The fixtures in `ast_tester/fixtures/vmath` hold the values of both kinds.
- Rust: as C.
- Java: Java 8 has no fused multiply-add, so Java gives the values of a processor without one, bit for bit (`VMathTest`, `VSplineTest`).
  `oracle/spline_inverse.json` and `oracle/plot_grid.json` come from C built for such a processor (`build-ast-nofma` of `tools/probes.sh`), and `src/test/resources/deferred/oracle-rows.txt` lists the rows of the SplineMap probe in which that build and the default one differ.

## Units

Rust's `src/units/` departs from C's `unit.c` in the following ways; Java follows C in each.

- Known units: C searches the most recently defined first, so "year(s)" matches "a"; Rust searches first-defined first and matches "yr".
- Constants: C compares them with `astEQUAL`; Rust uses a relative tolerance of 1e-9.
- `CmpTree`: C returns the swapped comparison when products differ; Rust returns the unswapped one.
- Function names: C accepts only "sqrt(" or "SQRT(" and so on; Rust accepts any case.
- Numbers: C reads them with `sscanf`; Rust has its own reader.
- pi and e: C keeps them as their own node types; Rust turns them into plain constants.
- Complicating the tree: C does it at every level of formatting; Rust does it once.

One departure Java follows: C's `MakeTree` recurses with no limit, so a units string nested deeply enough overflows the stack, where Rust refuses one nested more than `MAX_UNIT_NESTING` (100) deep, counting each parenthesis, function and operator that splits it, with AST__BADUN, "The units string is nested more than 100 deep." (`7d6c843a`).
A port-only limit: C has none.
Java refuses it as Rust does (`UnitsParser.MAX_UNIT_NESTING`).

A second departure Java follows: Rust reads the micro sign (U+00B5) and Greek mu (U+03BC) as the micro multiplier `u`, and the Angstrom sign (U+212B) and A with ring above (U+00C5) as Angstrom, so `μm` converts as `um` does and `Å` as `Angstrom`; a normalised unit is still written with the ASCII spelling (`0962d31c`, with no quirks entry).
C, written before Unicode, knows only the ASCII spellings.
Java reads them as Rust does (`UnitsTable.multiplierSpellings`; `UnitsTest.micronAndAngstromSignsReadAsRustReadsThem`).

C's `astUnitMapper` returns a blank label unchanged since `c6a8f61d`, where at `3d3f255f` it put the missing tree of a blank label into the tree of the conversion and dereferenced it; and since `acbda4d7` it leaves its search when simplifying a tree reports an error, such as "Illegal negative or zero constant value '-0.872603' encountered." for six nested logarithms of `Jy`, where it went on with trees the error had left empty.
Java returns a blank label unchanged (`UnitsTest.aBlankLabelIsReturnedUnchanged`), and an error ends its search as an exception (`FrameCorruptInputTest.aFluxFrameUnitOfSixNestedLogsIsRefused`, `FrameProbeCasesTest.anUnusableUnitExpressionGivesTheUnitParsersMessage`).

## Frames

### A Frame with no axes

- C: `astFrame(0, ...)` is allowed; a negative count raises AST__NAXIN.
- Rust: rejected zero axes until `98d97e30`; as C now (`builder_zero_axes_accepted`).
- Java: as C.

### Date and time strings

- C: reads `%lf` fields with `strtod`; maps a two-digit year as `palCaldj` does; takes the first year/month pattern that reads all its fields and checks separators afterwards; accepts a day not in its month, counting on from the start of the month.
  At `3d3f255f` `astReadDateTime` tested ERFA's status against SLALIB's codes 1 to 3, where `palCaldj` returns negative codes, so a bad year or month left the date unset; since `86601275` it reports AST__DTERR, "Year value (-4800) is invalid." or "Month value (13) is invalid.", and a day outside its month is still not an error.
- Rust: differed in each of these; as C now for the year, month and day (`1dbd342e`, `61286998`).
- Java: as C (`FieldsCTest.dates`, `FrameProbeCasesTest.unformatCountsDaysOutsideTheMonthFromItsStart`).

### FrameSet `RemapFrame` and the current Frame

- C: leaves Current set (`frameset.c:8610-8619`).
- Rust: does not.
- Java: as C.

### `astMatchAxesX` axis numbering

- C: uses `frm1_axes[pax] + 1`.
- Rust: searches `target_axes` instead.
- Java: as C.

### FindFrame and the result's Domain

- C: compares the Domain without upper-casing it.
- Rust: upper-cases it.
- Java: as C; the difference is invisible while Domain is stored in upper case.

### SkyAxis `AxisIn` with an infinite or very large angle

- **C bug**: `AxisIn` (`skyaxis.c`) adds or subtracts one turn at a time until the angle is in the interval, so it never returns for an infinite angle or one too large for a turn to change it, about 1e17 and more (`docs/c-library-bugs.md`, "SkyAxis `AxisIn` never returns for an infinite angle").
  For a smaller angle it returns after as many steps as there are turns, which for 1e15 is in effect never.
- Rust: takes an infinite angle to be in no interval, and is as C for a finite one (`axis_in` in `frames/skyaxis.rs`).
- Java: takes any angle outside the interval that a turn does not change to be in no interval, and steps as C does for a smaller one (`SkyAxis.axisIn`; `RegionInfinitePointTest.anAngleThatATurnDoesNotChangeIsInNoInterval`).

### SkyFrame `Offset` with a bad offset

- **C quirk**: does not check the offset for AST__BAD.
- Rust: makes the result bad.
- Java: as Rust.

### A SkyFrame dump whose Frame part gives one axis

- C: at `3d3f255f` `astLoadSkyFrame` passed each SkyRef value to `TestSkyRef` for the axis its inverse permutation gives, so a SkyFrame whose Frame part gave `Naxes = 1` failed with AST__AXIIN, "Axis index (2) invalid", one with none dereferenced a null pointer, and one with three loaded.
  Since `2572667b` a SkyFrame must have two axes, and a SpecFrame, TimeFrame or FluxFrame (and so a DSBSpecFrame) one, AST__LDERR otherwise (`astCheckLoadedNaxes`, frame.c: "The SkyFrame read has 1 axes, but a SkyFrame must have 2.").
  A SkyFrame's axis that the dump does not describe, for which `astLoadFrame` supplies a plain Axis, is replaced by a SkyAxis with the same attributes, as the constructor replaces the axes of the Frame it starts with, so it formats as a sky axis.
- Rust: as C.
- Java: as C.

### An axis permutation read from a dump

- C: at `3d3f255f` `astLoadFrame` and `astLoadCmpFrame` stored the `Prm<n>` and `Axp<n>` values without checking them, so a value out of range or repeated made the Frame read or write beyond its arrays.
  Since `80e779ba`, `afd8c283` and `7e48793d` each is checked with `astCheckPermArray` (frame.c), which `CheckPerm` shares, AST__PRMIN, "Invalid axis permutation array." and "Each axis index should lie in the range 1 to 2 and should occur only once."; a value that is not a valid index numbered from 1, `INT_MIN` among them, becomes -1 before the check, so that the subtraction cannot overflow.
- Rust: as C.
- Java: as C (`Frame.checkPermArray`); its own check, AST__BADIN, which C did not have, is replaced by C's.

### A FrameSet read from a dump whose Frames, nodes or Mappings do not fit

- C: at `3d3f255f` `astLoadFrameSet` allocated its arrays at the sizes the counts gave and stored the node, link, variants, Base and Current indices without checking them.
  Since `6716f499` and `14ffe4a9` it reads the Frames and Mappings one at a time, to the first that is missing (AST__LDERR, "The Frame is missing from the FrameSet read."), checks their classes, and refuses with AST__FRSIN an index out of range ("a Frame, node, variants or Base/Current index is out of range."), links that form a loop, and Mappings that disagree with each other or with the Frames on the number of coordinates at a node; `GetVarFrm` refuses a chain of mirrored Frames that loops, with AST__FRSIN, and `ValidateFrameIndex` a Base or Current index outside the Frames, with AST__FRMIN.
- Rust: as C.
- Java: as C (`FrameSet(NativeNode)`, `FrameSet.getVarFrm`, `FrameSet.validateFrameIndex`); its own checks, AST__BADIN, which C did not have, are replaced by C's.

### The path between two Frames of a FrameSet

- C: `Span` (frameset.c) finds the path between two nodes by calling itself once for each node on it, so a FrameSet whose nodes form a long chain, which a dump can give, overflows the stack: 50000 nodes overflow an 8 MB stack. **C bug** (`docs/c-library-bugs.md`, "A FrameSet whose nodes form a long chain overflows the stack").
- Rust: finds the path by a breadth-first search over the links (`find_path`), which does not recurse; as the nodes form a tree, it is the path C finds, and the Mappings on it are joined in C's order.
- Java: as Rust (`FrameSet.findPath`; `FrameSetChainTest`), except that it lists each node's neighbours, in the order Rust's search finds them, before the search, which so takes time in proportion to the number of nodes, where Rust's, which scans every link for each node it visits, and C's `Span` take time that grows as its square (`FrameSetChainTest.theLongestChainADumpCanHoldGivesItsMappingsQuickly`).
  In all three the Mapping of the path nests one CmpMap for each node, and transforming it recurses as deep, which the same `docs/c-library-bugs.md` entry records.

### TimeFrame date formatting with a Unit that is not a time

- C: `astFormat` returns NULL without an error when the Unit cannot be converted to days.
- Rust: raises an error.
- Java: as C.

### TimeFrame dates with many decimal places, or no date

- C: at `3d3f255f` the `iso.n` Format of a TimeFrame had no limit on `n`: `palDd2tf` returns the fraction of a second as an `int`, so more than nine decimal places overflowed it, and the time of day was formatted into 100 characters, so `iso.80` or more wrote beyond the buffer; and the status of `palDjcl` was ignored, so a time too far from the present to have a calendar date, or one that is not a number, was formatted from fields never set.
  Since `56fdcbdd` `DateFormat` uses at most nine decimal places, and such a time is formatted as `<bad>`, as is a TimeOrigin with no date in the default Label and Title ("Modified Julian Date offset from <bad>").
- Rust: as C.
- Java: as C (`TimeFrame.MAX_DATE_DECIMALS`, `TimeFrame.format`; `FieldsCTest.dateFormats` and `aHugeNumberOfDecimalPlacesFinishesQuickly`, against `src/test/resources/probes/frame_checks_probe.c`).

### A sky value whose text is too long for C's buffer

- C: at `3d3f255f` `DHmsFormat` (skyaxis.c) built its result in a buffer of 70 characters with `sprintf`, and the degrees or hours field has no limit, so a value of 1e300 radians was written far beyond the buffer.
  Since `50b6e3af` a value whose text would not fit is formatted as `<bad>`; its leading digits had no meaning.
- Rust: as C.
- Java: as C (`SkyAxis.dhmsFormat`; `FieldsCTest.hugeSkyValues`, against the probe).

### SkyRef, SkyRefP and a SkyFrame Title joined in buffers of 200 characters

- C: since `84b6b007` skyframe.c `GetAttrib` joins the two formatted values of SkyRef or SkyRefP, and `GetTitle` the reference position of an offset coordinate system, with `snprintf` into buffers of 200 characters, cutting a longer result; before, `sprintf` could write beyond them.
  Since `50b6e3af` a sky value longer than 70 characters is formatted as `<bad>`, so the joined text is at most 142 characters for SkyRef and SkyRefP and about 170 for the Title, and the cut is not reached.
- Rust: builds each value whole and does not mirror the cuts, which exist only to protect the buffers (quirks entry "Frame classes cut long default Labels, Symbols, Domains and Titles to their buffers").
- Java: as Rust, building the whole text, which for the longest values a sky axis formats is C's (`FrameProbeCasesTest.longSkyReferenceText`, against `src/test/resources/probes/frame_checks_probe.c`).

### Bringing a very large angle into range

- C: at `3d3f255f` `GetCachedLAST` and `NormalPoints` (skyframe.c) brought an angle into range one turn at a time, which never ended for an angle too large for one turn to change it, such as the local apparent sidereal time of an Epoch of 99999999999, and `CalcLAST` converted the Epoch to an `int`, which is undefined beyond its range.
  Since `f38b4a9e` whole turns are first removed with `fmod` from an angle more than a million radians out of range, and the Epoch is truncated with `trunc`.
- Rust: as C.
- Java: as C (`SkyLast`, `SkyFrame.normalPoints`; `FrameCorruptInputTest.largeValues`).

### CmpFrame equality

- C: at `3d3f255f` CmpFrame used the Frame class's `Equal`, which converts between the two Frames and tests for a UnitMap, which a Region used as a Mapping never is, so a CmpFrame holding a Region was not equal to a copy of itself.
  Since `c2bb907a` a CmpFrame that is not a unit Frame is equal to a CmpFrame of the same class whose components are equal, in the same order, with the same axis permutation and Domain.
- Rust: as C (`5c628270`).
- Java: as C (`CmpFrame.equalTo`; `CmpFrameTest.regionComponentsCompareByComponent`, from `testcmpframe.c`, and `CmpFrameMappingOracleTest`).

### SpecFrame Overlay onto a Frame of another class

- **C quirk**: when the template has its System set, `Overlay` (specframe.c) clears the System and AlignSystem of a copy of the template and overlays the copy; when that changes the copy's System, `ClearSystem` also clears the copy's Title, Label and Symbol, and its Unit unless one was used with the default System, so none of those is overlaid either.
- Rust: `specframe_overlay` overlays the template itself through `frame_overlay`, which transfers the System only to a result of the template's class, so the Title, Label, Symbol and Unit are overlaid.
- Java: as C.

### A SpecFrame Symbol changed by its Unit

- C: at `3d3f255f` `GetSymbol` (specframe.c) copied the default Symbol, modified for a Unit other than the System's default, into a static 21-character buffer with `strcpy`, so a longer one overflowed it: System `WAVN` with Unit `nm` gives a Symbol beginning `999999999.99999988/ WAVN`, and the fortified `strcpy` trapped. **C bug**, fixed in `865e65bd`, which makes the buffers of the Labels and Symbols of SpecFrame, FluxFrame, TimeFrame and DSBSpecFrame 200 characters and cuts a longer default to fit.
- Rust: gives the whole Symbol and Label.
- Java: as Rust; a default longer than C's buffer starts with C's cut text (`FrameCorruptInputTest.longDefaultText`).

### A failed StdOfRest, SourceVRF or SourceSys setting

- **C quirk**: when re-expressing a set SpecOrigin or SourceVel in the new standard of rest or source System fails (AST__ATSER, AST__NOVAL, AST__BADUN), setting or clearing StdOfRest, SourceVRF or SourceSys reports the error but stores the new value anyway: `SetStdOfRest` and `ClearStdOfRest` (specframe.c) store it after `OriginStdOfRest` has cleared the SpecOrigin and failed, and the `astMAKE_SET` and `astMAKE_CLEAR` macros for SourceVRF and SourceSys store it after `ConvertSourceVel` has failed, leaving the SourceVel expressed in the old rest frame or System.
  Later attribute values, the default Title (`Wavelength (LSRK)`, say) and the dump then describe the new value.
- Rust: `set_std_of_rest`, `clear_std_of_rest`, `set_source_vrf`, `clear_source_vrf`, `set_source_sys` and `clear_source_sys` in `frames/specframe.rs` return the error before storing the value.
- Java: as Rust: the setter throws and the attribute keeps its old value (a SpecOrigin already cleared by the failed re-expression stays cleared, as in C).

### Aligning DSBSpecFrames in sidebands sets the target's SideBand

- **C quirk**: to find the observed sideband of the target and of the result, `SubFrame` (dsbspecframe.c) reads the SideBand, sets it to `observed` and sets it back with `astSetSideBand`, so after a conversion with AlignSideBand set on both DSBSpecFrames (or one restoring a FrameSet's integrity) the target's SideBand is set, to the value it had.
  `Match` then calls the target's `SubFrame` a second time when the target axis belongs to a DSBSpecFrame, although the parent `Match` has made the same call, so the result of the second call is a copy of a target whose SideBand is set.
- Rust: `DSBSpecFrame::sub_frame` takes the observed sidebands from the sign of the IF without changing either Frame, and `match_template` makes the call once.
- Java: as C.

### DSBSpecFrame settings and errors

- **C quirk**: `SetAttrib` (dsbspecframe.c) takes any setting that holds the text `dsbcentre=` for a DSBCentre setting, so `Title=dsbcentre=3` fails with AST__ATTIN.
  `GetLO` reads the DSBCentre for the second line of its AST__ATTIN message after reporting the first, when the getter gives its default, so the message always says the DSBCentre is 3e+10 Hz.
  Its AST__NOVAL and AST__ATTIN messages name `astGetImagFreq` whichever method calls it, and `ToLSBMapping` and `ToUSBMapping` find the Mapping to topocentric frequency before checking the IF and DSBCentre.
  The loader refuses a SideBand other than `USB`, `LSB` or `LO`, in that case, with AST__ATTIN.
- Rust: has no string attribute layer for a DSBSpecFrame; its `lo_freq` message gives the DSBCentre held, `verify_attrs` names `astMatch`, the sideband Mappings check the attributes first, and `from_node` reads the SideBand in any case and ignores one it does not know.
- Java: as C.

### FluxFrame System names

- C: at the pin, `SystemCode` (fluxframe.c) reads both `SFCBRW` and `SRCBR` as `AST__SBRIGHTW`, and `FluxSystemString` writes `SFCBRW`, so a FluxFrame in that System reads its own dump back.
  The Rust repository's `c-library-quirks.md` lists this as resolved upstream in b4457da9, after the pin, but the pinned C already holds the fix (3b1f3f5a, "fluxframe: read the System name it writes for per-wavelength surface brightness").
- Rust: `FluxSystem::parse` reads both names and writes `SFCBRW`, as C at the pin does.
- Java: as C.

### The SpecVal comparison of `MakeFluxMapping`

- C: the two SpecVals, each converted to the result's density system, must satisfy `astEQUALS( specval_in, specval_out, 1.0E8 )`: a difference of no more than the larger of 1e8 times DBL_EPSILON times the sum of their magnitudes, and 1e-12.
- Rust: allows 1e8 times DBL_EPSILON times the larger of their magnitudes and 1, which is about half C's width for large values and wider than C's for values below 1.
- Java: as C.

### FluxFrame Overlay onto a Frame of another class

- **C quirk**: when the template has its System set, `Overlay` (fluxframe.c) clears the System and AlignSystem of the template itself, overlays the Frame attributes, and sets the System and AlignSystem again with the values they had.
  The template's AlignSystem is left set, to its default if it was not set, and when clearing the System changes it, FluxFrame's `ClearSystem` and `SetSystem` clear the template's Label, Symbol and Title and reset its Unit to the one last used with each System, or clear it (probed through `astOverlay`).
- Rust: `fluxframe_overlay` leaves the template unchanged; `frame_overlay` transfers the System only to a result of the template's class.
- Java: as C.

### The Unit a FluxFrame records for its System

- C: `SetUnit` (fluxframe.c) records the Unit as given, trailing spaces included, as the one used with the System, while the Frame class stores the Unit without them (probed: `Unit(1)=Jy  ` dumps `UFlxdn = "Jy  "`).
- Rust: records the Unit without trailing spaces.
- Java: as C.

### A FluxFrame dump whose `SpcFr` is not a SpecFrame

- C: at `3d3f255f` `astLoadFluxFrame` kept whatever Object `SpcFr` held; since `1e1ae0fe` it refuses one that is not a SpecFrame with AST__LDERR (`astCheckLoaded`, object.c).
- Rust: as C.
- Java: as C.

### The comment of a FluxFrame's SFCBRW units in a dump

- C: at `3d3f255f` `Dump` formatted "Preferred units for <system label>" into a 50-character buffer (`fluxframe.c` `Dump`); for SFCBRW the comment is 55 characters, so it wrote past the buffer (an AddressSanitizer stack-buffer-overflow, C probe). **C bug**, fixed in `591f3f2e`, which makes the buffer large enough for the whole comment.
- Rust: writes the whole comment.
- Java: as C and Rust (`FrameCorruptInputTest.surfaceBrightnessFluxFrameDump`).

### A SpecFluxFrame dump whose components are not a SpecFrame and a FluxFrame

- C: at `3d3f255f` `astLoadSpecFluxFrame` loaded the CmpFrame and kept whatever Frames `FrameA` and `FrameB` held, which `GetSpecFrame` and `GetFluxFrame` (specfluxframe.c) later cast to a SpecFrame and a FluxFrame.
  Since `2572667b` it refuses others with AST__LDERR (`astCheckLoaded`, "The first component Frame read for a SpecFluxFrame is a Frame, which is not a SpecFrame.").
- Rust: as C.
- Java: as C.

### The default Title of a SpecFluxFrame

- C: at `3d3f255f` `GetTitle` (specfluxframe.c) formatted "<flux Label> versus <spectral Label>" with `sprintf` into a static 101-character buffer, so Labels longer than 92 characters between them wrote past it. **C bug**, fixed in `bdb3fb86`, which uses `snprintf` and so cuts the Title to the buffer; the default Domain of a CmpFrame is likewise cut to 100 characters.
- Rust: gives the whole Title, and the whole Domain of a CmpFrame.
- Java: as Rust (`FrameCorruptInputTest.longLabelInASpecFluxFrame`, `longDomainOfACmpFrame`).

### SpecFluxFrames whose SpecFrames do not convert

- C: `MakeMap2`, `MakeMap3`, `MakeMapF` and `MakeMapI` (specfluxframe.c) find each component conversion with `astConvert`, which returns NULL when the Frames do not convert (SpecFrames in different Domains, say), so `MakeSFMapping` gives no match and the SpecFluxFrames do not convert.
  `MakeSFMapping` gives a UnitMap when both components are `astEqual` (specfluxframe.c:1141-1163).
- Rust: `make_map2`, `make_map3`, `make_map_f` and `make_map_i` (`frames/specfluxframe.rs`) call `make_spec_mapping` and `make_flux_mapping` directly; `make_spec_mapping` (`frames/specframe.rs`) runs no Domain check and turns no Mapping into an AST__BADUN error.
  Its comment calls the `astEqual` short-circuit a deliberate divergence from C, which it is not for the pinned C.
- Java: as C (`SpecFluxFrameTest.spectralDomainsThatDifferDoNotConvert`).

### Casting between a CmpFrame and a SpecFluxFrame

- C: at `3d3f255f` `Cast` (cmpframe.c) copied a CmpFrame or SpecFluxFrame as an instance of any class of the CmpFrame family, a subclass included (`astCastCopy`), so a plain CmpFrame template that matched no SpecFluxFrame (the CmpFrame `ConvertX` gets from matching a SpecFluxFrame against a FluxFrame or SpecFrame) was cast into a SpecFluxFrame holding copies of its components, whose `Match` reached `MakeSFMapping`, and one of more than two axes was matched as if it had two, reading beyond the lists of matching axes.
  `Cast` also compared the classes through CmpFrame's own `class_vtab`, which was initialised only when a plain CmpFrame was first made (a crash fixed in `58f5de2f`).
  Since `55cd143d` the cast is made only into the class of the CmpFrame or a class it is derived from, so a SpecFluxFrame is still cast into a plain CmpFrame, but a plain CmpFrame is not cast into a SpecFluxFrame, and a FluxFrame or SpecFrame that does not match a SpecFluxFrame directly finds no conversion; frameset.c and region.c `Cast` have the same check.
- Rust: SpecFluxFrame has no `cast`, and `CmpFrame::cast` in `frames/cmpframe.rs` copies a CmpFrame only into a CmpFrame, so neither becomes the other and these conversions find nothing, as in C now.
- Java: as C (`CmpFrame.cast`, `FrameSet.cast`; `CastCTest`, from `testcast.c`, and `SpecFluxFrameTest`, whose conversions `src/test/resources/probes/specflux_probe.c` gives).

### `astNormBox` on a CmpFrame whose axes are permuted

- C: at `3d3f255f` `NormBox` (cmpframe.c) applied the caller's Mapping to a position in the CmpFrame's external axis order, through a PermMap made with a null `inperm`, and then inverted that PermMap to bring the outputs back; but the inverse of a PermMap made with a null `inperm` copies each coordinate to the same position, so the outputs stayed in the external order and each component tested the outputs on the axes that come first. **C bug**, fixed in `b73010f9`, which gives the PermMap the inverse permutation, so each component sees its own axes and, in the case below, the SkyFrame widens the box to take in the pole.
  On a CmpFrame(SkyFrame, TimeFrame) whose axes are permuted to (time, latitude, longitude), a Mapping that keeps the north pole and ignores the time axis gives the SkyFrame (bad, pi/2) for its pole, so the box is not widened (probe `src/test/resources/probes/frame_line_probe.c`, case `normbox_cmpframe_permuted`).
  A Region gives either all bad outputs or its inputs unchanged, so only a negated Region (whose outputs for the component's probe position carry the bad values on the other component's axes) is affected.
- Rust: `norm_box` (`frames/cmpframe.rs`) takes a predicate, not a Mapping, and asks it whether the position is inside, so it has no outputs to put back in order, and a predicate that accepts the position widens the box.
- Java: as C since `b73010f9` (`CmpFrame.normBox`; `NormBoxTest.aPermutedCmpFrameAsksEachComponent`, against the probe regenerated at `51123135`).

### `astFrameGrid` counts beyond the range of `int`

- C: at `3d3f255f` `FrameGrid` (frame.c) assigned each axis's tick count, `ntick0*(ubnd-lbnd)/gmean`, to an `int` without a range check, and multiplied the counts in `int`; an axis of zero width made the geometric mean zero, so the count of another axis of the same unit was infinite and its own a NaN, and the conversions were undefined (on AArch64 the product wrapped to -2, AST__NPTIN; a 3-D box wrote more points than its PointSet held).
  `FrameGrid` (skyframe.c) likewise converted `0.5 + (hilat-lolat)/lat_size` to the number of parallels, which is infinite for a box of zero width in longitude: on AArch64 C walked 2^31 parallels (about 30 seconds) before finding no point. **C bug**, fixed in `3bf19b0e`.
  Since then an axis of zero length is left out of the geometric mean and given two ticks, the counts and their product are found as doubles, and a grid of more points than a PointSet holds is AST__ATTIN, "astFrameGrid(Frame): The supplied bounds and grid size (30) need a grid of more points than can be created." (cmpframe.c `FrameGrid` makes the same check of the product of its components' grids); a SkyFrame uses at most twice as many parallels as samples, plus two, and a parallel of no length gets no samples.
  `FrameGrid` (frame.c) reports bad bounds only when both bounds of an axis are bad, which looks deliberate: `AST__BAD` (-DBL_MAX) is also a usable lower bound for an axis with no lower limit.
- Rust: as C since its sync of `3bf19b0e`.
- Java: as C (`Frame.frameGrid`, `SkyFrame.frameGrid`, `CmpFrame.frameGrid`; `RegionHardeningCTest.grids`, from `testregionhardening.c`, and `FrameGridTest`, against the probe regenerated at `51123135`).
  The grid of a sky Box with no height has two parallels of 15 samples each in exact arithmetic, and the truncation of the computed count, which the last bit of `cos` decides, gives 14 with C's library and 15 with `java.lang.Math`.

### TimeFrame `Centre` for a date Format

- C: `Centre` (timeframe.c) formats the dates one gap below and one gap above the value, finds the first numeric field that differs, sets that field and every later one to zero in the lower date, and reads the text back.
  A day of zero is the last day of the previous month, so a gap of a day centres 2012-03-14 on 2012-02-29 (MJD 55986); a month or a year of zero is not a date, so C uses the Frame's `Centre`, which rounds the value to a multiple of the gap (56010 for a gap of 30 days).
  **C quirk** ("TimeFrame `Centre` zeroes a calendar field that has no zero" in the Rust port's `docs/issues/c-library-quirks.md`).
- Rust: by decision (2026-11-24) starts a day at 1, sets later fields to their lowest values (1 for the month and day, 0 otherwise), and when the month or year differs takes the start of that unit inside the window, in the later date: 55987 and 56018 for the two examples.
  It uses the magnitude of a negative gap, so that the lower date is the one a gap below the value; C, which subtracts the gap as it is given, takes the later date as the lower one.
- Java: as Rust (`TimeFrame.centre`; `PlotFrameMethodsTest.centreMatchesTheCLibrary`, whose `CENTRE_EXCLUDED` names each case that differs from C, and `FieldsCTest.centre`, where two of the `check_centre` calls of `testfields.c` use these values).

### CmpFrame `Centre` lends the Format of the axis itself

- C: `Centre` (cmpframe.c) lends a component the Format `astGetFormat( this, axis )` gives after `axis` has become the number in the component, so for an axis of the second component it is the Format of an axis of the first.
  **C bug** (`docs/c-library-bugs.md`).
- Rust: lends the Format of the axis itself.
- Java: as Rust (`CmpFrame.centre`; `PlotFrameMethodsTest.cmpFrameCentreLendsTheFormatOfTheAxisItself`).

### A gap that cannot be made nice

- C: `AxisGap` (axis.c) turns `absgap/b` into an `int`, where `b` is the power of ten at the gap's most significant digit, whatever the gap is.
  A gap that is NaN or infinite, or so small that its power of ten underflows to zero, makes the ratio NaN or infinite, which is undefined; `AST__BAD` (-DBL_MAX) is not tested for and gives an infinite gap.
- Rust: reports AST__BDPAR for such a gap, and gives the infinite gap for `AST__BAD` as C does.
- Java: as Rust (`Axis.axisGap`; `PlotFrameMethodsTest.gapThatCannotBeMadeNiceIsAnError`).
- C's conversion is a **C bug** with an out-of-bounds read of its tables (`docs/c-library-bugs.md`, "`AxisGap` converts a NaN to an `int` and reads its table before the start").

## Regions

### The default uncertainty of a Region that moves

- C: a Region builds its default uncertainty once (region.c `GetUncFrm`) and keeps it until an uncertainty is set or cleared; `ResetCache` leaves it, so a Box moved by `astRegCentre` is still widened, where it has zero width, by the uncertainty made where it was. **C quirk.**
- Rust: discards the default uncertainty whenever the Region changes (`RegionData::invalidate_cache`), and `test_box_region.rs` pins that.
- Java: as C; `BoxRegionTest.defaultUncertaintyFollowsAMovedBox` takes its values from `src/test/resources/probes/region_defunc_probe.c`.

### Setting an axis attribute on a Region that is not Adaptive

- C: `RegSetAttrib` moves the setting to the base Frame axis the current Frame axis feeds only when `sscanf( setting, "%[^(](%d)= %n%*s %n" )` reads the whole setting, so a value holding white space, such as `Label(1)=Right ascension`, is set on the base Frame axis of the same number even when the axes are permuted. **C quirk.**
- Rust: always moves the setting to the base Frame axis.
- Java: as C (`Region.regSetAttrib`).

### Protected Frame setters of a Region

- C: region.c's `SetEpoch`, `SetObsLat` and `SetObsLon` pass the internal value to `astSetD` on the encapsulated FrameSet, which reads it as a year or as degrees. **C bug.**
- Rust: has no string route.
- Java: the package-private `setEpochMjd` sets `MJD <value>` on the FrameSet, which keeps the FrameSet's integrity; `setObsLatValue`, `setObsLonValue` and `setObsAlt` set the FrameSet's current Frame directly.
  No public method reaches them.

### A Region read from a dump with an uncertainty or Frame of another class

- C: at `3d3f255f` region.c `astLoadRegion` read the `Unc`, `Frm` and `FrmSet` items with `astReadObject` and used them as a Region, a Frame and a FrameSet without checking their classes, so a corrupt dump holding an Object of another class there was used as one of those. **C bug**, fixed in `8078ddd8`.
  Since then each is checked with `astCheckLoaded` (AST__LDERR, "The Frame read for a Circle is a UnitMap, which is not a Frame."), the uncertainty must have the axes of the base Frame, `astSetRegFS` refuses a Frame without an axis for each coordinate of the points (AST__REGIN), and each class checks the points it needs (`astCheckLoadedPoints`: Box, Circle and Interval two, Ellipse three on two axes, Polygon at least one on two axes, PointList at least one), and Prism, CmpRegion and Stc their component Regions and their axes, and CmpRegion its operator.
- Rust: as C.
- Java: as C.

### A value in the Frame part of a Region's dump that needs the current Frame

- C: region.c `astLoadRegion` loads the Frame part of the description, which describes the current Frame, before it reads the FrameSet.
  At `3d3f255f` a System value in that part was looked up in the FrameSet before it existed. **C bug**, fixed in `8078ddd8`: `SystemCode` (region.c) recognises no System while there is no FrameSet, so the load fails with AST__ATTIN, "Invalid System description".
  frameset.c is unchanged: a FrameSet's System value there is looked up in a current Frame that does not exist, which `ValidateFrameIndex` reports as AST__FRMIN ("Invalid or corrupt FrameSet - the Current Frame index (0) is outside the range 1 to 0.") before the AST__ATTIN.
- Rust: not examined.
- Java: as C for a System or AlignSystem value (`Region.systemCode`, `FrameSet.validateFrameIndex`); any other value that asks a Region for its axes before its FrameSet is read is AST__BADIN, saying that the current Frame has not yet been read (`Region.getNaxes`), which no dump C writes holds.

### The grid over an unbounded Region (`RegGrid`)

- C: region.c `RegBaseGrid` returns no PointSet, and reports no error, for an unbounded Region, and `RegGrid` then passes the null pointer on to `astClone` or `astTransform`. **C bug.**
  `astGetRegionMesh` tests Bounded first and reports `AST__MBBNF`, so only the library's own callers reach it.
- Rust: not examined.
- Java: `AST__MBBNF`, in the words of `astGetRegionMesh`'s error (`Region.regGrid`).

### Picking axes of a Region in `MapRegion`

- C: since `07517ca8`, region.c `MapRegion`, given a Mapping with fewer outputs than inputs, uses the Region's axes that the outputs need, picked with `astPickAxes`, only when they are a Region; when they are a Frame (one axis of a Circle), it uses the whole Region and the whole Mapping.
  Before, it used the Frame as a Region.
- Rust: as C (`reg_map_region`).
- Java: as C (`Region.mapRegionInto`); `RegionMapRegionDropAxisTest.circleMatchesC` takes the mapped Circle and its masks from `src/test/resources/probes/region_mapregion_drop_axis_probe.c`, and `RegionHardeningCTest.fewerAxes` (`testregionhardening.c`) checks the masks of a Box, a Circle and a PointList.

### Releasing the split Mapping twice in `MapRegion`

- C: since `07517ca8`, region.c `MapRegion`, given a Mapping with fewer outputs than inputs whose inverse leaves the axes it drops bad, such as `PermMap(2, {1,0}, 1, {1})`, releases the Mapping `astMapSplit` gives once, inverts a copy of it rather than the Mapping itself (which `astMapSplit` may return), and puts the caller's Mapping's Invert attribute back even after an error.
  Before, it released that Mapping twice, so `astMapRegion`, and so `astMask<X>` of a Box, failed with `AST__OBJIN` and left the caller's Mapping inverted, and PointList's `Mask<X>` went on to read the Region that was not made (fixed in `8b86f10a`).
- Rust: `reg_map_region` has no second release, so it takes the branch as C does.
- Java: as C (`Region.mapRegionInto`, which works on a copy of the Mapping); `RegionMapRegionDropAxisTest` pins the mapped Regions and the masks from `src/test/resources/probes/region_mapregion_drop_axis_probe.c`.

### Casting a Region into the class of another Region (`Cast`)

- C: at `3d3f255f` region.c `Cast` copied a Region as an instance of the class of any Region given to it, with `astCastCopy`, without checking that the Region was of that class or of a subclass of it: a Box cast into the class of a Circle was a Circle holding a Box's values, and between the Stc classes, which are siblings, the copy of a smaller StcSearchLocation cast into an StcObsDataLocation read past its end. **C bug**, fixed in `55cd143d`: the cast is now made only into the class of the Region or a class it is derived from, and gives a null pointer otherwise, as the function's prologue and object.c's generic `Cast` say.
  `Cast` compared the classes through its own `class_vtab`, initialised only when a Region of the class Region itself was made, so the comparison followed a null class identifier until a Region description had been read (fixed in `58f5de2f`).
- Rust: not examined.
- Java: as C (`Region.cast`; `CastCTest`, from `testcast.c`, and `StcProbeTest`): a copy when the Region is an instance of the class of the Region given, null for any other class.
  C's cast into the class of a parent is defined, and is not followed: the copy keeps its own class; jniast's Stc is abstract, so no concrete Region class of this library is a parent of another, and the copy is always of the class of the Region given.

### An Stc's transformation sets Negated on its encapsulated Region

- **C quirk**: `Transform` and `GetBounded` (stc.c) set the encapsulated Region's Negated attribute to the value it already has with `astSetNegated`, around the call and again after it, so it is left set; an Stc reads Negated from its encapsulated Region (stc.c `TestNegated`), so `astTest( stc, "Negated" )` is true once the Stc has transformed points or been asked whether it is bounded, and so is that of a copy (probe `src/test/resources/probes/stc_probe.c`, cases `used_plain` and `used_bounded`).
  The dump, which writes `Negate` only when it is 1, and `astEqual`, which compares the values, are unchanged.
- Rust: transforms with the encapsulated Region as it is, so Negated stays unset.
- Java: as C (`Stc.regBaseMask`, `Stc.isBoundedInner`), putting the value back even when a transformation fails, as C does.

### An Stc dump without its Region or an AstroCoords element

- C: at `3d3f255f` stc.c `astLoadStc` stored a null pointer for a missing `Region` or `Coord<n>` item and reported no error; the load or a later `astGetStcCoord` then crashed. **C bug**, fixed in `8078ddd8`.
  Since then each must be there and be of its class (AST__LDERR, "The encapsulated Region is missing from the StcSearchLocation read."), the Region must have the Stc's axes, the AstroCoords elements are read one at a time, and a Region in one must be a Region; an StcObsDataLocation's observatory position must be a PointList (`1e1ae0fe`).
- Rust: as C.
- Java: as C (`Stc(NativeNode)`, `StcObsDataLocation(NativeNode)`; `StcProbeTest`).

### An Stc of the abstract class Stc

- C: a dump that begins `Begin Stc` is read by `astLoadStc` as an Stc of the class Stc itself, which transforms points, dumps and compares like any other (`src/test/resources/probes/stc_probe.c`, case `begin_stc`).
- Rust: no loader for the class name Stc, so the read fails.
- Java: jniast's `Stc` is abstract, so no Object can be of that class alone; the read fails with `AST__LDERR` (`ObjectRegistry.load`).

### The axis ends of an AstroCoords Error Ellipse fitted to a Circle

- C: an AstroCoords Region in another SkyFrame is mapped into the Stc's Frame and simplified (stc.c `MakeAstroCoordsKeyMap`), so a small Circle becomes the Ellipse that best fits its mapped mesh (ellipse.c `astBestEllipse`); on a near-circle the direction of the fitted axes, and so the ends of the axes the Ellipse is defined by, follow from the last bits of the mesh.
- Rust: compares the Ellipse's values exactly on the platform its C values were taken on and leaves them out elsewhere (`ERROR_ELLIPSE_LICENSED` in `tests/test_region_stc_oracle.rs`).
- Java: `java.lang.Math` puts the axis ends about `2e-5` from C's on this platform; `RegionStcOracleTest` leaves out their values from the `sky` and `sky_coord` dumps on every platform and compares the centre within `1e-12`.
  It compares the two half-lengths instead, within bounds worked out from `bestEllipse`'s arithmetic: the primary within `1.5e-13`, from the parabola's vertex lying at most a quarter of the rounding spread of the mesh distances above the largest; the secondary within about `1.1e-12`, the sum of three parts: C's rounding at C's direction, propagated to first order (C's axis, oracle data, lies far from every mesh point); the difference between the two directions in the systematic offset the sphere's curvature gives it (`R^3 / 18`, about `5.6e-14` above the primary on both platforms); and this platform's rounding at its own direction, bounded after the fact from the fit's own per-point values, which the test recomputes and checks against the dumped Ellipse bit for bit, so that nothing is assumed about how close this platform's axis lies to a mesh point.

### A value holding `%` set on an Adaptive Region

- C: since `ba6a0a62` and `27beb5a0`, region.c `SetAttrib` passes a setting of a Frame attribute on an Adaptive Region to `astSet( this->frameset, "%s", setting )`, with each comma in the value made a carriage return and the value put in quotes, which `astSet` reverses, so the FrameSet is given the value as the Region was.
  Before, the setting was the format of `astSet`, so `Format(1)=%10.3f` stored `     0.000`, and it was read as a list of settings, so a Title of `Sky, Domain=NEW` became `Sky` and changed the Domain.
- Rust: has no string route for a Region (its attribute-strings layer has no Region classes).
- Java: as C (`Region.setAttrib`; `RegionAttributeValueTest`, `RegionHardeningCTest.attributes`).

### Bad and non-finite coordinates of a Box

- C: `astInitBox` rejects a coordinate equal to `AST__BAD` (`AST__BADIN`) and accepts NaN and the infinities.
- Rust: rejects `AST__BAD` and NaN, and accepts the infinities.
  `check_box_points` (`box_region.rs` 83-90) refuses `v == BAD_VALUE || v.is_nan()`, under the port's rule that a NaN input is bad (its quirk "C treats a NaN input as a number, not as a bad value", `c-library-quirks.md` 2720-2728).
- Java: as Rust: the public constructor rejects `AST__BAD` and NaN with C's message and accepts the infinities, by the user's decision (`RegionInfiniteTest`, against `probes/region_infinite_probe.c`); a position given to the Box with a NaN is bad, as for every Region.
  The Boxes the library makes for itself (`Box.internal`: a default uncertainty, a grid's or a mesh's Box, a Region mapped or simplified into a Box) reject only `AST__BAD`, as C's do, so a Box over NaN bounds can come from `getUnc`, `mapRegion` or `simplify` ("Regions whose extent overflows").
  What a Box with an infinite coordinate then gives, against C, is in "Regions with a coordinate at infinity".

### Regions whose extent overflows

- C: a Region reaching ±1.7e308, such as a Box, an Interval, a PointList, a Polygon or an Ellipse, or a Box mapped by a ZoomMap of 100 to bounds that overflow, has a default uncertainty (region.c `GetDefUnc`) over bounds that are infinite or not a number, since the width of its bounding box overflows; `astInitBox` accepts it.
  Its overlaps with a unit Box both ways, its overlap with itself, its mapping by a ZoomMap of 2 (bounds -inf, -inf, NaN, NaN) and its simplification go on with those values (`probes/region_overflow_probe.c`).
- Rust (a scratch program at `c767069a`): its Box and Interval give C's overlaps with a unit Box both ways (3 and 2) and with themselves, its PointList C's (1 both ways), its Polygon `AST__INTER` ("cannot determine the overlap") both ways where C gives 1, and mapping any of them by a ZoomMap of 2 gives `AST__NODEF`, where C gives the Region; its Box refuses a NaN coordinate (`box_region.rs` 89), but the Boxes here have finite corners; its Ellipse reaching 1.7e308 is made, but every use of it fails with `AST__BADIN` "The supplied points do not determine an ellipse", as its `cache` refuses a half-axis that is not finite (`ellipse.rs` 609), where C and Java use it.
- Java: the internal Boxes accept those values as C's do, so the bounds, default uncertainty, the Region's overlap with another Region and with itself, its mapping and its simplification are C's (`RegionOverflowTest`), where before the default uncertainty was refused with `AST__BADIN` and every use of it failed.
  Two uses still differ:
  - the overlap of another Region with it (C gives 2 for the Box, Interval and mapped Box, 1 for the PointList and Polygon), the overlap of the Interval and of the Prism with themselves (C: 5), and the Prism's uncertainty, fail with `AST__NODEF`, since mapping the default uncertainty, whose centre is a NaN, even through a UnitMap, gives bad values ("Infinite input coordinates");
  - mapped by a ZoomMap, the Ellipse's bounds are each `AST__BAD` (-1.797e308, the most negative double) where C's are NaN: the mapped Ellipse keeps the empty base Frame box it found from its mesh of NaN points (`DBL_MAX` below, `-DBL_MAX` above), which C maps through the ZoomMap of 2 to infinities and then NaN bounds, and which Java's Mapping makes bad ("The bounds of a mapped Interval with no limit on an axis").
  The Ellipse's overlaps and simplification, which remake it as a Circle or an Ellipse, are C's now that those the library makes for itself refuse only `AST__BAD` (they failed with `AST__BADIN` before).
  None gives `AST__INTER`, another exception or a hang.

### Negating a Region in place to test overlap or to mask

- C: region.c `OverlapX` negates the first Region with `astNegate` and back again to compare its negation with the second; `astNegate` sets Negated, so afterwards Negated is set (to its old value) and what the Region kept about its boundary is discarded.
  Before `34af2037`, `Mask<X>` did the same to the Region it masks with when it masks the inside, which with no Mapping is the Region given; it now classifies the pixels by the Region as supplied, never negating it, so a mask leaves the Region's Negated as it found it.
  cmpregion.c negates a component in place in the same way to mesh an OR and to test its boundary (`RegBaseMesh`, `RegPins`), and prism.c to find whether a Prism is bounded (`GetBounded`).
  After an error between the two negations, the second does nothing (the status is bad), so the Region or component is left negated.
- Rust: compares and masks with a negated copy, leaving the Region alone.
- Java: as C (`RegionOverlap.overlap`); `RegionOverlapMaskProbeTest` pins the Negated flag from `src/test/resources/probes/region_overlap_mask_probe.c`, and `MaskBoundaryCTest` checks that a mask leaves Closed and Negated as it found them.
  After an error, Java restores Negated (in `finally`) where C leaves the Region or component negated.

### The negated copy of an Adaptive Region after a change of coordinate system

- C: region.c `GetNegation` keeps a negated copy of the Region until `ResetCache`, but a Frame attribute set on an Adaptive Region goes to `astSet` on the encapsulated FrameSet with no `ResetCache`, so the copy keeps the old coordinate system: after a SpecFrame Box changes from System FREQ to WAVE, its negation is still in FREQ.
  A Region that is not Adaptive discards the copy (`RegSetAttrib`).
  Only cmpregion.c uses the copy. **C quirk.**
- Rust: makes a new negated copy each time (`negated_copy`).
- Java: as C (`Region.getNegation`); `RegionOverlapMaskProbeTest.keptNegationMatchesC` takes its values from `src/test/resources/probes/region_overlap_mask_probe.c`.

### Widening the box around a Region with no boundary mesh in `OverlapX`

- C: since `3b775b35`, when the first Region has no boundary mesh, region.c `OverlapX` finds the bounds of the other Region's mesh in the first Region's current Frame, where `BndBaseMesh` needs them, and doubles them there.
  Before, it found them in the first Region's base Frame, in arrays with an element for each base Frame axis, and doubled as many as the Region has current Frame axes, writing beyond them when it has more.
- Rust: as C.
- Java: as C (`RegionOverlap.overlap`; `RegionHardeningCTest.overlaps`, a half-line mapped into two dimensions and a Box).

### A grid box beyond the `int` range in `Mask<X>`

- C: since `64c4401a`, region.c `Mask<X>` compares each bound of the Region's bounding box in grid coordinates, rounded and widened by two pixels, with the bounds of the array as a `double`, and converts it to an integer only if it falls within the array; a box that does not reach the array on an axis is null.
  Before, it converted each bound with `(int)round( bound ) + 2`, which for a bound beyond the `int` range is undefined and could overflow, giving an empty box: masking the inside of the Interval x >= 3 on pixels 1 to 10 set none, and the Box from (-1, -1) to (1, 1) through a ZoomMap of 1e12, masked outside, set all 16 pixels of a 4 by 4 grid.
  pointlist.c has a `Mask<X>` of its own, which finds the pixel of each point and makes no grid box.
- Rust: as C.
- Java: as C (`RegionMask.mask`); `IntervalTest.masksMatchC` pins the Interval from `src/test/resources/probes/region_null_interval_pointlist_probe.c`, `RegionOverlapMaskProbeTest.gridBoundsBeyondTheIntRangeMatchC` the Box from `src/test/resources/probes/region_overlap_mask_probe.c`, and `RegionHardeningCTest.masks` the cases of `testregionhardening.c`.

### Non-finite limits of an Interval and coordinates of a PointList

- C: `astInitInterval` takes `AST__BAD` as a missing limit and any other value as a limit, NaN and the infinities included; `astInitPointList` keeps every value as given.
  An Interval with an infinite limit is a box whose centre is not a number, so it holds no position, and its bounds hold the infinite limit; with its other limit missing it holds what is within the infinite one.
- Rust: as C for an infinity since `0769c947` (`test_interval.rs`); a NaN is bad.
- Java: as Rust: an infinite value is kept (`RegionInfinitePointTest.anInfiniteValueOfAnIntervalOrPointListIsAValueAsInC`), and a NaN limit is a missing one and a NaN coordinate of a PointList is `AST__BAD`, which C's code then handles as it handles `AST__BAD`.

### A point with a bad value tested against a negated Interval with a limit missing

- C: interval.c `Transform` looks at the axes in turn, and a negated Interval that is not a Box keeps a point as soon as a value fails the limits of its axis, so a point is kept, bad value and all, if the bad value is on a later axis than that, and is bad if it is on an earlier one.
  A NaN is a number that fails no limit, so the next axis is looked at, and a point kept for that keeps its NaN: of the negated Interval 0 to 1 by y >= 0, (`AST__BAD`, -1) is bad and (NaN, -1) is kept.
- Rust: a point with a bad value or a NaN is outside (`RegionGeometry::reg_base_mask`), so (5, `AST__BAD`), which C keeps, is bad on both axes.
- Java: as C for a bad value, and a NaN is one, as in every Mapping (`Interval.regBaseMask`); `IntervalTest.aBadOrNanValueOfANegatedIntervalIsBadAsInC` takes its values from `src/test/resources/probes/region_null_interval_pointlist_probe.c`.

### A point with a bad value tested against a PointList

- C: pointlist.c `Transform` passes the points through the PointList's uncertainty, negated and centred on each of its points in turn, and then looks at the first axis alone of the result: a point whose first value is bad is kept as given by a PointList that is not negated (so that `astPointInRegion`, which looks at the first good value, finds (bad, 2) inside the PointList (1, 2), (3, 4)), and one whose first value is good and outside every uncertainty is kept, bad values and all, by a negated PointList. **C quirk.**
- Rust: a point with a bad value is outside, and `test_pointlist.rs` (`point_with_bad_value_not_inside`) pins that.
- Java: as C (`PointList.regBaseMask`); `PointListTest.pointWithBadValueIsAsCLeavesIt` takes its values from `src/test/resources/probes/region_null_interval_pointlist_probe.c`.

### Whether a set of points is the boundary of a PointList (`RegPins`)

- C: since `59aaa1be`, pointlist.c `RegPins` allocates an `int` for each element of the mask it returns, and its second test, which checks that each of the PointList's points is near one of the points given, looks at every point of the PointList.
  Before, it allocated one byte for each element, so that `astOverlap` of a PointList and a Box wrote beyond the mask, and looked at as many of the PointList's points as there were points given, reading beyond its points when given more.
  So a PointList of points of which the other PointList holds only some is not on its boundary, and `astOverlap` of the PointList (1, 2), (3, 4) and the PointList (1, 2) now fails (see "The overlap of a PointList and a PointList holding some of its points").
- Rust: holds the mask correctly and looks at every point of the PointList.
- Java: as C (`PointList.regPins`); the PointList's current Frame and Negated are left as they were.
  `PointListTest.overlapsMatchC` and `CmpRegionTest.pointListComponentGivenMorePointsThanItHasMatchesC` compare with `src/test/resources/probes/region_null_interval_pointlist_probe.c` and `src/test/resources/probes/region_compound_probe.c`.

### The overlap of a PointList and a PointList holding some of its points

- C: region.c `OverlapX` makes a PointSet of the mesh points of the second Region that are not on the boundary of the first; when the second PointList holds only some of the first's points, all its points are on the first's boundary though the boundaries differ, so the PointSet has no points, and `astOverlap` fails with `AST__NPTIN`. **C bug** (`docs/c-library-bugs.md`).
- Rust: makes an empty PointSet and goes on.
- Java: as C (`RegionOverlap.subMesh`; `PointListTest.overlapsMatchC`, probe case `pointlist_subset`).

### The bounding box of a PointList (`RegBaseBox`)

- C: since `9b5a63a6`, pointlist.c `RegBaseBox` keeps one bound for each base Frame axis; before, it allocated one for each current Frame axis and filled one for each base Frame axis, writing beyond them when there were more base Frame axes.
- Rust: one element for each base Frame axis.
- Java: as C, as it already was (`RegionHardeningCTest.axes`).

### The overlap of a PointList and a Box that holds some of its points

- C: region.c `OverlapX` meshes the boundary of one Region and transforms the mesh through the other; when no mesh point is inside, it decides between "apart" and "one inside the other" by whether more than half the points of the first Region's own mesh are inside the second.
  For the PointList (1, 2), (3, 4) and the Box (0, 0) to (2, 3), which holds only the first point, `astOverlap` gives 4 (partial overlap) with the Box first, from the mesh of the PointList, its two points, one inside the Box and one outside.
  With the PointList first it gives 1 (apart): the mesh of the Box is all outside the PointList, and of the PointList's own mesh one point of two is inside the Box, which is not more than half. **C quirk.**
- Rust: as C (`regions/overlap.rs`).
- Java: as C (`PointListTest.overlapsMatchC`, probe case `pointlist_across_box`).

### The bounds of a NullRegion with more base than current Frame axes

- C: since `9b5a63a6`, nullregion.c `GetRegionBounds` writes a lower bound of 1 and an upper bound of -1 for each current Frame axis, the arrays the caller makes; before, it wrote one for each base Frame axis, beyond the arrays when there were more base Frame axes.
- Rust: as C.
- Java: as C (`NullRegion.regionBounds`; `NullRegionTest.boundsWithMoreBaseThanCurrentFrameAxesHaveOneForEachCurrentFrameAxis`, `RegionHardeningCTest.axes`).

### Moving an Interval (`RegCentre`)

- C: since `b222d947`, interval.c `RegCentre` moves the equivalent Box, takes the new limits from it and gives them to the limits the Interval keeps for `RegBaseBox`, and discards what the Region keeps about the old position; the bounds of an Interval uncertainty, which `astSetUnc` moves to the Region's first point, are then those at its new position.
  Before, the kept limits stayed where they were: the uncertainty of the Box (0, 0) to (10, 10) set to the Interval (-0.1, -0.1) to (0.1, 0.1) still had those bounds.
- Rust: as C.
- Java: as C (`Interval.regCentre`); `IntervalTest.anIntervalUncertaintyIsMovedWithItsBounds` takes its values from `src/test/resources/probes/region_null_interval_pointlist_probe.c`, and `RegionLogicCTest.moves` checks `testregionlogic.c`'s.

### The overlap of two Intervals with an axis each other's negation

- C: since `bc374b82`, interval.c `Overlap`, combining the codes of the axes, takes an axis whose limits are each other's negation (code 6) to make the Intervals each other's negation if no other axis has a limit in either, and otherwise to make them apart (1).
  Before, it indexed its 5 by 5 table of combined codes with 6, beyond its end, when the Intervals had more than one axis.
  For one axis C gives 6, as before (probe case `interval_excluded_negation`); two Intervals whose limits are each other's negation on one axis and equal on the other give 1 in both orders (probe cases `interval_negation_on_first_of_two_axes` and `interval_negation_on_second_of_two_axes` of `src/test/resources/probes/region_null_interval_pointlist_probe.c`).
- Rust: as C.
- Java: as C (`Interval.overlapWith`; `IntervalTest.overlapsMatchC`, `IntervalTest.limitsEachOthersNegationOnOneOfTwoAxesMatchC`, `RegionHardeningCTest.overlaps`).

### The bounds of a mapped Interval with no limit on an axis

- C: region.c `GetRegionBounds` maps the corners of the base Frame box, the largest double on an axis with no limit, through the Mapping; a ZoomMap of 2 makes them infinite, and the bounds come out infinite or NaN.
- Rust: not examined.
- Java: as C (`IntervalTest.mappedUnboundedIntervalMatchesC`).

### Moving an Ellipse (`RegCentre`)

- C: since `3046b37e`, ellipse.c `RegCentre` moves each of the three defining points by the offset from the old centre to the new, indexing them by axis and then by point, and leaves them alone when the new centre is the old one, where the offset has no direction.
  Before, it took the axis and point indices the wrong way round, reading and writing through the pointer beyond the two axis pointers, so an Ellipse given as the uncertainty of a Region crashed.
- Rust: moves each defining point by the offset from the old centre to the new.
- Java: as C (`Ellipse.regCentre`); `EllipseTest.anEllipseUncertaintyIsMovedToTheRegionMatchesC` takes its values from `src/test/resources/probes/region_circle_ellipse_probe.c`, and `RegionHardeningCTest.ellipses` checks an Ellipse moved to its own centre.

### An Ellipse whose points do not determine an ellipse

- C: `astInitEllipse` accepts such points, and ellipse.c `Cache` reports `AST__BADIN` when the Ellipse is used; since `fbac9f50` it leaves its values out of date after the error, so every use reports it; before, the second use read values never set.
  circle.c `Cache` is changed the same way.
- Rust: reports the error on every use.
- Java: as C (`Ellipse.cache`, `RegionHardeningCTest.ellipses`).

### Moving a Circle (`RegCentre`)

- C: since `b222d947`, circle.c `RegCentre` moves the centre and the point on the circumference, keeping the radius, and discards what the Region keeps about the Circle at its old position, such as its boundary mesh; the centre and radius the Circle keeps are changed, not discarded.
  Before, the bounds and boundary mesh of a Circle of more than two dimensions stayed where they were.
- Rust: discards them.
- Java: as C (`Circle.regCentre`).

### The bounds a Circle or an Ellipse finds from its boundary mesh

- C: circle.c and ellipse.c `RegBaseMesh` find the bounds of a two-dimensional Circle or Ellipse from the axis distances of its mesh points from the centre, updating the upper bound on an axis only when a point is not below the lower bound found so far (`else if`), so the first mesh point updates only the lower bounds.
  The first point of a Circle's mesh is at angle 0, the end of its radius along the second axis, so its upper bound on that axis is that of the next highest point, short by `r (1 - cos(2 pi / MeshSize))`; an Ellipse's first point is the end of its first axis. **C quirk.**
- Rust: as C (`regions/circle.rs`, `regions/ellipse.rs`).
- Java: as C (`Circle.regBaseMesh`, `Ellipse.regBaseMesh`).

### The smaller Circle of a Circle's boundary test (`RegPins`)

- C: circle.c `RegPins` makes a Circle smaller than the one tested by half the border width, with no lower limit on its radius; a negative radius places the point on the circumference the other way, giving a Circle of the radius's magnitude.
- Rust: limits the radius to zero, and does not re-centre the uncertainties on the Circle before bounding them.
- Java: as C (`Circle.regPins`).

### The best fitting Ellipse through a mesh with no point away from its centre

- C: since `3e7c4051`, `astBestEllipse` returns no Ellipse, and no error, when no mesh point is good and away from the centre; before, it read beyond its arrays.
- Rust: returns no Ellipse.
- Java: as C (`Ellipse.bestEllipse`; `RegionBestFitTest.aMeshWithNoPointAwayFromTheCentreFitsNoEllipse`, and `RegionHardeningCTest.ellipses`, a Circle mapped so that no point of its boundary is away from the new centre).

### Bad and non-finite coordinates of a Circle or an Ellipse

- C: `astInitCircle` and `astInitEllipse` reject a coordinate equal to `AST__BAD` (`AST__BADIN`) and accept NaN and the infinities; a point they work out from those given (the point on the circumference from a radius, the ends of the axes from their half-lengths and angle) is checked the same way, so a NaN worked out from an infinite value is accepted.
- Rust: the Circle builder refuses `v == BAD_VALUE || v.is_nan()` on the centre and on the circumference point, after a radius has become that point (`circle.rs` 279-282); the offset from a centre at infinity, or by an infinite radius, is a NaN, so Rust refuses a Circle given by its centre and radius whenever either is infinite, and accepts an infinite value only when the circumference point is given (form 0) and is not a NaN.
  The Ellipse refuses every value that is not finite (`is_bad`, `ellipse.rs` 466, from `cbf57267`, which presents it as C's check), infinities included; its `cache` refuses half-axes that are not finite (609), and its `calc_pars` makes the secondary half-length and angle `BAD_VALUE` when the primary is not positive.
  The NaN refusal rests on the port's rule that a NaN input is bad (`c-library-quirks.md` 2720-2728); refusing the NaN an infinite value produces is recorded nowhere in Rust (no test, no quirk) and goes against its own rule that NaN from arithmetic on infinities passes as in C (`PLAN.md` 54); and the Ellipse's refusal of infinities is a remaining instance of the `is_bad` checks Rust is replacing with C's (`b08409fa` changed the Ellipse's `reg_centre_set` and overlap box from `is_bad` to C's test), not a departure.
- Java: by the user's decision, a value given that is `AST__BAD` or NaN is refused with C's message, as Rust refuses a NaN input, and an infinite value is accepted, as C accepts it, for the Ellipse too; a point worked out from the values given is checked for `AST__BAD` alone, as C checks it, so an infinite radius or half-axis is accepted (`CircleTest.nanCoordinatesAreBadAndInfiniteOnesAreNot`, `RegionInfiniteTest`, against `probes/region_infinite_probe.c`).
  The Circles and Ellipses the library makes for itself (`Circle.internal`, `Ellipse.internal`: the larger and smaller ones of `RegPins`, the fitted ones of simplification, a NullRegion's) refuse only `AST__BAD`, as C's do.
  So Java departs from Rust for a Circle given by an infinite centre or radius, and for every Ellipse with an infinite value, which Rust refuses, as well as for NaN in C's direction.
  Java checks a NaN in the values given, Rust in the points it works out, so their messages for a NaN in an Ellipse given by half-axes and angle differ: a NaN secondary half-axis is "axis 2 ... at point 1" in Java and "axis 1 ... at point 2" in Rust, and a NaN angle "point 2" in Java and "point 1" in Rust; C accepts both.
  When the length of an Ellipse's primary axis is not a number, C's `CalcPars` leaves the secondary half-length and the angle unset and `Cache` reads them uninitialised (a C bug, `docs/c-library-bugs.md`); Java makes them NaN, which gives what C gives when the value read is positive, since each use combines them with the NaN primary half-length (C refuses the Ellipse when the value read is zero or negative, as its sanitiser build does).
  What such a Circle or Ellipse then gives, against C, is in "Regions with a coordinate at infinity".

### Regions with a coordinate at infinity

- C: a Box, Circle, Ellipse or Polygon with an infinite coordinate is made and used with IEEE arithmetic on its infinities and NaNs; C itself gives `AST__INTER` for some uses (box.c `RegBaseMesh`, "Distance around box perimeter is zero (internal AST programming error)", for a Box with an infinite side; region.c `Overlap` 7529, "cannot determine the overlap", when `astBndBaseMesh` finds no mesh; region.c `OverlapX` 7348, "Neither of the two supplied Regions ... has a finite boundary"), recorded as C bugs in `docs/c-library-bugs.md`.
- Rust: refuses most of these Regions (above); where it makes both Regions it parts from C as Java does, and two of its own bugs show (`docs/c-library-bugs.md`, the discussion note).
- Java: each Region's points, Bounded, bounds, membership, uncertainty, boundary mesh, grid, masks without a Mapping, overlaps with finite Regions, simplification, dump and read-back error are C's, including C's own `AST__INTER`s for them (`RegionInfiniteTest`, `PolygonTest.infiniteVertexMatchesC`, against `probes/region_infinite_probe.c` and `probes/region_polygon_infinite_probe.c`).
  Everything else that differs follows from "Infinite input coordinates", which makes a NaN bad in every Mapping:
  - `getRegionPoints` gives a NaN defining point (the circumference point of an infinite radius) as `AST__BAD`;
  - mapping, by a Mapping other than a UnitMap, a Region with a NaN among its defining points or its corners, masking through a Mapping, and making a Prism of it (whose bounds map each component through a UnitMap) give `AST__NODEF`, where C answers (a mask of 0 pixels, which for the Circle was 30 before `34af2037`, and the Prism's bounds), and so does another Region's overlap with a Region whose default uncertainty is centred on a NaN;
  - the overlap of two such Regions ends at region.c's "Neither ... has a finite boundary" (`AST__INTER`), since each mesh of NaN points, carried into the other's Frame, is all bad, where C, whose Mappings pass a NaN, answers 1 or reaches its "cannot determine the overlap" (`AST__INTER`) by another path.
  In a sweep, made while an infinite value was bad in every Java Mapping, of 28 calls on each of twelve such Regions and its overlaps with each (336 calls; the review's `Sweep.java` against `csweep/sweep.c` at `51123135`), C gives `AST__INTER` in 47 and Java in 93: 9 are C's status and message, 32 C's status with region.c's other message, and 52 are overlaps between two such Regions that C answers with 1; Java gives `AST__NODEF` in 6 calls where C gives `AST__INTER` (a mask through a ZoomMap of the Box with an infinite side, and that Box's overlaps with the Circle given by a circumference point at infinity), and in the masks and Prisms where C answers.
  `RegionInfiniteTest.pairsMasksAndPrismsMatchCOrTheBadNanRule` pins a case of each.
  So, once these Regions are accepted, public input reaches `AST__INTER` in calls where C answers; changing that would mean changing the rule for every Mapping.

### Bad and non-finite vertices of a Polygon

- C: `astInitPolygon` rejects a vertex with a value equal to `AST__BAD` (`AST__BADIN`) and accepts NaN and the infinities; its loader refuses only `AST__BAD` too.
  A vertex at infinity is a number to the Frame geometry, so the Polygon (0, 0), (inf, 0), (0, 1) is bounded, from (0, 0) to (inf, 1), and leaves out (0.1, 0.1), though it is inside it; its default uncertainty is centred on a NaN, `inf - inf`; its boundary mesh is its vertices, through a conversion of NaN to `int` (a C bug, `docs/c-library-bugs.md`); its grid is `AST__NPTIN`; and its dump holds `inf`, which C's reader refuses (a C bug).
- Rust: `PolygonBuilder::new` rejects `AST__BAD` and NaN and accepts the infinities, since `982a58a0` (`polygon.rs` 1065-1070, tested in `test_regionhardening.rs` 598-599); `build` and the loader refuse `AST__BAD` alone.
  The NaN refusal is deliberate, resting on the port's documented rule that a NaN input is bad (its `CLAUDE.md`, and the quirk "C treats a NaN input as a number, not as a bad value", `c-library-quirks.md` 2720-2728), though `982a58a0`'s message says C refuses it too; since `0573fd06` its Frame geometry gives C's membership for a vertex at infinity.
  While its Mappings took a value that is not finite to be bad (until `0769c947`), it gave other answers than C once the Polygon was mapped: for the Polygon above, its overlap with the Box 0 to 1 is 2 (first inside) and the Box's with it 5 (the same), where C gives 4 both ways, and mapped by a ZoomMap of 2 its bounds were (0, 0) to (0, 1.99).
- Java: as Rust at construction: `AST__BAD` and NaN are refused with C's message (`PolygonTest.nanVertexIsBad`), and an infinite value is a vertex.
  The Polygon's points, Bounded, bounds, membership (closed, open and negated), default uncertainty, boundary mesh, grid, masks, overlap with itself and with other Regions, simplification, dump and the error reading the dump back are C's, against `probes/region_polygon_infinite_probe.c` (`PolygonTest.infiniteVertexMatchesC`, and the Rust port's `infinite_vertex` in `RegionHardeningCTest.polygons`).
  The Polygon mapped by a ZoomMap has C's points, bounds and membership, but the overlap of another Region with the Polygon fails with `AST__NODEF` ("The region which results from using the supplied ... is undefined"), and the mapped Polygon is left as it is by a simplification, where C goes on with the NaNs: Java's Mappings, like Rust's, take a NaN to be bad, so the Polygon's default uncertainty, whose centre is a NaN, maps to a bad value.
  The Boxes the library makes for its own use, such as the default uncertainty, refuse only `AST__BAD`, as C's `astInitBox` does (`Box.internal`); the public Box constructor still refuses every value that is not finite ("Bad and non-finite coordinates of a Box").

### A Polygon whose edges have no length

- C: polygon.c `Cache` finds a point inside the Polygon from the edges of positive length; since `832be0e3` that point starts as the first vertex, so a Polygon of one vertex, or of vertices that coincide, has its vertex as its point inside.
  Before, the point was never set, and `Transform` drew its lines from an uninitialised value.
  `astPolygon` accepts such a Polygon, and its Bounded, bounds and defining points are defined; its boundary mesh is `AST__BADIN` ("undefined length"), and an overlap with it cannot be determined.
- Rust: the point is bad, and membership reports `AST__INTER`.
- Java: as C (`Polygon.cache`); `PolygonTest.fewerThanThreeVerticesMatchC` and `PolygonTest.coincidentVerticesMatchC` take their values from `src/test/resources/probes/region_polygon_probe.c`, and `RegionHardeningCTest.polygons` checks that two such Polygons agree.

### A Polygon with vertices near 1e308

- C: the length of an edge of the Polygon (0, 0), (1e308, 0), (0, 1e308) overflows, so the point polygon.c `Cache` keeps as inside the Polygon is NaN, which frame.c `LineDef` does not take as bad, and every position is taken to be inside the Polygon. **C bug** (`docs/c-library-bugs.md`).
- Rust: as C, by its quirks file.
- Java: as C: Frame geometry tests a coordinate only for `AST__BAD` ("Infinite input coordinates"), so `Frame.lineDef` draws the lines from the point inside (`RegionHardeningCTest.polygons`).

### A Polygon with a bad vertex read from a dump

- C: `astInitPolygon` rejects a bad vertex; at `3d3f255f` `astLoadPolygon` did not check, and `Cache` then read the length of the edge `astLineDef` could not describe, through a null pointer. **C bug**, fixed in `aa29054e`.
  Since then the loader refuses a bad vertex (AST__LDERR, "Vertex number 1 of the Polygon read has an undefined value on axis 2."), and `Cache` reports AST__BADIN ("Vertex number 1 or its neighbour has an undefined axis value.") rather than use an edge it cannot describe.
- Rust: as C.
- Java: as C (`Polygon(NativeNode)`, `Polygon.cache`).

### The line across an edge that never reaches its length (`Polywidth`)

- C: since `ec7d8586`, polygon.c `Polywidth` starts the line it draws across an edge at ten times half the edge's length or the largest double, whichever is smaller, and halves it until its end is that distance from its start or its length reaches zero; with no such length the width is undefined, and the middle of the edge is the point it gives.
  Before, the loop did not end if no length qualified, as when the edge's length overflowed, so `astPolygon` with a vertex at 1e308 hung.
- Rust: as C.
- Java: as C (`Polygon.polywidth`; `RegionHardeningCTest.polygons`).

### Points with a bad value in a Polygon's boundary test (`RegPins`)

- C: polygon.c `RegPins` marks each point found within the margin of an edge by setting it bad, then reports a point on the boundary if it is bad, so a point given with a bad value counts as on the boundary. **C quirk.**
- Rust: counts such a point as off the boundary.
- Java: as C (`Polygon.regPins`); `PolygonTest.boundaryTestsMatchC` takes its values from `src/test/resources/probes/region_polygon_probe.c`.

### A line from a sky Polygon's point inside that passes through a vertex

- C: polygon.c `Transform` counts the edges crossed by the line from the Polygon's point inside to the point tested; an edge includes its start and not its end, so a line through a vertex crosses one of the two edges there.
  Since `746873e0`, skyframe.c `LineIncludes` takes a point within `1e-10` radians of the end of a line (of more than `2e-10` radians) to be at the end, and so off the line, as it takes a point up to that distance behind the start to be on it, and keeps the cosine of the distance from the start within -1 to 1, so a point at the join of two lines is on exactly one of them.
  Before, a crossing at a vertex could be on both edges there, or neither, so a square about the north pole with its vertices at RA 0, 6, 12 and 18 hours contained positions on those meridians in the southern hemisphere.
- Rust: as C since `3a666f42`.
- Java: as C (`SkyFrame.lineIncludes`); `RegionsCTest.checkPolygonThroughVertex` (`testregions.c`) tests 72 positions on such lines, and `LineGeometryOracleTest` the line functions against `line_geometry_probe`'s values from C.

### A CmpRegion that ANDs two unbounded Regions, one inside the other

- C: since `3cce24ce`, cmpregion.c `GetBounded` takes an AND of two unbounded Regions to be unbounded, without asking `astOverlap`: when one is inside the other it is the inner Region, which is unbounded, and when they overlap partly or not at all it may be bounded or empty but has no boundary mesh.
  Before, such an AND was reported bounded when `astOverlap` found one inside the other or found them the same, and its bounds then failed with `AST__INTER`.
  A negated OR of two nested bounded Regions is such an AND.
- Rust: as C since `dff6abc4`.
- Java: as C (`CmpRegion.isBoundedInner`); `CmpRegionTest.nestedUnboundedRegionsMatchC` and `orOfCirclesMatchesC` take their values from `src/test/resources/probes/region_compound_probe.c`, and `RegionLogicCTest.cmpregions` checks `testregionlogic.c`'s.

### A point on the boundary of a negated closed CmpRegion

- C: cmpregion.c `Transform` applies a negated CmpRegion as the other operator of its components' negations (`GetRegions`), and a closed Region holds its boundary whether or not it is negated, so a point on the boundary of a closed CmpRegion is inside both the CmpRegion and its negation.
  The AND of the square [0, 1] x [0, 1] with the negation of the OR of the unit Circles about (-1, 0) and (1, 0), negated, keeps (0, 0.5), on the square's edge. **C quirk.**
- Rust: as C since `fbe70e9c`, whose `CmpRegion::reg_base_mask` applies Negated through negated copies of the components; before, it inverted the un-negated membership and so made that point bad.
  Its `test_regions.rs` `cmpregion_basic_or_negated_and_box` and `cmpregion_negated_reversal` now build C's square, [-1, 1] x [-1, 1] from a centre and a corner, as `testregions.c` does, where they gave the square by its bounds.
- Java: as C (`CmpRegion.regBaseMask`); `RegionsTest.aNegatedAndOfClosedRegionsHoldsTheirBoundary` takes the value from `src/test/resources/probes/regions_cross_probe.c`, and `RegionsTest.cmpRegionNegatedReversal` checks `testregions.c`'s values with C's square.

### The overlap of a Prism and a negated Region

- C: prism.c `Overlap` picks from the other Region the axes of each component of the Prism; region.c `PickAxes` gives the Regions it picks the Negated value of the Region they come from (`astRegOverlay`), and since `cd1ca2b7` `Overlap` clears it on them, so that the other Region's negation is allowed for once, after the pairs of components are compared.
  Before, it was allowed for twice: a Prism inside a Box and the Box's negation gave 2 and 3 (one inside the other) rather than 1, and a Prism and its own negation gave 5 one way round and 6 the other.
- Rust: as C.
- Java: as C (`Prism.prismOverlap`); `PrismTest.overlapsMatchC` takes its codes from `src/test/resources/probes/region_compound_probe.c`, and `RegionLogicCTest.prisms` checks `testregionlogic.c`'s.

### The boundary mesh of a Prism with other than its base Frame's number of axes

- C: since `9b5a63a6`, prism.c `RegBaseMesh` gives its mesh, in the base Frame, one coordinate for each base Frame axis, and reports `AST__INTER` ("The mesh for the Prism would have more points than can be created.") when its components' meshes and grids would make more points than an `int` counts.
  Before, it made a PointSet with one coordinate for each current Frame axis and filled it with one for each base Frame axis, so a Prism mapped into a Frame of more or fewer axes was written or read beyond the arrays.
- Rust: as C.
- Java: as C (`Prism.regBaseMesh`; `RegionHardeningCTest.axes`, a Prism mapped into four dimensions).

### Meshing a Region with no mesh inside a box (`BndBaseMesh`)

- C: region.c `BndBaseMesh` meshes the part of a Region's boundary inside a box as the boundary mesh of the CmpRegion ANDing the Region and the box.
  Since `93432265` it first checks that the Region or its negation is bounded, negating it in place and back to find out, and if neither is reports `AST__INTER` ("The part of the boundary of the Prism that is within a box cannot be found, since neither the Prism nor its negation is bounded."); `OverlapX`, which ignores the error, then reports that it cannot determine the overlap.
  Before, for a Region with no mesh of its own (a Prism with an open end, such as the Interval x >= 0 extruded along the Box 0 <= y <= 1, or with a negated component), cmpregion.c `RegBaseMesh` meshed it inside the bounds of the box with `astBndMesh`, which called `BndBaseMesh` with the same box again, so C recursed until the stack overflowed.
- Rust: as C.
- Java: as C (`RegionOverlap.bndBaseMesh`); `RegionOverlapTest` and `RegionHardeningCTest.overlaps` check the overlaps of such Prisms, and `RegionOverlapTest.anAndHoldingAPrismWithNoMeshCanStillOverlap` and `meshOfTheAndOfAPrismWithNoMeshIsAnError` take their values from `src/test/resources/probes/region_and_open_prism_probe.c`: the AND of the Prism above and the Circle of radius 3 about (5, 0.5) and the Circle of radius 3 about (0, 0.5) give 4 in either order.

### A second visit to `BndBaseMesh` for the same Region

- C: region.c `OverlapX`, when it cannot make a boundary mesh of the first Region, asks `BndBaseMesh` for the part of its boundary inside a box of twice the bounds of the second Region's mesh, and `BndBaseMesh` tests the Region against the box with `astOverlap`, which comes back to `OverlapX` and so to `BndBaseMesh` with a box twice the size.
  The Region's check that it or its negation is bounded passes a bounded Region with no mesh, such as a Polygon of one vertex, and since the AND of the Region and the box has a mesh only if the Region has one, every visit ends by failing: after about 1000 visits, when the box becomes infinite, or never, when the box is about the origin and keeps its size, so the stack overflows. **C bug** (`docs/c-library-bugs.md`).
- Rust: as C; the overlap of a Polygon of one vertex and a PointList of the origin overflows the stack.
- Java: refuses a second visit to `BndBaseMesh` for the Region whose overlap with the box it is testing (`RegionOverlap.bndBaseMesh`, `Region.isInBndBaseMesh`), which fails the first visit as it would fail in C, so `astOverlap` reports C's error ("The current implementation of astOverlap cannot determine the overlap between the supplied Regions") at once: `PolygonTest.coincidentVerticesMatchC` takes the error for a Circle from `src/test/resources/probes/region_polygon_probe.c`, and `PolygonTest.overlapAskingForABoxThatCannotGrowEnds` checks the PointList of the origin, which C cannot run.
  A Region with a mesh of its own never comes back to `BndBaseMesh`, so nothing else changes.

### Moving a Prism (`RegCentre`)

- C: since `b222d947`, prism.c `RegCentre` moves its components and discards what the Prism keeps about its boundary; before, its boundary mesh stayed where it was until something else reset it.
- Rust: discards it.
- Java: as C (`Prism.regCentre`).

### The MeshSize of two Regions merged in parallel

- C: `MergeBox`, `MergeInterval`, `MergeNullRegion` and `MergePointList` pass `fac_this*fac_reg*astGetMeshSize( result )`, a `double`, to `astSetMeshSize`, whose argument is an `int`, so the scaled MeshSize is truncated.
- Rust: rounds it (`merge_util.rs` `apply_merge_scaling_to`).
- Java: as C (`RegionMerge`).

### An Ellipse with a Box uncertainty mapped through a full MatrixMap and back

- C: `testregions.c` `checkEllipse` Errors 15 to 17: each mapped Ellipse has no FrameSet and the round trip overlaps the original as the same Region.
- Rust: excludes the check (`REGIONS_C_GAP_EXCLUDED` in `test_regions_c.rs`): its mapped Ellipse keeps the rotation in its uncertainty's FrameSet, and mapping back fails.
- Java: as C (`RegionsCTest.checkEllipse`).

### The order in which a Box's simplification tries the corners of a Polygon

- C: box.c `Simplify` makes the Polygon of a 2-D Box's transformed corners in clockwise order first (`right_handed` 0), then anticlockwise, keeping the first whose inside is the Box's.
- Rust: tries `right_handed` 1, the anticlockwise order, first.
- Java: as C (`Box.polygonOf`); the order matters only if both orders qualify.

### A Box whose transformed corners make no Polygon with the Box's inside

- C: since `f19880b3`, box.c `Simplify` leaves the Box as it is when neither order of its transformed corners makes a Polygon whose inside is the Box's; before, it passed the annulled (null) pointer to `astRegPins`, which reported `AST__OBJIN`.
- Rust: leaves the Box as it is.
- Java: as C (`Box.polygonOf`).

### A Circle fitted in its current Frame

- C: circle.c `Simplify` does not count a best-fitting Circle as a simplification: it is returned only if the Region-generic simplification changed the Circle, while a best-fitting Ellipse always is. **C quirk.**
- Rust: as C.
- Java: as C (`Circle.simplifyStep`).

### The limits an Interval's simplification makes unequal

- C: interval.c `Simplify` replaces an upper limit equal to its lower limit by the larger of the two times `1.0E6*DBL_EPSILON`, not by a value just above it. **C quirk.**
- Rust: as C (`regions/interval.rs`).
- Java: as C (`Interval.simplifyStep`).

### The mean limit of a best-fitting Box on the negative side of an axis

- C: box.c `BestBox` sets the clipping limit of a mean to `100*mean*DBL_EPSILON` when the values scatter less than that, which is negative for a negative mean, so no value is kept and the limit falls back to the extreme value. **C quirk.**
- Rust: as C (`regions/box_region.rs`).
- Java: as C (`Box.bestBox`).

### An uncertainty set on a Prism that does not simplify

- C: prism.c `Simplify` sets the Prism's own uncertainty on the Region it returns, which is the Prism itself when nothing simplifies, so the Prism given is changed. **C quirk.**
- Rust: sets the uncertainty on a new Region, and returns a copy of the Prism when nothing simplifies, so the Prism given is not changed (`regions/prism.rs`).
- Java: as C (`Prism.simplifyStep`).

### What removing the Regions from a Mapping gives (`RemoveRegions`)

- C: region.c `RemoveRegions` returns a copy of the Region's current Frame, for every Region class.
  A container turns a component result that is a Frame (`astIsAFrame`) into a UnitMap: cmpmap.c and tranmap.c every such component, so also a plain Frame component that did not change when the other one did; ratemap.c, switchmap.c and frameset.c only a component that changed, so a plain Frame route of a SwitchMap or a Frame used as a Mapping of a FrameSet stays a Frame.
  A CmpFrame or FrameSet that changed is a copy holding clones of its unchanged components, so they are shared with the original, and an axis Label set on one is seen in the other.
- Rust: a Region's `mapping_without_regions` returns a UnitMap, and its Frames are not Mappings, so a plain Frame component cannot arise; the copies own their components.
- Java: as C (`removeRegions`); `RemoveRegionsTest` pins each case from `src/test/resources/probes/remove_regions_extra_probe.c`.

### A FrameSet component loses its Mapping when the Regions are removed

- C: `astIsAFrame` is true of a FrameSet, so tranmap.c `RemoveRegions` turns a FrameSet component of a TranMap into a UnitMap whenever either component changed, and ratemap.c and switchmap.c turn a FrameSet component that held a Region into a UnitMap, dropping the FrameSet's Mapping: a TranMap of a FrameSet holding a ZoomMap and a Box becomes a UnitMap. **C quirk.**
  A CmpMap is not affected, since `astInitCmpMap` holds a FrameSet's Mapping in its place.
- Rust: keeps a FrameSet component, with its own Regions removed.
- Java: as C (`Mapping.frameToUnitMap`); `RemoveRegionsTest.aTranMapTurnsAFrameSetIntoAUnitMap`, `aSwitchMapTurnsAChangedFrameSetRouteIntoAUnitMap` and `aRateMapTurnsAChangedFrameSetIntoAUnitMap` pin it.

### CmpRegion `RegTrace` and `RegSplit`

- C: `RegTrace` tests the first component twice where it means both, so a CmpRegion whose second component cannot be traced claims that it can and reads positions from arrays nothing filled; `RegSplit` maps an unsplit CmpRegion through its own base to current Mapping again, and tests the Negated attribute of its components, not its own. **C bug.**
- Rust: keeps the claim and gives bad positions where C reads unfilled arrays; mirrors both `RegSplit` behaviours.
- Java: as Rust (`CmpRegion.regTrace`, `CmpRegion.regSplit`; `RegionTraceTest`); the open C bugs are in `docs/c-library-bugs.md`.

### The position at a NaN distance in `RegTrace`

- C: `RegTrace` of a Polygon, whose search along its edges a NaN distance reaches the last edge of, puts a NaN position in the Plot's array, and a Region whose base to current Mapping is a UnitMap passes a NaN through; a Mapping that is not a UnitMap turns it into whatever the Mapping makes of a NaN.
- Rust: a NaN position is bad (`traced_positions`).
- Java: as Rust (`Region.tracedPositions`; `RegionTraceTest.aNanDistanceLeavesTheListInOrder`).
  A Plot never passes a NaN distance.

### Downsizing a Polygon whose boundary crosses itself

- C: polygon.c `FindMax` finds no vertex where all are more than one unit to the left of a line, and `DownsizePoly` then uses an index that was never set (`docs/c-library-bugs.md`).
- Rust: `Segment::new` sets the index to the first vertex of the Segment.
  The Polygon (13, 9), (23, 18), (26, 15), (15, 1), (16, 10) reduced to 4 vertices becomes the vertex (15, 1) three times.
- Java: takes the vertex least far to the left (`PolygonDownsize`; `RegionOutlineOracleTest.downsizeKeepsVerticesOfACrossedPolygon`).

## FitsChan

### An equals sign in a keyword name is reported as an `astPutFits` error from every method

- C: `CheckFitsName` reports the error with the method that called it, so `astGetFitsF( fc, "A=B", ... )` reports "astGetFitsF(FitsChan): An equals sign ('=') was found before column 9 ..." (`fitschan.c:6185`).
- Rust: `FitsCard::split` in `fitschan/card.rs` always names `astPutFits`, whichever getter, setter or `astTestFits` read the name.
- Java: as C; `FitsCard.split` takes the method's name.

### Characters a card made by a FitsChan may hold

- C: stores any characters it is given in a card, warning only of an illegal keyword name (`badkeyname`) and a value whose type it cannot tell (`badkeyvalue`), and puts an Object's text, such as a Title in UTF-8, into the cards `astWrite` makes as it is (`fitschan.c` `SetFits<X>`, `Write`).
- Rust: since `00d1f4ee`, `83782cdb` and `4418cc17`, reads as C does, storing any card it is given, by `put_fits`, `put_cards`, a header, a source or a dump, but refuses with AST__BDFTS "... holds 'é' (U+00E9), but a FITS header may hold only printable ASCII characters." to make a card holding a character other than printable ASCII: a keyword name, string value or comment given to a setter (a comment as the card would keep it), and a write whose cards would hold one, which then leaves the FitsChan as it was; its `docs/issues/c-library-quirks.md` records this as "The port refuses to make a FITS card holding a character that is not printable ASCII".
  This follows the FITS standard (4.0, section 4.1.1) and `astropy.io.fits`, which reads any byte and refuses to write one that is not printable ASCII.
- Java: as Rust: lenient on read and compliant on write (`FitsCard.checkCardText`, `checkCardField`, `checkCharacters`, checked by the `setFits` setters and by `FitsChan.write` for every card it adds; `FitsCharactersTest`).
  The text of the error shows the text and the character as Rust's does, quotes, backslashes and control characters escaped (`FitsCharactersTest.theRefusedTextIsShownWithItsQuotesAndControlCharactersEscaped`), except that a character outside ASCII that Rust's tables take not to be printable, such as U+00A0, or a combining mark, is shown as it is, where Rust escapes it.
  A comment read leniently stays with its card, and a write that replaces the card with an equal value keeps that comment, as C's `SetValue` keeps it, so the write is refused, as the Rust port's is, where C writes the card with its comment (`FitsCharactersTest.aCommentReadLenientlyIsKeptByAWriteOfAnEqualValue`); a refused write puts back the cards it replaced (`aRefusedWritePutsBackTheCardsItReplaced`).

### Case and the end of a card

- C: upper-cases a keyword with `toupper` in the C locale, which changes ASCII letters only, and a card ends at a NUL, as a C string does.
- Rust: as C since `cfb06f20`, which also cut a card at a NUL; it had upper-cased every Unicode letter.
- Java: as C (`FitsCard.upperAscii`, `equalsIgnoreAsciiCase`; `FitsCard.split` ends a card at a NUL; `FitsCharactersTest.aCardEndsAtANulOrAtTheControlCharactersEndingALine`).

### Columns of a card holding a character outside ASCII

- C: a card is a string of bytes, and each column is a byte: the keyword name is the first 8 bytes, column 9 must hold the `=` of a value, and a card is padded and cut to 80 bytes; a header in UTF-8 gives a character outside ASCII as several bytes, so several columns.
  A keyword name that ends inside such a character keeps the bytes of it before column 9, which `CheckFitsName` warns of, and the setter `PutFits` hands the card to reads the name again without the non-printing bytes that end it.
  `astPutCards` (`PutCards`) cuts a header every 80 bytes.
  `CheckFitsName` names the first illegal byte of the name, so a byte of such a character is "an illegal non-printing character (ascii value -61)" where `char` is signed, the name quoted with its bytes.
- Rust: counts columns in the bytes of the card's UTF-8 form as C does (`fitschan/card.rs` `split`, `format_internal`), moving the end of a name that ends inside a character back to the start of that character (`cfb06f20`), cuts a card given to `put_fits` at 80 characters, and cuts a header given to `put_cards` every 80 bytes, a character cut in two becoming U+FFFD.
  Its `badkeyname` warning names the character, not its first byte, and, for a name whose column 8 falls inside a character, quotes the whole card as the name.
- Java: as Rust (`FitsCard.split`, `rawKeyword` and `formatWithDigitsAndRounding`, `FitsChan.putCards`; `FitsCharactersTest.aCharacterAcrossColumnEightEndsTheKeywordName`, whose read fails with C's error for the same bytes, and `putCardsCutsTheHeaderEvery80Bytes`, whose cards are C's, and `putCardsReplacesACharacterAcrossColumn80ByAReplacementCharacter`, whose second card, starting with U+FFFD of three columns, is not C's; the fuzz regression inputs `fitschan_read_write/a-character-across-column-8` and `a-character-across-column-8-of-99-axes`), except for the `badkeyname` warning.
  Java's quotes the name C quotes, the first 8 bytes of the card without the non-printing characters that end it, a character spanning column 8 kept whole, and names the character (`FitsCard.checkFitsName`; `FitsCharactersTest.theNameWarnedOfIsTheFirstEightColumnsOfThePrintingText`, whose cards, warning counts and quoted names are C's at `51123135`, and `aCharacterOutsideTheBmpIsNamedWhole`, which names a character of two Java `char`s whole).
  So for `ABCDEFGé= 1` C warns of "('ABCDEFG\xc3') ... (ascii value -61)", the Rust port quotes the whole card, and Java warns "('ABCDEFGé') contains an illegal character ('é')"; for `ABCé = 1` C and Java quote `'ABCé ='` in both warnings, which share one ASTWARN block, and for the name-only card `ABCé` neither warns, the character being non-printing.

### A control character or a character outside ASCII ending the keyword name of a card

- C: `PutFits` hands a value card to the `SetFits<X>` its type needs, which reads the keyword name it is given with `Split` again; `Split` first drops the non-printing characters that end the text and then the blanks, so `CD2_2  \x01= 1` is stored as `CD2_2 = 1` and `CD2_2\x01\x01\x01= 3` as `CD2_2 = 3` (a C probe of `astPutFits` and `astFindFits` at `51123135`), and the illegal name of the second is warned of only by the first `Split`, as the second reads a legal name.
  `isprint` takes each byte of a character outside ASCII to be non-printing too, so `ABCDEF\xc3\xa9= 1` is stored as `ABCDEF = 1` and `ABCDE\xc3\xa9 = 2` as `ABCDE = 2`, each warned of once, as `CheckFitsName` finds the name read again legal (a C program of `astPutFits` and `astFindFits` at `51123135`).
  A commentary card goes to `SetFitsCom` with the name `Split` read, and `SetFitsCom` reads it again in the same way, so `ABC\xc3\x89    = 1`, whose `=` is in column 10, is stored as the commentary card `ABC      = 1`, warned of once.
- Rust: stores a value card from `put_fits` with the keyword its first `split` reads, so it keeps `CD2_2  \x01` and `ABCDEFé`, and warns of `CD2_2\x01\x01\x01` twice; its commentary cards go through `split_name`, which drops the characters as C does; not in its quirks file, whose entry "The port refuses to make a FITS card holding a character that is not printable ASCII" concerns the cards it makes, and says that it reads a card as C does (this file's "Characters a card made by a FitsChan may hold").
- Java: as C (`FitsCard.setterName`, `FitsChan.putFits` and `splitName`; `FitsCharactersTest.aControlCharacterEndingTheKeywordNameIsDropped`, `aCharacterOutsideAsciiEndingTheKeywordNameIsDropped` and `aKeywordNameHoldingSuchACharacterIsWarnedOfAndStored`).

### White space around the comment of a card

- C: `NewCard` keeps the comment of a card with a value without the blanks at either end that `isspace` accepts.
- Rust: since `b5d9d25c`, removes Unicode white space at either end, wherever the comment is set.
- Java: as Rust (`FitsCard.cardComment`; `FitsChanTest.aCommentLosesItsLeadingBlanks`).

### A value that is a number followed by other text

- C: `CnvType`'s prologue says a string that is not a formatted value converts to nothing, but the conversion of such a string to a floating value leaves in the caller's buffer the number `sscanf` read from the start of the text, and since `45ae1bd8` the replacement of a zero CDELT reads CRVAL that way, so `CRVAL1 = '12.5abc'` beside `CDELT1 = 0.0` gives a step of 1.25E-5 (C probe). **C quirk.**
- Rust: converts a string wholly or not at all, as the prologue says, so the CRVAL is not found and the step is 1.0; its `docs/issues/c-library-quirks.md` records C's as "`CnvType` leaves a partly read number in the caller's buffer when it fails".
- Java: as Rust (`FitsCardValue.cnvType`; `FitsCorruptInputTest.aCrvalThatIsNotWhollyANumberDoesNotConvert`).

### A zero CDELT

- C: since `45ae1bd8`, `SpecTrans` replaces a CDELT of zero with 1.0E-6 of the axis's CRVAL, or 1.0 when CRVAL is zero, absent, bad or not finite, so that the matrix can be inverted, and since `41e2f2c3` only a CDELT that was read and is zero (`fitschan.c` `SpecTrans`, "Zero CDELT values").
  Before, it took the replacement from CDELT itself, so it was always 1.0, and tested a CDELT that had not been read, so whether a header with none could be read depended on how the library was compiled.
- Rust: as C.
- Java: as C (`FitsSpecTrans.zeroCdelt`; `FitsCorruptInputTest.fitsPixelSteps`, and the `zero-cdelt` wcsconv fixtures).

### A floating value an integer cannot hold

- C: since `cfdbbe8d`, `CnvType` does not convert a floating value to an `int` (or a complex `int`) that it cannot hold, or to a 64-bit integer outside +/-9.2E18, and `GrismSpecWcs` refuses with AST__BDFTS a grism diffraction order (PVi_1) whose size is not below `INT_MAX`.
  Before, it converted any value, the conversion being undefined.
- Rust: as C.
- Java: as C (`FitsCardValue`, `FitsWcsSpectral`; `FitsChanTest.aFloatAnIntegerCannotHoldIsNotConverted`, `aGrismOrderOutOfRangeIsRefused`).

### A FitsDigits of `INT_MIN`

- C: `EncodeFloat` takes the number of digits as `-digits` for a negative FitsDigits, which overflows for `INT_MIN`, so the card depends on how the library was compiled: the unoptimised build cannot encode a value between -0.001 and -0.0001, and the build with the default flags writes it. **C bug** (see `c-library-bugs.md`, "A FitsDigits of `INT_MIN` overflows `int`").
  Since `07011b5f`, it asks for no more digits than the field holds, so any other FitsDigits writes the card.
- Rust: takes the size without overflow.
- Java: as Rust, and as the build with the default flags (`FitsFormat.encodeFloatIn`; `FitsChanTest.fitsDigitsOfAnySizeWritesTheCard`).

### The integers of IgnoreBadAlt and SipOK

- C: `astMAKE_SET` stores the integer given for IgnoreBadAlt and SipOK (`fitschan.c:43022`, `fitschan.c:43241`), so after `astSetI( fc, "SipOK", 5 )` the attribute is 5, and a dump writes 5.
- Rust: as C since `7417a857`; before, `fitschan/mod.rs` held both as `Option<bool>`, so the value became 1.
- Java: as C, and the same for ForceTab, PolyTan and ReportLevel (`AttrStringsOracleTest`, `ChannelDumpOracleTest`).
  SipReplace has three values: a negative integer is stored as -1, and any other that is not zero as 1 (`FitsChanCInlineTest.sipReplaceKeepsTheSignOfItsValue`).

### A NATIVE read parses the whole Object before loading it

- C: `Read` reads a NATIVE Object through the Channel class's reader, whose `GetNextData` the FitsChan overrides to give one item per card (`fitschan.c:26091`, `fitschan.c:17917`), so each class loader takes its part of the Object as it is read: an item no loader reads is reported as a warning, or with Strict set as an error, and with Clean set a failed read removes the cards read up to the failure.
- Rust: `fitschan/enc_native.rs` turns the cards from `BEGASTxx` to the matching `ENDASTxx` into native text and parses it whole, so it reports no unread item, ignores Strict, and cannot know how far C's reader got when Clean removes the cards after a failure (`test_fitschan_cursor_oracle.rs` excludes `native_unknown_item`, `native_unknown_item_strict`, `native_bad_value` and `native_bad_value_clean`).
- Java: as C; `FitsNativeReader` gives the items of the cards to the Channel reader `NativeStream`.

### Floating values of a NATIVE read

- **C quirk**: `GetNextData` formats a floating card value with `%.17g` and then `CheckZero`, which rounds out runs of zeros and nines beyond the FitsRounding digits (`fitschan.c:18297`), so a value such as 0.30000000000000004 is read as 0.3, not the value written.
- Rust: `fitschan/enc_native.rs` formats the value with `{:.17e}`, which keeps it exactly.
- Java: as C.

### Cards in a NATIVE Object that are not items

- C: once an Object has begun, `GetNextData` reports AST__BADIN, "Cannot interpret the input data given by FITS keyword", for any card that is not a comment and not an item: a keyword without two sequence characters at its end, such as `CTYPE1`, or a logical, complex or undefined value (`fitschan.c:18310`).
- Rust: `cards_to_native_text` in `fitschan/enc_native.rs` passes such cards over.
- Java: as C.

### A continued string with no `CONTINUE` card

- C: a string item ending in `&` must be followed by `CONTINUE` cards; another card after it is an AST__BADIN error, "One or more FITS "CONTINUE" cards are missing" (`fitschan.c:18270`).
- Rust: `format_value_with_continues` in `fitschan/enc_native.rs` ends the string at the first card that is not a `CONTINUE` card.
- Java: as C.

### Duplicate WCS keywords in a FITS-WCS header

- C: `WcsToStore` reads every card in order into the FitsStore (`WcsFcRead`), so of two cards with one keyword the last is used, and `RADESYS = 'FK5'` followed by `RADESYS = 'BADVAL'` fails with AST__BDFTS (`fitschan.c:40234`).
- Rust: `fitschan/wcs_keywords.rs` looks each keyword up and takes the first card, so that header reads as FK5.
- Java: as C; of the cards for one keyword the last whose value converts gives the value, and a later card that does not convert is passed over (`fitschan.c:37357-37373`).

### A WCS keyword that holds the bad value

- C: a FitsStore holds `AST__BAD` for a keyword that is not there, so a card whose value is `AST__BAD` is read as no card: a CRVAL is zero, and a CRPIX does not count as a pixel axis.
- Rust: keeps the value as a number (`get_float_marked` in `fitschan/card_list.rs`), so the sky rotation of a bad CRVAL is that of an angle of about -1.8E308 degrees.
- Java: as C (`FitsCardList.getStoredFloat`, `FitsWcsMark.wcsVersions`; `FitsBadValueTest`).

### SpecTrans translations of a keyword the header repeats

- C: `SpecTrans` writes each translation into a new FitsChan, which `WcsToStore` reads after every card of the header, so a translation outranks every card with its keyword: `CDELT1 = 0.0` then `CDELT1 = 0.25` reads with CDELT1 1.0E-6 of CRVAL1 (1.0 when CRVAL1 is zero or absent), and a CD matrix gives CDELTj 1.0 however many CDELTj cards the header has (C probe).
  A second translation of one keyword replaces the first, its comment kept by `SetFits`'s rules in that FitsChan.
  `WcsFcRead` stores the comment of each CTYPE card it visits, but `SetItemC` ignores a card with none, so the comment kept is that of the last card with one; with several "other" axes it becomes the axis Label (`fitschan.c:36848-36860`, `fitschan.c:39283-39304`).
- Rust: `put_or_append` in `fitschan/card_list.rs` writes the translation over the card after the current one or the first card with the keyword, keeping that card's comment when the values are alike, so a later card with the keyword outranks it; the comment stored for a CTYPE is that of its last card, none if that card has none.
- Java: as C (`FitsCardList.setTranslation`, `FitsCardList.getStoredComment`).

### A NAXISn that is not a number

- C: `DistortMaps` reads NAXIS1 to NAXISn, n the number of WCS axes of the description, with `astGetFitsF`, so `NAXIS1 = 'abc'` or `NAXIS1 = (1.0, 2.0)` makes the read fail with AST__FTCNV; a NAXISn beyond the WCS axes is not read (`fitschan.c:9017-9021`, C probe).
- Rust: `fitschan/wcs_keywords.rs` reads the NAXISn it can convert and leaves the others unset, so the read succeeds.
- Java: as C.

### More than 99 WCS axes

- C: since `df9c0243`, `GetWcsAxes` refuses a WCSAXES that is not from 1 to 999, the largest number of axes FITS allows, with AST__BDFTS "The FITS keyword WCSAXES<s> has an invalid value (<%g>) - it should be an integer between 1 and 999.", in the primary description or an alternate one; and the FitsStore holds the keywords of intermediate axes 0 to 98 only, so `GetItem`, `GetItemC`, `SetItem` and `SetItemC` raise AST__INTER for any other axis (`fitschan.c` `GetItem`, `SetItem`), and a header with from 100 to 999 WCS axes fails with "intermediate axis index 99 is invalid".
  Before, any WCSAXES was used: 1000 failed as 100 does, and 2147483647 first built a Frame of that many axes until memory ran out.
  The error is that of the axis description, raised as its Frame is made, so that IgnoreBadAlt leaves out an alternate description with such a WCSAXES.
- Rust: as C (`wcsaxes_out_of_range_is_refused_as_c_refuses_it`).
- Java: as C (`FitsWcsKeywords.extractWcsKeywords`; `FitsChanTest.wcsaxesOutOfRangeIsRefusedAsCRefusesIt`, `FitsCorruptInputTest.anUnusableWcsaxesIsAnErrorOfItsDescription`, `FitsCorruptInputTest.anInvalidAlternateWcsaxesFailsTheRead`, with the messages of `src/test/resources/probes/fitschan_read_fail_probe.c`).

### SpecTrans translations of FITS-PC keywords for every encoding

- C: `SpecTrans` reads RADECSYS, LONGPOLE and CmVALi, CmPIXi, CmYPEi and CmNITi, and writes CDELTis and PCj_is from CmELTi, whatever the encoding (`fitschan.c:31656-31675`, `fitschan.c:31962-32098`).
- Rust: `fitschan/spec_trans.rs` does these only for FITS-PC and FITS-IRAF.
- Java: as C.

### SpecTrans translations for FITS-PC and FITS-IRAF

- C: `SpecTrans` writes the RADESYS, LONPOLE, PVi_m (from PROJPm), CRVALis, CRPIXis, CTYPEis and CUNITis it translates into its own FitsChan, whose values `WcsToStore` reads after those of the header, so they replace any the header has: with both RADECSYS and RADESYS the RADECSYS value is used (C probe).
  Each of these cards, and each CDELTis from CmELTi, is given the comment of the current card of the header, `CardComm( this )`, which at the start of a read is the first card, not the comment of the card translated.
  The alternate letter of the CmVALi, CmPIXi, CmYPEi, CmNITi and CmELTi of each `m` is `A` for the lowest `m` the header has for that keyword and the next letter for each `m` after it, so `C2VAL1` alone becomes `CRVAL1A` (`fitschan.c:31656-31675`, `fitschan.c:31948-32098`). **C quirk** (the comment and the letter).
- Rust: as C since `998c931b`, but for the comment: `rename_keyword` in `fitschan/spec_trans.rs` moves that of the card it renames; before, it kept a RADESYS, CRVALis or other keyword the header already had, and `translate_cnxxx` gave `m` the letter `A + m - 1`.
- Java: as C (`FitsSpecTransTest.theNamesOfFitsPcReplaceTheStandardOnes`, `aFitsPcDescriptionNeedsTheScaleOfEveryAxis`).

### SpecTrans PC matrix translations

- C: the size of a CD matrix comes from `astKeyFields(..., 1, ...)`, the highest column index (`fitschan.c:31767`); CROTA becomes a PC matrix only for the primary description (`fitschan.c:31863`); CDELT for CROTA, CAR and CmELTi, and CRVAL for NCP, are read with `report` set, so a missing value is an AST__BDFTS error (`fitschan.c:31870`, `fitschan.c:32218`, `fitschan.c:32479`).
- Rust: `fitschan/spec_trans.rs` takes the larger of the two CD indices, translates CROTA for every description, and skips a translation whose keyword is missing.
- Java: as C.

### SpecTrans string comparisons

- C: CUNIT values are compared including trailing spaces (`fitschan.c:32597`), so `'HZ      '` is not normalised; `LAMBDA` must be exactly `"LAMBDA  "` and SPECSYS is set without the version letter (`fitschan.c:32566-32568`); an EQUINOX string takes a B or J prefix only in upper case at its first character, and allows text after the number (`fitschan.c:32128-32133`). **C quirk.**
- Rust: `fitschan/spec_trans.rs` trims and upper-cases the values and writes `SPECSYS<s>`.
- Java: as C.

### SpecTrans IRAF keywords

- C: the IRAF mini-WCS keywords consumed are those matching `WAT%d_%d`, `LTM%d_%d`, `LTV%d`, `WSV%d_LEN` and `WSV%d_%d` (`fitschan.c:32618-32637`); `WATCoeffs` raises AST__BDFTS for a word that is not a number (`fitschan.c:35745`), tries every occurrence of `cor`, and allows white space in `projp%d=%lf`; the early paper III rewrite keeps the characters after the eighth; NCP, GLS and ATF use the projection of the last celestial axis found.
- Rust: `fitschan/spec_trans.rs` matches prefixes (consuming MWCS too), returns not-ok instead of the error, truncates the order with `as i64`, looks only at the first `cor`, parses `projp` digits only, truncates the CTYPE after eight characters, and requires the longitude and latitude projections to agree.
- Java: as C.

### DATE-OBS scanning

- C: `DateObs` scans with `sscanf` patterns using `%2d`, `%4d` and `%d`, which allow a sign and leading white space, accept a legacy year of any width, and reject a trailing `.`, a repeated `Z` and a five-digit year (`fitschan.c:8662-8710`).
- Rust: `date_str_to_mjd` in `fitschan/wcs_write/mod.rs` splits on `-`, `T`, `:` and `.`, rejects a legacy year outside 0 to 99, and accepts `"12:00:00."` and a repeated `Z`.
- Java: as C (`FitsDates`).

### A PC or CD matrix with no inverse

- C: `WcsPCMatrix` raises AST__BDFTS "Unusable rotation matrix (PC or CD) ..." (`fitschan.c:38502`), so the `badmat` warning of `WcsIntWorld` (`fitschan.c:38134`) is never issued: `Warn` does nothing once an error is set. **C quirk.**
- Rust: `fitschan/wcs_matrix.rs` issues the `badmat` warning and carries on.
- Java: as C.

### Case of the `-SIP` distortion code

- C: `DistortMaps` compares the end of the CTYPE with `strcmp( ..., "-SIP" )` (`fitschan.c:9036`, `fitschan.c:9041`).
- Rust: `extract_sip` in `fitschan/wcs_keywords.rs` upper-cases the value first, so `-sip` matches too.
- Java: as C.

### Observation keywords of an alternate axis description

- C: `WcsFcRead` reads DUT1, DTAI and IMAGFREQ for the primary description only, and SSYSSRC and ZSOURCE for each description (`fitschan.c:37025-37046`, `fitschan.c:37171`); a Frame takes the values stored for its own letter (`fitschan.c:38360-38365`).
- Rust: `fitschan/wcs_keywords.rs` reads `DUT1<s>` and `DTAI<s>`, and gives every description the primary SSYSSRC, ZSOURCE and IMAGFREQ.
- Java: as C.

### Observation keywords with no value

- C: `WcsFcRead` reads DUT1, MJD-OBS, MJD-AVG, OBSGEO-X, OBSGEO-Y, OBSGEO-Z and TIMESYS, and DTAI if TELESCOP names JCMT or UKIRT, as it reads the keywords that describe the axes, though it leaves them in the header: one with no value ends the read with AST__FUNDEF, "The FITS keyword 'MJD-OBS' has an undefined value.", and a value that is not a number gives a `BadVal` warning.
- Rust: `fitschan/wcs_mark.rs` leaves them out of the keywords that it checks, so the read succeeds with no warning.
- Java: as C (`FitsWcsMark`; `FitsCorruptInputTest.observationDetailsAreCheckedAsCChecksThem`).

### The CRPIX shift of a FITS-WCS read

- C: `WcsShift` makes a WinMap from corners, mapping 0 and 1 to `-crpix` and `1-crpix` (`fitschan.c:39532-39539`), so its scale is computed, not given.
- Rust: `fitschan/wcs_matrix.rs` makes the WinMap from a shift and a scale of 1.
- Java: as C.

### SIP coefficient cards

- C: `WcsFcRead` passes over cards already used and converts each value with `CnvType` (`fitschan.c:37354-37365`).
- Rust: `read_sip_coeffs` in `fitschan/wcs_keywords.rs` also reads used cards, and parses strings with Rust's `f64` parser.
- Java: as C.

### Tolerance of `WcsNatPole`

- C: `TOL1` is `10.0*DBL_EPSILON` (`fitschan.c` `WcsNatPole`).
  Since `339cf822` it finds the angle between the two poles from the difference of two cosines and not from an inverse cosine, which lost half of the digits if the fiducial point was close to a native pole.
- Rust: as C since `998c931b`; before, `fitschan/fset_to_store/sky_pole.rs` used `1.0e-13`.
- Java: as C (`FitsNativePole.wcsNatPole`).

### LONPOLE and LATPOLE from projection parameters 3 and 4

- C: `WcsNative` takes LONPOLE and LATPOLE from `PVi_3` and `PVi_4` of the longitude axis when they are set, except for TPN, and only otherwise from the LONPOLE and LATPOLE keywords (`fitschan.c:38746-38759`).
- Rust: as C since `800db148`; before, `fitschan/wcs_celestial.rs` always used the keywords.
- Java: as C (`FitsFiducialOracleTest`).

### A fiducial point moved by `PVi_0`

- C: `WcsCelestial` adds a ShiftMap for the projection-plane coordinates of the fiducial point (`GetFiducialPPC`) when `PVi_0` of the longitude axis is not zero and the projection is not TPN (`fitschan.c` `WcsCelestial`).
  Since `5d56175d` `PVi_1` and `PVi_2` give the position of the fiducial point whether or not `PVi_0` is set, as in WCSLIB, and the default LONPOLE includes `PVi_1`, as the FITS Standard says; before, they had no effect without `PVi_0`.
- Rust: as C since `998c931b`; before `800db148`, `fitschan/wcs_celestial.rs` had no such shift.
- Java: as C (`FitsFiducialOracleTest`).

### The native to celestial rotation of a FITS-WCS read

- C: `WcsNative` makes the rotation matrix and its inverse with three `astMtrRot` calls (`fitschan.c:38790-38830`).
- Rust: `fitschan/wcs_celestial.rs` uses its own `mtr_rot` and `compress_matrix`, with the inverse taken as the transpose.
- Java: as C, through `MatrixMap.mtrRot`.

### The WCS Frame of a header with latitude before longitude and other axes

- C: `WcsCelestial` puts an unpermuted SkyFrame into `CmpFrame( others, sky )` and permutes the CmpFrame; it permutes the SkyFrame itself only when the SkyFrame is the whole Frame (`fitschan.c:36574-36601`).
- Rust: `fitschan/wcs_read.rs` permutes the SkyFrame and orders the celestial axes in ascending order; the axes behave the same, but the dumps differ.
- Java: as C.

### AXREF on a SkyFrame with latitude first

- C: AXREF is stored with `astSetSkyRef( sfrm, 0/1 )` after the SkyFrame has been permuted, so its latitude takes the reference longitude (`fitschan.c:36683-36685`). **C quirk.**
- Rust: `set_sky_ref_on_frame` in `fitschan/wcs_read.rs` sets longitude and latitude by name.
- Java: as C.

### Warnings of a foreign read and `FixUsed`

- C: `Read` stores the warnings, then calls `FixUsed` (`fitschan.c:26007`).
- Rust: `finish_foreign_read` in `fitschan/mod.rs` calls `fix_used` first, so the cards already used are passed over by the search for the NAXIS card the warnings go in front of.
- Java: as C.

### The digits of the angles in a BadLat warning

- C: `WcsNative` gives the latitudes `AST__DBL_DIG` significant digits, 17, so a CRVAL2 of 95.3 is `95.299999999999997` (`fitschan.c`, `c0962e3d`).
- Rust: `fitschan/wcs_celestial.rs` gives them 15, so it is `95.3`.
- Java: as C.

### The Domain of unclassified axes

- C: `WcsOthers` cuts the Domain made by joining the CTYPE values to 499 characters after each join (`fitschan.c:39316`). **C quirk.**
- Rust: `fitschan/wcs_read.rs` has no limit.
- Java: as C.

### The cards of a write that fails with an error

- C: since `cbd04fa7`, `Write` removes the cards a write added, and makes the card that was current current again, through `FixNew` and `astSetCard`, even when the write fails with an error, clearing the error while it does so.
  Before, both did nothing once the error status was set, so such a write left the cards it had added and the current card where the failure left it.
- Rust: as C.
- Java: as C: `FitsChan.write` undoes a write that throws as it undoes one that writes nothing.

### The largest grid dimension of `FindBasisVectors`

- C: `FindBasisVectors` takes the largest dimension, which limits its search, from the dimensions before the first unknown one (`fitschan.c` `FindBasisVectors`).
- Rust: `fitschan/wcs_decompose.rs` `find_basis_vectors` uses 10240 whenever any dimension is unknown.
- Java: as C.

### The tolerance test of `FitOK`

- C: `FitOK` accepts a fit whose mean squared residual is strictly less than the squared tolerance (`fitschan.c` `FitOK`).
- Rust: `fitschan/wcs_decompose.rs` `fit_ok` accepts a root mean square residual less than or equal to the tolerance.
- Java: as C.

### Celestial axes in `MakeIntWorld`

- C: `MakeIntWorld` finds the longitude axis for `SIPIntWorld` with `astIsASkyFrame`, and calls it when SipOK is set and there is a longitude axis (`fitschan.c` `MakeIntWorld`).
- Rust: `fitschan/fset_to_store/make_int_world.rs` calls `sip_int_world` only when both a longitude and a latitude axis are found.
- Java: as C.

### CDELT values of a failed `MakeIntWorld`

- C: since `75d87b05`, `MakeIntWorld` stores PC and CDELT values only when the Mapping is linear and `SplitMat` can split its CD matrix, every element of which must be found; otherwise it returns 0 and stores neither.
  Before, it stored the CDELT array `SplitMat` had not set when no linear description was found.
- Rust: stores nothing on failure.
- Java: as C (`FitsMakeIntWorld`); `FsetToStore` discards the store when the primary description fails, but keeps an alternate description's partial values.

### `WorldAxes`

- C: `WorldAxes` simplifies the Mapping first, takes as the root pixel position the inverse-transformed root world position even when it is bad, and compares tangents with `astEQUAL`; for a Mapping with only a forward transformation it keeps, of the outputs an input feeds, the one of the same index, and since `68708cb5` an input with no output of that index keeps the first (`fitschan.c` `WorldAxes`).
  Before, it read `perm[j]` past the end of the array for such an input.
- Rust: `fitschan/fset_to_store/world_axes.rs` does not simplify, keeps the previous root position on an axis whose inverse-transformed value is not finite, and compares tangents with a local `ast_equal` scaled by the larger magnitude rather than the sum of the two, with a floor of the smallest normal double rather than 1e-12; an input with no output of the same index is treated as C treats it.
- Java: as C (`FitsWorldAxes`).

### `NearestPix`

- C: `NearestPix` uses the Mapping split off for the axis whatever its number of outputs (`fitschan.c` `NearestPix`).
- Rust: `nearest_pix_value` in `fitschan/fset_to_store/spectral_axes.rs` uses the split Mapping only when it has one output.
- Java: as C.

### What `SIPIntWorld` stores

- C: `SIPIntWorld` stores the SIP coefficients only, by power, each table first filled with bad values up to the largest powers used, which for an iterative inverse is the single element (0, 0); `WcsFromStore` finds each order when it writes the cards (`fitschan.c` `SIPIntWorld`, `WcsFromStore`).
  Since `00d59af9` the constant and linear terms go into CRPIX and the matrix whether or not the PolyMap has coefficients for its inverse, so they are not among those stored.
- Rust: `fitschan/fset_to_store/sip_int_world.rs` also stores the A, B, AP and BP orders, zero for an empty table, and stores no AP or BP table for an iterative inverse.
- Java: as C.

### The `-SIP` code on a short CTYPE

- C: `SIPIntWorld` copies the CTYPE value into a buffer and writes `-SIP` from its ninth character, so a value of fewer than eight characters keeps the null that ends it and is stored unchanged (`fitschan.c` `SIPIntWorld`).
- Rust: `append_sip_suffix` in `fitschan/fset_to_store/sip_int_world.rs` appends `-SIP` to a value of any length.
- Java: as C.

### The projection of a celestial axis that has no partner

- C: since `a6e42163`, `SpecTrans` (`fitschan.c`) translates a projection type (GLS to SFL, NCP to SIN, ATF to AIT, CAR, and the TAN variants and IRAF projections to TPN) only when it has found both a longitude and a latitude axis, so a header whose celestial axis has no partner is refused with the error that says so, or the error for an unknown projection, and one that holds nothing for the axis but its CTYPE is read with the axis ignored, whatever projection the CTYPE names.
  Before, the translation was made for the one axis found, writing the CTYPE of the missing axis to axis zero from a buffer it had not filled, which the reader reported as "intermediate axis index -1 is invalid", or, for NCP and CAR, as a missing CRVAL or CDELT of axis zero.
- Rust: as C; every translation needs both axes.
- Java: as C (`FitsSpecTrans`; `FitsCorruptInputTest.fitsLoneCelestialAxis`, with the messages of `src/test/resources/probes/fitschan_read_fail_probe.c`).

### The grid axes of the other outputs in `SIPIntWorld`

- C: since `68708cb5`, `SIPIntWorld` describes the celestial axes with SIP coefficients only when the outputs other than the celestial ones are fed by all the grid axes that do not feed the celestial axes, and by no others, as the PermMap it makes needs each grid axis once.
  Before, it read one grid axis for each of the `Nin - 2` other inputs from the array `astMapSplit` gave, past its end if the split had fewer inputs.
- Rust: `build_perm_inputs` in `fitschan/fset_to_store/sip_int_world.rs` uses the inputs the split returns, however many there are.
- Java: as C (`FitsSipIntWorld`; `FitsWriteCTest.distortedSkyAxesAndTwoAxesThatShareAPixelAxis`).

### Shifting a PolyMap in `AnalysePoly`

- C: `AnalysePoly` merges the shift into the PolyMap with `astMergeShift`, which expands each term with `ExpandTerm` and simplifies the result, adding coefficients of the same powers in the order the expansion gives them and keeping the order of the terms (`polymap.c` `MergeShift`, `MergeShifts`, `ExpandTerm`); it simplifies the new PolyMap in the same way (`fitschan.c` `AnalysePoly`).
- Rust: `mappings/helpers/analyse_poly.rs` expands the terms with binomial coefficients (`merge_shift_2d`) and adds coefficients in a `BTreeMap`, as does `amalgamate`, so the terms come in sorted order and sums can differ in the last bit.
- Java: as C; `PolyMap.mergeShift` ports `astMergeShift`.

### Failures of `AnalysePoly` and `ScalePolyInputs`

- C: `AnalysePoly` reports `AST__INTER` for a PolyMap without two inputs and two outputs, and goes on with whatever the iterative inverse gives for the shift; `ScalePolyInputs` reports `AST__INTER` for a zero or bad scale, which reaches it from `SIPIntWorld` when the Mapping before the PolyMap has a zero scale (`fitschan.c` `AnalysePoly`, `ScalePolyInputs`).
- Rust: `analyse_poly` returns `None` for these PolyMaps and for a shift that is not finite, and `scale_poly_inputs` returns `None` for a zero or non-finite scale or a scale array of the wrong length; `sip_int_world` returns `None` before calling it for a zero scale.
- Java: as C.

### Output indices past the end of `AnalysePoly`'s coefficient array

- C: since `68708cb5`, `AnalysePoly` sets the output index of a coefficient of the new PolyMap only for a coefficient that is used.
  Before, it set it before testing whether the coefficient was used, so wrote past the end of its array for each unused one after the last used.
- Rust: `analyse_poly` builds a list of terms.
- Java: as C.

### The number of outputs in `astMergeShift`

- C: since `2a84cade`, `MergeShift` reads the number of outputs with `astGetNout` (`polymap.c` `MergeShift`).
  Before, it read it with `astGetNin`, which mattered only for a PolyMap with unequal numbers of inputs and outputs; its one caller, `AnalysePoly`, passes a 2-input, 2-output PolyMap.
- Rust: has no `astMergeShift`.
- Java: as C.

### Systems, Domain and Labels in `SkySys`

- C: `SkySys` stores nothing and returns 0 for a SkyFrame whose Domain is not `SKY` (`IsASkyFrame`), and stores WCSNAME only when the Domain is set, so only as `SKY`; a SkyFrame in the J2000 system, which is none of the systems it names, is described as an unknown one, its default Symbols giving `UNLN` and `UNLT` with no RADESYS; it stores EQUINOX, bad (unset) for the systems without one, replacing any earlier value; and a Label that is set becomes the CTYPE comment and CNAME even when empty (`fitschan.c` `SkySys`).
- Rust: `fitschan/fset_to_store/sky_sys.rs` stores WCSNAME for any Domain other than `SKY`, describes J2000 as RA and Dec with RADESYS ICRS, leaves an earlier EQUINOX in place, and ignores an empty Label.
- Java: as C.

### The pole of a non-zenithal projection in `SkyPole`

- C: `SkyPole` works out LONPOLE and LATPOLE from the Mappings unless the projection is zenithal and its fiducial point is the native pole, when it keeps the values the WcsMap holds (`fitschan.c` `SkyPole`, since `6d7ba3b5`).
  It passes a bad native longitude of the celestial pole to `WcsNatPole`, which replaces it with its default, and stores LONPOLE and LATPOLE, bad (unset) when they take their defaults, replacing earlier values, and copies them, bad or not, to parameters 3 and 4 of the longitude axis.
  Since `941b08e9` and `3ad6a14e` it finds LONPOLE from the celestial equator if the fiducial point is a native pole near a celestial pole, and uses the default if the celestial and native poles coincide.
- Rust: `fitschan/fset_to_store/sky_pole.rs` stores nothing when the pole's native coordinates are not finite or its Mapping cannot be inverted, and stores or copies only values that are set, leaving earlier ones; otherwise as C.
- Java: as C (`FitsSkyPole.skyPole`; `FitsFiducialOracleTest`).

### The WcsMap `SplitMap2` makes for a projection found in parallel

- C: `SplitMap2` gives a projection found among Mappings in parallel a new WcsMap with as many axes as the parallel outputs, copies every set projection parameter of every axis, and inverts it whatever the Invert value of the WcsMap found, the new WcsMap having none of that WcsMap's other attributes; since `6a00ff8f` a CmpMap that cannot be taken apart, such as one with Ident set, which `astMapList` gives back whole for either decomposition, is taken to hold no WcsMap, where before it was searched again without end (`fitschan.c` `SplitMap2`).
- Rust: `lift_wcsmap_to_full_axes` in `fitschan/fset_to_store/celestial_axes.rs` copies the parameters of the longitude and latitude axes only and keeps the Invert value of the WcsMap found.
- Java: as C (`FitsWriteCTest.aCmpMapWithAnIdent`).

### The Mapping and axis exchange of `CelestialAxes`

- C: `CelestialAxes` builds the Mapping from intermediate world to world coordinates from a ShiftMap, a MatrixMap, a copy of the WcsMap with parameters 3 and 4 of the longitude axis cleared, and `WcsNative`, between PermMaps when the axes need it; it exchanges the CRVAL values and the projection parameters of an exchanged celestial pair, and their CTYPE and CNAME values only when both are set (`fitschan.c` `CelestialAxes`).
- Rust: `build_wcs_to_iwc` in `fitschan/fset_to_store/celestial_axes.rs` builds its own rotation, and the exchange swaps CTYPE and CNAME whether or not they are set.
- Java: as C.

### A WCS axis fed by several grid axes in `IsMapTab1D`

- C: since `afc179b0`, when the split of a WCS output from the inverse Mapping gives more than one grid axis, `IsMapTab1D` returns no Mapping, a Mapping being returned only with its table columns.
  Before, it returned the split Mapping with no table columns, so `IsMapTab2D` and `CelestialAxes` went on to use a FitsTable that was never made.
- Rust: `is_map_tab_1d` in `fitschan/fset_to_store/map_tab.rs` returns `None` for such an output.
- Java: as C (`FitsMapTab.isMapTab1D`; `FitsWriteCTest.skyAxesTabulatedAgainstTwoPixelAxesEach`, `anAxisTabulatedAgainstTwoPixelAxes`).

### A Mapping without a table in `OtherAxes`

- C: when `IsMapTab1D` returns a Mapping for an axis, `OtherAxes` stores the table version in the header of the FitsTable made with it (`fitschan.c` `OtherAxes`); since `afc179b0` a Mapping is returned only with a table.
  Before, a Mapping returned with no table columns made it dereference a null FitsTable.
- Rust: `other_axes` in `fitschan/fset_to_store/other_axes.rs` gets `None` from `is_map_tab_1d` for an axis with no table.
- Java: as C (`FitsOtherAxes.otherAxes`); `FitsWriteCTest.twoAxesThatDependOnOnePixelAxis` is a case that C, and Java, describe with a FitsTable before finding that the FrameSet cannot be written.

### Two SkyFrames or two SpecFrames in `MakeFitsFrameSet`

- C: `MakeFitsFrameSet` marks a world Frame with axes of two SkyFrames (of Domain `SKY`), or of two SpecFrames, unusable and makes no FrameSet, as it does when the celestial axes it makes or finds for a SpecFrame's reference position give no FrameSet or no fiducial point; since `5a3e23e3` it no longer passes that null FrameSet to `AddEncodingFrame`, which dereferenced it (`fitschan.c` `MakeFitsFrameSet`).
- Rust: `make_fits_frameset` in `fitschan/fset_to_store/mod.rs` makes no FrameSet for two SpecFrames (`two_spectral_axes_are_written_by_no_fits_encoding`) or two celestial SkyFrames.
- Java: as C (`FitsWriteCTest.twoSpectralAxesAreWrittenByNoFitsEncoding`, `aSkyFrameOutsideTheSkyDomainIsAnOrdinaryAxis`).

### A SpecFrame's reference position in `MakeFitsFrameSet`

- C: when the SpecFrame of the world Frame has RefRA and RefDec set, and the world Frame has no SkyFrame and at most two axes, `MakeFitsFrameSet` adds FK5 J2000 celestial axes, read by a FitsChan from a TAN header with the reference position at pixel (0, 0) and the SpecFrame's Epoch as MJD-OBS, the two new pixel axes being given the constant 0; when the world Frame has a SkyFrame, it sets the SkyFrame to FK5 J2000 and sets RefRA and RefDec through the FrameSet to the fiducial point of the projection, formatted by the SkyFrame with Digits 20, then sets back the SkyFrame's System and Equinox if they were set (`fitschan.c` `MakeFitsFrameSet`).
- Rust: `make_fits_frameset` in `fitschan/fset_to_store/mod.rs` adds no celestial axes, and sets RefRA and RefDec on the SpecFrame to the fiducial point, normalised, without formatting it.
- Java: as C (`FitsFsetToStore.makeFitsFrameSet`).

### Units in `MakeFitsFrameSet`

- C: `MakeFitsFrameSet` always builds a new FrameSet from copies of the pixel Frame, the world Frame and the Mapping; for an axis whose internal units cannot be converted to its Unit it sets the Unit to the internal units (degrees for radians, converted with a ZoomMap); and it appends the parallel CmpMap of conversions, not its simplification, to the Mapping (`fitschan.c` `MakeFitsFrameSet`).
- Rust: `apply_unit_remap` in `fitschan/fset_to_store/mod.rs` returns a clone of the FrameSet when nothing converts, leaves the Unit unchanged, and appends the simplified conversion.
- Java: as C.

### The FrameSet an absolute description is made from

- C: `AddVersion` clears SkyRefIs of an offset SkyFrame on the caller's FrameSet, through its integrity, and sets it back afterwards, so the caller's FrameSet is remapped twice and its Mapping can change in the last bits (a C-oracle probe writing the same FrameSet twice gives CRVAL1 1.0357383636595399, then 1.0357383636595427) (`fitschan.c` `AddVersion`). **C quirk.**
- Rust: `fset_to_store_absolute` in `fitschan/fset_to_store/mod.rs` clears SkyRefIs on a clone, leaving the caller's FrameSet unchanged.
- Java: as C.

### Version letters of absolute descriptions

- C: since `01fc69d6`, `FsetToStore` gives the description of absolute coordinates of an offset SkyFrame the first letter after the last one it handed out that no Frame has, from its Ident or otherwise (`FreeVersion`), and hands out no letter beyond `Z`.
  Before, it took the letter after the last one handed out without checking it, so it could share a letter with a Frame whose Ident claimed it, the two descriptions being stored together; and the search for a free letter ran beyond `Z`.
- Rust: `collect_plane_stores` in `fitschan/wcs_write/plane_stores.rs` makes the two planes separately.
- Java: as C (`FitsPlaneStores.freeVersion`; `FitsWriteCTest.anOffsetSkySystemAndAnIdent`, `moreFramesThanVersionLetters`).

### The order of the versions written

- C: the store holds each value under the letter of its description, and `WcsFromStore` writes the descriptions in letter order, so the description of a Frame whose Ident is `Z` follows that of a later Frame given `A` (`fitschan.c` `WcsFromStore`).
- Rust: `encode_wcs` in `fitschan/wcs_write/mod.rs` writes the planes in the order `collect_plane_stores` made them, primary first and then by Frame.
- Java: the store is indexed by letter, as C's (`FitsPlaneStores`).

### WCSNAME and the pixel axis count in `AddVersion` and `FsetToStore`

- C: `AddVersion` stores the Domain of a world Frame whose Domain is set as WCSNAME, replacing a value `SkySys` stored; the store's `naxis` is the number of pixel axes `FsetToStore` is given (`fitschan.c` `AddVersion`, `FsetToStore`).
- Rust: `fset_to_store` in `fitschan/fset_to_store/mod.rs` stores a Domain that is not empty only when there is no WCSNAME yet, and its store's `naxis` is the larger of the numbers of pixel and world axes.
- Java: as C; the pixel axis count is `FitsPlaneStores.naxis`.

### The comment of a card a write replaces

- C: `SetValue` replaces a card with the keyword it writes, and `SetFits` keeps that card's comment when the new card has none or when the old value, converted to the type of the new one by `CnvValue`, is the same: equal integers, floating values equal to `astEQUAL` (whose floor is 1.0E-12), or strings `Similar` finds alike; a string's comment equal to its value is dropped (`fitschan.c` `SetValue`, `SetFits`, `MAKE_FSET`).
  A probe keeps the comment of `CRPIX1 = 1 / old int comment` when `CRPIX1 = 1.0` is written.
- Rust: since `9bd6c5b7`, as C: `put_or_append` in `fitschan/card_list.rs` converts the old value to the new value's type (`same_value_as_written`); before, it kept the comment only when the two values had the same type and were similar, comparing floating values with a `DBL_MIN` floor.
- Java: the writers of the foreign encodings follow C (`FitsCardList.setValueAsWriter`); the read's keyword translations keep the comparison they had.

### A failed write loses a card it replaced

- C: since `4175c735`, a writer that stores a keyword a card already has keeps a copy of that card (`SaveReplaced`) before it replaces it (`SetValue`), and when the write then fails, or one axis description is abandoned, `FixNew` first puts the card back (`FixReplaced`): the new card is changed back into the old one where it is, or the old one is appended if no card holds its keyword.
  Before, the card replaced was lost: a FITS-PC write of a TPN FrameSet into a FitsChan holding `CRVAL1 = 5 / mine` left it without a CRVAL1 card.
- Rust: as C.
- Java: as C (`FitsCardList.fixReplaced`; `FitsChanWriteTest.aFailedWriteKeepsACardItReplaced`, `FitsWriteCTest.aProjectionThatFitsPcCannotDescribe`, `aSecondaryDescriptionThatFitsPcCannotDescribe`, `aFailedWriteKeepsTheCurrentCardAndReplacedCards`).

### The list of cards a write replaced

- C: keeps the copies `SaveReplaced` makes in `replaced_cards`, and decides whether to make one by `mark_new`, both of them per thread, not per FitsChan, so a `SetValue` that replaces a card of any FitsChan during a write, such as the scratch FitsChans of a read the write makes, adds a copy to the list of the FitsChan written, into which `FixReplaced` puts it back.
  No header has been found that does this.
- Rust: keeps the list, and the flag, in each FitsChan's card list (`fitschan/card_list.rs`), so a write puts back only its own cards; its `docs/issues/c-library-quirks.md` records C's design as "A write keeps one list of replaced cards for every FitsChan in its thread".
- Java: as Rust (`FitsCardList`; `FitsCharactersTest.eachFitsChanKeepsItsOwnReplacedCards`).

### `Similar` does not compare the last character

- C: since `8690ee52`, `Similar` compares two strings ignoring the case of ASCII letters, blanks at the ends and any blank after a blank, up to the last character that is not blank in either; two blank strings are alike (`fitschan.c` `Similar`).
  So `WcsFromStore` writes the WCSNAME of a one-axis description whose CTYPE1 differs from it in its last character, and replaces the comment of a card whose value changes only there.
  Before, the last character was not compared, so `ABCD` and `ABCX` were alike, and two blank strings made it read past the end of both.
- Rust: `write_store_to_cards` in `fitschan/wcs_write/mod.rs` compares WCSNAME with CTYPE1 with `eq_ignore_ascii_case`.
- Java: as C (`FitsCardList.similar`; `FitsWriteCTest.aDomainThatIsNearlyTheAxisSymbol`, `aDomainThatIsTheAxisSymbol`).

### The inverse of a SIP distortion

- C: since `b76d37ac` a read replaces the inverse that a header supplies, unless SipReplace is zero, by a polynomial fitted by `astPolyTran` over the image and a margin of a tenth of its size, but only if its error at each of 441 positions is no more than 0.01 pixels; otherwise the inverse is found by iteration.
  It is found by iteration also if SipReplace is -1, if the header has no NAXISi (or ZNAXISi) keywords, or if the image is smaller than 100 pixels on either axis (`fitschan.c` `SIPMapping`, `SIPInverse`).
- Rust: as C since `998c931b` (`fitschan/sip_inverse.rs`).
- Java: as C (`FitsSipInverse`; `FitsSipTest`).

### The units of celestial axes

- C: since `48df6054` CUNITi applies to CRVALi, CDELTi and CDi_j of a celestial axis, with or without a projection; a unit that is not one of angle is taken as degrees with a `BadUnit` warning, and a blank one as degrees with no warning (`fitschan.c` `CelestialUnits`, `CardFactor`).
  The coordinates in the table of a `-TAB` axis are in degrees whatever CUNITi says, with no warning. **C quirk**, open upstream as `docs/issues/2026-12-29-cunit-ignored-for-tab-axes.md`.
- Rust: as C since `998c931b` (`fitschan/celestial_units.rs`).
- Java: as C (`FitsCelestialUnits`; `FitsCelestialUnitsTest`).

### Where FITS-WCS writes the SIP coefficients and their orders

- C: `WcsFromStore` writes each version's SIP coefficients at the end of its loop over versions, after which `FindWcs` puts the current card after the last card describing WCS, which the SIP cards are not, so the next version's cards go in front of them; the coefficient keywords carry the version letter but `A_ORDER`, `B_ORDER`, `AP_ORDER` and `BP_ORDER` do not (`fitschan.c` `WcsFromStore`). **C quirk** (the order keywords).
  Since `5203c67d` both orders of a pair are written if either axis has coefficients, each is at least 2, and each is large enough for every version.
- Rust: since `0a828f15` writes the coefficients of each version and the same orders as C; before, `encode_wcs` wrote those of the primary description only.
- Java: as C.

### IMAGFREQ, QV parameters and CNAME in `WcsFromStore`

- C: IMAGFREQ is written, without a version letter, for any version that has one; once one axis's CTYPE ends `-TPN`, the projection parameters of every axis of that version are written with the prefix `QV`; CNAME is left out when it equals the CTYPE or its comment (`fitschan.c` `WcsFromStore`).
- Rust: `write_store_to_cards` writes IMAGFREQ for the primary description only, chooses `QV` axis by axis, and writes no CNAME.
- Java: as C.

### The DATE-OBS of a FITS-WCS write

- C: `MjdToDateObs`, which since `bd9ffbfc` every writer uses, formats DATE-OBS from MJD-OBS with `palDjcal` before 1999 and with `palDjcl` and `palDd2tf` (milliseconds) after, so a time of day that rounds up is written `T24:00:00.000` on the same day, and a year before 1900 as a negative two-digit year (C probe), and writes no DATE-OBS for an MJD that is not a number or has no calendar date. **C quirk** (the rounding and the year).
  Before, an MJD with no calendar date was formatted from fields the calendar routine had not set.
- Rust: `mjd_to_date_str` in `fitschan/wcs_write/mod.rs` gives C's strings, and no DATE-OBS for an MJD with no calendar date (`date_obs_is_written_as_the_c_library_writes_it`).
- Java: as C (`FitsDates.mjdToDateStr`; `FitsChanTest.dateObsIsWrittenAsTheCLibraryWritesIt`, `FitsCorruptInputTest.fitsDateObs`).

### Alternate descriptions in `PCFromStore`

- C: since `4e42485f`, `PCFromStore` writes an alternate description only if it has as many axes as the primary one, the same PC matrix, the same RADECSYS (an empty one when the primary description has none) and the same projection parameters, looking at the alternate's parameters beyond the primary's highest too; the primary values are set before they are compared.
  Before, it compared matrices of different sizes as flat arrays, reading past the primary matrix for an alternate with more axes, and compared an alternate's RADECSYS and parameters with primary values never set when the primary description had none (undefined behaviour).
- Rust: `write_pc` in `fitschan/enc_pc.rs` compares the two matrices as far as the shorter goes, and holds the unset values as absent or `AST__BAD`.
- Java: as C (`FitsEncPc`; `FitsWriteCTest.aSecondarySkySystemWithNoPrimaryOne`, `secondaryProjectionParametersWithNoPrimaryOnes`, `aSecondaryDescriptionWithAnExtraAxis`).

### `IRAFFromStore` writes the primary description only

- C: `IRAFFromStore` writes the primary description alone, its keywords without a version letter, refusing it when the number of CRPIX values differs from the number of pixel axes (`store->naxis`); it stops part way, leaving its cards for `Write` to remove, at a missing CRPIX, CRVAL or CTYPE or a `-TAB` axis; it writes DATE-OBS from MJD-OBS, and MJD-OBS only over a card the header already has (`fitschan.c` `IRAFFromStore`).
- Rust: `encode_wcs_per_plane` in `fitschan/wcs_write/mod.rs` passes the primary plane to `enc_iraf::write_to_cards`, which checks the plane's own axis count, checks CRPIX, CRVAL and CTYPE before writing, and writes DATE-OBS from the plane's stored date string.
- Java: as C (`FitsEncIraf`).

### `AIPSFromStore` and `AIPSPPFromStore`

- C: both write the primary description alone, refusing it when the number of CRPIX values differs from the number of pixel axes (`store->naxis`).
  Writing CRPIX, CRVAL and CTYPE stops at a missing value or a `-TAB` axis, but CDELT, CUNIT, CROTA (or the CD matrix), EPOCH, LATPOLE, LONPOLE, DATE-OBS, MJD-OBS, PROJPm and RESTFREQ are still written before the function returns 0, leaving the cards for `Write` to remove.
  `AIPSFromStore` writes CROTA whenever there is a pair of rotation axes, zero included; `AIPSPPFromStore` writes it only when it is not zero, and a CD matrix when the two estimates of CROTA disagree.
  `AIPSPPFromStore` writes any LONPOLE and LATPOLE stored, 180 degrees included.
  RESTFREQ is written only with a spectral axis; a spectral axis needs a SPECSYS of LSRK, LSRD, BARYCENT or GEOCENTR and units of Hz or m/s or a multiple of them.
  That a TOPOCENT axis is not written, though one is read, is open upstream as `docs/issues/2026-12-29-aips-topocentric-axis-not-written.md`. **C quirk**.
  Since `acb9ac3c` VELREF gives the standard of rest and the definition of velocity of an axis whose CTYPE does not, when these encodings are read, and is written with them (`fitschan.c` `IsAIPSSpectral`, `AIPSSpectral`).
  DATE-OBS is formatted from MJD-OBS, and MJD-OBS is written only over a card the header already has (`fitschan.c` `AIPSFromStore`, `AIPSPPFromStore`).
- Rust: `aips_store_ok` and `write_to_cards`/`write_to_cards_pp` in `fitschan/enc_aips.rs` check every value before writing; `write_to_cards_pp` leaves out a LONPOLE of 180 degrees; `write_to_cards` writes RESTFREQ without a spectral axis and CROTA only with two or more axes; since `998c931b` `aips_spectral` writes the same four standards of rest as C, where before a TOPOCENT axis was written as `-OBS`; DATE-OBS comes from the store's date string.
- Java: as C (`FitsEncAips`).

### `PROJPm` written by `AIPSPPFromStore` are not read back

- C: `AIPSPPFromStore` writes the projection parameters of the latitude axis as `PROJPm`, but `SpecTrans` translates `PROJPm` to `PV<axlat>_m` only for FITS-PC and FITS-IRAF (`fitschan.c` `SpecTrans`), so a FITS-AIPS++ header read as FITS-AIPS++ loses them. **C quirk**.
- Rust: as C.
- Java: as C.

### The SIN check of `AIPSFromStore`

- C: `AIPSFromStore` sets its status from the SIN projection parameters alone, overriding an earlier refusal for a missing CRVAL on a celestial axis; the description is then refused when CRVAL is written (`fitschan.c` `AIPSFromStore`). **C quirk** (no effect on the result).
- Rust: `aips_store_ok` in `fitschan/enc_aips.rs` combines the checks.
- Java: as C.

### The cards a DSS read uses, and the sign of PLTDECSN

- C: `DSSToStore` reads every keyword with `GetValue`, which marks the card it finds as used: the plate solution's keywords, and PLTSCALE, PPO1, PPO2, PPO4 and PPO5, read only so that they are not copied to another header.
  A required keyword that is missing stops the read, the cards read before it marked (used if Clean is set, made available again otherwise).
  The declination is negative only when the first word of PLTDECSN is `-` (`fitschan.c` `DSSToStore`).
  The description has WCSAXES 2.
- Rust: `read_from_cards` in `fitschan/enc_dss.rs` does not read PLTSCALE, PPO1, PPO2, PPO4 or PPO5, so they stay unused; it takes the declination to be negative when PLTDECSN starts with `-` (so `-5` is negative where C's is positive); and it sets no WCSAXES.
- Java: as C (`FitsEncDss`).

### The azimuth and elevation `CLASSFromStore` writes

- C: AZIMUTH and ELEVATIO convert the celestial CRVAL with SkyFrames matched in the current Frame of the FrameSet written; the result is normalised with the AZEL template SkyFrame, and its first value is taken as the azimuth (`fitschan.c` `CLASSFromStore`).
- Rust: `write_azel` in `fitschan/enc_class.rs` normalises with the matched AZEL Frame, and takes the azimuth from its longitude axis.
- Java: as C (`FitsEncClass`).

### `ClassTrans`

- C: `SpecTrans` calls `ClassTrans` for the primary description of a FITS-CLASS header after translating DATE-OBS and before the SAO, NCP, ATF and GLS translations.
  Since `0abd763a` the frequency axis is the first with a CTYPE of FREQ, ignoring case and trailing spaces, where before it was found from the indices of the celestial axes; its CRVAL has the rest frequency added, and SPECSYS becomes `SOURCE`.
  It reports `AST__BDFTS` when there is neither RESTFRQ nor RESTFREQ, when there are celestial axes and the first other axis is not a frequency, and when the frequency axis has no CRVAL.
  ZSOURCE comes from the ratio of the reference channel's frequencies in the two rest frames, and is left out if that frequency is within a factor of 1000 of zero or the velocity is not below that of light; before `0abd763a` it came from the difference of two radio velocities, which do not add.
  It writes these with no comment, and warns (`badval`) when there is no VELO-xxx keyword, assuming LSRK and a velocity of zero.
  Since `f8e8fc3a` every CLASS velocity keyword is used, not only the first found.
  A blank projection code becomes `-GLS`; since `e5ffdda6` `SpecTrans` then reads the codes again, so this is translated to `-SFL` as the AIPS GLS projection, where before it gave a WcsMap of type `AST__GLS`.
- Rust: as C, but the cards it writes have comments (`translate_class`, `fitschan/spec_trans.rs`).
- Java: as C (`FitsSpecTrans`; `FitsChanClassTest`).

### Which CTYPE values `WcsSpectral` takes as spectral

- C: `IsSpectral` compares the first four characters of the CTYPE, without trailing spaces, with the ten FITS-WCS paper III codes case by case, and accepts the axis only when the algorithm code after them is blank or starts with `-`; any other axis is left to `WcsOthers` as a linear axis (`fitschan.c` `IsSpectral`), so `freq` gives a plain Frame axis with Domain `FREQ`.
- Rust: `parse_spectral_ctype` in `fitschan/wcs_spectral.rs` takes the first four characters through `SpecSystem::parse`, which ignores case and accepts the long System names, and does not check the algorithm code, so `freq` makes a SpecFrame and `FREQXYZW` fails with an unknown algorithm code.
- Java: as C (`FitsWcsSpectral.spectralAxes`, `FitsStore.isSpectral`).

### The order of the SpecFrame settings in `WcsSpectral`

- C: sets System, the reference position, Unit (CUNIT, or the system's default unit, which is blank for ZOPT and BETA), Epoch, RestFreq (set to `AST__BAD` when there is neither RESTFRQ nor RESTWAV), ObsLat/ObsLon/ObsAlt, SourceVRF, SourceVel, StdOfRest and Label, in that order, and then calls `DSBSetUp` with the AXREF value, else the CRVAL value, which is `AST__BAD` when there is neither (`fitschan.c` `WcsSpectral`).
- Rust: `build_spectral_axis` sets StdOfRest second, skips the Unit when it is blank, so a ZOPT or BETA axis with no CUNIT has no Unit set, and gives `dsb_set_up` an observation centre of 0 when there is neither AXREF nor CRVAL.
- Java: as C (`FitsWcsSpectral`); C's blank Unit is set and recorded as the Unit used with the System.

### How `SpectralAxes` tries the non-linear and grism algorithms

- C: `SpectralAxes` tries each System of the `-X2P` algorithm (FREQ, WAVE, AWAV and VELO, but not the one the axis's own System is linearly related to) by converting a copy of the SpecFrame, and each of the grism algorithm (WAVE and AWAV in m) by setting it on a copy of the FrameSet being written; it uses a System whether or not the reference value and the rate convert, and gives `IsMapTab1D` no unit (`fitschan.c` `SpectralAxes`).
- Rust: `try_x2p_cascade` and `try_grism_cascade` in `fitschan/fset_to_store/spectral_axes.rs` convert clones of the SpecFrame and join the conversion to the pixel to world Mapping themselves; they pass to the next System when the reference value or the rate does not convert; `is_map_tab_1d` is given the linear Unit.
- Java: as C (`FitsSpectralAxes`).

### The keywords `SpectralAxes` stores

- C: `SpectralAxes` describes every SpecFrame axis of the world Frame; uses the reference value it has even when it is bad; takes a set Label, blank or not, as the CTYPE comment and CNAME; gives the Local_group standard of rest as `LOCALGRP` (`GetFitsSor`); and finds VELOSYS by setting SourceVRF and SourceVel on the SpecFrame in the FrameSet, setting them back only when SourceVel was set, so that SourceVRF is left set (`fitschan.c` `SpectralAxes`).
- Rust: `spectral_axes` in `fitschan/fset_to_store/spectral_axes.rs` describes the first spectral axis only; describes none when the reference value is bad; skips a blank Label; gives `LOCAL` for the Local_group standard of rest; and finds VELOSYS on a clone of the SpecFrame.
- Java: as C (`FitsSpectralAxes`).

### The default reference value of `SpectralAxes`

- C: the default reference value is the middle of the spectral range when the size of the one pixel axis that feeds the spectral axis is known, found by splitting the inverted pixel to world Mapping, and otherwise the lowest value over the pixels assumed for the axis, or, since `c0962e3d`, the value at pixel 1 if that value is not at a corner of the pixel grid (`fitschan.c` `SpectralAxes`).
  The Rust repository's `docs/issues/c-library-quirks.md` lists this as a fix made after the pin (upstream e09bc221), but the pinned C has it, as commit 0dfd0f74.
  It also has the fixes the same file lists as upstream 85e75a4e (`IsMapLinear` centres the values it fits, as d2c047eb) and 7f4ba71d (`AddVersion` takes the pixel to world Mapping again after the axes are described, as 12e9ed4a).
- Rust: as C.
- Java: as C (`FitsSpectralAxes`, `FitsIsMapLinear`, `FitsFsetToStore.addVersion`).

### The MathMap of `LogAxis`

- C: `LogAxis` makes the MathMap `logs=log(s)`, inverse `s=exp(logs)`, with SimpFI and SimpIF set, tests the axis with it and puts the same MathMap in the `-LOG` Mapping it returns; it tests neither the axis index nor whether the reference value is finite (`fitschan.c` `LogAxis`).
- Rust: `log_axis` in `fitschan/fset_to_store/log_axis.rs` makes the MathMap without SimpFI and SimpIF, and returns `None` for an axis index out of range or a reference value that is not finite.
- Java: as C (`FitsOtherAxes.logAxis`).

## Resampling

### Fitting the inverse of the Mapping while resampling

- C: `ResampleAdaptively` inverts the Mapping in place with `astInvert`, calls `astLinearApprox`, and inverts it back; the Mapping is the caller's own when the output region has 1024 pixels or fewer, or the Mapping is already simplified, since `astSimplify` then returns it.
- Rust: `Resampler::adaptively` in `mappings/resample/mod.rs` copies the Mapping and inverts the copy before each fit.
- Java: `Resample.adaptively` fits the inverse transformation directly (`LinearApprox.linearApprox` with `forward` false), which gives C's fit without inverting or copying the Mapping.

### Array lengths in resampling

- C: cannot check the lengths of the arrays it is given.
- jniast: throws `IllegalArgumentException` ("bound arrays too short", "data/variance arrays too short") when a bound array has fewer elements than its number of dimensions or a data or variance array fewer than its grid has pixels.
- Rust: `resample` reports AST__DIMIN when a data or variance array has a length other than its grid's number of pixels, or bound arrays differ in length.
- Java: AST__DIMIN with Rust's messages when a data or variance array has fewer elements than its grid has pixels, or a bound array fewer than the number of dimensions given; a longer array is accepted and its leading elements used, as in C and jniast (see "Array arguments longer than needed").

### The bad value NaN in resampling

- C: an input pixel is bad when it equals `badval` in the data type, so with `badval` NaN (as SPLAT and astgui pass it) no pixel is ever bad, even with `AST__USEBAD`, and NaN data reaches the output through the interpolation; output pixels with no value are still set to NaN and counted (`InterpolateNearest<X>`, `InterpolateLinear<X>`). **C quirk.**
- Rust: as C.
- Java: as C; probe `src/test/resources/probes/resample_nan_probe.c` (`ResampleNanTest`).

### The `SombCos` resampling kernel is half `Somb` except at zero offset

- C: `SombCos` forms its first factor as `J1(x) / x`, where `Somb` uses `2.0 * J1(x) / x`, but takes it as 1 at zero offset, so the pixel at the interpolation point counts twice as heavily as the documented kernel `somb(pi*x)*cos(k*pi*x)` would make it. **C quirk.**
- Rust: as C (`kernels::somb_cos`).
- Java: as C (`ResampleKernels.sombCos`); the oracle case `sombcos_unit` pins it.

### Block averaging keeps one bad-variance flag per block

- C: `InterpolateBlockAverage<X>` resets `bad_var` only when it starts a block, so for a signed type without `AST__USEBAD` a negative variance leaves out the rest of the block, and with `AST__USEBAD` the output variance is bad exactly when the variance of the block's last good pixel was. **C quirk.**
- Rust: as C (`interp::block_average`).
- Java: as C (`ResampleInterpolators.blockAverage`); the oracle cases `blockave_novarbad` and `blockave_win3` fail if the flag is reset for each pixel.

### Block averaging with a zero variance

- C: `InterpolateBlockAverage<X>` weights each pixel by `1.0 / var` and leaves out only negative variances (and, with `AST__USEBAD`, bad ones), so a zero variance gives an infinite weight, and the value `sum / wtsum` and the variance `sum_var / (wtsum * wtsum)` are NaN.
  A NaN passes `CALC_AND_ASSIGN_OUTPUT`'s range test (`val <= LO_<X> || val >= HI_<X>` is false), so it is assigned and not counted as bad: a `double` or `float` output and its variance are NaN, and for `long`, `int`, `short` and `byte` C converts the NaN to the type, which is undefined (UBSan reports it).
  The pinned library on AArch64 gives 0; other platforms need not (x86-64's conversion instructions give `INT_MIN` for `int` and `LONG_MIN` for `long`). **C quirk.**
- Rust: as C, with Rust's `as`, which gives 0 for a NaN (`interp::block_average`, `PixelValue::from_sum`).
- Java: as the pinned library on AArch64: `PixelArray.overflows` is false for a NaN, and Java's casts give 0 for a NaN (`short` and `byte` through `int`), so an integer output and its variance are 0 (`ResampleInterpolators.blockAverage`, `PixelArray.setResampled`); the differential run against C found the outputs identical.

### Block averaging at a position far outside the input grid

- C: `InterpolateBlockAverage<X>` takes the pixel index of a position as `(int) floor(x)` and the block's bounds as `ix - neighb + 1` and `ix + neighb` in `int`, with no test that the position lies in the grid; for a position beyond the range of an `int` the conversion is undefined, and so is an overflow of the bounds, so with `npix` of zero or less, whose block is empty, a position that far outside need not give a bad output. **C bug.**
- Rust: `x.floor() as i64` saturates, and the bounds are formed in `i64`, which overflows (a panic in a debug build) for a position at or beyond 2^63 with `npix` of zero or less.
- Java: an empty block, and so a bad output, wherever the position lies: `ResampleInterpolators.blockIndex` holds the index within 2^32 of the grid, which leaves every block the same since a block reaches less than 2^31 pixels, and keeps its bounds within a `long` (`ResampleArgumentsTest.anEmptyBlockIsBadAtAnyPosition`).

### Flux conservation of an integer output beyond its type's range

- C: `ConserveFlux<X>` scales each output with `out[off] *= factor`, converting the product back to the type with no range check, which is undefined when it lies outside the type's range (UBSan reports it for `short` and `signed char`); the pinned library on AArch64 converts to a 32-bit (or, for `long`, 64-bit) integer, saturating, and keeps the low 16 or 8 bits for `short` and `signed char`.
  It also leaves alone any output equal to the bad value, so a good integer output that equals it is not scaled. **C quirk.**
- Rust: converts with `as`, which saturates to the type's own range (`PixelValue::from_f64`), so a `short` or `byte` product beyond the range differs from the pinned library.
- Java: as the pinned library on AArch64 (`Resample.conserveFlux`, `PixelArray.set`: Java's `(int)` and `(long)` casts saturate, and `short` and `byte` go through `int`); the differential run against C found the outputs identical.

### A caller's kernel or interpolation function that fails

- C: the caller's function reports a failure by setting the status, and `InterpolateKernel1<X>` or `ResampleSection` adds a message and passes that status on; the output keeps what was set before the failure, and `ConserveFlux<X>` does not scale the failing block.
- jniast: `fukern1` and `fuinterp<X>` set `AST__UK1ER` and `AST__UINER` when the Java method throws.
- Rust: the caller's function returns an error, which `resample` returns with C's message added.
- Java: an `Exception` thrown by a `Ukern1Calculator` or `UinterpCalculator` becomes an `AstException` with jniast's status, C's message and the exception as its cause; an `Error` passes through unchanged; the output is C's (probe `src/test/resources/probes/resample_callback_probe.c`, `ResampleCallbackTest`).

### Elementary functions in the resampling kernels

- C: the kernels call the C library's `sin`, `cos` and `exp`.
- Rust: as C (the `f64` methods, which call the platform's library).
- Java: the kernels call `java.lang.Math`, which can differ from C's library in the last bit; eight `double` cases of the resample oracle miss their hash on AArch64 macOS by at most 7.1e-15.
  `ResampleOracleTest` compares every case whose kernel calls these functions value by value with probe `src/test/resources/probes/resample_kernel_probe.c`, within a bound worked out for each output pixel from its weights (about 1e-12 for `double`; one for an integer type, whose value must also lie clear of the type's range limits).

### Resampling with the `AST__GAUSS` scheme

- C: `astResample<X>` accepts `AST__GAUSS`.
- jniast: `Mapping.Interpolator` has no factory for it, though `Mapping.Spreader` has `gauss`.
- Java: as jniast for the public API; resampling accepts the scheme, which the tests reach through the package-private `Interpolator` constructor.

## Rebinning

### Variances in `rebin`

- C: `astRebin<X>` rebins variances only with the flag `AST__USEVAR` and both variance arrays; given an output variance array without it, C sets the array to zero (and bad where `wlim` sets the data bad).
- jniast: `rebin` and `rebinI/F/D` pass `AST__USEBAD` alone, and the output variance array only with the input one, so C zeroed the output variances and never filled them, though jniast's documentation promises them.
- Rust: `rebin` takes `use_var` as a flag of its own.
- Java: `AST__USEVAR` is added when both variance arrays are given, so the variances are rebinned; with either array absent the flags are jniast's and the result is unchanged, the output variances, if given without input ones, being left as they are, as jniast leaves them (probe `src/test/resources/probes/rebin_jniast_probe.c`, `RebinJniastTest`).

### Array lengths in rebinning

- C: cannot check the lengths of the arrays it is given.
- jniast: throws `IllegalArgumentException` ("bound arrays too short", "data/variance arrays too short") before calling C.
- Rust: `rebin` reports AST__DIMIN before C's checks, when bound arrays differ in length or a data or variance array has a length other than its grid's number of pixels, and leaves the output alone.
- Java: AST__DIMIN with Rust's messages, before C's checks and leaving the output alone, when a bound array has fewer values than the number of dimensions given or a data or variance array fewer elements than its grid has pixels; a longer array is accepted and its leading elements used, as in C and jniast (see "Array arguments longer than needed").

### `astRebin<X>` zeroes only the first output value after an argument error

- C: `Rebin<X>` reports an error in its arguments and carries on to zero the output, whose number of pixels it counts only once its checks have passed, so after an error in the axis counts, bounds, tolerance, initial scale size or region only the first output value (and variance) is zeroed; after a later error, such as a Mapping with no forward transformation, the whole output is. **C quirk.**
- Rust: as C.
- Java: as C, as far as the output array goes (an empty array is left alone); `RebinOracleTest.errorsMatchC` records the first two output values after each error.

### Adding a contribution to an `int` output pixel

- C: `SpreadNearest<X>` and `SpreadLinear<X>` add `CONV(IntType, c)`, an `int` for `int` data, so the sum is `int` arithmetic, as `SpreadKernel1<X>`'s `out[off] += c` is; overflow is undefined (UBSan reports it in `SpreadKernel1I`), and the pinned library wraps.
  Each contribution `c = CONV(IntType, pfac * in)` is converted to `int` with no range check, and each variance contribution `CONV(IntType, in_var * pfac * pfac)` is a `double` (the conditional in `CONV` takes the type of its `double` branch), so `out_var` is summed in `double` and converted back to `int`; both conversions are undefined beyond the range of `int` (UBSan reports the second in `SpreadNearestI`), and the pinned library on AArch64 saturates. **C quirk.**
- Rust: `SpreadNearest<X>` and `SpreadLinear<X>` add through a `double` and convert the sum, which saturates on overflow (`spread::Accum::deposit`).
- Java: as the pinned library on AArch64: `PixelArray.add` wraps, and `PixelArray.conv` and the variance sum use Java's saturating `(int)` cast (`RebinSpreaders.deposit`); two contributions of `INT_MAX - 5` to one pixel give C's -12 for the value and `INT_MAX` for the variance with the nearest, linear and sinc spreaders; no oracle case overflows.

### Rebinning with the `AST__SOMB` and `AST__SOMBCOS` schemes

- C: `astRebin<X>` accepts both schemes.
- jniast: `Mapping.Spreader` has no factory for either.
- Java: as jniast for the public API; rebinning accepts the schemes, which the tests reach through the package-private `Spreader` constructor.

### The arguments of `rebinSeq`

- C: `astRebinSeq<X>` takes its flags as an `int`, and with `AST__PARWGT` the weight of the input pixels as the first of the spreading parameters.
- jniast: lacks the function.
- Rust: `rebin_seq` takes a `RebinSeqFlags` with a field for each flag, and the weight as C does.
- Java: `rebinSeqD` and its like take a `RebinFlags`, which has a property for each flag and holds the weight, so that a `Spreader` means the same for `rebin` and `rebinSeq`.
  `UB` has no Java type.

### Array lengths in `rebinSeq`

- C: cannot check the lengths of the arrays it is given.
- Rust: `rebin_seq` reports AST__DIMIN when an array has a length other than the one its grid needs.
- Java: AST__DIMIN before C's checks, leaving every array alone, when an array is shorter than its grid needs, `weights` shorter than the output grid, or twice it with `GenVar`, or `nused` empty; a longer array is accepted.
  As in C, any other error still lets `RebinInit` set the arrays to zero and `RebinEnd` normalise them (**C quirk**), and the error for a missing weights array or count replaces an earlier one (`RebinSeqOracleTest.errorsMatchC`).

### A call of `rebinSeq` with no input

- C: `AST__REBININIT` has no effect with a null `in`, against the prologue, and the interface that takes `int` bounds crashes if the input's are null (**C bugs**, `docs/c-library-bugs.md`, "A rebinning sequence is not started by a call with no input" and "Null bounds with no input crash `astRebinSeq<X>`").
- Rust: nothing is set to zero, as in C.
- Java: nothing is set to zero, as in C, and the arguments that describe the input may be null.

### Elementary functions in the rebinning kernels

- C: the kernels call the C library's `sin`, `cos` and `exp`.
- Rust: as C.
- Java: the kernels call `java.lang.Math`, which can differ from C's library in the last bit; seven `double` cases of the rebin oracle miss their hash on AArch64 macOS.
  `RebinOracleTest` compares every case whose kernel calls these functions value by value with probe `src/test/resources/probes/rebin_kernel_probe.c`, within a bound worked out for each output pixel from the contributions it receives (about 1e-14 to 1e-12 for `double`; for `int`, one for each contribution lying within its bound of a half-integer), and checks that each sum of weights lies clear of the weight limit.
  With the `VarWgt` flag `rebinSeq` calls `pow` too, for grids of more than two dimensions; `RebinSeqOracleTest` compares the five cases that call an elementary function with probe `src/test/resources/probes/rebinseq_kernel_probe.c`, within limits that carry the uncertainty of each weight through the arithmetic of the sequence.

## Graphics

### The value of the `Colour` attribute

- C: `grf_pgplot.c` takes the value as an index into PGPLOT's table; `grf_plplot.c` and `grf_log.c` pass it to PLplot's own colour map 0, where 1 is red (**C bug**, recorded in `c-library-bugs.md`).
- Rust: `SvgGrf` copies PLplot's map 0, as `grf_log.c` does, and the Rust demo uses PGPLOT's table.
- Java: 1 to 15 are PGPLOT's table in `DefaultGrf` and `SvgGrf` (1 white, 2 red, 3 green, 4 blue, 5 cyan, 6 magenta, 7 yellow, 8 orange, 9 yellow-green, 10 green-cyan, 11 blue-cyan, 12 blue-magenta, 13 red-magenta, 14 dark grey, 15 light grey).
  `DefaultGrf` also reads 0 as opaque white, as jniast does, and any other value as a 32-bit `0xAARRGGBB`, a zero top byte meaning an opaque `0xRRGGBB`; jniast drew 1 to 15 and every value with a zero top byte fully transparent.
  `SvgGrf` reads the value the same way, rounded half away from zero as C rounds an index: 0 is the black of its background, and any other value is `0xAARRGGBB` with a zero top byte meaning an opaque `0xRRGGBB`; an alpha byte below 255 is written as `stroke-opacity` or `fill-opacity`.
  The patched `grf_log.c` draws a value outside 0 to 15 as colour 1, so the one line of the probe that draws after setting colour 16 differs (C `#ffffff`, Java `#000010`); `GrfTest` leaves it out of the comparison and checks that it still differs.
  `LogGrf` logs the value it is given, as `grf_log.c` does.
  `GrfTest` and `DefaultGrfTest` check the table.

### `SvgGrf` draws on a centred square by default

- C: `grf_log.c` maps graphics coordinates 0 to 1 onto the page with a different scale on each axis, draws text 14 pixels high whatever the page, and measures it as 0.6 of its height per character (**C bug**, recorded in `c-library-bugs.md`, "The logging module's SVG draws every circle as an ellipse").
- Rust: `SvgOptions.equal_aspect`, off by default, draws as PGPLOT draws after `PGWNAD(0, 1, 0, 1)`: on the largest square centred in the page inside a margin of four character heights, with characters 1/40 of the shorter side high, text turned to a tenth of a degree, drawn in Helvetica and measured with its widths.
- Java: `SvgGrf(Writer)` and `SvgGrf(Writer, int, int, boolean, boolean)` with `equalAspect` true do the same as Rust, so the default departs from C's drawing; with `equalAspect` false the SVG is C's byte for byte.
  Every test that compares `SvgGrf` with C (`GrfTest`, `GrfLogTest`, `GridCTest` and the others that name C's output) passes `equalAspect` false; `SvgGrfEqualAspectTest` translates the four equal-aspect tests of the Rust port.
  The colours stay PGPLOT's table in both modes, and a `Plot` still sees the 200 mm page of C's queries, resized in equal-aspect mode so that a character is as high as it is drawn.
  The checking tool's Java SVG panel uses the default, and its C panel shows C's stretched reference.

### `DefaultGrf` blanks the box under each text

- C: `grf_log.c` writes a polygon of the text's box in the background colour before each SVG text (`svg_erase`, "as PGPLOT does", `grf_log.c:92`), so lines drawn earlier stop short of labels.
- Rust: `SvgGrf` does the same by default (`erase_under_text`).
- Java: `DefaultGrf` fills the box the glyphs of each text cover (their visual bounds, placed and turned as the text is), with a margin of a tenth of the font's height, with the background before it draws the text, so grid lines stop short of labels in a live panel as they do in the SVG.
  The box is not the logical box `txExt` reports, which reaches the font's full descent below the baseline (3 pixels for the 14-point default font): `Plot` leaves a numerical label 1% of the plotting area's smaller side from the curve it labels, less than that descent on a panel a few hundred pixels across, so filling the logical box erased the curve beside the labels `-30` and `-60` of the `hpx` case.
  The margin, the side padding of C's box, keeps a line that ends at a text, such as the meridian at the `hpx` case's label `180`, from touching it; with the line's own half width it stays clear of the curve beside a label when the plotting area's smaller side is more than about 200 pixels at the 14-point default font.
  C's own box shaves the curve beside such labels too (`docs/c-library-bugs.md`, "The logging module's SVG blanks the curve beside a numerical label").
  The colour is the background of the component given to the `DefaultGrf(JComponent)` constructor, else the colour a caller gives `setBackground(Color)` (with `getBackground()`, both additions to jniast), else nothing is blanked, which is how jniast draws; the fill is opaque whatever the alpha of the colour.
  `Graphics2D.getBackground()` is never read, since a fresh `Graphics2D` is black whatever it paints onto and a set one cannot be told from that: an application painting a `Plot` on a light panel without calling `setBackground` would otherwise get black boxes behind every label.
  A caller wanting PGPLOT's blanking gives the colour of the surface (the `Plot`'s own `DefaultGrf` is reached through `getGrf`).
  jniast drew text over whatever was there, so this departs from jniast and matches PGPLOT and C's logging module.
  `DefaultGrfTest` checks the box against `txExt` pixel by pixel, a component's background, the opaque fill, and that with neither a component nor a colour nothing is blanked.

### The switch for escape sequences in text is one for the whole program

- C: `astEscapes` turns escape sequences in values read as strings on or off for the current thread.
- Rust: the switch is per thread.
- Java: `GrfEscape.setEscapes` is one switch for the whole program, held in an `AtomicBoolean` (`Escapes.setEscapes`), as jniast's public static method is: an application may set it on one thread and draw on Swing's event thread.
  It acts on `getC` and on the typed getters of the free-text attributes (`getID`, `getIdent`, `getTitle`, `getDomain`, and `getLabel`, `getSymbol`, `getUnit`, `getNormUnit` and `getFormat` of a Frame), which jniast routes through `astGetC`: they remove the escape sequences unless it is on.
  Everything inside the library reads the value as set, as C's internal readers (`astGetLabel`, `astGetDomain` and the like) do: the text dump, copies, the FITS writers, Domain and Unit comparisons, parsing and error text go through the `raw*` readers of `Frame` and `AstObject`, and `get` returns the stored value, so `getC` strips once, as `astGetC` does after its `GetAttrib`.
  The getters of attributes that cannot hold an escape sequence (`getSystem`, `getProjection` and the like) are not wrapped, since removing escape sequences would change nothing.
  `GrfEscape.findEscapes` gives the escape type and value of `astFindEscape`, which reads `%-` as `GRF__ESPSH` and `%+` as `GRF__ESPOP`, the other way round from `GrfEscape.getText` (jniast's text for the two codes).
  `EscapeTest` checks the switch from two threads.

### `SvgGrf` writes the characters XML cannot hold as U+FFFD

- C: `SvgEscaped` escapes `&`, `<`, `>` and `"` and writes every other byte of the text as given, so a control character other than tab, newline and carriage return makes the SVG not well formed.
- Rust: replaces the control characters other than tab, newline and carriage return, U+FFFE and U+FFFF with U+FFFD.
- Java: as Rust, and an unpaired surrogate too (`GrfTest.charactersXmlForbidsAreReplaced`, `GrfBackendsTest.awkwardTextThroughEveryBackend`).

### `LogGrf` and `SvgGrf` measure text in characters

- C: `TextBox` takes the width of the text as `strlen( text ) * chr_ht * 0.6`, so each byte of a UTF-8 character counts, and the box of `"°"` is two characters wide.
- Rust: counts characters.
- Java: counts characters (code points), so an accented letter, and a character outside the Basic Multilingual Plane, is as wide as any other.
  The three calls of the probe whose text is not ASCII are left out of the comparison with C and checked to still differ (`GrfTest.textWidthExclusionsStillDiffer`).

## Plot

### A Plot read from a Channel, or made with a null Frame, has a graphics system

- C: a Plot read from a dump has no graphics functions until `astGrfSet` gives it some, and drawing then fails.
- jniast: a Plot made by the Rectangle2D constructors has a `DefaultGrf`; one read from a Channel has none, and drawing through it throws `NullPointerException`; its constructor throws `NullPointerException` for a null Frame, though its documentation says null gives a default 2-D Frame.
- Java: a Plot read from a Channel draws through a `DefaultGrf` until `setGrf` gives it another, as a constructed one does (`PlotTest.aPlotReadFromAChannelDrawsThroughADefaultGrf`); a null Frame gives a default 2-D Frame, as C and jniast's documentation say (`PlotTest.aNullFrameGivesADefaultFrame`).

### An exception a Grf throws becomes an `AstException` that names the Grf call

- C: the graphics function's failure becomes `AST__GRFER` with the message `Graphics error in astGLine.` and the like.
- jniast: the Java exception is still pending when C's error is reported, which JNI leaves undefined.
- Java: the caller sees an `AstException` with status `AST__GRFER`, C's message and the Grf's exception as its cause (`Plot.grfError`, `PlotTest.aGrfExceptionBecomesAnAstExceptionWithItAsTheCause`).

### `Plot.clip` takes bounds of at least the clipping Frame's number of axes

- C: reads as many bounds as the Frame has axes from the arrays it is given.
- Rust: the bounds must be exactly that long, with `ErrorCode::Clpax`.
- Java: as jniast, which throws `IllegalArgumentException` for an array that is too short and ignores any extra elements.

### A third axis of an inverted Plot whose current Frame has two axes

- C: `GetLabelUnits` asks for the primary Frame of an axis the current Frame lacks, which is an `AST__AXIIN` error, so the Native dump of such a Plot (more than two inputs, used inverted) fails.
- Rust: `primary_frame` has no error, so the Plot dumps.
- Java: as C (`PlotTest.aFourthAxisOfAPlotAttributeIsRejected`).

### Negative axis numbers in a Plot attribute name

- C: reports the index it was given.
- Rust: reports 0 for a negative index.
- Java: as C.

### Drawing polylines and text

- C: `Fpoly` and `Text`'s layers sort polylines with `qsort`, whose order of equal keys depends on the platform; `astFindEscape` takes an escape character followed by only white space as an escape sequence.
- Rust: sorts stably; its `find_escape` does not take the white-space case as an escape sequence.
- Java: sorts stably (`PlotCurves.fpoly`) and follows C for the white space (`Escapes.findEscape`), which `PlotDrawTest.textMatchesTheCLibrary` checks against C.

### A sky-axis check on a one-axis current Frame

- C: `AxPlot` asks whether axes 1 and 2 of the current Frame are sky axes, and `astGetAxis` reports `AST__AXIIN` for the axis a one-axis Frame lacks.
- Rust: `get_axis` answers "plain" for a missing axis, so `astGridLine` draws.
- Java: as C (`Frame.getAxis` throws).

### A failed grid puts back the attributes it set

- C: `astGrid` sets LogTicks, LogLabel, Edge, Clip and other attributes of the Plot as it works out the grid and clears them at the end; when it reports an error part way it returns without clearing them, so the Plot keeps them (a get of a used value whose grid fails leaves LogTicks and LogLabel set). **C quirk.**
- Rust: a failed grid puts the Plot's attributes back, and forgets the polylines it had not drawn.
- Java: as Rust (`PlotGrid.grid`; `GridTest.aFailingBackendLeavesThePlotUnchanged`, and `AttrStringsOracleTest.DUMP_EXCLUDED` for the dump that differs from C's).
  The Format and Digits that tick finding sets on the current Frame are put back whether or not it fails.

### Grid lines along the edge between two faces of a projection

- C: a grid line along the edge between two faces of a cube or HEALPix projection (`cobe`, `tsc`, `hpxsky-gal`) is drawn on one face or the other, and breaks at one point or another, according to the last bits of the SphMap and the projection.
  One grid line of `tsc` ends at x = 0.659 with fused multiply-adds and at 0.657 without; `oracle/plot_grid.json` holds the log without.
- Rust: as C; its grid test leaves out the log of `tsc` on a processor without fused multiply-adds.
- Java: gives the logs that C gives without fused multiply-adds, those of `hpxsky-gal` excepted, where which of several meridians is labelled is a tie that C itself breaks differently on macOS and Linux; Java's labels match the references, which were drawn on Linux (`GridCTest.LABEL_TIES`, with `theExcludedLogsStillDiffer`).

### What a grid does not do

- Java does not write the minus signs of numerical labels as U+2212 where a Grf can draw any Unicode character, which Rust does and C cannot (the Java `Grf` has no such capability).
- Numerical labels of equal index are sorted stably, as Rust sorts them; C's `qsort` breaks the ties as the platform does.

### A Plot3D after an error

- C: goes on to draw three edges of the box after `astBorder` has reported an error, and a grid that fails leaves tick values and ForceExterior set in an inner Plot. **C quirk.**
- Rust: draws nothing after an error, and puts back what a grid set.
- Java: as Rust (`Plot3DDraw`; `Plot3DDrawTest`).
  An invisible grid that fails while an inner Plot is brought up to date also puts back LogTicks and LogLabel, as [a failed grid of a Plot](#a-failed-grid-puts-back-the-attributes-it-set) does, so the dump differs from C's in one case (`Plot3DStringsOracleTest.DUMP_DIFFERS`).

### An outline a Plot3D cannot draw

- C: a Region that three Plots cannot show stays in the Plot3D as its current Frame, and later calls fail. **C quirk.**
- Rust: the same, since `draw_region_outline` returns when adding the Region fails; it removes the Region only if the drawing fails.
- Java: removes the Region in both cases (`Plot.regionOutline`; `Plot3DDrawTest.aFailedOutlineLeavesThePlot3DAsItWas`).

### Methods a Plot3D does not have

- C: `astBoundingBox`, `astClip`, `astCurve`, `astGenCurve`, `astGridLine` and `astPolyCurve` report `AST__INTER`.
- Rust: a Plot3D has no such methods.
- Java: `Plot3D` is a `Plot`, as in C, so it has the methods, and they throw with C's status and message; so do `getGrf` and `setGrf`, whose messages are Java's.

### A Plot3D read from a dump

- C: a dump does not hold the graphics box, and the loader leaves it as the memory held; the loader does not check `PixFrm`. **C quirk.**
- Rust: finds the box from the three inner Plots, and refuses with `AST__LDERR` a `PixFrm` that is not the index of a Frame.
- Java: as Rust (`Plot3DSerial`; `Plot3DDumpTest`).

## Tables

### A purge of a Table holding a key of a row below 1

- C: `PurgeRows` (table.c:3699) refuses a key whose row index is beyond the last row (3770) but not one below the first, and counts its value at `w1[ iold - 1 ]` (3778), before the start of its array.
  `astMapPut<X>` refuses such a key, but `astMapRename`, which a Table inherits from KeyMap, does not, so `astMapRename( table, "Fred(1)", "Fred(0)" )` makes one; `astFree` then reports `AST__PTRIN`.
  **C bug** (`docs/c-library-bugs.md`, "`PurgeRows` counts a value of row 0 before the start of its array").
- Rust: `purge_rows` (`table/mod.rs:863`) refuses only a row beyond the last as C does, and indexes its counts with `(i - 1) as usize`, which for row 0 is out of bounds and panics.
- Java: refuses a row below 1 as it refuses one beyond the last, with `AST__INTER` ("Illegal key ... found in a Table") (`Table.purgeRows`; `TableTest.aPurgeRefusesARowBelowTheFirst`).

### An element put in an empty cell of a column of more than one element

- C: `MapPutElem<X>` (table.c:3272) checks the key, the type and the element index, raises Nrow to the cell's row (3321), and then calls KeyMap's `MapPutElem<X>`, which for an absent or undefined entry calls the virtual `astMapPut1<X>` with a vector of one element (keymap.c:8550); the Table's `MapPut1<X>` refuses it with `AST__BADTYP` when the column has more than one element per cell, so Nrow is left raised.
- Rust: the `put_elem` methods (`table/mod.rs:1256`) call `put_1<x>` for an empty cell before `extend_rows`, so the failed put leaves Nrow as it was.
- Java: as C (`Table.mapPutElem<X>`; `TableTest.anElementOfAnEmptyCellIsAVectorOfOne`).

### A cell key whose row index an `int` cannot hold

- C: `ParseKey` reads the row index with `astSscanf( key, "%*[^(]%n(%d) %n", ... )` (table.c:3643), and a `%d` conversion of a number an `int` cannot hold is undefined.
- Rust: `split_cell_key` (`table/mod.rs:231`) reads the row index as an `i64`, refusing only one an `i64` cannot hold, so a key such as `Fred(4294967297)` is a cell of row 4294967297.
- Java: a row index an `int` cannot hold makes the cell name invalid (`AST__BADKEY`, "the cell name is invalid."), since Nrow is an `int` (`Table.parseKey`; `TableTest.cellKeysParseAsCScansThem`).

### The column or parameter definitions read from a dump

- C: `astLoadTable` (table.c:5186 and 5206) keeps the Object read for `Columns` or `Params` as it is, after `astCheckLoaded` has checked it is a KeyMap, so a Table read there holds its definitions in a Table, whose put checks then refuse the definition `astAddColumn` stores (`AST__BADKEY`); an absent item leaves the Table with no KeyMap of definitions, which `ColumnProps` (940) passes to `astClone`.
- Rust: `read_keymap` (`table/serial.rs:93`) keeps only the KeyMap part of a Table read there, and gives an empty KeyMap for an absent item.
- Java: keeps a Table read there, as C does, and gives an empty KeyMap for an absent item, as Rust does (`Table.loadDefinitions`).

### A column whose element count an `int` cannot hold

- C: `AddColumn` (table.c:410) accepts any axis lengths of at least 1, and `GetColumnLength` multiplies them in an `int` (1502), whose overflow is undefined and in practice wraps, so lengths of 65536 and 65536 give a column of 0 elements per cell (a **C bug**, `docs/c-library-bugs.md`, "The length of a Table column whose element count an `int` cannot hold overflows").
- Rust: `add_column` (`table/mod.rs:318`) accepts them too, and `column_length` (612) multiplies them as an `i32` product, which panics in a debug build and wraps in a release build.
- Java: `addColumn` refuses such a shape with `AST__DIMIN` ("The axis lengths for new column ... give more elements than a column can hold") (`Table.addColumn`; `TableTest.aColumnTooLargeToCountIsRefused`).
  A Table read, where C's `astLoadTable` and Rust's `from_node` take the column definitions as they are, refuses with `AST__LDERR` a column whose `Shape` has a length below 1 or lengths whose product an `int` cannot hold, or whose stored `Length` is not that product (1 for a column with no `Shape`), so nothing `addColumn` makes is refused (`Table.checkLoadedShape`; `CorruptInputTest.tableColumnShapesAreCheckedWhenRead`).

### The data type named by the error of a put of the wrong type

- C: the `AST__BADTYP` messages of `MapPut0<X>`, `MapPut1<X>` and `MapPutElem<X>` (table.c:3032, 3164 and 3303) name the type of the value put with the C type the macro is expanded for (`#Xtype`), such as `unsigned char`, `const char *` and `AstObject *`, and `const unsigned char` and `const char *const` for `MapPut1<X>`, and the column's type with `TypeString`.
- Rust: names both with `type_string` (`table/mod.rs:203`), C's `TypeString` names, such as `byte`, `string` and `Object`.
- Java: as C (`Table.cScalarType` and `cVectorType`; `TableTest.aPutOfTheWrongTypeNamesItsCType`, whose texts are those C gives).

## FitsTables

### The null values given to astGetColumnData

- C: `GetColumnData` (fitstable.c:1500) passes `fnull` and `dnull` through `astCheckNaNF` and `astCheckNaN`, which turn the finite sentinels `AST__NANF` and `AST__NAN` (`-0.95*FLT_MAX` and `-0.95*DBL_MAX`, pointset.h:289 and 319) into NaN; `testfitstable.c:303` asks for NaN that way.
- Rust: `get_column_data` (`fitstable/mod.rs:734`) uses `fnull` and `dnull` as given, so a NaN is given as NaN, and the sentinel value is a finite value that fills empty cells and replaces infinite and NaN values.
- Java: as Rust (`FitsTable.getColumnDataF` and `getColumnDataD`); `FitsTableCTest` gives `Float.NaN` where the C test gives `AST__NANF`.

### TFORM repeat counts and TDIM dimensions beyond the range of an `int`

- C: `GenerateColumns` reads the repeat count and each dimension with `sscanf( ..., "%d%n", ... )` (fitstable.c:1151 and 1233), which is undefined for a number an `int` cannot hold, and multiplies the dimensions in an `int` (1234), whose overflow is undefined and in practice wraps, so a `TDIMn` such as `(65537,65537)` matches a `TFORMn` of `131073J`.
- Rust: `scan_int` (`fitstable/mod.rs:148`) reads an `i64`, and the product saturates (425), so such a `TDIMn` is reported as inconsistent with its `TFORMn` (`AST__BDFTS`), and a repeat count beyond the `int` range makes a column of that length.
- Java: reads and multiplies as Rust does; a repeat count, a dimension or a product of dimensions an `int` cannot hold, which a Table column cannot have, is refused with `AST__BDFTS` ("Keyword ... has unsupported value ...", naming `TDIMn`, or `TFORMn` when there is no `TDIMn`) (`FitsTable(FitsChan)`; `FitsTableTest.aDimensionBeyondTheIntRangeIsRefused`, `aProductOfDimensionsBeyondTheIntRangeIsRefused`, `tdimDimensionsTooLargeToMultiplyDoNotMatchTform`).

### Long values in the FitsTable error messages

- C: the message for inconsistent `TFORMn` and `TDIMn` keywords copies the `TFORMn` value into a 50-character buffer (fitstable.c:1272), cutting it to 49 characters, and the `AST__BADSIZ` message of `PutColumnData` gives both sizes as `(int)` casts of `size_t` values (2219), which wrap beyond the `int` range.
- Rust: gives the whole `TFORMn` value and the sizes as `usize` values (`fitstable/mod.rs:447` and 895).
- Java: as Rust, the sizes as `long` values (`FitsTable.putRows`).

### Cells holding fewer values than the column length

- C: `GetColumnData` reads each cell with `astMapGet1<X>` into the caller's array (fitstable.c:1521 to 1559), which fills only the values the cell holds, so for a cell holding fewer than the column length, such as one of a Table read from a dump, whose cells are not checked, the rest of the cell's part of the array keeps whatever the caller left there.
- Rust: `get_column_data` pads each cell with zeros, or with null bytes for strings (`fitstable/mod.rs:760`).
- Java: pads with zeros, or with empty strings (`FitsTable.getColumnData<X>`).

### Strings of width 0 to store

- C: `astPutColumnData` is given the size of its buffer in bytes, 0 for strings of width 0, so it cannot be given such strings to store.
- Rust: `put_column_data` (`fitstable/mod.rs:870`) clears the column, without an error, for a `ColumnData::String` of `len` 0 holding values.
- Java: `putColumnData(String, 0, String[])` with a non-empty array throws `IllegalArgumentException` (`FitsTableTest.stringsOfLengthZeroAreRefused`).

### The type of the column data stored

- C: `astPutColumnData` takes the data as untyped memory, so data of another type than the column's are stored as the column's type, byte for byte.
- Rust: `put_column_data` (`fitstable/mod.rs:870`) takes a `ColumnData` of one type, and refuses one that is not the column's type with `AST__BADTYP`.
- Java: as Rust, with one `putColumnData` method per type, and one `getColumnData<X>` method per type, which refuses a column of another type with `AST__BADTYP` (`FitsTableTest.aColumnArrayOfTheWrongTypeIsRefused`).

### The strings given by astGetColumnData

- C: `GetColumnData` (fitstable.c:1559) copies each string into a fixed-length field of `astGetColumnLenC` characters, the length of the longest string in the column, padded with nulls.
- Rust: `get_column_data` (`fitstable/mod.rs:734`) gives each string as the bytes of such a field, padded with nulls.
- Java: gives each string without the padding, cut to `getColumnLenC` characters as C's field cuts it, since a Java `String` carries its own length (`FitsTable.getColumnDataC`).

## FitsChan -TAB reads

### The table source

- C: `astTableSource` registers a function that `GetNamedTable` (fitschan.c:14413-14426) calls with the FitsChan, the extension name, version and level, and the status; the function stores the table it reads with `astPutTable`, which stores a copy, and reports failure by setting the status, which ends the read with that error.
  `Copy` gives a copy of the FitsChan no source (fitschan.c:44847-44848).
- Rust: `set_table_source` registers a `TableSource` whose `read_table` returns the table, `None` when it cannot, or an error, which ends the read; the FitsChan stores the table it returns under the extension name asked for (`fitschan/wcs_tab.rs`, `TabReader::named_table`), and a clone has no source.
- Java: as Rust, with the `TableSource` interface; the FitsChan stores a copy of the table returned, as `astPutTable` does (`FitsWcsTab.namedTable`).
  An `AstException` from the source ends the read as a C source setting the status does, so with IgnoreBadAlt set it leaves out an alternate axis description as C does; any other exception ends the read and reaches the caller unchanged, after the cards are restored as for a failed read (`FitsWcsRead.read`; `FitsChanTableSourceTest.anExceptionFromTheSourceReachesTheCaller`).

### Removing the tables a read used

- C: `TabMapping` removes each table it used with `astRemoveTables( this, extname )` (fitschan.c:35157), which splits its argument at commas, so a table whose extension name holds a comma is not removed, and the tables named by its parts are.
- Rust: `tab_mapping` removes each with `map_remove` of the whole name (`fitschan/wcs_tab.rs`).
- Java: as C (`FitsWcsTab.tabMapping` calls `FitsChan.removeTables`).

### The CTYPE value of a `-TAB` axis

- C: `TabMapping` builds the CTYPE value without `-TAB` in a 21-character buffer, the first four characters with `strncpy` and the rest with `snprintf` (fitschan.c:35085-35086), so the value is cut to 20 characters.
- Rust: keeps the whole value (`fitschan/wcs_tab.rs`).
- Java: as C (`FitsWcsTab.tabMapping`).

### A stored table that is not a FitsTable

- C: `GetNamedTable` takes whatever Object the entry of the tables KeyMap holds (`astMapGet0A`, fitschan.c:14431), so a Table that is not a FitsTable is read as one, an Object of another class fails in `astHasColumn` (`astCheckTable`), and an entry that is not an Object fails with `AST__MPGER`; only a FitsChan read from a dump can hold such an entry, since `astPutTables` stores only FitsTables.
- Rust: reports `AST__NOTAB` for any entry that is not a FitsTable (`TabReader::named_table`).
- Java: as Rust (`FitsWcsTab.namedTable`).

## XmlChan

Java reads and writes XML by XML 1.0 (Fifth Edition) and Namespaces in XML 1.0 (Third Edition) where C and Rust depart from them, and follows C elsewhere, but for the Rust departures listed at the end of this section.
`docs/c-library-bugs.md`, "XmlChan reads and writes XML that breaks XML 1.0 and Namespaces in XML", gives every case where C departs from the standard, with the rule that decides it; the entries here are those where Java and Rust differ.
C's behaviour is from `src/test/resources/probes/xmlchan_read_probe.json`, the probe's output for the cases of `xmlchan_read_cases.txt`, which each entry names, and from the bug report's reproducers.
Rust's is from its code at `f3d1870c`, with the file and line, or from running it over the same cases with `tools/xmlchan-rust/run.sh reads src/test/resources/probes/xmlchan_read_cases.txt` (called `reads` below) and over the bug report's writing cases with `tools/xmlchan-rust/run.sh writes` (`writes`).
The Rust files are under `crates/starlink-ast/src/channel/xmlchan/`.

### An unbound prefix

- C: an element whose prefix no declaration binds has no namespace (`xml.c` `ResolvePrefix`, 5663, gives NULL, which `xmlchan.c` `IsUsable`, 5286, takes as none), so `<p:Frame>` reads as a Frame (`std-unbound-prefix`); an attribute's prefix is never resolved, so `p:x="1"` with `p` declared nowhere is read (`std-unbound-attribute-prefix`).
- Rust: as C: `Scope::resolve` (`tree.rs:308`) gives `None` for a prefix that is not bound (`an_unbound_prefix_keeps_no_namespace`, `tree.rs:1386`), and `start_element` (`tree.rs:465`) does not resolve an attribute's prefix; `reads` reads the Frame of both cases.
- Java: Namespaces in XML 1.0 §5, NSC Prefix Declared, makes both documents not namespace-well-formed, and Java refuses them with AST__XMLNM, `The undeclared XML element prefix name "p" was encountered.` and the same for an attribute prefix (`XmlReaderTest.anUnboundPrefixIsRefused`, `anUnboundAttributePrefixIsRefused`).

### A prefix bound to an empty value

- C: keeps the empty value as the prefix's namespace (`astXmlAddURI`, `xml.c:1218`), which `IsUsable` (`xmlchan.c:5217`) takes as a namespace other than AST's: `<p:Frame xmlns:p="">` is AST__BADIN, `Cannot interpret the input data`, and a wrapper `<p:w xmlns:p="">` is passed over at Skip 1 (`std-empty-prefixed-uri`).
- Rust: as C: `Scope::resolve` keeps a blank value bound to a prefix (`tree.rs:323-329`; `a_prefix_bound_to_a_blank_uri_is_a_namespace`, `tree.rs:1369`), and `reads` reads the Frame of `std-empty-prefixed-uri`.
- Java: Namespaces in XML 1.0 §5, NSC No Prefix Undeclaring, forbids the declaration, and Java refuses it with AST__XMLNM, `An empty string was supplied instead of an XML namespace URI for the prefix "p".` (`XmlReaderTest.aPrefixBoundToABlankUriIsRefused`).

### The other namespace rules

- C: applies none of the rules of Namespaces in XML 1.0 §3 for the reserved prefixes and namespace names, takes the prefix `xml` as bound to nothing, takes `xmlns:=` and a prefix outside ASCII as a declaration of the default namespace (`astXmlAddURI`, `xml.c:1274-1278`, through `memory.c` `astChrLen`), takes a default namespace of white space as none (`DefaultURI`, `xml.c:3596`), passes over a PI target holding a colon in an element it passes over, and reads two attributes with the same namespace and local name; the bug report's table gives each case and its C lines.
- Rust: reads every one of these documents as C does but `std-non-ascii-prefix-declared`, which it reads as the standard says: `Scope::resolve` (`tree.rs:308`) knows no reserved prefix or namespace name and takes a blank default namespace as none (`tree.rs:326`); `reads` reads the Frame of `std-leading-colon`, `std-empty-declared-prefix`, `std-attribute-repeated-by-namespace`, `std-xmlns-prefix-declared`, `std-xml-prefix-rebound`, `std-xml-prefix-undeclared`, `std-xmlns-element-prefix`, `std-xml-namespace-bound`, `std-xmlns-namespace-bound`, `std-xml-namespace-default`, `std-xmlns-namespace-default`, `std-xml-prefix-empty-uri`, `std-default-namespace-white-space`, `std-pi-target-colon` and `std-pi-target-colon-in-wrapper`.
- Java: refuses each as the standard says, with AST__XMLNM for a name or declaration, AST__XMLWF for the repeated attribute and AST__XMLPT for the PI target, binds `xml` to its namespace name without a declaration, so `<xml:Frame>` is no Frame (AST__BADIN), and takes `xmlns=" "` as a namespace, so the Frame in it is foreign (AST__BADIN); the tests are `XmlReaderTest.aNameStartingWithAColonIsRefused`, `aDeclarationOfAnEmptyPrefixIsRefused`, `attributesWithOneNamespaceAndLocalNameAreRefused`, `aDeclarationOfThePrefixXmlnsIsRefused`, `thePrefixXmlBoundToAnotherNamespaceIsRefused`, `thePrefixXmlIsBoundWithoutADeclaration`, `reservedPrefixesAndNamespacesAreRefused`, `aDefaultNamespaceOfWhiteSpaceIsANamespace`, `aPrefixOutsideAsciiIsDeclared` and `aPiTargetWithAColonIsRefusedAnywhere`.

### References in a namespace declaration

- C: keeps the value of a namespace declaration as written, so `xmlns="http://www.starlink.ac.uk/ast/xml&#47;"` is not AST's namespace and the Frame is AST__BADIN, `Cannot interpret the input data` (`std-reference-in-namespace`).
- Rust: as C: `start_element` keeps a declaration's value as written (`tree.rs:474-479`; `namespace_uris_are_kept_as_written`, `tree.rs:1347`), and `reads` gives C's error.
- Java: a namespace declaration is an attribute (Namespaces in XML 1.0 §3), whose value XML 1.0 §3.3.3 decodes, so the Frame is in AST's namespace and is read (`XmlTokenizerTest.referencesInANamespaceDeclarationAreDecoded`); a message quotes the declaration as written, as C does (`XmlReaderTest.namespaceUrisAreQuotedAsWritten`).

### References and white space in an attribute value

- C: keeps a numeric character reference as written, and a tab, line feed or carriage return as itself (`RemoveEscapes`, `xml.c:5493`): `value="a\tb&#9;c"` gives the Title `a`, tab, `b&#9;c` (`std-attribute-value-white-space`), and `value="a&#1;b"` the Title `a&#1;b` (`std-reference-to-forbidden-character`).
- Rust: decodes references with quick-xml's `unescape` (`decode_text`, `tree.rs:433`, called at `tree.rs:482`), which does not normalise white space, so `reads` gives the Title `a`, tab, `b`, tab, `c` for `std-attribute-value-white-space`, and reads `&#1;` as U+0001, a character XML 1.0 §2.2 `[2] Char` excludes, for `std-reference-to-forbidden-character`.
- Java: normalises as XML 1.0 §3.3.3 says, a tab, line feed or carriage return written as itself becoming a space and one written as a reference keeping its character, so the Title is `a b`, tab, `c` (`XmlTokenizerTest.attributeValueWhiteSpaceIsNormalisedButReferencesKept`, `numericReferencesAreDecoded`), and refuses `&#1;` by §4.1, WFC Legal Character, with AST__XMLWF (`XmlTokenizerTest.aForbiddenCharacterIsRefused`).

### How a message quotes attribute values and character data

- C: quotes a start tag as `FormatTag` rebuilds it, each attribute value as `RemoveEscapes` left it and then escaped by `AddEscapes`, so `x="&#65;"` is quoted `x="&amp;#65;"`, and each namespace declaration as written (`c-eof-in-element-quoted-values`); it quotes character data outside every element as `RemoveEscapes` left it, `"&#65; & b"` (`c-text-outside`).
- Rust: quotes each attribute value decoded and then escaped (`tag_text`, `tree.rs:216`, escaping at `tree.rs:233`), `x="A"`, and character data decoded, `"A & b"` (`reads`); it quotes namespace declarations as written, as C does.
- Java: as C (`XmlReaderTest.namespaceUrisAreQuotedAsWritten`, `textOutsideEveryElementIsQuotedAsCQuotesIt`, and both cases in `XmlChanReadErrorsTest.everyProbeCaseReadsAsCOrAsTheStandardSays`).

### A reference to white space outside every element

- C: refuses `&#32;<Frame/>` with AST__XMLCM, the reference not being white space as written (`c-text-outside-space-reference`).
- Rust: decodes character data before testing it for white space, and `reads` reads the Frame.
- Java: as C, which is what XML 1.0 `[1] document` says: outside the root element only `[27] Misc` may stand, and its `[3] S` is white space, not a reference (`XmlChanReadErrorsTest.everyProbeCaseReadsAsCOrAsTheStandardSays`).

### A carriage return

- C: `CleanText` (`xml.c:3312`) turns each carriage return and line feed pair in character data, and each other carriage return, into a line feed, so the character data of `std-line-ends`, `a` CR `b` CR LF `c` CR on one source line and `d` on the next, is quoted `a`, LF, `b`, LF, `c`, LF, `d`; a carriage return inside markup C refuses is quoted as it was read (`std-cr-in-refused-markup`).
  A carriage return that ends a source line, as each line of a SourceFile with CRLF line ends does (`channel.c` `ReadData` reads up to the line feed), is read as the text's next character, so a value that XmlLength cut there gains a line feed, and a namespace URI cut there is no longer AST's (AST__BADIN): `std-cr-line-end-in-value` reads the Title `ab`, LF, `cd`, and `std-cr-line-end-in-namespace` is refused, quoting the start tag with the carriage return in the URI.
- Rust: does not do what `CleanText` does (`tree.rs:29` and `tree.rs:42-44`; `mod.rs:164-165`, which speak of a carriage return before a line feed), and `reads` quotes the data of `std-line-ends` with every carriage return kept, `a`, CR, `b`, CR, LF, `c`, CR, `d`.
  Its SourceFile read keeps the carriage return that ends a line (`read_text_line`, `channel/base.rs:113-124`), and `reads`, which gives each line as it is, reads `std-cr-line-end-in-value` as the Title `ab`, CR, `cd`, and refuses `std-cr-line-end-in-namespace` (AST__BADIN).
  Its `FileSource` (`channel/source_sink.rs:105-123`), which `XmlChan::from_file` reads (`mod.rs:341-343`), drops a carriage return before the line feed that ends a line (`source_sink.rs:111-117`), so a file with CRLF line ends reads through it as Java reads it.
- Java: an XmlChan's line source drops one carriage return that ends a line, whatever the source, as part of the line end it belongs to, since a read joins the lines with nothing between them (`XmlChan.xmlLine`): `std-line-ends` is then quoted `a`, LF, `b`, LF, `cd` (`XmlChanReadErrorsTest.aCarriageReturnEndingALineIsPartOfTheLineEnd`), `std-cr-line-end-in-value` reads the Title `abcd` and `std-cr-line-end-in-namespace` the Frame (`XmlChanReadErrorsTest.aCarriageReturnEndingALineInsideAValueIsPartOfTheLineEnd`), and C's lines of `frame-words-len20`, cut inside the namespace URI and the Title, read back to the Frame with CRLF line ends (`XmlChanWriteTest.lineCutsWithCrlfLineEndsReadBack`, `XmlChanReadTest.aCrlfSourceFileReadsAsTheLfFile`).
  Within the text the lines give, it turns every carriage return and line feed pair, and every other carriage return, into a line feed before it reads the markup, as XML 1.0 §2.11 says (`XmlTokenizerTest.carriageReturnsBecomeLineFeeds`, `lineEndsAreNormalised`), so a message quoting markup that held a carriage return quotes a line feed where C quotes the carriage return (`XmlTokenizerTest.aCarriageReturnInRefusedMarkupIsQuotedAsALineFeed`).

### Text the source ends in

- C: acts on character data only at the `<` after it (`xml.c:6291`), and at the end of the text reports an error only inside an element or in markup (6251-6267), so character data after the last element that the source ends in is dropped: `std-text-at-end` reads the Frame and then nothing, and a Native dump given to an XmlChan is read as no Object.
- Rust: as C (`tree.rs:593-597`; `text_at_the_end_of_the_source_is_dropped`, `tree.rs:1005`), and `reads` reads the Frame of `std-text-at-end` and then nothing.
- Java: XML 1.0 §2.1 `[1] document` allows only `[27] Misc` after the root element, so the read that reaches the text refuses it with C's AST__XMLCM message for character data outside every element (`XmlReaderTest.textAtTheEndOfTheSourceIsRefused`, Rust's test with the standard's outcome; `XmlChanReadErrorsTest.textTheSourceEndsInIsRefused`; `XmlChanReadTest.aNativeDumpIsRefused`).

### A byte order mark

- C: reads the three bytes of a UTF-8 byte order mark that starts the source as character data outside every element, and refuses them with AST__XMLCM (`std-bom`).
- Rust: quick-xml passes over a UTF-8 byte order mark at the start of the text a reader reads (`remove_utf8_bom`, quick-xml 0.41.0 `src/reader/buffered_reader.rs:19-32`, called in the reader's first state, `src/reader/mod.rs:278`), and Rust makes a new reader for each read (`tree.rs:572`), so it passes over one wherever a read starts: `reads` reads the Frame of `std-bom`, and, run over cases of its own, both Frames of a source holding a byte order mark before each, on one line or on two.
- Java: XML 1.0 §4.3.3 and Appendix F allow the mark only at the start of the document's text, so an XmlChan's line source passes over a U+FEFF that is the first character of its source or SourceFile, and refuses one anywhere else as C does (`XmlChanReadErrorsTest.aByteOrderMarkStartingTheSourceIsPassedOver`, `XmlChanReadTest.aByteOrderMarkStartingTheSourceIsPassedOver`, `aByteOrderMarkIsPassedOverAtTheStartOfEachSource`; `XmlReaderTest.aByteOrderMarkIsCharacterDataToTheReader`).

### Messages for badly formed XML

- C: refuses the documents of the `c-` cases below and of `std-cr-in-refused-markup` with messages of its own, mostly AST__XMLWF, and reads those of `std-text-before-quote`, `std-repeated-attribute`, `std-unknown-entity`, `std-bare-ampersand`, `std-doctype-with-subset` and `std-space-before-empty-end`, which the standard refuses.
- Rust: gives quick-xml's message, after `astRead(XmlChan): ` (`not_well_formed`, `tree.rs:334`), for the faults quick-xml finds, in 25 cases where C refuses too and in the six where C reads the document: `reads` gives `syntax error: tag not closed: ...` for `c-eof-in-markup`, `c-eof-in-name-within` and `c-eof-after-name-within`, `attribute value not closed` for `c-eof-in-markup-within`, `c-value-gt-double`, `c-value-gt-single`, `c-element-name-later` and `c-attribute-name-later`, `unknown or missed symbol in markup` for `c-bang` and `c-bang-within`, `comment not closed` for both `c-bang-dash` cases, `CDATA not closed` for the five `c-bang-bracket` cases, `DOCTYPE not closed` for `c-doctype-keyword` and `c-doctype-long-bytes`, `attribute key must be directly followed by` `=` `or space` for the three `c-attribute-no-value` cases, `c-attribute-no-name`, `std-space-before-empty-end` and `std-cr-in-refused-markup`, `attribute value must be enclosed in` quotes for `c-value-no-quote` and `std-text-before-quote`, `duplicated attribute` for `std-repeated-attribute`, `unrecognized entity` for `std-unknown-entity` and `std-doctype-with-subset`, and `Cannot find ';' after '&'` for `std-bare-ampersand`.
  Where C refuses a name quick-xml does not check, Rust reads the name and refuses the document later with AST__BADIN, as holding an element no loader reads (`c-element-name-empty`, `-first`, `-prefix` and `-colons`, `c-attribute-name-first` and `-colons`) or a value element without a value (`c-attribute-name-empty`).
  It gives its own messages, not C's, for `c-empty-tag` (AST__BADIN `Cannot interpret the input data: "<>".`), `c-empty-tag-within` (the end of input inside `</>`), `c-pi-no-target-within` (AST__BADIN, a PI no loader reads), `c-doctype-keyword-within` and `c-doctype-long-within` (a DOCTYPE in the body, where C refuses the markup), and `c-doctype-literal-gt-in-body` (the whole DOCTYPE quoted, where C quotes it up to the `>` in the literal).
- Java: C's status and message where C refuses too, as the phase 14 design requires (`XmlTokenizerErrorsTest.eachCRefusalHasCsStatusAndText`, and every `c-` case in `XmlChanReadErrorsTest.everyProbeCaseReadsAsCOrAsTheStandardSays`), but for the start tag where C's message has `(null)` ("An end tag whose name is not a name"), the line feed where C quotes a carriage return (`std-cr-in-refused-markup`, "A carriage return"), `std-non-ascii-name`, where C refuses the name `Axé` (AST__XMLNM) and Java, for which it is a name, refuses the element as one no loader reads (AST__BADIN, `XmlChanReadErrorsTest`), and `std-pi-target-colon-within`, where Java refuses the PI target (AST__XMLPT) and C the PI as one no loader reads (AST__BADIN, `XmlReaderTest.aPiTargetWithAColonIsRefusedAnywhere`); where C reads the document and Java refuses it, Java's message is in C's form, as "Messages of errors only Java raises" says.

### Where quick-xml's grammar and the standard's differ

- C: refuses the documents of the `c-` cases below, as the standard does, and reads those of the `std-` cases, which the standard refuses, but for the three valid documents named last, which C refuses.
- Rust: quick-xml checks no name, no comment, no PI target and no DOCTYPE content, and `reads` reads these documents, where XML 1.0 refuses them:
  names that are not `[5] Name`s, `c-attribute-name-prefix` (`1p:name`), `c-namespace-prefix` (`xmlns:1p`), `std-slash-in-attribute-name` and `std-slash-in-element-name` (read as names, the document then refused only as no loader reads `na/me` or `Ax/is`), and the DOCTYPE names of `std-doctype-name` and the three `std-doctype-qname-` cases;
  `std-no-space-between-attributes` (`[40] STag`), `std-lt-in-value` (`[10] AttValue`), `std-forbidden-character-in-value` and `-in-comment` (`[2] Char`), and `std-cdata-end-in-text` (`[14] CharData`);
  `--` in a comment, `c-comment-double-dash`, `c-comment-double-dash-within` and `std-comment-double-dash-skipped`, and a comment ending `--->`, `std-comment-ending-in-dash` (`[15] Comment`);
  PI targets that are no `[17] PITarget`, `c-pi-target-xml`, `c-pi-no-target`, `std-pi-target-not-name`, `std-pi-target-empty` and `std-pi-target-xml-skipped`, and `std-xml-declaration-without-version` (`[23] XMLDecl`);
  and DOCTYPEs that are no `[28] doctypedecl`, `c-doctype-long` (`<!DOCTYPEFRAMEXYZ>`) and `c-doctype-extra` (text after the subset), both of which C refuses, and the six `std-doctype-` cases of the external identifier.
  quick-xml accepts the valid comments `<!--->-->` and `<!-->-->` (`std-comment-dash-arrow`, `std-comment-arrow`), which C refuses and crashes on, and a `>` in a system literal (`std-doctype-literal-gt`), which ends C's DOCTYPE.
- Java: follows the grammar of XML 1.0 in every case, with a test for each in `XmlTokenizerTest` (`eachStdCaseHasItsOwnTest` makes one for each `std-` case of the probe, which fails unless it reads both Java's outcome and C's), giving C's message where C refuses too.

### A CDATA section outside every element at Skip 1

- C: passes over a CDATA section before the root element at Skip 1 and refuses it at Skip 0 (AST__BADIN, `xml.c:6919`), so `std-cdata-outside-skip1` reads the Frame.
- Rust: as C (`tree.rs:664-668`; `cdata_before_an_element_is_badin_at_skip_zero_and_passes_at_skip_one`, `tree.rs:1011`).
- Java: refuses it at either Skip with C's Skip 0 message, `Cannot interpret the input data: "<![CDATA[x]]>".`, since XML 1.0 `[18] CDSect` is only `[43] content`, inside an element (`XmlReaderTest.cdataBeforeAnElementIsBadinAtBothSkips`).

### A DOCTYPE with an internal subset

- C: reads past the subset without reading its declarations, and keeps a reference to an entity it declares as written: `std-doctype-with-subset`, `<!DOCTYPE Frame [<!ENTITY t "T">]>` and then `value="&t;"`, gives the Title `&t;`.
- Rust: quick-xml reads past the subset in the same way, and the reference is then to an entity not declared: `reads` gives AST__XMLWF `at 1..2: unrecognized entity` `t`.
- Java: XML 1.0 §5.1 has even a non-validating processor read the internal subset's entity declarations, which neither C nor Rust does, so the Title should be `T`; Java refuses an internal subset with AST__XMLWF `Unsupported internal subset found in XML DOCTYPE tag "<!DOCTYPE Frame [<!ENTITY t "T">]>".`, rather than read the document otherwise than the standard says (`XmlReaderTest.aDoctypeWithASubsetInThePrologueIsRefused`).

### An end tag whose name is not a name

- C: gives two messages, the name's fault and then `Start tag "(null)" closed by end tag ...`, the `(null)` a C bug (`docs/c-library-bugs.md`), for `c-end-tag-name-first`, `-later`, `-prefix` and `-colons`, `c-end-tag-prefix-empty` and `c-end-tag-name-empty`; outside every element the second message is `Unmatched end tag` (`c-end-tag-name-outside`).
- Rust: gives only the second message, with the start tag (`mismatched_end`, `tree.rs:738`, and `unmatched_end`, `tree.rs:408`; `reads`), and gives that message for `c-end-tag-empty`, `</>`, too, which C refuses with `Illegal XML tag "</>" encountered.`
- Java: C's messages, with the start tag where C gives `(null)` (`XmlTokenizerErrorsTest.anIllegalEndTagNameIsAlsoReportedAsNotClosingTheElement`, `XmlReaderTest.anEndTagNameWithTwoColonsIsRefusedWithCsText`; the `NULL_TAG` cases of `XmlChanReadErrorsTest`).

### The tag of a wrapper left open, quoted at Skip 0

- C: after a read at Skip 1 returns an element from inside a wrapper, an element in the wrapper at Skip 0 is refused quoting the wrapper's start tag as `<w xmlns="http://www.starlink.ac.uk/ast/xml/">`, ending `>` since C has already added the refused element to the wrapper, where it ends the tag of an element with nothing in it `/>` (`c-element-in-open-element`).
- Rust: ends it `/>` (`markup_inside_an_open_wrapper_with_skip_cleared_is_badin`, `tree.rs:874-875`; `reads`).
- Java: as C (`XmlReaderTest.markupInsideAnOpenWrapperWithSkipClearedIsBadin`).

### A top-level Axis, SkyAxis or PointSet

- C: reads each, `loader.c` having a loader for each (131, 172, 164; `obj-axis-top`, `obj-skyaxis-top`, `obj-pointset-top`), and refuses a SkyAxis holding the Axis's values with no `_isa` element as holding a value its loader does not read (`obj-value-outside-its-class`).
- Rust: refuses each with AST__LDERR `unknown AST class: Axis` and the like (`serial/mod.rs:3155-3170`; `a_top_level_axis_is_refused_as_the_native_reader_refuses_it`, `tests/test_xmlchan.rs:454`), `AnyObject` having no variant for them.
- Java: as C (`XmlChanReadTest.aTopLevelAxisReadsAsCReadsIt`).

### Value and Object elements a loader does not read as C does

- C: looks for a value only among the `_attribute` elements and for an Object only among the others, checks a nested Object's `_isa` elements only when a loader reads the Object, and reports the class of a nested Object it cannot load with AST__OCLUK.
- Rust: `node_from_element` (`read.rs:93`) checks every `_isa` element and every value as it converts the element, and keeps values and Objects under one key: `reads` gives the `_isa` error for `obj-isa-without-class-unread` and `obj-isa-without-class-in-default` (C: the unread `<Foo>` element, AST__BADIN, and the Frame read), `cannot be read as a string` and `cannot be read as an Object` for `obj-object-named-as-value` and `obj-value-named-as-object` (C: the element no loader read), AST__LDERR `unknown AST class: Foo` for `obj-object-of-unknown-class` (C: AST__OCLUK `astGetLoader: Object of unknown class "Foo" cannot be loaded.`), and for `obj-intramap-unregistered` its message on one line naming `astLoadIntraMap(IntraMap)`, where C's names `astLoadIntraMap(XmlChan)` over several lines.
- Java: as C (each case in `XmlChanReadErrorsTest.everyProbeCaseReadsAsCOrAsTheStandardSays`).

### A value without a value before an `_isa` without a class

- C: reports the `_isa` element without a class first, at the top level and in a nested Object (`obj-isa-without-class-before-value`, `obj-isa-without-class-before-value-in-nested`).
- Rust: reports the `_attribute` element without a `value` first in both, its departure that such an element is an error wherever it is (`read.rs:107`; `reads`).
- Java: C's order at the top level, and Rust's in a nested Object, which Java converts as Rust does under that departure (`XmlChanReadErrorsTest.aValueWithoutAValueInANestedObjectIsReportedBeforeAnIsaWithoutAClass`, and the top-level case in `everyProbeCaseReadsAsCOrAsTheStandardSays`).

### The writer: tab, line feed and carriage return in a value

- C: writes each as itself, a carriage return becoming a line feed, and `WriteEnd` then cuts the line at each line feed, so C reads `a`, tab, `bcd` back from the value `a\tb\nc\rd` (`docs/c-library-bugs.md`, `write-white-space`).
- Rust: writes each as itself, carriage return included, quick-xml escaping only the five characters of `AddEscapes` (`write.rs:277`): `writes` writes a line ending `value="a` tab `b` and one starting `c` CR `d"`, and reads back `a`, tab, `bc`, CR, `d`.
- Java: writes them `&#9;`, `&#10;` and `&#13;`, since by XML 1.0 §3.3.3 a conforming parser reads each written as itself as a space (`XmlChanWriteTest.tabLineFeedAndCarriageReturnInAValueAreWrittenAsReferences`, `specialCharactersReadBackExactly`).

### The writer: characters XML forbids

- C: writes U+0001 in a Title as it is and reads it back (`write-forbidden-character`).
- Rust: the same (`writes`).
- Java: no document holds a character XML 1.0 §2.2 `[2] Char` excludes, so the write fails with AST__XMLWF, `astWrite(XmlChan): Illegal character U+0001 encountered in ...`, before any line is written (`XmlChanWriteTest.aForbiddenCharacterFailsTheWriteBeforeAnyLine`, `everyCharacterXmlForbidsFailsTheWrite`, `aForbiddenCharacterCreatesNoSinkFile`).

### The writer: where XmlLength cuts a line

- C: `OutputText` (`xmlchan.c:6031`) cuts a line where its byte count reaches XmlLength less 2 (6139), at the later of the piece's last space and the byte after its last closing quote, then after its last `>`, then at the current byte (6140-6161), so it cuts inside quoted values (`frame-words-len20`, the namespace URI and the Title), inside names (`frameset-indent-len12`, `<_attribu` and then the end of that name) and inside characters (`frame-utf8-len10`), all in `src/test/resources/probes/xmlchan_write_probe.json`.
  C's reader joins the lines with nothing between them and reads them back, but a conforming parser given them as a file reads a line break in a value as a space, and refuses one in a name or inside a character (`docs/c-library-bugs.md`, `write-cut-inside-value`, `write-cut-inside-name` and `write-cut-inside-character`).
- Rust: cuts as C does (`output_text`, `write.rs:303`, with C's choice of cut at 354-385), inside values and names too (its tests pin `<FrameS` at XmlLength 10, `write.rs:449`, and a cut inside the namespace URI at XmlLength 21, `tests/test_xmlchan.rs:541`), but moves a cut that falls inside a character to after it (`write.rs:387-389`), so that a piece may be up to three bytes longer than XmlLength (`write.rs:285-287`); `writes` gives C's lines for `write-cut-inside-value` and `write-cut-inside-name`, and for `write-cut-inside-character` lines that are UTF-8 but cut inside the value.
- Java: cuts a line only where a line break is white space XML ignores, before a white-space character outside every quoted value, after a value's closing quote or after a `>`, never inside a value, a name or a character (`XmlWriter.outputText`).
  Where C's cut falls at such a place Java cuts there, so every file of C's corpus is written byte for byte (`XmlChanCorpusTest.everyObjectWritesAsItsXmlFiles`); elsewhere it takes, in C's order of preference, the best such place on the piece, or, with none, the first after it, so that a line holding a stretch of markup longer than XmlLength with no place where XML ignores a line break, such as an attribute or a name, is longer than XmlLength (`XmlWriterTest.aCutInsideAValueFallsBeforeIt`, `aLineWithNoPlaceToCutIsWhole`, `aCutNeverFallsInsideACharacter`, and `XmlChanWriteTest.aTitleWithSpacesSurvivesXmlLengthSplitting`, `aShortXmlLengthTerminatesAndRejoins` and `xmlLengthCountsUtf8BytesAndNeverCutsACharacter`, which compare Java's lines with C's up to C's first cut at no such place).
  `XmlLengthCutsTest` cuts the lines of the native corpus at every XmlLength from 1 to 80 as an XmlChan writes them, at Indent 0 and 1 with comments, and checks that the lines, given as a file, parse to the same elements, attribute names and values, and that at XmlLength 1, 2, 3, 40 and 80 an XmlChan writes the same lines and reads them back to the same Object.

### The XmlPrefix check

- C: `WriteBegin` (`xmlchan.c:12156`) makes the root element with the XmlPrefix through `InitXmlElement` (`xml.c:4825`), whose `CheckName` accepts ASCII names only: it refuses `1ast`, `a:b`, a value of white space and `é` with AST__XMLNM, and writes `xml` and `xmlns` (`src/test/resources/probes/xmlchan_attrib_probe.c`; `write-prefix-xml`, `-xmlns` and `-non-ascii` in the bug report).
- Rust: makes no check (`set_xml_prefix`, `mod.rs:561`): `writes` writes all six, and of those C refuses reads back the `1ast` and `é` documents, and refuses `a:b` (AST__BADIN) and the white space (quick-xml's AST__XMLWF).
- Java: refuses a prefix that is not an `[4] NCName` of Namespaces in XML 1.0 with AST__XMLNM and C's message where C refuses it (`XmlChanWriteTest.aPrefixThatIsNotANameIsXmlnm`), refuses `xml` and `xmlns`, which §3 reserves (`aReservedPrefixIsRefused`), and writes `é`, an `NCName` (`aPrefixOutsideAsciiIsWritten`).

### Messages of errors only Java raises

- C and Rust: raise none of these errors.
- Java: gives each the status and wording of C's nearest message, after the name of the routine where C would make the check: in reading, `astRead(XmlChan): `, which C's reader gives (`InitXmlCom(xml): ` and `InitXmlPI(xml): ` for a comment or PI target C checks only when it keeps the item, as C names them there); in writing, `InitXmlElement: ` for an XmlPrefix, which C checks there, the reserved prefixes included, and `astWrite(XmlChan): ` for a forbidden character, which no C routine checks.
  The statuses are AST__XMLNM for a name or namespace declaration, AST__XMLWF for well-formedness, AST__XMLPT for a PI target and AST__XMLCM for a comment.
  The tests that hold the messages: in reading, `XmlReaderTest.anUnboundPrefixIsRefused`, `aDeclarationOfThePrefixXmlnsIsRefused`, `reservedPrefixesAndNamespacesAreRefused` and `aPiTargetWithAColonIsRefusedAnywhere`, and `XmlTokenizerTest.aDoubleDashInACommentIsRefusedWhereCSkipsIt` and `aPiTargetXmlIsRefusedWhereCSkipsIt`; in writing, `XmlChanWriteTest.aReservedPrefixIsRefused`, `aForbiddenCharacterFailsTheWriteBeforeAnyLine` and `everyCharacterXmlForbidsFailsTheWrite`.

### The rest of a source line, per XmlChan (**C quirk**)

- C: `GetNextChar` (`xmlchan.c:4939`) keeps the rest of the line a read stopped in per thread, shared by every XmlChan, so reading two XmlChans in turn mixes their sources (the Rust quirks file, "XmlChan keeps the unread rest of a source line per thread, shared by every XmlChan").
- Rust: keeps it in each XmlChan's read context (`ReadContext`, `tree.rs:110`; `the_second_object_starts_mid_line`, `tests/test_xmlchan.rs:310`).
- Java: as Rust (`XmlChan.readContext`; `XmlChanReadTest.theSecondObjectStartsMidLine`).

### A copied XmlChan's read

- C: `Copy` gives the copy no read context and a fresh line (`xmlchan.c:13524`, `13527`), so a copy made after a read stopped inside a wrapper starts outside every element.
- Rust: as C: a clone of the read context is empty (`a_clone_of_the_context_is_empty`, `tree.rs:1411`; `a_clone_starts_on_a_fresh_line_outside_the_wrapper`, `tests/test_xmlchan.rs:321`).
- Java: as C (`XmlChan.deepCopy`; `XmlChanReadTest.aCopyStartsOnAFreshLineOutsideTheWrapper`).

### Rust's departures from C that Java follows

- C: as Rust's module documentation (`channel/xmlchan/mod.rs:182-248` at `f152fb0f`, "Differences from the C library") describes.
- Rust: lists fifteen departures there, and the oddities of C's STC-X readers it keeps.
- Java: follows these: a set `<bad>` double reads as AST__BAD (`XmlChanReadTest.aSetBadDoubleReadsAsBad`; C's is in Rust's quirks file, "A set `<bad>` double cannot be read back through an XmlChan"); an `_attribute` without `value` is an error wherever it is (the corpus's `rejected/attribute-no-value`, `XmlChanCorpusTest.everyRejectedDocumentFailsAsCFails`, and the entry above); a line is never cut inside a character of several bytes, which Java's cut only where XML ignores a line break includes ("The writer: where XmlLength cuts a line" above); the first leftover reported is the first in the text, nested Objects first (`XmlChanReadTest.aLeftoverInANestedObjectIsReportedFirst` holds four cases in which C's order is the same, and no probe case has leftovers that C reports in another order); a `quoted` mark on any value not itself a default makes the document QUOTED (`XmlChanReadTest.aQuotedMarkOnANumberMakesTheDocumentQuoted`, where it is on the number Zoom); the nesting limit (`XmlReaderTest.elementsNestedDeeperThanTheLimitAreRefused`); and, for STC-X, the V1.30 refusal, the tag that keeps `definedby`, the `<Equinox>` text applied as read, the cuts that fall before a character, the defects not mirrored and the oddities kept, each in "XmlChan: STC-X" below.
  Of the others, the write that ends where C wrote empty lines without end is C's since `f5a2a1cb`, whose `OutputText` Java ports; Java decodes references as Rust does but turns carriage returns into line feeds, as the entries above say; Java quotes a processing instruction as C does, its target, then a space and its text if it has any (`XmlReader`, from `FormatTag`, `xml.c:4164`), where Rust quotes the text as read; and Java sets an observatory's ObsLon and ObsLat through C's text settings ("XmlChan: STC-X", "Settings an STC-X reader gives as text").

## XmlChan: STC-X

Java reads STC-X V1.20 with a port of Rust's `channel/xmlchan/ivoa/` (`IvoaReader`, `IvoaFrames`, `IvoaRegions`, `IvoaCoordArea`, `IvoaCoords` and `IvoaStc`), and follows C but for the departures Rust lists in its module documentation and its `docs/issues/c-library-quirks.md`, which Java follows unless an entry here says otherwise.
The C line numbers are those of `xmlchan.c` at `25a8d20c`; Rust's quirks entries give the same lines at `9b7bba62`, between which `xmlchan.c` did not change, and at the pin, `c0962e3d`, each is a line earlier.
C bugs among them that upstream may fix are in `docs/c-library-bugs.md`, with reproducers.

### STC-X 1.30

- C: `FindIVOAClass` (`:4250-4374`) takes any namespace holding `STC`, `stc`, `IVOA` or `ivoa` as IVOA, and reads the elements of all of them with its V1.20 readers, so `teststc-eg4.xml` with the `stc-v1.30.xsd` namespace of STC-X 1.33 is read as if it were V1.20.
- Rust: records the version a namespace names, and refuses an element in a namespace holding `stc-v1.30` whose name would make an Object, before any reader runs, with AST__BADIN `astRead(XmlChan): The document's namespace "<uri>" is STC-X 1.30; XmlChan reads only the V1.20 draft of STC-X.`, at Skip 0 and Skip 1 (`ivoa/mod.rs` `v1_30_refusal`).
- Java: as Rust (`IvoaReader.stcxVersion`, `v130Refusal`; `IvoaReaderTest.aV130DocumentIsRefusedWithOneMessageAtSkip0And1`, and `IvoaStcTest.aV120RootWithAV130ChildNamespaceIsReadByTheRootVersion` for a V1.30 namespace inside a V1.20 element, which is read by the root's version).

### The teststc documents that use the prefix `reg` without declaring it

- C: `teststc_eg6.xml` to `teststc_eg10.xml` of `ast_tester/fixtures/programs/teststc`, and their copies `teststc-eg6.xml` to `teststc-eg10.xml` in the corpus's `xml/ivoa`, write `reg:AllSky`, `reg:Circle` or `reg:Box` with no declaration of `reg`; C takes an element with an unbound prefix as having no namespace ("An unbound prefix" above), and the STC-X readers match elements by local name, so C reads them, and reads them to the same Objects with `reg` declared (`teststc-eg1.xml` to `teststc-eg5.xml` declare it).
- Rust: as C.
- Java: refuses each with AST__XMLNM, as Namespaces in XML 1.0 §5, NSC Prefix Declared, requires ("An unbound prefix" above); the five corpus rows are in `XmlChanCorpusTest`'s `IVOA_EXCLUDED`, and `undeclaredRegRowsAreRefusedAndReadWithTheDeclaration` checks that each is refused, and that with `xmlns:reg="http://www.ivoa.net/xml/STC/STCregion/v1.20"` added to its root element it reads to its `.native` and `.warnings` files; `TestStcCTest.misc` reads the `programs/teststc` documents with the same declaration added, and `theUndeclaredRegDocumentsAreRefused` checks that the documents as they are are refused.
  The documents are at fault, not C's reader: `docs/c-library-bugs.md`, "Five teststc STC-X documents use the prefix `reg` without declaring it".

### Characters at the end of a list of numbers

- C: `ElemListD` (`:3525`) reads numbers from an element's character data up to `astChrLen` of it (`memory.c:4469`), which leaves off every trailing character that is white space or not printable ASCII, so `1 2 é` reads two numbers with no report.
- Rust: leaves off only trailing white space (`elem_list_d`, `ivoa/mod.rs:571`), so the same text fails with `contains a non-numerical value`.
- Java: as C (`IvoaReader.elemListD`, through `FitsCard.chrLen`).
  The two differ only for text ending in a character outside ASCII or in DEL, which XML allows; no corpus document holds such text, so no test holds it.

### The reference position of an AstroCoordArea of one sky position (**C bug**)

- C: `AstroCoordAreaReader` formats the FK5 J2000 position for the `refra=` and `refdec=` settings with `astFormat( fs, raref, 0 )` and `astFormat( fs, decref, 1 )` (`:964`, `:969`), the axis and value swapped, so an RA of 2 rad or more, or a Dec of -1 rad or less, fails with AST__AXIIN, and any other position gives the Regions' base Frames a RefRA of 0 and a garbled RefDec, which moves a spectral interval by tens of parts per million (`src/test/resources/probes/stcx_refpos_probe.c` and its output `stcx_refpos_probe.out`).
- Rust: formats the RA on axis 1 and the Dec on axis 2, as C evidently means to (its quirks file, "STC-X `AstroCoordAreaReader` formats the reference position with the value and axis of `astFormat` swapped").
- Java: as Rust (`IvoaCoordArea.setRefPos`; `IvoaCoordAreaTest.aSingleSkyPositionFarFromTheOriginIsTheReferencePosition`, Rust's test, and `aSingleSkyPositionOfTheProbeIsTheReferencePosition`, the probe's four positions); `docs/c-library-bugs.md` has the bug.
  No corpus document has a spatial interval of one position.

### A per-axis unit list given whole to the unit mapper (**C quirk**)

- C: `BoxReader`, `CircleReader`, `Coord2VecIntervalReader`, `EllipseReader` and `PolygonReader` give the whole `unit` attribute to `astUnitMapper( unit, "rad", ... )` in a SkyFrame, so `unit="deg deg"`, as in `teststc-eg7.xml` and `teststc-eg8.xml`, is mapped as deg squared, and a Circle centred at 90 degrees is read centred at 0.16557647109660167 rad (`src/test/resources/probes/stcx_unit_list_probe.c` and `.out`).
  Since `69fd1e7b` the MathMap that mapping is converts out of place when `CircleReader` transforms in place; the two corpus dumps were regenerated with the corrected values (`20f60219`).
- Rust: as C, the oddity kept (its quirks file, "STC-X readers give a per-axis unit list such as `deg deg` to the unit mapper whole").
- Java: as C and Rust (`IvoaRegionsTest.aDegDegCircleTakesTheOutOfPlaceUnitMapping`, and the eg7 and eg8 rows read with `reg` declared); `docs/c-library-bugs.md` has it as a bug for upstream.

### C defects the STC-X readers do not mirror (**C bug**)

- C: crashes or reads unset memory in these cases, each in Rust's quirks file under the heading given:
  `SpaceFrameReader`, `SpectralFrameReader` and `RedshiftFrameReader` give the NULL value of a `<Name>` with no character data to `astSetTitle`, which passes it to `strlen` ("An STC-X frame element whose `<Name>` holds no character data crashes the reader");
  `Position2DReader`, `TimeReader`, `SpectralReader` and `RedshiftReader` give it to `astMapPut0C`, and `MakePos2D` to `astXmlAddCharData` ("STC-X coordinate readers pass the NULL value of an empty `<Name>` to the KeyMap");
  `Error2PAReader` passes a missing `<PosAngle>` to `PosAngleReader` (`:3974`; "STC-X `Error2PAReader` dereferences a missing `<PosAngle>`");
  `AstroCoordsReader` reads `pos` with no `<Position2D>`, and `MakePos2D` and `Position2DReader` read the second element of `pos` and `hw` when a list holds one value ("STC-X coordinate readers read arrays they leave unset");
  `AstroCoordAreaReader` reads an interval of a kind the coordinate system has no axes for with a NULL Frame, and an `AstroCoordArea` of no intervals with a NULL union, each failing with AST__OBJIN in whatever call first uses it ("STC-X `AstroCoordAreaReader` passes NULL on for intervals the Frame has no axes for, or for no intervals");
  `AstroCoordsReader` gives `astMapPut1C` null pointers for the names of the axes before the first axis with a name (`:1624-1630`; `docs/c-library-bugs.md`, "STC-X `AstroCoordsReader` crashes on a name that is not on the first axis").
- Rust: leaves the Title unset and stores no name for such a `<Name>`, as `TimeFrameReader` does; fails an `<Error2PA>` without `<PosAngle>` with the scan's message; starts the three arrays at AST__BAD; and fails the two `AstroCoordArea` cases with AST__OBJIN and messages of its own.
- Java: as Rust (`IvoaFrames` and `IvoaCoords`, each place citing the quirks heading; `IvoaCoordsTest.aNameWithNoCharacterDataGivesNoName`, `anError2paWithoutAPosAngleFails`, `anError2OfOneValueFails`, `aSpectralAxisWithNoPosition2dGetsNoReferencePosition`); the crashes are in `docs/c-library-bugs.md`.

### C oddities the STC-X readers keep (**C quirk**)

- C, each in Rust's quirks file under the heading given:
  `RedshiftSys` tests for an angular unit with its `strstr` arguments the other way round (`:8770-8780`), so only `unit=""` is reported as angular and `unit="deg"` passes unreported ("STC-X `RedshiftSys` tests for an angular unit with its `strstr` arguments the other way round");
  `Coord2VecIntervalReader` and `Coord3VecIntervalReader` give the unit to the first axis only;
  `RedshiftIntervalReader` passes a NULL unit for a redshift to `astSetUnit` and `strcmp`, and assigns a System nothing reads;
  `AstroCoordsReader`'s error for a time component that is not a TimeFrame names `AstroCoordAreaReader` and the sky component's class, and `SpectralReader` and `RedshiftReader` misspell "cannot" in a message, and `SpectralReader` leaves out the space after "value" in another ("STC-X `AstroCoordsReader` and its value readers keep message texts with the wrong reader name and typos");
  and `StcMetadataReader` joins the two literals of its warning for a missing `ID` attribute with no space between them ("STC-X `StcMetadataReader` joins two literals of a warning with no space between them").
  Two more are in `docs/c-library-bugs.md`, not in Rust's quirks file:
  `AstronTimeReader` takes an `<MJDTime>` or `<JDTime>` in the unit of its `<Time>` (`:2054`; "STC-X `AstronTimeReader` takes an `<MJDTime>` or `<JDTime>` in the unit of the `<Time>` that holds it"),
  and `PolygonReader` makes a Box of a Polygon across longitude zero that is the rest of the band (`:6369-6395`; "STC-X `PolygonReader` reads a Polygon across longitude zero as the rest of the band").
- Rust: keeps each, with `""` for the NULL unit and without the unread assignment.
- Java: as Rust, each place citing the quirks heading; `docs/c-library-bugs.md` has the `strstr` test, the times and the Polygon (`IvoaStcTest.anMjdTimeIsTakenInTheUnitOfItsTime`, `aPolygonAcrossLongitudeZeroIsABoxOfTheRestOfTheBand`).

### `BoxReader`'s copy of the Frame (**C quirk**)

- C: outside a SkyFrame, `BoxReader` copies the Frame, sets the element's `unit` on both axes of the copy, and then makes the Polygon in the Frame itself, so the copy is never used (`:2650-2662`; Rust's quirks file, "STC-X `BoxReader` gives the element's units to a copy of the Frame and makes the Polygon in the Frame"); setting the unit on the copy can still fail, as AST__BADUN for a unit a SpecFrame or TimeFrame refuses.
- Rust: makes the Polygon in the Frame as C does, and does not make the copy, so a unit the copy would refuse is not reported.
- Java: makes the copy and sets the units on it as C does (`IvoaRegions.boxReader`), so it fails where C fails; no corpus document has a Box outside a SkyFrame.

### The order an Stc reader takes its elements in

- C: `StcMetadataReader` records the `AstroCoordSystem`, `AstroCoordArea` and `AstroCoords` elements in three KeyMaps keyed by ID and takes them back with `astMapKey`, in the order of the KeyMaps' hash tables (`:10547-10946`).
- Rust: takes them back in the order of the keys ("KeyMap iteration order with `SortBy` unset" above), though `ivoa/stc.rs` says the order is C's.
- Java: as Rust; no corpus document has two elements of a kind whose order changes what is read.

### Settings an STC-X reader gives as text

- C: gives the reference position, Epoch and rest frequency to the Regions as the settings `refra=`, `refdec=`, `epoch= MJD ...` and `restfreq= ... <unit>` (`astRegSetAttrib`, which lowercases the attribute name), recentres the ancillary Regions with `System(<n>)=`, `TimeOrigin(<n>)=` and `Epoch=MJD ...`, and gives an observatory position to the spectral and time axes as `ObsLon(<n>)=%.17g` and `ObsLat(<n>)=%.17g` (`ObservatoryLocationReader`, `:6003-6010`).
- Rust: has no text route through a Region, so it formats and reads back each value with types of its own (`RefValue`, `RefPos`, `EpochText`, `RestFreqText`, `ObsAngle`), and fails an observatory angle whose text does not read as an angle with AST__ATTIN and a message of its own, where C reports a bad attribute name (its module documentation).
- Java: gives each as C's text setting (`IvoaCoordArea.regSetAttrib`, which lowercases the name as `RegSetAttrib` does, and `setAttrib`), so the values and errors are those of `Region` and `Frame` reading the text as C's `SetAttrib` does; the values are the same as Rust's on every corpus document.

### The observatory position of an ObsDataLocation

- C: `ObservatoryLocationReader` takes the PointList from the KeyMap of the observatory's AstroCoords with `astMapGet0A`, a clone, so the Region stored there is the one it relabels and gives to the StcObsDataLocation (`:5831-6029`); it ignores the status of `eraGc2gd`, which fails only for an unknown ellipsoid.
- Rust: copies the PointList, and takes `gc2gd`'s result with `expect`, which panics if it fails.
- Java: shares the PointList as C does (`IvoaStc.observatoryLocationReader`), and raises AST__INTER if `Pal.gc2gd` fails, which it cannot for the WGS84 ellipsoid.

### The Equinox, a tag with `definedby`, and texts cut to a length

- C: cuts the text of an `<Equinox>` at its first newline and strips quotes around it before applying it; leaves a `definedby` attribute out of a tag it quotes in a message (`GetTag`, `:5085-5108`); and cuts a tag, an item or a message quoted in a report at a number of bytes, inside a character of several bytes if one falls there.
- Rust: applies the `<Equinox>` text as read; keeps `definedby` in the tag; and cuts before a character a cut would fall inside (its module documentation).
- Java: as Rust in all three (`IvoaFrames.spaceFrameReader`; `XmlObjectReader.tagText` and `IvoaReader.getTag`, which quote the tag as C's `astXmlGetTag` gives it; `IvoaReader.truncateBytes` and `cBuffer`, `IvoaReaderTest.aTagLongerThan200BytesIsCutInAReport`, `aLongMessageIsCutAt199Bytes`); the first two differ from C only for an `<Equinox>` over several lines or in quotes, and for an element with a `definedby` attribute, which no corpus document has.

### An Stc read from STC-X, written and read back (**C quirk**)

- C: reading back the dump of an Stc read from STC-X does not give the same dump (`src/test/resources/probes/stcx_roundtrip_probe.c` and `.json`): `stc.c` `Load` (`:3668-3681`) stores each Region of an AstroCoords KeyMap that was written without its FrameSet again with `astMapPut0A` and its comment, so the KeyMap gains a `Com<n>` item and a larger `MemCnt`; and `polygon.c` `Load` runs `EnsureInside` while the encapsulated Polygon still has the dummy Frame of a Region written without its Frame, so `teststc-eg10`'s Polygon, whose vertices go clockwise in the plane though anticlockwise on the sky, is read back negated with its vertices reversed, the same region.
- Rust: no test reads back the Objects of the `ivoa` rows.
- Java: as C: `XmlChanCorpusTest.everyIvoaRowRoundTripsThroughAChannel` compares each row's round trip with C's, line by line, within libm rounding or the row's corner licence ("Box corners of the STC-X rows" below).

## YamlChan

### Which YAML the parser accepts

- C: libyaml, or libfyaml if it is built with that; an error of the parser is `AST__LYAML` with the parser's own message.
- Rust: saphyr-parser, with messages starting "saphyr parse error:"; what it accepts beside libyaml has not been compared here.
- Java: an embedded SnakeYAML 2.7, with messages starting "SnakeYAML parse error:", changed to read or refuse a few forms as libyaml does (`src/snakeyaml/README.md`).
  Of the 247 documents of `yamlchan_parser_cases.txt`, which `yamlchan_parser_probe.c` reads through C with libyaml 0.2.7, 234 are read alike.
  Java reads eleven that libyaml refuses: an unknown directive, versions 1.0, 1.3 and 1.9, five texts that are not UTF-8, which every Channel decodes with U+FFFD for each fault, and two in which a byte order mark is before a key.
  It refuses two that libyaml reads: a comment straight after the `|` of a block scalar, which YAML does not allow, and a second byte order mark, at the start of a later line of comments.
  `YamlParserTest` lists them.

### Directives with no document after them

- C: libyaml refuses a text, or the rest of one, that ends after a `%YAML` or `%TAG` line, `AST__LYAML`.
- Rust: not compared.
- Java: SnakeYAML takes the end of the text as the end of the stream, so a text of directives alone is refused with `AST__YAML`, "Cannot interpret the supplied YAML text: expected a document-start event.", and an Object followed by such lines is read.

### The nesting and size of a YAML document

- C: has no limit of its own on how deep the mappings and sequences of a document nest, or on how much its aliases copy, so a short document of nested aliases can fill the memory.
- Rust: refuses with `AST__YAML` a document nested more than 131 deep, the copies its aliases make included, and one whose anchors and aliases copy more than 100,000 values.
- Java: as Rust (`YamlTree`; `YamlTreeTest`, `NestingLimitsTest`).
  Objects nested 130 deep, the limit of every Channel, are read and written on a thread with a 512 KiB stack.

### The encoding after YamlEncoding is cleared

- C: a read sets an unset YamlEncoding to the encoding the document's tags show; once it is cleared, the attribute is ASDF, its default.
- Rust: the default of the cleared attribute is the encoding of the last document read.
- Java: as C (`YamlChan.getYamlEncoding`).

### A NUL in a scalar

- C: reads a scalar's text as a C string, which ends at the first NUL, as the escape `\0` gives.
- Rust: keeps the NUL and what follows.
- Java: as C (`YamlEventReader`).

### The warnings of a NATIVE read that fails

- C: loads each Object as it is read, so an unread item of a component is warned of before the loader of the Object that holds it fails.
- Rust: reads the whole description before loading it, and reports no unread item after a loader fails.
- Java: as Rust; the error is the same (`YamlNativeOracleTest`, document `truncated-in-object`).

### The warnings given before a nested Object is read

- C: `astRead_` (`channel.c` 6891) discards the warnings at the start of every read, that of a nested Object included, so in any Channel an item not recognised before a nested Object in the text is not warned of.
- Rust: keeps the warnings of the whole read.
- Java: as Rust.

### Items called `PARENT_KM` and `PARENT_INDEX`

- C: uses these keys in each KeyMap it reads for pointers of its own (`GetNextData`), so a document with an item called `PARENT_KM` can fail with `AST__MPGER`.
- Rust: keeps no such pointers, and passes over items of these names.
- Java: as Rust (`YamlTree.isBookkeeping`).

### An error of the source or sink

- C: a sink reports its error through the status, and libyaml then adds one of its own.
- Rust: gives the sink's error and then libyaml's for a sink that fails part way, and the sink's alone for one that fails on the first line.
- Java: an `IOException` that `source` or `sink` throws reaches the caller unchanged, as with every Channel (`YamlChanTest.aSourceFailureReachesTheCaller`, `YamlEmitterTest.aSinkFailureIsPassedOnUnchanged`).

### A key repeated with a sequence

- **C quirk**: a second entry of the same key whose value is a sequence is refused with `AST__INTER`, "The container for the nested YAML sequence named '<key>' should be a KeyMap but has type <n> (internal AST programming error).", though the fault is the document's (`yamlchan.c` 13200).
- Rust: as C.
- Java: as C (`YamlTree.storeSequence`; `YamlMutationTest`).

### The size of what an ASDF document describes

- C: has no limit, so a small document of nested aliases can keep the simplifier busy for minutes, and one of many steps make many Frames of 65536 axes.
- Rust: refuses with `AST__YAML` Mappings nested more than 129 deep, a Mapping that combines more than 129 others, simplifications that count more than 20,000 values in one read, and a frame that takes more than 10,000 axes from its transform or its `naxes`.
- Java: as Rust (`YamlAsdfReader`; `YamlAsdfLimitsTest`).

### An axis in radians beside one in other units

- C: scales the axis in radians by a value it never sets, a bug of `docs/c-library-bugs.md`.
- Rust: refuses the document with `AST__BASDF`.
- Java: as Rust (`YamlAsdfTest`, `sky-rad-deg` and `sky-deg-rad`).

### A newline in the name of a `wcs`

- C: sets the name with `astFrameSet( frame, "ID=%s", name )`, so what follows a newline in it is another attribute setting.
- Rust: refuses such a name if what follows is a setting, `AST__INTER`.
- Java: as C (`YamlAsdfFrames.readWcs`; `YamlAsdfTest`, `name-newline`).

### A time of more than 199 characters

- C: **C bug**: cuts a time to which it adds the prefix of its format short, so text after the 199th character, the prefix counted, that makes the time wrong is not seen (see [`c-library-bugs.md`](c-library-bugs.md#a-yamlchan-cuts-a-time-of-more-than-199-characters-short)).
- Rust: by its source (`get_time` in `asdf/values.rs`), reads the whole of the value.
- Java: as Rust (`YamlAsdfValues.getTime`).

### Messages after the first error of an ASDF read

- C: goes on after a missing `scale` in a time, and after a `window` it cannot read in a polynomial, and can add a message about the time's format or the polynomial's `domain` to the first.
- Rust: stops at the first error.
- Java: as Rust; the status, the first message and the context that follows are C's.

### The size of what is written as ASDF

- C: has no limit, so a Mapping that nests deeply, or has many axes, overflows the stack, a bug of `docs/c-library-bugs.md`, and a PolyMap of one term of a high power asks for a table that may not fit in memory.
- Rust: refuses with `AST__YAML` transforms nested more than 132 deep, a step whose transform nests more than 138 deep when it is simplified, and a table of more than 1,000,000 coefficients.
- Java: as Rust (`YamlAsdfWriter`, `YamlAsdfSimplify`, `YamlAsdfLeaf`; `YamlAsdfWriteLimitsTest`).
  C and Java write a chain of 120 CmpMaps, which Java, as Rust, then refuses to read, and C reads.

### What a write as ASDF changes for a time

- C: sets the Invert attribute of a Mapping it writes, and expands the matrix of a MatrixMap, and puts them back; it also stores marks as the Proxy of a Mapping, a bug of `docs/c-library-bugs.md`.
- Rust: changes nothing; it writes a copy with the other Invert.
- Java: as Rust (`YamlAsdfWriter.oriented`, `MatrixMap.mtrGet`; `YamlWriteOracleTest.writtenObjectsAreUnchanged`, `ThreadsTest.oneObjectIsWrittenByManyThreads`).
  In all three an inverted ChebyMap with no inverse of its own is marked as simplified (`IsSimp`), since finding its domain simplifies it.

### A matrix inverted after its CmpMap was made, written as ASDF

- C: counts the inputs of the MatrixMap before it sets the Invert that the CmpMap uses, so it can write four elements of a matrix that is not 2 by 2 as an `affine`, a bug of `docs/c-library-bugs.md`.
- Rust: as C; its source makes the same test.
- Java: tests the matrix as it is applied, and writes nothing for one that is not 2 by 2 (`YamlAsdfPatterns.affine`).
  Which Mapping is written should not depend on what was done to a component since; this is a fault to harden C against, not behaviour to match.

## Moc

### A way of combining that is not one of the three

- C: a `cmode` that is not `AST__AND`, `AST__OR` or `AST__XOR` is found only in `CombineRanges` (`moc.c:3665`), after the area has been added to the ranges, and only if there is then more than one range.
  An area added to an empty Moc is accepted whatever `cmode` is, and the error in any other case leaves the Moc with ranges that are out of order or overlap.
- Rust: `cmode` is an enumeration, so there is no other value.
- Java: `cmode` is checked first, and any other value gives C's `AST__BDPAR` and leaves the Moc as it was.

### The default uncertainty of a Moc that has changed

- C: **C bug**: is that of the Moc when its uncertainty was first asked for (see [`c-library-bugs.md`](c-library-bugs.md)).
- Rust: is that of the Moc as it is.
- Java: as Rust.

### A distance below zero along the boundary of a Moc

- C: `RegTrace` (`moc.c:9953`) takes the first index of its list of boundary points, which is negative when no part of the Moc is larger than isolated cells, and reads before the start of the points.
  The distances the Plot class asks for are not below zero.
- Rust: gives a bad position if the index is negative, and otherwise the first point.
- Java: as Rust.

### Points that are not numbers and the boundary of a Moc

- C: `RegPins` (`moc.c:9677`) skips boundary points until one is not below the point it is testing, which no boundary point is found to be if that is NaN, so neither it nor any point after it in order is on the boundary.
- Rust: the NaN point is not on the boundary, and the others are judged as they would be without it.
- Java: as Rust.

### A pixel mask over a cube whose first axis is not a sky axis

- C: **C bug**: fails with `AST__MBBNF` (see [`c-library-bugs.md`](c-library-bugs.md)).
- Rust: its source gives the PermMap the same axis numbers (`find_sky_axes_frameset`, `regions/moc.rs`); not run.
- Java: gives the cells that the other orders of the axes do (`MocAddTest.theSkyAxesOfACubeCanBeAnyOfItsAxes`).

### MaxOrder after a Region or pixel mask that cannot be added

- C: `astAddRegion` and `astAddPixelMask<X>` set MaxOrder, if it is not set, before they find the cells, so it stays set if that fails.
- Rust: as C.
- Java: sets it only when the cells are combined, so a call that fails leaves the Moc as it was.

### A Moc of a PointList

- C: **C bug**: covers most of the sky, since a point that is not on the sky is inside a PointList (see [`c-library-bugs.md`](c-library-bugs.md)).
- Rust: a point with a bad value is outside a PointList, so the search is not misled in this way; not run.
- Java: as C, as for a point with a bad value (`MocSearchTest.pointsOffTheSkyAreInAPointListAsInC`).

### A box of cells beyond any HEALPix grid

- C: converts the bounds of the box to integers without a check, which is undefined for a value no integer holds.
- Rust: `AST__NODEF` if a bound is not finite or beyond an `i64`.
- Java: `AST__NODEF` if a bound is not finite or beyond 2^30, the largest index a key of a cell on the boundary holds; the grid at the highest order has 5 * 2^27 cells along each axis.

### The grid of points inside a Moc that has changed

- C: **C bug**: is that of the Moc when it was first asked for (see [`c-library-bugs.md`](c-library-bugs.md)).
- Rust: is that of the Moc as it is.
- Java: as Rust.

### The disc round an empty Moc

- C: for a Moc that is empty or the whole sky `astGetRegionDisc` gives a radius of `AST__BAD` and leaves the caller's centre as it was, as its documentation says of any Region without bounds.
- Rust: the centre is bad too.
- Java: as Rust; `getRegionDisc` returns a new centre, so there is no earlier one to leave.

### A Moc made from a compound Region that holds another Moc

- C: a cell is in the new Moc if its centre is in the Region, and the centre of a cell is a corner of four cells at each higher order.
  If the Moc in the Region has only some of those four, the last bits of the transformation from sky to grid decide whether the centre is in it.
- Rust: not compared.
- Java: may choose differently from C for such a cell: one case gives 587 cells at order 6 where C gives 588, cell 6/15837 being the other.

## StcsChan

### Compound regions nested too deeply

- C: reads a compound region of an STC-S description by calling the same function for each region in it, to any depth, and overflows the stack if there are enough. **C bug.**
- Rust: gives an error for regions nested more than 100 deep (`MAX_STCS_NESTING`).
- Java: as Rust, with the same limit and message (`StcsPropsReader.MAX_NESTING`).

### A range of Error values that is not complete

- C: takes the mean of a value and one it has not set for an axis with only one value of a range. **C bug**, in [`c-library-bugs.md`](c-library-bugs.md#a-stcschan-averages-a-range-of-error-values-with-a-value-it-has-not-set).
- Rust: such an axis keeps the value it has.
- Java: as Rust.

### The Error of a StartTime or StopTime

- C: gives a StartTime an uncertainty that is not a number, and refuses a StopTime. **C bug**, in [`c-library-bugs.md`](c-library-bugs.md#a-stcschan-loses-the-error-of-a-starttime-or-stoptime).
- Rust: by its source (`set_unc` in `channel/stcschan/read.rs`), refuses both, as its Box takes no coordinate that is not a number.
- Java: reads both, with the Error given (`StcsReader.setUnc`).
  Java alone does this, by its user's decision, until C and Rust do.

### A time written from a TimeFrame with a Format and a TimeOrigin

- C: writes it without its TimeOrigin. **C bug**, in [`c-library-bugs.md`](c-library-bugs.md#a-stcschan-writes-a-time-without-its-timeorigin).
- Rust: writes the time.
- Java: as Rust.

### Writing a KeyMap of properties

- C: changes the KeyMaps given. **C bug**, in [`c-library-bugs.md`](c-library-bugs.md#a-stcschan-changes-the-keymaps-it-writes).
- Rust: writes a copy of them.
- Java: as Rust.

### Clearing the StcsProps attribute

- C: clears it by the name `StcsProp` only. **C bug**, in [`c-library-bugs.md`](c-library-bugs.md#the-stcsprops-attribute-of-a-stcschan-cannot-be-cleared).
- Rust: has a method that clears it, `clear_stcs_props`.
- Java: clears it by its own name.

### Properties that no System has

- C: goes on with a System it has not set, or the one of the spectral sub-phrase, and may crash. **C bug**, in [`c-library-bugs.md`](c-library-bugs.md#a-stcschan-crashes-on-properties-that-no-system-has).
- Rust: gives an `AST__INTER` error.
- Java: gives C's warning and writes nothing.

## Public functions

### `astHasAttribute` has no Rust counterpart

- C: `astHasAttribute` (`object.c:2977`) says whether an Object has a named attribute, by whether getting it succeeds.
- Rust: has no such function, on purpose: its attributes are methods, and `docs/audits/c-docs/ledger.tsv` marks the function as belonging to the C API only.
  Of the documented C functions of the classes Java has, no other that does more than serve the C API was found missing from Rust.
- Java: `AstObject.hasAttribute`, as C (probe `src/test/resources/probes/has_attribute_probe.c`).

### Re-creating an Object from text

- C: `astToString` writes a compact form, without comments or indentation, and `astFromString` reads it, or any other text in the native format; given a null pointer it returns one.
- jniast: `toString` returns the text a default Channel writes, and nothing reads a string.
- Rust: `NativeChannel::from_string` reads text through a Channel.
- Java: `toString` as jniast, and `AstObject.fromString` reads the first Object in a text as C does (probe `src/test/resources/probes/from_string_probe.c`); null is a `NullPointerException`.

## Test harness

### The generator of the `AnalysePoly` values writes past its array

- C: `AnalysePoly` in `fitschan.c` is not at fault; the generator holds its own copy of it.
- Rust: `tools/oracle_fixtures/analyse_poly.c` (lines 183 and 202 at `a9052bf4`) sets the output index of the next coefficient, `pw[ 1 ]`, before it tests whether that coefficient is kept, so after the last one kept it writes past the end of `coeffs_f_new`.
  The sanitiser build stops there with a heap buffer overflow.
  The fix is to set the index inside the test.
  The table in `mappings/helpers/analyse_poly.rs` still holds the values from before the C pin moved to `c0962e3d`: a shift of -3.7122547712322982, where C now gives -3.7122547712323009.
- Java: `AnalysePolyTest` has the values of a corrected copy of the generator at `c0962e3d`.

### Box corners of the STC-X rows

- C: a Box corner is found by offsetting from the centre along each axis by the geodesic half-length (`GeoCorner`, `box.c:817`), the direction taken from a probe point 1e-4 of the half-length away; for the small Boxes of the STC-X documents the SkyFrame offset makes the probe a rotation axis, the normalised cross product of two nearly equal unit vectors, so a change in the last bit of a sine or cosine moves the corner by up to about 1e-12 relative.
  The corpus's `.native` files were captured on Linux x86-64.
  C at `25a8d20c` built on macOS aarch64 with `-ffp-contract=off` reproduces every `ivoa` row exactly but for `teststc-eg4`'s corner lines, and the same C built with fused multiply-add contraction (the default and `-O3` builds of `tools/probes.sh build`), the same libm on the same machine, moves exactly the corner lines of `teststc-eg4`, `teststc-eg5` and `jniast-m81kpno` by up to 1.1e-12 relative (`teststc-eg5` line 210 by 5.2e-13).
- Rust: compares the `ivoa` rows within libm rounding off Linux x86-64 (1e-13 relative, 1e-14 absolute), but for the corner lines of `teststc-eg4` (264, 265, 299, 300, 334 and 335), held to 1e-11 relative (`XML_IVOA_CORNER_LICENSED`, `tests/test_xmlchan_corpus.rs`).
- Java: the same comparison and the same licence for `teststc-eg4`, and the same licence for lines 210 and 211 of `teststc-eg5` and of `jniast-m81kpno` (the same document), the corner of the uncertainty Box of the observation's sky Box (`XmlChanCorpusTest`'s `IVOA_CORNER_LICENSED`), which Java's elementary functions, not the C library's libm, move by up to 2.9e-13 relative, within the spread of C's own builds; its largest deviation on `teststc-eg4` is 3.7e-13, and every other line of every row is within libm rounding.
  `licensedIvoaLinesStillNeedTheirTolerance` checks the form of each licence everywhere, and on macOS aarch64, where the deviations were measured, that each row still needs it.

### Round trips where C's own recorded inverse fails

- C: the transform-oracle checker has no exception for rows whose recorded inverse does not round-trip.
- Rust: `test_transform_oracle.rs` excuses them.
- Java: as Rust, pinned to the affected rows by `RTRIP_REFERENCE_GAPS_LICENSED`.

### `roundtrip` of `testfitschan.c` when the current Frames do not align

- C: `roundtrip` compares the pixel coordinates after a round trip through the first FrameSet and back through the second when `astConvert` finds no conversion between the two current Frames, and its sky System block (errors 500-534) accepts a write an encoding refuses.
- Rust: `roundtrip` in `test_fitschan_c_inline.rs` expects the current Frames to align and has no fallback, and `sky_systems_through_five_encodings` accepts either outcome of each write.
- Java: `FitsChanCInlineTest.roundtrip` is C's, fallback included, and each sky System and encoding expects the outcome C gives (FK4-NO-E and ICRS refused by FITS-AIPS and FITS-AIPS++, Supergalactic by FITS-IRAF, FITS-AIPS and FITS-AIPS++).
