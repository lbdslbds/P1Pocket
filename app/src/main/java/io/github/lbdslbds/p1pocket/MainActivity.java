package io.github.lbdslbds.p1pocket;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.provider.Settings;
import android.text.Editable;
import android.text.Layout;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.style.TypefaceSpan;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.SeekBar;

import java.io.IOException;

public final class MainActivity extends Activity implements PrintJobService.Listener {
    private static final int PHOTO = 1, NEARBY = 2, DOCUMENT = 3, FONT = 4,
            BOOK = 5, NOTIFY = 6, RESTORE = 7;
    private static final int[] SIZES = {22, 30, 42};
    private static final Layout.Alignment[] ALIGNMENTS = {Layout.Alignment.ALIGN_NORMAL,
            Layout.Alignment.ALIGN_CENTER, Layout.Alignment.ALIGN_OPPOSITE};

    private final PreviewTasks previews = new PreviewTasks();
    private Editor editor;
    private SharedPreferences preferences;
    private Uri image;
    private Uri fontSource, sharedDocument;
    private int fontIndex;
    private Typeface typeface = PrintFiles.system(0);
    private boolean importing, oversizedShare;
    private Raster sheet;
    private PrinterPicker.Target target;
    private PrinterPicker picker;
    private int sourceHint, pageIndex, pageCount;
    private Uri bookUri, restoreBook;
    private PdfLayout.Settings pdfLayout = PdfLayout.Settings.DEFAULT;
    private int partIndex, partCount = 1, partColumns = 1;
    private String bookNote;
    private PaperBook book;
    private boolean printing, requestingNotice;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        preferences = getSharedPreferences("printer", MODE_PRIVATE);
        String address = preferences.getString("address", "");
        if (BluetoothAdapter.checkBluetoothAddress(address)) {
            target = new PrinterPicker.Target(address, preferences.getString("name", "P1"),
                    preferences.getBoolean("ble", true));
        }
        editor = new Editor(new Ui(this));
        setContentView(editor.root);
        if (state != null) {
            editor.input.setText(state.getString("text", ""));
            sourceHint = state.getInt("sourceHint");
            editor.styled.setChecked(state.getBoolean("styled", true));
            restoreBook = state.getParcelable("book", Uri.class);
            pageIndex = state.getInt("page");
            editor.pdfStyle.choose(state.getInt("pdfStyle"));
            pdfLayout = new PdfLayout.Settings(state.getBoolean("crop", true),
                    state.getInt("zoom", 1), state.getInt("cuts", 1));
            partIndex = state.getInt("part");
            editor.onlyPart.setChecked(state.getBoolean("onlyPart"));
            editor.wordSize.choose(state.getInt("wordSize", 1));
            editor.allPages.setChecked(state.getBoolean("all"));
            requestingNotice = state.getBoolean("requestingNotice");
            fontIndex = state.getInt("fontIndex");
            typeface = PrintFiles.system(fontIndex);
            fontSource = state.getParcelable("fontSource", Uri.class);
            editor.size.choose(state.getInt("size", 1));
            editor.alignment.choose(state.getInt("alignment"));
            editor.treatment.choose(state.getInt("treatment"));
            editor.shade.setProgress(state.getInt("shade", 80));
            image = state.getParcelable("image", Uri.class);
            editor.tabs.choose(state.getInt("tab"));
        } else {
            importShare(getIntent());
        }
        bind();
        showTarget();
        editor.showFormat(PrintFiles.NAMES[fontIndex]);
        if (sharedDocument != null) load(sharedDocument, DOCUMENT);
        else if (fontSource != null) load(fontSource, FONT);
        else {
            restoreOrRefresh();
            if (oversizedShare) editor.message(PaperText.tooLong().getMessage(), true);
        }
    }

    private void importShare(Intent intent) {
        if (Intent.ACTION_VIEW.equals(intent.getAction()) && "content".equals(intent.getScheme())) {
            sharedDocument = intent.getData();
            editor.tabs.choose(2);
            return;
        }
        if (!Intent.ACTION_SEND.equals(intent.getAction()) || intent.getType() == null) return;
        if (intent.getType().startsWith("image/")) {
            Uri uri = intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri.class);
            if (uri != null && "content".equals(uri.getScheme())) image = uri;
            editor.tabs.choose(1);
        } else {
            sourceHint = PaperText.format("", intent.getType(), PaperText.PLAIN);
            CharSequence value = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
            Uri uri = intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri.class);
            if (uri != null && "content".equals(uri.getScheme())) sharedDocument = uri;
            else if (value != null && value.length() > PaperText.LIMIT) oversizedShare = true;
            else if (value != null) editor.input.setText(value.toString());
        }
    }

    private void bind() {
        editor.device.setOnClickListener(v -> bluetooth(true));
        editor.sample.setOnClickListener(v -> {
            if (editor.input.length() == 0) {
                editor.input.setText(getString(R.string.example));
                editor.input.setSelection(editor.input.length());
            } else {
                new AlertDialog.Builder(this).setMessage("清空当前文字？")
                        .setNegativeButton("取消", null)
                        .setPositiveButton("清空", (d, which) -> editor.input.setText(""))
                        .show();
            }
        });
        editor.styled.setOnClickListener(v -> refresh());
        editor.pickDoc.setOnClickListener(v -> chooseFile(BOOK));
        editor.previous.setOnClickListener(v -> goTo(pageIndex - 1));
        editor.next.setOnClickListener(v -> goTo(pageIndex + 1));
        editor.page.setOnClickListener(v -> jump());
        editor.pdfStyle.onChange = this::refresh;
        editor.pdfLayout.setOnClickListener(v -> adjustPdf());
        editor.backPart.setOnClickListener(v -> showPart(partIndex - 1));
        editor.forwardPart.setOnClickListener(v -> showPart(partIndex + 1));
        editor.onlyPart.setOnClickListener(v -> {
            if (editor.onlyPart.isChecked()) editor.allPages.setChecked(false);
            updatePrint();
        });
        editor.wordSize.onChange = () -> {
            pageIndex = pageCount = 0;
            editor.allPages.setChecked(false);
            refresh();
        };
        editor.allPages.setOnClickListener(v -> {
            if (editor.allPages.isChecked()) editor.onlyPart.setChecked(false);
            updatePrint();
        });
        editor.open.setOnClickListener(v -> {
            if (editor.input.length() == 0) chooseFile(DOCUMENT);
            else new AlertDialog.Builder(this).setMessage("打开文件将替换当前输入的内容。")
                    .setPositiveButton("选择文件", (d, i) -> chooseFile(DOCUMENT))
                    .setNegativeButton("取消", null).show();
        });
        editor.font.setOnClickListener(v -> chooseFont());
        editor.tabs.onChange = () -> {
            hideKeyboard();
            if (editor.tabs.selected != 2 && book != null) book.trim();
            if (editor.tabs.selected != 0 && fontSource != null) typeface = null;
            refresh();
        };
        editor.size.onChange = editor.alignment.onChange = editor.treatment.onChange = this::refresh;
        editor.input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) {
                if (!importing) sourceHint = PaperText.PLAIN;
                if (s.length() == 0) {
                    editor.styled.setChecked(true);
                }
                refresh();
            }
        });
        editor.select.setOnClickListener(v -> {
            try {
                startActivityForResult(new Intent(MediaStore.ACTION_PICK_IMAGES).setType("image/*"), PHOTO);
            } catch (ActivityNotFoundException unavailable) {
                startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), PHOTO);
            }
        });
        editor.shade.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                if (fromUser) refresh();
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { }
            @Override public void onStopTrackingTouch(SeekBar bar) { }
        });
        editor.print.setOnClickListener(v -> {
            if (PrintJobService.busy()) PrintJobService.cancel();
            else if (sheet != null && all()) {
                new AlertDialog.Builder(this).setTitle("连续打印 " + pageCount + " 页？")
                        .setMessage("从第一页开始，包含所有分段，跳过空白内容。请确认纸卷余量。")
                        .setNegativeButton("取消", null)
                        .setPositiveButton("全部打印", (d, which) -> bluetooth(target == null)).show();
            } else if (sheet != null && wholePage()) {
                new AlertDialog.Builder(this).setTitle("打印本页 " + partCount + " 段？")
                        .setMessage("先从左到右，再从上到下。各段边缘有少量重叠。")
                        .setNegativeButton("取消", null)
                        .setPositiveButton("打印整页", (d, which) -> bluetooth(target == null)).show();
            } else if (sheet != null) bluetooth(target == null);
        });
    }

    private boolean all() {
        return editor.tabs.selected == 2 && pageCount > 1 && editor.allPages.isChecked();
    }

    private boolean wholePage() {
        return editor.tabs.selected == 2 && partCount > 1 && !editor.onlyPart.isChecked();
    }

    private void showPart(int part) {
        if (part < 0 || part >= partCount || part == partIndex) return;
        partIndex = part;
        refresh();
    }

    private void firstPart() {
        partIndex = 0;
        partCount = partColumns = 1;
        editor.onlyPart.setChecked(false);
    }

    private void adjustPdf() {
        Ui ui = editor.ui;
        android.widget.LinearLayout content = ui.box(true);
        ui.pad(content, 20, 10);
        android.widget.CheckBox crop = editor.check("自动裁剪空白边距");
        crop.setChecked(pdfLayout.trim());
        ui.add(content, crop, 0);
        ui.add(content, ui.label("放大倍数", 15, R.color.ink, true), 10);
        Ui.Segment zoom = ui.new Segment("放大倍数", new String[]{"适宽", "2×", "3×"}, null, false, false);
        zoom.choose(pdfLayout.zoom() - 1);
        ui.add(content, zoom.row, 4);
        ui.add(content, ui.label("纵向分段", 15, R.color.ink, true), 12);
        Ui.Segment cuts = ui.new Segment("纵向分段", new String[]{"自动", "2 段", "3 段"}, null, false, false);
        cuts.choose(pdfLayout.cuts() - 1);
        ui.add(content, cuts.row, 4);
        android.widget.TextView note = ui.label("", 14, R.color.dim, false);
        ui.add(content, note, 10);
        zoom.onChange = cuts.onChange = () -> {
            int x = zoom.selected + 1, y = cuts.selected + 1;
            note.setText(getString(R.string.pdf_plan, x == 1 ? "按纸宽打印" : "横向分成 " + x + " 列",
                    x * y == 1 ? "通常 1 段" : "至少 " + x * y + " 段"));
        };
        zoom.onChange.run();
        new AlertDialog.Builder(this).setTitle("PDF 版面").setView(content)
                .setNegativeButton("取消", null)
                .setPositiveButton("应用", (d, which) -> {
                    pdfLayout = new PdfLayout.Settings(crop.isChecked(), zoom.selected + 1, cuts.selected + 1);
                    firstPart();
                    editor.allPages.setChecked(false);
                    refresh();
                }).show();
    }

    private void updatePrint() {
        if (PrintJobService.busy() || importing) return;
        boolean enabled = sheet != null && (sheet.hasInk() || all() || wholePage());
        editor.printButton(enabled, false, all() ? "打印全部 " + pageCount + " 页"
                : wholePage() ? "打印本页 " + partCount + " 段"
                : editor.tabs.selected == 2 && partCount > 1 ? "打印第 " + (partIndex + 1) + " 段"
                : editor.tabs.selected == 2 && pageCount > 1 ? "打印第 " + (pageIndex + 1) + " 页" : "打印");
    }

    private void goTo(int index) {
        if (index >= 0 && index < pageCount && index != pageIndex) {
            pageIndex = index;
            firstPart();
            refresh();
        }
    }

    private void jump() {
        android.widget.EditText input = new android.widget.EditText(this);
        input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        input.setHint("1 – " + pageCount);
        AlertDialog prompt = new AlertDialog.Builder(this).setTitle("跳到指定页")
                .setView(input).setPositiveButton("确定", null).setNegativeButton("取消", null).create();
        prompt.setOnShowListener(d -> prompt.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            int n = 0;
            try { n = Integer.parseInt(input.getText().toString()); } catch (NumberFormatException ignored) { }
            if (n < 1 || n > pageCount) input.setError("请输入 1 至 " + pageCount);
            else {
                goTo(n - 1);
                prompt.dismiss();
            }
        }));
        prompt.show();
    }

    private void chooseFile(int request) {
        hideKeyboard();
        // Some providers mark .md, .tex and font files as application/octet-stream.
        Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        try {
            startActivityForResult(Intent.createChooser(pick,
                    request == FONT ? "选择本地 TTF 或 OTF 字体" :
                            request == BOOK ? "选择 PDF 或 Word 文档" : "选择文本或文档"), request);
        } catch (ActivityNotFoundException e) {
            editor.message("未找到系统文件选择器", true);
        }
    }

    private void chooseFont() {
        hideKeyboard();
        CharSequence[] options = new CharSequence[PrintFiles.NAMES.length];
        for (int i = 0; i < PrintFiles.CUSTOM; i++) {
            SpannableString label = new SpannableString(PrintFiles.NAMES[i] + "    纸喵 Aa 123");
            label.setSpan(new TypefaceSpan(PrintFiles.system(i)), 0, label.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            options[i] = label;
        }
        options[PrintFiles.CUSTOM] = "选择本地字体（TTF / OTF）";
        new AlertDialog.Builder(this).setTitle("打印字体")
                .setSingleChoiceItems(options, fontIndex, (dialog, index) -> {
                    dialog.dismiss();
                    if (index == PrintFiles.CUSTOM) chooseFile(FONT);
                    else {
                        fontSource = null;
                        fontIndex = index;
                        typeface = PrintFiles.system(index);
                        editor.showFormat(PrintFiles.NAMES[index]);
                        refresh();
                    }
                }).setNegativeButton("取消", null).show();
    }

    private void load(Uri uri, int request) {
        if (importing || !"content".equals(uri.getScheme())) return;
        boolean font = request == FONT;
        importing = true;
        int version = previews.next();
        editing(false);
        if (!PrintJobService.busy()) editor.printButton(false, false, "正在读取…");
        previews.load(() -> {
            try {
                Typeface chosen = font ? PrintFiles.loadFont(getContentResolver(), uri) : null;
                String name = font ? "" : PrintFiles.name(getContentResolver(), uri);
                PaperBook opened = font ? null : PaperBook.open(getApplicationContext(), uri, name,
                        getContentResolver().getType(uri));
                if (opened == null && (request == BOOK || request == RESTORE)) {
                    throw new PaperText.Problem("请选择 PDF、DOCX 或 DOC 文档");
                }
                PrintFiles.Document doc = font || opened != null ? null
                        : PrintFiles.read(getContentResolver(), uri, name, PaperText.PLAIN);
                runOnUiThread(() -> {
                    if (!previews.accepts(version)) return;
                    if (font) {
                        fontIndex = PrintFiles.CUSTOM;
                        fontSource = uri;
                        typeface = chosen;
                    } else if (opened != null) {
                        book = opened;
                        bookNote = null;
                        bookUri = uri;
                        pageCount = 0;
                        if (request != RESTORE) {
                            pageIndex = 0;
                            firstPart();
                            editor.allPages.setChecked(false);
                            editor.tabs.choose(2);
                        }
                    } else {
                        editor.styled.setChecked(true);
                        sourceHint = doc.mode();
                        editor.input.setText(doc.text());
                        editor.input.setSelection(0);
                        editor.tabs.choose(0);
                    }
                    loaded();
                });
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
            } catch (IOException | RuntimeException e) {
                runOnUiThread(() -> {
                    if (!previews.accepts(version)) return;
                    if (font && fontIndex == PrintFiles.CUSTOM && typeface == PrintFiles.system(0)) {
                        fontIndex = 0;
                        fontSource = null;
                    }
                    loaded();
                    editor.message(e instanceof PaperText.Problem ? e.getMessage() :
                            (font ? "无法读取字体，请选择本地 TTF 或 OTF 文件" : "无法读取文档，请检查文件或重新选择"), true);
                });
            }
        });
    }

    private void loaded() {
        importing = false;
        previews.trim(editor.receipt, book);
        editing(!PrintJobService.busy());
        editor.showFormat(PrintFiles.NAMES[fontIndex]);
        restoreOrRefresh();
    }

    private void restoreOrRefresh() {
        if (restoreBook != null) {
            Uri uri = restoreBook;
            restoreBook = null;
            load(uri, RESTORE);
        } else refresh();
    }

    private void hideKeyboard() {
        getSystemService(InputMethodManager.class)
                .hideSoftInputFromWindow(editor.root.getWindowToken(), 0);
        editor.input.clearFocus();
    }

    private int bookStyle() {
        return book != null && book.pdf() ? editor.pdfStyle.selected : editor.wordSize.selected;
    }

    private void documentInfo() {
        editor.document(book == null ? null : book.title, book != null && book.pdf(), pageIndex, pageCount,
                pdfLayout, partIndex, partCount, partColumns, bookNote);
    }

    private void refresh() {
        if (importing) return;
        int version = previews.next();
        sheet = null;
        boolean picture = editor.tabs.selected == 1;
        boolean document = editor.tabs.selected == 2;
        editor.updateInput(image != null);
        documentInfo();
        if (PrintJobService.busy()) return;
        updatePrint();
        editor.message("", false);
        String value = document || picture ? "" : editor.input.getText().toString();
        Uri source = image;
        PaperBook open = book;
        if (picture ? source == null : document ? open == null : value.trim().isEmpty()) {
            if (!picture && !document) editor.styled.setVisibility(View.GONE);
            editor.receipt.show(null, picture ? "选一张图片看看效果"
                    : document ? "选择文档后按页预览" : "输入文字后自动预览");
            return;
        }
        int size = SIZES[editor.size.selected];
        int hintMode = sourceHint;
        boolean formatted = editor.styled.isChecked();
        int number = pageIndex, style = bookStyle(), segment = partIndex;
        PdfLayout.Settings options = pdfLayout;
        Typeface selectedFont = typeface;
        Uri customFont = fontSource;
        Layout.Alignment align = ALIGNMENTS[editor.alignment.selected];
        boolean photo = editor.treatment.selected == 0;
        int threshold = editor.shade.getProgress() + 48;
        if (document) editor.receipt.show(null, "正在排版…");
        previews.post(() -> {
            try {
                PaperBook.Page page = document ? open.read(getApplicationContext(), number, style, options, segment) : null;
                AutoFormat format = document || picture ? null : AutoFormat.detect(value, hintMode);
                if (format != null) runOnUiThread(() -> {
                    if (previews.accepts(version)) {
                        editor.styled.setVisibility(format.detected() ? View.VISIBLE : View.GONE);
                    }
                });
                Typeface font = selectedFont;
                if (format != null && font == null) {
                    try {
                        font = PrintFiles.loadFont(getContentResolver(), customFont);
                    } catch (IOException | RuntimeException missing) {
                        throw new PaperText.Problem("无法重新读取自选字体，请重新选择字体");
                    }
                }
                Typeface resolvedFont = font;
                Raster result = document ? page.raster() : picture
                        ? Renderer.image(getContentResolver(), source, photo, threshold)
                        : Renderer.text(value, size, align, format, formatted, resolvedFont);
                boolean ink = result.hasInk();
                runOnUiThread(() -> {
                    if (!previews.complete(version) || PrintJobService.busy()) return;
                    if (document) {
                        pageCount = page.count();
                        partCount = page.parts();
                        partColumns = page.columns();
                        bookNote = page.note();
                        documentInfo();
                    }
                    if (format != null) typeface = resolvedFont;
                    sheet = result;
                    editor.receipt.show(result, "");
                    editor.details.setText(getString(R.string.dimensions, result.height,
                            Math.max(1, Math.round(result.height * 25.4f / 203))));
                    if (!ink) editor.message(document ? "本页为空白，连续打印时将跳过"
                            : "预览是空白的，请调整内容或深浅", true);
                    updatePrint();
                });
            } catch (InterruptedException cancelled) {
                // A newer edit owns the preview.
            } catch (IOException | RuntimeException error) {
                runOnUiThread(() -> {
                    if (!previews.complete(version) || PrintJobService.busy()) return;
                    editor.receipt.show(null, "无法生成预览");
                    String hint = document ? "无法读取页面，请先将文档保存到手机"
                            : picture ? "无法读取图片，请重新选择" : "无法排版，请检查格式或分段输入";
                    if (error instanceof PaperText.Problem) hint = error.getMessage();
                    if (error instanceof IllegalArgumentException && error.getMessage() != null
                            && error.getMessage().startsWith("图片太长")) hint = "图片太长，请先裁剪再打印";
                    editor.message(hint, true);
                });
            }
        });
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if ((code == FONT || code == DOCUMENT || code == BOOK) && result == RESULT_OK
                && data != null && data.getData() != null) load(data.getData(), code);
        if (code == PHOTO && result == RESULT_OK && data != null && data.getData() != null
                && "content".equals(data.getData().getScheme())) {
            image = data.getData();
            refresh();
        }
    }

    private void showTarget() {
        editor.device.setText(target == null ? "选择打印机" : target.name());
        editor.device.setContentDescription(target == null ? "选择打印机"
                : "切换打印机，已选 " + target.name() + (target.ble() ? "，低功耗蓝牙" : "，经典蓝牙"));
    }

    private void select(PrinterPicker.Target printer) {
        target = printer;
        SharedPreferences.Editor write = preferences.edit().clear();
        if (printer != null) {
            write.putString("name", printer.name()).putString("address", printer.address())
                    .putBoolean("ble", printer.ble());
        }
        write.apply();
        showTarget();
        editor.message(printer == null ? "已忘记打印机" : "已选择 "
                + (printer.ble() ? "低功耗蓝牙" : "经典蓝牙") + "，点「打印」发送", false);
    }

    private boolean granted(String permission) {
        return checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    @SuppressLint("MissingPermission")
    private void bluetooth(boolean choose) {
        if (PrintJobService.busy() || importing) return;
        hideKeyboard();
        BluetoothManager manager = getSystemService(BluetoothManager.class);
        BluetoothAdapter adapter = manager == null ? null : manager.getAdapter();
        if (adapter == null) {
            editor.message("这台设备没有可用的蓝牙适配器", true);
            return;
        }
        if (!granted(Manifest.permission.BLUETOOTH_CONNECT)
                || (choose && !granted(Manifest.permission.BLUETOOTH_SCAN))) {
            requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT,
                    Manifest.permission.BLUETOOTH_SCAN}, NEARBY);
            return;
        }
        if (!adapter.isEnabled()) {
            new AlertDialog.Builder(this).setMessage("请先打开手机蓝牙，再连接喵喵机。")
                    .setPositiveButton("蓝牙设置", (d, i) ->
                            startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)))
                    .setNegativeButton("取消", null).show();
        } else if (choose || target == null) {
            picker = new PrinterPicker(this, editor.ui, this::select, target != null);
            picker.show(adapter);
        } else if (sheet != null) {
            SharedPreferences ui = getSharedPreferences("ui", MODE_PRIVATE);
            if (!granted(Manifest.permission.POST_NOTIFICATIONS) && !ui.getBoolean("asked", false)) {
                ui.edit().putBoolean("asked", true).apply();
                requestingNotice = true;
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, NOTIFY);
                return;
            }
            BluetoothDevice device = adapter.getRemoteDevice(target.address());
            P1.Link link = target.ble() ? new BleLink(this, device) : new ClassicLink(device);
            Raster preview = sheet;
            PaperBook document = book == null ? null : book.forPrint();
            int style = bookStyle(), index = pageIndex;
            boolean everyPage = all();
            int count = everyPage ? pageCount : 1;
            int selected = partIndex, pieces = partCount;
            PdfLayout.Settings options = pdfLayout;
            android.content.Context app = getApplicationContext();
            P1.Parts pages = !everyPage && !wholePage() ? (i, j) -> new P1.Piece(preview, 1)
                    : (i, j) -> {
                        int number = everyPage ? i : index;
                        if (number == index && j == selected) return new P1.Piece(preview, pieces);
                        PaperBook.Page rendered = document.read(app, number, style, options, j);
                        return new P1.Piece(rendered.raster(), rendered.parts());
                    };
            if (!PrintJobService.startParts(this, link, count, pages)) {
                editor.message("无法启动打印任务，请返回应用后重试", true);
            }
        }
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (code == NOTIFY && requestingNotice) {
            requestingNotice = false;
            if (sheet != null) bluetooth(false);
            return;
        }
        if (code != NEARBY) return;
        if (granted(Manifest.permission.BLUETOOTH_CONNECT)
                && granted(Manifest.permission.BLUETOOTH_SCAN)) {
            bluetooth(true);
        } else {
            new AlertDialog.Builder(this).setMessage("连接和搜索 P1 需要「附近的设备」权限。仍可以离线编辑和预览。")
                    .setNegativeButton("取消", null).setPositiveButton("应用设置", (d, i) ->
                            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.parse("package:" + getPackageName())))).show();
        }
    }

    private static void enable(View view, boolean enabled) {
        view.setEnabled(enabled);
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) enable(group.getChildAt(i), enabled);
        }
    }

    private void editing(boolean enabled) {
        enable(editor.textCard, enabled);
        enable(editor.imageCard, enabled);
        enable(editor.docCard, enabled);
        enable(editor.tabs.row, enabled);
        editor.device.setEnabled(enabled);
        editor.root.setKeepScreenOn(!enabled);
    }

    @Override public void printing(String message, boolean stopping) {
        if (!printing) {
            printing = true;
            editing(false);
        }
        editor.message(message, false);
        editor.printButton(!stopping, !stopping, stopping ? "正在取消…" : "取消打印");
    }

    @Override public void finished(String message, boolean error, boolean cancelled) {
        printing = false;
        editing(!importing);
        if (sheet == null) refresh();
        else {
            documentInfo();
            updatePrint();
        }
        editor.message(message, error);
        if (!error && !cancelled) editor.print.performHapticFeedback(HapticFeedbackConstants.CONFIRM);
    }

    @Override protected void onStart() {
        super.onStart();
        boolean retry = previews.resume();
        PrintJobService.observe(this);
        if (printing && !PrintJobService.busy()) {
            printing = false;
            editing(!importing);
            documentInfo();
            updatePrint();
            if (sheet == null) retry = true;
        }
        if (retry && !PrintJobService.busy()) refresh();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("text", editor.input.getText().toString());
        out.putInt("sourceHint", sourceHint);
        out.putBoolean("styled", editor.styled.isChecked());
        out.putParcelable("book", bookUri);
        out.putInt("page", pageIndex);
        out.putInt("wordSize", editor.wordSize.selected);
        out.putInt("pdfStyle", editor.pdfStyle.selected);
        out.putBoolean("crop", pdfLayout.trim());
        out.putInt("zoom", pdfLayout.zoom());
        out.putInt("cuts", pdfLayout.cuts());
        out.putInt("part", partIndex);
        out.putBoolean("onlyPart", editor.onlyPart.isChecked());
        out.putBoolean("all", editor.allPages.isChecked());
        out.putBoolean("requestingNotice", requestingNotice);
        out.putInt("fontIndex", fontIndex);
        out.putParcelable("fontSource", fontSource);
        out.putInt("size", editor.size.selected);
        out.putInt("alignment", editor.alignment.selected);
        out.putInt("treatment", editor.treatment.selected);
        out.putInt("shade", editor.shade.getProgress());
        out.putInt("tab", editor.tabs.selected);
        out.putParcelable("image", image);
    }

    @Override protected void onStop() {
        if (picker != null) {
            picker.dismiss();
            picker = null;
        }
        PrintJobService.detach(this);
        previews.pause(editor.receipt, book);
        if (fontSource != null) typeface = null;
        super.onStop();
    }

    @Override public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= TRIM_MEMORY_UI_HIDDEN && editor != null) previews.trim(editor.receipt, book);
    }

    @Override protected void onDestroy() {
        previews.close();
        PrintJobService.detach(this);
        super.onDestroy();
    }
}
