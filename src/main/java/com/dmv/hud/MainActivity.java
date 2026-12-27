package com.dmv.hud;

import android.Manifest;
import android.app.Activity;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;

public class MainActivity extends Activity {
    private static final String[] TABS = {"Trang chủ", "Hiển thị", "Thông báo", "Kiểm tra"};
    private final LinearLayout[] pages = new LinearLayout[4];
    private final Button[] tabs = new Button[4];
    private LinearLayout page;
    private TextView title, perm;
    private SharedPreferences p;
    private int current;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        p = HudService.prefs(this);
        LinearLayout main = column();
        main.setBackgroundColor(Color.parseColor("#121212"));
        main.setFitsSystemWindows(true);

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(32, 24, 32, 24);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.logo);
        head.addView(logo, new LinearLayout.LayoutParams(110, 110));
        title = new TextView(this);
        title.setTextSize(22);
        title.setTextColor(Color.WHITE);
        title.setPadding(28, 0, 0, 0);
        head.addView(title);
        main.addView(head);

        FrameLayout body = new FrameLayout(this);
        main.addView(body, new LinearLayout.LayoutParams(-1, 0, 1f));
        LinearLayout bar = new LinearLayout(this);
        for (int i = 0; i < 4; i++) {
            final int n = i;
            pages[i] = column();
            pages[i].setPadding(40, 16, 40, 40);
            ScrollView sc = new ScrollView(this);
            sc.addView(pages[i]);
            body.addView(sc);
            tabs[i] = new Button(this);
            tabs[i].setText(TABS[i]);
            tabs[i].setTextSize(11);
            tabs[i].setAllCaps(false);
            tabs[i].setBackgroundColor(Color.parseColor("#1E1E1E"));
            tabs[i].setOnClickListener(v -> select(n));
            bar.addView(tabs[i], new LinearLayout.LayoutParams(0, -2, 1f));
        }
        main.addView(bar);

        page = pages[0];
        TextView status = text("", 16, "#AAAAAA");
        TextView speed = text("", 54, "#00E676");
        HudService.ui = () -> { status.setText(HudService.status); speed.setText(HudService.speed); };
        button("BẢN ĐỒ / TỐC ĐỘ / KM", "#F57F17", () -> startActivity(new Intent(this, MapActivity.class)));
            button("TÌM ĐƯỜNG (GOOGLE MAPS)", "#1565C0", () ->
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q="))));    button("KẾT NỐI HUD", "#2E7D32", this::connect);
        button("NGẮT KẾT NỐI", "#C62828", () -> stopService(new Intent(this, HudService.class)));
        toggle("Tự động kết nối lại", "auto");
        button("GHÉP HUD KHÁC", "#455A64", () -> {
            p.edit().remove("mac").apply();
            stopService(new Intent(this, HudService.class));
            new Handler(Looper.getMainLooper()).postDelayed(this::connect, 800);
        });

        page = pages[1];
        int brt = p.getInt("brt", 80);
        TextView tvBrt = text("Độ sáng: " + brt + "%", 18, "#FFFFFF");
        SeekBar seek = new SeekBar(this);
        seek.setMax(100);
        seek.setProgress(brt);
        page.addView(seek);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int v, boolean user) {
                tvBrt.setText("Độ sáng: " + Math.max(v, 5) + "%");
            }
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) {
                int v = Math.max(s.getProgress(), 5);
                p.edit().putInt("brt", v).apply();
                send("BRT|" + v);
            }
        });
        button("ĐỒNG BỘ GIỜ", "#1565C0", () ->
                send("TIME|" + new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date())));

        page = pages[2];
        perm = text("", 15, "#FFCA28");
        text("App không gửi thông tin của bạn về máy chủ nào. Thông báo chỉ chuyển sang HUD qua Bluetooth.", 13, "#AAAAAA");
        toggle("Đẩy thông báo Zalo, SMS, cuộc gọi", "noti");
        toggle("Đẩy chỉ đường Google Maps", "nav");
        button("CẤP QUYỀN ĐỌC THÔNG BÁO", "#455A64", () ->
                startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        button("CÀI ĐẶT PIN CỦA APP", "#455A64", () ->
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + getPackageName()))));

        page = pages[3];
        button("XÓA CHỈ ĐƯỜNG", "#37474F", HudService::clearNav);
        button("TEST 45 km/h", "#6A1B9A", () -> send("SPD:45;DIR:0;DIST:0;RD:"));
        button("TEST CHỈ ĐƯỜNG", "#00695C", () -> HudService.nav("200 m", "Re phai QL4C"));
        button("TEST THÔNG BÁO", "#EF6C00", () -> send("NOTI|DMV: Test thong bao"));

        setContentView(main);
        select(b == null ? 0 : b.getInt("tab"));
        HudService.ui.run();
        List<String> need = missing();
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            need.add(Manifest.permission.POST_NOTIFICATIONS);
        if (!need.isEmpty()) requestPermissions(need.toArray(new String[0]), 1);
        else autoConnect();
    }

    private void autoConnect() {
        if (p.getBoolean("auto", true) && missing().isEmpty()) connect();
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        autoConnect();
    }

    private void select(int n) {
        current = n;
        title.setText(TABS[n]);
        for (int i = 0; i < 4; i++) {
            ((View) pages[i].getParent()).setVisibility(i == n ? View.VISIBLE : View.GONE);
            tabs[i].setTextColor(Color.parseColor(i == n ? "#00E676" : "#999999"));
        }
    }

    @Override protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        b.putInt("tab", current);
    }

    @Override protected void onResume() {
        super.onResume();
        String s = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        boolean ok = s != null && s.contains(getPackageName() + "/");
        perm.setText(ok ? "Đã có quyền đọc thông báo" : "Chưa cấp quyền đọc thông báo");
    }

    private void send(String cmd) {
        if (HudService.status.startsWith("Đã kết nối")) HudService.send(cmd);
        else Toast.makeText(this, "Chưa kết nối HUD", Toast.LENGTH_SHORT).show();
    }

    private List<String> missing() {
        List<String> all = new ArrayList<>(Arrays.asList(
                Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION));
        if (Build.VERSION.SDK_INT >= 31) {
            all.add(Manifest.permission.BLUETOOTH_SCAN);
            all.add(Manifest.permission.BLUETOOTH_CONNECT);
        }
        all.removeIf(s -> checkSelfPermission(s) == PackageManager.PERMISSION_GRANTED);
        return all;
    }

    private void connect() {
        List<String> need = missing();
        if (!need.isEmpty()) {
            requestPermissions(need.toArray(new String[0]), 1);
            Toast.makeText(this, "Cấp đủ quyền rồi bấm lại", Toast.LENGTH_LONG).show();
            return;
        }
        startForegroundService(new Intent(this, HudService.class));
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private TextView text(String s, int size, String color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(Color.parseColor(color));
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, 20, 0, 20);
        page.addView(t);
        return t;
    }

    private void button(String s, String color, Runnable r) {
        Button btn = new Button(this);
        btn.setText(s);
        btn.setTextColor(Color.WHITE);
        btn.setBackgroundColor(Color.parseColor(color));
        btn.setOnClickListener(v -> r.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, 150);
        lp.setMargins(0, 14, 0, 14);
        page.addView(btn, lp);
    }

    private void toggle(String s, String key) {
        Switch w = new Switch(this);
        w.setText(s);
        w.setTextColor(Color.WHITE);
        w.setPadding(0, 24, 0, 24);
        w.setChecked(p.getBoolean(key, true));
        w.setOnCheckedChangeListener((v, on) -> p.edit().putBoolean(key, on).apply());
        page.addView(w);
    }

    @Override protected void onDestroy() {
        HudService.ui = null;
        super.onDestroy();
    }
}
