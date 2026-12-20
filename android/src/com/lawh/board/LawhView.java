package com.lawh.board;

import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextDirectionHeuristics;
import android.os.Build;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.view.MotionEvent;
import android.view.View;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class LawhView extends View {

    // ---------- الموديل ----------
    // قايمة أرقام عشرية بدل ArrayList<Float> (أخف في الذاكرة وبدون boxing)
    static class FloatList {
        float[] a = new float[32];
        int n = 0;
        int size() { return n; }
        float get(int i) { return a[i]; }
        void set(int i, float v) { a[i] = v; }
        void add(float v) {
            if (n == a.length) a = java.util.Arrays.copyOf(a, n * 2);
            n++;
            a[n - 1] = v;
        }
        void clear() { n = 0; }
        FloatList copy() {
            FloatList c = new FloatList();
            c.a = java.util.Arrays.copyOf(a, Math.max(4, n));
            c.n = n;
            return c;
        }
    }

    // ---------- عمليات التراجع والإعادة (لكل أنواع العناصر) ----------
    static abstract class Op {
        abstract void undo();
        abstract void redo();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    static class AddOp extends Op {
        final ArrayList list;
        final Object item;
        final int idx;
        AddOp(ArrayList l, Object it, int i) { list = l; item = it; idx = i; }
        void redo() { list.add(Math.max(0, Math.min(idx, list.size())), item); }
        void undo() { list.remove(item); }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    static class RemoveOp extends Op {
        final ArrayList list;
        final Object item;
        final int idx;
        RemoveOp(ArrayList l, Object it, int i) { list = l; item = it; idx = i; }
        void redo() { list.remove(item); }
        void undo() { list.add(Math.max(0, Math.min(idx, list.size())), item); }
    }

    static class GroupOp extends Op {
        final ArrayList<Op> ops;
        GroupOp(ArrayList<Op> o) { ops = o; }
        void redo() { for (int i = 0; i < ops.size(); i++) ops.get(i).redo(); }
        void undo() { for (int i = ops.size() - 1; i >= 0; i--) ops.get(i).undo(); }
    }

    static class StateOp extends Op {
        final Object item, before, after;
        StateOp(Object it, Object b, Object a) { item = it; before = b; after = a; }
        void redo() { restore(item, after); }
        void undo() { restore(item, before); }
    }

    static Object snap(Object it) {
        if (it instanceof TextItem) { TextItem t = (TextItem) it; return new Object[]{t.nx, t.ny, t.size, t.w, t.text, t.color, t.legacyAnchor, t.sticker}; }
        if (it instanceof CardItem) { CardItem t = (CardItem) it; return new Object[]{t.nx, t.ny, t.scale}; }
        if (it instanceof NoteItem) { NoteItem t = (NoteItem) it; return new Object[]{t.nx, t.ny, t.scale}; }
        if (it instanceof StampItem) { StampItem t = (StampItem) it; return new Object[]{t.nx, t.ny, t.scale}; }
        if (it instanceof ImageItem) { ImageItem t = (ImageItem) it; return new Object[]{t.nx, t.ny, t.scale}; }
        if (it instanceof LabItem) { LabItem t = (LabItem) it; return new Object[]{t.nx, t.ny, t.scale, t.flipped, t.title, t.body, t.front, t.back}; }
        if (it instanceof Stroke) { Stroke st = (Stroke) it; return new Object[]{st.pts.copy(), st.color, st.width}; }
        return null;
    }

    static void restore(Object it, Object sn) {
        if (it == null || sn == null) return;
        Object[] a = (Object[]) sn;
        if (it instanceof TextItem) {
            TextItem t = (TextItem) it;
            t.nx = (Float) a[0]; t.ny = (Float) a[1]; t.size = (Float) a[2]; t.w = (Float) a[3];
            t.text = (String) a[4]; t.color = (Integer) a[5];
            t.legacyAnchor = a.length > 6 && Boolean.TRUE.equals(a[6]);
            t.sticker = a.length > 7 && Boolean.TRUE.equals(a[7]);
        } else if (it instanceof CardItem) {
            CardItem t = (CardItem) it; t.nx = (Float) a[0]; t.ny = (Float) a[1]; t.scale = (Float) a[2];
        } else if (it instanceof NoteItem) {
            NoteItem t = (NoteItem) it; t.nx = (Float) a[0]; t.ny = (Float) a[1]; t.scale = (Float) a[2];
        } else if (it instanceof StampItem) {
            StampItem t = (StampItem) it; t.nx = (Float) a[0]; t.ny = (Float) a[1]; t.scale = (Float) a[2];
        } else if (it instanceof ImageItem) {
            ImageItem t = (ImageItem) it; t.nx = (Float) a[0]; t.ny = (Float) a[1]; t.scale = (Float) a[2];
        } else if (it instanceof LabItem) {
            LabItem t = (LabItem) it; t.nx = (Float) a[0]; t.ny = (Float) a[1]; t.scale = (Float) a[2];
            if (a.length > 3) t.flipped = Boolean.TRUE.equals(a[3]);
            if (a.length > 5) { t.title = (String) a[4]; t.body = (String) a[5]; }
            if (a.length > 7) { t.front = (String) a[6]; t.back = (String) a[7]; }
        } else if (it instanceof Stroke) {
            Stroke st = (Stroke) it; st.pts = ((FloatList) a[0]).copy(); st.invalidateBounds(); st.color = (Integer) a[1];
            if (a.length > 2 && a[2] instanceof Float) st.width = (Float) a[2];
        }
    }

    static boolean sameSnap(Object x, Object y) {
        if (x == null || y == null) return x == y;
        Object[] a = (Object[]) x;
        Object[] b = (Object[]) y;
        if (a.length != b.length) return false;
        for (int i = 0; i < a.length; i++) {
            if (a[i] instanceof FloatList) {
                FloatList p = (FloatList) a[i];
                FloatList q = (FloatList) b[i];
                if (p.size() != q.size()) return false;
                for (int k = 0; k < p.size(); k++) if (p.get(k) != q.get(k)) return false;
            } else if (a[i] == null ? b[i] != null : !a[i].equals(b[i])) return false;
        }
        return true;
    }

    static class Stroke {
        int color;
        float width;
        int tool;      // 0 قلم، 1 ماركر، 2 ممحاة، 3 شكل
        int shapeKind; // 0 خط، 1 مستطيل، 2 دايرة، 3 سهم، 4 سهم منقط، 5 سهم مزدوج، 6 خط منقط، 7 خط مزدوج
        int style;     // 0 عادي، 1 خطاط، 2 فرشاة، 3 طبشير، 4 ماركر، 5 بخاخ، 6 نيون، 7 رصاص، 8 منقط، 9 مزدوج
        FloatList pts = new FloatList();
        // كاش حدود الخط بالنسب (0..1) للـculling والالتقاط السريع — بيتبطل عند أي تعديل نقط
        float bx0, by0, bx1, by1;
        boolean bValid = false;
        void invalidateBounds() { bValid = false; }
        void ensureBounds() {
            if (bValid) return;
            bx0 = by0 = Float.MAX_VALUE; bx1 = by1 = -Float.MAX_VALUE;
            for (int i = 0; i + 1 < pts.size(); i += 2) {
                float x = pts.get(i), y = pts.get(i + 1);
                if (x < bx0) bx0 = x; if (x > bx1) bx1 = x;
                if (y < by0) by0 = y; if (y > by1) by1 = y;
            }
            if (bx1 < bx0) { bx0 = by0 = bx1 = by1 = 0f; }
            bValid = true;
        }
        Stroke(int c, float w, int t) { color = c; width = w; tool = t; }
    }

    static class TextItem {
        float nx, ny;
        String text;
        int color;
        float size;   // dp
        float w = 0.90f; // عرض الصندوق كنسبة من عرض الصفحة
        StaticLayout lay;   // كاش التخطيط (بيتبني مرة لما النص يتغير)
        RectF layBounds;    // حدود الحروف الفعلية داخل التخطيط (مش صندوق السطر الضخم)
        float layAdvanceW = 0f; // عرض تقدم السطر (مقدار إزاحة الرسم القديم، للترحيل)
        String layKey;
        int cw = -1;
        String cwKey;
        boolean legacyAnchor = false; // نص محفوظ قبل 4.1 يحتاج ترحيل مرساة مرة واحدة
        boolean sticker = false;      // ملصق إيموجي: يتحرك ويتكبر كعنصر، لا يُعدَّل كنص
    }

    static class NoteItem {
        float nx, ny;
        String path;
        float scale = 1f;
    }

    static class StampItem {
        float nx, ny;
        int kind;
        float scale;
    }

    static class ImageItem {
        float nx, ny;
        String path;
        float scale = 1f;
    }

    static class CardItem {
        float nx, ny;
        String url;
        String label;       // اسم ودي اختياري (روابط جاهزة/محفوظة 4.5)
        String hostCache;   // اسم المضيف بيتحسب مرة واحدة مش كل إطار
        int kind;     // 0 موقع، 1 يوتيوب
        float scale = 1f;
    }

    // بطاقة مختبر (4.5): نتيجة أي أداة من أدوات «سبورة سفير العلم» العشر.
    // عنصر حقيقي على السبورة: يتحرك ويتكبر ويتحذف ويتراجع عنه ويتحفظ مع الدرس.
    static class LabItem {
        float nx, ny;          // مركز البطاقة كنسبة من الصفحة (أو من منطقة العرض لو مثبّتة)
        float bw = 340f, bh = 240f; // المقاس الأساسي بالـdp قبل التكبير
        float scale = 1f;
        String kind = "lab";   // arabic/worksheet/science/flash/template/geometry/visualmath/quiz/plan/frame
        String title = "";
        String body = "";
        String front = "";     // وجه البطاقة القابلة للقلب (سؤال)
        String back = "";      // ظهرها (إجابة)
        boolean flipped = false;
        int accent = 0xFF0E7C86;
        int draw = 0;          // نوع الرسم المرافق (انظر drawLabDiagram)
        String params = "";    // معاملات الرسم: أعداد مفصولة بفواصل
        boolean pinned = false; // إطار ثابت: مكانه ثابت مع تحريك/تكبير الصفحة ويُكتب فوقه
        int style = 0;         // نمط الإطار
    }

    static class Page {
        ArrayList<Stroke> strokes = new ArrayList<Stroke>();
        ArrayList<Op> undo = new ArrayList<Op>();
        ArrayList<Op> redoOps = new ArrayList<Op>();
        ArrayList<TextItem> texts = new ArrayList<TextItem>();
        ArrayList<CardItem> cards = new ArrayList<CardItem>();
        ArrayList<NoteItem> notes = new ArrayList<NoteItem>();
        ArrayList<StampItem> stamps = new ArrayList<StampItem>();
        ArrayList<ImageItem> images = new ArrayList<ImageItem>();
        ArrayList<LabItem> labs = new ArrayList<LabItem>();
        String bgPath = null;
        int bgColor = 0; // لون خلفية حر للصفحة (0 = أبيض افتراضي)
        int paper = 0; // 0 مربعات، 1 مسطر، 2 فاضي، 3 نقط
    }

    private final ArrayList<Page> pages = new ArrayList<Page>();
    private int pageIndex = 0;
    private boolean hasLegacyTexts = false;
    static final String VERSION = "4.5";
    private String lessonName = "درس جديد";
    String planText = "";
    private Typeface tfArabic;

    // ---------- حالة الرسم ----------
    private int tool = 0;
    private int color = 0xFF1B2430;
    private float penWidth = 4.5f;
    private Stroke live = null;

    private static final int[] COLORS = new int[]{
            0xFF111827, 0xFFC0392B, 0xFF0E7C86, 0xFF2F6BFF, 0xFFE2A03C
    };
    private static final float[] WIDTHS = new float[]{2.5f, 4.5f, 9f};
    // خطوط جاهزة مرة واحدة بدل Typeface.create في كل رسمة (#12)
    private static final Typeface TF_SANS = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL);
    private static final Typeface TF_SANS_BOLD = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD);
    private static final Typeface TF_SERIF = Typeface.create(Typeface.SERIF, Typeface.NORMAL);
    private static final Typeface TF_MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    // ---------- المقاسات (دي بي) ----------
    private float d;
    private float fontScale = 1f;
    private float stripH, dockH, paletteH, padPage;
    private float touchSlop;

    private final Paint pFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path pPath = new Path();
    private final RectF tmpRect = new RectF();

    // ---------- الألوان ----------
    private int cBg = 0xFFEDF1F5;
    private int cChrome = 0xFFFBFCFD;
    private int cPanel = 0xFFFFFFFF;
    private int cLine = 0xFFE4EAF0;
    private int cInk = 0xFF1B2430;
    private int cMuted = 0xFF6B7A8A;
    private int cAccent = 0xFF0E7C86;
    private int cAccentSoft = 0xFFE4F3F4;
    private int cNeonBg = 0xFF111827;      // كحلي غامق تحت الأيقونات النيون
    private int cNeonLine = 0xFF243044;
    private int cNeonText = 0xFFE5E7EB;
    private int cNeonMuted = 0xFF9CA3AF;
    private static final int N_CYAN = 0xFF00E5FF, N_PURPLE = 0xFFB388FF, N_LIME = 0xFFC6FF00,
            N_ORANGE = 0xFFFF9100, N_PINK = 0xFFFF2D95, N_BLUE = 0xFF2979FF;

    private static int alpha(int col, int a) { return (col & 0x00FFFFFF) | (a << 24); }

    private static int brighten(int col, float f) {
        int r = (col >> 16) & 0xFF, g = (col >> 8) & 0xFF, b = col & 0xFF;
        r = (int) (r + (255 - r) * f);
        g = (int) (g + (255 - g) * f);
        b = (int) (b + (255 - b) * f);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    // لون نيون لكل أداة
    private static int neonFor(String icon) {
        if (icon == null) return 0;
        switch (icon) {
            case "pen": case "focus": case "pin": case "search": case "open": case "more":
            case "min": case "max": return N_CYAN;
            case "marker": case "image": case "pages": case "pdf": case "save": case "export":
            case "play": case "note": return N_LIME;
            case "eraser": case "black": case "plus": case "bg": return N_PURPLE;
            case "laser": case "record": case "mic": case "close": case "trash":
            case "sticker": case "balloon": return N_PINK;
            case "shape": case "link": case "undo": case "redo": case "left": case "right":
            case "book": case "lessons": case "template": case "plan": case "new":
            case "site": return N_BLUE;
            case "text": case "clock": case "wheel": case "paper": case "calc": return N_ORANGE;
            case "hand": return N_CYAN;
            default: return N_BLUE;
        }
    }

    private int cWarm = 0xFFC0392B;
    private int cHover = 0xFFF0F4F8;

    // ---------- أزرار الشريط السفلي ----------
    private static final int DOCK_COUNT = 18;
    static final int BTN_SITE = 0, BTN_NOTE = 1, BTN_FOCUS = 2, BTN_BLACK = 3, BTN_REC = 4,
            BTN_LASER = 5, BTN_TIMER = 6, BTN_INSERT = 7, BTN_TEXT = 8, BTN_SHAPE = 9,
            BTN_PEN = 10, BTN_MARKER = 11, BTN_ERASER = 12, BTN_PAPER = 13, BTN_MAG = 14, BTN_HAND = 15, BTN_LIVE = 16, BTN_UISIZE = 17;
    private static final String[] DOCK_ICONS = {"pin", "mic", "focus", "black", "record", "laser", "clock",
            "image", "text", "shape", "pen", "marker", "eraser", "template", "search", "hand", "record", "max"};
    private float dockScroll = 0, dockScrollMax = 0, dockDownX = 0, dockStartScroll = 0;
    private boolean dockDown = false;
    private static final int RAIL_COUNT = 4;
    static final int RAIL_PEN = 0, RAIL_MARKER = 1, RAIL_ERASER = 2, RAIL_MORE = 3;
    private final RectF[] railRects = new RectF[RAIL_COUNT];
    private final RectF railRect = new RectF();
    private final RectF[] dockRects = new RectF[DOCK_COUNT];
    private final RectF[] swatchRects = new RectF[5];
    private final RectF[] widthRects = new RectF[3];
    private final RectF[] pageRects = new RectF[3]; // سابق، رقم، تالي
    private final RectF[] topRects = new RectF[4];  // رجوع، تراجع، إعادة، مستند
    private final RectF paletteRect = new RectF();
    private final RectF pageRect = new RectF();

    private int pressedDock = -1, pressedSwatch = -1, pressedWidth = -1, pressedPage = -1, pressedTop = -1, pressedSheet = -1;
    private float downX, downY;
    private long downTime = 0;
    private float titleRight, badgeSize, titleLeft, dividerX, dividerY;
    private int pressedRail = -1;
    float zoom = 1f, panX = 0f, panY = 0f;
    private final RectF vr = new RectF();
    private float pinchD0 = 0f, pinchZoom0 = 1f, pinchFx = 0f, pinchFy = 0f;
    private boolean pinching = false, panning = false;
    private boolean pinchItem = false;
    private float pinchLastD = 0f;
    private float panX0 = 0f, panY0 = 0f, panDownX = 0f, panDownY = 0f;
    private final float[] hx = new float[4], hy = new float[4];
    private int selType = 0, selIndex = -1, pressedSelBtn = -1, dragCorner = -1;
    private float cornerCx = 0, cornerCy = 0, cornerD0 = 0, cornerV0 = 0, cornerW0 = 0;
    // مقابض جانبية للنص/الآية: سحبها يوسّع/يضيّق عرض الصندوق ويعيد توزيع الأسطر
    private final float[] sx = new float[2], sy = new float[2];
    private int dragSide = -1; // 0 شمال، 1 يمين
    private float sideStartX = 0, sideStartW = 0, sideStartNx = 0, sideStartBoxW = 0;
    private float dragDX = 0f, dragDY = 0f;
    private boolean dragging = false;
    private boolean dragWasSelected = false; // النص كان محدد قبل اللمسة (نقرة = تعديل)
    private boolean pendingDraw = false;
    private float pendX = 0f, pendY = 0f;
    private boolean panningPage = false;
    private boolean magDrag = false;
    private float magDragDX = 0, magDragDY = 0;
    private final RectF magClose = new RectF();
    private final android.os.Handler lpHandler = new android.os.Handler();
    private Runnable lpRunnable = null;
    private boolean lpFired = false;
    private int hitT = 0, hitI = -1;
    private final RectF selBar = new RectF();
    private final RectF selPlus = new RectF();
    private final RectF selMinus = new RectF();
    private final RectF[] selBtns = new RectF[]{new RectF(), new RectF(), new RectF(), new RectF()};

    // أدوات إضافية
    boolean laserOn = false, focusOn = false, blackOn = false;
    float focusX = 0, focusY = 0;
    final ArrayList<float[]> laserTrail = new ArrayList<float[]>();
    int timerLeft = 0;
    boolean recOn = false;
    boolean noteRec = false;
    private final ArrayList<float[]> confetti = new ArrayList<float[]>();
    private long confettiStart = 0;
    private android.os.Handler timerH;

    // شيت «المزيد»
    private boolean sheetOpen = false;
    private int sheetMode = 0; // 0 إدراج، 1 تشجيع، 2 أختام
    private static final String[] CEL_ICONS = {"sticker", "sticker", "laser", "balloon", "sticker", "sticker", "sticker", "sticker",
            "text", "text", "text", "text", "mic", "clock", "clock", "clock"};
    private static final String[] CEL_CAPS = {"تصفيق", "نجوم", "ألعاب نارية", "بالونات", "قلوب", "كونفتي", "كأس", "ميدالية",
            "أحسنت", "ممتاز", "برافو", "رائع", "صافرة", "٣ ثواني", "٥ ثواني", "١٠ ثواني"};
    // كلمات التشجيع المنطوقة عند الضغط (أكواد الصوت 20.. في MainActivity)
    static final String[] CHEER_WORDS = {"أحسنت", "ممتاز", "برافو", "رائع", "عاش", "ممتاز جدًا"};
    private static final int[] CEL_SECS = {3, 5, 10};
    private static final String[] PEN_ICONS = {"pen", "pen", "marker", "pen", "laser", "more",
            "shape", "pen", "marker", "laser", "eraser", "trash", "eraser", "shape", "shape", "hand"};
    // نوع القلم لكل بلاطة في لوحة الأقلام (-1 = مش قلم)
    private static final int[] PEN_STYLES = {0, 1, 2, 7, 6, 8, 9, 3, 4, 5, -1, -1, -1, -1, -1, -1};
    private static final String[] SHAPE_CAPS = {"مثلث", "مربع", "مستطيل", "معين", "سداسي", "خماسي",
            "مثلث قايم", "أسطوانة", "مكعب", "شبه منحرف", "متوازي أضلاع", "بالونة كلام", "قلب", "نجمة", "قسمة مطولة", "دايرة",
            "سهم عريض", "علامة صح", "علامة غلط", "قوس {", "زائد +", "نص دايرة", "حلقة", "سحابة"};
    private static final int[] SHAPE_KINDS = {10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22, 23, 25, 2, 26, 27, 28, 29, 30, 31, 32, 33};
    boolean shapeFilled = false;
    private static final String[] PEN_CAPS = {"قلم عادي", "قلم خطاط", "فرشاة", "قلم رصاص", "قلم نيون", "قلم منقط",
            "قلم مزدوج", "طبشير", "ماركر", "بخاخ", "ممحاة خط", "ممحاة عناصر", "مسدس مياه", "سهم منقط", "سهم مزدوج", "تحريك"};
    private final RectF sheetRect = new RectF();
    private final RectF sheetViewport = new RectF();
    private float sheetScroll = 0, sheetScrollMax = 0, sheetDownY = 0, sheetStartScroll = 0;
    private boolean sheetDragging = false, sheetDownInside = false;
    private final RectF[] sheetRects = new RectF[24];
    private static final String[] SHEET_ICONS = {"link", "play", "pdf", "image", "wheel", "balloon", "book", "sticker",
            "pages", "export", "plan", "mic", "calc", "lessons", "shape", "record",
            "calc", "template", "bg", "link"};
    private static final String[] SHEET_CAPS = {"موقع", "يوتيوب", "ملف PDF", "صورة", "مجلة الطالب", "تشجيع", "آية", "ملصق",
            "الصفحات", "تصدير", "خطة الدرس", "ملاحظة صوتية", "آلة حاسبة", "دروسي", "قسمة مطولة", "فيديو الحصة",
            "مختبرات", "إطار ثابت", "لون الخلفية", "روابط جاهزة"};

    private OnCommand cmd;

    public interface OnCommand {
        void onSave(LawhView v);
        void onOpen(LawhView v);
        void onExport(LawhView v);
        void onPages(LawhView v);
        void onMore(LawhView v);
        void onNew(LawhView v);
        void onRename(LawhView v);
        void onTextAt(float nx, float ny);
        void onToggleNote(LawhView v);
        void onCardAt(float nx, float ny);
        void onOpenUrl(String url);
        void onTimer(LawhView v);
        void onSticker(LawhView v);
        void onVideoMenu(LawhView v);
        void onLiveClass(LawhView v);
        void onUiSize(LawhView v);
        void onPlayNote(String path);
        void onImportPdf(LawhView v);
        void onImportImage(LawhView v);
        void onPlan(LawhView v);
        void onWheel(LawhView v);
        void onCelebrateSound(int kind);
        void onAyah(LawhView v);
        void onEditText(int index);
        void onExit();
        void onPaper(LawhView v);
        void onTimerEnd();
        void onLessons(LawhView v);
        void onCalc(LawhView v);
        void onLabs(LawhView v, int tool); // 0 مختبرات، 1 إطار ثابت، 2 لون الخلفية، 3 روابط جاهزة
        void onEditLab(int index);
    }

    public LawhView(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        try { tfArabic = Typeface.createFromAsset(c.getAssets(), "AmiriQuran.ttf"); }
        catch (Exception e) { tfArabic = TF_SERIF; }
        try {
            uiScale = Math.max(0.5f, Math.min(2f,
                    c.getSharedPreferences("lawh_ui", Context.MODE_PRIVATE).getFloat("uiScale", 1f)));
        } catch (Throwable t) { uiScale = 1f; }
        stripH = 46 * d * uiScale;
        dockH = 76 * d * uiScale;
        paletteH = 44 * d;
        padPage = 8 * d;
        touchSlop = 6 * d;
        for (int i = 0; i < dockRects.length; i++) dockRects[i] = new RectF();
        for (int i = 0; i < railRects.length; i++) railRects[i] = new RectF();
        for (int i = 0; i < swatchRects.length; i++) swatchRects[i] = new RectF();
        for (int i = 0; i < widthRects.length; i++) widthRects[i] = new RectF();
        for (int i = 0; i < pageRects.length; i++) pageRects[i] = new RectF();
        for (int i = 0; i < topRects.length; i++) topRects[i] = new RectF();
        pStroke.setStyle(Paint.Style.STROKE);
        pStroke.setStrokeCap(Paint.Cap.ROUND);
        pStroke.setStrokeJoin(Paint.Join.ROUND);
        pText.setTypeface(TF_SANS);
        pLine.setStyle(Paint.Style.STROKE);
        pages.add(new Page());
        setFocusable(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        setContentDescription(Strings.tr("لوح — سبورة دروس"));
        // احترام تكبير خط النظام في نصوص الواجهة المرسومة
        try { fontScale = Math.max(0.85f, Math.min(1.6f, c.getResources().getConfiguration().fontScale)); }
        catch (Throwable t) { fontScale = 1f; }
    }

    public void setCommandListener(OnCommand c) { cmd = c; }

    @Override
    protected void onDetachedFromWindow() {
        try { if (timerH != null) timerH.removeCallbacksAndMessages(null); } catch (Throwable t) { }
        try { cancelLp(); } catch (Throwable t) { }
        try { bmpExec.shutdown(); } catch (Throwable t) { }   // خيط فك الصور ما يمسكش الـView بعد الفصل (#8)
        super.onDetachedFromWindow();
    }
    public String getLessonName() { return lessonName; }
    public int getPageCount() { return pages.size(); }

    Page cur() { return (exportPage != null) ? exportPage : pages.get(pageIndex); }

    // ---------- أدوات ----------
    private float dp(float v) { return v * d; }

    // حجم الواجهة كلها (أيقونات ونصوص وأشرطة وقوائم) من 50% لـ200%،
    // منفصل تمامًا عن زوم الصفحة/السبورة، ومحفوظ بعد القفل والفتح
    private float uiScale = 1f;
    float getUiScale() { return uiScale; }
    private float udp(float v) { return v * d * uiScale; }

    void setUiScale(float scale) {
        uiScale = Math.max(0.5f, Math.min(2f, scale));
        try {
            getContext().getSharedPreferences("lawh_ui", Context.MODE_PRIVATE)
                    .edit().putFloat("uiScale", uiScale).apply();
        } catch (Throwable t) { }
        applyUiScale();
    }

    private void applyUiScale() {
        stripH = 46 * d * uiScale;
        dockH = 76 * d * uiScale;
        if (getWidth() > 0 && getHeight() > 0) {
            layoutRects(getWidth(), getHeight());
            updateView();
        }
        invalidate();
    }

    // رقم تعديل بيزيد مع كل رسم (تشخيص/توافق) — الحفظ التلقائي ما بقاش يعتمد عليه (#7)
    private int rev = 0;
    int getRev() { return rev; }

    // رقم تعديل المحتوى الفعلي: بيزيد بس مع تغيير بيانات الدرس (مش مع الرسم/التحريك/المؤقت/الليزر)
    private int contentRev = 0;
    int getContentRev() { return contentRev; }
    void bumpContent() { contentRev++; }

    @Override
    public void invalidate() { rev++; super.invalidate(); }

    // حالة الحفظ المعروضة في الشارة العلوية
    private String saveState = "لم يُحفظ بعد";
    private boolean saveStateOk = false;
    void setSaveState(String text, boolean ok) { saveState = text; saveStateOk = ok; super.invalidate(); }

    // مقاس الصفحة المنطقي (نسبة عرض/ارتفاع) ثابت مع الدرس
    private float pageAspect = 0f;
    private final RectF uiRect = new RectF();
    private boolean exporting = false;

    private static final int MAX_UNDO = 300;
    private ArrayList<Op> gestureOps = null;
    private Object txItem = null, txBefore = null;

    // تنفيذ عملية وتسجيلها للتراجع
    void exec(Op op) {
        op.redo();
        record(op);
    }

    // تسجيل عملية اتنفذت فعلًا
    void record(Op op) {
        if (gestureOps != null) { gestureOps.add(op); return; }
        Page p = cur();
        p.undo.add(op);
        if (p.undo.size() > MAX_UNDO) p.undo.remove(0);
        p.redoOps.clear();
        bumpContent();
        invalidate();
    }

    void beginGesture() { gestureOps = new ArrayList<Op>(); }

    void endGesture() {
        ArrayList<Op> g = gestureOps;
        gestureOps = null;
        if (g == null || g.isEmpty()) return;
        record(g.size() == 1 ? g.get(0) : new GroupOp(g));
    }

    private Object selItem() {
        Page p = cur();
        if (selIndex < 0) return null;
        if (selType == 1 && selIndex < p.texts.size()) return p.texts.get(selIndex);
        if (selType == 2 && selIndex < p.cards.size()) return p.cards.get(selIndex);
        if (selType == 3 && selIndex < p.notes.size()) return p.notes.get(selIndex);
        if (selType == 4 && selIndex < p.stamps.size()) return p.stamps.get(selIndex);
        if (selType == 5 && selIndex < p.images.size()) return p.images.get(selIndex);
        if (selType == 8 && selIndex < p.labs.size()) return p.labs.get(selIndex);
        if ((selType == 6 || selType == 7) && selIndex < p.strokes.size()) return p.strokes.get(selIndex);
        return null;
    }

    private void beginTx() {
        txItem = selItem();
        txBefore = (txItem == null) ? null : snap(txItem);
    }

    private void endTx() {
        if (txItem != null) {
            Object after = snap(txItem);
            if (!sameSnap(txBefore, after)) record(new StateOp(txItem, txBefore, after));
        }
        txItem = null;
        txBefore = null;
    }

    private boolean removeByPick(int t, int i) {
        Page p = cur();
        ArrayList l = null;
        if (t == 1) l = p.texts;
        else if (t == 2) l = p.cards;
        else if (t == 3) l = p.notes;
        else if (t == 4) l = p.stamps;
        else if (t == 5) l = p.images;
        else if (t == 8) l = p.labs;
        else if (t == 6 || t == 7) l = p.strokes;
        if (l == null || i < 0 || i >= l.size()) return false;
        exec(new RemoveOp(l, l.get(i), i));
        return true;
    }

    void undo() {
        Page p = cur();
        if (p.undo.isEmpty()) return;
        Op op = p.undo.remove(p.undo.size() - 1);
        op.undo();
        p.redoOps.add(op);
        bumpContent();
        selType = 0; selIndex = -1;
        invalidate();
    }

    void redo() {
        Page p = cur();
        if (p.redoOps.isEmpty()) return;
        Op op = p.redoOps.remove(p.redoOps.size() - 1);
        op.redo();
        p.undo.add(op);
        bumpContent();
        selType = 0; selIndex = -1;
        invalidate();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private void clearList(ArrayList<Op> g, ArrayList list) {
        for (int i = list.size() - 1; i >= 0; i--) {
            Op o = new RemoveOp(list, list.get(i), i);
            o.redo();
            g.add(o);
        }
    }

    // مسح محتوى الصفحة كله (خطوط ونصوص وصور وكروت وأختام وملاحظات) — وبيتراجع عنه
    void clearPage() {
        Page p = cur();
        ArrayList<Op> g = new ArrayList<Op>();
        clearList(g, p.strokes);
        clearList(g, p.texts);
        clearList(g, p.cards);
        clearList(g, p.notes);
        clearList(g, p.stamps);
        clearList(g, p.images);
        clearList(g, p.labs);
        selType = 0; selIndex = -1;
        if (!g.isEmpty()) record(new GroupOp(g));
        invalidate();
    }

    private void setTool(int t) {
        tool = t;
        try { announceForAccessibility(Strings.tr(modeNameFor(t))); } catch (Throwable th) { }
        selType = 0; selIndex = -1;
        if (t == 1) penWidth = Math.max(penWidth, 12f);
        else if (t == 0 && penWidth > 20f) penWidth = 4.5f;
        invalidate();
    }



    void addPage() {
        pages.add(new Page());
        pageIndex = pages.size() - 1;
        bumpContent();
        invalidate();
    }

    void prevPage() { if (pageIndex > 0) { pageIndex--; invalidate(); } }
    void nextPage() { if (pageIndex < pages.size() - 1) { pageIndex++; invalidate(); } }
    void deletePage() {
        if (pages.size() <= 1) return;
        pages.remove(pageIndex);
        if (pageIndex >= pages.size()) pageIndex = pages.size() - 1;
        bumpContent();
        invalidate();
    }
    int getPageIndex() { return pageIndex; }
    void goPage(int i) {
        if (i < 0 || i >= pages.size()) return;
        pageIndex = i;
        selType = 0; selIndex = -1;
        invalidate();
    }
    // نسخ الصفحة الحالية بكل عناصرها (نسخة عميقة) بعدها مباشرة
    void duplicatePage() {
        if (pages.size() >= Limits.MAX_PAGES) return;
        pages.add(pageIndex + 1, copyPage(pages.get(pageIndex)));
        pageIndex++;
        selType = 0; selIndex = -1;
        bumpContent();
        invalidate();
    }
    // ترتيب الصفحات: نقل الحالية خطوة قبل/بعد، ويفضل عليها
    boolean movePage(int dir) {
        int target = Labs.movedPageIndex(pageIndex, dir, pages.size());
        if (target < 0) return false;
        Page pg = pages.remove(pageIndex);
        pages.add(target, pg);
        pageIndex = target;
        bumpContent();
        invalidate();
        return true;
    }
    int getPageBgColor() { return cur().bgColor; }
    void setPageBgColor(int argb) { cur().bgColor = argb; bumpContent(); invalidate(); }

    // ---------- بطاقات المختبرات (4.5) ----------
    LabItem addLab(String kind, String title, String body, int accent, int draw, String params,
                   float bw, float bh) {
        LabItem li = new LabItem();
        li.kind = kind; li.title = title; li.body = body;
        li.accent = accent; li.draw = draw; li.params = params == null ? "" : params;
        li.bw = bw; li.bh = bh;
        // إزاحة خفيفة متدرجة عشان البطاقات المتتالية ما تتغطاش على بعضها
        int n = cur().labs.size() % 5;
        li.nx = 0.5f + (n - 2) * 0.03f;
        li.ny = 0.42f + (n - 2) * 0.03f;
        exec(new AddOp(cur().labs, li, cur().labs.size()));
        selType = 8; selIndex = cur().labs.size() - 1;
        invalidate();
        return li;
    }
    LabItem addFlashCard(String front, String back, int accent) {
        LabItem li = addLab("flash", "بطاقة سؤال", "", accent, 0, "", 320f, 210f);
        li.front = front; li.back = back;
        return li;
    }
    LabItem addQuizCard(String front, String back) {
        LabItem li = addLab("quiz", "سؤال اختبار", "", 0xFF7C5CFC, 0, "", 340f, 240f);
        li.front = front; li.back = back;
        return li;
    }
    // إطار ثابت: مثبّت على منطقة العرض فلا يتحرك مع تحريك/تكبير الصفحة، والكتابة فوقه
    LabItem addFrame(int style, int accent) {
        LabItem li = new LabItem();
        li.kind = "frame"; li.pinned = true; li.style = style; li.accent = accent;
        li.title = "إطار ثابت";
        li.nx = 0.5f; li.ny = 0.5f;
        float wdp = (uiRect.width() > 0 ? uiRect.width() : getWidth()) / Math.max(0.1f, d);
        float hdp = (uiRect.height() > 0 ? uiRect.height() : getHeight()) / Math.max(0.1f, d);
        li.bw = Math.max(160f, wdp * 0.94f);
        li.bh = Math.max(140f, hdp * 0.94f);
        exec(new AddOp(cur().labs, li, cur().labs.size()));
        selType = 8; selIndex = cur().labs.size() - 1;
        invalidate();
        return li;
    }
    // خطة حصة كعرض بصري: صفحات جديدة تضاف لآخر الدرس دون حذف الموجود
    int addPlanPages(java.util.ArrayList<String[]> plan) {
        int[] accents = {0xFF0E7C86, 0xFF2F6BFF, 0xFF7C5CFC, 0xFFE2A03C, 0xFF12A06A};
        int first = pages.size();
        for (int i = 0; i < plan.size() && pages.size() < Limits.MAX_PAGES; i++) {
            Page pg = new Page();
            LabItem li = new LabItem();
            li.kind = "plan"; li.title = plan.get(i)[0]; li.body = plan.get(i)[1];
            li.accent = accents[i % accents.length];
            li.bw = 380f; li.bh = 300f; li.nx = 0.5f; li.ny = 0.45f;
            pg.labs.add(li);
            pages.add(pg);
        }
        if (pages.size() > first) pageIndex = first;
        selType = 0; selIndex = -1;
        bumpContent();
        invalidate();
        return pages.size() - first;
    }
    int labCount() { return cur().labs.size(); }
    void setLessonName(String n) { lessonName = n; bumpContent(); invalidate(); }
    void setPlanText(String t) { planText = (t == null) ? "" : t; bumpContent(); invalidate(); }
    int shapeKind = 1;

    void setShape(int kind) { shapeKind = kind; tool = 3; laserOn = false; invalidate(); }

    void addTextAt(float nx, float ny, String text) { addTextAt(nx, ny, text, 18f); }

    void addTextAt(float nx, float ny, String text, float size) {
        if (text == null || text.trim().length() == 0) return;
        TextItem t = new TextItem();
        t.nx = Math.max(0.02f, Math.min(0.95f, nx));
        t.ny = Math.max(0.05f, Math.min(0.95f, ny));
        t.text = text;
        t.color = color;
        t.size = Math.max(10f, Math.min(120f, size));
        exec(new AddOp(cur().texts, t, cur().texts.size()));
        selType = 1; selIndex = cur().texts.size() - 1;
        clampTextInside(t);
        invalidate();
    }

    // إضافة نص بحيث نقطة الضغط هي مركز صندوق الحروف بالضبط:
    // قبل كده نقطة الضغط كانت الحافة اليمنى فالنص الطويل يظهر بعيد شمالها.
    void addTextCenteredAt(float nx, float ny, String text) {
        if (text == null || text.trim().length() == 0) return;
        TextItem t = new TextItem();
        t.text = text;
        t.color = color;
        t.size = 18f;
        int maxW = textWidthPx(t);
        buildLayout(t, maxW);
        float gw = (t.layBounds == null) ? dp(60) : Math.max(1f, t.layBounds.width());
        float gh = (t.layBounds == null) ? dp(24) : Math.max(1f, t.layBounds.height());
        float[] a = Limits.centeredAnchor(nx, ny, gw, gh,
                Math.max(1f, vr.width()), Math.max(1f, vr.height()));
        t.nx = a[0]; t.ny = a[1];
        exec(new AddOp(cur().texts, t, cur().texts.size()));
        selType = 1; selIndex = cur().texts.size() - 1;
        clampTextInside(t);
        invalidate();
    }

    // النص يفضل جوه منطقة السبورة المرئية (uiRect) مش مستطيل الصفحة vr:
    // vr عرضه بيتحكم فيه نسبة أبعاد الدرس المحفوظة، فلو الدرس اتعمل في
    // وضع عمودي واتفتح أفقي بيبقى vr شريطًا ضيقًا في النص، وإطار الكلمة
    // يملأ عرضه فالتقييد عليه كان بيحبس السحب يمين/شمال تمامًا بينما
    // فوق/تحت شغال (علة 4.1). الورقة لا نهائية ومرئية على الشاشة كلها،
    // فحد الحركة هو الشاشة المرئية، ولو النص أعرض منها فلا حبس أفقي.
    private void clampTextInside(TextItem t) {
        try {
            RectF r = textRect(t);
            if (r == null || vr.width() <= 0) return;
            RectF b = (uiRect.width() > 0 && uiRect.height() > 0) ? uiRect : vr;
            float[] dxy = Limits.clampBoxDelta(r.left, r.top, r.right, r.bottom,
                    b.left, b.top, b.right, b.bottom, dp(4));
            t.nx += dxy[0] / Math.max(1f, vr.width());
            t.ny += dxy[1] / Math.max(1f, vr.height());
        } catch (Throwable th) { }
    }

    String getTextAt(int i) {
        Page p = cur();
        return (i >= 0 && i < p.texts.size()) ? p.texts.get(i).text : "";
    }

    void setTextAt(int i, String t) {
        Page p = cur();
        if (i >= 0 && i < p.texts.size() && t != null && t.trim().length() > 0) {
            TextItem ti = p.texts.get(i);
            Object before = snap(ti);
            ti.text = t;
            record(new StateOp(ti, before, snap(ti)));
            invalidate();
        }
    }

    void addSticker(String emoji) {
        TextItem t = new TextItem();
        t.nx = 0.45f; t.ny = 0.30f;
        t.text = emoji;
        t.color = 0xFF1B2430;
        t.size = 40f;
        t.sticker = true;
        exec(new AddOp(cur().texts, t, cur().texts.size()));
        // الملصق يتحدد فورًا عشان يتحرك ويتكبر ويتمسح زي النص بالظبط
        selType = 1; selIndex = cur().texts.size() - 1;
        clampTextInside(t);
        RectF r = textRect(t);
        float cx = (r != null) ? r.centerX() : getWidth() / 2f;
        float cy = (r != null) ? r.centerY() : getHeight() / 2f;
        celebrateElement(cx, cy, stickerSound(emoji), null, stickerColor(emoji), stickerBurstType(emoji));
        markFx(1, selIndex);
        invalidate();
    }

    private boolean isSticker(TextItem t) {
        return t != null && (t.sticker || Limits.isStickerText(t.text));
    }

    void addCardAt(float nx, float ny, String url, int kind) {
        addCardAt(nx, ny, url, kind, null);
    }
    void addCardAt(float nx, float ny, String url, int kind, String label) {
        if (url == null || url.length() == 0) return;
        CardItem ci = new CardItem();
        if (nx < 0) { nx = 0.12f; ny = 0.12f; }
        ci.nx = nx; ci.ny = ny;
        ci.url = url;
        ci.kind = kind;
        ci.label = label;
        exec(new AddOp(cur().cards, ci, cur().cards.size()));
        invalidate();
    }

    private android.graphics.Bitmap CurBg() {
        Page p = cur();
        if (p.bgPath == null) return null;
        android.graphics.Bitmap b = getBmp(p.bgPath, 2000);
        if (!exporting) {
            if (pageIndex + 1 < pages.size()) getBmp(pages.get(pageIndex + 1).bgPath, 2000);
            if (pageIndex > 0) getBmp(pages.get(pageIndex - 1).bgPath, 2000);
        }
        return b;
    }

    // ---------- كاش الصور: حد أقصى بالذاكرة + فك في الخلفية ----------
    private final android.util.LruCache<String, Bitmap> bmpCache = new android.util.LruCache<String, Bitmap>(
            (int) Math.max(8L * 1024 * 1024, Math.min(Integer.MAX_VALUE / 2, Runtime.getRuntime().maxMemory() / 6))) {
        @Override
        protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
    };
    private final java.util.HashSet<String> bmpLoading = new java.util.HashSet<String>();
    private final java.util.HashMap<String, Long> bmpFailed = new java.util.HashMap<String, Long>();
    private final java.util.concurrent.ExecutorService bmpExec = java.util.concurrent.Executors.newSingleThreadExecutor(
            new java.util.concurrent.ThreadFactory() {
                public Thread newThread(Runnable r) {
                    Thread t = new Thread(r, "lawh-bmp");
                    t.setDaemon(true);
                    return t;
                }
            });

    private static Bitmap decodeSampled(String path, int maxW) {
        try {
            android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            android.graphics.BitmapFactory.decodeFile(path, o);
            int sample = 1;
            while ((o.outWidth > 0 && o.outWidth / sample > maxW) || (o.outHeight > 0 && o.outHeight / sample > maxW)) sample *= 2;
            android.graphics.BitmapFactory.Options o2 = new android.graphics.BitmapFactory.Options();
            o2.inSampleSize = sample;
            return android.graphics.BitmapFactory.decodeFile(path, o2);
        } catch (Throwable t) {
            return null;
        }
    }

    private Bitmap getBmp(final String path, final int maxW) {
        if (path == null || path.length() == 0) return null;
        final String key = path + "@" + maxW;
        Bitmap b = bmpCache.get(key);
        if (b != null) return b;
        if (exporting) {
            b = decodeSampled(path, maxW);
            if (b != null) bmpCache.put(key, b);
            return b;
        }
        synchronized (bmpLoading) {
            if (bmpLoading.contains(key)) return null;
            Long ft = bmpFailed.get(key);
            if (ft != null) {
                if (System.currentTimeMillis() - ft < 15000L) return null;
                bmpFailed.remove(key);   // نجرّب تاني بعد 15 ثانية (ممكن الفشل كان ذاكرة مؤقتة)
            }
            bmpLoading.add(key);
        }
        try {
            bmpExec.execute(new Runnable() {
                public void run() {
                    Bitmap r = decodeSampled(path, maxW);
                    synchronized (bmpLoading) {
                        bmpLoading.remove(key);
                        if (r == null) bmpFailed.put(key, System.currentTimeMillis());
                    }
                    if (r != null) bmpCache.put(key, r);
                    postInvalidate();
                }
            });
        } catch (Throwable t) {
            synchronized (bmpLoading) { bmpLoading.remove(key); }
        }
        return null;
    }

    void setPageBackground(String path) { cur().bgPath = path; bumpContent(); invalidate(); }

    boolean hasContent() {
        if (planText != null && planText.trim().length() > 0) return true;
        if (pages.size() > 1) return true;
        for (int i = 0; i < pages.size(); i++) {
            Page p = pages.get(i);
            if (!p.strokes.isEmpty() || !p.texts.isEmpty() || !p.cards.isEmpty() || !p.notes.isEmpty()
                    || !p.stamps.isEmpty() || !p.images.isEmpty() || !p.labs.isEmpty()
                    || p.bgPath != null || p.bgColor != 0) return true;
        }
        return false;
    }

    void importPages(String[] paths) {
        if (paths == null || paths.length == 0) return;
        if (!hasContent()) {
            try {
                android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                android.graphics.BitmapFactory.decodeFile(paths[0], o);
                if (o.outWidth > 0 && o.outHeight > 0) {
                    pageAspect = Math.max(0.5f, Math.min(2.2f, o.outWidth / (float) o.outHeight));
                    if (getWidth() > 0) layoutRects(getWidth(), getHeight());
                    updateView();
                }
            } catch (Throwable t) { }
        }
        boolean empty = !hasContent();
        for (int i = 0; i < paths.length; i++) {
            Page p = (i == 0 && empty) ? cur() : new Page();
            p.bgPath = paths[i];
            if (i > 0 || !empty) pages.add(p);
        }
        bumpContent();
        invalidate();
    }

    void setRecording(boolean on) { recOn = on; invalidate(); }
    void setNoteRecording(boolean on) { noteRec = on; invalidate(); }

    void addNoteAtCentre(String path) {
        addNoteAt(0.5f, 0.22f, path);
    }

    void addNoteAt(float nx, float ny, String path) {
        if (path == null || path.length() == 0) return;
        NoteItem ni = new NoteItem();
        ni.nx = nx; ni.ny = ny; ni.path = path;
        exec(new AddOp(cur().notes, ni, cur().notes.size()));
        selType = 3; selIndex = cur().notes.size() - 1;
        invalidate();
    }

    int celebrateSeconds = 5;
    private int celebrateKind = -1;
    private long celebrateEnd = 0;
    private long celebrateStart = 0;
    private long lastCelebrateFrame = 0;
    private String celebrateWord = null;
    private final RectF wordBadgeRect = new RectF();
    private final RectF centreFxRect = new RectF();
    // جسيمات الاحتفال: x,y,vx,vy,size,color,phase,type,rot,vr
    // type: 0 قصاصة، 1 دايرة، 2 نجمة، 3 قلب، 4 بالونة، 5 شريط، 6 بريق، 7 نغمة
    private final ArrayList<float[]> parts = new ArrayList<float[]>();
    // انفجارات قصيرة عند ضغط أي عنصر: x,y,vx,vy,age,life,size,color,type,rot,vr
    private final ArrayList<float[]> bursts = new ArrayList<float[]>();
    private String wordFlash = null;
    private long wordFlashStart = 0, wordFlashEnd = 0;
    private int wordFlashColor = 0xFF12A06A;
    private int lastFxType = 0, lastFxIndex = -1;
    private long lastFxStart = 0;
    private static final int[] CHEER_COLS = {0xFFFF2D95, 0xFFFF9100, 0xFFFFD166, 0xFF12A06A,
            0xFF00B8D9, 0xFF2979FF, 0xFF7C5CFC, 0xFFE23B3B};

    void setCelebrateSeconds(int sec) { celebrateSeconds = sec; }

    private void markFx(int type, int index) {
        lastFxType = type; lastFxIndex = index; lastFxStart = System.currentTimeMillis();
    }

    private float fxPulse(int type, int index) {
        if (type != lastFxType || index != lastFxIndex) return 1f;
        float t = (System.currentTimeMillis() - lastFxStart) / 650f;
        if (t < 0f || t > 1f) return 1f;
        return 1f + 0.28f * (float) Math.sin(Math.PI * t) * (1f - t * 0.35f);
    }

    // صوت كل ختم تشجيع عند إضافته أو الضغط عليه
    static int stampSound(int kind) {
        switch (kind) {
            case 0: case 1: case 2: return 31;          // بريق نجوم
            case 3: return 20;                            // أحسنت منطوقة
            case 4: return 21;                            // ممتاز منطوقة
            case 5: return 24;                            // عاش منطوقة
            case 6: return 32;                            // رنين صح
            case 7: return 25;                            // ممتاز جدًا منطوقة
            case 8: case 9: return 37;                    // قفزة مرحة
            case 10: return 33;                           // قلوب
            case 11: return 39;                           // تاج
            case 12: return 8;                            // كأس
            case 13: return 38;                           // ميدالية
            case 14: return 30;                           // فرقعة بالونة
            case 15: return 23;                           // رائع منطوقة
            default: return 31;
        }
    }

    static String stampWord(int kind) {
        switch (kind) {
            case 3: return "أحسنت";
            case 4: return "ممتاز";
            case 5: return "عاش";
            case 7: return "ممتاز جدًا";
            case 15: return "رائع";
            default: return null;
        }
    }

    // صوت ولون ونوع انفجار كل ملصق إيموجي
    static int stickerSound(String e) {
        if (e == null) return 37;
        if (e.contains("⭐") || e.contains("🌟") || e.contains("✨")) return 31;
        if (e.contains("✅") || e.contains("💡") || e.contains("💯")) return 32;
        if (e.contains("🎉")) return 34;
        if (e.contains("👏")) return 0;
        if (e.contains("❤")) return 33;
        if (e.contains("🔥") || e.contains("🚀")) return 35;
        if (e.contains("🏆")) return 8;
        if (e.contains("🥇")) return 38;
        if (e.contains("👑")) return 39;
        if (e.contains("🎈")) return 30;
        return 37;
    }

    static int stickerColor(String e) {
        if (e == null) return 0xFFFF9100;
        if (e.contains("❤")) return 0xFFE23B3B;
        if (e.contains("⭐") || e.contains("🌟") || e.contains("🏆") || e.contains("🥇") || e.contains("👑")) return 0xFFFFB300;
        if (e.contains("✅") || e.contains("💯")) return 0xFF12A06A;
        if (e.contains("🎈")) return 0xFFFF2D95;
        if (e.contains("🚀")) return 0xFF2979FF;
        return 0xFFFF9100;
    }

    static int stickerBurstType(String e) {
        if (e == null) return 0;
        if (e.contains("❤")) return 3;
        if (e.contains("⭐") || e.contains("🌟") || e.contains("🏆") || e.contains("🥇") || e.contains("👑")) return 2;
        if (e.contains("🎈")) return 0;
        return 0;
    }

    private void addBurst(float x, float y, int color, int type, int count) {
        java.util.Random rnd = new java.util.Random();
        for (int i = 0; i < count; i++) {
            double a = rnd.nextDouble() * Math.PI * 2;
            float sp = dp(1.2f) + rnd.nextFloat() * dp(4.2f);
            int col = (i % 3 == 0) ? CHEER_COLS[rnd.nextInt(CHEER_COLS.length)] : color;
            bursts.add(new float[]{x, y, (float) Math.cos(a) * sp, (float) Math.sin(a) * sp - dp(1.4f),
                    0f, 34f + rnd.nextInt(22), dp(5f) + rnd.nextFloat() * dp(7f), col,
                    (i % 4 == 0) ? 2 : type, rnd.nextFloat() * 6.28f, (rnd.nextFloat() - 0.5f) * 0.35f});
        }
        invalidate();
    }

    // احتفال عنصر واحد (ملصق/ختم/كلمة): انفجار قصاصات ونجوم + صوت مناسب + كلمة كبيرة إن وجدت
    void celebrateElement(float x, float y, int sound, String word, int color, int burstType) {
        addBurst(x, y, color, burstType, 42);
        if (word != null && word.length() > 0) {
            wordFlash = word;
            wordFlashColor = color;
            wordFlashStart = System.currentTimeMillis();
            wordFlashEnd = wordFlashStart + 2200;
        }
        if (cmd != null) cmd.onCelebrateSound(sound);
        invalidate();
    }

    private float[] newPart(java.util.Random rnd, int type, float x, float y, float vx, float vy, float size) {
        return new float[]{x, y, vx, vy, size, CHEER_COLS[rnd.nextInt(CHEER_COLS.length)],
                rnd.nextFloat() * 6.28f, type, rnd.nextFloat() * 6.28f, (rnd.nextFloat() - 0.5f) * 0.22f};
    }

    void startCelebration(int kind) {
        celebrateKind = kind;
        celebrateWord = (kind >= 8 && kind <= 11) ? CHEER_WORDS[kind - 8] : null;
        parts.clear();
        java.util.Random rnd = new java.util.Random();
        float W = Math.max(1f, getWidth()), H = Math.max(1f, getHeight());
        if (kind == 3) {
            // بلالين كبيرة جميلة تطفو لفوق — اضغط عليها تفرقع
            int n = Math.max(9, Math.min(16, (int) (W / dp(95))));
            for (int i = 0; i < n; i++) {
                float r = dp(34) + rnd.nextFloat() * dp(26);
                float x = dp(50) + rnd.nextFloat() * Math.max(dp(60), W - dp(100));
                float y = H * 0.25f + rnd.nextFloat() * H * 0.95f;
                parts.add(newPart(rnd, 4, x, y, (rnd.nextFloat() - 0.5f) * dp(0.5f),
                        -(dp(0.55f) + rnd.nextFloat() * dp(0.85f)), r));
            }
        } else if (kind == 1) {
            for (int i = 0; i < 46; i++)
                parts.add(newPart(rnd, (i % 4 == 0) ? 6 : 2, rnd.nextFloat() * W,
                        H * (0.12f + rnd.nextFloat() * 0.76f), (rnd.nextFloat() - 0.5f) * dp(0.4f),
                        -(dp(0.15f) + rnd.nextFloat() * dp(0.5f)), dp(13) + rnd.nextFloat() * dp(20)));
        } else if (kind == 4) {
            for (int i = 0; i < 34; i++)
                parts.add(newPart(rnd, 3, rnd.nextFloat() * W, H + rnd.nextFloat() * H * 0.7f,
                        (rnd.nextFloat() - 0.5f) * dp(0.6f), -(dp(0.8f) + rnd.nextFloat() * dp(1.3f)),
                        dp(15) + rnd.nextFloat() * dp(20)));
            for (int i = 0; i < parts.size(); i++) parts.get(i)[5] = (i % 3 == 0) ? 0xFFFF2D95 : 0xFFE23B3B;
        } else if (kind == 2) {
            for (int i = 0; i < 26; i++)
                parts.add(newPart(rnd, 6, rnd.nextFloat() * W, rnd.nextFloat() * H * 0.6f,
                        0, dp(0.2f), dp(4) + rnd.nextFloat() * dp(5)));
        } else {
            int n = (kind == 5) ? 150 : 110;
            for (int i = 0; i < n; i++) {
                int type = (i % 5 == 0) ? 2 : ((i % 3 == 0) ? 5 : ((i % 2 == 0) ? 0 : 1));
                parts.add(newPart(rnd, type, rnd.nextFloat() * W, -rnd.nextFloat() * H * 0.65f,
                        (rnd.nextFloat() - 0.5f) * dp(1.6f), dp(1.6f) + rnd.nextFloat() * dp(3.2f),
                        dp(6) + rnd.nextFloat() * dp(8)));
            }
            if (kind >= 8 && kind <= 11) {
                for (int i = 0; i < 7; i++) {
                    float r = dp(28) + rnd.nextFloat() * dp(18);
                    parts.add(newPart(rnd, 4, dp(55) + rnd.nextFloat() * Math.max(dp(60), W - dp(110)),
                            H * 0.55f + rnd.nextFloat() * H * 0.75f, (rnd.nextFloat() - 0.5f) * dp(0.4f),
                            -(dp(0.5f) + rnd.nextFloat() * dp(0.7f)), r));
                }
            }
        }
        celebrateStart = System.currentTimeMillis();
        lastCelebrateFrame = celebrateStart;
        celebrateEnd = celebrateStart + celebrateSeconds * 1000L;
        if (celebrateWord != null) {
            wordFlash = celebrateWord;
            wordFlashColor = CHEER_COLS[(kind - 8) % CHEER_COLS.length];
            wordFlashStart = celebrateStart;
            wordFlashEnd = celebrateEnd;
        }
        invalidate();
    }

    private void popBalloon(int idx) {
        if (idx < 0 || idx >= parts.size()) return;
        float[] b = parts.remove(idx);
        addBurst(b[0], b[1], (int) b[5], 0, 46);
        if (cmd != null) cmd.onCelebrateSound(30);
        boolean anyBalloon = false;
        for (int i = 0; i < parts.size(); i++) if ((int) parts.get(i)[7] == 4) { anyBalloon = true; break; }
        if (!anyBalloon && celebrateKind == 3) {
            // فرقعت كل البلالين: احتفال كبير
            addBurst(getWidth() / 2f, getHeight() * 0.42f, 0xFFFFB300, 2, 90);
            wordFlash = "أحسنت";
            wordFlashColor = 0xFF12A06A;
            wordFlashStart = System.currentTimeMillis();
            wordFlashEnd = wordFlashStart + 2400;
            celebrateEnd = Math.max(celebrateEnd, wordFlashEnd);
            if (cmd != null) cmd.onCelebrateSound(20);
        }
        invalidate();
    }

    // ضغطة على عنصر احتفال شغال: بلونة تفرقع، كلمة تُنطق تاني، نجمة/قلب ينفجر قصاصات
    private boolean hitCelebration(float x, float y) {
        long now = System.currentTimeMillis();
        if (now > celebrateEnd && now > wordFlashEnd) return false;
        if (wordFlash != null && now <= wordFlashEnd && wordBadgeRect.contains(x, y)) {
            int code = 20;
            for (int i = 0; i < CHEER_WORDS.length; i++) if (CHEER_WORDS[i].equals(wordFlash)) code = 20 + i;
            addBurst(x, y, wordFlashColor, 2, 36);
            if (cmd != null) cmd.onCelebrateSound(code);
            return true;
        }
        if (now > celebrateEnd) return false;
        for (int i = parts.size() - 1; i >= 0; i--) {
            float[] p = parts.get(i);
            int type = (int) p[7];
            if (type == 4) {
                float dx = (x - p[0]) / Math.max(1f, p[4]);
                float dy = (y - p[1]) / Math.max(1f, p[4] * 1.18f);
                if (dx * dx + dy * dy <= 1.15f) { popBalloon(i); return true; }
            }
        }
        if ((celebrateKind == 0 || celebrateKind == 6 || celebrateKind == 7 || celebrateKind == 12)
                && centreFxRect.contains(x, y)) {
            int sound = (celebrateKind == 0) ? 0 : (celebrateKind == 6 ? 8 : (celebrateKind == 7 ? 38 : 7));
            celebrateElement(centreFxRect.centerX(), centreFxRect.centerY(), sound, null, 0xFFFFB300, 2);
            return true;
        }
        for (int i = parts.size() - 1; i >= 0; i--) {
            float[] p = parts.get(i);
            float rr = p[4] + dp(16);
            float dx = x - p[0], dy = y - p[1];
            if (dx * dx + dy * dy <= rr * rr) {
                int type = (int) p[7];
                int sound = (type == 3) ? 33 : ((type == 2 || type == 6) ? 31 : 30);
                addBurst(p[0], p[1], (int) p[5], type == 3 ? 3 : 0, 30);
                if (cmd != null) cmd.onCelebrateSound(sound);
                return true;
            }
        }
        return false;
    }

    private void drawBalloon(Canvas c, float cx, float cy, float r, int color, float phase, long now) {
        float sway = (float) Math.sin(now / 520.0 + phase) * dp(3);
        cx += sway;
        // خيط متموّج
        pLine.setStyle(Paint.Style.STROKE);
        pLine.setColor(0x99000000);
        pLine.setStrokeWidth(dp(1.4f));
        pPath.reset();
        pPath.moveTo(cx, cy + r * 1.28f);
        pPath.cubicTo(cx - r * 0.35f, cy + r * 1.65f, cx + r * 0.35f, cy + r * 1.95f, cx, cy + r * 2.35f);
        c.drawPath(pPath, pLine);
        // جسم البلونة بتدرج ولمعة
        pFill.setStyle(Paint.Style.FILL);
        pFill.setShader(new android.graphics.RadialGradient(cx - r * 0.35f, cy - r * 0.45f, r * 1.55f,
                brighten(color, 0.55f), color, android.graphics.Shader.TileMode.CLAMP));
        c.drawOval(cx - r, cy - r * 1.18f, cx + r, cy + r * 1.18f, pFill);
        pFill.setShader(null);
        pLine.setColor(alpha(color, 0x99));
        pLine.setStrokeWidth(dp(1.2f));
        c.drawOval(cx - r, cy - r * 1.18f, cx + r, cy + r * 1.18f, pLine);
        // عقدة
        pFill.setColor(color);
        pPath.reset();
        pPath.moveTo(cx - r * 0.14f, cy + r * 1.16f);
        pPath.lineTo(cx + r * 0.14f, cy + r * 1.16f);
        pPath.lineTo(cx, cy + r * 1.34f);
        pPath.close();
        c.drawPath(pPath, pFill);
        // لمعة بيضاء
        pFill.setColor(0xB3FFFFFF);
        c.save();
        c.rotate(-24f, cx - r * 0.38f, cy - r * 0.48f);
        c.drawOval(cx - r * 0.55f, cy - r * 0.78f, cx - r * 0.20f, cy - r * 0.18f, pFill);
        c.restore();
        pFill.setColor(0x66FFFFFF);
        c.drawCircle(cx + r * 0.34f, cy + r * 0.30f, r * 0.10f, pFill);
        // نجمة صغيرة على البلونة
        pFill.setColor(0xE6FFFFFF);
        starPath(c, cx + r * 0.18f, cy - r * 0.05f, r * 0.20f);
    }

    private void drawTrophy(Canvas c, float cx, float cy, float r) {
        int gold = 0xFFFFB300, dark = 0xFFB26A00;
        pFill.setStyle(Paint.Style.FILL);
        pLine.setStyle(Paint.Style.STROKE);
        pLine.setStrokeCap(Paint.Cap.ROUND);
        // مقابض
        pLine.setColor(dark);
        pLine.setStrokeWidth(r * 0.13f);
        pPath.reset(); pPath.addArc(cx - r * 0.95f, cy - r * 0.72f, cx - r * 0.28f, cy + r * 0.05f, 90, 180); c.drawPath(pPath, pLine);
        pPath.reset(); pPath.addArc(cx + r * 0.28f, cy - r * 0.72f, cx + r * 0.95f, cy + r * 0.05f, -90, 180); c.drawPath(pPath, pLine);
        // كوب
        pFill.setShader(new android.graphics.LinearGradient(cx - r * 0.6f, cy - r, cx + r * 0.6f, cy + r * 0.4f,
                0xFFFFE082, gold, android.graphics.Shader.TileMode.CLAMP));
        pPath.reset();
        pPath.moveTo(cx - r * 0.62f, cy - r * 0.92f);
        pPath.lineTo(cx + r * 0.62f, cy - r * 0.92f);
        pPath.cubicTo(cx + r * 0.58f, cy - r * 0.05f, cx + r * 0.34f, cy + r * 0.30f, cx, cy + r * 0.34f);
        pPath.cubicTo(cx - r * 0.34f, cy + r * 0.30f, cx - r * 0.58f, cy - r * 0.05f, cx - r * 0.62f, cy - r * 0.92f);
        pPath.close();
        c.drawPath(pPath, pFill);
        pFill.setShader(null);
        pFill.setColor(0xFFFF8F00);
        c.drawRoundRect(cx - r * 0.66f, cy - r * 1.02f, cx + r * 0.66f, cy - r * 0.82f, r * 0.08f, r * 0.08f, pFill);
        pFill.setColor(0xFFFFFFFF);
        starPath(c, cx, cy - r * 0.42f, r * 0.30f);
        // ساق وقاعدة
        pFill.setColor(dark);
        c.drawRect(cx - r * 0.13f, cy + r * 0.32f, cx + r * 0.13f, cy + r * 0.68f, pFill);
        pFill.setColor(0xFF6D4C41);
        c.drawRoundRect(cx - r * 0.55f, cy + r * 0.68f, cx + r * 0.55f, cy + r * 0.94f, r * 0.07f, r * 0.07f, pFill);
        pFill.setColor(0xFFFFE082);
        c.drawRoundRect(cx - r * 0.55f, cy + r * 0.68f, cx + r * 0.55f, cy + r * 0.78f, r * 0.05f, r * 0.05f, pFill);
    }

    private void drawMedal(Canvas c, float cx, float cy, float r, long now) {
        float swing = (float) Math.sin(now / 420.0) * 0.10f;
        c.save();
        c.rotate((float) Math.toDegrees(swing), cx, cy - r * 1.25f);
        // شريط
        pFill.setStyle(Paint.Style.FILL);
        pFill.setColor(0xFFE23B3B);
        pPath.reset();
        pPath.moveTo(cx - r * 0.42f, cy - r * 1.30f); pPath.lineTo(cx - r * 0.05f, cy - r * 1.30f);
        pPath.lineTo(cx - r * 0.18f, cy - r * 0.25f); pPath.lineTo(cx - r * 0.48f, cy - r * 0.35f);
        pPath.close(); c.drawPath(pPath, pFill);
        pFill.setColor(0xFF2979FF);
        pPath.reset();
        pPath.moveTo(cx + r * 0.05f, cy - r * 1.30f); pPath.lineTo(cx + r * 0.42f, cy - r * 1.30f);
        pPath.lineTo(cx + r * 0.48f, cy - r * 0.35f); pPath.lineTo(cx + r * 0.18f, cy - r * 0.25f);
        pPath.close(); c.drawPath(pPath, pFill);
        // ميدالية ذهبية
        pFill.setShader(new android.graphics.RadialGradient(cx - r * 0.25f, cy - r * 0.25f, r * 1.2f,
                0xFFFFE082, 0xFFFFB300, android.graphics.Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy + r * 0.28f, r * 0.62f, pFill);
        pFill.setShader(null);
        pLine.setStyle(Paint.Style.STROKE);
        pLine.setColor(0xFFB26A00);
        pLine.setStrokeWidth(r * 0.07f);
        c.drawCircle(cx, cy + r * 0.28f, r * 0.62f, pLine);
        c.drawCircle(cx, cy + r * 0.28f, r * 0.46f, pLine);
        pFill.setColor(0xFFFFFFFF);
        starPath(c, cx, cy + r * 0.28f, r * 0.34f);
        c.restore();
    }

    private void drawWordBadge(Canvas c, String word, int color, long start, long end, long now) {
        if (word == null || now > end) { wordBadgeRect.setEmpty(); return; }
        float t = Math.min(1f, (now - start) / 520f);
        float elastic = 1f + 0.35f * (float) Math.sin(t * Math.PI * 1.6) * (1f - t);
        float pulse = 1f + 0.045f * (float) Math.sin(now / 180.0);
        float size = dp(58) * elastic * pulse;
        pText.setTypeface(TF_SANS_BOLD);
        pText.setTextSize(size);
        String txt = Strings.tr(word) + "!";
        float tw = pText.measureText(txt);
        float maxW = getWidth() * 0.86f;
        if (tw + dp(64) > maxW) {
            size *= maxW / (tw + dp(64));
            pText.setTextSize(size);
            tw = pText.measureText(txt);
        }
        float w = tw + dp(72), h = size * 1.55f;
        float cx = getWidth() / 2f, cy = getHeight() * 0.40f;
        wordBadgeRect.set(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2);
        pFill.setStyle(Paint.Style.FILL);
        pFill.setColor(0x33000000);
        c.drawRoundRect(wordBadgeRect.left + dp(3), wordBadgeRect.top + dp(6),
                wordBadgeRect.right + dp(3), wordBadgeRect.bottom + dp(6), h * 0.42f, h * 0.42f, pFill);
        pFill.setShader(new android.graphics.LinearGradient(wordBadgeRect.left, wordBadgeRect.top,
                wordBadgeRect.right, wordBadgeRect.bottom, brighten(color, 0.28f), color,
                android.graphics.Shader.TileMode.CLAMP));
        c.drawRoundRect(wordBadgeRect, h * 0.42f, h * 0.42f, pFill);
        pFill.setShader(null);
        pLine.setStyle(Paint.Style.STROKE);
        pLine.setColor(0xFFFFFFFF);
        pLine.setStrokeWidth(dp(3));
        c.drawRoundRect(wordBadgeRect, h * 0.42f, h * 0.42f, pLine);
        pFill.setColor(0xFFFFD166);
        starPath(c, wordBadgeRect.left + dp(24), cy, dp(13));
        starPath(c, wordBadgeRect.right - dp(24), cy, dp(13));
        pText.setTextAlign(Paint.Align.CENTER);
        pText.setColor(0x66000000);
        c.drawText(txt, cx + dp(2), cy + size * 0.36f + dp(2), pText);
        pText.setColor(0xFFFFFFFF);
        c.drawText(txt, cx, cy + size * 0.36f, pText);
    }

    private void drawParticle(Canvas c, float[] p, long now, float alphaF) {
        int type = (int) p[7];
        int col = alpha((int) p[5], (int) (255 * Math.max(0f, Math.min(1f, alphaF))));
        pFill.setStyle(Paint.Style.FILL);
        pFill.setColor(col);
        if (type == 4) {
            drawBalloon(c, p[0], p[1], p[4], (int) p[5], p[6], now);
        } else if (type == 2) {
            float tw = 0.75f + 0.35f * (float) Math.sin(now / 190.0 + p[6]);
            c.save(); c.rotate((float) Math.toDegrees(p[8]), p[0], p[1]);
            starPath(c, p[0], p[1], p[4] * tw);
            c.restore();
            pFill.setColor(alpha(0xFFFFFFFF, (int) (160 * alphaF)));
            c.drawCircle(p[0], p[1], p[4] * 0.16f, pFill);
        } else if (type == 3) {
            float pulse = 1f + 0.16f * (float) Math.sin(now / 230.0 + p[6]);
            c.save(); c.rotate((float) Math.toDegrees(Math.sin(now / 500.0 + p[6]) * 0.18), p[0], p[1]);
            heartPath(c, p[0], p[1], p[4] * pulse);
            c.restore();
            pFill.setColor(alpha(0xFFFFFFFF, (int) (150 * alphaF)));
            c.drawCircle(p[0] - p[4] * 0.32f, p[1] - p[4] * 0.34f, p[4] * 0.18f, pFill);
        } else if (type == 5) {
            pLine.setStyle(Paint.Style.STROKE);
            pLine.setColor(col);
            pLine.setStrokeWidth(Math.max(dp(2.2f), p[4] * 0.34f));
            pLine.setStrokeCap(Paint.Cap.ROUND);
            pPath.reset();
            pPath.moveTo(p[0] - p[4], p[1]);
            pPath.cubicTo(p[0] - p[4] * 0.3f, p[1] - p[4] * 0.9f, p[0] + p[4] * 0.3f, p[1] + p[4] * 0.9f, p[0] + p[4], p[1]);
            c.drawPath(pPath, pLine);
        } else if (type == 6) {
            pLine.setStyle(Paint.Style.STROKE);
            pLine.setColor(col);
            pLine.setStrokeWidth(dp(2));
            pLine.setStrokeCap(Paint.Cap.ROUND);
            float r = p[4] * (1f + 0.3f * (float) Math.sin(now / 160.0 + p[6]));
            c.drawLine(p[0] - r, p[1], p[0] + r, p[1], pLine);
            c.drawLine(p[0], p[1] - r, p[0], p[1] + r, pLine);
            c.drawLine(p[0] - r * 0.7f, p[1] - r * 0.7f, p[0] + r * 0.7f, p[1] + r * 0.7f, pLine);
            c.drawLine(p[0] - r * 0.7f, p[1] + r * 0.7f, p[0] + r * 0.7f, p[1] - r * 0.7f, pLine);
        } else if (type == 7) {
            pText.setTypeface(TF_SANS_BOLD);
            pText.setTextSize(p[4] * 2.1f);
            pText.setTextAlign(Paint.Align.CENTER);
            pText.setColor(col);
            c.drawText("♪", p[0], p[1], pText);
        } else if (type == 0) {
            c.save(); c.rotate((float) Math.toDegrees(p[8]), p[0], p[1]);
            float sq = Math.abs((float) Math.sin(now / 210.0 + p[6]));
            c.drawRoundRect(p[0] - p[4], p[1] - p[4] * (0.18f + 0.4f * sq),
                    p[0] + p[4], p[1] + p[4] * (0.18f + 0.4f * sq), dp(2), dp(2), pFill);
            c.restore();
        } else {
            c.drawCircle(p[0], p[1], p[4] * 0.62f, pFill);
        }
    }

    private void drawBursts(Canvas c, long now) {
        if (bursts.isEmpty()) return;
        for (int i = bursts.size() - 1; i >= 0; i--) {
            float[] b = bursts.get(i);
            b[4] += 1f;
            b[2] *= 0.965f;
            b[3] = b[3] * 0.965f + dp(0.10f);
            b[0] += b[2]; b[1] += b[3];
            b[9] += b[10];
            float life = 1f - b[4] / Math.max(1f, b[5]);
            if (life <= 0f) { bursts.remove(i); continue; }
            float[] p = new float[]{b[0], b[1], b[2], b[3], b[6] * (0.55f + 0.45f * life), b[7], b[9], b[8], b[9], b[10]};
            drawParticle(c, p, now, life);
        }
        postInvalidateDelayed(30);
    }

    private void drawCelebration(Canvas c) {
        long now = System.currentTimeMillis();
        drawBursts(c, now);
        if (wordFlash != null && now <= wordFlashEnd)
            drawWordBadge(c, wordFlash, wordFlashColor, wordFlashStart, wordFlashEnd, now);
        else if (wordFlash != null) { wordFlash = null; wordBadgeRect.setEmpty(); }
        if (now > celebrateEnd) { parts.clear(); centreFxRect.setEmpty(); return; }
        float dt = Math.max(0.4f, Math.min(2.2f, (now - lastCelebrateFrame) / 30f));
        lastCelebrateFrame = now;
        for (int i = 0; i < parts.size(); i++) {
            float[] p = parts.get(i);
            int type = (int) p[7];
            p[0] += p[2] * dt;
            p[1] += p[3] * dt;
            p[8] += p[9] * dt;
            if (type == 4 || type == 3) {
                p[0] += (float) Math.sin(now / 430.0 + p[6]) * dp(0.55f) * dt;
                if (p[1] < -dp(150)) { p[1] = getHeight() + dp(90); p[0] = (float) Math.random() * getWidth(); }
            } else if (celebrateKind == 1) {
                if (p[1] < -dp(40)) p[1] = getHeight() + dp(30);
            } else if (celebrateKind != 2) {
                p[3] += dp(0.035f) * dt;
                if (p[1] > getHeight() + dp(30)) { p[1] = -dp(30); p[0] = (float) Math.random() * getWidth(); }
            }
            drawParticle(c, p, now, 1f);
        }
        float cx = getWidth() / 2f, cy = getHeight() * 0.42f;
        float bounce = Math.abs((float) Math.sin(now / 260.0)) * dp(16);
        if (celebrateKind == 0) {
            centreFxRect.set(cx - dp(85), cy - dp(95), cx + dp(85), cy + dp(75));
            c.save();
            c.rotate((float) Math.sin(now / 180.0) * 7f, cx, cy - bounce);
            pText.setTypeface(TF_SANS);
            pText.setTextSize(dp(104));
            pText.setTextAlign(Paint.Align.CENTER);
            pText.setColor(0xFF000000);
            c.drawText("👏", cx, cy + dp(38) - bounce, pText);
            c.restore();
        } else if (celebrateKind == 6) {
            float r = dp(86);
            centreFxRect.set(cx - r, cy - r * 1.15f, cx + r, cy + r * 1.05f);
            drawTrophy(c, cx, cy - bounce * 0.55f, r);
        } else if (celebrateKind == 7) {
            float r = dp(78);
            centreFxRect.set(cx - r, cy - r * 1.4f, cx + r, cy + r);
            drawMedal(c, cx, cy - bounce * 0.35f, r, now);
        } else if (celebrateKind == 12) {
            centreFxRect.set(cx - dp(85), cy - dp(85), cx + dp(85), cy + dp(85));
            pText.setTypeface(TF_SANS_BOLD);
            pText.setTextAlign(Paint.Align.CENTER);
            for (int i = 0; i < 5; i++) {
                float nx = cx + (i - 2) * dp(52);
                float ny = cy + (float) Math.sin(now / 240.0 + i * 1.3) * dp(24);
                pText.setTextSize(dp(54));
                pText.setColor(CHEER_COLS[i % CHEER_COLS.length]);
                c.drawText(i % 2 == 0 ? "♪" : "♫", nx, ny, pText);
            }
        } else {
            centreFxRect.setEmpty();
        }
        if (celebrateKind == 2 && (now % 620) < 42) {
            float bx = getWidth() * (0.12f + (float) Math.random() * 0.76f);
            float by = getHeight() * (0.14f + (float) Math.random() * 0.42f);
            addBurst(bx, by, CHEER_COLS[(int) (Math.random() * CHEER_COLS.length)], 6, 34);
        }
        postInvalidateDelayed(30);
    }

    private void starPath(Canvas c, float cx, float cy, float r) {
        pPath.reset();
        for (int i = 0; i < 10; i++) {
            double ang = -Math.PI / 2 + i * Math.PI / 5;
            float rr = (i % 2 == 0) ? r : r * 0.45f;
            float x = cx + (float) Math.cos(ang) * rr;
            float y = cy + (float) Math.sin(ang) * rr;
            if (i == 0) pPath.moveTo(x, y); else pPath.lineTo(x, y);
        }
        pPath.close();
        c.drawPath(pPath, pFill);
    }

    private void heartPath(Canvas c, float cx, float cy, float r) {
        pPath.reset();
        pPath.moveTo(cx, cy + r);
        pPath.cubicTo(cx - r * 1.6f, cy - r * 0.4f, cx - r * 0.6f, cy - r * 1.5f, cx, cy - r * 0.5f);
        pPath.cubicTo(cx + r * 0.6f, cy - r * 1.5f, cx + r * 1.6f, cy - r * 0.4f, cx, cy + r);
        pPath.close();
        c.drawPath(pPath, pFill);
    }

    void startTimer(int minutes) {
        timerLeft = minutes * 60;
        if (timerH == null) timerH = new android.os.Handler();
        timerH.removeCallbacksAndMessages(null);
        if (minutes <= 0) { invalidate(); return; }
        timerH.postDelayed(new Runnable() {
            public void run() {
                try {
                    if (timerLeft > 0) {
                        timerLeft--;
                        invalidate();
                        if (timerLeft == 0 && cmd != null) cmd.onTimerEnd();
                    }
                } catch (Throwable t) { }
                if (timerLeft > 0 && timerH != null) timerH.postDelayed(this, 1000);
            }
        }, 1000);
        invalidate();
    }

    // ---------- الحفظ والفتح ----------
    static File dir(Context c) {
        File f = new File(c.getFilesDir(), "lessons");
        if (!f.exists()) f.mkdirs();
        return f;
    }

    // لقطة عميقة من بيانات الدرس: بتتاخد على الـUI مرة واحدة، وبناء الـJSON منها بيحصل في الخلفية (#H2)
    static class Snapshot {
        String name;
        String plan;
        float ar;
        int rev;
        ArrayList<Page> pages;
    }

    Snapshot snapshot() {
        migrateLegacyTexts();
        Snapshot s = new Snapshot();
        s.name = lessonName;
        s.plan = planText;
        s.ar = pageAspect;
        s.rev = getContentRev();
        s.pages = new ArrayList<Page>();
        for (int i = 0; i < pages.size(); i++) s.pages.add(copyPage(pages.get(i)));
        return s;
    }

    private static Page copyPage(Page src) {
        Page np = new Page();
        np.bgPath = src.bgPath;
        np.paper = src.paper;
        np.bgColor = src.bgColor;
        for (int i = 0; i < src.strokes.size(); i++) {
            Stroke so = src.strokes.get(i);
            Stroke sn = new Stroke(so.color, so.width, so.tool);
            sn.shapeKind = so.shapeKind; sn.style = so.style; sn.pts = so.pts.copy();
            np.strokes.add(sn);
        }
        for (int i = 0; i < src.texts.size(); i++) {
            TextItem to = src.texts.get(i); TextItem tn = new TextItem();
            tn.nx = to.nx; tn.ny = to.ny; tn.text = to.text; tn.color = to.color; tn.size = to.size; tn.w = to.w; tn.legacyAnchor = to.legacyAnchor; tn.sticker = to.sticker;
            np.texts.add(tn);   // كاشات التخطيط (lay/cw) ما بتتنسخش — بتتبني عند الحاجة
        }
        for (int i = 0; i < src.cards.size(); i++) {
            CardItem co = src.cards.get(i); CardItem cn = new CardItem();
            cn.nx = co.nx; cn.ny = co.ny; cn.url = co.url; cn.kind = co.kind; cn.scale = co.scale; cn.label = co.label;
            np.cards.add(cn);
        }
        for (int i = 0; i < src.notes.size(); i++) {
            NoteItem no = src.notes.get(i); NoteItem nn = new NoteItem();
            nn.nx = no.nx; nn.ny = no.ny; nn.path = no.path; nn.scale = no.scale;
            np.notes.add(nn);
        }
        for (int i = 0; i < src.stamps.size(); i++) {
            StampItem so2 = src.stamps.get(i); StampItem sn2 = new StampItem();
            sn2.nx = so2.nx; sn2.ny = so2.ny; sn2.kind = so2.kind; sn2.scale = so2.scale;
            np.stamps.add(sn2);
        }
        for (int i = 0; i < src.images.size(); i++) {
            ImageItem io = src.images.get(i); ImageItem in2 = new ImageItem();
            in2.nx = io.nx; in2.ny = io.ny; in2.path = io.path; in2.scale = io.scale;
            np.images.add(in2);
        }
        for (int i = 0; i < src.labs.size(); i++) {
            LabItem lo = src.labs.get(i); LabItem ln = new LabItem();
            ln.nx = lo.nx; ln.ny = lo.ny; ln.bw = lo.bw; ln.bh = lo.bh; ln.scale = lo.scale;
            ln.kind = lo.kind; ln.title = lo.title; ln.body = lo.body;
            ln.front = lo.front; ln.back = lo.back; ln.flipped = lo.flipped;
            ln.accent = lo.accent; ln.draw = lo.draw; ln.params = lo.params;
            ln.pinned = lo.pinned; ln.style = lo.style;
            np.labs.add(ln);
        }
        return np;
    }

    String toJson() { return toJsonFrom(lessonName, planText, pageAspect, pages); }

    String toJson(Snapshot s) { return (s == null) ? null : toJsonFrom(s.name, s.plan, s.ar, s.pages); }

    private static String toJsonFrom(String name, String plan, float ar, ArrayList<Page> pages) {
        try {
            JSONObject root = new JSONObject();
            root.put("v", 1);
            // tv=2: مراسي النصوص بمعنى 4.1 (الحبر داخل إطار التحديد).
            // لو لسه فيه نص قديم ما اترحّلش (الصفحة ما اتقاستش) نكتب tv=1
            // عشان يترحّل عند الفتح الجاي بدل ما يقفز.
            boolean anyLegacy = false;
            for (int i = 0; i < pages.size() && !anyLegacy; i++)
                for (int k = 0; k < pages.get(i).texts.size(); k++)
                    if (pages.get(i).texts.get(k).legacyAnchor) { anyLegacy = true; break; }
            root.put("tv", anyLegacy ? 1 : 2);
            root.put("name", name);
            root.put("plan", plan);
            root.put("ar", (double) ar);
            JSONArray ps = new JSONArray();
            for (int i = 0; i < pages.size(); i++) {
                Page p = pages.get(i);
                JSONArray ss = new JSONArray();
                for (int k = 0; k < p.strokes.size(); k++) {
                    Stroke s = p.strokes.get(k);
                    JSONObject o = new JSONObject();
                    o.put("c", s.color);
                    o.put("w", (double) s.width);
                    o.put("t", s.tool);
                    o.put("k", s.shapeKind);
                    o.put("y", s.style);
                    JSONArray a = new JSONArray();
                    for (int j = 0; j < s.pts.size(); j++) a.put(Math.round(s.pts.get(j) * 100000.0) / 100000.0);
                    o.put("p", a);
                    ss.put(o);
                }
                JSONArray ts = new JSONArray();
                for (int k = 0; k < p.texts.size(); k++) {
                    TextItem t = p.texts.get(k);
                    JSONObject o = new JSONObject();
                    o.put("x", (double) t.nx);
                    o.put("y", (double) t.ny);
                    o.put("t", t.text);
                    o.put("c", t.color);
                    o.put("w", (double) t.w);
                    o.put("z", (double) t.size);
                    if (t.sticker) o.put("k", 1);
                    ts.put(o);
                }
                JSONArray cs = new JSONArray();
                for (int k = 0; k < p.cards.size(); k++) {
                    CardItem ci = p.cards.get(k);
                    JSONObject o = new JSONObject();
                    o.put("x", (double) ci.nx);
                    o.put("y", (double) ci.ny);
                    o.put("u", ci.url);
                    o.put("k", ci.kind);
                    o.put("z", (double) ci.scale);
                    if (ci.label != null && ci.label.length() > 0) o.put("lb", ci.label);
                    cs.put(o);
                }
                JSONArray ns = new JSONArray();
                for (int k = 0; k < p.notes.size(); k++) {
                    NoteItem ni = p.notes.get(k);
                    JSONObject o = new JSONObject();
                    o.put("x", (double) ni.nx);
                    o.put("y", (double) ni.ny);
                    o.put("p", ni.path);
                    o.put("z", (double) ni.scale);
                    ns.put(o);
                }
                JSONArray ims = new JSONArray();
                for (int k = 0; k < p.images.size(); k++) {
                    ImageItem ii = p.images.get(k);
                    JSONObject o = new JSONObject();
                    o.put("x", (double) ii.nx);
                    o.put("y", (double) ii.ny);
                    o.put("p", ii.path);
                    o.put("z", (double) ii.scale);
                    ims.put(o);
                }
                JSONArray sts = new JSONArray();
                for (int k = 0; k < p.stamps.size(); k++) {
                    StampItem si = p.stamps.get(k);
                    JSONObject o = new JSONObject();
                    o.put("x", (double) si.nx);
                    o.put("y", (double) si.ny);
                    o.put("k", si.kind);
                    o.put("z", (double) si.scale);
                    sts.put(o);
                }
                JSONArray lbs = new JSONArray();
                for (int k = 0; k < p.labs.size(); k++) {
                    LabItem li = p.labs.get(k);
                    JSONObject o = new JSONObject();
                    o.put("x", (double) li.nx); o.put("y", (double) li.ny);
                    o.put("bw", (double) li.bw); o.put("bh", (double) li.bh);
                    o.put("z", (double) li.scale);
                    o.put("kd", li.kind); o.put("ti", li.title); o.put("bo", li.body);
                    o.put("fr", li.front); o.put("bk", li.back);
                    o.put("fl", li.flipped ? 1 : 0);
                    o.put("ac", li.accent); o.put("dr", li.draw); o.put("pm", li.params);
                    o.put("pn", li.pinned ? 1 : 0); o.put("sy", li.style);
                    lbs.put(o);
                }
                JSONObject po = new JSONObject();
                po.put("st", sts);
                po.put("bg", p.bgPath == null ? "" : p.bgPath);
                if (p.bgColor != 0) po.put("bgc", p.bgColor);
                po.put("pp", p.paper);
                po.put("lb2", lbs);
                po.put("s", ss);
                po.put("t", ts);
                po.put("c", cs);
                po.put("n", ns);
                po.put("im", ims);
                ps.put(po);
            }
            root.put("pages", ps);
            return root.toString();
        } catch (Exception e) {
            return null;
        }
    }

    boolean fromJson(String json) {
        try {
            JSONObject root = new JSONObject(json);
            if (root.has("v") && root.optInt("v", 1) != 1) return false;   // #13: إصدار صيغة مش معروف — نرفض من غير ما نلمس الدرس الحالي
            boolean legacyTexts = root.optInt("tv", 1) < 2;
            String newName = Limits.clampText(root.optString("name", "درس"), Limits.MAX_NAME_LEN);
            String newPlan = Limits.clampText(root.optString("plan", ""), Limits.MAX_PLAN_LEN);
            float arNew = (float) root.optDouble("ar", 0);
            JSONArray ps = root.getJSONArray("pages");
            if (ps.length() > Limits.MAX_PAGES) return false;
            long totalPoints = 0;
            ArrayList<Page> np = new ArrayList<Page>();
            for (int i = 0; i < ps.length(); i++) {
                Page p = new Page();
                int pp = Limits.clampInt(ps.getJSONObject(i).optInt("pp", 0), 0, 3);
                String bg = ps.getJSONObject(i).optString("bg", "");
                if (bg.length() > 0 && bg.length() <= 1024) p.bgPath = bg;
                p.bgColor = ps.getJSONObject(i).optInt("bgc", 0);
                p.paper = pp;
                JSONArray ss = ps.getJSONObject(i).optJSONArray("s");
                if (ss != null) {
                    int ns2 = Math.min(ss.length(), Limits.MAX_STROKES_PER_PAGE);
                    for (int k = 0; k < ns2; k++) {
                        JSONObject o = ss.getJSONObject(k);
                        Stroke s = new Stroke(o.optInt("c"),
                                Limits.clampFloat((float) o.optDouble("w", 4.5), 0.5f, 60f, 4.5f),
                                Limits.clampInt(o.optInt("t"), 0, 3));
                        s.shapeKind = Limits.clampInt(o.optInt("k", 0), 0, 33);
                        s.style = Limits.clampInt(o.optInt("y", 0), 0, 9);
                        JSONArray a = o.optJSONArray("p");
                        if (a != null) {
                            int na = Math.min(a.length(), Limits.MAX_POINTS_PER_STROKE);
                            totalPoints += na;
                            if (totalPoints > Limits.MAX_TOTAL_POINTS) return false;
                            for (int j = 0; j < na; j++)
                                s.pts.add(Limits.clampFloat((float) a.optDouble(j, 0), -2f, 3f, 0f));
                        }
                        if (s.pts.size() >= 2) p.strokes.add(s);
                    }
                }
                JSONArray ts = ps.getJSONObject(i).optJSONArray("t");
                if (ts != null) {
                    for (int k = 0; k < Math.min(ts.length(), Limits.MAX_ITEMS_PER_PAGE); k++) {
                        JSONObject o = ts.getJSONObject(k);
                        TextItem t = new TextItem();
                        t.nx = Limits.clampFloat((float) o.optDouble("x", 0.1), -1f, 2f, 0.1f);
                        t.ny = Limits.clampFloat((float) o.optDouble("y", 0.1), -1f, 2f, 0.1f);
                        t.text = Limits.clampText(o.optString("t", ""), Limits.MAX_TEXT_LEN);
                        t.color = o.optInt("c", 0xFF1B2430);
                        t.size = Limits.clampFloat((float) o.optDouble("z", 18), 8f, 160f, 18f);
                        t.w = Limits.clampFloat((float) o.optDouble("w", 0.90), 0.08f, 6f, 0.90f);
                        t.sticker = o.optInt("k", 0) == 1 || Limits.isStickerText(t.text);
                        t.legacyAnchor = legacyTexts;
                        if (t.text.length() > 0) p.texts.add(t);
                    }
                }
                JSONArray cs = ps.getJSONObject(i).optJSONArray("c");
                if (cs != null) {
                    for (int k = 0; k < Math.min(cs.length(), Limits.MAX_ITEMS_PER_PAGE); k++) {
                        JSONObject o = cs.getJSONObject(k);
                        CardItem ci = new CardItem();
                        ci.scale = 1f;
                        ci.nx = Limits.clampFloat((float) o.optDouble("x", 0.1), -1f, 2f, 0.1f);
                        ci.ny = Limits.clampFloat((float) o.optDouble("y", 0.1), -1f, 2f, 0.1f);
                        ci.url = Limits.clampText(o.optString("u", ""), Limits.MAX_URL_LEN);
                        ci.kind = Limits.clampInt(o.optInt("k", 0), 0, 1);
                        ci.label = Limits.clampText(o.optString("lb", ""), 80);
                        if (ci.label.length() == 0) ci.label = null;
                        ci.scale = Limits.clampFloat((float) o.optDouble("z", 1.0), 0.2f, 5f, 1f);
                        String lowU = ci.url.toLowerCase(java.util.Locale.US);
                        if (ci.url.length() > 0 && (lowU.startsWith("http://") || lowU.startsWith("https://"))) p.cards.add(ci);
                    }
                }
                JSONArray sts = ps.getJSONObject(i).optJSONArray("st");
                if (sts != null) {
                    for (int k = 0; k < Math.min(sts.length(), Limits.MAX_ITEMS_PER_PAGE); k++) {
                        JSONObject o = sts.getJSONObject(k);
                        StampItem si = new StampItem();
                        si.nx = Limits.clampFloat((float) o.optDouble("x", 0.5), -1f, 2f, 0.5f);
                        si.ny = Limits.clampFloat((float) o.optDouble("y", 0.3), -1f, 2f, 0.3f);
                        si.kind = Limits.clampInt(o.optInt("k", 0), 0, STAMP_NAMES.length - 1);
                        si.scale = Limits.clampFloat((float) o.optDouble("z", 1.0), 0.2f, 5f, 1f);
                        p.stamps.add(si);
                    }
                }
                JSONArray ims2 = ps.getJSONObject(i).optJSONArray("im");
                if (ims2 != null) {
                    for (int k = 0; k < Math.min(ims2.length(), Limits.MAX_ITEMS_PER_PAGE); k++) {
                        JSONObject o = ims2.getJSONObject(k);
                        ImageItem ii = new ImageItem();
                        ii.nx = Limits.clampFloat((float) o.optDouble("x", 0.5), -1f, 2f, 0.5f);
                        ii.ny = Limits.clampFloat((float) o.optDouble("y", 0.3), -1f, 2f, 0.3f);
                        ii.path = o.optString("p", "");
                        ii.scale = Limits.clampFloat((float) o.optDouble("z", 1.0), 0.1f, 5f, 1f);
                        if (ii.path.length() > 0 && ii.path.length() <= 1024) p.images.add(ii);
                    }
                }
                JSONArray ns = ps.getJSONObject(i).optJSONArray("n");
                if (ns != null) {
                    for (int k = 0; k < Math.min(ns.length(), Limits.MAX_ITEMS_PER_PAGE); k++) {
                        JSONObject o = ns.getJSONObject(k);
                        NoteItem ni = new NoteItem();
                        ni.nx = Limits.clampFloat((float) o.optDouble("x", 0.1), -1f, 2f, 0.1f);
                        ni.ny = Limits.clampFloat((float) o.optDouble("y", 0.1), -1f, 2f, 0.1f);
                        ni.path = o.optString("p", "");
                        ni.scale = Limits.clampFloat((float) o.optDouble("z", 1.0), 0.2f, 5f, 1f);
                        if (ni.path.length() > 0 && ni.path.length() <= 1024) p.notes.add(ni);
                    }
                }
                JSONArray lbs = ps.getJSONObject(i).optJSONArray("lb2");
                if (lbs != null) {
                    for (int k = 0; k < Math.min(lbs.length(), Limits.MAX_ITEMS_PER_PAGE); k++) {
                        JSONObject o = lbs.getJSONObject(k);
                        LabItem li = new LabItem();
                        li.nx = Limits.clampFloat((float) o.optDouble("x", 0.5), -1f, 2f, 0.5f);
                        li.ny = Limits.clampFloat((float) o.optDouble("y", 0.4), -1f, 2f, 0.4f);
                        li.bw = Limits.clampFloat((float) o.optDouble("bw", 340), 60f, 2000f, 340f);
                        li.bh = Limits.clampFloat((float) o.optDouble("bh", 240), 50f, 2000f, 240f);
                        li.scale = Limits.clampFloat((float) o.optDouble("z", 1.0), 0.15f, 5f, 1f);
                        li.kind = Limits.clampText(o.optString("kd", "lab"), 24);
                        li.title = Limits.clampText(o.optString("ti", ""), 300);
                        li.body = Limits.clampText(o.optString("bo", ""), Limits.MAX_TEXT_LEN);
                        li.front = Limits.clampText(o.optString("fr", ""), 2000);
                        li.back = Limits.clampText(o.optString("bk", ""), 2000);
                        li.flipped = o.optInt("fl", 0) == 1;
                        li.accent = o.optInt("ac", 0xFF0E7C86);
                        li.draw = Limits.clampInt(o.optInt("dr", 0), 0, 30);
                        li.params = Limits.clampText(o.optString("pm", ""), 200);
                        li.pinned = o.optInt("pn", 0) == 1;
                        li.style = Limits.clampInt(o.optInt("sy", 0), 0, 10);
                        p.labs.add(li);
                    }
                }
                np.add(p);
            }
            if (np.isEmpty()) np.add(new Page());
            lessonName = newName;   // الاسم والخطة بيتعينوا بس بعد ما كل الصفحات اتبنت بنجاح (#13)
            planText = newPlan;
            pages.clear();
            pages.addAll(np);
            pageIndex = 0;
            pageAspect = (arNew > 0.3f && arNew < 3.5f) ? arNew : 0f;
            selType = 0; selIndex = -1;
            zoom = 1f; panX = 0f; panY = 0f;
            gestureOps = null;
            hasLegacyTexts = legacyTexts;
            if (getWidth() > 0 && getHeight() > 0) layoutRects(getWidth(), getHeight());
            migrateLegacyTexts();
            bumpContent();
            updateView();
            invalidate();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    // اسم ملف آمن: من غير / \ .. ولا رموز تحكم
    static String safeFileName(String n) {
        if (n == null) n = "";
        n = n.replace("..", "-");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n.length(); i++) {
            char ch = n.charAt(i);
            if (ch < 32 || "/\\:*?\"<>|".indexOf(ch) >= 0) sb.append('-'); else sb.append(ch);
        }
        String r = sb.toString().trim();
        while (r.startsWith(".")) r = r.substring(1);
        if (r.length() > 80) r = r.substring(0, 80);
        if (r.length() == 0) r = "درس";
        return r;
    }

    // اسم ملف الدرس الكامل (بامتداد .lawh) من اسم يكتبه المستخدم
    static String lessonFileName(String n) {
        if (n == null) n = "";
        if (n.endsWith(".lawh")) n = n.substring(0, n.length() - 5);
        return safeFileName(n) + ".lawh";
    }

    // متزامن للتوافق فقط — مفيش مستدعٍ إنتاجي بعد 3.6 (الاستيراد بقى بيستخدم saveToAsync)؛ ولسه بيبني من لقطة
    boolean saveTo(String name) {
        try {
            String j = toJson(snapshot());
            if (j == null) return false;
            String fn = lessonFileName(name);
            File f = new File(dir(getContext()), fn);
            File tmp = new File(dir(getContext()), fn + ".tmp");
            FileOutputStream out = new FileOutputStream(tmp);
            try {
                out.write(j.getBytes("UTF-8"));
                out.flush();
                try { out.getFD().sync(); } catch (Exception e) { }
            } finally {
                out.close();
            }
            if (!tmp.renameTo(f)) {
                f.delete();
                if (!tmp.renameTo(f)) return false;
            }
            lessonName = fn.substring(0, fn.length() - 5);
            invalidate();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    interface SaveDone { void done(boolean ok, String fileName, String json, int rev); }

    // حارس حفظ واحد: عملية حفظ خلفية واحدة في كل وقت؛ أي طلب جديد أثناءها بيتحفظ كأحدث طلب ينتظر دوره (last-wins) — مفيش كاتبين على نفس الملف المؤقت أبدًا (#N2)
    private boolean saveBusy = false;
    private String pendingSaveName = null;
    private Snapshot pendingSaveSnap = null;
    private SaveDone pendingSaveCb = null;

    // الحفظ: اللقطة العميقة بتتاخد على الـUI فورًا، وبناء الـJSON والكتابة على القرص في thread تاني
    void saveToAsync(final String name, final SaveDone cb) {
        Snapshot snap = snapshot();
        if (saveBusy) {
            pendingSaveName = name;
            pendingSaveSnap = snap;
            pendingSaveCb = cb;
            return;
        }
        saveBusy = true;
        runSave(name, snap, cb);
    }

    private void runSave(final String name, final Snapshot snap, final SaveDone cb) {
        final String fn = lessonFileName(name);
        final File dirF = dir(getContext());
        new Thread(new Runnable() {
            public void run() {
                boolean ok = false;
                String j = null;
                try {
                    j = toJson(snap);
                    if (j != null) {
                        File f = new File(dirF, fn);
                        File tmp = new File(dirF, fn + "." + System.currentTimeMillis() + ".tmp");
                        FileOutputStream out = new FileOutputStream(tmp);
                        try {
                            out.write(j.getBytes("UTF-8"));
                            out.flush();
                            try { out.getFD().sync(); } catch (Exception e) { }
                        } finally {
                            out.close();
                        }
                        if (!tmp.renameTo(f)) { f.delete(); ok = tmp.renameTo(f); } else ok = true;
                        if (!ok) { try { tmp.delete(); } catch (Exception e) { } }
                    }
                } catch (Exception e) { ok = false; }
                final boolean okf = ok;
                final String jf = j;
                post(new Runnable() {
                    public void run() {
                        if (okf) { lessonName = fn.substring(0, fn.length() - 5); invalidate(); }
                        try { if (cb != null) cb.done(okf, fn, jf, snap.rev); } catch (Throwable th) { }
                        String pn = pendingSaveName;
                        Snapshot ps = pendingSaveSnap;
                        SaveDone pc = pendingSaveCb;
                        pendingSaveName = null; pendingSaveSnap = null; pendingSaveCb = null;
                        if (pn != null) runSave(pn, ps, pc);
                        else saveBusy = false;
                    }
                });
            }
        }).start();
    }

    boolean openFrom(String name) {
        try {
            File f = new File(dir(getContext()), new File(name).getName());
            if (!f.isFile() || f.length() > Limits.MAX_LESSON_JSON) return false;
            InputStream in = new java.io.FileInputStream(f);
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            in.close();
            return fromJson(new String(bo.toByteArray(), "UTF-8"));
        } catch (Exception e) {
            return false;
        }
    }

    static String[] listLessons(Context c) {
        File[] fs = dir(c).listFiles();
        if (fs == null) return new String[0];
        ArrayList<String> ls = new ArrayList<String>();
        for (int i = 0; i < fs.length; i++) {
            String nm = fs[i].getName();
            if (nm.endsWith(".lawh") && fs[i].isFile()) ls.add(nm);
        }
        String[] names = ls.toArray(new String[0]);
        Arrays.sort(names);
        return names;
    }

    // ---------- تصدير صورة ----------
    interface OutWriter { void write(java.io.OutputStream os) throws Exception; }

    // بيكتب ملف في المعرض/التنزيلات (أندرويد 10+) أو في مجلد التطبيق الخارجي (الأقدم)
    // kind: "img" صور، "vid" فيديو، "doc" مستندات
    static String saveOut(Context ctx, String name, String mime, String kind, OutWriter w) throws Exception {
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
            cv.put(MediaStore.MediaColumns.MIME_TYPE, mime);
            Uri base;
            String rel;
            if (kind.equals("img")) { base = MediaStore.Images.Media.EXTERNAL_CONTENT_URI; rel = Environment.DIRECTORY_PICTURES + "/Lawh"; }
            else if (kind.equals("vid")) { base = MediaStore.Video.Media.EXTERNAL_CONTENT_URI; rel = Environment.DIRECTORY_MOVIES + "/Lawh"; }
            else { base = MediaStore.Downloads.EXTERNAL_CONTENT_URI; rel = Environment.DIRECTORY_DOWNLOADS + "/Lawh"; }
            cv.put(MediaStore.MediaColumns.RELATIVE_PATH, rel);
            cv.put(MediaStore.MediaColumns.IS_PENDING, 1);
            android.content.ContentResolver cr = ctx.getContentResolver();
            Uri uri = cr.insert(base, cv);
            if (uri == null) throw new java.io.IOException("insert failed");
            try {
                java.io.OutputStream os = cr.openOutputStream(uri);
                if (os == null) throw new java.io.IOException("no stream");
                try { w.write(os); } finally { os.close(); }
                ContentValues done = new ContentValues();
                done.put(MediaStore.MediaColumns.IS_PENDING, 0);
                cr.update(uri, done, null, null);
            } catch (Exception e) {
                try { cr.delete(uri, null, null); } catch (Exception e2) { }
                throw e;
            }
            return rel + "/" + name;
        }
        String dirType = kind.equals("img") ? Environment.DIRECTORY_PICTURES
                : (kind.equals("vid") ? Environment.DIRECTORY_MOVIES : Environment.DIRECTORY_DOCUMENTS);
        File dir = ctx.getExternalFilesDir(dirType);
        if (dir == null) dir = ctx.getFilesDir();
        dir.mkdirs();
        File f = new File(dir, name);
        FileOutputStream os = new FileOutputStream(f);
        try { w.write(os); } finally { os.close(); }
        return f.getAbsolutePath();
    }

    // رسم صفحة كاملة (خلفية + صور + خطوط + نصوص + كروت + أختام) في صورة
    Bitmap renderPage(int idx, int outW) {
        if (pageRect.width() <= 1f || pageRect.height() <= 1f) return null;
        int totalPages = (exportPages != null) ? exportPages.size() : pages.size();
        if (idx < 0 || idx >= totalPages) return null;
        int oldIdx = pageIndex;
        float oz = zoom, opx = panX, opy = panY;
        Stroke ol = live;
        boolean oe = exporting;
        try {
            exporting = true;
            pageIndex = idx;
            zoom = 1f; panX = 0f; panY = 0f;
            live = null;
            if (exportPages != null) exportPage = exportPages.get(idx);   // الرسم من لقطة التصدير مش من الصفحات الحية (#N3)
            updateView();
            // حدود التصدير تشمل أي محتوى موسّع/منقول خارج مستطيل الصفحة
            // الضيق (آية موسّعة بالعرض أو ملصق منقول) بدل قصّه من الصورة/PDF
            float[] eb = new float[]{pageRect.left, pageRect.top, pageRect.right, pageRect.bottom};
            Page ep = cur();
            for (int i = 0; i < ep.texts.size(); i++) {
                RectF r = textRect(ep.texts.get(i));
                if (r != null) eb = Limits.unionBox(eb, new float[]{r.left, r.top, r.right, r.bottom});
            }
            for (int i = 0; i < ep.stamps.size(); i++) {
                RectF r = stampRect(ep.stamps.get(i));
                eb = Limits.unionBox(eb, new float[]{r.left, r.top, r.right, r.bottom});
            }
            for (int i = 0; i < ep.images.size(); i++) {
                RectF r = imageRect(ep.images.get(i));
                eb = Limits.unionBox(eb, new float[]{r.left, r.top, r.right, r.bottom});
            }
            for (int i = 0; i < ep.cards.size(); i++) {
                RectF r = cardRect(ep.cards.get(i));
                eb = Limits.unionBox(eb, new float[]{r.left, r.top, r.right, r.bottom});
            }
            for (int i = 0; i < ep.notes.size(); i++) {
                RectF r = noteRect(ep.notes.get(i));
                eb = Limits.unionBox(eb, new float[]{r.left, r.top, r.right, r.bottom});
            }
            for (int i = 0; i < ep.labs.size(); i++) {
                RectF r = labRect(ep.labs.get(i));
                eb = Limits.unionBox(eb, new float[]{r.left, r.top, r.right, r.bottom});
            }
            RectF outRect = new RectF(eb[0], eb[1], eb[2], eb[3]);
            float sc = outW / Math.max(1f, outRect.width());
            int outH = Math.max(1, Math.round(outRect.height() * sc));
            Bitmap b = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(b);
            c.drawColor(cur().bgColor != 0 ? cur().bgColor : Color.WHITE);
            c.scale(sc, sc);
            c.translate(-outRect.left, -outRect.top);
            c.clipRect(outRect);
            drawPaperAndContent(c);
            return b;
        } finally {
            exporting = oe;
            pageIndex = oldIdx;
            zoom = oz; panX = opx; panY = opy;
            live = ol;
            exportPage = null;
            updateView();
        }
    }

    interface ExportDone { void done(String msg); }
    private boolean exportBusy = false;
    private ArrayList<Page> exportPages = null;   // لقطة صفحات التصدير: الرسم منها بس، من غير لمس الصفحات الحية
    private Page exportPage = null;

    // الرسم لازم على الـUI (بيستخدم حالة العرض)، أما الضغط والكتابة فعلى thread تاني
    void exportPng(final ExportDone cb) {
        if (exportBusy) { cb.done("فيه تصدير شغال دلوقتي"); return; }
        exportBusy = true;
        // الرسم نفسه لازم على الـUI (بيعدّل حالة العرض) لكنه بيترسم من لقطة الصفحات مش الحية،
        // والتعديلات أثناء التصدير ما بتغيّرش المحتوى الجاري تصديره (#N3) — والضغط والكتابة في الخلفية
        final int idxPage = pageIndex;
        exportPages = snapshot().pages;
        final Bitmap b;
        try {
            b = renderPage(idxPage, 1920);
        } catch (Throwable e) {
            exportPages = null;
            exportBusy = false;
            cb.done("مش عارف أصدّر الصورة: " + e.getMessage());
            return;
        }
        exportPages = null;
        if (b == null) { exportBusy = false; cb.done("مش عارف أصدّر الصورة"); return; }
        final String name = safeFileName(lessonName) + "-" + (idxPage + 1) + "-" + System.currentTimeMillis() + ".png";
        final Context ctx = getContext();
        new Thread(new Runnable() {
            public void run() {
                String r;
                try {
                    String where = saveOut(ctx, name, "image/png", "img", new OutWriter() {
                        public void write(java.io.OutputStream os) throws Exception { b.compress(Bitmap.CompressFormat.PNG, 100, os); }
                    });
                    r = "الصورة اتحفظت: " + where;
                } catch (Throwable e) {
                    r = "مش عارف أصدّر الصورة: " + e.getMessage();
                }
                try { b.recycle(); } catch (Throwable e) { }
                final String msg = r;
                post(new Runnable() { public void run() { exportBusy = false; cb.done(msg); } });
            }
        }).start();
    }

    // كل صفحات الدرس في ملف PDF واحد: صفحة صفحة على الـUI (من غير تجميد) والكتابة في thread
    void exportPdf(final ExportDone cb) {
        if (exportBusy) { cb.done("فيه تصدير شغال دلوقتي"); return; }
        exportBusy = true;
        final android.graphics.pdf.PdfDocument doc = new android.graphics.pdf.PdfDocument();
        // الرسم صفحة صفحة على الـUI من لقطة الصفحات (الرسم مش آمن برّه خيط العرض — موثّق)، والكتابة في thread؛
        // وعدد الصفحات المُصدرة فعلًا بيتقاس وبيتبلغ بيه مش بيُفترض (#N3)
        exportPages = snapshot().pages;
        final int total = exportPages.size();
        final int[] idx = {0};
        final int[] counted = {0};
        final Context ctx = getContext();
        final String name = safeFileName(lessonName) + "-" + System.currentTimeMillis() + ".pdf";
        post(new Runnable() {
            public void run() {
                try {
                    if (idx[0] < total) {
                        int i = idx[0]++;
                        Bitmap b = renderPage(i, 1400);
                        if (b != null) {
                            android.graphics.pdf.PdfDocument.PageInfo info =
                                    new android.graphics.pdf.PdfDocument.PageInfo.Builder(b.getWidth(), b.getHeight(), i + 1).create();
                            android.graphics.pdf.PdfDocument.Page pg = doc.startPage(info);
                            pg.getCanvas().drawBitmap(b, 0, 0, null);
                            doc.finishPage(pg);
                            b.recycle();
                            counted[0]++;
                        }
                        post(this);
                        return;
                    }
                } catch (Throwable e) {
                    try { doc.close(); } catch (Throwable e2) { }
                    exportPages = null;
                    exportBusy = false;
                    cb.done("مش عارف أصدّر PDF: " + e.getMessage());
                    return;
                }
                exportPages = null;
                final int doneCount = counted[0];
                new Thread(new Runnable() {
                    public void run() {
                        String r;
                        try {
                            String where = saveOut(ctx, name, "application/pdf", "doc", new OutWriter() {
                                public void write(java.io.OutputStream os) throws Exception { doc.writeTo(os); }
                            });
                            r = "اتصدّر PDF (" + doneCount + " صفحة): " + where;
                        } catch (Throwable e) {
                            r = "مش عارف أصدّر PDF: " + e.getMessage();
                        } finally {
                            try { doc.close(); } catch (Throwable e) { }
                        }
                        final String msg = r;
                        post(new Runnable() { public void run() { exportBusy = false; cb.done(msg); } });
                    }
                }).start();
            }
        });
    }

    // ---------- المقاسات ----------
    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        zoom = 1f; panX = 0f; panY = 0f;
        layoutRects(w, h);
        updateView();
        migrateLegacyTexts();
    }

    // ترحيل نصوص محفوظة قبل 4.1 مرة واحدة: الحبر القديم كان مزاحًا يسارًا
    // بعرضه كاملًا (Align.RIGHT داخل StaticLayout)، فنزيح المرساة يسارًا
    // بنفس المقدار ليبقى الحبر مكانه ويحيط به الإطار بعد إصلاح الرسم.
    private void migrateLegacyTexts() {
        if (!hasLegacyTexts || pageRect.width() <= 1f) return;
        for (int i = 0; i < pages.size(); i++) {
            Page p = pages.get(i);
            for (int k = 0; k < p.texts.size(); k++) {
                TextItem t = p.texts.get(k);
                if (!t.legacyAnchor) continue;
                int maxW = textWidthPx(t);
                buildLayout(t, maxW);
                float gw = (t.layAdvanceW > 0f) ? t.layAdvanceW : ((t.layBounds == null) ? 0f : Math.max(0f, t.layBounds.width()));
                t.nx = Limits.legacyTextAnchorNx(t.nx, gw, pageRect.width());
                t.legacyAnchor = false;
            }
        }
        hasLegacyTexts = false;
    }

    private void layoutRects(int w, int h) {
        float m = udp(12);
        // الشريط العلوي (شمال): تراجع / إعادة / حفظ
        float s = udp(30);
        topRects[0].set(m, (stripH - s) / 2, m + s, (stripH - s) / 2 + s);
        topRects[1].set(m + s + udp(2), (stripH - s) / 2, m + s * 2 + udp(2), (stripH - s) / 2 + s);
        topRects[2].set(m + s * 2 + udp(4), (stripH - s) / 2, m + s * 3 + udp(4), (stripH - s) / 2 + s);
        topRects[3].set(m + s * 3 + udp(6), (stripH - s) / 2, m + s * 4 + udp(6), (stripH - s) / 2 + s);

        badgeSize = udp(26);
        titleRight = w - m - badgeSize - udp(8);
        titleLeft = topRects[2].right + udp(8) + udp(46) + udp(6);

        // الصفحة: ٨٨٪ من العرض بهامش رمادي زي الموك-أب
        float pageInset = w * 0.06f;
        if (pageInset < udp(18)) pageInset = udp(18);
        uiRect.set(pageInset, stripH + udp(10), w - pageInset, h - dockH - udp(10));
        float aw = uiRect.width(), ah = uiRect.height();
        if (pageAspect <= 0f && aw > 0f && ah > 0f) pageAspect = Math.max(0.5f, Math.min(2.2f, aw / ah));
        if (pageAspect > 0f && aw > 0f && ah > 0f) {
            float fw = aw, fh = aw / pageAspect;
            if (fh > ah) { fh = ah; fw = ah * pageAspect; }
            float pcx0 = uiRect.centerX(), pcy0 = uiRect.centerY();
            pageRect.set(pcx0 - fw / 2f, pcy0 - fh / 2f, pcx0 + fw / 2f, pcy0 + fh / 2f);
        } else {
            pageRect.set(uiRect);
        }

        // البالِت الرأسي على الشمال (عايم فوق هامش الصفحة)
        // عند 200% في الأفقي البالِت والعمود ينكمشوا على قد الارتفاع بدل الخروج عن الشاشة
        float palFit = Math.min(1f, Math.max(0.35f, (uiRect.height() - dp(16)) / Math.max(1f, udp(298))));
        float palU = d * uiScale * palFit;
        float palW = 44 * palU;
        float palH = 298 * palU;
        float palTop = uiRect.top + (40 * palU);
        if (palTop + palH > uiRect.bottom - (10 * palU)) palTop = uiRect.bottom - (10 * palU) - palH;
        paletteRect.set((2 * palU), palTop, (2 * palU) + palW, palTop + palH);
        float pcx = paletteRect.centerX();
        float cy = paletteRect.top + (12 * palU) + (17 * palU);
        float sr = (12 * palU);
        for (int i = 0; i < 5; i++) {
            swatchRects[i].set(pcx - sr, cy - sr, pcx + sr, cy + sr);
            cy += (34 * palU);
        }
        dividerY = cy + (2 * palU);
        cy += (14 * palU);
        float wr = (12 * palU);
        for (int i = 0; i < 3; i++) {
            widthRects[i].set(pcx - wr, cy - wr, pcx + wr, cy + wr);
            cy += (30 * palU);
        }

        // عمود الأدوات على اليمين (قلم، ماركر، أستيكة، زائد)
        float railFit = Math.min(1f, Math.max(0.35f, (uiRect.height() - dp(16)) / Math.max(1f, udp(196))));
        float railU = d * uiScale * railFit;
        float railW = 44 * railU;
        float railH = 196 * railU;
        float railTop = Math.max(stripH + (14 * railU), uiRect.top + (40 * railU));
        if (railTop + railH > uiRect.bottom - (10 * railU)) railTop = uiRect.bottom - (10 * railU) - railH;
        railRect.set(w - (2 * railU) - railW, railTop, w - (2 * railU), railTop + railH);
        for (int i = 0; i < RAIL_COUNT; i++) {
            float ry = railRect.top + (12 * railU) + i * (46 * railU);
            railRects[i].set(railRect.centerX() - (20 * railU), ry, railRect.centerX() + (20 * railU), ry + (40 * railU));
        }

        // الشريط السفلي: كل الأدوات في شريط واحد زي التصميم
        layoutDock(w, h);

        // شيت «المزيد»
        layoutSheet(w, h);
    }

    private void runDock(int b) {
        if (b == BTN_PEN) { if (tool == 0) openPenPanel(); else { laserOn = false; setTool(0); } }
        else if (b == BTN_MARKER) { laserOn = false; setTool(1); }
        else if (b == BTN_ERASER) { laserOn = false; setTool(2); }
        else if (b == BTN_SHAPE) { laserOn = false; openShapes(); }
        else if (b == BTN_TEXT) { laserOn = false; setTool(4); }
        else if (b == BTN_INSERT) openSheet();
        else if (b == BTN_TIMER) { if (cmd != null) cmd.onTimer(this); }
        else if (b == BTN_FOCUS) {
            focusOn = !focusOn;
            focusX = getWidth() / 2f; focusY = getHeight() / 2f;
            dragging = false; pendingDraw = false; dockDown = false; magDrag = false; dragCorner = -1; dragSide = -1;
            selType = 0; selIndex = -1;
            invalidate();
        }
        else if (b == BTN_LASER) { laserOn = !laserOn; if (!laserOn) laserTrail.clear(); invalidate(); }
        else if (b == BTN_BLACK) { blackOn = !blackOn; invalidate(); }
        else if (b == BTN_REC) { if (cmd != null) cmd.onVideoMenu(this); }
        else if (b == BTN_LIVE) { if (cmd != null) cmd.onLiveClass(this); }
        else if (b == BTN_UISIZE) { if (cmd != null) cmd.onUiSize(this); }
        else if (b == BTN_NOTE) { if (cmd != null) cmd.onToggleNote(this); }
        else if (b == BTN_SITE) { if (cmd != null) cmd.onCardAt(-1, -1); }
        else if (b == BTN_PAPER) { if (cmd != null) cmd.onPaper(this); }
        else if (b == BTN_HAND) { laserOn = false; if (tool == 9) setTool(0); else { tool = 9; selType = 0; selIndex = -1; } invalidate(); }
        else if (b == BTN_MAG) {
            magnifierOn = !magnifierOn;
            magDrag = false;
            pendingDraw = false;
            dragging = false;
            panningPage = false;
            cancelLp();
            if (magnifierOn) {
                magX = vr.centerX();
                magY = vr.centerY();
            } else {
                magX = -1; magY = -1;
                magClose.setEmpty();
            }
            invalidate();
        }
    }

    private float dist(MotionEvent e) {
        if (e.getPointerCount() < 2) return 1f;
        float dx = e.getX(0) - e.getX(1), dy = e.getY(0) - e.getY(1);
        return (float) Math.sqrt(dx * dx + dy * dy);
    }

    private void updateView() {
        float w = pageRect.width() * zoom, h = pageRect.height() * zoom;
        vr.set(pageRect.left + panX, pageRect.top + panY, pageRect.left + panX + w, pageRect.top + panY + h);
    }

    void setZoom(float z, float fx, float fy) {
        float nz = Math.max(0.4f, Math.min(5f, z));
        float ux = (fx - vr.left) / Math.max(1f, vr.width());
        float uy = (fy - vr.top) / Math.max(1f, vr.height());
        zoom = nz;
        updateView();
        panX = fx - pageRect.left - ux * pageRect.width() * zoom;
        panY = fy - pageRect.top - uy * pageRect.height() * zoom;
        updateView();
        invalidate();
    }

    void resetView() { zoom = 1f; panX = 0f; panY = 0f; updateView(); invalidate(); }

    private void layoutDock(int w, int h) {
        float btn = udp(44);
        float gap = udp(2);
        float total = btn * DOCK_COUNT + gap * (DOCK_COUNT - 1);
        dockScrollMax = Math.max(0, total - (w - udp(20)));
        if (dockScroll > dockScrollMax) dockScroll = dockScrollMax;
        if (dockScroll < 0) dockScroll = 0;
        float startX = (total > w - udp(20)) ? (w - udp(10) - total + dockScroll) : ((w - total) / 2);
        float by = h - dockH + (dockH - btn) / 2;
        for (int i = 0; i < DOCK_COUNT; i++) {
            float bx = startX + i * (btn + gap);
            dockRects[i].set(bx, by, bx + btn, by + btn);
        }
    }

    // ---------- الرسم ----------
    @Override
    protected void onDraw(Canvas c) {
        try {
            drawAll(c);
        } catch (Throwable t) {
            noteErr("الرسم", t);
        }
    }

    private void drawAll(Canvas c) {
        super.onDraw(c);
        updateView();
        // ورقة لا نهائية: الخلفية بتغطي الشاشة كلها مهما اتحركت (بلون الصفحة الحر لو اختاره المعلم)
        c.drawColor(cur().bgColor != 0 ? cur().bgColor : 0xFFFFFFFF);
        drawPaperAndContent(c);

        // رقم الصفحة (شمال تحت)
        pText.setColor(0xFF9AA9B8);
        pText.setTextSize(dp(9));
        pText.setTextAlign(Paint.Align.LEFT);
        pText.setTypeface(TF_SANS);
        c.drawText(String.valueOf(pageIndex + 1), dp(10), getHeight() - dockH - dp(30), pText);

        if (hoverX >= 0 && hoverY >= 0) {
            pLine.setColor(cAccent);
            pLine.setStrokeWidth(dp(1.4f));
            pLine.setStyle(Paint.Style.STROKE);
            c.drawCircle(hoverX, hoverY, dp(9), pLine);
        }
        drawSelection(c);
        drawStatusBar(c);
        drawStrip(c);
        drawAutosave(c);
        drawDock(c);
        drawPalette(c);
        drawRail(c);
        drawOverlays(c);
        if (sheetOpen) drawSheet(c);
    }

    // محتوى الصفحة (بيتستخدم كمان جوه العدسة المكبرة)
    private void drawPaperAndContent(Canvas c) {
        if (CurBg() != null) {
            android.graphics.Bitmap bgb = CurBg();
            android.graphics.Rect src = new android.graphics.Rect(0, 0, bgb.getWidth(), bgb.getHeight());
            float bsc = Math.min(vr.width() / bgb.getWidth(), vr.height() / bgb.getHeight());
            float bw = bgb.getWidth() * bsc, bh = bgb.getHeight() * bsc;
            android.graphics.RectF dst = new android.graphics.RectF(
                    vr.centerX() - bw / 2f, vr.centerY() - bh / 2f, vr.centerX() + bw / 2f, vr.centerY() + bh / 2f);
            pFill.setFilterBitmap(true);
            c.drawBitmap(bgb, src, dst, null);
        } else if (cur().paper == 1) {
            drawLined(c);
        } else if (cur().paper == 3) {
            drawDots(c);
        } else if (cur().paper == 2) {
            // فاضي
        } else {
            drawGrid(c);
        }
        drawImages(c);
        drawLabs(c);   // بطاقات المختبرات والإطار الثابت تحت الخطوط: المعلم يكتب فوقها
        drawStrokes(c, cur(), zoom);
        drawTexts(c);
        drawCards(c);
        drawNotes(c);
        drawStamps(c);
        if (live != null) drawOne(c, live, zoom);
    }

    void setPaper(int kind) { cur().paper = kind; bumpContent(); invalidate(); }

    private void drawLined(Canvas c) {
        pLine.setStyle(Paint.Style.STROKE);
        pLine.setStrokeWidth(dp(0.8f));
        pLine.setColor(0xFFE7EDF4);
        float y0 = vr.top + dp(26) * (float) Math.floor((0 - vr.top) / dp(26));
        for (float y = y0; y <= getHeight(); y += dp(26))
            c.drawLine(0, y, getWidth(), y, pLine);
        pLine.setColor(0xFFF3C9C9);
        for (float x = vr.left + dp(30) - dp(30) * (float) Math.floor(vr.left / dp(30)); x <= getWidth(); x += dp(30))
            c.drawLine(x, 0, x, getHeight(), pLine);
    }

    private void drawDots(Canvas c) {
        pFill.setStyle(Paint.Style.FILL);
        pFill.setColor(0xFFDCE4EC);
        float step = dp(24);
        float sx = vr.left - step * (float) Math.floor(vr.left / step);
        float sy = vr.top - step * (float) Math.floor(vr.top / step);
        for (float x = sx; x <= getWidth(); x += step)
            for (float y = sy; y <= getHeight(); y += step)
                c.drawCircle(x, y, dp(1.1f), pFill);
    }

    // الجريد: خطوط خفيفة كل 22dp وخط أوضح كل 110dp
    private void drawGrid(Canvas c) {
        float minor = dp(22);
        float major = minor * 5;
        pLine.setStyle(Paint.Style.STROKE);
        pLine.setStrokeWidth(dp(0.7f));
        pLine.setColor(0xFFEFF3F8);
        float sx = vr.left - minor * (float) Math.floor(vr.left / minor);
        float sy = vr.top - minor * (float) Math.floor(vr.top / minor);
        for (float x = sx; x <= getWidth(); x += minor)
            c.drawLine(x, 0, x, getHeight(), pLine);
        for (float y = sy; y <= getHeight(); y += minor)
            c.drawLine(0, y, getWidth(), y, pLine);
        pLine.setStrokeWidth(dp(1f));
        pLine.setColor(0xFFE4EBF2);
        for (float x = sx; x <= getWidth(); x += major)
            c.drawLine(x, 0, x, getHeight(), pLine);
        for (float y = sy; y <= getHeight(); y += major)
            c.drawLine(0, y, getWidth(), y, pLine);
    }

    private boolean visibleOnCanvas(Canvas c, RectF r) {
        android.graphics.Rect clip = c.getClipBounds();
        float pad = dp(24) + dp(20) * zoom;
        return r.right >= clip.left - pad && r.left <= clip.right + pad
                && r.bottom >= clip.top - pad && r.top <= clip.bottom + pad;
    }

    private void drawStrokes(Canvas c, Page p, float sc) {
        android.graphics.Rect clip = c.getClipBounds();
        float pad = dp(32) + dp(24) * zoom;
        for (int i = 0; i < p.strokes.size(); i++) {
            Stroke st = p.strokes.get(i);
            st.ensureBounds();   // culling بحدود مخزنة: الخط برّه الشاشة ما يترسمش أصلًا
            float l = vr.left + st.bx0 * vr.width(), r = vr.left + st.bx1 * vr.width();
            float t = vr.top + st.by0 * vr.height(), b = vr.top + st.by1 * vr.height();
            if (r < clip.left - pad || l > clip.right + pad || b < clip.top - pad || t > clip.bottom + pad) continue;
            drawOne(c, st, sc);
        }
    }

    private void drawOne(Canvas c, Stroke s, float sc) {
        if (s.pts.size() < 2) return;
        drawOne(c, s, sc, vr.left, vr.top, vr.width(), vr.height());
    }

    // النقط متخزنة نسبية (0..1) جوه الصفحة، فالرسم بيكبر ويصغر مع الشاشة
    private void drawOne(Canvas c, Stroke s, float sc, float ox, float oy, float pw, float ph) {
        if (s.pts.size() < 2) return;
        if (s.tool == 3 && s.pts.size() >= 4) {
            float x1 = ox + s.pts.get(0) * pw, y1 = oy + s.pts.get(1) * ph;
            float x2 = ox + s.pts.get(2) * pw, y2 = oy + s.pts.get(3) * ph;
            pStroke.setColor(s.color);
            pStroke.setAlpha(255);
            pStroke.setStrokeWidth(s.width * d * sc);
            if (s.shapeKind == 4 || s.shapeKind == 6) {
                pStroke.setPathEffect(new android.graphics.DashPathEffect(new float[]{dp(9), dp(7)}, 0));
            } else {
                pStroke.setPathEffect(null);
            }
            if (s.shapeKind == 25) {
                // قالب القسمة المطولة: خطوط رفيعة، مش بيتلوّن ومش بيتعبّى
                float l0 = Math.min(x1, x2), r0 = Math.max(x1, x2);
                float t0 = Math.min(y1, y2), b0 = Math.max(y1, y2);
                if (r0 - l0 < dp(60)) r0 = l0 + dp(60);
                if (b0 - t0 < dp(90)) b0 = t0 + dp(90);
                float w0 = r0 - l0, h0 = b0 - t0;
                float divX = l0 + w0 * 0.28f;
                pStroke.setPathEffect(null);
                pStroke.setColor(0xFF1B2430);
                pStroke.setAlpha(255);
                pStroke.setStrokeWidth(Math.max(dp(1.6f), dp(2.2f)));
                pStroke.setStrokeCap(Paint.Cap.ROUND);
                c.drawLine(l0, t0 + h0 * 0.20f, r0, t0 + h0 * 0.20f, pStroke);
                c.drawLine(divX, t0 + h0 * 0.20f, divX, b0, pStroke);
                c.drawLine(divX, t0 + h0 * 0.55f, r0, t0 + h0 * 0.55f, pStroke);
                c.drawLine(l0, b0, r0, b0, pStroke);
                return;
            }
            if (s.shapeKind >= 10) {
                buildShape(pPath, s.shapeKind, x1, y1, x2, y2);
                if (s.style == 1) { pFill.setColor(s.color); c.drawPath(pPath, pFill); }
                else c.drawPath(pPath, pStroke);
            } else if (s.shapeKind == 1) {
                c.drawRoundRect(Math.min(x1, x2), Math.min(y1, y2), Math.abs(x2 - x1), Math.abs(y2 - y1), dp(4), dp(4), pStroke);
            } else if (s.shapeKind == 2) {
                c.drawOval(Math.min(x1, x2), Math.min(y1, y2), Math.max(x1, x2), Math.max(y2, y1), pStroke);
            } else if (s.shapeKind == 3 || s.shapeKind == 4) {
                c.drawLine(x1, y1, x2, y2, pStroke);
                arrowHead(c, x1, y1, x2, y2, s.width * d * sc);
            } else if (s.shapeKind == 5) {
                c.drawLine(x1, y1, x2, y2, pStroke);
                arrowHead(c, x1, y1, x2, y2, s.width * d * sc);
                arrowHead(c, x2, y2, x1, y1, s.width * d * sc);
            } else if (s.shapeKind == 7) {
                float dx = y2 - y1, dy = x2 - x1;
                float len = (float) Math.sqrt(dx * dx + dy * dy);
                if (len < 1f) len = 1f;
                float off = dp(6);
                float ox2 = dx / len * off, oy2 = dy / len * off;
                c.drawLine(x1 + ox2, y1 + oy2, x2 + ox2, y2 + oy2, pStroke);
                c.drawLine(x1 - ox2, y1 - oy2, x2 - ox2, y2 - oy2, pStroke);
            } else {
                c.drawLine(x1, y1, x2, y2, pStroke);
            }
            pStroke.setPathEffect(null);
            return;
        }
        pStroke.setColor(s.color);
        if (s.tool == 1) pStroke.setAlpha(110); else pStroke.setAlpha(255);
        float w = s.width * d * sc * (s.tool == 1 ? 1.9f : 1f);
        if (s.tool == 2) w = s.width * d * sc * 3.2f;
        if (s.style == 3 || s.style == 5) {
            // طبشير أو بخاخ: نقط متفرقة
            java.util.Random rnd = new java.util.Random(7);
            int n = s.pts.size() / 2;
            for (int i = 0; i < n; i++) {
                float px2 = ox + s.pts.get(i * 2) * pw, py2 = oy + s.pts.get(i * 2 + 1) * ph;
                if (s.style == 3) {
                    pFill.setColor(s.color);
                    pFill.setAlpha(90 + rnd.nextInt(70));
                    c.drawCircle(px2 + rnd.nextFloat() * w - w / 2, py2 + rnd.nextFloat() * w - w / 2, w * 0.30f, pFill);
                } else {
                    for (int k = 0; k < 6; k++) {
                        pFill.setColor(s.color);
                        pFill.setAlpha(70);
                        float a = rnd.nextFloat() * 6.28f, r = rnd.nextFloat() * w * 1.1f;
                        c.drawCircle(px2 + (float) Math.cos(a) * r, py2 + (float) Math.sin(a) * r, w * 0.10f, pFill);
                    }
                }
            }
            pFill.setAlpha(255);
            return;
        }
        // أنواع أقلام حقيقية مختلفة التأثير — مش مجرد أسماء:
        // 1 خطاط و2 فرشاة: سمك متغير مع سرعة الحركة (المسافة بين النقط)
        // 6 نيون: توهج + قلب فاتح، 7 رصاص: خشن شفاف بخطوط مهتزة
        // 8 منقط: تقطيع منتظم، 9 مزدوج: خطان متوازيان
        if (s.style == 1 || s.style == 2 || s.style == 6 || s.style == 7 || s.style == 9) {
            drawStyledStroke(c, s, ox, oy, pw, ph, w);
            pStroke.setAlpha(255);
            pStroke.setPathEffect(null);
            return;
        }
        float ww = w;
        if (s.style == 4) { pStroke.setAlpha(120); } // ماركر شفاف عريض
        if (s.style == 8) {
            pStroke.setPathEffect(new android.graphics.DashPathEffect(
                    new float[]{Math.max(dp(2), w * 0.4f), Math.max(dp(5), w * 1.6f)}, 0));
            pStroke.setStrokeCap(Paint.Cap.ROUND);
        }
        pStroke.setStrokeWidth(ww);
        pPath.reset();
        float sx0 = ox + s.pts.get(0) * pw, sy0 = oy + s.pts.get(1) * ph;
        pPath.moveTo(sx0, sy0);
        int np = s.pts.size();
        if (np >= 6) {
            // تنعيم: منحنيات تربيعية بين منتصفات النقط بدل خطوط مكسّرة
            float qx = sx0, qy = sy0;
            for (int i = 2; i + 1 < np; i += 2) {
                float cx2 = ox + s.pts.get(i) * pw, cy2 = oy + s.pts.get(i + 1) * ph;
                pPath.quadTo(qx, qy, (qx + cx2) / 2f, (qy + cy2) / 2f);
                qx = cx2; qy = cy2;
            }
            pPath.lineTo(qx, qy);
        } else {
            for (int i = 2; i + 1 < np; i += 2) {
                pPath.lineTo(ox + s.pts.get(i) * pw, oy + s.pts.get(i + 1) * ph);
            }
        }
        c.drawPath(pPath, pStroke);
        pStroke.setAlpha(255);
        pStroke.setPathEffect(null);
    }

    // رسم خط بنوع قلم خاص، مقطعًا مقطعًا عشان السمك/التأثير يتغير على طول الخط
    private void drawStyledStroke(Canvas c, Stroke s, float ox, float oy, float pw, float ph, float w) {
        int np = s.pts.size();
        if (np < 2) return;
        pStroke.setPathEffect(null);
        pStroke.setStrokeCap(Paint.Cap.ROUND);
        pStroke.setStrokeJoin(Paint.Join.ROUND);
        float ax = ox + s.pts.get(0) * pw, ay = oy + s.pts.get(1) * ph;
        if (np == 2) {
            pStroke.setColor(s.color);
            pStroke.setAlpha(s.style == 7 ? 150 : 255);
            c.drawCircle(ax, ay, Math.max(dp(1.2f), w * 0.6f), pFillFor(s.color, pStroke.getAlpha()));
            return;
        }
        java.util.Random rnd = new java.util.Random(11);
        for (int i = 2; i + 1 < np; i += 2) {
            float bx = ox + s.pts.get(i) * pw, by = oy + s.pts.get(i + 1) * ph;
            float segLen = (float) Math.hypot(bx - ax, by - ay);
            // السرعة: مقطع طويل = حركة سريعة = خط أرفع عند الخطاط والفرشاة
            float speedF = Math.max(0.35f, Math.min(1.6f, dp(14) / Math.max(dp(2), segLen)));
            if (s.style == 1) {
                // خطاط: عريض جدًا عند البطء ورفيع عند السرعة، بحافة مائلة ضمنية
                pStroke.setColor(s.color); pStroke.setAlpha(255);
                pStroke.setStrokeWidth(Math.max(dp(1), w * 2.3f * speedF));
                c.drawLine(ax, ay, bx, by, pStroke);
            } else if (s.style == 2) {
                // فرشاة: سمك متوسط متغير + شفافية خفيفة عند السرعة
                pStroke.setColor(s.color);
                pStroke.setAlpha((int) (170 + 85 * Math.min(1f, speedF)));
                pStroke.setStrokeWidth(Math.max(dp(1), w * 1.7f * (0.55f + 0.45f * speedF)));
                c.drawLine(ax, ay, bx, by, pStroke);
            } else if (s.style == 6) {
                // نيون: هالة متوهجة عريضة شفافة + قلب فاتح لامع
                pStroke.setColor(s.color); pStroke.setAlpha(70);
                pStroke.setStrokeWidth(w * 3.4f);
                c.drawLine(ax, ay, bx, by, pStroke);
                pStroke.setAlpha(160);
                pStroke.setStrokeWidth(w * 1.8f);
                c.drawLine(ax, ay, bx, by, pStroke);
                pStroke.setColor(brighten(s.color, 0.75f)); pStroke.setAlpha(255);
                pStroke.setStrokeWidth(Math.max(dp(1.2f), w * 0.75f));
                c.drawLine(ax, ay, bx, by, pStroke);
            } else if (s.style == 7) {
                // رصاص: رمادي خشن — ٣ خطوط رفيعة مهتزة شفافة
                int gray = 0xFF3A3A3A;
                for (int k = 0; k < 3; k++) {
                    pStroke.setColor(gray);
                    pStroke.setAlpha(90 + rnd.nextInt(70));
                    pStroke.setStrokeWidth(Math.max(dp(0.7f), w * 0.32f));
                    float jx = (rnd.nextFloat() - 0.5f) * w * 0.9f;
                    float jy = (rnd.nextFloat() - 0.5f) * w * 0.9f;
                    c.drawLine(ax + jx, ay + jy, bx + jx, by + jy, pStroke);
                }
            } else if (s.style == 9) {
                // مزدوج: خطان متوازيان على جانبي المسار
                float dx = bx - ax, dy = by - ay;
                float len = Math.max(1f, segLen);
                float off = Math.max(dp(2.5f), w * 0.85f);
                float nx = -dy / len * off, ny = dx / len * off;
                pStroke.setColor(s.color); pStroke.setAlpha(255);
                pStroke.setStrokeWidth(Math.max(dp(1), w * 0.62f));
                c.drawLine(ax + nx, ay + ny, bx + nx, by + ny, pStroke);
                c.drawLine(ax - nx, ay - ny, bx - nx, by - ny, pStroke);
            }
            ax = bx; ay = by;
        }
        pStroke.setAlpha(255);
    }

    private Paint pFillFor(int color, int alphaV) {
        pFill.setStyle(Paint.Style.FILL);
        pFill.setColor(color);
        pFill.setAlpha(alphaV);
        return pFill;
    }

    int penStyle = 0;
    boolean magnifierOn = false;
    float magX = -1, magY = -1;

    // ممحاة حقيقية: بتشيل نقط من خطوط المستخدم (مش بترسم أبيض فوق الورق)
    private float segDist(float px, float py, float ax, float ay, float bx, float by) {
        float vx = bx - ax, vy = by - ay;
        float l2 = vx * vx + vy * vy;
        float t = (l2 <= 0f) ? 0f : ((px - ax) * vx + (py - ay) * vy) / l2;
        if (t < 0f) t = 0f; else if (t > 1f) t = 1f;
        float cx = ax + vx * t, cy = ay + vy * t;
        float dx = px - cx, dy = py - cy;
        return (float) Math.sqrt(dx * dx + dy * dy);
    }

    // هل اللمسة قريبة من شكل هندسي (حدوده أو جسمه لو معبّى)
    private boolean shapeHit(Stroke st, float x, float y, float r) {
        if (st.pts.size() < 4) return false;
        float x1 = vr.left + st.pts.get(0) * vr.width(), y1 = vr.top + st.pts.get(1) * vr.height();
        float x2 = vr.left + st.pts.get(2) * vr.width(), y2 = vr.top + st.pts.get(3) * vr.height();
        float tol = r + st.width * d;
        int k = st.shapeKind;
        if (k == 0 || k == 3 || k == 4 || k == 5 || k == 6 || k == 7) return segDist(x, y, x1, y1, x2, y2) <= tol;
        float l = Math.min(x1, x2), rt = Math.max(x1, x2), t = Math.min(y1, y2), b = Math.max(y1, y2);
        if (st.style == 1 && x >= l && x <= rt && y >= t && y <= b) return true;
        return segDist(x, y, l, t, rt, t) <= tol || segDist(x, y, rt, t, rt, b) <= tol
                || segDist(x, y, rt, b, l, b) <= tol || segDist(x, y, l, b, l, t) <= tol;
    }

    // هل اللمسة قريبة من مسار الخط نفسه (مش من المستطيل المحيط بيه)
    private boolean strokeHit(Stroke st, float x, float y, float r) {
        if (st.pts.size() < 4) return false;
        st.ensureBounds();   // فحص حدود سريع قبل المشي على كل النقط
        float tol0 = r + Math.max(dp(12), st.width * d);
        float bl = vr.left + st.bx0 * vr.width() - tol0, br = vr.left + st.bx1 * vr.width() + tol0;
        float bt = vr.top + st.by0 * vr.height() - tol0, bb = vr.top + st.by1 * vr.height() + tol0;
        if (x < bl || x > br || y < bt || y > bb) return false;
        if (st.tool == 3) return shapeHit(st, x, y, r);
        float tol = r + Math.max(dp(9), st.width * d);
        float W = vr.width(), H = vr.height();
        float ax = vr.left + st.pts.get(0) * W, ay = vr.top + st.pts.get(1) * H;
        for (int k = 2; k + 1 < st.pts.size(); k += 2) {
            float bx = vr.left + st.pts.get(k) * W, by = vr.top + st.pts.get(k + 1) * H;
            if (segDist(x, y, ax, ay, bx, by) <= tol) return true;
            ax = bx; ay = by;
        }
        return false;
    }

    // بيزوّد نقط وسيطة في الأجزاء الطويلة عشان الممحاة ماتعديش من بين النقط
    private FloatList densify(FloatList src, float maxGapPx) {
        int n = src.size();
        if (n < 4) return src;
        FloatList out = new FloatList();
        float W = Math.max(1f, vr.width()), H = Math.max(1f, vr.height());
        out.add(src.get(0)); out.add(src.get(1));
        for (int k = 2; k + 1 < n; k += 2) {
            float x0 = src.get(k - 2), y0 = src.get(k - 1), x1 = src.get(k), y1 = src.get(k + 1);
            float dx = (x1 - x0) * W, dy = (y1 - y0) * H;
            float len = (float) Math.sqrt(dx * dx + dy * dy);
            int steps = (int) (len / Math.max(1f, maxGapPx));
            for (int q = 1; q <= steps; q++) {
                float t = q / (float) (steps + 1);
                out.add(x0 + (x1 - x0) * t);
                out.add(y0 + (y1 - y0) * t);
            }
            out.add(x1); out.add(y1);
        }
        return out;
    }

    // تقسيم الأجزاء القريبة من الممحاة بس — تقسيم الخط كله كل حركة كان بيضخّم
    // عدد النقط باستمرار ويبطّأ الرسم والمحي مع الوقت
    private FloatList densifyNear(FloatList src, float ex, float ey, float radius) {
        int n = src.size();
        if (n < 4) return src;
        float W = Math.max(1f, vr.width()), H = Math.max(1f, vr.height());
        FloatList out = null;
        for (int k = 2; k + 1 < n; k += 2) {
            float x0 = src.get(k - 2), y0 = src.get(k - 1), x1 = src.get(k), y1 = src.get(k + 1);
            float ax = vr.left + x0 * W, ay = vr.top + y0 * H;
            float bx = vr.left + x1 * W, by = vr.top + y1 * H;
            float len = (float) Math.hypot(bx - ax, by - ay);
            boolean near = segDist(ex, ey, ax, ay, bx, by) <= radius + len * 0.5f;
            if (!near || len <= radius * 0.5f) {
                if (out != null) { out.add(x1); out.add(y1); }
                continue;
            }
            if (out == null) {
                out = new FloatList();
                for (int q = 0; q < k; q++) out.add(src.get(q));
            }
            int steps = (int) Math.min(64, Math.ceil(len / Math.max(1f, radius * 0.5f)));
            for (int q = 1; q < steps; q++) {
                float t = q / (float) steps;
                out.add(x0 + (x1 - x0) * t);
                out.add(y0 + (y1 - y0) * t);
            }
            out.add(x1); out.add(y1);
        }
        return (out == null) ? src : out;
    }

    // تحويل شكل هندسي لخطوط عادية قابلة للمحي الجزئي:
    // الحدود تُعيَّن بنقط متقاربة على المسار، والتعبئة خطوط مسح أفقية جوّه الشكل.
    // الناتج خطوط عادية فالحفظ والتصدير والتراجع يشتغلوا عليها زي أي خط.
    private ArrayList<Stroke> shapeToStrokes(Stroke st) {
        ArrayList<Stroke> out = new ArrayList<Stroke>();
        if (st.pts.size() < 4) return out;
        float x1 = vr.left + st.pts.get(0) * vr.width(), y1 = vr.top + st.pts.get(1) * vr.height();
        float x2 = vr.left + st.pts.get(2) * vr.width(), y2 = vr.top + st.pts.get(3) * vr.height();
        Path path = new Path();
        int k = st.shapeKind;
        if (k == 3 || k == 4 || k == 5 || k == 6 || k == 7) {
            path.moveTo(x1, y1); path.lineTo(x2, y2);
            if (k == 3 || k == 4 || k == 5) {
                float ang = (float) Math.atan2(y2 - y1, x2 - x1);
                float hl = Math.max(dp(10), st.width * d * 3.2f);
                path.moveTo(x2, y2);
                path.lineTo(x2 - (float) Math.cos(ang - 0.45f) * hl, y2 - (float) Math.sin(ang - 0.45f) * hl);
                path.moveTo(x2, y2);
                path.lineTo(x2 - (float) Math.cos(ang + 0.45f) * hl, y2 - (float) Math.sin(ang + 0.45f) * hl);
            }
            if (k == 5) {
                float ang = (float) Math.atan2(y1 - y2, x1 - x2);
                float hl = Math.max(dp(10), st.width * d * 3.2f);
                path.moveTo(x1, y1);
                path.lineTo(x1 - (float) Math.cos(ang - 0.45f) * hl, y1 - (float) Math.sin(ang - 0.45f) * hl);
                path.moveTo(x1, y1);
                path.lineTo(x1 - (float) Math.cos(ang + 0.45f) * hl, y1 - (float) Math.sin(ang + 0.45f) * hl);
            }
            if (k == 7) {
                float dx = y2 - y1, dy = x2 - x1;
                float len = Math.max(1f, (float) Math.sqrt(dx * dx + dy * dy));
                float off = dp(6);
                float ox2 = dx / len * off, oy2 = dy / len * off;
                path.reset();
                path.moveTo(x1 + ox2, y1 + oy2); path.lineTo(x2 + ox2, y2 + oy2);
                path.moveTo(x1 - ox2, y1 - oy2); path.lineTo(x2 - ox2, y2 - oy2);
            }
        } else {
            buildShape(path, k, x1, y1, x2, y2);
        }
        // تعبئة الشكل المعبّى بخطوط مسح — عشان محي جسمه يبقى جزئي برضه
        if (st.style == 1 && k >= 10) {
            android.graphics.RectF bb = new android.graphics.RectF();
            path.computeBounds(bb, true);
            android.graphics.Region region = new android.graphics.Region();
            android.graphics.Region clip = new android.graphics.Region(
                    (int) Math.floor(bb.left), (int) Math.floor(bb.top),
                    (int) Math.ceil(bb.right), (int) Math.ceil(bb.bottom));
            if (region.setPath(path, clip)) {
                float step = Math.max(dp(4), st.width * d * 1.1f);
                for (float yy = bb.top + step / 2f; yy < bb.bottom; yy += step) {
                    float runStart = -1;
                    for (float xx = bb.left; xx <= bb.right; xx += dp(3)) {
                        boolean inside = region.contains((int) xx, (int) yy);
                        if (inside && runStart < 0) runStart = xx;
                        if ((!inside || xx >= bb.right) && runStart >= 0) {
                            float runEnd = inside ? xx : xx - dp(3);
                            if (runEnd - runStart >= dp(3)) {
                                Stroke fs = new Stroke(st.color, st.width, 0);
                                fs.style = 0;
                                // نقط وسيطة متقاربة عشان المحي الجزئي يقطع في النص
                                for (float qx = runStart; qx <= runEnd; qx += dp(6)) {
                                    fs.pts.add((qx - vr.left) / Math.max(1f, vr.width()));
                                    fs.pts.add((yy - vr.top) / Math.max(1f, vr.height()));
                                }
                                fs.pts.add((runEnd - vr.left) / Math.max(1f, vr.width()));
                                fs.pts.add((yy - vr.top) / Math.max(1f, vr.height()));
                                out.add(fs);
                            }
                            runStart = -1;
                        }
                    }
                }
            }
        }
        // حدود الشكل: تعيين نقط على كل محيط
        android.graphics.PathMeasure pm = new android.graphics.PathMeasure(path, false);
        float[] pos = new float[2];
        do {
            float len = pm.getLength();
            if (len < 1f) continue;
            Stroke ns = new Stroke(st.color, st.width, 0);
            ns.style = 0;
            float step = Math.max(dp(3), Math.min(dp(8), len / 40f));
            for (float dist = 0; dist <= len; dist += step) {
                if (pm.getPosTan(dist, pos, null)) {
                    ns.pts.add((pos[0] - vr.left) / Math.max(1f, vr.width()));
                    ns.pts.add((pos[1] - vr.top) / Math.max(1f, vr.height()));
                }
            }
            if (pm.getPosTan(len, pos, null)) {
                ns.pts.add((pos[0] - vr.left) / Math.max(1f, vr.width()));
                ns.pts.add((pos[1] - vr.top) / Math.max(1f, vr.height()));
            }
            if (ns.pts.size() >= 4) out.add(ns);
        } while (pm.nextContour());
        return out;
    }

    // ممحاة الخط: بتشيل الجزء اللي تحت الصباع من الخط بس (والباقي بيفضل في مكانه وترتيبه)
    private void erasePointsAt(float x, float y, float radius) {
        Page p = cur();
        float r2 = radius * radius;
        boolean any = false;
        for (int i = p.strokes.size() - 1; i >= 0; i--) {
            if (i >= p.strokes.size()) continue;
            Stroke st = p.strokes.get(i);
            if (st.pts.size() < 4) continue;
            RectF sr = strokeRect(st);
            if (sr == null || !nearRect(sr, x, y, radius)) continue;
            if (st.tool == 3) {
                // محي جزئي للشكل: يتحول لخطوط حدود (وتعبئة إن كان معبّى)
                // وبعدين يتمسح الجزء اللي تحت الممحاة بس — مش الشكل كله
                if (shapeHit(st, x, y, radius)) {
                    ArrayList<Stroke> parts = shapeToStrokes(st);
                    if (!parts.isEmpty()) {
                        exec(new RemoveOp(p.strokes, st, i));
                        for (int k = 0; k < parts.size(); k++) exec(new AddOp(p.strokes, parts.get(k), i + k));
                        any = true;
                        // امسح من الأجزاء الجديدة نفسها في نفس اللمسة
                        erasePointsAt(x, y, radius);
                        return;
                    }
                }
                continue;
            }
            FloatList pts = (st.style == 3 || st.style == 5) ? st.pts : densifyNear(st.pts, x, y, radius);
            boolean hit = false;
            ArrayList<FloatList> segs = new ArrayList<FloatList>();
            FloatList curSeg = new FloatList();
            for (int k = 0; k + 1 < pts.size(); k += 2) {
                float px2 = vr.left + pts.get(k) * vr.width();
                float py2 = vr.top + pts.get(k + 1) * vr.height();
                float dx = x - px2, dy = y - py2;
                if (dx * dx + dy * dy <= r2) {
                    hit = true;
                    if (curSeg.size() >= 4) segs.add(curSeg);
                    curSeg = new FloatList();
                } else {
                    curSeg.add(pts.get(k));
                    curSeg.add(pts.get(k + 1));
                }
            }
            if (curSeg.size() >= 4) segs.add(curSeg);
            if (!hit) continue;
            any = true;
            exec(new RemoveOp(p.strokes, st, i));
            for (int k = 0; k < segs.size(); k++) {
                Stroke ns = new Stroke(st.color, st.width, st.tool);
                ns.shapeKind = st.shapeKind;
                ns.style = st.style;
                ns.pts = segs.get(k);
                exec(new AddOp(p.strokes, ns, i + k));
            }
            selType = 0; selIndex = -1;
        }
        if (any) invalidate((int) (x - radius - dp(12)), (int) (y - radius - dp(12)),
                (int) (x + radius + dp(12)), (int) (y + radius + dp(12)));
    }

    void setPenStyle(int st) { penStyle = st; tool = 0; invalidate(); }


    private void drawShapePreview(Canvas c, int kind, float cx, float cy, float r) {
        pFill.setStyle(Paint.Style.FILL);
        pFill.setColor(cAccentSoft);
        pLine.setColor(cAccent);
        pLine.setStrokeWidth(dp(1.6f));
        pLine.setStyle(Paint.Style.STROKE);
        pLine.setStrokeCap(Paint.Cap.ROUND);
        pLine.setStrokeJoin(Paint.Join.ROUND);
        pPath.reset();
        buildShape(pPath, kind, cx - r, cy - r, cx + r, cy + r);
        c.drawPath(pPath, pLine);
    }

    // شكل هندسي بين نقطتين
    private void buildShape(Path p, int kind, float x1, float y1, float x2, float y2) {
        p.reset();
        if (kind == 25) {
            // قالب القسمة المطولة: خط علوي (خارج القسمة) + خط تحت المقسوم + فاصل المقسوم عليه
            float l0 = Math.min(x1, x2), r0 = Math.max(x1, x2);
            float t0 = Math.min(y1, y2), b0 = Math.max(y1, y2);
            float w0 = r0 - l0, h0 = b0 - t0;
            float divX = l0 + w0 * 0.28f;
            p.moveTo(l0, t0 + h0 * 0.18f); p.lineTo(r0, t0 + h0 * 0.18f);
            p.moveTo(divX, t0 + h0 * 0.18f); p.lineTo(divX, b0);
            p.moveTo(divX, t0 + h0 * 0.52f); p.lineTo(r0, t0 + h0 * 0.52f);
            p.moveTo(l0, b0 - h0 * 0.02f); p.lineTo(r0, b0 - h0 * 0.02f);
            return;
        }
        float l = Math.min(x1, x2), r = Math.max(x1, x2), t = Math.min(y1, y2), b = Math.max(y1, y2);
        float w = r - l, h = b - t, cx = (l + r) / 2, cy = (t + b) / 2;
        if (kind == 11 || kind == 12) {
            if (kind == 11) { float s2 = Math.min(w, h); l = cx - s2 / 2; r = cx + s2 / 2; t = cy - s2 / 2; b = cy + s2 / 2; }
            p.addRect(l, t, r, b, Path.Direction.CW);
        } else if (kind == 2) {
            p.addOval(l, t, r, b, Path.Direction.CW);
        } else if (kind == 10) {
            p.moveTo(cx, t); p.lineTo(r, b); p.lineTo(l, b); p.close();
        } else if (kind == 13) {
            p.moveTo(cx, t); p.lineTo(r, cy); p.lineTo(cx, b); p.lineTo(l, cy); p.close();
        } else if (kind == 14 || kind == 15) {
            int n = (kind == 14) ? 6 : 5;
            for (int i = 0; i < n; i++) {
                double a = -Math.PI / 2 + i * 2 * Math.PI / n;
                float px2 = cx + (float) Math.cos(a) * (w / 2), py2 = cy + (float) Math.sin(a) * (h / 2);
                if (i == 0) p.moveTo(px2, py2); else p.lineTo(px2, py2);
            }
            p.close();
        } else if (kind == 16) {
            p.moveTo(l, b); p.lineTo(l, t); p.lineTo(r, b); p.close();
        } else if (kind == 17) {
            p.addRect(l, t + h * 0.12f, r, b, Path.Direction.CW);
            p.addOval(l, t, r, t + h * 0.24f, Path.Direction.CW);
        } else if (kind == 18) {
            p.addRect(l, t + h * 0.22f, r - w * 0.18f, b, Path.Direction.CW);
            p.moveTo(l, t + h * 0.22f); p.lineTo(l + w * 0.18f, t); p.lineTo(r, t);
            p.lineTo(r, b - h * 0.22f); p.lineTo(r - w * 0.18f, b);
        } else if (kind == 19) {
            p.moveTo(l + w * 0.22f, t); p.lineTo(r - w * 0.22f, t); p.lineTo(r, b); p.lineTo(l, b); p.close();
        } else if (kind == 20) {
            p.moveTo(l + w * 0.2f, t); p.lineTo(r, t); p.lineTo(r - w * 0.2f, b); p.lineTo(l, b); p.close();
        } else if (kind == 21) {
            p.addRoundRect(l, t, r, b, h * 0.3f, h * 0.3f, Path.Direction.CW);
            p.moveTo(l + w * 0.25f, b); p.lineTo(l + w * 0.2f, b + h * 0.22f); p.lineTo(l + w * 0.45f, b);
        } else if (kind == 22) {
            p.moveTo(cx, b);
            p.cubicTo(l - w * 0.1f, cy + h * 0.1f, l + w * 0.1f, t - h * 0.1f, cx, cy);
            p.cubicTo(r - w * 0.1f, t - h * 0.1f, r + w * 0.1f, cy + h * 0.1f, cx, b);
            p.close();
        } else if (kind == 23) {
            for (int i = 0; i < 10; i++) {
                double a = -Math.PI / 2 + i * Math.PI / 5;
                float rr = (i % 2 == 0) ? 1f : 0.45f;
                float px2 = cx + (float) Math.cos(a) * (w / 2) * rr, py2 = cy + (float) Math.sin(a) * (h / 2) * rr;
                if (i == 0) p.moveTo(px2, py2); else p.lineTo(px2, py2);
            }
            p.close();
        } else if (kind == 26) {
            float sh = h * 0.28f, hx = r - w * 0.38f;
            p.moveTo(l, cy - sh); p.lineTo(hx, cy - sh); p.lineTo(hx, t); p.lineTo(r, cy);
            p.lineTo(hx, b); p.lineTo(hx, cy + sh); p.lineTo(l, cy + sh); p.close();
        } else if (kind == 27) {
            p.moveTo(l + w * 0.08f, t + h * 0.55f); p.lineTo(l + w * 0.38f, b - h * 0.08f); p.lineTo(r - w * 0.05f, t + h * 0.1f);
        } else if (kind == 28) {
            p.moveTo(l + w * 0.1f, t + h * 0.1f); p.lineTo(r - w * 0.1f, b - h * 0.1f);
            p.moveTo(r - w * 0.1f, t + h * 0.1f); p.lineTo(l + w * 0.1f, b - h * 0.1f);
        } else if (kind == 29) {
            float k = w * 0.35f;
            p.moveTo(r, t); p.cubicTo(cx, t, cx + k * 0.1f, t + h * 0.15f, cx + k * 0.1f, t + h * 0.3f);
            p.lineTo(cx + k * 0.1f, cy - h * 0.08f); p.cubicTo(cx + k * 0.1f, cy - h * 0.02f, cx, cy, l, cy);
            p.cubicTo(cx, cy, cx + k * 0.1f, cy + h * 0.02f, cx + k * 0.1f, cy + h * 0.08f);
            p.lineTo(cx + k * 0.1f, b - h * 0.3f); p.cubicTo(cx + k * 0.1f, b - h * 0.15f, cx, b, r, b);
        } else if (kind == 30) {
            float a = Math.min(w, h) * 0.18f;
            p.moveTo(cx - a, t); p.lineTo(cx + a, t); p.lineTo(cx + a, cy - a); p.lineTo(r, cy - a); p.lineTo(r, cy + a);
            p.lineTo(cx + a, cy + a); p.lineTo(cx + a, b); p.lineTo(cx - a, b); p.lineTo(cx - a, cy + a);
            p.lineTo(l, cy + a); p.lineTo(l, cy - a); p.lineTo(cx - a, cy - a); p.close();
        } else if (kind == 31) {
            p.addArc(new RectF(l, t, r, b + h), 180f, 180f); p.close();
        } else if (kind == 32) {
            p.setFillType(Path.FillType.EVEN_ODD);
            p.addOval(l, t, r, b, Path.Direction.CW);
            p.addOval(l + w * 0.25f, t + h * 0.25f, r - w * 0.25f, b - h * 0.25f, Path.Direction.CW);
        } else if (kind == 33) {
            p.addOval(l + w * 0.05f, t + h * 0.35f, l + w * 0.5f, b, Path.Direction.CW);
            p.addOval(l + w * 0.3f, t, l + w * 0.8f, t + h * 0.75f, Path.Direction.CW);
            p.addOval(l + w * 0.55f, t + h * 0.3f, r, b, Path.Direction.CW);
            p.addRect(l + w * 0.25f, cy, r - w * 0.2f, b, Path.Direction.CW);
        } else if (kind == 24) {
            p.moveTo(cx, t); p.lineTo(r, b); p.lineTo(l, b); p.close();
            p.addOval(l, b - h * 0.12f, r, b + h * 0.12f, Path.Direction.CW);
        } else {
            p.addRect(l, t, r, b, Path.Direction.CW);
        }
    }

    private void arrowHead(Canvas c, float x1, float y1, float x2, float y2, float w) {
        float ang = (float) Math.atan2(y2 - y1, x2 - x1);
        float hl = Math.max(dp(10), w * 3.2f);
        c.drawLine(x2, y2, x2 - (float) Math.cos(ang - 0.45f) * hl, y2 - (float) Math.sin(ang - 0.45f) * hl, pStroke);
        c.drawLine(x2, y2, x2 - (float) Math.cos(ang + 0.45f) * hl, y2 - (float) Math.sin(ang + 0.45f) * hl, pStroke);
    }

    // ---------- الشريط العلوي ----------
    private void drawStrip(Canvas c) {
        pFill.setStyle(Paint.Style.FILL);
        pFill.setColor(cNeonBg);
        c.drawRect(0, 0, getWidth(), stripH, pFill);
        pLine.setStyle(Paint.Style.STROKE);
        pLine.setStrokeWidth(udp(1));
        pLine.setColor(cLine);
        c.drawLine(0, stripH - udp(0.5f), getWidth(), stripH - udp(0.5f), pLine);

        // شعار
        float bs = badgeSize;
        tmpRect.set(getWidth() - udp(12) - bs, (stripH - bs) / 2, getWidth() - udp(12), (stripH - bs) / 2 + bs);
        pFill.setColor(cAccent);
        c.drawRoundRect(tmpRect, udp(8), udp(8), pFill);
        drawText(c, "ل", tmpRect.centerX(), tmpRect.centerY(), udp(11), 0xFFFFFFFF, true);

        // اسم الدرس + كبسولة الصفحة
        float avail = titleRight - titleLeft;
        if (avail > udp(40)) {
            pText.setColor(cNeonText);
            pText.setTextSize(udp(12.5f));
            pText.setTypeface(TF_SANS_BOLD);
            pText.setTextAlign(Paint.Align.RIGHT);
            c.drawText(clip(lessonName, avail), titleRight, stripH / 2 - udp(1), pText);

            pText.setTypeface(TF_SANS);
            pText.setTextSize(udp(9f));
            String sub = Strings.english ? ("Page " + (pageIndex + 1) + " of " + pages.size()) : ("صفحة " + (pageIndex + 1) + " من " + pages.size());
            float sw2 = pText.measureText(sub) + udp(16);
            RectF pill = new RectF(titleRight - sw2, stripH / 2 + udp(4), titleRight, stripH / 2 + udp(22));
            if (pill.left > titleLeft) {
                pFill.setColor(0xFF1F2937);
                c.drawRoundRect(pill, udp(9), udp(9), pFill);
                pText.setColor(cNeonMuted);
                pText.setTextAlign(Paint.Align.CENTER);
                c.drawText(sub, pill.centerX(), pill.centerY() + udp(3), pText);
            }
        }

        // رقم الإصدار
        pText.setTypeface(TF_SANS);
        pText.setTextSize(udp(8f));
        String vt = "v" + VERSION;
        float vw = pText.measureText(vt) + udp(10);
        RectF vr = new RectF(topRects[3].right + udp(6), stripH / 2 - udp(8), topRects[3].right + udp(6) + vw, stripH / 2 + udp(8));
        if (vr.right < titleLeft) {
            pFill.setColor(alpha(N_CYAN, 0x33));
            c.drawRoundRect(vr, udp(8), udp(8), pFill);
            pText.setColor(N_CYAN);
            pText.setTextAlign(Paint.Align.CENTER);
            c.drawText(vt, vr.centerX(), vr.centerY() + udp(3), pText);
        }

        drawIconBtn(c, topRects[0], "left", pressedTop == 0, false);
        drawIconBtn(c, topRects[1], "undo", pressedTop == 1, false);
        drawIconBtn(c, topRects[2], "redo", pressedTop == 2, false);
        drawIconBtn(c, topRects[3], "save", pressedTop == 3, false);
    }

    private String modeNameFor(int t) {
        if (t == 1) return "ماركر";
        if (t == 2) return "ممحاة";
        if (t == 3) return "أشكال";
        if (t == 4) return "كتابة";
        if (t == 6) return "كارت";
        if (t == 8) return "ممحاة عناصر";
        if (t == 9) return "تحريك";
        return "رسم";
    }

    private String modeName() {
        if (laserOn) return "ليزر";
        if (blackOn) return "شاشة سودا";
        if (focusOn) return "تركيز";
        if (tool == 1) return "ماركر";
        if (tool == 2) return "ممحاة";
        if (tool == 3) return "أشكال";
        if (tool == 4) return "كتابة";
        if (tool == 6) return "كارت";
        if (tool == 8) return "ممحاة عناصر";
        if (tool == 9) return "تحريك";
        return "رسم";
    }

    private void drawStatusBar(Canvas c) {
        float y = h() - dockH - udp(22);
        String z = (Strings.english ? "Zoom: " : "التكبير: ") + Math.round(zoom * 100) + "%";
        String m = (Strings.english ? "Mode: " : "الوضع الحالي: ") + Strings.tr(modeName());
        pText.setTypeface(TF_SANS);
        pText.setTextSize(udp(10));
        float wz = pText.measureText(z) + udp(22);
        RectF rz = new RectF(udp(8), y, udp(8) + wz, y + udp(18));
        pFill.setStyle(Paint.Style.FILL);
        pFill.setColor(0xF2FFFFFF);
        c.drawRoundRect(rz, udp(9), udp(9), pFill);
        pLine.setColor(cLine);
        pLine.setStrokeWidth(udp(1));
        pLine.setStyle(Paint.Style.STROKE);
        c.drawRoundRect(rz, udp(9), udp(9), pLine);
        pText.setColor(cAccent);
        pText.setTextAlign(Paint.Align.CENTER);
        c.drawText(z, rz.centerX(), rz.centerY() + udp(3), pText);

        float wm = pText.measureText(m) + udp(22);
        RectF rm = new RectF(getWidth() - udp(8) - wm, y, getWidth() - udp(8), y + udp(18));
        pFill.setColor(0xF2FFFFFF);
        c.drawRoundRect(rm, udp(9), udp(9), pFill);
        c.drawRoundRect(rm, udp(9), udp(9), pLine);
        pText.setColor(cInk);
        c.drawText(m, rm.centerX(), rm.centerY() + udp(3), pText);
    }

    private int h() { return getHeight(); }

    private void drawAutosave(Canvas c) {
        pText.setTypeface(TF_SANS);
        pText.setTextSize(udp(10));
        String t = Strings.trPrefix(saveState);
        float tw = pText.measureText(t);
        float w2 = tw + udp(30);
        RectF r = new RectF(getWidth() - udp(10) - w2, stripH + udp(6), getWidth() - udp(10), stripH + udp(26));
        if (r.right > uiRect.right) r.offset(uiRect.right - r.right, 0);
        pFill.setColor(0xF2FFFFFF);
        c.drawRoundRect(r, udp(10), udp(10), pFill);
        pLine.setColor(cLine);
        pLine.setStrokeWidth(udp(1));
        pLine.setStyle(Paint.Style.STROKE);
        c.drawRoundRect(r, udp(10), udp(10), pLine);
        pFill.setColor(saveStateOk ? 0xFF12A06A : 0xFFE2A03C);
        c.drawCircle(r.left + udp(11), r.centerY(), udp(3.2f), pFill);
        pText.setColor(cMuted);
        pText.setTextAlign(Paint.Align.RIGHT);
        c.drawText(t, r.right - udp(8), r.centerY() + udp(3), pText);
    }

    // ---------- الشريط السفلي ----------
    private void drawDock(Canvas c) {
        float left = udp(6);
        float right = getWidth() - udp(6);
        float top = dockRects[0].top - udp(6);
        float bottom = dockRects[0].bottom + udp(6);
        pFill.setColor(0x12000000);
        tmpRect.set(left + udp(1), top + udp(2), right + udp(1), bottom + udp(2));
        c.drawRoundRect(tmpRect, udp(18), udp(18), pFill);
        pFill.setColor(cNeonBg);
        tmpRect.set(left, top, right, bottom);
        c.drawRoundRect(tmpRect, udp(18), udp(18), pFill);
        pLine.setColor(cNeonLine);
        c.drawRoundRect(tmpRect, udp(18), udp(18), pLine);

        boolean[] act = new boolean[DOCK_COUNT];
        act[BTN_PEN] = (tool == 0);
        act[BTN_MARKER] = (tool == 1);
        act[BTN_ERASER] = (tool == 2);
        act[BTN_SHAPE] = (tool == 3);
        act[BTN_TEXT] = (tool == 4);
        act[BTN_FOCUS] = focusOn;
        act[BTN_BLACK] = blackOn;
        act[BTN_LASER] = laserOn;
        act[BTN_TIMER] = timerLeft > 0;
        act[BTN_NOTE] = noteRec;
        act[BTN_MAG] = magnifierOn;
        act[BTN_HAND] = (tool == 9);
        for (int i = 0; i < DOCK_COUNT; i++) {
            if (dockRects[i].right < -udp(10) || dockRects[i].left > getWidth() + udp(10)) continue;
            drawIconBtn(c, dockRects[i], DOCK_ICONS[i], pressedDock == i, act[i]);
        }
    }

    // ---------- عمود الأدوات على اليمين ----------
    private void drawRail(Canvas c) {
        if (railRect.isEmpty()) return;
        pFill.setStyle(Paint.Style.FILL);
        pFill.setColor(0x10000000);
        c.drawRoundRect(railRect.left + udp(1), railRect.top + udp(2), railRect.right + udp(1), railRect.bottom + udp(2), udp(26), udp(26), pFill);
        pFill.setColor(cNeonBg);
        c.drawRoundRect(railRect, udp(26), udp(26), pFill);
        pLine.setColor(cNeonLine);
        pLine.setStrokeWidth(udp(1));
        pLine.setStyle(Paint.Style.STROKE);
        c.drawRoundRect(railRect, udp(26), udp(26), pLine);

        drawIconBtn(c, railRects[RAIL_PEN], "pen", pressedRail == RAIL_PEN, tool == 0);
        drawIconBtn(c, railRects[RAIL_MARKER], "marker", pressedRail == RAIL_MARKER, tool == 1);
        drawIconBtn(c, railRects[RAIL_ERASER], "eraser", pressedRail == RAIL_ERASER, tool == 2);
        drawIconBtn(c, railRects[RAIL_MORE], "plus", pressedRail == RAIL_MORE, false);
    }

    // ---------- البالِت ----------
    private void drawPalette(Canvas c) {
        pFill.setStyle(Paint.Style.FILL);
        pFill.setColor(0x10000000);
        c.drawRoundRect(paletteRect.left + udp(1), paletteRect.top + udp(2), paletteRect.right + udp(1), paletteRect.bottom + udp(2), udp(26), udp(26), pFill);
        pFill.setColor(cNeonBg);
        c.drawRoundRect(paletteRect, udp(26), udp(26), pFill);
        pLine.setColor(cNeonLine);
        pLine.setStrokeWidth(udp(1));
        pLine.setStyle(Paint.Style.STROKE);
        c.drawRoundRect(paletteRect, udp(26), udp(26), pLine);

        c.drawLine(paletteRect.left + udp(13), dividerY, paletteRect.right - udp(13), dividerY, pLine);

        for (int i = 0; i < 5; i++) {
            RectF r = swatchRects[i];
            pFill.setColor(COLORS[i]);
            c.drawCircle(r.centerX(), r.centerY(), r.width() / 2 - udp(1.5f), pFill);
            if (color == COLORS[i]) {
                pLine.setColor(cAccent);
                pLine.setStrokeWidth(udp(2));
                c.drawCircle(r.centerX(), r.centerY(), r.width() / 2 + udp(1.5f), pLine);
                pLine.setColor(0xFFFFFFFF);
                c.drawCircle(r.centerX(), r.centerY(), r.width() / 2 + udp(3.5f), pLine);
            }
        }
        for (int i = 0; i < 3; i++) {
            RectF r = widthRects[i];
            if (penWidth == WIDTHS[i]) {
                pFill.setColor(alpha(N_CYAN, 0x26));
                c.drawRoundRect(r, udp(9), udp(9), pFill);
            }
            pFill.setColor(penWidth == WIDTHS[i] ? N_CYAN : 0xFF94A3B8);
            c.drawCircle(r.centerX(), r.centerY(), udp(1.6f + i * 2.2f), pFill);
        }
    }

    // ---------- أيقونات ----------
    private void drawIconBtn(Canvas c, RectF r, String icon, boolean pressed, boolean active) {
        int neon = neonFor(icon);
        // كل أيقونة على بلاطة متدرجة بلونها — مبهرة ومتناسقة، والنشطة ألمع بحد أبيض
        RectF tile = new RectF(r.left + udp(2), r.top + udp(2), r.right - udp(2), r.bottom - udp(2));
        drawGradientTile(c, tile, neon, pressed || active);
        if (active) {
            pLine.setColor(0xFFFFFFFF);
            pLine.setStrokeWidth(udp(1.6f));
            pLine.setStyle(Paint.Style.STROKE);
            c.drawRoundRect(tile.left + udp(1), tile.top + udp(1), tile.right - udp(1), tile.bottom - udp(1), udp(12), udp(12), pLine);
        }
        RectF ic = new RectF(r.left + udp(4), r.top + udp(4), r.right - udp(4), r.bottom - udp(4));
        drawIcon(c, ic, icon, active ? 0xFFFFFFFF : brighten(neon, 0.3f));
        if (active) {
            pFill.setStyle(Paint.Style.FILL);
            pFill.setColor(brighten(neon, 0.3f));
            c.drawCircle(r.centerX(), r.bottom - udp(4), udp(2), pFill);
        }
    }

    // أيقونات Material Symbols Rounded (وزن 200 — خطوط رفيعة مدوّرة) مسارات مضمّنة
    private final java.util.HashMap<String, Path> iconCache = new java.util.HashMap<String, Path>();

    private boolean matIcon(Path p, String name) {
        Path cached = iconCache.get(name);
        if (cached != null) { p.reset(); p.addPath(cached); return true; }
        Path tmp = new Path();
        if (!buildMatIcon(tmp, name)) return false;
        Path store = new Path(); store.addPath(tmp);
        iconCache.put(name, store);
        p.reset(); p.addPath(store);
        return true;
    }

    private boolean buildMatIcon(Path p, String name) {
        p.reset();
        p.setFillType(Path.FillType.WINDING);
        if (name.equals("balloon")) { p.moveTo(4.89f,19.05f);p.lineTo(12.30f,16.43f);p.lineTo(7.51f,11.61f);p.lineTo(4.89f,19.05f);p.close();p.moveTo(21.70f,7.45f);p.quadTo(21.60f,7.56f,21.45f,7.56f);p.lineTo(21.20f,7.47f);p.lineTo(21.15f,7.42f);p.quadTo(20.63f,6.90f,19.93f,6.90f);p.quadTo(19.23f,6.90f,18.71f,7.42f);p.lineTo(13.39f,12.74f);p.quadTo(13.29f,12.84f,13.14f,12.85f);p.quadTo(12.98f,12.86f,12.87f,12.74f);p.quadTo(12.75f,12.62f,12.75f,12.47f);p.quadTo(12.75f,12.31f,12.87f,12.20f);p.lineTo(18.15f,6.91f);p.quadTo(18.86f,6.22f,19.91f,6.21f);p.quadTo(20.96f,6.20f,21.66f,6.90f);p.lineTo(21.70f,6.94f);p.quadTo(21.80f,7.04f,21.80f,7.19f);p.lineTo(21.70f,7.45f);p.close();p.moveTo(9.59f,4.63f);p.quadTo(9.71f,4.53f,9.87f,4.53f);p.quadTo(10.02f,4.53f,10.14f,4.63f);p.lineTo(10.48f,4.99f);p.quadTo(11.33f,5.83f,11.32f,7.05f);p.lineTo(10.47f,9.11f);p.lineTo(10.11f,9.50f);p.quadTo(10.01f,9.60f,9.84f,9.60f);p.quadTo(9.68f,9.60f,9.56f,9.50f);p.quadTo(9.45f,9.38f,9.45f,9.23f);p.quadTo(9.45f,9.07f,9.56f,8.96f);p.lineTo(9.97f,8.55f);p.quadTo(10.62f,7.90f,10.60f,7.03f);p.quadTo(10.58f,6.16f,9.97f,5.54f);p.lineTo(9.59f,5.17f);p.quadTo(9.50f,5.07f,9.49f,4.91f);p.quadTo(9.48f,4.75f,9.59f,4.63f);p.close();p.moveTo(13.34f,3.25f);p.quadTo(13.46f,3.15f,13.61f,3.15f);p.quadTo(13.76f,3.15f,13.88f,3.25f);p.lineTo(14.97f,4.34f);p.quadTo(15.67f,5.06f,15.69f,6.12f);p.quadTo(15.70f,7.18f,14.98f,7.88f);p.lineTo(11.77f,11.12f);p.quadTo(11.67f,11.21f,11.50f,11.22f);p.quadTo(11.34f,11.23f,11.22f,11.12f);p.quadTo(11.11f,11.00f,11.11f,10.84f);p.quadTo(11.11f,10.69f,11.22f,10.57f);p.lineTo(14.43f,7.37f);p.quadTo(14.94f,6.88f,14.94f,6.12f);p.quadTo(14.93f,5.36f,14.42f,4.85f);p.lineTo(13.34f,3.79f);p.quadTo(13.24f,3.69f,13.23f,3.53f);p.quadTo(13.22f,3.36f,13.34f,3.25f);p.close();p.moveTo(19.34f,14.43f);p.quadTo(19.22f,14.55f,19.08f,14.55f);p.quadTo(18.93f,14.55f,18.82f,14.43f);p.lineTo(18.42f,14.03f);p.quadTo(17.77f,13.38f,16.92f,13.38f);p.quadTo(16.08f,13.38f,15.41f,14.03f);p.lineTo(15.04f,14.40f);p.quadTo(14.94f,14.50f,14.79f,14.51f);p.quadTo(14.64f,14.52f,14.52f,14.40f);p.quadTo(14.40f,14.30f,14.40f,14.15f);p.quadTo(14.40f,13.99f,14.52f,13.88f);p.lineTo(14.85f,13.55f);p.quadTo(15.70f,12.69f,16.91f,12.68f);p.quadTo(18.11f,12.66f,18.97f,13.52f);p.lineTo(19.34f,13.89f);p.quadTo(19.44f,13.98f,19.45f,14.15f);p.quadTo(19.46f,14.31f,19.34f,14.43f);p.close();p.moveTo(4.89f,19.05f);p.close();p.moveTo(4.08f,18.96f);p.lineTo(6.83f,11.29f);p.quadTo(6.93f,11.06f,7.10f,10.95f);p.quadTo(7.26f,10.83f,7.47f,10.83f);p.quadTo(7.61f,10.83f,7.73f,10.87f);p.quadTo(7.85f,10.91f,7.96f,11.02f);p.lineTo(12.94f,15.96f);p.quadTo(13.04f,16.06f,13.08f,16.19f);p.quadTo(13.12f,16.32f,13.12f,16.45f);p.quadTo(13.12f,16.67f,13.01f,16.84f);p.quadTo(12.89f,17.01f,12.66f,17.09f);p.lineTo(4.98f,19.86f);p.quadTo(4.78f,19.93f,4.58f,19.89f);p.lineTo(4.24f,19.70f);p.quadTo(4.09f,19.55f,4.05f,19.36f);p.quadTo(4.01f,19.17f,4.08f,18.96f);p.close(); return true; }
        if (name.equals("bg")) { p.moveTo(5.38f,20.00f);p.quadTo(4.81f,20.00f,4.40f,19.60f);p.quadTo(4.00f,19.19f,4.00f,18.62f);p.lineTo(4.00f,13.27f);p.quadTo(4.00f,13.10f,4.11f,12.99f);p.quadTo(4.22f,12.88f,4.39f,12.88f);p.quadTo(4.56f,12.88f,4.66f,12.99f);p.quadTo(4.77f,13.10f,4.77f,13.27f);p.lineTo(4.77f,18.62f);p.quadTo(4.77f,18.85f,4.96f,19.04f);p.quadTo(5.15f,19.23f,5.38f,19.23f);p.lineTo(10.73f,19.23f);p.quadTo(10.90f,19.23f,11.01f,19.34f);p.quadTo(11.12f,19.45f,11.12f,19.62f);p.quadTo(11.12f,19.79f,11.01f,19.89f);p.quadTo(10.90f,20.00f,10.73f,20.00f);p.lineTo(5.38f,20.00f);p.close();p.moveTo(18.62f,20.00f);p.lineTo(13.27f,20.00f);p.quadTo(13.10f,20.00f,12.99f,19.89f);p.quadTo(12.88f,19.78f,12.88f,19.61f);p.quadTo(12.88f,19.44f,12.99f,19.34f);p.quadTo(13.10f,19.23f,13.27f,19.23f);p.lineTo(18.62f,19.23f);p.quadTo(18.85f,19.23f,19.04f,19.04f);p.quadTo(19.23f,18.85f,19.23f,18.62f);p.lineTo(19.23f,13.27f);p.quadTo(19.23f,13.10f,19.34f,12.99f);p.quadTo(19.45f,12.88f,19.62f,12.88f);p.quadTo(19.79f,12.88f,19.89f,12.99f);p.quadTo(20.00f,13.10f,20.00f,13.27f);p.lineTo(20.00f,18.62f);p.quadTo(20.00f,19.19f,19.60f,19.60f);p.quadTo(19.19f,20.00f,18.62f,20.00f);p.close();p.moveTo(11.18f,16.35f);p.lineTo(13.66f,13.26f);p.quadTo(13.77f,13.13f,13.94f,13.13f);p.lineTo(14.22f,13.26f);p.lineTo(16.32f,16.08f);p.quadTo(16.45f,16.27f,16.34f,16.46f);p.quadTo(16.23f,16.65f,16.04f,16.65f);p.lineTo(8.16f,16.65f);p.quadTo(7.96f,16.65f,7.86f,16.46f);p.quadTo(7.77f,16.27f,7.92f,16.08f);p.lineTo(9.15f,14.50f);p.quadTo(9.26f,14.37f,9.41f,14.37f);p.lineTo(9.67f,14.48f);p.lineTo(11.18f,16.35f);p.close();p.moveTo(4.00f,5.38f);p.quadTo(4.00f,4.81f,4.40f,4.40f);p.quadTo(4.81f,4.00f,5.38f,4.00f);p.lineTo(10.73f,4.00f);p.quadTo(10.90f,4.00f,11.01f,4.11f);p.quadTo(11.12f,4.22f,11.12f,4.39f);p.quadTo(11.12f,4.56f,11.01f,4.66f);p.quadTo(10.90f,4.77f,10.73f,4.77f);p.lineTo(5.38f,4.77f);p.quadTo(5.15f,4.77f,4.96f,4.96f);p.quadTo(4.77f,5.15f,4.77f,5.38f);p.lineTo(4.77f,10.73f);p.quadTo(4.77f,10.90f,4.66f,11.01f);p.quadTo(4.55f,11.12f,4.38f,11.12f);p.quadTo(4.21f,11.12f,4.11f,11.01f);p.quadTo(4.00f,10.90f,4.00f,10.73f);p.lineTo(4.00f,5.38f);p.close();p.moveTo(20.00f,5.38f);p.lineTo(20.00f,10.73f);p.quadTo(20.00f,10.90f,19.89f,11.01f);p.quadTo(19.78f,11.12f,19.61f,11.12f);p.quadTo(19.44f,11.12f,19.34f,11.01f);p.quadTo(19.23f,10.90f,19.23f,10.73f);p.lineTo(19.23f,5.38f);p.quadTo(19.23f,5.15f,19.04f,4.96f);p.quadTo(18.85f,4.77f,18.62f,4.77f);p.lineTo(13.27f,4.77f);p.quadTo(13.10f,4.77f,12.99f,4.66f);p.quadTo(12.88f,4.55f,12.88f,4.38f);p.quadTo(12.88f,4.21f,12.99f,4.11f);p.quadTo(13.10f,4.00f,13.27f,4.00f);p.lineTo(18.62f,4.00f);p.quadTo(19.19f,4.00f,19.60f,4.40f);p.quadTo(20.00f,4.81f,20.00f,5.38f);p.close();p.moveTo(14.61f,9.39f);p.quadTo(14.31f,9.08f,14.31f,8.65f);p.quadTo(14.31f,8.21f,14.61f,7.91f);p.quadTo(14.92f,7.61f,15.35f,7.61f);p.quadTo(15.79f,7.61f,16.09f,7.91f);p.quadTo(16.39f,8.22f,16.39f,8.65f);p.quadTo(16.39f,9.09f,16.09f,9.39f);p.quadTo(15.78f,9.69f,15.35f,9.69f);p.quadTo(14.91f,9.69f,14.61f,9.39f);p.close(); return true; }
        if (name.equals("black")) { p.moveTo(12.06f,20.00f);p.quadTo(8.73f,20.00f,6.39f,17.66f);p.quadTo(4.06f,15.33f,4.06f,12.00f);p.quadTo(4.06f,9.57f,5.35f,7.58f);p.quadTo(6.65f,5.60f,9.10f,4.58f);p.quadTo(9.51f,4.43f,9.78f,4.47f);p.quadTo(10.05f,4.50f,10.23f,4.68f);p.quadTo(10.40f,4.85f,10.43f,5.12f);p.quadTo(10.47f,5.39f,10.36f,5.73f);p.quadTo(10.25f,6.17f,10.21f,6.61f);p.quadTo(10.16f,7.04f,10.16f,7.50f);p.quadTo(10.16f,10.17f,12.02f,12.03f);p.quadTo(13.89f,13.90f,16.56f,13.90f);p.quadTo(17.18f,13.90f,17.68f,13.81f);p.quadTo(18.18f,13.71f,18.56f,13.71f);p.quadTo(18.92f,13.66f,19.15f,13.72f);p.quadTo(19.37f,13.79f,19.50f,13.93f);p.quadTo(19.62f,14.07f,19.63f,14.31f);p.quadTo(19.64f,14.55f,19.51f,14.88f);p.quadTo(18.65f,17.14f,16.67f,18.57f);p.quadTo(14.70f,20.00f,12.06f,20.00f);p.close();p.moveTo(12.06f,19.23f);p.quadTo(14.49f,19.23f,16.38f,17.79f);p.lineTo(18.91f,14.27f);p.quadTo(18.36f,14.47f,17.76f,14.57f);p.quadTo(17.17f,14.67f,16.56f,14.67f);p.quadTo(13.57f,14.67f,11.48f,12.58f);p.quadTo(9.39f,10.49f,9.39f,7.50f);p.quadTo(9.39f,6.94f,9.48f,6.36f);p.quadTo(9.58f,5.77f,9.81f,5.11f);p.quadTo(7.63f,5.84f,6.23f,7.75f);p.quadTo(4.83f,9.65f,4.83f,12.00f);p.quadTo(4.83f,15.01f,6.94f,17.12f);p.quadTo(9.04f,19.23f,12.06f,19.23f);p.close();p.moveTo(11.88f,12.17f);p.close(); return true; }
        if (name.equals("book")) { p.moveTo(6.35f,16.27f);p.quadTo(7.75f,16.27f,9.06f,16.60f);p.quadTo(10.36f,16.93f,11.65f,17.63f);p.lineTo(11.65f,7.44f);p.quadTo(10.52f,6.59f,9.14f,6.16f);p.quadTo(7.76f,5.73f,6.35f,5.73f);p.quadTo(5.42f,5.73f,4.74f,5.86f);p.quadTo(4.06f,5.99f,3.19f,6.29f);p.quadTo(2.96f,6.36f,2.87f,6.51f);p.quadTo(2.77f,6.65f,2.77f,6.83f);p.lineTo(2.77f,16.29f);p.quadTo(2.77f,16.54f,2.96f,16.67f);p.lineTo(3.38f,16.71f);p.quadTo(3.89f,16.50f,4.66f,16.38f);p.quadTo(5.42f,16.27f,6.35f,16.27f);p.close();p.moveTo(12.42f,17.63f);p.quadTo(13.68f,16.93f,14.96f,16.60f);p.quadTo(16.24f,16.27f,17.65f,16.27f);p.quadTo(18.58f,16.27f,19.36f,16.38f);p.quadTo(20.14f,16.49f,20.62f,16.65f);p.quadTo(20.85f,16.74f,21.04f,16.62f);p.quadTo(21.23f,16.49f,21.23f,16.22f);p.lineTo(21.23f,6.83f);p.quadTo(21.23f,6.65f,21.13f,6.52f);p.quadTo(21.04f,6.38f,20.81f,6.29f);p.quadTo(19.98f,5.98f,19.28f,5.85f);p.quadTo(18.59f,5.73f,17.65f,5.73f);p.quadTo(16.24f,5.73f,14.88f,6.16f);p.quadTo(13.52f,6.59f,12.42f,7.44f);p.lineTo(12.42f,17.63f);p.close();p.moveTo(11.74f,18.53f);p.quadTo(11.60f,18.50f,11.50f,18.43f);p.quadTo(10.32f,17.77f,9.02f,17.41f);p.quadTo(7.72f,17.04f,6.35f,17.04f);p.quadTo(5.65f,17.04f,4.96f,17.15f);p.quadTo(4.28f,17.26f,3.57f,17.47f);p.quadTo(3.00f,17.71f,2.50f,17.33f);p.quadTo(2.00f,16.95f,2.00f,16.30f);p.lineTo(2.00f,6.86f);p.quadTo(2.00f,6.45f,2.21f,6.10f);p.quadTo(2.43f,5.75f,2.82f,5.59f);p.quadTo(3.65f,5.26f,4.55f,5.11f);p.quadTo(5.44f,4.96f,6.35f,4.96f);p.quadTo(7.89f,4.96f,9.33f,5.41f);p.quadTo(10.77f,5.85f,12.03f,6.72f);p.quadTo(13.27f,5.85f,14.70f,5.41f);p.quadTo(16.13f,4.96f,17.65f,4.96f);p.quadTo(18.55f,4.96f,19.44f,5.11f);p.quadTo(20.34f,5.26f,21.18f,5.59f);p.quadTo(21.57f,5.75f,21.78f,6.10f);p.quadTo(22.00f,6.45f,22.00f,6.86f);p.lineTo(22.00f,16.30f);p.quadTo(22.00f,16.96f,21.45f,17.32f);p.quadTo(20.89f,17.69f,20.31f,17.43f);p.quadTo(19.65f,17.24f,18.98f,17.14f);p.quadTo(18.31f,17.04f,17.65f,17.04f);p.quadTo(16.29f,17.04f,15.00f,17.41f);p.quadTo(13.72f,17.77f,12.55f,18.43f);p.quadTo(12.44f,18.50f,12.31f,18.53f);p.lineTo(12.02f,18.57f);p.quadTo(11.87f,18.57f,11.74f,18.53f);p.close();p.moveTo(7.21f,11.56f);p.close();p.moveTo(13.88f,8.95f);p.quadTo(13.88f,8.89f,13.93f,8.81f);p.quadTo(13.97f,8.74f,14.06f,8.71f);p.quadTo(14.82f,8.34f,15.69f,8.15f);p.quadTo(16.56f,7.96f,17.51f,7.96f);p.quadTo(18.01f,7.96f,18.45f,8.01f);p.quadTo(18.89f,8.07f,19.37f,8.17f);p.quadTo(19.46f,8.20f,19.54f,8.28f);p.quadTo(19.62f,8.36f,19.62f,8.47f);p.quadTo(19.62f,8.66f,19.50f,8.74f);p.quadTo(19.39f,8.82f,19.22f,8.79f);p.quadTo(18.81f,8.70f,18.39f,8.66f);p.quadTo(17.96f,8.62f,17.50f,8.62f);p.quadTo(16.66f,8.62f,15.86f,8.77f);p.quadTo(15.06f,8.93f,14.35f,9.24f);p.quadTo(14.16f,9.33f,14.02f,9.25f);p.quadTo(13.88f,9.17f,13.88f,8.95f);p.close();p.moveTo(13.88f,14.38f);p.quadTo(13.88f,14.31f,13.93f,14.22f);p.lineTo(14.06f,14.11f);p.quadTo(14.79f,13.74f,15.69f,13.56f);p.quadTo(16.60f,13.38f,17.51f,13.38f);p.quadTo(18.01f,13.38f,18.45f,13.44f);p.lineTo(19.37f,13.60f);p.quadTo(19.46f,13.63f,19.54f,13.70f);p.quadTo(19.62f,13.78f,19.62f,13.89f);p.quadTo(19.62f,14.08f,19.50f,14.17f);p.quadTo(19.39f,14.25f,19.22f,14.21f);p.quadTo(18.81f,14.12f,18.39f,14.08f);p.quadTo(17.96f,14.04f,17.50f,14.04f);p.quadTo(16.68f,14.04f,15.89f,14.21f);p.quadTo(15.10f,14.38f,14.39f,14.70f);p.quadTo(14.18f,14.80f,14.03f,14.71f);p.quadTo(13.88f,14.61f,13.88f,14.38f);p.close();p.moveTo(13.88f,11.68f);p.quadTo(13.88f,11.62f,13.93f,11.55f);p.quadTo(13.97f,11.47f,14.06f,11.44f);p.quadTo(14.82f,11.07f,15.69f,10.88f);p.quadTo(16.56f,10.69f,17.51f,10.69f);p.quadTo(18.01f,10.69f,18.45f,10.75f);p.quadTo(18.89f,10.80f,19.37f,10.90f);p.quadTo(19.46f,10.93f,19.54f,11.01f);p.quadTo(19.62f,11.09f,19.62f,11.20f);p.quadTo(19.62f,11.39f,19.50f,11.47f);p.quadTo(19.39f,11.56f,19.22f,11.52f);p.quadTo(18.81f,11.43f,18.39f,11.39f);p.quadTo(17.96f,11.35f,17.50f,11.35f);p.quadTo(16.66f,11.35f,15.86f,11.50f);p.quadTo(15.06f,11.66f,14.35f,11.97f);p.quadTo(14.16f,12.06f,14.02f,11.98f);p.quadTo(13.88f,11.90f,13.88f,11.68f);p.close(); return true; }
        if (name.equals("clock")) { p.moveTo(12.42f,11.83f);p.lineTo(12.42f,7.23f);p.quadTo(12.42f,7.06f,12.31f,6.96f);p.lineTo(12.04f,6.85f);p.quadTo(11.87f,6.85f,11.76f,6.96f);p.quadTo(11.65f,7.06f,11.65f,7.23f);p.lineTo(11.65f,11.88f);p.quadTo(11.65f,12.03f,11.70f,12.15f);p.quadTo(11.75f,12.27f,11.85f,12.37f);p.lineTo(15.53f,16.12f);p.quadTo(15.64f,16.23f,15.81f,16.24f);p.quadTo(15.99f,16.24f,16.12f,16.12f);p.quadTo(16.24f,15.99f,16.24f,15.82f);p.quadTo(16.24f,15.66f,16.12f,15.55f);p.lineTo(12.42f,11.83f);p.close();p.moveTo(12.00f,21.00f);p.quadTo(10.14f,21.00f,8.51f,20.29f);p.lineTo(5.65f,18.36f);p.quadTo(4.42f,17.13f,3.71f,15.50f);p.quadTo(3.00f,13.86f,3.00f,12.00f);p.quadTo(3.00f,10.14f,3.71f,8.51f);p.lineTo(5.64f,5.65f);p.quadTo(6.87f,4.42f,8.50f,3.71f);p.quadTo(10.14f,3.00f,12.00f,3.00f);p.quadTo(13.86f,3.00f,15.49f,3.71f);p.lineTo(18.35f,5.64f);p.quadTo(19.58f,6.87f,20.29f,8.50f);p.quadTo(21.00f,10.14f,21.00f,12.00f);p.quadTo(21.00f,13.86f,20.29f,15.49f);p.lineTo(18.36f,18.35f);p.quadTo(17.13f,19.58f,15.50f,20.29f);p.quadTo(13.86f,21.00f,12.00f,21.00f);p.close();p.moveTo(12.00f,12.00f);p.close();p.moveTo(12.00f,20.23f);p.quadTo(15.40f,20.23f,17.82f,17.82f);p.quadTo(20.23f,15.40f,20.23f,12.00f);p.quadTo(20.23f,8.60f,17.82f,6.18f);p.quadTo(15.40f,3.77f,12.00f,3.77f);p.quadTo(8.60f,3.77f,6.18f,6.18f);p.quadTo(3.77f,8.60f,3.77f,12.00f);p.quadTo(3.77f,15.40f,6.18f,17.82f);p.quadTo(8.60f,20.23f,12.00f,20.23f);p.close(); return true; }
        if (name.equals("close")) { p.moveTo(12.00f,12.55f);p.lineTo(6.60f,17.95f);p.quadTo(6.49f,18.06f,6.33f,18.07f);p.quadTo(6.18f,18.08f,6.05f,17.95f);p.quadTo(5.92f,17.82f,5.92f,17.68f);p.quadTo(5.92f,17.53f,6.05f,17.40f);p.lineTo(11.45f,12.00f);p.lineTo(6.05f,6.60f);p.quadTo(5.94f,6.49f,5.93f,6.33f);p.quadTo(5.92f,6.17f,6.05f,6.05f);p.quadTo(6.17f,5.92f,6.32f,5.92f);p.quadTo(6.47f,5.92f,6.60f,6.05f);p.lineTo(12.00f,11.45f);p.lineTo(17.40f,6.05f);p.quadTo(17.51f,5.94f,17.67f,5.93f);p.quadTo(17.82f,5.92f,17.95f,6.05f);p.quadTo(18.08f,6.17f,18.08f,6.32f);p.quadTo(18.08f,6.47f,17.95f,6.60f);p.lineTo(12.55f,12.00f);p.lineTo(17.95f,17.40f);p.quadTo(18.06f,17.51f,18.07f,17.67f);p.quadTo(18.08f,17.82f,17.95f,17.95f);p.quadTo(17.82f,18.08f,17.68f,18.08f);p.quadTo(17.53f,18.08f,17.40f,17.95f);p.lineTo(12.00f,12.55f);p.close(); return true; }
        if (name.equals("eraser")) { p.moveTo(16.57f,18.23f);p.lineTo(21.01f,18.23f);p.quadTo(21.17f,18.23f,21.28f,18.34f);p.quadTo(21.39f,18.45f,21.39f,18.62f);p.quadTo(21.39f,18.79f,21.28f,18.89f);p.quadTo(21.17f,19.00f,21.01f,19.00f);p.lineTo(15.80f,19.00f);p.lineTo(16.57f,18.23f);p.close();p.moveTo(4.72f,19.00f);p.quadTo(4.58f,19.00f,4.46f,18.95f);p.quadTo(4.34f,18.90f,4.23f,18.79f);p.lineTo(3.07f,17.59f);p.quadTo(2.63f,17.19f,2.64f,16.64f);p.quadTo(2.64f,16.10f,3.04f,15.67f);p.lineTo(13.39f,4.62f);p.quadTo(13.79f,4.20f,14.35f,4.21f);p.quadTo(14.91f,4.22f,15.31f,4.64f);p.lineTo(19.47f,8.90f);p.quadTo(19.88f,9.33f,19.90f,9.89f);p.quadTo(19.93f,10.44f,19.50f,10.85f);p.lineTo(11.97f,18.79f);p.quadTo(11.88f,18.89f,11.74f,18.95f);p.quadTo(11.59f,19.00f,11.46f,19.00f);p.lineTo(4.72f,19.00f);p.close();p.moveTo(11.46f,18.23f);p.lineTo(18.98f,10.28f);p.quadTo(19.16f,10.12f,19.16f,9.83f);p.quadTo(19.16f,9.55f,18.98f,9.39f);p.lineTo(14.81f,5.08f);p.quadTo(14.64f,4.93f,14.37f,4.93f);p.quadTo(14.10f,4.93f,13.94f,5.10f);p.lineTo(3.63f,16.16f);p.quadTo(3.45f,16.33f,3.45f,16.61f);p.quadTo(3.45f,16.89f,3.63f,17.04f);p.lineTo(4.78f,18.23f);p.lineTo(11.46f,18.23f);p.close();p.moveTo(12.00f,12.00f);p.close(); return true; }
        if (name.equals("export")) { p.moveTo(11.73f,15.33f);p.quadTo(11.62f,15.28f,11.52f,15.17f);p.lineTo(8.82f,12.47f);p.quadTo(8.71f,12.36f,8.70f,12.20f);p.quadTo(8.69f,12.04f,8.82f,11.92f);p.quadTo(8.95f,11.79f,9.10f,11.80f);p.quadTo(9.25f,11.81f,9.38f,11.92f);p.lineTo(11.62f,14.16f);p.lineTo(11.62f,5.38f);p.quadTo(11.62f,5.22f,11.73f,5.11f);p.quadTo(11.84f,5.00f,12.00f,5.00f);p.quadTo(12.17f,5.00f,12.28f,5.11f);p.quadTo(12.38f,5.22f,12.38f,5.38f);p.lineTo(12.38f,14.16f);p.lineTo(14.63f,11.92f);p.quadTo(14.73f,11.81f,14.89f,11.81f);p.quadTo(15.05f,11.81f,15.19f,11.92f);p.quadTo(15.31f,12.05f,15.30f,12.21f);p.quadTo(15.29f,12.37f,15.18f,12.48f);p.lineTo(12.48f,15.17f);p.quadTo(12.38f,15.28f,12.26f,15.33f);p.quadTo(12.14f,15.39f,11.99f,15.39f);p.quadTo(11.85f,15.39f,11.73f,15.33f);p.close();p.moveTo(6.38f,19.00f);p.quadTo(5.81f,19.00f,5.40f,18.60f);p.quadTo(5.00f,18.19f,5.00f,17.62f);p.lineTo(5.00f,15.31f);p.quadTo(5.00f,15.15f,5.11f,15.04f);p.quadTo(5.22f,14.93f,5.39f,14.93f);p.quadTo(5.56f,14.93f,5.66f,15.04f);p.quadTo(5.77f,15.15f,5.77f,15.31f);p.lineTo(5.77f,17.62f);p.quadTo(5.77f,17.85f,5.96f,18.04f);p.quadTo(6.15f,18.23f,6.38f,18.23f);p.lineTo(17.62f,18.23f);p.quadTo(17.85f,18.23f,18.04f,18.04f);p.quadTo(18.23f,17.85f,18.23f,17.62f);p.lineTo(18.23f,15.31f);p.quadTo(18.23f,15.15f,18.34f,15.04f);p.quadTo(18.45f,14.93f,18.62f,14.93f);p.quadTo(18.79f,14.93f,18.89f,15.04f);p.quadTo(19.00f,15.15f,19.00f,15.31f);p.lineTo(19.00f,17.62f);p.quadTo(19.00f,18.19f,18.60f,18.60f);p.quadTo(18.19f,19.00f,17.62f,19.00f);p.lineTo(6.38f,19.00f);p.close(); return true; }
        if (name.equals("focus")) { p.moveTo(5.38f,20.00f);p.quadTo(4.81f,20.00f,4.40f,19.60f);p.quadTo(4.00f,19.19f,4.00f,18.62f);p.lineTo(4.00f,15.47f);p.quadTo(4.00f,15.30f,4.11f,15.19f);p.quadTo(4.22f,15.08f,4.39f,15.08f);p.quadTo(4.56f,15.08f,4.66f,15.19f);p.quadTo(4.77f,15.30f,4.77f,15.47f);p.lineTo(4.77f,18.62f);p.quadTo(4.77f,18.85f,4.96f,19.04f);p.quadTo(5.15f,19.23f,5.38f,19.23f);p.lineTo(8.53f,19.23f);p.quadTo(8.70f,19.23f,8.81f,19.34f);p.quadTo(8.92f,19.45f,8.92f,19.62f);p.quadTo(8.92f,19.79f,8.81f,19.89f);p.quadTo(8.70f,20.00f,8.53f,20.00f);p.lineTo(5.38f,20.00f);p.close();p.moveTo(18.62f,20.00f);p.lineTo(15.47f,20.00f);p.quadTo(15.30f,20.00f,15.19f,19.89f);p.quadTo(15.08f,19.78f,15.08f,19.61f);p.quadTo(15.08f,19.44f,15.19f,19.34f);p.quadTo(15.30f,19.23f,15.47f,19.23f);p.lineTo(18.62f,19.23f);p.quadTo(18.85f,19.23f,19.04f,19.04f);p.quadTo(19.23f,18.85f,19.23f,18.62f);p.lineTo(19.23f,15.47f);p.quadTo(19.23f,15.30f,19.34f,15.19f);p.quadTo(19.45f,15.08f,19.62f,15.08f);p.quadTo(19.79f,15.08f,19.89f,15.19f);p.quadTo(20.00f,15.30f,20.00f,15.47f);p.lineTo(20.00f,18.62f);p.quadTo(20.00f,19.19f,19.60f,19.60f);p.quadTo(19.19f,20.00f,18.62f,20.00f);p.close();p.moveTo(4.00f,8.53f);p.lineTo(4.00f,5.38f);p.quadTo(4.00f,4.81f,4.40f,4.40f);p.quadTo(4.81f,4.00f,5.38f,4.00f);p.lineTo(8.53f,4.00f);p.quadTo(8.70f,4.00f,8.81f,4.11f);p.quadTo(8.92f,4.22f,8.92f,4.39f);p.quadTo(8.92f,4.56f,8.81f,4.66f);p.quadTo(8.70f,4.77f,8.53f,4.77f);p.lineTo(5.38f,4.77f);p.quadTo(5.15f,4.77f,4.96f,4.96f);p.quadTo(4.77f,5.15f,4.77f,5.38f);p.lineTo(4.77f,8.53f);p.quadTo(4.77f,8.70f,4.66f,8.81f);p.quadTo(4.55f,8.92f,4.38f,8.92f);p.quadTo(4.21f,8.92f,4.11f,8.81f);p.quadTo(4.00f,8.70f,4.00f,8.53f);p.close();p.moveTo(19.23f,8.53f);p.lineTo(19.23f,5.38f);p.quadTo(19.23f,5.15f,19.04f,4.96f);p.quadTo(18.85f,4.77f,18.62f,4.77f);p.lineTo(15.47f,4.77f);p.quadTo(15.30f,4.77f,15.19f,4.66f);p.quadTo(15.08f,4.55f,15.08f,4.38f);p.quadTo(15.08f,4.21f,15.19f,4.11f);p.quadTo(15.30f,4.00f,15.47f,4.00f);p.lineTo(18.62f,4.00f);p.quadTo(19.19f,4.00f,19.60f,4.40f);p.quadTo(20.00f,4.81f,20.00f,5.38f);p.lineTo(20.00f,8.53f);p.quadTo(20.00f,8.70f,19.89f,8.81f);p.quadTo(19.78f,8.92f,19.61f,8.92f);p.quadTo(19.44f,8.92f,19.34f,8.81f);p.quadTo(19.23f,8.70f,19.23f,8.53f);p.close();p.moveTo(9.27f,14.73f);p.quadTo(8.15f,13.60f,8.15f,12.00f);p.lineTo(9.27f,9.27f);p.quadTo(10.40f,8.15f,12.00f,8.15f);p.lineTo(14.73f,9.27f);p.quadTo(15.85f,10.40f,15.85f,12.00f);p.lineTo(14.73f,14.73f);p.quadTo(13.60f,15.85f,12.00f,15.85f);p.lineTo(9.27f,14.73f);p.close();p.moveTo(14.19f,14.19f);p.quadTo(15.08f,13.29f,15.08f,12.00f);p.quadTo(15.08f,10.71f,14.19f,9.81f);p.quadTo(13.29f,8.92f,12.00f,8.92f);p.quadTo(10.71f,8.92f,9.81f,9.81f);p.quadTo(8.92f,10.71f,8.92f,12.00f);p.quadTo(8.92f,13.29f,9.81f,14.19f);p.quadTo(10.71f,15.08f,12.00f,15.08f);p.quadTo(13.29f,15.08f,14.19f,14.19f);p.close();p.moveTo(12.00f,12.00f);p.close(); return true; }
        if (name.equals("image")) { p.moveTo(5.38f,20.00f);p.quadTo(4.81f,20.00f,4.40f,19.60f);p.quadTo(4.00f,19.19f,4.00f,18.62f);p.lineTo(4.00f,5.38f);p.quadTo(4.00f,4.81f,4.40f,4.40f);p.quadTo(4.81f,4.00f,5.38f,4.00f);p.lineTo(18.62f,4.00f);p.quadTo(19.19f,4.00f,19.60f,4.40f);p.quadTo(20.00f,4.81f,20.00f,5.38f);p.lineTo(20.00f,18.62f);p.quadTo(20.00f,19.19f,19.60f,19.60f);p.quadTo(19.19f,20.00f,18.62f,20.00f);p.lineTo(5.38f,20.00f);p.close();p.moveTo(5.38f,19.23f);p.lineTo(18.62f,19.23f);p.quadTo(18.85f,19.23f,19.04f,19.04f);p.quadTo(19.23f,18.85f,19.23f,18.62f);p.lineTo(19.23f,5.38f);p.quadTo(19.23f,5.15f,19.04f,4.96f);p.quadTo(18.85f,4.77f,18.62f,4.77f);p.lineTo(5.38f,4.77f);p.quadTo(5.15f,4.77f,4.96f,4.96f);p.quadTo(4.77f,5.15f,4.77f,5.38f);p.lineTo(4.77f,18.62f);p.quadTo(4.77f,18.85f,4.96f,19.04f);p.quadTo(5.15f,19.23f,5.38f,19.23f);p.close();p.moveTo(4.77f,19.23f);p.lineTo(4.77f,4.77f);p.lineTo(4.77f,19.23f);p.close();p.moveTo(8.15f,16.54f);p.lineTo(16.03f,16.54f);p.quadTo(16.23f,16.54f,16.32f,16.35f);p.quadTo(16.42f,16.16f,16.29f,15.97f);p.lineTo(14.19f,13.17f);p.quadTo(14.09f,13.02f,13.92f,13.02f);p.quadTo(13.76f,13.02f,13.65f,13.17f);p.lineTo(11.17f,16.24f);p.lineTo(9.66f,14.39f);p.quadTo(9.56f,14.26f,9.39f,14.26f);p.quadTo(9.23f,14.26f,9.12f,14.41f);p.lineTo(7.89f,15.97f);p.quadTo(7.76f,16.16f,7.86f,16.35f);p.quadTo(7.95f,16.54f,8.15f,16.54f);p.close(); return true; }
        if (name.equals("laser")) { p.moveTo(7.04f,12.28f);p.quadTo(6.93f,12.38f,6.76f,12.38f);p.lineTo(2.62f,12.38f);p.quadTo(2.44f,12.38f,2.34f,12.28f);p.quadTo(2.23f,12.17f,2.23f,12.00f);p.lineTo(2.34f,11.72f);p.quadTo(2.44f,11.62f,2.62f,11.62f);p.lineTo(6.76f,11.62f);p.quadTo(6.93f,11.62f,7.04f,11.72f);p.quadTo(7.15f,11.83f,7.15f,12.00f);p.lineTo(7.04f,12.28f);p.close();p.moveTo(8.53f,8.53f);p.quadTo(8.40f,8.66f,8.26f,8.66f);p.lineTo(7.98f,8.53f);p.lineTo(6.78f,7.33f);p.quadTo(6.67f,7.22f,6.67f,7.07f);p.quadTo(6.67f,6.91f,6.78f,6.78f);p.quadTo(6.91f,6.67f,7.06f,6.67f);p.lineTo(7.33f,6.78f);p.lineTo(8.53f,7.98f);p.quadTo(8.64f,8.09f,8.65f,8.25f);p.quadTo(8.66f,8.40f,8.53f,8.53f);p.close();p.moveTo(11.62f,6.76f);p.lineTo(11.62f,2.62f);p.quadTo(11.62f,2.44f,11.72f,2.34f);p.quadTo(11.83f,2.23f,12.00f,2.23f);p.lineTo(12.28f,2.34f);p.quadTo(12.38f,2.44f,12.38f,2.62f);p.lineTo(12.38f,6.76f);p.quadTo(12.38f,6.93f,12.28f,7.04f);p.quadTo(12.17f,7.15f,12.00f,7.15f);p.lineTo(11.72f,7.04f);p.quadTo(11.62f,6.93f,11.62f,6.76f);p.close();p.moveTo(15.47f,8.53f);p.quadTo(15.34f,8.40f,15.34f,8.26f);p.lineTo(15.47f,7.98f);p.lineTo(16.67f,6.78f);p.quadTo(16.78f,6.67f,16.93f,6.67f);p.quadTo(17.09f,6.67f,17.22f,6.78f);p.quadTo(17.33f,6.91f,17.33f,7.06f);p.lineTo(17.22f,7.33f);p.lineTo(16.02f,8.53f);p.quadTo(15.91f,8.64f,15.75f,8.65f);p.quadTo(15.60f,8.66f,15.47f,8.53f);p.close();p.moveTo(16.96f,11.72f);p.quadTo(17.07f,11.62f,17.24f,11.62f);p.lineTo(21.38f,11.62f);p.quadTo(21.56f,11.62f,21.66f,11.72f);p.quadTo(21.77f,11.83f,21.77f,12.00f);p.lineTo(21.66f,12.28f);p.quadTo(21.56f,12.38f,21.38f,12.38f);p.lineTo(17.24f,12.38f);p.quadTo(17.07f,12.38f,16.96f,12.28f);p.quadTo(16.85f,12.17f,16.85f,12.00f);p.lineTo(16.96f,11.72f);p.close();p.moveTo(10.72f,13.28f);p.quadTo(10.20f,12.77f,10.20f,12.00f);p.lineTo(10.72f,10.72f);p.quadTo(11.23f,10.20f,12.00f,10.20f);p.lineTo(13.28f,10.72f);p.quadTo(13.80f,11.23f,13.80f,12.00f);p.lineTo(13.28f,13.28f);p.quadTo(12.77f,13.80f,12.00f,13.80f);p.lineTo(10.72f,13.28f);p.close();p.moveTo(15.47f,15.47f);p.quadTo(15.60f,15.34f,15.74f,15.34f);p.lineTo(16.02f,15.47f);p.lineTo(17.27f,16.72f);p.quadTo(17.38f,16.83f,17.39f,16.98f);p.quadTo(17.40f,17.14f,17.27f,17.27f);p.quadTo(17.14f,17.40f,16.99f,17.40f);p.quadTo(16.85f,17.40f,16.72f,17.27f);p.lineTo(15.47f,16.02f);p.quadTo(15.36f,15.91f,15.35f,15.75f);p.quadTo(15.34f,15.60f,15.47f,15.47f);p.close();p.moveTo(8.53f,15.47f);p.quadTo(8.66f,15.60f,8.66f,15.74f);p.lineTo(8.53f,16.02f);p.lineTo(7.28f,17.27f);p.quadTo(7.17f,17.38f,7.02f,17.39f);p.quadTo(6.86f,17.40f,6.73f,17.27f);p.quadTo(6.60f,17.14f,6.60f,16.99f);p.quadTo(6.60f,16.85f,6.73f,16.72f);p.lineTo(7.98f,15.47f);p.quadTo(8.09f,15.36f,8.25f,15.35f);p.quadTo(8.40f,15.34f,8.53f,15.47f);p.close();p.moveTo(12.28f,16.96f);p.quadTo(12.38f,17.07f,12.38f,17.24f);p.lineTo(12.38f,21.38f);p.quadTo(12.38f,21.56f,12.28f,21.66f);p.quadTo(12.17f,21.77f,12.00f,21.77f);p.lineTo(11.72f,21.66f);p.quadTo(11.62f,21.56f,11.62f,21.38f);p.lineTo(11.62f,17.24f);p.quadTo(11.62f,17.07f,11.72f,16.96f);p.quadTo(11.83f,16.85f,12.00f,16.85f);p.lineTo(12.28f,16.96f);p.close(); return true; }
        if (name.equals("left")) { p.moveTo(17.53f,12.38f);p.lineTo(5.38f,12.38f);p.quadTo(5.21f,12.38f,5.11f,12.28f);p.quadTo(5.00f,12.17f,5.00f,12.00f);p.quadTo(5.00f,11.83f,5.11f,11.72f);p.quadTo(5.21f,11.62f,5.38f,11.62f);p.lineTo(17.53f,11.62f);p.lineTo(11.72f,5.83f);p.quadTo(11.63f,5.71f,11.62f,5.56f);p.quadTo(11.60f,5.40f,11.72f,5.28f);p.quadTo(11.85f,5.15f,12.00f,5.15f);p.lineTo(12.28f,5.27f);p.lineTo(18.52f,11.52f);p.quadTo(18.62f,11.62f,18.68f,11.74f);p.quadTo(18.74f,11.86f,18.74f,12.00f);p.quadTo(18.74f,12.15f,18.68f,12.27f);p.quadTo(18.62f,12.38f,18.52f,12.48f);p.lineTo(12.28f,18.73f);p.quadTo(12.17f,18.83f,12.01f,18.84f);p.quadTo(11.86f,18.85f,11.72f,18.73f);p.quadTo(11.60f,18.59f,11.60f,18.45f);p.quadTo(11.60f,18.30f,11.72f,18.19f);p.lineTo(17.53f,12.38f);p.close(); return true; }
        if (name.equals("lessons")) { p.moveTo(9.73f,13.27f);p.lineTo(13.18f,13.27f);p.quadTo(13.35f,13.27f,13.46f,13.16f);p.quadTo(13.57f,13.05f,13.57f,12.88f);p.quadTo(13.57f,12.71f,13.46f,12.61f);p.quadTo(13.35f,12.50f,13.18f,12.50f);p.lineTo(9.73f,12.50f);p.quadTo(9.56f,12.50f,9.45f,12.61f);p.quadTo(9.34f,12.72f,9.34f,12.89f);p.quadTo(9.34f,13.06f,9.45f,13.16f);p.quadTo(9.56f,13.27f,9.73f,13.27f);p.close();p.moveTo(9.73f,10.62f);p.lineTo(16.78f,10.62f);p.quadTo(16.94f,10.62f,17.05f,10.50f);p.quadTo(17.16f,10.39f,17.16f,10.23f);p.quadTo(17.16f,10.06f,17.05f,9.95f);p.quadTo(16.94f,9.85f,16.78f,9.85f);p.lineTo(9.73f,9.85f);p.quadTo(9.56f,9.85f,9.45f,9.96f);p.quadTo(9.34f,10.07f,9.34f,10.24f);p.quadTo(9.34f,10.40f,9.45f,10.51f);p.quadTo(9.56f,10.62f,9.73f,10.62f);p.close();p.moveTo(9.73f,7.96f);p.lineTo(16.78f,7.96f);p.quadTo(16.94f,7.96f,17.05f,7.85f);p.quadTo(17.16f,7.74f,17.16f,7.57f);p.quadTo(17.16f,7.41f,17.05f,7.30f);p.quadTo(16.94f,7.19f,16.78f,7.19f);p.lineTo(9.73f,7.19f);p.quadTo(9.56f,7.19f,9.45f,7.30f);p.quadTo(9.34f,7.42f,9.34f,7.58f);p.quadTo(9.34f,7.75f,9.45f,7.85f);p.quadTo(9.56f,7.96f,9.73f,7.96f);p.close();p.moveTo(7.42f,17.46f);p.quadTo(6.85f,17.46f,6.44f,17.06f);p.quadTo(6.04f,16.65f,6.04f,16.08f);p.lineTo(6.04f,4.38f);p.quadTo(6.04f,3.81f,6.44f,3.40f);p.quadTo(6.85f,3.00f,7.42f,3.00f);p.lineTo(19.12f,3.00f);p.quadTo(19.69f,3.00f,20.10f,3.40f);p.quadTo(20.50f,3.81f,20.50f,4.38f);p.lineTo(20.50f,16.08f);p.quadTo(20.50f,16.65f,20.10f,17.06f);p.quadTo(19.69f,17.46f,19.12f,17.46f);p.lineTo(7.42f,17.46f);p.close();p.moveTo(7.42f,16.69f);p.lineTo(19.12f,16.69f);p.quadTo(19.35f,16.69f,19.54f,16.50f);p.quadTo(19.73f,16.31f,19.73f,16.08f);p.lineTo(19.73f,4.38f);p.quadTo(19.73f,4.15f,19.54f,3.96f);p.quadTo(19.35f,3.77f,19.12f,3.77f);p.lineTo(7.42f,3.77f);p.quadTo(7.19f,3.77f,7.00f,3.96f);p.quadTo(6.81f,4.15f,6.81f,4.38f);p.lineTo(6.81f,16.08f);p.quadTo(6.81f,16.31f,7.00f,16.50f);p.quadTo(7.19f,16.69f,7.42f,16.69f);p.close();p.moveTo(4.88f,20.00f);p.quadTo(4.31f,20.00f,3.90f,19.60f);p.quadTo(3.50f,19.19f,3.50f,18.62f);p.lineTo(3.50f,6.54f);p.quadTo(3.50f,6.37f,3.61f,6.26f);p.quadTo(3.72f,6.15f,3.89f,6.15f);p.quadTo(4.06f,6.15f,4.16f,6.26f);p.quadTo(4.27f,6.37f,4.27f,6.54f);p.lineTo(4.27f,18.62f);p.quadTo(4.27f,18.85f,4.46f,19.04f);p.quadTo(4.65f,19.23f,4.88f,19.23f);p.lineTo(16.96f,19.23f);p.quadTo(17.13f,19.23f,17.24f,19.34f);p.quadTo(17.35f,19.45f,17.35f,19.62f);p.quadTo(17.35f,19.79f,17.24f,19.89f);p.quadTo(17.13f,20.00f,16.96f,20.00f);p.lineTo(4.88f,20.00f);p.close();p.moveTo(6.81f,3.77f);p.lineTo(6.81f,16.69f);p.lineTo(6.81f,3.77f);p.close(); return true; }
        if (name.equals("link")) { p.moveTo(7.08f,16.08f);p.quadTo(5.38f,16.08f,4.19f,14.88f);p.quadTo(3.00f,13.69f,3.00f,12.00f);p.lineTo(4.19f,9.12f);p.quadTo(5.38f,7.92f,7.08f,7.92f);p.lineTo(10.35f,7.92f);p.quadTo(10.51f,7.92f,10.62f,8.03f);p.quadTo(10.73f,8.15f,10.73f,8.31f);p.quadTo(10.73f,8.48f,10.62f,8.59f);p.quadTo(10.51f,8.69f,10.35f,8.69f);p.lineTo(7.07f,8.69f);p.quadTo(5.70f,8.69f,4.73f,9.65f);p.quadTo(3.77f,10.62f,3.77f,11.99f);p.quadTo(3.77f,13.37f,4.73f,14.34f);p.quadTo(5.70f,15.31f,7.07f,15.31f);p.lineTo(10.35f,15.31f);p.quadTo(10.51f,15.31f,10.62f,15.42f);p.quadTo(10.73f,15.53f,10.73f,15.70f);p.quadTo(10.73f,15.86f,10.62f,15.97f);p.quadTo(10.51f,16.08f,10.35f,16.08f);p.lineTo(7.08f,16.08f);p.close();p.moveTo(8.95f,12.38f);p.quadTo(8.79f,12.38f,8.68f,12.27f);p.quadTo(8.57f,12.16f,8.57f,11.99f);p.quadTo(8.57f,11.83f,8.68f,11.72f);p.quadTo(8.79f,11.62f,8.95f,11.62f);p.lineTo(15.07f,11.62f);p.quadTo(15.21f,11.62f,15.33f,11.73f);p.lineTo(15.45f,12.00f);p.quadTo(15.45f,12.17f,15.33f,12.28f);p.quadTo(15.21f,12.38f,15.07f,12.38f);p.lineTo(8.95f,12.38f);p.close();p.moveTo(13.65f,16.08f);p.quadTo(13.49f,16.08f,13.38f,15.97f);p.quadTo(13.27f,15.85f,13.27f,15.69f);p.quadTo(13.27f,15.52f,13.38f,15.41f);p.quadTo(13.49f,15.31f,13.65f,15.31f);p.lineTo(16.93f,15.31f);p.quadTo(18.30f,15.31f,19.27f,14.35f);p.quadTo(20.23f,13.38f,20.23f,12.01f);p.quadTo(20.23f,10.63f,19.27f,9.66f);p.quadTo(18.30f,8.69f,16.93f,8.69f);p.lineTo(13.65f,8.69f);p.quadTo(13.49f,8.69f,13.38f,8.58f);p.quadTo(13.27f,8.47f,13.27f,8.30f);p.quadTo(13.27f,8.14f,13.38f,8.03f);p.quadTo(13.49f,7.92f,13.65f,7.92f);p.lineTo(16.92f,7.92f);p.quadTo(18.61f,7.92f,19.81f,9.12f);p.quadTo(21.00f,10.31f,21.00f,12.00f);p.lineTo(19.81f,14.88f);p.quadTo(18.61f,16.08f,16.92f,16.08f);p.lineTo(13.65f,16.08f);p.close(); return true; }
        if (name.equals("marker")) { p.moveTo(13.72f,13.61f);p.lineTo(10.99f,10.89f);p.lineTo(5.85f,16.02f);p.quadTo(5.67f,16.19f,5.67f,16.44f);p.quadTo(5.67f,16.69f,5.85f,16.87f);p.lineTo(7.72f,18.74f);p.quadTo(7.90f,18.93f,8.15f,18.93f);p.lineTo(8.57f,18.74f);p.lineTo(13.72f,13.61f);p.close();p.moveTo(11.55f,10.34f);p.lineTo(14.27f,13.06f);p.lineTo(19.37f,7.96f);p.quadTo(19.54f,7.79f,19.54f,7.52f);p.quadTo(19.54f,7.25f,19.37f,7.08f);p.lineTo(17.53f,5.24f);p.quadTo(17.36f,5.07f,17.09f,5.07f);p.quadTo(16.82f,5.07f,16.64f,5.24f);p.lineTo(11.55f,10.34f);p.close();p.moveTo(10.72f,10.06f);p.lineTo(14.55f,13.89f);p.lineTo(9.23f,19.20f);p.quadTo(8.82f,19.62f,8.15f,19.62f);p.quadTo(7.49f,19.62f,7.05f,19.20f);p.lineTo(6.76f,18.89f);p.lineTo(5.83f,19.80f);p.quadTo(5.64f,20.00f,5.38f,20.12f);p.quadTo(5.11f,20.23f,4.83f,20.23f);p.lineTo(3.98f,20.23f);p.quadTo(3.77f,20.23f,3.69f,20.00f);p.quadTo(3.61f,19.77f,3.77f,19.62f);p.lineTo(5.62f,17.77f);p.lineTo(5.44f,17.57f);p.quadTo(4.97f,17.12f,4.97f,16.45f);p.quadTo(4.97f,15.79f,5.44f,15.32f);p.lineTo(10.72f,10.06f);p.close();p.moveTo(10.72f,10.06f);p.lineTo(16.14f,4.64f);p.quadTo(16.55f,4.23f,17.12f,4.23f);p.quadTo(17.70f,4.23f,18.10f,4.64f);p.lineTo(19.94f,6.47f);p.quadTo(20.35f,6.88f,20.34f,7.49f);p.quadTo(20.34f,8.09f,19.93f,8.50f);p.lineTo(14.55f,13.89f);p.lineTo(10.72f,10.06f);p.close(); return true; }
        if (name.equals("max")) { p.moveTo(4.69f,20.00f);p.quadTo(4.40f,20.00f,4.20f,19.80f);p.quadTo(4.00f,19.60f,4.00f,19.31f);p.lineTo(4.00f,13.62f);p.quadTo(4.00f,13.45f,4.11f,13.34f);p.quadTo(4.22f,13.23f,4.39f,13.23f);p.quadTo(4.56f,13.23f,4.66f,13.34f);p.quadTo(4.77f,13.45f,4.77f,13.62f);p.lineTo(4.77f,18.70f);p.lineTo(18.70f,4.77f);p.lineTo(13.62f,4.77f);p.quadTo(13.45f,4.77f,13.34f,4.66f);p.quadTo(13.23f,4.54f,13.23f,4.38f);p.quadTo(13.23f,4.21f,13.34f,4.11f);p.quadTo(13.45f,4.00f,13.62f,4.00f);p.lineTo(19.31f,4.00f);p.quadTo(19.60f,4.00f,19.80f,4.20f);p.quadTo(20.00f,4.40f,20.00f,4.69f);p.lineTo(20.00f,10.38f);p.quadTo(20.00f,10.55f,19.89f,10.66f);p.quadTo(19.78f,10.77f,19.61f,10.77f);p.quadTo(19.44f,10.77f,19.34f,10.66f);p.quadTo(19.23f,10.55f,19.23f,10.38f);p.lineTo(19.23f,5.30f);p.lineTo(5.30f,19.23f);p.lineTo(10.38f,19.23f);p.quadTo(10.55f,19.23f,10.66f,19.34f);p.quadTo(10.77f,19.46f,10.77f,19.62f);p.quadTo(10.77f,19.79f,10.66f,19.89f);p.quadTo(10.55f,20.00f,10.38f,20.00f);p.lineTo(4.69f,20.00f);p.close(); return true; }
        if (name.equals("mic")) { p.moveTo(10.73f,12.20f);p.quadTo(10.22f,11.67f,10.22f,10.89f);p.lineTo(10.22f,4.77f);p.quadTo(10.22f,4.04f,10.74f,3.52f);p.quadTo(11.25f,3.00f,12.00f,3.00f);p.lineTo(13.26f,3.52f);p.quadTo(13.78f,4.04f,13.78f,4.77f);p.lineTo(13.78f,10.89f);p.quadTo(13.78f,11.67f,13.27f,12.20f);p.quadTo(12.77f,12.73f,12.00f,12.73f);p.lineTo(10.73f,12.20f);p.close();p.moveTo(12.00f,7.88f);p.close();p.moveTo(11.62f,20.12f);p.lineTo(11.62f,16.83f);p.quadTo(9.41f,16.67f,7.80f,15.12f);p.quadTo(6.19f,13.58f,6.03f,11.30f);p.quadTo(6.00f,11.13f,6.11f,11.01f);p.lineTo(6.39f,10.89f);p.quadTo(6.56f,10.89f,6.67f,11.02f);p.lineTo(6.78f,11.32f);p.quadTo(6.97f,13.36f,8.47f,14.72f);p.quadTo(9.98f,16.07f,11.99f,16.07f);p.quadTo(14.04f,16.07f,15.54f,14.71f);p.quadTo(17.03f,13.34f,17.22f,11.32f);p.quadTo(17.23f,11.15f,17.34f,11.02f);p.lineTo(17.62f,10.89f);p.quadTo(17.79f,10.89f,17.89f,11.01f);p.quadTo(18.00f,11.13f,17.97f,11.30f);p.quadTo(17.81f,13.53f,16.21f,15.09f);p.quadTo(14.62f,16.65f,12.38f,16.83f);p.lineTo(12.38f,20.12f);p.quadTo(12.38f,20.28f,12.27f,20.39f);p.quadTo(12.16f,20.50f,12.00f,20.50f);p.quadTo(11.83f,20.50f,11.72f,20.39f);p.quadTo(11.62f,20.28f,11.62f,20.12f);p.close();p.moveTo(12.72f,11.65f);p.quadTo(13.01f,11.35f,13.01f,10.88f);p.lineTo(13.01f,4.77f);p.quadTo(13.01f,4.34f,12.72f,4.06f);p.quadTo(12.43f,3.77f,12.00f,3.77f);p.lineTo(11.28f,4.06f);p.quadTo(10.99f,4.34f,10.99f,4.77f);p.lineTo(10.99f,10.88f);p.quadTo(10.99f,11.35f,11.28f,11.65f);p.quadTo(11.57f,11.96f,12.00f,11.96f);p.lineTo(12.72f,11.65f);p.close(); return true; }
        if (name.equals("min")) { p.moveTo(6.38f,12.38f);p.quadTo(6.22f,12.38f,6.11f,12.27f);p.quadTo(6.00f,12.16f,6.00f,11.99f);p.quadTo(6.00f,11.83f,6.11f,11.72f);p.quadTo(6.22f,11.62f,6.38f,11.62f);p.lineTo(17.62f,11.62f);p.quadTo(17.78f,11.62f,17.89f,11.73f);p.quadTo(18.00f,11.84f,18.00f,12.01f);p.quadTo(18.00f,12.17f,17.89f,12.28f);p.quadTo(17.78f,12.38f,17.62f,12.38f);p.lineTo(6.38f,12.38f);p.close(); return true; }
        if (name.equals("more")) { p.moveTo(6.08f,12.62f);p.quadTo(5.82f,12.62f,5.64f,12.44f);p.quadTo(5.46f,12.26f,5.46f,12.00f);p.quadTo(5.46f,11.74f,5.65f,11.56f);p.lineTo(6.09f,11.38f);p.quadTo(6.35f,11.38f,6.54f,11.56f);p.quadTo(6.73f,11.74f,6.73f,12.00f);p.quadTo(6.73f,12.26f,6.54f,12.44f);p.lineTo(6.08f,12.62f);p.close();p.moveTo(12.00f,12.62f);p.quadTo(11.74f,12.62f,11.56f,12.44f);p.lineTo(11.38f,12.00f);p.quadTo(11.38f,11.74f,11.56f,11.56f);p.lineTo(12.00f,11.38f);p.quadTo(12.26f,11.38f,12.44f,11.56f);p.lineTo(12.62f,12.00f);p.quadTo(12.62f,12.26f,12.44f,12.44f);p.lineTo(12.00f,12.62f);p.close();p.moveTo(17.91f,12.62f);p.quadTo(17.65f,12.62f,17.46f,12.44f);p.quadTo(17.27f,12.26f,17.27f,12.00f);p.quadTo(17.27f,11.74f,17.46f,11.56f);p.lineTo(17.92f,11.38f);p.quadTo(18.18f,11.38f,18.36f,11.56f);p.quadTo(18.54f,11.74f,18.54f,12.00f);p.quadTo(18.54f,12.26f,18.35f,12.44f);p.lineTo(17.91f,12.62f);p.close(); return true; }
        if (name.equals("new")) { p.moveTo(11.65f,12.43f);p.lineTo(11.65f,16.12f);p.quadTo(11.65f,16.28f,11.76f,16.39f);p.quadTo(11.88f,16.50f,12.04f,16.50f);p.quadTo(12.21f,16.50f,12.31f,16.39f);p.quadTo(12.42f,16.28f,12.42f,16.12f);p.lineTo(12.42f,12.43f);p.lineTo(16.12f,12.43f);p.quadTo(16.28f,12.43f,16.39f,12.31f);p.quadTo(16.50f,12.20f,16.50f,12.04f);p.quadTo(16.50f,11.87f,16.39f,11.76f);p.quadTo(16.28f,11.66f,16.12f,11.66f);p.lineTo(12.42f,11.66f);p.lineTo(12.42f,7.88f);p.quadTo(12.42f,7.72f,12.31f,7.61f);p.quadTo(12.20f,7.50f,12.03f,7.50f);p.quadTo(11.87f,7.50f,11.76f,7.61f);p.quadTo(11.65f,7.72f,11.65f,7.88f);p.lineTo(11.65f,11.66f);p.lineTo(7.88f,11.66f);p.quadTo(7.72f,11.66f,7.61f,11.77f);p.quadTo(7.50f,11.88f,7.50f,12.05f);p.quadTo(7.50f,12.21f,7.61f,12.32f);p.quadTo(7.72f,12.43f,7.88f,12.43f);p.lineTo(11.65f,12.43f);p.close();p.moveTo(12.01f,21.00f);p.quadTo(10.13f,21.00f,8.50f,20.29f);p.lineTo(5.64f,18.36f);p.quadTo(4.42f,17.13f,3.71f,15.50f);p.quadTo(3.00f,13.87f,3.00f,12.00f);p.quadTo(3.00f,10.13f,3.71f,8.49f);p.quadTo(4.42f,6.85f,5.64f,5.63f);p.quadTo(6.87f,4.42f,8.50f,3.71f);p.quadTo(10.13f,3.00f,12.00f,3.00f);p.quadTo(13.87f,3.00f,15.51f,3.71f);p.quadTo(17.15f,4.42f,18.37f,5.63f);p.quadTo(19.58f,6.85f,20.29f,8.49f);p.quadTo(21.00f,10.13f,21.00f,11.99f);p.quadTo(21.00f,13.87f,20.29f,15.50f);p.lineTo(18.37f,18.35f);p.quadTo(17.15f,19.57f,15.51f,20.29f);p.quadTo(13.87f,21.00f,12.01f,21.00f);p.close();p.moveTo(12.00f,20.23f);p.quadTo(15.43f,20.23f,17.83f,17.83f);p.quadTo(20.23f,15.43f,20.23f,12.00f);p.quadTo(20.23f,8.57f,17.84f,6.17f);p.quadTo(15.45f,3.77f,12.00f,3.77f);p.quadTo(8.57f,3.77f,6.17f,6.16f);p.quadTo(3.77f,8.55f,3.77f,12.00f);p.quadTo(3.77f,15.43f,6.17f,17.83f);p.quadTo(8.57f,20.23f,12.00f,20.23f);p.close();p.moveTo(12.00f,12.00f);p.close(); return true; }
        if (name.equals("note")) { p.moveTo(5.38f,19.23f);p.lineTo(14.23f,19.23f);p.lineTo(14.23f,14.92f);p.quadTo(14.23f,14.62f,14.43f,14.43f);p.quadTo(14.62f,14.23f,14.92f,14.23f);p.lineTo(19.23f,14.23f);p.lineTo(19.23f,5.38f);p.quadTo(19.23f,5.12f,19.06f,4.94f);p.quadTo(18.88f,4.77f,18.62f,4.77f);p.lineTo(5.38f,4.77f);p.quadTo(5.12f,4.77f,4.94f,4.94f);p.quadTo(4.77f,5.12f,4.77f,5.38f);p.lineTo(4.77f,18.62f);p.quadTo(4.77f,18.88f,4.94f,19.06f);p.quadTo(5.12f,19.23f,5.38f,19.23f);p.close();p.moveTo(5.38f,20.00f);p.quadTo(4.82f,20.00f,4.41f,19.59f);p.quadTo(4.00f,19.18f,4.00f,18.62f);p.lineTo(4.00f,5.38f);p.quadTo(4.00f,4.82f,4.41f,4.41f);p.quadTo(4.82f,4.00f,5.38f,4.00f);p.lineTo(18.62f,4.00f);p.quadTo(19.18f,4.00f,19.59f,4.41f);p.quadTo(20.00f,4.82f,20.00f,5.38f);p.lineTo(20.00f,13.70f);p.quadTo(20.00f,13.99f,19.88f,14.26f);p.quadTo(19.77f,14.52f,19.59f,14.70f);p.lineTo(14.72f,19.57f);p.quadTo(14.52f,19.77f,14.26f,19.88f);p.quadTo(13.99f,20.00f,13.70f,20.00f);p.lineTo(5.38f,20.00f);p.close();p.moveTo(11.50f,13.23f);p.lineTo(8.50f,13.23f);p.quadTo(8.34f,13.23f,8.23f,13.12f);p.lineTo(8.12f,12.84f);p.quadTo(8.12f,12.68f,8.23f,12.57f);p.lineTo(8.50f,12.46f);p.lineTo(11.50f,12.46f);p.quadTo(11.66f,12.46f,11.77f,12.57f);p.lineTo(11.88f,12.85f);p.quadTo(11.88f,13.02f,11.77f,13.12f);p.lineTo(11.50f,13.23f);p.close();p.moveTo(15.50f,9.27f);p.lineTo(8.50f,9.27f);p.quadTo(8.34f,9.27f,8.23f,9.16f);p.lineTo(8.12f,8.88f);p.quadTo(8.12f,8.71f,8.23f,8.61f);p.lineTo(8.50f,8.50f);p.lineTo(15.50f,8.50f);p.quadTo(15.66f,8.50f,15.77f,8.61f);p.lineTo(15.88f,8.89f);p.quadTo(15.88f,9.06f,15.77f,9.16f);p.lineTo(15.50f,9.27f);p.close();p.moveTo(4.77f,19.23f);p.lineTo(4.77f,4.77f);p.lineTo(4.77f,19.23f);p.close(); return true; }
        if (name.equals("open")) { p.moveTo(4.27f,19.00f);p.quadTo(3.75f,19.00f,3.38f,18.62f);p.quadTo(3.00f,18.25f,3.00f,17.73f);p.lineTo(3.00f,6.38f);p.quadTo(3.00f,5.87f,3.43f,5.43f);p.quadTo(3.87f,5.00f,4.38f,5.00f);p.lineTo(9.27f,5.00f);p.quadTo(9.56f,5.00f,9.81f,5.12f);p.quadTo(10.06f,5.23f,10.27f,5.41f);p.lineTo(11.60f,6.77f);p.lineTo(20.44f,6.77f);p.quadTo(20.61f,6.77f,20.72f,6.88f);p.quadTo(20.83f,6.99f,20.83f,7.16f);p.quadTo(20.83f,7.33f,20.72f,7.43f);p.quadTo(20.61f,7.54f,20.44f,7.54f);p.lineTo(11.28f,7.54f);p.lineTo(9.51f,5.77f);p.lineTo(4.38f,5.77f);p.quadTo(4.12f,5.77f,3.94f,5.94f);p.quadTo(3.77f,6.12f,3.77f,6.38f);p.lineTo(3.77f,18.23f);p.quadTo(3.77f,17.96f,3.88f,18.03f);p.quadTo(3.98f,18.10f,4.15f,18.19f);p.lineTo(6.19f,10.70f);p.quadTo(6.34f,10.26f,6.70f,9.98f);p.quadTo(7.06f,9.69f,7.55f,9.69f);p.lineTo(21.04f,9.69f);p.quadTo(21.72f,9.69f,22.16f,10.24f);p.quadTo(22.59f,10.78f,22.39f,11.45f);p.lineTo(20.56f,18.06f);p.quadTo(20.43f,18.53f,20.09f,18.76f);p.quadTo(19.76f,19.00f,19.27f,19.00f);p.lineTo(4.27f,19.00f);p.close();p.moveTo(4.96f,18.23f);p.lineTo(19.26f,18.23f);p.quadTo(19.45f,18.23f,19.62f,18.12f);p.quadTo(19.78f,18.00f,19.86f,17.79f);p.lineTo(21.59f,11.25f);p.quadTo(21.69f,10.94f,21.49f,10.70f);p.quadTo(21.30f,10.46f,20.99f,10.46f);p.lineTo(7.52f,10.46f);p.quadTo(7.33f,10.46f,7.16f,10.58f);p.quadTo(6.98f,10.69f,6.92f,10.90f);p.lineTo(4.96f,18.23f);p.close();p.moveTo(3.77f,10.73f);p.lineTo(3.77f,5.77f);p.lineTo(3.77f,10.73f);p.close();p.moveTo(4.96f,18.23f);p.lineTo(6.92f,10.90f);p.quadTo(6.98f,10.69f,7.02f,10.58f);p.lineTo(7.06f,10.46f);p.lineTo(6.99f,10.70f);p.quadTo(6.92f,10.94f,6.83f,11.25f);p.lineTo(5.09f,17.79f);p.quadTo(5.04f,18.00f,5.00f,18.12f);p.lineTo(4.96f,18.23f);p.close(); return true; }
        if (name.equals("pages")) { p.moveTo(5.38f,20.00f);p.quadTo(4.81f,20.00f,4.40f,19.60f);p.quadTo(4.00f,19.19f,4.00f,18.62f);p.lineTo(4.00f,5.38f);p.quadTo(4.00f,4.81f,4.40f,4.40f);p.quadTo(4.81f,4.00f,5.38f,4.00f);p.lineTo(18.62f,4.00f);p.quadTo(19.19f,4.00f,19.60f,4.40f);p.quadTo(20.00f,4.81f,20.00f,5.38f);p.lineTo(20.00f,18.62f);p.quadTo(20.00f,19.19f,19.60f,19.60f);p.quadTo(19.19f,20.00f,18.62f,20.00f);p.lineTo(5.38f,20.00f);p.close();p.moveTo(5.38f,19.23f);p.lineTo(18.62f,19.23f);p.quadTo(18.85f,19.23f,19.04f,19.04f);p.quadTo(19.23f,18.85f,19.23f,18.62f);p.lineTo(19.23f,5.38f);p.quadTo(19.23f,5.15f,19.04f,4.96f);p.quadTo(18.85f,4.77f,18.62f,4.77f);p.lineTo(5.38f,4.77f);p.quadTo(5.15f,4.77f,4.96f,4.96f);p.quadTo(4.77f,5.15f,4.77f,5.38f);p.lineTo(4.77f,18.62f);p.quadTo(4.77f,18.85f,4.96f,19.04f);p.quadTo(5.15f,19.23f,5.38f,19.23f);p.close();p.moveTo(4.77f,4.77f);p.lineTo(4.77f,19.23f);p.lineTo(4.77f,4.77f);p.close();p.moveTo(12.00f,14.05f);p.lineTo(13.77f,15.15f);p.quadTo(13.97f,15.27f,14.16f,15.12f);p.quadTo(14.35f,14.97f,14.30f,14.74f);p.lineTo(13.82f,12.73f);p.lineTo(15.40f,11.38f);p.quadTo(15.58f,11.21f,15.49f,11.01f);p.quadTo(15.41f,10.80f,15.20f,10.77f);p.lineTo(13.13f,10.59f);p.lineTo(12.33f,8.71f);p.quadTo(12.24f,8.50f,12.00f,8.50f);p.lineTo(11.67f,8.71f);p.lineTo(10.87f,10.59f);p.lineTo(8.80f,10.77f);p.quadTo(8.59f,10.80f,8.51f,11.01f);p.quadTo(8.42f,11.21f,8.60f,11.38f);p.lineTo(10.18f,12.73f);p.lineTo(9.70f,14.74f);p.quadTo(9.65f,14.97f,9.84f,15.12f);p.quadTo(10.03f,15.27f,10.23f,15.15f);p.lineTo(12.00f,14.05f);p.close(); return true; }
        if (name.equals("paper")) { p.moveTo(8.88f,17.38f);p.lineTo(15.12f,17.38f);p.quadTo(15.29f,17.38f,15.40f,17.27f);p.quadTo(15.51f,17.16f,15.51f,17.00f);p.quadTo(15.51f,16.83f,15.40f,16.72f);p.quadTo(15.29f,16.62f,15.12f,16.62f);p.lineTo(8.88f,16.62f);p.quadTo(8.71f,16.62f,8.60f,16.73f);p.quadTo(8.49f,16.84f,8.49f,17.00f);p.quadTo(8.49f,17.17f,8.60f,17.28f);p.quadTo(8.71f,17.38f,8.88f,17.38f);p.close();p.moveTo(8.88f,13.27f);p.lineTo(15.12f,13.27f);p.quadTo(15.29f,13.27f,15.40f,13.16f);p.quadTo(15.51f,13.05f,15.51f,12.88f);p.quadTo(15.51f,12.71f,15.40f,12.61f);p.quadTo(15.29f,12.50f,15.12f,12.50f);p.lineTo(8.88f,12.50f);p.quadTo(8.71f,12.50f,8.60f,12.61f);p.quadTo(8.49f,12.72f,8.49f,12.89f);p.quadTo(8.49f,13.06f,8.60f,13.16f);p.quadTo(8.71f,13.27f,8.88f,13.27f);p.close();p.moveTo(6.38f,21.00f);p.quadTo(5.81f,21.00f,5.40f,20.60f);p.quadTo(5.00f,20.19f,5.00f,19.62f);p.lineTo(5.00f,4.38f);p.quadTo(5.00f,3.81f,5.40f,3.40f);p.quadTo(5.81f,3.00f,6.38f,3.00f);p.lineTo(14.17f,3.00f);p.quadTo(14.46f,3.00f,14.71f,3.12f);p.quadTo(14.97f,3.23f,15.17f,3.41f);p.lineTo(18.59f,6.83f);p.quadTo(18.77f,7.03f,18.88f,7.29f);p.quadTo(19.00f,7.54f,19.00f,7.83f);p.lineTo(19.00f,19.62f);p.quadTo(19.00f,20.19f,18.60f,20.60f);p.quadTo(18.19f,21.00f,17.62f,21.00f);p.lineTo(6.38f,21.00f);p.close();p.moveTo(14.35f,6.92f);p.lineTo(14.35f,3.77f);p.lineTo(6.38f,3.77f);p.quadTo(6.15f,3.77f,5.96f,3.96f);p.quadTo(5.77f,4.15f,5.77f,4.38f);p.lineTo(5.77f,19.62f);p.quadTo(5.77f,19.85f,5.96f,20.04f);p.quadTo(6.15f,20.23f,6.38f,20.23f);p.lineTo(17.62f,20.23f);p.quadTo(17.85f,20.23f,18.04f,20.04f);p.quadTo(18.23f,19.85f,18.23f,19.62f);p.lineTo(18.23f,7.61f);p.lineTo(15.04f,7.61f);p.quadTo(14.76f,7.61f,14.56f,7.41f);p.quadTo(14.35f,7.20f,14.35f,6.92f);p.close();p.moveTo(5.77f,3.77f);p.lineTo(5.77f,7.61f);p.lineTo(5.77f,3.77f);p.lineTo(5.77f,20.23f);p.lineTo(5.77f,3.77f);p.close(); return true; }
        if (name.equals("pdf")) { p.moveTo(9.05f,10.69f);p.lineTo(10.38f,10.69f);p.quadTo(10.69f,10.69f,10.90f,10.48f);p.quadTo(11.11f,10.27f,11.11f,9.96f);p.lineTo(11.11f,8.62f);p.quadTo(11.11f,8.31f,10.90f,8.10f);p.quadTo(10.69f,7.89f,10.38f,7.89f);p.lineTo(8.68f,7.89f);p.quadTo(8.54f,7.89f,8.43f,7.99f);p.quadTo(8.31f,8.10f,8.31f,8.27f);p.lineTo(8.31f,12.35f);p.quadTo(8.31f,12.51f,8.42f,12.62f);p.quadTo(8.53f,12.73f,8.69f,12.73f);p.quadTo(8.85f,12.73f,8.95f,12.62f);p.quadTo(9.05f,12.51f,9.05f,12.35f);p.lineTo(9.05f,10.69f);p.close();p.moveTo(9.05f,9.96f);p.lineTo(9.05f,8.62f);p.lineTo(10.38f,8.62f);p.lineTo(10.38f,9.96f);p.lineTo(9.05f,9.96f);p.close();p.moveTo(14.16f,12.72f);p.quadTo(14.48f,12.72f,14.68f,12.51f);p.quadTo(14.89f,12.29f,14.89f,11.99f);p.lineTo(14.89f,8.62f);p.quadTo(14.89f,8.31f,14.68f,8.10f);p.quadTo(14.48f,7.89f,14.16f,7.89f);p.lineTo(12.56f,7.89f);p.quadTo(12.42f,7.89f,12.31f,7.99f);p.quadTo(12.19f,8.10f,12.19f,8.27f);p.lineTo(12.19f,12.34f);p.quadTo(12.19f,12.51f,12.30f,12.62f);p.quadTo(12.41f,12.73f,12.57f,12.73f);p.lineTo(14.16f,12.73f);p.close();p.moveTo(12.93f,11.99f);p.lineTo(12.93f,8.62f);p.lineTo(14.16f,8.62f);p.lineTo(14.16f,11.99f);p.lineTo(12.93f,11.99f);p.close();p.moveTo(16.97f,10.69f);p.lineTo(18.11f,10.69f);p.quadTo(18.28f,10.69f,18.37f,10.58f);p.quadTo(18.47f,10.47f,18.47f,10.31f);p.quadTo(18.47f,10.15f,18.37f,10.05f);p.quadTo(18.28f,9.96f,18.11f,9.96f);p.lineTo(16.97f,9.96f);p.lineTo(16.97f,8.62f);p.lineTo(18.11f,8.62f);p.quadTo(18.28f,8.62f,18.37f,8.51f);p.quadTo(18.47f,8.40f,18.47f,8.25f);p.quadTo(18.47f,8.10f,18.37f,7.99f);p.quadTo(18.28f,7.89f,18.11f,7.89f);p.lineTo(16.61f,7.89f);p.quadTo(16.45f,7.89f,16.34f,7.99f);p.lineTo(16.23f,8.27f);p.lineTo(16.23f,12.35f);p.quadTo(16.23f,12.51f,16.34f,12.62f);p.quadTo(16.45f,12.72f,16.61f,12.72f);p.quadTo(16.77f,12.72f,16.87f,12.62f);p.quadTo(16.97f,12.51f,16.97f,12.35f);p.lineTo(16.97f,10.69f);p.close();p.moveTo(7.42f,17.46f);p.quadTo(6.85f,17.46f,6.44f,17.06f);p.quadTo(6.04f,16.65f,6.04f,16.08f);p.lineTo(6.04f,4.38f);p.quadTo(6.04f,3.81f,6.44f,3.40f);p.quadTo(6.85f,3.00f,7.42f,3.00f);p.lineTo(19.12f,3.00f);p.quadTo(19.69f,3.00f,20.10f,3.40f);p.quadTo(20.50f,3.81f,20.50f,4.38f);p.lineTo(20.50f,16.08f);p.quadTo(20.50f,16.65f,20.10f,17.06f);p.quadTo(19.69f,17.46f,19.12f,17.46f);p.lineTo(7.42f,17.46f);p.close();p.moveTo(7.42f,16.69f);p.lineTo(19.12f,16.69f);p.quadTo(19.35f,16.69f,19.54f,16.50f);p.quadTo(19.73f,16.31f,19.73f,16.08f);p.lineTo(19.73f,4.38f);p.quadTo(19.73f,4.15f,19.54f,3.96f);p.quadTo(19.35f,3.77f,19.12f,3.77f);p.lineTo(7.42f,3.77f);p.quadTo(7.19f,3.77f,7.00f,3.96f);p.quadTo(6.81f,4.15f,6.81f,4.38f);p.lineTo(6.81f,16.08f);p.quadTo(6.81f,16.31f,7.00f,16.50f);p.quadTo(7.19f,16.69f,7.42f,16.69f);p.close();p.moveTo(4.88f,20.00f);p.quadTo(4.31f,20.00f,3.90f,19.60f);p.quadTo(3.50f,19.19f,3.50f,18.62f);p.lineTo(3.50f,6.54f);p.quadTo(3.50f,6.37f,3.61f,6.26f);p.quadTo(3.72f,6.15f,3.89f,6.15f);p.quadTo(4.06f,6.15f,4.16f,6.26f);p.quadTo(4.27f,6.37f,4.27f,6.54f);p.lineTo(4.27f,18.62f);p.quadTo(4.27f,18.85f,4.46f,19.04f);p.quadTo(4.65f,19.23f,4.88f,19.23f);p.lineTo(16.96f,19.23f);p.quadTo(17.13f,19.23f,17.24f,19.34f);p.quadTo(17.35f,19.45f,17.35f,19.62f);p.quadTo(17.35f,19.79f,17.24f,19.89f);p.quadTo(17.13f,20.00f,16.96f,20.00f);p.lineTo(4.88f,20.00f);p.close();p.moveTo(6.81f,3.77f);p.lineTo(6.81f,16.69f);p.lineTo(6.81f,3.77f);p.close(); return true; }
        if (name.equals("pen")) { p.moveTo(4.77f,19.23f);p.lineTo(5.72f,19.23f);p.lineTo(17.34f,7.61f);p.lineTo(16.40f,6.66f);p.lineTo(4.77f,18.28f);p.lineTo(4.77f,19.23f);p.close();p.moveTo(4.69f,20.00f);p.quadTo(4.39f,20.00f,4.20f,19.80f);p.quadTo(4.00f,19.61f,4.00f,19.31f);p.lineTo(4.00f,18.54f);p.quadTo(4.00f,18.25f,4.12f,17.99f);p.quadTo(4.23f,17.72f,4.43f,17.54f);p.lineTo(17.72f,4.22f);p.quadTo(17.83f,4.14f,17.98f,4.07f);p.quadTo(18.12f,4.01f,18.28f,4.01f);p.quadTo(18.44f,4.01f,18.57f,4.06f);p.quadTo(18.71f,4.12f,18.84f,4.22f);p.lineTo(19.79f,5.17f);p.quadTo(19.90f,5.28f,19.95f,5.42f);p.quadTo(20.00f,5.57f,20.00f,5.72f);p.quadTo(20.00f,5.88f,19.94f,6.02f);p.quadTo(19.87f,6.17f,19.79f,6.28f);p.lineTo(6.46f,19.57f);p.quadTo(6.28f,19.77f,6.01f,19.88f);p.quadTo(5.75f,20.00f,5.46f,20.00f);p.lineTo(4.69f,20.00f);p.close();p.moveTo(19.24f,5.71f);p.lineTo(18.30f,4.78f);p.lineTo(19.24f,5.71f);p.close();p.moveTo(16.88f,7.14f);p.lineTo(16.40f,6.66f);p.lineTo(17.34f,7.61f);p.lineTo(16.88f,7.14f);p.close(); return true; }
        if (name.equals("pin")) { p.moveTo(4.38f,19.00f);p.quadTo(3.81f,19.00f,3.40f,18.60f);p.quadTo(3.00f,18.19f,3.00f,17.62f);p.lineTo(3.00f,6.38f);p.quadTo(3.00f,5.81f,3.40f,5.40f);p.quadTo(3.81f,5.00f,4.38f,5.00f);p.lineTo(19.62f,5.00f);p.quadTo(20.19f,5.00f,20.60f,5.40f);p.quadTo(21.00f,5.81f,21.00f,6.38f);p.lineTo(21.00f,17.62f);p.quadTo(21.00f,18.19f,20.60f,18.60f);p.quadTo(20.19f,19.00f,19.62f,19.00f);p.lineTo(4.38f,19.00f);p.close();p.moveTo(4.38f,18.23f);p.lineTo(19.62f,18.23f);p.quadTo(19.88f,18.23f,20.06f,18.06f);p.quadTo(20.23f,17.88f,20.23f,17.62f);p.lineTo(20.23f,6.38f);p.quadTo(20.23f,6.12f,20.06f,5.94f);p.quadTo(19.88f,5.77f,19.62f,5.77f);p.lineTo(4.38f,5.77f);p.quadTo(4.12f,5.77f,3.94f,5.94f);p.quadTo(3.77f,6.12f,3.77f,6.38f);p.lineTo(3.77f,17.62f);p.quadTo(3.77f,17.88f,3.94f,18.06f);p.quadTo(4.12f,18.23f,4.38f,18.23f);p.close();p.moveTo(3.77f,18.23f);p.lineTo(3.77f,5.77f);p.lineTo(3.77f,18.23f);p.close();p.moveTo(7.15f,14.85f);p.quadTo(7.26f,14.74f,7.26f,14.57f);p.lineTo(7.26f,9.48f);p.quadTo(7.26f,9.30f,7.13f,9.17f);p.quadTo(7.00f,9.04f,6.82f,9.04f);p.quadTo(6.72f,9.04f,6.65f,9.07f);p.quadTo(6.59f,9.09f,6.51f,9.14f);p.lineTo(5.27f,9.99f);p.quadTo(5.13f,10.08f,5.10f,10.23f);p.quadTo(5.07f,10.38f,5.18f,10.51f);p.quadTo(5.24f,10.63f,5.41f,10.66f);p.quadTo(5.57f,10.69f,5.68f,10.62f);p.lineTo(6.50f,10.05f);p.lineTo(6.50f,14.57f);p.quadTo(6.50f,14.74f,6.61f,14.85f);p.quadTo(6.72f,14.96f,6.88f,14.96f);p.quadTo(7.04f,14.96f,7.15f,14.85f);p.close();p.moveTo(10.11f,14.96f);p.lineTo(13.04f,14.96f);p.quadTo(13.20f,14.96f,13.31f,14.85f);p.quadTo(13.42f,14.74f,13.42f,14.58f);p.quadTo(13.42f,14.42f,13.31f,14.31f);p.quadTo(13.20f,14.20f,13.04f,14.20f);p.lineTo(10.73f,14.20f);p.lineTo(10.75f,14.11f);p.quadTo(11.12f,13.81f,11.53f,13.43f);p.quadTo(11.93f,13.05f,12.35f,12.59f);p.quadTo(12.80f,12.13f,13.02f,11.70f);p.quadTo(13.24f,11.28f,13.24f,10.71f);p.quadTo(13.24f,9.99f,12.75f,9.51f);p.quadTo(12.26f,9.04f,11.48f,9.04f);p.quadTo(10.98f,9.04f,10.56f,9.25f);p.lineTo(9.86f,9.84f);p.quadTo(9.77f,9.95f,9.83f,10.11f);p.quadTo(9.88f,10.27f,10.05f,10.34f);p.quadTo(10.19f,10.41f,10.35f,10.37f);p.quadTo(10.51f,10.33f,10.63f,10.20f);p.quadTo(10.80f,10.04f,11.02f,9.93f);p.quadTo(11.24f,9.82f,11.48f,9.82f);p.quadTo(11.95f,9.82f,12.22f,10.08f);p.quadTo(12.49f,10.34f,12.49f,10.75f);p.quadTo(12.49f,11.15f,12.31f,11.44f);p.quadTo(12.12f,11.73f,11.72f,12.13f);p.quadTo(11.38f,12.48f,11.13f,12.74f);p.quadTo(10.87f,13.00f,10.64f,13.22f);p.lineTo(9.80f,13.99f);p.quadTo(9.77f,14.02f,9.67f,14.30f);p.lineTo(9.67f,14.54f);p.quadTo(9.67f,14.72f,9.79f,14.84f);p.quadTo(9.92f,14.96f,10.11f,14.96f);p.close();p.moveTo(17.16f,14.96f);p.quadTo(17.96f,14.96f,18.48f,14.52f);p.quadTo(19.00f,14.08f,19.00f,13.27f);p.quadTo(19.00f,12.65f,18.69f,12.28f);p.quadTo(18.37f,11.91f,17.83f,11.85f);p.lineTo(17.83f,11.82f);p.quadTo(18.32f,11.74f,18.56f,11.43f);p.quadTo(18.80f,11.12f,18.80f,10.59f);p.quadTo(18.80f,9.88f,18.33f,9.46f);p.quadTo(17.87f,9.04f,17.13f,9.04f);p.quadTo(16.59f,9.04f,16.22f,9.27f);p.quadTo(15.85f,9.50f,15.62f,9.80f);p.quadTo(15.52f,9.90f,15.56f,10.03f);p.quadTo(15.60f,10.17f,15.74f,10.25f);p.quadTo(15.88f,10.31f,16.03f,10.29f);p.lineTo(16.29f,10.17f);p.quadTo(16.44f,10.01f,16.66f,9.91f);p.quadTo(16.87f,9.82f,17.13f,9.82f);p.quadTo(17.52f,9.82f,17.78f,10.05f);p.quadTo(18.04f,10.28f,18.04f,10.66f);p.quadTo(18.04f,11.08f,17.73f,11.30f);p.quadTo(17.42f,11.52f,16.95f,11.52f);p.quadTo(16.79f,11.52f,16.68f,11.63f);p.quadTo(16.57f,11.73f,16.57f,11.89f);p.quadTo(16.57f,12.06f,16.68f,12.17f);p.quadTo(16.79f,12.28f,16.95f,12.28f);p.quadTo(17.48f,12.28f,17.87f,12.53f);p.quadTo(18.25f,12.78f,18.25f,13.25f);p.quadTo(18.25f,13.68f,17.93f,13.97f);p.quadTo(17.61f,14.26f,17.16f,14.26f);p.quadTo(16.84f,14.26f,16.56f,14.12f);p.quadTo(16.27f,13.97f,16.07f,13.68f);p.quadTo(15.98f,13.57f,15.85f,13.52f);p.quadTo(15.72f,13.47f,15.58f,13.52f);p.quadTo(15.44f,13.57f,15.39f,13.70f);p.quadTo(15.33f,13.82f,15.39f,13.94f);p.quadTo(15.64f,14.42f,16.09f,14.69f);p.lineTo(17.16f,14.96f);p.close(); return true; }
        if (name.equals("plan")) { p.moveTo(5.38f,21.00f);p.quadTo(4.81f,21.00f,4.40f,20.60f);p.quadTo(4.00f,20.19f,4.00f,19.62f);p.lineTo(4.00f,6.15f);p.quadTo(4.00f,5.58f,4.40f,5.17f);p.quadTo(4.81f,4.77f,5.38f,4.77f);p.lineTo(7.45f,4.77f);p.lineTo(7.45f,3.22f);p.quadTo(7.45f,3.04f,7.57f,2.90f);p.quadTo(7.69f,2.77f,7.89f,2.77f);p.quadTo(8.08f,2.77f,8.21f,2.90f);p.quadTo(8.35f,3.04f,8.35f,3.22f);p.lineTo(8.35f,4.77f);p.lineTo(15.73f,4.77f);p.lineTo(15.73f,3.19f);p.quadTo(15.73f,3.00f,15.84f,2.88f);p.quadTo(15.95f,2.77f,16.14f,2.77f);p.quadTo(16.32f,2.77f,16.45f,2.89f);p.quadTo(16.57f,3.01f,16.57f,3.18f);p.lineTo(16.57f,4.77f);p.lineTo(18.62f,4.77f);p.quadTo(19.19f,4.77f,19.60f,5.17f);p.quadTo(20.00f,5.58f,20.00f,6.15f);p.lineTo(20.00f,19.62f);p.quadTo(20.00f,20.19f,19.60f,20.60f);p.quadTo(19.19f,21.00f,18.62f,21.00f);p.lineTo(5.38f,21.00f);p.close();p.moveTo(5.38f,20.23f);p.lineTo(18.62f,20.23f);p.quadTo(18.85f,20.23f,19.04f,20.04f);p.quadTo(19.23f,19.85f,19.23f,19.62f);p.lineTo(19.23f,10.50f);p.lineTo(4.77f,10.50f);p.lineTo(4.77f,19.62f);p.quadTo(4.77f,19.85f,4.96f,20.04f);p.quadTo(5.15f,20.23f,5.38f,20.23f);p.close();p.moveTo(4.77f,9.73f);p.lineTo(19.23f,9.73f);p.lineTo(19.23f,6.15f);p.quadTo(19.23f,5.92f,19.04f,5.73f);p.quadTo(18.85f,5.54f,18.62f,5.54f);p.lineTo(5.38f,5.54f);p.quadTo(5.15f,5.54f,4.96f,5.73f);p.quadTo(4.77f,5.92f,4.77f,6.15f);p.lineTo(4.77f,9.73f);p.close();p.moveTo(4.77f,9.73f);p.lineTo(4.77f,5.54f);p.lineTo(4.77f,9.73f);p.close();p.moveTo(7.88f,13.27f);p.quadTo(7.72f,13.27f,7.61f,13.16f);p.quadTo(7.50f,13.05f,7.50f,12.88f);p.quadTo(7.50f,12.71f,7.61f,12.61f);p.quadTo(7.72f,12.50f,7.88f,12.50f);p.lineTo(16.12f,12.50f);p.quadTo(16.28f,12.50f,16.39f,12.61f);p.quadTo(16.50f,12.72f,16.50f,12.89f);p.quadTo(16.50f,13.06f,16.39f,13.16f);p.quadTo(16.28f,13.27f,16.12f,13.27f);p.lineTo(7.88f,13.27f);p.close();p.moveTo(7.88f,17.50f);p.quadTo(7.72f,17.50f,7.61f,17.39f);p.quadTo(7.50f,17.28f,7.50f,17.11f);p.quadTo(7.50f,16.94f,7.61f,16.84f);p.quadTo(7.72f,16.73f,7.88f,16.73f);p.lineTo(13.11f,16.73f);p.quadTo(13.27f,16.73f,13.38f,16.84f);p.quadTo(13.49f,16.95f,13.49f,17.12f);p.quadTo(13.49f,17.29f,13.38f,17.39f);p.quadTo(13.27f,17.50f,13.11f,17.50f);p.lineTo(7.88f,17.50f);p.close(); return true; }
        if (name.equals("play")) { p.moveTo(9.00f,15.88f);p.lineTo(9.00f,8.05f);p.quadTo(9.00f,7.72f,9.21f,7.54f);p.lineTo(9.69f,7.36f);p.quadTo(9.77f,7.36f,9.87f,7.37f);p.quadTo(9.97f,7.39f,10.07f,7.44f);p.lineTo(16.23f,11.40f);p.quadTo(16.39f,11.50f,16.47f,11.64f);p.quadTo(16.56f,11.78f,16.56f,11.96f);p.quadTo(16.56f,12.14f,16.47f,12.28f);p.quadTo(16.39f,12.42f,16.23f,12.53f);p.lineTo(10.07f,16.49f);p.quadTo(9.97f,16.54f,9.87f,16.55f);p.quadTo(9.77f,16.57f,9.69f,16.57f);p.quadTo(9.41f,16.57f,9.21f,16.39f);p.lineTo(9.00f,15.88f);p.close();p.moveTo(9.77f,11.96f);p.close();p.moveTo(9.77f,15.74f);p.lineTo(15.74f,11.96f);p.lineTo(9.77f,8.19f);p.lineTo(9.77f,15.74f);p.close(); return true; }
        if (name.equals("plus")) { p.moveTo(11.62f,12.38f);p.lineTo(6.38f,12.38f);p.quadTo(6.22f,12.38f,6.11f,12.27f);p.quadTo(6.00f,12.16f,6.00f,11.99f);p.quadTo(6.00f,11.83f,6.11f,11.72f);p.quadTo(6.22f,11.62f,6.38f,11.62f);p.lineTo(11.62f,11.62f);p.lineTo(11.62f,6.38f);p.quadTo(11.62f,6.22f,11.73f,6.11f);p.quadTo(11.84f,6.00f,12.01f,6.00f);p.quadTo(12.17f,6.00f,12.28f,6.11f);p.quadTo(12.38f,6.22f,12.38f,6.38f);p.lineTo(12.38f,11.62f);p.lineTo(17.62f,11.62f);p.quadTo(17.78f,11.62f,17.89f,11.73f);p.quadTo(18.00f,11.84f,18.00f,12.01f);p.quadTo(18.00f,12.17f,17.89f,12.28f);p.quadTo(17.78f,12.38f,17.62f,12.38f);p.lineTo(12.38f,12.38f);p.lineTo(12.38f,17.62f);p.quadTo(12.38f,17.78f,12.27f,17.89f);p.quadTo(12.16f,18.00f,11.99f,18.00f);p.quadTo(11.83f,18.00f,11.72f,17.89f);p.quadTo(11.62f,17.78f,11.62f,17.62f);p.lineTo(11.62f,12.38f);p.close(); return true; }
        if (name.equals("record")) { p.moveTo(4.87f,19.00f);p.quadTo(4.29f,19.00f,3.88f,18.60f);p.quadTo(3.48f,18.19f,3.48f,17.62f);p.lineTo(3.48f,6.38f);p.quadTo(3.48f,5.81f,3.88f,5.40f);p.quadTo(4.29f,5.00f,4.87f,5.00f);p.lineTo(16.10f,5.00f);p.quadTo(16.67f,5.00f,17.08f,5.40f);p.quadTo(17.48f,5.81f,17.48f,6.38f);p.lineTo(17.48f,11.43f);p.lineTo(19.91f,9.01f);p.quadTo(20.06f,8.85f,20.29f,8.93f);p.quadTo(20.52f,9.01f,20.52f,9.24f);p.lineTo(20.52f,14.76f);p.quadTo(20.52f,14.99f,20.29f,15.07f);p.quadTo(20.06f,15.15f,19.91f,14.99f);p.lineTo(17.48f,12.55f);p.lineTo(17.48f,17.62f);p.quadTo(17.48f,18.19f,17.08f,18.60f);p.quadTo(16.67f,19.00f,16.10f,19.00f);p.lineTo(4.87f,19.00f);p.close();p.moveTo(4.87f,18.23f);p.lineTo(16.10f,18.23f);p.quadTo(16.37f,18.23f,16.54f,18.06f);p.quadTo(16.71f,17.88f,16.71f,17.62f);p.lineTo(16.71f,6.38f);p.quadTo(16.71f,6.12f,16.54f,5.94f);p.quadTo(16.37f,5.77f,16.10f,5.77f);p.lineTo(4.87f,5.77f);p.quadTo(4.60f,5.77f,4.42f,5.94f);p.quadTo(4.25f,6.12f,4.25f,6.38f);p.lineTo(4.25f,17.62f);p.quadTo(4.25f,17.88f,4.42f,18.06f);p.quadTo(4.60f,18.23f,4.87f,18.23f);p.close();p.moveTo(4.25f,18.23f);p.lineTo(4.25f,5.77f);p.lineTo(4.25f,18.23f);p.close(); return true; }
        if (name.equals("redo")) { p.moveTo(17.52f,9.40f);p.lineTo(9.29f,9.40f);p.quadTo(7.64f,9.40f,6.50f,10.53f);p.quadTo(5.37f,11.67f,5.37f,13.31f);p.quadTo(5.37f,14.94f,6.50f,16.09f);p.quadTo(7.64f,17.23f,9.29f,17.23f);p.lineTo(16.45f,17.23f);p.quadTo(16.62f,17.23f,16.73f,17.34f);p.lineTo(16.83f,17.62f);p.quadTo(16.83f,17.79f,16.73f,17.89f);p.lineTo(16.45f,18.00f);p.lineTo(9.30f,18.00f);p.quadTo(7.35f,18.00f,5.97f,16.62f);p.quadTo(4.60f,15.24f,4.60f,13.30f);p.quadTo(4.60f,11.35f,5.97f,9.99f);p.quadTo(7.35f,8.63f,9.30f,8.63f);p.lineTo(17.52f,8.63f);p.lineTo(14.71f,5.83f);p.quadTo(14.60f,5.72f,14.59f,5.56f);p.quadTo(14.58f,5.40f,14.71f,5.28f);p.quadTo(14.84f,5.15f,14.98f,5.15f);p.quadTo(15.13f,5.15f,15.26f,5.28f);p.lineTo(18.51f,8.53f);p.quadTo(18.62f,8.63f,18.68f,8.75f);p.quadTo(18.74f,8.87f,18.74f,9.01f);p.quadTo(18.74f,9.15f,18.68f,9.27f);p.quadTo(18.62f,9.40f,18.51f,9.50f);p.lineTo(15.26f,12.76f);p.quadTo(15.15f,12.87f,14.99f,12.88f);p.quadTo(14.84f,12.88f,14.71f,12.76f);p.quadTo(14.58f,12.63f,14.58f,12.48f);p.lineTo(14.71f,12.21f);p.lineTo(17.52f,9.40f);p.close(); return true; }
        if (name.equals("right")) { p.moveTo(6.47f,12.38f);p.lineTo(12.28f,18.18f);p.quadTo(12.37f,18.29f,12.38f,18.44f);p.quadTo(12.40f,18.60f,12.28f,18.72f);p.quadTo(12.15f,18.85f,12.00f,18.85f);p.lineTo(11.72f,18.73f);p.lineTo(5.48f,12.48f);p.quadTo(5.38f,12.38f,5.33f,12.26f);p.lineTo(5.28f,12.00f);p.quadTo(5.28f,11.85f,5.33f,11.73f);p.quadTo(5.38f,11.62f,5.48f,11.52f);p.lineTo(11.72f,5.28f);p.quadTo(11.83f,5.17f,11.99f,5.16f);p.quadTo(12.14f,5.15f,12.28f,5.28f);p.quadTo(12.40f,5.41f,12.40f,5.55f);p.quadTo(12.40f,5.70f,12.28f,5.81f);p.lineTo(6.47f,11.62f);p.lineTo(18.62f,11.62f);p.quadTo(18.79f,11.62f,18.89f,11.72f);p.quadTo(19.00f,11.83f,19.00f,12.00f);p.quadTo(19.00f,12.17f,18.89f,12.28f);p.quadTo(18.79f,12.38f,18.62f,12.38f);p.lineTo(6.47f,12.38f);p.close(); return true; }
        if (name.equals("save")) { p.moveTo(5.38f,20.00f);p.quadTo(4.81f,20.00f,4.40f,19.60f);p.quadTo(4.00f,19.19f,4.00f,18.62f);p.lineTo(4.00f,5.38f);p.quadTo(4.00f,4.81f,4.40f,4.40f);p.quadTo(4.81f,4.00f,5.38f,4.00f);p.lineTo(16.03f,4.00f);p.quadTo(16.32f,4.00f,16.58f,4.12f);p.quadTo(16.84f,4.23f,17.02f,4.41f);p.lineTo(19.59f,6.97f);p.quadTo(19.77f,7.16f,19.88f,7.42f);p.quadTo(20.00f,7.68f,20.00f,7.97f);p.lineTo(20.00f,18.62f);p.quadTo(20.00f,19.19f,19.60f,19.60f);p.quadTo(19.19f,20.00f,18.62f,20.00f);p.lineTo(5.38f,20.00f);p.close();p.moveTo(19.23f,7.73f);p.lineTo(16.27f,4.77f);p.lineTo(5.38f,4.77f);p.quadTo(5.12f,4.77f,4.94f,4.94f);p.quadTo(4.77f,5.12f,4.77f,5.38f);p.lineTo(4.77f,18.62f);p.quadTo(4.77f,18.88f,4.94f,19.06f);p.quadTo(5.12f,19.23f,5.38f,19.23f);p.lineTo(18.62f,19.23f);p.quadTo(18.88f,19.23f,19.06f,19.06f);p.quadTo(19.23f,18.88f,19.23f,18.62f);p.lineTo(19.23f,7.73f);p.close();p.moveTo(13.28f,15.95f);p.quadTo(13.81f,15.42f,13.81f,14.67f);p.quadTo(13.81f,13.91f,13.29f,13.38f);p.quadTo(12.76f,12.85f,12.01f,12.85f);p.quadTo(11.25f,12.85f,10.72f,13.37f);p.quadTo(10.19f,13.90f,10.19f,14.65f);p.quadTo(10.19f,15.41f,10.71f,15.94f);p.quadTo(11.24f,16.47f,11.99f,16.47f);p.quadTo(12.75f,16.47f,13.28f,15.95f);p.close();p.moveTo(7.38f,9.50f);p.lineTo(13.39f,9.50f);p.quadTo(13.69f,9.50f,13.89f,9.29f);p.quadTo(14.08f,9.08f,14.08f,8.80f);p.lineTo(14.08f,7.38f);p.quadTo(14.08f,7.08f,13.89f,6.89f);p.quadTo(13.69f,6.69f,13.39f,6.69f);p.lineTo(7.38f,6.69f);p.quadTo(7.08f,6.69f,6.89f,6.89f);p.quadTo(6.69f,7.08f,6.69f,7.38f);p.lineTo(6.69f,8.80f);p.quadTo(6.69f,9.08f,6.89f,9.29f);p.quadTo(7.08f,9.50f,7.38f,9.50f);p.close();p.moveTo(4.77f,7.73f);p.lineTo(4.77f,19.23f);p.lineTo(4.77f,4.77f);p.lineTo(4.77f,7.73f);p.close(); return true; }
        if (name.equals("search")) { p.moveTo(9.51f,15.12f);p.quadTo(7.12f,15.12f,5.46f,13.47f);p.quadTo(3.81f,11.81f,3.81f,9.44f);p.quadTo(3.81f,7.07f,5.46f,5.42f);p.quadTo(7.12f,3.76f,9.48f,3.76f);p.quadTo(11.85f,3.76f,13.52f,5.42f);p.quadTo(15.18f,7.07f,15.18f,9.44f);p.quadTo(15.18f,10.47f,14.82f,11.46f);p.quadTo(14.45f,12.45f,13.78f,13.19f);p.lineTo(19.91f,19.29f);p.quadTo(20.02f,19.39f,20.03f,19.56f);p.quadTo(20.04f,19.74f,19.91f,19.86f);p.quadTo(19.78f,19.98f,19.62f,19.98f);p.quadTo(19.45f,19.98f,19.33f,19.85f);p.lineTo(13.23f,13.75f);p.quadTo(12.49f,14.42f,11.50f,14.77f);p.quadTo(10.51f,15.12f,9.51f,15.12f);p.close();p.moveTo(9.50f,14.35f);p.quadTo(11.57f,14.35f,12.99f,12.93f);p.lineTo(14.42f,9.44f);p.quadTo(14.42f,7.37f,12.99f,5.95f);p.quadTo(11.57f,4.53f,9.50f,4.53f);p.quadTo(7.43f,4.53f,6.00f,5.95f);p.quadTo(4.58f,7.37f,4.58f,9.44f);p.quadTo(4.58f,11.52f,6.00f,12.93f);p.quadTo(7.43f,14.35f,9.50f,14.35f);p.close(); return true; }
        if (name.equals("shape")) { p.moveTo(8.55f,9.10f);p.lineTo(11.42f,4.41f);p.quadTo(11.53f,4.25f,11.68f,4.18f);p.quadTo(11.82f,4.10f,12.01f,4.10f);p.lineTo(12.35f,4.18f);p.quadTo(12.51f,4.25f,12.61f,4.41f);p.lineTo(15.48f,9.10f);p.quadTo(15.58f,9.28f,15.58f,9.47f);p.quadTo(15.58f,9.67f,15.49f,9.82f);p.quadTo(15.40f,9.98f,15.25f,10.07f);p.quadTo(15.10f,10.16f,14.89f,10.16f);p.lineTo(9.12f,10.16f);p.quadTo(8.92f,10.16f,8.77f,10.07f);p.quadTo(8.61f,9.98f,8.53f,9.83f);p.quadTo(8.45f,9.68f,8.45f,9.48f);p.quadTo(8.45f,9.28f,8.55f,9.10f);p.close();p.moveTo(17.56f,21.23f);p.quadTo(16.01f,21.23f,14.96f,20.17f);p.quadTo(13.92f,19.12f,13.92f,17.56f);p.lineTo(14.96f,14.96f);p.quadTo(16.01f,13.92f,17.56f,13.92f);p.lineTo(20.17f,14.96f);p.quadTo(21.23f,16.01f,21.23f,17.56f);p.lineTo(20.17f,20.17f);p.quadTo(19.12f,21.23f,17.56f,21.23f);p.close();p.moveTo(3.77f,19.97f);p.lineTo(3.77f,15.08f);p.quadTo(3.77f,14.80f,3.97f,14.60f);p.lineTo(4.46f,14.39f);p.lineTo(9.35f,14.39f);p.quadTo(9.65f,14.39f,9.85f,14.60f);p.quadTo(10.04f,14.81f,10.04f,15.08f);p.lineTo(10.04f,19.98f);p.quadTo(10.04f,20.27f,9.84f,20.47f);p.quadTo(9.64f,20.66f,9.35f,20.66f);p.lineTo(4.46f,20.66f);p.quadTo(4.16f,20.66f,3.97f,20.46f);p.quadTo(3.77f,20.26f,3.77f,19.97f);p.close();p.moveTo(17.57f,20.46f);p.quadTo(18.77f,20.46f,19.62f,19.62f);p.lineTo(20.46f,17.56f);p.quadTo(20.46f,16.35f,19.62f,15.52f);p.quadTo(18.77f,14.68f,17.56f,14.68f);p.quadTo(16.35f,14.68f,15.52f,15.52f);p.quadTo(14.68f,16.36f,14.68f,17.57f);p.quadTo(14.68f,18.77f,15.52f,19.62f);p.quadTo(16.36f,20.46f,17.57f,20.46f);p.close();p.moveTo(4.54f,19.89f);p.lineTo(9.27f,19.89f);p.lineTo(9.27f,15.16f);p.lineTo(4.54f,15.16f);p.lineTo(4.54f,19.89f);p.close();p.moveTo(9.24f,9.39f);p.lineTo(14.79f,9.39f);p.lineTo(12.01f,4.96f);p.lineTo(9.24f,9.39f);p.close();p.moveTo(12.01f,9.39f);p.close();p.moveTo(9.27f,15.16f);p.close();p.moveTo(17.57f,17.57f);p.close(); return true; }
        if (name.equals("site")) { p.moveTo(8.49f,20.29f);p.quadTo(6.85f,19.58f,5.62f,18.36f);p.quadTo(4.40f,17.15f,3.70f,15.50f);p.quadTo(3.00f,13.86f,3.00f,11.98f);p.quadTo(3.00f,10.10f,3.70f,8.46f);p.quadTo(4.40f,6.82f,5.62f,5.61f);p.quadTo(6.85f,4.39f,8.49f,3.70f);p.quadTo(10.13f,3.00f,12.00f,3.00f);p.quadTo(13.87f,3.00f,15.51f,3.70f);p.quadTo(17.15f,4.39f,18.38f,5.61f);p.quadTo(19.60f,6.82f,20.30f,8.46f);p.quadTo(21.00f,10.10f,21.00f,11.98f);p.quadTo(21.00f,13.86f,20.30f,15.50f);p.quadTo(19.60f,17.15f,18.38f,18.36f);p.quadTo(17.15f,19.58f,15.51f,20.29f);p.quadTo(13.87f,21.00f,12.00f,21.00f);p.quadTo(10.13f,21.00f,8.49f,20.29f);p.close();p.moveTo(12.00f,20.28f);p.quadTo(12.99f,19.17f,13.61f,17.98f);p.quadTo(14.22f,16.79f,14.62f,15.22f);p.lineTo(9.39f,15.22f);p.quadTo(9.80f,16.84f,10.41f,18.03f);p.quadTo(11.03f,19.22f,12.00f,20.28f);p.close();p.moveTo(10.95f,20.17f);p.quadTo(10.17f,19.30f,9.54f,17.98f);p.quadTo(8.91f,16.66f,8.59f,15.22f);p.lineTo(4.38f,15.22f);p.quadTo(5.35f,17.33f,7.00f,18.56f);p.quadTo(8.65f,19.79f,10.95f,20.17f);p.close();p.moveTo(13.07f,20.17f);p.quadTo(15.20f,19.86f,16.94f,18.56f);p.quadTo(18.67f,17.25f,19.62f,15.22f);p.lineTo(15.42f,15.22f);p.quadTo(15.00f,16.69f,14.38f,17.99f);p.quadTo(13.76f,19.29f,13.07f,20.17f);p.close();p.moveTo(4.15f,14.46f);p.lineTo(8.45f,14.46f);p.quadTo(8.33f,13.76f,8.29f,13.15f);p.quadTo(8.25f,12.53f,8.25f,11.97f);p.quadTo(8.25f,11.38f,8.30f,10.79f);p.quadTo(8.34f,10.20f,8.45f,9.54f);p.lineTo(4.15f,9.54f);p.quadTo(3.95f,10.10f,3.86f,10.71f);p.quadTo(3.77f,11.32f,3.77f,11.97f);p.quadTo(3.77f,12.64f,3.86f,13.26f);p.quadTo(3.95f,13.88f,4.15f,14.46f);p.close();p.moveTo(9.23f,14.46f);p.lineTo(14.78f,14.46f);p.quadTo(14.90f,13.72f,14.94f,13.15f);p.quadTo(14.98f,12.57f,14.98f,11.97f);p.quadTo(14.98f,11.39f,14.94f,10.83f);p.quadTo(14.90f,10.28f,14.78f,9.54f);p.lineTo(9.23f,9.54f);p.quadTo(9.11f,10.28f,9.07f,10.83f);p.quadTo(9.02f,11.39f,9.02f,11.97f);p.quadTo(9.02f,12.57f,9.07f,13.15f);p.quadTo(9.11f,13.72f,9.23f,14.46f);p.close();p.moveTo(15.55f,14.46f);p.lineTo(19.85f,14.46f);p.quadTo(20.05f,13.88f,20.14f,13.26f);p.quadTo(20.23f,12.64f,20.23f,11.97f);p.quadTo(20.23f,11.32f,20.14f,10.71f);p.quadTo(20.05f,10.10f,19.85f,9.54f);p.lineTo(15.57f,9.54f);p.quadTo(15.67f,10.32f,15.71f,10.90f);p.quadTo(15.75f,11.47f,15.75f,11.97f);p.quadTo(15.75f,12.54f,15.71f,13.13f);p.quadTo(15.66f,13.72f,15.55f,14.46f);p.close();p.moveTo(15.41f,8.77f);p.lineTo(19.62f,8.77f);p.quadTo(18.68f,6.66f,17.00f,5.38f);p.quadTo(15.31f,4.11f,13.05f,3.81f);p.quadTo(13.83f,4.77f,14.44f,6.05f);p.quadTo(15.05f,7.33f,15.41f,8.77f);p.close();p.moveTo(9.39f,8.77f);p.lineTo(14.64f,8.77f);p.quadTo(14.25f,7.27f,13.59f,6.00f);p.quadTo(12.93f,4.74f,12.00f,3.73f);p.quadTo(11.10f,4.62f,10.49f,5.81f);p.quadTo(9.87f,7.01f,9.39f,8.77f);p.close();p.moveTo(4.38f,8.77f);p.lineTo(8.59f,8.77f);p.quadTo(8.95f,7.34f,9.54f,6.08f);p.quadTo(10.14f,4.81f,10.93f,3.81f);p.quadTo(8.67f,4.13f,7.00f,5.39f);p.quadTo(5.33f,6.65f,4.38f,8.77f);p.close(); return true; }
        if (name.equals("sticker")) { p.moveTo(11.47f,14.73f);p.quadTo(12.87f,14.73f,13.99f,13.95f);p.quadTo(15.11f,13.18f,15.57f,11.88f);p.quadTo(15.61f,11.78f,15.52f,11.68f);p.quadTo(15.43f,11.59f,15.31f,11.62f);p.lineTo(8.93f,13.44f);p.quadTo(8.79f,13.49f,8.76f,13.63f);p.quadTo(8.74f,13.77f,8.84f,13.87f);p.quadTo(9.42f,14.30f,10.09f,14.52f);p.quadTo(10.76f,14.73f,11.47f,14.73f);p.close();p.moveTo(7.27f,10.95f);p.lineTo(9.69f,10.23f);p.quadTo(9.72f,9.67f,9.32f,9.27f);p.quadTo(8.93f,8.87f,8.35f,8.87f);p.quadTo(7.80f,8.87f,7.42f,9.25f);p.quadTo(7.04f,9.63f,7.04f,10.18f);p.quadTo(7.04f,10.39f,7.10f,10.58f);p.quadTo(7.15f,10.76f,7.27f,10.95f);p.close();p.moveTo(13.47f,9.11f);p.lineTo(15.89f,8.44f);p.quadTo(15.93f,7.88f,15.53f,7.48f);p.quadTo(15.12f,7.08f,14.56f,7.08f);p.quadTo(14.02f,7.08f,13.65f,7.46f);p.quadTo(13.27f,7.84f,13.27f,8.39f);p.quadTo(13.27f,8.59f,13.32f,8.76f);p.quadTo(13.37f,8.93f,13.47f,9.11f);p.close();p.moveTo(5.38f,20.00f);p.quadTo(4.81f,20.00f,4.40f,19.60f);p.quadTo(4.00f,19.19f,4.00f,18.62f);p.lineTo(4.00f,5.38f);p.quadTo(4.00f,4.81f,4.40f,4.40f);p.quadTo(4.81f,4.00f,5.38f,4.00f);p.lineTo(18.62f,4.00f);p.quadTo(19.19f,4.00f,19.60f,4.40f);p.quadTo(20.00f,4.81f,20.00f,5.38f);p.lineTo(20.00f,14.98f);p.quadTo(20.00f,15.28f,19.88f,15.54f);p.quadTo(19.77f,15.80f,19.59f,15.98f);p.lineTo(15.98f,19.57f);p.quadTo(15.80f,19.77f,15.54f,19.88f);p.quadTo(15.28f,20.00f,14.98f,20.00f);p.lineTo(5.38f,20.00f);p.close();p.moveTo(15.11f,19.23f);p.lineTo(15.11f,17.20f);p.quadTo(15.11f,16.34f,15.72f,15.72f);p.lineTo(17.20f,15.11f);p.lineTo(19.23f,15.11f);p.lineTo(19.23f,5.38f);p.quadTo(19.23f,5.15f,19.04f,4.96f);p.quadTo(18.85f,4.77f,18.62f,4.77f);p.lineTo(5.38f,4.77f);p.quadTo(5.15f,4.77f,4.96f,4.96f);p.quadTo(4.77f,5.15f,4.77f,5.38f);p.lineTo(4.77f,18.62f);p.quadTo(4.77f,18.85f,4.96f,19.04f);p.quadTo(5.15f,19.23f,5.38f,19.23f);p.lineTo(15.11f,19.23f);p.close();p.moveTo(15.11f,19.23f);p.close();p.moveTo(4.77f,19.23f);p.lineTo(4.77f,4.77f);p.lineTo(4.77f,19.23f);p.close(); return true; }
        if (name.equals("template")) { p.moveTo(13.38f,8.64f);p.lineTo(13.38f,4.70f);p.quadTo(13.38f,4.39f,13.59f,4.20f);p.quadTo(13.79f,4.00f,14.08f,4.00f);p.lineTo(19.31f,4.00f);p.quadTo(19.61f,4.00f,19.80f,4.20f);p.quadTo(20.00f,4.39f,20.00f,4.70f);p.lineTo(20.00f,8.64f);p.quadTo(20.00f,8.95f,19.80f,9.15f);p.quadTo(19.60f,9.35f,19.30f,9.35f);p.lineTo(14.07f,9.35f);p.quadTo(13.78f,9.35f,13.58f,9.15f);p.quadTo(13.38f,8.95f,13.38f,8.64f);p.close();p.moveTo(4.00f,11.20f);p.lineTo(4.00f,4.68f);p.quadTo(4.00f,4.39f,4.20f,4.20f);p.quadTo(4.40f,4.00f,4.70f,4.00f);p.lineTo(9.93f,4.00f);p.quadTo(10.22f,4.00f,10.42f,4.20f);p.quadTo(10.62f,4.39f,10.62f,4.68f);p.lineTo(10.62f,11.20f);p.quadTo(10.62f,11.49f,10.41f,11.69f);p.quadTo(10.21f,11.88f,9.92f,11.88f);p.lineTo(4.69f,11.88f);p.quadTo(4.39f,11.88f,4.20f,11.69f);p.quadTo(4.00f,11.49f,4.00f,11.20f);p.close();p.moveTo(13.38f,19.32f);p.lineTo(13.38f,12.80f);p.quadTo(13.38f,12.51f,13.59f,12.31f);p.quadTo(13.79f,12.12f,14.08f,12.12f);p.lineTo(19.31f,12.12f);p.quadTo(19.61f,12.12f,19.80f,12.31f);p.quadTo(20.00f,12.51f,20.00f,12.80f);p.lineTo(20.00f,19.32f);p.quadTo(20.00f,19.61f,19.80f,19.80f);p.quadTo(19.60f,20.00f,19.30f,20.00f);p.lineTo(14.07f,20.00f);p.quadTo(13.78f,20.00f,13.58f,19.80f);p.quadTo(13.38f,19.61f,13.38f,19.32f);p.close();p.moveTo(4.00f,19.30f);p.lineTo(4.00f,15.36f);p.quadTo(4.00f,15.05f,4.20f,14.85f);p.quadTo(4.40f,14.65f,4.70f,14.65f);p.lineTo(9.93f,14.65f);p.quadTo(10.22f,14.65f,10.42f,14.85f);p.quadTo(10.62f,15.05f,10.62f,15.36f);p.lineTo(10.62f,19.30f);p.quadTo(10.62f,19.61f,10.41f,19.80f);p.quadTo(10.21f,20.00f,9.92f,20.00f);p.lineTo(4.69f,20.00f);p.quadTo(4.39f,20.00f,4.20f,19.80f);p.quadTo(4.00f,19.61f,4.00f,19.30f);p.close();p.moveTo(4.77f,11.12f);p.lineTo(9.85f,11.12f);p.lineTo(9.85f,4.77f);p.lineTo(4.77f,4.77f);p.lineTo(4.77f,11.12f);p.close();p.moveTo(14.15f,19.23f);p.lineTo(19.23f,19.23f);p.lineTo(19.23f,12.88f);p.lineTo(14.15f,12.88f);p.lineTo(14.15f,19.23f);p.close();p.moveTo(14.15f,8.58f);p.lineTo(19.23f,8.58f);p.lineTo(19.23f,4.77f);p.lineTo(14.15f,4.77f);p.lineTo(14.15f,8.58f);p.close();p.moveTo(4.77f,19.23f);p.lineTo(9.85f,19.23f);p.lineTo(9.85f,15.42f);p.lineTo(4.77f,15.42f);p.lineTo(4.77f,19.23f);p.close();p.moveTo(9.85f,11.12f);p.close();p.moveTo(14.15f,8.58f);p.close();p.moveTo(14.15f,12.88f);p.close();p.moveTo(9.85f,15.42f);p.close(); return true; }
        if (name.equals("text")) { p.moveTo(11.50f,6.02f);p.lineTo(6.52f,6.02f);p.quadTo(6.31f,6.02f,6.17f,5.87f);p.quadTo(6.02f,5.72f,6.02f,5.51f);p.quadTo(6.02f,5.30f,6.17f,5.15f);p.quadTo(6.31f,5.00f,6.52f,5.00f);p.lineTo(17.50f,5.00f);p.quadTo(17.71f,5.00f,17.85f,5.15f);p.quadTo(18.00f,5.30f,18.00f,5.51f);p.lineTo(17.85f,5.87f);p.quadTo(17.71f,6.02f,17.50f,6.02f);p.lineTo(12.52f,6.02f);p.lineTo(12.52f,18.50f);p.quadTo(12.52f,18.71f,12.37f,18.85f);p.quadTo(12.22f,19.00f,12.01f,19.00f);p.quadTo(11.80f,19.00f,11.65f,18.85f);p.quadTo(11.50f,18.70f,11.50f,18.48f);p.lineTo(11.50f,6.02f);p.close(); return true; }
        if (name.equals("trash")) { p.moveTo(7.39f,20.00f);p.quadTo(6.83f,20.00f,6.42f,19.59f);p.quadTo(6.01f,19.17f,6.01f,18.62f);p.lineTo(6.01f,5.65f);p.lineTo(5.38f,5.65f);p.quadTo(5.22f,5.65f,5.11f,5.54f);p.quadTo(5.00f,5.43f,5.00f,5.26f);p.quadTo(5.00f,5.10f,5.11f,4.99f);p.quadTo(5.22f,4.88f,5.38f,4.88f);p.lineTo(8.85f,4.88f);p.quadTo(8.85f,4.62f,9.05f,4.42f);p.quadTo(9.25f,4.23f,9.51f,4.23f);p.lineTo(14.49f,4.23f);p.quadTo(14.75f,4.23f,14.95f,4.43f);p.quadTo(15.15f,4.62f,15.15f,4.88f);p.lineTo(18.62f,4.88f);p.quadTo(18.78f,4.88f,18.89f,5.00f);p.quadTo(19.00f,5.11f,19.00f,5.27f);p.quadTo(19.00f,5.44f,18.89f,5.55f);p.quadTo(18.78f,5.65f,18.62f,5.65f);p.lineTo(17.99f,5.65f);p.lineTo(17.99f,18.62f);p.quadTo(17.99f,19.17f,17.58f,19.59f);p.quadTo(17.17f,20.00f,16.61f,20.00f);p.lineTo(7.39f,20.00f);p.close();p.moveTo(17.23f,5.65f);p.lineTo(6.78f,5.65f);p.lineTo(6.78f,18.62f);p.quadTo(6.78f,18.88f,6.96f,19.06f);p.quadTo(7.14f,19.23f,7.39f,19.23f);p.lineTo(16.61f,19.23f);p.quadTo(16.86f,19.23f,17.04f,19.06f);p.quadTo(17.22f,18.88f,17.22f,18.62f);p.lineTo(17.22f,5.65f);p.close();p.moveTo(10.55f,17.05f);p.quadTo(10.66f,16.94f,10.66f,16.77f);p.lineTo(10.66f,8.09f);p.quadTo(10.66f,7.94f,10.54f,7.82f);p.quadTo(10.43f,7.70f,10.27f,7.70f);p.quadTo(10.10f,7.70f,9.99f,7.82f);p.quadTo(9.89f,7.94f,9.89f,8.09f);p.lineTo(9.89f,16.77f);p.quadTo(9.89f,16.94f,10.00f,17.05f);p.quadTo(10.11f,17.16f,10.28f,17.16f);p.quadTo(10.44f,17.16f,10.55f,17.05f);p.close();p.moveTo(14.01f,17.05f);p.quadTo(14.11f,16.94f,14.11f,16.77f);p.lineTo(14.11f,8.09f);p.quadTo(14.11f,7.94f,14.00f,7.82f);p.quadTo(13.89f,7.70f,13.72f,7.70f);p.quadTo(13.56f,7.70f,13.45f,7.82f);p.quadTo(13.34f,7.94f,13.34f,8.09f);p.lineTo(13.34f,16.77f);p.quadTo(13.34f,16.94f,13.46f,17.05f);p.quadTo(13.57f,17.16f,13.73f,17.16f);p.quadTo(13.90f,17.16f,14.01f,17.05f);p.close();p.moveTo(6.78f,5.65f);p.lineTo(6.78f,19.23f);p.lineTo(6.78f,5.65f);p.close(); return true; }
        if (name.equals("undo")) { p.moveTo(7.55f,18.00f);p.quadTo(7.38f,18.00f,7.27f,17.89f);p.lineTo(7.17f,17.62f);p.quadTo(7.17f,17.44f,7.27f,17.34f);p.lineTo(7.55f,17.23f);p.lineTo(14.72f,17.23f);p.quadTo(16.36f,17.23f,17.50f,16.09f);p.lineTo(18.63f,13.31f);p.quadTo(18.63f,11.67f,17.50f,10.53f);p.quadTo(16.36f,9.40f,14.72f,9.40f);p.lineTo(6.48f,9.40f);p.lineTo(9.29f,12.21f);p.quadTo(9.42f,12.33f,9.42f,12.48f);p.lineTo(9.29f,12.76f);p.quadTo(9.16f,12.88f,9.01f,12.88f);p.quadTo(8.85f,12.87f,8.74f,12.76f);p.lineTo(5.49f,9.50f);p.quadTo(5.38f,9.40f,5.33f,9.27f);p.lineTo(5.28f,9.01f);p.quadTo(5.28f,8.87f,5.33f,8.75f);p.lineTo(5.49f,8.53f);p.lineTo(8.74f,5.28f);p.quadTo(8.87f,5.15f,9.02f,5.15f);p.quadTo(9.16f,5.15f,9.29f,5.28f);p.quadTo(9.42f,5.40f,9.41f,5.56f);p.quadTo(9.40f,5.72f,9.29f,5.83f);p.lineTo(6.48f,8.63f);p.lineTo(14.70f,8.63f);p.quadTo(16.65f,8.63f,18.03f,9.99f);p.quadTo(19.40f,11.35f,19.40f,13.30f);p.quadTo(19.40f,15.24f,18.03f,16.62f);p.quadTo(16.65f,18.00f,14.70f,18.00f);p.lineTo(7.55f,18.00f);p.close(); return true; }
        if (name.equals("wheel")) { p.moveTo(11.96f,21.00f);p.quadTo(10.12f,21.00f,8.49f,20.29f);p.quadTo(6.86f,19.58f,5.64f,18.36f);p.quadTo(4.42f,17.14f,3.71f,15.50f);p.quadTo(3.00f,13.86f,3.00f,12.00f);p.quadTo(3.00f,10.11f,3.72f,8.46f);p.quadTo(4.45f,6.82f,5.70f,5.61f);p.quadTo(6.95f,4.39f,8.64f,3.70f);p.quadTo(10.33f,3.00f,12.24f,3.00f);p.quadTo(13.99f,3.00f,15.57f,3.58f);p.quadTo(17.15f,4.15f,18.36f,5.19f);p.quadTo(19.56f,6.23f,20.28f,7.66f);p.quadTo(21.00f,9.09f,21.00f,10.79f);p.quadTo(21.00f,13.03f,19.74f,14.43f);p.quadTo(18.48f,15.84f,16.12f,15.84f);p.lineTo(14.34f,15.84f);p.quadTo(13.60f,15.84f,13.06f,16.38f);p.lineTo(12.53f,17.64f);p.quadTo(12.53f,18.45f,12.90f,18.85f);p.quadTo(13.27f,19.25f,13.27f,19.77f);p.quadTo(13.27f,20.36f,12.94f,20.68f);p.quadTo(12.60f,21.00f,11.96f,21.00f);p.close();p.moveTo(12.00f,12.00f);p.close();p.moveTo(6.96f,12.07f);p.quadTo(7.23f,11.80f,7.23f,11.46f);p.quadTo(7.23f,11.11f,6.96f,10.84f);p.quadTo(6.69f,10.57f,6.35f,10.57f);p.quadTo(6.00f,10.57f,5.73f,10.84f);p.lineTo(5.46f,11.46f);p.quadTo(5.46f,11.80f,5.73f,12.07f);p.lineTo(6.35f,12.34f);p.quadTo(6.69f,12.34f,6.96f,12.07f);p.close();p.moveTo(10.04f,7.96f);p.quadTo(10.31f,7.69f,10.31f,7.34f);p.quadTo(10.31f,7.00f,10.04f,6.73f);p.lineTo(9.42f,6.46f);p.quadTo(9.07f,6.46f,8.81f,6.73f);p.quadTo(8.54f,7.00f,8.54f,7.34f);p.quadTo(8.54f,7.69f,8.81f,7.96f);p.quadTo(9.07f,8.23f,9.42f,8.23f);p.quadTo(9.77f,8.23f,10.04f,7.96f);p.close();p.moveTo(15.19f,7.96f);p.quadTo(15.46f,7.69f,15.46f,7.34f);p.quadTo(15.46f,7.00f,15.19f,6.73f);p.lineTo(14.58f,6.46f);p.quadTo(14.23f,6.46f,13.96f,6.73f);p.lineTo(13.69f,7.34f);p.quadTo(13.69f,7.69f,13.96f,7.96f);p.quadTo(14.23f,8.23f,14.58f,8.23f);p.quadTo(14.93f,8.23f,15.19f,7.96f);p.close();p.moveTo(18.32f,12.07f);p.quadTo(18.58f,11.80f,18.58f,11.46f);p.quadTo(18.58f,11.11f,18.32f,10.84f);p.quadTo(18.05f,10.57f,17.70f,10.57f);p.quadTo(17.35f,10.57f,17.08f,10.84f);p.quadTo(16.82f,11.11f,16.82f,11.46f);p.quadTo(16.82f,11.80f,17.08f,12.07f);p.quadTo(17.35f,12.34f,17.70f,12.34f);p.quadTo(18.05f,12.34f,18.32f,12.07f);p.close();p.moveTo(11.96f,20.23f);p.quadTo(12.24f,20.23f,12.37f,20.12f);p.lineTo(12.50f,19.77f);p.quadTo(12.50f,19.43f,12.13f,19.11f);p.quadTo(11.76f,18.79f,11.76f,17.84f);p.quadTo(11.76f,16.71f,12.50f,15.89f);p.quadTo(13.24f,15.07f,14.33f,15.07f);p.lineTo(16.12f,15.07f);p.quadTo(18.11f,15.07f,19.17f,13.89f);p.quadTo(20.23f,12.71f,20.23f,10.79f);p.quadTo(20.23f,7.62f,17.81f,5.70f);p.quadTo(15.38f,3.77f,12.24f,3.77f);p.quadTo(8.67f,3.77f,6.22f,6.15f);p.quadTo(3.77f,8.54f,3.77f,12.00f);p.quadTo(3.77f,15.41f,6.17f,17.82f);p.quadTo(8.57f,20.23f,11.96f,20.23f);p.close(); return true; }
        if (name.equals("hand")) { p.moveTo(10.92f,21.50f);p.quadTo(10.33f,21.50f,9.80f,21.23f);p.quadTo(9.27f,20.96f,8.93f,20.45f);p.lineTo(2.89f,11.60f);p.quadTo(2.84f,11.51f,2.87f,11.42f);p.quadTo(2.90f,11.32f,2.97f,11.27f);p.quadTo(3.26f,11.01f,3.65f,10.96f);p.quadTo(4.05f,10.92f,4.44f,11.21f);p.lineTo(8.00f,13.77f);p.lineTo(8.00f,4.94f);p.quadTo(8.00f,4.78f,8.11f,4.67f);p.quadTo(8.22f,4.56f,8.39f,4.56f);p.quadTo(8.56f,4.56f,8.66f,4.67f);p.quadTo(8.77f,4.78f,8.77f,4.94f);p.lineTo(8.77f,13.89f);p.quadTo(8.77f,14.33f,8.40f,14.51f);p.lineTo(7.68f,14.45f);p.lineTo(4.05f,11.88f);p.lineTo(9.58f,20.03f);p.quadTo(9.80f,20.36f,10.15f,20.55f);p.quadTo(10.49f,20.73f,10.92f,20.73f);p.lineTo(16.62f,20.73f);p.quadTo(17.72f,20.73f,18.48f,19.98f);p.quadTo(19.23f,19.22f,19.23f,18.12f);p.lineTo(19.23f,5.38f);p.quadTo(19.23f,5.22f,19.34f,5.11f);p.quadTo(19.46f,5.00f,19.62f,5.00f);p.quadTo(19.79f,5.00f,19.89f,5.11f);p.quadTo(20.00f,5.22f,20.00f,5.38f);p.lineTo(20.00f,18.12f);p.quadTo(20.00f,19.54f,19.02f,20.52f);p.quadTo(18.04f,21.50f,16.62f,21.50f);p.lineTo(10.92f,21.50f);p.close();p.moveTo(12.41f,2.67f);p.quadTo(12.52f,2.78f,12.52f,2.94f);p.lineTo(12.52f,11.12f);p.quadTo(12.52f,11.28f,12.41f,11.39f);p.quadTo(12.30f,11.50f,12.13f,11.50f);p.quadTo(11.97f,11.50f,11.86f,11.39f);p.quadTo(11.75f,11.28f,11.75f,11.12f);p.lineTo(11.75f,2.94f);p.quadTo(11.75f,2.78f,11.86f,2.67f);p.quadTo(11.98f,2.56f,12.14f,2.56f);p.quadTo(12.31f,2.56f,12.41f,2.67f);p.close();p.moveTo(16.17f,3.67f);p.quadTo(16.27f,3.78f,16.27f,3.94f);p.lineTo(16.27f,11.12f);p.quadTo(16.27f,11.28f,16.16f,11.39f);p.quadTo(16.05f,11.50f,15.88f,11.50f);p.quadTo(15.72f,11.50f,15.61f,11.39f);p.quadTo(15.50f,11.28f,15.50f,11.12f);p.lineTo(15.50f,3.94f);p.quadTo(15.50f,3.78f,15.62f,3.67f);p.quadTo(15.73f,3.56f,15.89f,3.56f);p.quadTo(16.06f,3.56f,16.17f,3.67f);p.close();p.moveTo(11.65f,16.12f);p.close(); return true; }
        if (name.equals("calc")) { p.moveTo(8.23f,15.73f);p.lineTo(8.23f,17.44f);p.quadTo(8.23f,17.60f,8.35f,17.72f);p.quadTo(8.46f,17.84f,8.62f,17.84f);p.quadTo(8.79f,17.84f,8.90f,17.72f);p.quadTo(9.00f,17.60f,9.00f,17.44f);p.lineTo(9.00f,15.73f);p.lineTo(10.71f,15.73f);p.quadTo(10.87f,15.73f,10.99f,15.62f);p.quadTo(11.11f,15.51f,11.11f,15.35f);p.lineTo(10.99f,15.07f);p.quadTo(10.87f,14.97f,10.71f,14.97f);p.lineTo(9.00f,14.97f);p.lineTo(9.00f,13.26f);p.quadTo(9.00f,13.09f,8.89f,12.99f);p.quadTo(8.78f,12.88f,8.62f,12.88f);p.lineTo(8.34f,12.99f);p.quadTo(8.23f,13.09f,8.23f,13.26f);p.lineTo(8.23f,14.97f);p.lineTo(6.53f,14.97f);p.quadTo(6.36f,14.97f,6.26f,15.08f);p.quadTo(6.15f,15.19f,6.15f,15.35f);p.lineTo(6.26f,15.63f);p.quadTo(6.36f,15.73f,6.53f,15.73f);p.lineTo(8.23f,15.73f);p.close();p.moveTo(13.79f,17.02f);p.lineTo(17.44f,17.02f);p.quadTo(17.60f,17.02f,17.70f,16.91f);p.quadTo(17.81f,16.80f,17.81f,16.63f);p.quadTo(17.81f,16.47f,17.70f,16.36f);p.quadTo(17.60f,16.26f,17.44f,16.26f);p.lineTo(13.79f,16.26f);p.quadTo(13.63f,16.26f,13.52f,16.36f);p.quadTo(13.42f,16.47f,13.42f,16.63f);p.quadTo(13.42f,16.80f,13.52f,16.91f);p.quadTo(13.63f,17.02f,13.79f,17.02f);p.close();p.moveTo(13.79f,14.44f);p.lineTo(17.43f,14.44f);p.quadTo(17.59f,14.44f,17.70f,14.33f);p.quadTo(17.81f,14.22f,17.81f,14.06f);p.lineTo(17.70f,13.78f);p.quadTo(17.59f,13.67f,17.43f,13.67f);p.lineTo(13.79f,13.67f);p.quadTo(13.63f,13.67f,13.52f,13.78f);p.quadTo(13.42f,13.89f,13.42f,14.06f);p.quadTo(13.42f,14.23f,13.52f,14.33f);p.quadTo(13.63f,14.44f,13.79f,14.44f);p.close();p.moveTo(6.84f,8.74f);p.lineTo(10.42f,8.74f);p.quadTo(10.58f,8.74f,10.68f,8.63f);p.quadTo(10.79f,8.52f,10.79f,8.35f);p.quadTo(10.79f,8.19f,10.68f,8.08f);p.quadTo(10.58f,7.97f,10.42f,7.97f);p.lineTo(6.84f,7.97f);p.quadTo(6.67f,7.97f,6.56f,8.08f);p.quadTo(6.45f,8.19f,6.45f,8.36f);p.lineTo(6.56f,8.63f);p.quadTo(6.67f,8.74f,6.84f,8.74f);p.close();p.moveTo(5.38f,20.00f);p.quadTo(4.81f,20.00f,4.40f,19.60f);p.quadTo(4.00f,19.19f,4.00f,18.62f);p.lineTo(4.00f,5.38f);p.quadTo(4.00f,4.81f,4.40f,4.40f);p.quadTo(4.81f,4.00f,5.38f,4.00f);p.lineTo(18.62f,4.00f);p.quadTo(19.19f,4.00f,19.60f,4.40f);p.quadTo(20.00f,4.81f,20.00f,5.38f);p.lineTo(20.00f,18.62f);p.quadTo(20.00f,19.19f,19.60f,19.60f);p.quadTo(19.19f,20.00f,18.62f,20.00f);p.lineTo(5.38f,20.00f);p.close();p.moveTo(5.38f,19.23f);p.lineTo(18.62f,19.23f);p.quadTo(18.85f,19.23f,19.04f,19.04f);p.quadTo(19.23f,18.85f,19.23f,18.62f);p.lineTo(19.23f,5.38f);p.quadTo(19.23f,5.15f,19.04f,4.96f);p.quadTo(18.85f,4.77f,18.62f,4.77f);p.lineTo(5.38f,4.77f);p.quadTo(5.15f,4.77f,4.96f,4.96f);p.quadTo(4.77f,5.15f,4.77f,5.38f);p.lineTo(4.77f,18.62f);p.quadTo(4.77f,18.85f,4.96f,19.04f);p.quadTo(5.15f,19.23f,5.38f,19.23f);p.close();p.moveTo(4.77f,4.77f);p.lineTo(4.77f,19.23f);p.lineTo(4.77f,4.77f);p.close();p.moveTo(15.58f,8.90f);p.lineTo(16.77f,10.09f);p.quadTo(16.86f,10.19f,17.03f,10.20f);p.quadTo(17.20f,10.21f,17.32f,10.09f);p.quadTo(17.45f,9.95f,17.45f,9.79f);p.quadTo(17.45f,9.64f,17.30f,9.52f);p.lineTo(16.13f,8.37f);p.lineTo(17.32f,7.17f);p.quadTo(17.43f,7.08f,17.44f,6.91f);p.quadTo(17.45f,6.74f,17.32f,6.62f);p.quadTo(17.20f,6.50f,17.04f,6.50f);p.quadTo(16.88f,6.50f,16.77f,6.62f);p.lineTo(15.58f,7.79f);p.lineTo(14.41f,6.62f);p.quadTo(14.29f,6.52f,14.13f,6.51f);p.quadTo(13.98f,6.50f,13.84f,6.62f);p.quadTo(13.71f,6.74f,13.71f,6.90f);p.quadTo(13.71f,7.06f,13.85f,7.17f);p.lineTo(15.03f,8.37f);p.lineTo(13.85f,9.52f);p.quadTo(13.73f,9.64f,13.72f,9.81f);p.quadTo(13.71f,9.97f,13.84f,10.09f);p.quadTo(13.97f,10.21f,14.13f,10.21f);p.quadTo(14.28f,10.21f,14.41f,10.09f);p.lineTo(15.58f,8.90f);p.close(); return true; }
        return false;
    }
    private void drawIcon(Canvas c, RectF r, String icon, int color) {
        float sc = Math.min(r.width(), r.height()) / 24f * 0.80f;
        c.save();
        c.translate(r.centerX() - 12f * sc, r.centerY() - 12f * sc);
        c.scale(sc, sc);
        if (matIcon(pPath, icon)) {
            int neon = neonFor(icon);
            int col = (neon != 0 && (color == 0xFF334155 || color == cAccent)) ? neon : color;
            pFill.setStyle(Paint.Style.FILL);
            // هالة نيون: نسختان مكبّرتان بشفافية خفيفة
            c.save();
            c.scale(1.16f, 1.16f, 12f, 12f);
            pFill.setColor(alpha(col, 0x22));
            c.drawPath(pPath, pFill);
            c.restore();
            c.save();
            c.scale(1.08f, 1.08f, 12f, 12f);
            pFill.setColor(alpha(col, 0x38));
            c.drawPath(pPath, pFill);
            c.restore();
            pFill.setColor(col);
            c.drawPath(pPath, pFill);
            // حد رفيع مدوّر يضبط السماكة على نحو 1.5dp
            pLine.setStyle(Paint.Style.STROKE);
            pLine.setStrokeWidth(0.75f);
            pLine.setStrokeCap(Paint.Cap.ROUND);
            pLine.setStrokeJoin(Paint.Join.ROUND);
            pLine.setColor(col);
            c.drawPath(pPath, pLine);
            c.restore();
            return;
        }
        pLine.setColor(color);
        pLine.setStrokeWidth(1.35f);
        pLine.setStyle(Paint.Style.STROKE);
        pLine.setStrokeCap(Paint.Cap.ROUND);
        pLine.setStrokeJoin(Paint.Join.ROUND);
        pFill.setColor(color);
        pPath.reset();
        pPath.setFillType(Path.FillType.WINDING);

        if (icon.equals("pen")) {
            pPath.moveTo(16.6f, 3.2f); pPath.lineTo(20.8f, 7.4f); pPath.lineTo(8.4f, 19.8f);
            pPath.lineTo(3.4f, 20.6f); pPath.lineTo(4.2f, 15.6f); pPath.close();
            c.drawPath(pPath, pLine);
            c.drawLine(14.2f, 5.6f, 18.4f, 9.8f, pLine);
        } else if (icon.equals("marker")) {
            pPath.moveTo(8.6f, 12.4f); pPath.lineTo(15.4f, 5.6f); pPath.lineTo(19.4f, 9.6f);
            pPath.lineTo(12.6f, 16.4f); pPath.close();
            c.drawPath(pPath, pLine);
            c.drawLine(5.2f, 20.2f, 15.2f, 20.2f, pLine);
        } else if (icon.equals("eraser")) {
            pPath.moveTo(7.4f, 17.4f); pPath.lineTo(15.2f, 9.6f); pPath.lineTo(19.6f, 14f);
            pPath.lineTo(13.6f, 20f); pPath.lineTo(8.6f, 20f); pPath.close();
            c.drawPath(pPath, pLine);
            c.drawLine(4.4f, 20.6f, 8.6f, 20.6f, pLine);
        } else if (icon.equals("shape")) {
            c.drawRoundRect(3.4f, 3.4f, 13.4f, 13.4f, 1.6f, 1.6f, pLine);
            c.drawCircle(15.8f, 15.8f, 4.9f, pLine);
        } else if (icon.equals("text")) {
            c.drawLine(4.6f, 5.6f, 19.4f, 5.6f, pLine);
            c.drawLine(12f, 5.6f, 12f, 17.4f, pLine);
            c.drawLine(8.4f, 20.4f, 15.6f, 20.4f, pLine);
        } else if (icon.equals("image")) {
            c.drawRoundRect(3.2f, 4.6f, 20.8f, 19.4f, 2.6f, 2.6f, pLine);
            c.drawCircle(8.4f, 9.6f, 1.5f, pLine);
            pPath.moveTo(3.6f, 17.2f); pPath.lineTo(9.4f, 11.6f); pPath.lineTo(13.6f, 15.6f);
            pPath.lineTo(16.6f, 12.8f); pPath.lineTo(20.4f, 16.6f);
            c.drawPath(pPath, pLine);
        } else if (icon.equals("template")) {
            c.drawRoundRect(3.6f, 3.6f, 20.4f, 20.4f, 2.4f, 2.4f, pLine);
            c.drawLine(3.6f, 9.4f, 20.4f, 9.4f, pLine);
            c.drawLine(9.6f, 9.4f, 9.6f, 20.4f, pLine);
        } else if (icon.equals("pages")) {
            c.drawRoundRect(4f, 3.6f, 14.4f, 14f, 2f, 2f, pLine);
            c.drawRoundRect(9.6f, 9.6f, 20f, 20f, 2f, 2f, pLine);
        } else if (icon.equals("clock")) {
            c.drawCircle(12f, 12f, 8.4f, pLine);
            c.drawLine(12f, 7.2f, 12f, 12f, pLine);
            c.drawLine(12f, 12f, 15.8f, 13.6f, pLine);
        } else if (icon.equals("focus")) {
            pPath.moveTo(3.6f, 8.4f); pPath.lineTo(3.6f, 3.6f); pPath.lineTo(8.4f, 3.6f);
            pPath.moveTo(15.6f, 3.6f); pPath.lineTo(20.4f, 3.6f); pPath.lineTo(20.4f, 8.4f);
            pPath.moveTo(20.4f, 15.6f); pPath.lineTo(20.4f, 20.4f); pPath.lineTo(15.6f, 20.4f);
            pPath.moveTo(8.4f, 20.4f); pPath.lineTo(3.6f, 20.4f); pPath.lineTo(3.6f, 15.6f);
            c.drawPath(pPath, pLine);
            c.drawCircle(12f, 12f, 2.4f, pFill);
        } else if (icon.equals("laser")) {
            c.drawCircle(12f, 12f, 3.2f, pFill);
            c.drawLine(12f, 2.6f, 12f, 5.6f, pLine);
            c.drawLine(12f, 18.4f, 12f, 21.4f, pLine);
            c.drawLine(2.6f, 12f, 5.6f, 12f, pLine);
            c.drawLine(18.4f, 12f, 21.4f, 12f, pLine);
            c.drawCircle(12f, 12f, 8.4f, pLine);
        } else if (icon.equals("black")) {
            c.drawRoundRect(3f, 5.6f, 21f, 18.4f, 2.6f, 2.6f, pLine);
            c.drawLine(7.4f, 12f, 16.6f, 12f, pLine);
        } else if (icon.equals("record")) {
            c.drawCircle(12f, 12f, 8.4f, pLine);
            pFill.setColor(0xFFC0392B);
            c.drawCircle(12f, 12f, 4.2f, pFill);
        } else if (icon.equals("mic")) {
            c.drawRoundRect(8.8f, 2.8f, 15.2f, 13.2f, 3.2f, 3.2f, pLine);
            pPath.reset();
            pPath.addArc(4.8f, 6.4f, 19.2f, 17.6f, 0, 180);
            c.drawPath(pPath, pLine);
            c.drawLine(12f, 16.4f, 12f, 20.6f, pLine);
            c.drawLine(8.6f, 21f, 15.4f, 21f, pLine);
        } else if (icon.equals("link")) {
            c.drawCircle(12f, 12f, 8.6f, pLine);
            pPath.reset();
            pPath.addOval(8.2f, 3.4f, 15.8f, 20.6f, Path.Direction.CW);
            c.drawPath(pPath, pLine);
            c.drawLine(3.4f, 12f, 20.6f, 12f, pLine);
        } else if (icon.equals("pin")) {
            pPath.moveTo(12f, 21f);
            pPath.cubicTo(12f, 21f, 5f, 14.4f, 5f, 9.6f);
            pPath.cubicTo(5f, 5.8f, 8.1f, 3f, 12f, 3f);
            pPath.cubicTo(15.9f, 3f, 19f, 5.8f, 19f, 9.6f);
            pPath.cubicTo(19f, 14.4f, 12f, 21f, 12f, 21f);
            pPath.close();
            c.drawPath(pPath, pLine);
            c.drawCircle(12f, 9.6f, 2.2f, pLine);
        } else if (icon.equals("play")) {
            pPath.moveTo(8f, 4.6f); pPath.lineTo(19.4f, 12f); pPath.lineTo(8f, 19.4f); pPath.close();
            c.drawPath(pPath, pLine);
        } else if (icon.equals("sticker")) {
            pPath.moveTo(12f, 2.8f); pPath.lineTo(14.8f, 9.2f); pPath.lineTo(21.4f, 9.8f);
            pPath.lineTo(16.4f, 14.2f); pPath.lineTo(17.9f, 20.8f); pPath.lineTo(12f, 17.2f);
            pPath.lineTo(6.1f, 20.8f); pPath.lineTo(7.6f, 14.2f); pPath.lineTo(2.6f, 9.8f);
            pPath.lineTo(9.2f, 9.2f); pPath.close();
            c.drawPath(pPath, pLine);
        } else if (icon.equals("export")) {
            c.drawLine(12f, 3.2f, 12f, 15.2f, pLine);
            pPath.moveTo(7.4f, 10.6f); pPath.lineTo(12f, 15.4f); pPath.lineTo(16.6f, 10.6f);
            c.drawPath(pPath, pLine);
            c.drawLine(4.6f, 20.4f, 19.4f, 20.4f, pLine);
        } else if (icon.equals("open")) {
            pPath.moveTo(3f, 19.4f); pPath.lineTo(3f, 5.4f); pPath.lineTo(9.4f, 5.4f);
            pPath.lineTo(11.4f, 8.2f); pPath.lineTo(21f, 8.2f); pPath.lineTo(21f, 19.4f); pPath.close();
            c.drawPath(pPath, pLine);
        } else if (icon.equals("new")) {
            c.drawRoundRect(4.4f, 2.8f, 19.6f, 21.2f, 2.4f, 2.4f, pLine);
            c.drawLine(8.6f, 12f, 15.4f, 12f, pLine);
            c.drawLine(12f, 8.6f, 12f, 15.4f, pLine);
        } else if (icon.equals("save")) {
            pPath.moveTo(4.4f, 4.4f); pPath.lineTo(16.4f, 4.4f); pPath.lineTo(19.6f, 7.6f);
            pPath.lineTo(19.6f, 19.6f); pPath.lineTo(4.4f, 19.6f); pPath.close();
            c.drawPath(pPath, pLine);
            c.drawLine(8f, 12.4f, 16f, 12.4f, pLine);
            c.drawLine(8f, 16.2f, 13.6f, 16.2f, pLine);
        } else if (icon.equals("undo") || icon.equals("redo")) {
            float d = icon.equals("undo") ? 1f : -1f;
            c.save();
            if (d < 0) { c.translate(24f, 0f); c.scale(-1f, 1f); }
            pPath.moveTo(8.6f, 5.4f); pPath.lineTo(4f, 9.8f); pPath.lineTo(8.6f, 14.2f);
            c.drawPath(pPath, pLine);
            pPath.reset();
            pPath.moveTo(4f, 9.8f); pPath.lineTo(13.6f, 9.8f);
            pPath.cubicTo(18.4f, 9.8f, 20.4f, 12.8f, 20.4f, 16.2f);
            c.drawPath(pPath, pLine);
            c.restore();
        } else if (icon.equals("pdf")) {
            pPath.moveTo(6f, 2.8f); pPath.lineTo(14.4f, 2.8f); pPath.lineTo(19.4f, 7.8f);
            pPath.lineTo(19.4f, 21.2f); pPath.lineTo(6f, 21.2f); pPath.close();
            c.drawPath(pPath, pLine);
            c.drawLine(14.4f, 2.8f, 14.4f, 7.8f, pLine);
            c.drawLine(14.4f, 7.8f, 19.4f, 7.8f, pLine);
        } else if (icon.equals("wheel")) {
            c.drawCircle(12f, 12f, 8.6f, pLine);
            c.drawLine(12f, 12f, 12f, 3.4f, pLine);
            c.drawLine(12f, 12f, 20.2f, 15.4f, pLine);
            c.drawLine(12f, 12f, 4.6f, 17.4f, pLine);
            c.drawCircle(12f, 12f, 1.6f, pFill);
        } else if (icon.equals("balloon")) {
            c.drawCircle(12f, 9f, 5.6f, pLine);
            pPath.moveTo(10.6f, 14.2f); pPath.lineTo(12f, 16f); pPath.lineTo(13.4f, 14.2f);
            c.drawPath(pPath, pLine);
            pPath.reset();
            pPath.moveTo(12f, 16f); pPath.cubicTo(10f, 18.4f, 14f, 19.6f, 12f, 21.6f);
            c.drawPath(pPath, pLine);
        } else if (icon.equals("book")) {
            pPath.moveTo(3.4f, 4.6f); pPath.lineTo(11f, 6.4f); pPath.lineTo(11f, 20.2f); pPath.lineTo(3.4f, 18.4f); pPath.close();
            c.drawPath(pPath, pLine);
            pPath.reset();
            pPath.moveTo(13f, 6.4f); pPath.lineTo(20.6f, 4.6f); pPath.lineTo(20.6f, 18.4f); pPath.lineTo(13f, 20.2f); pPath.close();
            c.drawPath(pPath, pLine);
        } else if (icon.equals("plan")) {
            c.drawRoundRect(4.4f, 3f, 19.6f, 21f, 2.2f, 2.2f, pLine);
            c.drawLine(8f, 8.4f, 16f, 8.4f, pLine);
            c.drawLine(8f, 12.4f, 16f, 12.4f, pLine);
            c.drawLine(8f, 16.4f, 12.8f, 16.4f, pLine);
        } else if (icon.equals("trash")) {
            c.drawLine(3.6f, 6.6f, 20.4f, 6.6f, pLine);
            c.drawLine(9f, 6.6f, 9.4f, 3.4f, pLine);
            c.drawLine(14.6f, 3.4f, 15f, 6.6f, pLine);
            pPath.moveTo(6f, 6.6f); pPath.lineTo(7.2f, 20.6f); pPath.lineTo(16.8f, 20.6f); pPath.lineTo(18f, 6.6f);
            c.drawPath(pPath, pLine);
        } else if (icon.equals("plus")) {
            c.drawCircle(12f, 12f, 8.4f, pLine);
            c.drawLine(12f, 7.8f, 12f, 16.2f, pLine);
            c.drawLine(7.8f, 12f, 16.2f, 12f, pLine);
        } else if (icon.equals("more")) {
            c.drawCircle(5.4f, 12f, 1.7f, pFill);
            c.drawCircle(12f, 12f, 1.7f, pFill);
            c.drawCircle(18.6f, 12f, 1.7f, pFill);
        } else if (icon.equals("min")) {
            c.drawLine(5.4f, 12f, 18.6f, 12f, pLine);
        } else if (icon.equals("max")) {
            c.drawRoundRect(5.4f, 5.4f, 18.6f, 18.6f, 1.8f, 1.8f, pLine);
        } else if (icon.equals("close")) {
            c.drawLine(6.4f, 6.4f, 17.6f, 17.6f, pLine);
            c.drawLine(17.6f, 6.4f, 6.4f, 17.6f, pLine);
        } else {
            c.drawCircle(12f, 12f, 8.4f, pLine);
        }
        c.restore();
    }

    private void drawText(Canvas c, String t, float cx, float cy, float size, int color, boolean bold) {
        pText.setColor(color);
        pText.setTextSize(size);
        pText.setTextAlign(Paint.Align.CENTER);
        pText.setTypeface((bold ? TF_SANS_BOLD : TF_SANS));
        c.drawText(t, cx, cy + size * 0.36f, pText);
    }

    private String clip(String s, float maxW) {
        pText.setTextSize(dp(12));
        pText.setTypeface(TF_SANS_BOLD);
        if (pText.measureText(s) <= maxW) return s;
        String out = s;
        while (out.length() > 2 && pText.measureText(out + "…") > maxW) out = out.substring(0, out.length() - 1);
        return out + "…";
    }


    // ---------- النصوص والكروت ----------
    private final Paint pMeasure = new Paint(Paint.ANTI_ALIAS_FLAG);

    private int textWidthPx(TextItem t) {
        float pageW = Math.max(1f, pageRect.width());
        if (t == null || t.text == null || t.text.length() == 0) return (int) (pageW * 0.92f);
        // عرض الصندوق t.w (نسبة من عرض الصفحة) هو اللي بيتحكم في الالتفاف:
        // سحب المقبض الجانبي يوسّعه فوق عرض الصفحة الضيق فتتفك أسطر الآية
        // بالعرض، بدل السقف الثابت القديم اللي كان بيطوّلها بس عند التكبير.
        String key = t.text.hashCode() + "|" + t.text.length() + "|" + t.size + "|" + t.w + "|" + (int) pageW;
        if (t.cwKey != null && t.cwKey.equals(key)) return t.cw;
        pMeasure.setTypeface(tfArabic);
        pMeasure.setTextSize(t.size * d);
        float maxLine = 0f;
        String[] lines = t.text.split("\n");
        for (int i = 0; i < lines.length; i++) {
            float w2 = pMeasure.measureText(lines[i]);
            if (w2 > maxLine) maxLine = w2;
        }
        float desired = pageW * Limits.clampFloat(t.w, 0.08f, 6f, 0.90f);
        int res = (int) Math.ceil(Limits.textLayoutWidth(maxLine + dp(12), desired, dp(22)));
        t.cwKey = key;
        t.cw = res;
        return res;
    }

    // رسم النص العربي بـ StaticLayout (شكل الحروف + اتجاه + التفاف)
    private StaticLayout buildLayout(TextItem t, int maxW) {
        String key = t.text.hashCode() + "|" + t.size + "|" + maxW + "|" + t.color + "|" + d;
        if (t.lay != null && key.equals(t.layKey)) return t.lay;
        TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        tp.setTypeface(tfArabic);
        tp.setTextSize(t.size * d);
        tp.setColor(t.color);
        // جذر علة انفصال النص عن إطاره (حتى 4.0): Align.RIGHT داخل
        // StaticLayout بيزيح الحبر يسارًا بعرض السطر مرة تانية فوق
        // محاذاة التخطيط نفسه (ALIGN_NORMAL مع RTL بيحط السطر عند
        // الحافة اليمنى أصلًا)، فالحروف تظهر بره صندوق التحديد شماله
        // بالكامل والإطار فارغ. الصح LEFT: إحداثيات التخطيط هي مكان
        // الحبر فعليًا، واتجاه RTL مسؤولية التخطيط وحده.
        tp.setTextAlign(Paint.Align.LEFT);
        StaticLayout lay;
        if (Build.VERSION.SDK_INT >= 23) {
            // الاتجاه بيتحدد من أول حرف قوي: عربي → يمين لليسار، إنجليزي → شمال لليمين
            lay = StaticLayout.Builder.obtain(t.text, 0, t.text.length(), tp, maxW)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_RTL)
                    .setLineSpacing(0f, 1.25f)
                    .setIncludePad(false)
                    .build();
        } else {
            lay = new StaticLayout(t.text, tp, maxW, Layout.Alignment.ALIGN_NORMAL, 1.25f, 0f, false);
        }
        // حدود الحروف الفعلية الضيقة: getLineBounds بيرجع صندوق السطر بمقاييس
        // Amiri الضخمة (2.45em) فالتحديد كان صندوقًا فارغًا عملاقًا والنص برّه.
        // الصح: حدود الحروف نفسها من getTextBounds لكل سطر، مزاحة لموضع السطر
        // الأفقي (getLineLeft) وخط أساسه (getLineBaseline).
        RectF bb = null;
        android.graphics.Rect gb = new android.graphics.Rect();
        for (int i = 0; i < lay.getLineCount(); i++) {
            int ls = lay.getLineStart(i), le = lay.getLineEnd(i);
            while (le > ls && (t.text.charAt(le - 1) == '\n' || t.text.charAt(le - 1) == ' ')) le--;
            if (le <= ls) continue;
            tp.getTextBounds(t.text, ls, le, gb);
            float base = lay.getLineBaseline(i);
            // أفقيًا من حدود السطر في التخطيط نفسه (getLineLeft/Right):
            // getTextBounds أفقيًا غير موثوق مع RTL (أصله عند بداية الرسم
            // وقد يكون سالبًا)، وكان بيزيح صندوق التحديد عن الحروف فعليًا.
            // عموديًا حدود الحبر من getTextBounds موثوقة.
            float gl = lay.getLineLeft(i);
            float gr = lay.getLineRight(i);
            if (gr < gl) { float tmp = gl; gl = gr; gr = tmp; }
            if (gr - gl < 1f) continue;
            RectF line = new RectF(gl, base + gb.top, gr, base + gb.bottom);
            if (bb == null) bb = line; else bb.union(line);
        }
        if (bb == null || bb.width() <= 0 || bb.height() <= 0)
            bb = new RectF(0, 0, Math.min(maxW, pMeasure.measureText(t.text)),
                    Math.max(dp(20), t.size * d * 1.2f));
        t.layAdvanceW = bb.width();
        // حدود الحبر الفعلية من التخطيط نفسه (أدق من حدود التقدم،
        // خصوصًا مع Amiri واتجاه RTL) — متاحة من أندرويد 14
        if (Build.VERSION.SDK_INT >= 34) {
            try {
                RectF ink = lay.computeDrawingBoundingBox();
                if (ink != null && ink.width() > 0 && ink.height() > 0) bb = ink;
            } catch (Throwable th) { }
        }
        t.layBounds = bb;
        t.lay = lay;
        t.layKey = key;
        return lay;
    }

    private void drawTexts(Canvas c) {
        Page p = cur();
        for (int i = 0; i < p.texts.size(); i++) {
            TextItem t = p.texts.get(i);
            if (t.text == null || t.text.length() == 0) continue;
            int maxW = textWidthPx(t);
            if (maxW < dp(20)) continue;
            float anchorX = vr.left + t.nx * vr.width();
            float y = vr.top + t.ny * vr.height();
            if (anchorX < -dp(40) || anchorX - maxW > getWidth() + dp(40)
                    || y > getHeight() + dp(40) || y + dp(400) < -dp(40)) continue;
            StaticLayout lay = buildLayout(t, maxW);
            RectF bb = t.layBounds;
            if (isSticker(t)) {
                RectF tr = textRect(t);
                if (tr != null) {
                    float rr = Math.max(tr.width(), tr.height()) * 0.66f * fxPulse(1, i);
                    int col = stickerColor(t.text);
                    pFill.setStyle(Paint.Style.FILL);
                    pFill.setColor(0x26000000);
                    c.drawCircle(tr.centerX() + dp(2), tr.centerY() + dp(3), rr, pFill);
                    pFill.setShader(new android.graphics.RadialGradient(
                            tr.centerX() - rr * 0.35f, tr.centerY() - rr * 0.4f, rr * 1.5f,
                            0xFFFFFFFF, alpha(brighten(col, 0.45f), 0xD9),
                            android.graphics.Shader.TileMode.CLAMP));
                    c.drawCircle(tr.centerX(), tr.centerY(), rr, pFill);
                    pFill.setShader(null);
                    pLine.setStyle(Paint.Style.STROKE);
                    pLine.setColor(alpha(col, 0xCC));
                    pLine.setStrokeWidth(dp(2));
                    c.drawCircle(tr.centerX(), tr.centerY(), rr, pLine);
                    pFill.setColor(0xFFFFD166);
                    starPath(c, tr.centerX() + rr * 0.72f, tr.centerY() - rr * 0.72f, rr * 0.20f);
                }
            }
            c.save();
            c.translate(anchorX - bb.right, y - bb.top);
            lay.draw(c);
            c.restore();
        }
    }

    private boolean isUiPoint(float x, float y) {
        if (y < stripH + dp(4)) return true;
        if (y > dockRects[0].top - dp(6)) return true;
        if (paletteRect.contains(x, y)) return true;
        if (railRect.contains(x, y)) return true;
        if (selType != 0 && (selBar.contains(x, y) || selPlus.contains(x, y) || selMinus.contains(x, y))) return true;
        return false;
    }

    private int pickT = 0, pickI = -1;

    // دالة التقاط واحدة: بتمشي على كل العناصر من الأعلى للأسفل
    private boolean pickAt(float x, float y, float r) {
        Page p = cur();
        pickT = 0; pickI = -1;
        for (int i = p.labs.size() - 1; i >= 0; i--) {
            LabItem li = p.labs.get(i);
            if ("frame".equals(li.kind)) continue;
            if (nearRect(labRect(li), x, y, r)) { pickT = 8; pickI = i; return true; }
        }
        for (int i = p.stamps.size() - 1; i >= 0; i--) {
            if (nearRect(stampRect(p.stamps.get(i)), x, y, r)) { pickT = 4; pickI = i; return true; }
        }
        for (int i = p.notes.size() - 1; i >= 0; i--) {
            if (nearRect(noteRect(p.notes.get(i)), x, y, r)) { pickT = 3; pickI = i; return true; }
        }
        for (int i = p.cards.size() - 1; i >= 0; i--) {
            if (nearRect(cardRect(p.cards.get(i)), x, y, r)) { pickT = 2; pickI = i; return true; }
        }
        for (int i = p.texts.size() - 1; i >= 0; i--) {
            RectF tr = textRect(p.texts.get(i));
            if (tr != null && nearRect(tr, x, y, r)) { pickT = 1; pickI = i; return true; }
        }
        for (int i = p.strokes.size() - 1; i >= 0; i--) {
            Stroke st = p.strokes.get(i);
            if (strokeHit(st, x, y, r)) { pickT = (st.tool == 3) ? 6 : 7; pickI = i; return true; }
        }
        for (int i = p.images.size() - 1; i >= 0; i--) {
            if (nearRect(imageRect(p.images.get(i)), x, y, r)) { pickT = 5; pickI = i; return true; }
        }
        // الإطار الثابت يُلتقط من حدوده فقط، فالكتابة والعناصر جواه حرة
        for (int i = p.labs.size() - 1; i >= 0; i--) {
            LabItem li = p.labs.get(i);
            if (!"frame".equals(li.kind)) continue;
            RectF fr = labRect(li);
            float band = dp(16) + r;
            boolean onBorder = fr.contains(x, y)
                    && (x - fr.left < band || fr.right - x < band || y - fr.top < band || fr.bottom - y < band);
            if (onBorder) { pickT = 8; pickI = i; return true; }
        }
        return false;
    }

    private boolean hitTest(float x, float y) {
        boolean found = pickAt(x, y, dp(2));
        hitT = pickT;
        hitI = pickI;
        return found;
    }

    private void moveSelected(float dx, float dy) {
        Page p = cur();
        if (selTarget() == null) return;
        float nxd = dx / Math.max(1f, vr.width());
        float nyd = dy / Math.max(1f, vr.height());
        if (selType == 1 && selIndex < p.texts.size()) {
            TextItem t = p.texts.get(selIndex); t.nx += nxd; t.ny += nyd;
            clampTextInside(t);
        } else if (selType == 2 && selIndex < p.cards.size()) {
            CardItem t = p.cards.get(selIndex); t.nx += nxd; t.ny += nyd;
        } else if (selType == 3 && selIndex < p.notes.size()) {
            NoteItem t = p.notes.get(selIndex); t.nx += nxd; t.ny += nyd;
        } else if (selType == 4 && selIndex < p.stamps.size()) {
            StampItem t = p.stamps.get(selIndex); t.nx += nxd; t.ny += nyd;
            clampStampInside(t);
        } else if (selType == 5 && selIndex < p.images.size()) {
            ImageItem t = p.images.get(selIndex); t.nx += nxd; t.ny += nyd;
        } else if (selType == 8 && selIndex < p.labs.size()) {
            LabItem t = p.labs.get(selIndex);
            if (t.pinned && uiRect.width() > 0) {
                t.nx += dx / Math.max(1f, uiRect.width());
                t.ny += dy / Math.max(1f, uiRect.height());
            } else { t.nx += nxd; t.ny += nyd; }
        } else if ((selType == 6 || selType == 7) && selIndex < p.strokes.size()) {
            Stroke st = p.strokes.get(selIndex);
            for (int i = 0; i + 1 < st.pts.size(); i += 2) {
                st.pts.set(i, st.pts.get(i) + nxd);
                st.pts.set(i + 1, st.pts.get(i + 1) + nyd);
            }
            st.invalidateBounds();
        }
        invalidate();
    }

    private void startLongPress(final float x, final float y) {
        cancelLp();
        lpRunnable = new Runnable() {
            public void run() { doLongPress(x, y); }
        };
        lpHandler.postDelayed(lpRunnable, 520);
    }

    private void cancelLp() {
        if (lpRunnable != null) {
            lpHandler.removeCallbacks(lpRunnable);
            lpRunnable = null;
        }
    }

    private void doLongPress(float x, float y) {
        lpFired = true;
        pendingDraw = false;
        Page p = cur();
        if (hitTest(x, y)) {
            selType = hitT; selIndex = hitI;
            invalidate();
            return;
        }
        if (tool == 4 && cmd != null && !isUiPoint(x, y)) {
            float nx = (x - vr.left) / Math.max(1f, vr.width());
            float ny = (y - vr.top) / Math.max(1f, vr.height());
            cmd.onTextAt(nx, ny);
        }
    }

    private boolean nearRect(RectF q, float x, float y, float r) {
        float dx = Math.max(q.left - x, Math.max(0f, x - q.right));
        float dy = Math.max(q.top - y, Math.max(0f, y - q.bottom));
        return dx * dx + dy * dy <= r * r;
    }

    private void eraseLineTo(float x, float y) {
        if (lastEraseX < 0) { lastEraseX = x; lastEraseY = y; eraseAt(x, y); return; }
        float r = Math.max(dp(14), penWidth * d * 1.8f);
        float dist = (float) Math.hypot(x - lastEraseX, y - lastEraseY);
        int steps = (int) Math.max(1, Math.min(40, Math.ceil(dist / Math.max(1f, r * 0.45f))));
        for (int i = 1; i <= steps; i++) {
            float t = i / (float) steps;
            eraseAt(lastEraseX + (x - lastEraseX) * t, lastEraseY + (y - lastEraseY) * t);
        }
        float pad = r + dp(10);
        invalidate((int) (Math.min(lastEraseX, x) - pad), (int) (Math.min(lastEraseY, y) - pad),
                (int) (Math.max(lastEraseX, x) + pad), (int) (Math.max(lastEraseY, y) + pad));
        lastEraseX = x; lastEraseY = y;
    }

    private void eraseAt(float x, float y) {
        if (tool == 8 && !eraserTip) {
            // ممحاة العناصر: بتشيل العنصر كله اللي تحت الصباع (نص/صورة/ختم/خط…) وبيتراجع عنها
            if (pickAt(x, y, dp(8)) && removeByPick(pickT, pickI)) {
                selType = 0; selIndex = -1;
                invalidate();
            }
            return;
        }
        float r = Math.max(dp(14), penWidth * d * 1.8f);
        erasePointsAt(x, y, r);
    }


    // تحديد بالضغط المطوّل: نص / كارت / ملاحظة صوتية


    private RectF textRect(TextItem t) {
        if (t == null || t.text == null || t.text.length() == 0) return null;
        int maxW = textWidthPx(t);
        if (maxW < dp(20)) return null;
        buildLayout(t, maxW);
        RectF bb = t.layBounds;
        float anchorX = vr.left + t.nx * vr.width();
        float y = vr.top + t.ny * vr.height();
        float[] box = Limits.textBox(anchorX, y, bb.left, bb.top, bb.right, bb.bottom,
                dp(6), dp(44), dp(36));
        return new RectF(box[0], box[1], box[2], box[3]);
    }

    private RectF strokeRect(Stroke st) {
        if (st == null || st.pts.size() < 4) return null;
        st.ensureBounds();
        float pad = Math.max(dp(6), st.width * d);
        return new RectF(vr.left + st.bx0 * vr.width() - pad, vr.top + st.by0 * vr.height() - pad,
                vr.left + st.bx1 * vr.width() + pad, vr.top + st.by1 * vr.height() + pad);
    }

    private void scaleStroke(Stroke st, float k) {
        RectF r = strokeRect(st);
        if (r == null) return;
        float cx = r.centerX(), cy = r.centerY();
        for (int i = 0; i + 1 < st.pts.size(); i += 2) {
            float px = vr.left + st.pts.get(i) * vr.width();
            float py = vr.top + st.pts.get(i + 1) * vr.height();
            float nx2 = (cx + (px - cx) * k - vr.left) / Math.max(1f, vr.width());
            float ny2 = (cy + (py - cy) * k - vr.top) / Math.max(1f, vr.height());
            st.pts.set(i, nx2);
            st.pts.set(i + 1, ny2);
        }
        st.invalidateBounds();
        st.width = Math.max(0.5f, Math.min(60f, st.width * k));   // السمك يكبر مع التكبير (#12)، والتراجع بيحفظه في snap
    }

    private RectF selTarget() {
        Page p = cur();
        if (selType == 2 && selIndex < p.cards.size()) return cardRect(p.cards.get(selIndex));
        if (selType == 3 && selIndex < p.notes.size()) return noteRect(p.notes.get(selIndex));
        if (selType == 4 && selIndex < p.stamps.size()) return stampRect(p.stamps.get(selIndex));
        if (selType == 1 && selIndex < p.texts.size()) return textRect(p.texts.get(selIndex));
        if (selType == 5 && selIndex < p.images.size()) return imageRect(p.images.get(selIndex));
        if (selType == 8 && selIndex < p.labs.size()) return labRect(p.labs.get(selIndex));
        if ((selType == 6 || selType == 7) && selIndex < p.strokes.size()) return strokeRect(p.strokes.get(selIndex));
        return null;
    }

    private void scaleStep(float k) {
        beginTx();
        applyScale(k);
        endTx();
    }

    private void applyScale(float k) {
        Page p = cur();
        if (selType == 1 && selIndex < p.texts.size()) {
            TextItem t = p.texts.get(selIndex);
            float[] sc = Limits.scaledText(t.size, t.w, k);
            t.size = sc[0]; t.w = sc[1];
        } else if (selType == 2 && selIndex < p.cards.size()) {
            CardItem ci = p.cards.get(selIndex);
            ci.scale = Math.max(0.4f, Math.min(3.5f, ci.scale * k));
        } else if (selType == 3 && selIndex < p.notes.size()) {
            NoteItem ni = p.notes.get(selIndex);
            ni.scale = Math.max(0.5f, Math.min(4f, ni.scale * k));
        } else if (selType == 4 && selIndex < p.stamps.size()) {
            StampItem si = p.stamps.get(selIndex);
            si.scale = Math.max(0.3f, Math.min(4f, si.scale * k));
        } else if (selType == 5 && selIndex < p.images.size()) {
            ImageItem ii = p.images.get(selIndex);
            ii.scale = Math.max(0.25f, Math.min(4f, ii.scale * k));
        } else if (selType == 8 && selIndex < p.labs.size()) {
            LabItem li = p.labs.get(selIndex);
            li.scale = Math.max(0.2f, Math.min(4f, li.scale * k));
        } else if ((selType == 6 || selType == 7) && selIndex < p.strokes.size()) {
            scaleStroke(p.strokes.get(selIndex), k);
        }
        invalidate();
    }

    // تكبير مطلق من نقطة بداية السحب (مش تراكمي مع كل حركة) عشان المقبض يمشي مع الصباع
    private void beginCornerScale(float x, float y) {
        RectF t = selTarget();
        if (t == null) { cornerD0 = 0; return; }
        cornerCx = t.centerX(); cornerCy = t.centerY();
        cornerD0 = (float) Math.max(dp(8), Math.hypot(x - cornerCx, y - cornerCy));
        Page p = cur();
        cornerV0 = 1f;
        if (selType == 1 && selIndex < p.texts.size()) {
            cornerV0 = p.texts.get(selIndex).size;
            cornerW0 = p.texts.get(selIndex).w;
        }
        else if (selType == 2 && selIndex < p.cards.size()) cornerV0 = p.cards.get(selIndex).scale;
        else if (selType == 3 && selIndex < p.notes.size()) cornerV0 = p.notes.get(selIndex).scale;
        else if (selType == 4 && selIndex < p.stamps.size()) cornerV0 = p.stamps.get(selIndex).scale;
        else if (selType == 5 && selIndex < p.images.size()) cornerV0 = p.images.get(selIndex).scale;
        else if (selType == 8 && selIndex < p.labs.size()) cornerV0 = p.labs.get(selIndex).scale;
        else if ((selType == 6 || selType == 7) && selIndex < p.strokes.size()) cornerV0 = p.strokes.get(selIndex).width;
    }

    private void scaleSelected(float x, float y) {
        Page p = cur();
        if (cornerD0 <= 0) return;
        float k = (float) (Math.hypot(x - cornerCx, y - cornerCy) / cornerD0);
        if (k < 0.2f) k = 0.2f; else if (k > 5f) k = 5f;
        if (selType == 1 && selIndex < p.texts.size()) {
            TextItem ti = p.texts.get(selIndex);
            // مقبض الركن يكبّر الحروف وعرض الصندوق معًا، فالإطار يكبر بالعرض
            // والطول بنفس النسبة بدل ما الآية تطول بس وهي ملفوفة ضيقة
            float[] sc = Limits.scaledText(cornerV0, cornerW0, k);
            ti.size = sc[0]; ti.w = sc[1];
        } else if (selType == 2 && selIndex < p.cards.size()) {
            p.cards.get(selIndex).scale = Math.max(0.4f, Math.min(3.5f, cornerV0 * k));
        } else if (selType == 3 && selIndex < p.notes.size()) {
            p.notes.get(selIndex).scale = Math.max(0.5f, Math.min(4f, cornerV0 * k));
        } else if (selType == 4 && selIndex < p.stamps.size()) {
            p.stamps.get(selIndex).scale = Math.max(0.3f, Math.min(4f, cornerV0 * k));
        } else if (selType == 5 && selIndex < p.images.size()) {
            p.images.get(selIndex).scale = Math.max(0.25f, Math.min(4f, cornerV0 * k));
        } else if (selType == 8 && selIndex < p.labs.size()) {
            p.labs.get(selIndex).scale = Math.max(0.2f, Math.min(4f, cornerV0 * k));
        } else if ((selType == 6 || selType == 7) && selIndex < p.strokes.size()) {
            // الخطوط: نسبة من آخر موضع (النقط بتتحرك فعليًا)
            scaleStroke(p.strokes.get(selIndex), k);
            cornerD0 = (float) Math.max(dp(8), Math.hypot(x - cornerCx, y - cornerCy));
        }
        invalidate();
    }

    // سحب مقبض جانبي: يوسّع/يضيّق عرض صندوق النص ويعيد توزيع الأسطر
    // دون تغيير حجم الحروف. المقبض الشمال يحرّك الحافة الشمال واليمين ثابتة
    // (مرساة النص حافته اليمنى)، والمقبض اليمين يحرّك الحافة اليمين والشمال ثابتة.
    private void beginSideResize(int side, float x) {
        Page p = cur();
        if (selType != 1 || selIndex >= p.texts.size()) return;
        TextItem t = p.texts.get(selIndex);
        RectF r = textRect(t);
        dragSide = side;
        sideStartX = x;
        sideStartNx = t.nx;
        sideStartBoxW = (r == null) ? 0f : r.width();
        // البداية من العرض الفعلي للإطار حتى يمشي المقبض مع الصباع فورًا
        float effective = (r == null) ? t.w
                : Math.min(t.w, r.width() / Math.max(1f, pageRect.width()));
        sideStartW = Limits.clampFloat(effective, 0.08f, 6f, t.w);
    }

    private void resizeTextSide(float x) {
        Page p = cur();
        if (dragSide < 0 || selType != 1 || selIndex >= p.texts.size()) return;
        TextItem t = p.texts.get(selIndex);
        float deltaW = (dragSide == 0) ? (sideStartX - x) : (x - sideStartX);
        t.w = Limits.sideTextWidth(sideStartW, deltaW, pageRect.width());
        if (dragSide == 1) {
            RectF r = textRect(t);
            float newW = (r == null) ? sideStartBoxW : r.width();
            t.nx = sideStartNx + (newW - sideStartBoxW) / Math.max(1f, vr.width());
        }
        clampTextInside(t);
        invalidate();
    }

    private void runSelAction(int i) {
        Page p = cur();
        if (i == 0) {
            removeByPick(selType, selIndex);
            selType = 0; selIndex = -1;
        } else if (selType == 4 && selIndex < p.stamps.size()) {
            StampItem si = p.stamps.get(selIndex);
            if (i == 1) si.scale = Math.max(0.4f, si.scale - 0.2f);
            else if (i == 2) si.scale = Math.min(3.5f, si.scale + 0.2f);
            bumpContent();
        } else if (i == 1) {
            if (selType == 1 && selIndex < p.texts.size() && cmd != null) cmd.onEditText(selIndex);
            else if (selType == 8 && selIndex < p.labs.size() && cmd != null) cmd.onEditLab(selIndex);
        }
        invalidate();
    }

    // تغيير لون العنصر المحدد (نص أو خط) من لوحة الألوان
    private void applyColorToSelection(int col) {
        Object it = selItem();
        if (!(it instanceof TextItem) && !(it instanceof Stroke)) return;
        Object before = snap(it);
        if (it instanceof TextItem) ((TextItem) it).color = col; else ((Stroke) it).color = col;
        record(new StateOp(it, before, snap(it)));
    }

    private void drawSelection(Canvas c) {
        try {
            drawSelectionInner(c);
        } catch (Throwable t) {
            selType = 0; selIndex = -1;
            noteErr("التحديد", t);
        }
    }

    private void drawSelectionInner(Canvas c) {
        if (selType == 0) return;
        RectF t = selTarget();
        if (t == null) { selType = 0; return; }
        pLine.setColor(cAccent);
        pLine.setStrokeWidth(dp(1.4f));
        pLine.setStyle(Paint.Style.STROKE);
        pFill.setStyle(Paint.Style.FILL);
        c.drawRect(t, pLine);
        float bh = dp(40), bw = dp(40);
        float barW = bw * 2 + dp(8);
        float bx = getWidth() / 2f - barW / 2f;
        float by = uiRect.bottom - bh - dp(6);
        if (by < stripH + dp(4)) by = stripH + dp(4);
        if (bx < dp(8)) bx = dp(8);
        if (bx + barW > getWidth() - dp(8)) bx = getWidth() - dp(8) - barW;
        selBar.set(bx, by, bx + barW, by + bh);
        pFill.setColor(0x14000000);
        c.drawRoundRect(selBar.left + dp(1), selBar.top + dp(2), selBar.right + dp(1), selBar.bottom + dp(2), dp(14), dp(14), pFill);
        pFill.setColor(0xFFFFFFFF);
        c.drawRoundRect(selBar, dp(14), dp(14), pFill);
        pLine.setColor(cLine);
        pLine.setStrokeWidth(dp(1));
        c.drawRoundRect(selBar, dp(14), dp(14), pLine);
        // شريط حجم رأسي في أقصى الشمال
        float rr = dp(17);
        float bx2 = dp(4) + rr;
        float by2 = paletteRect.bottom + dp(14) + rr;
        if (by2 + rr * 3 > uiRect.bottom - dp(8)) by2 = uiRect.top + dp(10) + rr;
        selPlus.set(bx2 - rr, by2 - rr, bx2 + rr, by2 + rr);
        selMinus.set(bx2 - rr, by2 + rr * 2 + dp(4), bx2 + rr, by2 + rr * 4 + dp(4));
        for (int k = 0; k < 2; k++) {
            RectF q = (k == 0) ? selPlus : selMinus;
            pFill.setStyle(Paint.Style.FILL);
            pFill.setColor(0xF2111827);
            c.drawCircle(q.centerX(), q.centerY(), rr, pFill);
            pLine.setColor(N_CYAN);
            pLine.setStrokeWidth(dp(2));
            pLine.setStyle(Paint.Style.STROKE);
            c.drawCircle(q.centerX(), q.centerY(), rr, pLine);
            float e3 = rr * 0.45f;
            c.drawLine(q.centerX() - e3, q.centerY(), q.centerX() + e3, q.centerY(), pLine);
            if (k == 0) c.drawLine(q.centerX(), q.centerY() - e3, q.centerX(), q.centerY() + e3, pLine);
        }
        // أركان التحديد للسحب والتكبير
        hx[0] = t.left; hy[0] = t.top;
        hx[1] = t.right; hy[1] = t.top;
        hx[2] = t.left; hy[2] = t.bottom;
        hx[3] = t.right; hy[3] = t.bottom;
        pFill.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 4; i++) {
            pFill.setColor(0xFFFFFFFF);
            c.drawCircle(hx[i], hy[i], dp(12), pFill);
            pLine.setColor(cAccent);
            pLine.setStrokeWidth(dp(2));
            pLine.setStyle(Paint.Style.STROKE);
            c.drawCircle(hx[i], hy[i], dp(8), pLine);
        }

        // مقابض جانبية للنص/الآية (مش للملصق): سحبها يوسّع العرض ويعيد توزيع الأسطر
        sx[0] = t.left; sy[0] = t.centerY();
        sx[1] = t.right; sy[1] = t.centerY();
        if (selType == 1 && selIndex < cur().texts.size() && !isSticker(cur().texts.get(selIndex))) {
            for (int i = 0; i < 2; i++) {
                RectF pill = new RectF(sx[i] - dp(6), sy[i] - dp(19), sx[i] + dp(6), sy[i] + dp(19));
                pFill.setStyle(Paint.Style.FILL);
                pFill.setColor(0xFFFFFFFF);
                c.drawRoundRect(pill, dp(6), dp(6), pFill);
                pLine.setColor(cAccent);
                pLine.setStrokeWidth(dp(2));
                pLine.setStyle(Paint.Style.STROKE);
                c.drawRoundRect(pill, dp(6), dp(6), pLine);
                c.drawLine(sx[i] - dp(2.5f), sy[i] - dp(8), sx[i] - dp(2.5f), sy[i] + dp(8), pLine);
                c.drawLine(sx[i] + dp(2.5f), sy[i] - dp(8), sx[i] + dp(2.5f), sy[i] + dp(8), pLine);
            }
        }

        String[] ic = new String[]{"trash", "pen"};
        for (int i = 0; i < 2; i++) {
            float x0 = selBar.left + dp(4) + i * bw;
            selBtns[i] = new RectF(x0, selBar.top, x0 + bw, selBar.bottom);
            int col = (i == 0) ? 0xFFC0392B : 0xFF334155;
            drawIcon(c, new RectF(x0 + dp(11), selBar.top + dp(11), x0 + dp(29), selBar.bottom - dp(11)), ic[i], col);
        }
        selBtns[2].setEmpty();
        selBtns[3].setEmpty();
    }

    private RectF noteRect(NoteItem ni) {
        float s = dp(30) * Math.max(0.5f, ni.scale);
        float x = vr.left + ni.nx * vr.width() - s / 2;
        float y = vr.top + ni.ny * vr.height() - s / 2;
        return new RectF(x, y, x + s, y + s);
    }

    private RectF noteBadge(NoteItem ni) {
        RectF r = noteRect(ni);
        float s = Math.max(dp(15), r.width() * 0.42f);
        return new RectF(r.right - s * 0.9f, r.bottom - s * 0.9f, r.right + s * 0.1f, r.bottom + s * 0.1f);
    }

    String playingNote = null;

    void setPlayingNote(String path) { playingNote = path; invalidate(); }

    private void drawNotes(Canvas c) {
        Page p = cur();
        for (int i = 0; i < p.notes.size(); i++) {
            NoteItem ni = p.notes.get(i);
            RectF r = noteRect(ni);
            if (!visibleOnCanvas(c, r)) continue;
            boolean on = playingNote != null && playingNote.equals(ni.path);
            pFill.setColor(on ? 0xFF0E7C86 : 0xFFFFFFFF);
            c.drawCircle(r.centerX(), r.centerY(), r.width() / 2, pFill);
            pLine.setColor(on ? 0xFF0E7C86 : cAccent);
            pLine.setStrokeWidth(dp(1.6f));
            pLine.setStyle(Paint.Style.STROKE);
            c.drawCircle(r.centerX(), r.centerY(), r.width() / 2, pLine);
            if (on) {
                pFill.setColor(0xFFFFFFFF);
                c.drawRect(r.centerX() - dp(4), r.centerY() - dp(4), r.centerX() + dp(4), r.centerY() + dp(4), pFill);
            } else {
                drawIcon(c, new RectF(r.centerX() - dp(8), r.centerY() - dp(8), r.centerX() + dp(8), r.centerY() + dp(8)), "mic", cAccent);
            }
            RectF bd = noteBadge(ni);
            pFill.setStyle(Paint.Style.FILL);
            pFill.setColor(on ? 0xFF0E7C86 : N_CYAN);
            c.drawCircle(bd.centerX(), bd.centerY(), bd.width() / 2f, pFill);
            pPath.reset();
            float bs = bd.width() * 0.30f;
            pPath.moveTo(bd.centerX() - bs * 0.6f, bd.centerY() - bs);
            pPath.lineTo(bd.centerX() - bs * 0.6f, bd.centerY() + bs);
            pPath.lineTo(bd.centerX() + bs, bd.centerY());
            pPath.close();
            pFill.setColor(0xFF111827);
            c.drawPath(pPath, pFill);
        }
    }

    private android.graphics.Bitmap img(String path) {
        return getBmp(path, 1400);
    }

    void addImageAt(float nx, float ny, String path) {
        ImageItem im = new ImageItem();
        im.nx = nx; im.ny = ny; im.path = path; im.scale = 1f;
        exec(new AddOp(cur().images, im, cur().images.size()));
        selType = 5; selIndex = cur().images.size() - 1;
        invalidate();
    }

    private RectF imageRect(ImageItem im) {
        android.graphics.Bitmap b = img(im.path);
        float w = Math.min(dp(240), vr.width() * 0.62f) * Math.max(0.25f, im.scale);
        float h = w;
        if (b != null && b.getWidth() > 0) h = w * b.getHeight() / (float) b.getWidth();
        float x = vr.left + im.nx * vr.width() - w / 2f;
        float y = vr.top + im.ny * vr.height() - h / 2f;
        return new RectF(x, y, x + w, y + h);
    }

    private void drawImages(Canvas c) {
        Page p = cur();
        for (int i = 0; i < p.images.size(); i++) {
            ImageItem im = p.images.get(i);
            RectF r = imageRect(im);
            if (!visibleOnCanvas(c, r)) continue;
            android.graphics.Bitmap b = img(im.path);
            if (b == null) continue;
            pFill.setFilterBitmap(true);
            c.drawBitmap(b, null, r, pFill);
        }
    }

    private RectF cardRect(CardItem ci) {
        float w = Math.min(dp(190), vr.width() * 0.62f) * Math.max(0.5f, ci.scale);
        float h = dp(64) * Math.max(0.5f, ci.scale);
        float x = vr.left + ci.nx * vr.width();
        float y = vr.top + ci.ny * vr.height();
        if (x + w > vr.right - dp(4)) x = vr.right - dp(4) - w;
        if (y + h > vr.bottom - dp(4)) y = vr.bottom - dp(4) - h;
        return new RectF(x, y, x + w, y + h);
    }

    private void drawCards(Canvas c) {
        Page p = cur();
        for (int i = 0; i < p.cards.size(); i++) {
            CardItem ci = p.cards.get(i);
            RectF r = cardRect(ci);
            if (!visibleOnCanvas(c, r)) continue;
            pFill.setColor(0x14000000);
            c.drawRoundRect(new RectF(r.left + dp(1), r.top + dp(2), r.right + dp(1), r.bottom + dp(2)), dp(12), dp(12), pFill);
            pFill.setColor(0xFFFFFFFF);
            c.drawRoundRect(r, dp(12), dp(12), pFill);
            pLine.setColor(cLine);
            pLine.setStrokeWidth(dp(1));
            c.drawRoundRect(r, dp(12), dp(12), pLine);
            RectF ic = new RectF(r.left + dp(10), r.centerY() - dp(12), r.left + dp(34), r.centerY() + dp(12));
            drawIcon(c, ic, ci.kind == 1 ? "play" : "link", cAccent);
            if (ci.hostCache == null) {
                String host = ci.url;
                try { host = new java.net.URL(ci.url).getHost(); } catch (Exception e) { }
                ci.hostCache = (host == null || host.length() == 0) ? ci.url : host;
            }
            String host = (ci.label != null && ci.label.length() > 0) ? ci.label : ci.hostCache;
            pText.setColor(cInk);
            pText.setTextSize(dp(10));
            pText.setTypeface(TF_SANS_BOLD);
            pText.setTextAlign(Paint.Align.RIGHT);
            c.drawText(clipFor(host, r.width() - dp(52)), r.right - dp(10), r.centerY() - dp(2), pText);
            pText.setColor(cMuted);
            pText.setTextSize(dp(10));
            pText.setTypeface(TF_SANS);
            c.drawText(Strings.tr(ci.kind == 1 ? "يوتيوب — اضغط للفتح" : "موقع — اضغط للفتح"), r.right - dp(10), r.centerY() + dp(12), pText);
        }
    }

    private String clipFor(String t, float maxW) {
        if (pText.measureText(t) <= maxW) return t;
        String out = t;
        while (out.length() > 3 && pText.measureText(out + "…") > maxW) out = out.substring(0, out.length() - 1);
        return out + "…";
    }

    // ---------- رسم بطاقات المختبرات (4.5) ----------
    private RectF labRect(LabItem li) {
        float w = dp(li.bw) * Math.max(0.15f, li.scale);
        float h = dp(li.bh) * Math.max(0.15f, li.scale);
        float cx, cy;
        if (li.pinned && uiRect.width() > 0) {
            // مثبّت على منطقة العرض: لا يتحرك مع تحريك/تكبير الصفحة
            cx = uiRect.left + li.nx * uiRect.width();
            cy = uiRect.top + li.ny * uiRect.height();
        } else {
            cx = vr.left + li.nx * vr.width();
            cy = vr.top + li.ny * vr.height();
        }
        return new RectF(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f);
    }

    LabItem labAt(int i) {
        Page p = cur();
        return (i >= 0 && i < p.labs.size()) ? p.labs.get(i) : null;
    }

    void updateLab(int i, String title, String body) {
        LabItem li = labAt(i);
        if (li == null) return;
        Object before = snap(li);
        if ("flash".equals(li.kind) || "quiz".equals(li.kind)) {
            li.front = title; li.back = body;
        } else {
            li.title = title; li.body = body;
        }
        record(new StateOp(li, before, snap(li)));
        invalidate();
    }

    private void drawLabs(Canvas c) {
        Page p = cur();
        // الإطارات الثابتة أولًا (خلف كل شيء) ثم باقي البطاقات
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < p.labs.size(); i++) {
                LabItem li = p.labs.get(i);
                boolean frame = "frame".equals(li.kind);
                if ((pass == 0) != frame) continue;
                RectF r = labRect(li);
                if (!visibleOnCanvas(c, r)) continue;
                drawLab(c, li, r);
            }
        }
    }

    private StaticLayout labLayout(String text, int widthPx, float sizePx, int color, Typeface tf) {
        TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        tp.setTypeface(tf);
        tp.setTextSize(sizePx);
        tp.setColor(color);
        tp.setTextAlign(Paint.Align.LEFT);
        if (Build.VERSION.SDK_INT >= 23) {
            return StaticLayout.Builder.obtain(text, 0, text.length(), tp, Math.max(10, widthPx))
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_RTL)
                    .setLineSpacing(0f, 1.3f)
                    .setIncludePad(false)
                    .build();
        }
        return new StaticLayout(text, tp, Math.max(10, widthPx),
                Layout.Alignment.ALIGN_NORMAL, 1.3f, 0f, false);
    }

    private boolean labUsesAmiri(LabItem li) {
        return "arabic".equals(li.kind) || "worksheet".equals(li.kind)
                || "template".equals(li.kind) || "plan".equals(li.kind) || "flash".equals(li.kind);
    }

    private void drawLab(Canvas c, LabItem li, RectF r) {
        float u = Math.max(0.2f, r.width() / 340f); // وحدة قياس نسبية لعرض البطاقة
        if ("frame".equals(li.kind)) {
            drawFrame(c, li, r, u);
            return;
        }
        boolean flippable = "flash".equals(li.kind) || "quiz".equals(li.kind);
        int accent = (flippable && li.flipped) ? 0xFF12A06A : li.accent;
        // ظل وبطاقة بيضاء بحد ملون
        pFill.setStyle(Paint.Style.FILL);
        pFill.setColor(0x1A000000);
        c.drawRoundRect(r.left + 2 * u, r.top + 3 * u, r.right + 2 * u, r.bottom + 3 * u, 14 * u, 14 * u, pFill);
        pFill.setColor(0xFFFFFFFF);
        c.drawRoundRect(r, 14 * u, 14 * u, pFill);
        pLine.setStyle(Paint.Style.STROKE);
        pLine.setColor(accent);
        pLine.setStrokeWidth(2.2f * u);
        c.drawRoundRect(r, 14 * u, 14 * u, pLine);
        // شريط عنوان
        float headH = 36 * u;
        c.save();
        c.clipRect(r.left, r.top, r.right, r.top + headH);
        pFill.setColor(accent);
        c.drawRoundRect(r, 14 * u, 14 * u, pFill);
        c.restore();
        pText.setTypeface(TF_SANS_BOLD);
        pText.setTextSize(16 * u);
        pText.setColor(0xFFFFFFFF);
        pText.setTextAlign(Paint.Align.RIGHT);
        String title = li.title == null ? "" : li.title;
        if (flippable) title = li.flipped ? "الإجابة ✓" : ("quiz".equals(li.kind) ? "سؤال اختبار ❓" : "بطاقة سؤال ❓");
        c.drawText(clipFor(title, r.width() - 28 * u), r.right - 14 * u, r.top + headH / 2f + 5.5f * u, pText);

        float pad = 14 * u;
        float bodyTop = r.top + headH + 8 * u;
        float bodyBottom = r.bottom - 10 * u;
        float diagramH = 0f;
        if (li.draw != 0 && !flippable) diagramH = Math.min(r.height() * 0.42f, 150 * u);
        String text = flippable ? (li.flipped ? li.back : li.front) : (li.body == null ? "" : li.body);
        if (text == null) text = "";
        float availH = Math.max(20 * u, bodyBottom - diagramH - bodyTop);
        Typeface tf = labUsesAmiri(li) ? tfArabic : TF_SANS;
        float size = (flippable ? 21f : 15.5f) * u;
        StaticLayout lay = labLayout(text, (int) (r.width() - pad * 2), size, cInk, tf);
        while (lay.getHeight() > availH && size > 8.5f * u) {
            size -= 1.2f * u;
            lay = labLayout(text, (int) (r.width() - pad * 2), size, cInk, tf);
        }
        c.save();
        c.clipRect(r.left + 4 * u, bodyTop, r.right - 4 * u, bodyTop + availH + 4 * u);
        c.translate(r.left + pad, bodyTop);
        lay.draw(c);
        c.restore();
        if (diagramH > 0) {
            RectF dr = new RectF(r.left + pad, r.bottom - diagramH - 8 * u, r.right - pad, r.bottom - 8 * u);
            drawLabDiagram(c, li, dr, u);
        }
        if (flippable) {
            pText.setTypeface(TF_SANS);
            pText.setTextSize(11.5f * u);
            pText.setColor(cMuted);
            pText.setTextAlign(Paint.Align.CENTER);
            c.drawText(li.flipped ? "اضغط للرجوع إلى السؤال" : "اضغط البطاقة لقلبها ورؤية الإجابة",
                    r.centerX(), r.bottom - 12 * u, pText);
        }
    }

    private void drawFrame(Canvas c, LabItem li, RectF r, float u) {
        int col = li.accent;
        pFill.setStyle(Paint.Style.FILL);
        pFill.setColor(alpha(col, 0x0D));
        c.drawRoundRect(r, 16 * u, 16 * u, pFill);
        pLine.setStyle(Paint.Style.STROKE);
        pLine.setColor(col);
        if (li.style == 1) {
            pLine.setStrokeWidth(3f * u);
            pLine.setPathEffect(new android.graphics.DashPathEffect(new float[]{14 * u, 9 * u}, 0));
            c.drawRoundRect(r, 16 * u, 16 * u, pLine);
            pLine.setPathEffect(null);
        } else if (li.style == 2) {
            // أركان سميكة فقط
            pLine.setStrokeWidth(6f * u);
            float L = Math.min(r.width(), r.height()) * 0.16f;
            float[][] corners = {{r.left, r.top, 1, 1}, {r.right, r.top, -1, 1},
                    {r.left, r.bottom, 1, -1}, {r.right, r.bottom, -1, -1}};
            for (int i = 0; i < 4; i++) {
                c.drawLine(corners[i][0], corners[i][1], corners[i][0] + corners[i][2] * L, corners[i][1], pLine);
                c.drawLine(corners[i][0], corners[i][1], corners[i][0], corners[i][1] + corners[i][3] * L, pLine);
            }
            pLine.setStrokeWidth(1.4f * u);
            pLine.setColor(alpha(col, 0x66));
            c.drawRoundRect(r, 16 * u, 16 * u, pLine);
        } else if (li.style == 3) {
            pLine.setStrokeWidth(7f * u);
            c.drawRoundRect(r, 20 * u, 20 * u, pLine);
            pLine.setStrokeWidth(1.6f * u);
            pLine.setColor(0xFFFFFFFF);
            RectF inner = new RectF(r.left + 7 * u, r.top + 7 * u, r.right - 7 * u, r.bottom - 7 * u);
            c.drawRoundRect(inner, 15 * u, 15 * u, pLine);
        } else {
            pLine.setStrokeWidth(3.2f * u);
            c.drawRoundRect(r, 16 * u, 16 * u, pLine);
            pLine.setStrokeWidth(1.4f * u);
            RectF inner = new RectF(r.left + 6 * u, r.top + 6 * u, r.right - 6 * u, r.bottom - 6 * u);
            c.drawRoundRect(inner, 12 * u, 12 * u, pLine);
        }
        // شارة صغيرة: الإطار ثابت ويُكتب فوقه
        String tag = "📌 إطار ثابت";
        pText.setTypeface(TF_SANS_BOLD);
        pText.setTextSize(11 * u);
        float tw = pText.measureText(tag) + 16 * u;
        RectF chip = new RectF(r.right - tw - 8 * u, r.top + 8 * u, r.right - 8 * u, r.top + 30 * u);
        pFill.setColor(col);
        c.drawRoundRect(chip, 11 * u, 11 * u, pFill);
        pText.setColor(0xFFFFFFFF);
        pText.setTextAlign(Paint.Align.CENTER);
        c.drawText(tag, chip.centerX(), chip.centerY() + 4 * u, pText);
    }

    private double[] labParams(LabItem li) {
        if (li.params == null || li.params.length() == 0) return new double[0];
        String[] parts = li.params.split(",");
        double[] out = new double[parts.length];
        for (int i = 0; i < parts.length; i++) out[i] = Labs.parseNum(parts[i], 0);
        return out;
    }

    private void drawLabDiagram(Canvas c, LabItem li, RectF r, float u) {
        double[] pm = labParams(li);
        pLine.setStyle(Paint.Style.STROKE);
        pFill.setStyle(Paint.Style.FILL);
        int col = li.accent;
        try {
            switch (li.draw) {
                case 1: { // رسم دالة
                    double a = pm.length > 0 ? pm[0] : 1, b = pm.length > 1 ? pm[1] : 0, cc = pm.length > 2 ? pm[2] : 0;
                    float cx = r.centerX(), cy = r.centerY();
                    float sx = r.width() / 11f;
                    double ymax = 1;
                    for (double x = -5; x <= 5; x += 0.25) ymax = Math.max(ymax, Math.abs(a * x * x + b * x + cc));
                    float sy = (r.height() / 2f - 6 * u) / (float) ymax;
                    pLine.setColor(0xFFD7E0EA); pLine.setStrokeWidth(1f * u);
                    for (int gx = -5; gx <= 5; gx++) c.drawLine(cx + gx * sx, r.top, cx + gx * sx, r.bottom, pLine);
                    pLine.setColor(0xFF94A3B8); pLine.setStrokeWidth(1.6f * u);
                    c.drawLine(r.left, cy, r.right, cy, pLine);
                    c.drawLine(cx, r.top, cx, r.bottom, pLine);
                    pText.setTypeface(TF_SANS); pText.setTextSize(11 * u); pText.setColor(cMuted);
                    pText.setTextAlign(Paint.Align.LEFT);
                    c.drawText("س", r.right - 12 * u, cy - 5 * u, pText);
                    c.drawText("ص", cx + 5 * u, r.top + 12 * u, pText);
                    Path path = new Path();
                    boolean started = false;
                    for (double x = -5; x <= 5.001; x += 0.1) {
                        double y = a * x * x + b * x + cc;
                        float px = cx + (float) x * sx;
                        float py = cy - (float) y * sy;
                        if (py < r.top - 20 * u || py > r.bottom + 20 * u) { started = false; continue; }
                        if (!started) { path.moveTo(px, py); started = true; } else path.lineTo(px, py);
                    }
                    pLine.setColor(col); pLine.setStrokeWidth(3f * u);
                    c.drawPath(path, pLine);
                    break;
                }
                case 2: { // مثلث قائم
                    float x0 = r.left + 30 * u, y0 = r.bottom - 22 * u;
                    float x1 = r.right - 40 * u, y1 = r.top + 14 * u;
                    Path t = new Path();
                    t.moveTo(x0, y0); t.lineTo(x1, y0); t.lineTo(x0, y1); t.close();
                    pFill.setColor(alpha(col, 0x2E)); c.drawPath(t, pFill);
                    pLine.setColor(col); pLine.setStrokeWidth(3f * u); c.drawPath(t, pLine);
                    pLine.setStrokeWidth(2f * u);
                    c.drawRect(x0, y0 - 16 * u, x0 + 16 * u, y0, pLine);
                    pText.setTypeface(TF_SANS_BOLD); pText.setTextSize(13 * u); pText.setColor(cInk);
                    pText.setTextAlign(Paint.Align.CENTER);
                    if (pm.length > 1) {
                        c.drawText(Labs.fmt(pm[0]), (x0 + x1) / 2f, y0 + 16 * u, pText);
                        c.drawText(Labs.fmt(pm[1]), x0 - 14 * u, (y0 + y1) / 2f, pText);
                        c.drawText(Labs.fmt(Math.hypot(pm[0], pm[1])), (x0 + x1) / 2f + 16 * u, (y0 + y1) / 2f, pText);
                    }
                    break;
                }
                case 3: { // مستطيل
                    RectF q = new RectF(r.left + 34 * u, r.top + 12 * u, r.right - 34 * u, r.bottom - 24 * u);
                    pFill.setColor(alpha(col, 0x2E)); c.drawRect(q, pFill);
                    pLine.setColor(col); pLine.setStrokeWidth(3f * u); c.drawRect(q, pLine);
                    pLine.setStrokeWidth(1.6f * u); pLine.setColor(alpha(col, 0x99));
                    c.drawLine(q.left, q.bottom, q.right, q.top, pLine);
                    pText.setTypeface(TF_SANS_BOLD); pText.setTextSize(13 * u); pText.setColor(cInk);
                    pText.setTextAlign(Paint.Align.CENTER);
                    if (pm.length > 1) {
                        c.drawText(Labs.fmt(pm[0]), q.centerX(), q.bottom + 16 * u, pText);
                        c.drawText(Labs.fmt(pm[1]), q.left - 14 * u, q.centerY(), pText);
                    }
                    break;
                }
                case 4: { // دائرة
                    float rad = Math.min(r.width(), r.height()) / 2f - 14 * u;
                    float cx = r.centerX(), cy = r.centerY();
                    pFill.setColor(alpha(col, 0x2E)); c.drawCircle(cx, cy, rad, pFill);
                    pLine.setColor(col); pLine.setStrokeWidth(3f * u); c.drawCircle(cx, cy, rad, pLine);
                    pLine.setStrokeWidth(2.2f * u);
                    c.drawLine(cx, cy, cx + rad * 0.72f, cy - rad * 0.72f, pLine);
                    pFill.setColor(col); c.drawCircle(cx, cy, 3.5f * u, pFill);
                    pText.setTypeface(TF_SANS_BOLD); pText.setTextSize(13 * u); pText.setColor(cInk);
                    pText.setTextAlign(Paint.Align.CENTER);
                    if (pm.length > 0) c.drawText("نق = " + Labs.fmt(pm[0]), cx + rad * 0.36f, cy - rad * 0.36f - 6 * u, pText);
                    break;
                }
                case 5: { // كسر: شريط ودائرة
                    long num = pm.length > 0 ? Math.round(pm[0]) : 1;
                    long den = pm.length > 1 ? Math.max(1, Math.round(pm[1])) : 2;
                    float barW = r.width() * 0.56f, barH = 30 * u;
                    float bx = r.left + 8 * u, by = r.centerY() - barH / 2f;
                    float seg = barW / Math.min(den, 24);
                    for (long i = 0; i < Math.min(den, 24); i++) {
                        RectF q = new RectF(bx + i * seg, by, bx + (i + 1) * seg, by + barH);
                        pFill.setColor(i < num ? col : 0xFFE8EEF4);
                        c.drawRect(q, pFill);
                        pLine.setColor(0xFFFFFFFF); pLine.setStrokeWidth(1.6f * u); c.drawRect(q, pLine);
                    }
                    float rad = Math.min(r.height() / 2f - 8 * u, 44 * u);
                    float cx = r.right - rad - 14 * u, cy = r.centerY();
                    pFill.setColor(0xFFE8EEF4); c.drawCircle(cx, cy, rad, pFill);
                    float sweep = (float) (360.0 * Math.min(num, den) / den);
                    pFill.setColor(col);
                    c.drawArc(new RectF(cx - rad, cy - rad, cx + rad, cy + rad), -90, sweep, true, pFill);
                    pLine.setColor(col); pLine.setStrokeWidth(2.4f * u); c.drawCircle(cx, cy, rad, pLine);
                    break;
                }
                case 6: { // قيمة مكانية: صناديق أرقام
                    long n = pm.length > 0 ? Math.abs(Math.round(pm[0])) : 0;
                    String digits = String.valueOf(n);
                    int[] cols = {0xFF2F6BFF, 0xFF12A06A, 0xFFE2A03C, 0xFF7C5CFC, 0xFFFF2D95, 0xFF00B8D9, 0xFFE23B3B};
                    float bw = Math.min(52 * u, r.width() / Math.max(1, digits.length()) - 6 * u);
                    float total = digits.length() * (bw + 6 * u) - 6 * u;
                    float x = r.centerX() - total / 2f;
                    for (int i = 0; i < digits.length(); i++) {
                        int pos = digits.length() - 1 - i;
                        RectF q = new RectF(x, r.top + 8 * u, x + bw, r.top + 8 * u + bw);
                        pFill.setColor(cols[Math.min(pos, cols.length - 1)]);
                        c.drawRoundRect(q, 9 * u, 9 * u, pFill);
                        pText.setTypeface(TF_SANS_BOLD); pText.setTextSize(bw * 0.52f);
                        pText.setColor(0xFFFFFFFF); pText.setTextAlign(Paint.Align.CENTER);
                        c.drawText(String.valueOf(digits.charAt(i)), q.centerX(), q.centerY() + bw * 0.19f, pText);
                        pText.setTextSize(10.5f * u); pText.setColor(cMuted);
                        String place = pos < Labs.PLACE_NAMES.length ? Labs.PLACE_NAMES[pos] : "";
                        c.drawText(place, q.centerX(), q.bottom + 15 * u, pText);
                        x += bw + 6 * u;
                    }
                    break;
                }
                case 7: { // شبكة ضرب: نموذج مساحة
                    long a = pm.length > 0 ? Math.round(pm[0]) : 0;
                    long b = pm.length > 1 ? Math.round(pm[1]) : 0;
                    long aT = (a / 10) * 10, aO = a % 10, bT = (b / 10) * 10, bO = b % 10;
                    float gx = r.left + 44 * u, gy = r.top + 8 * u;
                    float gw = r.width() - 56 * u, gh = r.height() - 20 * u;
                    float splitX = (a > 0) ? gx + gw * (aT / (float) a) : gx + gw / 2f;
                    float splitY = (b > 0) ? gy + gh * (bT / (float) b) : gy + gh / 2f;
                    int[] fills = {0xFF2F6BFF, 0xFF12A06A, 0xFFE2A03C, 0xFF7C5CFC};
                    RectF[] cells = {
                            new RectF(gx, gy, splitX, splitY), new RectF(splitX, gy, gx + gw, splitY),
                            new RectF(gx, splitY, splitX, gy + gh), new RectF(splitX, splitY, gx + gw, gy + gh)};
                    long[] vals = {aT * bT, aO * bT, aT * bO, aO * bO};
                    for (int i = 0; i < 4; i++) {
                        if (cells[i].width() < 2 || cells[i].height() < 2) continue;
                        pFill.setColor(alpha(fills[i], 0x38)); c.drawRect(cells[i], pFill);
                        pLine.setColor(fills[i]); pLine.setStrokeWidth(2f * u); c.drawRect(cells[i], pLine);
                        pText.setTypeface(TF_SANS_BOLD); pText.setTextSize(14 * u); pText.setColor(cInk);
                        pText.setTextAlign(Paint.Align.CENTER);
                        c.drawText(String.valueOf(vals[i]), cells[i].centerX(), cells[i].centerY() + 5 * u, pText);
                    }
                    pText.setTypeface(TF_SANS_BOLD); pText.setTextSize(12 * u); pText.setColor(cMuted);
                    c.drawText(String.valueOf(aT), (gx + splitX) / 2f, gy - 2 * u + 12 * u, pText);
                    c.drawText(String.valueOf(aO), (splitX + gx + gw) / 2f, gy - 2 * u + 12 * u, pText);
                    break;
                }
                case 8: { // جسيمات حالات المادة
                    double temp = pm.length > 0 ? pm[0] : 25;
                    int state = Labs.waterState(temp);
                    int colsN = state == 2 ? 6 : 9, rowsN = state == 2 ? 4 : 5;
                    java.util.Random rnd = new java.util.Random(42);
                    for (int i = 0; i < colsN; i++) {
                        for (int j = 0; j < rowsN; j++) {
                            float px = r.left + (i + 0.5f) * r.width() / colsN;
                            float py = r.top + (j + 0.5f) * r.height() / rowsN;
                            float jitter = state == 0 ? 1.5f * u : (state == 1 ? 6f * u : 16f * u);
                            px += (rnd.nextFloat() - 0.5f) * 2 * jitter;
                            py += (rnd.nextFloat() - 0.5f) * 2 * jitter;
                            float rad = state == 2 ? 7f * u : 9f * u;
                            pFill.setColor(state == 0 ? 0xFF7DD3FC : (state == 1 ? 0xFF2F6BFF : 0xFF94A3B8));
                            c.drawCircle(px, py, rad, pFill);
                            pFill.setColor(0x66FFFFFF);
                            c.drawCircle(px - rad * 0.3f, py - rad * 0.3f, rad * 0.35f, pFill);
                        }
                    }
                    break;
                }
                case 9: { // طفو: حوض وجسم
                    double objD = pm.length > 0 ? pm[0] : 600;
                    double fluD = pm.length > 1 ? pm[1] : 1000;
                    float frac = fluD > 0 ? (float) Math.min(1.0, objD / fluD) : 1f;
                    RectF tank = new RectF(r.left + 30 * u, r.top + 16 * u, r.right - 30 * u, r.bottom - 8 * u);
                    float waterTop = tank.top + tank.height() * 0.34f;
                    pFill.setColor(0x5538BDF8);
                    c.drawRect(tank.left, waterTop, tank.right, tank.bottom, pFill);
                    pLine.setColor(0xFF38BDF8); pLine.setStrokeWidth(2.4f * u);
                    c.drawLine(tank.left, waterTop, tank.right, waterTop, pLine);
                    float bw2 = tank.width() * 0.34f, bh2 = tank.height() * 0.52f;
                    float bx = tank.centerX() - bw2 / 2f;
                    float by = (objD < fluD) ? waterTop - bh2 * (1f - frac) : tank.bottom - bh2 - 4 * u;
                    pFill.setColor(0xFFE2A03C);
                    c.drawRoundRect(bx, by, bx + bw2, by + bh2, 6 * u, 6 * u, pFill);
                    pLine.setColor(0xFFB7791F); pLine.setStrokeWidth(2.2f * u);
                    c.drawRoundRect(bx, by, bx + bw2, by + bh2, 6 * u, 6 * u, pLine);
                    pLine.setColor(0xFF64748B); pLine.setStrokeWidth(3f * u);
                    c.drawLine(tank.left, tank.top, tank.left, tank.bottom, pLine);
                    c.drawLine(tank.left, tank.bottom, tank.right, tank.bottom, pLine);
                    c.drawLine(tank.right, tank.top, tank.right, tank.bottom, pLine);
                    break;
                }
                case 10: { // دائرة كهربية: بطارية ومقاومة
                    float x0 = r.left + 26 * u, x1 = r.right - 26 * u;
                    float y0 = r.top + 26 * u, y1 = r.bottom - 26 * u;
                    pLine.setColor(0xFF334155); pLine.setStrokeWidth(2.6f * u);
                    c.drawLine(x0, y0, x1, y0, pLine);
                    c.drawLine(x1, y0, x1, y1, pLine);
                    c.drawLine(x1, y1, x0, y1, pLine);
                    // مقاومة متعرجة على الشمال
                    Path zig = new Path();
                    float zy0 = y0 + (y1 - y0) * 0.22f, zy1 = y1 - (y1 - y0) * 0.22f;
                    zig.moveTo(x0, y0);
                    zig.lineTo(x0, zy0);
                    int teeth = 6;
                    for (int i = 0; i < teeth; i++) {
                        float yy = zy0 + (zy1 - zy0) * (i + 0.5f) / teeth;
                        zig.lineTo(x0 + ((i % 2 == 0) ? 12 * u : -12 * u), yy);
                    }
                    zig.lineTo(x0, zy1);
                    zig.lineTo(x0, y1);
                    pLine.setColor(col);
                    c.drawPath(zig, pLine);
                    // بطارية على اليمين
                    float my = (y0 + y1) / 2f;
                    pLine.setColor(0xFF334155); pLine.setStrokeWidth(3.4f * u);
                    c.drawLine(x1 - 16 * u, my - 8 * u, x1 + 16 * u, my - 8 * u, pLine);
                    pLine.setStrokeWidth(6f * u);
                    c.drawLine(x1 - 8 * u, my + 8 * u, x1 + 8 * u, my + 8 * u, pLine);
                    pText.setTypeface(TF_SANS_BOLD); pText.setTextSize(12.5f * u); pText.setColor(cInk);
                    pText.setTextAlign(Paint.Align.CENTER);
                    if (pm.length > 1) {
                        c.drawText("R = " + Labs.fmt(pm[1]) + "Ω", x0 + 34 * u, my, pText);
                        c.drawText("V = " + Labs.fmt(pm[0]) + "V", x1 - 40 * u, my - 18 * u, pText);
                    }
                    break;
                }
                default: { // 11/12: سطور كتابة
                    pLine.setColor(0xFFD7E0EA); pLine.setStrokeWidth(1.4f * u);
                    for (float y = r.top + 18 * u; y < r.bottom; y += 26 * u)
                        c.drawLine(r.left, y, r.right, y, pLine);
                    break;
                }
            }
        } catch (Throwable t) { /* رسم توضيحي لا يكسر البطاقة أبدًا */ }
    }

    // حفظ بطاقة (ورقة عمل A4) صورة PNG للطباعة: 1240×1754 تقريبًا A4 عند 150dpi
    void exportLabPng(final LabItem li, final ExportDone cb) {
        if (li == null) { cb.done("مفيش بطاقة لتصديرها"); return; }
        final Bitmap b = Bitmap.createBitmap(1240, 1754, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.drawColor(Color.WHITE);
        float w = 1120f;
        float h = Math.min(1630f, w * li.bh / Math.max(1f, li.bw));
        if ("worksheet".equals(li.kind)) h = 1630f;
        RectF r = new RectF(60, 60, 60 + w, 60 + h);
        // u داخل drawLab متناسب مع العرض، فالنص يكبر مع الصورة تلقائيًا
        drawLab(c, li, r);
        final String name = safeFileName(li.title) + "-" + System.currentTimeMillis() + ".png";
        final Context ctx = getContext();
        new Thread(new Runnable() {
            public void run() {
                String msg;
                try {
                    String where = saveOut(ctx, name, "image/png", "img", new OutWriter() {
                        public void write(java.io.OutputStream os) throws Exception {
                            b.compress(Bitmap.CompressFormat.PNG, 100, os);
                        }
                    });
                    msg = "ورقة العمل اتحفظت صورة للطباعة: " + where;
                } catch (Throwable e) {
                    msg = "مش عارف أحفظ الصورة: " + e.getMessage();
                }
                try { b.recycle(); } catch (Throwable e) { }
                final String m = msg;
                post(new Runnable() { public void run() { cb.done(m); } });
            }
        }).start();
    }

    static final String[] STAMP_NAMES = {"نجمة", "نجمتين", "٣ نجوم", "أحسنت", "ممتاز", "عاش", "صح", "ممتاز جدًا",
            "وجه مبتسم", "وجه ممتاز", "قلوب", "تاج", "كأس", "ميدالية", "بالونة", "رائع"};

    void addStamp(int kind) {
        StampItem si = new StampItem();
        si.nx = 0.5f; si.ny = 0.30f; si.kind = kind; si.scale = 1f;
        exec(new AddOp(cur().stamps, si, cur().stamps.size()));
        selType = 4; selIndex = cur().stamps.size() - 1;
        clampStampInside(si);
        RectF r = stampRect(si);
        int col = (kind == 10) ? 0xFFE23B3B : ((kind == 14) ? 0xFFFF2D95 : 0xFFFFB300);
        int bt = (kind == 10) ? 3 : ((kind == 0 || kind == 1 || kind == 2 || kind == 11 || kind == 12 || kind == 13) ? 2 : 0);
        celebrateElement(r.centerX(), r.centerY(), stampSound(kind), stampWord(kind), col, bt);
        markFx(4, selIndex);
        invalidate();
    }

    // الختم/الملصق يتحرك بحرية داخل السبورة المرئية ولا يضيع برّه الشاشة
    private void clampStampInside(StampItem si) {
        try {
            RectF r = stampRect(si);
            RectF b = (uiRect.width() > 0 && uiRect.height() > 0) ? uiRect : vr;
            float[] dxy = Limits.clampBoxDelta(r.left, r.top, r.right, r.bottom,
                    b.left, b.top, b.right, b.bottom, dp(4));
            si.nx += dxy[0] / Math.max(1f, vr.width());
            si.ny += dxy[1] / Math.max(1f, vr.height());
        } catch (Throwable th) { }
    }

    private RectF stampRect(StampItem si) {
        float sz = dp(58) * si.scale * zoom;
        float cx = vr.left + si.nx * vr.width();
        float cy = vr.top + si.ny * vr.height();
        return new RectF(cx - sz, cy - sz * 0.62f, cx + sz, cy + sz * 0.62f);
    }

    private void drawStamps(Canvas c) {
        Page p = cur();
        for (int i = 0; i < p.stamps.size(); i++) {
            StampItem si = p.stamps.get(i);
            RectF r = stampRect(si);
            if (!visibleOnCanvas(c, r)) continue;
            drawStamp(c, si.kind, r.centerX(), r.centerY(), r.width() / 2f * fxPulse(4, i));
        }
    }

    void drawStamp(Canvas c, int kind, float cx, float cy, float r) {
        pFill.setStyle(Paint.Style.FILL);
        pLine.setStyle(Paint.Style.STROKE);
        pLine.setStrokeCap(Paint.Cap.ROUND);
        pLine.setStrokeJoin(Paint.Join.ROUND);
        int gold = 0xFFFFB300, green = 0xFF12A06A, teal = 0xFF0E7C86, red = 0xFFE23B3B;
        long now = System.currentTimeMillis();
        if (kind == 0 || kind == 1 || kind == 2) {
            int n = kind + 1;
            for (int i = 0; i < n; i++) {
                float off = (i - (n - 1) / 2f) * r * 0.62f;
                float sr = r * 0.40f;
                pFill.setColor(0x33000000);
                starPath(c, cx + off + dp(1.5f), cy + dp(2.5f), sr);
                pFill.setShader(new android.graphics.RadialGradient(cx + off - sr * 0.3f, cy - sr * 0.35f, sr * 1.4f,
                        0xFFFFE082, gold, android.graphics.Shader.TileMode.CLAMP));
                starPath(c, cx + off, cy, sr);
                pFill.setShader(null);
                pFill.setColor(0xB3FFFFFF);
                c.drawCircle(cx + off - sr * 0.22f, cy - sr * 0.28f, sr * 0.13f, pFill);
            }
        } else if (kind == 6) {
            pFill.setShader(new android.graphics.RadialGradient(cx - r * 0.18f, cy - r * 0.2f, r,
                    0xFF69F0AE, green, android.graphics.Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, r * 0.50f, pFill);
            pFill.setShader(null);
            pLine.setColor(0xFFFFFFFF);
            pLine.setStrokeWidth(Math.max(dp(3), r * 0.10f));
            pPath.reset();
            pPath.moveTo(cx - r * 0.24f, cy + r * 0.02f);
            pPath.lineTo(cx - r * 0.06f, cy + r * 0.20f);
            pPath.lineTo(cx + r * 0.27f, cy - r * 0.22f);
            c.drawPath(pPath, pLine);
            pFill.setColor(0xFFFFD166);
            starPath(c, cx + r * 0.42f, cy - r * 0.42f, r * 0.16f);
        } else if (kind == 8 || kind == 9) {
            pFill.setShader(new android.graphics.RadialGradient(cx - r * 0.18f, cy - r * 0.22f, r,
                    0xFFFFF59D, 0xFFFFD166, android.graphics.Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, r * 0.52f, pFill);
            pFill.setShader(null);
            pLine.setColor(0xFFF9A825);
            pLine.setStrokeWidth(dp(1.6f));
            c.drawCircle(cx, cy, r * 0.52f, pLine);
            pFill.setColor(0xFF3B2F0B);
            c.drawCircle(cx - r * 0.17f, cy - r * 0.12f, r * 0.055f, pFill);
            c.drawCircle(cx + r * 0.17f, cy - r * 0.12f, r * 0.055f, pFill);
            pFill.setColor(0xFFFF8A80);
            c.drawCircle(cx - r * 0.32f, cy + r * 0.10f, r * 0.10f, pFill);
            c.drawCircle(cx + r * 0.32f, cy + r * 0.10f, r * 0.10f, pFill);
            pLine.setColor(0xFF3B2F0B);
            pLine.setStrokeWidth(Math.max(dp(2), r * 0.055f));
            pPath.reset();
            if (kind == 8) pPath.addArc(cx - r * 0.24f, cy - r * 0.04f, cx + r * 0.24f, cy + r * 0.34f, 12, 156);
            else {
                pPath.moveTo(cx - r * 0.24f, cy + r * 0.12f);
                pPath.quadTo(cx, cy + r * 0.30f, cx + r * 0.24f, cy + r * 0.12f);
            }
            c.drawPath(pPath, pLine);
            if (kind == 9) {
                pFill.setColor(gold);
                starPath(c, cx + r * 0.44f, cy - r * 0.44f, r * 0.18f);
            }
        } else if (kind == 10) {
            int[] cols = {0xFFFF2D95, red, 0xFFFF7043};
            float[][] pos = {{-0.24f, -0.08f, 0.27f}, {0.24f, -0.08f, 0.27f}, {0f, 0.14f, 0.34f}};
            for (int i = 0; i < 3; i++) {
                pFill.setShader(new android.graphics.RadialGradient(
                        cx + pos[i][0] * r - r * 0.08f, cy + pos[i][1] * r - r * 0.1f, r * 0.55f,
                        brighten(cols[i], 0.45f), cols[i], android.graphics.Shader.TileMode.CLAMP));
                heartPath(c, cx + pos[i][0] * r, cy + pos[i][1] * r, r * pos[i][2]);
                pFill.setShader(null);
                pFill.setColor(0x99FFFFFF);
                c.drawCircle(cx + pos[i][0] * r - r * 0.08f, cy + pos[i][1] * r - r * 0.10f, r * 0.045f, pFill);
            }
        } else if (kind == 11) {
            pFill.setShader(new android.graphics.LinearGradient(cx - r * 0.5f, cy - r * 0.4f, cx + r * 0.5f, cy + r * 0.3f,
                    0xFFFFE082, gold, android.graphics.Shader.TileMode.CLAMP));
            pPath.reset();
            pPath.moveTo(cx - r * 0.46f, cy + r * 0.30f);
            pPath.lineTo(cx - r * 0.52f, cy - r * 0.34f);
            pPath.lineTo(cx - r * 0.20f, cy - r * 0.06f);
            pPath.lineTo(cx, cy - r * 0.44f);
            pPath.lineTo(cx + r * 0.20f, cy - r * 0.06f);
            pPath.lineTo(cx + r * 0.52f, cy - r * 0.34f);
            pPath.lineTo(cx + r * 0.46f, cy + r * 0.30f);
            pPath.close();
            c.drawPath(pPath, pFill);
            pFill.setShader(null);
            pFill.setColor(0xFFFF8F00);
            c.drawRoundRect(cx - r * 0.46f, cy + r * 0.22f, cx + r * 0.46f, cy + r * 0.38f, r * 0.06f, r * 0.06f, pFill);
            int[] gems = {0xFFE23B3B, 0xFF2979FF, 0xFF12A06A};
            for (int i = 0; i < 3; i++) {
                pFill.setColor(gems[i]);
                c.drawCircle(cx + (i - 1) * r * 0.26f, cy + r * 0.08f, r * 0.075f, pFill);
                pFill.setColor(0xCCFFFFFF);
                c.drawCircle(cx + (i - 1) * r * 0.26f - r * 0.025f, cy + r * 0.05f, r * 0.025f, pFill);
            }
            pFill.setColor(0xFFFFD166);
            c.drawCircle(cx - r * 0.52f, cy - r * 0.38f, r * 0.09f, pFill);
            c.drawCircle(cx, cy - r * 0.48f, r * 0.10f, pFill);
            c.drawCircle(cx + r * 0.52f, cy - r * 0.38f, r * 0.09f, pFill);
        } else if (kind == 12) {
            drawTrophy(c, cx, cy, r * 0.62f);
        } else if (kind == 13) {
            drawMedal(c, cx, cy - r * 0.08f, r * 0.58f, now);
        } else if (kind == 14) {
            drawBalloon(c, cx, cy - r * 0.18f, r * 0.46f, 0xFFFF2D95, 1.3f, now);
        } else {
            String txt = Strings.tr(STAMP_NAMES[Limits.clampInt(kind, 0, STAMP_NAMES.length - 1)]);
            int col = (kind == 3) ? green : (kind == 4) ? teal : (kind == 5) ? 0xFFFF9100
                    : (kind == 15) ? 0xFF7C5CFC : red;
            float w = r * 1.72f, h = r * 0.72f;
            pFill.setColor(0x33000000);
            c.drawRoundRect(cx - w / 2 + dp(2), cy - h / 2 + dp(3), cx + w / 2 + dp(2), cy + h / 2 + dp(3), h * 0.42f, h * 0.42f, pFill);
            pFill.setShader(new android.graphics.LinearGradient(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2,
                    brighten(col, 0.30f), col, android.graphics.Shader.TileMode.CLAMP));
            c.drawRoundRect(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2, h * 0.42f, h * 0.42f, pFill);
            pFill.setShader(null);
            pLine.setColor(0xFFFFFFFF);
            pLine.setStrokeWidth(dp(2));
            c.drawRoundRect(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2, h * 0.42f, h * 0.42f, pLine);
            pFill.setColor(0xFFFFD166);
            starPath(c, cx - w / 2 + h * 0.30f, cy, h * 0.17f);
            starPath(c, cx + w / 2 - h * 0.30f, cy, h * 0.17f);
            pText.setTypeface(TF_SANS_BOLD);
            float ts = h * 0.50f;
            pText.setTextSize(ts);
            while (pText.measureText(txt) > w * 0.72f && ts > dp(8)) {
                ts *= 0.92f;
                pText.setTextSize(ts);
            }
            pText.setColor(0xFFFFFFFF);
            pText.setTextAlign(Paint.Align.CENTER);
            c.drawText(txt, cx, cy + ts * 0.36f, pText);
        }
    }

    // ---------- الطبقات العايمة: ليزر / تركيز / شاشة سودا / مؤقت ----------
    // طرفا دراع العدسة {x1,y1,x2,y2}: من حافة العدسة لتحت يمين بزاوية 45°
    private float[] magHandle() {
        float R = dp(74);
        float a = 0.7071f;
        return new float[]{magX + R * a * 0.92f, magY + R * a * 0.92f,
                magX + (R + dp(64)) * a, magY + (R + dp(64)) * a};
    }

    private void drawOverlays(Canvas c) {
        if (blackOn) {
            pFill.setColor(0xFF000000);
            c.drawRect(0, 0, getWidth(), getHeight(), pFill);
            pText.setColor(0x55FFFFFF);
            pText.setTextSize(dp(10));
            pText.setTextAlign(Paint.Align.CENTER);
            pText.setTypeface(TF_SANS);
            c.drawText(Strings.tr("اضغط في أي مكان للرجوع"), getWidth() / 2f, getHeight() - dp(40), pText);
            return;
        }
        if (focusOn) {
            pPath.reset();
            pPath.setFillType(Path.FillType.EVEN_ODD);
            pPath.addRect(0, 0, getWidth(), getHeight(), Path.Direction.CW);
            pPath.addCircle(focusX, focusY, dp(95), Path.Direction.CW);
            pFill.setColor(0xB3000000);
            c.drawPath(pPath, pFill);
            pLine.setColor(0x66FFFFFF);
            pLine.setStrokeWidth(dp(1.5f));
            c.drawCircle(focusX, focusY, dp(95), pLine);
        }
        if (magnifierOn && magX > 0) {
            float R = dp(74);
            float k = 2.0f;
            c.save();
            pPath.reset();
            pPath.addCircle(magX, magY, R, Path.Direction.CW);
            c.clipPath(pPath);
            pFill.setStyle(Paint.Style.FILL);
            pFill.setColor(0xFFFFFFFF);
            c.drawCircle(magX, magY, R, pFill);
            // تكبير حقيقي حول نقطة اللمس
            c.translate(magX, magY);
            c.scale(k, k);
            c.translate(-magX, -magY);
            drawPaperAndContent(c);
            c.restore();
            // دراع العدسة زي الحقيقية: مائل لتحت يمين، والتحريك منه هو بس
            float[] hp = magHandle();
            pLine.setStyle(Paint.Style.STROKE);
            pLine.setStrokeCap(Paint.Cap.ROUND);
            pLine.setColor(0xFF7C4A21);
            pLine.setStrokeWidth(dp(17));
            c.drawLine(hp[0], hp[1], hp[2], hp[3], pLine);
            pLine.setColor(0xFFB07A3F);
            pLine.setStrokeWidth(dp(11));
            c.drawLine(hp[0], hp[1], hp[2], hp[3], pLine);
            pLine.setColor(0xFFD9A05B);
            pLine.setStrokeWidth(dp(4));
            c.drawLine(hp[0], hp[1], hp[2], hp[3], pLine);
            // حلقات مسكة على الدراع
            pLine.setColor(0xFF7C4A21);
            pLine.setStrokeWidth(dp(2.4f));
            for (int gi = 1; gi <= 3; gi++) {
                float t = 0.45f + gi * 0.16f;
                float gx = hp[0] + (hp[2] - hp[0]) * t;
                float gy = hp[1] + (hp[3] - hp[1]) * t;
                c.drawLine(gx - dp(6), gy + dp(6), gx + dp(6), gy - dp(6), pLine);
            }
            // طوق معدني عند اتصال الدراع بالإطار
            pFill.setStyle(Paint.Style.FILL);
            pFill.setColor(0xFF94A3B8);
            c.drawCircle(hp[0], hp[1], dp(10), pFill);
            pLine.setColor(0xFF64748B);
            pLine.setStrokeWidth(dp(1.6f));
            c.drawCircle(hp[0], hp[1], dp(10), pLine);
            // إطار العدسة
            pLine.setColor(cAccent);
            pLine.setStrokeWidth(dp(3));
            pLine.setStyle(Paint.Style.STROKE);
            c.drawCircle(magX, magY, R, pLine);
            // زرار إغلاق
            float bx = magX + R * 0.78f, by = magY - R * 0.78f, br = dp(13);
            magClose.set(bx - br, by - br, bx + br, by + br);
            pFill.setStyle(Paint.Style.FILL);
            pFill.setColor(0xFFFFFFFF);
            c.drawCircle(bx, by, br, pFill);
            pLine.setColor(cAccent);
            pLine.setStrokeWidth(dp(2));
            c.drawCircle(bx, by, br, pLine);
            pLine.setColor(0xFF111827);
            pLine.setStrokeWidth(dp(2.4f));
            float e2 = br * 0.45f;
            c.drawLine(bx - e2, by - e2, bx + e2, by + e2, pLine);
            c.drawLine(bx + e2, by - e2, bx - e2, by + e2, pLine);
        }
        if (laserOn && laserTrail.size() > 0) {
            float[] last = laserTrail.get(laserTrail.size() - 1);
            pFill.setColor(0x33E23B3B);
            c.drawCircle(last[0], last[1], dp(18), pFill);
            pFill.setColor(0xFFE23B3B);
            c.drawCircle(last[0], last[1], dp(6), pFill);
        }
        if (laserTrail.size() > 1) {
            long now = System.currentTimeMillis();
            for (int i = 1; i < laserTrail.size(); i++) {
                float[] a = laserTrail.get(i - 1), b = laserTrail.get(i);
                float age = (now - b[2]) / 900f;
                if (age > 1f) continue;
                int al = (int) (255 * (1f - age));
                pLine.setColor((al << 24) | 0x00E23B3B);
                pLine.setStrokeWidth(dp(5));
                c.drawLine(a[0], a[1], b[0], b[1], pLine);
            }
            postInvalidateDelayed(40);
        }
        drawCelebration(c);
        if (timerLeft > 0) {
            int m = timerLeft / 60, sec = timerLeft % 60;
            String t = (m < 10 ? "0" : "") + m + ":" + (sec < 10 ? "0" : "") + sec;
            pText.setTypeface(TF_SANS_BOLD);
            pText.setTextSize(dp(14));
            float w = pText.measureText(t) + dp(28);
            RectF r = new RectF(getWidth() - dp(12) - w, stripH + dp(10), getWidth() - dp(12), stripH + dp(10) + dp(34));
            pFill.setColor(0xF2FFFFFF);
            c.drawRoundRect(r, dp(17), dp(17), pFill);
            pLine.setColor(cLine);
            pLine.setStrokeWidth(dp(1));
            c.drawRoundRect(r, dp(17), dp(17), pLine);
            pText.setColor(timerLeft <= 10 ? 0xFFC0392B : cAccent);
            pText.setTextAlign(Paint.Align.CENTER);
            c.drawText(t, r.centerX(), r.centerY() + dp(5), pText);
            postInvalidateDelayed(500);
        }
    }

    // ---------- شيت «المزيد» ----------
    void openSheet() { sheetMode = 0; sheetScroll = 0; sheetDragging = false; sheetDownInside = false; sheetOpen = true; pressedSheet = -1; layoutSheet(getWidth(), getHeight()); invalidate(); }
    void openCelebrate() { sheetMode = 1; sheetScroll = 0; sheetDragging = false; sheetDownInside = false; sheetOpen = true; pressedSheet = -1; layoutSheet(getWidth(), getHeight()); invalidate(); }
    void openStamps() { sheetMode = 2; sheetScroll = 0; sheetDragging = false; sheetDownInside = false; sheetOpen = true; pressedSheet = -1; layoutSheet(getWidth(), getHeight()); invalidate(); }
    void openShapes() { sheetMode = 4; sheetScroll = 0; sheetDragging = false; sheetDownInside = false; sheetOpen = true; pressedSheet = -1; layoutSheet(getWidth(), getHeight()); invalidate(); }
    void openPenPanel() { sheetMode = 3; sheetScroll = 0; sheetDragging = false; sheetDownInside = false; sheetOpen = true; pressedSheet = -1; layoutSheet(getWidth(), getHeight()); invalidate(); }
    void closeSheet() { sheetOpen = false; invalidate(); }

    private int sheetRows() {
        return (sheetMode == 4) ? 6 : (sheetMode == 0 ? 5 : 4);
    }

    private void layoutSheet(int w, int h) {
        for (int q = 0; q < sheetRects.length; q++) if (sheetRects[q] != null) sheetRects[q].setEmpty();
        float pad = udp(16), gap = udp(10);
        float panelW = Math.min(w - udp(16), Math.max(udp(300), Math.min(udp(640), w * 0.94f)));
        float tileW = (panelW - pad * 2 - gap * 3) / 4f;
        float tileH = udp(68);
        float titleH = udp(40);
        int rowsN = sheetRows();
        float groupH = (sheetMode == 0) ? udp(24) : 0f;
        float contentH = tileH * rowsN + gap * (rowsN - 1) + groupH + udp(14);
        float bottomLimit = h - dockH - udp(6);
        float maxPanel = Math.max(udp(90), bottomLimit - stripH - udp(12));
        // اللوحة لا تتجاوز الشاشة أبدًا؛ الفائض يبقى سكرول عمودي بالسحب
        float panelH = Math.min(titleH + contentH, maxPanel);
        panelH = Math.min(panelH, Math.max(udp(90), bottomLimit - udp(8)));   // ما تخرجش من الشاشة أبدًا
        float viewH = Math.max(udp(60), panelH - titleH);
        sheetScrollMax = Math.max(0f, contentH - viewH);
        if (sheetScroll > sheetScrollMax) sheetScroll = sheetScrollMax;
        if (sheetScroll < 0) sheetScroll = 0;
        float left = (w - panelW) / 2;
        sheetRect.set(left, bottomLimit - panelH, left + panelW, bottomLimit);
        sheetViewport.set(sheetRect.left, sheetRect.top + titleH, sheetRect.right, sheetRect.bottom);
        for (int row = 0; row < rowsN; row++) {
            float y = sheetViewport.top - sheetScroll + row * (tileH + gap)
                    + ((sheetMode == 0 && row >= 2) ? udp(24) : 0f);
            float x = sheetRect.right - pad;
            for (int i = 0; i < 4; i++) {
                int idx = row * 4 + i;
                if (sheetRects[idx] == null) sheetRects[idx] = new RectF();
                sheetRects[idx].set(x - tileW, y, x, y + tileH);
                x -= tileW + gap;
            }
        }
    }

    private void drawSheet(Canvas c) {
        pFill.setStyle(Paint.Style.FILL);
        pFill.setColor(0x55000000);
        c.drawRect(0, 0, getWidth(), getHeight(), pFill);

        pFill.setColor(0x1A000000);
        tmpRect.set(sheetRect.left + udp(1), sheetRect.top + udp(4), sheetRect.right + udp(1), sheetRect.bottom + udp(4));
        c.drawRoundRect(tmpRect, udp(18), udp(18), pFill);
        pFill.setColor(cNeonBg);
        c.drawRoundRect(sheetRect, udp(18), udp(18), pFill);

        pText.setTypeface(TF_MEDIUM);
        pText.setTextSize(udp(14));
        pText.setColor(0xFFFFFFFF);
        pText.setTextAlign(Paint.Align.RIGHT);
        String t1 = (sheetMode == 0) ? "إدراج في الصفحة" : (sheetMode == 1 ? "تشجيع واحتفال" : (sheetMode == 2 ? "أختام" : (sheetMode == 3 ? "أدوات الرسم" : "الأشكال")));
        c.drawText(Strings.tr(t1), sheetRect.right - udp(16), sheetRect.top + udp(31), pText);
        c.save();
        c.clipRect(sheetViewport);
        if (sheetMode == 0 && sheetRects[8] != null && !sheetRects[8].isEmpty()) {
            float groupBase = sheetRects[8].top - udp(8);
            pText.setTypeface(TF_MEDIUM);
            pText.setTextSize(udp(12));
            pText.setColor(cNeonMuted);
            pText.setTextAlign(Paint.Align.RIGHT);
            c.drawText(Strings.tr("الحصة والدرس"), sheetRect.right - udp(16), groupBase, pText);
            pLine.setColor(cNeonLine);
            pLine.setStrokeWidth(udp(1));
            pLine.setStyle(Paint.Style.STROKE);
            c.drawLine(sheetRect.left + udp(16), groupBase - udp(14), sheetRect.right - udp(16) - udp(90), groupBase - udp(14), pLine);
        }

        int n = sheetItemCount();
        for (int i = 0; i < n; i++) {
            RectF r = sheetRects[i];
            if (r.bottom < sheetViewport.top - udp(4) || r.top > sheetViewport.bottom + udp(4)) continue;
            boolean sel = (pressedSheet == i);
            String tileIcon = (sheetMode == 0) ? SHEET_ICONS[i] : (sheetMode == 1 ? CEL_ICONS[i]
                    : (sheetMode == 3 ? PEN_ICONS[i] : "shape"));
            int tc = neonFor(tileIcon);
            // بلاطة مبهرة: تدرج لوني غامق من لون الأداة + حد واضح + لمعة علوية
            drawGradientTile(c, r, tc, sel);
            if (sheetMode == 3 && PEN_STYLES[i] >= 0 && penStyle == PEN_STYLES[i] && tool == 0) {
                pLine.setColor(0xFFFFFFFF);
                pLine.setStrokeWidth(udp(1.8f));
                pLine.setStyle(Paint.Style.STROKE);
                c.drawRoundRect(r.left + udp(1.5f), r.top + udp(1.5f), r.right - udp(1.5f), r.bottom - udp(1.5f), udp(13), udp(13), pLine);
            }
            float iconTop = r.top + udp(5);
            float iconH = Math.min(udp(30), r.height() * 0.44f);
            RectF ic = new RectF(r.centerX() - iconH / 2f, iconTop, r.centerX() + iconH / 2f, iconTop + iconH);
            if (sheetMode == 2) {
                drawStamp(c, i, r.centerX(), iconTop + iconH * 0.55f, iconH * 0.42f);
            } else if (sheetMode == 1) {
                drawCelebrateTile(c, i, r.centerX(), iconTop + iconH * 0.52f, iconH * 0.52f);
            } else if (sheetMode == 99) {
                drawIcon(c, ic, CEL_ICONS[i], brighten(neonFor(CEL_ICONS[i]), 0.25f));
            } else if (sheetMode == 3) {
                drawIcon(c, ic, PEN_ICONS[i], brighten(neonFor(PEN_ICONS[i]), 0.25f));
            } else if (sheetMode == 4) {
                drawShapePreview(c, SHAPE_KINDS[i], r.centerX(), iconTop + iconH * 0.5f, iconH * 0.42f);
            } else {
                drawIcon(c, ic, SHEET_ICONS[i], brighten(neonFor(SHEET_ICONS[i]), 0.25f));
            }
            String cap = (sheetMode == 0) ? SHEET_CAPS[i] : (sheetMode == 1 ? CEL_CAPS[i] : (sheetMode == 2 ? STAMP_NAMES[i] : (sheetMode == 3 ? PEN_CAPS[i] : SHAPE_CAPS[i])));
            drawCaption(c, cap, r.centerX(), iconTop + iconH + udp(17), r.width() - udp(4), sel ? 0xFFFFFFFF : 0xFFE8EEF7);
        }
        c.restore();
        // مؤشر سكرول: يظهر بس لو فيه محتوى تحت/فوق
        if (sheetScrollMax > 1f) {
            float trackH = sheetViewport.height() - udp(16);
            float thumbH = Math.max(udp(28), trackH * sheetViewport.height()
                    / (sheetViewport.height() + sheetScrollMax));
            float thumbY = sheetViewport.top + udp(8)
                    + (trackH - thumbH) * (sheetScroll / sheetScrollMax);
            pFill.setStyle(Paint.Style.FILL);
            pFill.setColor(0x33FFFFFF);
            c.drawRoundRect(sheetRect.left + udp(4), sheetViewport.top + udp(8),
                    sheetRect.left + udp(8), sheetViewport.bottom - udp(8), udp(2), udp(2), pFill);
            pFill.setColor(N_CYAN);
            c.drawRoundRect(sheetRect.left + udp(4), thumbY,
                    sheetRect.left + udp(8), thumbY + thumbH, udp(2), udp(2), pFill);
        }
    }

    // معاينة حقيقية لكل أداة تشجيع في بلاطتها: بلونة وكأس وميدالية ونجوم وقلوب وكلمات
    private void drawCelebrateTile(Canvas c, int i, float cx, float cy, float r) {
        long now = System.currentTimeMillis();
        pFill.setStyle(Paint.Style.FILL);
        if (i == 0) {
            pText.setTypeface(TF_SANS); pText.setTextSize(r * 1.9f); pText.setTextAlign(Paint.Align.CENTER);
            pText.setColor(0xFF000000); c.drawText("👏", cx, cy + r * 0.72f, pText);
        } else if (i == 1) {
            pFill.setColor(0xFFFFB300); starPath(c, cx, cy, r);
            pFill.setColor(0xFFFFD166); starPath(c, cx - r * 0.95f, cy + r * 0.45f, r * 0.45f);
            starPath(c, cx + r * 0.95f, cy + r * 0.45f, r * 0.45f);
        } else if (i == 2) {
            float[] pp = new float[]{cx, cy, 0, 0, r, 0xFFFFD166, 1f, 6, 0, 0};
            drawParticle(c, pp, now, 1f);
            pFill.setColor(0xFFFF2D95); c.drawCircle(cx - r * 0.9f, cy + r * 0.55f, r * 0.18f, pFill);
            pFill.setColor(0xFF00B8D9); c.drawCircle(cx + r * 0.9f, cy + r * 0.55f, r * 0.18f, pFill);
        } else if (i == 3) {
            drawBalloon(c, cx - r * 0.45f, cy - r * 0.25f, r * 0.62f, 0xFFFF2D95, 0.4f, now);
            drawBalloon(c, cx + r * 0.52f, cy - r * 0.05f, r * 0.52f, 0xFF00B8D9, 2.1f, now);
        } else if (i == 4) {
            pFill.setColor(0xFFE23B3B); heartPath(c, cx, cy, r * 0.85f);
            pFill.setColor(0xFFFF2D95); heartPath(c, cx - r * 0.95f, cy + r * 0.35f, r * 0.42f);
            heartPath(c, cx + r * 0.95f, cy + r * 0.35f, r * 0.42f);
        } else if (i == 5) {
            for (int k = 0; k < 9; k++) {
                float[] pp = new float[]{cx + (k % 3 - 1) * r * 0.75f, cy + (k / 3 - 1) * r * 0.62f,
                        0, 0, r * 0.34f, CHEER_COLS[k % CHEER_COLS.length], k, (k % 2 == 0) ? 0 : 5, k * 0.7f, 0};
                drawParticle(c, pp, now, 1f);
            }
        } else if (i == 6) {
            drawTrophy(c, cx, cy, r * 0.95f);
        } else if (i == 7) {
            drawMedal(c, cx, cy, r * 0.88f, now);
        } else if (i >= 8 && i <= 11) {
            int col = CHEER_COLS[(i - 8) % CHEER_COLS.length];
            float w = r * 3.1f, h = r * 1.25f;
            pFill.setShader(new android.graphics.LinearGradient(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2,
                    brighten(col, 0.3f), col, android.graphics.Shader.TileMode.CLAMP));
            c.drawRoundRect(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2, h * 0.42f, h * 0.42f, pFill);
            pFill.setShader(null);
            pFill.setColor(0xFFFFD166); starPath(c, cx - w / 2 + h * 0.28f, cy, h * 0.16f);
            starPath(c, cx + w / 2 - h * 0.28f, cy, h * 0.16f);
            pText.setTypeface(TF_SANS_BOLD); pText.setTextAlign(Paint.Align.CENTER);
            pText.setTextSize(h * 0.52f); pText.setColor(0xFFFFFFFF);
            c.drawText(Strings.tr(CEL_CAPS[i]), cx, cy + h * 0.19f, pText);
        } else if (i == 12) {
            pText.setTypeface(TF_SANS_BOLD); pText.setTextAlign(Paint.Align.CENTER); pText.setTextSize(r * 1.7f);
            pText.setColor(0xFF00B8D9); c.drawText("♪", cx - r * 0.45f, cy + r * 0.6f, pText);
            pText.setColor(0xFFFF2D95); c.drawText("♫", cx + r * 0.5f, cy + r * 0.35f, pText);
        } else {
            drawIcon(c, new RectF(cx - r * 0.8f, cy - r * 0.8f, cx + r * 0.8f, cy + r * 0.8f),
                    "clock", brighten(N_ORANGE, 0.25f));
        }
    }

    // بلاطة أيقونة مبهرة: تدرج من لون الأداة، حد ملون، لمعة، وظل خفيف
    private void drawGradientTile(Canvas c, RectF r, int color, boolean pressed) {
        pFill.setStyle(Paint.Style.FILL);
        pFill.setColor(0x40000000);
        c.drawRoundRect(r.left + udp(1), r.top + udp(2.5f), r.right + udp(1), r.bottom + udp(2.5f), udp(14), udp(14), pFill);
        int top = pressed ? brighten(color, 0.25f) : alpha(brighten(color, 0.05f), 0x59);
        int bottom = pressed ? color : alpha(color, 0x2E);
        pFill.setShader(new android.graphics.LinearGradient(r.left, r.top, r.left, r.bottom,
                top, bottom, android.graphics.Shader.TileMode.CLAMP));
        c.drawRoundRect(r, udp(14), udp(14), pFill);
        pFill.setShader(null);
        // لمعة علوية
        pFill.setColor(0x2EFFFFFF);
        c.drawRoundRect(r.left + udp(3), r.top + udp(3), r.right - udp(3), r.top + r.height() * 0.42f, udp(11), udp(11), pFill);
        pLine.setColor(alpha(brighten(color, 0.35f), pressed ? 0xFF : 0xB3));
        pLine.setStrokeWidth(udp(pressed ? 1.8f : 1.2f));
        pLine.setStyle(Paint.Style.STROKE);
        c.drawRoundRect(r, udp(14), udp(14), pLine);
    }

    // التسمية تحت الأيقونة مباشرة: خط واجهة واضح، سطر واحد، وbaseline ثابت
    // (خط Amiri بتاع الآيات مقاييسه ضخمة وكان بيبعد التسمية عن أيقونتها)
    private void drawCaption(Canvas c, String text0, float cx, float baseline, float maxW, int color) {
        String text = Strings.tr(text0);
        if (text == null || text.length() == 0 || maxW < udp(20)) return;
        float size = udp(12) * Math.min(fontScale, 1.15f);
        pText.setTypeface(TF_MEDIUM);
        pText.setTextSize(size);
        float tw = pText.measureText(text);
        if (tw > maxW) {
            size = Math.max(udp(9), size * maxW / tw);
            pText.setTextSize(size);
            tw = pText.measureText(text);
            while (text.length() > 2 && tw > maxW) {
                text = text.substring(0, text.length() - 1);
                tw = pText.measureText(text + "…");
            }
            if (tw > maxW || pText.measureText(text) > maxW) text = text + "…";
        }
        pText.setColor(color);
        pText.setTextAlign(Paint.Align.CENTER);
        c.drawText(text, cx, baseline, pText);
    }

    private void runSheetAction(int i) {
        if (sheetMode == 4) { shapeKind = SHAPE_KINDS[i]; tool = 3; sheetOpen = false; invalidate(); return; }
        if (sheetMode == 3) {
            sheetOpen = false;
            if (i < PEN_STYLES.length && PEN_STYLES[i] >= 0) { laserOn = false; setPenStyle(PEN_STYLES[i]); }
            else if (i == 10) { laserOn = false; setTool(2); }
            else if (i == 11) { laserOn = false; tool = 8; }
            else if (i == 12) { laserOn = false; setTool(2); penWidth = 14f; }
            else if (i == 13) { shapeKind = 4; tool = 3; }
            else if (i == 14) { shapeKind = 5; tool = 3; }
            else { laserOn = false; tool = 9; }
            invalidate();
            return;
        }
        if (sheetMode == 2) { addStamp(i); sheetOpen = false; return; }
        if (sheetMode == 1) {
            if (i < 13) {
                startCelebration(i);
                int sound = (i >= 8 && i <= 11) ? (20 + i - 8) : (i == 12 ? 7 : i);
                if (cmd != null) cmd.onCelebrateSound(sound);
                sheetOpen = false;
            } else { celebrateSeconds = CEL_SECS[i - 13]; invalidate(); }
            return;
        }
        if (i == 0) { if (cmd != null) cmd.onCardAt(-1, -1); }
        else if (i == 1) { if (cmd != null) cmd.onCardAt(-2, -1); }
        else if (i == 2) { if (cmd != null) cmd.onImportPdf(this); }
        else if (i == 3) { if (cmd != null) cmd.onImportImage(this); }
        else if (i == 4) { if (cmd != null) cmd.onWheel(this); }
        else if (i == 5) { openCelebrate(); }
        else if (i == 6) { if (cmd != null) cmd.onAyah(this); }
        else if (i == 7) { openStamps(); }
        else if (i == 8) { if (cmd != null) cmd.onPages(this); }
        else if (i == 9) { if (cmd != null) cmd.onExport(this); }
        else if (i == 10) { if (cmd != null) cmd.onPlan(this); }
        else if (i == 12) { if (cmd != null) cmd.onCalc(this); }
        else if (i == 13) { if (cmd != null) cmd.onLessons(this); }
        else if (i == 14) { shapeKind = 25; tool = 3; }
        else if (i == 15) { if (cmd != null) cmd.onVideoMenu(this); }
        else if (i == 11) { if (cmd != null) cmd.onToggleNote(this); }
        else if (i >= 16 && i <= 19) { if (cmd != null) cmd.onLabs(this, i - 16); }
    }

    // ---------- اللمس ----------
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        try {
            return handleTouch(e);
        } catch (Throwable t) {
            noteErr("اللمس", t);
            try { endGesture(); } catch (Throwable t2) { }
            live = null;
            pendingDraw = false;
            dragging = false;
            panningPage = false;
            magDrag = false;
            dragCorner = -1; dragSide = -1;
            invalidate();
            return true;
        }
    }

    @Override
    public boolean onHoverEvent(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_HOVER_ENTER || a == MotionEvent.ACTION_HOVER_MOVE) {
            float nx = e.getX(), ny = e.getY();
            if (hoverX >= 0 && Math.abs(nx - hoverX) < dp(3) && Math.abs(ny - hoverY) < dp(3)) return true;
            float ox = hoverX, oy = hoverY;
            hoverX = nx; hoverY = ny;
            if (focusOn) { focusX = nx; focusY = ny; }
            // إعادة رسم دايرة المؤشر بس — رسم الشاشة كلها مع كل حركة قلم كان بيقطّع
            float pad = dp(16);
            invalidate((int) (Math.min(ox < 0 ? nx : ox, nx) - pad), (int) (Math.min(oy < 0 ? ny : oy, ny) - pad),
                    (int) (Math.max(ox, nx) + pad), (int) (Math.max(oy, ny) + pad));
            return true;
        }
        if (a == MotionEvent.ACTION_HOVER_EXIT) {
            float ox = hoverX, oy = hoverY;
            hoverX = -1; hoverY = -1;
            if (ox >= 0) invalidate((int) (ox - dp(16)), (int) (oy - dp(16)), (int) (ox + dp(16)), (int) (oy + dp(16)));
            return true;
        }
        return super.onHoverEvent(e);
    }

    private long lastErrAt = 0;

    // رفض الكف: لو القلم شغال، أي لمسة إصبع بعده بوقت قصير بتتتجاهل
    private boolean stylusDown = false, ignoreGesture = false;
    private boolean eraserTip = false;   // طرف ممحاة القلم يمسح فعلًا
    private float hoverX = -1, hoverY = -1;
    private float lastEraseX = -1, lastEraseY = -1;
    private int activePtrId = -1;
    private long lastStylusAt = 0;

    private void commitLive() {
        cancelLp();
        endTx();
        if (live != null) {
            if (live.pts.size() >= 4) exec(new AddOp(cur().strokes, live, cur().strokes.size()));
            live = null;
        }
        pendingDraw = false; dragging = false; panningPage = false; dragCorner = -1; dragSide = -1;
        endGesture();
        invalidate();
    }

    // إضافة نقطة للخط الجاري (بنستخدم كمان نقط التاريخ عشان الكتابة السريعة تطلع ناعمة)
    private void addLivePoint(float x, float y) {
        if (live == null || live.pts.size() < 2) return;
        int n = live.pts.size();
        float W = Math.max(1f, vr.width()), H = Math.max(1f, vr.height());
        float lx = live.pts.get(n - 2) * W, ly = live.pts.get(n - 1) * H;
        float px = x - vr.left, py = y - vr.top;
        if (Math.abs(px - lx) + Math.abs(py - ly) > dp(1.2f)) {
            live.pts.add(px / W);
            live.pts.add(py / H);
            float pad = live.width * d * zoom * 3f + dp(8);
            float ax = vr.left + lx, ay = vr.top + ly;
            invalidate((int) (Math.min(x, ax) - pad), (int) (Math.min(y, ay) - pad),
                    (int) (Math.max(x, ax) + pad), (int) (Math.max(y, ay) + pad));
        }
    }

    // نقطة بنقرة واحدة (مهمة لنقط الحروف العربي)
    private void addDot(float x, float y) {
        Stroke st = new Stroke(color, penWidth, tool);
        st.style = penStyle;
        float W = Math.max(1f, vr.width()), H = Math.max(1f, vr.height());
        float nx = (x - vr.left) / W, ny = (y - vr.top) / H;
        st.pts.add(nx); st.pts.add(ny);
        st.pts.add(nx + 0.4f / W); st.pts.add(ny);
        exec(new AddOp(cur().strokes, st, cur().strokes.size()));
    }

    private void noteErr(String where, Throwable t) {
        long now = System.currentTimeMillis();
        try { android.util.Log.e("Lawh", "خطأ في " + where, t); } catch (Exception e) { }
        if (now - lastErrAt < 4000) return;
        lastErrAt = now;
        try {
            android.widget.Toast.makeText(getContext(), "حصل خطأ مؤقت في " + where + " — كمّل عادي",
                    android.widget.Toast.LENGTH_SHORT).show();
        } catch (Exception e) { }
    }

    private boolean handleTouch(MotionEvent e) {
        int actM = e.getActionMasked();
        if (actM == MotionEvent.ACTION_DOWN) {
            ignoreGesture = false;
            activePtrId = e.getPointerId(0);
            int tt0 = e.getToolType(0);
            stylusDown = (tt0 == MotionEvent.TOOL_TYPE_STYLUS || tt0 == MotionEvent.TOOL_TYPE_ERASER);
            eraserTip = (tt0 == MotionEvent.TOOL_TYPE_ERASER);
            long nowMs = System.currentTimeMillis();
            if (stylusDown) {
                lastStylusAt = nowMs;
            } else if (tt0 == MotionEvent.TOOL_TYPE_FINGER && nowMs - lastStylusAt < 1200
                    && !focusOn && !sheetOpen && tool != 2 && tool != 8
                    && e.getY(0) > stripH + dp(4) && e.getY(0) < dockRects[0].top - dp(6)) {
                ignoreGesture = true; // كف اليد بعد القلم مباشرة
            }
        }
        if (ignoreGesture) {
            if (actM == MotionEvent.ACTION_UP || actM == MotionEvent.ACTION_CANCEL) ignoreGesture = false;
            return true;
        }
        int pidx = 0;
        if (stylusDown) {
            int f0 = e.findPointerIndex(activePtrId);
            if (f0 >= 0) pidx = f0;
        }
        float x = e.getX(pidx), y = e.getY(pidx);
        switch (actM) {
            case MotionEvent.ACTION_POINTER_DOWN: {
                if (sheetOpen) return true;   // اللوحة مفتوحة: لا زوم ولا لمس للسبورة وراها
                if (e.getPointerCount() >= 2) {
                    if (tool == 2 || tool == 8) return true;
                    if (stylusDown && (live != null || pendingDraw)) return true; // كف اليد أثناء الكتابة بالقلم
                    pinching = true;
                    live = null;
                    pendingDraw = false;
                    dragging = false;
                    panningPage = false;
                    cancelLp();
                    pressedDock = -1; pressedSheet = -1; dockDown = false;
                    pinchD0 = dist(e);
                    pinchZoom0 = zoom;
                    pinchItem = false;
                    if (selType != 0) {
                        RectF sr0 = selTarget();
                        if (sr0 != null) {
                            RectF g0 = new RectF(sr0);
                            g0.inset(-dp(48), -dp(48));
                            if (g0.contains(e.getX(0), e.getY(0)) && g0.contains(e.getX(1), e.getY(1))) {
                                pinchItem = true;
                                pinchLastD = pinchD0;
                                beginTx();
                            }
                        }
                    }
                    pinchFx = (e.getX(0) + e.getX(1)) / 2f;
                    pinchFy = (e.getY(0) + e.getY(1)) / 2f;
                    invalidate();
                    return true;
                }
                break;
            }
            case MotionEvent.ACTION_POINTER_UP: {
                if (stylusDown && e.getPointerId(e.getActionIndex()) == activePtrId) {
                    commitLive();
                    ignoreGesture = true;
                    return true;
                }
                if (e.getPointerCount() <= 2) {
                    pinching = false;
                    if (pinchItem) { endTx(); pinchItem = false; }
                }
                break;
            }
            case MotionEvent.ACTION_DOWN: {
                endTx();
                endGesture();
                downX = x; downY = y;
                downTime = System.currentTimeMillis();
                lpFired = false;
                if (blackOn) { blackOn = false; invalidate(); return true; }

                if (sheetOpen) {
                    if (sheetRect.contains(x, y)) {
                        // جوّه اللوحة: بداية نقرة أو سحب سكرول — ما تتقفلش
                        sheetDownInside = true;
                        sheetDragging = false;
                        sheetDownY = y;
                        sheetStartScroll = sheetScroll;
                        pressedSheet = -1;
                        if (sheetViewport.contains(x, y)) {
                            for (int i = 0; i < sheetItemCount(); i++) {
                                if (sheetRects[i] != null && sheetRects[i].contains(x, y)) { pressedSheet = i; break; }
                            }
                        }
                        invalidate();
                        return true;
                    }
                    sheetOpen = false;
                    sheetDownInside = false;
                    invalidate();
                    return true;
                }
                for (int i = 0; i < topRects.length; i++) {
                    if (topRects[i].contains(x, y)) { pressedTop = i; invalidate(); return true; }
                }
                if (y < stripH && x > titleLeft && x < titleRight) {
                    if (cmd != null) cmd.onLessons(this);
                    return true;
                }
                for (int i = 0; i < railRects.length; i++) {
                    if (railRects[i].contains(x, y)) { pressedRail = i; invalidate(); return true; }
                }
                if (y > dockRects[0].top - dp(8)) {
                    dockDown = true; dockDownX = x; dockStartScroll = dockScroll;
                    pressedDock = -1;
                    for (int i = 0; i < dockRects.length; i++) {
                        if (dockRects[i].contains(x, y)) { pressedDock = i; break; }
                    }
                    invalidate();
                    return true;
                }
                for (int i = 0; i < swatchRects.length; i++) {
                    if (swatchRects[i].contains(x, y)) { color = COLORS[i]; applyColorToSelection(COLORS[i]); invalidate(); return true; }
                }
                for (int i = 0; i < widthRects.length; i++) {
                    if (widthRects[i].contains(x, y)) { penWidth = WIDTHS[i]; pressedWidth = i; invalidate(); return true; }
                }

                if (hitCelebration(x, y)) return true;
                if (focusOn) {
                    focusX = Math.max(uiRect.left, Math.min(uiRect.right, x));
                    focusY = Math.max(uiRect.top, Math.min(uiRect.bottom, y));
                    invalidate(); return true;
                }
                if (laserOn && uiRect.contains(x, y)) {
                    laserTrail.clear();
                    laserTrail.add(new float[]{x, y, System.currentTimeMillis()});
                    invalidate();
                    return true;
                }
                if ((eraserTip || tool == 2 || tool == 8)
                        && !(selType != 0 && (selBar.contains(x, y) || selPlus.contains(x, y) || selMinus.contains(x, y)))) {
                    // الممحاة تشتغل على الشاشة كلها، مش جوّه إطار الصفحة بس
                    beginGesture(); lastEraseX = x; lastEraseY = y; eraseAt(x, y);
                    return true;
                }
                if (selType != 0 && selBar.contains(x, y)) return true;
                if (selType != 0 && selPlus.contains(x, y)) { scaleStep(1.25f); return true; }
                if (selType != 0 && selMinus.contains(x, y)) { scaleStep(0.8f); return true; }
                if (magnifierOn && !magClose.isEmpty() && magClose.contains(x, y)) {
                    magnifierOn = false; magX = -1; magY = -1; magDrag = false; magClose.setEmpty(); invalidate(); return true;
                }
                if (magnifierOn && magX > 0) {
                    float[] hp = magHandle();
                    if (segDist(x, y, hp[0], hp[1], hp[2], hp[3]) <= dp(30)) {
                        // التحريك من الدراع بس، وبدون قفزة: نحفظ الفرق بين اللمسة ومركز العدسة
                        magDrag = true;
                        magDragDX = magX - x;
                        magDragDY = magY - y;
                        invalidate();
                        return true;
                    }
                    float mdx = x - magX, mdy = y - magY;
                    if (mdx * mdx + mdy * mdy < dp(80) * dp(80)) {
                        return true;   // جوّه العدسة ما بيحرّكهاش ولا يرسم تحتها
                    }
                }

                if (focusOn) {
                    focusX = Math.max(uiRect.left, Math.min(uiRect.right, x));
                    focusY = Math.max(uiRect.top, Math.min(uiRect.bottom, y));
                    invalidate(); return true;
                }
                if (laserOn && uiRect.contains(x, y)) {
                    laserTrail.clear();
                    laserTrail.add(new float[]{x, y, System.currentTimeMillis()});
                    invalidate();
                    return true;
                }

                Page pg = cur();
                for (int i = 0; i < pg.notes.size(); i++) {
                    if (noteBadge(pg.notes.get(i)).contains(x, y)) {
                        if (cmd != null) cmd.onPlayNote(pg.notes.get(i).path);
                        return true;
                    }
                }

                if (selType == 1 && selIndex < cur().texts.size()
                        && !isSticker(cur().texts.get(selIndex)) && selTarget() != null) {
                    RectF srt = selTarget();
                    sx[0] = srt.left; sy[0] = srt.centerY();
                    sx[1] = srt.right; sy[1] = srt.centerY();
                    for (int i = 0; i < 2; i++) {
                        float dx2 = x - sx[i], dy2 = y - sy[i];
                        if (dx2 * dx2 + dy2 * dy2 < dp(24) * dp(24)) {
                            beginSideResize(i, x); beginTx(); return true;
                        }
                    }
                }
                if (selType != 0 && selTarget() != null) {
                    for (int i = 0; i < 4; i++) {
                        float dx2 = x - hx[i], dy2 = y - hy[i];
                        // نصف قطر التقاط المقبض على قد المقبض المرسوم (dp12) بهامش بسيط:
                        // dp36 كان بيخطف لمسة جسم الكلمة القصيرة نفسها فيبدأ تكبير بدل سحب
                        if (dx2 * dx2 + dy2 * dy2 < dp(18) * dp(18)) { dragCorner = i; beginCornerScale(x, y); beginTx(); return true; }
                    }
                }
                RectF st = selTarget();
                boolean drawToolNow = !eraserTip && (tool == 0 || tool == 1 || tool == 3 || tool == 5);
                // الصورة المحددة ماتتسحبش بأدوات الرسم (عشان تقدر ترسم فوقها) — استخدم أداة التحريك أو اضغط مطولًا
                if (st != null && st.contains(x, y) && !(drawToolNow && selType == 5)) {
                    dragging = true; dragWasSelected = true; dragDX = x; dragDY = y;
                    beginTx();
                    return true;
                }
                // سحب الملصقات مباشرة بأي أداة رسم/تحريك حتى لو مش محددة،
                // زي النص بالظبط: دوس عليها وحرّكها في كل الاتجاهات.
                // (الأختام مرسومة فوق النصوص فتتلقط الأول.)
                if (!isUiPoint(x, y)) {
                    Page pgS = cur();
                    for (int i = pgS.stamps.size() - 1; i >= 0; i--) {
                        RectF sr = stampRect(pgS.stamps.get(i));
                        RectF hit = new RectF(sr);
                        hit.inset(-dp(12), -dp(12));
                        if (hit.contains(x, y)) {
                            dragWasSelected = (selType == 4 && selIndex == i);
                            selType = 4; selIndex = i;
                            dragging = true; dragDX = x; dragDY = y;
                            beginTx();
                            invalidate();
                            return true;
                        }
                    }
                    for (int i = pgS.texts.size() - 1; i >= 0; i--) {
                        if (!isSticker(pgS.texts.get(i))) continue;
                        RectF tr = textRect(pgS.texts.get(i));
                        if (tr == null) continue;
                        RectF hit = new RectF(tr);
                        hit.inset(-dp(12), -dp(12));
                        if (hit.contains(x, y)) {
                            dragWasSelected = (selType == 1 && selIndex == i);
                            selType = 1; selIndex = i;
                            dragging = true; dragDX = x; dragDY = y;
                            beginTx();
                            invalidate();
                            return true;
                        }
                    }
                }
                // سحب النص نفسه مباشرة بأداة النص أو اليد حتى لو مش محدد:
                // قبل كده السحب كان بيحرّك الصفحة (pan) فالنص «مش بيتحرك».
                if ((tool == 4 || tool == 9) && !isUiPoint(x, y)) {
                    // سحب بطاقة مختبر مباشرة بأداة اليد/النص (الإطار من حدوده فقط)
                    Page pgL = cur();
                    for (int i = pgL.labs.size() - 1; i >= 0; i--) {
                        LabItem li = pgL.labs.get(i);
                        RectF lr = labRect(li);
                        if (!lr.contains(x, y)) continue;
                        if ("frame".equals(li.kind)) {
                            float band = dp(16);
                            if (!(x - lr.left < band || lr.right - x < band
                                    || y - lr.top < band || lr.bottom - y < band)) continue;
                        }
                        dragWasSelected = (selType == 8 && selIndex == i);
                        selType = 8; selIndex = i;
                        dragging = true; dragDX = x; dragDY = y;
                        beginTx();
                        invalidate();
                        return true;
                    }
                    Page pgT = cur();
                    for (int i = pgT.texts.size() - 1; i >= 0; i--) {
                        RectF tr = textRect(pgT.texts.get(i));
                        if (tr != null) {
                            RectF hit = new RectF(tr);
                            hit.inset(-dp(10), -dp(10));
                            if (hit.contains(x, y)) {
                                dragWasSelected = (selType == 1 && selIndex == i);
                                selType = 1; selIndex = i;
                                dragging = true; dragDX = x; dragDY = y;
                                beginTx();
                                invalidate();
                                return true;
                            }
                        }
                    }
                }

                if (tool == 9) {
                    panningPage = true; panDownX = x; panDownY = y; panX0 = panX; panY0 = panY;
                    return true;
                }

                if (eraserTip || tool == 2 || tool == 8) { beginGesture(); eraseAt(x, y); return true; }

                pendingDraw = true;
                pendX = x; pendY = y;
                startLongPress(x, y);
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (sheetOpen) {
                    // سكرول اللوحة بالسحب، ولمسها ما يوصلش للسبورة أبدًا
                    if (sheetDownInside) {
                        if (!sheetDragging && Math.abs(y - sheetDownY) > dp(6)) {
                            sheetDragging = true;
                            pressedSheet = -1;
                        }
                        if (sheetDragging && sheetScrollMax > 0) {
                            sheetScroll = Math.max(0f, Math.min(sheetScrollMax,
                                    sheetStartScroll - (y - sheetDownY)));
                            layoutSheet(getWidth(), getHeight());
                        }
                        invalidate();
                    }
                    return true;
                }
                if (focusOn) {
                    float ofx = focusX, ofy = focusY;
                    focusX = Math.max(uiRect.left, Math.min(uiRect.right, x));
                    focusY = Math.max(uiRect.top, Math.min(uiRect.bottom, y));
                    invalidate((int) (Math.min(ofx, x) - dp(110)), (int) (Math.min(ofy, y) - dp(110)),
                            (int) (Math.max(ofx, x) + dp(110)), (int) (Math.max(ofy, y) + dp(110)));
                    return true;
                }
                if (dragSide >= 0) {
                    resizeTextSide(x);
                    return true;
                }
                if (dragCorner >= 0) {
                    scaleSelected(x, y);
                    return true;
                }
                if (pinching && e.getPointerCount() >= 2) {
                    float mx = (e.getX(0) + e.getX(1)) / 2f;
                    float my = (e.getY(0) + e.getY(1)) / 2f;
                    float d = dist(e);
                    if (pinchItem) {
                        if (pinchLastD > 10f && d > 10f) applyScale(d / pinchLastD);
                        pinchLastD = d;
                        return true;
                    }
                    if (pinchD0 > 10f) {
                        float nz = pinchZoom0 * (d / pinchD0);
                        setZoom(nz, pinchFx, pinchFy);
                    }
                    panX += mx - pinchFx;
                    panY += my - pinchFy;
                    pinchFx = mx;
                    pinchFy = my;
                    updateView();
                    invalidate();
                    return true;
                }
                if (dockDown) {
                    float nx2 = dockStartScroll - (x - dockDownX);
                    if (nx2 < 0) nx2 = 0;
                    if (nx2 > dockScrollMax) nx2 = dockScrollMax;
                    if (Math.abs(nx2 - dockScroll) > 0.5f) {
                        dockScroll = nx2;
                        pressedDock = -1;
                        layoutDock(getWidth(), getHeight());
                        invalidate();
                    }
                    return true;
                }
                if (panningPage) {
                    panX = panX0 + (x - panDownX);
                    panY = panY0 + (y - panDownY);
                    updateView();
                    invalidate();
                    return true;
                }
                if (dragging) {
                    moveSelected(x - dragDX, y - dragDY);
                    dragDX = x; dragDY = y;
                    return true;
                }
                if (Math.abs(x - downX) > dp(6) || Math.abs(y - downY) > dp(6)) cancelLp();
                if (eraserTip || tool == 2 || tool == 8) {
                    // محي على مسار الحركة كله بالنقط التاريخية — من غير فجوات ولا تقطيع
                    int hs2 = e.getHistorySize();
                    for (int hi = 0; hi < hs2; hi++) eraseLineTo(e.getHistoricalX(pidx, hi), e.getHistoricalY(pidx, hi));
                    eraseLineTo(x, y);
                    return true;
                }
                if (magDrag) { magX = x + magDragDX; magY = y + magDragDY; invalidate(); return true; }
                if (pendingDraw) {
                    if (Math.abs(x - downX) + Math.abs(y - downY) < touchSlop) return true;
                    pendingDraw = false;
                    if (!(tool == 0 || tool == 1 || tool == 3 || tool == 5)) {
                        panningPage = true; panDownX = downX; panDownY = downY; panX0 = panX; panY0 = panY;
                        return true;
                    }
                    float pressW = penWidth;
                    try {
                        if (stylusDown) {
                            float pr = e.getPressure(pidx);
                            if (pr > 0.05f) pressW = penWidth * Math.max(0.45f, Math.min(1.8f, 0.45f + pr));
                        }
                    } catch (Throwable th) { }
                    live = new Stroke(color, pressW, tool);
                    live.style = penStyle;
                    if (tool == 3 && shapeFilled) live.style = 1;
                    if (tool == 3) live.shapeKind = shapeKind;
                    live.pts.add((downX - vr.left) / Math.max(1f, vr.width()));
                    live.pts.add((downY - vr.top) / Math.max(1f, vr.height()));
                    invalidate();
                }
                if (focusOn) {
                    focusX = Math.max(uiRect.left, Math.min(uiRect.right, x));
                    focusY = Math.max(uiRect.top, Math.min(uiRect.bottom, y));
                    invalidate(); return true;
                }
                if (laserOn && laserTrail.size() > 0) {
                    laserTrail.add(new float[]{x, y, System.currentTimeMillis()});
                    invalidate();
                    return true;
                }
                if (live != null && tool == 3) {
                    live.pts.clear();
                    live.pts.add((downX - vr.left) / Math.max(1f, vr.width()));
                    live.pts.add((downY - vr.top) / Math.max(1f, vr.height()));
                    live.pts.add((x - vr.left) / Math.max(1f, vr.width()));
                    live.pts.add((y - vr.top) / Math.max(1f, vr.height()));
                    invalidate();
                    return true;
                }
                if (live != null) {
                    int hs = e.getHistorySize();
                    for (int hi = 0; hi < hs; hi++) addLivePoint(e.getHistoricalX(pidx, hi), e.getHistoricalY(pidx, hi));
                    addLivePoint(x, y);
                    return true;
                }
                return true;
            }
            case MotionEvent.ACTION_UP: {
                if (sheetOpen && sheetDownInside) {
                    int t = pressedSheet;
                    boolean wasDrag = sheetDragging;
                    pressedSheet = -1;
                    sheetDownInside = false;
                    sheetDragging = false;
                    cancelLp();
                    endGesture();
                    if (!wasDrag && t >= 0 && t < sheetItemCount()
                            && sheetRects[t] != null && sheetRects[t].contains(x, y)
                            && sheetViewport.contains(x, y)) {
                        // أزرار مدة التشجيع تفضل اللوحة مفتوحة، والباقي يقفل قبل التنفيذ
                        if (!(sheetMode == 1 && t >= 13)) sheetOpen = false;
                        invalidate();
                        runSheetAction(t);
                    } else {
                        invalidate();
                    }
                    return true;
                }
                cancelLp();
                endTx();
                endGesture();
                if (lpFired) {
                    lpFired = false; pendingDraw = false; dragging = false; panningPage = false; dragCorner = -1; dragSide = -1;
                    return true;
                }
                if (magDrag) { magDrag = false; return true; }
                if (dragSide >= 0) { dragSide = -1; return true; }
                if (dragCorner >= 0) { dragCorner = -1; dragSide = -1; return true; }
                if (dragging) {
                    dragging = false;
                    boolean tapNoMove = Math.abs(x - downX) <= dp(6) && Math.abs(y - downY) <= dp(6);
                    if (tapNoMove && selType == 8 && selIndex < cur().labs.size()) {
                        LabItem li = cur().labs.get(selIndex);
                        if ("flash".equals(li.kind) || "quiz".equals(li.kind)) {
                            li.flipped = !li.flipped;
                            bumpContent();
                            invalidate();
                            dragWasSelected = false;
                            return true;
                        }
                    }
                    // نقرة على ختم تشجيع أو ملصق: حركة وصوت مناسب (والسحب يفضل تحريك عادي)
                    if (tapNoMove && selType == 4 && selIndex < cur().stamps.size()) {
                        StampItem si = cur().stamps.get(selIndex);
                        RectF r = stampRect(si);
                        int col = (si.kind == 10) ? 0xFFE23B3B : ((si.kind == 14) ? 0xFFFF2D95 : 0xFFFFB300);
                        int bt = (si.kind == 10) ? 3 : ((si.kind <= 2 || si.kind == 11 || si.kind == 12 || si.kind == 13) ? 2 : 0);
                        if (si.kind == 14) addBurst(r.centerX(), r.centerY(), col, 0, 52);
                        celebrateElement(r.centerX(), r.centerY(), stampSound(si.kind), stampWord(si.kind), col, bt);
                        markFx(4, selIndex);
                        dragWasSelected = false;
                        return true;
                    }
                    if (tapNoMove && selType == 1 && selIndex < cur().texts.size()
                            && isSticker(cur().texts.get(selIndex))) {
                        TextItem ti = cur().texts.get(selIndex);
                        RectF r = textRect(ti);
                        float cx = (r != null) ? r.centerX() : x;
                        float cy = (r != null) ? r.centerY() : y;
                        celebrateElement(cx, cy, stickerSound(ti.text), null,
                                stickerColor(ti.text), stickerBurstType(ti.text));
                        markFx(1, selIndex);
                        dragWasSelected = false;
                        return true;
                    }
                    // نقرة (من غير سحب) على نص كان محدد أصلًا = تعديله
                    if (dragWasSelected && selType == 1 && selIndex < cur().texts.size()
                            && !isSticker(cur().texts.get(selIndex)) && cmd != null
                            && Math.abs(x - downX) <= dp(6) && Math.abs(y - downY) <= dp(6)) {
                        cmd.onEditText(selIndex);
                    }
                    dragWasSelected = false;
                    return true;
                }
                if (panningPage) { panningPage = false; return true; }
                if (selBar.contains(x, y) && selType != 0) {
                    for (int i = 0; i < 4; i++) {
                        if (selBtns[i].contains(x, y)) { runSelAction(i); return true; }
                    }
                }
                if (pendingDraw) {
                    pendingDraw = false;
                    boolean moved = Math.abs(x - downX) > dp(6) || Math.abs(y - downY) > dp(6);
                    if (!moved) {
                        boolean hadSel = selType != 0;
                        boolean drawToolUp = (tool == 0 || tool == 1 || tool == 3 || tool == 5);
                        // بأدوات الرسم النقرة على صورة أو خط مابتحددهاش (الاختيار بالضغط المطول) عشان تقدر تحط نقطة
                        if (hitTest(x, y) && !(drawToolUp && (hitT == 5 || hitT == 6 || hitT == 7))) {
                            if (hitT == 1 && selType == 1 && selIndex == hitI && cmd != null
                                    && hitI < cur().texts.size() && !isSticker(cur().texts.get(hitI))) {
                                cmd.onEditText(hitI);
                                return true;
                            }
                            selType = hitT; selIndex = hitI;
                            if (hitT == 8 && hitI < cur().labs.size()) {
                                LabItem li = cur().labs.get(hitI);
                                if ("flash".equals(li.kind) || "quiz".equals(li.kind)) {
                                    li.flipped = !li.flipped;
                                    bumpContent();
                                }
                            }
                            invalidate();
                            if (hitT == 2 && cmd != null && hitI < cur().cards.size()) {
                                cmd.onOpenUrl(cur().cards.get(hitI).url);
                            }
                            return true;
                        }
                        if (selType != 0) { selType = 0; selIndex = -1; invalidate(); }
                        if (!hadSel && (tool == 0 || tool == 1 || tool == 5) && !isUiPoint(x, y)) {
                            addDot(x, y);
                            return true;
                        }
                        if (tool == 4 && cmd != null && !isUiPoint(x, y)) {
                            float nx = (x - vr.left) / Math.max(1f, vr.width());
                            float ny = (y - vr.top) / Math.max(1f, vr.height());
                            cmd.onTextAt(nx, ny);
                            return true;
                        }
                        if (tool == 6 && cmd != null && !isUiPoint(x, y)) {
                            float nx = (x - vr.left) / Math.max(1f, vr.width());
                            float ny = (y - vr.top) / Math.max(1f, vr.height());
                            cmd.onCardAt(nx, ny);
                            return true;
                        }
                        return true;
                    }
                }
                if (selType != 0 && !selBar.contains(x, y)) { selType = 0; selIndex = -1; invalidate(); }
                if (pressedSheet >= 0) { pressedSheet = -1; return true; }
                if (live != null) {
                    commitLive();
                    return true;
                }
                if (pressedTop >= 0) {
                    int b = pressedTop; pressedTop = -1;
                    if (b == 0) { if (cmd != null) cmd.onExit(); }
                    else if (b == 1) undo();
                    else if (b == 2) redo();
                    else if (b == 3 && cmd != null) cmd.onSave(this);
                    invalidate();
                    return true;
                }
                if (laserOn) { laserTrail.clear(); invalidate(); }
                if (pressedRail >= 0) {
                    int r = pressedRail; pressedRail = -1;
                    invalidate();
                    if (r == RAIL_PEN) { laserOn = false; setTool(0); }
                    else if (r == RAIL_MARKER) { laserOn = false; setTool(1); }
                    else if (r == RAIL_ERASER) { laserOn = false; setTool(2); }
                    else openSheet();
                    return true;
                }
                if (dockDown) {
                    dockDown = false;
                    int b = -1;
                    if (Math.abs(x - dockDownX) < dp(8)) {
                        for (int i = 0; i < dockRects.length; i++) {
                            if (dockRects[i].contains(x, y)) { b = i; break; }
                        }
                    }
                    pressedDock = -1;
                    invalidate();
                    if (b < 0) return true;
                    runDock(b);
                    return true;
                }
                if (pressedDock >= 0) {
                    int b = pressedDock; pressedDock = -1;
                    invalidate();
                    runDock(b);
                    return true;
                }
                if (pressedWidth >= 0) { pressedWidth = -1; invalidate(); return true; }
                return true;
            }
            case MotionEvent.ACTION_CANCEL: {
                cancelLp();
                // إلغاء النظام يلغي التغيير الجزئي بدل تثبيته
                if (gestureOps != null) {
                    for (int gi = gestureOps.size() - 1; gi >= 0; gi--) gestureOps.get(gi).undo();
                    gestureOps = null;
                    bumpContent();
                }
                if (txItem != null) restore(txItem, txBefore);
                txItem = null; txBefore = null;
                pressedSheet = -1;
                sheetDragging = false;
                sheetDownInside = false;
                live = null;
                pendingDraw = false;
                dragging = false;
                panningPage = false;
                dragCorner = -1; dragSide = -1;
                pressedDock = pressedTop = pressedPage = pressedWidth = -1;
                invalidate();
                return true;
            }
        }
        return super.onTouchEvent(e);
    }



    // ---------- إمكانية الوصول: شجرة افتراضية لـTalkBack ----------
    // كل زر مرسوم على الكانفاس له عقدة وصول بعنوان وحدود وفعل نقر حقيقي.
    private static final String[] DOCK_LABELS = {"كارت موقع", "ملاحظة صوتية", "تركيز", "شاشة سودا",
            "فيديو الحصة", "ليزر", "المؤقت", "إدراج", "كتابة", "أشكال", "قلم", "ماركر",
            "ممحاة", "نوع الورقة", "عدسة مكبرة", "تحريك", "حصة مباشرة", "حجم الواجهة"};
    private static final String[] RAIL_LABELS = {"قلم", "ماركر", "ممحاة", "المزيد"};
    private static final String[] TOP_LABELS = {"خروج", "تراجع", "إعادة", "حفظ الدرس"};
    private static final String[] COLOR_LABELS = {"أسود", "أحمر", "فيروزي", "أزرق", "ذهبي"};
    private static final String[] WIDTH_LABELS = {"خط رفيع", "خط متوسط", "خط عريض"};

    private int a11yCount() {
        int n = DOCK_COUNT + RAIL_COUNT + topRects.length + swatchRects.length + widthRects.length;
        if (sheetOpen) n += sheetItemCount();
        return n;
    }

    private int sheetItemCount() {
        return (sheetMode == 4) ? 24 : (sheetMode == 0 ? 20 : 16);
    }

    private String a11yLabel(int vid) {
        if (vid >= 1000 && vid < 1000 + DOCK_COUNT) return DOCK_LABELS[vid - 1000];
        if (vid >= 1100 && vid < 1100 + RAIL_COUNT) return RAIL_LABELS[vid - 1100];
        if (vid >= 1200 && vid < 1200 + topRects.length) return TOP_LABELS[vid - 1200];
        if (vid >= 1400 && vid < 1400 + swatchRects.length) return COLOR_LABELS[vid - 1400];
        if (vid >= 1500 && vid < 1500 + widthRects.length) return WIDTH_LABELS[vid - 1500];
        if (vid >= 1600) {
            int i = vid - 1600;
            if (sheetMode == 0 && i < SHEET_CAPS.length) return SHEET_CAPS[i];
            if (sheetMode == 1 && i < CEL_CAPS.length) return CEL_CAPS[i];
            if (sheetMode == 2 && i < STAMP_NAMES.length) return STAMP_NAMES[i];
            if (sheetMode == 3 && i < PEN_CAPS.length) return PEN_CAPS[i];
            if (sheetMode == 4 && i < SHAPE_CAPS.length) return SHAPE_CAPS[i];
        }
        return "لوح";
    }

    private RectF a11yRect(int vid) {
        RectF r = null;
        if (vid >= 1000 && vid < 1000 + DOCK_COUNT) r = dockRects[vid - 1000];
        else if (vid >= 1100 && vid < 1100 + RAIL_COUNT) r = railRects[vid - 1100];
        else if (vid >= 1200 && vid < 1200 + topRects.length) r = topRects[vid - 1200];
        else if (vid >= 1400 && vid < 1400 + swatchRects.length) r = swatchRects[vid - 1400];
        else if (vid >= 1500 && vid < 1500 + widthRects.length) r = widthRects[vid - 1500];
        else if (vid >= 1600 && vid - 1600 < sheetRects.length) r = sheetRects[vid - 1600];
        if (r == null || r.isEmpty()) return new RectF(0, 0, dp(48), dp(48));
        // هدف لمس لا يقل عن 48dp في عقدة الوصول
        RectF out = new RectF(r);
        float min = dp(48);
        if (out.width() < min) { float cx = out.centerX(); out.left = cx - min / 2; out.right = cx + min / 2; }
        if (out.height() < min) { float cy = out.centerY(); out.top = cy - min / 2; out.bottom = cy + min / 2; }
        return out;
    }

    private int[] a11yIds() {
        java.util.ArrayList<Integer> ids = new java.util.ArrayList<Integer>();
        for (int i = 0; i < topRects.length; i++) ids.add(1200 + i);
        for (int i = 0; i < RAIL_COUNT; i++) ids.add(1100 + i);
        for (int i = 0; i < swatchRects.length; i++) ids.add(1400 + i);
        for (int i = 0; i < widthRects.length; i++) ids.add(1500 + i);
        for (int i = 0; i < DOCK_COUNT; i++) ids.add(1000 + i);
        if (sheetOpen) for (int i = 0; i < sheetItemCount(); i++) ids.add(1600 + i);
        int[] out = new int[ids.size()];
        for (int i = 0; i < ids.size(); i++) out[i] = ids.get(i);
        return out;
    }

    private boolean a11yClick(int vid) {
        if (vid >= 1000 && vid < 1000 + DOCK_COUNT) { runDock(vid - 1000); return true; }
        if (vid >= 1100 && vid < 1100 + RAIL_COUNT) {
            int r = vid - 1100;
            if (r == RAIL_PEN) { laserOn = false; setTool(0); }
            else if (r == RAIL_MARKER) { laserOn = false; setTool(1); }
            else if (r == RAIL_ERASER) { laserOn = false; setTool(2); }
            else openSheet();
            invalidate();
            return true;
        }
        if (vid >= 1200 && vid < 1200 + topRects.length) {
            int b = vid - 1200;
            if (b == 0) { if (cmd != null) cmd.onExit(); }
            else if (b == 1) undo();
            else if (b == 2) redo();
            else if (cmd != null) cmd.onSave(this);
            invalidate();
            return true;
        }
        if (vid >= 1400 && vid < 1400 + swatchRects.length) {
            color = COLORS[vid - 1400];
            applyColorToSelection(color);
            invalidate();
            return true;
        }
        if (vid >= 1500 && vid < 1500 + widthRects.length) {
            penWidth = WIDTHS[vid - 1500];
            invalidate();
            return true;
        }
        if (vid >= 1600 && sheetOpen) {
            int i = vid - 1600;
            sheetOpen = false;
            invalidate();
            runSheetAction(i);
            return true;
        }
        return false;
    }

    private android.view.accessibility.AccessibilityNodeProvider a11yProvider = null;

    @Override
    public android.view.accessibility.AccessibilityNodeProvider getAccessibilityNodeProvider() {
        if (a11yProvider != null) return a11yProvider;
        a11yProvider = new android.view.accessibility.AccessibilityNodeProvider() {
            @Override
            public android.view.accessibility.AccessibilityNodeInfo createAccessibilityNodeInfo(int virtualViewId) {
                if (virtualViewId == HOST_VIEW_ID) {
                    android.view.accessibility.AccessibilityNodeInfo info =
                            android.view.accessibility.AccessibilityNodeInfo.obtain(LawhView.this);
                    onInitializeAccessibilityNodeInfo(info);
                    int[] ids = a11yIds();
                    for (int i = 0; i < ids.length; i++) info.addChild(LawhView.this, ids[i]);
                    return info;
                }
                android.view.accessibility.AccessibilityNodeInfo info =
                        android.view.accessibility.AccessibilityNodeInfo.obtain();
                info.setPackageName(getContext().getPackageName());
                info.setClassName("android.widget.Button");
                info.setContentDescription(Strings.tr(a11yLabel(virtualViewId)));
                info.setClickable(true);
                info.setEnabled(true);
                info.setVisibleToUser(true);
                info.addAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK);
                RectF r = a11yRect(virtualViewId);
                info.setBoundsInParent(new android.graphics.Rect(
                        (int) r.left, (int) r.top, (int) r.right, (int) r.bottom));
                int[] loc = new int[2];
                getLocationOnScreen(loc);
                info.setBoundsInScreen(new android.graphics.Rect(
                        loc[0] + (int) r.left, loc[1] + (int) r.top,
                        loc[0] + (int) r.right, loc[1] + (int) r.bottom));
                info.setParent(LawhView.this);
                info.setSource(LawhView.this, virtualViewId);
                return info;
            }

            @Override
            public boolean performAction(int virtualViewId, int action, android.os.Bundle arguments) {
                if (action == android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK
                        && virtualViewId != HOST_VIEW_ID) {
                    return a11yClick(virtualViewId);
                }
                return super.performAction(virtualViewId, action, arguments);
            }
        };
        return a11yProvider;
    }

}
