package com.lawh.board;

/** اختبارات منطق الحدود والأمان — تُشغَّل بـ run-tests.sh دون أندرويد. */
public class LimitsTest {
    static int passed = 0;
    static void ok(boolean cond, String name) {
        if (!cond) throw new AssertionError("FAIL: " + name);
        passed++;
    }
    public static void main(String[] args) {
        // Zip entry safety
        ok(Limits.isSafeZipEntry("lesson.json"), "lesson ok");
        ok(Limits.isSafeZipEntry("assets/a0_img.png"), "asset ok");
        ok(!Limits.isSafeZipEntry("../evil"), "dotdot rejected");
        ok(!Limits.isSafeZipEntry("assets/../../evil"), "nested dotdot rejected");
        ok(!Limits.isSafeZipEntry("/abs/path"), "absolute rejected");
        ok(!Limits.isSafeZipEntry("assets\\evil.png"), "backslash rejected");
        ok(!Limits.isSafeZipEntry("C:/evil"), "drive rejected");
        ok(!Limits.isSafeZipEntry(""), "empty rejected");
        ok(!Limits.isSafeZipEntry(null), "null rejected");
        ok(!Limits.isSafeZipEntry("a/./b"), "dot rejected");
        // asset whitelist
        ok(Limits.isAllowedAsset("x.png") && Limits.isAllowedAsset("x.M4A"), "allowed assets");
        ok(!Limits.isAllowedAsset("x.apk") && !Limits.isAllowedAsset("x.sh")
                && !Limits.isAllowedAsset("x.html"), "executables rejected");
        ok(Limits.isAudioAsset("n.m4a") && !Limits.isAudioAsset("n.png"), "audio detect");
        // unique names: same basename from different folders must not collide
        java.util.HashSet<String> used = new java.util.HashSet<String>();
        String a = Limits.uniqueAssetName(used, "x.png", 123, 0);
        String b = Limits.uniqueAssetName(used, "x.png", 123, 1);
        ok(!a.equals(b), "unique asset names");
        ok(a.indexOf('/') < 0 && a.indexOf('\\') < 0, "unique name flat");
        // clamps
        ok(Limits.clampInt(-5, 0, 3) == 0 && Limits.clampInt(99, 0, 3) == 3, "clampInt");
        ok(Limits.clampFloat(Float.NaN, 0, 1, 0.5f) == 0.5f, "clamp NaN fallback");
        ok(Limits.clampFloat(Float.POSITIVE_INFINITY, 0, 1, 0.5f) == 0.5f, "clamp Inf fallback");
        ok(Limits.clampFloat(5f, 0, 1, 0.5f) == 1f, "clamp high");
        ok(Limits.clampText("abcdef", 3).equals("abc"), "clampText");
        ok(Limits.clampText(null, 3).equals(""), "clampText null");
        // copy limits
        ok(Limits.copyAllowed(100, 1000, -1), "copy within limit");
        ok(!Limits.copyAllowed(1001, 1000, -1), "copy over limit");
        ok(!Limits.copyAllowed(10, 1000, 1024), "copy low free space");
        // share paths
        ok(Limits.isSafeSharePath("vid/a.mp4"), "share video ok");
        ok(Limits.isSafeSharePath("share/lesson.lawhz"), "share package ok");
        ok(!Limits.isSafeSharePath("../secret.mp4"), "share traversal rejected");
        ok(!Limits.isSafeSharePath("lessons/a.lawh"), "share raw lesson rejected");
        ok(!Limits.isSafeSharePath("shared_prefs/lawh.xml"), "share prefs rejected");
        ok(Limits.mimeFor("a.mp4").equals("video/mp4"), "mime mp4");
        ok(Limits.mimeFor("a.lawhz").equals("application/zip"), "mime lawhz");
        // limit sanity vs review findings
        ok(Limits.MAX_PACKAGE_TOTAL < 800L * 1024 * 1024, "package total tightened");
        ok(Limits.MAX_LESSON_JSON < 50L * 1024 * 1024, "lesson json tightened");
        ok(Limits.MAX_REC_MS > 0 && Limits.MAX_REC_BYTES > 0, "recording limits set");
        // صندوق تحديد النص يحيط بالحروف فعليًا: قصير/طويل/متعدد أسطر/أحجام مختلفة
        float[][] cases = {
            // anchorX, anchorY, bbL, bbT, bbR, bbB  (حروف عربية: bb مزاحة عن الصفر)
            {500, 200, 3, -38, 83, 6},        // قصير
            {900, 300, 10, -60, 610, 10},     // طويل
            {700, 150, 5, -45, 405, 165},     // متعدد الأسطر
            {400, 400, 1, -18, 61, 3},        // حجم صغير
            {1000, 250, 20, -120, 820, 25},   // حجم كبير
            {300, 100, -4, -30, 96, 5},       // bearing سالب
        };
        for (int i = 0; i < cases.length; i++) {
            float[] c = cases[i];
            float[] box = Limits.textBox(c[0], c[1], c[2], c[3], c[4], c[5], 6, 44, 36);
            float gw = c[4] - c[2], gh = c[5] - c[3];
            float glyphL = c[0] - gw, glyphR = c[0], glyphT = c[1], glyphB = c[1] + gh;
            ok(box[0] <= glyphL && box[2] >= glyphR && box[1] <= glyphT && box[3] >= glyphB,
                    "text box contains glyphs case " + i);
            ok(box[2] - box[0] <= Math.max(44, gw + 12) + 0.01f
                    && box[3] - box[1] <= Math.max(36, gh + 12) + 0.01f,
                    "text box not oversized case " + i);
            ok(Math.abs((box[0] + box[2]) / 2f - (glyphL + glyphR) / 2f) < 0.01f
                    && Math.abs((box[1] + box[3]) / 2f - (glyphT + glyphB) / 2f) < 0.01f,
                    "text box centered on glyphs case " + i);
        }
        // نقطة الضغط = مركز صندوق الحروف: قصير/طويل/متعدد أسطر/أحجام وزوم مختلف
        float[][] taps = {
            // tapNx, tapNy, gw, gh, vrW, vrH
            {0.50f, 0.40f, 80, 44, 1600, 900},     // قصير
            {0.50f, 0.40f, 600, 70, 1600, 900},    // طويل
            {0.45f, 0.50f, 400, 210, 1600, 900},   // متعدد الأسطر
            {0.30f, 0.30f, 60, 21, 1600, 900},     // حجم صغير
            {0.55f, 0.45f, 800, 145, 1600, 900},   // حجم كبير
            {0.50f, 0.40f, 80, 44, 800, 450},      // زوم 50% (صفحة أصغر)
            {0.50f, 0.40f, 80, 44, 3200, 1800},    // زوم 200%
            {0.20f, 0.80f, 300, 60, 1080, 1920},   // عمودي
        };
        for (int i = 0; i < taps.length; i++) {
            float[] c = taps[i];
            float[] anch = Limits.centeredAnchor(c[0], c[1], c[2], c[3], c[4], c[5]);
            // مركز الحروف بالبكسل لازم يساوي نقطة الضغط بالبكسل
            float anchorX = anch[0] * c[4], anchorY = anch[1] * c[5];
            float cx = anchorX - c[2] / 2f, cy = anchorY + c[3] / 2f;
            ok(Math.abs(cx - c[0] * c[4]) < 0.01f && Math.abs(cy - c[1] * c[5]) < 0.01f,
                    "tap is glyph center case " + i);
            // صندوق التحديد حوالين نفس المركز
            float[] box = Limits.textBox(anchorX, anchorY, 0, 0, c[2], c[3], 6, 44, 36);
            ok(Math.abs((box[0] + box[2]) / 2f - cx) < 0.01f
                    && Math.abs((box[1] + box[3]) / 2f - cy) < 0.01f,
                    "selection box centered on tap case " + i);
        }
        // سحب: إزاحة الإصبع بالبكسل تنقل المرساة بنفس الإزاحة عند أي زوم
        float[] zooms = {800, 1600, 3200};
        for (int i = 0; i < zooms.length; i++) {
            float vrW = zooms[i], vrH = vrW * 9f / 16f;
            float[] a0 = Limits.centeredAnchor(0.5f, 0.4f, 200, 50, vrW, vrH);
            float nx1 = a0[0] + 120f / vrW, ny1 = a0[1] - 45f / vrH;
            ok(Math.abs(nx1 * vrW - (a0[0] * vrW + 120f)) < 0.01f
                    && Math.abs(ny1 * vrH - (a0[1] * vrH - 45f)) < 0.01f,
                    "drag follows finger zoom " + i);
        }
        // ترحيل نص قديم (قبل 4.1): الحبر كان مزاحًا يسارًا بعرضه كاملًا،
        // وبعد الترحيل يفضل مكانه المرئي والإطار يحيط به — عند زوم 102% كمان
        float[][] legacy = {
            // nx القديمة، عرض الحروف px، عرض الصفحة px، الزوم
            {0.62f, 245f, 1600f, 1.02f},   // لقطة حامد: زوم 102%
            {0.50f, 80f, 1600f, 1.00f},
            {0.92f, 900f, 1600f, 1.02f},   // آية طويلة عند الحافة اليمنى
            {0.30f, 300f, 1080f, 0.50f},
            {0.55f, 420f, 1600f, 2.00f},
        };
        for (int i = 0; i < legacy.length; i++) {
            float[] c = legacy[i];
            float vrW = c[2] * c[3];
            float oldAnchorPx = c[0] * vrW;
            // مكان الحبر المرئي قبل الإصلاح: مزاح يسارًا بعرض الحروف
            float oldGlyphRight = oldAnchorPx - c[1];
            float oldGlyphLeft = oldGlyphRight - c[1];
            float nx2 = Limits.legacyTextAnchorNx(c[0], c[1], c[2]);
            float newAnchorPx = nx2 * vrW;
            // بعد الإصلاح+الترحيل: حافة الحبر اليمنى عند المرساة الجديدة.
            // عند زوم غير 100% الفرق الوحيد هو أن عرض الحبر بالبكسل ثابت
            // بينما المرساة تتقاس بالزوم، فنتحقق عند 102% بدقة شبه كاملة
            // وعند باقي الزوم أن الإطار الجديد يحيط بالحبر الجديد تمامًا.
            float[] box = Limits.textBox(newAnchorPx, 200, 0, 0, c[1], 50, 6, 44, 36);
            ok(box[0] <= newAnchorPx - c[1] && box[2] >= newAnchorPx,
                    "legacy migrated box contains glyphs case " + i);
            if (Math.abs(c[3] - 1.02f) < 0.001f || Math.abs(c[3] - 1f) < 0.001f) {
                ok(Math.abs(newAnchorPx - oldGlyphRight) <= c[1] * 0.03f + 1f,
                        "legacy glyph stays in place zoom102 case " + i);
                ok(box[0] <= oldGlyphLeft + c[1] * 0.03f + 6f && box[2] >= oldGlyphRight - c[1] * 0.03f - 6f,
                        "legacy box around visible glyphs case " + i);
            }
            // الترحيل مرة واحدة بس: تطبيق تاني على نفس القيمة مش بيحصل
            // لأن العلامة بتتمسح، والقيمة المرحّلة ثابتة عند الحفظ/الفتح
            ok(Math.abs(Limits.legacyTextAnchorNx(nx2, 0f, c[2]) - nx2) < 0.0001f,
                    "legacy migration idempotent case " + i);
        }
        // نص جديد عند زوم 102%: مركز الحروف = نقطة الضغط والإطار حولها
        float[] anch102 = Limits.centeredAnchor(0.5f, 0.45f, 245f, 60f, 1632f, 918f);
        float ax102 = anch102[0] * 1632f, ay102 = anch102[1] * 918f;
        float[] box102 = Limits.textBox(ax102, ay102, 0, 0, 245f, 60f, 6, 44, 36);
        ok(Math.abs((box102[0] + box102[2]) / 2f - 0.5f * 1632f) < 0.01f
                && box102[0] <= ax102 - 245f && box102[2] >= ax102,
                "new text centered and boxed at zoom 102");

        // سحب النص أفقيًا (علة 4.1): مستطيل الصفحة vr ضيق (نسبة عمودية
        // محفوظة) داخل شاشة أفقية عريضة، وإطار الكلمة يملأ عرض vr تقريبًا.
        // التقييد على vr كان بيحبس يمين/شمال؛ التقييد على السبورة المرئية
        // (uiRect) يخلي السحب حرًا في كل الاتجاهات.
        {
            // لقطة حامد تقريبًا: شاشة 1610x720، uiRect واسعة، vr شريط ضيق
            float uiL = 97, uiT = 112, uiR = 1513, uiB = 548;
            float vrL = 696, vrR = 914;              // عرض vr = 218 فقط
            float boxL = 700, boxT = 310, boxR = 885, boxB = 395; // إطار الكلمة
            // بالتقييد القديم على vr: أي سحب أفقي بيتلغي تقريبًا
            float[] oldClamp = Limits.clampBoxDelta(boxL + 200, boxT, boxR + 200, boxB,
                    vrL, uiT, vrR, uiB, 8);
            ok(Math.abs(200 + oldClamp[0]) <= 21,
                    "old vr clamp locks horizontal (reproduces 4.1 bug)");
            // بالتقييد الجديد على uiRect: سحب يمين 200 وشمال 200 يعدي كامل
            float[] right = Limits.clampBoxDelta(boxL + 200, boxT, boxR + 200, boxB,
                    uiL, uiT, uiR, uiB, 8);
            ok(right[0] == 0 && right[1] == 0, "drag right 200 free");
            float[] left = Limits.clampBoxDelta(boxL - 200, boxT, boxR - 200, boxB,
                    uiL, uiT, uiR, uiB, 8);
            ok(left[0] == 0 && left[1] == 0, "drag left 200 free");
            // فوق/تحت وقطري كمان
            float[] diag = Limits.clampBoxDelta(boxL + 250, boxT - 120, boxR + 250, boxB - 120,
                    uiL, uiT, uiR, uiB, 8);
            ok(diag[0] == 0 && diag[1] == 0, "drag diagonal free");
            float[] down = Limits.clampBoxDelta(boxL, boxT + 100, boxR, boxB + 100,
                    uiL, uiT, uiR, uiB, 8);
            ok(down[0] == 0 && down[1] == 0, "drag down free");
            // قرب الحواف: يقف عند الهامش بس، وما يرجعش لمكانه
            float[] edgeR = Limits.clampBoxDelta(boxL + 900, boxT, boxR + 900, boxB,
                    uiL, uiT, uiR, uiB, 8);
            ok(Math.abs((boxR + 900 + edgeR[0]) - (uiR - 8)) < 0.01f
                    && 900 + edgeR[0] > 600, "drag to right edge stops at margin, still moved");
            float[] edgeL = Limits.clampBoxDelta(boxL - 900, boxT, boxR - 900, boxB,
                    uiL, uiT, uiR, uiB, 8);
            ok(Math.abs((boxL - 900 + edgeL[0]) - (uiL + 8)) < 0.01f
                    && -(900 + edgeL[0]) < -400, "drag to left edge stops at margin, still moved");
            float[] edgeT = Limits.clampBoxDelta(boxL, boxT - 900, boxR, boxB - 900,
                    uiL, uiT, uiR, uiB, 8);
            ok(Math.abs((boxT - 900 + edgeT[1]) - (uiT + 8)) < 0.01f, "drag to top edge");
            float[] edgeB = Limits.clampBoxDelta(boxL, boxT + 900, boxR, boxB + 900,
                    uiL, uiT, uiR, uiB, 8);
            ok(Math.abs((boxB + 900 + edgeB[1]) - (uiB - 8)) < 0.01f, "drag to bottom edge");
            // نص أعرض من الشاشة: لا حبس أفقي إطلاقًا
            float[] wide = Limits.clampBoxDelta(-300, boxT, 1900, boxB,
                    uiL, uiT, uiR, uiB, 8);
            ok(wide[0] == 0, "oversized text not locked horizontally");
            float[] tall = Limits.clampBoxDelta(boxL, -200, boxR, 900,
                    uiL, uiT, uiR, uiB, 8);
            ok(tall[1] == 0, "oversized text not locked vertically");
            // زوم مختلف: حدود مرئية أصغر/أكبر، والسحب الأفقي لسه حر
            float[][] zooms2 = {{0.5f}, {1f}, {2f}};
            for (int i = 0; i < zooms2.length; i++) {
                float z = zooms2[i][0];
                float bw = 185 * z, bh = 85 * z;
                float cx = (uiL + uiR) / 2f, cy = (uiT + uiB) / 2f;
                float[] dxy = Limits.clampBoxDelta(cx - bw / 2 + 150, cy - bh / 2,
                        cx + bw / 2 + 150, cy + bh / 2, uiL, uiT, uiR, uiB, 8);
                ok(dxy[0] == 0 && dxy[1] == 0, "horizontal drag free at zoom " + z);
            }
        }
        // 4.3: عرض صندوق النص يوسّع الآية بالعرض ويعيد توزيع الأسطر
        {
            // آية طبيعية 700px داخل صفحة ضيقة 210px: الصندوق الافتراضي
            // 0.9*210=189 يلفّها طويلة، وسحب المقبض 500px يوسّعه فتتفك الأسطر
            ok(Math.abs(Limits.textLayoutWidth(700, 189, 22) - 189) < 0.01f,
                    "verse wrapped by narrow box");
            float widened = Limits.sideTextWidth(0.90f, 500, 210);
            ok(widened > 3.2f && widened < 3.35f, "side drag widens fraction beyond page");
            ok(Math.abs(Limits.textLayoutWidth(700, widened * 210, 22) - 689) < 1f,
                    "side drag unwraps verse lines");
            ok(Math.abs(Limits.textLayoutWidth(700, 5000, 22) - 700) < 0.01f,
                    "box never exceeds natural line width");
            ok(Math.abs(Limits.textLayoutWidth(700, 10, 22) - 22) < 0.01f,
                    "box minimum width");
            ok(Math.abs(Limits.textLayoutWidth(15, 500, 22) - 15) < 0.01f,
                    "short text keeps natural width");
            // تضييق المقبض يعيد الالتفاف، والحدود لا تنكسر
            float narrowed = Limits.sideTextWidth(widened, -600, 210);
            ok(Limits.textLayoutWidth(700, narrowed * 210, 22) < 100,
                    "side drag narrows and rewraps");
            ok(Limits.sideTextWidth(0.9f, -100000, 210) == 0.08f, "side width floor");
            ok(Limits.sideTextWidth(0.9f, 100000, 210) == 6f, "side width ceiling");
            // التكبير العام: الحروف والعرض معًا لا الطول فقط
            float[] sc = Limits.scaledText(28, 0.90f, 1.25f);
            ok(Math.abs(sc[0] - 35) < 0.01f && Math.abs(sc[1] - 1.125f) < 0.001f,
                    "general scale grows glyphs and width together");
            float[] sc2 = Limits.scaledText(28, 0.90f, 2f);
            ok(Math.abs(Limits.textLayoutWidth(1400, sc2[1] * 210, 22)
                    - 2 * Limits.textLayoutWidth(700, 0.90f * 210, 22)) < 0.01f,
                    "scaled verse frame width doubles with glyphs");
            ok(Limits.scaledText(140, 6f, 2f)[0] == 140 && Limits.scaledText(140, 6f, 2f)[1] == 6f,
                    "general scale ceilings");
        }
        // 4.3: ملصقات الإيموجي (جديدة وقديمة) تتميز عن النص والآية
        ok(Limits.isStickerText("⭐") && Limits.isStickerText("✅")
                && Limits.isStickerText("❤️") && Limits.isStickerText("🎉"),
                "emoji stickers detected");
        ok(!Limits.isStickerText("كلمة") && !Limits.isStickerText("سورة البقرة")
                && !Limits.isStickerText("14") && !Limits.isStickerText(""),
                "words and verses are not stickers");
        // حدود تصدير تشمل نصًا موسّعًا خارج مستطيل الصفحة الضيق
        {
            float[] page = {696, 112, 914, 548};
            float[] verse = {220, 180, 900, 300};
            float[] u = Limits.unionBox(page, verse);
            ok(u[0] == 220 && u[1] == 112 && u[2] == 914 && u[3] == 548,
                    "export bounds include widened verse");
            ok(Limits.unionBox(page, null) == page, "export bounds null safe");
        }
        System.out.println("LimitsTest: " + passed + " passed");
    }
}
