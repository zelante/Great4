# Great4

Android-додаток, який відкриває сайт https://great4.pp.ua на весь екран. Потрібен Android 8 або новіший.

## Встановлення

Завантажте APK з [останнього релізу](https://github.com/zelante/Great4/releases/latest) і відкрийте на телефоні. Додаток сам перевіряє нові релізи (не частіше ніж раз на 6 годин) і пропонує оновитися. Для цього репозиторій має бути публічним.

## Як випустити нову версію

1. Збільште `versionCode` і `versionName` в `app/build.gradle`.
2. **Actions → APK → Run workflow → Опублікувати як реліз**.

Підпис береться із секретів `KEYSTORE_BASE64` і `KEYSTORE_PASSWORD`. Без них реліз не публікується.

## Що змінювати

- Адреса сайту й назва: `app/src/main/res/values/values.xml`
- Іконка: `app/src/main/res/drawable/icon_foreground.xml`
- Версія: `versionCode` і `versionName` в `app/build.gradle`
