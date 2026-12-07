package com.ihtisham.broofflineai;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.content.Intent;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final int PICK_MODEL = 4101;
    private TextView modelStatus;
    private TextView chatLog;
    private EditText promptInput;
    private Button loadButton;
    private Button sendButton;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private File modelFile;
    private boolean modelLoaded = false;

    static {
        System.loadLibrary("bro_llama");
    }

    private native boolean nativeInit(String modelPath, int contextSize, int threads);
    private native String nativeGenerate(String prompt);
    private native void nativeStop();
    private native String nativeGetLastError();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(24, 28, 24, 24);
        page.setBackgroundColor(0xFF10141D);

        TextView title = new TextView(this);
        title.setText("BRO OFFLINE AI");
        title.setTextColor(0xFFFFFFFF);
        title.setTextSize(26);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, 12, 0, 16);
        page.addView(title);

        TextView intro = new TextView(this);
        intro.setText("Private, on-device AI. After importing a compatible GGUF model, load it and chat without an internet connection.");
        intro.setTextColor(0xFFD5DCE8);
        intro.setTextSize(14);
        intro.setPadding(0, 4, 0, 16);
        page.addView(intro);

        Button importButton = new Button(this);
        importButton.setText("IMPORT GGUF MODEL");
        importButton.setOnClickListener(v -> chooseModel());
        page.addView(importButton);

        modelStatus = new TextView(this);
        modelStatus.setText("No model imported yet.");
        modelStatus.setTextColor(0xFFFFFFFF);
        modelStatus.setTextSize(13);
        modelStatus.setPadding(4, 12, 4, 8);
        page.addView(modelStatus);

        loadButton = new Button(this);
        loadButton.setText("LOAD MODEL");
        loadButton.setEnabled(false);
        loadButton.setOnClickListener(v -> loadModel());
        page.addView(loadButton);

        TextView chatTitle = new TextView(this);
        chatTitle.setText("LOCAL AI CHAT");
        chatTitle.setTextColor(0xFFFFFFFF);
        chatTitle.setTextSize(18);
        chatTitle.setPadding(0, 22, 0, 8);
        page.addView(chatTitle);

        chatLog = new TextView(this);
        chatLog.setText("Import a GGUF model, then tap LOAD MODEL.\n\nUse a model compatible with llama.cpp. Small quantized models are recommended for phones.");
        chatLog.setTextColor(0xFFD5DCE8);
        chatLog.setTextSize(14);
        chatLog.setPadding(12, 12, 12, 12);
        chatLog.setBackgroundColor(0xFF1B2330);
        page.addView(chatLog, new LinearLayout.LayoutParams(-1, 260));

        promptInput = new EditText(this);
        promptInput.setHint("Ask BRO something...");
        promptInput.setTextColor(0xFFFFFFFF);
        promptInput.setHintTextColor(0xFF9EABC0);
        promptInput.setTextSize(15);
        promptInput.setMinLines(2);
        promptInput.setGravity(Gravity.TOP);
        page.addView(promptInput, new LinearLayout.LayoutParams(-1, -2));

        sendButton = new Button(this);
        sendButton.setText("SEND");
        sendButton.setEnabled(false);
        sendButton.setOnClickListener(v -> sendPrompt());
        page.addView(sendButton);

        Button stopButton = new Button(this);
        stopButton.setText("STOP GENERATION");
        stopButton.setOnClickListener(v -> nativeStop());
        page.addView(stopButton);

        TextView footer = new TextView(this);
        footer.setText("Phase 2: local llama.cpp inference. ZIP project analysis and safe code editing are later milestones.");
        footer.setTextColor(0xFF9EABC0);
        footer.setTextSize(12);
        footer.setPadding(4, 18, 4, 0);
        page.addView(footer);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(page);
        setContentView(scroll);

        File existing = new File(new File(getFilesDir(), "models"), "imported-model.gguf");
        if (existing.exists() && existing.length() > 0) {
            modelFile = existing;
            modelStatus.setText("Imported model found: " + (existing.length() / (1024 * 1024)) + " MB");
            loadButton.setEnabled(true);
        }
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
            worker.execute(() -> {
                try (InputStream in = getContentResolver().openInputStream(uri)) {
                    if (in == null) throw new Exception("Unable to open selected file");
                    File dir = new File(getFilesDir(), "models");
                    if (!dir.exists() && !dir.mkdirs()) throw new Exception("Cannot create model folder");
                    File target = new File(dir, "imported-model.gguf");
                    try (FileOutputStream out = new FileOutputStream(target)) {
                        byte[] buffer = new byte[1024 * 1024];
                        int count;
                        while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
                    }
                    modelFile = target;
                    mainHandler.post(() -> {
                        modelLoaded = false;
                        sendButton.setEnabled(false);
                        loadButton.setEnabled(true);
                        modelStatus.setText("Imported: " + target.getName() + "\nSize: " + (target.length() / (1024 * 1024)) + " MB");
                        appendChat("\n[System] Model imported. Tap LOAD MODEL.");
                    });
                } catch (Exception e) {
                    mainHandler.post(() -> Toast.makeText(this, "Import failed: " + e.getMessage(), Toast.LENGTH_LONG).show());
                }
            });
            Toast.makeText(this, "Import started. Large models may take time.", Toast.LENGTH_LONG).show();
        }
    }

    private void loadModel() {
        if (modelFile == null || !modelFile.exists()) {
            Toast.makeText(this, "Import a GGUF model first", Toast.LENGTH_SHORT).show();
            return;
        }
        loadButton.setEnabled(false);
        modelStatus.setText("Loading model... This may take time and memory.");
        appendChat("\n[System] Loading model...");
        worker.execute(() -> {
            int threads = Math.max(2, Runtime.getRuntime().availableProcessors() - 1);
            boolean ok = nativeInit(modelFile.getAbsolutePath(), 2048, threads);
            String error = ok ? "Model loaded. You can chat offline." : nativeGetLastError();
            mainHandler.post(() -> {
                modelLoaded = ok;
                loadButton.setEnabled(true);
                sendButton.setEnabled(ok);
                modelStatus.setText(ok ? "Model loaded and ready." : "Model load failed: " + error);
                appendChat("\n[System] " + error);
            });
        });
    }

    private void sendPrompt() {
        String prompt = promptInput.getText().toString().trim();
        if (prompt.isEmpty() || !modelLoaded) return;
        promptInput.setText("");
        sendButton.setEnabled(false);
        appendChat("\n\nYou: " + prompt + "\n\nBRO: thinking...");
        worker.execute(() -> {
            String answer = nativeGenerate(prompt);
            mainHandler.post(() -> {
                String current = chatLog.getText().toString();
                int marker = current.lastIndexOf("BRO: thinking...");
                if (marker >= 0) current = current.substring(0, marker) + "BRO: " + answer;
                else current += "\nBRO: " + answer;
                chatLog.setText(current);
                sendButton.setEnabled(modelLoaded);
            });
        });
    }

    private void appendChat(String text) {
        chatLog.append(text);
    }

    @Override
    protected void onDestroy() {
        nativeStop();
        worker.shutdownNow();
        super.onDestroy();
    }
}
