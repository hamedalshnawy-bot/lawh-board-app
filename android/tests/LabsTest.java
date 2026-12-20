package com.lawh.board;

import java.util.ArrayList;

/** اختبارات منطق مختبرات 4.5 النقي — تُشغَّل بـ run-tests.sh دون أندرويد. */
public class LabsTest {
    static int passed = 0;
    static void ok(boolean cond, String name) {
        if (!cond) throw new AssertionError("FAIL: " + name);
        passed++;
    }
    static boolean near(double a, double b) { return Math.abs(a - b) < 1e-6; }

    public static void main(String[] args) {
        // أرقام: نقطة عشرية وأرقام عربية مشرقية
        ok(Labs.fmt(3.0).equals("3") && Labs.fmt(2.5).equals("2.5"), "fmt trims zeros, dot decimal");
        ok(near(Labs.parseNum("١٢٫٥", 0), 12.5), "parse Arabic-Indic digits");
        ok(near(Labs.parseNum("abc", 7), 7) && near(Labs.parseNum("", 7), 7), "parse fallback");

        // 1) عربية: مقاطع ومد
        ArrayList<String> syl = Labs.syllables("كِتَابٌ");
        ok(syl.size() == 3 && syl.get(0).equals("كِ") && syl.get(1).equals("تَا") && syl.get(2).equals("بٌ"),
                "syllables kitab: " + syl);
        ArrayList<String> syl2 = Labs.syllables("مَدْرَسَةٌ");
        ok(syl2.size() == 4, "syllables madrasa count: " + syl2);
        ok(Labs.maddType("كِتَابٌ").contains("الألف"), "madd alif detected");
        ok(Labs.maddType("نُورٌ").contains("الواو"), "madd waw detected");
        ok(Labs.maddType("قَمَرٌ").length() == 0, "no madd in qamar");
        ok(Labs.arabicCard("", 0)[1].contains("كِتَابٌ"), "arabic preset card");
        ok(Labs.arabicCard("بَابٌ", 0)[1].contains("بَابٌ"), "arabic teacher word card");
        ok(Labs.arabicLettersCard()[1].contains("بَا"), "letters card has madd forms");

        // 2) أوراق عمل
        ok(Labs.worksheet(0, "", "")[1].contains("انسخ"), "worksheet copy default");
        ok(Labs.worksheet(1, "", "كلمات الإملاء")[1].contains("للمعلم"), "worksheet dictation teacher note");
        ok(Labs.worksheet(2, "", "")[1].contains("دائرة"), "worksheet discrimination default");
        ok(Labs.worksheet(3, "", "")[1].contains("الفكرة الرئيسية"), "worksheet comprehension default");
        ok(Labs.worksheet(0, "عنواني", "نصي")[0].equals("عنواني"), "worksheet custom title");

        // 3) علوم
        double[] ohm = Labs.ohm(12, 4);
        ok(ohm != null && near(ohm[0], 3) && near(ohm[1], 36), "ohm I and P");
        ok(Labs.ohm(12, 0) == null, "ohm zero resistance rejected");
        double[] bu = Labs.buoyancy(600, 1000, 2);
        ok(bu != null && bu[0] == 1 && near(bu[1], 60), "wood floats 60% submerged");
        ok(near(bu[2], bu[3]), "floating thrust equals weight");
        double[] sink = Labs.buoyancy(7800, 1000, 1);
        ok(sink != null && sink[0] == 0 && near(sink[1], 100), "iron sinks");
        ok(Labs.buoyancy(0, 1000, 1) == null, "buoyancy invalid rejected");
        ok(Labs.waterState(-5) == 0 && Labs.waterState(25) == 1 && Labs.waterState(120) == 2,
                "water states by temperature");
        ok(Labs.particlesCard(120)[1].contains("غازية"), "particles gas card");

        // 4) بطاقات أسئلة
        ArrayList<String[]> fc = Labs.parseFlashcards("س1 | ج1\nس2 = ج2\nسطر بلا فاصل\n\nس3\tج3");
        ok(fc.size() == 3 && fc.get(0)[1].equals("ج1"), "flashcards parse separators");
        ok(Labs.parseFlashcards("").isEmpty(), "flashcards empty");

        // 5) قوالب
        ok(Labs.TEMPLATES.length >= 10, "templates count");
        boolean hasKwl = false;
        for (int i = 0; i < Labs.TEMPLATES.length; i++)
            if (Labs.TEMPLATES[i][0].contains("أعرف")) hasKwl = true;
        ok(hasKwl, "KWL template exists");

        // 6) هندسة ودوال
        double[] q = Labs.quadratic(1, -2, -3);
        ok(near(q[0], 16) && near(q[1], -1) && near(q[2], 3) && near(q[3], 1) && near(q[4], -4),
                "quadratic roots and vertex");
        ok(Double.isNaN(Labs.quadratic(1, 0, 1)[1]), "quadratic no real roots");
        ok(near(Labs.quadratic(0, 2, -6)[1], 3), "linear root");
        ok(Labs.functionCard(0, 2, -6)[0].contains("خطية"), "linear card title");
        ok(Labs.shapeCard(0, 3, 4)[1].contains("5"), "right triangle hypotenuse 3-4-5");
        ok(Labs.shapeCard(1, 8, 5)[1].contains("40"), "rectangle area");
        ok(Labs.shapeCard(2, 7, 0)[1].contains("43.9823"), "circle circumference");
        ok(Labs.shapeCard(0, 0, 4)[1].contains("أكبر من صفر"), "shape invalid dims");

        // 7) رياضيات بصرية
        ok(Labs.placeValueCard(3456)[1].contains("3000 + 400 + 50 + 6"), "place value expanded");
        ok(Labs.placeValueCard(3456)[1].contains("آلاف"), "place value names");
        ok(Labs.fractionCard(6, 8)[1].contains("3/4"), "fraction simplified");
        ok(Labs.fractionCard(3, 4)[1].contains("75%"), "fraction percent");
        ok(Labs.fractionCard(1, 0)[1].contains("صفر"), "fraction zero denominator");
        ok(Labs.multiplicationCard(23, 14)[1].contains("322"), "multiplication grid total");
        ok(Labs.multiplicationCard(23, 14)[1].contains("200"), "multiplication partial products");

        // 8) اختبار تفاعلي
        for (int level = 1; level <= 3; level++) {
            ArrayList<Labs.QuizQ> qs = Labs.autoMathQuiz(level, 5, 12345L);
            ok(qs.size() == 5, "auto quiz count level " + level);
            boolean valid = true;
            for (int i = 0; i < qs.size(); i++) {
                Labs.QuizQ qq = qs.get(i);
                if (qq.choices.length != 4 || qq.correct < 0 || qq.correct > 3) valid = false;
                java.util.HashSet<String> seen = new java.util.HashSet<String>();
                for (int k = 0; k < qq.choices.length; k++)
                    if (!seen.add(qq.choices[k])) valid = false;
            }
            ok(valid, "auto quiz choices unique level " + level);
        }
        ArrayList<Labs.QuizQ> same1 = Labs.autoMathQuiz(2, 4, 99L);
        ArrayList<Labs.QuizQ> same2 = Labs.autoMathQuiz(2, 4, 99L);
        ok(same1.get(0).q.equals(same2.get(0).q), "auto quiz deterministic by seed");
        ArrayList<Labs.QuizQ> mcq = Labs.parseMcq("عاصمة مصر؟ | الإسكندرية | *القاهرة\nسطر فاسد\nكم 2+2؟ | *4 | 5");
        ok(mcq.size() == 2 && mcq.get(0).correct == 1 && mcq.get(1).correct == 0, "mcq parse star");
        double[] grade = Labs.gradeQuiz(mcq, new int[]{1, 1});
        ok(grade[0] == 1 && grade[1] == 2 && near(grade[2], 50), "grade quiz half");
        ok(Labs.quizCardBody(mcq.get(0)).contains("أ)"), "quiz card body marks");
        ok(Labs.quizAnswerBody(mcq.get(0)).contains("القاهرة"), "quiz answer body");

        // 9) خطة حصة
        ArrayList<String[]> plan = Labs.planPages("الكسور", "هدف", "تمهيد", "محاور", "نشاط", "تقويم");
        ok(plan.size() == 5 && plan.get(0)[0].equals("الكسور") && plan.get(4)[0].contains("التقويم"),
                "plan five pages order");
        ok(Labs.planPages("", "", "", "", "", "").get(1)[1].equals("—"), "plan empty fields dash");

        // 10) صفحات وخلفية وروابط
        ok(Labs.movedPageIndex(1, -1, 3) == 0 && Labs.movedPageIndex(1, 1, 3) == 2, "page move inside");
        ok(Labs.movedPageIndex(0, -1, 3) == -1 && Labs.movedPageIndex(2, 1, 3) == -1, "page move edges");
        ok(Labs.parseColor("#FFF3C4") == 0xFFFFF3C4, "parse hex color");
        ok(Labs.parseColor("14532D") == 0xFF14532D, "parse bare hex color");
        ok(Labs.parseColor("#XYZ") == 0 && Labs.parseColor("") == 0, "parse invalid color");
        ok(Labs.colorHex(0xFFFFF3C4).equals("#FFF3C4"), "color hex roundtrip");
        ok("https://phet.colorado.edu/ar/".equals(Labs.normalizeUrl("phet.colorado.edu/ar/")),
                "normalize adds https");
        ok(Labs.normalizeUrl("javascript:alert(1)") == null, "normalize rejects javascript scheme");
        ok(Labs.normalizeUrl("كلمة واحدة") == null, "normalize rejects non-url");
        ok(Labs.linkKind("https://www.youtube.com/watch?v=x") == 1, "youtube kind");
        ok(Labs.linkKind("https://ar.wikipedia.org") == 0, "site kind");
        ok(Labs.LINK_PRESETS.length >= 6, "link presets exist");
        ArrayList<String[]> links = new ArrayList<String[]>();
        links.add(new String[]{"محاكاة", "https://phet.colorado.edu/ar/"});
        ArrayList<String[]> back = Labs.parseSavedLinks(Labs.serializeSavedLinks(links));
        ok(back.size() == 1 && back.get(0)[0].equals("محاكاة"), "saved links roundtrip");

        System.out.println("LabsTest: " + passed + " passed");
    }
}
