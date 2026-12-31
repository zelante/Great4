# Great4

Android-додаток, який відкриває сайт https://great4.pp.ua на весь екран. Потрібен Android 8 або новіший.

## Як отримати APK

GitHub збирає APK після кожного push: **Actions → APK → остання збірка → Artifacts → Great4**.

Щоб нові версії ставилися поверх старих, додайте в **Settings → Secrets and variables → Actions** ті самі секрети, що й у TytryVholos: `KEYSTORE_BASE64` і `KEYSTORE_PASSWORD`. Без них кожна збірка має тимчасовий підпис, і стару версію доведеться спершу видалити.

Реліз із прямим посиланням на APK: **Actions → APK → Run workflow → Опублікувати як реліз** (потрібен постійний ключ).

## Що змінювати

- Адреса сайту й назва: `app/src/main/res/values/values.xml`
- Іконка: `app/src/main/res/drawable/icon_foreground.xml`
- Версія: `versionCode` і `versionName` в `app/build.gradle`
