# ChessKit Pro — Android

Android-версия приложения ChessKit Pro. Как и десктопная версия на Electron,
это оболочка вокруг веб-приложения: статический экспорт Next.js (`out/`)
копируется в assets и обслуживается офлайн через WebView.

## Как это работает

- `MainActivity` создаёт WebView и загружает приложение с виртуального
  https-origin (`https://appassets.androidplatform.net/`). Https-origin нужен,
  чтобы работали `fetch()` запросы движков Stockfish, звуков и локалей —
  с `file://` они не работают.
- `AssetWebServer` обслуживает файлы из `assets/web/` и повторяет логику
  файлового протокола Electron:
  - точное совпадение пути;
  - повтор без префикса локали (`/ru/play` → `/play`);
  - индекс директории (`/play/` → `/play/index.html`);
  - SPA-фолбэк на `index.html` для навигационных запросов.
- Внешние ссылки (Chess.com, GitHub и т.д.) открываются в браузере,
  запросы к API (Chess.com/Lichess, Firebase, Sentry) идут в сеть напрямую.
- Gradle-задача `importWebApp` автоматически копирует свежий экспорт веб-приложения
  (`../out` + `../public/locales` из корня репозитория) в
  `app/src/main/assets/web` перед каждой сборкой.

## Требования

- **Android Studio** Ladybug или новее (включает JDK 17 и Android SDK)
- **Node.js** 22.11+ — для сборки веб-приложения

## Сборка

1. Соберите веб-приложение (из корня репозитория):

   ```bash
   cd ..
   npm i
   npm run build          # статический экспорт появится в out/
   ```

   > ⚠️ Используйте именно `npm run build`, а не `npm run build:electron` —
   > вариант для Electron патчит пути в относительные (`./`), которые на
   > Android работают только с корневой страницы. Впрочем, `AssetWebServer`
   > на лету исправляет относительные пути в HTML/CSS обратно на абсолютные,
   > так что даже экспорт от `build:electron` останется рабочим.

2. Откройте папку `android-app` в Android Studio (дождитесь Gradle Sync) и
   запустите конфигурацию `app` на устройстве/эмуляторе.

   Либо из командной строки (нужен установленный Android SDK):

   ```bash
   ./gradlew assembleDebug        # APK появится в app/build/outputs/apk/debug/
   ./gradlew installDebug         # сразу установить на подключённое устройство
   ```

Gradle Wrapper уже настроен (Gradle 8.9), при первом запуске он скачает
Gradle, AGP и зависимости автоматически.

## Структура

```
android-app/
├── app/
│   ├── build.gradle.kts          # модуль app + задача importWebApp
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── assets/web/           # сюда копируется экспорт (генерируется)
│       └── java/com/chesskit/app/
│           ├── MainActivity.kt   # WebView + виртуальный origin
│           └── AssetWebServer.kt # раздача ассетов + фолбэки
├── build.gradle.kts              # версии AGP / Kotlin
├── settings.gradle.kts
└── gradle/wrapper/               # Gradle 8.9
```

## Известные ограничения

- **Многопоточный анализ.** WebView может не поддерживать cross-origin isolation
  (SharedArrayBuffer), поэтому многопоточные движки могут быть недоступны —
  приложение автоматически откатится на однопоточные (как в Safari).
- **Firebase-логин.** Всплывающие окна OAuth в WebView могут не работать;
  локальный анализ, импорт партий с Chess.com/Lichess и игра против движка
  работают без облака.
- **Размер APK.** В assets входят все версии Stockfish (до ~200 МБ с .nnue
  сетями). Для публикации в Google Play собирайте `.aab` (`./gradlew bundleRelease`).
- **Подпись release.** Пока release подписан debug-ключом (чтобы можно было
  собрать APK сразу). Перед публикацией создайте свой keystore.
