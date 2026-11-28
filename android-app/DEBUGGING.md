# ChessKit Pro (Android) — сборка и отладка

Все команды проверены на Windows (Git Bash). `adb` не в PATH — используется полный путь.

## Переменные окружения

```bash
# adb из Android SDK
ADB="$LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe"

# JDK для Gradle (JBR Android Studio (Java 25) ломает Kotlin-парсер версий,
# системная Java — 8; работает только jbr-21)
export JAVA_HOME="$USERPROFILE\\.jdks\\jbr-21.0.11"
```

## Сборка

```bash
cd android-app

# Debug APK (веб-экспорт из ../out копируется в assets автоматически, preBuild)
./gradlew assembleDebug --console=plain

# Результат
ls -la app/build/outputs/apk/debug/app-debug.apk

# Полная пересборка с нуля (если странные ошибки кэша)
./gradlew clean assembleDebug --console=plain
```

Примечание: задача `importWebApp` копирует `../out` (static export Next.js) в
`app/src/main/assets/web` только если `../out` существует. Перед сборкой
выполнить `npm run build` в корне репозитория, иначе возьмутся старые assets.

## Установка и запуск

```bash
# Установить/переустановить APK
"$ADB" install -r app/build/outputs/apk/debug/app-debug.apk

# Запустить приложение
"$ADB" shell monkey -p com.chesskit.app -c android.intent.category.LAUNCHER 1

# Перезапустить с чистого листа
"$ADB" shell am force-stop com.chesskit.app
"$ADB" shell monkey -p com.chesskit.app -c android.intent.category.LAUNCHER 1

# Узнать PID процесса
"$ADB" shell pidof com.chesskit.app

# Разблокировать экран перед отладкой
"$ADB" shell input keyevent KEYCODE_WAKEUP
"$ADB" shell wm dismiss-keyguard
```

## logcat

```bash
# Очистить буфер
"$ADB" logcat -c

# Логи приложения (тег ChessKit = консоль WebView, пишет MainActivity)
"$ADB" logcat -d -s ChessKit:V

# Только процессы приложения
"$ADB" logcat -d --pid="$("$ADB" shell pidof com.chesskit.app | tr -d '\r\n')"

# Краш + ошибки Chromium/WebView
"$ADB" logcat -d -s AndroidRuntime:E chromium:E console:E

# Бинарный мусор в выводе → писать в файл и читать как текст
"$ADB" logcat -d > /tmp/logcat.txt
grep -a -E "ChessKit|chromium|FATAL|Exception" /tmp/logcat.txt
```

## Скриншот

Важно: `adb exec-out screencap -p` через pty портит PNG (LF → CRLF).
Передавать через base64:

```bash
"$ADB" shell "screencap -p /data/local/tmp/s.png && base64 /data/local/tmp/s.png" \
  | tr -d '\r\n' | base64 -d > screen.png
```

## Иерархия UI на экране (что реально отображено)

```bash
"$ADB" exec-out uiautomator dump /dev/tty 2>/dev/null | tr -d '\r' | head -c 3000

# Только текст/описания элементов
"$ADB" exec-out uiautomator dump /dev/tty 2>/dev/null | tr -d '\r' \
  | grep -oE '(text|content-desc)="[^"]+"'
```

## Отладка WebView через Chrome DevTools Protocol (CDP)

Главный инструмент: видно URL, title, DOM, консоль, ошибки 404 и JS.

```bash
PID=$("$ADB" shell pidof com.chesskit.app | tr -d '\r\n')

# Проверить, что сокет devtools существует (только debug-сборки)
"$ADB" shell cat /proc/net/unix | tr -d '\r' | grep webview_devtools

# Пробросить сокет на локальный порт
"$ADB" forward tcp:9222 localabstract:webview_devtools_remote_$PID

# Список страниц: url, title (title = хост → страница не загрузилась)
curl -s http://localhost:9222/json
```

### CDP-скрипт (Node 22+, встроенный WebSocket)

Сохранить как `cdp-check.mjs` и запускать:

```bash
node cdp-check.mjs "ws://localhost:9222/devtools/page/<ID из /json>"
```

```js
// cdp-check.mjs — evaluate JS в WebView + консоль/ошибки страницы
const target = process.argv[2];
const ws = new WebSocket(target);

const evals = [
  'document.readyState',
  'document.title',
  'document.body ? document.body.innerText.slice(0, 500) : ""',
  'document.querySelectorAll("*").length',
  'JSON.stringify(performance.getEntriesByType("resource").map(r => r.name))',
];

ws.onmessage = (event) => {
  const msg = JSON.parse(event.data);
  if (msg.method) {
    if (msg.method === 'Runtime.consoleAPICalled') {
      const text = (msg.params.args || []).map(a => a.value ?? a.description ?? '').join(' ');
      console.log(`[console.${msg.params.type}] ${text}`.slice(0, 1500));
    } else if (msg.method === 'Runtime.exceptionThrown') {
      console.log('[exception] ' + JSON.stringify(msg.params.exceptionDetails).slice(0, 1500));
    } else if (msg.method === 'Log.entryAdded') {
      console.log('[log.' + msg.params.entry.level + '] '
        + (msg.params.entry.text + ' ' + (msg.params.entry.url || '')).slice(0, 1500));
    }
    return;
  }
  if (msg.id >= 1 && msg.id <= evals.length) {
    console.log(`--- eval #${msg.id}: ${evals[msg.id - 1].slice(0, 60)} ---`);
    console.log(JSON.stringify(msg.result?.result?.value)?.slice(0, 1800));
    if (msg.id < evals.length) {
      ws.send(JSON.stringify({ id: msg.id + 1, method: 'Runtime.evaluate',
        params: { expression: evals[msg.id], returnByValue: true } }));
    } else { ws.close(); process.exit(0); }
  }
};

ws.onopen = () => {
  ws.send(JSON.stringify({ id: 900, method: 'Runtime.enable' }));
  ws.send(JSON.stringify({ id: 901, method: 'Log.enable' }));
  ws.send(JSON.stringify({ id: 902, method: 'Page.enable' }));
  ws.send(JSON.stringify({ id: 903, method: 'Page.reload' })); // перезагрузить и собрать консоль с начала
  setTimeout(() => ws.send(JSON.stringify({ id: 1, method: 'Runtime.evaluate',
    params: { expression: evals[0], returnByValue: true } })), 6000);
};

ws.onerror = (e) => { console.error('WS error', e.message ?? e); process.exit(1); };
```

## Инспекция установленного APK

```bash
# Путь до установленного APK
"$ADB" shell pm path com.chesskit.app

# Вытащить APK на ПК
"$ADB" pull "$("$ADB" shell pm path com.chesskit.app | tr -d '\r' \
  | sed 's/package://' | head -1)" /tmp/installed.apk

# Что лежит в assets (внимание: паттерн "*" в unzip НЕ пересекает "/")
unzip -l app/build/outputs/apk/debug/app-debug.apk | grep -c "assets/web/_next"
unzip -l app/build/outputs/apk/debug/app-debug.apk | grep -c "assets/web"

# Время установки/обновления приложения на устройстве
"$ADB" shell dumpsys package com.chesskit.app | tr -d '\r' \
  | grep -E "firstInstallTime|lastUpdateTime"
```

## Инспекция промежуточных артефактов сборки

```bash
# Assets после merge-этапа (до упаковки AAPT2)
find app/build/intermediates/assets/debug/mergeDebugAssets -type f | wc -l
find app/build/intermediates/assets/debug/mergeDebugAssets -path "*_next*" | head
```

## Известная ловушка: `_next` и AAPT2

AAPT2 по умолчанию игнорирует директории, начинающиеся с подчёркивания
(паттерн `<dir>_*`). Без переопределения `ignoreAssetsPattern` в
`app/build.gradle.kts` вся статика Next.js (`_next/`) молча выпадает из APK:
`index.html` грузится, все JS/CSS — 404, экран остаётся чёрным.

Симптомы: title в `/json` равен `appassets.androidplatform.net`, в логе CDP —
`Failed to load resource: 404` на каждый `/_next/...`.

## Типичная последовательность отладки «чёрного экрана»

```bash
ADB="$LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe"
PID=$("$ADB" shell pidof com.chesskit.app | tr -d '\r\n')
"$ADB" forward tcp:9222 localabstract:webview_devtools_remote_$PID
curl -s http://localhost:9222/json          # 1. title/url — загрузился ли документ
node cdp-check.mjs "ws://localhost:9222/devtools/page/<ID>"   # 2. консоль, 404, DOM
unzip -l app/build/outputs/apk/debug/app-debug.apk | grep "_next"   # 3. assets в APK?
```
