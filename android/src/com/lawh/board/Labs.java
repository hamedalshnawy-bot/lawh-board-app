package com.lawh.board;

import java.util.ArrayList;
import java.util.Locale;
import java.util.Random;

/**
 * منطق «مختبرات سفير العلم» النقي (4.5) — بلا أي اعتماد على أندرويد،
 * عشان يتختبر على JVM عادية في tests/LabsTest.java.
 * كل أداة تولّد عنوانًا ونصًا (وأحيانًا معاملات رسم) تتحول لبطاقة
 * على السبورة تتحرك وتتكبر وتتحذف وتتحفظ مع الدرس.
 */
final class Labs {
    private Labs() { }

    // ---------- أدوات عامة ----------
    static String fmt(double v) {
        if (Double.isNaN(v) || Double.isInfinite(v)) return "—";
        if (Math.abs(v - Math.round(v)) < 1e-9 && Math.abs(v) < 1e12)
            return String.valueOf(Math.round(v));
        String s = String.format(Locale.US, "%.4f", v);
        while (s.endsWith("0")) s = s.substring(0, s.length() - 1);
        if (s.endsWith(".")) s = s.substring(0, s.length() - 1);
        return s;
    }

    static double parseNum(String s, double fallback) {
        if (s == null) return fallback;
        s = s.trim()
                .replace('٠', '0').replace('١', '1').replace('٢', '2').replace('٣', '3')
                .replace('٤', '4').replace('٥', '5').replace('٦', '6').replace('٧', '7')
                .replace('٨', '8').replace('٩', '9')
                .replace('٫', '.').replace(',', '.').replace(" ", "");
        if (s.length() == 0) return fallback;
        try {
            double v = Double.parseDouble(s);
            return (Double.isNaN(v) || Double.isInfinite(v)) ? fallback : v;
        } catch (Exception e) { return fallback; }
    }

    static String clean(String s, int max) {
        if (s == null) return "";
        s = s.replace("\r\n", "\n").replace('\r', '\n').trim();
        return s.length() > max ? s.substring(0, max) : s;
    }

    static String joinLines(ArrayList<String> lines) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) sb.append('\n');
            sb.append(lines.get(i));
        }
        return sb.toString();
    }

    // ---------- 1) مختبر عربية ----------
    static final String[] ARABIC_LETTERS = {
            "بَ بِ بُ", "بَا بِي بُو", "تَ تِ تُ", "تَا تِي تُو",
            "مَ مِ مُ", "مَا مِي مُو", "سَ سِ سُ", "سَا سِي سُو",
            "نَ نِ نُ", "نَا نِي نُو", "رَ رِ رُ", "رَا رِي رُو"
    };
    static final String[] ARABIC_WORDS = {
            "كِتَابٌ", "مَدْرَسَةٌ", "شَمْسٌ", "قَمَرٌ",
            "بَابٌ", "نُورٌ", "حَدِيقَةٌ", "سَيَّارَةٌ"
    };

    private static boolean isMark(char c) {
        return (c >= 0x064B && c <= 0x0652) || c == 0x0670 || c == 0x0640;
    }
    private static boolean hasVowel(String cluster) {
        for (int i = 0; i < cluster.length(); i++) {
            char c = cluster.charAt(i);
            if (c >= 0x064B && c <= 0x0650) return true; // تنوين وفتحة وضمة وكسرة
        }
        return false;
    }

    /** تقسيم كلمة مشكولة لمقاطع صوتية تقريبية للتدريب (كِتَابٌ ← كِ / تَا / بٌ). */
    static ArrayList<String> syllables(String word) {
        ArrayList<String> out = new ArrayList<String>();
        if (word == null) return out;
        word = word.trim();
        // عناقيد: حرف + علاماته
        ArrayList<String> cl = new ArrayList<String>();
        StringBuilder cur = null;
        for (int i = 0; i < word.length(); i++) {
            char c = word.charAt(i);
            if (c == ' ') {
                if (cur != null) { cl.add(cur.toString()); cur = null; }
                cl.add(" ");
            } else if (isMark(c) && cur != null) {
                cur.append(c);
            } else {
                if (cur != null) cl.add(cur.toString());
                cur = new StringBuilder().append(c);
            }
        }
        if (cur != null) cl.add(cur.toString());

        StringBuilder syl = new StringBuilder();
        boolean sylVowel = false;
        for (int i = 0; i < cl.size(); i++) {
            String g = cl.get(i);
            if (g.equals(" ")) {
                if (syl.length() > 0) { out.add(syl.toString()); syl.setLength(0); sylVowel = false; }
                continue;
            }
            char base = g.charAt(0);
            boolean longVowel = (base == 'ا' || base == 'و' || base == 'ي' || base == 'ى')
                    && !hasVowel(g) && g.indexOf('ّ') < 0;
            if (g.indexOf('ّ') >= 0 && syl.length() > 0) {
                // الشدة: نصفها يقفل المقطع السابق ونصفها يفتح مقطعًا جديدًا
                syl.append(base).append('ْ');
                out.add(syl.toString());
                syl.setLength(0);
                String rest = g.replace("ّ", "");
                syl.append(rest);
                sylVowel = hasVowel(rest);
                continue;
            }
            if (syl.length() > 0 && sylVowel && hasVowel(g) && !longVowel) {
                out.add(syl.toString());
                syl.setLength(0);
                sylVowel = false;
            }
            syl.append(g);
            if (hasVowel(g)) sylVowel = true;
        }
        if (syl.length() > 0) out.add(syl.toString());
        return out;
    }

    static String maddType(String word) {
        if (word == null) return "";
        ArrayList<String> found = new ArrayList<String>();
        for (int i = 1; i < word.length(); i++) {
            char c = word.charAt(i);
            // حرف المد بعد حركته المناسبة (مع تخطي علامات بينهما تقريبيًا)
            String before = word.substring(0, i);
            if (c == 'ا' && before.endsWith("َ") && !found.contains("مد بالألف (ـَا)")) found.add("مد بالألف (ـَا)");
            if (c == 'و' && before.endsWith("ُ") && !found.contains("مد بالواو (ـُو)")) found.add("مد بالواو (ـُو)");
            if (c == 'ي' && before.endsWith("ِ") && !found.contains("مد بالياء (ـِي)")) found.add("مد بالياء (ـِي)");
        }
        return joinLines(found).replace('\n', '،');
    }

    /** بطاقة عربية: كلمة المعلم أو نموذج جاهز، مع التشكيل والمقاطع والمد. */
    static String[] arabicCard(String teacherWord, int presetIndex) {
        String word = clean(teacherWord, 60);
        if (word.length() == 0) {
            int i = Math.max(0, Math.min(ARABIC_WORDS.length - 1, presetIndex));
            word = ARABIC_WORDS[i];
        }
        ArrayList<String> syl = syllables(word);
        StringBuilder sb = new StringBuilder();
        sb.append(word).append('\n');
        if (!syl.isEmpty()) {
            sb.append("المقاطع: ");
            for (int i = 0; i < syl.size(); i++) {
                if (i > 0) sb.append(" / ");
                sb.append(syl.get(i));
            }
            sb.append('\n');
        }
        String madd = maddType(word);
        sb.append(madd.length() > 0 ? madd : "لا يوجد حرف مد ظاهر — راجع التشكيل");
        sb.append("\nاقرأ بصوت عالٍ، ثم اكتب الكلمة في كراستك.");
        return new String[]{"مختبر عربية", sb.toString()};
    }

    static String[] arabicLettersCard() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < ARABIC_LETTERS.length; i++) {
            if (i > 0) sb.append(i % 2 == 0 ? '\n' : "    ");
            sb.append(ARABIC_LETTERS[i]);
        }
        sb.append("\nالحركات القصيرة: فتحة َ  كسرة ِ  ضمة ُ");
        sb.append("\nالمدود: ـَا  ـِي  ـُو");
        return new String[]{"حروف بالتشكيل والمدود", sb.toString()};
    }

    // ---------- 2) أوراق عمل A4 ----------
    static final String[] WORKSHEET_TYPES = {"نسخ", "إملاء", "تمييز", "فهم قرائي"};

    static String[] worksheet(int type, String title, String text) {
        String t = clean(title, 80);
        String body = clean(text, 4000);
        ArrayList<String> lines = new ArrayList<String>();
        lines.add("الاسم: ........................    الفصل: ........    التاريخ: ........");
        if (type == 0) { // نسخ
            if (t.length() == 0) t = "ورقة عمل — نسخ";
            if (body.length() == 0) body = "العِلْمُ نُورٌ وَالْجَهْلُ ظَلَامٌ";
            lines.add("انسخ الجملة بخط جميل:");
            lines.add(body);
            for (int i = 0; i < 4; i++) lines.add("…………………………………………………………………………");
        } else if (type == 1) { // إملاء
            if (t.length() == 0) t = "ورقة عمل — إملاء";
            lines.add("استمع إلى المعلم واكتب ما تسمعه:");
            if (body.length() > 0) lines.add("(للمعلم: " + body + ")");
            for (int i = 0; i < 6; i++) lines.add((i + 1) + ". …………………………………………………………………………");
        } else if (type == 2) { // تمييز
            if (t.length() == 0) t = "ورقة عمل — تمييز";
            if (body.length() == 0)
                body = "بَ / تَ / ثَ\nسَ / شَ\nدَ / ذَ\nرَ / زَ\nطَ / ظَ\nعَ / غَ";
            lines.add("ضع دائرة حول الحرف أو الكلمة الصحيحة:");
            String[] rows = body.split("\n");
            for (int i = 0; i < rows.length && i < 10; i++)
                if (rows[i].trim().length() > 0) lines.add((i + 1) + ".   " + rows[i].trim());
        } else { // فهم قرائي
            if (t.length() == 0) t = "ورقة عمل — فهم قرائي";
            if (body.length() == 0)
                body = "ذَهَبَ أَحْمَدُ إِلَى الْمَدْرَسَةِ مُبَكِّرًا، وَقَابَلَ صَدِيقَهُ عُمَرَ فِي الْفِنَاءِ.";
            lines.add("اقرأ النص ثم أجب:");
            lines.add(body);
            lines.add("1. ما الفكرة الرئيسية في النص؟ ………………………………");
            lines.add("2. اذكر كلمة تدل على مكان: ………………………………");
            lines.add("3. ضع عنوانًا مناسبًا للنص: ………………………………");
        }
        return new String[]{t, joinLines(lines)};
    }

    // ---------- 3) مختبر علوم ----------
    /** قانون أوم: يرجع [التيار A, القدرة W] أو null لو المقاومة صفر/سالبة. */
    static double[] ohm(double volts, double ohms) {
        if (ohms <= 0 || Double.isNaN(volts) || Double.isNaN(ohms)) return null;
        double i = volts / ohms;
        return new double[]{i, volts * i};
    }

    static String[] ohmCard(double volts, double ohms) {
        double[] r = ohm(volts, ohms);
        if (r == null) return new String[]{"قانون أوم", "المقاومة لازم تكون أكبر من صفر."};
        return new String[]{"تجربة: قانون أوم",
                "الجهد V = " + fmt(volts) + " فولت\n"
                + "المقاومة R = " + fmt(ohms) + " أوم\n"
                + "التيار I = V ÷ R = " + fmt(volts) + " ÷ " + fmt(ohms) + " = " + fmt(r[0]) + " أمبير\n"
                + "القدرة P = V × I = " + fmt(r[1]) + " واط"};
    }

    /**
     * الطفو: كثافة الجسم وكثافة السائل (كجم/م³) وحجم الجسم (لتر).
     * يرجع [يطفو؟1:0, نسبة الغمر %, قوة الدفع N عند الاتزان/الغمر الكامل, وزن الجسم N]
     */
    static double[] buoyancy(double objDensity, double fluidDensity, double volumeLiters) {
        if (objDensity <= 0 || fluidDensity <= 0 || volumeLiters <= 0) return null;
        double vM3 = volumeLiters / 1000.0;
        double weight = objDensity * vM3 * 9.8;
        boolean floats = objDensity < fluidDensity;
        double submerged = floats ? (objDensity / fluidDensity) * 100.0 : 100.0;
        double thrust = fluidDensity * vM3 * (submerged / 100.0) * 9.8;
        return new double[]{floats ? 1 : 0, submerged, thrust, weight};
    }

    static String[] buoyancyCard(double objDensity, double fluidDensity, double volumeLiters) {
        double[] r = buoyancy(objDensity, fluidDensity, volumeLiters);
        if (r == null) return new String[]{"تجربة: الطفو", "الكثافة والحجم لازم يكونوا أكبر من صفر."};
        return new String[]{"تجربة: الطفو والغوص",
                "كثافة الجسم = " + fmt(objDensity) + " كجم/م³\n"
                + "كثافة السائل = " + fmt(fluidDensity) + " كجم/م³\n"
                + "حجم الجسم = " + fmt(volumeLiters) + " لتر\n"
                + (r[0] == 1
                    ? "النتيجة: يطفو ✓ ويغمر منه " + fmt(r[1]) + "% فقط"
                    : "النتيجة: يغوص ✗ لأن كثافته أكبر من السائل") + "\n"
                + "قوة الدفع = " + fmt(r[2]) + " نيوتن\n"
                + "وزن الجسم = " + fmt(r[3]) + " نيوتن"};
    }

    /** حالات المادة للماء حسب الحرارة: 0 صلب، 1 سائل، 2 غاز. */
    static int waterState(double tempC) {
        if (tempC < 0) return 0;
        if (tempC < 100) return 1;
        return 2;
    }

    static String[] particlesCard(double tempC) {
        int st = waterState(tempC);
        String name = st == 0 ? "صلبة (ثلج)" : (st == 1 ? "سائلة (ماء)" : "غازية (بخار)");
        String desc = st == 0
                ? "الجسيمات متقاربة جدًا وتهتز في مكانها — شكل ثابت وحجم ثابت."
                : (st == 1
                    ? "الجسيمات متقاربة لكنها تنزلق فوق بعضها — حجم ثابت وشكل الإناء."
                    : "الجسيمات متباعدة وتتحرك بسرعة في كل الاتجاهات — لا شكل ولا حجم ثابت.");
        return new String[]{"تجربة: جسيمات وحالات المادة",
                "درجة الحرارة = " + fmt(tempC) + "°م\n"
                + "حالة الماء: " + name + "\n" + desc};
    }

    // ---------- 4) بطاقات أسئلة وإجابات ----------
    /** كل سطر: سؤال | إجابة (أو = أو Tab). يرجع قائمة [سؤال, إجابة]. */
    static ArrayList<String[]> parseFlashcards(String text) {
        ArrayList<String[]> out = new ArrayList<String[]>();
        if (text == null) return out;
        String[] rows = text.split("\n");
        for (int i = 0; i < rows.length && out.size() < 50; i++) {
            String row = rows[i].trim();
            if (row.length() == 0) continue;
            int cut = -1;
            String[] seps = {"|", "\t", "="};
            for (int k = 0; k < seps.length && cut < 0; k++) cut = row.indexOf(seps[k]);
            if (cut <= 0) continue;
            String q = clean(row.substring(0, cut), 500);
            String a = clean(row.substring(cut + 1), 500);
            if (q.length() > 0 && a.length() > 0) out.add(new String[]{q, a});
        }
        return out;
    }

    // ---------- 5) قوالب دراسات ومهارات ----------
    static final String[][] TEMPLATES = {
            {"خريطة مفاهيم", "الفكرة الرئيسية: ………………\nفرع 1: ………………\nفرع 2: ………………\nفرع 3: ………………\nمثال: ………………"},
            {"خط زمني", "الحدث الأول: ……………… (السنة: ……)\nالحدث الثاني: ……………… (السنة: ……)\nالحدث الثالث: ……………… (السنة: ……)\nالنتيجة: ………………"},
            {"مقارنة بين شيئين", "وجه المقارنة: ………………\nالأول: ………………\nالثاني: ………………\nأوجه الشبه: ………………\nأوجه الاختلاف: ………………"},
            {"سبب ونتيجة", "السبب: ………………\nالنتيجة: ………………\nدليل من الدرس: ………………\nماذا لو تغير السبب؟ ………………"},
            {"شخصية تاريخية", "الاسم: ………………\nالعصر: ………………\nأهم أعماله: ………………\nأثره: ………………\nدرس أتعلمه منه: ………………"},
            {"موقع جغرافي", "المكان: ………………\nالموقع: ………………\nالمناخ: ………………\nالموارد: ………………\nأهميته: ………………"},
            {"جدول: أعرف / أريد / تعلمت", "ماذا أعرف؟ ………………\nماذا أريد أن أعرف؟ ………………\nماذا تعلمت؟ ………………"},
            {"حل مشكلة", "المشكلة: ………………\nالأسباب: ………………\nحلول مقترحة: ………………\nأفضل حل ولماذا؟ ………………\nخطوات التنفيذ: ………………"},
            {"عصف ذهني", "السؤال: ………………\nفكرة 1: ………………\nفكرة 2: ………………\nفكرة 3: ………………\nأفضل فكرة: ………………"},
            {"تقييم ذاتي", "أتقنت اليوم: ………………\nما زال صعبًا: ………………\nسأتدرب على: ………………\nنجومي اليوم: ☆ ☆ ☆ ☆ ☆"},
            {"خطة مشروع", "اسم المشروع: ………………\nالهدف: ………………\nالأدوات: ………………\nالخطوات: ………………\nموعد التسليم: ………………"},
            {"ملخص الدرس", "عنوان الدرس: ………………\nأهم 3 أفكار: ………………\nكلمة جديدة ومعناها: ………………\nسؤال للمراجعة: ………………"},
    };

    // ---------- 6) هندسة ودوال ----------
    /** دالة تربيعية/خطية: يرجع [المميز, جذر1 أو NaN, جذر2 أو NaN, رأس س, رأس ص] */
    static double[] quadratic(double a, double b, double c) {
        if (a == 0) {
            double root = (b != 0) ? -c / b : Double.NaN;
            return new double[]{Double.NaN, root, Double.NaN, Double.NaN, c};
        }
        double disc = b * b - 4 * a * c;
        double vx = -b / (2 * a);
        double vy = a * vx * vx + b * vx + c;
        double r1 = Double.NaN, r2 = Double.NaN;
        if (disc >= 0) {
            double s = Math.sqrt(disc);
            r1 = (-b - s) / (2 * a);
            r2 = (-b + s) / (2 * a);
        }
        return new double[]{disc, r1, r2, vx, vy};
    }

    static String[] functionCard(double a, double b, double c) {
        if (a == 0 && b == 0)
            return new String[]{"دالة", "دالة ثابتة: ص = " + fmt(c) + " — خط أفقي."};
        if (a == 0) {
            double[] q = quadratic(a, b, c);
            return new String[]{"دالة خطية",
                    "ص = " + fmt(b) + "س " + (c >= 0 ? "+ " : "− ") + fmt(Math.abs(c)) + "\n"
                    + "الميل = " + fmt(b) + (b > 0 ? " (تزايدية)" : " (تناقصية)") + "\n"
                    + "المقطع الصادي = " + fmt(c) + "\n"
                    + "الجذر (ص=0) عند س = " + fmt(q[1])};
        }
        double[] q = quadratic(a, b, c);
        String roots = Double.isNaN(q[1])
                ? "لا جذور حقيقية (المميز سالب)"
                : (Math.abs(q[1] - q[2]) < 1e-9
                    ? "جذر مكرر: س = " + fmt(q[1])
                    : "الجذران: س = " + fmt(q[1]) + " ، س = " + fmt(q[2]));
        return new String[]{"دالة تربيعية",
                "ص = " + fmt(a) + "س² " + (b >= 0 ? "+ " : "− ") + fmt(Math.abs(b)) + "س "
                + (c >= 0 ? "+ " : "− ") + fmt(Math.abs(c)) + "\n"
                + "فتحة القطع: " + (a > 0 ? "لأعلى ∪" : "لأسفل ∩") + "\n"
                + "رأس القطع: (" + fmt(q[3]) + " ، " + fmt(q[4]) + ")\n"
                + "المميز Δ = " + fmt(q[0]) + "\n" + roots + "\n"
                + "المقطع الصادي = " + fmt(c)};
    }

    /** شكل بالأبعاد: 0 مثلث قائم (قاعدة، ارتفاع)، 1 مستطيل (طول، عرض)، 2 دائرة (نصف القطر، -) */
    static String[] shapeCard(int kind, double x, double y) {
        if (x <= 0 || (kind != 2 && y <= 0))
            return new String[]{"هندسة", "الأبعاد لازم تكون أكبر من صفر."};
        if (kind == 0) {
            double hyp = Math.hypot(x, y);
            double ang = Math.toDegrees(Math.atan2(y, x));
            return new String[]{"مثلث قائم الزاوية",
                    "القاعدة = " + fmt(x) + " ، الارتفاع = " + fmt(y) + "\n"
                    + "الوتر = √(" + fmt(x) + "² + " + fmt(y) + "²) = " + fmt(hyp) + "\n"
                    + "المساحة = " + fmt(x * y / 2) + "\n"
                    + "المحيط = " + fmt(x + y + hyp) + "\n"
                    + "زاوية القاعدة ≈ " + fmt(ang) + "°"};
        }
        if (kind == 1) {
            return new String[]{"مستطيل",
                    "الطول = " + fmt(x) + " ، العرض = " + fmt(y) + "\n"
                    + "المساحة = " + fmt(x * y) + "\n"
                    + "المحيط = " + fmt(2 * (x + y)) + "\n"
                    + "القطر = " + fmt(Math.hypot(x, y))};
        }
        return new String[]{"دائرة",
                "نصف القطر نق = " + fmt(x) + "\n"
                + "القطر = " + fmt(2 * x) + "\n"
                + "المحيط = 2π نق = " + fmt(2 * Math.PI * x) + "\n"
                + "المساحة = π نق² = " + fmt(Math.PI * x * x)};
    }

    // ---------- 7) رياضيات بصرية ----------
    static final String[] PLACE_NAMES = {"آحاد", "عشرات", "مئات", "آلاف", "عشرات الآلاف", "مئات الآلاف", "ملايين"};

    static String[] placeValueCard(long n) {
        if (n < 0) n = -n;
        String digits = String.valueOf(n);
        ArrayList<String> lines = new ArrayList<String>();
        lines.add("العدد: " + n);
        ArrayList<String> expanded = new ArrayList<String>();
        for (int i = 0; i < digits.length(); i++) {
            int pos = digits.length() - 1 - i;
            int d = digits.charAt(i) - '0';
            String place = pos < PLACE_NAMES.length ? PLACE_NAMES[pos] : ("10^" + pos);
            long value = d * (long) Math.pow(10, pos);
            lines.add("الرقم " + d + " في خانة " + place + " وقيمته " + value);
            if (d != 0) expanded.add(String.valueOf(value));
        }
        StringBuilder ex = new StringBuilder();
        for (int i = 0; i < expanded.size(); i++) {
            if (i > 0) ex.append(" + ");
            ex.append(expanded.get(i));
        }
        lines.add("الصورة التحليلية: " + n + " = " + ex);
        return new String[]{"القيمة المكانية", joinLines(lines)};
    }

    static long gcd(long a, long b) {
        a = Math.abs(a); b = Math.abs(b);
        while (b != 0) { long t = a % b; a = b; b = t; }
        return a == 0 ? 1 : a;
    }

    static String[] fractionCard(long num, long den) {
        if (den == 0) return new String[]{"كسور", "المقام لا يمكن أن يكون صفرًا."};
        if (den < 0) { den = -den; num = -num; }
        long g = gcd(num, den);
        long sn = num / g, sd = den / g;
        double dec = (double) num / den;
        StringBuilder sb = new StringBuilder();
        sb.append("الكسر: ").append(num).append("/").append(den).append('\n');
        if (g > 1) sb.append("في أبسط صورة: ").append(sn).append("/").append(sd).append('\n');
        if (Math.abs(num) >= den && den != 0)
            sb.append("عدد كسري: ").append(num / den).append(" و ").append(Math.abs(num % den)).append("/").append(den).append('\n');
        sb.append("كعدد عشري = ").append(fmt(dec)).append('\n');
        sb.append("كنسبة مئوية = ").append(fmt(dec * 100)).append("%\n");
        sb.append("كسور مكافئة: ").append(num * 2).append("/").append(den * 2)
          .append(" ، ").append(num * 3).append("/").append(den * 3);
        return new String[]{"كسور بصرية", sb.toString()};
    }

    /** شبكة ضرب (نموذج المساحة): تفكيك العددين لعشرات وآحاد. */
    static String[] multiplicationCard(long a, long b) {
        long aT = (a / 10) * 10, aO = a % 10;
        long bT = (b / 10) * 10, bO = b % 10;
        ArrayList<String> lines = new ArrayList<String>();
        lines.add(a + " × " + b + " = " + (a * b));
        if (a >= 10 && b >= 10) {
            lines.add("نفكك: " + a + " = " + aT + " + " + aO + " ، " + b + " = " + bT + " + " + bO);
            lines.add(aT + " × " + bT + " = " + (aT * bT));
            lines.add(aT + " × " + bO + " = " + (aT * bO));
            lines.add(aO + " × " + bT + " = " + (aO * bT));
            lines.add(aO + " × " + bO + " = " + (aO * bO));
            lines.add("المجموع = " + (aT * bT) + " + " + (aT * bO) + " + " + (aO * bT) + " + " + (aO * bO) + " = " + (a * b));
        } else {
            lines.add("مجموعات: " + a + " مجموعات في كل منها " + b);
            StringBuilder row = new StringBuilder();
            for (long i = 0; i < Math.min(a, 12); i++) {
                for (long j = 0; j < Math.min(b, 12); j++) row.append("● ");
                row.append('\n');
            }
            lines.add(row.toString().trim());
        }
        return new String[]{"شبكة ضرب", joinLines(lines)};
    }

    // ---------- 8) اختبار تفاعلي أوفلاين ----------
    static class QuizQ {
        String q;
        String[] choices;
        int correct; // فهرس الاختيار الصحيح
        QuizQ(String q, String[] choices, int correct) {
            this.q = q; this.choices = choices; this.correct = correct;
        }
    }

    /** أسئلة رياضيات تلقائية: مستوى 1 جمع/طرح، 2 ضرب/قسمة، 3 مختلط وخطوتين. */
    static ArrayList<QuizQ> autoMathQuiz(int level, int count, long seed) {
        ArrayList<QuizQ> out = new ArrayList<QuizQ>();
        Random rnd = new Random(seed);
        count = Math.max(1, Math.min(20, count));
        for (int i = 0; i < count; i++) {
            String q;
            long ans;
            if (level <= 1) {
                long a = 3 + rnd.nextInt(48), b = 2 + rnd.nextInt(40);
                if (rnd.nextBoolean()) { q = a + " + " + b + " = ؟"; ans = a + b; }
                else { if (b > a) { long t = a; a = b; b = t; } q = a + " − " + b + " = ؟"; ans = a - b; }
            } else if (level == 2) {
                long a = 2 + rnd.nextInt(11), b = 2 + rnd.nextInt(11);
                if (rnd.nextBoolean()) { q = a + " × " + b + " = ؟"; ans = a * b; }
                else { q = (a * b) + " ÷ " + a + " = ؟"; ans = b; }
            } else {
                long a = 4 + rnd.nextInt(20), b = 2 + rnd.nextInt(9), c = 2 + rnd.nextInt(15);
                if (rnd.nextBoolean()) { q = a + " + " + b + " × " + c + " = ؟"; ans = a + b * c; }
                else { q = "(" + a + " + " + c + ") × " + b + " = ؟"; ans = (a + c) * b; }
            }
            // اختيارات: الصحيح + 3 مشتتات قريبة ومختلفة
            ArrayList<Long> opts = new ArrayList<Long>();
            opts.add(ans);
            int guard = 0;
            while (opts.size() < 4 && guard++ < 60) {
                long delta = 1 + rnd.nextInt(10);
                long cand = rnd.nextBoolean() ? ans + delta : ans - delta;
                if (cand >= 0 && !opts.contains(cand)) opts.add(cand);
            }
            while (opts.size() < 4) opts.add(ans + opts.size() + 10);
            // خلط حتمي بنفس البذرة
            for (int k = opts.size() - 1; k > 0; k--) {
                int j = rnd.nextInt(k + 1);
                long t = opts.get(k); opts.set(k, opts.get(j)); opts.set(j, t);
            }
            String[] ch = new String[4];
            int correct = 0;
            for (int k = 0; k < 4; k++) {
                ch[k] = String.valueOf(opts.get(k));
                if (opts.get(k) == ans) correct = k;
            }
            out.add(new QuizQ(q, ch, correct));
        }
        return out;
    }

    /**
     * اختيار من متعدد من المعلم، كل سطر:
     * السؤال | اختيار | اختيار | *الاختيار الصحيح | اختيار
     */
    static ArrayList<QuizQ> parseMcq(String text) {
        ArrayList<QuizQ> out = new ArrayList<QuizQ>();
        if (text == null) return out;
        String[] rows = text.split("\n");
        for (int i = 0; i < rows.length && out.size() < 30; i++) {
            String row = rows[i].trim();
            if (row.length() == 0) continue;
            String[] parts = row.split("\\|");
            if (parts.length < 3) continue;
            String q = clean(parts[0], 500);
            ArrayList<String> ch = new ArrayList<String>();
            int correct = -1;
            for (int k = 1; k < parts.length && ch.size() < 6; k++) {
                String c = parts[k].trim();
                if (c.length() == 0) continue;
                if (c.startsWith("*")) { correct = ch.size(); c = c.substring(1).trim(); }
                if (c.length() > 0) ch.add(clean(c, 200));
            }
            if (q.length() > 0 && ch.size() >= 2 && correct >= 0 && correct < ch.size())
                out.add(new QuizQ(q, ch.toArray(new String[0]), correct));
        }
        return out;
    }

    /** تصحيح فوري: answers فهارس اختيارات الطالب (-1 = لم يجب). يرجع [صح, الكل, النسبة%] */
    static double[] gradeQuiz(ArrayList<QuizQ> qs, int[] answers) {
        int right = 0;
        for (int i = 0; i < qs.size(); i++)
            if (answers != null && i < answers.length && answers[i] == qs.get(i).correct) right++;
        double pct = qs.isEmpty() ? 0 : (right * 100.0 / qs.size());
        return new double[]{right, qs.size(), pct};
    }

    static String quizMessage(double pct) {
        if (pct >= 90) return "ممتاز جدًا! 🌟";
        if (pct >= 75) return "ممتاز! أحسنت 👏";
        if (pct >= 50) return "جيد — راجع الأخطاء وحاول مرة أخرى 💪";
        return "لا بأس — راجع الدرس وحاول من جديد 🌱";
    }

    static String quizCardBody(QuizQ q) {
        StringBuilder sb = new StringBuilder(q.q);
        String[] marks = {"أ", "ب", "ج", "د", "هـ", "و"};
        for (int i = 0; i < q.choices.length; i++)
            sb.append('\n').append(marks[Math.min(i, marks.length - 1)]).append(") ").append(q.choices[i]);
        sb.append("\n(اضغط البطاقة لقلبها ورؤية الإجابة)");
        return sb.toString();
    }

    static String quizAnswerBody(QuizQ q) {
        String[] marks = {"أ", "ب", "ج", "د", "هـ", "و"};
        return "الإجابة الصحيحة: " + marks[Math.min(q.correct, marks.length - 1)]
                + ") " + q.choices[q.correct];
    }

    // ---------- 9) خطة حصة → عرض بصري خمس صفحات ----------
    /** يرجع 5 صفحات [عنوان, نص] بالترتيب، دون حذف أي صفحة موجودة (الإضافة مسؤولية المستدعي). */
    static ArrayList<String[]> planPages(String title, String objectives, String intro,
                                         String axes, String activity, String assessment) {
        ArrayList<String[]> pages = new ArrayList<String[]>();
        String t = clean(title, 120);
        if (t.length() == 0) t = "خطة الحصة";
        pages.add(new String[]{t, "أهداف التعلم:\n" + orDash(objectives)});
        pages.add(new String[]{"التمهيد", orDash(intro)});
        pages.add(new String[]{"محاور الدرس", orDash(axes)});
        pages.add(new String[]{"النشاط", orDash(activity)});
        pages.add(new String[]{"التقويم والختام", orDash(assessment)});
        return pages;
    }

    private static String orDash(String s) {
        s = clean(s, 3000);
        return s.length() == 0 ? "—" : s;
    }

    // ---------- 10) صفحات وخلفية وروابط ----------
    /** فهرس الصفحة بعد نقلها خطوة: يرجع الفهرس الجديد أو -1 لو النقل مستحيل. */
    static int movedPageIndex(int index, int dir, int count) {
        int target = index + (dir < 0 ? -1 : 1);
        if (index < 0 || index >= count || target < 0 || target >= count) return -1;
        return target;
    }

    /** تحليل لون حر: #RRGGBB أو RRGGBB أو #AARRGGBB. يرجع 0 لو غير صالح. */
    static int parseColor(String s) {
        if (s == null) return 0;
        s = s.trim();
        if (s.startsWith("#")) s = s.substring(1);
        if (s.length() == 6) s = "FF" + s;
        if (s.length() != 8) return 0;
        try {
            long v = Long.parseLong(s, 16);
            return (int) v;
        } catch (Exception e) { return 0; }
    }

    static String colorHex(int argb) {
        return String.format(Locale.US, "#%06X", argb & 0xFFFFFF);
    }

    /** روابط محاكاة وتعليم جاهزة: [الاسم, الرابط, النوع 0 موقع/1 يوتيوب] */
    static final String[][] LINK_PRESETS = {
            {"محاكاة PhET للعلوم", "https://phet.colorado.edu/ar/", "0"},
            {"جيوجبرا للرياضيات", "https://www.geogebra.org", "0"},
            {"بنك المعرفة المصري", "https://www.ekb.eg", "0"},
            {"ويكيبيديا العربية", "https://ar.wikipedia.org", "0"},
            {"خرائط جوجل", "https://maps.google.com", "0"},
            {"مترجم جوجل", "https://translate.google.com", "0"},
            {"يوتيوب", "https://www.youtube.com", "1"},
            {"ناسا للفضاء", "https://www.nasa.gov", "0"},
    };

    /** تطبيع رابط يكتبه المعلم: إضافة https:// عند غياب البروتوكول، ورفض غير http/https. */
    static String normalizeUrl(String s) {
        if (s == null) return null;
        s = s.trim();
        if (s.length() == 0 || s.length() > 2048) return null;
        String low = s.toLowerCase(Locale.US);
        if (!low.startsWith("http://") && !low.startsWith("https://")) {
            if (s.indexOf('.') < 0 || s.indexOf(' ') >= 0) return null;
            s = "https://" + s;
            low = s.toLowerCase(Locale.US);
        }
        // مضيف حقيقي فيه نقطة أو localhost
        String rest = s.substring(s.indexOf("://") + 3);
        String host = rest.split("[/?#]")[0];
        if (host.length() == 0 || (host.indexOf('.') < 0 && !host.startsWith("localhost"))) return null;
        if (s.indexOf(' ') >= 0) return null;
        return s;
    }

    static int linkKind(String url) {
        if (url == null) return 0;
        String low = url.toLowerCase(Locale.US);
        return (low.contains("youtube.com") || low.contains("youtu.be")) ? 1 : 0;
    }

    /** روابط محفوظة: سطر لكل رابط «الاسم | الرابط» — تحليل وتسلسل لحفظها في التفضيلات. */
    static ArrayList<String[]> parseSavedLinks(String stored) {
        ArrayList<String[]> out = new ArrayList<String[]>();
        if (stored == null) return out;
        String[] rows = stored.split("\n");
        for (int i = 0; i < rows.length && out.size() < 50; i++) {
            String row = rows[i].trim();
            int cut = row.indexOf('|');
            if (cut <= 0) continue;
            String name = clean(row.substring(0, cut), 80);
            String url = normalizeUrl(row.substring(cut + 1));
            if (name.length() > 0 && url != null) out.add(new String[]{name, url});
        }
        return out;
    }

    static String serializeSavedLinks(ArrayList<String[]> links) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < links.size(); i++) {
            if (i > 0) sb.append('\n');
            sb.append(links.get(i)[0].replace('|', ' ').replace('\n', ' '))
              .append(" | ").append(links.get(i)[1]);
        }
        return sb.toString();
    }
}
