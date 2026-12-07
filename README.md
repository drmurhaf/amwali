# مصروفاتي — تطبيق أندرويد

تطبيق مصروفاتي الحالي (`app/src/main/assets/index.html`) داخل غلاف أندرويد. يقرأ رسائل البنك الواردة بعد تفعيلها من **الإعدادات ← رسائل البنك**. الرسائل غير البنكية لا تُحفظ.

## الرفع إلى GitHub
أنشئي مستودعاً خاصاً وارفعي محتويات هذا المجلد، ومنها المجلد المخفي `.github`.

## التجربة الأولى (دون مفتاح توقيع)
1. تبويب **Actions** ← **Build APK**، وانتظري انتهاء البناء.
2. نزّلي `masroofati-TEST-only` وفكّي الضغط وثبّتي `masroofati.apk`.
3. هذه نسخة تجريبية منفصلة. لا تعتمدي عليها لحفظ بياناتك، فقد يتطلب تحديثها حذفها.

## النسخة الدائمة
أنشئي مفتاح التوقيع **مرة واحدة** على حاسوبك:

    keytool -genkeypair -keystore masroofati.jks -alias masroofati -keyalg RSA -keysize 2048 -validity 10000
    base64 -w0 masroofati.jks > keystore.txt      # macOS: base64 -i masroofati.jks -o keystore.txt

في المستودع: **Settings ← Secrets and variables ← Actions**:
- `KEYSTORE_BASE64`: محتوى `keystore.txt`
- `KEYSTORE_PASSWORD`: كلمة سر المفتاح

احتفظي بنسخة من `masroofati.jks` وكلمة السر. فقدانهما يعني أنك لن تستطيعي تحديث التطبيق دون حذفه.
لا ترفعي المفتاح ولا النسخ الاحتياطية إلى المستودع.

## نقل بياناتك
في التطبيق الحالي: **الإعدادات ← حفظ نسخة**. ثم في تطبيق أندرويد: **الإعدادات ← استعادة**.

## التحديث من داخل التطبيق
كل بناء ناجح للنسخة الدائمة على `main` يُنشر في **Releases**.
لأن المستودع خاص، يحتاج التطبيق مفتاح قراءة يُدخل مرة واحدة:

1. GitHub ← **Settings** (للحساب) ← **Developer settings** ← **Personal access tokens** ← **Fine-grained tokens** ← **Generate new token**.
2. **Repository access**: *Only select repositories* ← `masroofati`.
3. **Permissions** ← *Repository permissions* ← **Contents: Read-only** فقط.
4. انسخي المفتاح والصقيه في التطبيق: **الإعدادات ← التحديثات**.

لا ترسلي المفتاح لأحد. عند انتهاء مدته أنشئي غيره.
