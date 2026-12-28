package com.aginting.sonaflow;

import android.app.Activity;
import android.content.*;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.view.*;
import android.widget.*;
import java.util.*;

public class MainActivity extends Activity {
    private final List<Uri> files = new ArrayList<>();
    private final int[] bitrates = {320, 192, 128, 0};
    private Button pick, start;
    private Spinner format;
    private ProgressBar progress;
    private TextView status;
    private boolean busy;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(dp(24), dp(32), dp(24), dp(24));

        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.icon);
        logo.setContentDescription("sonaFLOW");
        root.addView(logo, new LinearLayout.LayoutParams(dp(220), dp(220)));
        root.addView(text("Made simple", 16, "#C9CBE0"));

        pick = button("Pilih video", "#1B1D2B", "#1B1D2B");
        pick.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("video/*")
                .addCategory(Intent.CATEGORY_OPENABLE)
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            startActivityForResult(i, 1);
        });
        add(root, pick, 32);

        format = new Spinner(this);
        format.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item,
            new String[]{"MP3 320 kbps", "MP3 192 kbps", "MP3 128 kbps", "WAV 16-bit"}));
        add(root, format, 12);

        start = button("Konversi", "#3FD0FF", "#9B6CFF");
        start.setOnClickListener(v -> run());
        add(root, start, 12);

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        add(root, progress, 24);
        status = text("Belum ada video dipilih", 14, "#C9CBE0");
        add(root, status, 8);

        TextView by = text("sonaFLOW by A.Ginting", 12, "#8589A6");
        by.setPadding(0, dp(40), 0, 0);
        root.addView(by);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setFitsSystemWindows(true);
        scroll.addView(root);
        setContentView(scroll);
    }

    @Override protected void onActivityResult(int req, int result, Intent data) {
        if (result != RESULT_OK || data == null || busy) return;
        files.clear();
        ClipData clip = data.getClipData();
        if (clip != null) for (int i = 0; i < clip.getItemCount(); i++) files.add(clip.getItemAt(i).getUri());
        else files.add(data.getData());
        progress.setProgress(0);
        status.setText(files.size() + " video dipilih");
    }

    private void run() {
        if (files.isEmpty()) { status.setText("Pilih video dulu"); return; }
        setBusy(true);
        List<Uri> queue = new ArrayList<>(files);
        int bitrate = bitrates[format.getSelectedItemPosition()];
        progress.setMax(queue.size());
        progress.setProgress(0);
        new Thread(() -> {
            int ok = 0;
            String error = "";
            for (int i = 0; i < queue.size(); i++) {
                int n = i;
                runOnUiThread(() -> status.setText("Mengonversi " + (n + 1) + " dari " + queue.size() + "…"));
                try {
                    Converter.convert(getApplicationContext(), queue.get(i), name(queue.get(i)), bitrate);
                    ok++;
                } catch (Exception | LinkageError e) {
                    error = "\nGagal: " + e.getMessage();
                }
                runOnUiThread(() -> progress.setProgress(n + 1));
            }
            String done = ok + " file tersimpan di Music/sonaFLOW" + error;
            runOnUiThread(() -> { status.setText(done); setBusy(false); });
        }).start();
    }

    private void setBusy(boolean b) {
        busy = b;
        pick.setEnabled(!b);
        start.setEnabled(!b);
        format.setEnabled(!b);
        if (b) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    private String name(Uri u) {
        String n = "audio";
        try (Cursor c = getContentResolver().query(u, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) n = c.getString(0);
        }
        int dot = n.lastIndexOf('.');
        return dot > 0 ? n.substring(0, dot) : n;
    }

    private TextView text(String s, int size, String color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(Color.parseColor(color));
        t.setGravity(Gravity.CENTER);
        return t;
    }

    private Button button(String s, String from, String to) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
            new int[]{Color.parseColor(from), Color.parseColor(to)});
        g.setCornerRadius(dp(16));
        b.setBackground(g);
        return b;
    }

    private void add(LinearLayout root, View v, int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(top);
        root.addView(v, p);
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
