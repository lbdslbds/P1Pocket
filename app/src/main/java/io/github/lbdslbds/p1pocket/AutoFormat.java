package io.github.lbdslbds.p1pocket;

import org.commonmark.node.Node;
import org.commonmark.node.Paragraph;
import org.commonmark.node.SoftLineBreak;
import org.commonmark.node.Text;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Decide from the unmodified source. The user's literal option always wins. */
record AutoFormat(int mode, Node markdown) {
    private static final Pattern COMMAND = Pattern.compile("\\\\([A-Za-z]+)");
    private static final Pattern TEX = Pattern.compile(
            "frac|dfrac|tfrac|binom|sqrt|sum|prod|i{1,3}nt|oint|lim|left|right|begin|bigcup|bigcap|"
            + "vec|hat|sin|cos|tan|cot|sec|csc|arcsin|arccos|arctan|log|ln|lg|exp|liminf|limsup|"
            + "mathbf|mathrm|mathbb|mathit|boxed|overline|underline|bar|text|textbf|operatorname");
    private static final Pattern POWER = Pattern.compile(
            "(?<![a-zA-Z0-9_])(?:[a-zA-Z]|[0-9]+|\\))\\^(?:\\{|[-0-9a-zA-Z])"
            + "|[a-zA-Z]_\\{[^}]+\\}|(?<!\\w)[a-zA-Z]_\\d+\\s*(?:[=+*/-]|$)");

    private static boolean hasCommand(String text) {
        Matcher names = COMMAND.matcher(text);
        while (names.find()) {
            String name = names.group(1);
            if (Formula.knownSymbol(name) || TEX.matcher(name).matches()) return true;
        }
        return false;
    }

    static AutoFormat detect(String value, int sourceHint) {
        if (value.isBlank()) return new AutoFormat(PaperText.PLAIN, null);
        if (sourceHint == PaperText.LATEX) return new AutoFormat(PaperText.LATEX, null);
        Node root = Markdown.parse(value);
        for (Node block = root.getFirstChild(); block != null; block = block.getNext()) {
            if (!(block instanceof Paragraph)) return new AutoFormat(PaperText.MARKDOWN, root);
            for (Node n = block.getFirstChild(); n != null; n = n.getNext()) {
                if (!(n instanceof Text || n instanceof SoftLineBreak)) {
                    return new AutoFormat(PaperText.MARKDOWN, root);
                }
            }
        }
        String raw = value.strip();
        boolean formula = !raw.contains("://") && !raw.matches("(?s)^[a-zA-Z]:\\\\.*")
                && (hasCommand(raw) || (!raw.contains("\n") && POWER.matcher(raw).find()));
        return new AutoFormat(formula ? PaperText.LATEX : PaperText.PLAIN, null);
    }

    int chosen(boolean format) { return format ? mode : PaperText.PLAIN; }
    boolean detected() { return mode != PaperText.PLAIN; }
}
