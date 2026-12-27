package io.github.lbdslbds.p1pocket;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanRecord;
import android.bluetooth.le.ScanResult;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelUuid;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;

@SuppressLint("MissingPermission")
final class PrinterPicker extends ScanCallback {
    record Target(String address, String name, boolean ble) { }

    private final Activity activity;
    private final Ui ui;
    private final Consumer<Target> choose;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Set<String> seen = new HashSet<>();
    private final LinearLayout list;
    private final TextView tip;
    private final AlertDialog dialog;
    private BluetoothLeScanner scanner;

    PrinterPicker(Activity activity, Ui ui, Consumer<Target> choose, boolean saved) {
        this.activity = activity;
        this.ui = ui;
        this.choose = choose;
        LinearLayout body = ui.box(true);
        ui.pad(body, 22, 8);
        tip = ui.label("", 14, R.color.dim, false);
        tip.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        ui.add(body, tip, 6);
        list = ui.box(true);
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(list);
        ui.add(body, scroll, 10);
        AlertDialog.Builder builder = new AlertDialog.Builder(activity)
                .setTitle("选择喵喵机 P1").setView(body)
                .setNegativeButton("取消", null)
                .setPositiveButton("蓝牙设置", (d, i) ->
                        activity.startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)));
        if (saved) builder.setNeutralButton("忘记选择", (d, i) -> choose.accept(null));
        dialog = builder.create();
        dialog.setOnDismissListener(d -> stopScan());
    }

    void show(BluetoothAdapter adapter) {
        dialog.show();
        try {
            for (BluetoothDevice device : adapter.getBondedDevices()) {
                String name = device.getName();
                if (device.getType() != BluetoothDevice.DEVICE_TYPE_LE && matches(name)) {
                    add(device, name, false);
                }
            }
            if (activity.checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN)
                    == PackageManager.PERMISSION_GRANTED) scanner = adapter.getBluetoothLeScanner();
            if (scanner == null) {
                finished();
            } else {
                tip.setText("正在搜索附近的 P1… 请打开打印机，并断开其他打印应用。");
                scanner.startScan(this);
                handler.postDelayed(this::finished, 12000);
            }
        } catch (SecurityException | IllegalStateException error) {
            stopScan();
            tip.setText("请开启蓝牙并允许「附近的设备」权限。");
        }
    }

    private static boolean matches(String name) {
        if (name == null) return false;
        String n = name.toLowerCase(Locale.ROOT).replaceAll("[ _-]", "");
        return (n.startsWith("paperang") || n.startsWith("miaomiaoji") || n.startsWith("喵喵机")
                || n.equals("p1") || n.startsWith("p1a1")) && !n.contains("p2") && !n.contains("p3");
    }

    @Override public void onScanResult(int callbackType, ScanResult result) {
        if (scanner == null || !result.isConnectable()) return;
        try {
            ScanRecord record = result.getScanRecord();
            String name = record == null ? null : record.getDeviceName();
            if (name == null) name = result.getDevice().getName();
            boolean service = record != null && record.getServiceUuids() != null
                    && record.getServiceUuids().contains(new ParcelUuid(BleLink.SERVICE));
            if (matches(name) || (name == null && service)) {
                add(result.getDevice(), name == null ? "Paperang P1" : name, true);
            }
        } catch (SecurityException e) {
            finished();
        }
    }

    private void add(BluetoothDevice device, String name, boolean ble) {
        String mac = device.getAddress();
        if (!seen.add(mac + ble)) return;
        Target target = new Target(mac, name, ble);
        LinearLayout row = ui.box(true);
        row.setGravity(Gravity.START);
        row.setBackground(ui.ripple(ui.color(R.color.tint), 14));
        row.setFocusable(true);
        ui.pad(row, 14, 12);
        row.addView(ui.label(name, 16, R.color.ink, true));
        row.addView(ui.label((ble ? "低功耗蓝牙" : "经典蓝牙 · 已配对") + "  ·  "
                + mac.substring(mac.length() - 5), 13, R.color.dim, false));
        row.setOnClickListener(v -> {
            dialog.dismiss();
            choose.accept(target);
        });
        ui.add(list, row, 8);
    }

    @Override public void onScanFailed(int errorCode) {
        if (scanner == null) return;
        stopScan();
        tip.setText("附近搜索未启动。请稍后重试，或在系统蓝牙设置中先配对 P1。");
    }

    private void finished() {
        stopScan();
        tip.setText(seen.isEmpty() ? "未找到 P1。请靠近并开机，或先在蓝牙设置中配对，再回来选择。"
                : "请选择自己的 P1。若有两种连接方式，可优先尝试经典蓝牙。");
    }

    private void stopScan() {
        handler.removeCallbacksAndMessages(null);
        BluetoothLeScanner active = scanner;
        scanner = null;
        if (active != null) {
            try { active.stopScan(this); } catch (SecurityException | IllegalStateException ignored) { }
        }
    }

    void dismiss() {
        stopScan();
        dialog.dismiss();
    }
}
