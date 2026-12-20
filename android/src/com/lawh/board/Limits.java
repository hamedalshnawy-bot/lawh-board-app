package com.lawh.board;

/**
 * حدود أمان الاستيراد والتحقق من البيانات — منطق نقي بلا أي اعتماد على أندرويد
 * عشان يتختبر آليًا على أي جهاز (انظر tests/LimitsTest.java).
 */
final class Limits {
    private Limits() { }

    // حدود الحجم (بايت)
    static final long MAX_LESSON_JSON = 20L * 1024 * 1024;      // ملف درس / lesson.json
    static final long MAX_PACKAGE_TOTAL = 250L * 1024 * 1024;   // إجمالي حزمة .lawhz بعد فك الضغط
    static final long MAX_PACKAGE_ENTRY = 100L * 1024 * 1024;   // عنصر واحد داخل الحزمة
    static final int MAX_PACKAGE_ENTRIES = 300;                 // كل العناصر بما فيها المجلدات
    static final long MAX_PDF_IMPORT = 50L * 1024 * 1024;
    static final long MAX_IMAGE_IMPORT = 30L * 1024 * 1024;
    static final long MAX_VIDEO_IMPORT = 500L * 1024 * 1024;
    static final long MIN_FREE_SPACE = 64L * 1024 * 1024;       // هامش مساحة حرة يفضل بعد أي استيراد/تسجيل

    // حدود بنية الدرس عند الفتح (ملف تالف أو خبيث ما يوقعش الرسم ولا يملأ الذاكرة)
    static final int MAX_PAGES = 200;
    static final int MAX_STROKES_PER_PAGE = 20000;
    static final int MAX_POINTS_PER_STROKE = 100000;
    static final long MAX_TOTAL_POINTS = 2000000L;
    static final int MAX_ITEMS_PER_PAGE = 5000;
    static final int MAX_TEXT_LEN = 20000;
    static final int MAX_NAME_LEN = 200;
    static final int MAX_PLAN_LEN = 50000;
    static final int MAX_URL_LEN = 2048;

    // حدود التسجيل
    static final long MAX_REC_MS = 2L * 60 * 60 * 1000;         // ساعتان كحد أقصى للجلسة الواحدة
    static final long MAX_REC_BYTES = 2L * 1024 * 1024 * 1024;  // 2GB كحد أقصى للملف الواحد

    static int clampInt(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    static float clampFloat(float v, float lo, float hi, float fallback) {
        if (Float.isNaN(v) || Float.isInfinite(v)) return fallback;
        return v < lo ? lo : (v > hi ? hi : v);
    }

    /**
     * صندوق تحديد نص من حدود حروفه الفعلية (bb) ومرساته:
     * الحروف تُرسم بحيث حافتها اليمنى عند anchorX وأعلاها عند anchorY،
     * فالصندوق = الحروف نفسها بهامش pad وحد أدنى للمس. منطق نقي مختبر.
     * يرجع {left, top, right, bottom}.
     */
    static float[] textBox(float anchorX, float anchorY,
                           float bbLeft, float bbTop, float bbRight, float bbBottom,
                           float pad, float minW, float minH) {
        float gw = Math.max(1f, bbRight - bbLeft);
        float gh = Math.max(1f, bbBottom - bbTop);
        float w = Math.max(minW, gw + pad * 2);
        float h = Math.max(minH, gh + pad * 2);
        float glyphRight = anchorX;
        float glyphLeft = anchorX - gw;
        float glyphTop = anchorY;
        float glyphBottom = anchorY + gh;
        float cx = (glyphLeft + glyphRight) / 2f;
        float cy = (glyphTop + glyphBottom) / 2f;
        return new float[]{cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f};
    }

    /**
     * مرساة نص (حافة يمين الحروف وأعلاها، كنسب من الصفحة) بحيث تكون
     * نقطة الضغط (tapNx,tapNy) هي مركز صندوق الحروف بالضبط.
     * gw/gh أبعاد الحروف بالبكسل، vrW/vrH أبعاد الصفحة المعروضة بالبكسل
     * (تشمل الزوم). منطق نقي مختبر. يرجع {nx, ny}.
     */
    static float[] centeredAnchor(float tapNx, float tapNy, float gw, float gh,
                                  float vrW, float vrH) {
        float w = Math.max(1f, vrW), h = Math.max(1f, vrH);
        return new float[]{tapNx + (gw / 2f) / w, tapNy - (gh / 2f) / h};
    }

    /**
     * ترحيل مرساة نص محفوظ قبل 4.1: الرسم القديم كان يستخدم
     * Paint.Align.RIGHT داخل StaticLayout، فالحبر كان يظهر مزاحًا يسارًا
     * بعرض الحروف كاملًا عن موضعه في التخطيط/صندوق التحديد.
     * بعد إصلاح المحاذاة، إزاحة المرساة يسارًا بنفس العرض تحافظ على
     * مكان الحروف المرئي كما رآه المستخدم، ويصبح الإطار حولها.
     * gw عرض الحروف بالبكسل وpageW عرض الصفحة بالبكسل (دون زوم العرض).
     */
    static float legacyTextAnchorNx(float nx, float gw, float pageW) {
        return nx - Math.max(0f, gw) / Math.max(1f, pageW);
    }


    /**
     * إزاحة تصحيحية لإبقاء صندوق (نص) داخل حدود مرئية بهامش margin.
     * لو الصندوق أعرض/أطول من الحدود نفسها فلا تقييد في ذلك المحور
     * (dx أو dy = 0) حتى لا تُحبس الحركة تمامًا — دي كانت علة 4.1:
     * التقييد كان على مستطيل الصفحة vr الضيق (نسبة أبعاد محفوظة من
     * وضع عمودي) فإطار الكلمة يملأ عرضه ولا يتحرك يمينًا/شمالًا،
     * بينما الارتفاع واسع فيتحرك فوق/تحت فقط.
     * يرجع {dx, dy} تُضاف لموضع الصندوق/المرساة.
     */
    static float[] clampBoxDelta(float boxL, float boxT, float boxR, float boxB,
                                 float boundL, float boundT, float boundR, float boundB,
                                 float margin) {
        float dx = 0f, dy = 0f;
        float bw = boxR - boxL, bh = boxB - boxT;
        float aw = boundR - boundL, ah = boundB - boundT;
        if (bw + margin * 2f <= aw) {
            if (boxL < boundL + margin) dx = boundL + margin - boxL;
            else if (boxR > boundR - margin) dx = boundR - margin - boxR;
        }
        if (bh + margin * 2f <= ah) {
            if (boxT < boundT + margin) dy = boundT + margin - boxT;
            else if (boxB > boundB - margin) dy = boundB - margin - boxB;
        }
        return new float[]{dx, dy};
    }

    /**
     * عرض تخطيط النص الفعلي: عرض الصندوق الذي اختاره المستخدم (desiredW)
     * يوسّع/يضيّق التفاف الأسطر، لكنه لا يتجاوز العرض الطبيعي لأطول
     * سطر صريح (naturalW). قبل 4.3 كان عرض الصندوق محفوظًا وغير مستخدم،
     * والسقف ثابتًا على عرض الصفحة الضيق، فتكبير الآية كان يطوّلها فقط.
     */
    static float textLayoutWidth(float naturalW, float desiredW, float minW) {
        float natural = Math.max(1f, naturalW);
        float desired = (Float.isNaN(desiredW) || Float.isInfinite(desiredW)) ? natural : desiredW;
        float floor = Math.min(natural, Math.max(1f, minW));
        return Math.max(floor, Math.min(natural, desired));
    }

    /** عرض صندوق النص كنسبة من عرض الصفحة بعد سحب مقبض جانبي. */
    static float sideTextWidth(float startFraction, float deltaWidthPx, float pageW) {
        float start = clampFloat(startFraction, 0.08f, 6f, 0.90f);
        float delta = (Float.isNaN(deltaWidthPx) || Float.isInfinite(deltaWidthPx)) ? 0f : deltaWidthPx;
        return clampFloat(start + delta / Math.max(1f, pageW), 0.08f, 6f, start);
    }

    /** التكبير العام للنص: الحروف وعرض الصندوق معًا بنفس النسبة. */
    static float[] scaledText(float size, float widthFraction, float k) {
        float kk = clampFloat(k, 0.05f, 20f, 1f);
        return new float[]{
                clampFloat(size * kk, 8f, 140f, clampFloat(size, 8f, 140f, 18f)),
                clampFloat(widthFraction * kk, 0.08f, 6f, clampFloat(widthFraction, 0.08f, 6f, 0.90f))};
    }

    /** ملصق إيموجي قديم محفوظ كنص قبل وجود علامة sticker الصريحة؟ */
    static boolean isStickerText(String s) {
        if (s == null) return false;
        String t = s.trim();
        if (t.length() == 0 || t.length() > 8) return false;
        int count = 0;
        boolean symbol = false;
        for (int i = 0; i < t.length();) {
            int cp = t.codePointAt(i);
            i += Character.charCount(cp);
            if (cp == 0xFE0F || cp == 0x200D) continue;
            count++;
            if (Character.isLetterOrDigit(cp)) return false;
            if (cp >= 0x2190) symbol = true;
        }
        return symbol && count >= 1 && count <= 3;
    }

    /** اتحاد صندوقين {left,top,right,bottom} لحدود التصدير. */
    static float[] unionBox(float[] a, float[] b) {
        if (a == null) return b;
        if (b == null) return a;
        return new float[]{Math.min(a[0], b[0]), Math.min(a[1], b[1]),
                Math.max(a[2], b[2]), Math.max(a[3], b[3])};
    }

    static String clampText(String s, int max) {
        if (s == null) return "";
        return s.length() > max ? s.substring(0, max) : s;
    }

    /** اسم عنصر Zip آمن؟ يرفض المطلق و.. والباك سلاش وحروف التحكم ومحركات ويندوز. */
    static boolean isSafeZipEntry(String name) {
        if (name == null || name.length() == 0 || name.length() > 512) return false;
        if (name.startsWith("/") || name.startsWith("\\")) return false;
        if (name.indexOf('\\') >= 0) return false;
        if (name.length() >= 2 && name.charAt(1) == ':') return false;
        for (int i = 0; i < name.length(); i++) {
            char ch = name.charAt(i);
            if (ch < 32 || ch == 127) return false;
        }
        String[] parts = name.split("/");
        for (int i = 0; i < parts.length; i++) {
            if (parts[i].equals("..") || parts[i].equals(".")) return false;
        }
        return true;
    }

    /** امتدادات الأصول المسموحة داخل حزمة الدرس (صور وملاحظات صوتية فقط). */
    static boolean isAllowedAsset(String baseName) {
        if (baseName == null) return false;
        String low = baseName.toLowerCase(java.util.Locale.US);
        return low.endsWith(".png") || low.endsWith(".jpg") || low.endsWith(".jpeg")
                || low.endsWith(".webp") || low.endsWith(".gif")
                || low.endsWith(".m4a") || low.endsWith(".mp3") || low.endsWith(".aac")
                || low.endsWith(".3gp") || low.endsWith(".ogg");
    }

    static boolean isAudioAsset(String baseName) {
        if (baseName == null) return false;
        String low = baseName.toLowerCase(java.util.Locale.US);
        return low.endsWith(".m4a") || low.endsWith(".mp3") || low.endsWith(".aac")
                || low.endsWith(".3gp") || low.endsWith(".ogg");
    }

    /**
     * اسم ملف فريد داخل مجلد الاستخراج: يمنع تصادم أصول من مجلدات مختلفة
     * (a/x.png وb/x.png) من الكتابة فوق بعضها. used تتحدث بالاسم المرجع.
     */
    static String uniqueAssetName(java.util.HashSet<String> used, String baseName, long stamp, int seq) {
        String safe = baseName == null ? "asset" : baseName.replaceAll("[^A-Za-z0-9._-]", "_");
        if (safe.length() == 0 || safe.startsWith(".")) safe = "asset" + safe;
        String cand = "imp-" + stamp + "-" + seq + "-" + safe;
        int n = 2;
        while (used.contains(cand)) {
            cand = "imp-" + stamp + "-" + seq + "-" + (n++) + "-" + safe;
        }
        used.add(cand);
        return cand;
    }

    /** هل النسخ ضمن الحد والمساحة الحرة؟ freeBytes قد تكون -1 لو غير معروفة. */
    static boolean copyAllowed(long copiedSoFar, long limit, long freeBytes) {
        if (copiedSoFar > limit) return false;
        if (freeBytes >= 0 && freeBytes < MIN_FREE_SPACE) return false;
        return true;
    }

    /** مسار مشاركة آمن: نسبي، بلا .. وبلا مطلق، وامتداد قابل للمشاركة. */
    static boolean isSafeSharePath(String rel) {
        if (!isSafeZipEntry(rel)) return false;
        String low = rel.toLowerCase(java.util.Locale.US);
        return low.endsWith(".mp4") || low.endsWith(".3gp") || low.endsWith(".webm")
                || low.endsWith(".mov") || low.endsWith(".lawhz") || low.endsWith(".pdf")
                || low.endsWith(".png") || low.endsWith(".jpg") || low.endsWith(".jpeg")
                || low.endsWith(".m4a") || low.endsWith(".mp3");
    }

    static String mimeFor(String name) {
        String low = name == null ? "" : name.toLowerCase(java.util.Locale.US);
        if (low.endsWith(".mp4")) return "video/mp4";
        if (low.endsWith(".3gp")) return "video/3gpp";
        if (low.endsWith(".webm")) return "video/webm";
        if (low.endsWith(".mov")) return "video/quicktime";
        if (low.endsWith(".mkv")) return "video/x-matroska";
        if (low.endsWith(".avi")) return "video/x-msvideo";
        if (low.endsWith(".mpg") || low.endsWith(".mpeg")) return "video/mpeg";
        if (low.endsWith(".lawhz")) return "application/zip";
        if (low.endsWith(".pdf")) return "application/pdf";
        if (low.endsWith(".png")) return "image/png";
        if (low.endsWith(".jpg") || low.endsWith(".jpeg")) return "image/jpeg";
        if (low.endsWith(".m4a")) return "audio/mp4";
        if (low.endsWith(".mp3")) return "audio/mpeg";
        return "application/octet-stream";
    }
}
