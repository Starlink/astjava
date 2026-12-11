package uk.ac.starlink.ast.xml;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import javax.xml.transform.Source;
import javax.xml.transform.stream.StreamSource;
import org.w3c.dom.Element;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import uk.ac.starlink.ast.AstException;
import uk.ac.starlink.ast.AstObject;
import uk.ac.starlink.ast.XmlChan;

/**
 * Writes an Object as XML for the JAXP and DOM interfaces: as a {@link Source} to parse or
 * transform, or as a DOM {@link Element}. An {@link uk.ac.starlink.ast.XmlChan} of the writer's
 * own writes the text.
 */
public class XAstWriter {

    /** The namespace declaration the writer leaves out of the XML it makes. */
    private static final String NAMESPACE_DECLARATION = " xmlns=\"" + XmlChan.AST__XMLNS + "\"";

    private final BufferXmlChan xmlChan = new BufferXmlChan();

    /** Creates a writer with an XmlChan of its own, with its default attributes. */
    public XAstWriter() {}

    /**
     * Gets the XmlChan that writes the text, whose attributes, such as XmlFormat, XmlPrefix or
     * Indent, set how the writer lays out the Objects it is given.
     *
     * @return the writer's XmlChan, the same each time
     */
    public XmlChan getXmlChan() {
        return xmlChan;
    }

    /**
     * Writes an Object as a DOM element, parsed from the text {@link #makeSource} gives, so that it
     * is in no namespace unless the XmlChan's XmlPrefix is set.
     *
     * @param obj the Object to write
     * @return the element describing {@code obj}, in a document of its own
     * @throws AstException if the XmlChan cannot write {@code obj}, or, with status {@code AST__INTER},
     *     if it writes other than one Object or the text it wrote cannot be parsed
     */
    public Element makeElement(AstObject obj) {
        String content = makeContent(obj);
        try {
            return SecureXml.newDocumentBuilder()
                    .parse(new InputSource(new StringReader(content)))
                    .getDocumentElement();
        } catch (SAXException | IOException e) {
            throw SecureXml.internal("XmlChan wrote XML that cannot be parsed: " + e, e);
        }
    }

    /**
     * Writes an Object as XML text, held in a Source. The first namespace declaration of the AST
     * namespace, {@code xmlns="http://www.starlink.ac.uk/ast/xml/"}, is removed from the text, as
     * {@link XAstReader} puts it back.
     *
     * @param obj the Object to write
     * @return a StreamSource over the UTF-8 bytes of the text describing {@code obj}
     * @throws AstException if the XmlChan cannot write {@code obj}, or, with status {@code AST__INTER},
     *     if it writes other than one Object
     */
    public Source makeSource(AstObject obj) {
        String content = makeContent(obj);
        return new StreamSource(new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8)));
    }

    /** The XML of an Object as UTF-8 text, without the AST namespace declaration. */
    private String makeContent(AstObject obj) {
        xmlChan.discard();
        int written;
        try {
            written = xmlChan.write(obj);
        } catch (IOException e) {
            throw SecureXml.internal("A memory buffer failed to write: " + e, e);
        }
        if (written != 1) {
            throw new AstException(
                    "XAstWriter: The XmlChan wrote " + written + " Objects, not 1 (AST internal programming error).",
                    AstException.AST__INTER);
        }
        String content = xmlChan.content();
        xmlChan.discard();
        return content.replaceFirst(Pattern.quote(NAMESPACE_DECLARATION), "");
    }

    /** The writer's XmlChan, whose sink holds each line it writes until the writer takes the text. */
    private static final class BufferXmlChan extends XmlChan {

        private final List<String> lines = new ArrayList<>();

        /** All the text written and not yet discarded. */
        String content() {
            return String.join("", lines);
        }

        /** Removes the text held. */
        void discard() {
            lines.clear();
        }

        @Override
        protected void sink(String line) {
            lines.add(line);
        }

        @Override
        protected String source() {
            return lines.isEmpty() ? null : lines.remove(0);
        }
    }
}
