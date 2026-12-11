package uk.ac.starlink.ast;

import java.util.ArrayList;
import java.util.List;

/**
 * The description of an Object made from its XML element, and the check, once the Object is
 * loaded, that the element held nothing the loaders did not use (Rust {@code
 * channel/xmlchan/read.rs}).
 *
 * <p>An {@code _attribute} element becomes a value, an {@code _isa} element a class boundary and
 * any other element a nested Object, the item its {@code label} names; an element with {@code
 * default="true"} is a value or Object that the loaders never use. Comments are dropped; character
 * data, CDATA sections and processing instructions make no item, and are reported by {@link
 * #reportLeftovers}.
 */
// C: xmlchan.c. The loaders read an XmlChan's element through ReadClassData (:7138), FindAttribute
// (:4045), FindObject (:4456) and the Read<Type> functions (:7236-7781); each item a loader reads is
// taken out of the element with Remove (:8900), which reports what is left in it. Here the whole
// element is converted first, with the checks C makes when a nested Object is read left until a
// loader asks for it, the loaders read the description as they read a Native one, and then what no
// loader read is reported, nested Objects first and otherwise in document order; C reports in the
// order the loaders read, which differs only when a description has leftovers in more than one
// place.
final class XmlObjectReader {

    /** The name of an element holding a value. */
    // C: xmlchan.c ATTR.
    private static final String ATTR = "_attribute";

    /** The name of an element marking a class boundary. */
    // C: xmlchan.c ISA.
    private static final String ISA = "_isa";

    /** The start of each error message. */
    private static final String READ = "astRead(XmlChan): ";

    /** The class of Channel that loader errors name. */
    private static final String CHANNEL_CLASS = "XmlChan";

    private XmlObjectReader() {}

    /** An AST__BADIN error of an XmlChan read. */
    private static AstException badin(String message) {
        return Ast.err(AstException.AST__BADIN, READ + message);
    }

    /**
     * The value of the attribute {@code name} of {@code elem}, matched on the local part of each
     * attribute's name, case-sensitively, or null if it has none.
     */
    // C: xml.c FindAttribute (:3818), given a name without a prefix, compares the local name with
    // strcmp and accepts any prefix.
    private static String attribute(XmlElement elem, String name) {
        for (String[] a : elem.attrs) {
            String qname = a[0];
            if (qname.substring(qname.lastIndexOf(':') + 1).equals(name)) {
                return a[1];
            }
        }
        return null;
    }

    /** Whether {@code elem} stands for a value or Object left at its default. */
    // C: xmlchan.c tests DEFAULT against TRUE with strcmp (:4128-4129, :8968-8971).
    private static boolean isDefault(XmlElement elem) {
        return "true".equals(attribute(elem, "default"));
    }

    /**
     * The opening tag of {@code elem}, as an error message quotes it: {@code <name .../>} when it
     * has no content and {@code <name ...>} otherwise.
     */
    // C: xmlchan.c GetTag (:5040) with opening set, through xml.c FormatTag (:4164).
    static String tagText(XmlElement elem) {
        return elem.tag(elem.items.isEmpty());
    }

    /**
     * Whether {@code uri} is the namespace of an IVOA (STC-X) element: one that holds {@code STC},
     * {@code stc}, {@code IVOA} or {@code ivoa}.
     */
    // C: xmlchan.c FindIVOAClass (:4314-4325).
    static boolean isIvoaNamespace(String uri) {
        return uri.contains("STC") || uri.contains("stc") || uri.contains("IVOA") || uri.contains("ivoa");
    }

    /**
     * The description of the Object {@code elem} holds, its class the element's name.
     *
     * <p>A value is held as the Native reader holds one: its text, which the loaders read as C's
     * {@code Read<Type>} functions read the attribute's value, and the number or string the text
     * reads as. A string is the text as it is, as C's {@code ReadString} gives it, where the Native
     * reader would trim it and remove quotes; a value marked {@code quoted} is a string whatever it
     * holds. A loader looks for a value among the {@code _attribute} elements and for an Object
     * among the others ({@link NativeNode#valuesApartFromObjects}).
     *
     * <p>The {@code _isa} elements of {@code elem} are checked first, as C's {@code ReadClassData}
     * checks them when the first loader starts, before any value is read; those of a nested Object
     * are checked, after the check that C has a loader for its class, only when a loader asks for
     * it ({@link NativeNode#loadCheck}), so never in an element no loader reads nor in a default.
     *
     * @param elem the element
     * @param sawQuoted its first element is set when a value that is not a default carries a {@code
     *     quoted} attribute
     * @return the description
     * @throws AstException with status AST__BADIN for an {@code _isa} element of {@code elem}
     *     without a {@code class}, or an {@code _attribute} element without a {@code value}
     *     anywhere in it
     */
    static NativeNode nodeFromElement(XmlElement elem, boolean[] sawQuoted) {
        checkIsA(elem);
        return convert(elem, sawQuoted);
    }

    /**
     * Refuses the first {@code _isa} element of {@code elem} without a {@code class} attribute.
     *
     * @throws AstException with status AST__BADIN if there is one
     */
    // C: xmlchan.c ReadClassData (:7211-7224), through FindNextIsA (:4436-4444), which checks each
    // _isa element in turn.
    private static void checkIsA(XmlElement elem) {
        for (XmlElement.Item it : elem.items) {
            if (it.kind == XmlElement.Item.Kind.ELEMENT
                    && ISA.equals(it.element.name)
                    && attribute(it.element, "class") == null) {
                throw badin("The tag " + tagText(it.element) + " does not include a \"class\" attribute.");
            }
        }
    }

    /**
     * The checks C makes of the element of a nested Object when a loader asks for it: that its
     * class has a loader, and its {@code _isa} elements.
     */
    // C: xmlchan.c ReadObject (:7654) calls MakeAstFromXml, whose astGetLoader (:5407, loader.c:202)
    // refuses a class it does not know, and then the loader's ReadClassData checks the _isa elements.
    private static void checkNested(XmlElement elem) {
        if (!NativeStream.hasLoader(elem.name)) {
            throw Ast.err(
                    AstException.AST__OCLUK,
                    "astGetLoader: Object of unknown class \"" + elem.name + "\" cannot be loaded.");
        }
        checkIsA(elem);
    }

    /** The description of the Object {@code elem} holds, as {@link #nodeFromElement} gives it, unchecked. */
    private static NativeNode convert(XmlElement elem, boolean[] sawQuoted) {
        NativeNode node = new NativeNode(elem.name);
        node.channelClass = CHANNEL_CLASS;
        node.valuesApartFromObjects = true;
        for (XmlElement.Item it : elem.items) {
            if (it.kind != XmlElement.Item.Kind.ELEMENT) {
                continue;
            }
            XmlElement child = it.element;
            boolean dflt = isDefault(child);
            if (ATTR.equals(child.name)) {
                String name = attribute(child, "name");
                if (name == null) {
                    name = "";
                }
                String value = attribute(child, "value");
                if (value == null) {
                    // C reports a missing value when a loader asks for the value (xmlchan.c:7342,
                    // :7451, :7561, :7769), naming it as the loader does, in lower case.
                    throw badin("No value for attribute \"" + CScan.toLower(name) + "\" within element \""
                            + tagText(child) + "\".");
                }
                boolean quoted = attribute(child, "quoted") != null;
                // C: ReadString (:7758-7762) notes the quoted attribute of a value it reads; it
                // never reads a default.
                if (quoted && !dflt) {
                    sawQuoted[0] = true;
                }
                NativeNode.Value parsed = NativeReader.parseScalarValue(value);
                if (quoted || parsed.kind == NativeNode.Kind.STRING) {
                    parsed = NativeNode.Value.ofString(value);
                }
                NativeNode.Item item = new NativeNode.Item(name, parsed, !dflt, attribute(child, "desc"), true);
                item.text = value;
                node.items.add(item);
            } else if (ISA.equals(child.name)) {
                // An _isa element without a class is refused before the description is loaded
                // (checkIsA), so no loader reads the marker it makes here.
                String cls = attribute(child, "class");
                node.writeIsA(cls == null ? "" : cls, attribute(child, "desc"));
            } else {
                String label = attribute(child, "label");
                NativeNode nested = convert(child, sawQuoted);
                nested.loadCheck = () -> checkNested(child);
                node.items.add(new NativeNode.Item(
                        label == null ? "" : label, NativeNode.Value.ofObject(nested), !dflt, null, true));
            }
        }
        return node;
    }

    /**
     * Reports the first thing in {@code elem} that no loader used, once the Object {@code node}
     * describes, made from {@code elem} by {@link #nodeFromElement}, is loaded.
     *
     * <p>The nested Objects and the values the loaders read, other than defaults, are checked
     * first, in order, each as an Object is; then the items of {@code elem} in order: an element
     * that is not a default or a class boundary and that no loader read, character data that is not
     * white space, a CDATA section and a processing instruction are each an error.
     *
     * @param elem the element
     * @param node its description, after the load
     * @throws AstException with status AST__BADIN for the first such item
     */
    // C: xmlchan.c Remove (:8900-9016), which ReadObject (:7658) runs on a nested Object's element as
    // soon as it has read it, the Read<Type> functions on each value element they read (:7337,
    // :7446, :7556, :7765), and Read (:7121) on the Object's own element after the load. C reads no
    // default, so the content of a default that a loader looks up is not checked.
    static void reportLeftovers(XmlElement elem, NativeNode node) {
        List<Boolean> read = new ArrayList<>();
        int next = 0;
        for (XmlElement.Item it : elem.items) {
            if (it.kind != XmlElement.Item.Kind.ELEMENT || next >= node.items.size()) {
                continue;
            }
            XmlElement child = it.element;
            NativeNode.Item item = node.items.get(next++);
            boolean wasRead = item.read.get();
            read.add(wasRead);
            if (!wasRead || !item.set) {
                continue;
            }
            if (item.value.kind == NativeNode.Kind.OBJECT) {
                reportLeftovers(child, item.value.object);
            } else {
                reportUnread(child, new ArrayList<>());
            }
        }
        reportUnread(elem, read);
    }

    /**
     * Reports the first item of {@code elem} that is not allowed to be left in it, {@code read}
     * saying, for each child element in order, whether a loader read it; a child element past its
     * end was not read.
     */
    // C: xmlchan.c Remove (:8966-9006).
    private static void reportUnread(XmlElement elem, List<Boolean> read) {
        String cls = elem.name;
        int next = 0;
        for (XmlElement.Item it : elem.items) {
            switch (it.kind) {
                case ELEMENT:
                    XmlElement child = it.element;
                    boolean wasRead = next < read.size() && read.get(next);
                    next++;
                    if (!wasRead && !isDefault(child) && !ISA.equals(child.name)) {
                        // C: xmlchan.c:8981.
                        throw badin("The following tag was not recognised as valid input within a " + cls + ": "
                                + tagText(child));
                    }
                    break;
                case TEXT:
                    if (!FitsCard.isBlank(it.text)) {
                        // C: xmlchan.c:8990.
                        throw badin("The following character data was not recognised as valid input within a " + cls
                                + ": " + it.text);
                    }
                    break;
                case CDATA:
                    // C: xmlchan.c:8996.
                    throw badin("The following CDATA section data was not recognised as valid input within a " + cls
                            + ": " + it.text);
                case PI:
                    // C: xmlchan.c:9002.
                    throw badin("The following processing instruction was not recognised as valid input within a " + cls
                            + ": <?" + it.text + "?>");
                case COMMENT:
                    break;
                default:
                    throw Ast.err(
                            AstException.AST__INTER,
                            "XmlObjectReader: unknown XML item kind " + it.kind + " (AST internal programming error).");
            }
        }
    }
}
