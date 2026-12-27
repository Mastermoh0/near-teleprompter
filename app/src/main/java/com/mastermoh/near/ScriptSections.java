package com.mastermoh.near;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Parses heading and cue markers from a script so creators can jump to sections for pickup takes. */
final class ScriptSections {
    static final class Section {
        final String label;
        final int offset;
        Section(String label, int offset) { this.label = label; this.offset = offset; }
    }

    static List<Section> parse(String text) {
        List<Section> sections = new ArrayList<>();
        if (text == null || text.isEmpty()) return sections;
        int i = 0, len = text.length();
        while (i < len) {
            int lineStart = i;
            int lineEnd = text.indexOf('\n', i);
            if (lineEnd < 0) lineEnd = len;
            String trimmed = text.substring(lineStart, lineEnd).trim();
            String label = extractLabel(trimmed);
            if (label != null) sections.add(new Section(label, lineStart));
            i = lineEnd + 1;
        }
        return sections;
    }

    private static String extractLabel(String line) {
        if (line.isEmpty()) return null;
        if (line.startsWith("#")) {
            int p = 0;
            while (p < line.length() && line.charAt(p) == '#') p++;
            String rest = line.substring(p).trim();
            return rest.isEmpty() ? null : rest;
        }
        if (line.startsWith("[") && line.endsWith("]") && line.length() > 2) {
            String inside = line.substring(1, line.length() - 1).trim();
            return inside.isEmpty() ? null : inside;
        }
        return null;
    }

    static String formatDuration(int words, int wpm) {
        if (words <= 0 || wpm <= 0) return "0:00";
        int seconds = (int) Math.ceil(words * 60.0 / wpm);
        return String.format(Locale.getDefault(), "%d:%02d", seconds / 60, seconds % 60);
    }
}
