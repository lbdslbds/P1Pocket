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
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.provider.Settings;
import android.text.Editable;
import android.text.Layout;
import android.text.TextWatcher;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.SeekBar;

import java.io.IOException;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

public final class MainActivity extends Activity {
    private static final int PHOTO = 1, NEARBY = 2;
    private static final int[] SIZES = {22, 30, 42};
    private static final Layout.Alignment[] ALIGNMENTS = {Layout.Alignment.ALIGN_NORMAL,
            Layout.Alignment.ALIGN_CENTER, Layout.Alignment.ALIGN_OPPOSITE};

    private final ScheduledThreadPoolExecutor renderer = new ScheduledThreadPoolExecutor(1);
    private Future<?> pending;
    private int generation;
    private Editor editor;
    private SharedPreferences preferences;
    private Uri image;
    private Raster sheet;
    private PrinterPicker.Target target;
    private PrinterPicker picker;
    private P1.Link active;
    private Thread job;
    private boolean cancelling;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        renderer.setRemoveOnCancelPolicy(true);
        renderer.setKeepAliveTime(8, TimeUnit.SECONDS);
        renderer.allowCoreThreadTimeOut(true);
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
        refresh();
    }

    private void importShare(Intent intent) {
        if (!Intent.ACTION_SEND.equals(intent.getAction()) || intent.getType() == null) return;
        if (intent.getType().startsWith("image/")) {
            Uri uri = intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri.class);
            if (uri != null && "content".equals(uri.getScheme())) image = uri;
            editor.tabs.choose(1);
        } else if ("text/plain".equals(intent.getType())) {
            CharSequence value = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
            if (value != null) editor.input.setText(value.toString());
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
        editor.tabs.onChange = () -> { hideKeyboard(); refresh(); };
        editor.size.onChange = editor.alignment.onChange = editor.treatment.onChange = this::refresh;
        editor.input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) { refresh(); }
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
            if (active != null) cancel();
            else if (sheet != null) bluetooth(target == null);
        });
    }

    private void hideKeyboard() {
        getSystemService(InputMethodManager.class)
                .hideSoftInputFromWindow(editor.root.getWindowToken(), 0);
        editor.input.clearFocus();
    }

    private void refresh() {
        int version = ++generation;
        if (pending != null) pending.cancel(true);
        sheet = null;
        editor.printButton(false, false, "打印");
        editor.message("", false);
        boolean picture = editor.tabs.selected == 1;
        editor.updateInput(picture, image != null);
        String value = editor.input.getText().toString();
        Uri source = image;
        if (picture ? source == null : value.trim().isEmpty()) {
            editor.receipt.show(null, picture ? "选一张图片看看效果" : "输入文字后自动预览");
            return;
        }
        int size = SIZES[editor.size.selected];
        Layout.Alignment align = ALIGNMENTS[editor.alignment.selected];
        boolean photo = editor.treatment.selected == 0;
        int threshold = editor.shade.getProgress() + 48;

        pending = renderer.schedule(() -> {
            try {
                Raster result = picture ? Renderer.image(getContentResolver(), source, photo, threshold)
                        : Renderer.text(value, size, align);
                boolean ink = result.hasInk();
                Bitmap preview = Renderer.preview(result);
                runOnUiThread(() -> {
                    if (version != generation) return;
                    sheet = ink ? result : null;
                    editor.receipt.show(preview, "");
                    editor.details.setText("384 × " + result.height + " 点  ·  约 "
                            + Math.max(1, Math.round(result.height * 25.4f / 203)) + " mm");
                    if (!ink) editor.message("预览是空白的，请调整内容或深浅", true);
                    editor.printButton(ink, false, "打印");
                });
            } catch (InterruptedException cancelled) {
                // A newer edit owns the preview.
            } catch (IOException | RuntimeException error) {
                runOnUiThread(() -> {
                    if (version != generation) return;
                    editor.receipt.show(null, "无法生成预览");
                    String hint = picture ? "无法读取图片，请重新选择" : "文字太长，请分次打印";
                    if (error instanceof IllegalArgumentException && error.getMessage() != null
                            && error.getMessage().startsWith("图片太长")) hint = "图片太长，请先裁剪再打印";
                    editor.message(hint, true);
                });
            }
        }, 140, TimeUnit.MILLISECONDS);
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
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
        if (active != null) return;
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
            BluetoothDevice device = adapter.getRemoteDevice(target.address());
            print(target.ble() ? new BleLink(this, device) : new ClassicLink(device), sheet);
        }
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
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
        enable(editor.tabs.row, enabled);
        editor.device.setEnabled(enabled);
        editor.root.setKeepScreenOn(!enabled);
    }

    private void print(P1.Link link, Raster snapshot) {
        active = link;
        cancelling = false;
        editing(false);
        editor.message("正在连接 " + target.name() + "…", false);
        editor.printButton(true, true, "取消打印");
        job = new Thread(() -> {
            String outcome;
            boolean success;
            try (link) {
                P1.print(link, snapshot, percent -> runOnUiThread(() -> {
                    if (active == link && !cancelling) editor.message(
                            percent == 100 ? "正在送纸…" : "正在发送  " + percent + "%", false);
                }));
                success = true;
                outcome = "已发送，请查看喵喵机出纸情况";
            } catch (IOException | RuntimeException | InterruptedException error) {
                success = false;
                outcome = "发送中断，请检查蓝牙、纸张或切换连接方式。重试前请先检查出纸。";
            }
            String text = outcome;
            boolean ok = success;
            runOnUiThread(() -> {
                if (active != link) return;
                active = null;
                job = null;
                editing(true);
                editor.printButton(sheet != null, false, "打印");
                editor.message(cancelling ? "已取消，已送出的部分仍可能打印" : text, !ok && !cancelling);
                if (ok && !cancelling) editor.print.performHapticFeedback(HapticFeedbackConstants.CONFIRM);
            });
        }, "P1-print");
        job.start();
    }

    private void cancel() {
        if (job == null || cancelling) return;
        cancelling = true;
        editor.message("正在停止发送…", false);
        job.interrupt();
        P1.Link link = active;
        new Thread(link::close, "P1-stop").start();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("text", editor.input.getText().toString());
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
        super.onStop();
    }

    @Override protected void onDestroy() {
        generation++;
        renderer.shutdownNow();
        cancel();
        active = null;
        super.onDestroy();
    }
}
