package io.github.lbdslbds.p1pocket;

import java.util.ArrayList;
import java.util.List;

/** One OMML equation at a time. Translate structure, never run TeX or Word field instructions. */
final class OfficeMath {
    final String tag;
    String value = "";
    private final List<OfficeMath> children = new ArrayList<>();

    OfficeMath(String tag) { this.tag = tag; }

    OfficeMath add(String tag) {
        OfficeMath child = new OfficeMath(tag);
        children.add(child);
        return child;
    }

    private OfficeMath first(String key) {
        for (OfficeMath child : children) if (child.tag.equals(key)) return child;
        return null;
    }

    private String part(String key) {
        OfficeMath item = first(key);
        return item == null ? "" : item.tex();
    }

    private String prop(String name, String fallback) {
        OfficeMath properties = first(tag + "Pr");
        OfficeMath field = properties == null ? null : properties.first(name);
        return field == null ? fallback : field.value;
    }

    private String join(String key, String delimiter) {
        StringBuilder result = new StringBuilder();
        for (OfficeMath child : children) {
            if (child.tag.endsWith("Pr") || key != null && !child.tag.equals(key)) continue;
            if (result.length() > 0) result.append(delimiter);
            result.append(child.tex());
            if (result.length() > PaperText.LIMIT) throw new PaperText.Problem("Word 公式过长");
        }
        return result.toString();
    }

    private static String literal(String text) {
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if ("{}&_$#%".indexOf(c) >= 0) result.append('\\').append(c);
            else if (c == '\\') result.append('∖');
            else if (c == '^') result.append("\\text{^}");
            else if (Character.isWhitespace(c)) result.append("\\,");
            else result.append(c);
        }
        return result.toString();
    }

    private static String delim(String token) {
        return switch (token) {
            case "(", ")", "[", "]", "|", "<", ">" -> token;
            case "{", "}" -> "\\" + token;
            case "⟨" -> "\\langle ";
            case "⟩" -> "\\rangle ";
            case "‖" -> "\\|";
            case "" -> ".";
            default -> literal(token);
        };
    }

    private String script(String key) {
        String body = part(key);
        return body.isEmpty() ? "" : (key.equals("sub") ? "_" : "^") + "{" + body + "}";
    }

    String tex() {
        return switch (tag) {
            case "t" -> literal(value);
            case "f" -> {
                String rule = prop("type", "bar");
                if (rule.equals("noBar")) {
                    yield "\\begin{matrix}" + part("num") + "\\\\" + part("den") + "\\end{matrix}";
                }
                yield "\\frac"
                        + "{" + part("num") + "}{" + part("den") + "}";
            }
            case "rad" -> {
                String degree = part("deg");
                yield "\\sqrt" + (degree.isBlank() || "1".equals(prop("degHide", "0"))
                        ? "" : "[" + degree + "]") + "{" + part("e") + "}";
            }
            case "sSub", "sSup", "sSubSup" -> "{" + part("e") + "}" + script("sub") + script("sup");
            case "sPre" -> "{}" + script("sub") + script("sup") + "{" + part("e") + "}";
            case "nary" -> {
                String operator = switch (prop("chr", "∫")) {
                    case "∑", "Σ" -> "\\sum";
                    case "∏" -> "\\prod";
                    case "∫" -> "\\int";
                    case "∬" -> "\\iint";
                    case "∭" -> "\\iiint";
                    case "∮" -> "\\oint";
                    case "⋃" -> "\\bigcup";
                    case "⋂" -> "\\bigcap";
                    default -> literal(prop("chr", ""));
                };
                yield operator + script("sub") + script("sup") + "{" + part("e") + "}";
            }
            case "d" -> "\\left" + delim(prop("begChr", "(")) + join("e", literal(prop("sepChr", "|")))
                    + "\\right" + delim(prop("endChr", ")"));
            case "m" -> "\\begin{matrix}" + join("mr", "\\\\") + "\\end{matrix}";
            case "mr" -> join("e", "&");
            case "eqArr" -> "\\begin{gathered}" + join("e", "\\\\") + "\\end{gathered}";
            case "limLow", "limUpp" -> "{" + part("e") + "}\\limits"
                    + (tag.equals("limLow") ? "_" : "^") + "{" + part("lim") + "}";
            case "bar" -> (prop("pos", "top").equals("bot") ? "\\underline" : "\\overline")
                    + "{" + part("e") + "}";
            case "borderBox" -> "\\boxed{" + part("e") + "}";
            case "acc" -> {
                String mark = switch (prop("chr", "̂")) {
                    case "⃗", "→" -> "\\vec";
                    case "̄", "¯" -> "\\bar";
                    default -> "\\hat";
                };
                yield mark + "{" + part("e") + "}";
            }
            case "ctrlPr", "rPr", "argPr", "phantPr" -> "";
            default -> join(null, "");
        };
    }
}
