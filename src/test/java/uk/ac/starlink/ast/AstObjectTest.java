package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The Object-class methods that are not attribute access. */
class AstObjectTest {

    @Test
    void constantsHaveCsValues() {
        // pointset.h AST__BAD and memory.h AST__TUNULL.
        assertEquals(-Double.MAX_VALUE, AstObject.AST__BAD, 0.0);
        assertEquals(-99999, AstObject.AST__TUNULL);
    }

    @Test
    void tuneReturnsTheOldValueAndSetsANewOne() {
        // astTune (object.c:4333): both parameters default to 0, AST__TUNULL only reads.
        assertEquals(0, AstObject.tune("ObjectCaching", AstObject.AST__TUNULL));
        assertEquals(0, AstObject.tune("objectcaching  ", 5));
        assertEquals(5, AstObject.tune("ObjectCaching", 0));
        assertEquals(0, AstObject.tune("MemoryCaching", AstObject.AST__TUNULL));
        AstException e = assertThrows(AstException.class, () -> AstObject.tune("NoSuchParam", 1));
        assertEquals(AstException.AST__TUNAM, e.getStatus());
    }

    @Test
    @SuppressWarnings("deprecation")
    void annulAndDeleteDoNothing() {
        AstObject o = new PlainObject();
        o.setIdent("x");
        o.annul();
        o.delete();
        assertEquals("x", o.getIdent());
    }

    /**
     * The checks of C's {@code testobject.c} {@code TestCloneInvalid}, where {@code astClone} refuses a
     * pointer that has been annulled. A reference here is always to an Object, so one that has been
     * annulled can still be held by another, and there is no other to refuse but null.
     */
    @Test
    @SuppressWarnings("deprecation")
    void anAnnulledObjectCanStillBeHeld() {
        ZoomMap zoom = new ZoomMap(1, 2.0);
        zoom.annul();
        CmpMap map = new CmpMap(zoom, new ZoomMap(1, 3.0), true);
        assertEquals(6.0, map.tran1(1, new double[] {1.0}, true)[0]);
        assertThrows(NullPointerException.class, () -> new CmpMap(null, zoom, true));
    }

    /**
     * An Object that another fails to take is as it was, as C's {@code testobject.c} {@code
     * TestCloneStatusSet} checks of its reference count: it is not marked as shared, so its attributes
     * can still be changed. Once it is held they cannot, but those of a copy can. The statuses are C's.
     */
    @Test
    void anObjectThatIsNotTakenIsNotShared() {
        ZoomMap first = new ZoomMap(1, 2.0);
        ZoomMap second = new ZoomMap(2, 3.0);
        AstException e = assertThrows(AstException.class, () -> new CmpMap(first, second, true));
        assertEquals(AstException.AST__INNCO, e.getStatus());
        e = assertThrows(AstException.class, () -> new TranMap(first, second));
        assertEquals(AstException.AST__INNCO, e.getStatus());
        first.setZoom(5.0);
        second.setZoom(6.0);

        CmpMap holder = new CmpMap(first, new ShiftMap(new double[] {1.0}), true);
        e = assertThrows(AstException.class, () -> first.setZoom(7.0));
        assertEquals(AstException.AST__IMMUT, e.getStatus());
        ZoomMap copy = (ZoomMap) first.copy();
        copy.setZoom(7.0);
        assertEquals(5.0, first.getZoom());
        assertEquals(6.0, holder.tran1(1, new double[] {1.0}, true)[0]);
    }

    @Test
    void sameObjectIsIdentity() {
        AstObject o = new PlainObject();
        assertTrue(o.sameObject(o));
        assertFalse(o.sameObject(o.copy()));
        assertFalse(o.sameObject("x"));
    }

    @Test
    void threadedAndVersions() {
        assertTrue(AstObject.isThreaded());
        assertTrue(AstObject.reportVersions().startsWith("AST V9.7-0; "), AstObject.reportVersions());
    }

    @Test
    void refCountIsOne() {
        assertEquals(1, new PlainObject().getRefCount());
    }
}
