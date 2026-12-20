package com.lawh.board;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.pdf.PdfRenderer;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.ToneGenerator;
import android.os.ParcelFileDescriptor;
import android.view.View;
import android.widget.EditText;
import android.media.MediaRecorder;
import android.os.Build;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.Toast;

public class MainActivity extends Activity implements LawhView.OnCommand {

    private LawhView board;
    private String currentFile = null;
    private MediaRecorder recorder;
    private MediaPlayer player;
    private String recPath;
    private boolean recIsNote;
    private float noteX, noteY;
    private static final int REQ_MIC = 11;
    private static final int REQ_PDF = 12;
    private static final int REQ_IMG = 13;
    private static final int REQ_VIDIMP = 15;
    private static final int REQ_NOTIF = 18;
    private static final int REQ_PKG = 19;
    private static final int REQ_SCRCAP = 17;
    private boolean screenRec = false;
    private android.speech.tts.TextToSpeech tts = null;
    private boolean ttsReady = false, ttsArabic = false, ttsWarned = false;
    private int pendingCheer = -1;
    private String screenRecPath = null;
    private android.content.BroadcastReceiver recRx = null;

    // ---------- الحفظ التلقائي ----------
    private final android.os.Handler autoH = new android.os.Handler();
    private boolean discard = false;       // لما المستخدم يقفل عن قصد من غير حفظ
    private boolean draftPending = false;  // سؤال استرجاع المسودة ظاهر
    private volatile int lastAutoRev = -1;   // رقم تعديل آخر لقطة اتكتبت في المسودة فعلًا (مش الرقم الحالي) (#N1)
    private volatile long lastAutoHash = 0;
    private volatile long savedHash = 0;     // بصمة آخر حالة محفوظة صراحةً (FNV-1a — #15)
    private volatile int savedRev = -1;      // رقم تعديل آخر حالة محفوظة — isDirty يقارن بيه من غير بناء JSON (#7)
    private volatile boolean autoBusy = false;   // كتابة مسودة واحدة في كل وقت (#N2)
    private boolean notifAskedSession = false;   // سألنا إذن الإشعارات في الجلسة دي؟ — مش للأبد (#11)
    private final Object draftLock = new Object();
    private static final long AUTO_MS = 10000;
    private android.app.AlertDialog lessonsDlg = null;
    // جيل المستند: بيزيد كل ما الدرس المفتوح يتغير، عشان نتائج الحفظ/الاستيراد المتأخرة
    // ما تختمش درسًا تاني كمحفوظ ولا تدهس تعديلاته (سباقات الحفظ في تقرير المراجعة)
    private volatile int docGen = 0;
    private volatile boolean importBusy = false;
    private android.app.AlertDialog importDlg = null;

    private boolean beginImport(String what) {
        if (importBusy) { toast(Strings.tr("فيه استيراد شغال — استنى لما يخلص")); return false; }
        importBusy = true;
        try {
            if (board != null) board.setEnabled(false);   // قفل تحرير أثناء الاستيراد الطويل
            importDlg = new AlertDialog.Builder(this)
                    .setTitle(Strings.tr(what))
                    .setMessage(Strings.english ? "Please wait…" : "استنى شوية…")
                    .setCancelable(false).show();
        } catch (Throwable t) { }
        return true;
    }

    private void endImport() {
        importBusy = false;
        try { if (board != null) board.setEnabled(true); } catch (Throwable t) { }
        try { if (importDlg != null) importDlg.dismiss(); } catch (Throwable t) { }
        importDlg = null;
    }

    private long freeBytes() {
        try { return getFilesDir().getUsableSpace(); } catch (Throwable t) { return -1; }
    }

    private final Runnable autoTick = new Runnable() {
        public void run() {
            try { autosaveNow(false); } catch (Throwable t) { }
            autoH.postDelayed(this, AUTO_MS);
        }
    };

    // بصمة FNV-1a‏ 64-bit بدل hashCode ^ length الهشة (#15)
    private static long hashOf(String j) {
        long h = 0xcbf29ce484222325L;
        for (int i = 0; i < j.length(); i++) { h ^= j.charAt(i); h *= 0x100000001b3L; }
        h ^= (long) j.length();
        return h;
    }

    private java.io.File draftFile() { return new java.io.File(getFilesDir(), "draft.json"); }

    private void deleteDraft() {
        synchronized (draftLock) {
            try { draftFile().delete(); } catch (Throwable t) { }
        }
    }

    private boolean writeDraft(String json, String cf) {
        synchronized (draftLock) {
            try {
                java.io.File f = draftFile();
                java.io.File tmp = new java.io.File(f.getPath() + ".tmp");
                java.io.FileOutputStream out = new java.io.FileOutputStream(tmp);
                try {
                    out.write(json.getBytes("UTF-8"));
                    out.flush();
                } finally {
                    out.close();
                }
                if (!tmp.renameTo(f)) { f.delete(); if (!tmp.renameTo(f)) return false; }
                getSharedPreferences("lawh", 0).edit().putString("draftName", cf).apply();
                return true;
            } catch (Throwable t) {
                return false;
            }
        }
    }

    private void markSaved() {
        // اللقطة بتتاخد على الـUI، وبناء الـJSON وحساب البصمة في الخلفية (#H2)
        try {
            if (board == null) return;
            final LawhView.Snapshot snap = board.snapshot();
            final int gen = docGen;
            new Thread(new Runnable() {
                public void run() {
                    String j = board.toJson(snap);
                    final long h = (j == null) ? 0 : hashOf(j);
                    runOnUiThread(new Runnable() {
                        public void run() { if (gen == docGen) markSavedHash(h, snap.rev); }
                    });
                }
            }).start();
        } catch (Throwable t) { }
    }

    private void markSavedHash(long h, int rev) {
        savedHash = h;
        savedRev = rev;
        lastAutoRev = rev;
    }

    private void markSaved(String json, int rev) {
        markSavedHash((json == null) ? 0 : hashOf(json), rev);
    }

    private boolean isDirty() {
        try {
            if (board == null || !board.hasContent()) return false;
            // مقارنة أرقام تعديل — من غير بناء JSON على الـUI (#7/H2)؛ وأي تعديل فاته bump بيتلقط في onPause بالحفظ المتزامن القسري
            return board.getContentRev() != savedRev;
        } catch (Throwable t) { return false; }
    }

    private void autosaveNow(boolean sync) {
        if (board == null || discard || draftPending) return;
        if (!board.hasContent()) { deleteDraft(); return; }
        if (autoBusy && !sync) return;   // كتابة مسودة شغالة — الدورة الجاية هتلقط أحدث حالة (#N2)
        final boolean wasBusy = autoBusy;
        final LawhView.Snapshot snap = board.snapshot();   // اللقطة على الـUI، وبناء الـJSON والكتابة في الخلفية (#H2)
        final int snapRev = snap.rev;
        if (!sync && snapRev == lastAutoRev) return;
        lastAutoRev = snapRev;   // رقم اللقطة دي بالذات (#N1): أي تعديل بعدها بيخليه مختلف فيرجع يحفظ الدورة الجاية
        final long savedAt = savedHash;
        final long lastAutoAt = lastAutoHash;
        final int gen = docGen;
        final String cf = (currentFile == null) ? "" : currentFile;
        final String stamp = android.text.format.DateFormat.format("HH:mm", System.currentTimeMillis()).toString();
        Runnable w = new Runnable() {
            public void run() {
                boolean ok = false;
                try {
                    String j = board.toJson(snap);
                    if (j != null && gen == docGen) {
                        long h = hashOf(j);
                        if (h == savedAt) {
                            // مفيش جديد عن المحفوظ — نمسح المسودة بس لو مفيش تعديل أحدث من اللقطة
                            if (board == null || board.getContentRev() == snapRev) deleteDraft();
                            ok = true;
                        } else if (h == lastAutoAt && draftFile().exists()) {
                            ok = true;
                        } else {
                            ok = writeDraft(j, cf);
                            if (ok && gen == docGen) lastAutoHash = h;
                        }
                    } else if (j != null) {
                        ok = true;   // الدرس اتغير أثناء الكتابة — اللقطة القديمة ما تدهسش مسودة الدرس الجديد
                    }
                } catch (Throwable th) { ok = false; }
                final boolean okf = ok;
                if (sync) {
                    // onPause عن قصد متزامن: نضمن كتابة المسودة قبل ما العملية تقف — والكتابة نفسها متسلسلة بـdraftLock
                    if (!wasBusy) autoBusy = false;
                    if (!okf) lastAutoRev = -1;
                    if (board != null) board.setSaveState(okf ? "اتحفظ تلقائيًا " + stamp : "تعذّر الحفظ التلقائي", okf);
                } else {
                    runOnUiThread(new Runnable() {
                        public void run() {
                            autoBusy = false;
                            if (!okf) lastAutoRev = -1;   // نجرب تاني الدورة الجاية
                            if (board != null) board.setSaveState(okf ? "اتحفظ تلقائيًا " + stamp : "تعذّر الحفظ التلقائي", okf);
                        }
                    });
                }
            }
        };
        autoBusy = true;
        if (sync) w.run(); else new Thread(w).start();
    }

    private static String readText(java.io.File f) {
        try {
            if (f == null || !f.isFile() || f.length() > Limits.MAX_LESSON_JSON) return null;
            java.io.FileInputStream in = new java.io.FileInputStream(f);
            try {
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                return new String(bo.toByteArray(), "UTF-8");
            } finally {
                in.close();
            }
        } catch (Throwable t) {
            return null;
        }
    }

    private void checkDraft() {
        final java.io.File f = draftFile();
        if (!f.exists() || f.length() < 20) return;
        draftPending = true;
        board.post(new Runnable() {
            public void run() {
                String when = android.text.format.DateFormat.format("yyyy-MM-dd HH:mm", f.lastModified()).toString();
                new AlertDialog.Builder(MainActivity.this)
                        .setTitle(Strings.tr("لقيت درس غير محفوظ"))
                        .setMessage((Strings.english ? "Last autosave: " : "آخر حفظ تلقائي: ") + when + (Strings.english ? "\nRestore it?" : "\nتسترجعه؟"))
                        .setCancelable(false)
                        .setPositiveButton(Strings.tr("استرجع"), new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int w) {
                                String txt = readText(f);
                                if (txt != null && board.fromJson(txt)) {
                                    docGen++;
                                    String cf = getSharedPreferences("lawh", 0).getString("draftName", "");
                                    currentFile = (cf.length() > 0 && new java.io.File(LawhView.dir(MainActivity.this), cf).exists()) ? cf : null;
                                    savedHash = 0;
                                    savedRev = -1;
                                    lastAutoRev = -1;
                                    lastAutoHash = 0;
                                    toast(Strings.tr("اتسترجع الدرس"));
                                } else {
                                    toast(Strings.tr("المسودة تالفة"));
                                    f.delete();
                                }
                                draftPending = false;
                            }
                        })
                        .setNegativeButton(Strings.tr("تجاهل"), new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int w) {
                                f.delete();
                                draftPending = false;
                            }
                        })
                        .show();
            }
        });
    }

    private void confirmDiscard(final Runnable go) {
        if (!isDirty()) { go.run(); return; }
        new AlertDialog.Builder(this)
                .setTitle(Strings.tr("فيه تعديلات غير محفوظة"))
                .setMessage(Strings.tr("لو كمّلت هتضيع. تحفظ الأول؟"))
                .setPositiveButton(Strings.tr("احفظ وكمّل"), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { doSave(false, go); }
                })
                .setNeutralButton(Strings.tr("كمّل من غير حفظ"), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { go.run(); }
                })
                .setNegativeButton(Strings.tr("رجوع"), null)
                .show();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("currentFile", currentFile);
    }

    @Override
    protected void onResume() {
        super.onResume();
        autoH.removeCallbacks(autoTick);
        autoH.postDelayed(autoTick, AUTO_MS);
        screenRec = RecService.running;
        if (board != null) board.setRecording(screenRec);
        deliverRecResult();
    }

    @Override
    protected void onPause() {
        autoH.removeCallbacks(autoTick);
        try { if (!discard) autosaveNow(true); } catch (Throwable t) { }
        super.onPause();
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Strings.english = "en".equals(getSharedPreferences("lawh", 0).getString("lang", "ar"));
        try { appFilesRoot = getFilesDir().getCanonicalPath() + java.io.File.separator; } catch (Exception e) { appFilesRoot = null; }
        // تحميل نص القرآن في الخلفية عشان أول فتح لـ«آية» ما يجمّدش الشاشة
        QuranData.loadAsync(getApplicationContext());   // تحميل خلفي صريح — الـUI ما بيستناش (#H3)
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING);
        board = new LawhView(this);
        board.setCommandListener(this);
        FrameLayout root = new FrameLayout(this);
        root.addView(board, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(root);
        // targetSdk 35+ بيفرض edge-to-edge: نحجز مساحة أشرطة النظام بـWindowInsets
        try {
            if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
            root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
                public android.view.WindowInsets onApplyWindowInsets(View v, android.view.WindowInsets in) {
                    int l, t, r, bo;
                    if (Build.VERSION.SDK_INT >= 30) {
                        android.graphics.Insets bars = in.getInsets(
                                android.view.WindowInsets.Type.systemBars()
                                        | android.view.WindowInsets.Type.displayCutout());
                        l = bars.left; t = bars.top; r = bars.right; bo = bars.bottom;
                    } else {
                        l = in.getSystemWindowInsetLeft(); t = in.getSystemWindowInsetTop();
                        r = in.getSystemWindowInsetRight(); bo = in.getSystemWindowInsetBottom();
                    }
                    v.setPadding(l, t, r, bo);
                    return android.view.WindowInsets.CONSUMED;
                }
            });
            root.requestApplyInsets();
        } catch (Throwable t) { }
        // predictive back على أندرويد 13+
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                        android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                        new android.window.OnBackInvokedCallback() {
                            public void onBackInvoked() { confirmExit(); }
                        });
            }
        } catch (Throwable t) { }
        // استرجاع الدرس المفتوح بعد إعادة إنشاء الشاشة (تدوير/خط/لغة) لو مفيش مسودة
        if (b != null) {
            String cf = b.getString("currentFile");
            if (cf != null && !draftFile().exists()) {
                final String cff = cf;
                board.post(new Runnable() {
                    public void run() {
                        if (board.openFrom(cff)) { currentFile = cff; docGen++; markSaved(); }
                    }
                });
            }
        }
        initTts();
        registerRecRx();
        checkInterruptedRec();
        checkDraft();
    }

    // استرداد تسجيل اتقطع بموت العملية (#H5): الخدمة بتحفظ مسار الملف أول ما تبدأ التسجيل الفعلي،
    // فلو لقيناه لسه هنا عند الإقلاع يبقى التسجيل اتقطع — نعرض اللي اتسجل أو نمسح الناقص وننبّه
    private void checkInterruptedRec() {
        try {
            android.content.SharedPreferences sp = getSharedPreferences(RecService.PREFS, 0);
            String pth = sp.getString(RecService.KEY_PATH, null);
            if (pth == null || pth.length() == 0) return;
            sp.edit().clear().apply();
            final java.io.File f = new java.io.File(pth);
            if (f.exists() && f.length() > 0) {
                screenRec = false;
                board.post(new Runnable() {
                    public void run() { showSavedVideo(f); }
                });
            } else {
                try { f.delete(); } catch (Throwable t) { }
                toast(Strings.tr("التسجيل اللي كان شغال اتقطع — الملف الناقص اتمسح"));
            }
        } catch (Throwable t) { }
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onBackPressed() {
        confirmExit();
    }

    @Override
    public void onExit() { confirmExit(); }

    @Override
    public void onPaper(final LawhView v) {
        final String[] items = Strings.trAll(new String[]{"مربعات", "مسطر", "فاضي", "نقط"});
        new AlertDialog.Builder(this)
                .setTitle(Strings.tr("نوع الورقة"))
                .setItems(items, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int i) { v.setPaper(i); }
                })
                .show();
    }

    private void confirmExit() {
        if (!isDirty()) {
            discard = true;
            deleteDraft();
            finish();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(Strings.tr("تقفل لوح؟"))
                .setMessage(Strings.tr("فيه تعديلات لسه ما اتحفظتش في درس."))
                .setPositiveButton(Strings.tr("احفظ واقفل"), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { doSave(true); }
                })
                .setNeutralButton(Strings.tr("اقفل من غير حفظ"), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        discard = true;
                        deleteDraft();
                        finish();
                    }
                })
                .setNegativeButton(Strings.tr("رجوع"), null)
                .show();
    }

    // ---------- أوامر ----------
    @Override
    public void onTimerEnd() {
        try {
            android.media.ToneGenerator tg = new android.media.ToneGenerator(AudioManager.STREAM_ALARM, 90);
            tg.startTone(android.media.ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 900);
            final android.media.ToneGenerator tg2 = tg;
            new android.os.Handler().postDelayed(new Runnable() {
                public void run() { try { tg2.release(); } catch (Exception e) { } }
            }, 1500);
        } catch (Exception e) { }
        if (isFinishing()) return;
        new AlertDialog.Builder(this)
                .setTitle(Strings.tr("خلص الوقت"))
                .setMessage(Strings.tr("المؤقت وصل للصفر."))
                .setPositiveButton(Strings.tr("تمام"), null)
                .show();
    }

    @Override
    public void onSave(LawhView v) { doSave(false); }

    private void doSave(final boolean thenExit) { doSave(thenExit, null); }

    private void afterSave(String fileName, String snapJson, int snapRev) {
        if (board == null || board.getContentRev() == snapRev) deleteDraft();
        markSaved(snapJson, snapRev);   // بصمة ورقم تعديل اللقطة المحفوظة فعلًا — مش الحالة الحالية (#N1)
        lastAutoHash = 0;
        String label = fileName.endsWith(".lawh") ? fileName.substring(0, fileName.length() - 5) : fileName;
        board.setSaveState("اتحفظ: " + label, true);
    }

    private void finishSave(boolean thenExit, Runnable after) {
        if (thenExit) { discard = true; finish(); }
        else if (after != null) after.run();
    }

    private void doSave(final boolean thenExit, final Runnable after) {
        if (currentFile != null) {
            saveNew(currentFile, thenExit, after);
            return;
        }
        final EditText in = new EditText(this);
        in.setInputType(InputType.TYPE_CLASS_TEXT);
        in.setText("درس-" + android.text.format.DateFormat.format("yyyy-MM-dd", System.currentTimeMillis()));
        new AlertDialog.Builder(this)
                .setTitle(Strings.tr("اسم الدرس"))
                .setView(in)
                .setPositiveButton(Strings.tr("حفظ"), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        final String name = LawhView.lessonFileName(in.getText().toString().trim());
                        if (new java.io.File(LawhView.dir(MainActivity.this), name).exists()) {
                            new AlertDialog.Builder(MainActivity.this)
                                    .setTitle(Strings.tr("فيه درس بنفس الاسم"))
                                    .setMessage(Strings.tr("تكتب فوقه؟"))
                                    .setPositiveButton(Strings.tr("اكتب فوقه"), new DialogInterface.OnClickListener() {
                                        public void onClick(DialogInterface d2, int w2) { saveNew(name, thenExit, after); }
                                    })
                                    .setNegativeButton(Strings.tr("رجوع"), null)
                                    .show();
                        } else {
                            saveNew(name, thenExit, after);
                        }
                    }
                })
                .setNegativeButton(Strings.tr("إلغاء"), null)
                .show();
    }

    private void saveNew(String name, boolean thenExit, Runnable after) {
        final boolean ex = thenExit;
        final Runnable af = after;
        final int gen = docGen;
        board.saveToAsync(name, new LawhView.SaveDone() {
            public void done(boolean ok, String fn, String json, int rev) {
                if (ok) {
                    toast(Strings.tr("اتحفظ:") + " " + fn);
                    if (gen != docGen) return;   // الدرس اتغير أثناء الحفظ — ما نختمش الدرس الجديد
                    currentFile = fn;
                    afterSave(fn, json, rev);
                    finishSave(ex, af);
                } else {
                    toast(Strings.tr("مش عارف أحفظ"));
                }
            }
        });
    }

    @Override
    public void onOpen(LawhView v) { openDialog(); }

    @Override
    public void onLessons(LawhView v) { openLessons(); }

    private void openLessons() {
        final String[] files = LawhView.listLessons(this);
        android.widget.LinearLayout box = new android.widget.LinearLayout(this);
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        int pad = (int) (14 * getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad, pad, pad);

        android.widget.TextView hint = new android.widget.TextView(this);
        hint.setText(files.length == 0 ? "مفيش دروس محفوظة لسه — احفظ الدرس من زرار الحفظ فوق." : "دوس على اسم الدرس تفتحه. الحذف والتسمية جنبه.");
        hint.setTextSize(13);
        box.addView(hint);

        android.widget.ScrollView sc = new android.widget.ScrollView(this);
        android.widget.LinearLayout list = new android.widget.LinearLayout(this);
        list.setOrientation(android.widget.LinearLayout.VERTICAL);

        for (int i = 0; i < files.length; i++) {
            final String name = files[i];
            android.widget.LinearLayout row = new android.widget.LinearLayout(this);
            row.setOrientation(android.widget.LinearLayout.HORIZONTAL);
            row.setPadding(0, pad / 2, 0, pad / 2);

            android.widget.Button open = new android.widget.Button(this);
            String label = name.endsWith(".lawh") ? name.substring(0, name.length() - 5) : name;
            open.setText(label);
            open.setSingleLine(true);
            open.setOnClickListener(new View.OnClickListener() {
                public void onClick(View vw) {
                    confirmDiscard(new Runnable() {
                        public void run() {
                            if (board.openFrom(name)) {
                                docGen++;
                                currentFile = name;
                                deleteDraft();
                                markSaved();
                                board.setSaveState("اتفتح: " + name, true);
                                toast(Strings.tr("اتفتح:") + " " + name);
                                if (lessonsDlg != null) lessonsDlg.dismiss();
                            } else toast(Strings.tr("الملف مش سليم"));
                        }
                    });
                }
            });
            row.addView(open, new android.widget.LinearLayout.LayoutParams(0, -2, 1f));

            android.widget.Button del = new android.widget.Button(this);
            del.setText(Strings.tr("حذف"));
            del.setOnClickListener(new View.OnClickListener() {
                public void onClick(View vw) {
                    boolean isOpen = name.equals(currentFile);
                    new AlertDialog.Builder(MainActivity.this)
                            .setTitle(Strings.tr("احذف") + " «" + name + "»؟")
                            .setMessage(isOpen ? Strings.tr("الدرس ده مفتوح دلوقتي — حذفه هيمسح النسخة المحفوظة ويفضل اللي على الشاشة من غير حفظ. تكمل؟") : null)
                            .setPositiveButton(Strings.tr("احذف"), new DialogInterface.OnClickListener() {
                                public void onClick(DialogInterface d, int w) {
                                    if (deleteLesson(name)) toast(Strings.tr("اتحذف")); else toast(Strings.tr("مش عارف أحذف الملف"));
                                    if (lessonsDlg != null) lessonsDlg.dismiss();
                                    openLessons();
                                }
                            })
                            .setNegativeButton(Strings.tr("رجوع"), null).show();
                }
            });
            row.addView(del, new android.widget.LinearLayout.LayoutParams(-2, -2));

            android.widget.Button ren = new android.widget.Button(this);
            ren.setText(Strings.tr("تسمية"));
            ren.setOnClickListener(new View.OnClickListener() {
                public void onClick(View vw) {
                    final EditText in = new EditText(MainActivity.this);
                    in.setInputType(InputType.TYPE_CLASS_TEXT);
                    in.setText(name.endsWith(".lawh") ? name.substring(0, name.length() - 5) : name);
                    new AlertDialog.Builder(MainActivity.this)
                            .setTitle(Strings.tr("اسم جديد"))
                            .setView(in)
                            .setPositiveButton(Strings.tr("تم"), new DialogInterface.OnClickListener() {
                                public void onClick(DialogInterface d, int w) {
                                    String raw = in.getText().toString().trim();
                                    if (raw.length() == 0) return;
                                    String nn = LawhView.lessonFileName(raw);
                                    java.io.File from = new java.io.File(LawhView.dir(MainActivity.this), name);
                                    java.io.File to = new java.io.File(LawhView.dir(MainActivity.this), nn);
                                    if (to.exists() && !to.equals(from)) { toast(Strings.tr("فيه درس بنفس الاسم")); return; }
                                    if (from.renameTo(to)) {
                                        toast(Strings.tr("اتسمّى:") + " " + nn);
                                        if (name.equals(currentFile)) currentFile = nn;
                                    } else toast(Strings.tr("مش عارف أسمّيه"));
                                    if (lessonsDlg != null) lessonsDlg.dismiss();
                                    openLessons();
                                }
                            })
                            .setNegativeButton(Strings.tr("إلغاء"), null).show();
                }
            });
            row.addView(ren, new android.widget.LinearLayout.LayoutParams(-2, -2));
            list.addView(row);
        }
        sc.addView(list);
        int maxListH = (int) (280 * getResources().getDisplayMetrics().density);
        box.addView(sc, new android.widget.LinearLayout.LayoutParams(-1, Math.min(maxListH, Math.max(160, files.length * (int) (56 * getResources().getDisplayMetrics().density)))));

        lessonsDlg = new AlertDialog.Builder(this)
                .setTitle(Strings.tr("دروسي"))
                .setView(box)
                .setPositiveButton(Strings.tr("إغلاق"), null)
                .setNeutralButton(Strings.tr("استيراد حزمة"), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { pickPackage(); }
                })
                .show();
    }

    // حذف درس + تنضيف صور/صفحات PDF اللي مابقاش حد بيستخدمها
    private boolean deleteLesson(String name) {
        java.io.File f = new java.io.File(LawhView.dir(this), name);
        String json = readText(f);
        if (!f.delete()) return false;
        if (name.equals(currentFile)) {
            // الدرس المفتوح اتحذف: اللي على الشاشة بقى النسخة الوحيدة — نعلّمه غير محفوظ
            // عشان الحفظ التلقائي يكتب مسودة والخروج يسأل، بدل فقد صامت
            currentFile = null;
            docGen++;
            savedHash = 0; savedRev = -1; lastAutoRev = -1; lastAutoHash = 0;
            if (board != null) board.setSaveState("لم يُحفظ بعد", false);
        }
        if (json != null) cleanupAssets(json);
        return true;
    }

    private static void collectAssets(String json, java.util.HashSet<String> out) {
        try {
            org.json.JSONArray ps = new org.json.JSONObject(json).getJSONArray("pages");
            for (int i = 0; i < ps.length(); i++) {
                org.json.JSONObject po = ps.getJSONObject(i);
                String bg = po.optString("bg", "");
                if (bg.length() > 0) out.add(bg);
                org.json.JSONArray ims = po.optJSONArray("im");
                if (ims != null) for (int k = 0; k < ims.length(); k++) {
                    String p = ims.getJSONObject(k).optString("p", "");
                    if (p.length() > 0) out.add(p);
                }
                org.json.JSONArray ns = po.optJSONArray("n");   // ملاحظات صوتية كمان بتتنضف (#10)
                if (ns != null) for (int k = 0; k < ns.length(); k++) {
                    String p = ns.getJSONObject(k).optString("p", "");
                    if (p.length() > 0) out.add(p);
                }
            }
        } catch (Throwable t) { }
    }

    private void cleanupAssets(final String json) {
        final LawhView.Snapshot snap = (board == null) ? null : board.snapshot();   // لقطة على الـUI، والـJSON بيتبني في الخلفية (#H2)
        new Thread(new Runnable() {
            public void run() { cleanupAssetsBg(json, snap); }
        }).start();
    }

    private void cleanupAssetsBg(String json, LawhView.Snapshot curSnap) {
        try {
            java.util.HashSet<String> mine = new java.util.HashSet<String>();
            collectAssets(json, mine);
            if (mine.isEmpty()) return;
            java.util.HashSet<String> others = new java.util.HashSet<String>();
            String[] ls = LawhView.listLessons(this);
            for (int i = 0; i < ls.length; i++) {
                String j = readText(new java.io.File(LawhView.dir(this), ls[i]));
                if (j != null) collectAssets(j, others);
            }
            if (curSnap != null) {
                String cj = board.toJson(curSnap);
                if (cj != null) collectAssets(cj, others);
            }
            if (draftFile().exists()) {
                String dj = readText(draftFile());
                if (dj != null) collectAssets(dj, others);
            }
            String bgDir = new java.io.File(getFilesDir(), "bg").getAbsolutePath() + java.io.File.separator;
            String recDir = new java.io.File(getFilesDir(), "rec").getAbsolutePath() + java.io.File.separator;
            for (String p : mine) {
                if (!others.contains(p) && (p.startsWith(bgDir) || p.startsWith(recDir))) new java.io.File(p).delete();
            }
        } catch (Throwable t) { }
    }

    @Override
    public void onCalc(LawhView v) { openCalculator(v); }

    private void openCalculator(final LawhView board0) {
        final android.widget.LinearLayout box = new android.widget.LinearLayout(this);
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        float dens = getResources().getDisplayMetrics().density;
        int pad = (int) (10 * dens);
        box.setPadding(pad, pad, pad, pad);
        // ارتفاع الزر محسوب من ارتفاع الشاشة الفعلي: الحاسبة كلها (٦ صفوف)
        // لازم تبان جوه الشاشة في الأفقي قبل العمودي — الأزرار الافتراضية
        // كانت أطول من الشاشة فباقي الأرقام وقع برّه ومفيش سكرول يوصلها
        int screenH = getResources().getDisplayMetrics().heightPixels;
        int screenW = getResources().getDisplayMetrics().widthPixels;
        float uiS = board0.getUiScale();
        boolean compact = screenH < 500 * dens;   // أفقي موبايل: كل حاجة تصغر عشان الكل يبان
        int reserved = (int) ((compact ? 122 : 148) * dens);
        int keyH = (screenH - reserved) / 6 - (int) (6 * dens);
        keyH = Math.max((int) (28 * dens),
                Math.min((int) (56 * dens * uiS), keyH));   // ما يتجاوزش المتاح أبدًا

        final android.widget.TextView expr = new android.widget.TextView(this);
        expr.setTextSize(14 * Math.min(1.6f, uiS));
        expr.setGravity(android.view.Gravity.RIGHT | android.view.Gravity.CENTER_VERTICAL);
        expr.setTextColor(android.graphics.Color.GRAY);
        expr.setSingleLine(true);
        box.addView(expr, new android.widget.LinearLayout.LayoutParams(-1, (int) ((compact ? 16 : 22) * dens)));
        final android.widget.TextView disp = new android.widget.TextView(this);
        disp.setText("0");
        disp.setTextSize(30 * Math.min(1.5f, uiS));
        disp.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        disp.setGravity(android.view.Gravity.RIGHT | android.view.Gravity.CENTER_VERTICAL);
        disp.setSingleLine(true);
        disp.setPadding(pad, 0, pad, 0);
        android.graphics.drawable.GradientDrawable dispBg = new android.graphics.drawable.GradientDrawable();
        dispBg.setColor(0xFFF1F5F9);
        dispBg.setCornerRadius(12 * dens);
        dispBg.setStroke((int) Math.max(1, dens), 0xFFCBD5E1);
        disp.setBackground(dispBg);
        android.widget.LinearLayout.LayoutParams dispLp =
                new android.widget.LinearLayout.LayoutParams(-1, (int) ((compact ? 38 : 52) * dens));
        dispLp.bottomMargin = (int) (8 * dens);
        box.addView(disp, dispLp);

        final double[] acc = {0};
        final char[] op = {' '};
        final String[] cur = {""};
        final boolean[] fresh = {true};
        final char[] lastOp = {' '};       // آخر عملية وآخر قيمة لزرار «=» المتكرر (#17)
        final String[] lastVal = {""};

        String[][] keys = {
                {"±", "√", "x²", "1/x"},
                {"C", "÷", "×", "⌫"},
                {"7", "8", "9", "−"},
                {"4", "5", "6", "+"},
                {"1", "2", "3", "="},
                {"0", ".", "%", ""}
        };
        for (int r = 0; r < keys.length; r++) {
            android.widget.LinearLayout row = new android.widget.LinearLayout(this);
            row.setOrientation(android.widget.LinearLayout.HORIZONTAL);
            for (int c2 = 0; c2 < 4; c2++) {
                final String k = keys[r][c2];
                if (k.length() == 0) {
                    android.widget.TextView sp = new android.widget.TextView(this);
                    row.addView(sp, new android.widget.LinearLayout.LayoutParams(0, keyH, 1f));
                    continue;
                }
                android.widget.Button b = new android.widget.Button(this);
                b.setText(k);
                b.setTextSize(19 * Math.min(1.6f, uiS));
                b.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
                b.setMinHeight(0);
                b.setMinimumHeight(0);
                b.setPadding(0, 0, 0, 0);
                boolean opKey = "+−×÷=".indexOf(k) >= 0;
                boolean fnKey = "C⌫±√%".indexOf(k) >= 0 || k.equals("x²") || k.equals("1/x");
                android.graphics.drawable.GradientDrawable kb = new android.graphics.drawable.GradientDrawable(
                        android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                        opKey ? new int[]{0xFF14B8A6, 0xFF0E7C86}
                              : fnKey ? new int[]{0xFFE2E8F0, 0xFFCBD5E1}
                                      : new int[]{0xFFFFFFFF, 0xFFF1F5F9});
                kb.setCornerRadius(12 * dens);
                kb.setStroke((int) Math.max(1, dens), opKey ? 0xFF0B5E66 : 0xFFCBD5E1);
                b.setBackground(kb);
                b.setTextColor(opKey ? 0xFFFFFFFF : 0xFF1B2430);
                b.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View vw) {
                        if (Double.isNaN(acc[0]) && !k.equals("C")) { disp.setText("خطأ"); expr.setText("دوس C للمسح"); return; }   // الخطأ يفضل واضح لحد C — مش بيتمسح صامتًا (#17)
                        if (k.equals("±")) {
                            if (cur[0].length() > 0) cur[0] = cur[0].startsWith("-") ? cur[0].substring(1) : "-" + cur[0];
                            else acc[0] = -acc[0];
                        } else if (k.equals("√") || k.equals("x²") || k.equals("1/x")) {
                            double v0 = cur[0].length() > 0 ? parse(cur[0]) : acc[0];
                            double r0 = k.equals("√") ? (v0 < 0 ? Double.NaN : Math.sqrt(v0)) : (k.equals("x²") ? v0 * v0 : (v0 == 0 ? Double.NaN : 1.0 / v0));
                            if (op[0] == ' ' || Double.isNaN(r0)) { acc[0] = r0; cur[0] = ""; fresh[0] = true; op[0] = ' '; }
                            else { cur[0] = fmt(r0); }
                        } else if (k.equals("C")) { acc[0] = 0; op[0] = ' '; cur[0] = ""; fresh[0] = true; lastOp[0] = ' '; lastVal[0] = ""; }
                        else if (k.equals("⌫")) { if (cur[0].length() > 0) cur[0] = cur[0].substring(0, cur[0].length() - 1); }
                        else if (k.equals("+") || k.equals("−") || k.equals("×") || k.equals("÷")) {
                            if (cur[0].length() > 0) { acc[0] = apply(acc[0], cur[0], op[0]); cur[0] = ""; }
                            op[0] = k.charAt(0);
                            fresh[0] = true;
                        } else if (k.equals("=")) {
                            if (op[0] != ' ') { lastOp[0] = op[0]; lastVal[0] = cur[0]; }
                            else if (lastOp[0] != ' ') { cur[0] = lastVal[0]; }   // «=» تاني يكرر آخر عملية على آخر قيمة (#17)
                            acc[0] = apply(acc[0], cur[0], op[0]);
                            cur[0] = "";
                            op[0] = ' ';
                            fresh[0] = true;
                        } else if (k.equals("%")) {
                            if (cur[0].length() > 0) {
                                double pv = parse(cur[0]);
                                pv = (op[0] == '+' || op[0] == '−') ? acc[0] * pv / 100.0 : pv / 100.0;
                                cur[0] = fmt(pv);
                            }
                        } else {
                            if (fresh[0]) { cur[0] = ""; fresh[0] = false; }
                            if (k.equals(".") && cur[0].indexOf('.') >= 0) return;
                            if (k.equals(".") && cur[0].length() == 0) cur[0] = "0";
                            cur[0] = cur[0] + k;
                        }
                        String show = cur[0].length() > 0 ? cur[0] : fmt(acc[0]);
                        disp.setText(show);
                        expr.setText(op[0] != ' ' ? fmt(acc[0]) + " " + op[0] : "");
                    }
                });
                android.widget.LinearLayout.LayoutParams blp =
                        new android.widget.LinearLayout.LayoutParams(0, keyH, 1f);
                int mg = (int) (3 * dens);
                blp.setMargins(mg, mg, mg, mg);
                row.addView(b, blp);
            }
            box.addView(row);
        }
        // أزرار الإجراء جوّه الصندوق نفسه بدل عنوان/أزرار الحوار — توفير ارتفاع
        // حاسم في الأفقي عشان صفوف الأرقام كلها تبان من غير قص
        android.widget.LinearLayout actions = new android.widget.LinearLayout(this);
        actions.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        final AlertDialog[] dlgRef = new AlertDialog[1];
        android.widget.Button writeBtn = new android.widget.Button(this);
        writeBtn.setText(Strings.tr("اكتب النتيجة على السبورة"));
        writeBtn.setTextSize(15 * Math.min(1.4f, uiS));
        writeBtn.setMinHeight(0); writeBtn.setMinimumHeight(0);
        writeBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View vw) {
                String t = disp.getText().toString();
                if (t.equals("خطأ") || t.length() == 0) return;
                board0.addTextAt(0.5f, 0.3f, t, 44);
                if (dlgRef[0] != null) dlgRef[0].dismiss();
            }
        });
        android.widget.Button closeBtn = new android.widget.Button(this);
        closeBtn.setText(Strings.tr("إغلاق"));
        closeBtn.setTextSize(15 * Math.min(1.4f, uiS));
        closeBtn.setMinHeight(0); closeBtn.setMinimumHeight(0);
        closeBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View vw) { if (dlgRef[0] != null) dlgRef[0].dismiss(); }
        });
        int actH = (int) ((compact ? 40 : 48) * dens);
        actions.addView(writeBtn, new android.widget.LinearLayout.LayoutParams(0, actH, 1.6f));
        actions.addView(closeBtn, new android.widget.LinearLayout.LayoutParams(0, actH, 1f));
        box.addView(actions);
        // سكرول احتياطي لشاشات صغيرة جدًا أو خط نظام مكبّر — في الطبيعي كلها باينة
        android.widget.ScrollView calcScroll = new android.widget.ScrollView(this);
        calcScroll.addView(box);
        AlertDialog calcDlg = new AlertDialog.Builder(this).setView(calcScroll).create();
        dlgRef[0] = calcDlg;
        calcDlg.show();
        if (calcDlg.getWindow() != null) {
            int dw = Math.min((int) (520 * dens), (int) (screenW * 0.94f));
            calcDlg.getWindow().setLayout(dw, android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    private static double parse(String s) {
        try { return Double.parseDouble(s); } catch (Exception e) { return 0; }
    }

    private static String fmt(double d) {
        if (Double.isNaN(d) || Double.isInfinite(d)) return "خطأ";
        if (d == Math.rint(d) && Math.abs(d) < 1e12) return String.valueOf((long) d);
        return String.valueOf(Math.round(d * 1000000.0) / 1000000.0);
    }

    private static double apply(double acc, String cur, char op) {
        double v = cur.length() > 0 ? parse(cur) : acc;
        if (op == '+') return acc + v;
        if (op == '−') return acc - v;
        if (op == '×') return acc * v;
        if (op == '÷') return v == 0 ? Double.NaN : acc / v;
        return v;
    }

    private void openDialog() {
        final String[] files = LawhView.listLessons(this);
        if (files.length == 0) {
            toast(Strings.tr("مفيش دروس محفوظة لسه"));
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(Strings.tr("افتح درس"))
                .setItems(files, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, final int i) {
                        confirmDiscard(new Runnable() {
                            public void run() {
                                if (board.openFrom(files[i])) {
                                    docGen++;
                                    currentFile = files[i];
                                    deleteDraft();
                                    markSaved();
                                    toast(Strings.tr("اتفتح:") + " " + files[i]);
                                } else toast(Strings.tr("الملف مش سليم"));
                            }
                        });
                    }
                })
                .show();
    }

    @Override
    public void onExport(final LawhView v) {
        final String[] items = new String[]{Strings.tr("صورة PNG للصفحة الحالية"), Strings.tr("كل الصفحات في ملف PDF"),
                Strings.tr("حزمة درس (.lawhz) — نسخة احتياطية أو للمشاركة"), Strings.tr("استيراد حزمة درس"),
                Strings.tr("مشاركة الدرس"), Strings.tr("اللغة: English"), Strings.tr("حول لوح والتراخيص")};
        new AlertDialog.Builder(this)
                .setTitle(Strings.tr("تصدير"))
                .setItems(items, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int i) {
                        LawhView.ExportDone cb = new LawhView.ExportDone() {
                            public void done(String msg) { toast(msg); }
                        };
                        if (i == 0) { toast(Strings.tr("بيجهّز الصورة…")); v.exportPng(cb); }
                        else if (i == 1) { toast(Strings.tr("بيجهّز الـPDF…")); v.exportPdf(cb); }
                        else if (i == 2) exportPackage(false);
                        else if (i == 3) pickPackage();
                        else if (i == 4) exportPackage(true);
                        else if (i == 5) toggleLanguage();
                        else showAbout();
                    }
                })
                .show();
    }

    private void toggleLanguage() {
        Strings.english = !Strings.english;
        getSharedPreferences("lawh", 0).edit().putString("lang", Strings.english ? "en" : "ar").apply();
        toast(Strings.english ? "Language: English" : "اللغة: العربية");
        recreate();
    }

    private void showAbout() {
        String msg = Strings.english
            ? "Lawh 4.5 — offline lesson board with the \u00abScience Ambassador\u00bb labs. "
              + "No internet, no account, no tracking (internet only when you open a link or a live class).\n\n"
              + "Developer: Accountant Hamed El-Shenawy (\u0645\u062d\u0627\u0633\u0628 \u062d\u0627\u0645\u062f \u0627\u0644\u0634\u0646\u0627\u0648\u064a).\n"
              + "This program is free ongoing charity and mercy for the soul of his father, "
              + "Ahmed El-Manzalawy — may God have mercy on him.\n\n"
              + "Quran text: bundled offline (114 surahs). Verify against a trusted mushaf; "
              + "source and checksum are documented in LICENSES.txt in the source package.\n"
              + "Font: Amiri Quran (SIL OFL 1.1). Icons: Material Symbols (Apache 2.0)."
            : "لوح 4.5 — سبورة دروس تعمل دون إنترنت، مع مختبرات «سفير العلم» العشرة. "
              + "دون حساب ودون تتبع (الإنترنت فقط عند فتح رابط أو حصة مباشرة).\n\n"
              + "المطور: محاسب حامد الشناوي.\n"
              + "هذا البرنامج رحمة وصدقة جارية على روح والده أحمد المنزلاوي، رحمه الله وغفر له.\n\n"
              + "نص القرآن مضمّن دون إنترنت (114 سورة) — راجعه على مصحف موثوق، "
              + "ومصدره وبصمته موثقان في ملف LICENSES.txt مع السورس.\n"
              + "الخط: Amiri Quran (رخصة SIL OFL 1.1). الأيقونات: Material Symbols (Apache 2.0).";
        new AlertDialog.Builder(this)
                .setTitle(Strings.tr("حول لوح والتراخيص"))
                .setMessage(msg)
                .setPositiveButton(Strings.tr("تمام"), null).show();
    }

    private void shareFile(java.io.File f, String mime, String title) {
        try {
            android.net.Uri uri = ShareProvider.uriFor(this, f);
            if (uri == null) { toast(Strings.english ? "Cannot share this file" : "مش عارف أشارك الملف ده"); return; }
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType(mime);
            i.putExtra(Intent.EXTRA_STREAM, uri);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(i, title));
        } catch (Exception e) {
            toast(Strings.english ? "No app to share with" : "مفيش تطبيق للمشاركة");
        }
    }

    @Override
    public void onPages(final LawhView v) {
        final String[] items = new String[]{
                "صفحة جديدة", "نسخ الصفحة دي", "نقل الصفحة للي قبلها", "نقل الصفحة للي بعدها",
                "الذهاب إلى صفحة…", "لون خلفية الصفحة", "امسح محتوى الصفحة دي", "احذف الصفحة دي"};
        new AlertDialog.Builder(this)
                .setTitle("الصفحات — صفحة " + (v.getPageIndex() + 1) + " من " + v.getPageCount()
                        + " (الحفظ التلقائي شغال)")
                .setItems(items, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int i) {
                        if (i == 0) v.addPage();
                        else if (i == 1) { v.duplicatePage(); toast("الصفحة اتنسخت"); }
                        else if (i == 2) toast(v.movePage(-1) ? "الصفحة اتنقلت للي قبلها" : "دي أول صفحة");
                        else if (i == 3) toast(v.movePage(1) ? "الصفحة اتنقلت للي بعدها" : "دي آخر صفحة");
                        else if (i == 4) {
                            String[] names = new String[v.getPageCount()];
                            for (int k = 0; k < names.length; k++)
                                names[k] = "صفحة " + (k + 1) + (k == v.getPageIndex() ? " (الحالية)" : "");
                            pickDialog("الذهاب إلى صفحة", names, new PickDone() {
                                public void picked(int k) { v.goPage(k); }
                            });
                        }
                        else if (i == 5) bgColorDialog(v);
                        else if (i == 6) {
                            new AlertDialog.Builder(MainActivity.this)
                                    .setTitle(Strings.tr("امسح الصفحة؟"))
                                    .setPositiveButton(Strings.tr("امسح"), new DialogInterface.OnClickListener() {
                                        public void onClick(DialogInterface dd, int ww) { v.clearPage(); }
                                    })
                                    .setNegativeButton(Strings.tr("رجوع"), null).show();
                        } else if (i == 7) {
                            if (v.getPageCount() <= 1) { toast(Strings.tr("لازم صفحة واحدة على الأقل")); return; }
                            new AlertDialog.Builder(MainActivity.this)
                                    .setTitle(Strings.tr("احذف الصفحة؟"))
                                    .setPositiveButton(Strings.tr("احذف"), new DialogInterface.OnClickListener() {
                                        public void onClick(DialogInterface dd, int ww) { v.deletePage(); }
                                    })
                                    .setNegativeButton(Strings.tr("رجوع"), null).show();
                        }
                    }
                })
                .show();
    }

    @Override
    public void onMore(final LawhView v) { v.openSheet(); }

    @Override
    public void onNew(final LawhView v) {
        confirmDiscard(new Runnable() {
            public void run() {
                v.fromJson("{\"v\":1,\"name\":\"درس جديد\",\"pages\":[{\"s\":[]}]}");
                docGen++;
                currentFile = null;
                deleteDraft();
                savedHash = 0; savedRev = -1; lastAutoRev = -1; lastAutoHash = 0;
                markSaved();
                v.setSaveState("لم يُحفظ بعد", false);
            }
        });
    }

    @Override
    public void onRename(final LawhView v) { rename(); }


    // ---------- الأدوات الجديدة ----------
    @Override
    public void onTextAt(final float nx, final float ny) {
        final EditText in = new EditText(this);
        in.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        in.setHint(Strings.tr("اكتب الكلام هنا"));
        in.setMinLines(2);
        in.requestFocus();
        final AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle(Strings.tr("نص جديد"))
                .setView(in)
                .setPositiveButton(Strings.tr("حط على الصفحة"), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        String txt = in.getText().toString();
                        if (txt.trim().length() > 0) board.addTextCenteredAt(nx, ny, txt);
                    }
                })
                .setNegativeButton(Strings.tr("إلغاء"), null).create();
        dlg.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        dlg.show();
        in.requestFocus();
        try { dlg.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE); } catch (Exception e) { }
    }

    @Override
    public void onCardAt(final float nx, final float ny) {
        final boolean yt = (nx == -2);
        final EditText in = new EditText(this);
        in.setInputType(InputType.TYPE_TEXT_VARIATION_URI);
        in.setHint(yt ? "لينك يوتيوب" : "لينك الموقع (https://…)");
        new AlertDialog.Builder(this)
                .setTitle(yt ? "كارت يوتيوب" : "كارت موقع")
                .setView(in)
                .setPositiveButton(Strings.tr("حط الكارت"), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        String u = in.getText().toString().trim();
                        if (u.length() == 0) return;
                        if (!u.startsWith("http://") && !u.startsWith("https://")) u = "https://" + u;
                        float px = (nx > 0) ? nx : 0.12f;
                        float py = (ny > 0) ? ny : 0.12f;
                        board.addCardAt(px, py, u, yt ? 1 : 0);
                    }
                })
                .setNegativeButton(Strings.tr("إلغاء"), null).show();
    }

    @Override
    public void onOpenUrl(String url) {
        try {
            Uri u = Uri.parse(url);
            String sc = u.getScheme();
            if (sc == null || !(sc.equalsIgnoreCase("http") || sc.equalsIgnoreCase("https"))) {
                toast(Strings.tr("رابط غير مدعوم"));
                return;
            }
            startActivity(new Intent(Intent.ACTION_VIEW, u));
        } catch (Exception e) { toast(Strings.tr("مش عارف أفتح الرابط")); }
    }


    @Override
    public void onTimer(final LawhView v) {
        final EditText in = new EditText(this);
        in.setInputType(InputType.TYPE_CLASS_NUMBER);
        in.setHint(Strings.tr("اكتب عدد الدقايق (أي رقم)"));
        in.setText("5");
        new AlertDialog.Builder(this)
                .setTitle(Strings.tr("المؤقت"))
                .setView(in)
                .setPositiveButton(Strings.tr("تشغيل"), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        int m = 0;
                        try { m = Integer.parseInt(in.getText().toString().trim()); } catch (Exception e) { }
                        if (m < 1) { toast(Strings.tr("اكتب رقم دقايق صحيح")); return; }
                        v.startTimer(m);
                        toast((Strings.english ? "Timer set for " : "المؤقت شغال على ") + m + (Strings.english ? " minutes" : " دقيقة"));
                    }
                })
                .setNeutralButton(Strings.tr("إيقاف"), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { v.startTimer(0); }
                })
                .setNegativeButton(Strings.tr("إلغاء"), null).show();
    }

    @Override
    public void onSticker(final LawhView v) {
        final String[] emojis = new String[]{"⭐", "🌟", "✅", "🎉", "👏", "💡", "❤️", "👍",
                "🔥", "🏆", "🥇", "👑", "🎈", "💯", "🚀", "📌"};
        final String[] labels = Strings.english
                ? new String[]{"⭐ Star", "🌟 Bright star", "✅ Correct", "🎉 Party", "👏 Applause",
                        "💡 Idea", "❤️ Heart", "👍 Great", "🔥 Fire", "🏆 Trophy", "🥇 Medal",
                        "👑 Crown", "🎈 Balloon", "💯 Perfect", "🚀 Rocket", "📌 Pin"}
                : new String[]{"⭐ نجمة", "🌟 نجمة لامعة", "✅ صح", "🎉 احتفال",
                        "👏 تصفيق", "💡 فكرة", "❤️ قلب", "👍 عاش", "🔥 نار", "🏆 كأس",
                        "🥇 ميدالية", "👑 تاج", "🎈 بالونة", "💯 مية مية", "🚀 صاروخ", "📌 دبوس"};
        new AlertDialog.Builder(this)
                .setTitle(Strings.tr("ملصق"))
                .setItems(labels, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int i) { v.addSticker(emojis[i]); }
                })
                .show();
    }


    // ---------- الصوت ----------
    private boolean hasMic() {
        if (Build.VERSION.SDK_INT < 23) return true;
        return checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    private void askMic() {
        if (Build.VERSION.SDK_INT >= 23) {
            requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, REQ_MIC);
            toast(Strings.tr("لوح محتاج المايك عشان يسجّل الحصة والملاحظات الصوتية — دوس تاني بعد السماح"));
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        if (code == REQ_MIC) {
            if (res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) {
                toast(Strings.tr("تمام — المايك شغال"));
                if (pendingScrCap) { pendingScrCap = false; recordVideoInner(); }
                else if (pendingNote) { pendingNote = false; startNoteNow(board); }
            } else if (pendingScrCap) {
                pendingScrCap = false;
                new AlertDialog.Builder(this)
                        .setTitle(Strings.tr("من غير إذن المايك"))
                        .setMessage(Strings.tr("تقدر تسجّل الفيديو من غير صوت، أو تسمح بالمايك من إعدادات الجهاز."))
                        .setPositiveButton(Strings.tr("سجّل من غير صوت"), new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int w) { allowNoAudio = true; recordVideoInner(); }
                        })
                        .setNegativeButton(Strings.tr("إلغاء"), null).show();
            } else {
                pendingNote = false;
                toast(Strings.tr("من غير إذن المايك مش هينفع أسجّل صوت"));
            }
        } else if (code == REQ_NOTIF) {
            if (pendingScrCap) { pendingScrCap = false; recordVideoInner(); }
        }
    }

    // تسجيل صوت ببدائل متدرجة: AAC عالي ← AAC أقل ← AMR — وبيرجع المسار الفعلي
    private String startRec(String path) {
        String base = path.endsWith(".m4a") ? path.substring(0, path.length() - 4) : path;
        Object[][] cfgs = {
                // ext, format, encoder, bitrate, sampleRate
                {".m4a", MediaRecorder.OutputFormat.MPEG_4, MediaRecorder.AudioEncoder.AAC, 64000, 44100},
                {".m4a", MediaRecorder.OutputFormat.MPEG_4, MediaRecorder.AudioEncoder.AAC, 32000, 22050},
                {".m4a", MediaRecorder.OutputFormat.MPEG_4, MediaRecorder.AudioEncoder.AAC, 24000, 16000},
                {".3gp", MediaRecorder.OutputFormat.THREE_GPP, MediaRecorder.AudioEncoder.AMR_NB, 12200, 8000},
        };
        Exception lastErr = null;
        for (int i = 0; i < cfgs.length; i++) {
            String pth = base + cfgs[i][0];
            try {
                java.io.File f = new java.io.File(pth);
                f.getParentFile().mkdirs();
                if (Build.VERSION.SDK_INT >= 31) {
                    try { recorder = new MediaRecorder(this); } catch (Throwable t) { recorder = new MediaRecorder(); }
                } else recorder = new MediaRecorder();
                recorder.setAudioSource(MediaRecorder.AudioSource.MIC);
                recorder.setOutputFormat((Integer) cfgs[i][1]);
                recorder.setAudioEncoder((Integer) cfgs[i][2]);
                recorder.setAudioEncodingBitRate((Integer) cfgs[i][3]);
                recorder.setAudioSamplingRate((Integer) cfgs[i][4]);
                recorder.setOutputFile(f.getAbsolutePath());
                recorder.prepare();
                recorder.start();
                return pth;
            } catch (Exception e) {
                lastErr = e;
                try { if (recorder != null) recorder.release(); } catch (Exception e2) { }
                recorder = null;
                try { new java.io.File(pth).delete(); } catch (Exception e2) { }
            }
        }
        toast((Strings.english ? "Could not start audio recording: " : "مش عارف أبدأ تسجيل الصوت: ")
                + (lastErr == null ? "" : lastErr.getMessage()));
        return null;
    }

    private boolean stopRec() {
        boolean ok = false;
        try {
            if (recorder != null) {
                recorder.stop();
                ok = true;
            }
        } catch (Exception e) { ok = false; }
        try { if (recorder != null) recorder.release(); } catch (Exception e) { }
        recorder = null;
        try {
            java.io.File f = (recPath == null) ? null : new java.io.File(recPath);
            if (f != null && (!ok || !f.exists() || f.length() < 800)) { ok = false; f.delete(); }
        } catch (Exception e) { }
        return ok;
    }

    @Override
    public void onVideoMenu(final LawhView v) {
        if (screenRec) {
            new AlertDialog.Builder(this)
                    .setTitle(Strings.tr("فيديو الحصة"))
                    .setItems(Strings.trAll(new String[]{"إيقاف التسجيل وحفظ الفيديو", "مشاهدة الفيديوهات المسجّلة"}),
                            new DialogInterface.OnClickListener() {
                                public void onClick(DialogInterface d, int i) {
                                    if (i == 0) stopScreenRec();
                                    else listRecordings("vid", false);
                                }
                            })
                    .setNegativeButton(Strings.tr("إغلاق"), null).show();
            return;
        }
        final String[] opts = Strings.trAll(new String[]{"تسجيل فيديو جديد", "استيراد فيديو", "مشاهدة الفيديو المسجّل"});
        new AlertDialog.Builder(this)
                .setTitle(Strings.tr("فيديو الحصة"))
                .setItems(opts, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int i) {
                        if (i == 0) recordVideo();
                        else if (i == 1) importVideo();
                        else listRecordings("vid", false);
                    }
                })
                .show();
    }

    // حجم الواجهة كلها 50%..200% زي برنامج المقاولات — محفوظ ومنفصل عن زوم السبورة
    @Override
    public void onUiSize(final LawhView v) {
        final int[] pcts = {50, 70, 80, 90, 100, 110, 125, 150, 200};
        String[] labels = new String[pcts.length];
        int cur = Math.round(v.getUiScale() * 100);
        int checked = 4;
        for (int i = 0; i < pcts.length; i++) {
            labels[i] = pcts[i] + "%" + (pcts[i] == 100 ? (Strings.english ? " (default)" : " (الافتراضي)") : "");
            if (Math.abs(pcts[i] - cur) < Math.abs(pcts[checked] - cur)) checked = i;
        }
        new AlertDialog.Builder(this)
                .setTitle(Strings.english ? "Interface size" : "حجم الواجهة والأيقونات")
                .setSingleChoiceItems(labels, checked, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int i) {
                        v.setUiScale(pcts[i] / 100f);
                        toast((Strings.english ? "Interface size " : "حجم الواجهة ") + pcts[i] + "%");
                        d.dismiss();
                    }
                })
                .setNegativeButton(Strings.tr("إغلاق"), null)
                .show();
    }

    // ---------- حصة مباشرة (اختيارية تمامًا) ----------
    // البرنامج أوفلاين بالكامل، ولا يتصل بالإنترنت إلا هنا عند ضغط الزر صراحةً:
    // غرفة اجتماع Jitsi Meet مفتوحة برابط عشوائي قابل للمشاركة، دون حساب.
    // حد صريح: السبورة نفسها لا تُبث داخل الاجتماع من البرنامج؛ المعلم يشارك
    // شاشته من المتصفح/تطبيق الاجتماع إن أراد، والطلبة يدخلون بالرابط.
    @Override
    public void onLiveClass(final LawhView v) {
        String token = Long.toString(Math.abs(new java.security.SecureRandom().nextLong()), 36);
        final String room = "lawh-" + token;
        final String link = "https://meet.jit.si/" + room
                + "#config.startWithAudioMuted=false&config.startWithVideoMuted=false";
        String msg = Strings.english
                ? "This is optional. Lawh works fully offline and only connects to the internet now, "
                  + "because you pressed Live class. A free Jitsi Meet room will be created and its link "
                  + "can be shared with students. Anyone with the link can join, and Jitsi's own privacy "
                  + "policy applies inside the meeting. The board itself is not broadcast into the meeting "
                  + "by Lawh; share your screen from the meeting if you want students to see it.\n\n"
                  + "For video sound to reach students while screen-sharing:\n"
                  + "1) If a Share audio option appears, enable it before starting the share.\n"
                  + "2) Raise the phone media volume and keep your meeting mic unmuted, so the "
                  + "speaker sound reaches students if device-audio sharing is unavailable.\n"
                  + "3) If sound still does not arrive, send the video file or its link to students, "
                  + "or play it from a computer and share that screen with audio sharing on.\n\n" + link
                : "دي خطوة اختيارية. لوح شغال أوفلاين تمامًا، ومش هيتصل بالإنترنت إلا دلوقتي "
                  + "عشان دوست «حصة مباشرة». هتتعمل غرفة اجتماع مجانية على Jitsi Meet ورابطها "
                  + "يتبعت للطلبة، وأي حد معاه الرابط يقدر يدخل، وسياسة خصوصية Jitsi هي اللي "
                  + "بتسري جوّه الاجتماع. السبورة نفسها مش بتتبث جوّه الاجتماع من لوح؛ "
                  + "شارك شاشتك من الاجتماع لو عايز الطلبة يشوفوها.\n\n"
                  + "عشان صوت الفيديو يوصل للطلبة وانت مشارك الشاشة:\n"
                  + "١) لو ظهر اختيار «مشاركة الصوت / Share audio» فعّله قبل ما تبدأ المشاركة.\n"
                  + "٢) علّي صوت الميديا في الموبايل وخلي المايك مفتوح في الاجتماع، "
                  + "عشان صوت السماعة يوصل للطلبة لو مشاركة صوت الجهاز مش متاحة على جهازك.\n"
                  + "٣) لو الصوت لسه مش واصل، ابعت الفيديو نفسه أو رابطه للطلبة يشغّلوه عندهم، "
                  + "أو شغّله من كمبيوتر وشارك الشاشة من هناك مع تفعيل مشاركة الصوت.\n\n" + link;
        new AlertDialog.Builder(this)
                .setTitle(Strings.tr("حصة مباشرة"))
                .setMessage(msg)
                .setPositiveButton(Strings.english ? "Open meeting" : "افتح الاجتماع",
                        new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int w) {
                                try {
                                    startActivity(new android.content.Intent(
                                            android.content.Intent.ACTION_VIEW, android.net.Uri.parse(link)));
                                } catch (Throwable e) {
                                    toast(Strings.english ? "No browser found to open the meeting"
                                            : "مش لاقي متصفح يفتح الاجتماع");
                                }
                            }
                        })
                .setNeutralButton(Strings.english ? "Share link" : "ابعت الرابط للطلبة",
                        new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int w) {
                                android.content.Intent send = new android.content.Intent(
                                        android.content.Intent.ACTION_SEND);
                                send.setType("text/plain");
                                send.putExtra(android.content.Intent.EXTRA_TEXT,
                                        (Strings.english ? "Join the live class: " : "ادخل الحصة المباشرة: ") + link);
                                try {
                                    startActivity(android.content.Intent.createChooser(send,
                                            Strings.english ? "Share class link" : "ابعت رابط الحصة"));
                                } catch (Throwable e) { }
                            }
                        })
                .setNegativeButton(Strings.english ? "Copy link" : "انسخ الرابط",
                        new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int w) {
                                android.content.ClipboardManager cm = (android.content.ClipboardManager)
                                        getSystemService(CLIPBOARD_SERVICE);
                                if (cm != null) cm.setPrimaryClip(
                                        android.content.ClipData.newPlainText("Lawh live class", link));
                                toast(Strings.english ? "Link copied" : "الرابط اتنسخ");
                            }
                        })
                .show();
    }

    private boolean pendingScrCap = false;
    private boolean pendingNote = false;
    private boolean allowNoAudio = false;

    private void recordVideo() {
        screenRec = RecService.running;
        if (recorder != null) { toast(Strings.tr("أوقف الملاحظة الصوتية الأول — المايك مشغول")); return; }
        if (freeBytes() >= 0 && freeBytes() < 16L * 1024 * 1024) {
            toast(Strings.tr("المساحة الحرة قليلة جدًا — فضّي مساحة قبل التسجيل"));
            return;
        }
        // إفصاح صريح قبل موافقة النظام: الشاشة كلها + مايك + استمرار في الخلفية + حدود
        new AlertDialog.Builder(this)
                .setTitle(Strings.tr("قبل ما تبدأ التسجيل"))
                .setMessage(Strings.tr("التسجيل بيصوّر الشاشة كلها مش السبورة بس، وبيسجّل صوت المايك، وبيكمل لو خرجت من البرنامج. أي إشعار أو تطبيق تفتحه هيتسجل. الحد الأقصى ساعتين أو ٢ جيجا للجلسة الواحدة."))
                .setPositiveButton(Strings.tr("فاهم، ابدأ"), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { recordVideoInner(); }
                })
                .setNegativeButton(Strings.tr("إلغاء"), null).show();
    }

    private void recordVideoInner() {
        try {
            if (!allowNoAudio && Build.VERSION.SDK_INT >= 23
                    && checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                pendingScrCap = true;
                requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, REQ_MIC);
                toast(Strings.tr("اسمح بالمايك عشان الصوت يتسجل مع الفيديو"));
                return;
            }
            if (Build.VERSION.SDK_INT >= 33
                    && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED
                    && !notifAskedSession) {
                notifAskedSession = true;   // بنسأل مرة في الجلسة دي بس — الرفض مش بيقفل الباب للأبد (#11)
                pendingScrCap = true;
                requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, REQ_NOTIF);
                toast(Strings.tr("اسمح بالإشعارات عشان يظهر زرار إيقاف التسجيل"));
                return;
            }
        } catch (Exception e) { }
        try {
            android.media.projection.MediaProjectionManager mpm =
                    (android.media.projection.MediaProjectionManager) getSystemService(android.content.Context.MEDIA_PROJECTION_SERVICE);
            allowNoAudio = false;
            startActivityForResult(mpm.createScreenCaptureIntent(), REQ_SCRCAP);
        } catch (Exception e) { toast((Strings.english ? "Could not start screen recording: " : "مش عارف أبدأ تسجيل الشاشة: ") + e.getMessage()); }
    }

    private void startScreenRec(int code, Intent data) {
        try {
            java.io.File dir = new java.io.File(getFilesDir(), "vid");
            dir.mkdirs();
            screenRecPath = new java.io.File(dir, "has-session-" + System.currentTimeMillis() + ".mp4").getAbsolutePath();
            Intent i = new Intent(this, RecService.class);
            i.setAction(RecService.ACTION_START);
            i.putExtra("code", code);
            i.putExtra("data", data);
            i.putExtra("path", screenRecPath);
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i);
            screenRec = true;
            try {
                setRequestedOrientation(getResources().getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
                        ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                        : android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
            } catch (Exception e) { }
            if (board != null) board.setRecording(true);
            toast(Strings.tr("بيتسجل — اضغط زرار الفيديو تاني عشان توقف"));
        } catch (Exception e) { toast((Strings.english ? "Could not start recording: " : "مش عارف أبدأ التسجيل: ") + e.getMessage()); }
    }

    private void stopScreenRec() {
        try {
            Intent i = new Intent(this, RecService.class);
            i.setAction(RecService.ACTION_STOP);
            startService(i);
        } catch (Exception e) { }
    }

    private void importVideo() {
        try {
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("video/*");
            startActivityForResult(i, REQ_VIDIMP);
        } catch (Exception e) { toast(Strings.tr("مفيش تطبيق فيديو")); }
    }

    @Override
    public void onToggleNote(final LawhView v) {
        if (recorder != null) {
            boolean okRec = stopRec();
            v.setNoteRecording(false);
            if (okRec) { v.addNoteAtCentre(recPath); toast(Strings.tr("الملاحظة اتحفظت")); }
            else toast(Strings.tr("التسجيل كان قصير أوي أو فشل — الملاحظة ماتضافتش"));
            return;
        }
        final String[] opts = Strings.trAll(new String[]{"تسجيل جديد", "تسجيلاتي السابقة"});
        new AlertDialog.Builder(this)
                .setTitle(Strings.tr("ملاحظة صوتية"))
                .setItems(opts, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int i) {
                        if (i == 0) startNoteNow(v);
                        else listRecordings("rec", true);
                    }
                })
                .show();
    }

    private void startNoteNow(LawhView v) {
        screenRec = RecService.running;
        if (screenRec) { toast(Strings.tr("أوقف تسجيل الحصة الأول — المايك مشغول")); return; }
        if (!hasMic()) { pendingNote = true; askMic(); return; }
        String want = new java.io.File(getFilesDir(), "rec/note-" + System.currentTimeMillis() + ".m4a").getAbsolutePath();
        recPath = startRec(want);
        if (recPath == null) return;
        v.setNoteRecording(true);
        toast(Strings.tr("بيسجّل… دوس المايك تاني للإيقاف والحفظ"));
    }

    private void listRecordings(String sub, final boolean audio) {
        java.io.File dir = new java.io.File(getFilesDir(), sub);
        java.io.File[] fs = dir.listFiles();
        if (fs == null || fs.length == 0) { toast(Strings.tr("مفيش ملفات محفوظة لسه")); return; }
        java.util.Arrays.sort(fs, new java.util.Comparator<java.io.File>() {
            public int compare(java.io.File a, java.io.File b) { return b.getName().compareTo(a.getName()); }
        });
        final java.io.File[] files = fs;
        String[] items = new String[fs.length];
        for (int i = 0; i < fs.length; i++) items[i] = fs[i].getName() + "  (" + (fs[i].length() / 1024) + " كيلو)";
        new AlertDialog.Builder(this)
                .setTitle(audio ? "تسجيلاتي السابقة" : "الفيديوهات")
                .setItems(items, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, final int i) {
                        String[] opts = new String[]{
                                Strings.tr(audio ? "شغّله" : "شغّله"),
                                Strings.english ? "Share" : "مشاركة"};
                        new AlertDialog.Builder(MainActivity.this)
                                .setTitle(files[i].getName())
                                .setItems(opts, new DialogInterface.OnClickListener() {
                                    public void onClick(DialogInterface dd, int k) {
                                        if (k == 0) {
                                            if (audio) playFile(files[i].getAbsolutePath());
                                            else watchVideo(files[i].getAbsolutePath());
                                        } else {
                                            shareFile(files[i], Limits.mimeFor(files[i].getName()),
                                                    Strings.english ? "Share" : "مشاركة");
                                        }
                                    }
                                })
                                .setNegativeButton(Strings.tr("إغلاق"), null).show();
                    }
                })
                .setNegativeButton(Strings.tr("إغلاق"), null).show();
    }

    private void playFile(String path) {
        try {
            if (player != null) { player.release(); player = null; }
            player = new MediaPlayer();
            player.setDataSource(path);
            player.prepare();
            player.start();
            toast(Strings.tr("بيشتغل…"));
        } catch (Exception e) { toast(Strings.tr("مش عارف أشغّل الملف")); }
    }

    private void watchVideo(String path) {
        try {
            Intent i = new Intent(this, PlayActivity.class);
            i.putExtra("path", path);
            startActivity(i);
        } catch (Exception e) { toast((Strings.english ? "Could not open player: " : "مش عارف أفتح المشغّل: ") + e.getMessage()); }
    }

    @Override
    public void onPlayNote(String path) {
        try {
            if (player != null) { player.release(); player = null; }
            player = new MediaPlayer();
            player.setDataSource(path);
            player.prepare();
            player.start();
            board.setPlayingNote(path);
            player.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                public boolean onError(MediaPlayer mp, int what, int extra) {
                    board.setPlayingNote(null);
                    try { mp.release(); } catch (Exception e) { }
                    if (player == mp) player = null;
                    return true;
                }
            });
            player.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                public void onCompletion(MediaPlayer mp) {
                    board.setPlayingNote(null);
                    try { mp.release(); } catch (Exception e) { }
                    if (player == mp) player = null;
                }
            });
        } catch (Exception e) { toast(Strings.tr("مش عارف أشغّل الملاحظة")); }
    }

    private void deliverRecResult() {
        String err = RecService.pendingError;
        String p = RecService.pendingPath;
        String warn = RecService.pendingWarning;
        if (err == null && p == null && warn == null) return;
        RecService.pendingError = null;
        RecService.pendingPath = null;
        RecService.pendingWarning = null;
        if (warn != null) toast(warn);   // تنبيه: الفيديو اتسجل من غير صوت (#H5)
        screenRec = false;
        if (board != null) board.setRecording(false);
        try { setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR); } catch (Exception e) { }
        if (err != null) { recFailed(err); return; }
        java.io.File f = new java.io.File(p);
        if (!f.exists() || f.length() <= 0) { recFailed("الملف طلع فاضي — التسجيل ما اشتغلش على الجهاز ده"); return; }
        showSavedVideo(f);
    }

    private void registerRecRx() {
        recRx = new android.content.BroadcastReceiver() {
            @Override
            public void onReceive(android.content.Context c, Intent i) { deliverRecResult(); }
        };
        try {
            android.content.IntentFilter f = new android.content.IntentFilter(RecService.ACTION_DONE);
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(recRx, f, android.content.Context.RECEIVER_NOT_EXPORTED);
            else registerReceiver(recRx, f);
        } catch (Exception e) { }
    }

    @Override
    protected void onDestroy() {
        autoH.removeCallbacks(autoTick);
        try { if (lessonsDlg != null) lessonsDlg.dismiss(); } catch (Throwable t) { }
        try { if (importDlg != null) importDlg.dismiss(); } catch (Throwable t) { }
        try { if (recRx != null) unregisterReceiver(recRx); } catch (Exception e) { }
        try { if (recorder != null) stopRec(); } catch (Exception e) { }
        try { if (player != null) { player.release(); player = null; } } catch (Exception e) { }
        try { if (tts != null) { tts.stop(); tts.shutdown(); tts = null; } } catch (Exception e) { }
        super.onDestroy();
    }


    // ---------- استيراد PDF وصور ----------
    @Override
    public void onImportPdf(LawhView v) {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("application/pdf");
            startActivityForResult(i, REQ_PDF);
        } catch (Exception e) { toast(Strings.tr("مش لاقي تطبيق يفتح PDF")); }
    }

    @Override
    public void onImportImage(LawhView v) {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("image/*");
            startActivityForResult(i, REQ_IMG);
        } catch (Exception e) { toast(Strings.tr("مش لاقي تطبيق صور")); }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_SCRCAP) {
            if (res == RESULT_OK && data != null) startScreenRec(res, data);
            else toast(Strings.tr("تسجيل الشاشة اتلغى"));
            return;
        }
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        try {
            if (req == REQ_PDF) importPdf(data.getData());
            else if (req == REQ_IMG) importImage(data.getData());
            else if (req == REQ_VIDIMP) saveVideo(data.getData());
            else if (req == REQ_PKG) {
                final android.net.Uri pu = data.getData();
                confirmDiscard(new Runnable() { public void run() { importPackage(pu); } });
            }
        } catch (Exception e) { toast(Strings.tr("فشل الاستيراد:") + " " + e.getMessage()); }
    }

    private void copyUri(android.net.Uri uri, java.io.File dst) throws Exception {
        copyUri(uri, dst, Limits.MAX_VIDEO_IMPORT);
    }

    private void copyUri(android.net.Uri uri, java.io.File dst, long limit) throws Exception {
        java.io.InputStream in = getContentResolver().openInputStream(uri);
        if (in == null) throw new java.io.IOException("مش عارف أقرا الملف");
        long total = 0;
        try {
            java.io.FileOutputStream out = new java.io.FileOutputStream(dst);
            try {
                byte[] buf = new byte[32768];
                int n;
                while ((n = in.read(buf)) > 0) {
                    total += n;
                    if (!Limits.copyAllowed(total, limit, freeBytes())) {
                        out.close();
                        try { dst.delete(); } catch (Throwable t) { }
                        throw new java.io.IOException(Strings.tr("الملف أكبر من الحد المسموح"));
                    }
                    out.write(buf, 0, n);
                }
                out.flush();
            } finally {
                try { out.close(); } catch (Throwable t) { }
            }
        } finally {
            in.close();
        }
    }

    private static final int MAX_PDF_PAGES = 60;

    private void importPdf(final android.net.Uri uri) {
        if (!beginImport("بيستورد الـPDF…")) return;
        final int gen = docGen;
        toast(Strings.tr("بيستورد الـPDF…"));
        new Thread(new Runnable() {
            public void run() {
                String err = null;
                String[] paths = null;
                int total = 0;
                final java.util.ArrayList<String> written = new java.util.ArrayList<String>();
                java.io.File tmp = new java.io.File(getCacheDir(), "in-" + System.currentTimeMillis() + ".pdf");
                try {
                    copyUri(uri, tmp, Limits.MAX_PDF_IMPORT);
                    ParcelFileDescriptor pfd = ParcelFileDescriptor.open(tmp, ParcelFileDescriptor.MODE_READ_ONLY);
                    try {
                        PdfRenderer r = new PdfRenderer(pfd);
                        try {
                            total = r.getPageCount();
                            int count = Math.min(total, MAX_PDF_PAGES);
                            paths = new String[count];
                            java.io.File dir = new java.io.File(getFilesDir(), "bg");
                            dir.mkdirs();
                            long ts = System.currentTimeMillis();
                            for (int i = 0; i < count; i++) {
                                PdfRenderer.Page page = r.openPage(i);
                                Bitmap b = null;
                                try {
                                    int w = 1500;
                                    int h = (int) ((float) w * page.getHeight() / Math.max(1, page.getWidth()));
                                    h = Math.max(1, Math.min(h, 4200));
                                    b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                                    new Canvas(b).drawColor(Color.WHITE);
                                    page.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                                } finally {
                                    page.close();
                                }
                                java.io.File f = new java.io.File(dir, "pdf-" + ts + "-" + i + ".png");
                                java.io.FileOutputStream fo = new java.io.FileOutputStream(f);
                                try {
                                    b.compress(Bitmap.CompressFormat.PNG, 90, fo);
                                } finally {
                                    fo.close();
                                    b.recycle();
                                }
                                paths[i] = f.getAbsolutePath();
                                written.add(paths[i]);
                            }
                        } finally {
                            r.close();
                        }
                    } finally {
                        pfd.close();
                    }
                } catch (Throwable e) {
                    for (String wp : written) { try { new java.io.File(wp).delete(); } catch (Throwable t2) { } }   // ننضّف الصفحات المكتوبة جزئيًا (#16)
                    err = (e.getMessage() == null) ? e.getClass().getSimpleName() : e.getMessage();
                } finally {
                    tmp.delete();
                }
                final String ee = err;
                final String[] pp = paths;
                final int tt = total;
                runOnUiThread(new Runnable() {
                    public void run() {
                        endImport();
                        if (gen != docGen) return;
                        if (ee != null || pp == null || pp.length == 0) {
                            toast(Strings.tr("فشل استيراد الـPDF:") + " " + (ee == null ? "مفيش صفحات" : ee));
                            return;
                        }
                        board.importPages(pp);
                        toast(tt > pp.length
                                ? "اتضاف " + pp.length + " صفحة من " + tt + " (الحد الأقصى " + MAX_PDF_PAGES + ")"
                                : "اتضاف " + pp.length + " صفحة من الـ PDF");
                    }
                });
            }
        }).start();
    }

    private void importImage(final android.net.Uri uri) {
        if (!beginImport("بيستورد الصورة…")) return;
        final int gen = docGen;
        toast(Strings.tr("بيستورد الصورة…"));
        new Thread(new Runnable() {
            public void run() {
                String err = null;
                java.io.File out = null;
                java.io.File tmp = new java.io.File(getCacheDir(), "in-img-" + System.currentTimeMillis());
                try {
                    copyUri(uri, tmp, Limits.MAX_IMAGE_IMPORT);
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inJustDecodeBounds = true;
                    BitmapFactory.decodeFile(tmp.getPath(), o);
                    if (o.outWidth <= 0 || o.outHeight <= 0) throw new Exception("مش عارف أقرا الصورة");
                    int sample = 1;
                    while (Math.max(o.outWidth, o.outHeight) / sample > 2200) sample *= 2;
                    BitmapFactory.Options o2 = new BitmapFactory.Options();
                    o2.inSampleSize = sample;
                    Bitmap b = BitmapFactory.decodeFile(tmp.getPath(), o2);
                    if (b == null) throw new Exception("مش عارف أقرا الصورة");
                    int rot = 0;
                    boolean flipH = false, flipV = false;
                    try {
                        android.media.ExifInterface ex = new android.media.ExifInterface(tmp.getPath());
                        int ori = ex.getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, android.media.ExifInterface.ORIENTATION_NORMAL);
                        if (ori == android.media.ExifInterface.ORIENTATION_ROTATE_90) rot = 90;
                        else if (ori == android.media.ExifInterface.ORIENTATION_ROTATE_180) rot = 180;
                        else if (ori == android.media.ExifInterface.ORIENTATION_ROTATE_270) rot = 270;
                        else if (ori == android.media.ExifInterface.ORIENTATION_FLIP_HORIZONTAL) flipH = true;
                        else if (ori == android.media.ExifInterface.ORIENTATION_FLIP_VERTICAL) flipV = true;
                    } catch (Throwable t) { }
                    if (rot != 0 || flipH || flipV) {
                        android.graphics.Matrix m = new android.graphics.Matrix();
                        if (flipH) m.postScale(-1f, 1f);
                        if (flipV) m.postScale(1f, -1f);
                        if (rot != 0) m.postRotate(rot);
                        Bitmap rb = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
                        if (rb != b) { b.recycle(); b = rb; }
                    }
                    boolean alpha = b.hasAlpha();
                    java.io.File dir = new java.io.File(getFilesDir(), "bg");
                    dir.mkdirs();
                    out = new java.io.File(dir, "img-" + System.currentTimeMillis() + (alpha ? ".png" : ".jpg"));
                    java.io.FileOutputStream fo = new java.io.FileOutputStream(out);
                    try {
                        b.compress(alpha ? Bitmap.CompressFormat.PNG : Bitmap.CompressFormat.JPEG, alpha ? 100 : 90, fo);
                    } finally {
                        fo.close();
                        b.recycle();
                    }
                } catch (Throwable e) {
                    err = (e.getMessage() == null) ? e.getClass().getSimpleName() : e.getMessage();
                    out = null;
                } finally {
                    tmp.delete();
                }
                final String ee = err;
                final java.io.File ff = out;
                runOnUiThread(new Runnable() {
                    public void run() {
                        endImport();
                        if (gen != docGen) { try { if (ff != null) ff.delete(); } catch (Throwable t) { } return; }
                        if (ee != null || ff == null) { toast(Strings.tr("فشل استيراد الصورة:") + " " + ee); return; }
                        board.addImageAt(0.5f, 0.28f, ff.getAbsolutePath());
                        toast(Strings.tr("الصورة نزلت على الصفحة — اضغط مطولًا عليها لتحريكها وتكبيرها"));
                    }
                });
            }
        }).start();
    }

    private void recFailed(String msg) {
        new AlertDialog.Builder(this)
                .setTitle(Strings.tr("تسجيل الحصة ما اشتغلش"))
                .setMessage(msg)
                .setPositiveButton(Strings.tr("تمام"), null)
                .show();
        toast(msg);
    }

    private void showSavedVideo(final java.io.File f) {
        long kb = f.length() / 1024;
        String[] opts = new String[]{Strings.tr("شغّله"), Strings.tr("حفظ في المعرض"), Strings.tr("مشاركة الفيديو")};
        new AlertDialog.Builder(this)
                .setTitle(Strings.tr("فيديو الحصة اتحفظ"))
                .setMessage((Strings.english ? "Size: " : "الحجم: ") + kb + (Strings.english ? " KB" : " كيلو"))
                .setItems(opts, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int i) {
                        if (i == 0) watchVideo(f.getAbsolutePath());
                        else if (i == 1) saveVideoToGallery(f);
                        else shareFile(f, Limits.mimeFor(f.getName()), Strings.tr("مشاركة الفيديو"));
                    }
                })
                .setNegativeButton(Strings.tr("تمام"), null)
                .show();
    }

    private void saveVideoToGallery(final java.io.File f) {
        toast(Strings.tr("بيحفظ في المعرض…"));
        new Thread(new Runnable() {
            public void run() {
                String r;
                try {
                    r = "اتحفظ في " + LawhView.saveOut(MainActivity.this, f.getName(), "video/mp4", "vid", new LawhView.OutWriter() {
                        public void write(java.io.OutputStream os) throws Exception {
                            java.io.FileInputStream in = new java.io.FileInputStream(f);
                            try {
                                byte[] buf = new byte[65536];
                                int n;
                                while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
                            } finally {
                                in.close();
                            }
                        }
                    });
                } catch (Throwable e) {
                    r = "مش عارف أحفظ في المعرض: " + e.getMessage();
                }
                final String msg = r;
                runOnUiThread(new Runnable() { public void run() { toast(msg); } });
            }
        }).start();
    }

    private void saveVideo(final android.net.Uri uri) {
        toast(Strings.tr("بينسخ الفيديو…"));
        new Thread(new Runnable() {
            public void run() {
                java.io.File f = null;
                String err = null;
                java.io.InputStream in = null;
                java.io.FileOutputStream out = null;
                try {
                    java.io.File dir = new java.io.File(getFilesDir(), "vid");
                    dir.mkdirs();
                    String ext = ".mp4";
                    try {
                        android.media.MediaMetadataRetriever mmr = new android.media.MediaMetadataRetriever();
                        mmr.setDataSource(MainActivity.this, uri);
                        String mime = mmr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_MIMETYPE);
                        mmr.release();
                        if (mime != null && mime.endsWith("mp4")) ext = ".mp4";
                        else if (mime != null && mime.endsWith("3gpp")) ext = ".3gp";
                        else if (mime != null && mime.endsWith("webm")) ext = ".webm";
                        else if (mime != null && mime.endsWith("quicktime")) ext = ".mov";
                        else if (mime != null && mime.contains("matroska")) ext = ".mkv";
                        else if (mime != null && mime.contains("x-msvideo")) ext = ".avi";
                        else if (mime != null && mime.contains("mpeg")) ext = ".mpg";
                    } catch (Throwable t) { }
                    f = new java.io.File(dir, "vid-" + System.currentTimeMillis() + ext);
                    copyUri(uri, f, Limits.MAX_VIDEO_IMPORT);
                    if (f.length() <= 0) err = "الملف طلع فاضي";
                } catch (Exception e) {
                    err = e.getMessage();
                } finally {
                    try { if (in != null) in.close(); } catch (Throwable t) { }
                    try { if (out != null) out.close(); } catch (Throwable t) { }
                }
                if (err != null && f != null) { try { f.delete(); } catch (Throwable t) { } f = null; }   // ما نسيبش ملف ناقص ورا (#16)
                final java.io.File ff = f;
                final String ee = err;
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (ee != null || ff == null || !ff.exists()) {
                            toast(Strings.tr("مش عارف أستورد الفيديو:") + " " + (ee == null ? Strings.tr("ملف غير صالح") : ee));
                            return;
                        }
                        showSavedVideo(ff);
                    }
                });
            }
        }).start();
    }

    // ---------- حزم الدروس (.lawhz): الدرس + صوره + ملاحظاته الصوتية في ملف واحد ----------
    private void pickPackage() {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            startActivityForResult(i, REQ_PKG);
        } catch (Exception e) { toast(Strings.tr("مش لاقي تطبيق ملفات")); }
    }

    private static String appFilesRoot = null;

    private static String packName(java.util.LinkedHashMap<String, String> map, String abs) {
        if (abs == null || abs.length() == 0) return abs;
        String ex = map.get(abs);
        if (ex != null) return ex;
        if (!new java.io.File(abs).exists()) return "";   // مسار مش موجود: ما نسيبش مسارًا مطلقًا يتسرّب في الحزمة (#H4)
        try {
            String root = appFilesRoot;
            if (root == null) return "";   // جذر التطبيق مش معروف: نتحفظ صراحة بدل تخطي فحص الجذر (#H4)
            if (!new java.io.File(abs).getCanonicalPath().startsWith(root)) return "";   // مانصدّرش ملفات برّه مجلد التطبيق
        } catch (Exception e) { return ""; }
        String en = "assets/a" + map.size() + "_" + LawhView.safeFileName(new java.io.File(abs).getName());
        map.put(abs, en);
        return en;
    }

    private void writePackageZip(java.io.OutputStream os, String outJson,
                                 java.util.LinkedHashMap<String, String> map) throws Exception {
        java.util.zip.ZipOutputStream zo = new java.util.zip.ZipOutputStream(os);
        zo.putNextEntry(new java.util.zip.ZipEntry("lesson.json"));
        zo.write(outJson.getBytes("UTF-8"));
        zo.closeEntry();
        for (java.util.Map.Entry<String, String> en : map.entrySet()) {
            java.io.File f = new java.io.File(en.getKey());
            if (!f.exists()) continue;
            zo.putNextEntry(new java.util.zip.ZipEntry(en.getValue()));
            java.io.FileInputStream in = new java.io.FileInputStream(f);
            try {
                byte[] buf = new byte[32768];
                int n;
                while ((n = in.read(buf)) > 0) zo.write(buf, 0, n);
            } finally {
                in.close();
            }
            zo.closeEntry();
        }
        zo.finish();
        zo.flush();
    }

    private void exportPackage(final boolean share) {
        final LawhView.Snapshot snap = board.snapshot();   // الـJSON بيتبني في الخلفية من اللقطة (#H2)
        final String lname = board.getLessonName();
        toast(Strings.tr("بيجهّز الحزمة…"));
        new Thread(new Runnable() {
            public void run() {
                String r;
                try {
                    String json = board.toJson(snap);
                    if (json == null) throw new Exception("مش عارف أجهّز الدرس");
                    org.json.JSONObject root = new org.json.JSONObject(json);
                    final java.util.LinkedHashMap<String, String> map = new java.util.LinkedHashMap<String, String>();
                    org.json.JSONArray pages = root.getJSONArray("pages");
                    for (int i = 0; i < pages.length(); i++) {
                        org.json.JSONObject po = pages.getJSONObject(i);
                        String bg = po.optString("bg", "");
                        if (bg.length() > 0) po.put("bg", packName(map, bg));
                        org.json.JSONArray ims = po.optJSONArray("im");
                        if (ims != null) for (int k = 0; k < ims.length(); k++) {
                            org.json.JSONObject o = ims.getJSONObject(k);
                            o.put("p", packName(map, o.optString("p", "")));
                        }
                        org.json.JSONArray ns = po.optJSONArray("n");
                        if (ns != null) for (int k = 0; k < ns.length(); k++) {
                            org.json.JSONObject o = ns.getJSONObject(k);
                            o.put("p", packName(map, o.optString("p", "")));
                        }
                    }
                    final String outJson = root.toString();
                    if (share) {
                        java.io.File sdir = new java.io.File(getCacheDir(), "share");
                        sdir.mkdirs();
                        final java.io.File sf = new java.io.File(sdir, LawhView.safeFileName(lname) + ".lawhz");
                        java.io.FileOutputStream fos = new java.io.FileOutputStream(sf);
                        try { writePackageZip(fos, outJson, map); } finally { fos.close(); }
                        runOnUiThread(new Runnable() {
                            public void run() { shareFile(sf, "application/zip", Strings.tr("مشاركة الدرس")); }
                        });
                        r = Strings.tr("مشاركة الدرس");
                    } else {
                    r = Strings.tr("اتصدّرت الحزمة:") + " " + LawhView.saveOut(MainActivity.this, LawhView.safeFileName(lname) + ".lawhz",
                            "application/zip", "doc", new LawhView.OutWriter() {
                        public void write(java.io.OutputStream os) throws Exception {
                            writePackageZip(os, outJson, map);
                        }
                    });
                    }
                } catch (Throwable e) {
                    r = "مش عارف أصدّر الحزمة: " + e.getMessage();
                }
                final String msg = r;
                runOnUiThread(new Runnable() { public void run() { toast(msg); } });
            }
        }).start();
    }

    private void importPackage(final android.net.Uri uri) {
        if (!beginImport("بيستورد الحزمة…")) return;
        final int gen = docGen;
        toast(Strings.tr("بيستورد الحزمة…"));
        new Thread(new Runnable() {
            public void run() {
                String err = null;
                String outJson = null;
                final java.util.ArrayList<String> extractedAll = new java.util.ArrayList<String>();
                try {
                    long stamp = System.currentTimeMillis();
                    java.util.HashMap<String, String> extracted = new java.util.HashMap<String, String>();
                    java.util.HashSet<String> usedNames = new java.util.HashSet<String>();
                    long grand = 0;
                    int count = 0;
                    int seq = 0;
                    String lessonJson = null;
                    java.io.InputStream raw = getContentResolver().openInputStream(uri);
                    if (raw == null) throw new java.io.IOException("مش عارف أقرا الملف");
                    java.util.zip.ZipInputStream zi = new java.util.zip.ZipInputStream(raw);
                    try {
                        java.util.zip.ZipEntry ze;
                        while ((ze = zi.getNextEntry()) != null) {
                            if (++count > Limits.MAX_PACKAGE_ENTRIES)
                                throw new Exception("عدد العناصر في الحزمة كبير بشكل غير طبيعي");
                            String en = ze.getName();
                            if (!Limits.isSafeZipEntry(en)) throw new Exception("عنصر غير آمن في الحزمة");
                            if (ze.isDirectory()) { zi.closeEntry(); continue; }
                            if (en.equals("lesson.json")) {
                                if (lessonJson != null) throw new Exception("حزمة مكررة lesson.json");
                                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                                byte[] buf = new byte[32768];
                                int n;
                                long tot = 0;
                                while ((n = zi.read(buf)) > 0) {
                                    tot += n;
                                    grand += n;
                                    if (tot > Limits.MAX_LESSON_JSON || grand > Limits.MAX_PACKAGE_TOTAL)
                                        throw new Exception("الحزمة كبيرة بشكل غير طبيعي");
                                    bo.write(buf, 0, n);
                                }
                                lessonJson = new String(bo.toByteArray(), "UTF-8");
                            } else if (en.startsWith("assets/")) {
                                String base = new java.io.File(en).getName();
                                if (!Limits.isAllowedAsset(base)) throw new Exception("نوع ملف غير مسموح في الحزمة");
                                if (extracted.containsKey(en)) throw new Exception("عنصر مكرر في الحزمة");
                                boolean audio = Limits.isAudioAsset(base);
                                java.io.File dir = new java.io.File(getFilesDir(), audio ? "rec" : "bg");
                                dir.mkdirs();
                                java.io.File dst = new java.io.File(dir,
                                        Limits.uniqueAssetName(usedNames, base, stamp, seq++));
                                extractedAll.add(dst.getAbsolutePath());
                                java.io.FileOutputStream fo = new java.io.FileOutputStream(dst);
                                try {
                                    byte[] buf = new byte[32768];
                                    int n;
                                    long tot = 0;
                                    while ((n = zi.read(buf)) > 0) {
                                        tot += n;
                                        grand += n;
                                        if (tot > Limits.MAX_PACKAGE_ENTRY || grand > Limits.MAX_PACKAGE_TOTAL
                                                || !Limits.copyAllowed(grand, Limits.MAX_PACKAGE_TOTAL, freeBytes()))
                                            throw new Exception("حجم الحزمة الكلي كبير بشكل غير طبيعي");
                                        fo.write(buf, 0, n);
                                    }
                                } finally {
                                    fo.close();
                                }
                                extracted.put(en, dst.getAbsolutePath());
                            } else {
                                // عنصر غير معروف: نرفض الحزمة بدل فك ضغطه عند التخطي (قنبلة CPU)
                                throw new Exception("عنصر غير معروف في الحزمة");
                            }
                            zi.closeEntry();
                        }
                    } finally {
                        zi.close();
                    }
                    if (lessonJson == null) throw new Exception("الحزمة مش صالحة (مفيش lesson.json)");
                    org.json.JSONObject root = new org.json.JSONObject(lessonJson);
                    org.json.JSONArray pages = root.getJSONArray("pages");
                    for (int i = 0; i < pages.length(); i++) {
                        org.json.JSONObject po = pages.getJSONObject(i);
                        String bg = po.optString("bg", "");
                        if (extracted.containsKey(bg)) po.put("bg", extracted.get(bg));
                        else if (bg.length() > 0) po.put("bg", "");
                        org.json.JSONArray ims = po.optJSONArray("im");
                        if (ims != null) for (int k = 0; k < ims.length(); k++) {
                            org.json.JSONObject o = ims.getJSONObject(k);
                            String p = o.optString("p", "");
                            if (extracted.containsKey(p)) o.put("p", extracted.get(p));
                            else if (p.length() > 0) o.put("p", "");
                        }
                        org.json.JSONArray ns = po.optJSONArray("n");
                        if (ns != null) for (int k = 0; k < ns.length(); k++) {
                            org.json.JSONObject o = ns.getJSONObject(k);
                            String p = o.optString("p", "");
                            if (extracted.containsKey(p)) o.put("p", extracted.get(p));
                            else if (p.length() > 0) o.put("p", "");
                        }
                    }
                    outJson = root.toString();
                } catch (Throwable e) {
                    err = (e.getMessage() == null) ? e.getClass().getSimpleName() : e.getMessage();
                    for (String pth : extractedAll) { try { new java.io.File(pth).delete(); } catch (Throwable t2) { } }
                }
                final String ee = err;
                final String jj = outJson;
                runOnUiThread(new Runnable() {
                    public void run() {
                        endImport();
                        if (gen != docGen) {
                            new Thread(new Runnable() {
                                public void run() {
                                    for (String pth : extractedAll) { try { new java.io.File(pth).delete(); } catch (Throwable t2) { } }
                                }
                            }).start();
                            return;
                        }
                        if (ee != null || jj == null) { toast(Strings.tr("فشل استيراد الحزمة:") + " " + ee); return; }
                        if (board.fromJson(jj)) docGen++;
                        else {
                            // حذف المستخرجات في الخلفية مش على الـUI (#N4)
                            new Thread(new Runnable() {
                                public void run() {
                                    for (String pth : extractedAll) { try { new java.io.File(pth).delete(); } catch (Throwable t2) { } }
                                }
                            }).start();
                            toast(Strings.tr("الحزمة تالفة"));
                            return;
                        }
                        String base = LawhView.safeFileName(board.getLessonName());
                        String fn = LawhView.lessonFileName(base);
                        int n = 2;
                        while (new java.io.File(LawhView.dir(MainActivity.this), fn).exists()) {
                            fn = LawhView.lessonFileName(base + " (" + n + ")");
                            n++;
                        }
                        // حفظ خلفي زي باقي المسارات — مفيش كتابة متزامنة على الـUI (#H2)
                        board.saveToAsync(fn, new LawhView.SaveDone() {
                            public void done(boolean ok, String fn2, String json2, int rev) {
                                if (ok) {
                                    currentFile = fn2;
                                    deleteDraft();
                                    markSaved(json2, rev);
                                    board.setSaveState("اتحفظ: " + fn2, true);
                                    toast(Strings.tr("اتستورد الدرس:") + " " + fn2);
                                } else {
                                    currentFile = null;
                                    savedHash = 0; savedRev = -1; lastAutoRev = -1;   // الدرس مفتوح ومش محفوظ في ملف — نعلّمه متعدّلًا عشان الحفظ يُطلب عند الخروج
                                    toast(Strings.tr("اتفتح الدرس بس مش عارف أحفظه"));
                                }
                            }
                        });
                    }
                });
            }
        }).start();
    }

    // ---------- خطة الدرس ----------
    @Override
    public void onPlan(final LawhView v) {
        final EditText in = new EditText(this);
        in.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        in.setMinLines(6);
        in.setText(v.planText);
        in.setHint(Strings.tr("اكتب خطة الدرس: الأهداف / الخطوات / الواجب"));
        new AlertDialog.Builder(this)
                .setTitle(Strings.tr("خطة الدرس"))
                .setView(in)
                .setPositiveButton(Strings.tr("حفظ"), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        v.setPlanText(in.getText().toString());
                        toast(Strings.tr("خطة الدرس اتحفظت مع الدرس"));
                    }
                })
                .setNeutralButton("عرض بصري 5 صفحات", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        v.setPlanText(in.getText().toString());
                        planVisualLab(v);
                    }
                })
                .setNegativeButton(Strings.tr("إلغاء"), null).show();
    }

    // ---------- مختبرات «سبورة سفير العلم» (4.5) ----------
    private interface FormDone { void done(String[] values); }
    private interface PickDone { void picked(int index); }

    private void pickDialog(String title, final String[] items, final PickDone done) {
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setItems(items, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int i) { done.picked(i); }
                })
                .setNegativeButton(Strings.tr("إلغاء"), null)
                .show();
    }

    // نموذج إدخال عربي واضح: كل حقل له عنوان فوقه
    private void formDialog(String title, String[] labels, String[] hints, String[] initial,
                            boolean[] numeric, boolean[] multiline,
                            String positive, final FormDone done,
                            String neutral, final FormDone neutralDone) {
        float dens = getResources().getDisplayMetrics().density;
        android.widget.LinearLayout box = new android.widget.LinearLayout(this);
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        int pad = (int) (18 * dens);
        box.setPadding(pad, (int) (8 * dens), pad, (int) (4 * dens));
        final EditText[] fields = new EditText[labels.length];
        for (int i = 0; i < labels.length; i++) {
            android.widget.TextView lab = new android.widget.TextView(this);
            lab.setText(labels[i]);
            lab.setTextSize(14);
            lab.setPadding(0, (int) (10 * dens), 0, (int) (2 * dens));
            box.addView(lab);
            EditText in = new EditText(this);
            if (numeric != null && i < numeric.length && numeric[i]) {
                in.setInputType(InputType.TYPE_CLASS_NUMBER
                        | InputType.TYPE_NUMBER_FLAG_DECIMAL | InputType.TYPE_NUMBER_FLAG_SIGNED);
            } else if (multiline != null && i < multiline.length && multiline[i]) {
                in.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
                in.setMinLines(3);
            } else {
                in.setInputType(InputType.TYPE_CLASS_TEXT);
            }
            if (hints != null && i < hints.length && hints[i] != null) in.setHint(hints[i]);
            if (initial != null && i < initial.length && initial[i] != null) {
                in.setText(initial[i]);
                in.setSelection(initial[i].length());
            }
            fields[i] = in;
            box.addView(in, new android.widget.LinearLayout.LayoutParams(-1, -2));
        }
        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        scroll.addView(box);
        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(scroll)
                .setPositiveButton(positive, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        String[] vals = new String[fields.length];
                        for (int i = 0; i < fields.length; i++) vals[i] = fields[i].getText().toString();
                        if (done != null) done.done(vals);
                    }
                })
                .setNegativeButton(Strings.tr("إلغاء"), null);
        if (neutral != null) {
            b.setNeutralButton(neutral, new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    String[] vals = new String[fields.length];
                    for (int i = 0; i < fields.length; i++) vals[i] = fields[i].getText().toString();
                    if (neutralDone != null) neutralDone.done(vals);
                }
            });
        }
        b.show();
    }

    private void formDialog(String title, String[] labels, String[] hints, String[] initial,
                            boolean[] numeric, boolean[] multiline,
                            String positive, final FormDone done) {
        formDialog(title, labels, hints, initial, numeric, multiline, positive, done, null, null);
    }

    @Override
    public void onLabs(final LawhView v, int tool) {
        if (tool == 1) { frameDialog(v); return; }
        if (tool == 2) { bgColorDialog(v); return; }
        if (tool == 3) { linksDialog(v); return; }
        final String[] items = {
                "١) مختبر عربية — حروف وكلمات بالتشكيل والمدود",
                "٢) أوراق عمل A4 — نسخ / إملاء / تمييز / فهم قرائي",
                "٣) مختبر علوم — قانون أوم / طفو / جسيمات المادة",
                "٤) بطاقات أسئلة وإجابات تنقلب بالضغط",
                "٥) قوالب دراسات ومهارات جاهزة",
                "٦) مختبر هندسة ودوال — رسم وحساب",
                "٧) رياضيات بصرية — قيمة مكانية وكسور وشبكات ضرب",
                "٨) اختبار تفاعلي أوفلاين — نتيجة فورية",
                "٩) خطة حصة ← عرض بصري خمس صفحات",
                "١٠) صفحات وإطار ثابت وروابط محاكاة",
        };
        pickDialog("مختبرات سفير العلم 🧪", items, new PickDone() {
            public void picked(int i) {
                switch (i) {
                    case 0: arabicLab(v); break;
                    case 1: worksheetLab(v); break;
                    case 2: scienceLab(v); break;
                    case 3: flashcardsLab(v); break;
                    case 4: templatesLab(v); break;
                    case 5: geometryLab(v); break;
                    case 6: visualMathLab(v); break;
                    case 7: quizLab(v); break;
                    case 8: planVisualLab(v); break;
                    default:
                        pickDialog("الصفحات والإطار والروابط",
                                new String[]{"ترتيب ونسخ وحذف الصفحات", "إطار ثابت يبقى مكانه",
                                        "لون خلفية حر للصفحة", "روابط محاكاة جاهزة ومحفوظة"},
                                new PickDone() {
                                    public void picked(int k) {
                                        if (k == 0) onPages(v);
                                        else if (k == 1) frameDialog(v);
                                        else if (k == 2) bgColorDialog(v);
                                        else linksDialog(v);
                                    }
                                });
                }
            }
        });
    }

    @Override
    public void onEditLab(final int index) {
        final LawhView.LabItem li = board.labAt(index);
        if (li == null) return;
        boolean flippable = "flash".equals(li.kind) || "quiz".equals(li.kind);
        formDialog("تعديل البطاقة",
                new String[]{flippable ? "السؤال (وجه البطاقة)" : "العنوان",
                        flippable ? "الإجابة (ظهر البطاقة)" : "النص"},
                null,
                new String[]{flippable ? li.front : li.title, flippable ? li.back : li.body},
                null, new boolean[]{flippable, true},
                "حفظ التعديل", new FormDone() {
                    public void done(String[] vals) {
                        board.updateLab(index, vals[0], vals[1]);
                        toast("البطاقة اتعدلت");
                    }
                });
    }

    // 1) مختبر عربية
    private void arabicLab(final LawhView v) {
        pickDialog("مختبر عربية", new String[]{
                "حروف بالتشكيل والمدود", "كلمة جاهزة بالمقاطع", "كلمة من عندي"},
                new PickDone() {
                    public void picked(int i) {
                        if (i == 0) {
                            String[] card = Labs.arabicLettersCard();
                            v.addLab("arabic", card[0], card[1], 0xFF12A06A, 0, "", 360f, 280f);
                            toast("اتحطت بطاقة الحروف — حرّكها وكبّرها براحتك");
                        } else if (i == 1) {
                            pickDialog("اختر كلمة", Labs.ARABIC_WORDS, new PickDone() {
                                public void picked(int k) {
                                    String[] card = Labs.arabicCard("", k);
                                    v.addLab("arabic", card[0], card[1], 0xFF12A06A, 0, "", 340f, 250f);
                                }
                            });
                        } else {
                            formDialog("كلمة بالتشكيل",
                                    new String[]{"اكتب الكلمة مشكولة (مثال: كِتَابٌ)"},
                                    new String[]{"كلمة واحدة بالحركات"}, null, null, null,
                                    "حط البطاقة", new FormDone() {
                                        public void done(String[] vals) {
                                            if (vals[0].trim().length() == 0) { toast("اكتب كلمة الأول"); return; }
                                            String[] card = Labs.arabicCard(vals[0], 0);
                                            v.addLab("arabic", card[0], card[1], 0xFF12A06A, 0, "", 340f, 250f);
                                        }
                                    });
                        }
                    }
                });
    }

    // 2) أوراق عمل A4
    private void worksheetLab(final LawhView v) {
        pickDialog("ورقة عمل A4 — اختر النوع", Labs.WORKSHEET_TYPES, new PickDone() {
            public void picked(final int type) {
                formDialog("ورقة عمل: " + Labs.WORKSHEET_TYPES[type],
                        new String[]{"عنوان الورقة (اختياري)", "النص (اتركه فاضيًا للنموذج الجاهز)"},
                        new String[]{"مثال: تدريب النسخ — الصف الأول", "الجملة أو النص أو الأسئلة"},
                        null, null, new boolean[]{false, true},
                        "أدرج على السبورة", new FormDone() {
                            public void done(String[] vals) {
                                String[] card = Labs.worksheet(type, vals[0], vals[1]);
                                v.addLab("worksheet", card[0], card[1], 0xFF2F6BFF, 11, "", 360f, 460f);
                                toast("ورقة العمل على السبورة");
                            }
                        },
                        "احفظ PNG للطباعة", new FormDone() {
                            public void done(String[] vals) {
                                String[] card = Labs.worksheet(type, vals[0], vals[1]);
                                LawhView.LabItem li = v.addLab("worksheet", card[0], card[1],
                                        0xFF2F6BFF, 11, "", 360f, 460f);
                                v.exportLabPng(li, new LawhView.ExportDone() {
                                    public void done(String msg) { toast(msg); }
                                });
                            }
                        });
            }
        });
    }

    // 3) مختبر علوم
    private void scienceLab(final LawhView v) {
        pickDialog("مختبر علوم تفاعلي", new String[]{
                "قانون أوم (جهد ومقاومة)", "الطفو والغوص (كثافات)", "جسيمات وحالات المادة (حرارة)"},
                new PickDone() {
                    public void picked(int i) {
                        if (i == 0) {
                            formDialog("تجربة قانون أوم",
                                    new String[]{"الجهد V (فولت)", "المقاومة R (أوم)"},
                                    null, new String[]{"12", "4"},
                                    new boolean[]{true, true}, null,
                                    "احسب وأدرج النتيجة", new FormDone() {
                                        public void done(String[] vals) {
                                            double volts = Labs.parseNum(vals[0], 12);
                                            double ohms = Labs.parseNum(vals[1], 4);
                                            String[] card = Labs.ohmCard(volts, ohms);
                                            v.addLab("science", card[0], card[1], 0xFFE2A03C, 10,
                                                    volts + "," + ohms, 350f, 300f);
                                        }
                                    });
                        } else if (i == 1) {
                            formDialog("تجربة الطفو والغوص",
                                    new String[]{"كثافة الجسم (كجم/م³) — خشب≈600، حديد≈7800",
                                            "كثافة السائل (كجم/م³) — ماء=1000",
                                            "حجم الجسم (لتر)"},
                                    null, new String[]{"600", "1000", "2"},
                                    new boolean[]{true, true, true}, null,
                                    "جرّب وأدرج النتيجة", new FormDone() {
                                        public void done(String[] vals) {
                                            double od = Labs.parseNum(vals[0], 600);
                                            double fd = Labs.parseNum(vals[1], 1000);
                                            double vol = Labs.parseNum(vals[2], 2);
                                            String[] card = Labs.buoyancyCard(od, fd, vol);
                                            v.addLab("science", card[0], card[1], 0xFF00B8D9, 9,
                                                    od + "," + fd, 350f, 330f);
                                        }
                                    });
                        } else {
                            formDialog("جسيمات وحالات المادة",
                                    new String[]{"درجة حرارة الماء (°م)"},
                                    null, new String[]{"25"},
                                    new boolean[]{true}, null,
                                    "اعرض الجسيمات", new FormDone() {
                                        public void done(String[] vals) {
                                            double t = Labs.parseNum(vals[0], 25);
                                            String[] card = Labs.particlesCard(t);
                                            v.addLab("science", card[0], card[1], 0xFF7C5CFC, 8,
                                                    String.valueOf(t), 350f, 310f);
                                        }
                                    });
                        }
                    }
                });
    }

    // 4) بطاقات أسئلة وإجابات
    private void flashcardsLab(final LawhView v) {
        formDialog("بطاقات أسئلة وإجابات",
                new String[]{"سطر لكل بطاقة: السؤال | الإجابة"},
                new String[]{"ما عاصمة مصر؟ | القاهرة"},
                new String[]{"ما عاصمة مصر؟ | القاهرة\nكم عدد أيام الأسبوع؟ | 7 أيام\nما أكبر كوكب؟ | المشتري"},
                null, new boolean[]{true},
                "حط البطاقات على السبورة", new FormDone() {
                    public void done(String[] vals) {
                        java.util.ArrayList<String[]> cards = Labs.parseFlashcards(vals[0]);
                        if (cards.isEmpty()) {
                            toast("اكتب كل بطاقة في سطر: السؤال | الإجابة");
                            return;
                        }
                        int[] accents = {0xFFFF2D95, 0xFF2F6BFF, 0xFF12A06A, 0xFFE2A03C, 0xFF7C5CFC};
                        for (int i = 0; i < cards.size(); i++)
                            v.addFlashCard(cards.get(i)[0], cards.get(i)[1], accents[i % accents.length]);
                        toast("اتحطت " + cards.size() + " بطاقة — اضغط أي بطاقة لقلبها");
                    }
                });
    }

    // 5) قوالب دراسات ومهارات
    private void templatesLab(final LawhView v) {
        final String[] names = new String[Labs.TEMPLATES.length];
        for (int i = 0; i < names.length; i++) names[i] = Labs.TEMPLATES[i][0];
        pickDialog("قوالب جاهزة — اختر قالبًا", names, new PickDone() {
            public void picked(final int i) {
                formDialog("قالب: " + names[i] + " (عدّل النصوص براحتك)",
                        new String[]{"العنوان", "نص القالب"},
                        null, new String[]{names[i], Labs.TEMPLATES[i][1]},
                        null, new boolean[]{false, true},
                        "أدرج على السبورة", new FormDone() {
                            public void done(String[] vals) {
                                v.addLab("template", vals[0], vals[1], 0xFF0E7C86, 12, "", 360f, 320f);
                                toast("القالب على السبورة — اكتب فوقه أو عدّله من زر القلم");
                            }
                        });
            }
        });
    }

    // 6) هندسة ودوال
    private void geometryLab(final LawhView v) {
        pickDialog("مختبر هندسة ودوال", new String[]{
                "دالة تربيعية / خطية (رسم بياني)", "مثلث قائم بالأبعاد",
                "مستطيل بالأبعاد", "دائرة بنصف القطر"},
                new PickDone() {
                    public void picked(int i) {
                        if (i == 0) {
                            formDialog("دالة: ص = أ س² + ب س + جـ (أ=0 يعني خطية)",
                                    new String[]{"أ (معامل س²)", "ب (معامل س)", "جـ (الحد الثابت)"},
                                    null, new String[]{"1", "-2", "-3"},
                                    new boolean[]{true, true, true}, null,
                                    "ارسم وأدرج", new FormDone() {
                                        public void done(String[] vals) {
                                            double a = Labs.parseNum(vals[0], 1);
                                            double b = Labs.parseNum(vals[1], 0);
                                            double c = Labs.parseNum(vals[2], 0);
                                            String[] card = Labs.functionCard(a, b, c);
                                            v.addLab("geometry", card[0], card[1], 0xFF2F6BFF, 1,
                                                    a + "," + b + "," + c, 370f, 350f);
                                        }
                                    });
                        } else if (i == 1) {
                            formDialog("مثلث قائم الزاوية",
                                    new String[]{"القاعدة", "الارتفاع"},
                                    null, new String[]{"3", "4"},
                                    new boolean[]{true, true}, null,
                                    "ارسم واحسب", new FormDone() {
                                        public void done(String[] vals) {
                                            double x = Labs.parseNum(vals[0], 3);
                                            double y = Labs.parseNum(vals[1], 4);
                                            String[] card = Labs.shapeCard(0, x, y);
                                            v.addLab("geometry", card[0], card[1], 0xFF12A06A, 2,
                                                    x + "," + y, 350f, 330f);
                                        }
                                    });
                        } else if (i == 2) {
                            formDialog("مستطيل",
                                    new String[]{"الطول", "العرض"},
                                    null, new String[]{"8", "5"},
                                    new boolean[]{true, true}, null,
                                    "ارسم واحسب", new FormDone() {
                                        public void done(String[] vals) {
                                            double x = Labs.parseNum(vals[0], 8);
                                            double y = Labs.parseNum(vals[1], 5);
                                            String[] card = Labs.shapeCard(1, x, y);
                                            v.addLab("geometry", card[0], card[1], 0xFFE2A03C, 3,
                                                    x + "," + y, 350f, 320f);
                                        }
                                    });
                        } else {
                            formDialog("دائرة",
                                    new String[]{"نصف القطر نق"},
                                    null, new String[]{"7"},
                                    new boolean[]{true}, null,
                                    "ارسم واحسب", new FormDone() {
                                        public void done(String[] vals) {
                                            double r = Labs.parseNum(vals[0], 7);
                                            String[] card = Labs.shapeCard(2, r, 0);
                                            v.addLab("geometry", card[0], card[1], 0xFFFF2D95, 4,
                                                    String.valueOf(r), 350f, 330f);
                                        }
                                    });
                        }
                    }
                });
    }

    // 7) رياضيات بصرية
    private void visualMathLab(final LawhView v) {
        pickDialog("رياضيات بصرية", new String[]{
                "القيمة المكانية لعدد", "كسور (شريط ودائرة)", "شبكة ضرب (نموذج المساحة)"},
                new PickDone() {
                    public void picked(int i) {
                        if (i == 0) {
                            formDialog("القيمة المكانية",
                                    new String[]{"العدد"},
                                    null, new String[]{"3456"},
                                    new boolean[]{true}, null,
                                    "اعرض على السبورة", new FormDone() {
                                        public void done(String[] vals) {
                                            long n = Math.round(Labs.parseNum(vals[0], 3456));
                                            String[] card = Labs.placeValueCard(n);
                                            v.addLab("visualmath", card[0], card[1], 0xFF2F6BFF, 6,
                                                    String.valueOf(n), 370f, 340f);
                                        }
                                    });
                        } else if (i == 1) {
                            formDialog("كسور بصرية",
                                    new String[]{"البسط", "المقام"},
                                    null, new String[]{"3", "4"},
                                    new boolean[]{true, true}, null,
                                    "اعرض على السبورة", new FormDone() {
                                        public void done(String[] vals) {
                                            long num = Math.round(Labs.parseNum(vals[0], 3));
                                            long den = Math.round(Labs.parseNum(vals[1], 4));
                                            String[] card = Labs.fractionCard(num, den);
                                            v.addLab("visualmath", card[0], card[1], 0xFF12A06A, 5,
                                                    num + "," + den, 360f, 320f);
                                        }
                                    });
                        } else {
                            formDialog("شبكة ضرب",
                                    new String[]{"العدد الأول", "العدد الثاني"},
                                    null, new String[]{"23", "14"},
                                    new boolean[]{true, true}, null,
                                    "اعرض على السبورة", new FormDone() {
                                        public void done(String[] vals) {
                                            long a = Math.round(Labs.parseNum(vals[0], 23));
                                            long b = Math.round(Labs.parseNum(vals[1], 14));
                                            String[] card = Labs.multiplicationCard(a, b);
                                            v.addLab("visualmath", card[0], card[1], 0xFF7C5CFC, 7,
                                                    a + "," + b, 370f, 350f);
                                        }
                                    });
                        }
                    }
                });
    }

    // 8) اختبار تفاعلي أوفلاين
    private void quizLab(final LawhView v) {
        pickDialog("اختبار تفاعلي — نتيجة فورية، دون إنترنت", new String[]{
                "رياضيات تلقائي — مستوى 1 (جمع وطرح)",
                "رياضيات تلقائي — مستوى 2 (ضرب وقسمة)",
                "رياضيات تلقائي — مستوى 3 (خطوتين)",
                "اختيار من متعدد من عندي"},
                new PickDone() {
                    public void picked(int i) {
                        if (i < 3) {
                            final int level = i + 1;
                            formDialog("اختبار رياضيات — مستوى " + level,
                                    new String[]{"عدد الأسئلة (1 - 20)"},
                                    null, new String[]{"5"},
                                    new boolean[]{true}, null,
                                    "ابدأ الاختبار", new FormDone() {
                                        public void done(String[] vals) {
                                            int count = (int) Math.round(Labs.parseNum(vals[0], 5));
                                            java.util.ArrayList<Labs.QuizQ> qs = Labs.autoMathQuiz(
                                                    level, count, System.currentTimeMillis());
                                            runQuiz(v, qs);
                                        }
                                    });
                        } else {
                            formDialog("اختيار من متعدد من المعلم",
                                    new String[]{"سطر لكل سؤال: السؤال | اختيار | *الصحيح | اختيار"},
                                    new String[]{"ما عاصمة مصر؟ | الإسكندرية | *القاهرة | الجيزة"},
                                    new String[]{"ما عاصمة مصر؟ | الإسكندرية | *القاهرة | الجيزة\nكم 5 × 6؟ | 25 | *30 | 35"},
                                    null, new boolean[]{true},
                                    "ابدأ الاختبار", new FormDone() {
                                        public void done(String[] vals) {
                                            java.util.ArrayList<Labs.QuizQ> qs = Labs.parseMcq(vals[0]);
                                            if (qs.isEmpty()) {
                                                toast("اكتب كل سؤال في سطر وحط * قبل الإجابة الصحيحة");
                                                return;
                                            }
                                            runQuiz(v, qs);
                                        }
                                    });
                        }
                    }
                });
    }

    private void runQuiz(final LawhView v, final java.util.ArrayList<Labs.QuizQ> qs) {
        final int[] answers = new int[qs.size()];
        for (int i = 0; i < answers.length; i++) answers[i] = -1;
        final int[] idx = {0};
        float dens = getResources().getDisplayMetrics().density;
        android.widget.LinearLayout box = new android.widget.LinearLayout(this);
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        int pad = (int) (20 * dens);
        box.setPadding(pad, pad, pad, pad);
        final android.widget.TextView head = new android.widget.TextView(this);
        head.setTextSize(15);
        box.addView(head);
        final android.widget.TextView qv = new android.widget.TextView(this);
        qv.setTextSize(22);
        qv.setPadding(0, (int) (10 * dens), 0, (int) (14 * dens));
        box.addView(qv);
        final android.widget.LinearLayout choicesBox = new android.widget.LinearLayout(this);
        choicesBox.setOrientation(android.widget.LinearLayout.VERTICAL);
        box.addView(choicesBox);
        final AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle("اختبار تفاعلي ✏️")
                .setView(box)
                .setNegativeButton("إنهاء", null)
                .create();
        final Runnable[] show = new Runnable[1];
        show[0] = new Runnable() {
            public void run() {
                if (idx[0] >= qs.size()) {
                    double[] g = Labs.gradeQuiz(qs, answers);
                    head.setText("انتهى الاختبار 🎉");
                    qv.setText("النتيجة: " + (int) g[0] + " من " + (int) g[1]
                            + "  (" + Labs.fmt(g[2]) + "%)\n" + Labs.quizMessage(g[2]));
                    choicesBox.removeAllViews();
                    android.widget.Button insertAll = new android.widget.Button(MainActivity.this);
                    insertAll.setText("أدرج الأسئلة كبطاقات على السبورة");
                    insertAll.setOnClickListener(new View.OnClickListener() {
                        public void onClick(View vw) {
                            for (int i = 0; i < qs.size(); i++)
                                v.addQuizCard(Labs.quizCardBody(qs.get(i)), Labs.quizAnswerBody(qs.get(i)));
                            toast("اتحطت " + qs.size() + " بطاقة سؤال — اضغطها لقلبها");
                            dlg.dismiss();
                        }
                    });
                    choicesBox.addView(insertAll);
                    android.widget.Button insertScore = new android.widget.Button(MainActivity.this);
                    insertScore.setText("أدرج بطاقة النتيجة فقط");
                    insertScore.setOnClickListener(new View.OnClickListener() {
                        public void onClick(View vw) {
                            double[] gg = Labs.gradeQuiz(qs, answers);
                            v.addLab("quiz", "نتيجة الاختبار",
                                    "النتيجة: " + (int) gg[0] + " من " + (int) gg[1]
                                            + " (" + Labs.fmt(gg[2]) + "%)\n" + Labs.quizMessage(gg[2]),
                                    0xFF12A06A, 0, "", 340f, 220f);
                            dlg.dismiss();
                        }
                    });
                    choicesBox.addView(insertScore);
                    return;
                }
                final Labs.QuizQ q = qs.get(idx[0]);
                head.setText("السؤال " + (idx[0] + 1) + " من " + qs.size());
                qv.setText(q.q);
                choicesBox.removeAllViews();
                String[] marks = {"أ", "ب", "ج", "د", "هـ", "و"};
                for (int i = 0; i < q.choices.length; i++) {
                    final int ci = i;
                    android.widget.Button btn = new android.widget.Button(MainActivity.this);
                    btn.setText(marks[Math.min(i, marks.length - 1)] + ")  " + q.choices[i]);
                    btn.setTextSize(18);
                    btn.setOnClickListener(new View.OnClickListener() {
                        public void onClick(View vw) {
                            answers[idx[0]] = ci;
                            boolean right = ci == q.correct;
                            toast(right ? "صح! أحسنت ✓" : "غلط — الصح: " + q.choices[q.correct]);
                            idx[0]++;
                            show[0].run();
                        }
                    });
                    choicesBox.addView(btn);
                }
                android.widget.Button insertOne = new android.widget.Button(MainActivity.this);
                insertOne.setText("أدرج هذا السؤال على السبورة");
                insertOne.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View vw) {
                        v.addQuizCard(Labs.quizCardBody(q), Labs.quizAnswerBody(q));
                        toast("السؤال على السبورة — اضغط البطاقة لقلبها");
                    }
                });
                choicesBox.addView(insertOne);
            }
        };
        dlg.show();
        show[0].run();
    }

    // 9) خطة حصة ← عرض بصري خمس صفحات
    private void planVisualLab(final LawhView v) {
        formDialog("خطة حصة ← عرض بصري (5 صفحات تضاف دون حذف الموجود)",
                new String[]{"عنوان الحصة", "الأهداف", "التمهيد", "المحاور", "النشاط", "التقويم"},
                new String[]{"مثال: الكسور — الصف الرابع", "بنهاية الحصة سيكون الطالب قادرًا على…",
                        "سؤال أو قصة قصيرة…", "المحور الأول…\nالمحور الثاني…",
                        "نشاط جماعي أو فردي…", "أسئلة ختامية وواجب…"},
                new String[]{v.getLessonName(), "", "", "", "", ""},
                null, new boolean[]{false, true, true, true, true, true},
                "حوّل لعرض بصري", new FormDone() {
                    public void done(String[] vals) {
                        java.util.ArrayList<String[]> pages = Labs.planPages(
                                vals[0], vals[1], vals[2], vals[3], vals[4], vals[5]);
                        int added = v.addPlanPages(pages);
                        v.setPlanText(vals[0] + "\nالأهداف: " + vals[1] + "\nالتمهيد: " + vals[2]
                                + "\nالمحاور: " + vals[3] + "\nالنشاط: " + vals[4]
                                + "\nالتقويم: " + vals[5]);
                        toast("اتضافت " + added + " صفحات عرض بصري لآخر الدرس");
                    }
                });
    }

    // 10) إطار ثابت + لون خلفية + روابط
    private void frameDialog(final LawhView v) {
        pickDialog("إطار ثابت — يبقى مكانه عند التحريك والتكبير وتكتب فوقه",
                new String[]{"إطار مزدوج", "إطار منقط", "أركان فقط", "إطار سميك"},
                new PickDone() {
                    public void picked(final int style) {
                        final String[] names = {"فيروزي", "أزرق", "بنفسجي", "وردي", "برتقالي", "أخضر"};
                        final int[] cols = {0xFF0E7C86, 0xFF2F6BFF, 0xFF7C5CFC, 0xFFFF2D95, 0xFFFF9100, 0xFF12A06A};
                        pickDialog("لون الإطار", names, new PickDone() {
                            public void picked(int i) {
                                v.addFrame(style, cols[i]);
                                toast("الإطار الثابت اتحط — اكتب جواه، واسحبه من حدوده لتحريكه");
                            }
                        });
                    }
                });
    }

    private void bgColorDialog(final LawhView v) {
        final String[] names = {"أبيض (افتراضي)", "كريمي", "أصفر فاتح", "أخضر فاتح", "سماوي",
                "وردي فاتح", "رمادي فاتح", "سبورة خضراء غامقة", "كحلي غامق", "لون حر برقمه…"};
        final int[] cols = {0, 0xFFFFF8E7, 0xFFFFF3C4, 0xFFE3F4E5, 0xFFE1F0FA,
                0xFFFDE7F1, 0xFFEEF1F5, 0xFF14532D, 0xFF111827, -1};
        pickDialog("لون خلفية الصفحة الحالية", names, new PickDone() {
            public void picked(int i) {
                if (cols[i] == -1) {
                    formDialog("لون حر",
                            new String[]{"رقم اللون بصيغة #RRGGBB"},
                            new String[]{"#FFF3C4"},
                            new String[]{Labs.colorHex(v.getPageBgColor() != 0 ? v.getPageBgColor() : 0xFFFFFFFF)},
                            null, null,
                            "طبّق اللون", new FormDone() {
                                public void done(String[] vals) {
                                    int c = Labs.parseColor(vals[0]);
                                    if (c == 0) { toast("رقم اللون مش مظبوط — مثال: #FFF3C4"); return; }
                                    v.setPageBgColor(c);
                                    toast("لون الخلفية اتغير ويتحفظ مع الدرس");
                                }
                            });
                } else {
                    v.setPageBgColor(cols[i]);
                    toast("لون الخلفية اتغير ويتحفظ مع الدرس");
                }
            }
        });
    }

    private java.util.ArrayList<String[]> savedLinks() {
        String stored = getSharedPreferences("lawh_links", 0).getString("links", "");
        return Labs.parseSavedLinks(stored);
    }

    private void linksDialog(final LawhView v) {
        final java.util.ArrayList<String[]> saved = savedLinks();
        java.util.ArrayList<String> items = new java.util.ArrayList<String>();
        for (int i = 0; i < Labs.LINK_PRESETS.length; i++) items.add("🔗 " + Labs.LINK_PRESETS[i][0]);
        for (int i = 0; i < saved.size(); i++) items.add("⭐ " + saved.get(i)[0]);
        items.add("➕ إضافة رابط وحفظه");
        if (!saved.isEmpty()) items.add("🗑 حذف رابط محفوظ");
        pickDialog("روابط محاكاة داخل السبورة (الإنترنت عند فتح الرابط فقط)",
                items.toArray(new String[0]), new PickDone() {
                    public void picked(int i) {
                        int presetN = Labs.LINK_PRESETS.length;
                        if (i < presetN) {
                            String[] p = Labs.LINK_PRESETS[i];
                            v.addCardAt(0.12f, 0.12f, p[1], Integer.parseInt(p[2]), p[0]);
                            toast("بطاقة الرابط على السبورة — اضغطها للفتح");
                        } else if (i < presetN + saved.size()) {
                            String[] p = saved.get(i - presetN);
                            v.addCardAt(0.12f, 0.12f, p[1], Labs.linkKind(p[1]), p[0]);
                            toast("بطاقة الرابط على السبورة — اضغطها للفتح");
                        } else if (i == presetN + saved.size()) {
                            formDialog("إضافة رابط وحفظه",
                                    new String[]{"اسم الرابط", "الرابط"},
                                    new String[]{"مثال: محاكاة الدوائر", "example.com أو https://…"},
                                    null, null, null,
                                    "احفظ وحط البطاقة", new FormDone() {
                                        public void done(String[] vals) {
                                            String name = Labs.clean(vals[0], 80);
                                            String url = Labs.normalizeUrl(vals[1]);
                                            if (name.length() == 0 || url == null) {
                                                toast("اكتب اسمًا ورابطًا صحيحًا (مثال: phet.colorado.edu)");
                                                return;
                                            }
                                            java.util.ArrayList<String[]> all = savedLinks();
                                            all.add(new String[]{name, url});
                                            getSharedPreferences("lawh_links", 0).edit()
                                                    .putString("links", Labs.serializeSavedLinks(all)).apply();
                                            v.addCardAt(0.12f, 0.12f, url, Labs.linkKind(url), name);
                                            toast("الرابط اتحفظ واتحط على السبورة");
                                        }
                                    });
                        } else {
                            final String[] names = new String[saved.size()];
                            for (int k = 0; k < names.length; k++) names[k] = saved.get(k)[0];
                            pickDialog("حذف رابط محفوظ", names, new PickDone() {
                                public void picked(int k) {
                                    java.util.ArrayList<String[]> all = savedLinks();
                                    if (k < all.size()) all.remove(k);
                                    getSharedPreferences("lawh_links", 0).edit()
                                            .putString("links", Labs.serializeSavedLinks(all)).apply();
                                    toast("الرابط اتحذف من المحفوظة");
                                }
                            });
                        }
                    }
                });
    }

    // ---------- تشجيع ----------
    @Override
    public void onCelebrateSound(final int kind) {
        if (kind >= 20 && kind <= 25) speakCheer(kind - 20);
        else SoundFx.play(kind);
    }

    // نطق كلمات التشجيع بصوت الجهاز المحلي (من غير إنترنت): أحسنت/ممتاز/برافو/رائع/عاش/ممتاز جدًا
    private void initTts() {
        try {
            tts = new android.speech.tts.TextToSpeech(this, new android.speech.tts.TextToSpeech.OnInitListener() {
                public void onInit(final int status) {
                    runOnUiThread(new Runnable() {
                        public void run() {
                            ttsReady = (status == android.speech.tts.TextToSpeech.SUCCESS && tts != null);
                            ttsArabic = false;
                            if (ttsReady) {
                                java.util.Locale[] tries = {new java.util.Locale("ar", "EG"),
                                        new java.util.Locale("ar")};
                                for (int i = 0; i < tries.length && !ttsArabic; i++) {
                                    try {
                                        int avail = tts.isLanguageAvailable(tries[i]);
                                        if (avail >= android.speech.tts.TextToSpeech.LANG_AVAILABLE) {
                                            int set = tts.setLanguage(tries[i]);
                                            ttsArabic = set >= android.speech.tts.TextToSpeech.LANG_AVAILABLE;
                                        }
                                    } catch (Throwable t) { }
                                }
                                try {
                                    tts.setPitch(1.18f);
                                    tts.setSpeechRate(0.92f);
                                } catch (Throwable t) { }
                            }
                            if (pendingCheer >= 0) {
                                int c = pendingCheer;
                                pendingCheer = -1;
                                speakCheer(c);
                            }
                        }
                    });
                }
            });
        } catch (Throwable t) {
            ttsReady = false;
        }
    }

    private void speakCheer(int idx) {
        String[] ar = {"أحسنت!", "ممتاز!", "برافو!", "رائع!", "عاش!", "ممتاز جدًا!"};
        String[] en = {"Well done!", "Excellent!", "Bravo!", "Wonderful!", "Great job!", "Outstanding!"};
        if (idx < 0 || idx >= ar.length) idx = 0;
        // فرقعة قصيرة كتنبيه فوري قبل النطق من غير ما تغطي على الكلمة
        SoundFx.play(30);
        if (!ttsReady) {
            pendingCheer = idx;
            if (tts == null) initTts();
            return;
        }
        try {
            if (Strings.english) {
                tts.setLanguage(java.util.Locale.US);
                tts.speak(en[idx], android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "lawh-cheer");
                return;
            }
            if (!ttsArabic) {
                SoundFx.play(34);
                if (!ttsWarned) {
                    ttsWarned = true;
                    toast(Strings.tr("صوت النطق العربي مش متاح على الجهاز — فعّل صوت عربي من إعدادات تحويل النص إلى كلام"));
                }
                return;
            }
            tts.setLanguage(new java.util.Locale("ar", "EG"));
            tts.setPitch(1.18f);
            tts.setSpeechRate(0.92f);
            tts.speak(ar[idx], android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "lawh-cheer");
        } catch (Throwable t) {
            SoundFx.play(34);
        }
    }

    // أصوات تشجيع مولّدة محليًا بجودة عالية (44.1kHz ستيريو مع صدى خفيف، من غير ملفات أو إنترنت):
    // تسقيف جمهور حقيقي الطابع، فرقعة بلونة، بريق نجوم، فانفير كأس وميدالية، وأصوات كل ملصق وختم.
    static class SoundFx {
        static final int RATE = 44100;
        private static android.media.AudioTrack cur;
        private static final java.util.Random R = new java.util.Random();

        static synchronized void stopCur() {
            try { if (cur != null) { cur.stop(); cur.release(); } } catch (Throwable t) { }
            cur = null;
        }

        static void play(final int kind) {
            new Thread(new Runnable() {
                public void run() {
                    try {
                        short[] pcm = gen(kind);
                        if (pcm == null) return;
                        android.media.AudioTrack t = null;
                        synchronized (SoundFx.class) {
                            stopCur();
                            t = new android.media.AudioTrack(AudioManager.STREAM_MUSIC, RATE,
                                    android.media.AudioFormat.CHANNEL_OUT_STEREO,
                                    android.media.AudioFormat.ENCODING_PCM_16BIT,
                                    pcm.length * 2, android.media.AudioTrack.MODE_STATIC);
                            t.write(pcm, 0, pcm.length);
                            cur = t;
                            t.play();
                        }
                        Thread.sleep(pcm.length * 1000L / (RATE * 2) + 350);
                        synchronized (SoundFx.class) {
                            try { if (cur == t) { cur.release(); cur = null; } } catch (Throwable e) { }
                        }
                    } catch (Throwable e) { }
                }
            }).start();
        }

        // ----- أدوات صوتية -----
        // تصفيقة يد واحدة: نبضات متتالية سريعة (صدى راحة اليد) + جسم منخفض خفيف
        static void clap(float[] b, float t, float amp) {
            float[] offs = {0f, 0.007f, 0.015f, 0.026f};
            float[] gains = {1f, 0.72f, 0.5f, 0.32f};
            float lpF = 0.32f + R.nextFloat() * 0.25f;
            for (int k = 0; k < offs.length; k++) {
                int s = (int) ((t + offs[k]) * RATE);
                int len = (int) (0.055f * RATE);
                float lp = 0, hpPrev = 0, xPrev = 0;
                float dec = RATE * (0.0045f + R.nextFloat() * 0.003f);
                for (int i = 0; i < len && s + i < b.length; i++) {
                    float x = R.nextFloat() * 2f - 1f;
                    lp += lpF * (x - lp);
                    float hp = lp - xPrev + 0.92f * hpPrev;
                    xPrev = lp; hpPrev = hp;
                    float env = (float) Math.exp(-i / dec);
                    b[s + i] += hp * env * amp * gains[k] * 1.5f;
                }
            }
            int s = (int) (t * RATE), len = (int) (0.07f * RATE);
            float f = 150f + R.nextFloat() * 70f;
            for (int i = 0; i < len && s + i < b.length; i++) {
                float tt = i / (float) RATE;
                b[s + i] += (float) Math.sin(2 * Math.PI * f * tt) * (float) Math.exp(-tt * 55) * amp * 0.35f;
            }
        }

        // جمهور بيصفق بإيقاع: مجموعات تصفيق متقاربة مع هتاف خفيف
        static void crowd(float[] b, float t0, float t1, float amp) {
            for (float t = t0; t < t1; t += 0.0035f) {
                float p = (t - t0) / Math.max(0.01f, t1 - t0);
                float env = (float) Math.pow(Math.sin(Math.PI * Math.min(1f, p * 1.04f)), 0.65);
                if (R.nextFloat() < 0.62f * env)
                    clap(b, t + R.nextFloat() * 0.012f, amp * (0.35f + R.nextFloat() * 0.75f));
            }
            voice(b, t0 + 0.12f, 0.85f, 320f, amp * 0.10f);
            voice(b, t0 + 0.45f, 0.8f, 405f, amp * 0.09f);
            voice(b, t0 + 0.85f, 0.95f, 355f, amp * 0.08f);
            voice(b, t0 + 1.35f, 0.8f, 440f, amp * 0.07f);
        }

        static void voice(float[] b, float t, float dur, float f0, float amp) {
            int s = (int) (t * RATE), len = (int) (dur * RATE);
            float[] fm = {730f, 1090f, 2440f};
            double ph = 0;
            for (int i = 0; i < len && s + i < b.length; i++) {
                float tt = i / (float) RATE;
                float f = f0 * (1f + 0.22f * (tt / dur)) * (1f + 0.012f * (float) Math.sin(2 * Math.PI * 5.5 * tt));
                ph += 2 * Math.PI * f / RATE;
                float v = 0;
                for (int h = 1; h <= 16; h++) {
                    float fh = f * h, g = 0;
                    for (int k = 0; k < 3; k++) {
                        float dd = (fh - fm[k]) / (210f + 160f * k);
                        g += (float) Math.exp(-dd * dd) / (k + 1f);
                    }
                    v += g * (float) Math.sin(ph * h) / h;
                }
                float env = (float) Math.min(1.0, tt / 0.07) * (float) Math.pow(Math.max(0, 1 - tt / dur), 0.8);
                b[s + i] += v * env * amp;
            }
        }

        static void bell(float[] b, float t, float dur, float f, float amp) {
            int s = (int) (t * RATE), len = (int) (dur * RATE);
            float[] ratio = {1f, 2.02f, 2.94f, 4.20f, 5.43f};
            float[] gain = {1f, 0.55f, 0.32f, 0.16f, 0.08f};
            for (int i = 0; i < len && s + i < b.length; i++) {
                float tt = i / (float) RATE;
                float env = (float) Math.min(1.0, tt / 0.003) * (float) Math.exp(-tt * 4.2);
                float v = 0;
                for (int h = 0; h < ratio.length; h++)
                    v += gain[h] * (float) Math.sin(2 * Math.PI * f * ratio[h] * tt + h * 0.7f)
                            * (float) Math.exp(-tt * h * 2.2);
                b[s + i] += v * env * amp;
            }
        }

        static void marimba(float[] b, float t, float dur, float f, float amp) {
            int s = (int) (t * RATE), len = (int) (dur * RATE);
            for (int i = 0; i < len && s + i < b.length; i++) {
                float tt = i / (float) RATE;
                float env = (float) Math.min(1.0, tt / 0.004) * (float) Math.exp(-tt * 7.5);
                float v = (float) Math.sin(2 * Math.PI * f * tt)
                        + 0.28f * (float) Math.sin(2 * Math.PI * f * 3.9f * tt) * (float) Math.exp(-tt * 22)
                        + 0.10f * (float) Math.sin(2 * Math.PI * f * 9.2f * tt) * (float) Math.exp(-tt * 45);
                b[s + i] += v * env * amp;
            }
        }

        static void boom(float[] b, float t, float amp) {
            int s = (int) (t * RATE), len = (int) (0.95f * RATE);
            float y = 0;
            for (int i = 0; i < len && s + i < b.length; i++) {
                float tt = i / (float) RATE;
                float x = R.nextFloat() * 2f - 1f;
                y += 0.07f * (x - y);
                float env = (float) Math.exp(-tt * 5.2);
                float low = (float) Math.sin(2 * Math.PI * (58f - 22f * tt) * tt) * (float) Math.exp(-tt * 6.5);
                b[s + i] += (y * 2.4f * env + low) * amp;
            }
        }

        static void crackles(float[] b, float t0, float t1, int n, float amp) {
            for (int i = 0; i < n; i++) {
                float t = t0 + R.nextFloat() * (t1 - t0);
                int s = (int) (t * RATE);
                int len = (int) (0.008f * RATE);
                for (int k = 0; k < len && s + k < b.length; k++)
                    b[s + k] += (R.nextFloat() * 2f - 1f) * (float) Math.exp(-k / (RATE * 0.0014f))
                            * amp * (0.3f + R.nextFloat());
            }
        }

        static void sweep(float[] b, float t, float dur, float f1, float f2, float amp) {
            int s = (int) (t * RATE), len = (int) (dur * RATE);
            double ph = 0;
            for (int i = 0; i < len && s + i < b.length; i++) {
                float p = i / (float) len;
                float f = f1 + (f2 - f1) * p * p;
                ph += 2 * Math.PI * f / RATE;
                b[s + i] += (float) Math.sin(ph) * amp * (1f - 0.5f * p) * (float) Math.min(1.0, p * 20);
            }
        }

        // فرقعة بلونة مقنعة: صدمة حادة + اهتزاز غشاء المطاط بينزل بسرعة + هواء خارج
        static void pop(float[] b, float t, float amp) {
            int s = (int) (t * RATE), len = (int) (0.34f * RATE);
            double ph = 0;
            float lp = 0;
            for (int i = 0; i < len && s + i < b.length; i++) {
                float tt = i / (float) RATE;
                float f = 980f * (float) Math.exp(-tt * 26f) + 165f;
                ph += 2 * Math.PI * f / RATE;
                float membrane = (float) Math.sin(ph) * (float) Math.exp(-tt * 30f);
                float noise = (R.nextFloat() * 2f - 1f) * (float) Math.exp(-tt * 260f);
                lp += 0.18f * ((R.nextFloat() * 2f - 1f) - lp);
                float air = lp * (float) Math.exp(-tt * 34f) * 0.8f;
                float squeak = (float) Math.sin(2 * Math.PI * (2400f - 900f * tt) * tt)
                        * (float) Math.exp(-tt * 70f) * 0.18f;
                b[s + i] += (noise * 1.15f + membrane * 0.95f + air + squeak) * amp;
            }
        }

        static void brass(float[] b, float t, float dur, float f, float amp) {
            int s = (int) (t * RATE), len = (int) (dur * RATE);
            for (int i = 0; i < len && s + i < b.length; i++) {
                float tt = i / (float) RATE;
                float att = (float) Math.min(1.0, tt / 0.045);
                float rel = (float) Math.min(1.0, (dur - tt) / 0.07);
                float bright = 0.38f + 0.62f * att;
                float v = 0, ff = f * (1f + 0.004f * (float) Math.sin(2 * Math.PI * 5.2 * tt));
                for (int h = 1; h <= 12; h++)
                    v += (float) Math.sin(2 * Math.PI * ff * h * tt) * (float) Math.pow(bright, h - 1) / h;
                b[s + i] += v * att * Math.max(0, rel) * amp;
            }
        }

        static void drum(float[] b, float t, float amp) {
            int s = (int) (t * RATE), len = (int) (0.22f * RATE);
            for (int i = 0; i < len && s + i < b.length; i++) {
                float tt = i / (float) RATE;
                float f = 150f * (float) Math.exp(-tt * 18f) + 62f;
                b[s + i] += (float) Math.sin(2 * Math.PI * f * tt) * (float) Math.exp(-tt * 16f) * amp;
            }
        }

        static void whistle(float[] b, float t, float dur, float f, float amp) {
            int s = (int) (t * RATE), len = (int) (dur * RATE);
            double ph = 0;
            for (int i = 0; i < len && s + i < b.length; i++) {
                float tt = i / (float) RATE;
                float ff = f * (1f + 0.028f * (float) Math.sin(2 * Math.PI * 36 * tt));
                ph += 2 * Math.PI * ff / RATE;
                float trill = 0.65f + 0.35f * (float) Math.sin(2 * Math.PI * 36 * tt + 1);
                float env = (float) Math.min(1.0, tt / 0.02) * (float) Math.min(1.0, (dur - tt) / 0.05);
                b[s + i] += ((float) Math.sin(ph) + 0.22f * (float) Math.sin(ph * 2)
                        + 0.10f * (R.nextFloat() - 0.5f)) * trill * env * amp;
            }
        }

        static void whoosh(float[] b, float t, float dur, float amp) {
            int s = (int) (t * RATE), len = (int) (dur * RATE);
            float lp = 0;
            for (int i = 0; i < len && s + i < b.length; i++) {
                float p = i / (float) len;
                float cutoff = 0.03f + 0.5f * (float) Math.sin(Math.PI * p);
                lp += cutoff * ((R.nextFloat() * 2f - 1f) - lp);
                float env = (float) Math.sin(Math.PI * Math.min(1f, p));
                b[s + i] += lp * env * amp * 1.7f;
            }
        }

        static void bounce(float[] b, float t, float amp) {
            int s = (int) (t * RATE), len = (int) (0.42f * RATE);
            double ph = 0;
            for (int i = 0; i < len && s + i < b.length; i++) {
                float tt = i / (float) RATE;
                float f = 260f + 620f * (float) Math.sin(Math.PI * Math.min(1f, tt / 0.34f));
                ph += 2 * Math.PI * f / RATE;
                float env = (float) Math.exp(-tt * 5.5f) * (float) Math.min(1.0, tt / 0.01);
                b[s + i] += ((float) Math.sin(ph) + 0.25f * (float) Math.sin(ph * 2)) * env * amp;
            }
        }

        static void partyHorn(float[] b, float t, float amp) {
            int s = (int) (t * RATE), len = (int) (0.75f * RATE);
            double ph = 0;
            for (int i = 0; i < len && s + i < b.length; i++) {
                float tt = i / (float) RATE;
                float f = 415f + 330f * Math.min(1f, tt / 0.28f);
                ph += 2 * Math.PI * f / RATE;
                float v = 0;
                for (int h = 1; h <= 7; h++) v += (float) Math.sin(ph * h) / (h * 1.35f);
                float env = (float) Math.min(1.0, tt / 0.02) * (float) Math.min(1.0, (0.75f - tt) / 0.12f);
                b[s + i] += v * env * (0.75f + 0.25f * (float) Math.sin(2 * Math.PI * 48 * tt)) * amp;
            }
        }

        static void sparkle(float[] b, float t, float amp) {
            float[] sc = {1318f, 1568f, 2093f, 2637f, 3136f, 4186f};
            for (int i = 0; i < 10; i++)
                bell(b, t + i * 0.07f + R.nextFloat() * 0.03f, 0.65f,
                        sc[Math.min(sc.length - 1, i / 2)], amp * 0.30f);
        }

        static void fanfare(float[] b, float t, float amp, boolean big) {
            brass(b, t, 0.20f, 392f, amp * 0.42f);
            brass(b, t + 0.22f, 0.20f, 523f, amp * 0.42f);
            brass(b, t + 0.44f, 0.20f, 659f, amp * 0.42f);
            brass(b, t + 0.66f, big ? 0.95f : 0.65f, 784f, amp * 0.52f);
            brass(b, t + 0.66f, big ? 0.95f : 0.65f, 523f, amp * 0.30f);
            brass(b, t + 0.66f, big ? 0.95f : 0.65f, 659f, amp * 0.30f);
            drum(b, t, amp * 0.55f); drum(b, t + 0.22f, amp * 0.5f);
            drum(b, t + 0.44f, amp * 0.55f); drum(b, t + 0.66f, amp * 0.7f);
            if (big) crowd(b, t + 0.75f, t + 2.6f, amp * 0.55f);
        }

        // صدى قاعة خفيف + ستيريو واسع + تطبيع ناعم
        static short[] finish(float[] b) {
            int d1 = (int) (0.085f * RATE), d2 = (int) (0.137f * RATE), d3 = (int) (0.211f * RATE);
            for (int i = 0; i < b.length; i++) {
                float v = b[i];
                if (i > d1) v += b[i - d1] * 0.16f;
                if (i > d2) v += b[i - d2] * 0.11f;
                if (i > d3) v += b[i - d3] * 0.07f;
                b[i] = v;
            }
            float mx = 0.001f;
            for (int i = 0; i < b.length; i++) mx = Math.max(mx, Math.abs(b[i]));
            float g = 0.92f / mx;
            short[] o = new short[b.length * 2];
            int fade = Math.min(900, b.length);
            int delay = (int) (0.011f * RATE);
            for (int i = 0; i < b.length; i++) {
                float l = b[i] * g;
                float r = ((i > delay) ? b[i - delay] : b[i]) * g * 0.94f;
                if (i > b.length - fade) {
                    float f = (b.length - i) / (float) fade;
                    l *= f; r *= f;
                }
                l = (float) Math.tanh(l * 1.12f);
                r = (float) Math.tanh(r * 1.12f);
                o[i * 2] = (short) Math.max(-32767, Math.min(32767, (int) (l * 32767)));
                o[i * 2 + 1] = (short) Math.max(-32767, Math.min(32767, (int) (r * 32767)));
            }
            return o;
        }

        static short[] gen(int kind) {
            float dur;
            switch (kind) {
                case 0: dur = 3.4f; break;
                case 2: dur = 3.6f; break;
                case 3: dur = 2.8f; break;
                case 6: dur = 3.2f; break;
                case 30: dur = 0.55f; break;
                case 31: case 32: case 33: case 37: dur = 1.25f; break;
                case 34: case 35: case 38: case 39: dur = 1.9f; break;
                case 8: dur = 3.2f; break;
                default: dur = 2.5f; break;
            }
            float[] b = new float[(int) (dur * RATE)];
            if (kind == 0) {                       // تصفيق جمهور + هتاف
                crowd(b, 0.02f, 3.05f, 0.85f);
            } else if (kind == 1) {                // نجوم متلألئة
                sparkle(b, 0.02f, 0.9f);
                sparkle(b, 0.85f, 0.65f);
                marimba(b, 1.55f, 0.8f, 1046f, 0.35f);
            } else if (kind == 2) {                // ألعاب نارية
                sweep(b, 0.0f, 0.85f, 520f, 2300f, 0.20f); boom(b, 0.9f, 0.95f); crackles(b, 0.95f, 2.1f, 80, 0.5f);
                sweep(b, 1.25f, 0.65f, 620f, 2100f, 0.18f); boom(b, 1.95f, 0.85f); crackles(b, 2.0f, 3.3f, 70, 0.45f);
                crowd(b, 2.15f, 3.35f, 0.35f);
            } else if (kind == 3) {                // بلالين: فرقعات متتابعة + تصفيق خفيف
                pop(b, 0.05f, 0.95f); pop(b, 0.42f, 0.75f); pop(b, 0.68f, 0.9f);
                pop(b, 1.18f, 0.7f); pop(b, 1.42f, 0.88f); pop(b, 1.95f, 0.8f);
                crowd(b, 1.55f, 2.65f, 0.38f);
            } else if (kind == 4) {                // قلوب: ماريمبا دافئة
                float[] n = {523f, 659f, 784f, 1046f, 880f, 1046f, 1318f};
                for (int i = 0; i < n.length; i++) marimba(b, i * 0.21f, 1.0f, n[i], 0.48f);
            } else if (kind == 5) {                // كونفتي: بوق حفلات + فرقعة + تصفيق
                pop(b, 0.04f, 0.95f);
                partyHorn(b, 0.16f, 0.62f);
                crackles(b, 0.85f, 1.9f, 55, 0.32f);
                crowd(b, 0.95f, 2.35f, 0.42f);
            } else if (kind == 6) {                // برافو/كأس احتفال
                fanfare(b, 0.02f, 0.95f, true);
            } else if (kind == 7) {                // صافرة + تصفيق
                whistle(b, 0.04f, 0.24f, 2650f, 0.42f);
                whistle(b, 0.38f, 0.24f, 2650f, 0.42f);
                whistle(b, 0.76f, 0.85f, 2820f, 0.44f);
                crowd(b, 1.55f, 2.4f, 0.45f);
            } else if (kind == 8) {                // كأس
                fanfare(b, 0.02f, 1.0f, true);
                sparkle(b, 0.72f, 0.55f);
            } else if (kind == 9 || kind == 38) {  // ميدالية: رنين عملات
                bell(b, 0.02f, 0.9f, 1568f, 0.42f);
                bell(b, 0.16f, 0.9f, 2093f, 0.42f);
                bell(b, 0.32f, 1.1f, 2637f, 0.46f);
                marimba(b, 0.55f, 0.8f, 1046f, 0.35f);
                crowd(b, 0.75f, 1.8f, 0.32f);
            } else if (kind == 30) {               // فرقعة بلونة واحدة
                pop(b, 0.02f, 1.05f);
            } else if (kind == 31) {               // بريق نجمة/ملصق
                sparkle(b, 0.02f, 0.95f);
            } else if (kind == 32) {               // صح/فكرة: رنين نجاح
                marimba(b, 0.02f, 0.8f, 784f, 0.5f);
                marimba(b, 0.16f, 0.9f, 1046f, 0.52f);
                bell(b, 0.34f, 0.9f, 1568f, 0.30f);
            } else if (kind == 33) {               // قلب
                marimba(b, 0.02f, 0.9f, 659f, 0.48f);
                marimba(b, 0.20f, 0.9f, 880f, 0.48f);
                marimba(b, 0.40f, 1.0f, 1046f, 0.44f);
            } else if (kind == 34) {               // حفلة ملصق
                pop(b, 0.03f, 0.95f);
                partyHorn(b, 0.14f, 0.58f);
                crowd(b, 0.8f, 1.8f, 0.4f);
            } else if (kind == 35) {               // نار/صاروخ
                whoosh(b, 0.02f, 0.95f, 0.85f);
                pop(b, 0.95f, 0.65f);
                sparkle(b, 1.02f, 0.5f);
            } else if (kind == 37) {               // قفزة مرحة لوجه/إبهام
                bounce(b, 0.02f, 0.75f);
                marimba(b, 0.38f, 0.7f, 880f, 0.4f);
                marimba(b, 0.52f, 0.8f, 1174f, 0.4f);
            } else if (kind == 39) {               // تاج
                fanfare(b, 0.02f, 0.85f, false);
                sparkle(b, 0.7f, 0.6f);
            } else {
                sparkle(b, 0.02f, 0.8f);
            }
            return finish(b);
        }
    }

    // ---------- عجلة الطلاب ----------
    @Override
    public void onWheel(final LawhView v) {
        final android.content.SharedPreferences sp = getSharedPreferences("lawh", 0);
        final EditText in = new EditText(this);
        in.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        in.setMinLines(5);
        in.setText(sp.getString("names", "أحمد\nسارة\nمحمد\nمريم\nيوسف\nنور"));
        new AlertDialog.Builder(this)
                .setTitle(Strings.tr("أسماء الطلاب (اسم في كل سطر)"))
                .setView(in)
                .setPositiveButton(Strings.tr("لُف العجلة"), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        String txt = in.getText().toString();
                        sp.edit().putString("names", txt).apply();
                        String[] names = txt.split("\n");
                        java.util.ArrayList<String> list = new java.util.ArrayList<String>();
                        for (int i = 0; i < names.length; i++) if (names[i].trim().length() > 0) list.add(names[i].trim());
                        if (list.isEmpty()) { toast(Strings.tr("اكتب اسم واحد على الأقل")); return; }
                        spinWheel(list, v);
                    }
                })
                .setNegativeButton(Strings.tr("إلغاء"), null).show();
    }

    private void spinWheel(java.util.ArrayList<String> names, final LawhView board0) {
        final android.widget.LinearLayout box = new android.widget.LinearLayout(this);
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        box.setBackgroundColor(android.graphics.Color.WHITE);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad, pad, pad);

        final WheelView wv = new WheelView(this, names);
        int wh = (int) (200 * getResources().getDisplayMetrics().density);
        box.addView(wv, new android.widget.LinearLayout.LayoutParams(-1, wh));

        final android.widget.TextView result = new android.widget.TextView(this);
        result.setText("اضغط «لف تاني»");
        result.setTextSize(20);
        result.setTextColor(android.graphics.Color.rgb(14, 124, 134));
        result.setGravity(android.view.Gravity.CENTER);
        android.widget.LinearLayout.LayoutParams rlp = new android.widget.LinearLayout.LayoutParams(-1, -2);
        rlp.topMargin = (int) (6 * getResources().getDisplayMetrics().density);
        box.addView(result, rlp);

        final android.widget.CheckBox auto = new android.widget.CheckBox(this);
        auto.setText("بدون تكرار (يشيل الفايز تلقائي)");
        box.addView(auto);
        final android.widget.TextView hist = new android.widget.TextView(this);
        hist.setTextSize(13);
        hist.setTextColor(android.graphics.Color.rgb(90, 100, 110));
        box.addView(hist);
        final StringBuilder hs = new StringBuilder();
        final java.util.ArrayList<String> won = new java.util.ArrayList<String>();
        android.widget.LinearLayout row = new android.widget.LinearLayout(this);
        row.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        android.widget.Button bBoard = new android.widget.Button(this);
        bBoard.setText("اكتب الفايز على السبورة");
        android.widget.Button bShuf = new android.widget.Button(this);
        bShuf.setText("اخلط الأسماء");
        row.addView(bBoard, new android.widget.LinearLayout.LayoutParams(0, -2, 1));
        row.addView(bShuf, new android.widget.LinearLayout.LayoutParams(0, -2, 1));
        box.addView(row);
        bBoard.setOnClickListener(new View.OnClickListener() {
            public void onClick(View x) {
                String w0 = wv.getWinner();
                if (w0.length() == 0) { toast(Strings.tr("لف العجلة الأول")); return; }
                board0.addTextAt(0.5f, 0.2f, w0, 48);
                toast(Strings.tr("اتكتب على السبورة"));
            }
        });
        bShuf.setOnClickListener(new View.OnClickListener() {
            public void onClick(View x) { wv.shuffleNames(); }
        });
        wv.onResult = new Runnable() {
            public void run() {
                String w0 = wv.getWinner();
                result.setText(w0);
                won.add(w0);
                hist.setText("اللي طلعوا قبل كده: " + android.text.TextUtils.join("، ", won) + "  |  فاضل: " + wv.count());
                if (auto.isChecked()) wv.removeWinnerLater();
            }
        };
        wv.setOnClickListener(new View.OnClickListener() {
            public void onClick(View x) { if (!wv.isSpinning()) { result.setText("بيلف…"); wv.spin(); } }
        });

        android.app.AlertDialog.Builder b = new android.app.AlertDialog.Builder(this);
        b.setTitle(Strings.tr("عجلة الطالب"));
        b.setView(box);
        b.setPositiveButton(Strings.tr("لف تاني"), null);
        b.setNeutralButton(Strings.tr("شيل الفايز"), null);
        b.setNegativeButton(Strings.tr("إغلاق"), null);
        final android.app.AlertDialog dlg = b.create();
        dlg.setCanceledOnTouchOutside(true);
        dlg.show();
        // «لف تاني» من غير ما يقفل النافذة
        dlg.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                result.setText("بيلف…");
                wv.spin();
            }
        });
        dlg.getButton(android.app.AlertDialog.BUTTON_NEUTRAL).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (wv.removeWinner()) { result.setText("بيلف…"); wv.spin(); }
                else toast(Strings.tr("لازم يفضل اسمين على الأقل (ولف العجلة الأول)"));
            }
        });
        wv.spin();
    }

    // ---------- آية (نص القرآن كامل مضمّن في التطبيق) ----------
    static class QuranData {
        static volatile boolean loaded = false;
        static volatile boolean loading = false;
        static volatile boolean failed = false;
        static String[] names;
        static String[][] verses;

        static synchronized void load(android.content.Context c) {
            if (loaded) return;
            loading = true;
            try { loadInner(c); } finally { loading = false; }
        }

        // تحميل خلفي صريح: الـUI ما بيستناش قفل التحميل أبدًا (#H3)
        static void loadAsync(final android.content.Context c) {
            if (loaded || loading) return;
            new Thread(new Runnable() {
                public void run() { try { load(c); } catch (Throwable t) { } }
            }).start();
        }

        private static void loadInner(android.content.Context c) {
            try {
                java.io.InputStream in = c.getAssets().open("quran.json");
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                in.close();
                org.json.JSONObject root = new org.json.JSONObject(new String(bo.toByteArray(), "UTF-8"));
                org.json.JSONArray arr = root.getJSONArray("s");
                names = new String[arr.length()];
                verses = new String[arr.length()][];
                for (int i = 0; i < arr.length(); i++) {
                    org.json.JSONObject so = arr.getJSONObject(i);
                    names[i] = so.getString("n");
                    org.json.JSONArray vs = so.getJSONArray("v");
                    verses[i] = new String[vs.length()];
                    for (int k = 0; k < vs.length(); k++) verses[i][k] = vs.getString(k);
                }
                loaded = true;
                failed = false;
            } catch (Exception e) { loaded = false; failed = true; }
        }
    }

    @Override
    public void onAyah(LawhView v) {
        if (!QuranData.loaded) {
            if (QuranData.failed) { toast(Strings.tr("نص القرآن ما اتحمّلش — أعد تشغيل البرنامج")); return; }
            QuranData.loadAsync(getApplicationContext());
            toast(Strings.tr("نص القرآن لسه بيتحمّل… جرّب تاني بعد ثواني"));
            return;
        }
        showAyahPicker();
    }

    private void showAyahPicker() {
        new AlertDialog.Builder(this)
                .setTitle(Strings.tr("اختار السورة"))
                .setItems(QuranData.names, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, final int surah) {
                        final int total = QuranData.verses[surah].length;
                        int pad = (int) (14 * getResources().getDisplayMetrics().density);
                        android.widget.LinearLayout box = new android.widget.LinearLayout(MainActivity.this);
                        box.setOrientation(android.widget.LinearLayout.VERTICAL);
                        box.setPadding(pad, pad, pad, pad);
                        final EditText from = new EditText(MainActivity.this);
                        from.setInputType(InputType.TYPE_CLASS_NUMBER);
                        from.setHint((Strings.english ? "From verse (1 to " : "من آية (١ إلى ") + total + ")");
                        final EditText to = new EditText(MainActivity.this);
                        to.setInputType(InputType.TYPE_CLASS_NUMBER);
                        to.setHint(Strings.tr("إلى آية (اختياري — لآية واحدة سيبها فاضية)"));
                        final android.widget.CheckBox bas = new android.widget.CheckBox(MainActivity.this);
                        bas.setText("أضف البسملة قبل الآيات");
                        final android.widget.CheckBox head = new android.widget.CheckBox(MainActivity.this);
                        head.setText("اكتب اسم السورة كعنوان");
                        box.addView(from);
                        box.addView(to);
                        if (surah != 0 && surah != 8) box.addView(bas);
                        box.addView(head);
                        new AlertDialog.Builder(MainActivity.this)
                                .setTitle(QuranData.names[surah])
                                .setView(box)
                                .setPositiveButton(Strings.tr("حط الآيات"), new DialogInterface.OnClickListener() {
                                    public void onClick(DialogInterface dd, int w) {
                                        int a = 0, b = 0;
                                        try { a = Integer.parseInt(from.getText().toString().trim()); } catch (Exception e) { }
                                        String ts = to.getText().toString().trim();
                                        if (ts.length() == 0) b = a;
                                        else { try { b = Integer.parseInt(ts); } catch (Exception e) { b = 0; } }
                                        if (a < 1 || a > total || b < a || b > total) {
                                            toast((Strings.english ? "Wrong verse number — surah has " : "رقم الآية غلط — السورة فيها ") + total + (Strings.english ? " verses" : " آية"));
                                            return;
                                        }
                                        if (b - a + 1 > 40) { toast(Strings.tr("الحد الأقصى ٤٠ آية في المرة")); return; }
                                        StringBuilder sb = new StringBuilder();
                                        if (head.isChecked()) sb.append("سورة ").append(QuranData.names[surah]).append("\n");
                                        if (bas.isChecked() && surah != 0 && surah != 8) sb.append(QuranData.verses[0][0]).append("\n");
                                        for (int k = a; k <= b; k++) {
                                            sb.append(QuranData.verses[surah][k - 1]);
                                            if (b > a) sb.append(" ﴿").append(arabicDigits(k)).append("﴾ ");
                                        }
                                        sb.append("\n﴿ ").append(QuranData.names[surah]).append(" : ");
                                        if (a == b) sb.append(a); else sb.append(a).append("-").append(b);
                                        sb.append(" ﴾");
                                        // حجم الآيات يتظبط حسب الطول عشان تيجي مقروءة (وتقدر تكبّرها/تصغّرها بعد كده)
                                        float vsz = Math.max(20f, Math.min(34f, 36f - sb.length() / 22f));
                                        board.addTextAt(0.92f, 0.10f, sb.toString(), vsz);
                                        toast(Strings.tr("الآيات اتحطت على الصفحة"));
                                    }
                                })
                                .setNegativeButton(Strings.tr("إلغاء"), null).show();
                    }
                })
                .show();
    }

    private static String arabicDigits(int n) {
        String s = String.valueOf(n);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) sb.append((char) ('\u0660' + (s.charAt(i) - '0')));
        return sb.toString();
    }

    @Override
    public void onEditText(final int index) {
        String cur = board.getTextAt(index);
        final EditText in = new EditText(this);
        in.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        in.setText(cur);
        new AlertDialog.Builder(this)
                .setTitle(Strings.tr("تعديل النص"))
                .setView(in)
                .setPositiveButton(Strings.tr("تم"), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { board.setTextAt(index, in.getText().toString()); }
                })
                .setNegativeButton(Strings.tr("إلغاء"), null).show();
    }

    private void rename() {
        final EditText in = new EditText(this);
        in.setInputType(InputType.TYPE_CLASS_TEXT);
        in.setText(board.getLessonName());
        new AlertDialog.Builder(this)
                .setTitle(Strings.tr("اسم الدرس"))
                .setView(in)
                .setPositiveButton(Strings.tr("تم"), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        board.setLessonName(in.getText().toString().trim());
                    }
                })
                .setNegativeButton(Strings.tr("إلغاء"), null)
                .show();
    }

    // عجلة الطلاب المرسومة بالكود
    static class WheelView extends View {
        private final java.util.ArrayList<String> names;
        private float angle = 0;
        private float speed = 0;
        private boolean spinning = false;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
        private String winner = null;
        private int winnerIndex = -1;
        Runnable onResult;

        String getWinner() { return winner == null ? "" : winner; }
        boolean isSpinning() { return spinning; }
        int count() { return names.size(); }
        private boolean removeLater = false;
        void removeWinnerLater() { removeLater = true; }
        void shuffleNames() { if (!spinning) { java.util.Collections.shuffle(names); winner = null; winnerIndex = -1; invalidate(); } }

        boolean removeWinner() {
            if (winnerIndex < 0 || winnerIndex >= names.size() || names.size() <= 2) return false;
            names.remove(winnerIndex);
            winner = null;
            winnerIndex = -1;
            return true;
        }

        WheelView(android.content.Context c, java.util.ArrayList<String> n) {
            super(c);
            names = n;
            tp.setColor(Color.rgb(27, 36, 48));
            tp.setTextAlign(Paint.Align.CENTER);
            tp.setTypeface(android.graphics.Typeface.create(android.graphics.Typeface.SANS_SERIF, android.graphics.Typeface.BOLD));
        }

        void spin() {
            if (removeLater && winnerIndex >= 0 && names.size() > 2) { names.remove(winnerIndex); }
            removeLater = false;
            speed = 22f + (float) Math.random() * 14f;
            spinning = true;
            winner = null;
            winnerIndex = -1;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            float cx = w / 2f, cy = h / 2f + h * 0.05f;
            float r = Math.min(w, h) * 0.34f;
            int n = names.size();
            int[] cols = new int[]{0xFF0E7C86, 0xFFE2A03C, 0xFFC0392B, 0xFF2F6BFF, 0xFF12A06A, 0xFF7C5CFC, 0xFFD6336C, 0xFF5C7080};
            float sweep = 360f / n;
            for (int i = 0; i < n; i++) {
                int ci = i % cols.length;
                if (n % cols.length == 1 && i == n - 1 && ci == 0) ci = 3;
                p.setColor(cols[ci]);
                c.drawArc(cx - r, cy - r, cx + r, cy + r, angle + i * sweep, sweep, true, p);
            }
            // إبراز القطاع الفايز
            if (!spinning && winner != null && winnerIndex >= 0) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(r * 0.05f);
                p.setColor(0xFFFFFFFF);
                c.drawArc(cx - r, cy - r, cx + r, cy + r, angle + winnerIndex * sweep, sweep, true, p);
                p.setStyle(Paint.Style.FILL);
            }
            p.setColor(Color.WHITE);
            c.drawCircle(cx, cy, r * 0.18f, p);
            tp.setColor(Color.WHITE);
            float maxTw = r * 0.58f;
            float chord = (float) (2 * r * 0.6f * Math.sin(Math.min(Math.PI / 2, Math.toRadians(sweep / 2))));
            for (int i = 0; i < n; i++) {
                float midDeg = angle + i * sweep + sweep / 2;
                String label = names.get(i);
                float ts = Math.min(r * 0.11f, Math.max(r * 0.045f, chord * 0.55f));
                tp.setTextSize(ts);
                float tw = tp.measureText(label);
                if (tw > maxTw) { ts = ts * maxTw / tw; tp.setTextSize(Math.max(ts, r * 0.035f)); }
                if (tp.measureText(label) > maxTw) {
                    while (label.length() > 2 && tp.measureText(label + "…") > maxTw) label = label.substring(0, label.length() - 1);
                    label = label + "…";
                }
                c.save();
                c.translate(cx, cy);
                float norm = ((midDeg % 360f) + 360f) % 360f;
                boolean flip = norm > 90f && norm < 270f;
                c.rotate(flip ? midDeg + 180f : midDeg);
                c.drawText(label, flip ? -r * 0.60f : r * 0.60f, tp.getTextSize() / 3, tp);
                c.restore();
            }
            // سهم المؤشر فوق العجلة
            android.graphics.Path ar = new android.graphics.Path();
            float aw = r * 0.17f, ah = r * 0.26f;
            ar.moveTo(cx - aw, cy - r - ah);
            ar.lineTo(cx + aw, cy - r - ah);
            ar.lineTo(cx, cy - r + r * 0.02f);
            ar.close();
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFFFFFFFF);
            c.drawPath(ar, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(r * 0.035f);
            p.setColor(0xFF111827);
            c.drawPath(ar, p);
            p.setStyle(Paint.Style.FILL);

            tp.setColor(Color.rgb(27, 36, 48));
            tp.setTextSize(r * 0.17f);
            String wl = winner == null ? "…" : winner;
            float wmax = w * 0.92f, wmeas = tp.measureText(wl);
            if (wmeas > wmax) tp.setTextSize(r * 0.17f * wmax / wmeas);
            c.drawText(wl, cx, cy + r * 1.42f, tp);
            if (spinning) {
                angle += speed;
                speed *= 0.985f;
                if (speed < 0.6f) {
                    spinning = false;
                    float a = ((270f - angle) % 360f + 360f) % 360f;
                    int idx = (int) (a / sweep);
                    winnerIndex = Math.min(n - 1, Math.max(0, idx));
                    winner = names.get(winnerIndex);
                    if (onResult != null) onResult.run();
                }
                postInvalidateDelayed(30);
            }
        }
    }
}
