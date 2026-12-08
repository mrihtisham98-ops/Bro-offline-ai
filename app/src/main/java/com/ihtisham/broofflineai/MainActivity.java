package com.ihtisham.broofflineai;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.content.Context;
import android.widget.*;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import org.json.JSONArray;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final int PICK_MODEL = 4101;
    private static final int IMPORT_CHAT_ZIP = 4102;
    private static final int EXPORT_CHAT_ZIP = 4103;
    private static final String PREF_CHAT = "chat_backup_json";
    private static final String PREFS = "bro_settings";
    private static final String PREF_SELECTED_MODEL = "selected_model";
    private static final int BG = Color.rgb(10, 14, 25);
    private static final int PANEL = Color.rgb(22, 30, 47);
    private static final int PANEL_2 = Color.rgb(29, 40, 60);
    private static final int TEXT = Color.rgb(239, 244, 255);
    private static final int MUTED = Color.rgb(151, 166, 190);
    private static final int TEAL = Color.rgb(75, 220, 198);
    private static final int PURPLE = Color.rgb(147, 117, 255);

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final List<String> messages = new ArrayList<>();
    private File modelsDir;
    private File modelFile;
    private boolean modelLoaded = false;
    private boolean generating = false;
    private String loadedModelName = "";
    private String currentPage = "home";

    private LinearLayout root;
    private LinearLayout content;
    private LinearLayout bottomNav;
    private TextView homeModelStatus;
    private TextView settingsModelStatus;
    private Spinner modelSpinner;
    private Button loadButton;
    private Button stopButton;
    private Button sendButton;
    private EditText promptInput;
    private LinearLayout chatMessages;
    private ScrollView chatScroll;

    static { System.loadLibrary("bro_llama"); }
    private native boolean nativeInit(String modelPath, int contextSize, int threads);
    private native String nativeGenerate(String prompt);
    private native void nativeStop();
    private native void nativeRelease();
    private native String nativeGetLastError();

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        getWindow().getDecorView().setSystemUiVisibility(0);
        modelsDir = new File(getFilesDir(), "models");
        if (!modelsDir.exists()) modelsDir.mkdirs();
        buildShell();
        restoreMessages();
        showPage("home");
    }

    private void buildShell() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(16), dp(20), dp(12));
        ScrollView pageScroll = new ScrollView(this);
        pageScroll.setFillViewport(true);
        pageScroll.setClipToPadding(false);
        pageScroll.addView(content);
        root.addView(pageScroll, new LinearLayout.LayoutParams(-1, 0, 1));
        bottomNav = new LinearLayout(this);
        bottomNav.setOrientation(LinearLayout.HORIZONTAL);
        bottomNav.setGravity(Gravity.CENTER);
        bottomNav.setPadding(dp(10), dp(8), dp(10), dp(8));
        bottomNav.setBackground(rounded(PANEL, 22, 0, 0));
        root.addView(bottomNav, new LinearLayout.LayoutParams(-1, dp(68)));
        setContentView(root);
    }

    private void showPage(String page) {
        currentPage = page;
        content.removeAllViews();
        if ("home".equals(page)) buildHome();
        else if ("chat".equals(page)) buildChat();
        else buildSettings();
        buildBottomNav();
    }

    private void buildHome() {
        addTopBrand("BRO", "YOUR PRIVATE AI WORKSPACE");
        LinearLayout hero = card();
        hero.setPadding(dp(20), dp(22), dp(20), dp(22));
        TextView orb = text("✦", 38, TEAL, true);
        orb.setGravity(Gravity.CENTER);
        orb.setBackground(rounded(PANEL_2, 60, TEAL, 2));
        LinearLayout.LayoutParams orbLp = new LinearLayout.LayoutParams(dp(76), dp(76));
        orbLp.gravity = Gravity.CENTER_HORIZONTAL;
        hero.addView(orb, orbLp);
        TextView headline = text("Think. Build. Create.", 24, TEXT, true);
        headline.setGravity(Gravity.CENTER);
        headline.setPadding(0, dp(18), 0, dp(8));
        hero.addView(headline);
        TextView sub = text("A private AI assistant running directly on your phone. Your model and conversations stay on your device.", 14, MUTED, false);
        sub.setGravity(Gravity.CENTER);
        hero.addView(sub);
        content.addView(hero, matchWrap(0, dp(18)));

        LinearLayout status = card();
        status.setPadding(dp(16), dp(16), dp(16), dp(16));
        addLabel(status, "ACTIVE MODEL", MUTED, 11);
        homeModelStatus = text(modelSummary(), 15, TEXT, true);
        homeModelStatus.setPadding(0, dp(8), 0, dp(4));
        status.addView(homeModelStatus);
        TextView local = text(modelLoaded ? "● MODEL READY · OFFLINE" : "○ NO MODEL LOADED", 12, modelLoaded ? TEAL : MUTED, true);
        status.addView(local);
        content.addView(status, matchWrap(0, dp(18)));

        Button start = primaryButton("START A NEW CHAT  →");
        start.setOnClickListener(v -> showPage("chat"));
        content.addView(start, matchWrap(0, dp(12)));
        Button settings = secondaryButton("MODEL & SETTINGS");
        settings.setOnClickListener(v -> showPage("settings"));
        content.addView(settings, matchWrap(0, dp(18)));

        LinearLayout info = card();
        info.setPadding(dp(16), dp(15), dp(16), dp(15));
        addLabel(info, "BUILT FOR YOUR DEVICE", TEAL, 11);
        info.addView(text("•  Local GGUF model support\n•  No cloud API key required\n•  Private on-device conversations\n•  Import and switch between models", 14, MUTED, false));
        content.addView(info, matchWrap(0, 0));
    }

    private void buildChat() {
        addPageHeading("BRO", modelLoaded ? "Online on your device · Offline AI" : "Import and load a model to start chatting");
        LinearLayout archiveBar = new LinearLayout(this);
        archiveBar.setOrientation(LinearLayout.HORIZONTAL);
        Button exportZip = secondaryButton("EXPORT ZIP");
        exportZip.setOnClickListener(v -> exportChatZip());
        Button importZip = secondaryButton("IMPORT ZIP");
        importZip.setOnClickListener(v -> importChatZip());
        LinearLayout.LayoutParams archiveLp = new LinearLayout.LayoutParams(0, dp(40), 1);
        archiveLp.rightMargin = dp(7);
        archiveBar.addView(exportZip, archiveLp);
        archiveBar.addView(importZip, new LinearLayout.LayoutParams(0, dp(40), 1));
        content.addView(archiveBar, matchWrap(0, dp(8)));
        chatScroll = new ScrollView(this);
        chatScroll.setFillViewport(true);
        chatMessages = new LinearLayout(this);
        chatMessages.setOrientation(LinearLayout.VERTICAL);
        chatMessages.setPadding(0, dp(8), 0, dp(14));
        chatScroll.addView(chatMessages);
        content.addView(chatScroll, new LinearLayout.LayoutParams(-1, 0, 1));
        if (messages.isEmpty()) addMessageBubble("BRO", "Assalam-o-alaikum! I’m BRO. Import and load a GGUF model from Settings, then ask me anything.", false);
        else {
            for (String item : messages) {
                int split = item.indexOf("\n");
                if (split > 0) addMessageBubble(item.substring(0, split), item.substring(split + 1), "YOU".equals(item.substring(0, split)));
            }
        }

        LinearLayout composer = new LinearLayout(this);
        composer.setOrientation(LinearLayout.VERTICAL);
        composer.setPadding(dp(12), dp(10), dp(12), dp(8));
        composer.setBackground(rounded(PANEL, 20, 0, 0));
        promptInput = new EditText(this);
        promptInput.setSingleLine(false);
        promptInput.setMinLines(1);
        promptInput.setMaxLines(4);
        promptInput.setTextColor(TEXT);
        promptInput.setHintTextColor(MUTED);
        promptInput.setHint("Message BRO...");
        promptInput.setTextSize(15);
        promptInput.setPadding(dp(12), dp(10), dp(12), dp(10));
        promptInput.setBackground(rounded(PANEL_2, 14, 0, 0));
        promptInput.setImeOptions(EditorInfo.IME_ACTION_SEND);
        promptInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEND) { sendPrompt(); return true; }
            return false;
        });
        composer.addView(promptInput, matchWrap(0, dp(8)));
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        sendButton = primaryButton("SEND  ↑");
        sendButton.setEnabled(false);
        sendButton.setAlpha(0.45f);
        sendButton.setOnClickListener(v -> sendPrompt());
        actions.addView(sendButton, new LinearLayout.LayoutParams(0, dp(48), 1));
        stopButton = secondaryButton("STOP");
        stopButton.setEnabled(generating);
        stopButton.setAlpha(generating ? 1f : 0.4f);
        stopButton.setOnClickListener(v -> stopGeneration());
        LinearLayout.LayoutParams stopLp = new LinearLayout.LayoutParams(dp(92), dp(48));
        stopLp.leftMargin = dp(8);
        actions.addView(stopButton, stopLp);
        composer.addView(actions);
        content.addView(composer, matchWrap(0, 0));

        promptInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int st, int before, int count) { updateSendState(); }
            @Override public void afterTextChanged(Editable e) {}
        });
        updateSendState();
        chatScroll.post(() -> chatScroll.fullScroll(View.FOCUS_DOWN));
    }

    private void buildSettings() {
        addPageHeading("Model & Settings", "Import and manage on-device AI models");
        LinearLayout modelCard = card();
        modelCard.setPadding(dp(16), dp(16), dp(16), dp(16));
        addLabel(modelCard, "MODEL LIBRARY", TEAL, 11);
        modelSpinner = new Spinner(this);
        refreshModelSpinner();
        modelCard.addView(modelSpinner, matchWrap(0, dp(12)));
        Button importButton = primaryButton("＋  IMPORT GGUF MODEL");
        importButton.setOnClickListener(v -> chooseModel());
        modelCard.addView(importButton, matchWrap(0, dp(10)));
        loadButton = secondaryButton(modelLoaded ? "UNLOAD MODEL" : "LOAD SELECTED MODEL");
        loadButton.setOnClickListener(v -> { if (modelLoaded) unloadModel(); else loadModel(); });
        modelCard.addView(loadButton, matchWrap(0, dp(10)));
        settingsModelStatus = text(modelSummary(), 13, MUTED, false);
        settingsModelStatus.setPadding(0, dp(12), 0, 0);
        modelCard.addView(settingsModelStatus);
        content.addView(modelCard, matchWrap(0, dp(16)));

        LinearLayout runtime = card();
        runtime.setPadding(dp(16), dp(16), dp(16), dp(16));
        addLabel(runtime, "RUNTIME STATUS", PURPLE, 11);
        runtime.addView(text("Inference engine: llama.cpp\nExecution: On-device\nNetwork required for chat: No\nModel status: " + (modelLoaded ? "Loaded" : "Not loaded"), 14, TEXT, false));
        content.addView(runtime, matchWrap(0, dp(16)));
        TextView hint = text("Tip: Start with a small, quantized GGUF model compatible with llama.cpp. Large models may exceed your phone’s available RAM or storage.", 13, MUTED, false);
        hint.setPadding(dp(4), dp(4), dp(4), dp(12));
        content.addView(hint);
    }

    private void addTopBrand(String name, String subtitle) {
        TextView brand = text(name, 34, TEXT, true);
        brand.setLetterSpacing(0.12f);
        brand.setGravity(Gravity.CENTER);
        content.addView(brand, matchWrap(0, dp(2)));
        TextView sub = text(subtitle, 10, TEAL, true);
        sub.setGravity(Gravity.CENTER);
        sub.setLetterSpacing(0.18f);
        sub.setPadding(0, dp(3), 0, dp(22));
        content.addView(sub);
    }

    private void addPageHeading(String title, String subtitle) {
        TextView t = text(title, 25, TEXT, true);
        content.addView(t, matchWrap(0, dp(3)));
        TextView s = text(subtitle, 13, MUTED, false);
        s.setPadding(0, 0, 0, dp(14));
        content.addView(s);
    }

    private void buildBottomNav() {
        bottomNav.removeAllViews();
        addNavItem("⌂", "Home", "home");
        addNavItem("＋", "Chat", "chat");
        addNavItem("⚙", "Settings", "settings");
    }

    private void addNavItem(String icon, String label, String page) {
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER);
        TextView i = text(icon, 21, currentPage.equals(page) ? TEAL : MUTED, true);
        TextView l = text(label, 11, currentPage.equals(page) ? TEXT : MUTED, currentPage.equals(page));
        item.addView(i);
        item.addView(l);
        item.setOnClickListener(v -> showPage(page));
        bottomNav.addView(item, new LinearLayout.LayoutParams(0, -1, 1));
    }

    private void addMessageBubble(String who, String body, boolean user) {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setGravity(user ? Gravity.END : Gravity.START);
        TextView label = text(who, 10, user ? PURPLE : TEAL, true);
        label.setPadding(dp(5), dp(2), dp(5), dp(4));
        wrap.addView(label);
        TextView bubble = text(body, 15, TEXT, false);
        bubble.setLineSpacing(dp(2), 1.0f);
        bubble.setPadding(dp(15), dp(12), dp(15), dp(12));
        bubble.setBackground(rounded(user ? 0xFF26364B : 0xFF19232F, 18, user ? 0xFF34465F : 0xFF263747, 1));
        LinearLayout.LayoutParams bubbleLp = new LinearLayout.LayoutParams(-2, -2);
        bubbleLp.width = Math.min(getResources().getDisplayMetrics().widthPixels - dp(76), dp(560));
        wrap.addView(bubble, bubbleLp);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(12);
        chatMessages.addView(wrap, lp);
    }

    private void sendPrompt() {
        if (promptInput == null || generating) return;
        String prompt = promptInput.getText().toString().trim();
        if (prompt.isEmpty()) return;
        if (!modelLoaded) {
            Toast.makeText(this, "Pehle Settings mein GGUF model import aur load karein.", Toast.LENGTH_LONG).show();
            return;
        }
        promptInput.setText("");
        messages.add("YOU\n" + prompt);
        persistMessages();
        addMessageBubble("YOU", prompt, true);
        messages.add("BRO\nThinking...");
        addMessageBubble("BRO", "Thinking...", false);
        generating = true;
        updateSendState();
        if (stopButton != null) { stopButton.setEnabled(true); stopButton.setAlpha(1f); }
        if (chatScroll != null) chatScroll.post(() -> chatScroll.fullScroll(View.FOCUS_DOWN));
        ((InputMethodManager)getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(promptInput.getWindowToken(), 0);
        worker.execute(() -> {
            String answer;
            try { answer = nativeGenerate(prompt); }
            catch (Throwable e) { answer = "Generation error: " + e.getMessage(); }
            final String result = answer == null || answer.trim().isEmpty() ? "No response generated." : answer.trim();
            mainHandler.post(() -> {
                generating = false;
                if (!messages.isEmpty() && messages.get(messages.size() - 1).startsWith("BRO\n")) messages.remove(messages.size() - 1);
                messages.add("BRO\n" + result);
                persistMessages();
                if ("chat".equals(currentPage)) {
                    chatMessages.removeAllViews();
                    for (String item : messages) {
                        int split = item.indexOf("\n");
                        if (split > 0) addMessageBubble(item.substring(0, split), item.substring(split + 1), "YOU".equals(item.substring(0, split)));
                    }
                    chatScroll.post(() -> chatScroll.fullScroll(View.FOCUS_DOWN));
                }
                updateSendState();
                if (stopButton != null) { stopButton.setEnabled(false); stopButton.setAlpha(0.4f); }
            });
        });
    }

    private void stopGeneration() {
        if (!generating) return;
        nativeStop();
        Toast.makeText(this, "Stopping generation...", Toast.LENGTH_SHORT).show();
    }

    private void updateSendState() {
        if (sendButton == null || promptInput == null) return;
        boolean hasText = !promptInput.getText().toString().trim().isEmpty();
        boolean enabled = hasText && !generating;
        sendButton.setEnabled(enabled);
        sendButton.setAlpha(enabled ? 1f : 0.42f);
    }

    private void persistMessages() {
        try {
            JSONArray array = new JSONArray();
            for (String item : messages) array.put(item);
            getPreferences(MODE_PRIVATE).edit().putString(PREF_CHAT, array.toString()).apply();
        } catch (Exception ignored) {}
    }

    private void restoreMessages() {
        try {
            String raw = getPreferences(MODE_PRIVATE).getString(PREF_CHAT, "[]");
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length(); i++) messages.add(array.getString(i));
        } catch (Exception ignored) { messages.clear(); }
    }

    private void exportChatZip() {
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/zip");
        intent.putExtra(Intent.EXTRA_TITLE, "BRO-Chat-Backup.zip");
        startActivityForResult(intent, EXPORT_CHAT_ZIP);
    }

    private void importChatZip() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/zip");
        startActivityForResult(intent, IMPORT_CHAT_ZIP);
    }

    private void writeChatZip(Uri uri) {
        worker.execute(() -> {
            try (OutputStream raw = getContentResolver().openOutputStream(uri);
                 ZipOutputStream zip = new ZipOutputStream(raw)) {
                if (raw == null) throw new Exception("Cannot create ZIP file.");
                JSONArray array = new JSONArray();
                for (String item : messages) array.put(item);
                zip.putNextEntry(new ZipEntry("BRO-chat-history.json"));
                zip.write(array.toString(2).getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
                zip.putNextEntry(new ZipEntry("README.txt"));
                zip.write("BRO Offline AI chat backup. Import this ZIP in BRO to restore the conversation.".getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
                mainHandler.post(() -> Toast.makeText(this, "Chat ZIP backup exported.", Toast.LENGTH_LONG).show());
            } catch (Exception e) {
                mainHandler.post(() -> Toast.makeText(this, "ZIP export failed: " + e.getMessage(), Toast.LENGTH_LONG).show());
            }
        });
    }

    private void readChatZip(Uri uri) {
        worker.execute(() -> {
            try (InputStream raw = getContentResolver().openInputStream(uri);
                 ZipInputStream zip = new ZipInputStream(raw)) {
                if (raw == null) throw new Exception("Cannot open ZIP file.");
                JSONArray imported = null;
                ZipEntry entry;
                byte[] buffer = new byte[8192];
                while ((entry = zip.getNextEntry()) != null) {
                    if (!entry.isDirectory() && "BRO-chat-history.json".equals(entry.getName())) {
                        ByteArrayOutputStream out = new ByteArrayOutputStream();
                        int count;
                        while ((count = zip.read(buffer)) != -1) {
                            if (out.size() + count > 5 * 1024 * 1024) throw new Exception("Chat backup is too large.");
                            out.write(buffer, 0, count);
                        }
                        imported = new JSONArray(new String(out.toByteArray(), StandardCharsets.UTF_8));
                        break;
                    }
                    zip.closeEntry();
                }
                if (imported == null) throw new Exception("This ZIP does not contain a BRO chat backup.");
                ArrayList<String> restored = new ArrayList<>();
                for (int i = 0; i < imported.length(); i++) {
                    String item = imported.getString(i);
                    if (item.startsWith("YOU\n") || item.startsWith("BRO\n")) restored.add(item);
                }
                messages.clear(); messages.addAll(restored); persistMessages();
                mainHandler.post(() -> {
                    if ("chat".equals(currentPage)) showPage("chat");
                    Toast.makeText(this, "Chat history restored from ZIP.", Toast.LENGTH_LONG).show();
                });
            } catch (Exception e) {
                mainHandler.post(() -> Toast.makeText(this, "ZIP import failed: " + e.getMessage(), Toast.LENGTH_LONG).show());
            }
        });
    }

    private void chooseModel() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        startActivityForResult(intent, PICK_MODEL);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        if (requestCode == IMPORT_CHAT_ZIP) { readChatZip(data.getData()); return; }
        if (requestCode == EXPORT_CHAT_ZIP) { writeChatZip(data.getData()); return; }
        if (requestCode != PICK_MODEL) return;
        Uri uri = data.getData();
        worker.execute(() -> {
            try {
                nativeRelease();
                String original = getDisplayName(uri);
                if (!original.toLowerCase().endsWith(".gguf")) throw new Exception("Please select a .gguf model file.");
                String safe = original.replaceAll("[^A-Za-z0-9._-]", "_");
                File target = new File(modelsDir, safe);
                try (InputStream in = getContentResolver().openInputStream(uri); FileOutputStream out = new FileOutputStream(target)) {
                    if (in == null) throw new Exception("Cannot open selected file");
                    byte[] buffer = new byte[1024 * 1024];
                    int count;
                    while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
                }
                getPreferences(MODE_PRIVATE).edit().putString(PREF_SELECTED_MODEL, target.getName()).apply();
                modelLoaded = false;
                modelFile = target;
                mainHandler.post(() -> {
                    Toast.makeText(this, "Model imported: " + target.getName(), Toast.LENGTH_LONG).show();
                    if ("settings".equals(currentPage)) showPage("settings");
                    else showPage("home");
                });
            } catch (Exception e) {
                mainHandler.post(() -> Toast.makeText(this, "Import failed: " + e.getMessage(), Toast.LENGTH_LONG).show());
            }
        });
        Toast.makeText(this, "Import started. Large GGUF files may take time.", Toast.LENGTH_LONG).show();
    }

    private String getDisplayName(Uri uri) {
        String name = "model.gguf";
        try (Cursor c = getContentResolver().query(uri, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (i >= 0) name = c.getString(i);
            }
        } catch (Exception ignored) {}
        return name;
    }

    private void refreshModelSpinner() {
        List<String> names = new ArrayList<>();
        File[] files = modelsDir.listFiles((dir, name) -> name.toLowerCase().endsWith(".gguf"));
        if (files != null) for (File f : files) names.add(f.getName());
        if (names.isEmpty()) names.add("No GGUF models imported");
        ArrayAdapter<String> adapter = new ArrayAdapter<String>(this, android.R.layout.simple_spinner_item, names) {
            @Override public View getView(int position, View convertView, android.view.ViewGroup parent) {
                TextView v = (TextView) super.getView(position, convertView, parent); v.setTextColor(TEXT); return v;
            }
            @Override public View getDropDownView(int position, View convertView, android.view.ViewGroup parent) {
                TextView v = (TextView) super.getDropDownView(position, convertView, parent); v.setTextColor(TEXT); v.setBackgroundColor(PANEL); return v;
            }
        };
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        modelSpinner.setAdapter(adapter);
        String selected = getPreferences(MODE_PRIVATE).getString(PREF_SELECTED_MODEL, "");
        if (!selected.isEmpty() && names.contains(selected)) modelSpinner.setSelection(names.indexOf(selected));
        modelSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> p, View v, int position, long id) {
                String name = names.get(position);
                if (name.endsWith(".gguf")) {
                    getPreferences(MODE_PRIVATE).edit().putString(PREF_SELECTED_MODEL, name).apply();
                    modelFile = new File(modelsDir, name);
                    if (modelLoaded && !name.equals(loadedModelName)) unloadModel();
                    updateSettingsStatus();
                }
            }
            @Override public void onNothingSelected(AdapterView<?> p) {}
        });
    }

    private void loadModel() {
        String selected = getPreferences(MODE_PRIVATE).getString(PREF_SELECTED_MODEL, "");
        if (modelSpinner != null && modelSpinner.getSelectedItem() != null && modelSpinner.getSelectedItem().toString().endsWith(".gguf")) selected = modelSpinner.getSelectedItem().toString();
        if (selected.isEmpty()) { Toast.makeText(this, "Pehle GGUF model import karein.", Toast.LENGTH_LONG).show(); return; }
        modelFile = new File(modelsDir, selected);
        if (!modelFile.exists() || modelFile.length() == 0) { Toast.makeText(this, "Selected model file nahi mila.", Toast.LENGTH_LONG).show(); return; }
        if (loadButton != null) { loadButton.setEnabled(false); loadButton.setText("LOADING MODEL..."); }
        updateSettingsStatus();
        worker.execute(() -> {
            // Keep CPU/RAM pressure reasonable on entry-level Android phones.
            int threads = Math.max(2, Math.min(3, Runtime.getRuntime().availableProcessors() - 1));
            boolean ok = nativeInit(modelFile.getAbsolutePath(), 1024, threads);
            String error = ok ? "Model loaded and ready for offline chat." : nativeGetLastError();
            mainHandler.post(() -> {
                modelLoaded = ok;
                loadedModelName = ok ? modelFile.getName() : "";
                if (loadButton != null) { loadButton.setEnabled(true); loadButton.setText(ok ? "UNLOAD MODEL" : "LOAD SELECTED MODEL"); }
                updateSettingsStatus();
                Toast.makeText(this, error, Toast.LENGTH_LONG).show();
                if ("home".equals(currentPage)) showPage("home");
            });
        });
    }

    private void unloadModel() {
        modelLoaded = false;
        loadedModelName = "";
        if (loadButton != null) { loadButton.setEnabled(false); loadButton.setText("UNLOADING..."); }
        worker.execute(() -> {
            nativeRelease();
            mainHandler.post(() -> {
                if (loadButton != null) { loadButton.setEnabled(true); loadButton.setText("LOAD SELECTED MODEL"); }
                updateSettingsStatus();
                Toast.makeText(this, "Model unloaded.", Toast.LENGTH_SHORT).show();
            });
        });
    }

    private void updateSettingsStatus() {
        String summary = modelSummary();
        if (settingsModelStatus != null) settingsModelStatus.setText(summary);
    }

    private String modelSummary() {
        String selected = getPreferences(MODE_PRIVATE).getString(PREF_SELECTED_MODEL, "");
        File selectedFile = selected.isEmpty() ? null : new File(modelsDir, selected);
        if (selectedFile == null || !selectedFile.exists()) return "No model selected. Import a GGUF file in Settings.";
        return selectedFile.getName() + "\n" + (selectedFile.length() / (1024 * 1024)) + " MB · " + (modelLoaded ? "Loaded and ready" : "Imported · not loaded");
    }

    private void addLabel(LinearLayout parent, String value, int color, int size) {
        TextView t = text(value, size, color, true); t.setLetterSpacing(0.08f); t.setPadding(0, 0, 0, dp(8)); parent.addView(t);
    }
    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this); c.setOrientation(LinearLayout.VERTICAL); c.setBackground(rounded(PANEL, 22, 0, 0)); return c;
    }
    private TextView text(String value, int size, int color, boolean bold) {
        TextView t = new TextView(this); t.setText(value); t.setTextSize(size); t.setTextColor(color); if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD); return t;
    }
    private Button primaryButton(String label) {
        Button b = new Button(this); b.setText(label); b.setTextColor(BG); b.setTextSize(13); b.setTypeface(Typeface.DEFAULT, Typeface.BOLD); b.setAllCaps(false); b.setBackground(rounded(TEAL, 15, 0, 0)); return b;
    }
    private Button secondaryButton(String label) {
        Button b = new Button(this); b.setText(label); b.setTextColor(TEXT); b.setTextSize(12); b.setTypeface(Typeface.DEFAULT, Typeface.BOLD); b.setAllCaps(false); b.setBackground(rounded(PANEL_2, 15, 0, 0)); return b;
    }
    private GradientDrawable rounded(int color, int radius, int stroke, int strokeWidth) {
        GradientDrawable d = new GradientDrawable(); d.setColor(color); d.setCornerRadius(dp(radius)); if (strokeWidth > 0) d.setStroke(dp(strokeWidth), stroke); return d;
    }
    private LinearLayout.LayoutParams matchWrap(int bottom, int ignored) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.bottomMargin = bottom; return lp;
    }
    private int dp(int value) { return (int)(value * getResources().getDisplayMetrics().density + 0.5f); }

    @Override public void onBackPressed() {
        if (!"home".equals(currentPage)) showPage("home"); else super.onBackPressed();
    }
    @Override protected void onDestroy() {
        if (generating) nativeStop();
        worker.shutdownNow();
        super.onDestroy();
    }
}
