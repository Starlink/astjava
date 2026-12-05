/*
 * Copyright (C) 2000-2002 Central Laboratory of the Research Councils
 *
 *  History:
 *    28-SEP-2000 (Peter W. Draper):
 *       Original version.
 */
/*
 * Derived from jniast's uk.ac.starlink.ast.grf.DefaultGrfFontManager, part of starjava, distributed under the
 * GNU Lesser General Public License, version 2.1 or (at your option) any later version.
 * Changes: the font list is guarded by a lock so that threads drawing at once share it safely; generics.
 */
package uk.ac.starlink.ast.grf;

import java.awt.Font;
import java.util.ArrayList;
import java.util.concurrent.locks.ReentrantLock;

/**
 * DefaultGrfFontManager is a singleton class for managing the list of known
 * fonts known to the Grf class. Each font can be associated with its position
 * in the list (hence providing the necessary mapping to an integer), but note
 * that as fonts are removed these values change (so a request to map a Font
 * to an integer should be made immediately) before passing to AST integer. A
 * default font that is generally available is provided with index 0.
 *
 * @author Peter W. Draper
 * @version $Id$
 */
@SuppressWarnings(
        "PMD.ClassWithOnlyPrivateConstructorsShouldBeFinal") // jniast's class has protected fields, so it is not final
public class DefaultGrfFontManager {
    /**
     * Create the single class instance.
     */
    private static final DefaultGrfFontManager INSTANCE = new DefaultGrfFontManager();

    /**
     * Guards the font list, which every {@link DefaultGrf} shares, so that
     * threads drawing at once never see it half changed.
     */
    private final ReentrantLock lock = new ReentrantLock();

    /**
     * Hide the constructor from use.
     */
    private DefaultGrfFontManager() {
        defaultFont = new Font("Lucida Sans", Font.PLAIN, 14);
        fonts.add(defaultFont);
    }

    /**
     * Return reference to the only allowed instance of this class.
     *
     * @return the font manager
     */
    public static DefaultGrfFontManager getReference() {
        return INSTANCE;
    }

    /**
     * The default font (Lucida Sans 14).
     */
    protected Font defaultFont;

    /**
     * List of references to all fonts. The manager's own methods hold its lock while they use the
     * list; a subclass that uses the list directly bypasses it.
     */
    @SuppressWarnings("PMD.LooseCoupling") // jniast declares this protected field as an ArrayList
    protected final ArrayList<Font> fonts = new ArrayList<>();

    /**
     * Get the number of fonts.
     *
     * @return the number of fonts
     */
    public int count() {
        lock.lock();
        try {
            return fonts.size();
        } finally {
            lock.unlock();
        }
    }

    /**
     * Add a font, returns its index.
     *
     * @param font the font to add
     * @return the index of the font
     */
    public int add(Font font) {
        lock.lock();
        try {
            fonts.add(font);
            return fonts.size() - 1;
        } finally {
            lock.unlock();
        }
    }

    /**
     * Remove a font by name, returning its index.
     *
     * @param font the font to remove
     * @return the index the font had, or -1 if it is not removable
     */
    public int remove(Font font) {
        lock.lock();
        try {
            int index = fonts.indexOf(font);
            if (index > 0) {
                fonts.remove(index);
                return index;
            }
            return -1;
        } finally {
            lock.unlock();
        }
    }

    /**
     * Remove a font by index. The default font, at index 0, is never
     * removed.
     *
     * @param index the index of the font to remove
     */
    public void remove(int index) {
        if (index > 0) {
            lock.lock();
            try {
                fonts.remove(index);
            } finally {
                lock.unlock();
            }
        }
    }

    /**
     * Get the index of a known font. If not known return the default font
     * index.
     *
     * @param font the font to look for
     * @return the index of the font, or 0
     */
    public int getIndex(Font font) {
        lock.lock();
        try {
            int index = fonts.indexOf(font);
            if (index != -1) {
                return index;
            }
            return 0;
        } finally {
            lock.unlock();
        }
    }

    /**
     * Get a font by its index. If not known return the default font.
     *
     * @param index the font index
     * @return the font
     */
    public Font getFont(int index) {
        lock.lock();
        try {
            if (index >= 0 && index < fonts.size()) {
                return fonts.get(index);
            }
        } finally {
            lock.unlock();
        }
        return defaultFont;
    }
}
