package com.horsetrack.equinecare.common.validation;

import java.text.Normalizer;
import java.util.regex.Pattern;

public final class DisplayNameRules {
    private static final Pattern WHITESPACE = Pattern.compile("\\s+", Pattern.UNICODE_CHARACTER_CLASS);
    private static final Pattern ALLOWED = Pattern.compile("(?:\\p{L}\\p{M}*|[\\p{Nd}\\p{Pd} ,.:;'’&()/])+");
    private static final Pattern LETTER = Pattern.compile("\\p{L}");
    private static final Pattern ATTACHED_NUMBER_PREFIX = Pattern.compile("(?<![\\p{L}\\p{M}\\p{Nd}])\\p{Nd}+\\p{L}");
    private static final Pattern REPEATED_CHARACTER = Pattern.compile("([\\p{L}\\p{Nd}])\\1{5}");

    private DisplayNameRules() {
    }

    public static String normalize(String value, String label, int maxLength) {
        if (value == null) {
            throw new IllegalArgumentException(label + " là bắt buộc.");
        }
        String normalized = WHITESPACE.matcher(Normalizer.normalize(value, Normalizer.Form.NFC))
                .replaceAll(" ").strip();
        if (normalized.isEmpty()) {
            throw new IllegalArgumentException(label + " là bắt buộc.");
        }
        if (normalized.length() > maxLength) {
            throw new IllegalArgumentException(label + " tối đa " + maxLength + " ký tự.");
        }
        if (!ALLOWED.matcher(normalized).matches() || !LETTER.matcher(normalized).find()
                || ATTACHED_NUMBER_PREFIX.matcher(normalized).find() || REPEATED_CHARACTER.matcher(normalized).find()) {
            throw new IllegalArgumentException(label + " phải có chữ và không chứa ký tự hoặc chuỗi lặp bất thường.");
        }
        return normalized;
    }
}
