# DriveDeck

لانشر مجاني ومفتوح المصدر لشاشات BYD DiLink 3 (أندرويد 10). يجمع في مكان واحد: شاشة رئيسية بشبكة تطبيقات، ولوحة مكيف عائمة، وبطاقة الأغنية الحالية، وأوامر صوتية بالعربية، وفتح الخريطة.

Free, open source launcher for BYD DiLink 3 head units (Android 10). English summary at the bottom.

## الحالة

نسخة 0.4.0 تجريبية. تعمل الواجهة والأوامر الصوتية واللوحة العائمة وبطاقة الموسيقى في المحاكي. ما لم يُختبر على سيارة بعد:

- التحكم الحقيقي بالمكيف. ما زال تجريبياً (يغيّر الرقم على الشاشة فقط، ويكتب "(تجريبي)").
- نافذة الخريطة الصغيرة. تحتاج أن يسمح نظام الشاشة بالنوافذ الحرة.
- التعرف على الصوت على السيارة نفسها.

## المزايا

- شاشة رئيسية بشبكة تطبيقات، وشريط سفلي للتطبيقات المثبّتة (اضغط مطولاً لتثبيت تطبيق أو إزالته).
- شريط علوي ترتّب عناصره وتخفيها من الإعدادات.
- لوحة مكيف عائمة تظهر فوق أي تطبيق. تُسحب وتكبّر وتصغّر.
- بطاقة الموسيقى: عنوان الأغنية الحالية من أي مشغل، وأزرار التالي والسابق والإيقاف.
- أوامر صوتية بالعربية، مجانية بالكامل:
  - المكيف: "شغل المكيف"، "اطفي المكيف"، "ارفع المكيف"، "خلي المكيف على 22" (وبالأرقام العربية والكلمات).
  - "افتح الخريطة"، "الأغنية التالية"، "افتح واتساب" وأسماء التطبيقات الشائعة.
  - تفهم بعض كلمات اللهجة الشامية، وتجرّب عدة احتمالات يعيدها محرك التعرف.
  - اضغط مطولاً على زر المايك لتكتب الأمر بدل أن تقوله.
- التعرف على الصوت: عبر محرك الشاشة أو Google إن وُجد، وإلا بنموذج Vosk العربي دون إنترنت (يُنزَّل مرة واحدة من الإعدادات).
- شاشة "تشخيص الشاشة" في الإعدادات تجمع معلومات الجهاز وتطبيقات المكيف الأصلية لتساعد في ربط المكيف الحقيقي.
- شاشة المكيف الأصلية: من "تشخيص الشاشة" جرّب فتح شاشات المكيف الموجودة واضغط "اعتمدها شاشة للمكيف". بعدها يفتح زر المكيف وأمر "شغل المكيف" الصوتي تلك الشاشة بدل الأرقام التجريبية. (يمكنك إلغاء الاعتماد من الإعدادات.)
- فتح الخريطة تلقائياً: خيار في الإعدادات (مطفأ افتراضياً) يفتح نافذة الخريطة عند تشغيل الشاشة الرئيسية، مرة واحدة بعد كل إقلاع للتطبيق.
- عنوان الأغنية: يُقرأ من بيانات المشغل، وإن لم يرسلها المشغل يُقرأ من إشعار الوسائط. تشخيص الشاشة يعرض جلسات الوسائط الحالية.
- حجمها صغير (أقل من 25 ميغابايت). لا تجمع بيانات ولا تتصل بالإنترنت إلا لتنزيل نموذج الصوت عند طلبك.

## التثبيت على السيارة

1. نزّل `app-debug.apk` من آخر تشغيل في تبويب Actions (قسم Artifacts)، أو من Releases عندما تتوفر.
2. فعّل ADB اللاسلكي على الشاشة، ثم من حاسوبك (PowerShell):

```powershell
adb connect IP:PORT
adb install -r app-debug.apk
adb shell appops set com.drivedeck SYSTEM_ALERT_WINDOW allow
adb shell pm grant com.drivedeck android.permission.RECORD_AUDIO
adb shell cmd notification allow_listener com.drivedeck/com.drivedeck.media.MusicListener
adb shell dumpsys deviceidle whitelist +com.drivedeck
adb shell am start -n com.drivedeck/com.drivedeck.ui.MainActivity
```

3. لجعله الشاشة الرئيسية (قد لا تقبله كل الشاشات): `adb shell cmd package set-home-activity com.drivedeck/com.drivedeck.ui.MainActivity`

القيود التي يفرضها DiLink 3 على التثبيت الجانبي مضبوطة: `minSdk 29` و`targetSdk 33`. لا ترفعها. دليل التثبيت الجانبي في مشروع المجتمع `wheregoes/byd-dolphin-hacking` مفيد إن رفض مثبّت الشاشة الملف.

ملفات الاختبار تُوقَّع بمفتاح ثابت معروف علناً حتى يمكن تثبيت كل نسخة فوق التي قبلها. إن ثبّت نسخة قديمة موقّعة بمفتاح آخر ورفض أندرويد التحديث، احذف القديمة أولاً (تُمسح الإعدادات فقط).

## إذا لم تعمل الأوامر الصوتية

- يظهر في بطاقة الموسيقى سطر "سمعت: ..." بعد كل أمر. أرسله لنا في بلاغ على GitHub لنضبط المحلل على ما يُسمع فعلاً.
- إن لم يتوفر محرك صوت: الإعدادات ← الصوت دون إنترنت ← تنزيل النموذج (318 ميغابايت، ويحتاج 1.5 غيغابايت مساحة حرة).

## البناء من المصدر

لا يحتاج إلا JDK 17 وAndroid SDK. أو اترك GitHub Actions يبني (ملف `.github/workflows/build.yml`).

```
gradle :app:assembleDebug
gradle :app:testDebugUnitTest
```

اختبارات الواجهة تعمل على محاكي أندرويد 10 في GitHub Actions (`scripts/ui.py`)، والحالات موثقة في `replica/test-plan.md`.

## كيف تساهم

- جرّب على سيارتك وأرسل بلاغاً (الصق تقرير "تشخيص الشاشة" معه، ونوع السيارة وإصدار DiLink).
- ربط المكيف الحقيقي: `climate/VehicleClimateController.kt`. نقبل فقط الطرق المشروعة: أذونات تمنحها السيارة للتطبيقات العادية، أو فتح شاشة المكيف الأصلية. لا نقبل تجاوز فحص الأذونات ولا كوداً منسوخاً من تطبيقات تجارية أو من تطبيقات BYD.
- أضف أنماطاً صوتية ولهجات في `voice/CommandParser.kt` مع اختبار في `CommandParserTest.kt`.

## تنبيه أمان

- جرّب أوامر المكيف والشاشة وأنت واقف. لا تستعمل التطبيق أثناء القيادة.
- المشروع مستقل ولا علاقة له بشركة BYD، ويُقدَّم كما هو بلا أي ضمان. التثبيت الجانبي على مسؤوليتك.

## الرخصة

Apache License 2.0. انظر `LICENSE`. يستعمل المشروع مكتبة Vosk (Apache 2.0) ونموذجها العربي (Apache 2.0).

---

## English summary

DriveDeck is a free launcher for BYD DiLink 3 (Android 10): app grid, floating AC panel, now playing card, Arabic voice commands (online, with offline Vosk fallback), and a map shortcut. AC control is still a simulator until a lawful way to reach the car's climate is found (the in-app diagnostics screen helps with that). Install with `adb install -r app-debug.apk` and the permission commands above. Contributions are welcome: do not submit code copied from commercial apps or BYD system apps, and do not bypass permission checks. Apache 2.0.
