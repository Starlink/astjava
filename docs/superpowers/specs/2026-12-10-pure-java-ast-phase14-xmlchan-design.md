# Phase 14: XmlChan in the NATIVE and QUOTED formats, and the rest of jniast's API

Status: approved by the user on 2026-12-10, with the calls Claude made, after a builder check.

## Intent

XmlChan, with jniast's two XML helpers and the trivial `AstPackage`, is all that is left of jniast's public API in astjava.
The Rust port now has XmlChan in its NATIVE and QUOTED formats (`f3d1870c`), held to a corpus of XML the C library writes and refuses (C `bd21b6d2`), and its STC-X (IVOA) reader is to follow.
This phase ports XmlChan's NATIVE and QUOTED formats, so that any Object writes through an XmlChan as the XML C writes, byte for byte wherever C's XML is sound, and any conforming XML in those formats reads back to the Object it describes, refused with C's errors where C refuses it too.
Where C's XML reading or writing breaks the XML standard, that is a C bug: Java follows the standard and reports the bug for an upstream fix.
It also ports `xml.XAstReader`, `xml.XAstWriter` and `AstPackage`, so that every class of jniast is present and starjava's users of XML (ndx, datanode, astgui) can switch.
The STC-X reader is a later phase, ported from Rust once Rust has it.

## Goals

1. **XmlChan with jniast's API**: `XmlChan(InputStream in, OutputStream out)`, the protected `XmlChan()` for a subclass overriding `source` and `sink`, the constant `AST__XMLNS`, `getXmlFormat`/`setXmlFormat(String)`, `getXmlLength`/`setXmlLength(int)`, `getXmlPrefix`/`setXmlPrefix(String)`, and `getXmlIndent`/`setXmlIndent(boolean)`; the three C attributes through `set`, `getC`, `test` and `clear` as well; C's defaults (Comment 0, Full -1, Indent 0, XmlLength 0, no prefix); its own Native dump and load (`XmlLen`, `XmlFmt`, `XmlPrf`) byte for byte with C.
2. **Writing** as C writes, byte for byte: NATIVE or QUOTED, one line or indented as Indent selects, with comments as Comment selects, filtered by Full, prefixed by XmlPrefix, and with XmlLength set cut into lines by C's `OutputText` rule wherever C cuts where a line break is white space XML ignores, as every cut of C's corpus is; never XML that is not well formed, or that a conforming parser would read as another value, even given the lines as a file, so that a line holding a stretch of markup longer than XmlLength with no place where XML ignores a line break, such as an attribute or a name, is longer than XmlLength (Design, Writing).
3. **Reading** as C reads: one Object per read from the first element an Object can be made from, stopping at its end tag and leaving the rest of the text, and the elements still open around it, for the next read; C's Skip rule; and the XmlFormat default that follows the last document read.
   What is accepted is what XML 1.0 and Namespaces in XML allow; a refusal C also makes has C's status and text, and one only the standard makes has the status C uses for that kind of fault and a message worded as C's are.
4. **`xml.XAstReader` and `xml.XAstWriter`** with jniast's signatures and behaviour, built on the JDK's DOM and transformer.
5. **`AstPackage.isAvailable()`**, so `JniastApiTest` has every jniast class in scope.
6. **The pins move**: C from `8f08a9bd` to `bd21b6d2` and Rust from `dc75e748` to `f3d1870c`, each change in the ranges to code Java has ported or recorded with its reason.
7. **Tests**: the XML corpus at `bd21b6d2` (object, rejected and wrapped rows), `testxmlchan.c` with its `testxmllength`, the XmlChan round trip of every native fixture (C's `roundtrip --via xml` family, Rust's `xml_round_trip_*` sweeps), Rust's `test_xmlchan.rs` and `test_xmlchan_corpus.rs`, and jniast's XmlChan tests.
8. **A C bug report on `xml.c`'s conformance**: an entry in `docs/c-library-bugs.md` listing each way C's XML reading and writing departs from XML 1.0 and Namespaces in XML, with the section of the standard and the fix, and a reproducer in `docs/c-library-bugs/` that runs every case through a C XmlChan, written so that the user can file it upstream as it stands.
9. **The Java–Rust discrepancies recorded**: every place where Java's XmlChan behaves otherwise than Rust's, each an entry in `docs/rust-c-differences.md` saying what C, Rust and Java do and which standard rule decides, so that the Rust port can be brought into line.
   They include the cases of the C bug report that Rust shares with C (an unbound prefix, attribute-value white space, the writer's tab, line feed and carriage return and its forbidden characters, a CDATA section outside every element at Skip 1, a DOCTYPE with an internal subset), those quick-xml gives Rust (the carriage return, the messages for badly formed XML, and any place where quick-xml's grammar and the standard's differ), the XmlPrefix check, which C makes and Rust does not (see Writing), and any other found while porting.
   What Rust does is taken from its code and tests, or from running it; it is never an expected value of a Java test.

## Non-goals

- **The STC-X (IVOA) reader**: XmlChan's IVOA format, about 35 reader functions in `xmlchan.c` building Stc Regions, Frames and AstroCoords KeyMaps from STC-X elements.
  The XmlFormat value `IVOA` exists, can be set, dumps and loads, and becomes the default after a document with an IVOA element is read, but no IVOA element can be read; one is treated as C treats an IVOA element it has no reader for.
  jniast's `StcTest.testReads` and `testChandra` stay untranslated until then.
  That reader will read only conforming XML, on the tokenizer of this phase; STC-X has an XML Schema, and whether documents are validated against it is for that phase.
- **Writing in the IVOA format**: C has none; a write with XmlFormat IVOA is NATIVE, as in C.
- **The `ivoa` rows of C's corpus**, added after `bd21b6d2` (C `9b7bba62`); they come with the STC-X reader.
- **StcsChan**, which Java does not have: the corpus's `stcschan` object row is deferred, naming the class.
- **A port of `xml.c`**: the tokenizer is written to the standard and takes from `xml.c` only the status and text of the refusals it shares with C (Design, Reading).

## Anti-goals

- **A runtime dependency.** No XML library is added; the JDK's own XML classes are used only by the two jniast helpers, whose signatures take DOM Elements and `javax.xml.transform.Source`s.
- **A comparator that normalises whitespace, layout or escaping.** The corpus is compared byte for byte (Verification).
- **A tolerance, threshold or iteration count with no analogue in `xmlchan.c` or `xml.c`**, beyond Rust's nesting limit, which guards a C stack overflow.
- **A silent result for bad input**: every refusal is an `AstException` with C's status, as C fails.
- **A C behaviour that breaks the XML standard**, reproduced for parity: it is reported as a C bug instead.
  At the level of XML syntax, Java neither accepts what a conforming parser refuses nor refuses what one accepts, and writes nothing that one would refuse or read differently.
  What XmlChan does with well-formed XML it cannot use (Skip, unwanted elements, values no loader reads) is C's, refusals included.

## Decisions made with the user

- **This phase is NATIVE and QUOTED**; the STC-X reader waits for Rust (2026-12-10).
- **No new dependency**: Java's mature XML parsers (the JDK's StAX, Woodstox, Xerces) parse whole documents, read ahead from the source and cannot resume after an error, where C reads one element and stops; the part a parser would replace, the tokenizer, is a few hundred lines; and a jar would break the rule that astjava ships alone (2026-12-10).
- **The XML standard decides what is accepted, and C's errors are kept where C refuses too** (2026-12-10).
  C bugs that break the standard, and would break any normal XML parser, are not reproduced; astjava does not write bad XML, and the STC-X reader to come should read only conforming XML.
  Each departure goes in a C bug report for an upstream fix (Goal 8).
  The first choice made, that the tokenizer follow `xml.c`'s `ReadContent` and give C's messages rather than invent its own, as Rust gives quick-xml's and relaxes two corpus rows, stands for every refusal C and the standard share.
- **C's decoding of references is one such bug** (2026-12-10).
  C's `RemoveEscapes` (`xml.c:5493`) replaces only the five predefined entities, keeps a numeric character reference such as `&#65;` as written, and accepts any other entity reference.
  Java decodes numeric character references, as Rust does, and refuses any other entity reference, and a `&` that begins none, with AST__XMLWF.
  The bug shows in jniast today: `XAstReader` turns a DOM into text with the JDK's serializer, which writes a tab, newline or carriage return in an attribute value as `&#9;`, `&#10;` or `&#13;` (and a non-ASCII character as `&#233;` and the like under a non-Unicode encoding), so a Title holding a tab comes back from C holding `&#9;`.
- **Approach A** (Approaches considered): Rust's reader on a tokenizer of our own (2026-12-10).

## Approaches considered

**The reader.**

1. **Rust's reader on a tokenizer of our own (chosen).**
   Rust's `tree.rs` reader is ported as it is: the read context kept between reads, the element stack with its namespace scopes, Skip, the prologue and epilogue rules, the choice of wanted elements, the nesting limit, and the C errors on well-formed XML that Rust reproduces.
   In place of quick-xml, a Java tokenizer returns one markup item per call; its grammar is the standard's and its messages are those of `ReadContent`'s lexical states (`xml.c:6037` onwards) and the checks they call, the reader passing it the enclosing element's tag for the "within element" wording.
   Java keeps Rust's shape, in which Rust's other departures from C live, and on which Rust's STC-X reader will be built.
2. **`ReadContent` ported whole**, C's state machine with its tree actions, and Rust's reader as a cross-check.
   Not chosen: each Rust departure Java follows would be re-derived inside C's structure, and Java would leave Rust's reader just before the STC-X phase builds on it.
3. **A parser library or the JDK's StAX**: ruled out with the dependency (Decisions).

**The tokenizer's grammar.**

1. **The standard decides what is accepted, C decides the status and text of a refusal it shares (chosen by the user).**
2. **C's grammar exactly, but for the decoding of references**: `ReadContent`'s states and the checks they call ported as they are, so that Java accepts and refuses exactly what C does with C's messages throughout.
   Not chosen: it keeps C's non-standard reading in the very part where C's non-standard decoding was judged a bug.

**The writer.**
A hand-written renderer of `NativeNode`, byte-exact by construction, and a port of `OutputText`; the one sensible way.
The JDK's `XMLStreamWriter` escapes fewer characters than C's `AddEscapes` (`xml.c:405` escapes `<`, `>`, `&`, `"` and `'` everywhere; the JDK escapes `"` in attribute values only and `'` nowhere), and has no control of layout.
Both schemes are correct XML; only byte-equality with C rules the JDK's out.

## Constraints

- `CLAUDE.md` and the phase 1 design: Java 8, no runtime dependencies, every `switch` with a `default`, British spelling, `// C:` provenance, expected values from C only.
- Rust at `f3d1870c` is the source to port from and C at `bd21b6d2` the authority, as `CLAUDE.md` requires (the C pin is the one Rust pins, not the `9b7bba62` now checked out).
- Where Rust deliberately departs from C, Java follows Rust (the phase 10 and 12 rulings).
  Rust's module documentation (`channel/xmlchan/mod.rs`, "Differences from the C library") lists eight, and Java follows six of them: `<bad>` reads as AST__BAD; an `_attribute` without `value` is an error wherever it is; a line is never cut inside a character of several bytes (counting as Rust counts), which the cutting rule of Writing includes; the first leftover reported is the first in the text; a `quoted` mark on any value not itself a default makes the document QUOTED; and the nesting limit (`MAX_XML_NESTING`, `NativeStream.MAX_NATIVE_NESTING + 1`).
  A seventh, that a write with an XmlLength shorter than an attribute ends where C writes empty lines without end, is stale since C's `f5a2a1cb`, after which C ends too; porting the fixed `OutputText` covers it.
  The eighth comes from quick-xml and is settled by the standard: references are decoded as Rust decodes them, and line ends are normalised as C's `CleanText` (`xml.c:3312`) and the standard normalise them, where Rust keeps a carriage return.
  The messages for badly formed XML, which Rust takes from quick-xml and lists as relaxations rather than differences, are C's wherever C refuses too.
  Java also departs from Rust wherever the standard and Rust differ, as Rust's reader keeps C's handling of an unbound prefix and of attribute-value white space (Design, Reading).
  `docs/rust-c-differences.md` records each of these with what C, Rust and Java do.
- New public API matches jniast; `JniastApiTest` checks it and `src/test/resources/astjava-api.txt` and the exclusion and addition lists change only as they require.
- Build and test with a JDK from 21 to 26 (25 on the author's machine, which has no 21).

## Design

### Classes

- `XmlChan extends Channel`, in `uk.ac.starlink.ast`, with package-private helpers beside it for the tokenizer, the reader, the element tree, the element-to-description conversion and the writer; their names and split are the builder's.
- `xml.XAstReader` and `xml.XAstWriter` in `uk.ac.starlink.ast.xml`, using only XmlChan's public API.
- `AstPackage`, with a private constructor and `isAvailable()` returning true, since there is no native library to load.

### Attributes

| Method | C attribute | Notes |
|---|---|---|
| `getXmlFormat()`, `setXmlFormat(String)` | XmlFormat | `NATIVE`, `QUOTED` or `IVOA`; setting accepts any case and refuses anything else with AST__BADAT; unset gives the format default |
| `getXmlLength()`, `setXmlLength(int)` | XmlLength | a negative value is stored as 0; 0 means no limit |
| `getXmlPrefix()`, `setXmlPrefix(String)` | XmlPrefix | default empty |
| `getXmlIndent()`, `setXmlIndent(boolean)` | Indent | jniast's XmlIndent, which C replaced with Channel's Indent; `setXmlIndent(b)` sets Indent to 1 or 0, `getXmlIndent()` is Indent non-zero; the name `XmlIndent` is not an attribute in `set` or `getC`, as in C |

Channel's Comment, Full and Indent defaults become overridable per class, as C's `GetComment`, `GetFull` and `GetIndent` are (`xmlchan.c:4825`, `:4862`, `:4899`), and XmlChan's are 0, -1 and 0 (Rust `7c5102c5`).
The format default is NATIVE after construction and loading (`xmlchan.c:14426`), is reset to NATIVE at the start of each read, becomes QUOTED or IVOA as the document read shows, and is restored if the read fails.
A copy keeps it, as C's `Copy` (`xmlchan.c:13480`), which leaves `formatdef` as `astCopy` copied it, and Rust's clone do.

### Writing

`write(obj)` takes the Object's `NativeNode` description, renders it as XML and passes the text to the sink, as Rust's `write.rs` does:

- each Object an element named after its class with XmlPrefix as its prefix; the top-level one declaring `http://www.starlink.ac.uk/ast/xml/` as `xmlns` or `xmlns:<prefix>`; a nested one with `label`, `desc` with Comment set, and `default="true"` when unset;
- with Comment set, the class comment as an XML comment, the element's first content;
- each value an `_attribute` with `name`, `quoted="true"` for a string in QUOTED format, `value`, `desc`, `default="true"`, in that order, admitted by Channel's Use rule; each class boundary an `_isa` by Channel's IsA rule; the two rules shared with `NativeWriter`, not copied;
- doubles with 17 significant digits (`%.17g`) and AST__BAD as `<bad>`, escaped with C's five entities;
- one line with Indent 0, otherwise three spaces more per level of nesting;
- the text split at newlines and each line passed through the port of `OutputText` (`xmlchan.c:6031`, C's rule after `f5a2a1cb`), its cuts kept to places where a line break is white space XML ignores, as below;
- an XmlPrefix that is not an XML name refused with AST__XMLNM, as C's `WriteBegin` refuses it through `InitXmlElement`; Rust does not check it.

Three departures from C's bytes keep the output sound; no corpus file holds a character the first two affect, and every cut of the corpus is one the third keeps:

- a tab, line feed or carriage return in an attribute value is written `&#9;`, `&#10;` or `&#13;`, where C writes it as it is, so that a conforming parser does not turn it into a space and C's own reader, which joins sink lines with nothing between, does not lose a line feed at which the text was split;
- a value holding a character XML 1.0 forbids (U+0000 to U+001F but tab, line feed and carriage return; U+FFFE and U+FFFF; an unpaired surrogate) fails the write with AST__XMLWF naming the item, where C writes the character and makes XML no parser accepts, since XML 1.0 cannot carry it even as a reference;
- a line is cut only where a line break is white space XML ignores: before a white-space character outside every quoted value (in a tag, or in a comment, whose text no reader keeps), after the closing quote of a value, or after a `>`; and never at the start of the line, where C's cut falls at XmlLength 3 or less, writing an empty piece.
  C's `OutputText` also cuts inside a quoted value, a name and a character of several bytes, counting bytes; C's reader, which joins the lines with nothing between them, reads its lines back, but a conforming parser given them as a file reads a line break in a value as a space and refuses one in a name or inside a character (`docs/c-library-bugs.md`, `write-cut-inside-value`, `write-cut-inside-name` and `write-cut-inside-character`).
  Where C's cut falls at an allowed place, Java cuts there, so each piece starts where C's does, in C's state, and the lines are C's; elsewhere Java takes, in C's order of preference, the last allowed place on the piece before a white-space character or after a closing quote, then the last after a `>`, and with none on the piece the first after it, so that a line holding a stretch of markup longer than XmlLength with no place where XML ignores a line break, such as an attribute or a name, is longer than XmlLength.
  C's XmlLength exists so that a Fortran sink receives each piece in a CHARACTER variable of that length (`xmlchan.c:13400-13426`), which Java has no need of; Rust cuts as C does, but after a character a cut would fall inside.

### Reading

`read()` runs four steps.

1. **The source.**
   Lines from `source()` are joined with nothing between them, empty lines skipped, as C's `GetNextChar` (`xmlchan.c:4939`) does.
   A carriage return that ends a line is dropped with the line end it belongs to (XML 1.0 §2.11), whatever the source, so that a value or namespace URI cut at XmlLength reads back from a SourceFile with CRLF line ends; C reads it as the next character of the text, which `CleanText` makes a line feed in character data and attribute values (`std-cr-line-end-in-value`) but which stays in a namespace URI (`std-cr-line-end-in-namespace`, AST__BADIN); and a byte order mark that starts the source is passed over (XML 1.0 §4.3.3), where C refuses it as character data.
   The unread rest of the line where a read stops, and the elements still open with their namespace declarations, are kept for the next read in the XmlChan (where C keeps the line in a per-thread static, recorded as a quirk by Rust and here).
   A copy, and an XmlChan loaded from a dump, start on a fresh line outside every element, as C's `Copy` and loader do.
2. **The tokenizer**: one call returns the next start tag (name and attributes in order, empty or not), end tag, comment, CDATA section, processing instruction, XML declaration, DOCTYPE or run of character data.
   What it accepts is what XML 1.0 (fifth edition) and Namespaces in XML 1.0 (third edition) allow.
   Where C refuses the same input, the refusal has the status and text C gives, from `ReadContent` (`xml.c:6037`) or the checks it and the tree code call (`CheckName`, `CheckPrefName`, `InitXmlCom`, `InitXmlPI`, `astXmlAddAttr`), with the enclosing element's tag, which the reader passes in, for C's "within element" wording; this covers AST__XMLNM for a bad name or prefix, AST__XMLCM for `--` in a comment and AST__XMLPT for a PI target of `xml` in any case, as well as AST__XMLWF.
   Where only the standard refuses, the refusal has the status C uses for that kind of fault and a message worded as C's are.
   Where only C refuses, Java accepts.
   The departures found so far, each a case in the C bug report and a test here:
   - accepted, where C refuses: `>` in an attribute value; white space around `=` (C makes `name = "Naxes"` an attribute named `"name "` and refuses the name); white space before the `>` of an end tag (`</Frame >`); a name with a letter outside ASCII;
   - refused, where C accepts: attributes not separated by white space (`<a x="1"y="2">`); a `/` within an attribute name, which C drops; text between `=` and the opening quote (`x=junk"v"`), which C ignores; `<` in an attribute value; an attribute given twice, where C keeps the last; a character XML 1.0 forbids; an unbound prefix, where C and Rust give the element no namespace, and a prefix bound to an empty URI, which C and Rust keep as a namespace of its own (`<p:Frame xmlns:p="">` is AST__BADIN, `IsUsable`, `xmlchan.c:5286`, refusing an element whose namespace is neither none nor AST's, and a `<p:w xmlns:p="">` wrapper is passed over at Skip 1); a CDATA section outside every element when Skip is set, which C passes over, refused as C refuses it at Skip 0; any entity reference other than the five predefined ones, and a `&` that begins none;
   - read differently: a numeric character reference is decoded; line ends within the text the source gives are normalised (CR LF, then any other CR, to LF), as C's `CleanText` (`xml.c:3312`) already does for character data, attribute values and the XML declaration; attribute values are normalised as the standard says, each literal tab, line feed or carriage return becoming a space after line ends are normalised, while one written as a reference stays as it is.
   The builder looks for more while porting each state, and adds each one found to the report and the tests.
   A DOCTYPE without an internal subset is accepted and ignored, its external DTD never read, as a non-validating processor may; one with an internal subset is refused as unsupported, since the standard would have its entity and attribute-list declarations applied, which C does not do, and no AST or STC-X document carries one.
   A message quotes a namespace URI as written, while the namespace a declaration binds is its value with references decoded, as the standard has it.
3. **The reader**, ported from Rust's `tree.rs`.
   Several top-level elements in one source are read in turn under C's document rules, which Rust keeps: a top-level element a read returns, or a wrapper searched without result, leaves the document, so the next is a new root, while a second top-level element after a wrapper an Object was returned from is AST__XMLWF `Multiple root elements encountered.`; reading several Objects from one source is XmlChan's purpose, and the one place the reader goes beyond a single XML document.
   The reader covers what is allowed outside every element at each Skip, which elements are wanted (no namespace or the AST namespace and a class C has a loader for, Axis, SkyAxis and PointSet included; an IVOA element is never wanted but sets the format default), searching inside unwanted elements when Skip is set, the errors C reports on well-formed XML (end of input inside an element, mismatched and unmatched end tags, several root elements, a DOCTYPE or declaration in the body, text, CDATA, PIs and comments inside an unwanted element at Skip 0, text outside every element, the text the source ends in included, which C drops), and the nesting limit.
4. **Element to Object**, ported from Rust's `read.rs`: the wanted element becomes a `NativeNode` (`_attribute` to a value, `_isa` to a class boundary, any other element to a nested Object by its `label`); the effective XmlFormat chooses the path as C's `MakeAstFromXml` does, IVOA giving C's AST__INTER message; the description is loaded through the existing loader dispatch; then anything the loaders did not read is reported with C's `Remove` messages (`xmlchan.c:8900`), nested Objects first.
   A top-level Axis, SkyAxis or PointSet is read as C reads it, C having a loader for each (`loader.c:131,164,172`), where Rust refuses it with AST__LDERR.

### The XML helpers

- `XAstWriter.makeSource(obj)` writes the Object through an XmlChan of its own (`getXmlChan()` returns it, so a caller can set its attributes), removes the first ` xmlns="http://www.starlink.ac.uk/ast/xml/"` from the text, and returns a `StreamSource` over it; `makeElement(obj)` parses that text into a DOM Element with the JDK.
- `XAstReader.makeAst(Element)` and `makeAst(Source)` take the element (parsing a non-DOM Source with the JDK), copy it, set `xmlns` to the AST namespace on the copy, serialise it with the JDK's identity transformer, and read one Object from the text through an XmlChan.
- The namespace removal on write and addition on read are jniast's, kept so its callers see what they see today.
- The JDK parser accepts a DOCTYPE but never fetches an external DTD or entity.
- Failures: a Source the JDK cannot parse is an `IOException` with the JDK's exception as its cause, as `makeAst` declares; a Source that is neither an Element nor a Document is an `IllegalArgumentException`, as in jniast; a failure to parse the text `makeElement` has itself just written is an `AstException` with AST__INTER; a failed read is the XmlChan's `AstException`.
  jniast turns the first and third into `AssertionError`s, which no caller can reasonably catch.

### Native dump and load

`XmlLen` (set flag, not helpful, "XML buffer length"), `XmlFmt` (set flag, helpful, `NATIVE`, `QUOTED`, `IVOA` or `UNKNOWN`, "Formatting system") and `XmlPrf` (set flag, helpful, "Namespace prefix"), after the Channel parts, as `xmlchan.c:13585` writes them; the loader reads them back, `XmlFmt` by C's rule (`UNKNOWN` case-sensitively leaves the attribute unset, the other three in any case, anything else AST__RDERR with C's message).

## The pins

| Submodule | From | To |
| --- | --- | --- |
| `reference/starlink-ast-rs` | `dc75e748` | `f3d1870c` (Rust `main`, with XmlChan merged) |
| `reference/starlink-ast` | `8f08a9bd` | `bd21b6d2`, the commit Rust pins |
| `reference/starjava` | `e3eab2b2` | unchanged |

- **C, `8f08a9bd..bd21b6d2`**: the XML corpus and its checker, `testxmlchan.c`'s `testxmllength`, `roundtrip.c`'s `--via xml`, and one library change, the `OutputText` fix (`f5a2a1cb`), which Java ports as part of XmlChan.
- **Rust, `dc75e748..f3d1870c`**: XmlChan itself; the Channel Comment default and the loader table (`7c5102c5`), ported here; and `bb28e300`, reading IntraMap's `Purp`, `Auth` and `Cntact` and PolyMap's `IterInv` as C's loaders do, not applicable: Java's IntraMap already reads the three unconditionally and its PolyMap reads `IterInv` with `readInt`, which sees only set values.

## Verification

- **The corpus** at `ast_tester/fixtures/xml/`, read from the submodule as Java's other fixture tests read it:
  - 15 object rows in 8 settings: each `.xml` file is what Java writes for the Object read from `<name>.native`, and reads back through a default XmlChan to a dump equal to `<name>.native`; `stcschan` is deferred (Non-goals).
    The `full1` files carry C's `RefCnt` and `Nobj`, live process counts Java never writes; those two attributes are dropped before comparing, as `FixtureFullDumpOracleTest` drops them from Native dumps, and a companion check confirms every `full1` file holds them.
  - 18 rejected rows: each fails with the status and message of its `.error` file, read with the row's Skip and XmlFormat; none is relaxed.
  - 2 wrapped rows: the Objects read in turn match the `.N.native` dumps, and the read after the last gives null with no error.
  - Text is compared byte for byte, numeric tokens within the 4-ULP budget of Java's native round trips; any other relaxation is named per case with a reason and a test that fails when the case starts matching, as the project's deferred lists are.
- **`testxmlchan.c`** with `testxmllength`, translated.
- **The XmlChan round trip** of every native fixture Java's native round trip covers, in Rust's seven writer settings, with the native sweep's deferred entries.
- **Rust's `test_xmlchan.rs` and `test_xmlchan_corpus.rs`** translated, every test not translated listed in `deferred/rust-tests.txt` with a valid reason; tests of quick-xml's messages or decoding are translated to C's messages and the standard's decoding.
- **The tokenizer's errors**: a test for each refusal site of `ReadContent` and the checks it calls that an XmlChan can reach, with C's status and text, and a test for each refusal only the standard makes.
- **The departures from C**: a Java test of the standard's behaviour for each case in the C bug report, reading and writing, and the report's reproducer run against the C library at the pin, its output recorded in the entry.
- **jniast's tests**: `XmlChanTest`, `xml.XAstTest`, and the XmlChan part of `AstTest.testMapping`, translated with JDK DOM and transformer code in place of starjava's `SourceReader` and `DOMUtils`.
- **`JniastApiTest`** with every jniast class in scope.
- `mvn verify` on a JDK from 21 to 26, and the tests on the newest installed JDK with `-Djvm`.

## Stages

1. Pin move and the account of both ranges; Channel's per-class defaults, the shared Use and IsA rules and the loader table; `XmlChan` with its attributes, dump, load and copy, and its jniast API.
2. The tokenizer, with its error tests, and the C bug report's reproducer, its cases added as they are found.
3. The reader and element-to-Object, with the corpus's read-back, rejected and wrapped rows.
4. The writer and `OutputText`, with the corpus's XML files, `testxmlchan.c`, the round-trip sweeps and the rest of Rust's tests.
5. `XAstReader`, `XAstWriter`, `AstPackage` and jniast's tests.
6. Documentation (the C bug report in `docs/c-library-bugs.md`, the Java–Rust discrepancies in `docs/rust-c-differences.md`, Javadoc from the C prologue) and the phase report in `docs/reports/`, which lists the discrepancies for the Rust port.

## Calls made by Claude, approved with the design

- `getXmlIndent`/`setXmlIndent` map to Indent, and `XmlIndent` is not a string attribute.
- `XAstWriter` and `XAstReader` keep jniast's namespace removal and addition.
- The JDK parser in the helpers accepts a DOCTYPE but never fetches an external DTD or entity.
- The helpers' failures are `IOException`, `IllegalArgumentException` and `AstException` where jniast throws `AssertionError`s.
- `AstPackage.isAvailable()` returns true.
- The writer departs from C's bytes to stay sound: tab, line feed and carriage return in attribute values as references, and a character XML 1.0 forbids failing the write with AST__XMLWF rather than being replaced.
- A DOCTYPE with an internal subset is refused as unsupported, rather than its declarations being applied as the standard asks; one without is accepted and ignored.
- The status of a refusal only the standard makes is the one C uses for that kind of fault, and a CDATA section outside every element at Skip 1 is refused as C refuses it at Skip 0.
- A copy keeps the format default, as C's `Copy` and Rust's clone do (the reviewer's correction of the first draft).
- The C pin is `bd21b6d2`, Rust's, not `9b7bba62`.
- The corpus comparator: byte for byte, numeric tokens within 4 ULP.
- One pull request on `u/timj/xmlchan`, its commits in the order of the stages.

## Left to the builder

- The names and split of the package-private helpers, and how the tokenizer hands items to the reader.
- How Channel's Comment, Full and Indent defaults are made overridable.
- How the leftover report walks the element tree and the description together, and how C's tag text is rebuilt for its messages.
- The wording of each message C has no counterpart for, in the style of `ReadContent`'s.
- How C's message for a refusal both make is produced where the standard's grammar meets the fault at another point than C's states do.
- Which refusal sites an XmlChan can reach, and so which need tests.
- The form of the C bug report's reproducer (one program over every case, or one per case), following `docs/c-library-bugs/README.md`.
- The test classes' names, and how the corpus tests share code with the native round-trip tests.
