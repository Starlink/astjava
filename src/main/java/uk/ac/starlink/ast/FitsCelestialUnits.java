package uk.ac.starlink.ast;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The units of celestial axes in FITS headers.
 *
 * <p>The CRVAL and CDELT values of a celestial axis are in the units given by its CUNIT, which are
 * degrees by default. The rest of the FITS code needs them in degrees, so {@link #toDegrees}
 * converts the values read from a header, and {@link #celestialFactor} gives the factor to a
 * translation that needs a value before then. The values written are always in degrees, and {@link
 * #degreeUnits} makes any units the header already gives agree with them.
 *
 * <p>Ported from Rust {@code fitschan/celestial_units.rs}.
 */
final class FitsCelestialUnits {

    private FitsCelestialUnits() {}

    /** Which celestial coordinate an axis holds. */
    enum Kind {
        LONGITUDE,
        LATITUDE
    }

    /** The coordinate and the celestial system a CTYPE describes. */
    static final class Axis {
        /** Whether the axis is a longitude or a latitude. */
        final Kind kind;

        /**
         * The system: {@code EQU} for equatorial coordinates, {@code AZL} for azimuth and
         * elevation, and otherwise the characters before {@code LON}, {@code LAT}, {@code LN} or
         * {@code LT}.
         */
        final String system;

        Axis(Kind kind, String system) {
            this.kind = kind;
            this.system = system;
        }
    }

    /**
     * C's {@code CelestialAxis}: the coordinate and celestial system {@code ctype} describes, or
     * null if it is not a celestial axis. A longitude axis starts with {@code RA--}, {@code AZ--},
     * {@code xLON} or {@code yzLN}, and a latitude axis with {@code DEC-}, {@code EL--}, {@code
     * xLAT} or {@code yzLT}. The part before any algorithm code may be given alone, as in {@code
     * RA} or {@code GLON}.
     */
    static Axis celestialAxis(String ctype) {
        // Equatorial and horizontal axes have their own names.
        if ("RA".equals(ctype) || ctype.startsWith("RA--")) {
            return new Axis(Kind.LONGITUDE, "EQU");
        } else if ("DEC".equals(ctype) || ctype.startsWith("DEC-")) {
            return new Axis(Kind.LATITUDE, "EQU");
        } else if ("AZ".equals(ctype) || ctype.startsWith("AZ--")) {
            return new Axis(Kind.LONGITUDE, "AZL");
        } else if ("EL".equals(ctype) || ctype.startsWith("EL--")) {
            return new Axis(Kind.LATITUDE, "AZL");
            // Other systems are identified by one or two characters ahead of the axis name.
        } else if (named(ctype, 1, "LON")) {
            return new Axis(Kind.LONGITUDE, ctype.substring(0, 1));
        } else if (named(ctype, 1, "LAT")) {
            return new Axis(Kind.LATITUDE, ctype.substring(0, 1));
        } else if (named(ctype, 2, "LN")) {
            return new Axis(Kind.LONGITUDE, ctype.substring(0, 2));
        } else if (named(ctype, 2, "LT")) {
            return new Axis(Kind.LATITUDE, ctype.substring(0, 2));
        } else {
            return null;
        }
    }

    /** Whether {@code name} follows the first {@code nc} characters of {@code ctype}, with nothing or a dash after it. */
    private static boolean named(String ctype, int nc, String name) {
        int end = nc + name.length();
        return ctype.startsWith(name, nc) && (ctype.length() == end || ctype.charAt(end) == '-');
    }

    /**
     * C's {@code UnitApplies}: whether the CUNIT of an axis gives the units of its CRVAL and CDELT,
     * which it does for a celestial axis unless it uses the {@code -TAB} algorithm. The CUNIT then
     * describes the look-up table.
     */
    static boolean unitApplies(String ctype) {
        return celestialAxis(ctype) != null && !(ctype.length() > 4 && "-TAB".equals(ctype.substring(4)));
    }

    /**
     * C's {@code CelestialFactor}: the number of degrees in the unit {@code cunit}, which is 1 if
     * it is blank, or {@code AST__BAD} if it is not a unit of angle.
     */
    static double celestialFactor(String cunit) {
        if (FitsCard.chrLen(cunit) == 0) {
            return 1.0;
        }
        double[] out;
        try {
            Mapping map = Units.unitMapper(cunit, "deg");
            if (map == null) {
                return AstObject.AST__BAD;
            }
            out = map.tran1(3, new double[] {0.0, 1.0, 2.0}, true);
        } catch (AstException e) {
            return AstObject.AST__BAD;
        }
        // A unit of angle is a simple multiple of a degree, so that zero maps to zero and the Mapping
        // is linear. This excludes values such as "log(deg)".
        boolean angle = out[0] == 0.0
                && out[1] != AstObject.AST__BAD
                && out[2] != AstObject.AST__BAD
                && Math.abs(out[2] - 2.0 * out[1]) <= 1.0E-10 * Math.abs(out[2]);
        return angle ? out[1] : AstObject.AST__BAD;
    }

    /**
     * C's {@code CelestialUnits}: converts the CRVAL and CDELT values of the celestial axes of
     * every axis description into degrees. A CDELT the header does not give is 1 in the units of
     * CUNIT. The CUNIT values in the stores are not changed.
     *
     * <p>An axis whose CUNIT is not a unit of angle has a {@code badunit} warning, and its values
     * are then taken to be in degrees. C looks at every description in its FitsStore, so the
     * warning is given whether or not {@code stores} has the description, which it does only if a
     * Frame is made for it.
     *
     * @param cards the header, with its translations
     * @param fitsrnd the FitsRounding of the FitsChan
     */
    static void toDegrees(FitsCardList cards, FitsWcsKeywords.WcsStores stores, int fitsrnd, FitsWarnings warnings) {
        for (int[] key : cunitAxes(cards)) {
            char s = (char) key[0];
            int axis = key[1];
            String ctype = storedString(cards, FitsWcsKeywords.keyFor("CTYPE", axis, s), fitsrnd);
            String keyword = FitsWcsKeywords.keyFor("CUNIT", axis, s);
            String cunit = storedString(cards, keyword, fitsrnd);
            if (cunit == null || ctype == null || !unitApplies(ctype)) {
                continue;
            }
            double factor = celestialFactor(cunit);
            if (factor == AstObject.AST__BAD) {
                warnings.push(new FitsWarnings.Warning(
                        "badunit", keyword + "='" + cunit + "' is not an angle: degrees assumed"));
            } else if (factor != 1.0) {
                FitsStore store = stores.description(s);
                if (store != null && axis <= store.naxis) {
                    scale(store, axis - 1, factor);
                }
            }
        }
    }

    private static void scale(FitsStore store, int i, double factor) {
        Double crval = store.crval[i];
        if (crval != null) {
            store.crval[i] = crval * factor;
        }
        Double cdelt = store.cdelt[i];
        store.cdelt[i] = (cdelt == null ? 1.0 : cdelt) * factor;
    }

    private static String storedString(FitsCardList cards, String keyword, int fitsrnd) {
        return FitsCardList.stripWcsStoreString(cards.getStoredString(keyword, fitsrnd));
    }

    /**
     * The axes with a CUNIT card, each as its version character and its axis number from 1, in the
     * order in which C looks at them: the primary description, then the alternate ones, each in
     * order of the axes.
     */
    private static Iterable<int[]> cunitAxes(FitsCardList cards) {
        Map<Integer, int[]> found = new TreeMap<>();
        for (FitsCard card : cards.cards()) {
            char s = ' ';
            List<Integer> fields = FitsMatch.matchKeyword(card.keyword, "CUNIT%d", 1);
            if (fields == null) {
                fields = FitsMatch.matchKeyword(card.keyword, "CUNIT%d%1c", 1);
                s = fields == null ? s : card.keyword.charAt(card.keyword.length() - 1);
            }
            if (fields != null && !fields.isEmpty() && fields.get(0) > 0) {
                int axis = fields.get(0);
                found.put((s << 16) + axis, new int[] {s, axis});
            }
        }
        return found.values();
    }

    /**
     * C's {@code DegreeUnits}: changes the units card called {@code keyword} of axis {@code i}, from
     * 0, of {@code store} to {@code deg}, if it is a celestial axis and the header has such a card,
     * with or without a value. The values written for a celestial axis are in degrees. A card that
     * has been read is no longer part of the header, and is left alone. No card is added.
     */
    static void degreeUnits(FitsCardList cards, FitsStore store, int i, String keyword, int fitsRounding) {
        String ctype = i < store.ctype.length ? store.ctype[i] : null;
        if (ctype == null || celestialAxis(ctype) == null) {
            return;
        }
        FitsCard old = cards.replacedBy(keyword);
        if (old != null && old.flags.consumption != FitsCard.Consumption.USED) {
            cards.setValueAsWriter(keyword, FitsCard.Value.ofString("deg"), "Units for celestial axis", fitsRounding);
        }
    }
}
