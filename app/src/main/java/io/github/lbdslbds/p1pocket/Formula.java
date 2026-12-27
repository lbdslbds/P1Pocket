package io.github.lbdslbds.p1pocket;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static java.lang.Math.max;

/** A bounded, offline TeX math layout. Coordinates are relative to the baseline. */
final class Formula {
    static final int NORMAL = 0, ITALIC = 1, BOLD = 2;
    interface Surface {
        float width(String text, float size, int style);
        void text(String text, float size, int style, float x, float baseline);
        void line(float x1, float y1, float x2, float y2, float weight);
    }
    interface Ink { void draw(Surface pen, float x, float y); }
    record Box(float width, float up, float down, Ink ink) {
        void draw(Surface pen, float x, float y) { ink.draw(pen, x, y); }
    }
    private static final Box EMPTY = space(0);
    private static final Map<String, String> SYMBOL = new HashMap<>();
    static {
        String definitions = "alpha α beta β gamma γ delta δ epsilon ϵ varepsilon ε zeta ζ eta η theta θ "
                + "vartheta ϑ iota ι kappa κ lambda λ mu μ nu ν xi ξ omicron ο pi π varpi ϖ rho ρ "
                + "varrho ϱ sigma σ varsigma ς tau τ upsilon υ phi ϕ varphi φ chi χ psi ψ omega ω "
                + "Gamma Γ Delta Δ Theta Θ Lambda Λ Xi Ξ Pi Π Sigma Σ Upsilon Υ Phi Φ Psi Ψ Omega Ω "
                + "infty ∞ times × div ÷ cdot · ast ∗ pm ± mp ∓ leq ≤ le ≤ geq ≥ ge ≥ ne ≠ neq ≠ "
                + "approx ≈ equiv ≡ sim ∼ simeq ≃ propto ∝ ll ≪ gg ≫ circ ∘ bullet • partial ∂ nabla ∇ "
                + "in ∈ notin ∉ subset ⊂ subseteq ⊆ supset ⊃ supseteq ⊇ cup ∪ cap ∩ emptyset ∅ varnothing ∅ "
                + "to → gets ← rightarrow → leftarrow ← Rightarrow ⇒ Leftarrow ⇐ Leftrightarrow ⇔ "
                + "mapsto ↦ implies ⇒ iff ⇔ leftrightarrow ↔ longrightarrow ⟶ uparrow ↑ downarrow ↓ "
                + "forall ∀ exists ∃ neg ¬ land ∧ lor ∨ wedge ∧ vee ∨ perp ⊥ parallel ∥ angle ∠ triangle △ "
                + "ldots … dots … cdots ⋯ vdots ⋮ ddots ⋱ therefore ∴ because ∵ degree ° prime ′ "
                + "oplus ⊕ otimes ⊗ ell ℓ hbar ℏ Re ℜ Im ℑ langle ⟨ rangle ⟩ lvert | rvert | vert | Vert ‖ "
                + "lfloor ⌊ rfloor ⌋ lceil ⌈ rceil ⌉ lbrace { rbrace } colon : mid ∣ bmod mod";
        String[] tokens = definitions.split(" ");
        for (int i = 0; i < tokens.length; i += 2) SYMBOL.put(tokens[i], tokens[i + 1]);
    }

    static boolean knownSymbol(String command) { return SYMBOL.containsKey(command); }

    private final String source;
    private final Surface metrics;
    private int pos, depth;
    private Formula(String source, Surface metrics) { this.source = source; this.metrics = metrics; }

    static Box layout(String input, float size, Surface metrics) {
        String s = input.strip();
        for (String[] pair : new String[][]{{"$$","$$"}, {"$","$"}, {"\\[","\\]"}, {"\\(","\\)"}}) {
            if (s.startsWith(pair[0]) && s.endsWith(pair[1]) && s.length() >= pair[0].length() * 2) {
                s = s.substring(pair[0].length(), s.length() - pair[1].length()).strip();
                break;
            }
        }
        if (s.isEmpty()) throw new PaperText.Problem("公式内容为空");
        if (s.length() > PaperText.LIMIT) throw PaperText.tooLong();
        Formula parser = new Formula(s, metrics);
        List<List<Box>> lines = new ArrayList<>();
        do {
            lines.add(List.of(parser.row(size)));
        } while (parser.eat("\\\\"));
        if (parser.pos != s.length()) throw parser.error("多余的定界符");
        return lines.size() == 1 ? lines.get(0).get(0) : grid(lines, size, false);
    }

    private PaperText.Problem error(String what) {
        return new PaperText.Problem("公式第 " + (pos + 1) + " 位，" + what);
    }
    private char peek() { return pos < source.length() ? source.charAt(pos) : '\0'; }
    private void skip() { while (Character.isWhitespace(peek())) pos++; }
    private boolean at(String token) { return source.startsWith(token, pos); }
    private boolean eat(String token) {
        if (!at(token)) return false;
        pos += token.length();
        return true;
    }
    private void require(String token) {
        skip();
        if (!eat(token)) throw error("缺少 " + token);
    }
    private static boolean letter(char c) { return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z'); }
    private String command() {
        int start = pos;
        if (pos >= source.length()) throw error("命令不完整");
        if (letter(peek())) while (letter(peek())) pos++;
        else pos++;
        return source.substring(start, pos);
    }
    private String literal() {
        require("{");
        int start = pos;
        int nested = 1;
        while (pos < source.length()) {
            char c = source.charAt(pos++);
            if (c == '\\' && pos < source.length()) pos++;
            else if (c == '{') nested++;
            else if (c == '}' && --nested == 0) return source.substring(start, pos - 1);
        }
        throw error("缺少 }");
    }

    private Box row(float em) {
        List<Box> boxes = new ArrayList<>();
        while (true) {
            skip();
            if (pos == source.length() || peek() == '}' || peek() == '&' || at("\\\\")
                    || at("\\end{") || (at("\\right") && !at("\\rightarrow"))) break;
            boolean limits = at("\\sum") || at("\\prod") || at("\\lim") || at("\\bigcup") || at("\\bigcap");
            Box base = atom(em);
            skip();
            if (eat("\\limits")) limits = true;
            if (eat("\\nolimits")) limits = false;
            skip();
            Box upper = null, lower = null;
            while (peek() == '^' || peek() == '_') {
                boolean up = source.charAt(pos++) == '^';
                if ((up && upper != null) || (!up && lower != null)) throw error("同一位置的上下标重复");
                Box argument = atom(max(10, em * .68f));
                if (up) upper = argument;
                else lower = argument;
                skip();
            }
            if (lower != null || upper != null) {
                base = scripts(base, upper == null ? EMPTY : upper, lower == null ? EMPTY : lower, em, limits);
            }
            boxes.add(base);
        }
        return sequence(boxes);
    }

    private Box atom(float em) {
        if (++depth > 24) throw error("嵌套层数过多");
        skip();
        if (pos >= source.length() || "}_^&".indexOf(peek()) >= 0) throw error("缺少表达式");
        Box value;
        if (eat("{")) {
            value = row(em);
            require("}");
        } else if (eat("\\")) {
            value = function(command(), em);
        } else {
            int start = pos;
            pos += Character.charCount(source.codePointAt(pos));
            String glyph = source.substring(start, pos);
            if (glyph.equals("$")) throw error("请用 Markdown 模式混排文字和公式");
            if (glyph.equals("-")) glyph = "−";
            value = symbol(glyph, em, letter(glyph.charAt(0)) ? ITALIC : NORMAL);
        }
        depth--;
        return value;
    }

    private Box function(String name, float em) {
        float smaller = max(11, em * .84f);
        return switch (name) {
            case "frac", "dfrac", "tfrac", "binom" -> {
                float size = name.equals("dfrac") ? em : smaller;
                boolean binom = name.equals("binom");
                Box pair = fraction(atom(size), atom(size), em, !binom);
                yield binom ? delimit(pair, "(", ")", em) : pair;
            }
            case "sqrt" -> {
                skip();
                Box degree = EMPTY;
                if (eat("[")) {
                    int end = source.indexOf(']', pos);
                    if (end <= pos || end - pos > 5) throw error("请检查根指数");
                    degree = text(source.substring(pos, end), em * .55f, NORMAL);
                    pos = end + 1;
                }
                yield radical(degree, atom(em), em);
            }
            case "sum", "prod", "int", "iint", "iiint", "oint", "bigcup", "bigcap" -> {
                String mark = switch (name) {
                    case "sum" -> "∑"; case "prod" -> "∏"; case "int" -> "∫"; case "iint" -> "∬";
                    case "iiint" -> "∭"; case "oint" -> "∮"; case "bigcup" -> "⋃"; default -> "⋂";
                };
                yield text(mark, em * 1.32f, NORMAL);
            }
            case "sin", "cos", "tan", "cot", "sec", "csc", "log", "ln", "lg", "lim",
                 "limsup", "liminf", "exp", "det", "max", "min", "sup", "inf", "gcd",
                 "arcsin", "arccos", "arctan", "sinh", "cosh", "tanh", "mod" -> text(name + " ", em, NORMAL);
            case "text", "textrm", "mathrm", "operatorname", "mbox", "mathbf", "textbf", "mathit" -> {
                int style = name.equals("mathit") ? ITALIC : name.endsWith("bf") ? BOLD : NORMAL;
                String raw = literal().replace("\\{", "{").replace("\\}", "}")
                        .replace("\\$", "$").replace("\\%", "%").replace("\\_", "_");
                yield text(raw, em, style);
            }
            case "mathbb" -> {
                String set = literal();
                String result = switch (set) {
                    case "N" -> "ℕ"; case "Q" -> "ℚ"; case "R" -> "ℝ"; case "C" -> "ℂ";
                    case "Z" -> "ℤ"; case "P" -> "ℙ"; default -> throw error("暂不支持此黑板粗体符号");
                };
                yield text(result, em, NORMAL);
            }
            case "left" -> {
                String left = delimiter();
                Box inner = row(em);
                require("\\right");
                yield delimit(inner, left, delimiter(), em);
            }
            case "begin" -> environment(literal(), em);
            case "boxed", "vec", "hat", "overline", "bar", "underline" -> decorate(name, atom(em), em);
            case "displaystyle", "textstyle" -> EMPTY;
            case "quad" -> space(em);
            case "qquad" -> space(2 * em);
            case "!", ",", ":", ";", " " -> space(name.equals("!") ? -em * .1f : em * .22f);
            case "{", "}", "$", "_", "%", "#", "&" -> text(name, em, NORMAL);
            case "|" -> text("‖", em, NORMAL);
            default -> {
                String mapped = SYMBOL.get(name);
                if (mapped == null) throw error("暂不支持 \\" + name);
                yield symbol(mapped, em, NORMAL);
            }
        };
    }

    private String delimiter() {
        skip();
        if (eat(".")) return "";
        if (eat("\\")) {
            String cmd = command();
            if (cmd.equals("|")) return "‖";
            if (cmd.equals("{") || cmd.equals("}")) return cmd;
            if (SYMBOL.containsKey(cmd)) return SYMBOL.get(cmd);
        } else if ("[]()|<>".indexOf(peek()) >= 0) return source.substring(pos, ++pos);
        throw error("请检查括号");
    }

    private Box environment(String name, float em) {
        if (!List.of("matrix", "pmatrix", "bmatrix", "vmatrix", "cases", "aligned",
                "align", "align*", "equation", "equation*", "gathered").contains(name)) {
            throw error("暂不支持环境 " + name);
        }
        List<List<Box>> rows = new ArrayList<>();
        skip();
        while (!at("\\end{")) {
            if (rows.size() >= 48) throw error("矩阵行数过多");
            List<Box> cells = new ArrayList<>();
            do {
                if (cells.size() >= 12) throw error("矩阵列数过多");
                cells.add(row(em));
            } while (eat("&"));
            rows.add(cells);
            if (!eat("\\\\")) break;
            skip();
        }
        require("\\end{" + name + "}");
        if (rows.isEmpty()) throw error("矩阵为空");
        Box result = grid(rows, em, name.startsWith("align"));
        return switch (name) {
            case "pmatrix" -> delimit(result, "(", ")", em);
            case "bmatrix" -> delimit(result, "[", "]", em);
            case "vmatrix" -> delimit(result, "|", "|", em);
            case "cases" -> delimit(result, "{", "", em);
            default -> result;
        };
    }

    private Box symbol(String glyph, float em, int style) {
        Box t = text(glyph, em, style);
        if ("=+−±×÷<>≈≠≤≥→∈∉∝⇔⇒≡".contains(glyph)) {
            Box gap = space(em * .09f);
            return sequence(List.of(gap, t, gap));
        }
        return t;
    }

    private Box text(String glyph, float em, int style) {
        float w = metrics.width(glyph, em, style) + (style == ITALIC ? em * .055f : 0);
        return new Box(w, .88f * em, .27f * em, (p, x, y) -> p.text(glyph, em, style, x, y));
    }

    private static Box space(float width) { return new Box(width, 0, 0, (p, x, y) -> { }); }

    private static Box sequence(List<Box> boxes) {
        if (boxes.size() == 1) return boxes.get(0);
        float width = 0, up = 0, down = 0;
        for (Box b : boxes) {
            width += b.width;
            up = max(up, b.up);
            down = max(down, b.down);
        }
        return new Box(width, up, down, (p, x, y) -> {
            for (Box b : boxes) { b.draw(p, x, y); x += b.width; }
        });
    }

    private static Box scripts(Box base, Box high, Box low, float em, boolean limits) {
        float u = limits ? base.up + high.down : max(em * .46f, base.up * .64f);
        float d = limits ? base.down + low.up : max(em * .32f, base.down + em * .15f);
        float side = max(high.width, low.width);
        float w = limits ? max(base.width, side) : base.width + side;
        float up = high == EMPTY ? base.up : max(base.up, u + high.up);
        float down = low == EMPTY ? base.down : max(base.down, d + low.down);
        return new Box(w, up, down, (p, x, y) -> {
            base.draw(p, x + (limits ? (w - base.width) / 2 : 0), y);
            high.draw(p, x + (limits ? (w - high.width) / 2 : base.width), y - u);
            low.draw(p, x + (limits ? (w - low.width) / 2 : base.width), y + d);
        });
    }

    private static Box fraction(Box num, Box den, float em, boolean rule) {
        float w = max(num.width, den.width) + .24f * em;
        float axis = -.27f * em;
        float top = axis - .12f * em - num.down;
        float bottom = axis + .12f * em + den.up;
        return new Box(w, num.up - top, den.down + bottom, (p, x, y) -> {
            num.draw(p, x + (w - num.width) / 2, y + top);
            den.draw(p, x + (w - den.width) / 2, y + bottom);
            if (rule) p.line(x, y + axis, x + w, y + axis, em / 16);
        });
    }

    private static Box radical(Box index, Box inner, float em) {
        float start = max(.58f * em, index.width + .24f * em);
        float w = start + inner.width + .12f * em;
        float top = inner.up + .12f * em;
        float t = em / 16;
        return new Box(w, max(top + t, index.up + em * .4f), inner.down + t, (p, x, y) -> {
            float left = x + start - .55f * em;
            index.draw(p, x, y - em * .4f);
            p.line(left, y - em * .18f, left + em * .12f, y - em * .23f, t);
            p.line(left + em * .12f, y - em * .23f, left + em * .28f, y + inner.down, t);
            p.line(left + em * .28f, y + inner.down, x + start - em * .06f, y - top, t);
            p.line(x + start - em * .06f, y - top, x + w, y - top, t);
            inner.draw(p, x + start, y);
        });
    }

    private Box delimit(Box inner, String left, String right, float em) {
        float size = max(em, (inner.up + inner.down) * .94f);
        float shift = (inner.down - inner.up) / 2 + size * .31f;
        Box a = text(left, size, NORMAL), b = text(right, size, NORMAL);
        return new Box(a.width + inner.width + b.width, max(inner.up, a.up - shift),
                max(inner.down, a.down + shift), (p, x, y) -> {
                    a.draw(p, x, y + shift);
                    inner.draw(p, x + a.width, y);
                    b.draw(p, x + a.width + inner.width, y + shift);
                });
    }

    private static Box decorate(String name, Box inner, float em) {
        float margin = em * .16f, t = em / 16;
        boolean border = name.equals("boxed"), below = name.equals("underline");
        float pad = border ? margin : 0;
        float w = inner.width + 2 * pad;
        float up = inner.up + (below ? 0 : margin * 1.5f);
        float down = inner.down + (border || below ? margin : 0);
        return new Box(w, up + t, down + t, (p, x, y) -> {
            inner.draw(p, x + pad, y);
            float top = y - up + t;
            if (name.equals("hat")) {
                p.line(x, top + margin, x + w / 2, top, t);
                p.line(x + w / 2, top, x + w, top + margin, t);
            } else {
                if (!below) p.line(x, top, x + w, top, t);
                if (below || border) p.line(x, y + down, x + w, y + down, t);
                if (border) {
                    p.line(x, top, x, y + down, t);
                    p.line(x + w, top, x + w, y + down, t);
                } else if (name.equals("vec")) {
                    p.line(x + w - margin, top - margin / 2, x + w, top, t);
                    p.line(x + w - margin, top + margin / 2, x + w, top, t);
                }
            }
        });
    }

    private static Box grid(List<List<Box>> rows, float em, boolean aligned) {
        int cols = 0;
        for (List<Box> row : rows) cols = max(cols, row.size());
        float[] widths = new float[cols], bases = new float[rows.size()];
        float height = 0;
        for (int r = 0; r < rows.size(); r++) {
            List<Box> row = rows.get(r);
            float up = 0, down = 0;
            for (int c = 0; c < row.size(); c++) {
                Box b = row.get(c);
                widths[c] = max(widths[c], b.width);
                up = max(up, b.up);
                down = max(down, b.down);
            }
            bases[r] = height + up;
            height += up + down + em * .12f;
        }
        float gap = aligned ? em * .06f : em * .45f;
        float w = (cols - 1) * gap;
        for (float width : widths) w += width;
        float up = height / 2 + em * .26f;
        return new Box(w, up, max(0, height - up), (p, x, y) -> {
            for (int r = 0; r < rows.size(); r++) {
                float cx = x;
                for (int c = 0; c < rows.get(r).size(); c++) {
                    Box b = rows.get(r).get(c);
                    float delta = widths[c] - b.width;
                    b.draw(p, cx + (aligned ? (c % 2 == 0 ? delta : 0) : delta / 2), y - up + bases[r]);
                    cx += widths[c] + gap;
                }
            }
        });
    }
}
