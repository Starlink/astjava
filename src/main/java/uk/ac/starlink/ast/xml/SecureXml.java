package uk.ac.starlink.ast.xml;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParser;
import javax.xml.parsers.SAXParserFactory;
import javax.xml.transform.ErrorListener;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerConfigurationException;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import org.xml.sax.ErrorHandler;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;
import org.xml.sax.XMLReader;
import uk.ac.starlink.ast.AstException;

/**
 * The JDK's XML parser and transformer, set never to load an external DTD, entity or stylesheet,
 * so that a document read through {@link XAstReader} cannot make the process fetch anything.
 */
final class SecureXml {

    private SecureXml() {}

    /** An AstException with status {@code AST__INTER} and the given cause. */
    static AstException internal(String message, Throwable cause) {
        AstException e = new AstException(message, AstException.AST__INTER);
        e.initCause(cause);
        return e;
    }

    /**
     * Returns a namespace-aware DOM parser that accepts a DOCTYPE and never fetches its DTD. An error
     * ends the parse with its exception, and a warning is ignored; neither is written to standard
     * error, as the parser's default handler writes them.
     */
    static DocumentBuilder newDocumentBuilder() {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            DocumentBuilder builder = factory.newDocumentBuilder();
            builder.setErrorHandler(THROWING);
            return builder;
        } catch (ParserConfigurationException | IllegalArgumentException e) {
            throw internal("The JDK's XML parser cannot be made secure: " + e, e);
        }
    }

    /**
     * Returns a namespace-aware SAX reader that accepts a DOCTYPE and never fetches its DTD, and
     * handles errors and warnings as the parser {@link #newDocumentBuilder} returns does.
     */
    static XMLReader newXmlReader() {
        try {
            SAXParserFactory factory = SAXParserFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
            SAXParser parser = factory.newSAXParser();
            parser.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            parser.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            XMLReader reader = parser.getXMLReader();
            reader.setErrorHandler(THROWING);
            return reader;
        } catch (ParserConfigurationException | SAXException e) {
            throw internal("The JDK's SAX parser cannot be made secure: " + e, e);
        }
    }

    /** An ErrorHandler that throws each error and ignores each warning. */
    private static final ErrorHandler THROWING = new ErrorHandler() {
        @Override
        public void warning(SAXParseException e) {}

        @Override
        public void error(SAXParseException e) throws SAXParseException {
            throw e;
        }

        @Override
        public void fatalError(SAXParseException e) throws SAXParseException {
            throw e;
        }
    };

    /**
     * Returns an identity transformer that never fetches an external DTD or stylesheet. A failed
     * transform ends with its exception, and a warning is ignored; neither is written to standard
     * error, as the default listener of Java 8's transformer, the transformer itself, writes them.
     */
    static Transformer newTransformer() {
        try {
            TransformerFactory factory = TransformerFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_STYLESHEET, "");
            factory.setErrorListener(THROWING_LISTENER);
            Transformer transformer = factory.newTransformer();
            transformer.setErrorListener(THROWING_LISTENER);
            return transformer;
        } catch (TransformerConfigurationException | IllegalArgumentException e) {
            throw internal("The JDK's XML transformer cannot be made secure: " + e, e);
        }
    }

    /** An ErrorListener that throws each error and ignores each warning. */
    private static final ErrorListener THROWING_LISTENER = new ErrorListener() {
        @Override
        public void warning(TransformerException e) {}

        @Override
        public void error(TransformerException e) throws TransformerException {
            throw e;
        }

        @Override
        public void fatalError(TransformerException e) throws TransformerException {
            throw e;
        }
    };
}
