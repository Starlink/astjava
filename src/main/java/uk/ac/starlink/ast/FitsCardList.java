package uk.ac.starlink.ast;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The ordered list of a FitsChan's cards, with the current card.
 *
 * <p>C keeps a pointer to the current card, or NULL at end-of-file, and its public functions skip
 * cards a read has consumed. Here the current card is {@link #position()}, an index into the list,
 * which still holds the consumed cards; the length of the list is end-of-file.
 *
 * <p>Ported from Rust {@code fitschan/card_list.rs}.
 */
final class FitsCardList {

    /** Which of C's two "new card" flags {@link #fixNew} acts on (fitschan.c:1652-1653). */
    enum NewScope {
        /** C's {@code NEW1}: cards added anywhere in the current write. */
        WRITE,
        /** C's {@code NEW2}: cards added during the current axis-description pass. */
        VERSION
    }

    /** The integer fields C's {@code KeyFields} finds. */
    static final class KeyFields {
        /** The number of cards matching. */
        final int n;

        /** The lowest value of each field. */
        final int[] lo;

        /** The highest value of each field. */
        final int[] hi;

        KeyFields(int n, int[] lo, int[] hi) {
            this.n = n;
            this.lo = lo;
            this.hi = hi;
        }
    }

    /** A card's keyword and the number of cards with it before it. */
    static final class Occurrence {
        final String keyword;
        final int n;

        Occurrence(String keyword, int n) {
            this.keyword = keyword;
            this.n = n;
        }
    }

    private final List<FitsCard> list = new ArrayList<>();

    private int pos;

    /** Keywords recorded as consumed by the current read pass (C's {@code MarkCard} of a read). */
    private List<String> consumedNames = new ArrayList<>();

    /** The keywords {@link #setTranslation} has written while recording, or null. */
    private List<String> writtenNames;

    /** Whether cards added now are flagged new, C's {@code mark_new}. */
    private boolean markNew;

    /**
     * Copies of the cards a write replaced while marking cards new, most recent last, so that a
     * failed write can put them back: C's {@code replaced_cards}, which C keeps for each thread and
     * this list for each FitsChan, as the Rust port keeps it.
     */
    private final List<ReplacedCard> replaced = new ArrayList<>();

    /** A card a write replaced, and which "new" flags its replacement still carries (C's {@code ReplacedCard}). */
    private static final class ReplacedCard {
        final FitsCard card;
        boolean pendingWrite = true;
        boolean pendingVersion = true;

        ReplacedCard(FitsCard card) {
            this.card = card;
        }
    }

    /** An empty list. */
    FitsCardList() {}

    /** A deep copy: the same cards, each with its own flags, and the same current card. */
    FitsCardList copy() {
        FitsCardList c = new FitsCardList();
        for (FitsCard card : list) {
            c.list.add(card.copy());
        }
        c.pos = pos;
        c.consumedNames = new ArrayList<>(consumedNames);
        c.writtenNames = writtenNames == null ? null : new ArrayList<>(writtenNames);
        c.markNew = markNew;
        return c;
    }

    /** The cards, consumed ones included, in order; the list is live. */
    List<FitsCard> cards() {
        return list;
    }

    /** The number of cards, consumed ones included. */
    int len() {
        return list.size();
    }

    /** Whether there are no cards. */
    boolean isEmpty() {
        return list.isEmpty();
    }

    /** A list of copies of the cards {@code from} to {@code to} inclusive, leaving out consumed ones. */
    FitsCardList subList(int from, int to) {
        FitsCardList out = new FitsCardList();
        for (FitsCard card : list.subList(from, to + 1)) {
            if (!card.isConsumed()) {
                out.list.add(card.copy());
            }
        }
        return out;
    }

    /** Appends a card. */
    void push(FitsCard card) {
        list.add(card);
    }

    /**
     * Inserts a block of cards in front of the current card, in order, and leaves that card current
     * (C's {@code InsCard}, one card at a time).
     */
    void insertAtCurrent(List<FitsCard> block) {
        int at = Math.min(pos, list.size());
        list.addAll(at, block);
        pos = at + block.size();
    }

    /**
     * Inserts a block of {@code ASTWARN} cards holding {@code text} in front of the current card,
     * as C's {@code Warn} (fitschan.c:35184) does: a blank card, one card per line of the text
     * wrapped at about 60 characters, and another blank card, each a string-valued {@code ASTWARN}
     * keyword inserted as {@code astSetFitsS} with no overwrite inserts it, so the current card stays
     * current. The block is not added if the same block of adjacent cards is already present
     * (fitschan.c:35189-35247).
     */
    void pushAstwarn(String text) {
        List<String> lines = FitsCard.wrapWarningText(text);
        if (lines.isEmpty() || astwarnBlockExists(lines)) {
            return;
        }
        List<FitsCard> block = new ArrayList<>(lines.size() + 2);
        block.add(astwarn(" "));
        for (String line : lines) {
            block.add(astwarn(line));
        }
        block.add(astwarn(" "));
        insertAtCurrent(block);
    }

    /** An {@code ASTWARN} card, flagged new during a write so that a failed write removes it. */
    private FitsCard astwarn(String s) {
        FitsCard c = new FitsCard("ASTWARN", FitsCard.Value.ofString(s), null);
        if (markNew) {
            c.flags.newWrite = true;
            c.flags.newVersion = true;
        }
        return c;
    }

    private static boolean isAstwarnHolding(FitsCard card, String want) {
        return FitsCard.equalsIgnoreAsciiCase("ASTWARN", card.keyword)
                && card.value.kind == FitsCard.Kind.STRING
                && card.value.s.equals(want);
    }

    /**
     * Whether the list holds {@code lines} as a run of adjacent {@code ASTWARN} cards: C's {@code
     * Warn} searches for the first line, then needs each later one on the next card.
     */
    private boolean astwarnBlockExists(List<String> lines) {
        for (int start = 0; start < list.size(); start++) {
            if (!isAstwarnHolding(list.get(start), lines.get(0))) {
                continue;
            }
            boolean all = true;
            for (int k = 1; k < lines.size() && all; k++) {
                int idx = start + k;
                all = idx < list.size() && isAstwarnHolding(list.get(idx), lines.get(k));
            }
            if (all) {
                return true;
            }
        }
        return false;
    }

    /**
     * Stores a card as {@code astPutFits} stores one: inserted in front of the current card, or
     * with {@code overwrite} replacing it, whatever its keyword, a card with no comment then taking
     * the comment of the card replaced; at end-of-file it is appended. The card after it is then
     * current (fitschan.c:25613).
     */
    void put(FitsCard card, boolean overwrite) {
        if (overwrite && (card.comment == null || FitsCard.isBlank(card.comment))) {
            FitsCard cur = current();
            String com = cur == null ? null : cur.cComment();
            com = com == null ? null : FitsCard.trim(com);
            card.comment = com == null || com.isEmpty() ? null : com;
        }
        insCard(card, overwrite);
    }

    /** The first card not consumed with {@code keyword}, ignoring case, or null. */
    FitsCard find(String keyword) {
        for (FitsCard c : list) {
            if (!c.isConsumed() && FitsCard.equalsIgnoreAsciiCase(c.keyword, keyword)) {
                return c;
            }
        }
        return null;
    }

    /**
     * Searches forward from the current card, consumed cards included, for one with {@code
     * keyword}; if one is found, the card after it becomes current. Null if there is none, leaving
     * the current card unchanged.
     */
    FitsCard findNext(String keyword) {
        for (int k = pos; k < list.size(); k++) {
            if (FitsCard.equalsIgnoreAsciiCase(list.get(k).keyword, keyword)) {
                pos = k + 1;
                return list.get(k);
            }
        }
        return null;
    }

    /** {@link #findNext}, passing over cards a read has consumed. */
    FitsCard findNextVisible(String keyword) {
        for (int k = pos; k < list.size(); k++) {
            FitsCard c = list.get(k);
            if (!c.isConsumed() && FitsCard.equalsIgnoreAsciiCase(c.keyword, keyword)) {
                pos = k + 1;
                return c;
            }
        }
        return null;
    }

    /** The integer value of the first card with {@code keyword} (a float truncated), or null. */
    Long getInt(String keyword) {
        FitsCard c = find(keyword);
        if (c == null) {
            return null;
        }
        switch (c.value.kind) {
            case INT:
            case KINT:
                return c.value.i;
            case FLOAT:
                return (long) c.value.d;
            default:
                return null;
        }
    }

    /**
     * The floating value of the first card with {@code keyword}, converted as {@code astGetFitsF}
     * converts it (C's {@code CnvType}); null if there is no such card or it does not convert.
     */
    Double getFloat(String keyword) {
        FitsCard c = find(keyword);
        if (c == null) {
            return null;
        }
        try {
            FitsCardValue.Got g = FitsCardValue.cnvType(c.value, FitsCardValue.Want.FLOAT, 0, c.keyword);
            return g == null ? null : g.d;
        } catch (AstException e) {
            return null;
        }
    }

    /** The string value of the first card with {@code keyword}, or null. */
    String getString(String keyword) {
        FitsCard c = find(keyword);
        return (c != null && c.value.kind == FitsCard.Kind.STRING) ? c.value.s : null;
    }

    /** The logical value of the first card with {@code keyword}, or null. */
    Boolean getLogical(String keyword) {
        FitsCard c = find(keyword);
        return (c != null && c.value.kind == FitsCard.Kind.LOGICAL) ? (Boolean) c.value.b : null;
    }

    // ------------------------------------------------------------------
    // Consumption by a read (C's USED cards)
    // ------------------------------------------------------------------

    /** Records {@code keyword} as consumed by the current read pass. */
    void recordConsumed(String keyword) {
        consumedNames.add(keyword);
    }

    /** {@link #getFloat}, recording the keyword as consumed when a card is found. */
    Double getFloatMarked(String keyword) {
        Double v = getFloat(keyword);
        if (v != null) {
            recordConsumed(keyword);
        }
        return v;
    }

    /** {@link #getString}, recording the keyword as consumed when a card is found. */
    String getStringMarked(String keyword) {
        String v = getString(keyword);
        if (v != null) {
            recordConsumed(keyword);
        }
        return v;
    }

    /**
     * The string with trailing blanks and non-printing characters removed, as C's {@code WcsFcRead}
     * strips every string it stores in a FitsStore (fitschan.c:37035), or null for null.
     */
    static String stripWcsStoreString(String value) {
        return value == null ? null : value.substring(0, FitsCard.chrLen(value));
    }

    // ------------------------------------------------------------------
    // The values C's WcsFcRead stores in a FitsStore
    // ------------------------------------------------------------------

    /**
     * The value C's {@code WcsFcRead} stores for {@code keyword}: it visits the cards not consumed
     * in order, and stores the value of each card with that keyword that {@code CnvValue} converts
     * to {@code want}, so that a later card replaces an earlier one's value, while a card whose
     * value does not convert stores nothing (fitschan.c:37357-37373). Null if no card converts.
     */
    private FitsCardValue.Got lastConverted(String keyword, FitsCardValue.Want want, int fitsrnd) {
        FitsCardValue.Got got = null;
        for (FitsCard c : list) {
            if (!c.isConsumed() && FitsCard.equalsIgnoreAsciiCase(c.keyword, keyword)) {
                FitsCardValue.Got g;
                try {
                    g = FitsCardValue.cnvType(c.value, want, fitsrnd, c.keyword);
                } catch (AstException e) {
                    // A card with no value; the sweep of the cards reports it.
                    g = null;
                }
                if (g != null) {
                    got = g;
                }
            }
        }
        return got;
    }

    /**
     * The floating value C's {@code WcsFcRead} stores for {@code keyword}, or null. A bad value is
     * null too, as C's {@code GetItem} gives {@code AST__BAD} for a keyword that is not stored.
     */
    Double getStoredFloat(String keyword) {
        FitsCardValue.Got g = lastConverted(keyword, FitsCardValue.Want.FLOAT, 0);
        return g == null || g.d == AstObject.AST__BAD ? null : g.d;
    }

    /**
     * The string value C's {@code WcsFcRead} stores for {@code keyword}, or null; {@code fitsrnd}
     * is the FitsChan's FitsRounding, which shapes the text of a floating value.
     */
    String getStoredString(String keyword, int fitsrnd) {
        FitsCardValue.Got g = lastConverted(keyword, FitsCardValue.Want.STRING, fitsrnd);
        return g == null ? null : g.s;
    }

    /** {@link #getStoredFloat}, recording the keyword as consumed when it has a value, even a bad one. */
    Double getStoredFloatMarked(String keyword) {
        if (lastConverted(keyword, FitsCardValue.Want.FLOAT, 0) != null) {
            recordConsumed(keyword);
        }
        return getStoredFloat(keyword);
    }

    /** {@link #getStoredString}, recording the keyword as consumed when a value is stored. */
    String getStoredStringMarked(String keyword, int fitsrnd) {
        String v = getStoredString(keyword, fitsrnd);
        if (v != null) {
            recordConsumed(keyword);
        }
        return v;
    }

    /**
     * The comment C's {@code WcsFcRead} stores for a CTYPE keyword: that of the last card not
     * consumed with {@code keyword} and a comment, whether or not its value converts
     * (fitschan.c:36848-36860), since {@code SetItemC} ignores a card with none; null if there is
     * none.
     */
    String getStoredComment(String keyword) {
        String com = null;
        for (FitsCard c : list) {
            if (!c.isConsumed() && FitsCard.equalsIgnoreAsciiCase(c.keyword, keyword) && c.cComment() != null) {
                com = c.cComment();
            }
        }
        return com;
    }

    /** {@link #find}, recording the keyword as consumed when a card is found. */
    FitsCard findMarked(String keyword) {
        FitsCard c = find(keyword);
        if (c != null) {
            recordConsumed(keyword);
        }
        return c;
    }

    /** Starts recording the keywords {@link #setTranslation} writes. */
    void recordWrites() {
        writtenNames = new ArrayList<>();
    }

    /** The keywords written since {@link #recordWrites}, which stops recording. */
    List<String> takeWrittenNames() {
        List<String> names = writtenNames == null ? new ArrayList<>() : writtenNames;
        writtenNames = null;
        return names;
    }

    private void noteWritten(String keyword) {
        if (writtenNames != null) {
            writtenNames.add(FitsCard.upperAscii(keyword));
        }
    }

    /** The keywords recorded as consumed this pass, which are forgotten. */
    List<String> takeConsumedNames() {
        List<String> names = consumedNames;
        consumedNames = new ArrayList<>();
        return names;
    }

    /** Whether a read may mark {@code c}: neither used nor retained. */
    private static boolean markable(FitsCard c) {
        return c.flags.consumption != FitsCard.Consumption.USED && !c.flags.retained;
    }

    /**
     * Marks the first card with {@code keyword} that is neither used nor retained as provisionally
     * used, C's {@code MarkCard} (fitschan.c:23098); nothing if there is none.
     */
    void markCard(String keyword) {
        for (FitsCard c : list) {
            if (FitsCard.equalsIgnoreAsciiCase(c.keyword, keyword) && markable(c)) {
                c.flags.consumption = FitsCard.Consumption.PROVISIONAL;
                return;
            }
        }
    }

    /** Marks every card with {@code keyword} that is neither used nor retained, C's {@code MarkAllCards}. */
    void markAllCards(String keyword) {
        for (FitsCard c : list) {
            if (FitsCard.equalsIgnoreAsciiCase(c.keyword, keyword) && markable(c)) {
                c.flags.consumption = FitsCard.Consumption.PROVISIONAL;
            }
        }
    }

    /** Marks the card at {@code index} as provisionally used, unless it is used or retained. */
    void markAt(int index) {
        if (index >= 0 && index < list.size() && markable(list.get(index))) {
            list.get(index).flags.consumption = FitsCard.Consumption.PROVISIONAL;
        }
    }

    /**
     * Validates and marks the AST banner block next to the card at {@code index}, C's {@code
     * ComBlock} (fitschan.c:7972): {@code incr} -1 scans back from the card before it (delimiter
     * '+'), 1 forward from the card after it (delimiter '-'). A block is complete when every card is
     * a COMMENT whose text starts and ends with {@code AST}, ending with a card whose interior is
     * only the delimiter and spaces. Nothing is marked unless the whole block is valid.
     *
     * @return whether the block is valid
     */
    boolean markComBlock(int index, int incr) {
        char del = incr == 1 ? '-' : '+';
        List<Integer> found = new ArrayList<>();
        int k = index;
        while (true) {
            k += incr;
            if (k < 0 || k >= list.size()) {
                return false;
            }
            FitsCard c = list.get(k);
            if (c.value.kind != FitsCard.Kind.COMMENT) {
                return false;
            }
            String t = FitsCard.trimEnd(c.value.s);
            if (t.length() < 6 || !t.startsWith("AST") || !t.endsWith("AST")) {
                return false;
            }
            found.add(k);
            boolean onlyDel = true;
            for (int j = 3; j < t.length() - 3; j++) {
                char ch = t.charAt(j);
                if (ch != del && ch != ' ') {
                    onlyDel = false;
                    break;
                }
            }
            if (onlyDel) {
                break;
            }
        }
        for (int idx : found) {
            markAt(idx);
        }
        return true;
    }

    /** Makes every card available again, as C's {@code FixUsed} with {@code reset} does. */
    void resetUsed() {
        for (FitsCard c : list) {
            c.flags.consumption = FitsCard.Consumption.FREE;
        }
    }

    /**
     * Resolves provisional use after a read, C's {@code FixUsed} (fitschan.c:16488): with {@code
     * promote} provisional cards become used, otherwise free again; with {@code remove} (a NATIVE
     * read) they are deleted instead, a deleted current card passing currency to the next card
     * kept, as C's {@code DeleteCard} does.
     */
    void fixUsed(boolean promote, boolean remove) {
        if (remove) {
            int before = 0;
            int lim = Math.min(pos, list.size());
            for (int k = 0; k < lim; k++) {
                if (list.get(k).flags.consumption != FitsCard.Consumption.PROVISIONAL) {
                    before++;
                }
            }
            list.removeIf(c -> c.flags.consumption == FitsCard.Consumption.PROVISIONAL);
            pos = before;
        } else {
            FitsCard.Consumption target = promote ? FitsCard.Consumption.USED : FitsCard.Consumption.FREE;
            for (FitsCard c : list) {
                if (c.flags.consumption == FitsCard.Consumption.PROVISIONAL) {
                    c.flags.consumption = target;
                }
            }
        }
        pos = Math.min(pos, list.size());
    }

    /** Retains the first card with {@code keyword}; whether there was one. */
    boolean setProtected(String keyword) {
        for (FitsCard c : list) {
            if (FitsCard.equalsIgnoreAsciiCase(c.keyword, keyword)) {
                c.flags.retained = true;
                return true;
            }
        }
        return false;
    }

    /** Records {@code keyword} as consumed, then deletes the first card with it. */
    boolean deleteConsumed(String keyword) {
        recordConsumed(keyword);
        return delete(keyword);
    }

    /**
     * Deletes the first card with {@code keyword}, passing over translations, which are not in the
     * header; whether there was one.
     */
    boolean delete(String keyword) {
        for (int idx = 0; idx < list.size(); idx++) {
            FitsCard c = list.get(idx);
            if (!c.flags.translation && FitsCard.equalsIgnoreAsciiCase(c.keyword, keyword)) {
                list.remove(idx);
                if (pos > idx && pos > 0) {
                    pos--;
                }
                return true;
            }
        }
        return false;
    }

    /** Deletes the card at the current position; nothing at end-of-file. */
    void deleteAtPosition() {
        if (pos < list.size()) {
            list.remove(pos);
        }
    }

    /** Moves to the first card, consumed or not. */
    void rewind() {
        pos = 0;
    }

    /** Sets the position, at most end-of-file ({@link Integer#MAX_VALUE} is end-of-file). */
    void setPosition(int position) {
        pos = Math.min(position, list.size());
    }

    /** The current position. */
    int position() {
        return pos;
    }

    /** The position of {@code card}, this very card, or end-of-file if the list does not hold it. */
    // A card is found by identity, as C holds a pointer to it.
    @SuppressWarnings("PMD.CompareObjectsWithEquals")
    int indexOf(FitsCard card) {
        for (int k = 0; k < list.size(); k++) {
            if (list.get(k) == card) {
                return k;
            }
        }
        return list.size();
    }

    /**
     * The keyword of the card at {@code index} and how many cards with it precede it, by which
     * {@link #occurrenceIndex} finds it again after other cards change; null at end-of-file.
     */
    Occurrence cardOccurrence(int index) {
        if (index < 0 || index >= list.size()) {
            return null;
        }
        String keyword = list.get(index).keyword;
        int n = 0;
        for (int k = 0; k < index; k++) {
            if (list.get(k).keyword.equals(keyword)) {
                n++;
            }
        }
        return new Occurrence(keyword, n);
    }

    /** The index of the card with {@code keyword} preceded by {@code n} others with it, or -1. */
    int occurrenceIndex(String keyword, int n) {
        int seen = 0;
        for (int k = 0; k < list.size(); k++) {
            if (list.get(k).keyword.equals(keyword)) {
                if (seen == n) {
                    return k;
                }
                seen++;
            }
        }
        return -1;
    }

    /** Flags every card added from now on as new, C's {@code mark_new = 1} at the start of a write. */
    void beginMarkingNew() {
        markNew = true;
    }

    /** Stops flagging added cards as new. */
    void endMarkingNew() {
        markNew = false;
    }

    /**
     * Resolves the cards flagged new, C's {@code FixNew}: first the cards they replaced are dealt
     * with ({@link #fixReplaced}); then with {@code remove} the flagged cards are deleted,
     * otherwise the flag is cleared. When a card is removed the list is left at end-of-file, and
     * otherwise the position is kept.
     */
    void fixNew(NewScope scope, boolean remove) {
        fixReplaced(scope == NewScope.WRITE, scope == NewScope.VERSION, remove);
        if (remove) {
            int before = list.size();
            list.removeIf(c -> scope == NewScope.WRITE ? c.flags.newWrite : c.flags.newVersion);
            if (list.size() != before) {
                pos = list.size();
                return;
            }
        } else {
            for (FitsCard c : list) {
                if (scope == NewScope.WRITE) {
                    c.flags.newWrite = false;
                } else {
                    c.flags.newVersion = false;
                }
            }
        }
        pos = Math.min(pos, list.size());
    }

    /**
     * C's {@code FixReplaced}: deals with the cards replaced by cards that carry the {@code write}
     * (C's NEW1) or {@code version} (NEW2) flag, most recent first. With {@code restore} the
     * replacement, the first card with the keyword that carries the flag, is changed back into the
     * card it replaced; if no card holds the keyword any more, the card is appended at the end;
     * if cards hold the keyword but none carries the flag, the card was not in fact replaced and
     * nothing is put back. Without {@code restore} the replacement is only noted as no longer
     * carrying the flag. A copy whose replacement carries neither flag is forgotten. The current
     * card is left as it was.
     */
    void fixReplaced(boolean write, boolean version, boolean restore) {
        boolean atEnd = pos >= list.size();
        for (int i = replaced.size() - 1; i >= 0; i--) {
            ReplacedCard rep = replaced.get(i);
            if (!((write && rep.pendingWrite) || (version && rep.pendingVersion))) {
                continue;
            }
            if (restore) {
                int nkey = 0;
                int newcard = -1;
                for (int k = 0; k < list.size(); k++) {
                    FitsCard c = list.get(k);
                    if (c.keyword.equals(rep.card.keyword)) {
                        nkey++;
                        if ((write && c.flags.newWrite) || (version && c.flags.newVersion)) {
                            newcard = k;
                            break;
                        }
                    }
                }
                if (newcard >= 0) {
                    list.set(newcard, rep.card.copy());
                } else if (nkey == 0) {
                    list.add(rep.card.copy());
                }
                rep.pendingWrite = false;
                rep.pendingVersion = false;
            } else {
                if (write) {
                    rep.pendingWrite = false;
                }
                if (version) {
                    rep.pendingVersion = false;
                }
            }
            if (!rep.pendingWrite && !rep.pendingVersion) {
                replaced.remove(i);
            }
        }
        if (atEnd) {
            pos = list.size();
        }
    }

    // ------------------------------------------------------------------
    // The current card, as C's FitsChan models it
    // ------------------------------------------------------------------

    private boolean hidden(int k) {
        return list.get(k).isConsumed();
    }

    /** The current card, or null at end-of-file. */
    FitsCard current() {
        return pos < list.size() ? list.get(pos) : null;
    }

    /**
     * C's {@code MoveCard}: moves {@code mv} cards towards end-of-file, or if negative towards the
     * first card, counting only cards not consumed.
     *
     * @return the number of cards moved
     */
    long moveCard(long mv) {
        if (list.isEmpty() || mv == 0) {
            return 0;
        }
        int n = list.size();
        int card = pos;
        long moved = 0;
        if (mv > 0) {
            while (moved < mv && card < n) {
                card++;
                if (card < n && !hidden(card)) {
                    moved++;
                }
            }
        } else if (card != 0) {
            // From end-of-file the first step back reaches the last card.
            while (moved < -mv) {
                int card0 = card;
                do {
                    card0--;
                } while (card0 != 0 && hidden(card0));
                if (hidden(card0)) {
                    break;
                }
                card = card0;
                moved++;
                if (card == 0) {
                    break;
                }
            }
        }
        pos = card;
        return moved;
    }

    /** C's {@code ClearCard}: makes the first card not consumed current. */
    void clearCard() {
        if (list.isEmpty()) {
            return;
        }
        pos = 0;
        if (hidden(0)) {
            moveCard(1);
        }
    }

    /**
     * C's {@code GetCard}: the index of the current card among those not consumed, the first being
     * 1, one more than their number at end-of-file, and 0 for an empty list.
     */
    int getCard() {
        if (list.isEmpty()) {
            return 0;
        }
        int card0 = pos;
        clearCard();
        int index = 1;
        while (pos != card0 && pos < list.size()) {
            index++;
            moveCard(1);
        }
        return index;
    }

    /** C's {@code SetCard}: rewinds, then moves forward {@code icard - 1} cards. */
    void setCard(long icard) {
        clearCard();
        moveCard(icard == Long.MIN_VALUE ? Long.MIN_VALUE : icard - 1);
    }

    /** C's {@code TestCard}: whether the current card is not the first. */
    boolean testCard() {
        int card = getCard();
        clearCard();
        if (getCard() == card) {
            return false;
        }
        setCard(card);
        return true;
    }

    /** C's {@code GetNcard}: the number of cards not consumed. */
    int ncard() {
        int n = 0;
        for (FitsCard c : list) {
            if (!c.isConsumed()) {
                n++;
            }
        }
        return n;
    }

    /** C's {@code GetNkey}: the number of different keywords among the cards not consumed. */
    int nkey() {
        Set<String> names = new HashSet<>();
        for (FitsCard c : list) {
            if (!c.isConsumed()) {
                names.add(c.cName());
            }
        }
        return names.size();
    }

    /**
     * C's {@code KeyFields}: the number of cards not consumed whose keyword matches {@code
     * template}, and the lowest and highest value of each of the first {@code maxfld} integer
     * fields among them.
     */
    KeyFields keyFields(String template, int maxfld) {
        int[] lo = new int[maxfld];
        int[] hi = new int[maxfld];
        java.util.Arrays.fill(lo, Integer.MAX_VALUE);
        java.util.Arrays.fill(hi, -Integer.MAX_VALUE);
        int n = 0;
        for (FitsCard c : list) {
            if (c.isConsumed()) {
                continue;
            }
            List<Integer> fields = FitsMatch.matchKeyword(c.cName(), template, maxfld);
            if (fields != null) {
                n++;
                for (int k = 0; k < fields.size(); k++) {
                    lo[k] = Math.min(lo[k], fields.get(k));
                    hi[k] = Math.max(hi[k], fields.get(k));
                }
            }
        }
        return new KeyFields(n, lo, hi);
    }

    /** The first card not consumed with keyword {@code keyword}, ignoring case, or null. */
    FitsCard firstVisible(String keyword) {
        for (FitsCard c : list) {
            if (!c.isConsumed() && FitsCard.equalsIgnoreAsciiCase(c.cName(), keyword)) {
                return c;
            }
        }
        return null;
    }

    /** C's {@code RetainFits}: retains the current card, so a read never consumes it. */
    void protectCurrent() {
        FitsCard c = current();
        if (c != null) {
            c.flags.retained = true;
        }
    }

    /**
     * The second part of C's {@code PurgeWCS}: gives every card not consumed whose keyword {@code
     * FindWcs} recognises the flag {@code USED} alone, so it is hidden and no longer retained.
     */
    void consumeWcsCards() {
        for (FitsCard c : list) {
            if (!c.isConsumed() && isFindWcsKeyword(c.keyword)) {
                c.flags = new FitsCard.Flags();
                c.flags.consumption = FitsCard.Consumption.USED;
            }
        }
    }

    /**
     * C's {@code DeleteCard}: deletes the current card, making the next card not consumed current;
     * nothing at end-of-file.
     */
    void deleteCard() {
        int card = pos;
        if (card >= list.size()) {
            return;
        }
        moveCard(1);
        list.remove(card);
        if (pos > card) {
            pos--;
        }
        if (list.isEmpty()) {
            pos = 0;
        }
    }

    /**
     * C's {@code InsCard}: with {@code overwrite}, deletes the current card; then inserts {@code
     * card} in front of the current card (appending at end-of-file), which stays current. The card
     * is flagged new while new cards are being marked.
     */
    void insCard(FitsCard card, boolean overwrite) {
        if (overwrite) {
            deleteCard();
        }
        if (markNew) {
            card.flags.newWrite = true;
            card.flags.newVersion = true;
        }
        int at = Math.min(pos, list.size());
        list.add(at, card);
        pos = at + 1;
    }

    /**
     * C's {@code FindKeyCard}: searches forward from the current card for one whose keyword matches
     * the template {@code name}, leaving it current, or end-of-file if there is none.
     *
     * @return whether a card was found
     * @throws AstException with status {@code AST__BDFMT} for a faulty template, after moving on
     *     from the card being tested, as C's loop does
     */
    boolean findKeyCard(String name, String method) {
        FitsCard c;
        while ((c = current()) != null) {
            boolean matched;
            try {
                matched = FitsMatch.matchKeywordChecked(c.cName(), name, method);
            } catch (AstException e) {
                moveCard(1);
                throw e;
            }
            if (matched) {
                return true;
            }
            moveCard(1);
        }
        return false;
    }

    /**
     * C's {@code SearchCard}: makes the card after the current one current if it has keyword
     * {@code name} (its first 8 characters, ignoring case); otherwise searches from the first card
     * with {@link #findKeyCard}.
     */
    boolean searchCard(String name, String method) {
        moveCard(1);
        FitsCard c = current();
        if (c != null) {
            String a = c.cName();
            a = a.length() > 8 ? a.substring(0, 8) : a;
            String b = name.length() > 8 ? name.substring(0, 8) : name;
            if (FitsCard.equalsIgnoreAsciiCase(a, b)) {
                return true;
            }
        }
        clearCard();
        return findKeyCard(name, method);
    }

    /**
     * C's {@code SearchCard} with used cards included (C's {@code ignore_used} zero), as C's
     * {@code GetValue} uses it, which then restores the current card: the card after the current
     * one if it has keyword {@code keyword} (ignoring case), otherwise the first card that has;
     * null if there is none. The current card is not changed.
     */
    FitsCard searchCardAnyUse(String keyword) {
        if (pos + 1 < list.size()
                && FitsCard.equalsIgnoreAsciiCase(list.get(pos + 1).cName(), keyword)) {
            return list.get(pos + 1);
        }
        for (FitsCard c : list) {
            if (FitsCard.equalsIgnoreAsciiCase(c.cName(), keyword)) {
                return c;
            }
        }
        return null;
    }

    /**
     * C's {@code GetValue} (fitschan.c:18399): the value of the card with keyword {@code keyword}
     * that {@link #searchCard} finds, passing over used cards, converted to {@code want} as C's
     * {@code CnvValue} converts it with FitsRounding {@code fitsRounding}; with {@code mark}, a
     * card whose value converts is marked as provisionally used (C's {@code MarkCard}). The
     * current card is restored. Null if there is no such card or its value does not convert.
     *
     * @param report whether a missing card or a value that does not convert is an error
     * @throws AstException with status {@code AST__BDFTS} for a missing card and {@code
     *     AST__FTCNV} for a value that does not convert, with {@code report}; {@code AST__FUNDEF}
     *     for a card with no value, which C's {@code CnvValue} reports whatever {@code report}
     */
    FitsCardValue.Got getValue(
            String keyword,
            FitsCardValue.Want want,
            boolean report,
            boolean mark,
            int fitsRounding,
            String method,
            String cls) {
        int icard = getCard();
        try {
            if (!searchCard(keyword, method)) {
                if (report) {
                    throw Ast.err(
                            AstException.AST__BDFTS,
                            method + "(" + cls + "): Unable to find a value for FITS keyword \"" + keyword + "\".");
                }
                return null;
            }
            FitsCard c = list.get(pos);
            FitsCardValue.Got got = FitsCardValue.cnvType(c.value, want, fitsRounding, c.cName());
            if (got == null) {
                if (report) {
                    throw Ast.err(
                            AstException.AST__FTCNV,
                            method + "(" + cls + "): Cannot convert FITS keyword '" + keyword + "' to " + want.cName()
                                    + ".");
                }
                return null;
            }
            if (mark) {
                markAt(pos);
            }
            return got;
        } finally {
            setCard(icard);
        }
    }

    /**
     * C's {@code HasCard}: whether a card, consumed or not, has the keyword {@code keyword}
     * exactly.
     */
    boolean hasCard(String keyword) {
        for (FitsCard c : list) {
            if (c.keyword.equals(keyword)) {
                return true;
            }
        }
        return false;
    }

    /** Whether the list is at end-of-file. */
    boolean atEof() {
        return pos >= list.size();
    }

    /**
     * Stores a translation as C's {@code SpecTrans} stores one, with {@code SetValue} in its
     * FitsChan of translations ({@code ret}), which C's {@code WcsToStore} reads after every card
     * of the header: a translation with the keyword is replaced, keeping its comment as {@link
     * #setValueAsWriter} keeps one at the FitsRounding of a new FitsChan, and otherwise the card
     * follows the last card. The current card stays where it was, and the keyword is recorded as
     * written.
     *
     * @throws AstException with status {@code AST__BDFTS} if a floating value is {@code AST__BAD},
     *     as C's {@code SetValue} reports
     */
    void setTranslation(String keyword, FitsCard.Value value, String comment) {
        checkNotBad(keyword, value);
        noteWritten(keyword);
        FitsCard card = new FitsCard(FitsCard.upperAscii(keyword), value, null);
        card.flags.translation = true;
        String com = commentToStore(value, comment);
        int found = -1;
        for (int k = 0; k < list.size(); k++) {
            FitsCard c = list.get(k);
            if (c.flags.translation && c.keyword.equals(card.keyword)) {
                found = k;
                break;
            }
        }
        if (found >= 0) {
            card.comment = trimComment(keptComment(list.get(found), value, com, NEW_FITS_ROUNDING));
            list.set(found, card);
        } else {
            card.comment = trimComment(com);
            boolean eof = pos >= list.size();
            list.add(card);
            if (eof) {
                pos = list.size();
            }
        }
    }

    /** The translation {@link #setTranslation} stored for {@code keyword}, or null. */
    FitsCard findTranslation(String keyword) {
        for (FitsCard c : list) {
            if (c.flags.translation && FitsCard.equalsIgnoreAsciiCase(c.keyword, keyword)) {
                return c;
            }
        }
        return null;
    }

    /**
     * Puts the current card where a write inserts the cards it adds: one past the last card whose
     * keyword C's {@code FindWcs} recognises, or end-of-file if there is none.
     */
    void positionWriteCursor() {
        int last = -1;
        for (int k = 0; k < list.size(); k++) {
            if (isFindWcsKeyword(list.get(k).keyword)) {
                last = k;
            }
        }
        pos = last >= 0 ? last + 1 : list.size();
    }

    /**
     * The card {@link #setValueAsWriter} replaces when it writes {@code keyword}, or null if it adds
     * a card.
     */
    FitsCard replacedBy(String keyword) {
        int k = replacedIndex(keyword);
        return k >= 0 ? list.get(k) : null;
    }

    /**
     * The index of the card C's {@code SearchCard} finds for {@code keyword}, consumed or not: the
     * card after the current one, else the first; or -1 for none.
     */
    private int replacedIndex(String keyword) {
        if (pos + 1 < list.size() && FitsCard.equalsIgnoreAsciiCase(list.get(pos + 1).keyword, keyword)) {
            return pos + 1;
        }
        for (int k = 0; k < list.size(); k++) {
            if (FitsCard.equalsIgnoreAsciiCase(list.get(k).keyword, keyword)) {
                return k;
            }
        }
        return -1;
    }

    /**
     * C's {@code SetValue} as the writers of the foreign encodings call it, with the comment rules
     * of C's {@code SetFits} and {@code astSetFits<X>}: a card with keyword {@code keyword} (the
     * card after the current one, else the first, consumed or not) is replaced, and otherwise the
     * card is inserted in front of the current card; the current card is the same card after
     * either.
     *
     * <p>The comment of a string equal to the value is dropped. A card replaced keeps its comment
     * when the new card has none, or when its value, converted to the type of the new value as C's
     * {@code CnvValue} converts it (with {@code fitsRounding}), is the same as the new value: equal
     * integers or logical values, floating values equal to C's {@code astEQUAL}, or strings that
     * C's {@code Similar} finds alike. A card with an undefined value has none to compare.
     *
     * @throws AstException with status {@code AST__BDFTS} if a floating value is {@code AST__BAD},
     *     as C's {@code SetValue} reports
     */
    void setValueAsWriter(String keyword, FitsCard.Value value, String comment, int fitsRounding) {
        checkNotBad(keyword, value);
        String com = commentToStore(value, comment);
        FitsCard card = new FitsCard(FitsCard.upperAscii(keyword), value, null);
        if (markNew) {
            card.flags.newWrite = true;
            card.flags.newVersion = true;
        }
        int found = replacedIndex(card.keyword);
        if (found >= 0) {
            FitsCard old = list.get(found);
            // C's SaveReplaced: a card that was there before the axis descriptions now being
            // written is kept, so that it can be put back if they are abandoned.
            if (markNew && !old.flags.newVersion) {
                replaced.add(new ReplacedCard(old.copy()));
            }
            card.comment = trimComment(keptComment(old, value, com, fitsRounding));
            list.set(found, card);
        } else {
            card.comment = trimComment(com);
            int at = Math.min(pos, list.size());
            list.add(at, card);
            pos = at + 1;
        }
    }

    /** The FitsRounding of a new FitsChan, such as C's FitsChan of translations. */
    private static final int NEW_FITS_ROUNDING = 10;

    /** C's {@code SetValue} refusal of a floating value of {@code AST__BAD}. */
    private static void checkNotBad(String keyword, FitsCard.Value value) {
        if (value.kind == FitsCard.Kind.FLOAT && value.d == AstObject.AST__BAD) {
            throw Ast.err(
                    AstException.AST__BDFTS,
                    "astWrite(FitsChan): The required FITS keyword \"" + keyword + "\" is indeterminate.");
        }
    }

    /** The comment C's {@code SetFits} stores with {@code value}: none if blank or, for a string, equal to the value. */
    private static String commentToStore(FitsCard.Value value, String comment) {
        if (comment == null || FitsCard.isBlank(comment)) {
            return null;
        }
        return value.kind == FitsCard.Kind.STRING && comment.equals(value.s) ? null : comment;
    }

    /**
     * The comment a card replacing {@code old} gets: {@code old}'s when {@code com} is null, or when
     * {@code old}'s value, converted as C's {@code CnvValue} converts it, is the same as {@code
     * value}; otherwise {@code com}.
     */
    private static String keptComment(FitsCard old, FitsCard.Value value, String com, int fitsRounding) {
        if (com == null) {
            return old.comment;
        } else if (old.comment == null || old.value.kind == FitsCard.Kind.UNDEF) {
            return com;
        } else {
            FitsCardValue.Got got = FitsCardValue.cnvType(old.value, want(value.kind), fitsRounding, old.cName());
            return got != null && sameValue(got, value) ? old.comment : com;
        }
    }

    /** A comment trimmed as C's {@code NewCard} trims one, or null if none is left. */
    private static String trimComment(String com) {
        return FitsCard.cardComment(com);
    }

    /** The type C's {@code CnvValue} converts a card's value to, to compare it with {@code kind}. */
    private static FitsCardValue.Want want(FitsCard.Kind kind) {
        // MODERN-JAVA(21): switch expression
        switch (kind) {
            case INT:
                return FitsCardValue.Want.INT;
            case KINT:
                return FitsCardValue.Want.KINT;
            case FLOAT:
                return FitsCardValue.Want.FLOAT;
            case STRING:
                return FitsCardValue.Want.STRING;
            case LOGICAL:
                return FitsCardValue.Want.LOGICAL;
            case COMPLEX_FLOAT:
                return FitsCardValue.Want.COMPLEXF;
            case COMPLEX_INT:
                return FitsCardValue.Want.COMPLEXI;
            default:
                throw Ast.err(AstException.AST__INTER, "SetValue(FitsChan): unexpected card type " + kind + ".");
        }
    }

    /** Whether a value converted for comparison is the same as {@code value}, as C's {@code SetFits} compares them. */
    private static boolean sameValue(FitsCardValue.Got got, FitsCard.Value value) {
        // MODERN-JAVA(21): switch expression
        switch (value.kind) {
            case INT:
            case KINT:
                return got.i == value.i;
            case FLOAT:
                return MappingHelpers.astEqual(got.d, value.d);
            case STRING:
                return similar(got.s, value.s);
            case LOGICAL:
                return got.b == value.b;
            case COMPLEX_FLOAT:
                return MappingHelpers.astEqual(got.d, value.d) && MappingHelpers.astEqual(got.dIm, value.dIm);
            case COMPLEX_INT:
                return got.i == value.i && got.iIm == value.iIm;
            default:
                throw Ast.err(AstException.AST__INTER, "SetFits(FitsChan): unexpected card type " + value.kind + ".");
        }
    }

    /**
     * C's {@code Similar}: whether two strings are alike, ignoring the case of ASCII letters,
     * leading and trailing blanks, and any blank after a blank. Two blank strings are alike.
     */
    static boolean similar(String str1, String str2) {
        // The ends are after the last character of each that C's ChrLen keeps.
        int ea = FitsCard.chrLen(str1);
        int eb = FitsCard.chrLen(str2);
        int a = 0;
        int b = 0;
        boolean ss = true;
        while (true) {
            while (a < ea && str1.charAt(a) == ' ' && ss) {
                a++;
            }
            while (b < eb && str2.charAt(b) == ' ' && ss) {
                b++;
            }
            if ((a < ea && b == eb) || (a == ea && b < eb)) {
                return false;
            } else if (b == eb && a == ea) {
                return true;
            }
            char ca = str1.charAt(a);
            if (FitsCard.lowerAscii(ca) != FitsCard.lowerAscii(str2.charAt(b))) {
                return false;
            }
            ss = ca == ' ';
            a++;
            b++;
        }
    }

    /**
     * Parses header text, one card per line; a line that cannot be read as a card is left out. A
     * card whose keyword name holds an illegal character, or whose value cannot be typed, is
     * preceded by {@code ASTWARN} cards describing the problem. Only the first check of the name is
     * made here. {@link FitsChan#putFits}, as C's {@code PutFits}, also hands the card to a setter,
     * which reads the name again without the non-printing characters that end it and warns again of
     * an illegal one; that warning adds no cards when its text is the first one's, but for {@code
     * A\x02B\x01    = 1} (in C's escapes) it quotes the shorter name, so {@code putFits} stores a
     * second block where this stores one.
     */
    static FitsCardList fromHeader(String text) {
        FitsCardList list = new FitsCardList();
        for (String line : lines(text)) {
            FitsCard.Split split;
            try {
                split = FitsCard.split(line);
            } catch (AstException e) {
                continue;
            }
            String nameWarning = FitsCard.checkFitsName(line);
            if (nameWarning != null) {
                list.pos = list.list.size();
                list.pushAstwarn(nameWarning);
            }
            if (split.badValue) {
                list.pos = list.list.size();
                list.pushAstwarn(FitsCard.badValueWarning(line));
            }
            list.push(split.card);
        }
        return list;
    }

    /**
     * The lines of {@code text}, as Rust's {@code str::lines} gives them: split at each newline,
     * a final {@code \r} removed from each line, and no line after a final newline.
     */
    static List<String> lines(String text) {
        List<String> out = new ArrayList<>();
        int start = 0;
        while (start < text.length()) {
            int nl = text.indexOf('\n', start);
            int end = nl < 0 ? text.length() : nl;
            int e = end > start && text.charAt(end - 1) == '\r' ? end - 1 : end;
            out.add(text.substring(start, e));
            if (nl < 0) {
                break;
            }
            start = nl + 1;
        }
        return out;
    }

    // ------------------------------------------------------------------
    // WCS keywords
    // ------------------------------------------------------------------

    /** The templates of the keywords C's {@code FindWcs} recognises as describing WCS, in its order. */
    private static final List<String> FINDWCS_TEMPLATES = java.util.Arrays.asList(
            "CRVAL%d%0c",
            "CRPIX%d%0c",
            "CDELT%d%0c",
            "CROTA%d",
            "CTYPE%d%0c",
            "CUNIT%d%0c",
            "PC%3d%3d%0c",
            "CD%3d%3d%0c",
            "CD%1d_%1d%0c",
            "PC%1d_%1d%0c",
            "LONGPOLE",
            "LONPOLE%0c",
            "LATPOLE%0c",
            "PROJP%d",
            "PV%d_%d%0c",
            "PS%d_%d%0c",
            "EPOCH",
            "EQUINOX%0c",
            "MJD-OBS",
            "DATE-OBS",
            "TIMESYS",
            "RADECSYS",
            "RADESYS%0c",
            "C%1dVAL%d",
            "C%1dPIX%d",
            "C%1dELT%d",
            "C%1dYPE%d",
            "C%1dNIT%d",
            "CNPIX1",
            "CNPIX2",
            "PPO%d",
            "AMDX%d",
            "AMDY%d",
            "XPIXELSZ",
            "YPIXELSZ",
            "PLTRAH",
            "PLTRAM",
            "PLTRAS",
            "PLTDECD",
            "PLTDECM",
            "PLTDECS",
            "PLTDECSN",
            "PLTSCALE",
            "PPO1",
            "PPO2",
            "PPO4",
            "PPO5",
            "WCSNAME%0c",
            "SPECSYS%0c",
            "SSYSSRC%0c",
            "ZSOURCE%0c",
            "VELOSYS%0c",
            "VELREF",
            "RESTFRQ%0c",
            "MJD_AVG%0c",
            "OBSGEO-X",
            "OBSGEO-Y",
            "OBSGEO-Z");

    /**
     * Whether a keyword is one of those C's {@code FindWcs} recognises as describing WCS, which
     * places the cards a write adds and which {@code astPurgeWCS} removes: one matching a template
     * of {@link #FINDWCS_TEMPLATES}, as C's {@code Match} matches it.
     */
    static boolean isFindWcsKeyword(String keyword) {
        for (String template : FINDWCS_TEMPLATES) {
            if (FitsMatch.matchKeyword(keyword, template, 0) != null) {
                return true;
            }
        }
        return false;
    }
}
