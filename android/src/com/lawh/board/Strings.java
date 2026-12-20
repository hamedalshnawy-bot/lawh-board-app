package com.lawh.board;

import java.util.HashMap;

/**
 * ترجمة واجهة «لوح»: العربية هي الأصل، والإنجليزية ترجمة كاملة للنصوص الظاهرة.
 * النصوص العربية في الكود هي مفاتيح القاموس؛ أي نص بلا ترجمة يظهر كما هو
 * (أسماء الدروس والطلاب ومحتوى المعلم لا تُترجم أبدًا).
 * منطق نقي بلا اعتماد على أندرويد عشان يتختبر آليًا.
 */
final class Strings {
    private Strings() { }

    static volatile boolean english = false;

    static String tr(String ar) {
        if (!english || ar == null) return ar;
        String en = EN.get(ar);
        return en == null ? ar : en;
    }

    /** ترجمة نص مركّب يبدأ بجزء معروف (مثل «اتحفظ: اسم الدرس») — يترجم البادئة ويبقي الباقي. */
    static String trPrefix(String s) {
        if (!english || s == null) return s;
        String en = EN.get(s);
        if (en != null) return en;
        for (java.util.Map.Entry<String, String> e : EN.entrySet()) {
            String k = e.getKey();
            if (k.endsWith(":") || k.endsWith("：")) {
                if (s.startsWith(k)) return e.getValue() + s.substring(k.length());
            }
        }
        return s;
    }

    static String[] trAll(String[] arr) {
        if (!english) return arr;
        String[] out = new String[arr.length];
        for (int i = 0; i < arr.length; i++) out[i] = tr(arr[i]);
        return out;
    }

    private static final HashMap<String, String> EN = new HashMap<String, String>();
    private static void p(String ar, String en) { EN.put(ar, en); }

    static {
        // أزرار وعناوين عامة
        p("رجوع", "Back"); p("إلغاء", "Cancel"); p("إغلاق", "Close"); p("تمام", "OK");
        p("حفظ", "Save"); p("احفظ", "Save"); p("حذف", "Delete"); p("احذف", "Delete");
        p("تسمية", "Rename"); p("تم", "Done"); p("ابدأ", "Start"); p("افتح", "Open");
        p("درس جديد", "New lesson"); p("درس جديد؟", "New lesson?");
        p("دروسي", "My lessons"); p("افتح درس", "Open lesson"); p("اسم الدرس", "Lesson name");
        p("اسم جديد", "New name"); p("تصدير", "Export"); p("الصفحات", "Pages");
        p("خطة الدرس", "Lesson plan"); p("آلة حاسبة", "Calculator");
        p("عجلة الطالب", "Student wheel"); p("مجلة الطالب", "Student wheel");
        p("ملاحظة صوتية", "Voice note"); p("فيديو الحصة", "Lesson video");
        p("نوع الورقة", "Paper type"); p("مربعات", "Grid"); p("مسطر", "Lined");
        p("فاضي", "Blank"); p("نقط", "Dots");
        p("صفحة جديدة", "New page"); p("الصفحة اللي قبل", "Previous page");
        p("الصفحة اللي بعد", "Next page"); p("امسح الصفحة دي", "Clear this page");
        p("احذف الصفحة دي", "Delete this page"); p("امسح الصفحة؟", "Clear page?");
        p("احذف الصفحة؟", "Delete page?"); p("امسح", "Clear");
        p("لازم صفحة واحدة على الأقل", "At least one page is required");
        p("فيه تعديلات غير محفوظة", "Unsaved changes");
        p("لو كمّلت هتضيع. تحفظ الأول؟", "Continuing will lose them. Save first?");
        p("احفظ وكمّل", "Save and continue"); p("كمّل من غير حفظ", "Continue without saving");
        p("تقفل لوح؟", "Close Lawh?");
        p("فيه تعديلات لسه ما اتحفظتش في درس.", "There are changes not saved to a lesson yet.");
        p("احفظ واقفل", "Save and close"); p("اقفل من غير حفظ", "Close without saving");
        p("لقيت درس غير محفوظ", "Unsaved lesson found"); p("استرجع", "Restore");
        p("تجاهل", "Discard"); p("اتسترجع الدرس", "Lesson restored");
        p("المسودة تالفة", "Draft is corrupted");
        p("فيه درس بنفس الاسم", "A lesson with this name exists"); p("تكتب فوقه؟", "Overwrite it?");
        p("اكتب فوقه", "Overwrite");
        p("اتحفظ:", "Saved:"); p("اتفتح:", "Opened:"); p("اتسمّى:", "Renamed:");
        p("اتحذف", "Deleted"); p("مش عارف أحذف الملف", "Could not delete the file");
        p("الملف مش سليم", "File is not valid"); p("مش عارف أحفظ", "Could not save");
        p("مش عارف أسمّيه", "Could not rename it");
        p("مفيش دروس محفوظة لسه", "No saved lessons yet");
        p("مفيش دروس محفوظة لسه — احفظ الدرس من زرار الحفظ فوق.", "No saved lessons yet — save with the save button above.");
        p("دوس على اسم الدرس تفتحه. الحذف والتسمية جنبه.", "Tap a lesson name to open it. Delete and rename are beside it.");
        p("استيراد حزمة", "Import package");
        p("اللي على الشاشة هيتمسح لو مش محفوظ.", "What is on screen will be cleared if not saved.");
        p("لم يُحفظ بعد", "Not saved yet");
        p("اتحفظ تلقائيًا", "Autosaved"); p("تعذّر الحفظ التلقائي", "Autosave failed");
        // تصدير ومشاركة
        p("صورة PNG للصفحة الحالية", "PNG image of current page");
        p("كل الصفحات في ملف PDF", "All pages as PDF");
        p("حزمة درس (.lawhz) — نسخة احتياطية أو للمشاركة", "Lesson package (.lawhz) — backup or sharing");
        p("استيراد حزمة درس", "Import lesson package");
        p("مشاركة الدرس", "Share lesson"); p("مشاركة الفيديو", "Share video");
        p("اللغة: English", "Language: العربية");
        p("حول لوح والتراخيص", "About Lawh & licenses");
        p("بيجهّز الصورة…", "Preparing image…"); p("بيجهّز الـPDF…", "Preparing PDF…");
        p("بيجهّز الحزمة…", "Preparing package…"); p("بيستورد الحزمة…", "Importing package…");
        p("اتصدّرت الحزمة:", "Package exported:"); p("اتستورد الدرس:", "Lesson imported:");
        p("الحزمة تالفة", "Package is corrupted");
        p("اتفتح الدرس بس مش عارف أحفظه", "Lesson opened but could not be saved");
        p("فشل استيراد الحزمة:", "Package import failed:");
        p("فيه تصدير شغال دلوقتي", "An export is already running");
        // أدوات السبورة
        p("قلم", "Pen"); p("ماركر", "Marker"); p("ممحاة", "Eraser"); p("أشكال", "Shapes");
        p("كتابة", "Text"); p("كارت", "Card"); p("ممحاة عناصر", "Object eraser");
        p("تحريك", "Move"); p("خط عربي", "Calligraphy"); p("فرشاة", "Brush");
        p("طبشير", "Chalk"); p("بخاخ", "Spray"); p("ممحاة خط", "Stroke eraser");
        p("قلم عادي", "Pen"); p("قلم خطاط", "Calligraphy pen"); p("قلم رصاص", "Pencil");
        p("قلم نيون", "Neon pen"); p("قلم منقط", "Dotted pen"); p("قلم مزدوج", "Double pen");
        p("حصة مباشرة", "Live class");
        p("مسدس مياه", "Water gun"); p("سهم منقط", "Dotted arrow");
        p("سهم مزدوج", "Double arrow");
        p("موقع", "Website"); p("يوتيوب", "YouTube"); p("ملف PDF", "PDF file");
        p("صورة", "Image"); p("تشجيع", "Celebrate"); p("آية", "Verse"); p("ملصق", "Sticker");
        p("قسمة مطولة", "Long division"); p("الحصة والدرس", "Lesson & class");
        p("برافو!", "Bravo!"); p("اضغط في أي مكان للرجوع", "Tap anywhere to go back");
        p("تصفيق", "Applause"); p("نجوم", "Stars"); p("ألعاب نارية", "Fireworks");
        p("بالونات", "Balloons"); p("قلوب", "Hearts"); p("كونفتي", "Confetti");
        p("برافو", "Bravo"); p("صافرة", "Whistle");
        p("كأس", "Trophy"); p("ميدالية", "Medal"); p("رائع", "Wonderful");
        p("بالونة", "Balloon");
        p("صوت النطق العربي مش متاح على الجهاز — فعّل صوت عربي من إعدادات تحويل النص إلى كلام",
          "Arabic speech voice is not available on this device — enable an Arabic voice in text-to-speech settings");
        p("٣ ثواني", "3 seconds"); p("٥ ثواني", "5 seconds"); p("١٠ ثواني", "10 seconds");
        // أشكال
        p("مثلث", "Triangle"); p("مربع", "Square"); p("مستطيل", "Rectangle");
        p("معين", "Diamond"); p("سداسي", "Hexagon"); p("خماسي", "Pentagon");
        p("مثلث قايم", "Right triangle"); p("أسطوانة", "Cylinder"); p("مكعب", "Cube");
        p("شبه منحرف", "Trapezoid"); p("متوازي أضلاع", "Parallelogram");
        p("بالونة كلام", "Speech bubble"); p("قلب", "Heart"); p("نجمة", "Star");
        p("دايرة", "Circle"); p("سهم عريض", "Block arrow"); p("علامة صح", "Check mark");
        p("علامة غلط", "Cross mark"); p("قوس {", "Brace {"); p("زائد +", "Plus +");
        p("نص دايرة", "Semicircle"); p("حلقة", "Ring"); p("سحابة", "Cloud");
        // أختام
        p("نجمتين", "Two stars"); p("٣ نجوم", "Three stars"); p("أحسنت", "Well done");
        p("ممتاز", "Excellent"); p("عاش", "Great job"); p("صح", "Correct");
        p("ممتاز جدًا", "Outstanding");
        // نص وكروت ومؤقت
        p("نص جديد", "New text"); p("اكتب الكلام هنا", "Write here");
        p("حط على الصفحة", "Place on page"); p("تعديل النص", "Edit text");
        p("كارت يوتيوب", "YouTube card"); p("كارت موقع", "Website card");
        p("لينك يوتيوب", "YouTube link"); p("لينك الموقع (https://…)", "Website link (https://…)");
        p("حط الكارت", "Place card"); p("رابط غير مدعوم", "Unsupported link");
        p("مش عارف أفتح الرابط", "Could not open link");
        p("المؤقت", "Timer"); p("اكتب عدد الدقايق (أي رقم)", "Minutes (any number)");
        p("تشغيل", "Start"); p("إيقاف", "Stop");
        p("اكتب رقم دقايق صحيح", "Enter a valid number of minutes");
        p("خلص الوقت", "Time is up"); p("المؤقت وصل للصفر.", "The timer reached zero.");
        // صوت وفيديو
        p("تسجيل فيديو جديد", "Record new video"); p("استيراد فيديو", "Import video");
        p("مشاهدة الفيديو المسجّل", "Watch recorded videos");
        p("إيقاف التسجيل وحفظ الفيديو", "Stop recording and save");
        p("مشاهدة الفيديوهات المسجّلة", "Watch recorded videos");
        p("تسجيل جديد", "New recording"); p("تسجيلاتي السابقة", "My previous recordings");
        p("الفيديوهات", "Videos"); p("مفيش ملفات محفوظة لسه", "No saved files yet");
        p("بيشتغل…", "Playing…"); p("مش عارف أشغّل الملف", "Could not play the file");
        p("مش عارف أشغّل الملاحظة", "Could not play the note");
        p("الملاحظة اتحفظت", "Note saved");
        p("التسجيل كان قصير أوي أو فشل — الملاحظة ماتضافتش", "Recording too short or failed — note not added");
        p("بيسجّل… دوس المايك تاني للإيقاف والحفظ", "Recording… tap the mic again to stop and save");
        p("أوقف الملاحظة الصوتية الأول — المايك مشغول", "Stop the voice note first — mic is busy");
        p("أوقف تسجيل الحصة الأول — المايك مشغول", "Stop lesson recording first — mic is busy");
        p("تمام — المايك شغال", "OK — microphone is on");
        p("من غير إذن المايك مش هينفع أسجّل", "Recording needs microphone permission");
        p("اسمح بالمايك عشان الصوت يتسجل مع الفيديو", "Allow the mic so audio records with video");
        p("اسمح بالإشعارات عشان يظهر زرار إيقاف التسجيل", "Allow notifications so the stop button appears");
        p("لوح محتاج المايك عشان يسجّل الحصة والملاحظات الصوتية — دوس تاني بعد السماح",
          "Lawh needs the mic for lesson and voice notes — tap again after allowing");
        p("تسجيل الشاشة اتلغى", "Screen recording cancelled");
        p("بيتسجل — اضغط زرار الفيديو تاني عشان توقف", "Recording — tap the video button again to stop");
        p("فيديو الحصة اتحفظ", "Lesson video saved"); p("شغّله", "Play it");
        p("حفظ في المعرض", "Save to gallery"); p("بيحفظ في المعرض…", "Saving to gallery…");
        p("بينسخ الفيديو…", "Copying video…");
        p("تسجيل الحصة ما اشتغلش", "Lesson recording did not work");
        p("الملف طلع فاضي — التسجيل ما اشتغلش على الجهاز ده", "File is empty — recording did not work on this device");
        p("التسجيل اللي كان شغال اتقطع — الملف الناقص اتمسح", "Interrupted recording — partial file deleted");
        p("مفيش تطبيق فيديو", "No video app found");
        // استيراد
        p("بيستورد الـPDF…", "Importing PDF…"); p("بيستورد الصورة…", "Importing image…");
        p("مش لاقي تطبيق يفتح PDF", "No app found to open PDF");
        p("مش لاقي تطبيق صور", "No photos app found");
        p("مش لاقي تطبيق ملفات", "No files app found");
        p("الصورة نزلت على الصفحة — اضغط مطولًا عليها لتحريكها وتكبيرها",
          "Image placed — long-press it to move and resize");
        p("فشل الاستيراد:", "Import failed:");
        p("فشل استيراد الـPDF:", "PDF import failed:");
        p("فشل استيراد الصورة:", "Image import failed:");
        p("مش عارف أستورد الفيديو:", "Could not import video:");
        // خطة وعجلة وقرآن
        p("اكتب خطة الدرس: الأهداف / الخطوات / الواجب", "Write the lesson plan: goals / steps / homework");
        p("خطة الدرس اتحفظت مع الدرس", "Lesson plan saved with the lesson");
        p("أسماء الطلاب (اسم في كل سطر)", "Student names (one per line)");
        p("لُف العجلة", "Spin the wheel"); p("اكتب اسم واحد على الأقل", "Write at least one name");
        p("اضغط «لف تاني»", "Tap “Spin again”"); p("بيلف…", "Spinning…");
        p("بدون تكرار (يشيل الفايز تلقائي)", "No repeats (removes winner automatically)");
        p("اكتب الفايز على السبورة", "Write winner on board"); p("اخلط الأسماء", "Shuffle names");
        p("لف العجلة الأول", "Spin the wheel first"); p("اتكتب على السبورة", "Written on board");
        p("لف تاني", "Spin again"); p("شيل الفايز", "Remove winner");
        p("لازم يفضل اسمين على الأقل (ولف العجلة الأول)", "Keep at least two names (and spin first)");
        p("اختار السورة", "Choose surah");
        p("أضف البسملة قبل الآيات", "Add Basmala before verses");
        p("اكتب اسم السورة كعنوان", "Write surah name as title");
        p("حط الآيات", "Place verses"); p("الآيات اتحطت على الصفحة", "Verses placed on page");
        p("الحد الأقصى ٤٠ آية في المرة", "Maximum 40 verses at a time");
        p("نص القرآن لسه بيتحمّل… جرّب تاني بعد ثواني", "Quran text still loading… try again in a few seconds");
        p("نص القرآن ما اتحمّلش — أعد تشغيل البرنامج", "Quran text failed to load — restart the app");
        // حاسبة
        p("خطأ", "Error"); p("دوس C للمسح", "Tap C to clear");
        p("اكتب النتيجة على السبورة", "Write result on board");
        // إفصاح التسجيل
        p("قبل ما تبدأ التسجيل", "Before recording");
        p("التسجيل بيصوّر الشاشة كلها مش السبورة بس، وبيسجّل صوت المايك، وبيكمل لو خرجت من البرنامج. أي إشعار أو تطبيق تفتحه هيتسجل. الحد الأقصى ساعتين أو ٢ جيجا للجلسة الواحدة.",
          "Recording captures the whole screen, not just the board, records the microphone, and continues if you leave the app. Any notification or app you open will be recorded. Maximum 2 hours or 2 GB per session.");
        p("فاهم، ابدأ", "Understood, start");
        p("المساحة الحرة قليلة — فضّي مساحة قبل التسجيل", "Low free space — free up space before recording");
        p("الملف أكبر من الحد المسموح", "File is larger than the allowed limit");
        p("فيه استيراد شغال — استنى لما يخلص", "An import is running — wait for it to finish");
        p("الدرس ده مفتوح دلوقتي — حذفه هيمسح النسخة المحفوظة ويفضل اللي على الشاشة من غير حفظ. تكمل؟",
          "This lesson is open now — deleting removes the saved copy and leaves the screen unsaved. Continue?");
        p("لوح — سبورة دروس", "Lawh — lesson board"); p("رسم", "Draw"); p("ليزر", "Laser");
        p("شاشة سودا", "Black screen"); p("تركيز", "Focus"); p("إدراج", "Insert");
        p("نوع الورقة", "Paper type"); p("عدسة مكبرة", "Magnifier"); p("خروج", "Exit");
        p("تراجع", "Undo"); p("إعادة", "Redo"); p("حفظ الدرس", "Save lesson");
        p("أسود", "Black"); p("أحمر", "Red"); p("فيروزي", "Teal"); p("أزرق", "Blue"); p("ذهبي", "Gold");
        p("خط رفيع", "Thin line"); p("خط متوسط", "Medium line"); p("خط عريض", "Thick line");
        p("المزيد", "More"); p("كارت موقع", "Website card");
        p("يوتيوب — اضغط للفتح", "YouTube — tap to open"); p("موقع — اضغط للفتح", "Website — tap to open");
        p("إدراج في الصفحة", "Insert into page"); p("تشجيع واحتفال", "Celebration");
        p("أختام", "Stamps"); p("أدوات الرسم", "Drawing tools"); p("الأشكال", "Shapes");
        p("وجه مبتسم", "Smiley face"); p("وجه ممتاز", "Great face"); p("تاج", "Crown");
        p("إلى آية (اختياري — لآية واحدة سيبها فاضية)", "To verse (optional — leave empty for one verse)");
        p("ملف غير صالح", "Invalid file");
    }
}
