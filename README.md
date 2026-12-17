# התראת חירום (Android)

אפליקציה למתנדבים: מצלצלת כמו שעון מעורר רק על קריאות מוקד מקבוצת החירום בוואטסאפ, ומתעלמת משאר השיח.

- מדריך למתנדב: `docs/מדריך-התקנה.md`
- פרסום עדכונים בלי חנות: `docs/עדכונים-OTA.md`
- אייפון – מה אפשר ומה לא: `docs/אייפון.md`

## מבנה
| תיקייה | מה יש בה |
|---|---|
| `core/` | ההיגיון (זיהוי קריאה, כללים, הגדרות, פענוח כתובת, עדכונים). קוטלין נקי, בלי אנדרואיד – מוכן ל-iOS/שרת. |
| `spec/` | תרחישי בדיקה ו-default config משותפים לכל פלטפורמה. |
| `app/` | אפליקציית האנדרואיד: `WhatsAppListener` (קריאת התראות), `AlarmController` (אזעקה + החזרת מצב), `AlertActivity` (מסך אדום), `MainActivity` (הגדרות), `Updater` (OTA). |
| `offline-build/` | בנייה בלי Android Studio (aapt2 + dx + apksigner), וה-keystore. |
| `tools/` | `make-release.sh` (APK + update.json), יצירת צלילים. |

## בנייה ובדיקות
- `offline-build/build-apk.sh` – מריץ את בדיקות הליבה ובונה APK חתום.
- Android Studio: לפתוח את התיקייה הזאת. `app/src/test` כולל בדיקות Robolectric שמריצות את קוד האפליקציה על טלפון מדומה (`./gradlew :app:testDebugUnitTest`). קבצי ה-Studio ובדיקות Robolectric נכתבו אבל לא הורצו בסביבה שבה נבנו גרסאות 1.0 עד 1.4, כי אין בה גישה למאגר של גוגל.
