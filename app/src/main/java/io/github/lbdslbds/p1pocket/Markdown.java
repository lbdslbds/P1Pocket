package io.github.lbdslbds.p1pocket;

import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension;
import org.commonmark.ext.gfm.tables.TablesExtension;
import org.commonmark.ext.task.list.items.TaskListItemsExtension;
import org.commonmark.node.CustomNode;
import org.commonmark.node.Node;
import org.commonmark.parser.Parser;
import org.commonmark.parser.beta.InlineContentParser;
import org.commonmark.parser.beta.InlineContentParserFactory;
import org.commonmark.parser.beta.ParsedInline;
import org.commonmark.parser.beta.Scanner;

import java.util.List;
import java.util.Set;

/** Parse math before Markdown emphasis and escape processing, but never inside code. */
final class Markdown {
    private static final Parser PARSER = Parser.builder()
            .maxOpenBlockParsers(32).maxInlineNesting(32)
            .extensions(List.of(StrikethroughExtension.builder().requireTwoTildes(true).build(),
                    TablesExtension.builder().maxCells(512).build(), TaskListItemsExtension.create()))
            .customInlineContentParserFactory(new MathParser())
            .build();

    static Node parse(String source) { return PARSER.parse(source); }

    static final class MathNode extends CustomNode {
        final boolean display;
        final String source;
        MathNode(String source, boolean display) {
            this.source = source;
            this.display = display;
        }
    }

    private static final class MathParser implements InlineContentParserFactory {
        @Override public Set<Character> getTriggerCharacters() { return Set.of('$', '\\'); }
        @Override public InlineContentParser create() { return state -> parseMath(state.scanner()); }

        private ParsedInline parseMath(Scanner s) {
            String end;
            boolean display;
            if (s.next("$$")) { end = "$$"; display = true; }
            else if (s.next('$')) { end = "$"; display = false; }
            else if (s.next("\\[")) { end = "\\]"; display = true; }
            else if (s.next("\\(")) { end = "\\)"; display = false; }
            else return ParsedInline.none();

            if (end.equals("$") && Character.isWhitespace(s.peek())) return ParsedInline.none();
            var start = s.position();
            while (s.hasNext()) {
                // A literal currency sign before a code span must not swallow
                // the first dollar inside it as the end of a math expression.
                if (s.peek() == '`' || (!display && s.peek() == '\n')) break;
                var before = s.position();
                if (s.next(end)) {
                    String raw = s.getSource(start, before).getContent();
                    if (raw.isBlank() || (end.equals("$") && (Character.isDigit(s.peek())
                            || Character.isWhitespace(raw.charAt(raw.length() - 1))))) {
                        return ParsedInline.none();
                    }
                    return ParsedInline.of(new MathNode(raw.strip(), display), s.position());
                }
                if (s.next('\\')) {
                    if (s.hasNext()) s.next();
                } else s.next();
            }
            return ParsedInline.none();
        }
    }
}
