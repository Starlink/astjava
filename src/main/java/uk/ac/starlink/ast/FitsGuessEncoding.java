package uk.ac.starlink.ast;

/**
 * The default Encoding of a FitsChan, chosen from the keywords of the cards a read has not
 * consumed, as C's {@code GetEncoding} (fitschan.c) chooses it.
 *
 * <p>Ported from Rust {@code fitschan/guess_encoding.rs}.
 */
final class FitsGuessEncoding {

    private FitsGuessEncoding() {}

    private static boolean kf(FitsCardList cards, String template) {
        return cards.keyFields(template, 0).n > 0;
    }

    /** Whether there is a RADECSYS, PROJPi or CmVALi keyword without its FITS-WCS equivalent. */
    private static boolean oldStyle(FitsCardList cards) {
        return (kf(cards, "RADECSYS") && !kf(cards, "RADESYS"))
                || (kf(cards, "PROJP%d") && !kf(cards, "PV%d_%d"))
                || kf(cards, "C%1dVAL%d");
    }

    /**
     * The encoding C's {@code GetEncoding} chooses when none is set, in the order of the code
     * (fitschan.c:12803-12890), which differs from that of the attribute's documentation.
     */
    static FitsChan.Encoding guess(FitsCardList cards) {
        boolean haswcs = kf(cards, "CTYPE%d%0c") || kf(cards, "CRPIX%d%0c") || kf(cards, "CRVAL%d%0c");
        boolean hascd = kf(cards, "CD%1d_%1d%0c");
        boolean haspc = kf(cards, "PC%1d_%1d%0c");
        if (kf(cards, "BEGAST%2f")) {
            return FitsChan.Encoding.NATIVE;
        } else if (haswcs && looksLikeClass(cards)) {
            return FitsChan.Encoding.FITS_CLASS;
        } else if (haswcs && hasAipsSpecAxis(cards)) {
            return hascd || kf(cards, "PROJP%d") || kf(cards, "LONPOLE") || kf(cards, "LATPOLE")
                    ? FitsChan.Encoding.FITS_AIPSPP
                    : FitsChan.Encoding.FITS_AIPS;
        } else if (kf(cards, "PLTRAH")) {
            return FitsChan.Encoding.DSS;
        } else if (haswcs && kf(cards, "PC%3d%3d")) {
            return FitsChan.Encoding.FITS_PC;
        } else if (haswcs && kf(cards, "CD%3d%3d")) {
            return FitsChan.Encoding.FITS_IRAF;
        } else if (haswcs && hascd) {
            return oldStyle(cards) ? FitsChan.Encoding.FITS_IRAF : FitsChan.Encoding.FITS_WCS;
        } else if (haswcs && !haspc && !hascd && oldStyle(cards)) {
            return FitsChan.Encoding.FITS_PC;
        } else if (haswcs && kf(cards, "CROTA%d")) {
            return FitsChan.Encoding.FITS_AIPS;
        } else if (haswcs && kf(cards, "CRVAL%d%0c")) {
            return FitsChan.Encoding.FITS_WCS;
        } else {
            return FitsChan.Encoding.NATIVE;
        }
    }

    /** C's {@code LooksLikeClass}: a DELTAV keyword and a velocity keyword. */
    private static boolean looksLikeClass(FitsCardList cards) {
        return kf(cards, "DELTAV")
                && (kf(cards, "VLSR")
                        || kf(cards, "VELO-OBS")
                        || kf(cards, "VELO-HEL")
                        || kf(cards, "VELO-EAR")
                        || kf(cards, "VELO-LSR"));
    }

    /** C's {@code HasAIPSSpecAxis}: whether a single-digit CTYPE holds an AIPS spectral axis type with a standard of rest. */
    private static boolean hasAipsSpecAxis(FitsCardList cards) {
        FitsCardList.KeyFields k = cards.keyFields("CTYPE%1d", 1);
        if (k.n == 0) {
            return false;
        }
        for (int j = k.lo[0]; j <= k.hi[0]; j++) {
            FitsCard card = cards.firstVisible("CTYPE" + j);
            if (card == null) {
                continue;
            }
            FitsCardValue.Got got;
            try {
                got = FitsCardValue.cnvType(card.value, FitsCardValue.Want.STRING, 10, "");
            } catch (AstException e) {
                continue;
            }
            String[] aips = got == null ? null : isAipsSpectral(got.s, -1);
            if (aips != null && aips[1] != null) {
                return true;
            }
        }
        return false;
    }

    /** The SPECSYS values that VELREF values of 1 to 7 stand for. */
    private static final String[] VELREF_FRAMES = {
        "LSRK", "BARYCENT", "TOPOCENT", "LSRD", "GEOCENTR", "SOURCE", "GALACTOC"
    };

    /**
     * C's {@code IsAIPSSpectral}: the FITS-WCS equivalent of a CTYPE that AIPS uses for a spectral axis.
     *
     * <p>It has the form {@code AAAA} or {@code AAAA-BBB}, where {@code AAAA} is the type of the axis and {@code
     * BBB} the standard of rest. The VELREF keyword also gives the standard of rest, and takes precedence. It is the
     * sum of one of the codes 1 (LSRK), 2 (BARYCENT), 3 (TOPOCENT), 4 (LSRD), 5 (GEOCENTR), 6 (SOURCE) or 7
     * (GALACTOC), or zero if it does not specify a standard of rest, and 256 if a velocity follows the radio
     * definition rather than the optical one.
     *
     * <p>{@code FREQ} and {@code VELO} are also FITS-WCS CTYPE values ({@code VELO} is then a relativistic
     * velocity), so they are only taken to be AIPS values if the standard of rest is specified in one of the AIPS
     * ways. {@code FELO} is used only by AIPS. A {@code VELO} axis is taken to be a radio velocity if there is no
     * VELREF value; WCSLIB takes it to be an optical velocity.
     *
     * @param ctype the CTYPE value; trailing spaces are ignored
     * @param velref the VELREF value, negative if there is none; a value that has no meaning is ignored
     * @return the FITS-WCS CTYPE, and SPECSYS or null if the standard of rest is not known; or null if the CTYPE is
     *     not an AIPS one
     */
    static String[] isAipsSpectral(String ctype, int velref) {
        int nc = FitsCard.chrLen(ctype);
        if (nc != 4 && nc != 8) {
            return null;
        }
        String specsys = null;
        if (nc == 8) {
            // "HEL" is used for the barycentre. codespell:ignore
            // MODERN-JAVA(21): switch expression
            switch (ctype.substring(4, 8)) {
                case "-LSR":
                case "LSRK":
                    specsys = "LSRK";
                    break;
                case "-LSD":
                    specsys = "LSRD";
                    break;
                case "-HEL":
                    specsys = "BARYCENT";
                    break;
                case "-EAR":
                case "-GEO":
                    specsys = "GEOCENTR";
                    break;
                case "-OBS":
                case "-TOP":
                    specsys = "TOPOCENT";
                    break;
                default:
                    return null;
            }
        }

        // The definition of velocity is only used by a VELO axis.
        boolean isvelo = ctype.startsWith("VELO");
        int vref = velref % 256 > VELREF_FRAMES.length || (isvelo && velref >= 512) ? -1 : velref;
        if (vref > 0 && vref % 256 != 0) {
            specsys = VELREF_FRAMES[vref % 256 - 1];
        }

        if (ctype.startsWith("FREQ")) {
            return specsys != null ? new String[] {"FREQ    ", specsys} : null;
        } else if (isvelo) {
            return specsys != null ? new String[] {vref >= 0 && vref < 256 ? "VOPT    " : "VRAD    ", specsys} : null;
        } else if (ctype.startsWith("FELO")) {
            return new String[] {"VOPT-F2W", specsys};
        }
        return null;
    }
}
