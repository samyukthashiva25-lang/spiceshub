package com.example.spiceshub.service;

import com.example.spiceshub.web.ApiException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.regex.Pattern;

final class Validation {

    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    private static final Pattern GST = Pattern.compile("^\\d{2}[A-Z]{5}\\d{4}[A-Z][A-Z\\d]Z[A-Z\\d]$");

    private Validation() {
    }

    static String trimToNull(String s) {
        if (s == null) return null;
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }

    static String required(String value, String field, int maxLength) {
        String v = trimToNull(value);
        if (v == null) throw ApiException.badRequest(field + " is required.");
        if (v.length() > maxLength) throw ApiException.badRequest(field + " is too long.");
        return v;
    }

    static String optional(String value, String field, int maxLength) {
        String v = trimToNull(value);
        if (v != null && v.length() > maxLength) throw ApiException.badRequest(field + " is too long.");
        return v;
    }

    /** Returns a 10-digit Indian mobile number, accepting +91 / 91 / 0 prefixes and separators. */
    static String phone(String raw) {
        String digits = raw == null ? "" : raw.replaceAll("\\D", "");
        if (digits.length() == 12 && digits.startsWith("91")) digits = digits.substring(2);
        if (digits.length() == 11 && digits.startsWith("0")) digits = digits.substring(1);
        if (digits.length() != 10) throw ApiException.badRequest("Enter a valid 10-digit mobile number.");
        return digits;
    }

    static String email(String raw) {
        String v = trimToNull(raw);
        if (v == null) return null;
        v = v.toLowerCase();
        if (v.length() > 254 || !EMAIL.matcher(v).matches()) throw ApiException.badRequest("Enter a valid email address.");
        return v;
    }

    /** GST number, or "N/A"/empty for unregistered businesses. */
    static String gst(String raw) {
        String v = trimToNull(raw);
        if (v == null || v.equalsIgnoreCase("N/A")) return "N/A";
        v = v.toUpperCase();
        if (!GST.matcher(v).matches()) throw ApiException.badRequest("Enter a valid 15-character GST number.");
        return v;
    }

    static void password(String raw) {
        if (raw == null || raw.length() < 8) throw ApiException.badRequest("Password must be at least 8 characters.");
        if (raw.length() > 72) throw ApiException.badRequest("Password must be at most 72 characters.");
    }

    /** Parses a price such as 120, "120", "₹120.50" into whole rupees (half-up). Null if not a positive amount. */
    static Long rupees(Object raw) {
        if (raw == null) return null;
        String cleaned = raw.toString().replaceAll("[^0-9.]", "");
        if (cleaned.isEmpty()) return null;
        try {
            long value = new BigDecimal(cleaned).setScale(0, RoundingMode.HALF_UP).longValueExact();
            return value > 0 ? value : null;
        } catch (NumberFormatException | ArithmeticException e) {
            return null;
        }
    }
}
