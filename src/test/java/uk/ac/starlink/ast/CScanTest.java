package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
import org.junit.jupiter.api.Test;

/** C's strtod and sscanf conversions, with the values the C standard defines. */
class CScanTest {

    private static double strtod(String s) {
        return CScan.strtod(s, 0).value;
    }

    private static int strtodEnd(String s) {
        return CScan.strtod(s, 0).end;
    }

    @Test
    void decimalConstants() {
        assertEquals(1.5, strtod("1.5"), 0.0);
        assertEquals(-0.5, strtod("-.5"), 0.0);
        assertEquals(2.0, strtod("+2."), 0.0);
        assertEquals(1e10, strtod("1e10"), 0.0);
        assertEquals(1.0, strtod("1e+x"), 0.0);
        assertEquals(1, strtodEnd("1e+x"));
        assertEquals(3, strtodEnd("1.5abc"));
        assertNull(CScan.strtod(".", 0));
        assertNull(CScan.strtod("e5", 0));
        assertNull(CScan.strtod(" 1", 0));
    }

    @Test
    void specialValues() {
        assertEquals(Double.POSITIVE_INFINITY, strtod("inf"), 0.0);
        assertEquals(Double.NEGATIVE_INFINITY, strtod("-Infinity"), 0.0);
        assertEquals(8, strtodEnd("infinity"));
        assertEquals(3, strtodEnd("infinx"));
        assertTrue(Double.isNaN(strtod("NaN")));
        assertEquals(8, strtodEnd("nan(abc)x"));
        assertEquals(3, strtodEnd("nan(ab"));
    }

    /**
     * In the C locale {@code strtod} ignores the case of ASCII letters only, so a dotless i or a
     * capital I with a dot, which Java's case rules pair with {@code i}, does not spell "inf".
     */
    @Test
    void specialValuesAreSpelledInAsciiOnly() {
        assertNull(CScan.strtod("\u0131nf", 0));
        assertNull(CScan.strtod("\u0130NFINITY", 0));
        assertNull(CScan.strtod("-\u0131nfinity", 0));
    }

    @Test
    void hexadecimalConstants() {
        assertEquals(255.0, strtod("0xff"), 0.0);
        assertEquals(1.5, strtod("0x1.8"), 0.0);
        assertEquals(12.0, strtod("0x1.8p3"), 0.0);
        assertEquals(0.75, strtod("0X3p-2"), 0.0);
        // "0x" with no hexadecimal digit is the number 0.
        assertEquals(0.0, strtod("0x"), 0.0);
        assertEquals(1, strtodEnd("0xg"));
        // A binary exponent marker with no digits is not part of the number.
        assertEquals(3, strtodEnd("0x1p"));
    }

    @Test
    void scanningAWholeValue() {
        assertEquals(1.5, CScan.scanDouble("  1.5  "), 0.0);
        assertNull(CScan.scanDouble("1.5x"));
        assertNull(CScan.scanDouble(""));
        assertEquals(-12, (int) CScan.scanInt(" -12 "));
        assertNull(CScan.scanInt("1.5"));
        assertNull(CScan.scanInt("0x10"));
        assertNull(CScan.scanInt("- 1"));
        assertEquals(123456789012L, (long) CScan.scanLong("123456789012"));
        assertEquals(0.1f, CScan.scanFloat("0.1"), 0.0f);
    }

    private static String zeros(int n) {
        StringBuilder sb = new StringBuilder(n);
        for (int i = 0; i < n; i++) {
            sb.append('0');
        }
        return sb.toString();
    }

    /**
     * Leading zeros, which {@link CScan#parseDecimal} drops before Java's parse, whose Java 8
     * version took a point, a million zeros and {@code 15e+1000004} to be infinite: the value is
     * 1500, as C's {@code strtod} reads it.
     */
    @Test
    void leadingZerosWithALargeExponentGiveTheirValue() {
        String million = zeros(1 << 20);
        assertEquals(1500.0, CScan.parseDecimal("." + million + "15e+" + ((1 << 20) + 4), 0, (1 << 20) + 12), 0.0);
        String s = "-0." + million + "25E" + ((1 << 20) + 1);
        assertEquals(-2.5, CScan.parseDecimal(s, 0, s.length()), 0.0);
        s = million + "7e-" + (1 << 20);
        assertEquals(0.0, CScan.parseDecimal(s, 0, s.length()), 0.0);
        assertEquals(-0.0, CScan.parseDecimal("-000.000e99", 0, 11), 0.0);
        assertEquals(Double.POSITIVE_INFINITY, CScan.parseDecimal("1e99999999999999999999", 0, 22), 0.0);
        assertEquals(0.0, CScan.parseDecimal("1e-99999999999999999999", 0, 23), 0.0);
        assertThrows(NumberFormatException.class, () -> CScan.parseDecimal("1e", 0, 2));
        assertThrows(NumberFormatException.class, () -> CScan.parseDecimal(".", 0, 1));
    }

    /**
     * C's {@code strtof} reads a decimal with many leading zeros and an exponent that makes up for
     * them as its value, on Java 8 too: {@link Float#parseFloat} shares the reader {@link
     * CScan#parseDecimal} works round ({@link CScan#decimalText}).
     */
    @Test
    void scanFloatReadsLeadingZerosWithALargeExponent() {
        String million = zeros(1 << 20);
        assertEquals(1500.0f, CScan.scanFloat("." + million + "15e+" + ((1 << 20) + 4)), 0.0f);
        assertEquals(-2.5f, CScan.scanFloat(" -0." + million + "25E" + ((1 << 20) + 1) + " "), 0.0f);
        assertEquals(-0.0f, CScan.scanFloat("-000.000e99"), 0.0f);
    }

    /** Every decimal number gives as a float what Java's own parse, correctly rounded, gives. */
    @Test
    void decimalsGiveJavasCorrectlyRoundedFloat() {
        Random rnd = new Random(20261205L);
        for (int n = 0; n < 20_000; n++) {
            StringBuilder sb = new StringBuilder();
            if (rnd.nextBoolean()) {
                sb.append(rnd.nextBoolean() ? '-' : '+');
            }
            for (int k = rnd.nextInt(4); k > 0; k--) {
                sb.append('0');
            }
            for (int k = rnd.nextInt(12); k > 0; k--) {
                sb.append((char) ('0' + rnd.nextInt(10)));
            }
            sb.append('.');
            for (int k = rnd.nextInt(12) + 1; k > 0; k--) {
                sb.append((char) ('0' + rnd.nextInt(10)));
            }
            if (rnd.nextBoolean()) {
                sb.append('e').append(rnd.nextInt(90) - 45);
            }
            String s = sb.toString();
            assertEquals(Float.floatToRawIntBits(Float.parseFloat(s)), Float.floatToRawIntBits(CScan.scanFloat(s)), s);
        }
    }

    /**
     * C's {@code strtod} reads a decimal with many leading zeros and an exponent that makes up for
     * them as its value, on Java 8 too ({@link CScan#parseDecimal}).
     */
    @Test
    void strtodReadsLeadingZerosWithALargeExponent() {
        String s = "." + zeros(1 << 20) + "15e+" + ((1 << 20) + 4) + "xyz";
        assertEquals(1500.0, strtod(s), 0.0);
        assertEquals(s.length() - 3, strtodEnd(s));
    }

    /** Every decimal number gives what Java's own parse, correctly rounded since Java 9, gives. */
    @Test
    void decimalsGiveJavasCorrectlyRoundedValue() {
        Random rnd = new Random(20261204L);
        for (int n = 0; n < 100_000; n++) {
            StringBuilder sb = new StringBuilder();
            if (rnd.nextInt(3) == 0) {
                sb.append(rnd.nextBoolean() ? '-' : '+');
            }
            sb.append(zeros(rnd.nextInt(4)));
            int lead = rnd.nextInt(25);
            for (int k = 0; k < lead; k++) {
                sb.append((char) ('0' + rnd.nextInt(10)));
            }
            boolean point = rnd.nextBoolean() || lead == 0;
            if (point) {
                sb.append('.').append(zeros(rnd.nextInt(4)));
                int frac = rnd.nextInt(25) + (lead == 0 ? 1 : 0);
                for (int k = 0; k < frac; k++) {
                    sb.append((char) ('0' + rnd.nextInt(10)));
                }
            }
            if (rnd.nextBoolean()) {
                sb.append(rnd.nextBoolean() ? 'e' : 'E');
                if (rnd.nextBoolean()) {
                    sb.append(rnd.nextBoolean() ? '-' : '+');
                }
                sb.append(rnd.nextInt(700));
            }
            String t = sb.toString();
            assertEquals(Double.parseDouble(t), CScan.parseDecimal(t, 0, t.length()), 0.0, t);
            assertEquals(
                    Double.doubleToRawLongBits(Double.parseDouble(t)),
                    Double.doubleToRawLongBits(CScan.parseDecimal(t, 0, t.length())),
                    t);
        }
    }

    /** The numbers C's {@code astChr2Double} (memory.c) reads, and the text it refuses. */
    @Test
    void scanDoubleReadsWhatChr2DoubleReads() {
        String[] numbers = {"1.5", "  -3  ", "1e3", "1.", " 7. ", "0x10", "inf", "1.5\t\n"};
        double[] values = {1.5, -3.0, 1000.0, 1.0, 7.0, 16.0, Double.POSITIVE_INFINITY, 1.5};
        for (int i = 0; i < numbers.length; i++) {
            assertEquals(values[i], CScan.scanDouble(numbers[i]), 0.0, numbers[i]);
        }
        assertEquals(Double.NaN, CScan.scanDouble("nan"), 0.0);
        for (String text : new String[] {"", "   ", "abc", "1.5 x", "3m", "1.2.3", "<bad>", ".inf"}) {
            assertNull(CScan.scanDouble(text), text);
        }
    }
}
