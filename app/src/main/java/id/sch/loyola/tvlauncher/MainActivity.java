package id.sch.loyola.tvlauncher;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.InputType;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.RelativeSizeSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Launcher ringan untuk Android TV: jam, cuaca, menu cepat, dan daftar aplikasi.
 * Tanpa library tambahan, tanpa wallpaper, tanpa layanan latar belakang.
 */
public class MainActivity extends Activity {

    private static final int COLUMNS = 6;
    private static final long WEATHER_REFRESH_MS = 30 * 60 * 1000L;
    private static final Locale ID = new Locale("id", "ID");
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService bg = Executors.newFixedThreadPool(2);

    private final SimpleDateFormat clockFmt = new SimpleDateFormat("HH:mm", ID);
    private final SimpleDateFormat dateFmt = new SimpleDateFormat("EEEE, d MMMM yyyy", ID);

    private ScrollView scroll;
    private TextView clock, date, ram, appsTitle;
    private TextView wIcon, wTemp, wDesc, wCity, wExtra;
    private LinearLayout forecastRow, menuRow, appsContainer;

    private WeatherClient weather;
    private boolean firstAppsLoad = true;
    private boolean weatherLoading = false;
    private boolean weatherPending = false;

    // ------------------------------------------------------------------ siklus hidup

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        scroll = findViewById(R.id.scroll);
        clock = findViewById(R.id.clock);
        date = findViewById(R.id.date);
        ram = findViewById(R.id.ram);
        appsTitle = findViewById(R.id.appsTitle);
        wIcon = findViewById(R.id.wIcon);
        wTemp = findViewById(R.id.wTemp);
        wDesc = findViewById(R.id.wDesc);
        wCity = findViewById(R.id.wCity);
        wExtra = findViewById(R.id.wExtra);
        forecastRow = findViewById(R.id.forecastRow);
        menuRow = findViewById(R.id.menuRow);
        appsContainer = findViewById(R.id.appsContainer);

        weather = new WeatherClient(this);

        View weatherCard = findViewById(R.id.weatherCard);
        focusEffect(weatherCard);
        weatherCard.setOnClickListener(v -> refreshWeather(true));
        weatherCard.setOnLongClickListener(v -> {
            askLocation();
            return true;
        });

        buildMenu();

        WeatherClient.Weather cached = weather.cached();
        if (cached != null) showWeather(cached);
        else wCity.setText(weather.city());

        registerPackageReceiver();
        loadApps();
    }

    @Override
    protected void onResume() {
        super.onResume();
        ui.removeCallbacks(clockTick);
        clockTick.run();

        ui.removeCallbacks(weatherTick);
        long age = weather.ageMs();
        ui.postDelayed(weatherTick, age >= WEATHER_REFRESH_MS ? 0 : WEATHER_REFRESH_MS - age);
    }

    @Override
    protected void onPause() {
        super.onPause();
        // Saat aplikasi lain dibuka, launcher tidak bekerja sama sekali di latar belakang.
        ui.removeCallbacks(clockTick);
        ui.removeCallbacks(weatherTick);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        try {
            unregisterReceiver(pkgReceiver);
        } catch (Exception ignored) {
        }
        ui.removeCallbacksAndMessages(null);
        bg.shutdownNow();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        // Tombol HOME ditekan saat sudah di launcher -> kembali ke atas
        if (Intent.ACTION_MAIN.equals(intent.getAction())) goTop();
    }

    @Override
    public void onBackPressed() {
        // Launcher tidak boleh ditutup; BACK = kembali ke atas
        goTop();
    }

    private void goTop() {
        scroll.smoothScrollTo(0, 0);
        View firstApp = firstAppTile();
        if (firstApp != null) firstApp.requestFocus();
        else if (menuRow.getChildCount() > 0) menuRow.getChildAt(0).requestFocus();
    }

    private View firstAppTile() {
        if (appsContainer.getChildCount() == 0) return null;
        ViewGroup row = (ViewGroup) appsContainer.getChildAt(0);
        return row.getChildCount() > 0 ? row.getChildAt(0) : null;
    }

    // ------------------------------------------------------------------ jam & RAM

    private final Runnable clockTick = new Runnable() {
        @Override
        public void run() {
            Date now = new Date();
            clock.setText(clockFmt.format(now));
            date.setText(dateFmt.format(now));
            updateRam();
            long delay = 60_000L - (System.currentTimeMillis() % 60_000L) + 50;
            ui.postDelayed(this, delay);
        }
    };

    private void updateRam() {
        ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(mi);
        ram.setText(String.format(ID, "RAM tersedia %.1f GB dari %.1f GB",
                mi.availMem / 1073741824.0, mi.totalMem / 1073741824.0));
    }

    private static long availMem(ActivityManager am) {
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(mi);
        return mi.availMem;
    }

    // ------------------------------------------------------------------ menu

    private void buildMenu() {
        addMenu("🚀", "Bersihkan RAM", this::boostRam);
        addMenu("⚙️", "Pengaturan", () -> openSettings(Settings.ACTION_SETTINGS));
        addMenu("📶", "Jaringan", () -> openSettings(Settings.ACTION_WIFI_SETTINGS));
        addMenu("📦", "Kelola Aplikasi", () -> openSettings(Settings.ACTION_APPLICATION_SETTINGS));
        addMenu("💾", "Penyimpanan", () -> openSettings(Settings.ACTION_INTERNAL_STORAGE_SETTINGS));
        addMenu("📍", "Lokasi Cuaca", this::askLocation);
        addMenu("🔄", "Muat Ulang", () -> {
            refreshWeather(true);
            loadApps();
        });
    }

    private void addMenu(String emoji, String label, Runnable action) {
        TextView t = (TextView) getLayoutInflater().inflate(R.layout.item_menu, menuRow, false);
        SpannableString s = new SpannableString(emoji + "\n" + label);
        s.setSpan(new RelativeSizeSpan(1.5f), 0, emoji.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        t.setText(s);
        t.setOnClickListener(v -> action.run());
        focusEffect(t);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, MATCH, 1f);
        int gap = dp(6);
        lp.setMargins(gap, gap, gap, gap);
        menuRow.addView(t, lp);
    }

    private void openSettings(String action) {
        try {
            startActivity(new Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            // Beberapa TV tidak punya halaman tertentu -> buka Pengaturan utama
            openIntent(new Intent(Settings.ACTION_SETTINGS));
        }
    }

    private void openIntent(Intent i) {
        try {
            startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            toast("Tidak didukung di perangkat ini");
        }
    }

    private void boostRam() {
        toast("Membersihkan RAM…");
        bg.execute(() -> {
            ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
            long before = availMem(am);
            String self = getPackageName();
            List<ApplicationInfo> apps = getPackageManager().getInstalledApplications(0);
            for (ApplicationInfo ai : apps) {
                if (self.equals(ai.packageName)) continue;
                try {
                    am.killBackgroundProcesses(ai.packageName);
                } catch (Exception ignored) {
                }
            }
            SystemClock.sleep(800);
            long freedMb = Math.max(0, availMem(am) - before) / 1048576L;
            ui.post(() -> {
                if (isFinishing()) return;
                updateRam();
                if (Build.VERSION.SDK_INT >= 34) {
                    toast("Android 14+ membatasi fitur ini. Pakai skrip optimasi-tv.bat (menu 6) untuk hasil penuh.");
                } else {
                    toast("Selesai. RAM dibebaskan ±" + freedMb + " MB");
                }
            });
        });
    }

    // ------------------------------------------------------------------ cuaca

    private final Runnable weatherTick = new Runnable() {
        @Override
        public void run() {
            refreshWeather(false);
            ui.postDelayed(this, WEATHER_REFRESH_MS);
        }
    };

    private void refreshWeather(final boolean manual) {
        if (weatherLoading) {
            weatherPending = true;
            return;
        }
        weatherLoading = true;
        if (manual) toast("Memperbarui cuaca…");
        bg.execute(() -> {
            WeatherClient.Weather w = null;
            try {
                w = weather.fetch();
            } catch (Exception ignored) {
            }
            final WeatherClient.Weather result = w;
            ui.post(() -> {
                weatherLoading = false;
                if (isFinishing()) return;
                if (weatherPending) {
                    weatherPending = false;
                    refreshWeather(false);
                    return;
                }
                if (result != null) {
                    showWeather(result);
                } else if (weather.cached() == null) {
                    wDesc.setText("Cuaca tidak tersedia");
                    wExtra.setText("Periksa koneksi internet TV");
                } else if (manual) {
                    toast("Gagal memperbarui, menampilkan data terakhir");
                }
            });
        });
    }

    private void showWeather(WeatherClient.Weather w) {
        wIcon.setText(WeatherClient.emoji(w.code, w.isDay));
        wTemp.setText(Math.round(w.temp) + "°");
        wDesc.setText(WeatherClient.describe(w.code));
        wCity.setText(weather.city() + "  ·  diperbarui " + clockFmt.format(new Date(w.fetchedAt)));
        wExtra.setText(String.format(ID, "Terasa %d°  ·  Lembap %d%%  ·  Angin %d km/j",
                Math.round(w.feels), w.humidity, Math.round(w.wind)));

        forecastRow.removeAllViews();
        SimpleDateFormat in = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        SimpleDateFormat out = new SimpleDateFormat("EEE", ID);
        LayoutInflater inf = getLayoutInflater();
        for (int i = 1; i < w.days.length && i <= 3; i++) {
            String day;
            try {
                day = out.format(in.parse(w.days[i]));
            } catch (Exception e) {
                day = w.days[i];
            }
            TextView t = (TextView) inf.inflate(R.layout.item_forecast, forecastRow, false);
            t.setText(day + "\n" + WeatherClient.emoji(w.dayCodes[i], true) + "\n"
                    + Math.round(w.max[i]) + "° / " + Math.round(w.min[i]) + "°");
            forecastRow.addView(t);
        }
    }

    private void askLocation() {
        final EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        input.setHint("Contoh: Semarang");
        input.setText(weather.city().split(",")[0]);
        input.setSelectAllOnFocus(true);

        LinearLayout box = new LinearLayout(this);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        box.addView(input, new LinearLayout.LayoutParams(MATCH, WRAP));

        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Lokasi cuaca")
                .setMessage("Ketik nama kota atau kecamatan")
                .setView(box)
                .setPositiveButton("Simpan", (d, which) -> saveLocation(input.getText().toString().trim()))
                .setNegativeButton("Batal", null)
                .show();
    }

    private void saveLocation(final String name) {
        if (name.isEmpty()) return;
        toast("Mencari " + name + "…");
        bg.execute(() -> {
            WeatherClient.Place p = null;
            try {
                p = weather.geocode(name);
            } catch (Exception ignored) {
            }
            final WeatherClient.Place place = p;
            ui.post(() -> {
                if (isFinishing()) return;
                if (place == null) {
                    toast("Lokasi \"" + name + "\" tidak ditemukan / tidak ada internet");
                    return;
                }
                weather.setLocation(place);
                wCity.setText(place.name);
                refreshWeather(false);
            });
        });
    }

    // ------------------------------------------------------------------ aplikasi

    static final class AppEntry {
        String pkg, activity, label;
        boolean leanback;
        Drawable banner, icon;
    }

    private final Runnable reloadApps = this::loadApps;

    private final BroadcastReceiver pkgReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            ui.removeCallbacks(reloadApps);
            ui.postDelayed(reloadApps, 1500);
        }
    };

    private void registerPackageReceiver() {
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_PACKAGE_ADDED);
        f.addAction(Intent.ACTION_PACKAGE_REMOVED);
        f.addAction(Intent.ACTION_PACKAGE_CHANGED);
        f.addAction(Intent.ACTION_PACKAGE_REPLACED);
        f.addDataScheme("package");
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(pkgReceiver, f, Context.RECEIVER_EXPORTED);
        } else {
            registerReceiver(pkgReceiver, f);
        }
    }

    private void loadApps() {
        bg.execute(() -> {
            final List<AppEntry> apps = queryApps();
            ui.post(() -> {
                if (!isFinishing()) renderApps(apps);
            });
        });
    }

    private List<AppEntry> queryApps() {
        PackageManager pm = getPackageManager();
        Map<String, AppEntry> map = new LinkedHashMap<>();
        collect(pm, Intent.CATEGORY_LEANBACK_LAUNCHER, true, map);  // aplikasi khusus TV dulu
        collect(pm, Intent.CATEGORY_LAUNCHER, false, map);         // lalu aplikasi biasa
        List<AppEntry> list = new ArrayList<>(map.values());
        Collections.sort(list, (a, b) -> a.label.compareToIgnoreCase(b.label));
        return list;
    }

    private void collect(PackageManager pm, String category, boolean leanback, Map<String, AppEntry> out) {
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(category);
        List<ResolveInfo> found;
        try {
            found = pm.queryIntentActivities(i, 0);
        } catch (Exception e) {
            return;
        }
        String self = getPackageName();
        for (ResolveInfo ri : found) {
            try {
                ActivityInfo ai = ri.activityInfo;
                if (self.equals(ai.packageName) || out.containsKey(ai.packageName)) continue;
                AppEntry e = new AppEntry();
                e.pkg = ai.packageName;
                e.activity = ai.name;
                e.leanback = leanback;
                e.label = String.valueOf(ri.loadLabel(pm));
                e.banner = leanback ? ai.loadBanner(pm) : null;
                if (e.banner == null) e.icon = ri.loadIcon(pm);
                out.put(e.pkg, e);
            } catch (Exception ignored) {
            }
        }
    }

    private void renderApps(List<AppEntry> apps) {
        View focused = getCurrentFocus();
        String focusedPkg = (focused != null && focused.getTag() instanceof String)
                ? (String) focused.getTag() : null;

        appsContainer.removeAllViews();
        appsTitle.setText("Aplikasi (" + apps.size() + ")");

        LayoutInflater inf = getLayoutInflater();
        int gap = dp(6);
        int iconPad = dp(8);
        LinearLayout row = null;
        View restore = null;

        for (int i = 0; i < apps.size(); i++) {
            if (i % COLUMNS == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setClipChildren(false);
                row.setBaselineAligned(false);
                appsContainer.addView(row, new LinearLayout.LayoutParams(MATCH, WRAP));
            }
            final AppEntry app = apps.get(i);
            View tile = inf.inflate(R.layout.item_app, row, false);
            ImageView icon = tile.findViewById(R.id.icon);
            TextView label = tile.findViewById(R.id.label);
            if (app.banner != null) {
                icon.setImageDrawable(app.banner);
            } else {
                icon.setImageDrawable(app.icon);
                icon.setPadding(iconPad, iconPad, iconPad, iconPad);
            }
            label.setText(app.label);
            tile.setTag(app.pkg);
            tile.setOnClickListener(v -> launch(app));
            tile.setOnLongClickListener(v -> {
                appOptions(app);
                return true;
            });
            focusEffect(tile);
            row.addView(tile, cell(gap));
            if (app.pkg.equals(focusedPkg)) restore = tile;
        }

        // Isi sisa kolom baris terakhir supaya ukuran tile tetap sama
        int rem = apps.size() % COLUMNS;
        if (row != null && rem != 0) {
            for (int k = rem; k < COLUMNS; k++) row.addView(new View(this), cell(gap));
        }

        if (restore != null) {
            restore.requestFocus();
        } else if (firstAppsLoad) {
            View first = firstAppTile();
            if (first != null) first.requestFocus();
        }
        firstAppsLoad = false;
    }

    private LinearLayout.LayoutParams cell(int gap) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, WRAP, 1f);
        lp.setMargins(gap, gap, gap, gap);
        return lp;
    }

    private void launch(AppEntry app) {
        Intent i = new Intent(Intent.ACTION_MAIN)
                .addCategory(app.leanback ? Intent.CATEGORY_LEANBACK_LAUNCHER : Intent.CATEGORY_LAUNCHER)
                .setClassName(app.pkg, app.activity)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try {
            startActivity(i);
            overridePendingTransition(0, 0); // buka instan tanpa animasi
        } catch (Exception e) {
            Intent fb = getPackageManager().getLaunchIntentForPackage(app.pkg);
            if (fb != null) {
                try {
                    startActivity(fb.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    return;
                } catch (Exception ignored) {
                }
            }
            toast("Tidak bisa membuka " + app.label);
        }
    }

    private void appOptions(final AppEntry app) {
        String[] items = {
                "Buka",
                "Info aplikasi (paksa berhenti / hapus cache)",
                "Copot pemasangan"
        };
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(app.label)
                .setItems(items, (d, which) -> {
                    if (which == 0) {
                        launch(app);
                    } else if (which == 1) {
                        openIntent(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:" + app.pkg)));
                    } else {
                        openIntent(new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + app.pkg)));
                    }
                })
                .show();
    }

    // ------------------------------------------------------------------ util

    /** Efek fokus remote: tile membesar sedikit (animasi GPU, sangat ringan). */
    private void focusEffect(View v) {
        final float lift = dp(6);
        v.setOnFocusChangeListener((view, hasFocus) -> {
            float s = hasFocus ? 1.07f : 1f;
            view.animate().scaleX(s).scaleY(s).translationZ(hasFocus ? lift : 0f).setDuration(110).start();
        });
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
    }
}
