package io.github.lbdslbds.p1pocket;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reconstruct common level-one rows and field results from the Word binary main story. */
final class LegacyContent {
    private static final Pattern EQ = Pattern.compile("(?i)EQ\\s+\\\\([fr])\\s*\\(([^()]*)\\)");
    private final String text;
    private final Map<Integer, WordFlow.Image> images;
    private final WordFlow flow = new WordFlow();
    private int cellCount;

    private LegacyContent(String text, Map<Integer, WordFlow.Image> images) {
        this.text = text;
        this.images = images;
        flow.legacy = true;
        flow.media.legacy = true;
    }

    static WordFlow parse(String raw, Map<Integer, WordFlow.Image> images) {
        LegacyContent reader = new LegacyContent(raw, images);
        reader.build();
        return reader.flow;
    }

    private void build() {
        int start = 0;
        List<Integer> grid = null;
        while (start < text.length()) {
            int end = start;
            while (end < text.length() && text.charAt(end) != '\r'
                    && !text.startsWith("\u0007\u0007", end)) end++;
            if (end < text.length() && text.charAt(end) == 7) {
                List<WordFlow.Cell> cells = new ArrayList<>();
                int p = start;
                for (int i = start; i <= end; i++) {
                    if (text.charAt(i) != 7) continue;
                    if (++cellCount > 1536) throw WordText.large();
                    WordFlow.Text cell = new WordFlow.Text();
                    runs(cell, p, i);
                    cells.add(new WordFlow.Cell(cell, 1, false));
                    p = i + 1;
                }
                if (grid == null) {
                    grid = new ArrayList<>();
                    flow.tables++;
                }
                flow.body.newline();
                flow.body.object(new WordFlow.Row(cells, grid, false));
                flow.body.newline();
                start = end + 2;
            } else {
                runs(flow.body, start, end);
                flow.body.raw.append('\n');
                start = end + 1;
                grid = null;
            }
        }
        flow.body.end();
    }

    private void runs(WordFlow.Text target, int start, int end) {
        for (int i = start; i < end; i++) {
            char c = text.charAt(i);
            if (c == 19) {
                int from = ++i;
                while (i < end && text.charAt(i) != 20 && text.charAt(i) != 21) i++;
                String field = text.substring(from, i).strip();
                String equation = equation(field);
                if (equation != null) {
                    if (++flow.equations > 1024) throw WordText.large();
                    target.object(new WordFlow.MathRun(equation));
                    while (i < end && text.charAt(i) != 21) i++;
                } else if (field.regionMatches(true, 0, "EQ ", 0, 3)
                        || field.regionMatches(true, 0, "EMBED ", 0, 6)) {
                    flow.missing = true;
                }
            } else if (c == 1) {
                WordFlow.Image photo = images.get(i);
                if (photo != null) {
                    flow.media.targets.put(photo.id(), photo.id());
                    target.newline();
                    target.object(photo);
                    flow.pictures++;
                } else {
                    flow.missing = true;
                    target.raw.append("[嵌入对象]");
                }
            } else if (c == 8) {
                flow.missing = true;
            } else if (c == 7) target.raw.append(" | ");
            else if (c == '\n' || c == 11 || c == 12) target.raw.append('\n');
            else if (c == '\t') target.raw.append("    ");
            else if (c >= ' ') target.raw.append(c);
        }
    }

    static String equation(String field) {
        Matcher match = EQ.matcher(field);
        if (!match.matches()) return null;
        String[] parts = match.group(2).split("[,;]", 2);
        if (match.group(1).equalsIgnoreCase("f")) {
            return parts.length == 2 ? "\\frac{" + parts[0] + "}{" + parts[1] + "}" : null;
        }
        String index = parts.length == 2 && !parts[0].isBlank() ? "[" + parts[0] + "]" : "";
        return "\\sqrt" + index + "{" + parts[parts.length - 1] + "}";
    }
}
