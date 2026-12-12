package uk.ac.starlink.ast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The sub-elements of an element that {@link IvoaReader#scanIvoaElement} found, by the index of the
 * name, or set of names, they were found under (Rust {@code ivoa::IvoaScan}).
 */
// C: xmlchan.c IVOAScan, which ScanIVOAElement (:9077) makes; it is a Java object, so FreeIVOAScan
// (:4648) has no counterpart.
final class IvoaScan {

    /** The elements found under each name, in document order. */
    private final List<List<XmlElement>> el;

    /** A scan of {@code n} names, each with no elements found yet. */
    IvoaScan(int n) {
        el = new ArrayList<>(n);
        for (int j = 0; j < n; j++) {
            el.add(new ArrayList<>());
        }
    }

    /** Adds {@code elem} to those found under name {@code j}. */
    void add(int j, XmlElement elem) {
        el.get(j).add(elem);
    }

    /** The elements found under name {@code i}, in document order. */
    List<XmlElement> get(int i) {
        return Collections.unmodifiableList(el.get(i));
    }

    /** The number of elements found under name {@code i}. */
    int count(int i) {
        return el.get(i).size();
    }
}
