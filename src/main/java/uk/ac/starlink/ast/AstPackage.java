package uk.ac.starlink.ast;

/**
 * Says whether the {@code uk.ac.starlink.ast} classes can be used, for code written against a
 * version of the package that needed a native library.
 */
// jniast's class is not final, and the API is held to its modifiers.
@SuppressWarnings("PMD.ClassWithOnlyPrivateConstructorsShouldBeFinal")
public class AstPackage {

    /** The class has only a static method, so no instance is made. */
    private AstPackage() {}

    /**
     * Whether the {@code uk.ac.starlink.ast} classes can be used: always, as they are written in
     * Java and load no native library.
     *
     * @return {@code true}
     */
    public static boolean isAvailable() {
        return true;
    }
}
