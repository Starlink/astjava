package uk.ac.starlink.ast;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;

/**
 * Reads the words of an STC-S description into a KeyMap of properties, from which {@link
 * StcsReader} makes Regions.
 *
 * <p>The KeyMap holds a KeyMap for each sub-phrase, under {@code TIME_PROPS}, {@code SPACE_PROPS},
 * {@code VELOCITY_PROPS}, {@code SPECTRAL_PROPS} and {@code REDSHIFT_PROPS}. Each holds the
 * sub-phrase's properties as they were written, and those that are numbers a second time as
 * numbers. Each region in a compound one has a KeyMap of its own, under {@code REGION1} and so on.
 *
 * <p>The words are taken in turn by a state, {@link LookFor}, that names what may come next. A word
 * that is not that is left for the next state to try.
 */
// Ported from C stcschan.c (ReadProps, ReadSpaceArgs and SpaceId), with Rust
// channel/stcschan/read.rs.
final class StcsPropsReader {

    /**
     * How deep the compound regions of a description may be nested (Rust's {@code
     * MAX_STCS_NESTING}); C has no limit, and may use up its stack.
     */
    static final int MAX_NESTING = 100;

    /** The most values an Error, Resolution, Size or PixSize may have. */
    private static final int MAX_VALUES = 6;

    /** The shapes of a space sub-phrase. */
    enum Shape {
        /** An interval on each axis. */
        POSITION_INTERVAL("PositionInterval"),
        /** The whole sky. */
        ALL_SKY("AllSky"),
        /** A circle. */
        CIRCLE("Circle"),
        /** An ellipse. */
        ELLIPSE("Ellipse"),
        /** A box, given by its centre and the lengths of its sides. */
        BOX("Box"),
        /** A polygon. */
        POLYGON("Polygon"),
        /** A convex hull, for which AST has no Region. */
        CONVEX("Convex"),
        /** The union of two or more regions. */
        UNION("Union"),
        /** The intersection of two or more regions. */
        INTERSECTION("Intersection"),
        /** The part of one region or another that is not in both. */
        DIFFERENCE("Difference"),
        /** All that is not in a region. */
        NOT("Not"),
        /** A single position. */
        POSITION("Position");

        /** The word that names the shape. */
        final String word;

        Shape(String word) {
            this.word = word;
        }

        /** The shape {@code word} names in any case, or null if it names none (C's {@code SpaceId}). */
        static Shape of(String word) {
            for (Shape s : values()) {
                if (AstObject.chrMatch(word, s.word)) {
                    return s;
                }
            }
            return null;
        }
    }

    /** The sub-phrases of a description, in their order. */
    private enum Phrase {
        TIME("time"),
        SPACE("space"),
        VELOCITY("velocity"),
        SPECTRAL("spectral"),
        REDSHIFT("redshift");

        /** Its name in messages. */
        final String label;

        /** The key of its KeyMap. */
        final String key;

        Phrase(String label) {
            this.label = label;
            this.key = name() + "_PROPS";
        }
    }

    /** What may come next. */
    private enum LookFor {
        TIME_IDENTIFIER,
        SPACE_IDENTIFIER,
        VELOCITY_IDENTIFIER,
        SPECTRAL_IDENTIFIER,
        REDSHIFT_IDENTIFIER,
        FILL_FACTOR,
        TIME_SCALE,
        FRAME,
        REFPOS,
        START,
        STOP,
        TIME_LABEL,
        TIME,
        FLAVOUR,
        POSITION,
        LIMITS,
        VELOCITY,
        TYPE_DOPPLER,
        RED_SPEC_LABEL,
        RED_SPEC_VALUE,
        UNIT,
        ERROR,
        RESOLUTION,
        SIZE,
        PIX_SIZE,
        NOTHING
    }

    private static final List<String> TIME_SCALES =
            Arrays.asList("TT", "TDT", "ET", "TAI", "IAT", "UTC", "TEB", "TDB", "TCG", "TCB", "LST", "nil");

    private static final List<String> FRAMES = Arrays.asList(
            "ICRS",
            "FK5",
            "FK4",
            "J2000",
            "B1950",
            "ECLIPTIC",
            "GALACTIC",
            "GALACTIC_II",
            "SUPER_GALACTIC",
            "GEO_C",
            "GEO_D",
            "UNKNOWNFrame");

    private static final List<String> ANY_REFPOS = Arrays.asList(
            "GEOCENTER",
            "BARYCENTER",
            "HELIOCENTER",
            "TOPOCENTER",
            "GALACTIC_CENTER",
            "EMBARYCENTER",
            "MOON",
            "MERCURY",
            "VENUS",
            "MARS",
            "JUPITER",
            "SATURN",
            "URANUS",
            "NEPTUNE",
            "PLUTO",
            "UNKNOWNRefPos");

    /** The reference positions of spectral and redshift sub-phrases only. */
    private static final List<String> SPECTRAL_REFPOS = Arrays.asList("LSR", "LSRK", "LSRD", "LOCAL_GROUP_CENTER");

    // The units of a sub-phrase are compared with case. Any sub-phrase may have those of a spectral
    // one.
    private static final List<String> TIME_UNITS = Arrays.asList("s", "d", "a", "yr", "cy");
    private static final List<String> SPACE_UNITS =
            Arrays.asList("deg", "arcmin", "arcsec", "m", "mm", "km", "AU", "pc", "kpc", "Mpc");
    private static final List<String> SPECTRAL_UNITS =
            Arrays.asList("Hz", "MHz", "GHz", "m", "mm", "um", "nm", "Angstrom", "eV", "keV", "MeV");

    private final StcsWords words;

    private final KeyMap result = new KeyMap();

    /** The word being tried: null at the end of the text, once it may end. */
    private String word;

    /** The sub-phrase being read, or null before the first. */
    private Phrase phrase;

    /** The properties of {@link #phrase}. */
    private KeyMap props;

    /** Whether the sub-phrase is an interval, as its identifier says. */
    private boolean interval;

    /** The identifier of a time sub-phrase, in capitals. */
    private String timeId = "";

    /** The shape of a space sub-phrase. */
    private Shape shape;

    /** The number of axes of the sub-phrase. */
    private int naxes;

    /** A Frame to read dates with, made when one is met. */
    private TimeFrame timeFrame;

    private StcsPropsReader(StcsChan chan) {
        words = new StcsWords(chan);
    }

    /**
     * Reads a description from the source of {@code chan} (C's {@code ReadProps}).
     *
     * @return the properties, an empty KeyMap if the source is used up
     * @throws AstException with status {@code AST__BADIN} for a word that is out of place or is not
     *     what its property needs, or {@code AST__BGWRD} for one that is too long
     */
    static KeyMap read(StcsChan chan) throws IOException {
        return new StcsPropsReader(chan).read();
    }

    /** The KeyMap under {@code key}, or null if there is none. */
    static KeyMap sub(KeyMap props, String key) {
        return props.mapHasKey(key) ? (KeyMap) props.mapGet0A(key) : null;
    }

    private KeyMap read() throws IOException {
        word = words.next();
        LookFor state = LookFor.TIME_IDENTIFIER;
        while (word != null && state != LookFor.NOTHING) {
            state = step(state);
        }
        // C gets its tokenizer to free what it holds by asking for one more word, which takes
        // another line from the source if this one is used up.
        words.setDone();
        words.next();
        return result;
    }

    /** Takes what {@code state} looks for, if it is there, and gives what to look for next. */
    private LookFor step(LookFor state) throws IOException {
        switch (state) {
            case TIME_IDENTIFIER:
                return timeIdentifier();
            case SPACE_IDENTIFIER:
                return spaceIdentifier();
            case VELOCITY_IDENTIFIER:
                return velocityIdentifier();
            case SPECTRAL_IDENTIFIER:
                return spectralIdentifier();
            case REDSHIFT_IDENTIFIER:
                return redshiftIdentifier();
            case FILL_FACTOR:
                return fillFactor();
            case TIME_SCALE:
                store("TIMESCALE", TIME_SCALES);
                return LookFor.REFPOS;
            case FRAME:
                store("FRAME", FRAMES);
                return LookFor.REFPOS;
            case REFPOS:
                return refpos();
            case START:
                timeValue("Start time", "START", "MJDSTART");
                return interval ? LookFor.STOP : LookFor.TIME_LABEL;
            case STOP:
                timeValue("Stop time", "STOP", "MJDSTOP");
                return LookFor.TIME_LABEL;
            case TIME_LABEL:
                return take("Time") ? LookFor.TIME : LookFor.UNIT;
            case TIME:
                timeValue("Time value", "TIME", "MJDTIME");
                return LookFor.UNIT;
            case FLAVOUR:
                return flavour();
            case POSITION:
                return position();
            case LIMITS:
                return limits();
            case VELOCITY:
                return velocity();
            case TYPE_DOPPLER:
                return typeDoppler();
            case RED_SPEC_LABEL:
                return take(phrase == Phrase.SPECTRAL ? "Spectral" : "Redshift")
                        ? LookFor.RED_SPEC_VALUE
                        : LookFor.UNIT;
            case RED_SPEC_VALUE:
                return redSpecValue();
            case UNIT:
                return unit();
            case ERROR:
                valueList("Error", "error value", "ERROR", "DERROR");
                return LookFor.RESOLUTION;
            case RESOLUTION:
                valueList("Resolution", "resolution value", "RESOLUTION", "DRESOLUTION");
                return LookFor.SIZE;
            case SIZE:
                valueList("Size", "size value", "SIZE", "DSIZE");
                return LookFor.PIX_SIZE;
            case PIX_SIZE:
                valueList("PixSize", "pixel size", "PIXSIZE", "DPIXSIZE");
                return afterPhrase();
            default:
                throw Ast.err(
                        AstException.AST__INTER,
                        "astRead(StcsChan): Illegal state " + state
                                + " in function ReadProps (AST internal programming error).");
        }
    }

    // ------------------------------------------------------------------
    // Words
    // ------------------------------------------------------------------

    /** Whether the word is {@code pattern}, in any case. */
    private boolean is(String pattern) {
        return word != null && AstObject.chrMatch(word, pattern);
    }

    private boolean isAny(List<String> patterns) {
        for (String pattern : patterns) {
            if (is(pattern)) {
                return true;
            }
        }
        return false;
    }

    /** Goes on to the next word if this one is {@code pattern}, and says whether it was. */
    private boolean take(String pattern) throws IOException {
        boolean found = is(pattern);
        if (found) {
            word = words.next();
        }
        return found;
    }

    /** Stores the word under {@code key} and goes on to the next, if it is one of {@code patterns}. */
    private void store(String key, List<String> patterns) throws IOException {
        if (isAny(patterns)) {
            props.mapPut0C(key, word, null);
            word = words.next();
        }
    }

    /** The word as C's {@code printf} shows it. */
    private String shown() {
        return word == null ? "(null)" : word;
    }

    /** The value of the word, or {@code AST__BAD} if it is not a number. */
    private double value() {
        return word == null ? AstObject.AST__BAD : CScan.chr2Double(word);
    }

    /** An error whose message is {@code text} and, in quotes, the last words read. */
    private AstException bad(String text) {
        return Ast.err(AstException.AST__BADIN, "astRead(StcsChan): " + text + "'" + words.fragment() + "'.");
    }

    /** The name of the sub-phrase; C's {@code printf} shows the null pointer it has before the first. */
    private String phraseLabel() {
        return phrase == null ? "(null)" : phrase.label;
    }

    // ------------------------------------------------------------------
    // The identifiers of the sub-phrases
    // ------------------------------------------------------------------

    /** Starts a sub-phrase, which the word names, and goes on to the next word. */
    private void begin(Phrase started) throws IOException {
        phrase = started;
        props = new KeyMap();
        result.mapPut0A(started.key, props, null);
        props.mapPut0C("ID", word, null);
        word = words.next();
    }

    private LookFor timeIdentifier() throws IOException {
        for (String id : new String[] {"TimeInterval", "StartTime", "StopTime", "Time"}) {
            if (is(id)) {
                timeId = id;
                interval = "TimeInterval".equals(id);
                naxes = 1;
                begin(Phrase.TIME);
                return "Time".equals(id) ? LookFor.TIME_SCALE : LookFor.FILL_FACTOR;
            }
        }
        return LookFor.SPACE_IDENTIFIER;
    }

    private LookFor spaceIdentifier() throws IOException {
        shape = Shape.of(word);
        if (shape == null) {
            return LookFor.SPECTRAL_IDENTIFIER;
        }
        begin(Phrase.SPACE);
        return shape == Shape.POSITION ? LookFor.FRAME : LookFor.FILL_FACTOR;
    }

    private LookFor velocityIdentifier() throws IOException {
        if (is("VelocityInterval")) {
            begin(Phrase.VELOCITY);
            return LookFor.FILL_FACTOR;
        }
        if (is("Velocity")) {
            begin(Phrase.VELOCITY);
            return LookFor.VELOCITY;
        }
        return LookFor.SPECTRAL_IDENTIFIER;
    }

    private LookFor spectralIdentifier() throws IOException {
        interval = is("SpectralInterval");
        if (interval || is("Spectral")) {
            naxes = 1;
            begin(Phrase.SPECTRAL);
            return interval ? LookFor.FILL_FACTOR : LookFor.REFPOS;
        }
        return LookFor.REDSHIFT_IDENTIFIER;
    }

    private LookFor redshiftIdentifier() throws IOException {
        // From here on the text may end, so the end of it is no longer an empty word.
        words.setDone();
        interval = is("RedshiftInterval");
        if (interval || is("Redshift")) {
            naxes = 1;
            begin(Phrase.REDSHIFT);
            return interval ? LookFor.FILL_FACTOR : LookFor.REFPOS;
        }
        if (!word.isEmpty()) {
            throw bad(
                    "Unsupported or irrelevant word '" + word + "' found in STC-S " + phraseLabel() + " sub-phrase: ");
        }
        // The source may have more to give after it has said that it has none.
        word = words.next();
        return LookFor.REDSHIFT_IDENTIFIER;
    }

    /** What follows a sub-phrase. */
    private LookFor afterPhrase() {
        switch (phrase) {
            case TIME:
                return LookFor.SPACE_IDENTIFIER;
            case SPACE:
                return LookFor.VELOCITY_IDENTIFIER;
            case VELOCITY:
                return LookFor.SPECTRAL_IDENTIFIER;
            case SPECTRAL:
                return LookFor.REDSHIFT_IDENTIFIER;
            default:
                return LookFor.NOTHING;
        }
    }

    // ------------------------------------------------------------------
    // Properties
    // ------------------------------------------------------------------

    private LookFor fillFactor() throws IOException {
        if (take("fillfactor")) {
            if (value() == AstObject.AST__BAD) {
                throw bad("Expected a numerical filling factor, but found '" + shown() + "' in the " + phraseLabel()
                        + " sub-phrase of STC-S description: ");
            }
            props.mapPut0C("FILLFACTOR", word, null);
            word = words.next();
        }
        switch (phrase) {
            case TIME:
                return LookFor.TIME_SCALE;
            case SPACE:
                return LookFor.FRAME;
            case VELOCITY:
                return LookFor.LIMITS;
            default:
                return LookFor.REFPOS;
        }
    }

    private LookFor refpos() throws IOException {
        if (isAny(SPECTRAL_REFPOS) && phrase != Phrase.SPECTRAL && phrase != Phrase.REDSHIFT) {
            throw bad("Illegal reference position '" + word + "' found in the " + phraseLabel()
                    + " sub-phrase of STC-S description: ");
        }
        store("REFPOS", isAny(ANY_REFPOS) ? ANY_REFPOS : SPECTRAL_REFPOS);
        switch (phrase) {
            case TIME:
                if ("StopTime".equals(timeId)) {
                    return LookFor.STOP;
                }
                return "Time".equals(timeId) ? LookFor.TIME : LookFor.START;
            case SPACE:
                return LookFor.FLAVOUR;
            case SPECTRAL:
                return interval ? LookFor.LIMITS : LookFor.RED_SPEC_VALUE;
            case REDSHIFT:
                return LookFor.TYPE_DOPPLER;
            default:
                throw Ast.err(
                        AstException.AST__INTER,
                        "astRead(StcsChan): Sanity check 1 fails in function ReadProps (AST internal programming"
                                + " error).");
        }
    }

    /**
     * Takes a time, which is a date, or JD or MJD and a number, and stores it as written under {@code
     * key} and as an MJD under {@code mjdKey}.
     */
    private void timeValue(String label, String key, String mjdKey) throws IOException {
        String text = shown();
        double mjd;
        boolean jd = is("JD");
        if (jd || is("MJD")) {
            word = words.next();
            mjd = value();
            if (mjd == AstObject.AST__BAD) {
                throw bad("Expected numerical value in " + label + ", but found '" + text + " " + shown()
                        + "' in STC-S description: ");
            }
            text = text + " " + word;
            if (jd) {
                mjd -= 2400000.5;
            }
        } else {
            if (timeFrame == null) {
                timeFrame = new TimeFrame();
            }
            double[] out = new double[1];
            if (timeFrame.unformat(1, text, out) == 0) {
                throw bad("Expected ISO date string " + label + ", but found '" + text + "' in an STC-S description: ");
            }
            mjd = out[0];
        }
        props.mapPut0C(key, text, null);
        props.mapPut0D(mjdKey, mjd, null);
        word = words.next();
    }

    private LookFor flavour() throws IOException {
        naxes = 2;
        boolean found = true;
        if (is("CART1")) {
            naxes = 1;
        } else if (is("CART3") || is("SPHER3")) {
            naxes = 3;
        } else {
            found = is("SPHER2") || is("UNITSPHER") || is("CART2");
        }
        if (found) {
            props.mapPut0C("FLAVOR", word, null);
            props.mapPut0C("FLAVOUR", word, null);
            word = words.next();
        }
        shapeArgs(shape, props, 0);
        return shape == Shape.POSITION ? LookFor.UNIT : LookFor.POSITION;
    }

    private LookFor position() throws IOException {
        if (take("Position")) {
            double[] val = new double[naxes];
            String text = axisValues(val, "Expected another axis value for a space Position");
            props.mapPut0C("POSITION", text, null);
            props.mapPut1D("DPOSITION", val, null);
        }
        return LookFor.UNIT;
    }

    private LookFor limits() throws IOException {
        limit("lolimit", "LOLIMIT");
        limit("hilimit", "HILIMIT");
        return phrase == Phrase.VELOCITY ? LookFor.VELOCITY : LookFor.RED_SPEC_LABEL;
    }

    private void limit(String label, String key) throws IOException {
        if (value() == AstObject.AST__BAD) {
            throw bad("Expected a numerical value for a " + phraseLabel() + " " + label + ", but found '" + shown()
                    + "' in an STC-S description: ");
        }
        props.mapPut0C(key, word, null);
        word = words.next();
    }

    /** Checks the value of a velocity, which is not stored. */
    private LookFor velocity() throws IOException {
        if (take("Velocity")) {
            if (value() == AstObject.AST__BAD) {
                throw bad("Expected a numerical Velocity value but found 'Velocity " + shown()
                        + "' in an STC-S description: ");
            }
            word = words.next();
        }
        return LookFor.UNIT;
    }

    private LookFor typeDoppler() throws IOException {
        store("TYPE", Arrays.asList("VELOCITY", "REDSHIFT"));
        store("DOPPLERDEF", Arrays.asList("OPTICAL", "RADIO", "RELATIVISTIC"));
        return interval ? LookFor.LIMITS : LookFor.RED_SPEC_VALUE;
    }

    private LookFor redSpecValue() throws IOException {
        if (value() == AstObject.AST__BAD) {
            throw bad("Expected a numerical " + phraseLabel() + " value, but found '" + shown()
                    + "' in an STC-S description: ");
        }
        props.mapPut0C(phrase.name(), word, null);
        word = words.next();
        return LookFor.UNIT;
    }

    private LookFor unit() throws IOException {
        if (take("unit")) {
            StringBuilder text = new StringBuilder();
            int nunit = 0;
            while (isUnit()) {
                text.append(nunit == 0 ? "" : " ").append(word);
                nunit++;
                word = words.next();
            }
            // The text can end here in a redshift sub-phrase, the last of a description.
            if (nunit == 0) {
                throw bad("Unsupported units (" + (word == null ? "" : word) + ") for the " + phraseLabel()
                        + " sub-phrase within an STC-S description: ");
            }
            if (nunit != 1 && nunit != naxes) {
                throw bad("Incorrect number of units string (" + nunit + ") supplied for the " + phraseLabel()
                        + " sub-phrase within an STC-S description: ");
            }
            props.mapPut0C("UNIT", text.toString(), null);
        }
        return LookFor.ERROR;
    }

    private boolean isUnit() {
        return SPECTRAL_UNITS.contains(word)
                || (phrase == Phrase.TIME && TIME_UNITS.contains(word))
                || ((phrase == Phrase.SPACE || phrase == Phrase.VELOCITY) && SPACE_UNITS.contains(word));
    }

    /** Takes {@code keyword} and the numbers after it, if the word is {@code keyword}. */
    private void valueList(String keyword, String noun, String key, String numberKey) throws IOException {
        if (!take(keyword)) {
            return;
        }
        double[] val = new double[MAX_VALUES];
        int nval = 0;
        StringBuilder text = new StringBuilder();
        for (double v = value(); v != AstObject.AST__BAD; v = value()) {
            if (nval == MAX_VALUES) {
                throw bad("Too many (more than " + MAX_VALUES + ") numerical values found for the " + keyword
                        + " property of the " + phraseLabel() + " sub-phrase within an STC-S description: ");
            }
            text.append(nval == 0 ? "" : " ").append(word);
            val[nval++] = v;
            word = words.next();
        }
        if (nval == 0) {
            throw bad("Expected a numerical " + noun + " but found '" + keyword + " " + shown() + "' for the "
                    + phraseLabel() + " sub-phrase within an STC-S description: ");
        }
        props.mapPut0C(key, text.toString(), null);
        props.mapPut1D(numberKey, Arrays.copyOf(val, nval), null);
    }

    // ------------------------------------------------------------------
    // The arguments of a shape (C's ReadSpaceArgs)
    // ------------------------------------------------------------------

    /**
     * Takes the arguments of a shape and stores them in {@code into}. The text cannot end before a
     * space sub-phrase does, so the word is never null here.
     *
     * @param depth the number of compound regions the shape is inside
     */
    private void shapeArgs(Shape kind, KeyMap into, int depth) throws IOException {
        switch (kind) {
            case POSITION_INTERVAL:
                axes(into, "LOLIMIT", "another 'lolimit' value for a PositionInterval");
                axes(into, "HILIMIT", "another 'hilimit' value for a PositionInterval");
                break;
            case ALL_SKY:
                break;
            case CIRCLE:
                axes(into, "CENTRE", "another 'centre' value for a Circle");
                number(into, "RADIUS", "a radius value for a Circle");
                break;
            case ELLIPSE:
                axes(into, "CENTRE", "another centre value for an Ellipse");
                number(into, "RADIUS1", "the first radius value for an Ellipse");
                number(into, "RADIUS2", "the second radius value for an Ellipse");
                number(into, "POSANGLE", "the position angle value for an Ellipse");
                break;
            case BOX:
                axes(into, "CENTRE", "another centre value for a Box");
                axes(into, "BSIZE", "another 'bsize' value for a Box");
                break;
            case POLYGON:
                vertices(into);
                break;
            case CONVEX:
                throw Ast.err(
                        AstException.AST__BADIN,
                        "astRead(StcsChan): A Convex was found within an STC-S description ('Convex' regions are not"
                                + " yet supported by AST): " + words.fragment());
            case POSITION:
                axes(into, "POSITION", "another axis value for a space Position");
                break;
            case UNION:
            case INTERSECTION:
            case DIFFERENCE:
            case NOT:
                compoundArgs(kind, into, depth);
                break;
            default:
                throw Ast.err(
                        AstException.AST__INTER,
                        "astRead(StcsChan): Unexpected shape " + kind + " (AST internal programming error).");
        }
    }

    /** Takes a value for each axis into {@code val}, and gives them as written with a space between. */
    private String axisValues(double[] val, String expected) throws IOException {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < val.length; i++) {
            val[i] = value();
            if (val[i] == AstObject.AST__BAD) {
                throw bad(expected + ", but found '" + shown() + "' in an STC-S description: ");
            }
            text.append(i == 0 ? "" : " ").append(word);
            word = words.next();
        }
        return text.toString();
    }

    private void axes(KeyMap into, String key, String expected) throws IOException {
        double[] val = new double[naxes];
        String text = axisValues(val, "Expected " + expected);
        into.mapPut0C(key, text, null);
        into.mapPut1D("D" + key, val, null);
    }

    private void number(KeyMap into, String key, String expected) throws IOException {
        if (value() == AstObject.AST__BAD) {
            throw bad("Expected " + expected + ", but found '" + word + "' in an STC-S description: ");
        }
        into.mapPut0C(key, word, null);
        word = words.next();
    }

    /** Takes the vertices of a Polygon: one, and then as many as there are numbers. */
    private void vertices(KeyMap into) throws IOException {
        StringBuilder text = new StringBuilder();
        double[] all = new double[2 * naxes];
        int nval = 0;
        do {
            double[] vertex = new double[naxes];
            text.append(nval == 0 ? "" : " ").append(axisValues(vertex, "Expected another vertex value for a Polygon"));
            if (nval == all.length) {
                all = Arrays.copyOf(all, 2 * nval);
            }
            System.arraycopy(vertex, 0, all, nval, naxes);
            nval += naxes;
        } while (value() != AstObject.AST__BAD);
        into.mapPut0C("VERTICES", text.toString(), null);
        into.mapPut1D("DVERTICES", Arrays.copyOf(all, nval), null);
    }

    /** Takes the regions of a compound one, which are in parentheses. */
    private void compoundArgs(Shape kind, KeyMap into, int depth) throws IOException {
        if (depth >= MAX_NESTING) {
            throw bad("Compound regions nested more than " + MAX_NESTING
                    + " deep cannot be read from an STC-S description: ");
        }
        if (!takeFirst('(')) {
            throw bad("Expected an opening parenthesis but found '" + word + "' in an STC-S description: ");
        }
        int nreg = 0;
        while (!takeFirst(')')) {
            Shape part = Shape.of(word);
            if (part == null) {
                throw bad("Expected a CoordinateArea or a closing parenthesis but found '" + word
                        + "' in an STC-S description: ");
            }
            nreg++;
            KeyMap partProps = new KeyMap();
            into.mapPut0A("REGION" + nreg, partProps, null);
            partProps.mapPut0C("ID", word, null);
            word = words.next();
            shapeArgs(part, partProps, depth + 1);
        }
        into.mapPut0I("NREG", nreg, null);
        checkCount(kind, nreg);
    }

    private void checkCount(Shape kind, int nreg) {
        String found = null;
        if (kind == Shape.UNION && nreg < 2) {
            found = "Less than two CoordinateAreas found within a 'Union'";
        } else if (kind == Shape.INTERSECTION && nreg < 2) {
            found = "Less than two CoordinateAreas found within an 'Intersection'";
        } else if (kind == Shape.DIFFERENCE && nreg != 2) {
            found = nreg + " CoordinateArea(s) found within a 'Difference'";
        } else if (kind == Shape.NOT && nreg != 1) {
            found = nreg + " CoordinateAreas found within a 'Not'";
        }
        if (found != null) {
            throw bad(found + " element in an STC-S description: ");
        }
    }

    /** Takes {@code c} from the start of the word, if it is there, and goes on if that was all. */
    private boolean takeFirst(char c) throws IOException {
        if (word.isEmpty() || word.charAt(0) != c) {
            return false;
        }
        word = word.substring(1);
        if (word.isEmpty()) {
            word = words.next();
        }
        return true;
    }
}
