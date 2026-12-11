# Phase 14: XmlChan, XAstReader, XAstWriter and AstPackage Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task.
> Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Port XmlChan's NATIVE and QUOTED formats, jniast's `xml.XAstReader` and `xml.XAstWriter`, and `AstPackage`, so that every jniast class is present and any Object writes and reads as XML as C does, wherever C keeps to the XML standard.

**Architecture:** XmlChan is a second renderer and parser of `NativeNode`, beside `NativeWriter` and `NativeStream`.
Reading runs a tokenizer written to XML 1.0 and Namespaces in XML (with C's status and text wherever C refuses too), then Rust's `tree.rs` element reader, then Rust's `read.rs` element-to-description conversion and the existing loader dispatch.
Writing renders the description as C's elements and attributes and splits lines with the port of C's fixed `OutputText`.

**Tech Stack:** Java 8 (`--release 8`), built with JDK 25 (`export JAVA_HOME=/opt/homebrew/opt/openjdk@25/libexec/openjdk.jdk/Contents/Home`; the pom accepts 21 to 26); JUnit 5; Maven with Error Prone, Checkstyle, PMD and Spotless; the JDK's DOM and transformer in `xml.XAstReader` and `xml.XAstWriter` only.

**Spec:** `docs/superpowers/specs/2026-12-10-pure-java-ast-phase14-xmlchan-design.md` (approved 2026-12-10, commit `22df496`).
Branch `u/timj/xmlchan`.
Rust's own plan for the same work, with its table of C functions and the Rust items porting them, is `reference/starlink-ast-rs/docs/superpowers/plans/2026-12-09-xmlchan.md`.

## Global Constraints

- The project rules in `CLAUDE.md` bind every task: Java 8 language and API, no runtime dependencies, every `switch` with a `default` and every `instanceof` chain ending in an `else` that throws `AstException` with `AST__INTER`, `// MODERN-JAVA(<version>):` where a later Java would simplify, British spelling, one sentence per line in Markdown, comments describing the code as it is.
- Rust at `f3d1870c` (`crates/starlink-ast/src/channel/xmlchan/`) is the source to port from; C at `bd21b6d2` (`src/xmlchan.c`, `src/xml.c`) is the authority.
- Expected values come from C: the XML corpus `ast_tester/fixtures/xml/` at `bd21b6d2`, `testxmlchan.c`, probes of this repository run with `tools/probes.sh` against a C build at `bd21b6d2`, and Rust tests whose values were taken from C; never from running the Rust port.
- XML syntax follows XML 1.0 (fifth edition) and Namespaces in XML 1.0 (third edition): Java accepts what a conforming parser accepts and refuses what it refuses.
  A refusal C also makes has C's status and text; a refusal only the standard makes has the status C uses for that kind of fault (`AST__XMLWF` for markup, `AST__XMLNM` for a name or prefix, `AST__XMLCM` for character data outside every element) and a message worded as `ReadContent`'s are.
- What XmlChan does with well-formed XML is C's: Skip, unwanted elements, values no loader reads, leftovers, and their errors.
- Java follows Rust's six deliberate departures from C listed in the design's Constraints, and the standard where Rust and the standard differ.
- Every departure from C is a case in the C bug report (`docs/c-library-bugs.md`, Task 4), and every departure from Rust an entry in `docs/rust-c-differences.md` (Task 10); a task that finds a new one adds it to the task's notes for those two tasks, with a test.
- No relaxation: the corpus is compared byte for byte, numeric tokens within 4 ULP (`CValues.nativeStringsEquivalent`), and a case that cannot match goes on a deferred list with a reason and a check that it still fails.
- No new public API beyond jniast's: `XmlChan`, `AstPackage`, `xml.XAstReader` and `xml.XAstWriter` with exactly the members of `src/test/resources/jniast-api.txt`, plus public overrides of inherited jniast methods; `JniastApiTest` checks it.
- C builds at `bd21b6d2` live in the session scratchpad, made with `tools/probes.sh build bd21b6d2 <scratch>/c-bd21b6d2`; probes run only through `tools/probes.sh run`.
- Each task translates the Rust tests it names, or lists them in `src/test/resources/deferred/rust-tests.txt` with one of its valid reasons.
- Every commit passes `mvn verify`; commit messages end with a blank line then `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`; no pushing; fixes to this branch's commits use `git commit --fixup <sha>`.

## Review Focus

1. **A source that splits markup across lines, or a SourceFile with CRLF line ends**: lines join with nothing between, so `<Frame` on one line and ` Naxes...` on the next is one tag, `&a` and `mp;` on two lines is one reference, and a document read from a SourceFile with CRLF line ends gives the same Object as the same document with LF line ends, since `Channel` keeps each line's carriage return (Task 6, `aSplitReferenceAndTagJoin`, `aCrlfSourceFileReadsAsTheLfFile`).
2. **A read after a failed read**: the failed read ends the document and restores the format default, and the next read starts a new document on the rest of the line; `<Nonesuch/><ZoomMap .../>` at Skip 0 fails, then the next read returns the ZoomMap (Task 6, `aReadAfterAFailedReadStartsANewDocument`).
3. **Text outside ASCII**: lengths are UTF-8 bytes, as C's and Rust's are, so a Title holding `é`, `日本` and the supplementary `𝔸` (U+1D538) written with XmlLength 10 is split by C's rule and Rust's multi-byte rule, no line cut inside a character or between the two halves of a surrogate pair, the lines joining to the unsplit text and reading back to the same Title (Task 7, `xmlLengthCountsUtf8BytesAndNeverCutsACharacter`).
4. **Special and forbidden characters in strings**: a Title of `<a> & "b" 'c'` with a tab and a line feed reads back exactly; a Title holding U+0001 fails the write with `AST__XMLWF` naming the item, and the sink receives no line (Task 7, `specialCharactersReadBackExactly`, `aForbiddenCharacterFailsTheWriteBeforeAnyLine`).
5. **An AST element inside a larger DOM**: `XAstReader.makeAst` of an `ast:Frame` element whose prefix is declared on an ancestor in an NDX-like document reads the Frame, and `makeAst` of a default-namespace AST element nested in a foreign element does too (Task 9, `anElementWithAnInheritedPrefixReads`, `aNestedDefaultNamespaceElementReads`).

---

### Task 1: The pins, the shared write rules and the loader table

**Files:**
- Modify: the submodule pointers `reference/starlink-ast` (to `bd21b6d2`) and `reference/starlink-ast-rs` (to `f3d1870c`)
- Modify: `src/test/java/uk/ac/starlink/ast/testsupport/DeferredTest.java` (`PIN_MOVE` names `bd21b6d2`), `docs/c-library-bugs/README.md` (the pinned commit)
- Modify: `src/main/java/uk/ac/starlink/ast/NativeWriter.java`, `NativeStream.java`, `Channel.java`
- Test: `src/test/java/uk/ac/starlink/ast/LoaderTableTest.java` (new), `NativeWriterTest.java`

**Interfaces:**
- Produces: `static boolean NativeWriter.use(boolean set, boolean helpful, int full)` (channel.c `Use`: a set value always, an unset helpful one when `full >= 0`, an unset other one when `full > 0`); `static boolean NativeWriter.writesIsA(boolean itemsSinceMarker, int full)` (the test of channel.c `WriteIsA`); `NativeWriter.writeObject` uses both.
- Produces: `static boolean NativeStream.hasLoader(String cls)`: `"Object"` or a class `parentOf` knows (Rust `serial::has_loader`, C loader.c `astGetLoader`).
- Produces: `Channel.readLine()` and `Channel.writeLine(String)` become package-private, and `void Channel.flushSinkFile() throws IOException` flushes an open SinkFile, for XmlChan's source and sink.

- [ ] **Step 1: Move the pins**: `git -C reference/starlink-ast checkout bd21b6d2`, `git -C reference/starlink-ast-rs checkout f3d1870c`, and check that `git -C reference/starlink-ast-rs ls-tree HEAD reference/starlink-ast` prints `bd21b6d2`.
- [ ] **Step 2: Rerun the probes at the new pin**: `tools/probes.sh build bd21b6d2 <scratch>/c-bd21b6d2`, `tools/probes.sh run <scratch>/c-bd21b6d2 --out <scratch>/probes-bd21 --all`, `tools/probes.sh diff <scratch>/probes-bd21`; expect no differences, since the C range changes only `xmlchan.c`.
- [ ] **Step 3: Write the failing test** `LoaderTableTest.hasLoaderKnowsEveryClassCLoads`: the 69 names of Rust's `has_loader_knows_every_class_c_loads` (Axis to StcObsDataLocation, with Object), each `hasLoader` true, checked against `astGetLoader` in `reference/starlink-ast/src/loader.c` (cite the line range), and `hasLoader("Nonesuch")`, `hasLoader("_attribute")` false.
- [ ] **Step 4: Run** `mvn test -Dtest=LoaderTableTest`; expect a compile failure.
- [ ] **Step 5: Implement** `hasLoader`, extract `use` and `writesIsA` from `NativeWriter.writeObject` with a test of each in `NativeWriterTest` (the three `full` values times set, helpful and neither), and widen the Channel methods.
- [ ] **Step 6: Run** `mvn verify`; expect PASS with no change to any deferred list.
- [ ] **Step 7: Commit** "Move the pins to C bd21b6d2 and Rust f3d1870c", with the two submodule pointers, `DeferredTest`, the README and the Java changes.

### Task 2: XmlChan's attributes, dump, load and copy

**Files:**
- Create: `src/main/java/uk/ac/starlink/ast/XmlChan.java`
- Modify: `src/main/java/uk/ac/starlink/ast/ObjectRegistry.java` (`"XmlChan"` loads `XmlChan::new`), `src/test/java/uk/ac/starlink/ast/JniastApiTest.java` (`XmlChan` in `IN_SCOPE`)
- Create: `src/test/resources/probes/xmlchan_attrib_probe.c` and its output `xmlchan_attrib_probe.out`
- Test: `src/test/java/uk/ac/starlink/ast/XmlChanAttributesTest.java`

**Interfaces:**
- Consumes: Task 1's Channel methods.
- Produces: `public class XmlChan extends Channel` with `public static final String AST__XMLNS = "http://www.starlink.ac.uk/ast/xml/"`, `public XmlChan(InputStream in, OutputStream out)`, `protected XmlChan()`, the loading constructor `XmlChan(NativeNode node)`, and the public get and set methods of `jniast-api.txt` lines 916 to 927.
- Produces: package-private `enum XmlChan.Format { NATIVE, QUOTED, IVOA }`, `Format format()` (the set value or else the format default), and a field `formatDefault`, NATIVE after construction and loading and kept by a copy.
- Produces: XmlChan's defaults Comment 0, Full -1 and Indent 0, as overrides of `getComment()`, `getFull()` and `getIndent()` in FitsChan's form (`testAttrib(...) ? super.get...() : <default>`), so that `options()` and Channel's `dump` see them.

- [ ] **Step 1: Write the probe** `xmlchan_attrib_probe.c`, in the form of `fitschan_read_fail_probe.c` (stderr merged): for a default XmlChan, `astGetC` of `XmlFormat`, `XmlLength`, `XmlPrefix`, `Comment`, `Full` and `Indent`; `astSet` of `XmlFormat=quoted`, `XmlFormat=Ivoa`, `XmlFormat=junk`, `XmlLength=-5`, `XmlPrefix=ast`, each followed by `astGetC` and `astTest`; `astClear` of each; `astGetC(chan, "XmlIndent")` and `astSet(chan, "XmlIndent=1")`; and `astShow` of a default XmlChan and of one with all three set.
  Run it with `tools/probes.sh run <scratch>/c-bd21b6d2 xmlchan_attrib_probe` and commit the output beside it.
- [ ] **Step 2: Write the failing tests** in `XmlChanAttributesTest`: each probe case through `set`, `getC`, `test`, `clear` and the jniast methods (`setXmlIndent(true)` sets Indent to 1, `getXmlIndent()` is Indent non-zero, `setXmlFormat("junk")` fails with C's `AST__BADAT` text, `setXmlLength(-5)` stores 0); the Rust tests `defaults_match_the_c_class`, `set_test_clear_cycle`, `negative_length_is_stored_as_zero`, `dumps_as_the_c_corpus_inputs` (the dumps equal `xml/xmlchan.native` and `xml/xmlchan-default.native`), `loads_the_dump_back_and_unknown_leaves_the_format_unset`, `a_lowercase_format_name_loads`, `an_illegal_format_name_fails_the_read` (through a Channel), and Rust `channel/mod.rs` `xmlchan_defaults_are_the_c_defaults` and `a_set_comment_overrides_the_class_default`; and `aCopyKeepsTheFormatDefault`.
- [ ] **Step 3: Run** `mvn test -Dtest=XmlChanAttributesTest`; expect a compile failure.
- [ ] **Step 4: Implement XmlChan** from Rust `xmlchan/mod.rs` and `xmlchan.c`: the attributes (`SetAttrib` at `xmlchan.c:9351` for XmlFormat's case-blind match and message), the dump (`xmlchan.c:13585`: `IsA Channel`, then `XmlLen` not helpful "XML buffer length", `XmlFmt` helpful "Formatting system" holding `NATIVE`, `QUOTED`, `IVOA` or `UNKNOWN`, `XmlPrf` helpful "Namespace prefix"), the loader (`XmlFmt` `UNKNOWN` case-sensitively leaves the attribute unset, the three names in any case, anything else `AST__RDERR` with C's message), `dumpComment()` "XML I/O channel", and the class and method Javadoc from the `xmlchan.c` prologue and `sun_master.tex`.
  `read` and `write` are inherited until Tasks 6 and 7.
- [ ] **Step 5: Run** `mvn verify`; expect PASS, with `JniastApiTest` finding every `XmlChan` member.
- [ ] **Step 6: Commit** "Add XmlChan's attributes, dump and load".

### Task 3: The tokenizer

**Files:**
- Create: `src/main/java/uk/ac/starlink/ast/XmlInput.java`, `XmlToken.java`, `XmlTokenizer.java`
- Create: `src/test/resources/probes/xmlchan_read_probe.c`, `xmlchan_read_cases.txt` and the output `xmlchan_read_probe.json` (JSON, since a message may quote a raw carriage return)
- Modify: `src/test/java/uk/ac/starlink/ast/testsupport/ProbeOutput.java` (gains `errorCase`, moved from `FitsCorruptInputTest.probeCase`), `FitsCorruptInputTest.java` (uses it)
- Test: `src/test/java/uk/ac/starlink/ast/XmlTokenizerTest.java`, `XmlTokenizerErrorsTest.java`

**Interfaces:**
- Consumes: `Channel.readLine()` (Task 1), through an interface.
- Produces: `interface XmlInput.LineSource { String nextLine() throws IOException; }` (null at the end); `final class XmlInput` holding the unread rest of the current line, with `XmlInput()`, `int peek(LineSource src)` and `int next(LineSource src)` (a UTF-16 unit, or -1 at the end), which join lines with nothing between, skip empty lines (C's `GetNextChar`, `xmlchan.c:4939`), read a line only when the current one is used up, and turn CR LF, then any other CR, into LF (XML 1.0 §2.11, as C's `CleanText`, `xml.c:3312`).
- Produces: `final class XmlToken` with `enum Kind { START, END, COMMENT, CDATA, PI, DECLARATION, DOCTYPE, TEXT }`, and fields `kind`, `String name` (qualified name of a tag; target of a PI), `List<String[]> attributes` (qualified name and decoded value, in order), `boolean empty`, `String text` (decoded character data, comment, CDATA or PI text) and `String raw` (the markup as written, for C's messages).
- Produces: `final class XmlTokenizer` with `static XmlToken next(XmlInput in, XmlInput.LineSource src, String enclosingTag) throws IOException`, null at the end of the input between items; `enclosingTag` is the start tag C's "within element" messages quote, or null outside every element.

- [ ] **Step 1: Write the cases file** `xmlchan_read_cases.txt`: blocks of `== <name> [skip=1] [format=<name>]` followed by the source lines, with `\t`, `\r`, `\\` and `\xHH` (one byte; a line's bytes are UTF-8) as escapes.
  It holds one case for each refusal site of `ReadContent` (`xml.c:6037` onwards, the `astError` calls between `:6253` and `:7022`) and of `CheckName`, `CheckPrefName`, `InitXmlCom`, `InitXmlPI` and `astXmlAddAttr` that an XmlChan can reach (the implementer lists the unreachable ones, with the reason, in the probe's header comment), and one for each departure of the design's Reading section (accepted, refused and read differently, the DOCTYPE with and without an internal subset), named `c-<site>` and `std-<case>`.
- [ ] **Step 2: Write the probe** `xmlchan_read_probe.c`, taking the cases file as its argument (`probes.sh args:`): for each case, an XmlChan with the case's Skip and XmlFormat reads until it gets no Object or fails, printing `read <Class>` and the Object's dump through a default Channel for each Object, then C's messages (stderr merged) and `status <name>`, or `read none`.
  Run it at `bd21b6d2` and commit the output.
- [ ] **Step 3: Write the failing tests**: `XmlTokenizerErrorsTest.eachCRefusalHasCsStatusAndText` (for each `c-` case, the tokenizer fed the case's text, with the enclosing tag the probe's message quotes, fails with the status and the first message of `ProbeOutput.errorCase`); `XmlTokenizerTest` with the standard's grammar, one test per `std-` case giving the tokens the standard requires (for example `aGreaterThanInAnAttributeValueIsAccepted`, `whiteSpaceAroundEqualsIsAccepted`, `anEndTagMayEndInWhiteSpace`, `aNonAsciiNameIsAccepted`, `attributesWithoutWhiteSpaceBetweenAreRefused`, `aSlashInAnAttributeNameIsRefused`, `textBetweenEqualsAndTheQuoteIsRefused`, `aLessThanInAnAttributeValueIsRefused`, `aRepeatedAttributeIsRefused`, `aForbiddenCharacterIsRefused`, `anUnknownEntityOrABareAmpersandIsRefused`, `numericReferencesAreDecoded`, `lineEndsAreNormalised`, `attributeValueWhiteSpaceIsNormalisedButReferencesKept`, `aDoctypeWithoutInternalSubsetIsSkipped`, `aDoctypeWithAnInternalSubsetIsRefused`), and in each such test an assertion that the probe's output for the case shows C doing otherwise.
- [ ] **Step 4: Run** `mvn test -Dtest='XmlTokenizer*Test'`; expect a compile failure.
- [ ] **Step 5: Implement** `XmlInput`, `XmlToken` and `XmlTokenizer`: the productions of XML 1.0 for tags, attributes, references, comments, CDATA sections, PIs, the XML declaration and the DOCTYPE, each refusal C shares raised with C's status and text, built where the standard's grammar meets the fault (the design leaves that mapping to the builder), the five predefined entities and numeric character references decoded, attribute values normalised by §3.3.3, and the forbidden characters of §2.2 refused.
  Namespace checks belong to the reader (Task 5).
- [ ] **Step 6: Run** `mvn verify`; expect PASS.
- [ ] **Step 7: Commit** "Add XmlChan's tokenizer".

### Task 4: The C bug report on xml.c's conformance

**Files:**
- Create: `docs/c-library-bugs/xml_conformance.c`
- Modify: `docs/c-library-bugs.md`, `docs/c-library-bugs/README.md` (a row for the program)

**Interfaces:**
- Consumes: the `std-` cases of Task 3 and the writer's two departures (design, Writing).

- [ ] **Step 1: Write the reproducer** `xml_conformance.c`, standing alone so that it can be filed upstream as it is: each case runs through a C XmlChan, reading (the `std-` cases of Task 3) or writing (a Title holding a tab, a line feed and a carriage return, written to a memory sink and read back through an XmlChan whose source gives the lines the sink received; a Title holding U+0001), and prints the case, what C does, and what the standard requires with its section.
- [ ] **Step 2: Build and run it** against `<scratch>/c-bd21b6d2/build-ast` as `docs/c-library-bugs/README.md` describes; check each line of its output against the probe output of Task 3.
- [ ] **Step 3: Write the entry** in `docs/c-library-bugs.md`, "XmlChan reads and writes XML that breaks XML 1.0 and Namespaces in XML": one row per case with the section of the standard (such as XML 1.0 §3.1 `[40] STag`, `[42] ETag`, WFC Unique Att Spec and WFC No `<` in Attribute Values, §2.3 `[10] AttValue` and `[4] NameStartChar`, §2.2 `[2] Char`, §2.8, §2.11, §3.3.3, §4.1 WFC Entity Declared, §4.6, §2.1 `[1] document`, and Namespaces in XML 1.0 §5 NSC No Prefix Undeclaring and NSC Prefix Declared, each checked against the standard's text), C's function and line, the reproducer's output, and the fix; the README table gains `xml_conformance` with no arguments.
- [ ] **Step 4: Run** `prek run --files docs/c-library-bugs.md docs/c-library-bugs/README.md docs/c-library-bugs/xml_conformance.c`; expect PASS.
- [ ] **Step 5: Commit** "Report xml.c's departures from the XML standard".

### Task 5: The element reader

**Files:**
- Create: `src/main/java/uk/ac/starlink/ast/XmlElement.java`, `XmlReadContext.java`, `XmlReader.java`
- Test: `src/test/java/uk/ac/starlink/ast/XmlReaderTest.java`

**Interfaces:**
- Consumes: Task 3's `XmlInput`, `XmlToken`, `XmlTokenizer`.
- Produces: `final class XmlElement` with `name`, `prefix` (or null), `namespace` (or null), `List<String[]> declarations` (prefix or null, URI), `List<String[]> attrs`, and `List<Item> items`, where `XmlElement.Item` has `enum Kind { ELEMENT, TEXT, CDATA, COMMENT, PI }`, an `XmlElement element` and a `String text` (Rust `tree::XmlElement`, `XmlItem`).
- Produces: `final class XmlReadContext` (Rust `tree::ReadContext`: the `XmlInput`, the open elements with their declarations and attributes, the document flags `rootKept`, `prolog`, `doctype`, `epilogue`) with `void discardDocument()` and `XmlReadContext fresh()`, an empty context for a copy or a load.
- Produces: `interface XmlReader.Usable { boolean test(String name, String namespace); }` and `static XmlElement XmlReader.readUsableElement(XmlReadContext ctx, XmlInput.LineSource src, boolean skip, Usable usable) throws IOException` (Rust `tree::read_usable_element`), null when the source holds no further element; `static final int MAX_XML_NESTING = NativeStream.MAX_NATIVE_NESTING + 1`.

- [ ] **Step 1: Write the failing tests**: the 24 tests of Rust `tree.rs` (`markup_inside_an_open_wrapper_with_skip_cleared_is_badin` to `a_clone_of_the_context_is_empty`), with messages from the probe of Task 3 where C reports the error, and the standard's behaviour where the Rust test asserts quick-xml's (`markup_errors_quote_the_markup_as_written`, `malformed_markup_is_xmlwf`, `text_split_at_references_is_one_decoded_item`) or Rust's departure from the standard (`a_prefix_bound_to_a_blank_uri_is_a_namespace` and `an_unbound_prefix_keeps_no_namespace` become `aPrefixBoundToABlankUriIsRefused` and `anUnboundPrefixIsRefused`, with C's and Rust's behaviour noted for Task 10).
- [ ] **Step 2: Run** `mvn test -Dtest=XmlReaderTest`; expect a compile failure.
- [ ] **Step 3: Implement** the port of `tree.rs`, its C citations kept as `// C:` comments: the document rules for several top-level elements (`Multiple root elements encountered.` at `xml.c:7022`), Skip, wanted elements, the search inside unwanted ones, namespace scopes (an unbound prefix and an empty prefixed URI refused, with `AST__XMLNM` and a message in `CheckPrefName`'s style), the errors on well-formed XML, and the nesting limit.
- [ ] **Step 4: Run** `mvn verify`; expect PASS.
- [ ] **Step 5: Commit** "Add XmlChan's element reader".

### Task 6: XmlChan.read and the corpus read rows

**Files:**
- Create: `src/main/java/uk/ac/starlink/ast/XmlObjectReader.java`
- Modify: `src/main/java/uk/ac/starlink/ast/XmlChan.java` (`read()`, the read context, `deepCopy` and the loader starting it fresh)
- Create: `src/test/resources/deferred/xml-corpus.txt` (`stcschan | needs StcsChan`, in the form `Deferred` checks)
- Modify: `src/test/resources/deferred/rust-tests.txt`
- Test: `src/test/java/uk/ac/starlink/ast/XmlChanReadTest.java`, `XmlChanCorpusTest.java`, `XmlChanReadErrorsTest.java`, the nesting test class that translates `test_nesting_limits.rs`

**Interfaces:**
- Consumes: Task 5's reader, Task 1's `NativeStream.hasLoader`, `ObjectRegistry.load`, `NativeStream.reportObject` as `Channel.load` uses it.
- Produces: `static NativeNode XmlObjectReader.nodeFromElement(XmlElement elem, boolean[] sawQuoted)` and `static void XmlObjectReader.reportLeftovers(XmlElement elem, NativeNode node)` (Rust `read.rs`); `public AstObject XmlChan.read() throws IOException`, which clears the warnings, resets the format default to NATIVE, reads the first usable element (Rust `XmlChan::read_object`: no namespace or `AST__XMLNS`, and `hasLoader`; an IVOA namespace sets the default to IVOA and is never usable), refuses IVOA with C's `AST__INTER` message, makes the Object with the Channel's IntraMap registry entered, reports leftovers, discards the document and restores the format default if anything fails, and calls `unChannelize` as `Channel.read` does.
- Produces (test support): `static String XmlChanCorpusTest.errorText(AstException e)`, the status name (`AstException.statusName`), a newline, the first line of `getMsgText()`, a newline, as the corpus's `.error` files hold them.

- [ ] **Step 1: Write the failing tests**:
  - `XmlChanCorpusTest`: Rust's `every_row_has_its_files_and_every_file_its_row`, `every_xml_file_reads_back_to_its_native_dump` (each of the 15 object rows times 8 settings read by a default XmlChan, dumped by a default Channel, equal to `<name>.native`; `stcschan` deferred), `every_rejected_document_fails_as_c_fails` (18 rows, each with the row's Skip and XmlFormat, `errorText` equal to the `.error` file, none relaxed), `every_wrapped_document_reads_in_turn` (2 rows), and the deferred check that `stcschan` still fails.
  - `XmlChanReadErrorsTest.everyProbeCaseReadsAsCOrAsTheStandardSays`: each `c-` case of `xmlchan_read_probe.json` read through an XmlChan gives the probe's status and its whole ordered list of messages (`HardeningOracleTest.messages(e)` against `ProbeOutput.errorCase`), and each `std-` case the result the Task 3 test of the same name requires.
  - `XmlChanReadTest`: the tests of Rust `test_xmlchan.rs` that read without writing: `an_illegal_format_name_read_through_an_xmlchan_names_it`, `the_c_one_line_frameset_reads_to_the_frameset`, `the_second_object_starts_mid_line`, `a_clone_starts_on_a_fresh_line_outside_the_wrapper`, `skip_one_passes_a_foreign_first_element`, `format_default_follows_the_document`, `a_failed_read_restores_the_format_default`, `attribute_names_match_case_insensitively`, `a_default_attribute_is_never_decoded`, `a_quoted_number_still_reads_as_a_number`, `the_five_escapes_decode`, `a_top_level_axis_is_refused_as_the_native_reader_refuses_it` and `from_file_reads_a_corpus_document` (with `setSourceFile`; any of these found to call `write` moves to Task 7); the two XML tests of Rust `test_nesting_limits.rs`, and Review Focus 1 and 2 (`aSplitReferenceAndTagJoin`, `aCrlfSourceFileReadsAsTheLfFile`, `aReadAfterAFailedReadStartsANewDocument`).
  - Rust's `relaxed_messages_still_differ` and `relaxed_cases_still_differ` go in `rust-tests.txt` as `Rust-only API (quick-xml relaxations)`.
- [ ] **Step 2: Run** `mvn test -Dtest='XmlChan*Test'`; expect FAIL (a read of XML is read as Native text).
- [ ] **Step 3: Implement** `XmlObjectReader` from `read.rs` (`_attribute` with `name`, `value`, `quoted`, `default`; `_isa` with `class`; any other element a nested Object by its `label`; `<bad>` as AST__BAD; an `_attribute` without `value` refused wherever it is; the first leftover the first in the text; C's `Remove` messages at `xmlchan.c:8900`, nested Objects first) and `XmlChan.read()`; a top-level Axis, SkyAxis or PointSet is read as C reads it, C having a loader for each (`loader.c:131,164,172`), where Rust refuses it with AST__LDERR (`test_xmlchan.rs:454`).
- [ ] **Step 4: Run** `mvn verify`; expect PASS.
- [ ] **Step 5: Commit** "Read Objects through XmlChan".

### Task 7: XmlChan.write, OutputText and testxmlchan.c

**Files:**
- Create: `src/main/java/uk/ac/starlink/ast/XmlWriter.java`
- Modify: `src/main/java/uk/ac/starlink/ast/XmlChan.java` (`write`)
- Test: `src/test/java/uk/ac/starlink/ast/XmlWriterTest.java`, `XmlChanWriteTest.java`, `XmlChanCTest.java`, `XmlChanCorpusTest.java`

**Interfaces:**
- Consumes: Task 1's `NativeWriter.use`, `writesIsA`, `Channel.writeLine`, `flushSinkFile`; Task 2's `format()` and defaults.
- Produces: `static String XmlWriter.render(NativeNode node, ChannelOptions options, boolean quoted, String prefix)` (Rust `write::render`), and `interface XmlWriter.LineSink { void put(String line) throws IOException; }` with `static void XmlWriter.outputText(String line, int mxlen, LineSink sink) throws IOException` (Rust `write::output_text`, C's `OutputText` at `xmlchan.c:6031` after `f5a2a1cb`, lengths in UTF-8 bytes, never cutting inside a character or a surrogate pair).
- Produces: `public int XmlChan.write(AstObject obj) throws IOException`: `channelize`, clear the warnings, render the whole text first, then pass each line through `outputText` to `writeLine`, flush, `unChannelize`, return 1.

- [ ] **Step 1: Write the failing tests**:
  - `XmlWriterTest`: Rust `write.rs`'s `no_limit_passes_the_text_whole`, `a_cut_falls_after_a_closing_quote_or_before_a_space`, `a_short_limit_terminates_and_keeps_every_byte`, `a_cut_inside_a_character_falls_after_it`.
  - `XmlChanWriteTest`: the tests of Rust `test_xmlchan.rs` that write: `an_intramap_reads_back_through_an_xmlchan`, `a_default_iterinv_stays_unset_on_reading_a_full_dump`, `bad_is_escaped_in_the_xml_and_reads_as_bad_value`, `write_returns_one`, `the_default_write_is_one_line_with_the_namespace`, `a_title_with_spaces_survives_xml_length_splitting`, `a_short_xml_length_terminates_and_rejoins`, `a_run_with_no_space_or_quote_breaks_after_the_last_gt`, `a_quote_open_at_a_break_carries_to_the_next_piece`, `xml_prefix_names_every_element`, `the_five_special_characters_are_escaped` and `native_and_quoted_xml_round_trip_through_a_channel` (`xml_length_sixty_splits_the_deep_cmpmap_and_reads_back` is `XmlChanCTest.testxmllength`); `aWriteInTheIvoaFormatIsNative`; `aPrefixThatIsNotANameIsXmlnm` (C's `AST__XMLNM` text from a probe case added to `xmlchan_attrib_probe.c`, rerun and recommitted), `tabLineFeedAndCarriageReturnInAValueAreWrittenAsReferences`, and Review Focus 3 and 4 (`xmlLengthCountsUtf8BytesAndNeverCutsACharacter`, `specialCharactersReadBackExactly`, `aForbiddenCharacterFailsTheWriteBeforeAnyLine`).
  - `XmlChanCTest`: `testxmlchan.c` at `bd21b6d2`, each check cited by line: `testxmlchan`, the FrameSet of a Frame titled "A new title" and a SkyFrame joined by a 2-D UnitMap, written in NATIVE and QUOTED, read back and dumped equal to the Channel dump; and `testxmllength`.
  - `XmlChanCorpusTest`: Rust's `every_object_writes_as_its_xml_files` (each object row in each of the 8 settings of the corpus README, written from the Object read from `<name>.native`, byte for byte, numeric tokens within 4 ULP, `RefCnt` and `Nobj` dropped from `full1` files), `full1_files_hold_the_live_counts_the_comparison_drops`, `every_written_xml_reads_back_to_the_object`.
- [ ] **Step 2: Run** `mvn test -Dtest='XmlWriterTest,XmlChanWriteTest,XmlChanCTest,XmlChanCorpusTest'`; expect a compile failure.
- [ ] **Step 3: Implement** `XmlWriter` from `write.rs`: element and attribute order as `WriteBegin`, `WriteIsA`, `WriteObject` and the `Write<type>` functions of `xmlchan.c` write them (the top-level element declaring `AST__XMLNS` as `xmlns` or `xmlns:<prefix>`; a nested Object with `label`, `default="true"` when unset and `desc` with Comment; the class comment as an XML comment; `_attribute` with `name`, `quoted="true"` for a string in QUOTED, `value`, `desc`, `default="true"`; no items for an unset Object), doubles by `NativeWriter.formatDoubleG(v, 17)`, AST__BAD as `<bad>`, C's five escapes everywhere and `&#9;`, `&#10;`, `&#13;` in attribute values, `AST__XMLWF` naming the item for a forbidden character, `AST__XMLNM` for a prefix that is not an XML name, one line at Indent 0 and three spaces a level otherwise.
- [ ] **Step 4: Run** `mvn verify`; expect PASS.
- [ ] **Step 5: Commit** "Write Objects through XmlChan".

### Task 8: The XmlChan round trip of every native fixture

**Files:**
- Create: `src/test/java/uk/ac/starlink/ast/XmlRoundTripCorpusTest.java`

**Interfaces:**
- Consumes: `SerialisationCorpusTest.simplifyFixtures()`, `framesetFixtures()`, `serialisationFixtures()`, `stripLeadingComments`, and its deferred list `serialisation`; `FixtureIntraTransformers` for the IntraMap fixtures.

- [ ] **Step 1: Write the tests** `xmlRoundTripSimplifyFixtures`, `xmlRoundTripFramesetFixtures` and `xmlRoundTripSerialisationFixtures` (Rust `xml_round_trip_*`): each fixture not deferred in `serialisation.txt` is read through a Channel, written through an XmlChan in each of Rust's seven settings (default; `XmlFormat=QUOTED`; Indent 1 with Comment 1; `XmlPrefix=ast`; Full 1; Full -1; XmlLength 60), read back through a default XmlChan with the fixtures' IntraMap functions registered, and dumped through a Channel equal to the fixture after its leading comments, numeric tokens within 4 ULP; the fixture counts asserted as `SerialisationCorpusTest` asserts them.
- [ ] **Step 2: Run** `mvn test -Dtest=XmlRoundTripCorpusTest`; expect PASS, or a failure to diagnose against the C and Rust source, never to list.
- [ ] **Step 3: Commit** "Round-trip every native fixture through XmlChan".

### Task 9: XAstReader, XAstWriter, AstPackage and jniast's tests

**Files:**
- Create: `src/main/java/uk/ac/starlink/ast/AstPackage.java`, `src/main/java/uk/ac/starlink/ast/xml/XAstReader.java`, `src/main/java/uk/ac/starlink/ast/xml/XAstWriter.java`, `src/main/java/uk/ac/starlink/ast/xml/package-info.java`
- Modify: `src/test/java/uk/ac/starlink/ast/JniastApiTest.java` (`AstPackage`, `xml.XAstReader`, `xml.XAstWriter` in `IN_SCOPE`), `IntraMapTest.java` (the XmlChan part of `testMapping`)
- Test: `src/test/java/uk/ac/starlink/ast/XmlChanJniastTest.java`, `src/test/java/uk/ac/starlink/ast/xml/XAstTest.java`, `src/test/java/uk/ac/starlink/ast/AstPackageTest.java`

**Interfaces:**
- Consumes: XmlChan's public API only.
- Produces: `public final class AstPackage` with a private constructor and `public static boolean isAvailable()` returning true; `XAstReader()` with `AstObject makeAst(Element el) throws IOException` and `AstObject makeAst(Source xsrc) throws IOException`; `XAstWriter()` with `XmlChan getXmlChan()`, `Source makeSource(AstObject obj)` and `Element makeElement(AstObject obj)`, each with jniast's signature and declared exceptions.

- [ ] **Step 1: Write the failing tests**:
  - `XmlChanJniastTest`: jniast `XmlChanTest`'s `testEncoding` (a Frame whose ID is `XAstTest`'s `confusingID`, CDATA markup included), `testConstants`, `testNamespace` (with a JDK `DocumentBuilder`, namespace-aware, in place of `SourceReader`), and `AstTest.testXmlChan` (`exerciseChannel` on a memory XmlChan), with a `MemoryXmlChan` test helper as jniast's.
  - `XAstTest`: jniast's five tests with JDK DOM and transformer code in place of `DOMUtils` and `SourceReader`; `aDoctypeNeverFetchesItsDtd` (a Source whose DOCTYPE names a `file:` DTD that does not exist reads); `anUnparsableSourceIsAnIOException`; `aSourceThatIsNotAnElementOrDocumentIsIllegal`; and Review Focus 5 (`anElementWithAnInheritedPrefixReads`, `aNestedDefaultNamespaceElementReads`).
  - `IntraMapTest`: the XmlChan part of jniast `AstTest.testMapping` (`AstTest.java:618-623`), and the class Javadoc no longer saying it is left out.
  - `AstPackageTest.isAvailable`.
- [ ] **Step 2: Run** `mvn test -Dtest='XmlChanJniastTest,XAstTest,AstPackageTest,IntraMapTest,JniastApiTest'`; expect a compile failure.
- [ ] **Step 3: Implement** the three classes as the design's "The XML helpers" section says: `makeSource` removes the first ` xmlns="http://www.starlink.ac.uk/ast/xml/"`; `makeAst` sets `xmlns` on a copy of the element before serialising it with the identity transformer; the JDK parser and transformer set never to load external DTDs or entities (`XMLConstants.ACCESS_EXTERNAL_DTD` and `ACCESS_EXTERNAL_SCHEMA` empty, `http://apache.org/xml/features/nonvalidating/load-external-dtd` false); an unparsable Source an `IOException` with the cause, a Source neither Element nor Document an `IllegalArgumentException`, a failure to parse `makeElement`'s own text an `AstException` with `AST__INTER`.
- [ ] **Step 4: Run** `mvn verify`; expect PASS, with `JniastApiTest.presentClassesAreExactlyThoseInScope` holding every jniast class.
- [ ] **Step 5: Commit** "Add XAstReader, XAstWriter and AstPackage".

### Task 10: The discrepancies, the C bug report's last cases and the phase report

**Files:**
- Modify: `docs/rust-c-differences.md` (an XmlChan section), `docs/c-library-bugs.md` and `docs/c-library-bugs/xml_conformance.c` (cases found in Tasks 5 to 9)
- Create: `docs/reports/2026-12-10-phase14-report.md`

- [ ] **Step 1: Write the XmlChan section** of `docs/rust-c-differences.md`: one entry per Java–Rust discrepancy, each saying what C, Rust and Java do, the standard's rule that decides, and the Java test that pins it; at least the unbound prefix, the empty prefixed URI, attribute-value white space, the writer's tab, line feed and carriage return, the forbidden characters, the XmlPrefix check, a CDATA section outside every element at Skip 1, a DOCTYPE with an internal subset, the carriage return Rust keeps, the messages for badly formed XML where Rust gives quick-xml's, each place where quick-xml's grammar and the standard's differ, and those noted by the earlier tasks; plus the C quirks the port mirrors (the per-thread `GetNextChar` line, the read context reset on copy), and the six Rust departures from C that Java follows, by reference to Rust's entries.
  Rust's behaviour is taken from its code and tests, or from running it, with the file and line or the command.
- [ ] **Step 2: Bring the C bug report up to date** with any case found in Tasks 5 to 9, rerunning the reproducer and replacing its recorded output.
- [ ] **Step 3: Write the phase report** in the form of `docs/reports/2026-12-09-phase13-report.md`: what was ported, the account of both pin ranges (each commit of C `8f08a9bd..bd21b6d2` and Rust `dc75e748..f3d1870c` with its outcome: ported, not applicable with the reason, or recorded), the test counts, the deferred entries added, the list of discrepancies for the Rust port, and what the STC-X phase will need.
- [ ] **Step 4: Run** `prek run --all-files` and `mvn verify`; then `mvn test -Djvm=/opt/homebrew/opt/openjdk@27/bin/java` for the newest installed JDK; expect PASS.
- [ ] **Step 5: Commit** "Report phase 14".
