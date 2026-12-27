package io.github.lbdslbds.p1pocket;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.BluetoothStatusCodes;
import android.content.Context;
import android.os.SystemClock;

import java.io.IOException;
import java.util.Arrays;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;

/** One job owns one GATT session. Never run two ATT operations concurrently. */
@SuppressLint("MissingPermission")
final class BleLink extends BluetoothGattCallback implements P1.Link {
    static final UUID SERVICE = UUID.fromString("49535343-fe7d-4ae5-8fa9-9fafd205e455");
    private static final UUID TX = UUID.fromString("49535343-8841-43f4-a8d4-ecbe34729bb3");
    private static final UUID RX = UUID.fromString("49535343-1e4d-4bd9-ba61-23c647249616");
    private static final UUID CCC = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");

    private enum Step { CONNECT, SERVICES, NOTIFY, WRITE, FAILED }
    private static final byte[] EOF = new byte[0];
    private final ArrayBlockingQueue<Step> events = new ArrayBlockingQueue<>(8);
    private final ArrayBlockingQueue<byte[]> inbox = new ArrayBlockingQueue<>(32);
    private final BluetoothDevice device;
    private final Context context;
    private volatile BluetoothGatt gatt;
    private volatile int mtuPayload = 20;
    private BluetoothGattCharacteristic tx;
    private int writeMode;
    private byte[] incoming = EOF;
    private int offset;
    private long deadline;

    BleLink(Context context, BluetoothDevice device) {
        this.context = context.getApplicationContext();
        this.device = device;
    }

    @Override public void open() throws IOException, InterruptedException {
        gatt = device.connectGatt(context, false, this, BluetoothDevice.TRANSPORT_LE);
        if (gatt == null) throw new IOException("无法建立低功耗蓝牙连接");
        await(Step.CONNECT);
        if (!gatt.discoverServices()) throw new IOException("无法查询蓝牙服务");
        await(Step.SERVICES);
        BluetoothGattService service = gatt.getService(SERVICE);
        if (service == null) throw new IOException("没有识别到 P1 串口服务");
        tx = service.getCharacteristic(TX);
        BluetoothGattCharacteristic rx = service.getCharacteristic(RX);
        if (tx == null || rx == null) throw new IOException("蓝牙特征不匹配");
        int properties = tx.getProperties();
        if ((properties & BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0) {
            writeMode = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE;
        } else if ((properties & BluetoothGattCharacteristic.PROPERTY_WRITE) != 0) {
            writeMode = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT;
        } else {
            throw new IOException("打印机不支持写入");
        }
        BluetoothGattDescriptor ccc = rx.getDescriptor(CCC);
        boolean notify = (rx.getProperties() & BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0;
        byte[] mode = notify ? BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                : BluetoothGattDescriptor.ENABLE_INDICATION_VALUE;
        if (ccc == null || !gatt.setCharacteristicNotification(rx, true)
                || gatt.writeDescriptor(ccc, mode) != BluetoothStatusCodes.SUCCESS) {
            throw new IOException("无法订阅打印机回执");
        }
        await(Step.NOTIFY);
        gatt.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH);
        // Use the default 20-byte payload on older printers. Accept a larger
        // value only if the platform has actually negotiated it.
    }

    private void await(Step expected) throws IOException, InterruptedException {
        Step received = events.poll(expected == Step.CONNECT ? 16 : 8, TimeUnit.SECONDS);
        if (received != expected) throw new IOException("蓝牙连接中断或超时");
    }

    @Override public void write(byte[] packet) throws IOException, InterruptedException {
        for (int pos = 0; pos < packet.length; ) {
            if (Thread.interrupted()) throw new InterruptedException();
            int end = Math.min(packet.length, pos + mtuPayload);
            byte[] part = Arrays.copyOfRange(packet, pos, end);
            if (gatt.writeCharacteristic(tx, part, writeMode) != BluetoothStatusCodes.SUCCESS) {
                throw new IOException("打印机暂时无法接收数据");
            }
            await(Step.WRITE);
            pos = end;
        }
        deadline = SystemClock.elapsedRealtime() + 12000;
    }

    @Override public int readByte() throws IOException, InterruptedException {
        if (offset == incoming.length) {
            incoming = inbox.poll(Math.max(0, deadline - SystemClock.elapsedRealtime()),
                    TimeUnit.MILLISECONDS);
            if (incoming == null || incoming.length == 0) throw new IOException("未收到打印机回执");
            offset = 0;
        }
        return incoming[offset++] & 255;
    }

    @Override public void onConnectionStateChange(BluetoothGatt g, int status, int state) {
        if (status == BluetoothGatt.GATT_SUCCESS && state == BluetoothProfile.STATE_CONNECTED) {
            events.offer(Step.CONNECT);
        } else if (status != BluetoothGatt.GATT_SUCCESS || state == BluetoothProfile.STATE_DISCONNECTED) {
            events.offer(Step.FAILED);
            inbox.offer(EOF);
        }
    }

    @Override public void onServicesDiscovered(BluetoothGatt g, int status) {
        events.offer(status == BluetoothGatt.GATT_SUCCESS ? Step.SERVICES : Step.FAILED);
    }

    @Override public void onMtuChanged(BluetoothGatt g, int mtu, int status) {
        if (status == BluetoothGatt.GATT_SUCCESS && mtu >= 23) mtuPayload = Math.min(182, mtu - 3);
    }

    @Override public void onDescriptorWrite(BluetoothGatt g, BluetoothGattDescriptor d, int status) {
        events.offer(status == BluetoothGatt.GATT_SUCCESS ? Step.NOTIFY : Step.FAILED);
    }

    @Override public void onCharacteristicWrite(BluetoothGatt g, BluetoothGattCharacteristic c, int status) {
        events.offer(status == BluetoothGatt.GATT_SUCCESS ? Step.WRITE : Step.FAILED);
    }

    @Override public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic c,
                                                   byte[] value) {
        if (RX.equals(c.getUuid()) && value.length > 0 && !inbox.offer(value)) events.offer(Step.FAILED);
    }

    @Override public synchronized void close() {
        BluetoothGatt active = gatt;
        if (active == null) return;
        try { active.disconnect(); } catch (SecurityException ignored) { }
        try { active.close(); } catch (SecurityException ignored) { }
    }
}
