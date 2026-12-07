package com.tool.apkprompt;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.text.format.Formatter;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;

import java.io.*;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class MainActivity extends Activity {
    private static final int REQ_PICK = 1, REQ_SAVE = 2, REQ_KIT = 3, REQ_PERM = 4;
    private Uri inUri, savedUri;
    private File inFile;
    private String inName = "app";
    private TextView fileText, status;
    private EditText promptInput;
    private Button runBtn, shareBtn, browseBtn, kitBtn;
    private CheckBox appOnly;
    private ProgressBar progress;
    private String pendingPrompt;
    private boolean awaitingAccess;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(0xFF0B1020);
        getWindow().setNavigationBarColor(0xFF1B2260);
        setContentView(R.layout.activity_main);
        fileText = findViewById(R.id.fileText);
        status = findViewById(R.id.status);
        promptInput = findViewById(R.id.promptInput);
        runBtn = findViewById(R.id.runBtn);
        shareBtn = findViewById(R.id.shareBtn);
        browseBtn = findViewById(R.id.browseBtn);
        kitBtn = findViewById(R.id.kitBtn);
        appOnly = findViewById(R.id.appOnly);
        progress = findViewById(R.id.progress);

        browseBtn.setOnClickListener(v -> ensureAccessThenScan());
        findViewById(R.id.pickerBtn).setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/vnd.android.package-archive",
                    "application/octet-stream", "application/zip", "application/x-xapk"});
            startActivityForResult(i, REQ_PICK);
        });
        runBtn.setOnClickListener(v -> {
            if (inUri == null && inFile == null) { toast("اختار ملف APK أو XAPK الأول"); return; }
            pendingPrompt = promptInput.getText().toString().trim();
            if (pendingPrompt.isEmpty()) { toast("اكتب البرومت الأول"); return; }
            Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("application/zip");
            i.putExtra(Intent.EXTRA_TITLE, stripExt(inName) + "-project.zip");
            startActivityForResult(i, REQ_SAVE);
        });
        kitBtn.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("application/zip");
            i.putExtra(Intent.EXTRA_TITLE, "rea-toolchain.zip");
            startActivityForResult(i, REQ_KIT);
        });
        findViewById(R.id.reaBtn).setOnClickListener(v -> startActivity(new Intent(Intent.ACTION_VIEW,
                Uri.parse("https://github.com/e8158035-lang/apk-studio/actions/workflows/rea-analyze.yml"))));
        shareBtn.setOnClickListener(v -> {
            if (savedUri == null) return;
            Intent s = new Intent(Intent.ACTION_SEND);
            s.setType("application/zip");
            s.putExtra(Intent.EXTRA_STREAM, savedUri);
            s.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(s, "مشاركة الـ ZIP"));
        });
    }

    @Override protected void onResume() {
        super.onResume();
        if (awaitingAccess && hasStorageAccess()) { awaitingAccess = false; scanFiles(); }
    }

    // ---------- file access / scan ----------
    private boolean hasStorageAccess() {
        if (Build.VERSION.SDK_INT >= 30) return Environment.isExternalStorageManager();
        return checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    private void ensureAccessThenScan() {
        if (hasStorageAccess()) { scanFiles(); return; }
        if (Build.VERSION.SDK_INT >= 30) {
            awaitingAccess = true;
            toast("فعّل \"السماح بالوصول لكل الملفات\" ثم ارجع للتطبيق");
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.parse("package:" + getPackageName())));
            } catch (Exception e) {
                startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
            }
        } else {
            requestPermissions(new String[]{android.Manifest.permission.READ_EXTERNAL_STORAGE}, REQ_PERM);
        }
    }

    @Override public void onRequestPermissionsResult(int req, String[] p, int[] r) {
        if (req == REQ_PERM && r.length > 0 && r[0] == PackageManager.PERMISSION_GRANTED) scanFiles();
        else if (req == REQ_PERM) toast("من غير الصلاحية استخدم مدير ملفات النظام");
    }

    private void scanFiles() {
        progress.setVisibility(View.VISIBLE);
        status.setVisibility(View.VISIBLE);
        status.setText("بدوّر على ملفات APK / XAPK...");
        new Thread(() -> {
            List<File> found = new ArrayList<>();
            Deque<File> st = new ArrayDeque<>();
            st.push(Environment.getExternalStorageDirectory());
            File[] vols = new File("/storage").listFiles();
            if (vols != null) for (File v : vols) {
                String n = v.getName();
                if (!n.equals("emulated") && !n.equals("self") && v.canRead()) st.push(v);
            }
            while (!st.isEmpty() && found.size() < 3000) {
                File d = st.pop();
                File[] ch = d.listFiles();
                if (ch == null) continue;
                for (File f : ch) {
                    String n = f.getName();
                    if (n.startsWith(".")) continue;
                    if (f.isDirectory()) {
                        String p = f.getAbsolutePath();
                        if (p.endsWith("/Android/data") || p.endsWith("/Android/obb")) continue;
                        st.push(f);
                    } else {
                        String l = n.toLowerCase(Locale.ROOT);
                        if (l.endsWith(".apk") || l.endsWith(".xapk")) found.add(f);
                    }
                }
            }
            Collections.sort(found, (x, y) -> Long.compare(y.lastModified(), x.lastModified()));
            runOnUiThread(() -> {
                progress.setVisibility(View.GONE);
                status.setVisibility(View.GONE);
                showList(found);
            });
        }).start();
    }

    private void showList(List<File> files) {
        if (files.isEmpty()) { toast("مفيش ملفات APK أو XAPK على الجهاز"); return; }
        ArrayAdapter<File> ad = new ArrayAdapter<File>(this, android.R.layout.simple_list_item_2, android.R.id.text1, files) {
            @Override public View getView(int pos, View cv, ViewGroup parent) {
                View v = super.getView(pos, cv, parent);
                File f = getItem(pos);
                ((TextView) v.findViewById(android.R.id.text1)).setText(f.getName());
                ((TextView) v.findViewById(android.R.id.text2)).setText(
                        Formatter.formatShortFileSize(MainActivity.this, f.length()) + "  ·  " + f.getParent());
                return v;
            }
        };
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("ملفات APK / XAPK (" + files.size() + ")")
                .setAdapter(ad, (d, which) -> {
                    inFile = files.get(which); inUri = null; inName = inFile.getName();
                    fileText.setText("✔  " + inName);
                    fileText.setTextColor(0xFFFFFFFF);
                })
                .setNegativeButton("إلغاء", null).show();
    }

    // ---------- results ----------
    @Override protected void onActivityResult(int req, int res, Intent data) {
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        Uri u = data.getData();
        if (req == REQ_PICK) {
            String n = queryName(u);
            String l = n.toLowerCase(Locale.ROOT);
            if (!l.endsWith(".apk") && !l.endsWith(".xapk")) { toast("الملف ده مش APK ولا XAPK"); return; }
            inUri = u; inFile = null; inName = n;
            fileText.setText("✔  " + n);
            fileText.setTextColor(0xFFFFFFFF);
        } else if (req == REQ_SAVE) {
            start(u);
        } else if (req == REQ_KIT) {
            exportKit(u);
        }
    }

    private void busy(String msg) {
        runBtn.setEnabled(false); kitBtn.setEnabled(false);
        shareBtn.setVisibility(View.GONE);
        progress.setVisibility(View.VISIBLE);
        status.setVisibility(View.VISIBLE);
        setStatus(msg);
    }

    private void done(Uri outUri, String msg) {
        savedUri = outUri;
        progress.setVisibility(View.GONE);
        status.setText(msg);
        shareBtn.setVisibility(View.VISIBLE);
        runBtn.setEnabled(true); kitBtn.setEnabled(true);
    }

    private void fail(Throwable t) {
        progress.setVisibility(View.GONE);
        status.setText("✖ حصل خطأ: " + t);
        runBtn.setEnabled(true); kitBtn.setEnabled(true);
    }

    private void start(Uri outUri) {
        busy("جاري التجهيز...");
        final Uri in = inUri; final File inF = inFile; final String name = inName; final String prompt = pendingPrompt;
        final boolean only = appOnly.isChecked();
        new Thread(() -> {
            File tmp = new File(getCacheDir(), "work_" + System.nanoTime());
            tmp.mkdirs();
            try {
                File input = inF;
                if (input == null) {
                    input = new File(tmp, "input.bin");
                    try (InputStream is = getContentResolver().openInputStream(in); OutputStream os = new FileOutputStream(input)) {
                        Analyzer.copy(is, os);
                    }
                }
                Map<String, byte[]> extra = new LinkedHashMap<>();
                loadAssets("rea-skill", "", extra);
                String pkg;
                try (OutputStream os = getContentResolver().openOutputStream(outUri)) {
                    pkg = Analyzer.run(input, name, prompt, extra, os, tmp, only, MainActivity::sampleColors, this::setStatus);
                }
                runOnUiThread(() -> done(outUri, "✔ تم! الـ ZIP اتحفظ (" + pkg + ").\nفيه: FULL_PROMPT.md (البرومت الكامل) ، ANALYSIS.md ، smali/ ، extracted/ ، rea-skill/"));
            } catch (Throwable t) {
                runOnUiThread(() -> fail(t));
            } finally {
                deleteTree(tmp);
            }
        }).start();
    }

    private void exportKit(Uri outUri) {
        busy("بجهّز حزمة REA...");
        new Thread(() -> {
            try (ZipOutputStream zo = new ZipOutputStream(new BufferedOutputStream(getContentResolver().openOutputStream(outUri), 1 << 16))) {
                String[] tools = getAssets().list("toolchain");
                if (tools != null) for (String t : tools) {
                    setStatus("إضافة " + t + " ...");
                    zo.putNextEntry(new ZipEntry(t));
                    try (InputStream is = getAssets().open("toolchain/" + t)) { Analyzer.copy(is, zo); }
                    zo.closeEntry();
                }
                Map<String, byte[]> skill = new LinkedHashMap<>();
                loadAssets("rea-skill", "", skill);
                for (Map.Entry<String, byte[]> e : skill.entrySet()) {
                    zo.putNextEntry(new ZipEntry("rea-skill/" + e.getKey()));
                    zo.write(e.getValue()); zo.closeEntry();
                }
                putText(zo, "setup.sh", SETUP_SH);
                putText(zo, "README.md", KIT_README);
                runOnUiThread(() -> done(outUri, "✔ تم حفظ حزمة REA. فيها: محرك JADX + apktool + المهارة + setup.sh"));
            } catch (Throwable t) {
                runOnUiThread(() -> fail(t));
            }
        }).start();
    }

    private static void putText(ZipOutputStream zo, String name, String text) throws IOException {
        zo.putNextEntry(new ZipEntry(name));
        zo.write(text.getBytes("UTF-8"));
        zo.closeEntry();
    }

    private static final String SETUP_SH = "#!/usr/bin/env bash\nset -e\n"
            + "# Needs: Node >= 22.23.4 (or 24.22.1+) and a full JDK >= 17, plus network for npm.\n"
            + "DIR=\"$(cd \"$(dirname \"$0\")\" && pwd)\"\n"
            + "npm install --prefix \"$DIR/rea\" rea-agents@7.0.0\n"
            + "echo \"export REA_JADX_MCP_JAR=$DIR/jadx-headless-mcp-0.8.0-all.jar\" > \"$DIR/env.sh\"\n"
            + "echo \"export PATH=$DIR/rea/node_modules/.bin:\\$PATH\" >> \"$DIR/env.sh\"\n"
            + "echo \"Done. Run: source $DIR/env.sh && rea inspect-android-package /path/app.apk\"\n";

    private static final String KIT_README = "# REA toolkit\n\n"
            + "- `jadx-headless-mcp-0.8.0-all.jar`: the JADX engine REA uses for Android analysis (set REA_JADX_MCP_JAR to it).\n"
            + "- `apktool_2.9.3.jar`: resource/smali decoding.\n- `rea-skill/`: REA skill (SKILL.md + references).\n"
            + "- `setup.sh`: installs REA from npm (`rea-agents`, ~340 MB) next to these files.\n\n"
            + "REA itself needs Node.js and a JDK, so it runs on a PC or a Linux shell, not inside an Android app.\n"
            + "It was verified on Linux x64 only; other platforms (including Termux) are untested.\n"
            + "Use only on apps you own or are authorized to analyze.\n";

    private void loadAssets(String dir, String rel, Map<String, byte[]> out) throws IOException {
        String[] list = getAssets().list(dir);
        if (list == null) return;
        for (String n : list) {
            String path = dir + "/" + n, r = rel.isEmpty() ? n : rel + "/" + n;
            String[] sub = getAssets().list(path);
            if (sub != null && sub.length > 0) loadAssets(path, r, out);
            else try (InputStream is = getAssets().open(path)) { out.put(r, Analyzer.readAll(is)); }
        }
    }

    private void setStatus(String s) { runOnUiThread(() -> status.setText(s)); }
    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    private String queryName(Uri u) {
        try (Cursor c = getContentResolver().query(u, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (i >= 0) return c.getString(i);
            }
        } catch (Exception ignored) { }
        return "app.apk";
    }

    private static List<String> sampleColors(byte[] data) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inSampleSize = 8;
        Bitmap bm = BitmapFactory.decodeByteArray(data, 0, data.length, o);
        if (bm == null) return null;
        Map<Integer, Integer> h = new HashMap<>();
        int w = bm.getWidth(), ht = bm.getHeight(), sx = Math.max(1, w / 40), sy = Math.max(1, ht / 40);
        for (int y = 0; y < ht; y += sy) for (int x = 0; x < w; x += sx) {
            int c = bm.getPixel(x, y);
            if ((c >>> 24) < 128) continue;
            int k = (((c >> 20) & 0xF) << 8) | (((c >> 12) & 0xF) << 4) | ((c >> 4) & 0xF);
            h.merge(k, 1, Integer::sum);
        }
        bm.recycle();
        List<Map.Entry<Integer, Integer>> es = new ArrayList<>(h.entrySet());
        Collections.sort(es, (a, b) -> b.getValue() - a.getValue());
        List<String> out = new ArrayList<>();
        for (int i = 0; i < Math.min(5, es.size()); i++) {
            int k = es.get(i).getKey();
            out.add(String.format("#%02X%02X%02X", ((k >> 8) & 0xF) * 17, ((k >> 4) & 0xF) * 17, (k & 0xF) * 17));
        }
        return out;
    }

    private static String stripExt(String n) { int i = n.lastIndexOf('.'); return i > 0 ? n.substring(0, i) : n; }

    private static void deleteTree(File f) {
        File[] c = f.listFiles();
        if (c != null) for (File x : c) deleteTree(x);
        f.delete();
    }
}
