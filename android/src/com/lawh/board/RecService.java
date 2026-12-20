package com.lawh.board;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.MediaRecorder;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.IBinder;
import android.util.DisplayMetrics;
import android.view.WindowManager;

// تسجيل فيديو الحصة: بيصوّر الشاشة كلها (AUTO_MIRROR) مع صوت المايك — والإفصاح ده ظاهر للمستخدم قبل البدء
public class RecService extends Service {
    public static final String ACTION_START = "com.lawh.board.REC_START";
    public static final String ACTION_STOP = "com.lawh.board.REC_STOP";
    public static final String ACTION_DONE = "com.lawh.board.REC_DONE";
    private static final String CH = "lawh_rec";
    private static final int NID = 4711;

    // حالة التسجيل ونتيجته (ثابتة عشان الـActivity تقدر تقراها حتى لو اتعمل لها إعادة إنشاء)
    public static volatile boolean running = false;
    public static volatile String pendingPath = null;
    public static volatile String pendingError = null;
    public static volatile String pendingWarning = null;   // تحذير غير قاتل (مثلًا: الفيديو من غير صوت) بيوصّل للواجهة (#H5)

    // جلسة التسجيل المحفوظة لاسترداد موت العملية: المسار بيتحفظ أول ما التسجيل الفعلي يبدأ، وMainActivity بيفحصه عند الإقلاع (#H5)
    static final String PREFS = "lawh_rec_session";
    static final String KEY_PATH = "path";
    static final String KEY_AUDIO = "audio";
    static final String KEY_START = "start";

    private MediaRecorder rec;
    private MediaProjection mp;
    private VirtualDisplay vd;
    private String outPath;
    private boolean stopped = false;
    private boolean started = false;
    private boolean audioOn = true;   // هل التسجيل الحالي فيه صوت فعلًا؟
    private final android.os.Handler limitH = new android.os.Handler();
    private long recStartMs = 0;
    private final Runnable limitTick = new Runnable() {
        public void run() {
            if (!running || stopped) return;
            long dur = System.currentTimeMillis() - recStartMs;
            long size = 0;
            try { java.io.File f = new java.io.File(outPath); if (f.exists()) size = f.length(); } catch (Exception e) { }
            long free = -1;
            try { free = getFilesDir().getUsableSpace(); } catch (Exception e) { }
            if (dur >= Limits.MAX_REC_MS || size >= Limits.MAX_REC_BYTES
                    || (free >= 0 && free < 8L * 1024 * 1024)) {
                pendingWarning = Strings.english
                        ? "Recording stopped automatically (time/size/space limit reached)"
                        : "التسجيل وقف تلقائيًا (وصل لحد المدة أو الحجم أو المساحة)";
                stopRec();
                return;
            }
            limitH.postDelayed(this, 15000);
        }
    };

    @Override
    public IBinder onBind(Intent i) { return null; }

    @Override
    public int onStartCommand(Intent it, int flags, int startId) {
        if (it == null) return START_NOT_STICKY;
        String a = it.getAction();
        if (ACTION_STOP.equals(a)) {
            if (!running) { try { stopForeground(true); } catch (Exception e) { } stopSelf(); return START_NOT_STICKY; }
            stopRec();
            return START_NOT_STICKY;
        }
        if (ACTION_START.equals(a)) {
            running = true;
            pendingPath = null;
            pendingError = null;
            pendingWarning = null;
            outPath = it.getStringExtra("path");
            try { notifyStart(); } catch (Exception e) {
                fail("مش عارف أشغّل خدمة التسجيل: " + e.getMessage());
                return START_NOT_STICKY;
            }
            int code = it.getIntExtra("code", 0);
            Intent data = null;
            try { data = (Intent) it.getParcelableExtra("data"); } catch (Exception e) { }
            begin(code, data);
        }
        return START_NOT_STICKY;
    }

    private void notifyStart() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CH, "تسجيل الحصة", NotificationManager.IMPORTANCE_LOW);
            nm.createNotificationChannel(ch);
        }
        Intent si = new Intent(this, RecService.class);
        si.setAction(ACTION_STOP);
        int pf = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) pf |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent pi = PendingIntent.getService(this, 1, si, pf);
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) b = new Notification.Builder(this, CH);
        else b = new Notification.Builder(this);
        b.setContentTitle("تسجيل الحصة شغال")
                .setContentText(Strings.english ? "Recording whole screen + mic — tap stop when done" : "بيصوّر الشاشة كلها والمايك — دوس إيقاف لما تخلص")
                .setSmallIcon(android.R.drawable.presence_video_online)
                .setOngoing(true)
                .addAction(android.R.drawable.ic_media_pause, "إيقاف التسجيل", pi);
        Notification n = b.build();
        if (Build.VERSION.SDK_INT >= 29) {
            int type = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION;
            boolean mic = Build.VERSION.SDK_INT >= 30
                    && checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                    == android.content.pm.PackageManager.PERMISSION_GRANTED;
            if (mic) type |= ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE;
            try {
                startForeground(NID, n, type);
            } catch (SecurityException se) {
                // نوع المايك اترفض (واجهة مش ظاهرة لحظتها) — كمّل فيديو من غير صوت بدل فشل كلي
                audioOn = false;
                pendingWarning = Strings.english
                        ? "Recording without audio (microphone service type was refused)"
                        : "التسجيل من غير صوت (الجهاز رفض خدمة المايك)";
                startForeground(NID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
            }
        } else {
            startForeground(NID, n);
        }
    }

    // أبعاد آمنة للمُرمِّز: حد أقصى 1920×1080 ومضاعفات 16 — أبعاد الشاشة الخام
    // (مثل 2400×1080) بترفضها مُرمِّزات كتير وده كان سبب «المُرمِّز رفض الإعداد»
    private static int[] safeSize(int sw, int sh, int maxLong) {
        float sc = Math.min(1f, maxLong / (float) Math.max(sw, sh));
        int w = Math.max(320, ((int) (sw * sc)) & ~15);
        int h = Math.max(320, ((int) (sh * sc)) & ~15);
        return new int[]{w, h};
    }

    private MediaRecorder newRecorder() {
        if (Build.VERSION.SDK_INT >= 31) {
            try { return new MediaRecorder(this); } catch (Throwable t) { }
        }
        return new MediaRecorder();
    }

    private void begin(int code, Intent data) {
        String err = null;
        try {
            DisplayMetrics m = new DisplayMetrics();
            WindowManager wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
            wm.getDefaultDisplay().getRealMetrics(m);
            int sw = m.widthPixels, sh = m.heightPixels;
            int dpi = m.densityDpi;
            if (outPath == null) {
                java.io.File dir = new java.io.File(getFilesDir(), "vid");
                dir.mkdirs();
                outPath = new java.io.File(dir, "has-session-" + System.currentTimeMillis() + ".mp4").getAbsolutePath();
            }
            MediaProjectionManager mgr = (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
            mp = mgr.getMediaProjection(code, data);
            if (mp == null) throw new Exception("أندرويد رفض إذن التسجيل");
            mp.registerCallback(new MediaProjection.Callback() {
                @Override
                public void onStop() { stopRec(); }
            }, null);

            boolean micOk = audioOn && (Build.VERSION.SDK_INT < 23
                    || checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                    == android.content.pm.PackageManager.PERMISSION_GRANTED);
            // بدائل متدرجة: جودة عالية ← أقل ← من غير صوت ← أبعاد صغيرة.
            // كل محاولة prepare+start قبل إنشاء VirtualDisplay (أندرويد 14+ بيسمح
            // بـVirtualDisplay واحد لكل إذن، فالمحاولات لازم تخلص قبله)
            int[][] cfgs = {
                    // maxLong, fps, bitrate, audio(1/0)
                    {1920, 30, 6000000, micOk ? 1 : 0},
                    {1600, 30, 4000000, micOk ? 1 : 0},
                    {1280, 30, 2500000, micOk ? 1 : 0},
                    {1280, 24, 1800000, 0},
                    {960, 24, 1200000, 0},
                    {854, 20, 800000, 0},
            };
            Exception lastErr = null;
            int usedW = 0, usedH = 0;
            for (int ci = 0; ci < cfgs.length && !started; ci++) {
                int[] wh = safeSize(sw, sh, cfgs[ci][0]);
                int w = wh[0], h = wh[1];
                boolean withAudio = cfgs[ci][3] == 1;
                MediaRecorder r = null;
                try {
                    r = newRecorder();
                    if (withAudio) r.setAudioSource(MediaRecorder.AudioSource.MIC);
                    r.setVideoSource(MediaRecorder.VideoSource.SURFACE);
                    r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
                    r.setVideoEncoder(MediaRecorder.VideoEncoder.H264);
                    if (withAudio) {
                        r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
                        r.setAudioEncodingBitRate(96000);
                        r.setAudioSamplingRate(44100);
                        r.setAudioChannels(1);
                    }
                    r.setVideoSize(w, h);
                    r.setVideoFrameRate(cfgs[ci][1]);
                    r.setVideoEncodingBitRate(cfgs[ci][2]);
                    r.setOutputFile(outPath);
                    r.prepare();
                    r.start();
                    rec = r;
                    audioOn = withAudio;
                    usedW = w; usedH = h;
                    started = true;
                } catch (Exception e) {
                    lastErr = e;
                    try { if (r != null) r.release(); } catch (Exception e2) { }
                    rec = null;
                }
            }
            if (!started) {
                throw new Exception("المُرمِّز رفض كل إعدادات التسجيل على الجهاز ده"
                        + (lastErr == null ? "" : " (" + lastErr.getClass().getSimpleName()
                        + (lastErr.getMessage() == null ? "" : ": " + lastErr.getMessage()) + ")"));
            }
            // VirtualDisplay مرة واحدة بعد نجاح المُرمِّز
            vd = mp.createVirtualDisplay("lawh-rec", usedW, usedH, dpi,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, rec.getSurface(), null, null);
            if (vd == null) throw new Exception("أندرويد رفض إنشاء شاشة التسجيل");
            recStartMs = System.currentTimeMillis();
            limitH.removeCallbacks(limitTick);
            limitH.postDelayed(limitTick, 15000);
            saveSessionPrefs();
        } catch (Exception e) {
            err = "تسجيل الشاشة فشل: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
        }
        if (err != null) {
            try { if (rec != null && started) rec.stop(); } catch (Exception e) { }
            try { if (rec != null) rec.release(); } catch (Exception e) { }
            rec = null;
            started = false;
            try { if (vd != null) vd.release(); } catch (Exception e) { }
            vd = null;
            try { if (mp != null) mp.stop(); } catch (Exception e) { }
            mp = null;
            try { if (outPath != null) new java.io.File(outPath).delete(); } catch (Exception e) { }
            fail(err);
        }
    }

    private void saveSessionPrefs() {
        try {
            getSharedPreferences(PREFS, 0).edit()
                    .putString(KEY_PATH, outPath)
                    .putBoolean(KEY_AUDIO, audioOn)
                    .putLong(KEY_START, System.currentTimeMillis())
                    .apply();
        } catch (Exception e) { }
    }

    private void clearSessionPrefs() {
        try { getSharedPreferences(PREFS, 0).edit().clear().apply(); } catch (Exception e) { }
    }

    private void fail(String msg) {
        stopped = true;
        running = false;
        clearSessionPrefs();
        pendingPath = null;
        pendingError = msg;
        try {
            Intent done = new Intent(ACTION_DONE);
            done.setPackage(getPackageName());
            done.putExtra("error", msg);
            sendBroadcast(done);
        } catch (Exception e) { }
        try { stopForeground(true); } catch (Exception e) { }
        stopSelf();
    }

    private void stopRec() {
        if (stopped) return;
        stopped = true;
        limitH.removeCallbacks(limitTick);
        running = false;
        clearSessionPrefs();
        boolean ok = false;
        try { if (rec != null && started) { rec.stop(); ok = true; } } catch (Exception e) { ok = false; }
        try { if (rec != null) rec.release(); } catch (Exception e) { }
        rec = null;
        try { if (vd != null) vd.release(); } catch (Exception e) { }
        vd = null;
        try { if (mp != null) mp.stop(); } catch (Exception e) { }
        mp = null;
        long size = 0;
        try { java.io.File f = new java.io.File(outPath); if (f.exists()) size = f.length(); } catch (Exception e) { }
        try {
            Intent done = new Intent(ACTION_DONE);
            done.setPackage(getPackageName());
            if (!ok || size <= 0) {
                try { new java.io.File(outPath).delete(); } catch (Exception e) { }
                long durMs = (recStartMs > 0) ? System.currentTimeMillis() - recStartMs : 0;
                String em = (!ok && durMs < 1200)
                        ? "التسجيل كان قصير أوي (أقل من ثانية) فما اتحفظش — جرّب تسجّل مدة أطول"
                        : (!ok ? "التسجيل وقف قبل ما يطلع ملف سليم على الجهاز ده — جرّب تاني، ولو اتكررت ابعت لنا نوع الجهاز وإصدار أندرويد"
                               : "الملف طلع فاضي — مفيش فريمات اتسجلت");
                pendingError = em;
                done.putExtra("error", em);
            } else {
                pendingPath = outPath;
                done.putExtra("path", outPath);
                if (!audioOn && pendingWarning == null) {
                    pendingWarning = "تنبيه: الفيديو اتسجل من غير صوت — الجهاز رفض الصوت مع الفيديو";
                }
                if (pendingWarning != null) done.putExtra("warning", pendingWarning);
            }
            sendBroadcast(done);
        } catch (Exception e) { }
        try { stopForeground(true); } catch (Exception e) { }
        stopSelf();
    }

    @Override
    public void onDestroy() {
        // لو الخدمة اتقتلت من غير stopRec: نفرّج الموارد ونمسح الملف الناقص
        if (!stopped) {
            stopped = true;
            running = false;
            try { if (rec != null && started) rec.stop(); } catch (Exception e) { }
            try { if (rec != null) rec.release(); } catch (Exception e) { }
            rec = null;
            try { if (vd != null) vd.release(); } catch (Exception e) { }
            vd = null;
            try { if (mp != null) mp.stop(); } catch (Exception e) { }
            mp = null;
            // الكود يطابق التعليق: الملف الناقص بيتمسح فعلًا، وجلسة الاسترداد بتتفضى (#H5)
            try { if (outPath != null) new java.io.File(outPath).delete(); } catch (Exception e) { }
            clearSessionPrefs();
            pendingError = "التسجيل اتقطع (الخدمة اتقفلت)";
        }
        super.onDestroy();
    }
}
