package com.local.fps15;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class MainActivity extends Activity {

    private static final String PREF_NAME = "fps_config";
    private static final String KEY_GLOBAL_FPS = "global_fps";
    private static final String KEY_PKG_PREFIX = "pkg_fps_";
    private static final int DEFAULT_FPS = 15;
    private static final int MAX_FPS = 240;

    private static final int COLOR_BG = Color.parseColor("#0E1117");
    private static final int COLOR_CARD = Color.parseColor("#161B22");
    private static final int COLOR_BORDER = Color.parseColor("#30363D");
    private static final int COLOR_INPUT = Color.parseColor("#0D1117");
    private static final int COLOR_TEXT = Color.parseColor("#E6EDF3");
    private static final int COLOR_MUTED = Color.parseColor("#8B949E");
    private static final int COLOR_ACCENT = Color.parseColor("#3B82F6");
    private static final int COLOR_BTN_SUB = Color.parseColor("#21262D");
    private static final int COLOR_DANGER = Color.parseColor("#DA3633");
    private static final int COLOR_OK_BG = Color.parseColor("#0D2D1E");
    private static final int COLOR_OK_TEXT = Color.parseColor("#3FB950");
    private static final int COLOR_WARN_BG = Color.parseColor("#331D15");
    private static final int COLOR_WARN_TEXT = Color.parseColor("#F85149");

    private SharedPreferences prefs;
    private boolean usingSharedPrefs;

    private TextView statusBadge;
    private TextView globalCurrentText;
    private EditText globalFpsInput;
    private EditText pkgNameInput;
    private EditText pkgFpsInput;
    private Button pickAppBtn;
    private LinearLayout overridesContainer;

    private List<AppEntry> cachedApps;

    private static class AppEntry {
        final String label;
        final String packageName;

        AppEntry(String label, String packageName) {
            this.label = label;
            this.packageName = packageName;
        }
    }

    private static class OverrideEntry {
        final String packageName;
        final int fps;

        OverrideEntry(String packageName, int fps) {
            this.packageName = packageName;
            this.fps = fps;
        }
    }

    private interface PresetCallback {
        void onSelect(int fps);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        initPrefs();
        buildUi();
        refreshAll();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!usingSharedPrefs) {
            initPrefs();
        }
        refreshAll();
    }

    @SuppressWarnings("deprecation")
    private void initPrefs() {
        try {
            prefs = getSharedPreferences(PREF_NAME, Context.MODE_WORLD_READABLE);
            usingSharedPrefs = true;
        } catch (SecurityException e) {
            prefs = getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
            usingSharedPrefs = false;
        }
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(COLOR_BG);
        scroll.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(20), dp(16), dp(28));
        scroll.addView(root, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        // Header
        TextView title = new TextView(this);
        title.setText("FPS Limiter");
        title.setTextColor(COLOR_TEXT);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        title.setTypeface(null, Typeface.BOLD);
        root.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("Atur batas FPS bebas (Global atau Per-App) lewat hook Choreographer.");
        subtitle.setTextColor(COLOR_MUTED);
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        LinearLayout.LayoutParams subLp = lpMatchWrap();
        subLp.topMargin = dp(4);
        subLp.bottomMargin = dp(14);
        root.addView(subtitle, subLp);

        // Status LSPosed badge
        statusBadge = new TextView(this);
        statusBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        statusBadge.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams statusLp = lpMatchWrap();
        statusLp.bottomMargin = dp(14);
        root.addView(statusBadge, statusLp);

        // Card 1: Global FPS
        LinearLayout globalCard = makeCard();
        LinearLayout.LayoutParams gcLp = lpMatchWrap();
        gcLp.bottomMargin = dp(14);
        root.addView(globalCard, gcLp);

        LinearLayout globalHeader = new LinearLayout(this);
        globalHeader.setOrientation(LinearLayout.HORIZONTAL);
        globalHeader.setGravity(Gravity.CENTER_VERTICAL);
        globalCard.addView(globalHeader, lpMatchWrap());

        TextView globalTitle = makeSectionTitle("FPS Global (Default)");
        globalHeader.addView(globalTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        globalCurrentText = new TextView(this);
        globalCurrentText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        globalCurrentText.setTypeface(null, Typeface.BOLD);
        globalCurrentText.setTextColor(COLOR_ACCENT);
        globalHeader.addView(globalCurrentText);

        TextView globalHint = makeHint("Berlaku ke semua aplikasi yang dicentang di Scope LSPosed (isi 0 buat nonaktif / FPS normal).");
        LinearLayout.LayoutParams ghLp = lpMatchWrap();
        ghLp.topMargin = dp(4);
        ghLp.bottomMargin = dp(10);
        globalCard.addView(globalHint, ghLp);

        globalCard.addView(makePresetGrid(fps -> {
            globalFpsInput.setText(String.valueOf(fps));
            saveGlobalFps(fps);
        }));

        LinearLayout globalInputRow = new LinearLayout(this);
        globalInputRow.setOrientation(LinearLayout.HORIZONTAL);
        globalInputRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams girLp = lpMatchWrap();
        girLp.topMargin = dp(10);
        globalCard.addView(globalInputRow, girLp);

        globalFpsInput = makeNumberInput("0 - 240");
        LinearLayout.LayoutParams gfiLp = new LinearLayout.LayoutParams(0, dp(44), 1f);
        gfiLp.rightMargin = dp(10);
        globalInputRow.addView(globalFpsInput, gfiLp);

        Button saveGlobalBtn = makePrimaryButton("Simpan Global");
        saveGlobalBtn.setOnClickListener(v -> {
            int val = parseFps(globalFpsInput.getText().toString());
            if (val < 0) {
                toast("Isi angka antara 0 sampai " + MAX_FPS + " (0 = nonaktif)");
                return;
            }
            saveGlobalFps(val);
        });
        globalInputRow.addView(saveGlobalBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(44)
        ));

        // Card 2: Override Per-App
        LinearLayout overrideCard = makeCard();
        LinearLayout.LayoutParams ocLp = lpMatchWrap();
        ocLp.bottomMargin = dp(14);
        root.addView(overrideCard, ocLp);

        overrideCard.addView(makeSectionTitle("Override Per-App (Opsional)"));

        TextView ovHint = makeHint("Kasih angka FPS khusus buat paket tertentu (atau 0 buat ngelepas limit di app itu). Pastikan app tetap dicentang di Scope LSPosed.");
        LinearLayout.LayoutParams ovhLp = lpMatchWrap();
        ovhLp.topMargin = dp(4);
        ovhLp.bottomMargin = dp(10);
        overrideCard.addView(ovHint, ovhLp);

        pickAppBtn = makeSecondaryButton("Pilih dari Daftar App Terpasang");
        pickAppBtn.setOnClickListener(v -> openAppPicker());
        LinearLayout.LayoutParams pabLp = lpMatchWrap();
        pabLp.height = dp(42);
        pabLp.bottomMargin = dp(8);
        overrideCard.addView(pickAppBtn, pabLp);

        pkgNameInput = makeTextInput("Nama paket (mis. com.android.systemui)");
        LinearLayout.LayoutParams pniLp = lpMatchWrap();
        pniLp.height = dp(44);
        pniLp.bottomMargin = dp(8);
        overrideCard.addView(pkgNameInput, pniLp);

        LinearLayout pkgPresetRow = makeSinglePresetRow(new int[]{0, 15, 24, 30, 60}, fps -> {
            pkgFpsInput.setText(String.valueOf(fps));
        });
        LinearLayout.LayoutParams pprLp = lpMatchWrap();
        pprLp.bottomMargin = dp(8);
        overrideCard.addView(pkgPresetRow, pprLp);

        LinearLayout pkgActionRow = new LinearLayout(this);
        pkgActionRow.setOrientation(LinearLayout.HORIZONTAL);
        pkgActionRow.setGravity(Gravity.CENTER_VERTICAL);
        overrideCard.addView(pkgActionRow, lpMatchWrap());

        pkgFpsInput = makeNumberInput("FPS (0-240)");
        LinearLayout.LayoutParams pfiLp = new LinearLayout.LayoutParams(0, dp(44), 1f);
        pfiLp.rightMargin = dp(10);
        pkgActionRow.addView(pkgFpsInput, pfiLp);

        Button saveOverrideBtn = makePrimaryButton("Simpan Override");
        saveOverrideBtn.setOnClickListener(v -> saveOverride());
        pkgActionRow.addView(saveOverrideBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(44)
        ));

        View divider = new View(this);
        divider.setBackgroundColor(COLOR_BORDER);
        LinearLayout.LayoutParams divLp = lpMatchWrap();
        divLp.height = dp(1);
        divLp.topMargin = dp(16);
        divLp.bottomMargin = dp(12);
        overrideCard.addView(divider, divLp);

        TextView listTitle = new TextView(this);
        listTitle.setText("Daftar Override Aktif");
        listTitle.setTextColor(COLOR_TEXT);
        listTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        listTitle.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams ltLp = lpMatchWrap();
        ltLp.bottomMargin = dp(8);
        overrideCard.addView(listTitle, ltLp);

        overridesContainer = new LinearLayout(this);
        overridesContainer.setOrientation(LinearLayout.VERTICAL);
        overrideCard.addView(overridesContainer, lpMatchWrap());

        // Info Card
        LinearLayout infoCard = makeCard();
        root.addView(infoCard, lpMatchWrap());

        TextView infoText = makeHint(
                "Catatan cepat:\n"
                        + "• Perubahan terbaca otomatis oleh app target dalam ~1 detik tanpa force stop.\n"
                        + "• Angka pembagi pas dari 60/90 Hz (15, 30, 45) bikin frame pacing paling rata; angka lain (mis. 24 atau 40) tetap sesuai rata-rata FPS.\n"
                        + "• Hindari angka super rendah (1–5 FPS) kalau masih mau navigasi lancar.\n"
                        + "• Hook Choreographer berlaku ke UI sistem, browser, sosmed, dan app biasa (game 3D native butuh hook eglSwapInterval terpisah)."
        );
        infoText.setLineSpacing(dp(2), 1.0f);
        infoCard.addView(infoText, lpMatchWrap());

        setContentView(scroll);
    }

    private void refreshAll() {
        if (usingSharedPrefs) {
            statusBadge.setText("LSPosed SharedPrefs aktif — perubahan langsung terbaca app target.");
            statusBadge.setTextColor(COLOR_OK_TEXT);
            statusBadge.setBackground(roundRect(COLOR_OK_BG, Color.parseColor("#238636"), 10));
        } else {
            statusBadge.setText("LSPosed belum aktifkan modul ini. Aktifkan di LSPosed Manager, force-stop app FPS Limiter, lalu buka lagi.");
            statusBadge.setTextColor(COLOR_WARN_TEXT);
            statusBadge.setBackground(roundRect(COLOR_WARN_BG, COLOR_WARN_TEXT, 10));
        }

        int globalFps = clampFps(prefs.getInt(KEY_GLOBAL_FPS, DEFAULT_FPS));
        globalCurrentText.setText(globalFps == 0 ? "Nonaktif (Native)" : globalFps + " FPS");
        globalFpsInput.setText(String.valueOf(globalFps));
        globalFpsInput.setSelection(globalFpsInput.getText().length());

        renderOverrides();
    }

    private void saveGlobalFps(int fps) {
        prefs.edit().putInt(KEY_GLOBAL_FPS, fps).commit();
        globalCurrentText.setText(fps == 0 ? "Nonaktif (Native)" : fps + " FPS");
        String msg = fps == 0 ? "Limit global dimatikan (FPS normal)" : "Global FPS diset ke " + fps;
        if (!usingSharedPrefs) {
            msg += " (belum terbaca app lain sampai modul aktif di LSPosed)";
        }
        toast(msg);
    }

    private void saveOverride() {
        String pkg = pkgNameInput.getText().toString().trim();
        if (TextUtils.isEmpty(pkg) || pkg.contains(" ")) {
            toast("Isi nama paket yang valid (tanpa spasi)");
            return;
        }
        int fps = parseFps(pkgFpsInput.getText().toString());
        if (fps < 0) {
            toast("Isi angka FPS 0 sampai " + MAX_FPS);
            return;
        }
        prefs.edit().putInt(KEY_PKG_PREFIX + pkg, fps).commit();
        renderOverrides();
        String msg = pkg + " -> " + (fps == 0 ? "OFF (native)" : fps + " FPS");
        if (!usingSharedPrefs) {
            msg += " (aktifkan modul di LSPosed dulu)";
        }
        toast(msg);
    }

    private void renderOverrides() {
        overridesContainer.removeAllViews();

        List<OverrideEntry> entries = new ArrayList<>();
        Map<String, ?> all = prefs.getAll();
        for (Map.Entry<String, ?> e : all.entrySet()) {
            String key = e.getKey();
            if (key != null && key.startsWith(KEY_PKG_PREFIX) && e.getValue() instanceof Integer) {
                String pkg = key.substring(KEY_PKG_PREFIX.length());
                entries.add(new OverrideEntry(pkg, clampFps((Integer) e.getValue())));
            }
        }
        Collections.sort(entries, Comparator.comparing(o -> o.packageName));

        if (entries.isEmpty()) {
            TextView empty = makeHint("Belum ada override per-app. Semua app di Scope ikut Global FPS.");
            overridesContainer.addView(empty, lpMatchWrap());
            return;
        }

        PackageManager pm = getPackageManager();
        for (OverrideEntry entry : entries) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(12), dp(10), dp(10), dp(10));
            row.setBackground(roundRect(COLOR_INPUT, COLOR_BORDER, 10));
            LinearLayout.LayoutParams rLp = lpMatchWrap();
            rLp.bottomMargin = dp(8);
            overridesContainer.addView(row, rLp);

            LinearLayout infoCol = new LinearLayout(this);
            infoCol.setOrientation(LinearLayout.VERTICAL);
            row.addView(infoCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView labelTv = new TextView(this);
            labelTv.setText(resolveAppLabel(pm, entry.packageName));
            labelTv.setTextColor(COLOR_TEXT);
            labelTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            labelTv.setTypeface(null, Typeface.BOLD);
            labelTv.setSingleLine(true);
            labelTv.setEllipsize(TextUtils.TruncateAt.END);
            infoCol.addView(labelTv);

            TextView pkgTv = new TextView(this);
            pkgTv.setText(entry.packageName);
            pkgTv.setTextColor(COLOR_MUTED);
            pkgTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            pkgTv.setSingleLine(true);
            pkgTv.setEllipsize(TextUtils.TruncateAt.END);
            infoCol.addView(pkgTv);

            TextView fpsBadge = new TextView(this);
            fpsBadge.setText(entry.fps == 0 ? "OFF" : entry.fps + " FPS");
            fpsBadge.setTextColor(entry.fps == 0 ? COLOR_MUTED : COLOR_ACCENT);
            fpsBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            fpsBadge.setTypeface(null, Typeface.BOLD);
            fpsBadge.setPadding(dp(8), dp(4), dp(8), dp(4));
            LinearLayout.LayoutParams fbLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            );
            fbLp.rightMargin = dp(6);
            row.addView(fpsBadge, fbLp);

            Button editBtn = makeCompactButton("Ubah", COLOR_BTN_SUB);
            editBtn.setOnClickListener(v -> {
                pkgNameInput.setText(entry.packageName);
                pkgFpsInput.setText(String.valueOf(entry.fps));
                pkgFpsInput.requestFocus();
                pkgFpsInput.setSelection(pkgFpsInput.getText().length());
            });
            LinearLayout.LayoutParams ebLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(32)
            );
            ebLp.rightMargin = dp(6);
            row.addView(editBtn, ebLp);

            Button delBtn = makeCompactButton("Hapus", COLOR_DANGER);
            delBtn.setOnClickListener(v -> {
                prefs.edit().remove(KEY_PKG_PREFIX + entry.packageName).commit();
                renderOverrides();
                toast("Override " + entry.packageName + " dihapus (ikut Global FPS)");
            });
            row.addView(delBtn, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(32)
            ));
        }
    }

    private String resolveAppLabel(PackageManager pm, String pkg) {
        try {
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            CharSequence label = pm.getApplicationLabel(ai);
            return label != null ? label.toString() : pkg;
        } catch (Throwable t) {
            return pkg;
        }
    }

    @SuppressWarnings("deprecation")
    private void openAppPicker() {
        if (cachedApps != null) {
            showAppPickerDialog(cachedApps);
            return;
        }
        pickAppBtn.setEnabled(false);
        pickAppBtn.setText("Memuat daftar app...");
        new Thread(() -> {
            PackageManager pm = getPackageManager();
            List<ApplicationInfo> raw = pm.getInstalledApplications(0);
            List<AppEntry> list = new ArrayList<>();
            String myPkg = getPackageName();
            for (ApplicationInfo ai : raw) {
                if (ai.packageName == null || ai.packageName.equals(myPkg) || "android".equals(ai.packageName)) {
                    continue;
                }
                CharSequence cs = pm.getApplicationLabel(ai);
                String label = cs != null ? cs.toString() : ai.packageName;
                list.add(new AppEntry(label, ai.packageName));
            }
            Collections.sort(list, (a, b) ->
                    a.label.toLowerCase(Locale.ROOT).compareTo(b.label.toLowerCase(Locale.ROOT)));

            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                cachedApps = list;
                pickAppBtn.setEnabled(true);
                pickAppBtn.setText("Pilih dari Daftar App Terpasang");
                showAppPickerDialog(list);
            });
        }).start();
    }

    private void showAppPickerDialog(List<AppEntry> allApps) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(COLOR_CARD);
        box.setPadding(dp(14), dp(14), dp(14), dp(10));

        EditText search = makeTextInput("Cari nama app atau paket...");
        LinearLayout.LayoutParams sLp = lpMatchWrap();
        sLp.height = dp(42);
        sLp.bottomMargin = dp(8);
        box.addView(search, sLp);

        List<AppEntry> filtered = new ArrayList<>(allApps);
        ListView listView = new ListView(this);
        listView.setDividerHeight(dp(1));
        BaseAdapter adapter = new BaseAdapter() {
            @Override
            public int getCount() {
                return filtered.size();
            }

            @Override
            public Object getItem(int position) {
                return filtered.get(position);
            }

            @Override
            public long getItemId(int position) {
                return position;
            }

            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                LinearLayout row;
                TextView tv1;
                TextView tv2;
                if (convertView == null) {
                    row = new LinearLayout(MainActivity.this);
                    row.setOrientation(LinearLayout.VERTICAL);
                    row.setPadding(dp(8), dp(10), dp(8), dp(10));
                    tv1 = new TextView(MainActivity.this);
                    tv1.setTextColor(COLOR_TEXT);
                    tv1.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                    tv1.setSingleLine(true);
                    tv1.setEllipsize(TextUtils.TruncateAt.END);
                    tv2 = new TextView(MainActivity.this);
                    tv2.setTextColor(COLOR_MUTED);
                    tv2.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
                    tv2.setSingleLine(true);
                    tv2.setEllipsize(TextUtils.TruncateAt.END);
                    row.addView(tv1);
                    row.addView(tv2);
                    row.setTag(new TextView[]{tv1, tv2});
                } else {
                    row = (LinearLayout) convertView;
                    TextView[] refs = (TextView[]) row.getTag();
                    tv1 = refs[0];
                    tv2 = refs[1];
                }
                AppEntry item = filtered.get(position);
                tv1.setText(item.label);
                tv2.setText(item.packageName);
                return row;
            }
        };
        listView.setAdapter(adapter);
        box.addView(listView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(360)
        ));

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Pilih Aplikasi")
                .setView(box)
                .setNegativeButton("Tutup", null)
                .create();

        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                String q = s.toString().trim().toLowerCase(Locale.ROOT);
                filtered.clear();
                for (AppEntry item : allApps) {
                    if (q.isEmpty()
                            || item.label.toLowerCase(Locale.ROOT).contains(q)
                            || item.packageName.toLowerCase(Locale.ROOT).contains(q)) {
                        filtered.add(item);
                    }
                }
                adapter.notifyDataSetChanged();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        listView.setOnItemClickListener((parent, view, position, id) -> {
            AppEntry picked = filtered.get(position);
            pkgNameInput.setText(picked.packageName);
            int existing = prefs.getInt(KEY_PKG_PREFIX + picked.packageName,
                    prefs.getInt(KEY_GLOBAL_FPS, DEFAULT_FPS));
            pkgFpsInput.setText(String.valueOf(clampFps(existing)));
            pkgFpsInput.requestFocus();
            pkgFpsInput.setSelection(pkgFpsInput.getText().length());
            dialog.dismiss();
        });

        dialog.show();
    }

    private LinearLayout makePresetGrid(PresetCallback callback) {
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);

        LinearLayout row1 = makeSinglePresetRow(new int[]{0, 10, 15, 20, 24}, callback);
        grid.addView(row1, lpMatchWrap());

        LinearLayout row2 = makeSinglePresetRow(new int[]{30, 45, 60, 90, 120}, callback);
        LinearLayout.LayoutParams r2Lp = lpMatchWrap();
        r2Lp.topMargin = dp(6);
        grid.addView(row2, r2Lp);
        return grid;
    }

    private LinearLayout makeSinglePresetRow(int[] presets, PresetCallback callback) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < presets.length; i++) {
            final int fps = presets[i];
            Button btn = makeCompactButton(fps == 0 ? "Off" : String.valueOf(fps), COLOR_BTN_SUB);
            btn.setOnClickListener(v -> callback.onSelect(fps));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(36), 1f);
            if (i < presets.length - 1) {
                lp.rightMargin = dp(6);
            }
            row.addView(btn, lp);
        }
        return row;
    }

    private LinearLayout makeCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(16));
        card.setBackground(roundRect(COLOR_CARD, COLOR_BORDER, 14));
        return card;
    }

    private TextView makeSectionTitle(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(COLOR_TEXT);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        tv.setTypeface(null, Typeface.BOLD);
        return tv;
    }

    private TextView makeHint(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(COLOR_MUTED);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        return tv;
    }

    private EditText makeNumberInput(String hint) {
        EditText et = makeTextInput(hint);
        et.setInputType(InputType.TYPE_CLASS_NUMBER);
        et.setFilters(new InputFilter[]{new InputFilter.LengthFilter(3)});
        return et;
    }

    private EditText makeTextInput(String hint) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setHintTextColor(COLOR_MUTED);
        et.setTextColor(COLOR_TEXT);
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        et.setSingleLine(true);
        et.setPadding(dp(12), dp(8), dp(12), dp(8));
        et.setBackground(roundRect(COLOR_INPUT, COLOR_BORDER, 10));
        return et;
    }

    private Button makePrimaryButton(String text) {
        Button btn = new Button(this);
        btn.setText(text);
        btn.setAllCaps(false);
        btn.setTextColor(Color.WHITE);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        btn.setTypeface(null, Typeface.BOLD);
        btn.setPadding(dp(16), 0, dp(16), 0);
        btn.setBackground(roundRect(COLOR_ACCENT, COLOR_ACCENT, 10));
        return btn;
    }

    private Button makeSecondaryButton(String text) {
        Button btn = new Button(this);
        btn.setText(text);
        btn.setAllCaps(false);
        btn.setTextColor(COLOR_TEXT);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        btn.setBackground(roundRect(COLOR_BTN_SUB, COLOR_BORDER, 10));
        return btn;
    }

    private Button makeCompactButton(String text, int bgColor) {
        Button btn = new Button(this);
        btn.setText(text);
        btn.setAllCaps(false);
        btn.setTextColor(Color.WHITE);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        btn.setMinimumWidth(0);
        btn.setMinWidth(0);
        btn.setPadding(dp(10), 0, dp(10), 0);
        btn.setBackground(roundRect(bgColor, bgColor, 8));
        return btn;
    }

    private GradientDrawable roundRect(int fillColor, int strokeColor, int radiusDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.RECTANGLE);
        gd.setColor(fillColor);
        gd.setStroke(dp(1), strokeColor);
        gd.setCornerRadius(dp(radiusDp));
        return gd;
    }

    private int parseFps(String raw) {
        if (raw == null) {
            return -1;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return -1;
        }
        try {
            int val = Integer.parseInt(trimmed);
            if (val < 0 || val > MAX_FPS) {
                return -1;
            }
            return val;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private int clampFps(int value) {
        if (value <= 0) {
            return 0;
        }
        return Math.min(value, MAX_FPS);
    }

    private LinearLayout.LayoutParams lpMatchWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }
}
