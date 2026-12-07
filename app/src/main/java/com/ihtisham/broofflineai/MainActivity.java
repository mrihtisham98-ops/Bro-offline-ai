package com.ihtisham.broofflineai;

import android.app.Activity;
import android.os.Bundle;
import android.content.Intent;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

public class MainActivity extends Activity {
    private static final int PICK_MODEL = 4101;
    private TextView modelStatus;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(28, 36, 28, 28);
        page.setBackgroundColor(0xFF10141D);

        TextView title = new TextView(this);
        title.setText("BRO OFFLINE AI");
        title.setTextColor(0xFFFFFFFF);
        title.setTextSize(27);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, 20, 0, 16);
        page.addView(title, new LinearLayout.LayoutParams(-1, -2));

        TextView intro = new TextView(this);
        intro.setText("Offline coding engineer\n\nImport a GGUF model to prepare this device for local AI. Model execution engine is the next development milestone.");
        intro.setTextColor(0xFFD5DCE8);
        intro.setTextSize(16);
        intro.setGravity(Gravity.CENTER);
        intro.setPadding(0, 12, 0, 24);
        page.addView(intro, new LinearLayout.LayoutParams(-1, -2));

        Button importButton = new Button(this);
        importButton.setText("IMPORT GGUF MODEL");
        importButton.setOnClickListener(v -> chooseModel());
        page.addView(importButton, new LinearLayout.LayoutParams(-1, -2));

        modelStatus = new TextView(this);
        modelStatus.setText("No model imported yet.");
        modelStatus.setTextColor(0xFFFFFFFF);
        modelStatus.setTextSize(14);
        modelStatus.setPadding(4, 20, 4, 12);
        page.addView(modelStatus, new LinearLayout.LayoutParams(-1, -2));

        TextView note = new TextView(this);
        note.setText("Status: Foundation build\nNext: llama.cpp local inference, project ZIP reader, safe code patching, backups and ZIP export.");
        note.setTextColor(0xFF9EABC0);
        note.setTextSize(13);
        note.setPadding(4, 22, 4, 0);
        page.addView(note, new LinearLayout.LayoutParams(-1, -2));

        ScrollView scroll = new ScrollView(this);
        scroll.addView(page);
        setContentView(scroll);
    }

    private void chooseModel() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        startActivityForResult(intent, PICK_MODEL);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == PICK_MODEL && resultCode == RESULT_OK && data != null) {
            Uri uri = data.getData();
            if (uri == null) return;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                if (in == null) throw new Exception("Unable to open selected file");
                File dir = new File(getFilesDir(), "models");
                if (!dir.exists() && !dir.mkdirs()) throw new Exception("Cannot create model folder");
                String name = "imported-model.gguf";
                File target = new File(dir, name);
                try (FileOutputStream out = new FileOutputStream(target)) {
                    byte[] buffer = new byte[1024 * 1024];
                    int count;
                    while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
                }
                modelStatus.setText("Imported: " + name + "\nSize: " + (target.length() / (1024 * 1024)) + " MB\nSaved in app-private storage.");
                Toast.makeText(this, "Model imported", Toast.LENGTH_LONG).show();
            } catch (Exception e) {
                Toast.makeText(this, "Import failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        }
    }
}
