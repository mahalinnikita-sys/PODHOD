# Сборка и подпись APK

Для сборки нужны JDK 25 и Android SDK Platform 37. Android Studio записывает путь к SDK в локальный `local.properties`.

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:lintRelease :app:assembleDebug
```

Для Linux и macOS запустите `bash ./gradlew` с теми же задачами. Для инструментальных тестов используйте отдельный эмулятор или устройство с тестовыми данными.

## Release APK на Windows

Соберите неподписанный APK из коммита релизного тега. Укажите `JAVA_HOME` для JDK 25 и используйте Android SDK Build Tools 36.0.0.

```powershell
.\gradlew.bat -PpodhodUnsignedRelease=true :app:assembleRelease
.\scripts\sign-release.ps1 -KeyStore '<путь к постоянному ключу>' -KeyAlias '<alias>' -CertificateSha256 '<SHA-256 сертификата>'
```

Вводите пароль непосредственно по запросу `apksigner` в локальной консоли. Скрипт проверяет пакет, версию, отсутствие разрешения `INTERNET`, выравнивание и сертификат. Он сохраняет `podhod-release.apk` и `SHA256SUMS.txt` в `app/build/outputs/apk/release/`.

Для обновлений сохраняйте идентификатор `ru.podhod.app` и ключ подписи. Увеличивайте `versionCode` для каждого нового выпуска. Перед переходом с Debug экспортируйте резервную копию вне приложения.

## GitHub Releases

Workflow [Android APK](../../.github/workflows/android.yml) проверяет исходники и сохраняет Debug APK с контрольной суммой. Для тега CI сверяет его имя с `versionName`.

Используйте тег `v0.1.0-beta.1` для [черновика предварительного выпуска](https://github.com/mahalinnikita-sys/PODHOD/releases). Добавьте [заметки о версии](BETA_0.1.0.md), подпишите APK локально и прикрепите его вместе с `SHA256SUMS.txt`. Публикация следует после ручной приёмки на Galaxy A35 и разрешения владельца.
