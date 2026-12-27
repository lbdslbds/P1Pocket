package io.github.lbdslbds.p1pocket;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.text.LineBreaker;
import android.text.Layout;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.style.AlignmentSpan;
import android.text.style.LeadingMarginSpan;
import android.text.style.QuoteSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.ReplacementSpan;
import android.text.style.StrikethroughSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;
import android.text.style.UnderlineSpan;

import org.commonmark.ext.gfm.strikethrough.Strikethrough;
import org.commonmark.ext.gfm.tables.TableBlock;
import org.commonmark.ext.gfm.tables.TableCell;
import org.commonmark.ext.task.list.items.TaskListItemMarker;
import org.commonmark.node.*;

import java.util.ArrayList;
import java.util.List;

/** All measurements are printer dots. No screen pixels, HTML or network resources. */
final class Typeset {
    private final int size, width;
    private final Typeface font;
    private final SpannableStringBuilder out = new SpannableStringBuilder();

    private Typeset(int size, int width, Typeface font) {
        this.size = size;
        this.width = width;
        this.font = font;
    }

    static StaticLayout layout(String source, int mode, int size, int width, Typeface font,
                               Layout.Alignment alignment) {
        Typeset page = new Typeset(size, width, font);
        CharSequence value = source;
        if (mode == PaperText.MARKDOWN) {
            page.blocks(Markdown.parse(source), 0, "");
            value = page.out;
        } else if (mode == PaperText.LATEX) {
            page.object(new Equation(source, size, width, font));
            value = page.out;
        }
        return lines(value, size, width, font, alignment);
    }

    private static StaticLayout lines(CharSequence value, int size, int width, Typeface font,
                                      Layout.Alignment alignment) {
        TextPaint brush = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        brush.setTextSize(size);
        brush.setColor(Color.BLACK);
        brush.setTypeface(font);
        return StaticLayout.Builder.obtain(value, 0, value.length(), brush, width)
                .setAlignment(alignment).setLineSpacing(3, 1.06f)
                .setUseLineSpacingFromFallbacks(true)
                .setBreakStrategy(LineBreaker.BREAK_STRATEGY_SIMPLE).build();
    }

    private void mark(Object span, int from) {
        if (out.length() > from) out.setSpan(span, from, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }
    private void object(ReplacementSpan span) {
        int start = out.length();
        out.append('\ufffc');
        mark(span, start);
    }
    private void newline() {
        if (out.length() > 0 && out.charAt(out.length() - 1) != '\n') out.append('\n');
    }

    private void blocks(Node parent, int indent, String prefix) {
        int number = parent instanceof OrderedList ordered && ordered.getMarkerStartNumber() != null
                ? ordered.getMarkerStartNumber() : 1;
        for (Node n = parent.getFirstChild(); n != null; n = n.getNext()) {
            if (n instanceof TaskListItemMarker || n instanceof LinkReferenceDefinition) continue;
            newline();
            int start = out.length();
            int available = width - indent;
            if (available < 68) throw new PaperText.Problem("缩进层数过多，请简化列表或引用");
            if (n instanceof ListBlock) {
                blocks(n, indent, "");
                continue;
            }
            if (n instanceof ListItem) {
                String label = parent instanceof OrderedList ? number++ + ". " : "• ";
                if (n.getFirstChild() instanceof TaskListItemMarker task) label = task.isChecked() ? "☑ " : "☐ ";
                blocks(n, indent + (parent.getParent() instanceof ListItem ? size / 2 : 0), label);
                continue;
            }
            if (n instanceof BlockQuote) {
                blocks(n, indent + 12, "");
                mark(new QuoteSpan(Color.BLACK, 3, 7), start);
                continue;
            }
            out.append(prefix);
            prefix = "";
            if (n instanceof Paragraph || n instanceof Heading) {
                inline(n, available);
                if (n instanceof Heading h) {
                    mark(new StyleSpan(Typeface.BOLD), start);
                    mark(new RelativeSizeSpan(Math.max(1.04f, 1.52f - .1f * h.getLevel())), start);
                }
            } else if (n instanceof ThematicBreak) {
                object(new Rule(available));
            } else if (n instanceof FencedCodeBlock f) {
                if (List.of("math", "latex", "tex").contains(f.getInfo().trim())) {
                    object(new Equation(f.getLiteral(), size, available, font));
                    mark(new AlignmentSpan.Standard(Layout.Alignment.ALIGN_CENTER), start);
                } else code(f.getLiteral(), start);
            } else if (n instanceof IndentedCodeBlock c) {
                code(c.getLiteral(), start);
            } else if (n instanceof HtmlBlock html) {
                out.append(html.getLiteral().stripTrailing());
            } else if (n instanceof TableBlock) {
                table(n, available);
            }
            if (indent > 0) mark(new LeadingMarginSpan.Standard(indent), start);
        }
    }

    private void code(String content, int start) {
        out.append(content.stripTrailing().replace("\t", "    "));
        mark(new TypefaceSpan("monospace"), start);
        mark(new RelativeSizeSpan(.85f), start);
    }

    private void inline(Node parent, int available) {
        for (Node n = parent.getFirstChild(); n != null; n = n.getNext()) {
            int start = out.length();
            if (n instanceof Text t) out.append(t.getLiteral());
            else if (n instanceof HardLineBreak || n instanceof SoftLineBreak) newline();
            else if (n instanceof Code c) code(c.getLiteral(), start);
            else if (n instanceof HtmlInline html) {
                if (html.getLiteral().matches("(?i)<br\\s*/?>")) newline();
                else out.append(html.getLiteral());
            } else if (n instanceof Markdown.MathNode m) {
                if (m.display) newline();
                int before = out.length();
                object(new Equation(m.source, m.display ? size : Math.round(size * .94f), available, font));
                if (m.display) {
                    mark(new AlignmentSpan.Standard(Layout.Alignment.ALIGN_CENTER), before);
                    if (n.getNext() != null) newline();
                }
            } else if (n instanceof Image) {
                out.append("[图片");
                if (n.getFirstChild() != null) { out.append(" · "); inline(n, available); }
                out.append(']');
            } else {
                inline(n, available);
                if (n instanceof StrongEmphasis) mark(new StyleSpan(Typeface.BOLD), start);
                if (n instanceof Emphasis) mark(new StyleSpan(Typeface.ITALIC), start);
                if (n instanceof Strikethrough) mark(new StrikethroughSpan(), start);
                if (n instanceof Link) mark(new UnderlineSpan(), start);
            }
        }
    }

    private void table(Node table, int available) {
        for (Node section = table.getFirstChild(); section != null; section = section.getNext()) {
            for (Node row = section.getFirstChild(); row != null; row = row.getNext()) {
                int count = 0;
                for (Node c = row.getFirstChild(); c != null; c = c.getNext()) count++;
                if (count == 0) continue;
                int cellWidth = available / count - 10;
                if (count > 6 || cellWidth < 34) throw new PaperText.Problem("表格太宽，请分成不超过六列的小表");
                int textSize = Math.max(14, Math.min(Math.round(size * .84f), cellWidth / 2));
                List<StaticLayout> cells = new ArrayList<>();
                for (Node c = row.getFirstChild(); c != null; c = c.getNext()) {
                    TableCell cell = (TableCell) c;
                    Typeset local = new Typeset(textSize, cellWidth, font);
                    local.inline(cell, cellWidth);
                    if (cell.isHeader()) local.mark(new StyleSpan(Typeface.BOLD), 0);
                    Layout.Alignment align = cell.getAlignment() == TableCell.Alignment.RIGHT
                            ? Layout.Alignment.ALIGN_OPPOSITE : cell.getAlignment() == TableCell.Alignment.CENTER
                            ? Layout.Alignment.ALIGN_CENTER : Layout.Alignment.ALIGN_NORMAL;
                    cells.add(lines(local.out, textSize, cellWidth, font, align));
                }
                newline();
                object(new TableLine(available, cells));
            }
        }
    }

    private abstract static class ObjectSpan extends ReplacementSpan {
        int width, up, down;

        @Override public int getSize(Paint paint, CharSequence line, int start, int end, Paint.FontMetricsInt fm) {
            if (fm != null) {
                fm.top = fm.ascent = -up;
                fm.bottom = fm.descent = down;
                fm.leading = 0;
            }
            return width;
        }

        @Override public void draw(Canvas canvas, CharSequence line, int start, int end, float x,
                                  int top, int y, int bottom, Paint paint) {
            canvas.save();
            canvas.translate(x, y);
            paintObject(canvas);
            canvas.restore();
        }
        abstract void paintObject(Canvas canvas);
    }

    private static final class Rule extends ObjectSpan {
        Rule(int width) { this.width = width; up = down = 6; }
        @Override void paintObject(Canvas canvas) { canvas.drawRect(0, -1, width, 1, new Paint()); }
    }

    private static final class TableLine extends ObjectSpan {
        final List<StaticLayout> cells;
        TableLine(int width, List<StaticLayout> cells) {
            this.width = width;
            this.cells = cells;
            for (StaticLayout cell : cells) up = Math.max(up, cell.getHeight() + 9);
        }

        @Override void paintObject(Canvas canvas) {
            Paint p = new Paint();
            int i = 0;
            canvas.drawRect(0, -up, width, -up + 1, p);
            canvas.drawRect(0, -1, width, 0, p);
            for (StaticLayout cell : cells) {
                int x = i++ * width / cells.size();
                canvas.drawRect(x, -up, x + 1, 0, p);
                canvas.save();
                canvas.translate(x + 5, -up + (up - cell.getHeight()) / 2f);
                cell.draw(canvas);
                canvas.restore();
            }
            canvas.drawRect(width - 1, -up, width, 0, p);
        }
    }

    private static final class Equation extends ObjectSpan implements Formula.Surface {
        private final Paint brush = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        private final Formula.Box formula;
        private final float scale;
        private Canvas target;

        Equation(String source, int size, int available, Typeface font) {
            brush.setTypeface(font);
            brush.setStrokeCap(Paint.Cap.ROUND);
            formula = Formula.layout(source, size, this);
            if (formula.width() <= 0) throw new PaperText.Problem("公式内容为空");
            scale = Math.min(1, (available - 4f) / formula.width());
            if (scale * size < 11) throw new PaperText.Problem("公式过宽，请用双反斜杠分行");
            width = Math.min(available, (int) Math.ceil(formula.width() * scale) + 4);
            up = (int) Math.ceil(formula.up() * scale) + 4;
            down = (int) Math.ceil(formula.down() * scale) + 4;
        }

        private void configure(float size, int style) {
            brush.setTextSize(size);
            brush.setFakeBoldText(style == Formula.BOLD);
            brush.setTextSkewX(style == Formula.ITALIC ? -.17f : 0);
        }
        @Override public float width(String text, float size, int style) {
            configure(size, style);
            return brush.measureText(text);
        }
        @Override public void text(String text, float size, int style, float x, float baseline) {
            configure(size, style);
            target.drawText(text, x, baseline, brush);
        }
        @Override public void line(float x1, float y1, float x2, float y2, float weight) {
            brush.setStrokeWidth(Math.max(1.3f / scale, weight));
            target.drawLine(x1, y1, x2, y2, brush);
        }
        @Override void paintObject(Canvas canvas) {
            target = canvas;
            canvas.translate(2, 0);
            canvas.scale(scale, scale);
            formula.draw(this, 0, 0);
            target = null;
        }
    }
}
