package io.github.lbdslbds.p1pocket;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.bluetooth.BluetoothSocketSettings;
import android.os.SystemClock;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/** Only used for a printer explicitly selected from the paired devices. */
@SuppressLint("MissingPermission")
final class ClassicLink implements P1.Link {
    private static final UUID SPP = UUID.fromString("00001101-0000-1000-8000-00805f9b34fb");
    private final BluetoothDevice device;
    private final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor();
    private volatile BluetoothSocket socket;
    private volatile long deadline;
    private InputStream in;
    private OutputStream out;

    ClassicLink(BluetoothDevice device) {
        this.device = device;
    }

    @Override public void open() throws IOException, InterruptedException {
        BluetoothSocketSettings settings = new BluetoothSocketSettings.Builder()
                .setSocketType(BluetoothSocket.TYPE_RFCOMM)
                .setRfcommUuid(SPP)
                .setAuthenticationRequired(true)
                .setEncryptionRequired(true)
                .build();
        socket = device.createUsingSocketSettings(settings);
        if (Thread.interrupted()) throw new InterruptedException();
        // Closing an RFCOMM socket unblocks connect(), read() and write().
        deadline = SystemClock.elapsedRealtime() + 18000;
        timer.scheduleWithFixedDelay(() -> {
            if (SystemClock.elapsedRealtime() >= deadline) close();
        }, 1, 1, TimeUnit.SECONDS);
        socket.connect();
        in = new BufferedInputStream(socket.getInputStream(), 1024);
        out = socket.getOutputStream();
    }

    @Override public void write(byte[] packet) throws IOException, InterruptedException {
        if (Thread.interrupted()) throw new InterruptedException();
        deadline = SystemClock.elapsedRealtime() + 15000;
        out.write(packet);
        out.flush();
        deadline = SystemClock.elapsedRealtime() + 12000;
    }

    // The serial socket can drain much faster than the thermal mechanism.
    @Override public void pace(int rows) throws InterruptedException {
        Thread.sleep(rows * 10L);
    }

    @Override public int readByte() throws IOException {
        int value = in.read();
        if (value == -1) throw new IOException("蓝牙已断开");
        return value;
    }

    @Override public void close() {
        timer.shutdownNow();
        BluetoothSocket active = socket;
        if (active != null) {
            try { active.close(); } catch (IOException ignored) { }
        }
    }
}
