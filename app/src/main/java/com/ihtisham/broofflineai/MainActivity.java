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
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.content.Context;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.graphics.Typeface;
import android.widget.*;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.OutputStream;
import java.util.Collections;
import java.util.Comparator;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final int PICK_MODEL = 4101;
    private static final int PICK_PROJECT_ZIP = 4102;
    private static final int EXPORT_PROJECT_ZIP = 4103;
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
    private File projectDir;
    private File selectedProjectFile;
    private TextView projectSummary;
    private LinearLayout projectFileList;
    private static final int MAX_ZIP_ENTRIES = 10000;
    private static final long MAX_UNZIPPED_BYTES = 100L * 1024L * 1024L;
    private static final long MAX_SINGLE_FILE_BYTES = 20L * 1024L * 1024L;
    private boolean modelLoaded = false;
    private boolean generating = false;
    private String assistantMode = "chat";
    private TextView progressStatus;
    private ProgressBar generationProgress;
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
    private interface ProgressListener { void onProgress(String stage, int percent); }
    private native String nativeGenerate(String prompt, ProgressListener listener);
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
        projectDir = new File(getFilesDir(), "coding_workspace");
        if (!projectDir.exists()) projectDir.mkdirs();
        buildShell();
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
        else if ("workspace".equals(page)) buildWorkspace();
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
        addPageHeading("Chat with BRO", modelLoaded ? "Offline model ready" : "Set up a model in Settings to begin");
        LinearLayout modeBar = new LinearLayout(this);
        modeBar.setOrientation(LinearLayout.HORIZONTAL);
        modeBar.setPadding(0, 0, 0, dp(10));
        addModeButton(modeBar, "CHAT", "chat");
        addModeButton(modeBar, "CODE", "code");
        addModeButton(modeBar, "STUDY", "study");
        content.addView(modeBar, matchWrap(0, dp(46)));
        LinearLayout progressCard = card();
        progressCard.setPadding(dp(12), dp(10), dp(12), dp(10));
        progressStatus = text(generating ? "Preparing model..." : "Ready", 12, MUTED, false);
        progressCard.addView(progressStatus);
        generationProgress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        generationProgress.setMax(100);
        generationProgress.setProgress(0);
        LinearLayout.LayoutParams progressLp = matchWrap(0, dp(6));
        progressLp.topMargin = dp(7);
        progressCard.addView(generationProgress, progressLp);
        content.addView(progressCard, matchWrap(0, dp(10)));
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

    private void addModeButton(LinearLayout parent, String label, String mode) {
        Button b = secondaryButton(label);
        b.setTextSize(11);
        b.setBackground(rounded(assistantMode.equals(mode) ? TEAL : PANEL_2, 13, assistantMode.equals(mode) ? TEAL : 0, assistantMode.equals(mode) ? 1 : 0));
        b.setTextColor(assistantMode.equals(mode) ? BG : TEXT);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(42), 1);
        lp.rightMargin = dp(5);
        parent.addView(b, lp);
        b.setOnClickListener(v -> { if (generating) return; assistantMode = mode; showPage("chat"); });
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

    private void buildWorkspace() {
        addPageHeading("Coding Workspace", "Offline project ZIP manager · files stay on this phone");
        LinearLayout intro = card(); intro.setPadding(dp(15), dp(14), dp(15), dp(14));
        addLabel(intro, "PROJECT STATUS", TEAL, 11);
        projectSummary = text(projectSummaryText(), 13, TEXT, false);
        intro.addView(projectSummary);
        content.addView(intro, matchWrap(0, dp(12)));

        Button importZip = primaryButton("IMPORT PROJECT ZIP");
        importZip.setOnClickListener(v -> chooseProjectZip());
        content.addView(importZip, matchWrap(0, dp(8)));
        Button exportZip = secondaryButton("EXPORT COMPLETE PROJECT ZIP");
        exportZip.setOnClickListener(v -> exportProjectZip());
        content.addView(exportZip, matchWrap(0, dp(14)));

        LinearLayout selected = card(); selected.setPadding(dp(14), dp(13), dp(14), dp(13));
        addLabel(selected, "SELECTED SOURCE FILE", MUTED, 10);
        TextView selectedName = text(selectedProjectFile == null ? "No file selected" : relativePath(selectedProjectFile), 13, TEXT, true);
        selected.addView(selectedName);
        Button view = secondaryButton("VIEW SELECTED FILE");
        view.setOnClickListener(v -> { if (selectedProjectFile == null || !selectedProjectFile.isFile()) toast("Pehle neeche se file select karein."); else viewProjectFile(selectedProjectFile); });
        selected.addView(view, matchWrap(dp(7), 0));
        Button ask = primaryButton("ASK BRO ABOUT SELECTED FILE");
        ask.setOnClickListener(v -> askAboutSelectedFile());
        selected.addView(ask, matchWrap(0, 0));
        content.addView(selected, matchWrap(0, dp(14)));

        addLabel(content, "PROJECT FILES", MUTED, 11);
        projectFileList = new LinearLayout(this); projectFileList.setOrientation(LinearLayout.VERTICAL);
        content.addView(projectFileList, matchWrap(0, 0));
        refreshProjectFileList();
        TextView note = text("Safety limits: maximum 10,000 ZIP entries, 100 MB total extracted data, and 20 MB per file. ZIP paths are checked to block path traversal. This workspace currently imports, browses, reads, and exports project files; automatic AI code replacement is not enabled yet.", 11, MUTED, false);
        note.setPadding(0, dp(14), 0, dp(8)); content.addView(note);
    }

    private String projectSummaryText() {
        int[] stats = countProjectFiles();
        return stats[0] == 0 ? "No project imported yet. Import a ZIP to begin." : stats[0] + " files · " + stats[1] + " KB extracted\nWorkspace: private app storage";
    }

    private int[] countProjectFiles() {
        int[] result = new int[]{0, 0};
        if (projectDir == null || !projectDir.exists()) return result;
        ArrayList<File> files = new ArrayList<>(); collectFiles(projectDir, files);
        for (File f : files) { result[0]++; result[1] += (int)Math.min(Integer.MAX_VALUE, f.length() / 1024); }
        return result;
    }

    private void collectFiles(File dir, List<File> out) {
        File[] children = dir.listFiles(); if (children == null) return;
        Arrays.sort(children, (a,b) -> a.getName().compareToIgnoreCase(b.getName()));
        for (File f : children) { if (f.isDirectory()) collectFiles(f, out); else if (f.isFile()) out.add(f); }
    }

    private void refreshProjectFileList() {
        if (projectFileList == null) return;
        projectFileList.removeAllViews();
        ArrayList<File> files = new ArrayList<>(); collectFiles(projectDir, files);
        if (files.isEmpty()) { projectFileList.addView(text("Imported project files yahan nazar aayengi.", 13, MUTED, false)); }
        int visibleCount = Math.min(files.size(), 250);
        for (int index = 0; index < visibleCount; index++) {
            File f = files.get(index);
            Button item = secondaryButton((selectedProjectFile != null && selectedProjectFile.equals(f) ? "●  " : "○  ") + relativePath(f) + "  ·  " + Math.max(1, f.length()/1024) + " KB");
            item.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            item.setOnClickListener(v -> { selectedProjectFile = f; refreshProjectFileList(); Toast.makeText(this, "Selected: " + relativePath(f), Toast.LENGTH_SHORT).show(); });
            projectFileList.addView(item, matchWrap(dp(5), 0));
        }
        if (files.size() > visibleCount) projectFileList.addView(text("Showing first 250 of " + files.size() + " files. Search/filter can be added in a later update.", 11, MUTED, false));
        if (projectSummary != null) projectSummary.setText(projectSummaryText());
    }

    private String relativePath(File f) {
        String base = projectDir.getAbsolutePath(); String path = f.getAbsolutePath();
        return path.startsWith(base) ? path.substring(base.length()).replace(File.separatorChar, '/') : f.getName();
    }

    private void chooseProjectZip() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT); intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/zip");
        try { startActivityForResult(intent, PICK_PROJECT_ZIP); }
        catch (Exception e) { intent.setType("*/*"); startActivityForResult(intent, PICK_PROJECT_ZIP); }
    }

    private void importProjectZip(Uri uri) {
        worker.execute(() -> {
            File staging = new File(getFilesDir(), "coding_workspace_import_tmp");
            try {
                deleteRecursively(staging); if (!staging.mkdirs() && !staging.isDirectory()) throw new Exception("Cannot create temporary workspace");
                int entries = 0; long total = 0;
                try (InputStream raw = getContentResolver().openInputStream(uri); ZipInputStream zin = new ZipInputStream(new BufferedInputStream(raw))) {
                    if (raw == null) throw new Exception("Selected ZIP cannot be opened");
                    ZipEntry entry;
                    byte[] buffer = new byte[8192];
                    while ((entry = zin.getNextEntry()) != null) {
                        if (++entries > MAX_ZIP_ENTRIES) throw new Exception("ZIP has more than 10,000 entries");
                        String name = entry.getName().replace('\\', '/');
                        if (name.startsWith("/") || name.matches("^[A-Za-z]:.*")) throw new Exception("Unsafe absolute ZIP path: " + name);
                        File out = new File(staging, name);
                        String canonicalRoot = staging.getCanonicalPath() + File.separator;
                        if (!out.getCanonicalPath().equals(staging.getCanonicalPath()) && !out.getCanonicalPath().startsWith(canonicalRoot)) throw new Exception("Unsafe ZIP path blocked: " + name);
                        if (entry.isDirectory()) { if (!out.exists() && !out.mkdirs()) throw new Exception("Cannot create folder"); }
                        else {
                            File parent = out.getParentFile(); if (parent != null && !parent.exists() && !parent.mkdirs()) throw new Exception("Cannot create folder");
                            long fileBytes = 0;
                            try (FileOutputStream fout = new FileOutputStream(out)) {
                                int n; while ((n = zin.read(buffer)) != -1) {
                                    fileBytes += n; total += n;
                                    if (fileBytes > MAX_SINGLE_FILE_BYTES) throw new Exception("A ZIP file exceeds 20 MB: " + name);
                                    if (total > MAX_UNZIPPED_BYTES) throw new Exception("Extracted project exceeds 100 MB");
                                    fout.write(buffer, 0, n);
                                }
                            }
                        }
                        zin.closeEntry();
                    }
                }
                if (entries == 0) throw new Exception("ZIP is empty or invalid");
                deleteRecursively(projectDir);
                if (!staging.renameTo(projectDir)) { copyDirectory(staging, projectDir); deleteRecursively(staging); }
                selectedProjectFile = null;
                final int importedEntries = entries;
                mainHandler.post(() -> { if ("workspace".equals(currentPage)) { refreshProjectFileList(); } Toast.makeText(this, "Project imported successfully. " + importedEntries + " ZIP entries checked.", Toast.LENGTH_LONG).show(); });
            } catch (Exception e) {
                deleteRecursively(staging);
                String msg = e.getMessage() == null ? "ZIP import failed" : e.getMessage();
                mainHandler.post(() -> Toast.makeText(this, "Import failed: " + msg, Toast.LENGTH_LONG).show());
            }
        });
        Toast.makeText(this, "ZIP import started. Please wait...", Toast.LENGTH_SHORT).show();
    }

    private void exportProjectZip() {
        ArrayList<File> files = new ArrayList<>(); collectFiles(projectDir, files);
        if (files.isEmpty()) { toast("Export se pehle project ZIP import karein."); return; }
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT); intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/zip"); intent.putExtra(Intent.EXTRA_TITLE, "BRO-Edited-Project.zip");
        startActivityForResult(intent, EXPORT_PROJECT_ZIP);
    }

    private void writeProjectZip(Uri destination) {
        worker.execute(() -> {
            try (OutputStream raw = getContentResolver().openOutputStream(destination); ZipOutputStream zout = new ZipOutputStream(new BufferedOutputStream(raw))) {
                if (raw == null) throw new Exception("Cannot create output ZIP");
                ArrayList<File> files = new ArrayList<>(); collectFiles(projectDir, files); byte[] buffer = new byte[8192];
                for (File f : files) {
                    zout.putNextEntry(new ZipEntry(relativePath(f)));
                    try (InputStream in = new BufferedInputStream(new java.io.FileInputStream(f))) { int n; while ((n=in.read(buffer))!=-1) zout.write(buffer,0,n); }
                    zout.closeEntry();
                }
                mainHandler.post(() -> toast("Complete project ZIP export ho gaya."));
            } catch (Exception e) { String m=e.getMessage(); mainHandler.post(() -> toast("Export failed: " + m)); }
        });
    }

    private void viewProjectFile(File file) {
        worker.execute(() -> {
            try {
                if (file.length() > 2L*1024L*1024L) throw new Exception("File 2 MB se bari hai; viewer mein nahi khol sakte.");
                byte[] bytes = new byte[(int)file.length()];
                try (InputStream in = new java.io.FileInputStream(file)) { int off=0,n; while(off<bytes.length && (n=in.read(bytes,off,bytes.length-off))>0) off+=n; }
                String body = new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
                if (body.indexOf('\u0000') >= 0) throw new Exception("Binary file ko text viewer mein nahi khola ja sakta.");
                if (body.length()>18000) body=body.substring(0,18000)+"\n\n[Viewer preview limited to first 18,000 characters.]";
                final String shown=body;
                mainHandler.post(() -> { android.app.AlertDialog.Builder b=new android.app.AlertDialog.Builder(this); b.setTitle(relativePath(file)); TextView tv=text(shown,12,TEXT,false); tv.setTextIsSelectable(true); ScrollView sc=new ScrollView(this); sc.setPadding(dp(12),dp(8),dp(12),dp(8)); sc.addView(tv); b.setView(sc); b.setPositiveButton("CLOSE",null); b.show(); });
            } catch(Exception e) { String m=e.getMessage(); mainHandler.post(() -> toast("Cannot view file: "+m)); }
        });
    }

    private void askAboutSelectedFile() {
        if (selectedProjectFile == null || !selectedProjectFile.isFile()) { toast("Pehle project list se file select karein."); return; }
        if (!modelLoaded) { toast("Pehle Settings se GGUF model load karein."); return; }
        final EditText question = new EditText(this); question.setHint("Is file mein kya samajhna ya check karna hai?"); question.setTextColor(TEXT); question.setHintTextColor(MUTED);
        new android.app.AlertDialog.Builder(this).setTitle("Ask BRO · " + selectedProjectFile.getName()).setView(question)
                .setNegativeButton("CANCEL",null).setPositiveButton("ASK",(d,w)->runFileQuestion(selectedProjectFile,question.getText().toString().trim())).show();
    }

    private void runFileQuestion(File file, String question) {
        if (question.isEmpty()) { toast("Sawal likhein."); return; }
        worker.execute(() -> {
            try {
                if (file.length()>2L*1024L*1024L) throw new Exception("File bohat bari hai; pehle chhoti source file select karein.");
                byte[] bytes = new byte[(int)file.length()];
                try(InputStream in=new java.io.FileInputStream(file)){int off=0,n;while(off<bytes.length&&(n=in.read(bytes,off,bytes.length-off))>0)off+=n;}
                String code=new String(bytes,java.nio.charset.StandardCharsets.UTF_8);
                if(code.indexOf('\u0000')>=0) throw new Exception("Selected file binary hai, text source nahi.");
                if(code.length()>2600) code=code.substring(0,2600)+"\n[File truncated for model context. This is only a preview, not the complete file.]";
                String prompt="You are BRO, an offline coding assistant. Analyze only the provided source excerpt. Do not claim you changed the file. If context is incomplete, say so.\nFILE: "+relativePath(file)+"\nUSER QUESTION: "+question+"\nSOURCE EXCERPT:\n```\n"+code+"\n```";
                String answer=nativeGenerate(prompt, null); mainHandler.post(()->new android.app.AlertDialog.Builder(this).setTitle("BRO · File analysis").setMessage(answer).setPositiveButton("CLOSE",null).show());
            } catch(Exception e){String m=e.getMessage();mainHandler.post(()->toast("Analysis failed: "+m));}
        });
        toast("BRO selected file ka relevant excerpt analyze kar raha hai...");
    }

    private void deleteRecursively(File f) { if(f==null||!f.exists())return; if(f.isDirectory()){File[] c=f.listFiles();if(c!=null)for(File x:c)deleteRecursively(x);} f.delete(); }
    private void copyDirectory(File from, File to) throws Exception { if(from.isDirectory()){if(!to.exists()&&!to.mkdirs())throw new Exception("Cannot create workspace folder");File[] c=from.listFiles();if(c!=null)for(File x:c)copyDirectory(x,new File(to,x.getName()));}else{File parent=to.getParentFile();if(parent!=null&&!parent.exists())parent.mkdirs();try(InputStream in=new java.io.FileInputStream(from);OutputStream out=new FileOutputStream(to)){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1)out.write(b,0,n);}} }
    private void toast(String message) { Toast.makeText(this,message,Toast.LENGTH_LONG).show(); }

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
        addNavItem("▦", "Workspace", "workspace");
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
        if (!user && body != null && body.contains("```")) {
            Pattern pattern = Pattern.compile("```([^\\n`]*)\\n([\\s\\S]*?)```", Pattern.MULTILINE);
            Matcher matcher = pattern.matcher(body);
            int cursor = 0;
            while (matcher.find()) {
                String before = body.substring(cursor, matcher.start()).trim();
                if (!before.isEmpty()) addPlainMessagePart(wrap, before);
                String code = matcher.group(2).trim();
                addCodeCard(wrap, matcher.group(1).trim(), code);
                cursor = matcher.end();
            }
            String after = body.substring(cursor).trim();
            if (!after.isEmpty()) addPlainMessagePart(wrap, after);
            if (cursor == 0) addPlainMessagePart(wrap, body);
        } else {
            addPlainMessagePart(wrap, body);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(12);
        chatMessages.addView(wrap, lp);
    }

    private void addPlainMessagePart(LinearLayout parent, String value) {
        TextView bubble = text(value, 14, TEXT, false);
        bubble.setPadding(dp(13), dp(11), dp(13), dp(11));
        bubble.setBackground(rounded(PANEL_2, 17, 0, 0));
        bubble.setTextIsSelectable(true);
        parent.addView(bubble, new LinearLayout.LayoutParams(-2, -2));
    }

    private void addCodeCard(LinearLayout parent, String language, String code) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(10), dp(8), dp(10), dp(8));
        card.setBackground(rounded(0xFF101827, 13, TEAL, 1));
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView lang = text(language.isEmpty() ? "CODE" : language.toUpperCase(), 10, TEAL, true);
        top.addView(lang, new LinearLayout.LayoutParams(0, -2, 1));
        Button copy = secondaryButton("COPY CODE");
        copy.setTextSize(10);
        copy.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager)getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("BRO code", code));
            toast("Sirf code copy ho gaya.");
        });
        top.addView(copy, new LinearLayout.LayoutParams(-2, dp(36)));
        card.addView(top);
        TextView codeView = text(code, 12, 0xFFE5EDF8, false);
        codeView.setTypeface(Typeface.MONOSPACE);
        codeView.setTextIsSelectable(true);
        codeView.setPadding(dp(5), dp(9), dp(5), dp(7));
        card.addView(codeView);
        LinearLayout.LayoutParams lp = matchWrap(0, dp(8));
        parent.addView(card, lp);
    }

    private void sendPrompt() {
        if (promptInput == null || generating) return;
        String userText = promptInput.getText().toString().trim();
        if (userText.isEmpty()) return;
        if (!modelLoaded) {
            Toast.makeText(this, "Pehle Settings mein GGUF model import aur load karein.", Toast.LENGTH_LONG).show();
            return;
        }
        final String mode = assistantMode;
        String instruction;
        if ("code".equals(mode)) {
            instruction = "You are BRO CODE, a careful offline programming assistant. Solve the user's coding request. Give the complete requested code, not only 2-3 lines. Never use ellipses or say 'rest unchanged'. Put every code block inside triple-backtick fences with a language label. If the answer is too large for one response, clearly state which part is complete and ask to continue; never pretend an incomplete file is complete. Explain exact file placement briefly.";
        } else if ("study".equals(mode)) {
            instruction = "You are BRO STUDY, a patient offline tutor. Teach step by step in simple language, explain why, give a small example and a short recap. Ask a check question when useful.";
        } else {
            instruction = "You are BRO CHAT, a helpful offline assistant. Answer naturally, clearly and accurately. Keep answers concise unless detail is requested.";
        }
        final String fullPrompt = instruction + "\nUSER REQUEST: " + userText;
        promptInput.setText("");
        messages.add("YOU\n[" + mode.toUpperCase() + "] " + userText);
        addMessageBubble("YOU · " + mode.toUpperCase(), userText, true);
        messages.add("BRO\nWorking...");
        addMessageBubble("BRO", "Preparing " + mode + " assistant...", false);
        generating = true;
        if (progressStatus != null) progressStatus.setText("Preparing request · 0%");
        if (generationProgress != null) generationProgress.setProgress(0);
        updateSendState();
        if (stopButton != null) { stopButton.setEnabled(true); stopButton.setAlpha(1f); }
        if (chatScroll != null) chatScroll.post(() -> chatScroll.fullScroll(View.FOCUS_DOWN));
        ((InputMethodManager)getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(promptInput.getWindowToken(), 0);
        worker.execute(() -> {
            String answer;
            try {
                answer = nativeGenerate(fullPrompt, (stage, percent) -> mainHandler.post(() -> {
                    String visibleStage = stage;
                    if (stage.startsWith("Writing response")) {
                        if ("code".equals(mode)) visibleStage = stage.replace("Writing response", "Writing code");
                        else if ("study".equals(mode)) visibleStage = stage.replace("Writing response", "Preparing lesson");
                        else visibleStage = stage.replace("Writing response", "Generating conversation");
                    }
                    if (progressStatus != null) progressStatus.setText(visibleStage + " · " + percent + "%");
                    if (generationProgress != null) generationProgress.setProgress(percent);
                }));
            } catch (Throwable e) { answer = "Generation error: " + e.getMessage(); }
            final String result = answer == null || answer.trim().isEmpty() ? "No response generated." : answer.trim();
            mainHandler.post(() -> {
                generating = false;
                if (!messages.isEmpty() && messages.get(messages.size() - 1).startsWith("BRO\n")) messages.remove(messages.size() - 1);
                messages.add("BRO\n" + result);
                if ("chat".equals(currentPage)) {
                    chatMessages.removeAllViews();
                    for (String item : messages) {
                        int split = item.indexOf("\n");
                        if (split > 0) addMessageBubble(item.substring(0, split), item.substring(split + 1), item.startsWith("YOU\n"));
                    }
                    chatScroll.post(() -> chatScroll.fullScroll(View.FOCUS_DOWN));
                }
                if (progressStatus != null) progressStatus.setText("Response complete · 100%");
                if (generationProgress != null) generationProgress.setProgress(100);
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

    private void chooseModel() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        startActivityForResult(intent, PICK_MODEL);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (requestCode == PICK_PROJECT_ZIP) { importProjectZip(uri); return; }
        if (requestCode == EXPORT_PROJECT_ZIP) { writeProjectZip(uri); return; }
        if (requestCode != PICK_MODEL) return;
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
            int threads = Math.max(2, Math.min(4, Runtime.getRuntime().availableProcessors() - 1));
            boolean ok = nativeInit(modelFile.getAbsolutePath(), 2048, threads);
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
