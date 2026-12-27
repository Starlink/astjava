package uk.ac.starlink.ast;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import uk.ac.starlink.ast.grf.GrfEscape;

/**
 * The base class of all AST objects.
 *
 * <p>An Object has a set of attributes, which can be read and written by name through the
 * string-based methods of this class ({@link #set}, {@link #getC} and the other typed forms,
 * {@link #test} and {@link #clear}) as well as through the named accessors of each class. An
 * attribute name may be given in any case and with embedded white space; an axis-indexed name has
 * the form {@code Label(1)}.
 *
 * <p>The attributes of the Object class itself are:
 *
 * <ul>
 *   <li>{@code Class} (read-only): the name of the class of the Object.
 *   <li>{@code ID}: a string identifying the Object, which a copy does not inherit.
 *   <li>{@code Ident}: a permanent string identifying the Object, which a copy inherits.
 *   <li>{@code Nobject} (read-only), {@code ObjSize} (read-only) and {@code RefCount}
 *       (read-only): diagnostic values (see {@link #getNobject}, {@link #getObjSize} and {@link
 *       #getRefCount}).
 *   <li>{@code UseDefs}: whether default values may be used for attributes that have not been
 *       set.
 * </ul>
 *
 * <p>Memory is managed by the garbage collector: there is no need to annul or delete an Object,
 * and {@link #copy} makes a deep copy.
 *
 * <p>An Object may be used from any thread, but not from two threads at once. A thread that needs
 * an Object another thread is using should take its own {@link #copy}.
 */
public class AstObject implements Cloneable {

    /** The bad value, which marks a coordinate value that is missing or undefined. */
    public static final double AST__BAD = -Double.MAX_VALUE;

    /** The value which, given to {@link #tune}, reads a tuning parameter without changing it. */
    public static final int AST__TUNULL = -99999;

    /**
     * The version of AST that this library follows: major, minor and release. It is the last AST
     * release, 9.5-0, whose behaviour the library follows; the C library at the pinned commit is a
     * 9.6.0 development version.
     */
    private static final int[] AST_VERSION = {9, 5, 0};

    /** The version of jniast whose API this library matches: major, minor and release. */
    private static final int[] JNIAST_VERSION = {5, 1, 0};

    /** The value of an unset integer attribute that can only be 0 or 1. */
    static final int UNSET_FLAG = -1;

    /** The values of the tuning parameters ObjectCaching and MemoryCaching, for this thread. */
    private static final ThreadLocal<int[]> TUNING = ThreadLocal.withInitial(() -> new int[2]);

    /** The ID attribute, or null if it is not set. */
    private String id;

    /** The Ident attribute, or null if it is not set. */
    private String ident;

    /** The UseDefs attribute: 0, 1, or {@link #UNSET_FLAG}. */
    private int useDefs = UNSET_FLAG;

    /**
     * Whether this Object is shared with a holder, standing for C's reference count exceeding 1.
     * A holder marks the Objects it takes by reference wherever C takes a clone with {@code
     * astClone}: a CmpMap its components, a KeyMap the Objects stored in it and those it returns,
     * and {@code decompose} the Mappings it returns. While it is set, the attributes C defines with
     * {@code astMAKE_SET1} and {@code astMAKE_CLEAR1} (such as a ZoomMap's Zoom) cannot be changed,
     * and setting or clearing one raises {@code AST__IMMUT}, as C does when the count exceeds 1, so
     * that a change cannot alter an Object another one depends on. A {@link #copy} is not shared,
     * since the holder keeps the original. Unlike C's count, the mark is never cleared: an Object
     * stays immutable after its holders are gone.
     */
    private boolean shared;

    /**
     * The KeyMap of associated data, which the library keeps with an Object for its own use (object.c
     * {@code astGetKeyMap}), or null until it is first asked for.
     */
    private KeyMap associated;

    /** Constructs an Object. */
    protected AstObject() {}

    /**
     * Constructs an Object from its description, reading the Object class's part of it as C's
     * {@code astLoadObject} (object.c) does: ID, Ident and UseDefs. The counts {@code RefCnt} and
     * {@code Nobj} are read and discarded, and an associated KeyMap is read and checked.
     *
     * @param node the description
     * @throws AstException with status {@code AST__LDERR} if the associated KeyMap is not a KeyMap
     */
    AstObject(NativeNode node) {
        NativeNode part = node.section("Object");
        id = part.getStringIfSet("ID");
        ident = part.getStringIfSet("Ident");
        Long u = part.getIntIfSet("UseDfs");
        useDefs = u == null ? UNSET_FLAG : (u != 0 ? 1 : 0);
        part.markRead("RefCnt");
        part.markRead("Nobj");
        associated = checkLoaded(part.loadObject("KeyMap"), KeyMap.class, false, node.className, "associated KeyMap");
    }

    /**
     * Checks the class of an Object a loader read as a component of the Object it is loading, as
     * C's {@code astCheckLoaded} (object.c) does.
     *
     * @param obj the component read, or null if the description has none
     * @param type the class it must be or be derived from, whose simple name is its AST class
     * @param needed whether a missing component is an error
     * @param name the class being loaded, for messages
     * @param item a description of the component, for messages
     * @return the component, or null if it is missing and not needed
     * @throws AstException with status {@code AST__LDERR} if the component is of another class, or
     *     is missing and needed
     */
    static <T extends AstObject> T checkLoaded(AstObject obj, Class<T> type, boolean needed, String name, String item) {
        if (obj == null) {
            if (needed) {
                throw Ast.err(
                        AstException.AST__LDERR,
                        "astLoad(" + name + "): The " + item + " is missing from the " + name + " read.");
            }
            return null;
        }
        if (!type.isInstance(obj)) {
            throw Ast.err(
                    AstException.AST__LDERR,
                    "astLoad(" + name + "): The " + item + " read for a " + name + " is a " + obj.astClass()
                            + ", which is not a " + type.getSimpleName() + ".");
        }
        return type.cast(obj);
    }

    /**
     * Writes the Object class's part of a description, as C's {@code Dump} (object.c) does: ID and
     * Ident, active when set and otherwise written only if not blank, UseDefs, and the KeyMap of
     * associated data if it has an entry. C also writes the unset counts {@code RefCnt} and {@code Nobj}, which have no meaning here and are not
     * written. Each class calls {@code super.dump(node)}, then writes the {@code IsA} marker of its
     * parent class with {@link NativeNode#writeIsA}, then its own items.
     *
     * @param node the description being written
     */
    void dump(NativeNode node) {
        String sval = rawID();
        node.writeString("ID", id != null, !sval.isEmpty(), sval, "Object identification string");
        sval = rawIdent();
        node.writeString("Ident", ident != null, !sval.isEmpty(), sval, "Permanent Object identification string");
        boolean ival = getUseDefs();
        node.writeInt(
                "UseDfs",
                useDefs != UNSET_FLAG,
                false,
                ival ? 1 : 0,
                ival ? "Default attribute values can be used" : "Default values cannot be used");
        if (associated != null && associated.mapSize() > 0) {
            node.writeObject("KeyMap", true, true, NativeNode.of(associated), "KeyMap of associated data");
        }
    }

    /**
     * The KeyMap of associated data the Object carries (C's protected {@code astGetKeyMap}), made
     * empty if it has none. It is the Object's own: a value put into it is copied and written with
     * the Object, but does not enter into a comparison of two Objects.
     */
    KeyMap assocKeyMap() {
        if (associated == null) {
            associated = new KeyMap();
        }
        return associated;
    }

    /** Whether the Object has a KeyMap of associated data, perhaps empty (C's {@code astHasKeyMap}). */
    boolean hasAssocKeyMap() {
        return associated != null;
    }

    /** The comment on the {@code Begin} line of a description: what the class is. */
    String dumpComment() {
        return "AST Object";
    }

    // ------------------------------------------------------------------
    // Copying and identity
    // ------------------------------------------------------------------

    /**
     * Returns a deep copy of this Object: a new Object of the same class with copies of all its
     * attributes and of any Objects it holds. The ID attribute is not copied.
     *
     * @return the copy
     */
    public AstObject copy() {
        AstObject copy = withSameParts();
        copy.deepCopy();
        return copy;
    }

    /**
     * An Object with this one's attributes, its ID included, that holds the same Objects and arrays as
     * this one, not copies of them. A change to one of those is a change to both.
     */
    final AstObject withSameParts() {
        AstObject copy;
        try {
            copy = (AstObject) super.clone();
        } catch (CloneNotSupportedException e) {
            AstException err = Ast.err(AstException.AST__INTER, "astCopy(" + astClass() + "): cannot clone.");
            err.initCause(e);
            throw err;
        }
        copy.shared = false;
        return copy;
    }

    /**
     * Completes a copy made by {@link #copy}, replacing the mutable fields that the copy shares
     * with its original, as C's per-class {@code Copy} functions do. Each class calls
     * {@code super.deepCopy()} first.
     */
    void deepCopy() {
        // C's Copy (object.c) does not copy the ID.
        id = null;
        shared = false;
        associated = copyOf(associated);
    }

    private static KeyMap copyOf(KeyMap map) {
        return map == null ? null : (KeyMap) map.copy();
    }

    /**
     * Takes the parts of {@code src} that this Object's class defines, as C's {@code astCastCopy}
     * does when it copies an Object as an instance of one of the classes it descends from: here
     * the Ident and UseDefs attributes and a copy of the KeyMap of associated data, since C's copy
     * does not take the ID. Each class that can
     * be the class of such a copy overrides it, calling {@code super.castCopyFrom(src)} first.
     *
     * @param src an Object of this Object's class or of a subclass of it
     */
    void castCopyFrom(AstObject src) {
        ident = src.ident;
        useDefs = src.useDefs;
        associated = copyOf(src.associated);
    }

    /**
     * Clears the attributes whose values this Object's class does not allow, after a copy of an
     * Object of a subclass was made as an instance of this class (C's {@code astCleanAttribs}). The
     * Object class has none.
     */
    void cleanAttribs() {
        // C's Object class has no attributes to clean.
    }

    /** Marks this Object as shared with a holder that took it where C calls {@code astClone}. */
    final void markShared() {
        shared = true;
    }

    /** Whether this Object is shared with a holder (see {@link #shared}). */
    final boolean isShared() {
        return shared;
    }

    /**
     * The check C's {@code astMAKE_SET1} makes before setting an attribute: a shared Object
     * cannot have the attribute changed.
     *
     * @param attribute the name of the attribute, as in C's {@code astSet<attribute>}
     * @throws AstException with status {@code AST__IMMUT} if this Object is shared
     */
    final void checkSet1(String attribute) {
        if (shared) {
            throw immutable("astSet", attribute, "changed");
        }
    }

    /**
     * The check C's {@code astMAKE_CLEAR1} makes before clearing an attribute: a shared Object
     * cannot have the attribute cleared.
     *
     * @param attribute the name of the attribute, as in C's {@code astClear<attribute>}
     * @throws AstException with status {@code AST__IMMUT} if this Object is shared
     */
    final void checkClear1(String attribute) {
        if (shared) {
            throw immutable("astClear", attribute, "cleared");
        }
    }

    /**
     * The error of {@code astMAKE_SET1} and {@code astMAKE_CLEAR1} (object.h), whose message
     * joins the attribute name to the word "attribute" without a space.
     */
    private AstException immutable(String method, String attribute, String verb) {
        String cls = astClass();
        return Ast.err(
                AstException.AST__IMMUT,
                method + "(" + cls + "): The " + attribute + "attribute of the supplied " + cls + " cannot be " + verb
                        + " because the " + cls + " has been cloned (programming error).");
    }

    /**
     * Has no effect: memory is managed by the garbage collector. Present so that code written for
     * the JNI interface compiles.
     *
     * @deprecated there is nothing to annul
     */
    @Deprecated
    public void annul() {}

    /**
     * Has no effect: memory is managed by the garbage collector. Present so that code written for
     * the JNI interface compiles.
     *
     * @deprecated there is nothing to delete
     */
    @Deprecated
    public void delete() {}

    /**
     * Tests whether {@code obj} is this Object. Two different Objects may be {@code equals}, but
     * only an Object is the same object as itself.
     *
     * @param obj the object to test
     * @return true if {@code obj} is this Object
     */
    // Identity, not equality, is what this method tests.
    @SuppressWarnings({"ReferenceEquality", "PMD.CompareObjectsWithEquals"})
    public boolean sameObject(Object obj) {
        return obj == this;
    }

    /**
     * Whether {@code that} is equivalent to this Object, as C's {@code astEqual} (object.c {@code
     * astEqual_}) decides it: the same object, or, if {@code that} is not null, an Object the
     * {@code Equal} of this Object's class ({@link #equalTo}) finds equivalent. Unlike {@link
     * #equals}, which compares descriptions, each class compares what it considers significant: a
     * ZoomMap and an inverted ZoomMap of the reciprocal factor are equivalent, and Frames are
     * equivalent when the conversion between them is a UnitMap.
     */
    // C compares the pointers first: the same object, not an equal one.
    @SuppressWarnings({"ReferenceEquality", "PMD.CompareObjectsWithEquals"})
    final boolean astEqual(AstObject that) {
        return this == that || (that != null && equalTo(that));
    }

    /**
     * C's {@code Equal} for this Object's class, which {@link #astEqual} calls with an Object other
     * than this one. The base Object class's (object.c {@code Equal}) finds Objects equivalent when
     * they are the same object, or of the same AST class: C compares the class names and the sizes
     * of the structures, and objects of one AST class have structures of one size, so the class
     * names ({@link #astClass}) decide.
     */
    // C compares the pointers first, and then the class names, not any equals method.
    @SuppressWarnings({"ReferenceEquality", "PMD.CompareObjectsWithEquals"})
    boolean equalTo(AstObject that) {
        return this == that || astClass().equals(that.astClass());
    }

    /**
     * Tests whether {@code obj} resembles this Object in all respects: whether it is of the same
     * class and is written to a Channel (with Full -1 and no comments) as the same text. This may
     * be expensive.
     *
     * @param obj the object to compare with this one
     * @return true if {@code obj} is an Object of the same class with the same description
     */
    @Override
    // The contract compares exact classes, as jniast's does.
    @SuppressWarnings("EqualsGetClass")
    public boolean equals(Object obj) {
        if (obj == null || !obj.getClass().equals(getClass())) {
            return false;
        }
        return compactText().equals(((AstObject) obj).compactText());
    }

    /**
     * Returns a hash code consistent with {@link #equals}: that of the text this Object is written
     * as by a Channel with Full -1 and no comments. This may be expensive.
     *
     * @return the hash code
     */
    @Override
    public int hashCode() {
        return compactText().hashCode();
    }

    /** The text {@link #equals} compares. */
    private String compactText() {
        return Channel.text(this, false, -1);
    }

    /**
     * Returns the text a default Channel writes for this Object, which {@link #show} displays.
     *
     * @return the description of this Object in AST's native format
     */
    @Override
    public String toString() {
        return Channel.text(this, true, 0);
    }

    /**
     * Makes an Object from text in AST's native format, such as {@link #toString} returns. It is the
     * Object a default Channel would read first from the text.
     *
     * @param text the text
     * @return the Object, or null if the text holds none
     * @throws AstException if the text does not describe a valid Object, as for {@link Channel#read}
     * @throws NullPointerException if {@code text} is null
     */
    public static AstObject fromString(String text) {
        try {
            return new Channel(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)), null).read();
        } catch (IOException e) {
            AstException err = Ast.err(AstException.AST__RDERR, "astFromString: " + e.getMessage());
            err.initCause(e);
            throw err;
        }
    }

    /**
     * Displays a description of this Object on standard output, as a default Channel writes it.
     * This is meant as an aid to debugging.
     */
    public void show() {
        try {
            new Channel(null, null).write(this);
        } catch (IOException e) {
            AstException err = Ast.err(AstException.AST__WRERR, "astShow(" + astClass() + "): " + e.getMessage());
            err.initCause(e);
            throw err;
        }
    }

    /**
     * Returns whether the library can be used from several threads. It always can, as long as no
     * Object is used by two threads at once.
     *
     * @return true
     */
    public static boolean isThreaded() {
        return true;
    }

    /**
     * Gets the value of a named integer constant from the underlying
     * AST library.
     *
     * @param  constname  the name of the constant ("AST__<i>something</i>")
     * @return the value of <code>constname</code>
     * @throws IllegalArgumentException  if no constant by that name exists
     */
    public static int getAstConstantI(String constname) {
        switch (constname) {
            case "AST_MAJOR_VERS":
                return AST_VERSION[0];
            case "AST_MINOR_VERS":
                return AST_VERSION[1];
            case "AST_RELEASE":
                return AST_VERSION[2];
            case "JNIAST_MAJOR_VERS":
                return JNIAST_VERSION[0];
            case "JNIAST_MINOR_VERS":
                return JNIAST_VERSION[1];
            case "JNIAST_RELEASE":
                return JNIAST_VERSION[2];
            case "AST__TUNULL":
                return AST__TUNULL;
            case "AST__NEAREST":
                return Mapping.AST__NEAREST;
            case "AST__LINEAR":
                return Mapping.AST__LINEAR;
            case "AST__SINC":
                return Mapping.AST__SINC;
            case "AST__SINCSINC":
                return Mapping.AST__SINCSINC;
            case "AST__SINCCOS":
                return Mapping.AST__SINCCOS;
            case "AST__SINCGAUSS":
                return Mapping.AST__SINCGAUSS;
            case "AST__BLOCKAVE":
                return Mapping.AST__BLOCKAVE;
            case "AST__UKERN1":
                return Mapping.AST__UKERN1;
            case "AST__UINTERP":
                return Mapping.AST__UINTERP;
            case "AST__GAUSS":
                return Mapping.AST__GAUSS;
            case "AST__SOMB":
                return Mapping.AST__SOMB;
            case "AST__SOMBCOS":
                return Mapping.AST__SOMBCOS;
            case "AST__NOBAD":
                return ResampleFlags.AST__NOBAD;
            case "AST__USEBAD":
                return ResampleFlags.AST__USEBAD;
            case "AST__CONSERVEFLUX":
                return ResampleFlags.AST__CONSERVEFLUX;
            case "AST__BASE":
                return FrameSet.AST__BASE;
            case "AST__CURRENT":
                return FrameSet.AST__CURRENT;
            case "AST__NOFRAME":
                return FrameSet.AST__NOFRAME;
            case "AST__NOFWD":
                return IntraRegistry.NOFWD;
            case "AST__NOINV":
                return IntraRegistry.NOINV;
            case "AST__SIMPFI":
                return IntraRegistry.SIMPFI;
            case "AST__SIMPIF":
                return IntraRegistry.SIMPIF;
            case "AST__AZP":
                return WcsMap.AST__AZP;
            case "AST__TAN":
                return WcsMap.AST__TAN;
            case "AST__SIN":
                return WcsMap.AST__SIN;
            case "AST__STG":
                return WcsMap.AST__STG;
            case "AST__ARC":
                return WcsMap.AST__ARC;
            case "AST__ZPN":
                return WcsMap.AST__ZPN;
            case "AST__ZEA":
                return WcsMap.AST__ZEA;
            case "AST__AIR":
                return WcsMap.AST__AIR;
            case "AST__CYP":
                return WcsMap.AST__CYP;
            case "AST__CAR":
                return WcsMap.AST__CAR;
            case "AST__MER":
                return WcsMap.AST__MER;
            case "AST__CEA":
                return WcsMap.AST__CEA;
            case "AST__COP":
                return WcsMap.AST__COP;
            case "AST__COD":
                return WcsMap.AST__COD;
            case "AST__COE":
                return WcsMap.AST__COE;
            case "AST__COO":
                return WcsMap.AST__COO;
            case "AST__BON":
                return WcsMap.AST__BON;
            case "AST__PCO":
                return WcsMap.AST__PCO;
            case "AST__GLS":
                return WcsMap.AST__GLS;
            case "AST__SFL":
                return WcsMap.AST__SFL;
            case "AST__PAR":
                return WcsMap.AST__PAR;
            case "AST__AIT":
                return WcsMap.AST__AIT;
            case "AST__MOL":
                return WcsMap.AST__MOL;
            case "AST__CSC":
                return WcsMap.AST__CSC;
            case "AST__QSC":
                return WcsMap.AST__QSC;
            case "AST__NCP":
                return WcsMap.AST__NCP;
            case "AST__TSC":
                return WcsMap.AST__TSC;
            case "AST__TPN":
                return WcsMap.AST__TPN;
            case "AST__SZP":
                return WcsMap.AST__SZP;
            case "AST__WCSBAD":
                return WcsMap.AST__WCSBAD;
            case "AST__INTTYPE":
                return KeyMap.AST__INTTYPE;
            case "AST__DOUBLETYPE":
                return KeyMap.AST__DOUBLETYPE;
            case "AST__STRINGTYPE":
                return KeyMap.AST__STRINGTYPE;
            case "AST__OBJECTTYPE":
                return KeyMap.AST__OBJECTTYPE;
            case "AST__BADTYPE":
                return KeyMap.AST__BADTYPE;
            case "AST__AND":
                return CmpRegion.AST__AND;
            case "AST__OR":
                return CmpRegion.AST__OR;
            case "GRF__STYLE":
                return Grf.GRF__STYLE;
            case "GRF__WIDTH":
                return Grf.GRF__WIDTH;
            case "GRF__SIZE":
                return Grf.GRF__SIZE;
            case "GRF__FONT":
                return Grf.GRF__FONT;
            case "GRF__COLOUR":
                return Grf.GRF__COLOUR;
            case "GRF__TEXT":
                return Grf.GRF__TEXT;
            case "GRF__LINE":
                return Grf.GRF__LINE;
            case "GRF__MARK":
                return Grf.GRF__MARK;
            case "GRF__ESC":
                return Grf.GRF__ESC;
            case "GRF__MJUST":
                return Grf.GRF__MJUST;
            case "GRF__SCALES":
                return Grf.GRF__SCALES;
            case "GRF__ESPER":
                return GrfEscape.GRF__ESPER;
            case "GRF__ESSUP":
                return GrfEscape.GRF__ESSUP;
            case "GRF__ESSUB":
                return GrfEscape.GRF__ESSUB;
            case "GRF__ESGAP":
                return GrfEscape.GRF__ESGAP;
            case "GRF__ESBAC":
                return GrfEscape.GRF__ESBAC;
            case "GRF__ESSIZ":
                return GrfEscape.GRF__ESSIZ;
            case "GRF__ESWID":
                return GrfEscape.GRF__ESWID;
            case "GRF__ESFON":
                return GrfEscape.GRF__ESFON;
            case "GRF__ESCOL":
                return GrfEscape.GRF__ESCOL;
            case "GRF__ESSTY":
                return GrfEscape.GRF__ESSTY;
            case "GRF__ESPOP":
                return GrfEscape.GRF__ESPOP;
            case "GRF__ESPSH":
                return GrfEscape.GRF__ESPSH;
            default:
                throw new IllegalArgumentException("There is no AST int constant called \"" + constname + "\"");
        }
    }

    /**
     * Gets the value of a named double precision constant from the underlying
     * AST library.
     *
     * @param  constname  the name of the constant ("AST__<i>something</i>")
     * @return the value of <code>constname</code>
     * @throws IllegalArgumentException  if no constant by that name exists
     */
    static double getAstConstantD(String constname) {
        switch (constname) {
            case "AST__BAD":
                return AST__BAD;
            case "AST__AU":
                return SlaMap.AST__AU;
            case "AST__SOLRAD":
                return SlaMap.AST__SOLRAD;
            default:
                throw new IllegalArgumentException("There is no AST double constant called \"" + constname + "\"");
        }
    }

    /**
     * Gets the value of a named character constant from the underlying
     * AST library.
     *
     * @param  constname  the name of the constant ("AST__<i>something</i>")
     * @return the value of <code>constname</code>
     * @throws IllegalArgumentException  if no constant by that name exists
     */
    static String getAstConstantC(String constname) {
        switch (constname) {
            case "AST__XMLNS":
                return XmlChan.AST__XMLNS;
            case "AST__STCNAME":
                return Stc.AST__STCNAME;
            case "AST__STCVALUE":
                return Stc.AST__STCVALUE;
            case "AST__STCERROR":
                return Stc.AST__STCERROR;
            case "AST__STCRES":
                return Stc.AST__STCRES;
            case "AST__STCSIZE":
                return Stc.AST__STCSIZE;
            case "AST__STCPIXSZ":
                return Stc.AST__STCPIXSZ;
            default:
                throw new IllegalArgumentException("There is no AST character constant called \"" + constname + "\"");
        }
    }

    /**
     * Returns a string giving the version of AST this library follows.
     *
     * @return the version string
     */
    public static String reportVersions() {
        return "AST V" + AST_VERSION[0] + "." + AST_VERSION[1] + "-" + AST_VERSION[2] + "; pure Java; "
                + (isThreaded() ? "threaded" : "unthreaded");
    }

    /** The name and version of AST, as C's build names them ({@code PACKAGE_STRING}). */
    static String packageString() {
        return "ast " + AST_VERSION[0] + "." + AST_VERSION[1] + "." + AST_VERSION[2];
    }

    /**
     * Sets or reads a tuning parameter. The parameters are {@code ObjectCaching} and
     * {@code MemoryCaching}, which control caches of the C library and have no effect here; their
     * values are kept for each thread, and default to zero.
     *
     * @param name the parameter name, in any case
     * @param value the new value, or {@link #AST__TUNULL} to leave the value unchanged
     * @return the value before this call
     * @throws AstException with status {@code AST__TUNAM} if the name is not a tuning parameter
     */
    public static int tune(String name, int value) {
        int index;
        if (chrMatch(name, "ObjectCaching")) {
            index = 0;
        } else if (chrMatch(name, "MemoryCaching")) {
            index = 1;
        } else {
            throw Ast.err(AstException.AST__TUNAM, "astTune: Unknown AST tuning parameter specified \"" + name + "\".");
        }
        int[] values = TUNING.get();
        int old = values[index];
        if (value != AST__TUNULL) {
            values[index] = value;
        }
        return old;
    }

    /**
     * C's {@code astChrMatch}: whether two strings are equal ignoring case and trailing white
     * space.
     */
    static boolean chrMatch(String a, String b) {
        return chrMatchN(a, b, Integer.MAX_VALUE);
    }

    /**
     * C's {@code astChrMatchN}: whether the first {@code n} characters of two strings are equal
     * ignoring case and trailing white space.
     */
    static boolean chrMatchN(String a, String b, int n) {
        int len = Math.min(Math.max(a.length(), b.length()), n);
        for (int i = 0; i < len; i++) {
            boolean ea = i >= a.length();
            boolean eb = i >= b.length();
            boolean match = (ea && CScan.isCSpace(b.charAt(i)))
                    || (eb && CScan.isCSpace(a.charAt(i)))
                    || (!ea && !eb && CScan.toLower(a.charAt(i)) == CScan.toLower(b.charAt(i)));
            if (!match) {
                return false;
            }
        }
        return true;
    }

    /** The AST class name of this Object, the value of its Class attribute. */
    final String astClass() {
        Class<?> c = getClass();
        while (c.getSimpleName().isEmpty()) {
            c = c.getSuperclass();
        }
        return c.getSimpleName();
    }

    // ------------------------------------------------------------------
    // String-based attribute access
    // ------------------------------------------------------------------

    /** An attribute name as C normalises it: white space removed and letters in lower case. */
    static String normaliseName(String attrib) {
        StringBuilder sb = new StringBuilder(attrib.length());
        for (int i = 0; i < attrib.length(); i++) {
            char c = attrib.charAt(i);
            if (!CScan.isCSpace(c)) {
                sb.append(CScan.toLower(c));
            }
        }
        return sb.toString();
    }

    /** C's {@code Get} (object.c): the value of an attribute as a string, or null. */
    private String get(String attrib) {
        String name = normaliseName(attrib);
        if (name.isEmpty()) {
            throw Ast.err(AstException.AST__BADAT, "astGet(" + astClass() + "): A blank attribute name was given.");
        }
        return getAttrib(name);
    }

    /**
     * Finds whether the Object has an attribute, by whether its value can be got. The name is read
     * as {@link #getC} reads it: in any case, and with an axis number where the attribute takes
     * one, so that {@code Label} is an attribute of a Frame with one axis but not of others.
     *
     * @param attrib the attribute name
     * @return whether the Object has the attribute
     */
    public boolean hasAttribute(String attrib) {
        try {
            get(attrib);
            return true;
        } catch (AstException e) {
            return false;
        }
    }

    /**
     * Gets an attribute value as a string. Any graphical escape sequences in the value are removed,
     * and a value that has one is cut to its first 50 characters, as C's {@code astGetC} does.
     *
     * @param attrib the attribute name
     * @return the value
     * @throws AstException if the Object has no such attribute
     */
    public String getC(String attrib) {
        String value = get(attrib);
        return value == null ? "" : Escapes.visible(value);
    }

    private AstException atger(String code, String attrib, String value) {
        return Ast.err(
                AstException.AST__ATGER,
                "astGet" + code + "(" + astClass() + "): The attribute value \"" + attrib + "=" + value
                        + "\" cannot be read using the requested data type.");
    }

    /**
     * Gets an attribute value as a double.
     *
     * @param attrib the attribute name
     * @return the value
     * @throws AstException if the Object has no such attribute, or its value is not a number
     */
    public double getD(String attrib) {
        String str = getC(attrib);
        Double v = CScan.scanDouble(str);
        if (v == null) {
            throw atger("D", attrib, str);
        }
        return v;
    }

    /**
     * Gets an attribute value as a float.
     *
     * @param attrib the attribute name
     * @return the value
     * @throws AstException if the Object has no such attribute, or its value is not a number
     */
    public float getF(String attrib) {
        String str = getC(attrib);
        Float v = CScan.scanFloat(str);
        if (v == null) {
            throw atger("F", attrib, str);
        }
        return v;
    }

    /**
     * Gets an attribute value as an int.
     *
     * @param attrib the attribute name
     * @return the value
     * @throws AstException if the Object has no such attribute, or its value is not an integer
     */
    public int getI(String attrib) {
        String str = getC(attrib);
        Integer v = CScan.scanInt(str);
        if (v == null) {
            throw atger("I", attrib, str);
        }
        return v;
    }

    /**
     * Gets an attribute value as a long.
     *
     * @param attrib the attribute name
     * @return the value
     * @throws AstException if the Object has no such attribute, or its value is not an integer
     */
    public long getL(String attrib) {
        String str = getC(attrib);
        Long v = CScan.scanLong(str);
        if (v == null) {
            throw atger("L", attrib, str);
        }
        return v;
    }

    /**
     * Gets an attribute value as a boolean: true if its integer value is not zero.
     *
     * @param attrib the attribute name
     * @return the value
     * @throws AstException if the Object has no such attribute, or its value is not an integer
     */
    public boolean getB(String attrib) {
        return getI(attrib) != 0;
    }

    /** The attribute name with trailing white space removed, as C's {@code astChrLen} measures it. */
    private static String trimTrailing(String s) {
        int n = s.length();
        while (n > 0 && CScan.isCSpace(s.charAt(n - 1))) {
            n--;
        }
        return s.substring(0, n);
    }

    /**
     * Sets an attribute value from a string. A comma in the value is part of the value.
     *
     * @param attrib the attribute name
     * @param value the value
     * @throws AstException if the Object has no such writable attribute, or the value is invalid
     */
    public void setC(String attrib, String value) {
        // astSetC replaces commas in the value by '\r', which VSet turns back into commas, so they
        // cannot separate settings.
        vset(trimTrailing(attrib) + "=", value.replace(',', '\r'));
    }

    /**
     * Sets an attribute value from a double, formatted with 17 significant digits.
     *
     * @param attrib the attribute name
     * @param value the value
     * @throws AstException if the Object has no such writable attribute, or the value is invalid
     */
    public void setD(String attrib, double value) {
        vset(trimTrailing(attrib) + "=", CFormat.format("%.17g", value));
    }

    /**
     * Sets an attribute value from a float, formatted with 6 significant digits.
     *
     * @param attrib the attribute name
     * @param value the value
     * @throws AstException if the Object has no such writable attribute, or the value is invalid
     */
    public void setF(String attrib, float value) {
        vset(trimTrailing(attrib) + "=", CFormat.format("%.6g", (double) value));
    }

    /**
     * Sets an attribute value from an int.
     *
     * @param attrib the attribute name
     * @param value the value
     * @throws AstException if the Object has no such writable attribute, or the value is invalid
     */
    public void setI(String attrib, int value) {
        vset(trimTrailing(attrib) + "=", Integer.toString(value));
    }

    /**
     * Sets an attribute value from a long.
     *
     * @param attrib the attribute name
     * @param value the value
     * @throws AstException if the Object has no such writable attribute, or the value is invalid
     */
    public void setL(String attrib, long value) {
        vset(trimTrailing(attrib) + "=", Long.toString(value));
    }

    /**
     * Sets an attribute value from a boolean, as the integer 1 or 0.
     *
     * @param attrib the attribute name
     * @param value the value
     * @throws AstException if the Object has no such writable attribute, or the value is invalid
     */
    public void setB(String attrib, boolean value) {
        setI(attrib, value ? 1 : 0);
    }

    /**
     * Sets attribute values. The settings are a comma-separated list of {@code name=value}
     * assignments, such as {@code "Title=My Graph, Label(1)=X"}. If there is only one assignment,
     * any commas are part of its value. A value enclosed in double quotes may contain commas; the
     * quotes are removed. Names may be in any case and contain white space; values are used as
     * given.
     *
     * @param settings the settings
     * @throws AstException if an attribute does not exist or is read-only, or a value is invalid
     */
    public void set(String settings) {
        vset(settings, "");
    }

    /**
     * C's {@code VSet} (object.c) for a settings string {@code head} with {@code value} substituted
     * after it, as {@code astSet} substitutes the values of a format's conversions. Commas in
     * {@code head} separate assignments when it holds more than one '=' (outside quotes); commas
     * in the substituted value never do. A class that must act around a whole set of settings
     * overrides it, as its C class overrides {@code VSet}.
     */
    void vset(String head, String value) {
        if (head.isEmpty() && value.isEmpty()) {
            return;
        }
        StringBuilder buff = new StringBuilder(head);
        int eq1 = head.indexOf('=');
        // The format string C examines is the head followed by a conversion specifier, which holds
        // no '=' or comma, so only the head's characters count.
        if (eq1 >= 0 && head.indexOf('=', eq1 + 1) >= 0) {
            boolean quoted = false;
            for (int i = 0; i < buff.length(); i++) {
                char c = buff.charAt(i);
                if (!quoted) {
                    if (c == ',') {
                        buff.setCharAt(i, '\n');
                    } else if (c == '"') {
                        quoted = true;
                    }
                } else if (c == '"') {
                    quoted = false;
                }
            }
        }
        buff.append(value);
        String text = buff.toString();
        int start = 0;
        while (start <= text.length()) {
            int nl = text.indexOf('\n', start);
            int end = nl < 0 ? text.length() : nl;
            String setting = revise(text.substring(start, end));
            if (!setting.isEmpty()) {
                // With nothing after the '=', append a space so that "Title=" matches the
                // attribute's pattern in SetAttrib.
                applySetting(setting.endsWith("=") ? setting + " " : setting);
            }
            if (nl < 0) {
                break;
            }
            start = nl + 1;
        }
    }

    /**
     * Revises one assignment as C's {@code VSet} does: before the first '=', white space removed
     * and letters in lower case; after it, characters unchanged except that a '\r' becomes a
     * comma, and a value whose first non-blank character is a double quote loses that quote and
     * the last one.
     */
    private static String revise(String assign) {
        StringBuilder out = new StringBuilder(assign.length());
        boolean lo = true;
        int tq = -1;
        boolean quoted = false;
        for (int i = 0; i < assign.length(); i++) {
            char c = assign.charAt(i);
            if (c == '=') {
                lo = false;
            }
            if (!lo || !CScan.isCSpace(c)) {
                if (c == '\r') {
                    out.append(',');
                } else if (lo) {
                    out.append(CScan.toLower(c));
                } else {
                    out.append(c);
                    if (tq > 0 && !CScan.isCSpace(c)) {
                        if (c == '"') {
                            quoted = true;
                            out.setLength(out.length() - 1);
                        }
                        tq = 0;
                    }
                }
            }
            if (c == '=' && tq == -1) {
                tq = 1;
            }
        }
        if (quoted) {
            int j = out.length() - 1;
            while (j >= 0 && CScan.isCSpace(out.charAt(j))) {
                j--;
            }
            if (j >= 0 && out.charAt(j) == '"') {
                j--;
            }
            out.setLength(j + 1);
        }
        return out.toString();
    }

    /** Passes one revised {@code name=value} setting to {@link #setAttrib}. */
    private void applySetting(String setting) {
        int eq = setting.indexOf('=');
        if (eq < 0) {
            // A class's SetAttrib that compares the start of a setting with the name of one of its
            // read-only attributes refuses such a setting; no other matches one without '=', so C
            // reaches the Object class's final error.
            checkSettingWithoutValue(setting);
            throw badSetting(setting);
        }
        setAttrib(setting.substring(0, eq), setting.substring(eq + 1));
    }

    /**
     * Tests whether an attribute has been set.
     *
     * @param attrib the attribute name
     * @return true if the attribute has been set
     * @throws AstException if the Object has no such attribute
     */
    public boolean test(String attrib) {
        return testAttrib(normaliseName(attrib));
    }

    /**
     * Clears attribute values, restoring their defaults. The names are a comma-separated list.
     *
     * @param attrib the attribute names
     * @throws AstException if an attribute does not exist or is read-only
     */
    public void clear(String attrib) {
        if (attrib.isEmpty()) {
            return;
        }
        List<String> names = new ArrayList<>();
        int start = 0;
        while (true) {
            int comma = attrib.indexOf(',', start);
            names.add(attrib.substring(start, comma < 0 ? attrib.length() : comma));
            if (comma < 0) {
                break;
            }
            start = comma + 1;
        }
        for (String n : names) {
            String name = normaliseName(n);
            if (!name.isEmpty()) {
                clearAttrib(name);
            }
        }
    }

    // ------------------------------------------------------------------
    // Per-class attribute hooks
    // ------------------------------------------------------------------

    /** Whether {@code name} is one of the Object class's read-only attributes. */
    private static boolean isReadOnly(String name) {
        return "class".equals(name) || "nobject".equals(name) || "objsize".equals(name) || "refcount".equals(name);
    }

    /**
     * Refuses a setting without '=' that C's {@code SetAttrib} for this class takes to name one of
     * its read-only attributes, as frame.c and skyframe.c do by comparing the start of the setting
     * with the name; does nothing for any other setting.
     *
     * @param setting the revised setting
     * @throws AstException with status {@code AST__NOWRT} if the setting names a read-only attribute
     */
    void checkSettingWithoutValue(String setting) {
        // The Object class compares only whole names followed by '='.
    }

    /** The error for a setting of a read-only attribute, as C's {@code SetAttrib} reports it. */
    final AstException readOnlySetting(String setting) {
        return Ast.err(
                AstException.AST__NOWRT,
                "astSet: The setting \"" + setting + "\" is invalid for a " + astClass()
                        + ".\nThis is a read-only attribute.");
    }

    /**
     * The error for a setting no class recognises (object.c {@code SetAttrib}). A class that passes
     * settings it does not know to another Object overrides it to give that Object's error.
     */
    AstException badSetting(String setting) {
        return Ast.err(
                AstException.AST__BADAT,
                "astSet: The attribute setting \"" + setting + "\" is invalid for a " + astClass() + ".");
    }

    /**
     * Returns the value of an attribute as a string, as C's per-class {@code GetAttrib} does. Each
     * class handles its own attributes and passes any other name to its superclass.
     *
     * @param attrib the attribute name, in lower case without white space
     */
    String getAttrib(String attrib) {
        switch (attrib) {
            case "class":
                return astClass();
            case "id":
                return rawID();
            case "ident":
                return rawIdent();
            case "usedefs":
                return Integer.toString(getUseDefs() ? 1 : 0);
            case "nobject":
                return Integer.toString(getNobject());
            case "objsize":
                return Integer.toString(getObjSize());
            case "refcount":
                return Integer.toString(getRefCount());
            default:
                throw Ast.err(
                        AstException.AST__BADAT,
                        "astGet: The " + astClass() + " given does not have an attribute called \"" + attrib + "\".");
        }
    }

    /**
     * Sets an attribute from its value as a string, as C's per-class {@code SetAttrib} does. Each
     * class handles the settings it recognises and passes the rest to its superclass, including a
     * setting of one of its attributes whose value it cannot read.
     *
     * @param attrib the attribute name, in lower case without white space
     * @param value the value, as given after the '='; never empty
     */
    void setAttrib(String attrib, String value) {
        if ("id".equals(attrib)) {
            setID(value);
        } else if ("ident".equals(attrib)) {
            setIdent(value);
        } else if ("usedefs".equals(attrib) && CScan.scanInt(value) != null) {
            setUseDefs(CScan.scanInt(value) != 0);
        } else if (isReadOnly(attrib)) {
            throw Ast.err(
                    AstException.AST__NOWRT,
                    "astSet: The setting \"" + attrib + "=" + value + "\" is invalid for a " + astClass()
                            + ".\nThis is a read-only attribute.");
        } else {
            throw badSetting(attrib + "=" + value);
        }
    }

    /**
     * Returns whether an attribute has been set, as C's per-class {@code TestAttrib} does. A
     * read-only attribute is never set.
     *
     * @param attrib the attribute name, in lower case without white space
     */
    boolean testAttrib(String attrib) {
        switch (attrib) {
            case "id":
                return id != null;
            case "ident":
                return ident != null;
            case "usedefs":
                return useDefs != UNSET_FLAG;
            default:
                if (isReadOnly(attrib)) {
                    return false;
                }
                throw Ast.err(
                        AstException.AST__BADAT,
                        "astTest: The attribute name \"" + attrib + "\" is invalid for a " + astClass() + ".");
        }
    }

    /**
     * Clears an attribute, as C's per-class {@code ClearAttrib} does.
     *
     * @param attrib the attribute name, in lower case without white space
     */
    void clearAttrib(String attrib) {
        switch (attrib) {
            case "id":
                id = null;
                break;
            case "ident":
                ident = null;
                break;
            case "usedefs":
                useDefs = UNSET_FLAG;
                break;
            default:
                if (isReadOnly(attrib)) {
                    throw Ast.err(
                            AstException.AST__NOWRT,
                            "astClear: Invalid attempt to clear the \"" + attrib + "\" value for a " + astClass()
                                    + ".\nThis is a read-only attribute.");
                }
                throw Ast.err(
                        AstException.AST__BADAT,
                        "astClear: The attribute name \"" + attrib + "\" is invalid for a " + astClass() + ".");
        }
    }

    // ------------------------------------------------------------------
    // Object attributes
    // ------------------------------------------------------------------

    /**
     * Gets the ID attribute: a string identifying this Object, blank unless set. A copy does not
     * inherit it.
     *
     * @return the ID
     */
    public String getID() {
        return Escapes.visible(id == null ? "" : id);
    }

    /** The ID as set, without the escape sequences {@link #getID} removes. */
    String rawID() {
        return id == null ? "" : id;
    }

    /** The Ident as set, without the escape sequences {@link #getIdent} removes. */
    String rawIdent() {
        return ident == null ? "" : ident;
    }

    /**
     * Sets the ID attribute.
     *
     * @param id the ID
     */
    public void setID(String id) {
        this.id = id;
    }

    /**
     * Gets the Ident attribute: a permanent string identifying this Object, blank unless set. A
     * copy inherits it.
     *
     * @return the Ident
     */
    public String getIdent() {
        return Escapes.visible(ident == null ? "" : ident);
    }

    /**
     * Sets the Ident attribute.
     *
     * @param ident the Ident
     */
    public void setIdent(String ident) {
        this.ident = ident;
    }

    /** The UseDefs attribute: whether defaults may be used for unset attributes (default true). */
    boolean getUseDefs() {
        return useDefs == UNSET_FLAG || useDefs != 0;
    }

    /** Whether the UseDefs attribute is set. */
    final boolean testUseDefs() {
        return useDefs != UNSET_FLAG;
    }

    /**
     * The UseDefs attribute as the Object class gives it (object.c {@code GetUseDefs}), which a
     * class that overrides {@link #getUseDefs} does not change.
     */
    final boolean objectUseDefs() {
        return useDefs == UNSET_FLAG || useDefs != 0;
    }

    /** Sets the UseDefs attribute. */
    void setUseDefs(boolean value) {
        useDefs = value ? 1 : 0;
    }

    /** Clears the UseDefs attribute, so that it takes its default, true. */
    void clearUseDefs() {
        useDefs = UNSET_FLAG;
    }

    /**
     * Gets the Nobject attribute. In C it counts the Objects of this class in existence; Objects
     * here are managed by the garbage collector and are not counted, so this returns 1, the value
     * for the only Object of its class.
     *
     * @return 1
     */
    public int getNobject() {
        return 1;
    }

    /**
     * Gets the ObjSize attribute. In C it is the memory in bytes used by the Object; the memory a
     * Java object uses cannot be measured, so this returns 0.
     *
     * @return 0
     */
    public int getObjSize() {
        return 0;
    }

    /**
     * Gets the RefCount attribute. In C it counts the pointers to the Object; here every reference
     * is an ordinary Java reference, so this returns 1.
     *
     * @return 1
     */
    public int getRefCount() {
        return 1;
    }
}
