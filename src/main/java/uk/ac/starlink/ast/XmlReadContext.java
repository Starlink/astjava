package uk.ac.starlink.ast;

import java.util.ArrayList;
import java.util.List;

/**
 * Where an XmlChan's last read stopped (Rust {@code tree::ReadContext}): the rest of the source line
 * it was in, the elements still open, outermost first, and what the document read so far holds
 * outside its elements.
 *
 * <p>A read that returns no element, or fails, ends the document, leaving only the rest of the
 * line.
 */
// C: XmlChan readcontext, the XmlDocument xmlchan.c keeps between reads, and GetNextChar's static
// getnextchar_buf (xmlchan.c:4939); Copy sets readcontext to NULL and reset_source to 1
// (xmlchan.c:13524).
final class XmlReadContext {

    /** The text not yet read: the rest of the line being read, then the source's further lines. */
    final XmlInput input = new XmlInput();

    /**
     * The elements opened by earlier reads, or by this one while it searches them, and not yet
     * closed, outermost first; their content is not kept.
     */
    final List<XmlElement> open = new ArrayList<>();

    /**
     * Whether an element read from the document's top level is still in it although it is closed: a
     * wrapper from inside which an element was returned. An open top-level element is in it too, as
     * the first of {@link #open}; a top-level element that is returned, or that is closed with
     * nothing returned from inside it, is taken out.
     */
    // C: the root of the document; xmlchan.c Remove detaches a returned root (xml.c:2741), and
    // xml.c:7071 deletes an element searched without result.
    boolean rootKept;

    /** Whether the prologue holds anything: white space, a comment, a processing instruction or a declaration. */
    boolean prolog;

    /** Whether the prologue holds a document type declaration. */
    boolean doctype;

    /** Whether anything has been added after the root element. */
    boolean epilogue;

    /**
     * Ends the document being read: forgets the open elements and what the document holds outside
     * them, keeping the rest of the source line for the next read.
     */
    // C: xmlchan.c ReadXmlText (:7860) and Read (:7125) annul readcontext; GetNextChar's buffer
    // outlives it.
    void discardDocument() {
        open.clear();
        rootKept = false;
        prolog = false;
        doctype = false;
        epilogue = false;
    }

    /** An empty context, which reads a new line of the source first: the context of a copy or a load. */
    XmlReadContext fresh() {
        return new XmlReadContext();
    }

    /**
     * Records an item outside every element (white space, a comment or a processing instruction), in
     * the prologue or, with a root element in the document, the epilogue.
     */
    // C: xml.c AddContent (:280), with where 3 when there is a root (xml.c:6328, :6753, :6893).
    void addMiscItem() {
        if (rootKept) {
            epilogue = true;
        } else {
            prolog = true;
        }
    }
}
