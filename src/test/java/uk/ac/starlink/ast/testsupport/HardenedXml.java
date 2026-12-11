package uk.ac.starlink.ast.testsupport;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.StringReader;
import java.util.Arrays;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParser;
import javax.xml.parsers.SAXParserFactory;
import org.xml.sax.Attributes;
import org.xml.sax.ErrorHandler;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.SAXNotRecognizedException;
import org.xml.sax.SAXNotSupportedException;
import org.xml.sax.SAXParseException;
import org.xml.sax.XMLReader;
import org.xml.sax.ext.LexicalHandler;
import org.xml.sax.helpers.DefaultHandler;

/**
 * The JDK's XML parser hardened as {@code uk.ac.starlink.ast.xml.SecureXml} hardens it, for tests
 * outside that package, and what it reads from a text.
 */
public final class HardenedXml {

    private HardenedXml() {}

    /** An error handler that throws each error and fatal error. */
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
     * A namespace-aware DocumentBuilder that processes securely, loads no external DTD, reaches no
     * external DTD or schema, and throws each error.
     *
     * @throws IllegalStateException if the JDK's parser cannot be configured so
     */
    public static DocumentBuilder newDocumentBuilder() {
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
            throw new IllegalStateException("The JDK's XML parser cannot be made secure: " + e, e);
        }
    }

    /**
     * What the parser reads from the document whose bytes are {@code xml}, or null if it refuses
     * them: each element's namespace and local name, its attributes, namespace declarations among
     * them, by name, each with its value, and its content but comments and text that is all white
     * space. Text is taken as a DOM parser gives it: a run of characters between two pieces of
     * markup, comments and the bounds of a CDATA section among them, is one piece of text.
     */
    public static String tree(byte[] xml) {
        return new Parser().tree(xml);
    }

    /**
     * A namespace-aware SAX parser that processes securely, loads no external DTD, reaches no
     * external DTD or schema, and throws each error, kept to read many documents, each as {@link
     * HardenedXml#tree(byte[])} reads it. Building the parser takes longer than reading most of the
     * documents the tests give it.
     */
    public static final class Parser {

        private final SAXParser sax;

        /**
         * Builds the parser.
         *
         * @throws IllegalStateException if the JDK's parser cannot be configured so
         */
        public Parser() {
            try {
                SAXParserFactory factory = SAXParserFactory.newInstance();
                factory.setNamespaceAware(true);
                // Namespace declarations are reported among the attributes, as a DOM parser keeps them.
                factory.setFeature("http://xml.org/sax/features/namespace-prefixes", true);
                factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
                factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
                sax = factory.newSAXParser();
            } catch (ParserConfigurationException | SAXException e) {
                throw new IllegalStateException("The JDK's SAX parser cannot be made secure: " + e, e);
            }
        }

        /** What the parser reads from the document whose bytes are {@code xml}, as {@link HardenedXml#tree(byte[])} has it. */
        public String tree(byte[] xml) {
            return tree(new InputSource(new ByteArrayInputStream(xml)));
        }

        /**
         * What the parser reads from the document whose text is {@code xml}, as {@link
         * HardenedXml#tree(byte[])} has it for the text in UTF-8.
         */
        public String tree(String xml) {
            return tree(new InputSource(new StringReader(xml)));
        }

        /** What the parser reads from {@code source}, as {@link HardenedXml#tree(byte[])} has it. */
        private String tree(InputSource source) {
            // reset() keeps the factory's configuration but not the properties and handlers set on
            // the parser, which are set again for each document.
            sax.reset();
            TreeHandler handler = new TreeHandler();
            try {
                sax.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
                sax.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
                XMLReader reader = sax.getXMLReader();
                reader.setErrorHandler(THROWING);
                reader.setContentHandler(handler);
                reader.setProperty("http://xml.org/sax/properties/lexical-handler", handler);
                reader.parse(source);
            } catch (SAXNotRecognizedException | SAXNotSupportedException e) {
                throw new IllegalStateException("The JDK's SAX parser cannot be made secure: " + e, e);
            } catch (SAXException e) {
                return null;
            } catch (IOException e) {
                throw new IllegalStateException("A document in memory failed to read: " + e, e);
            }
            return handler.tree.toString();
        }
    }

    /** Writes what the parser reads of each element as it reads it. */
    private static final class TreeHandler extends DefaultHandler implements LexicalHandler {

        /** What the parser has read. */
        @SuppressWarnings("PMD.AvoidStringBufferField") // a handler reads one document and is dropped
        final StringBuilder tree = new StringBuilder();

        /** The characters read since the last markup. */
        @SuppressWarnings("PMD.AvoidStringBufferField") // a handler reads one document and is dropped
        private final StringBuilder text = new StringBuilder();

        /** Writes the characters read since the last markup, unless they are all white space. */
        private void endText() {
            if (!isWhiteSpace(text)) {
                tree.append("[text ").append(text).append(']');
            }
            text.setLength(0);
        }

        @Override
        public void startElement(String uri, String localName, String qName, Attributes atts) {
            endText();
            // A DOM parser gives null as the namespace of an element in none.
            tree.append("<{").append(uri.isEmpty() ? null : uri).append('}').append(localName);
            // The attributes in order of name, which no two share.
            String[] names = new String[atts.getLength()];
            for (int i = 0; i < names.length; i++) {
                names[i] = atts.getQName(i);
            }
            Arrays.sort(names);
            for (String name : names) {
                tree.append(' ')
                        .append(name)
                        .append("=[")
                        .append(atts.getValue(name))
                        .append(']');
            }
            tree.append('>');
        }

        @Override
        public void endElement(String uri, String localName, String qName) {
            endText();
            tree.append("</>");
        }

        @Override
        public void characters(char[] ch, int start, int length) {
            text.append(ch, start, length);
        }

        @Override
        public void processingInstruction(String target, String data) {
            endText();
        }

        @Override
        public void comment(char[] ch, int start, int length) {
            endText();
        }

        @Override
        public void startCDATA() {
            endText();
        }

        @Override
        public void endCDATA() {
            endText();
        }

        @Override
        public void startDTD(String name, String publicId, String systemId) {}

        @Override
        public void endDTD() {}

        @Override
        public void startEntity(String name) {}

        @Override
        public void endEntity(String name) {}
    }

    /** Whether {@code text} is all white space as XML 1.0 §2.3 [3] S has it. */
    private static boolean isWhiteSpace(CharSequence text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c != ' ' && c != '\t' && c != '\n' && c != '\r') {
                return false;
            }
        }
        return true;
    }
}
