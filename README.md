# جوايا (Gawaya)

ذاكرة شخصية أوفلاين بالكامل لأندرويد: ملاحظات، روابط، صور وملفات، مع بحث عربي ذكي، مجموعات، أمانات مقفولة بالبصمة، تذكيرات، واستيراد/تصدير مشفّر.

الكود مفتوح للاطلاع. ملف التثبيت (APK) بينزل من صفحة Releases.

## حالة المشروع

- Kotlin + Jetpack Compose. مفيش أي بيانات بتطلع من جهازك. صلاحية الإنترنت مستخدمة **مرة واحدة بس** لتنزيل ملفات موديل الذكاء الاصطناعي (٧٧٤ ميجا تقريبًا)، وبعد كده التطبيق شغال أوفلاين بالكامل. مفيش تحليلات ولا تتبع ولا أي طلب شبكة تاني.
- - OCR عربي أوفلاين (Tesseract)، بحث فوري، تصدير AES-256-GCM.
  - - البناء الحالي جاي من Google AI Studio، والريبو ده للنسخ والبناء الآمن (CI).

`gawaya-upload.jks.enc.b64` is an encrypted backup of the Android signing keystore. Its passphrase lives in the vault only and is never stored in this repository.
