package uk.ac.starlink.ast;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Stands in for jniast's {@code getAstConstantI}, {@code getAstConstantD} and {@code
 * getAstConstantC} when {@code tools/starjava-check.sh} runs jniast's test sources against
 * astjava's jar.
 *
 * <p>jniast reads its constants from the C library through these methods, and its tests call
 * them; astjava holds the same constants as static final fields, so it has none of the three
 * methods ({@code src/test/resources/jniast-api-exclusions.txt}). The script rewrites each call
 * in its copy of the test sources into a call of the method here of the same letter, which finds
 * a static field of the given name and type in the {@code uk.ac.starlink.ast} classes of the jar,
 * {@code AstObject} first, and fails as jniast does, with an {@code IllegalArgumentException}
 * naming the constant, when there is none.
 */
public final class JniastConstants {

    private JniastConstants() {}

    /**
     * Gets an integer constant, as jniast's {@code AstObject.getAstConstantI}.
     *
     * @param name the name of the constant
     * @return its value
     * @throws IllegalArgumentException if no constant of that name exists
     */
    public static int getI(String name) {
        return ((Integer) find(name, int.class)).intValue();
    }

    /**
     * Gets a double precision constant, as jniast's {@code AstObject.getAstConstantD}.
     *
     * @param name the name of the constant
     * @return its value
     * @throws IllegalArgumentException if no constant of that name exists
     */
    public static double getD(String name) {
        return ((Double) find(name, double.class)).doubleValue();
    }

    /**
     * Gets a string constant, as jniast's {@code AstObject.getAstConstantC}.
     *
     * @param name the name of the constant
     * @return its value
     * @throws IllegalArgumentException if no constant of that name exists
     */
    public static String getC(String name) {
        return (String) find(name, String.class);
    }

    private static Object find(String name, Class<?> type) {
        try {
            for (Class<?> cls : astClasses()) {
                for (Field field : cls.getDeclaredFields()) {
                    if (field.getName().equals(name)
                            && field.getType() == type
                            && Modifier.isStatic(field.getModifiers())) {
                        field.setAccessible(true);
                        return field.get(null);
                    }
                }
            }
        } catch (IOException | URISyntaxException | ClassNotFoundException | IllegalAccessException e) {
            throw new IllegalStateException("Cannot search the AST classes for " + name, e);
        }
        throw new IllegalArgumentException("No AST constant named " + name);
    }

    /** The top-level classes of package uk.ac.starlink.ast in the jar that holds AstObject. */
    private static List<Class<?>> astClasses() throws IOException, URISyntaxException, ClassNotFoundException {
        List<Class<?>> classes = new ArrayList<>();
        classes.add(AstObject.class);
        String jar = AstObject.class
                .getProtectionDomain()
                .getCodeSource()
                .getLocation()
                .toURI()
                .getPath();
        try (ZipFile zip = new ZipFile(jar)) {
            for (Enumeration<? extends ZipEntry> e = zip.entries(); e.hasMoreElements(); ) {
                String entry = e.nextElement().getName();
                if (entry.matches("uk/ac/starlink/ast/[A-Za-z0-9]+\\.class")) {
                    String cls = entry.substring(0, entry.length() - ".class".length())
                            .replace('/', '.');
                    classes.add(Class.forName(cls));
                }
            }
        }
        return classes;
    }
}
