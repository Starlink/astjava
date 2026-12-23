package uk.ac.starlink.ast;

import java.util.ArrayList;
import java.util.List;
import uk.ac.starlink.ast.internal.pal.Pal;

/**
 * The readers of the STC-X elements that make an Stc (Rust {@code channel/xmlchan/ivoa/stc.rs}):
 * the {@code STCResourceProfile}, {@code SearchLocation}, {@code CatalogEntryLocation}, {@code
 * ObservationLocation} and {@code ObservatoryLocation} elements, each read into the Stc of its
 * class, and the {@code ObsDataLocation} element, an observation location read with the position
 * of its observatory.
 *
 * <p>Each of the first five holds {@code AstroCoordSystem}, {@code AstroCoordArea} and {@code
 * AstroCoords} elements, matched by their {@code ID} and {@code coord_system_id} attributes. The
 * Stc encapsulates the Region of the first {@code AstroCoordArea} whose coordinate system is there,
 * in that system's Frame, or a NullRegion when there is no such {@code AstroCoordArea}; the {@code
 * AstroCoords} elements in the same system give its AstroCoords KeyMaps and the uncertainty of the
 * Region.
 *
 * <p>The observatory position of an {@code ObsDataLocation} is the value of the first {@code
 * AstroCoords} element of its {@code ObservatoryLocation}. A terrestrial position also gives the
 * ObsLon and ObsLat of each spectral and time axis of the observation location.
 */
// C: xmlchan.c StcMetadataReader (:10547-10946), ObsDataLocationReader (:5747-5829) and
// ObservatoryLocationReader (:5831-6029).
//
// A reader's Report( FAILURE ) throws at once, where C goes on with the status set and every later
// call is then a no-op, so the first failure is the one reported either way.
//
// C keeps the index of each element it uses in three KeyMaps keyed by the element's ID, and takes
// the elements back in the order astMapKey gives the keys; the port uses KeyMaps too, whose order
// with SortBy None is the keys' (docs/rust-c-differences.md), where C's is that of its hash table.
final class IvoaStc {

    /** Degrees per radian, C's {@code AST__DR2D}. */
    private static final double DR2D = 57.29577951308232;

    /** The Earth's equatorial radius in metres, C's {@code A0}. */
    private static final double A0 = 6378140.0;

    /** The size of C's buffer for a report message. */
    private static final int BUFF_LEN = 200;

    private IvoaStc() {}

    /**
     * The Stc an STC metadata element describes: an {@code STCResourceProfile}, {@code
     * SearchLocation} or {@code CatalogEntryLocation} element gives the Stc of that class, and an
     * {@code ObservationLocation} or {@code ObservatoryLocation} element an StcObsDataLocation.
     *
     * <p>The Stc encapsulates the Region of the first {@code AstroCoordArea} element whose {@code
     * coord_system_id} names an {@code AstroCoordSystem} element there, in that system's Frame.
     * Without one, and with no {@code AstroCoordArea} at all, it encapsulates a NullRegion in the
     * system of the first {@code AstroCoords} element, or, when there is none, in the first {@code
     * AstroCoordSystem}. The {@code AstroCoords} elements in the system used give the Stc's
     * AstroCoords KeyMaps, moved to the centre of the Region, and the first of them that gives
     * uncertainties gives those of the Region. The element's {@code ID} attribute is the Stc's
     * Ident.
     *
     * <p>Two elements of a kind with the same {@code ID}, more than one {@code AstroCoordArea} or
     * more than one uncertainty, and content that is not one of the three kinds, are warned of.
     *
     * @param chan the XmlChan reading
     * @param elem the element
     * @return the Stc
     * @throws AstException with status {@code AST__BADIN}, through {@link XmlChan#report}, when there
     *     is no usable {@code AstroCoordSystem}, or there are {@code AstroCoordArea} elements but none
     *     in a system that is there, and the errors of the readers of the elements and of making the
     *     Stc
     */
    // C: xmlchan.c StcMetadataReader (:10547-10946).
    static Stc stcMetadataReader(XmlChan chan, XmlElement elem) {
        String stcClass = elem.name;

        // The index within elem of each element used, keyed by its ID.
        // C: :10630-10718.
        KeyMap map1 = new KeyMap();
        KeyMap map2 = new KeyMap();
        KeyMap map3 = new KeyMap();
        for (int i = 0; i < elem.nitem(); i++) {
            XmlElement.Item item = elem.item(i);
            boolean used = true;
            if (item.kind == XmlElement.Item.Kind.ELEMENT) {
                XmlElement child = item.element;
                String name = child.name;
                // C compares the KeyMap chosen with map3; the port keeps whether it is the
                // AstroCoords one.
                KeyMap map;
                boolean coords = false;
                if ("AstroCoordSystem".equals(name)) {
                    map = map1;
                } else if ("AstroCoordArea".equals(name)) {
                    map = map2;
                } else if ("AstroCoords".equals(name)) {
                    map = map3;
                    coords = true;
                } else {
                    map = null;
                    used = false;
                }
                if (map != null) {
                    String id = child.attribute("ID");
                    if (id == null) {
                        id = "";
                        if (!coords) {
                            // C joins two literals with no space between them.
                            chan.report(
                                    elem,
                                    IvoaReader.Severity.WARNING,
                                    "has no ID attribute. Assuminga null ID value"); // codespell:ignore assuminga
                        }
                    }
                    if (map.mapHasKey(id)) {
                        if (!coords) {
                            String buff = IvoaReader.cBuffer(
                                    "contains two or more " + name + " elements with the same ID (\"" + id
                                            + "\"). Only the first one will be used",
                                    BUFF_LEN);
                            chan.report(elem, IvoaReader.Severity.WARNING, buff);
                        } else {
                            chan.report(
                                    elem,
                                    IvoaReader.Severity.WARNING,
                                    "contains two or more AstroCoords elements. Only the first one will be used");
                        }
                    } else {
                        map.mapPut0I(id, i, "");
                    }
                }
            } else {
                used = false;
            }
            if (!used && item.kind != XmlElement.Item.Kind.COMMENT && !item.isWhite()) {
                String buff = IvoaReader.cBuffer(
                        "contains the following which is being ignored: \"" + IvoaReader.quotedItem(item) + "\"",
                        BUFF_LEN);
                chan.report(elem, IvoaReader.Severity.WARNING, buff);
            }
        }

        int nsys = map1.mapSize();
        int narea = map2.mapSize();
        int ncoord = map3.mapSize();

        // The first AstroCoordArea whose AstroCoordSystem is there.
        // C: :10720-10762.
        XmlElement acs = null;
        XmlElement aca = null;
        String id = "";
        for (int j = 0; j < narea; j++) {
            aca = childAt(elem, map2, map2.mapKey(j));
            id = aca.attribute("coord_system_id");
            if (id == null) {
                id = "";
                chan.report(
                        aca,
                        IvoaReader.Severity.WARNING,
                        "has no coord_system_id attribute. Assuming a null coord_system_id value");
            }
            if (map1.mapHasKey(id)) {
                acs = childAt(elem, map1, id);
                break;
            } else {
                String buff = IvoaReader.cBuffer(
                        "refers to an AstroCoordSystem with ID \"" + id + "\", but no such AstroCoordSystem is "
                                + "available within the parent " + stcClass,
                        BUFF_LEN);
                chan.report(aca, IvoaReader.Severity.WARNING, buff);
            }
        }

        // Without a matching pair, a NullRegion in the system of the first AstroCoords, or of the
        // first AstroCoordSystem.
        // C: :10764-10822.
        if (acs == null) {
            aca = null;
            if (narea > 0) {
                chan.report(
                        elem,
                        IvoaReader.Severity.WARNING,
                        "does not contain a pair of matching AstroCoordArea and AstroCoordSystem tags");
            } else if (ncoord > 0) {
                XmlElement aco = childAt(elem, map3, map3.mapKey(0));
                id = aco.attribute("coord_system_id");
                if (id == null) {
                    id = "";
                    chan.report(
                            aco,
                            IvoaReader.Severity.WARNING,
                            "has no coord_system_id attribute. Assuming a null coord_system_id value");
                }
                if (map1.mapHasKey(id)) {
                    acs = childAt(elem, map1, id);
                } else {
                    throw chan.fail(aco, "no corresponding AstroCoordSystem found");
                }
            } else if (nsys > 0) {
                acs = childAt(elem, map1, map1.mapKey(0));
            } else {
                throw chan.fail(elem, "no usable content found");
            }
        }

        // C: :10824-10834.
        if (acs == null) {
            throw chan.fail(elem, "does not contain a usable AstroCoordSystem");
        }
        if (narea > 1) {
            chan.report(
                    elem, IvoaReader.Severity.WARNING, "contains more than one AstroCoordArea. Only one will be used");
        }

        Frame frm = IvoaFrames.astroCoordSystemReader(chan, acs);

        // The uncertainties of the first AstroCoords in the system that gives any, and the ancillary
        // KeyMaps of all of them.
        // C: :10836-10892.
        boolean gotunc = false;
        boolean reported = false;
        Region[] uncs = new Region[4];
        List<KeyMap> ancList = new ArrayList<>();
        for (int j = 0; j < ncoord; j++) {
            XmlElement aco = childAt(elem, map3, map3.mapKey(j));
            String ido = aco.attribute("coord_system_id");
            if (id.equals(ido)) {
                Region[] tuncs = new Region[4];
                KeyMap[] ancillary = new KeyMap[1];
                if (IvoaCoords.astroCoordsReader(chan, aco, frm, tuncs, ancillary)) {
                    if (!gotunc) {
                        uncs = tuncs;
                        gotunc = true;
                    } else if (!reported) {
                        chan.report(
                                elem,
                                IvoaReader.Severity.WARNING,
                                "contains more than one specification of the coordinate uncertainties. Only the "
                                        + "first will be used");
                        reported = true;
                    }
                }
                if (ancillary[0] != null) {
                    ancList.add(ancillary[0]);
                }
            }
        }
        KeyMap[] ancs = ancList.toArray(new KeyMap[0]);

        // C: :10894-10900.
        Region region = IvoaCoordArea.astroCoordAreaReader(chan, aca, frm, uncs, ancs);
        IvoaCoords.reCentreAnc(region, ancs);

        // C: :10902-10925.
        Stc stc;
        switch (stcClass) {
            case "STCResourceProfile":
                stc = new StcResourceProfile(region, ancs);
                break;
            case "SearchLocation":
                stc = new StcSearchLocation(region, ancs);
                break;
            case "CatalogEntryLocation":
                stc = new StcCatalogEntryLocation(region, ancs);
                break;
            case "ObservationLocation":
            case "ObservatoryLocation":
                stc = new StcObsDataLocation(region, ancs);
                break;
            default:
                throw Ast.err(
                        AstException.AST__INTER,
                        "astRead(XmlChan): StcMetadataReader knows nothing about the " + stcClass
                                + " class (internal AST programming error).");
        }

        String ident = elem.attribute("ID");
        if (ident != null) {
            stc.setIdent(ident);
        }
        return stc;
    }

    /** The element of {@code elem}'s content at the index {@code map} holds under {@code key}. */
    // C: astMapGet0I( map, key, &i ) of a key the map holds, then astXmlGetItem( elem, i ), an item
    // stored because it is an element.
    private static XmlElement childAt(XmlElement elem, KeyMap map, String key) {
        Integer i = map.mapGet0I(key);
        XmlElement.Item item = i == null ? null : elem.item(i);
        if (item != null && item.kind == XmlElement.Item.Kind.ELEMENT) {
            return item.element;
        } else {
            throw Ast.err(
                    AstException.AST__INTER,
                    "StcMetadataReader(XmlChan): No element is stored under \"" + key
                            + "\" (internal AST programming error).");
        }
    }

    /**
     * The StcObsDataLocation an {@code ObsDataLocation} element describes: its {@code
     * ObservationLocation} read as an Stc, holding the position its {@code ObservatoryLocation}
     * gives. A terrestrial observatory position also becomes the ObsLon and ObsLat of the spectral
     * and time axes of the Stc.
     *
     * @param chan the XmlChan reading
     * @param elem the element
     * @return the StcObsDataLocation
     * @throws AstException with status {@code AST__BADIN}, through {@link XmlChan#report}, when the
     *     element does not hold one of each, and the errors of reading them
     */
    // C: xmlchan.c ObsDataLocationReader (:5747-5829).
    static StcObsDataLocation obsDataLocationReader(XmlChan chan, XmlElement elem) {
        String[] names = {"ObservatoryLocation", "ObservationLocation"};
        IvoaScan scan = IvoaReader.scanIvoaElement(chan, elem, names, new int[] {1, 1}, new int[] {1, 1});
        StcObsDataLocation stc =
                obsDataLocation(stcMetadataReader(chan, scan.get(1).get(0)));
        PointList obs = observatoryLocationReader(chan, scan.get(0).get(0), stc);
        stc.setObs(obs);
        return stc;
    }

    /** The StcObsDataLocation {@link #stcMetadataReader} makes from an observation or observatory location. */
    private static StcObsDataLocation obsDataLocation(Stc stc) {
        if (stc instanceof StcObsDataLocation) {
            return (StcObsDataLocation) stc;
        } else {
            throw Ast.err(
                    AstException.AST__INTER,
                    "ObsDataLocationReader(XmlChan): An observation location was read as a " + stc.astClass()
                            + " (internal AST programming error).");
        }
    }

    /**
     * The observatory position an {@code ObservatoryLocation} element gives: the value of its first
     * {@code AstroCoords} element, a PointList, with the error of that element as its uncertainty.
     *
     * <p>When the position is in a Frame of Domain {@code GEO_D} (geodetic) or {@code GEO_C}
     * (geocentric, converted to geodetic, at sea level on the equator of a spherical Earth), the
     * geodetic longitude and latitude become the ObsLon and ObsLat of each SpecFrame and TimeFrame
     * axis of {@code obs}; a {@code GEO_C} Frame of the position is relabelled as geodetic.
     *
     * @throws AstException with status {@code AST__BADIN}, through {@link XmlChan#report}, when the
     *     element gives no position, {@code AST__INTER} when the position is not a PointList, and the
     *     errors of reading the element and of setting the attributes
     */
    // C: xmlchan.c ObservatoryLocationReader (:5831-6029). The PointList is the one the KeyMap copy
    // astGetStcCoord gives holds, as C's astMapGet0A gives a clone of it, and the Frame of
    // astRegTransform is the current Frame of its FrameSet, so the relabelling changes it.
    private static PointList observatoryLocationReader(XmlChan chan, XmlElement elem, StcObsDataLocation obs) {
        Stc stc = stcMetadataReader(chan, elem);

        // C: :5905-5930.
        AstObject found;
        if (stc.getStcNCoord() == 0) {
            throw chan.fail(elem, "contains no observatory position");
        } else {
            KeyMap km = stc.stcCoord(1);
            AstObject[] out = new AstObject[1];
            if (!km.mapGet0A(Stc.AST__STCVALUE, out)) {
                throw chan.fail(elem, "contains no observatory position");
            }
            found = out[0];
            if (km.mapGet0A(Stc.AST__STCERROR, out)) {
                ((Region) found).setUnc((Region) out[0]);
            }
        }

        // C: :5932-5938.
        PointList pl;
        if (found instanceof PointList) {
            pl = (PointList) found;
        } else {
            throw Ast.err(
                    AstException.AST__INTER,
                    "ObservatoryLocationReader(XmlChan): The observatory location is described by a " + found.astClass()
                            + " rather than a PointList (internal AST programming error).");
        }

        // C: :5940-5977.
        double[][] ptr = pl.regTransform(null, true);
        Frame frm = pl.regFrame();
        int nax = frm.getNaxes();
        double lon = AstObject.AST__BAD;
        double lat = AstObject.AST__BAD;
        double lambda = AstObject.AST__BAD;
        double phi = AstObject.AST__BAD;
        int[] paxis = new int[1];
        for (int i = 0; i < nax; i++) {
            Frame pfrm = frm.primaryFrame(i + 1, paxis);
            String dom = pfrm.getDomain();
            if ("GEO_C".equals(dom)) {
                if (lon == AstObject.AST__BAD) {
                    lon = ptr[i][0];
                    pfrm.setLabel(1, "Geodetic longitude");
                } else {
                    lat = ptr[i][0];
                    pfrm.setLabel(2, "Geodetic latitude");
                    pfrm.setDomain("GEO_D");
                }
            } else if ("GEO_D".equals(dom)) {
                if (lambda == AstObject.AST__BAD) {
                    lambda = ptr[i][0];
                } else {
                    phi = ptr[i][0];
                }
            }
        }

        // A geocentric position, converted to geodetic.
        // C: :5979-5995.
        if (lon != AstObject.AST__BAD) {
            double[] pos = Pal.dcs2c(lon, lat);
            pos[0] *= A0;
            pos[1] *= A0;
            pos[2] *= A0;
            // C ignores the status of eraGc2gd, which fails only for an unknown ellipsoid; WGS84 is
            // known.
            double[] geo = Pal.gc2gd(pos);
            if (geo == null) {
                throw Ast.err(
                        AstException.AST__INTER,
                        "ObservatoryLocationReader(XmlChan): eraGc2gd failed for the WGS84 ellipsoid "
                                + "(internal AST programming error).");
            }
            lambda = geo[0];
            phi = geo[1];
        }

        // C: :5997-6016. frame.c SetAttrib reads the values back in degrees.
        if (lambda != AstObject.AST__BAD) {
            Frame obsFrm = obs.regFrame();
            int onax = obs.getNaxes();
            for (int i = 0; i < onax; i++) {
                Frame pfrm = obsFrm.primaryFrame(i + 1, paxis);
                if (pfrm instanceof SpecFrame || pfrm instanceof TimeFrame) {
                    IvoaCoordArea.regSetAttrib(obs, "ObsLon(" + (i + 1) + ")=" + IvoaCoordArea.fmtG(lambda * DR2D));
                    IvoaCoordArea.regSetAttrib(obs, "ObsLat(" + (i + 1) + ")=" + IvoaCoordArea.fmtG(phi * DR2D));
                }
            }
        }
        return pl;
    }
}
