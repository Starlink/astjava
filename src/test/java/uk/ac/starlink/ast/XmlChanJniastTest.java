package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Element;
import org.xml.sax.SAXException;
import uk.ac.starlink.ast.testsupport.HardenedXml;

/**
 * jniast's XmlChan tests: {@code XmlChanTest} ({@code testEncoding}, {@code testConstants},
 * {@code testNamespace}, with a hardened namespace-aware JDK {@code DocumentBuilder} in place of
 * starjava's {@code SourceReader}) and {@code AstTest.testXmlChan}.
 */
class XmlChanJniastTest {

    private static final String CONFUSING_ID = "<test>test &lt; &quotone&quot <![CDATA[&&<<>>]]> test 'two' </test>";

    @Test
    void testEncoding() throws IOException {
        AstObject obj1 = new Frame(1);
        obj1.setID(CONFUSING_ID);
        XmlChan xc = new MemoryXmlChan();
        assertEquals(1, xc.write(obj1));
        AstObject obj2 = xc.read();
        assertEquals(obj2.getID(), obj1.getID());
    }

    @Test
    void testConstants() {
        assertEquals("http://www.starlink.ac.uk/ast/xml/", XmlChan.AST__XMLNS);
    }

    @Test
    void testNamespace() throws IOException, SAXException {
        Frame frame = new Frame(2);
        MemoryXmlChan chan = new MemoryXmlChan();
        assertEquals(1, chan.write(frame));
        Element top = HardenedXml.newDocumentBuilder()
                .parse(new org.xml.sax.InputSource(chan.getSource().getReader()))
                .getDocumentElement();
        assertEquals("Frame", top.getNodeName());
        assertEquals(XmlChan.AST__XMLNS, top.getNamespaceURI());
    }

    /** jniast's AstTest {@code testXmlChan}: {@code exerciseChannel} on a memory XmlChan. */
    @Test
    void testXmlChan() throws IOException {
        Frame frm = new Frame(3);
        XmlChan chan = new MemoryXmlChan();
        assertEquals(1, chan.write(new FrameSet(frm)));
        FrameSet f2 = (FrameSet) chan.read();
        assertEquals(1, f2.getNframe());
        assertEquals(frm.getNaxes(), f2.getFrame(1).getNaxes());

        chan.setI("Full", -1);
        assertEquals(-1, chan.getI("Full"));
        chan.setFull(10);
        assertEquals(1, chan.getI("Full"));
    }
}
