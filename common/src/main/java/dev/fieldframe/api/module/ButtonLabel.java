package dev.fieldframe.api.module;

import java.util.List;

/**
 * What a button says when it is looked at: a language key and string arguments. Strings only, so every edition can
 * send it without serialising components.
 */
public record ButtonLabel(String key, List<String> args) {
    public ButtonLabel {
        args = List.copyOf(args);
    }

    public static ButtonLabel of(String key, String... args) {
        return new ButtonLabel(key, List.of(args));
    }

    /** Wire form: the key and arguments joined by U+001F. */
    public String pack() {
        StringBuilder b = new StringBuilder(key);
        for (String a : args) {
            b.append('\u001f').append(a);
        }
        return b.toString();
    }

    public static ButtonLabel unpack(String s) {
        if (s == null || s.isEmpty()) {
            return null;
        }
        String[] p = s.split("\u001f", -1);
        return new ButtonLabel(p[0], List.of(p).subList(1, p.length));
    }
}
