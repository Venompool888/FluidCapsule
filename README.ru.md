<p align="center">
  <a href="README.md"><img src="https://img.shields.io/badge/English-Switch-2952FF?style=flat-square" alt="English"></a>
  <a href="README.zh-CN.md"><img src="https://img.shields.io/badge/%E7%AE%80%E4%BD%93%E4%B8%AD%E6%96%87-Switch-0A9188?style=flat-square" alt="简体中文"></a>
  <a href="README.ru.md"><img src="https://img.shields.io/badge/%D0%A0%D1%83%D1%81%D1%81%D0%BA%D0%B8%D0%B9-%D0%A2%D0%B5%D0%BA%D1%83%D1%89%D0%B8%D0%B9-5B4CFF?style=flat-square" alt="Русский"></a>
</p>

<p align="center">
  <a href="https://github.com/Venompool888/FluidCapsule/releases/tag/v1.8.0">
    <img src="docs/assets/hero-banner.svg" alt="FluidCapsule v1.8.0 Баннер проекта" width="100%">
  </a>
</p>

<h1 align="center">FluidCapsule · Живые капсулы уведомлений</h1>

<p align="center">
  <strong>Превращает коды подтверждения, ссылки активации, загрузки, синхронизированные SMS и важные сообщения в нативные Live Updates и островок у выреза камеры.</strong><br>
  <sub>Локальный движок для Android 16+ · Полный трёхъязычный интерфейс и парсер (English · 简体中文 · Русский)</sub>
</p>

<p align="center">
  <a href="https://developer.android.com/about/versions/16"><img src="https://img.shields.io/badge/Android-16%2B%20%7C%20API%2036%2B-2952FF?style=for-the-badge&logo=android&logoColor=white" alt="Android 16+"></a>
  <a href="https://github.com/Venompool888/FluidCapsule/releases/tag/v1.8.0"><img src="https://img.shields.io/badge/Release-v1.8.0-0A9188?style=for-the-badge" alt="v1.8.0"></a>
  <a href="#trilingual"><img src="https://img.shields.io/badge/Languages-EN%20%7C%20%E4%B8%AD%E6%96%87%20%7C%20RU-5B4CFF?style=for-the-badge" alt="EN | 中文 | RU"></a>
  <a href="https://github.com/Venompool888/FluidCapsule/actions/workflows/android.yml"><img src="https://img.shields.io/github/actions/workflow/status/Venompool888/FluidCapsule/.github/workflows/android.yml?branch=main&style=for-the-badge&logo=githubactions&logoColor=white&label=CI" alt="CI"></a>
  <img src="https://img.shields.io/badge/Unit%20Tests-378%20Passing%20(60%20Suites)-14B8A6?style=for-the-badge" alt="378 тестов пройдено">
  <a href="https://github.com/Venompool888/FluidCapsule/releases"><img src="https://img.shields.io/github/downloads/Venompool888/FluidCapsule/total?style=for-the-badge&color=2952FF" alt="Downloads"></a>
  <a href="docs/PRIVACY.md"><img src="https://img.shields.io/badge/Privacy-Local%20First-FF7849?style=for-the-badge" alt="Локально на устройстве"></a>
  <a href="LICENSE"><img src="https://img.shields.io/github/license/Venompool888/FluidCapsule?style=for-the-badge&color=0A9188" alt="MIT License"></a>
</p>

<p align="center">
  <a href="https://github.com/Venompool888/FluidCapsule/releases/tag/v1.8.0">Скачать APK (v1.8.0)</a> ·
  <a href="#gallery">Скриншоты с устройства</a> ·
  <a href="#trilingual">3 языка (EN/ZH/RU)</a> ·
  <a href="#platforms">One UI 9 / ColorOS / Pixel</a> ·
  <a href="#architecture">Архитектура</a> ·
  <a href="docs/releases/1.8.0.md">Список изменений</a>
</p>

---

> [!IMPORTANT]
> FluidCapsule — независимый неофициальный проект с открытым исходным кодом. Он не связан с OPPO, Google, Samsung, Tencent или другими производителями и не одобрен ими официально.

## ✨ Зачем нужен FluidCapsule?

Чтобы посмотреть одноразовый код, проверить загрузку из Google Drive или ответить на важное сообщение, обычно приходится каждый раз опускать шторку и переключаться между приложениями.  
**FluidCapsule** работает между системным `NotificationListenerService` и нативными **Live Updates** в Android 16+ (One UI **Now Bar**, ColorOS **Fluid Cloud**, Pixel Live Updates): он обрабатывает только выбранные вами приложения, отсекает рекламу и превращает важные события в компактные интерактивные капсулы локально на устройстве.

---

<a id="gallery"></a>
## 📸 Галерея реального устройства (`Samsung SM-S948B · One UI 9`)

> Все снимки ниже сделаны напрямую на физическом смартфоне **Samsung Galaxy `SM-S948B`** с **Android 17 (API 37) / One UI 9.0** (`1440x3120` QHD+, `120Hz`).

### 1. Капсула одноразового кода у выреза камеры (`Определение → Копия в 1 касание`)

На разблокированном экране код подтверждения аккуратно огибает фронтальную камеру: одно нажатие копирует код в буфер обмена с системной маскировкой — на английском, китайском и русском языках.

<table>
  <thead>
    <tr>
      <th align="center">Язык</th>
      <th align="center">Капсула кода (нажмите для копирования)</th>
      <th align="center">Подтверждение на устройстве</th>
    </tr>
  </thead>
  <tbody>
    <tr>
      <td align="center"><strong>English</strong></td>
      <td align="center"><img src="docs/screenshots/island-otp-en.png" width="320" alt="OTP-капсула на английском"></td>
      <td align="center"><img src="docs/screenshots/island-otp-copied.png" width="320" alt="Состояние скопированного кода (EN)"></td>
    </tr>
    <tr>
      <td align="center"><strong>简体中文</strong></td>
      <td align="center"><img src="docs/screenshots/island-otp-zh.png" width="320" alt="OTP-капсула на китайском"></td>
      <td align="center"><img src="docs/screenshots/island-otp-copied-zh.png" width="320" alt="Состояние скопированного кода (ZH)"></td>
    </tr>
    <tr>
      <td align="center"><strong>Русский</strong></td>
      <td align="center"><img src="docs/screenshots/island-otp-ru.png" width="320" alt="OTP-капсула на русском"></td>
      <td align="center"><img src="docs/screenshots/island-otp-copied-ru.png" width="320" alt="Состояние скопированного кода (RU)"></td>
    </tr>
  </tbody>
</table>

### 2. Капсула прогресса загрузки (`120Hz пружина · Переключение % / МБ по нажатию`)

Отслеживает Google Drive (включая переход из `Int.MAX_VALUE` к точному размеру), браузеры и системные загрузки с оценкой оставшегося времени (ETA). Коснитесь правого кольца прогресса, чтобы мгновенно переключить режим **`%` ↔ `MB/GB`**, а по завершении капсула плавно сменится на зелёную галочку (`✓`).

<table>
  <thead>
    <tr>
      <th align="center">Кольцо прогресса (<code>%</code>)</th>
      <th align="center">Нажатие → Режим объёма (<code>MB/GB</code>)</th>
      <th align="center">Завершение (<code>✓</code>)</th>
    </tr>
  </thead>
  <tbody>
    <tr>
      <td align="center"><img src="docs/screenshots/island-dl-percent.png" width="290" alt="Капсула загрузки в процентах"></td>
      <td align="center"><img src="docs/screenshots/island-dl-size.png" width="290" alt="Капсула загрузки в мегабайтах"></td>
      <td align="center"><img src="docs/screenshots/island-dl-done.png" width="290" alt="Капсула завершённой загрузки"></td>
    </tr>
  </tbody>
</table>

<table>
  <thead>
    <tr>
      <th align="center">Загрузка · 简体中文</th>
      <th align="center">Загрузка · Русский</th>
    </tr>
  </thead>
  <tbody>
    <tr>
      <td align="center"><img src="docs/screenshots/island-dl-zh.png" width="380" alt="Капсула загрузки на китайском"></td>
      <td align="center"><img src="docs/screenshots/island-dl-ru.png" width="380" alt="Капсула загрузки на русском"></td>
    </tr>
  </tbody>
</table>

### 3. Системная карточка Samsung One UI 9 Live Update (`PROMOTED_ONGOING`)

<table>
  <tr>
    <td width="52%" align="center">
      <img src="docs/screenshots/oneui-live-update.png" width="100%" alt="Карточка Samsung One UI 9 Live Update">
    </td>
    <td width="48%">
      <ul>
        <li><strong>Чистый AOSP-стандарт</strong>: построено исключительно на публичных API Android 16+ (<code>Notification.ProgressStyle</code>, Standard / <code>BigTextStyle</code>) без приватных хуков и хрупких <code>RemoteViews</code>.</li>
        <li><strong>Иконки и акцентный цвет</strong>: передает <code>android.app.preferSmallIcon</code> и цвет исходного приложения (с резервным бирюзовым <code>#0A9188</code>) для Brief Pop-up и Edge Lighting.</li>
        <li><strong>Быстрые действия</strong>: <code>Копировать код</code>, <code>Открыть ссылку подтверждения</code>, встроенный ответ <code>RemoteInput</code> и закрытие вместе с исходным уведомлением.</li>
      </ul>
    </td>
  </tr>
</table>

---

<a id="trilingual"></a>
## 🌍 Полная локализация на 3 языка (`English · 简体中文 · Русский`)

По умолчанию используется режим **Авто (как в системе)** через Android `locales_config.xml` и `LocaleManager`, а в «Настройках» доступен мгновенный переключатель языка приложения. Парсер также понимает русскоязычные уведомления, единицы объёма (`Б`/`КБ`/`МБ`/`ГБ`/`КиБ`/`МиБ`/`ГиБ`), локализованное время ETA и славянские формы множественного числа (`one` / `few` / `many` / `other`).

<table>
  <thead>
    <tr>
      <th align="center">English (<code>Авто</code>)</th>
      <th align="center">简体中文 (<code>Выбор в приложении</code>)</th>
      <th align="center">Русский (<code>Выбор в приложении</code>)</th>
    </tr>
  </thead>
  <tbody>
    <tr>
      <td align="center"><img src="docs/screenshots/ui-settings-en.png" width="250" alt="Настройки на английском"></td>
      <td align="center"><img src="docs/screenshots/ui-settings-zh.png" width="250" alt="Настройки на китайском"></td>
      <td align="center"><img src="docs/screenshots/ui-settings-ru.png" width="250" alt="Настройки на русском"></td>
    </tr>
  </tbody>
</table>

<table>
  <thead>
    <tr>
      <th align="center">Песочница проверки правил (Русский)</th>
      <th align="center">Локальная история и архив (Русский)</th>
    </tr>
  </thead>
  <tbody>
    <tr>
      <td align="center"><img src="docs/screenshots/ui-rule-sandbox-ru.png" width="260" alt="Песочница правил на русском"></td>
      <td align="center"><img src="docs/screenshots/ui-history-ru.png" width="260" alt="История уведомлений на русском"></td>
    </tr>
  </tbody>
</table>

---

## 🚀 Основные возможности

<table>
  <tr>
    <td width="50%" valign="top">
      <h3>🔐 Коды OTP и ссылки подтверждения</h3>
      <ul>
        <li>Извлекает коды подтверждения из SMS, почты и 2FA на EN/ZH/RU и копирует в одно касание с защитой буфера обмена.</li>
        <li>Выделяет реальные ссылки активации / сброса пароля в отдельную кнопку, игнорируя обычные рекламные URL.</li>
        <li><strong>Очередь на 8 слотов с приоритетами</strong>: срочный OTP вытесняет фоновый процесс и автоматически возвращает его после закрытия или тайм-аута.</li>
      </ul>
    </td>
    <td width="50%" valign="top">
      <h3>💬 Сообщения и быстрые ответы</h3>
      <ul>
        <li>Строгий белый список: сохраняет значок исходного приложения, аватар отправителя, заголовок и текст.</li>
        <li>Восстанавливает последовательные сводки сообщений WeChat / QQ, пока активен слушатель уведомлений.</li>
        <li>Встроенный ответ через Android <code>RemoteInput</code> и шаблоны быстрых ответов; кнопка «Закрыть» убирает и исходное уведомление.</li>
      </ul>
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <h3>📦 Загрузки и адаптеры приложений</h3>
      <ul>
        <li>Капсула загрузки 120 Гц у выреза камеры для Google Drive, браузеров и DownloadManager с ETA и переключением <code>%</code> ↔ <code>MB/GB</code>.</li>
        <li>Сегментированный прогресс для передачи файлов в <strong>LocalSend</strong> и заказов <strong>Meituan</strong> (с фильтрацией промо-спама).</li>
        <li>Аккуратная сводка результатов замера скорости <strong>Speedtest</strong> на трёх языках.</li>
      </ul>
    </td>
    <td width="50%" valign="top">
      <h3>📡 Синхронизация SMS и инструменты</h3>
      <ul>
        <li>Работает в паре с <a href="https://github.com/Venompool888/CapsuleSMS"><strong>CapsuleSMS</strong></a> на втором телефоне через собственный E2EE-сервер для мгновенной доставки SMS на основной смартфон.</li>
        <li>Поиск по локальной истории с настраиваемым сроком хранения (<code>7 дней</code> … <code>бессрочно</code>) и JSON-бэкапом без дублей (<a href="docs/HISTORY_BACKUP.md">руководство</a>).</li>
        <li>Подписанные наборы правил, полноценный <a href="docs/CLI.md">ADB CLI</a> и интерфейс Jetpack Compose Material 3.</li>
      </ul>
    </td>
  </tr>
</table>

---

<a id="platforms"></a>
## 📱 Поддерживаемые платформы и проверенные устройства

В FluidCapsule 1.x установлен `minSdk = 36` (**Android 16+**) с опорой на системные Live Updates API. Внешний вид пилюли в строке состояния зависит от политики SystemUI производителя:

| Производитель / Оболочка | Проверенная модель | Базовая ОС / Прошивка | Руководство |
| :--- | :--- | :--- | :--- |
| **Samsung One UI** | `SM-S948B` | Android 17 / API 37 · One UI 9.0 (<code>90000</code>, Now Bar и Live Updates проверены на <code>v1.7.0+</code>) | [Гайд по Samsung One UI](docs/SAMSUNG.md) |
| **OPPO / ColorOS** | `CPH2797` | Android 16 / API 36 (<code>CPH2797_16.0.9.400(EX01)</code>) | [Гайд по ColorOS](docs/COLOROS.md) |
| **Google Pixel** | `Pixel 11 Pro XL` | Android 17 / API 37 (стиль Pixel Минимал и QA проверены на `v1.8.0`) | [Гайд по Pixel](docs/PIXEL.md) |

> [!NOTE]
> Выдайте приложению права на **Доступ к уведомлениям**, **Отправку уведомлений** и **Live / Promoted Notifications**. На Android 15+ разрешение <code>RECEIVE_SENSITIVE_NOTIFICATIONS</code> выдаётся один раз внутри <strong>Настройки → Разрешения и фоновый режим</strong> через <strong>Shizuku (без ПК)</strong> или <strong>3 строки ADB</strong>. Подробнее — в [docs/SAMSUNG.md](docs/SAMSUNG.md).

---

<a id="architecture"></a>
## 🧭 Архитектура обработки

```mermaid
flowchart LR
    A["Исходные уведомления / CapsuleSMS E2EE / Статус сервиса"] --> B["Listener · SyncRealtimeService · Направленный Accessibility"]
    B --> C["Нормализация + Парсеры EN/ZH/RU + Правила приложений"]
    C --> D["CapsuleEvent · Очередь на 8 слотов с приоритетами"]
    D --> E["Карточка Android 16+ Live Update"]
    D --> F["Островок у выреза камеры 120 Гц"]
```

Подробности модулей и арбитража очереди см. в [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

---

## 🔒 Приватность и оценка размера локальной БД

### Принципы конфиденциальности
- **Текст уведомлений не покидает телефон**: разбор текста, фильтрация по правилам, история и генерация ответов выполняются строго локально, без аналитики и телеметрии.
- **Только два явных сетевых разрешения**:
  1. **Проверка индекса правил** *(включена по умолчанию, можно отключить в «Правилах»)*: проверяет индекс подписанных правил GitHub при открытии; скачивание пакета происходит только после подтверждения пользователем.
  2. **Облачная синхронизация SMS** *(отключена по умолчанию)*: подключается только к **вашему собственному серверу** для пересылки E2EE-зашифрованных конвертов между авторизованными устройствами.
- **Очистка диагностических логов**: коды подтверждения, ссылки активации и тексты ответов не попадают в логи. См. [docs/PRIVACY.md](docs/PRIVACY.md).

### Оценка роста локальной SQLite
На основе реального снимка OPPO от `2026-08-11` (`758` записей = `663,552` байта / `0.63 MiB`, ~`875` байт/запись с индексами, ~`108` событий/день):

| Срок хранения | Примерно записей | Линейная оценка БД | Рекомендуемый запас |
| :--- | ---: | ---: | ---: |
| `1 год` | `39,500` | `~33 MiB` | `~50 MiB` |
| `3 года` | `118,500` | `~99 MiB` | `~150 MiB` |
| `10 лет` | `395,000` | `~330 MiB` | `~500 MiB` |

*(Примечание: SQLite может сохранять освобождённые страницы до пересборки, а реальный объём зависит от интенсивности уведомлений. При долгом хранении берегите физический доступ к устройству.)*

---

## 🛠️ Установка, CLI, сборка и контроль качества

<details>
<summary><strong>1. Быстрый старт и настройка Samsung One UI</strong></summary>

1. Установите подписанный <code>app-release.apk</code> со страницы [GitHub Releases](https://github.com/Venompool888/FluidCapsule/releases/tag/v1.8.0) и откройте **FluidCapsule**.
2. Выдайте разрешения **Доступ к уведомлениям** и **Отправка уведомлений** на экране «Обзор».
3. На Android 15+, если система скрывает текст уведомлений с кодами, перейдите в <strong>Настройки → Разрешения → Доступ к конфиденциальным уведомлениям</strong> и выполните <strong>выдачу через Shizuku в 1 касание (без ПК)</strong> или скопируйте 3 команды ADB (также доступно через `./scripts/fluid-capsule-cli.sh system sensitive-notifications true`).
4. Разрешите системные Live Notifications (подробности для Samsung Now Bar см. в [docs/SAMSUNG.md](docs/SAMSUNG.md)).
5. Отметьте доверенные приложения во вкладке «Правила» и при желании включите оверлей островка OTP и прогресса загрузок.

</details>

<details>
<summary><strong>2. Управление через ADB CLI</strong></summary>

```bash
# Проверка состояния и разрешений
./scripts/fluid-capsule-cli.sh --serial DEVICE_SERIAL status

# Глобальные переключатели и глубина хранения истории
./scripts/fluid-capsule-cli.sh --serial DEVICE_SERIAL set show-otp true
./scripts/fluid-capsule-cli.sh --serial DEVICE_SERIAL set mask-clipboard false
./scripts/fluid-capsule-cli.sh --serial DEVICE_SERIAL set history-enabled true
./scripts/fluid-capsule-cli.sh --serial DEVICE_SERIAL set history-retention 30 days

# Локальные фильтры слов для отдельного приложения
./scripts/fluid-capsule-cli.sh --serial DEVICE_SERIAL app-rule com.google.android.gm set include '验证码,verification,код'
./scripts/fluid-capsule-cli.sh --serial DEVICE_SERIAL app-rule com.google.android.gm set exclude '广告,promotion,реклама'
```

Полная документация: [docs/CLI.md](docs/CLI.md).

</details>

<details>
<summary><strong>3. Сборка из исходников и обновление без потери данных</strong></summary>

**Требования**: JDK 21 · Android SDK 36+ · Android `platform-tools` (`adb`)

```bash
# Модульные тесты, Debug APK, инструментальные тесты и строгий Android Lint
./gradlew testDebugUnitTest assembleDebug assembleDebugAndroidTest lintDebug

# Сборка официального подписанного Release APK (ключ вне репозитория + macOS Keychain)
./scripts/build-release.sh
# Выходной файл: app/build/outputs/apk/release/app-release.apk
```

**Обновление поверх установленной версии**: скачайте официальный APK и `SHA256SUMS.txt` из [Releases](https://github.com/Venompool888/FluidCapsule/releases/tag/v1.8.0), проверьте контрольные суммы и установите обновление (`adb install -r` или системным установщиком) **без удаления приложения** — белый список, правила, история, разрешения и привязка CapsuleSMS сохранятся полностью. *(Debug- и Release-сборки подписаны разными ключами и не совместимы при обновлении поверх друг друга.)*

</details>

<details>
<summary><strong>4. Ограничения и проверки качества v1.8.0</strong></summary>

- **Ответы на сообщения**: быстрый ответ доступен только если исходное уведомление содержит стандартное действие Android `RemoteInput`; приложение не подделывает приватные API мессенджеров.
- **Детали интерфейса**: быстрые шаблоны отправляются сразу, ручной ввод подтверждается кнопкой отправки. Опциональный сервис доступности используется только для удержания процесса и отображения капсулы у выреза, не читая содержимое экрана.
- **Проверено в v1.8.0**:
  - **378 модульных тестов в 60 наборах** пройдены (`0` ошибок, `0` пропущено), **0 ошибок Android Lint** (включая строгую проверку `SetTextI18n`).
  - **Тест на реальном устройстве**: Samsung `SM-S948B` (Android 17 / One UI 9) и Google `Pixel 11 Pro XL` (Android 17) — обновление поверх установленной версии без потери данных, уменьшение Release APK на 93% (~3.6 МБ), единый хост оверлеев и мгновенное скрытие на экране блокировки/AOD, E2EE TOFU-синхронизация SMS, SQLite v6 FTS5 и шифрованные бэкапы, все 3 языка + автоопределение и Promoted Live Updates; дополнительно покрыто тестами на OPPO `CPH2797`.
  - **GitHub Actions CI**: автоматический прогон юнит-тестов, сборки Debug и Lint на каждом коммите в `main` и PR.

</details>

---

## 🤝 Участие и лицензия

Будем рады новым Issue и Pull Request! Перед публикацией логов или скриншотов **обязательно удалите реальные тексты уведомлений, коды подтверждения, номера телефонов, адреса почты, имена пользователей, аватары и серийные номера**. Подробнее — в [CONTRIBUTING.md](CONTRIBUTING.md).

Распространяется по лицензии [MIT License](LICENSE) · © 2026 FluidCapsule contributors.
