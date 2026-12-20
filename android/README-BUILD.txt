بناء «لوح» 3.7
==============

المتطلبات: JDK 17 + Android SDK (platforms;android-36 وbuild-tools;36.0.0)

اختبارات منطقية (دون SDK):
  bash run-tests.sh

بناء APK:
  export LAWH_SDK=/path/to/android-sdk
  export LAWH_KEYSTORE=/path/to/release.keystore
  export LAWH_KS_PASS=... LAWH_KEY_PASS=...
  bash build.sh
  الناتج: out/lawh-android-3.7.apk

بناء AAB لمتجر Google Play (إضافة):
  export BUNDLETOOL_JAR=/path/to/bundletool.jar
  bash build.sh
  الناتج: out/lawh-android-3.7.aab

تنبيهات:
- مفتاح التوقيع لا يُولَّد تلقائيًا؛ LAWH_ALLOW_DEBUG_KEY=1 للتجربة وCI فقط.
- targetSdk 36 وedge-to-edge وpredictive back مهيأة في الكود، لكن اختبار جهاز
  حقيقي على Android 14/15/16 ما زال مطلوبًا قبل النشر (تسجيل/TalkBack/قلم).
- أوراق المتجر في store/، والتراخيص ومصدر القرآن في LICENSES.txt.
- البرنامج بلا صلاحية إنترنت قصدًا: قرآن وسبورة وتسجيل، دون حساب ودون تتبع.
