package com.dmv.hud;

import android.annotation.SuppressLint;
import android.app.*;
import android.bluetooth.*;
import android.bluetooth.le.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.location.*;
import android.os.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

@SuppressLint("MissingPermission")
public class HudService extends Service implements LocationListener {
    static final UUID SVC = UUID.fromString("6e400001-b5a3-f393-e0a9-e50e24dcca9e");
    static final UUID RX = UUID.fromString("6e400002-b5a3-f393-e0a9-e50e24dcca9e");
    static HudService self;
    static String status = "Chưa kết nối", speed = "-- km/h";
    static Runnable ui;
    private static int kmhNow, dir, dist;
    private static long fixAt, testUntil;
    private static String road = "";

    private final Handler h = new Handler(Looper.getMainLooper());
    private final ArrayDeque<byte[]> queue = new ArrayDeque<>();
    private BluetoothLeScanner scanner;
    private BluetoothGatt gatt;
    private BluetoothGattCharacteristic rx;
    private boolean writing, scanning;
    private int mtu = 23;

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("hud", MODE_PRIVATE); }

    static void send(String cmd) {
        if (cmd.startsWith("SPD:45;")) {   // nút Test tốc độ: giữ 45 trong 5 giây
            testUntil = SystemClock.elapsedRealtime() + 5000;
            frame();
            return;
        }
        HudService s = self;
        if (s != null) s.h.post(() -> s.enqueue(cmd));
    }

    static void frame() {
        HudService s = self;
        if (s != null) s.h.post(s::sendFrame);
    }

    // DIR của HUD v1.7: 0 thẳng, 1 trái, 2 phải, 3 quay đầu
    private void sendFrame() {
        long now = SystemClock.elapsedRealtime();
        int v = now < testUntil ? 45 : (now - fixAt < 3000 ? kmhNow : 0);
        enqueue("SPD:" + v + ";DIR:" + dir + ";DIST:" + dist
                + ";RD:" + (road.isEmpty() ? "READY" : road));
    }

    private final Runnable beat = new Runnable() {
        public void run() {
            sendFrame();
            h.postDelayed(this, 1000);
        }
    };

    static void nav(String title, String body) {
        String all = (title + " " + body).toLowerCase(Locale.ROOT);
        dir = all.contains("quay dau") || all.contains("u-turn") ? 3
                : all.contains("re phai") || all.contains("chech sang phai") || all.contains("turn right") ? 2
                : all.contains("re trai") || all.contains("chech sang trai") || all.contains("turn left") ? 1 : 0;
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("(\\d+(?:[.,]\\d+)?) ?(km|m)\\b").matcher(all);
        dist = 0;
        if (m.find()) dist = Math.round(Float.parseFloat(m.group(1).replace(',', '.'))
                * (m.group(2).equals("km") ? 1000 : 1));
        String r = (body.isEmpty() ? title : body).replace(';', ',').replace(':', '-');
        road = r.length() > 20 ? r.substring(0, 20) : r;
        frame();
    }

    static void clearNav() {
        dir = 0;
        dist = 0;
        road = "";
        frame();
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        self = this;
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("hud", "DMV-HUD", NotificationManager.IMPORTANCE_LOW));
        Notification n = new Notification.Builder(this, "hud")
                .setContentTitle("DMV-HUD đang chạy")
                .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
                .setContentIntent(PendingIntent.getActivity(this, 0,
                        new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE))
                .build();
        if (Build.VERSION.SDK_INT >= 29)
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                    | ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
        else startForeground(1, n);
        if (checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            LocationManager lm = getSystemService(LocationManager.class);
            if (lm.getAllProviders().contains(LocationManager.GPS_PROVIDER))
                lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, this);
        }
    }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        if (rx == null && gatt == null) scan.run();
        return START_NOT_STICKY;
    }

    private final Runnable scan = new Runnable() {
        public void run() {
            h.removeCallbacks(this);
            h.removeCallbacks(scanTimeout);
            if (scanning || gatt != null) return;
            BluetoothAdapter a = getSystemService(BluetoothManager.class).getAdapter();
            scanner = a != null && a.isEnabled() ? a.getBluetoothLeScanner() : null;
            if (scanner == null) { show("Hãy bật Bluetooth"); retry(); return; }
            List<ScanFilter> f = Arrays.asList(
                    new ScanFilter.Builder().setServiceUuid(new ParcelUuid(SVC)).build(),
                    new ScanFilter.Builder().setDeviceName("DMV-HUD").build());
            scanning = true;
            show("Đang tìm DMV-HUD...");
            scanner.startScan(f, new ScanSettings.Builder()
                    .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), found);
            h.postDelayed(scanTimeout, 10000);
        }
    };

    private final Runnable scanTimeout = () -> { stopScan(); show("Không tìm thấy HUD"); retry(); };

    private void retry() {
        if (prefs(this).getBoolean("auto", true)) h.postDelayed(scan, 5000);
    }

    private void stopScan() {
        if (scanning && scanner != null) {
            try { scanner.stopScan(found); } catch (IllegalStateException ignored) {}
        }
        scanning = false;
    }

    private final ScanCallback found = new ScanCallback() {
        @Override public void onScanResult(int type, ScanResult r) {
            if (!scanning) return;
            String mac = prefs(HudService.this).getString("mac", null);
            if (mac != null && !mac.equals(r.getDevice().getAddress())) return;
            h.removeCallbacks(scanTimeout);
            stopScan();
            show("Đang kết nối...");
            gatt = r.getDevice().connectGatt(HudService.this, false, cb, BluetoothDevice.TRANSPORT_LE);
        }
        @Override public void onScanFailed(int code) {
            h.removeCallbacks(scanTimeout);
            scanning = false;
            show("Lỗi quét BLE: " + code);
            retry();
        }
    };

    private final BluetoothGattCallback cb = new BluetoothGattCallback() {
        @Override public void onConnectionStateChange(BluetoothGatt g, int st, int state) {
            h.post(() -> {
                if (g != gatt) return;
                if (state == BluetoothProfile.STATE_CONNECTED && st == BluetoothGatt.GATT_SUCCESS) {
                    if (!g.requestMtu(247)) g.discoverServices();
                } else if (state == BluetoothProfile.STATE_DISCONNECTED) {
                    closeGatt();
                    show("Mất kết nối");
                    retry();
                } else g.disconnect();
            });
        }
        @Override public void onMtuChanged(BluetoothGatt g, int m, int st) {
            h.post(() -> {
                if (st == BluetoothGatt.GATT_SUCCESS) mtu = m;
                g.discoverServices();
            });
        }
        @Override public void onServicesDiscovered(BluetoothGatt g, int st) {
            h.post(() -> {
                if (g != gatt) return;
                BluetoothGattService s = g.getService(SVC);
                rx = s == null ? null : s.getCharacteristic(RX);
                if (rx == null) { show("Thiết bị không đúng dịch vụ"); g.disconnect(); return; }
                prefs(HudService.this).edit().putString("mac", g.getDevice().getAddress()).apply();
                show("Đã kết nối DMV-HUD");
                h.removeCallbacks(beat);
                beat.run();
            });
        }
        @Override public void onCharacteristicWrite(BluetoothGatt g, BluetoothGattCharacteristic c, int st) {
            h.post(() -> { writing = false; next(); });
        }
    };

    private void enqueue(String cmd) {
        if (rx == null) return;
        byte[] d = (cmd + "\n").getBytes(StandardCharsets.UTF_8);
        int max = mtu - 3;
        if (queue.size() > 40) queue.clear();
        for (int i = 0; i < d.length; i += max)
            queue.add(Arrays.copyOfRange(d, i, Math.min(d.length, i + max)));
        next();
    }

    @SuppressWarnings("deprecation")
    private void next() {
        if (writing || rx == null || gatt == null || queue.isEmpty()) return;
        byte[] d = queue.peek();
        boolean ok;
        if (Build.VERSION.SDK_INT >= 33)
            ok = gatt.writeCharacteristic(rx, d, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)
                    == BluetoothStatusCodes.SUCCESS;
        else {
            rx.setValue(d);
            ok = gatt.writeCharacteristic(rx);
        }
        writing = ok;
        if (ok) queue.poll();
        else h.postDelayed(this::next, 200);
    }

    private void closeGatt() {
        h.removeCallbacks(beat);
        if (gatt != null) gatt.close();
        gatt = null;
        rx = null;
        writing = false;
        mtu = 23;
        queue.clear();
    }

    private void show(String s) { status = s; refresh(); }
    private void refresh() { if (ui != null) ui.run(); }

    @Override public void onLocationChanged(Location l) {
        if (!l.hasSpeed()) return;
        int kmh = Math.round(l.getSpeed() * 3.6f);
        kmhNow = kmh < 3 ? 0 : kmh;
        fixAt = SystemClock.elapsedRealtime();
        speed = kmhNow + " km/h";
        refresh();
    }
    @Override public void onProviderEnabled(String p) {}
    @Override public void onProviderDisabled(String p) {}
    @Override public void onStatusChanged(String p, int s, Bundle b) {}

    @Override public void onDestroy() {
        h.removeCallbacksAndMessages(null);
        stopScan();
        if (gatt != null) gatt.disconnect();
        closeGatt();
        getSystemService(LocationManager.class).removeUpdates(this);
        self = null;
        speed = "-- km/h";
        show("Đã ngắt kết nối");
        super.onDestroy();
    }
}
