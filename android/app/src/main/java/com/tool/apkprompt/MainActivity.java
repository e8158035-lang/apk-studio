package com.tool.apkprompt;

import android.app.Activity;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.view.View;
import android.widget.*;

import java.io.*;
import java.util.*;

public class MainActivity extends Activity {
    private static final int REQ_PICK = 1, REQ_SAVE = 2;
    private Uri inUri, savedUri;
    private String inName = "app";
    private TextView fileText, status;
    private EditText promptInput;
    private Button runBtn, shareBtn;
    private ProgressBar progress;
    private String pendingPrompt;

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
        progress = findViewById(R.id.progress);

        fileText.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            startActivityForResult(i, REQ_PICK);
        });
        runBtn.setOnClickListener(v -> {
            if (inUri == null) { toast("اختار ملف APK أو XAPK الأول"); return; }
            pendingPrompt = promptInput.getText().toString().trim();
            if (pendingPrompt.isEmpty()) { toast("اكتب البرومت الأول"); return; }
            Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("application/zip");
            i.putExtra(Intent.EXTRA_TITLE, stripExt(inName) + "-project.zip");
            startActivityForResult(i, REQ_SAVE);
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

    @Override protected void onActivityResult(int req, int res, Intent data) {
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        Uri u = data.getData();
        if (req == REQ_PICK) {
            inUri = u;
            inName = queryName(u);
            fileText.setText("✔  " + inName);
            fileText.setTextColor(0xFFFFFFFF);
        } else if (req == REQ_SAVE) {
            start(u);
        }
    }

    private void start(Uri outUri) {
        runBtn.setEnabled(false);
        shareBtn.setVisibility(View.GONE);
        progress.setVisibility(View.VISIBLE);
        status.setVisibility(View.VISIBLE);
        setStatus("جاري التجهيز...");
        final Uri in = inUri; final String name = inName; final String prompt = pendingPrompt;
        new Thread(() -> {
            File tmp = new File(getCacheDir(), "work_" + System.nanoTime());
            tmp.mkdirs();
            try {
                File input = new File(tmp, "input.bin");
                try (InputStream is = getContentResolver().openInputStream(in); OutputStream os = new FileOutputStream(input)) {
                    Analyzer.copy(is, os);
                }
                Map<String, byte[]> extra = new LinkedHashMap<>();
                loadAssets("rea-skill", "", extra);
                String pkg;
                try (OutputStream os = getContentResolver().openOutputStream(outUri)) {
                    pkg = Analyzer.run(input, name, prompt, extra, os, tmp, this::setStatus);
                }
                runOnUiThread(() -> {
                    savedUri = outUri;
                    progress.setVisibility(View.GONE);
                    status.setText("✔ تم! الـ ZIP اتحفظ (" + pkg + ").\nفيه: ANALYSIS.md ، PROMPT.md ، extracted/ ، rea-skill/");
                    shareBtn.setVisibility(View.VISIBLE);
                    runBtn.setEnabled(true);
                });
            } catch (Throwable t) {
                runOnUiThread(() -> {
                    progress.setVisibility(View.GONE);
                    status.setText("✖ حصل خطأ: " + t.getMessage());
                    runBtn.setEnabled(true);
                });
            } finally {
                deleteTree(tmp);
            }
        }).start();
    }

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

    private static String stripExt(String n) { int i = n.lastIndexOf('.'); return i > 0 ? n.substring(0, i) : n; }

    private static void deleteTree(File f) {
        File[] c = f.listFiles();
        if (c != null) for (File x : c) deleteTree(x);
        f.delete();
    }
}
