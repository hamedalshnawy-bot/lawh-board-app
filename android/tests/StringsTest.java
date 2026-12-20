package com.lawh.board;

/** اختبارات الترجمة: العربية أصل، والإنجليزية تغطي نصوص الواجهة الأساسية. */
public class StringsTest {
    static int passed = 0;
    static void ok(boolean cond, String name) {
        if (!cond) throw new AssertionError("FAIL: " + name);
        passed++;
    }
    public static void main(String[] args) {
        Strings.english = false;
        ok(Strings.tr("حفظ").equals("حفظ"), "arabic passthrough");
        Strings.english = true;
        String[] keys = {"حفظ", "رجوع", "إلغاء", "دروسي", "تصدير", "الصفحات", "خطة الدرس",
                "قلم", "ماركر", "ممحاة", "أشكال", "كتابة", "تحريك", "مشاركة الدرس",
                "مشاركة الفيديو", "قبل ما تبدأ التسجيل", "فاهم، ابدأ", "درس جديد",
                "فيه تعديلات غير محفوظة", "احفظ وكمّل", "عجلة الطالب", "آلة حاسبة", "كأس", "ميدالية", "رائع", "بالونة"};
        for (int i = 0; i < keys.length; i++) {
            String en = Strings.tr(keys[i]);
            ok(en != null && !en.equals(keys[i]), "translated: " + keys[i]);
        }
        ok(Strings.trPrefix("اتحفظ: درس النحو").startsWith("Saved:"), "prefix translation");
        ok(Strings.tr("اسم درس من المعلم").equals("اسم درس من المعلم"), "user content untouched");
        Strings.english = false;
        System.out.println("StringsTest: " + passed + " passed");
    }
}
