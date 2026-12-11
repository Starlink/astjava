package uk.ac.starlink.ast.xml;

import java.io.IOException;
import java.io.StringWriter;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Source;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerException;
import javax.xml.transform.dom.DOMResult;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.sax.SAXSource;
import javax.xml.transform.stream.StreamResult;
import javax.xml.transform.stream.StreamSource;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import uk.ac.starlink.ast.AstException;
import uk.ac.starlink.ast.AstObject;
import uk.ac.starlink.ast.XmlChan;

/**
 * Reads an Object from XML given through the JAXP and DOM interfaces: a DOM {@link Element}, or a
 * {@link Source} of any kind, such as one {@link XAstWriter} makes. The element is written out as
 * text and read by an {@link uk.ac.starlink.ast.XmlChan}.
 */
public class XAstReader {

    /** Creates a reader. */
    public XAstReader() {}

    /**
     * Reads the Object that a DOM element describes, as {@link #makeAst(Source)} reads it from a
     * DOMSource holding the element.
     *
     * @param el the element describing the Object, in the AST namespace or in none
     * @return the Object read from {@code el}
     * @throws IOException if {@code el} cannot be written out as XML text
     * @throws AstException if an XmlChan cannot read an Object from {@code el}
     */
    public AstObject makeAst(Element el) throws IOException {
        return makeAst(new DOMSource(el));
    }

    /**
     * Reads the Object that the element of an XML Source describes. The element of the Source, or the
     * document element of a Document, is copied, and the copy is put in the AST namespace, as {@link
     * XAstWriter} takes it out. The JDK's parser accepts a DOCTYPE but never fetches an external DTD
     * or entity.
     *
     * @param xsrc the Source holding the element that describes the Object
     * @return the Object read from the element of {@code xsrc}
     * @throws IOException if {@code xsrc} cannot be parsed, with the parser's exception as its cause
     * @throws IllegalArgumentException if {@code xsrc} is a DOMSource whose node is neither an Element
     *     nor a Document
     * @throws AstException if an XmlChan cannot read an Object from the element
     */
    public AstObject makeAst(Source xsrc) throws IOException {
        Element el = (Element) element(xsrc).cloneNode(true);
        el.setAttribute("xmlns", XmlChan.AST__XMLNS);
        String text = serialise(el);
        XmlChan xc = new XmlChan() {
            private boolean given;

            @Override
            protected String source() {
                if (given) {
                    return null;
                }
                given = true;
                return text;
            }
        };
        return xc.read();
    }

    /** The element a Source holds, parsing it if it is not a DOM. */
    private static Element element(Source xsrc) throws IOException {
        try {
            if (xsrc instanceof DOMSource) {
                return elementOf(((DOMSource) xsrc).getNode());
            } else if (xsrc instanceof StreamSource) {
                StreamSource ss = (StreamSource) xsrc;
                InputSource in = new InputSource(ss.getSystemId());
                in.setByteStream(ss.getInputStream());
                in.setCharacterStream(ss.getReader());
                return SecureXml.newDocumentBuilder().parse(in).getDocumentElement();
            } else {
                Source in = xsrc;
                if (xsrc instanceof SAXSource && ((SAXSource) xsrc).getXMLReader() == null) {
                    // The reader the transformer makes for a SAXSource without one writes each
                    // error to standard error before it is thrown.
                    in = new SAXSource(SecureXml.newXmlReader(), ((SAXSource) xsrc).getInputSource());
                }
                DOMResult result = new DOMResult();
                SecureXml.newTransformer().transform(in, result);
                return elementOf(result.getNode());
            }
        } catch (SAXException | TransformerException e) {
            throw new IOException("The XML cannot be parsed: " + e, e);
        }
    }

    private static Element elementOf(Node node) {
        if (node instanceof Element) {
            return (Element) node;
        } else if (node instanceof Document) {
            return ((Document) node).getDocumentElement();
        } else {
            throw new IllegalArgumentException("A DOMSource's node must be an Element or a Document, not " + node);
        }
    }

    private static String serialise(Element el) throws IOException {
        Transformer transformer = SecureXml.newTransformer();
        transformer.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "yes");
        StringWriter out = new StringWriter();
        try {
            transformer.transform(new DOMSource(el), new StreamResult(out));
        } catch (TransformerException e) {
            throw new IOException("The element cannot be written as XML: " + e, e);
        }
        return out.toString();
    }
}
