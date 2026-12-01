# تحليل Titan Launcher (مشروع Saed Magdy)

المصدر: https://github.com/Saed-magdy/Titan-Launcher (فرع `dev`). الرخصة: PolyForm Noncommercial 1.0.0
(للاستخدام غير التجاري، مع الإبقاء على ملف الرخصة وسطر "Required Notice"). الموديل والصور المستخرجة من
الشاشة الأصلية **ملك الشركة المصنّعة** وغير مشمولة بالرخصة. الكود هنا مكتوب من الحقائق فقط، مفيش كود منسوخ.

## إيه هو
تطبيق **Java بدون Gradle** (aapt/dx/apksigner عبر PowerShell)، واجهته **HTML + Three.js جوه WebView**
(960×1080)، وبيكلّم العربية عبر `qg.canbus`. مجرّب على عربية حقيقية (فيرموير 2022.12 و 2023.07).
فيه: محرك صوت كامل (Shine Wave)، تنبيه وقود وكاوتش وسرعة، حاسبة رحلة، منع رجوع الساعة لتوقيت الصين،
Watchdog يرجّع لانشر العربية لو وقع، تحديث من GitHub Releases، نسخ احتياطي للإعدادات.
بيتوقّع بـ **مفتاح المنصّة (platform key)** الخاص بالشاشة، وبيطلب `com.qinggan.permission.CANBUS`.

## الحقائق عن CAN على Shine (C65) اللي اتصلحت عندنا بسببها
| | Wuling (اللي كنت ماشي عليه) | **Shine (مجرّب)** |
|---|---|---|
| getOdometer / getDoorStatus | 1 / 2 | 1 / 2 |
| getLightStatus | 5 | **4** |
| getGearStatus | 6 | **5** |
| getFuelLevel | 9 | **8** |
| getVehicleSpeed | 26 | **25** |
| getAirCondition / setAirCondition | 30 / 31 | **29 / 30** |
| getVehicleState / setVehicleState | 54 / 55 | **51 / 52** |
| getSWCAngle | 42 | **41** |
| getWindowStatus | 44 | **43** |
| getTPMSInfo | 65 | **66** |
| getAccStatus | 63 | 63 |

تنسيق الـ Parcel (كله بعد `int hasValue`):
- **الأنوار (13 int):** dirL, dirR, fogFront, fogRear, mainBeam, sideLight, highBeam(C65), dipped, posLamp, day, stop, reverse, caution. **الشغّال = 2** (مش 1). الإشارة بتظهر في طور التشغيل بس، فلازم تثبيت ~1.2 ثانية وقراءة كل ~200ms.
- **الأبواب (10 int):** hood, FL, FLlock, FR, FRlock, trunk, RL, RLlock, RR, RRlock. أي قيمة ≠ 0 = مفتوح.
- **الطارة (2 int):** direction (1 يسار / 2 يمين), angle (16-bit بإشارة، **وحدة 0.1°**). عجل الطريق = زاوية/14.5، أقصى 32°.
- **الوقود:** capacity(int), remain(int), pct(float: 0..1 أو 0..100), shortage(int), inst(float), avg(float). الـ inst بيرجع 0 على C65.
- **الأودوميتر:** dte(**int**), total(**int**).
- **حرارة برّه:** جوه `getAirCondition`: بعد 10 int و 3 float و 21 int يجي الـ int بتاعها.
- **TPMS:** posStatus, tempWarn, sysWarn, warnFL..RR (4 int), pressureFL..RR (4 float **بالـ bar**, صالحة بين 0.5 و 5). التحذير: `-1` = غير جاهز (مش تحذير)، `1..6` = تحذير.
- **الشبابيك (13 int):** الأربع شبابيك + sunroof + roll + مواقع + tilt. **العربية ما بتدّيش مواقع الشبابيك**، فاللي بيتعرض تقدير بالزمن.
- **الفتيس:** 0 P, 1 R, 2 N, 3 D, 4 M.

## أوامر التحكم (setVehicleState، الأمر = `int 1` + ordinal + value + قيمة)
| الحركة | الحالة (state) | القيم |
|---|---|---|
| الشبابيك | `DRIVER_WINDOW_CONTROL` / `PAS_WIDOW_CONTROL` / `LEFT_BACK_…` / `RIGHT_BACK_…` / `ALL_WINDOW_CONTROL` | 1 = طلوع، 2 = نزول، 3 = وقف. غير السواق: تكرار كل 250ms لحد 5 ثواني ثم 3 |
| فتحة السقف | `SunroofControl` | 1 إمالة، 2 فتح، 3 قفل، 4 وقف (ثم 0 بعد 250ms) |
| الشنطة | `TAILGATE_OPEN_CTRL_REQ` | 2 ← بعد 220ms 1 ← بعد 550ms 0. مرفوضة فوق 5 كم/س أو لو السرعة مجهولة |
`TRUNK_RELEASE` اللي كنت بستخدمه **مش موجود** على Shine.

## الخلاصة
أحسن طريق: نكمل على Titan (مجرّب على عربية حقيقية، موقّع بمفتاح المنصّة، وصاحبه فاتح فرع `dev` للمشاركة)
ونضيف فوقه، بدل لانشر منفصل ما اتجرّبش ومش هيقدر يكلّم الـ CAN لو الإذن signature-level.
