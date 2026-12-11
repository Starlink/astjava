package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class AstPackageTest {

    /** The classes are always available: there is no native library to load. */
    @Test
    void isAvailable() {
        assertTrue(AstPackage.isAvailable());
    }
}
