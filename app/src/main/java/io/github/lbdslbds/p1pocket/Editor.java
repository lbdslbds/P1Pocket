package io.github.lbdslbds.p1pocket;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/** All measurements are in dp except the printer's dot dimensions. */
final class Editor {
    static final int LIMIT = PaperText.LIMIT;
    final Ui ui;
    final FrameLayout root;
    final LinearLayout textCard, imageCard, docCard, docOptions;
    final CheckBox styled, allPages, onlyPart;
    final LinearLayout pieces;
    final TextView pdfLayout, backPart, partInfo, forwardPart;
    final TextView pickDoc, docTitle, docHint, previous, page, next;
    final Ui.Segment tabs, size, alignment, treatment, pdfStyle, wordSize;
    final EditText input;
    final SeekBar shade;
    final TextView device, sample, open, font, count, select, details, status, print;
    final ReceiptView receipt;

    Editor(Ui ui) {
        this.ui = ui;
        root = new FrameLayout(ui.context);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets i = insets.getInsets(WindowInsets.Type.systemBars()
                    | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
            v.setPadding(i.left, i.top, i.right, i.bottom);
            return WindowInsets.CONSUMED;
        });
        LinearLayout column = new LinearLayout(ui.context) {
            @Override protected void onMeasure(int w, int h) {
                int width = Math.min(ui.dp(620), MeasureSpec.getSize(w));
                super.onMeasure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), h);
            }
        };
        column.setOrientation(LinearLayout.VERTICAL);
        root.addView(column, new FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT, Gravity.CENTER_HORIZONTAL));
        ScrollView scroll = new ScrollView(ui.context);
        scroll.setVerticalScrollBarEnabled(false);
        column.addView(scroll, new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1));
        LinearLayout body = ui.box(true);
        ui.pad(body, 20, 12);
        scroll.addView(body, MATCH_PARENT, WRAP_CONTENT);

        LinearLayout header = ui.box(false);
        ImageView logo = new ImageView(ui.context);
        logo.setImageResource(R.drawable.cat);
        logo.setBackground(ui.round(ui.color(R.color.brand), 13));
        ui.pad(logo, 3, 3);
        logo.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        header.addView(logo, ui.dp(40), ui.dp(40));
        TextView title = ui.label(ui.context.getString(R.string.app_name), 25, R.color.ink, true);
        title.setAccessibilityHeading(true);
        title.setPaddingRelative(ui.dp(10), 0, 0, 0);
        title.setSingleLine();
        header.addView(title, Ui.fill());
        device = ui.button("", 14);
        device.setMaxWidth(ui.dp(160));
        device.setEllipsize(TextUtils.TruncateAt.END);
        device.setBackground(ui.ripple(ui.color(R.color.tint), 24));
        device.setCompoundDrawablesRelative(ui.icon(R.drawable.ic_bluetooth, 19, ui.color(R.color.accent)),
                null, ui.icon(R.drawable.ic_down, 16, ui.color(R.color.accent)), null);
        device.setCompoundDrawablePadding(ui.dp(4));
        ui.pad(device, 12, 0);
        header.addView(device);
        ui.add(body, header, 0);

        tabs = ui.new Segment("打印内容", new String[]{"文字", "图片", "文档"},
                new int[]{R.drawable.ic_text, R.drawable.ic_picture, R.drawable.ic_document}, false, true);
        ui.add(body, tabs.row, 18);

        textCard = card();
        input = new EditText(ui.context) {
            @Override public boolean dispatchTouchEvent(android.view.MotionEvent event) {
                if (canScrollVertically(-1) || canScrollVertically(1)) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                return super.dispatchTouchEvent(event);
            }
        };
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setGravity(Gravity.TOP | Gravity.START);
        input.setTextSize(18);
        input.setMinLines(3);
        input.setMaxLines(6);
        input.setHint("输入文字、Markdown 或 LaTeX 公式…");
        input.setHintTextColor(ui.color(R.color.hint));
        input.setTextColor(ui.color(R.color.ink));
        input.setBackground(null);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(LIMIT)});
        input.setPadding(ui.dp(9), ui.dp(10), ui.dp(9), 0);
        input.setVerticalScrollBarEnabled(true);
        input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        ui.add(textCard, input, 0);
        styled = check("以 Markdown 格式打印");
        styled.setVisibility(View.GONE);
        styled.setChecked(true);
        ui.add(textCard, styled, 0);
        LinearLayout tools = ui.box(false);
        sample = ui.button("", 14);
        ui.pad(sample, 5, 0);
        tools.addView(sample);
        open = ui.button("打开", 14);
        open.setContentDescription("打开文本文件");
        open.setMinWidth(ui.dp(48));
        tools.addView(open);
        font = ui.button("字体", 14);
        font.setMinWidth(ui.dp(54));
        font.setCompoundDrawablesRelative(null, null, ui.icon(R.drawable.ic_down, 16,
                ui.color(R.color.accent)), null);
        ui.pad(font, 4, 0);
        tools.addView(font);
        count = ui.label("", 13, R.color.dim, false);
        count.setGravity(Gravity.END);
        ui.pad(count, 3, 0);
        count.setSingleLine(true);
        count.setEllipsize(TextUtils.TruncateAt.START);
        tools.addView(count, Ui.fill());
        ui.add(textCard, tools, 0);
        divider(textCard, 0);
        LinearLayout format = ui.box(false);
        size = ui.new Segment("打印字号", new String[]{"小", "标准", "大"}, null, false, false);
        size.choose(1);
        alignment = ui.new Segment("文字对齐", new String[]{"左对齐", "居中", "右对齐"},
                new int[]{R.drawable.ic_left, R.drawable.ic_center, R.drawable.ic_right}, true, false);
        format.addView(size.row, Ui.fill());
        View separator = new View(ui.context);
        separator.setBackgroundColor(ui.color(R.color.line));
        LinearLayout.LayoutParams line = new LinearLayout.LayoutParams(ui.dp(1), ui.dp(24));
        line.setMargins(ui.dp(6), 0, ui.dp(6), 0);
        format.addView(separator, line);
        format.addView(alignment.row, Ui.fill());
        ui.add(textCard, format, 8);
        ui.add(body, textCard, 14);

        imageCard = card();
        select = ui.button("", 16);
        select.setBackground(ui.ripple(ui.color(R.color.tint), 14));
        select.setMinHeight(ui.dp(64));
        ui.add(imageCard, select, 2);
        treatment = ui.new Segment("图片处理", new String[]{"照片抖动", "线稿黑白"}, null, false, false);
        ui.add(imageCard, treatment.row, 12);
        divider(imageCard, 8);
        LinearLayout adjust = ui.box(false);
        ui.pad(adjust, 8, 0);
        adjust.addView(ui.label("浅", 14, R.color.dim, true));
        shade = new SeekBar(ui.context);
        shade.setMax(160);
        shade.setProgress(80);
        shade.setContentDescription("黑白深浅");
        shade.setProgressTintList(ColorStateList.valueOf(ui.color(R.color.accent)));
        shade.setMinimumHeight(ui.dp(48));
        adjust.addView(shade, Ui.fill());
        adjust.addView(ui.label("深", 14, R.color.dim, true));
        ui.add(imageCard, adjust, 4);
        ui.add(body, imageCard, 14);
        imageCard.setVisibility(View.GONE);

        docCard = card();
        pickDoc = ui.button("", 16);
        pickDoc.setBackground(ui.ripple(ui.color(R.color.tint), 14));
        pickDoc.setMinHeight(ui.dp(60));
        ui.add(docCard, pickDoc, 2);
        docTitle = ui.label("", 15, R.color.ink, true);
        docTitle.setSingleLine(true);
        docTitle.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        ui.pad(docTitle, 10, 0);
        ui.add(docCard, docTitle, 12);
        docHint = ui.label("", 13, R.color.dim, false);
        ui.pad(docHint, 10, 4);
        ui.add(docCard, docHint, 4);
        docOptions = ui.box(true);
        pdfStyle = ui.new Segment("PDF 处理", new String[]{"清晰文字", "图文混合"}, null, false, false);
        wordSize = ui.new Segment("Word 字号", new String[]{"小", "标准", "大"}, null, false, false);
        wordSize.choose(1);
        pdfLayout = ui.button("", 14);
        pdfLayout.setContentDescription("PDF 版面设置");
        pdfLayout.setBackground(ui.ripple(ui.color(R.color.soft), 12));
        pdfLayout.setCompoundDrawablesRelative(null, null,
                ui.icon(R.drawable.ic_down, 19, ui.color(R.color.accent)), null);
        ui.pad(pdfLayout, 12, 0);
        ui.add(docOptions, pdfLayout, 6);
        ui.add(docOptions, pdfStyle.row, 4);
        ui.add(docOptions, wordSize.row, 4);
        divider(docOptions, 8);
        LinearLayout pager = ui.box(false);
        previous = ui.button("上一页", 14);
        page = ui.button("", 14);
        next = ui.button("下一页", 14);
        ui.pad(previous, 8, 0);
        ui.pad(next, 8, 0);
        pager.addView(previous);
        pager.addView(page, Ui.fill());
        pager.addView(next);
        ui.add(docOptions, pager, 4);
        pieces = ui.box(false);
        backPart = ui.button("上一段", 14);
        forwardPart = ui.button("下一段", 14);
        ui.pad(backPart, 8, 0);
        ui.pad(forwardPart, 8, 0);
        partInfo = ui.label("", 14, R.color.ink, true);
        partInfo.setGravity(Gravity.CENTER);
        pieces.addView(backPart);
        pieces.addView(partInfo, Ui.fill());
        pieces.addView(forwardPart);
        ui.add(docOptions, pieces, 0);
        onlyPart = check("只打印预览的这一段");
        ui.add(docOptions, onlyPart, 0);
        allPages = check("打印全部页面");
        ui.add(docOptions, allPages, 0);
        ui.add(docCard, docOptions, 0);
        ui.add(body, docCard, 14);
        docCard.setVisibility(View.GONE);

        LinearLayout previewHeading = ui.box(false);
        TextView heading = ui.label("打印预览", 17, R.color.ink, true);
        heading.setAccessibilityHeading(true);
        previewHeading.addView(heading, Ui.fill());
        details = ui.label("", 13, R.color.dim, false);
        details.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        previewHeading.addView(details);
        ui.add(body, previewHeading, 22);
        receipt = new ReceiptView(ui.context);
        ui.add(body, receipt, 12);

        LinearLayout footer = ui.box(true);
        ui.pad(footer, 20, 12);
        status = ui.label("", 14, R.color.dim, false);
        status.setGravity(Gravity.CENTER);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        status.setVisibility(View.GONE);
        status.setPadding(0, 0, 0, ui.dp(10));
        ui.add(footer, status, 0);
        print = ui.button("打印", 17);
        print.setMinHeight(ui.dp(56));
        ui.add(footer, print, 0);
        column.addView(footer, MATCH_PARENT, WRAP_CONTENT);
    }

    CheckBox check(String label) {
        CheckBox box = new CheckBox(ui.context);
        box.setText(label);
        box.setTextColor(ui.color(R.color.ink));
        box.setTextSize(15);
        box.setMinimumHeight(ui.dp(48));
        return box;
    }

    void document(String name, boolean pdf, int index, int pages, PdfLayout.Settings settings,
                  int part, int total, int columns, String note) {
        boolean open = name != null;
        ui.caption(pickDoc, open ? "更换文档" : "选择文档", R.drawable.ic_document, 21,
                ui.color(R.color.accent));
        docTitle.setText(open ? name : "PDF 和 Word 文档");
        docHint.setText(!open ? "支持 .pdf、.docx 和 .doc，可预览并按页打印。"
                : pdf ? total > 1 ? "先从左到右，再从上到下。相邻段有少量重叠。"
                                  : "按纸宽缩放，可调整裁边、放大和分段。"
                : note != null ? note : "按纸宽重新排版，切换字号后会重新分页。");
        pdfLayout.setVisibility(pdf ? View.VISIBLE : View.GONE);
        pdfLayout.setText(ui.context.getString(R.string.pdf_layout, settings.trim() ? "自动裁边" : "原边距",
                settings.zoom() == 1 ? "适宽" : settings.zoom() + "×",
                settings.cuts() == 1 ? "自动分段" : "纵向 " + settings.cuts() + " 段"));
        boolean multiple = pdf && total > 1;
        pieces.setVisibility(multiple ? View.VISIBLE : View.GONE);
        onlyPart.setVisibility(multiple ? View.VISIBLE : View.GONE);
        if (multiple) {
            partInfo.setText(ui.context.getString(R.string.pdf_position, part + 1, total,
                    part / columns + 1, part % columns + 1));
            backPart.setEnabled(part > 0);
            forwardPart.setEnabled(part + 1 < total);
            backPart.setAlpha(part > 0 ? 1 : .36f);
            forwardPart.setAlpha(part + 1 < total ? 1 : .36f);
        }
        docOptions.setVisibility(open ? View.VISIBLE : View.GONE);
        pdfStyle.row.setVisibility(pdf ? View.VISIBLE : View.GONE);
        wordSize.row.setVisibility(pdf ? View.GONE : View.VISIBLE);
        previous.setEnabled(index > 0);
        previous.setAlpha(index > 0 ? 1 : .36f);
        next.setEnabled(index + 1 < pages);
        next.setAlpha(index + 1 < pages ? 1 : .36f);
        page.setText(pages == 0 ? "读取中…" : "第 " + (index + 1) + " / " + pages + " 页");
        page.setEnabled(pages > 1);
        allPages.setVisibility(pages > 1 ? View.VISIBLE : View.GONE);
    }

    private LinearLayout card() {
        LinearLayout c = ui.box(true);
        c.setBackground(ui.round(ui.color(R.color.card), 22));
        c.setElevation(ui.dp(1));
        ui.pad(c, 10, 10);
        return c;
    }

    private void divider(LinearLayout parent, int top) {
        View line = new View(ui.context);
        line.setBackgroundColor(ui.color(R.color.line));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH_PARENT, Math.max(1, ui.dp(.8f)));
        lp.setMargins(ui.dp(8), ui.dp(top), ui.dp(8), 0);
        parent.addView(line, lp);
    }

    void updateInput(boolean hasImage) {
        textCard.setVisibility(tabs.selected == 0 ? View.VISIBLE : View.GONE);
        imageCard.setVisibility(tabs.selected == 1 ? View.VISIBLE : View.GONE);
        docCard.setVisibility(tabs.selected == 2 ? View.VISIBLE : View.GONE);
        boolean empty = input.length() == 0;
        ui.caption(sample, empty ? "插入示例" : "清空", empty ? R.drawable.ic_spark : R.drawable.ic_trash,
                17, ui.color(empty ? R.color.accent : R.color.dim));
        count.setText(ui.context.getString(R.string.character_count, input.length(), LIMIT));
        ui.caption(select, hasImage ? "更换图片" : "选择图片", R.drawable.ic_picture, 22, ui.color(R.color.accent));
        details.setText(R.string.specs);
    }

    void showFormat(String fontName) {
        font.setText(fontName);
        font.setContentDescription("打印字体，" + fontName);
    }

    void message(String text, boolean error) {
        status.setText(text);
        status.setTextColor(ui.color(error ? R.color.error : R.color.dim));
        status.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
    }

    void printButton(boolean ready, boolean printing, String title) {
        boolean enabled = ready || printing;
        print.setEnabled(enabled);
        int bg = ui.color(printing ? R.color.tint : ready ? R.color.button : R.color.disabled);
        int tint = printing ? ui.color(R.color.accent) : ready ? ui.color(R.color.on_button) : ui.color(R.color.on_disabled);
        print.setBackground(ui.ripple(bg, 20));
        ui.caption(print, title, printing ? R.drawable.ic_stop : R.drawable.ic_print, 22, tint);
    }
}
