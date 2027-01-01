# TODO: Sega Master System (SMS)

## Цель и рамки

Сделать эмулятор Sega Master System (SMS) в существующей архитектуре
`jemuxg`: интерфейсы, `final`-классы, композиция, без abstract-классов.
Использовать уже готовые Z80 и SN76489 из SG-1000, а VDP SMS (315-5124,
mode 4) написать отдельно. Game Gear планируется отдельным этапом позже,
архитектуру заложить с возможностью обрезать кадр до 160×144.

Первый этап — играбельный SMS (NTSC, export-модель):

- провайдер `mastersystem`, расширения `.sms`/`.sc`/`.sg` (для `.sg`/`.sc`
  и `.bin` — по расширению/через `--console`), картриджи `.sms`/`.bin`;
- Z80 на 3,58 МГц, VDP Sega 315-5124 mode 4: 256×192, 16 КБ VRAM,
  32 байта CRAM (16 цветов из 64), фон/окно-скролл, 64 спрайта,
  VBlank IRQ и line IRQ, статусные флаги;
- PSG SN76489 (3 тона + шум) — переиспользовать `Sn76489`;
- 8 КБ RAM, Sega mapper (16 КБ банки), батарейная RAM в save/restore;
- два контроллера (крестовина + 2 кнопки), порты `$DC/$DD`, Pause → NMI;
- необязательный BIOS 8 КБ и HLE-загрузка без BIOS;
- save/restore и F12 debug snapshot, как у остальных консолей.

Вне первого этапа (следующие шаги):

- Game Gear (160×144, другой экран/звук, стартовый экран — отдельный
  TODO/этап);
- PAL/SECAM, переключение 50/60 Гц;
- FM Sound Unit (YM2413) — опционально позже;
- Codemasters mapper, Korean-мапперы, SG-1000-совместимые картриджи;
- light gun (Light Phaser), paddle/Sports Pad, 3D-очки;
- постоянные `.sav` и внешние сохранения;
- точные тайминги VDP/DMA-конфликтов и редкие VDP-quirks.

## Статус реализации

Реализовано в `console/mastersystem` (`MasterSystemProvider`, `Console`,
`Machine`, `Bus`, `cartridge`, `bios`, `debug`) и
`hardware/video/vdp_sms/SmsVdp`. Поддерживаются Z80 (готовый из SG-1000),
VDP SMS Mode 4 (256x192, 16 КБ VRAM, 32 байта CRAM, 2 палитры по 16 цветов,
name table 32x28, 4bpp-тайлы, скролл, маска левой колонки, спрайты 64/8 на
строку 8x8/8x16 с overflow/collision/приоритетом), VBlank и line IRQ,
PSG SN76489, Sega mapper (`$FFFC-$FFFF`, 16-КБ банки, 2x8 КБ RAM),
BIOS 8 КБ с overlay через порт `$3E` и HLE без BIOS, два контроллера
(`$DC/$DD`), Pause -> NMI (`PanelSwitch.PAUSE`, клавиша `P`),
save/restore и F12-отладчик.

BIOS `bios/Japanese SMS BIOS v2.1 (J) [!].sms` (8192 байта)
подхватывается автоматически вместе с `bios/sms_bios.bin` /
`bios/bios.sms`. ROM с 512-байтным copier-заголовком (например, OutRun)
поддерживаются. Исправлена фоновая таблица шаблонов Mode 4: она всегда
начинается с `$0000` (R4 в Mode 4 не задаёт базу). Прокрутка VDP работает
в Sega-направлении (X вычитается, Y прибавляется), а маскируемая левая
колонка (R0 bit5) автоматически обрезается при выводе кадра во фронтенд.

Тесты: `MasterSystemFrameworkTests`, `MasterSystemMemoryTests`,
`MasterSystemVdpTests`, `MasterSystemInputTests`,
`MasterSystemStateTests` и опциональные `MasterSystemRomTests`.
Проверено на OutRun, Phantasy Star, Sonic the Hedgehog, Streets of Rage и
SMSTestSuite. `mvn test` проходит полностью.

Известные ограничения: TMS-режимы 0-3, PAL/SECAM, FM YM2413, light gun,
Codemasters mapper и Game Gear пока не эмулируются; точные тайминги VDP
упрощены; регион/модель в SMSTestSuite определяется не полностью верно.

## Что уже готово и переиспользуется

- `hardware/cpu/z80/Z80` — полный Z80 с прерываниями (IRQ и NMI) и
  save/restore; SMS использует IRQ от VDP (вектор `$0038`) и NMI от
  Pause (вектор `$0066`).
- `hardware/audio/sn76489/Sn76489` — PSG SMS (те же 3 тона + шум,
  15-битный LFSR, громкость); нужен только маппинг порта и вывод 44,1 кГц.
- `hardware/video/tms9918/Tms9918` — основа для TMS-режимов 0–3
  (обратная совместимость с SG-1000), но **не** mode 4.
- `console/sg1000/*` — образец машины, шины, картриджей, контроллеров,
  отладчика и тестов.
- `console/gameboy/*`, `console/gameboycolor/*` — образцы save/restore
  с валидацией слотов, банков памяти и отладчика.
- `ConsoleProvider`/`Console`/`Machine`/`Stateful`, `FileMedia`,
  `BinaryStateWriter`/`Reader`, `SwingVideoSink`, `JavaSoundAudioSink`,
  `SwingKeyboardController`, `SwingKeyboardPanel`, `AllTests`.

## Ключевые технические отличия SMS

### CPU, память, прерывания

- Z80A на 3 579 545 Гц (NTSC); кадр 262 строки по 228 CPU-тактов,
  59 736 тактов/кадр; строка VDP — 342 точки.
- RAM: 8 КБ (`$C000–$DFFF`, зеркала по документации). Картридж:
  слоты `$0000–$3FFF`, `$4000–$7FFF`, `$8000–$BFFF`; `$C000–$FFFF`
  отдаётся RAM/фиксированному банку и регистрам маппера.
- Sega mapper: регистры `$FFFC–$FFFF` — управление RAM и номера
  16-КБ банков для слотов; последний/фиксированный банк и маскирование
  банков проверить по SMS Power. Батарейная RAM (обычно 8 КБ) включается
  маппером и сохраняется в save/restore.
- Заголовок картриджа: `TMR SEGA` по смещению `$7FF0`/`$3FF0`/`$1FF0`
  в зависимости от размера; оттуда же размер ROM, контрольная сумма,
  регион. Валидацию размера сделать по фактическому размеру ROM (8 КБ –
  4 МБ, кратно 8/16 КБ) с понятными ошибками.
- Прерывания: VDP VBlank/line → Z80 IRQ (`$0038`, IM1), Pause →
  Z80 NMI (`$0066`). Регистр маски/режима прерываний VDP (R1 bit5
  IE, R0 bit6/bit5? сверить), статусные флаги.

### VDP Sega 315-5124 (mode 4)

- 16 КБ VRAM, 32 байта CRAM (2 палитры × 16 цветов), 64 цвета
  (по 2 бита на R/G/B). Формат цвета SMS — `--BBGGRR` (младшие 2 бита
  красный, затем зелёный, старшие 2 синий); преобразование в ARGB.
- Порты: `$BE` — данные, `$BF` — управление/статус (зеркала
  `$80–$BF`); control word задаёт адрес VRAM/CRAM и регистр; чтение
  статуса сбрасывает VBlank/line флаги; data-порт читает/пишет VRAM и
  CRAM с автоинкрементом адреса.
- Регистры R0–R10: режим/спрайты/прерывания, display enable,
  name table base (R2), color table base (R3), pattern base (R4),
  sprite attribute table (R5), sprite pattern base (R6), overscan/backdrop
  (R7), scroll X (R8), scroll Y (R9), line counter compare (R10).
- Mode 4: 256×192, name table 32×28 двухбайтовых записей (tile index,
  flip X/Y, палитра 0/1, priority над спрайтами), 4bpp тайлы 8×8,
  scroll X/Y, маска левой колонки/строки по R0, overscan-цвет R7.
- Спрайты: до 64 в SAT (4 байта на спрайт), до 8 на строку, 8×8 или
  8×16 (R1), zoom (R0), flip X/Y, выбор палитры, приоритет, прозрачность
  цвета 0, флаги overflow (5-й спрайт) и collision в статусе.
- Line interrupt: счётчик строки сравнивается с R10; флаг в статусе и
  IRQ; сброс/поведение счётчика проверить по документации.
- TMS-режимы 0–3 (совместимость с SG-1000) — отдельный необязательный
  этап после mode 4; можно переиспользовать `Tms9918` с учётом CRAM/портов
  SMS.
- Тайминги: 342 точки/строку, 262 строки, 228 CPU-тактов/строку;
  VBlank на строке 192; отдавать кадр 256×192 (позже для Game Gear —
  обрезка до 160×144).

### Ввод и порты

- `$3E` (write) — memory control (BIOS overlay, cart RAM enable и др.),
  `$3F` (write/read) — I/O port control (TH/TR для портов A/B);
  точные биты сверить по SMS Power.
- PSG: запись в порт `$7E`/`$7F` (проверить зеркала), как SN76489.
- VDP: `$BE/$BF` с зеркалами `$80–$BF`.
- Контроллеры: порт A `$DC`, порт B `$DD` (с зеркалами `$C0–$FF`),
  активный низкий уровень: Up/Down/Left/Right/Button1/Button2;
  чтение с учётом TH/TR из `$3F`. Поддержать `SimpleController` и
  существующие кнопки `Button`.
- Pause — отдельная кнопка консоли → NMI; добавить `PanelSwitch.PAUSE`
  (аддитивно) и клавишу в `SwingKeyboardPanel` (например, `P`), не
  ломая NES/Atari/SG-1000/ColecoVision.
- Reset — через панель/F2 (как у SG-1000).
- BIOS: необязательный ROM 8 КБ (`bios/sms_bios.bin` / `bios.sms`);
  при отсутствии — HLE-загрузка картриджа с `$0000`. При наличии —
  отображать BIOS на `$0000–$1FFF` и отключать/переключать через
  memory control `$3E`. BIOS нужен не всем играм, но полезен для
  совместимости и встроенной игры/тестов.

### Звук

- SN76489 уже готов; PSG работает как в SG-1000. Вывод 44,1 кГц, моно.
- Проверить громкость/микширование и save/restore PSG.

## Архитектурные решения

- Новый провайдер: id `mastersystem`, name `Sega Master System`,
  `MediaKind.CARTRIDGE`; регистрация в
  `META-INF/services/ru.viise.jemuxg.api.console.ConsoleProvider`.
- Пакеты:
  - `console/mastersystem` — `MasterSystemConstants`,
    `MasterSystemBus`, `MasterSystemMachine`, `MasterSystemConsole`,
    `MasterSystemProvider`;
  - `console/mastersystem/cartridge` — `MasterSystemCartridge`,
    `MasterSystemCartridgeSlot`, `SegaMapper` (или композиция);
  - `console/mastersystem/bios` — `MasterSystemBios`,
    `MasterSystemBiosSlot`;
  - `console/mastersystem/debug` — `MasterSystemDebugSnapshot`,
    `MasterSystemDebugger`;
  - `hardware/video/vdp_sms` — `SmsVdp` (mode 4 + CRAM + спрайты),
    при необходимости отдельный TMS-совместимый путь.
- Общие изменения API делать аддитивно: `PanelSwitch.PAUSE`,
  маппинг клавиши паузы, при необходимости хуки VDP в Z80. DMG/CGB/
  SG-1000/Atari/NES-тесты не должны сломаться.
- Save/restore: magic/version, CPU, 8 КБ RAM, 16 КБ VRAM, 32 байта
  CRAM, регистры и статус VDP, позиция в кадре, PSG, маппер и RAM
  картриджа, BIOS/картридж по имени/размеру.

## Этап 1. Каркас, CLI, BIOS/HLE

- [x] 1.1 `MasterSystemConstants`: 3 579 545 Гц, 262×228, 256×192,
  VRAM 16 КБ, CRAM 32 байта, RAM 8 КБ, BIOS 8 КБ.
- [x] 1.2 `MasterSystemProvider`/`Console`/`Machine`, слоты 0 (картридж)
  и 1 (BIOS), 2 порта контроллеров, видео 256×192, звук 44 100 Гц.
- [x] 1.3 `Main.consoleFor`: `.sms` → `mastersystem`; `.bin` — через
  `--console mastersystem`; обновить фильтры/usage.
- [x] 1.4 `Frontend`: выбор/автопоиск BIOS 8 КБ (`--bios`,
  `sms_bios.bin`, `bios.sms`), HLE-загрузка без BIOS, окно 768×576.
- [x] 1.5 HLE-состояние (PC=`$0000`, SP=`$FFFE`, регистры, VDP, RAM).
- [x] 1.6 `MasterSystemFrameworkTests`: registry, слоты, размеры,
  валидация картриджей/BIOS, `.sms`-детект, пустой кадр.

## Этап 2. Шина, память, Sega mapper, картриджи

- [x] 2.1 Карта памяти: ROM-слоты, RAM 8 КБ и зеркала, порты, BIOS.
- [x] 2.2 Заголовок `TMR SEGA`, размеры/контрольная сумма/регион,
  валидация ROM (8 КБ–4 МБ).
- [x] 2.3 Sega mapper: `$FFFC–$FFFF`, переключение 16-КБ банков,
  включение/маскирование RAM, поведение последнего банка.
- [x] 2.4 Батарейная RAM 8 КБ (и больше при необходимости) + save/restore.
- [x] 2.5 Тесты `MasterSystemCartridgeTests`: ROM-only, Sega mapper,
  банки, RAM enable, невалидные размеры/типы.
- [x] 2.6 Опционально позже: Codemasters mapper и SG-1000-картриджи.

## Этап 3. VDP SMS: порты, регистры, CRAM, тайминги

- [x] 3.1 Порты `$BE/$BF`, control word, latch, автоинкремент,
  регистры R0–R10, статусный регистр и сброс флагов.
- [x] 3.2 VRAM 16 КБ и CRAM 32 байта: доступ по control word,
  формат `--BBGGRR` → ARGB.
- [x] 3.3 Тайминги: 342 точки × 262 строки, 228 CPU-тактов/строку,
  VBlank на 192-й строке, VDP IRQ (Z80 IRQ), счётчик/сравнение R10.
- [x] 3.4 Оверскан/backdrop R7, маска левой колонки/строки.
- [x] 3.5 Тесты `MasterSystemVdpTests`: порты, CRAM, регистры, IRQ,
  тайминги.

## Этап 4. VDP mode 4: фон, спрайты, рендер

- [x] 4.1 Name table 32×28: tile index, flip X/Y, палитра, priority;
  4bpp тайлы, scroll X/Y.
- [x] 4.2 Спрайты: SAT 64 записи, лимит 8 на строку, 8×8/8×16, zoom,
  flips, палитра, приоритет, прозрачность, overflow/collision.
- [x] 4.3 Рендер кадра 256×192 в ARGB + индексный framebuffer для
  отладки; подтвердить палитру/цвета на тестовых программах.
- [x] 4.4 Тесты `MasterSystemPpuTests`: фон, скролл, палитры, спрайты,
  флаги, line IRQ, маски/оверскан.
- [x] 4.5 TMS-режимы 0–3 (опционально, для совместимости с SG-1000).

## Этап 5. Ввод, порты, BIOS, Panel Pause

- [x] 5.1 Порты `$3E/$3F`, `$7E/$7F`, `$DC/$DD` и зеркала.
- [x] 5.2 Контроллеры: 2 порта, активный низкий уровень, TH/TR.
- [x] 5.3 `PanelSwitch.PAUSE` + клавиша в Swing, NMI по нажатию Pause.
- [x] 5.4 BIOS-слот 8 КБ, memory control/`$3E`, переключение overlay.
- [x] 5.5 Тесты `MasterSystemInputTests`.

## Этап 6. Звук

- [x] 6.1 Подключить `Sn76489` к порту PSG SMS, 44,1 кГц, моно.
- [x] 6.2 Проверить громкость/микширование, save/restore PSG.
- [x] 6.3 Тесты `MasterSystemAudioTests`.

## Этап 7. Машина, save/restore, отладчик

- [x] 7.1 `MasterSystemMachine`: `runFrame`, `runCycles`, слоты,
  контроллеры, панель, видео/аудио.
- [x] 7.2 Save/restore: CPU, RAM, VRAM, CRAM, VDP, PSG, маппер/RAM,
  позиция в кадре, BIOS/картридж по имени/размеру.
- [x] 7.3 `MasterSystemDebugSnapshot`/`Debugger`: screenshot.png,
  framebuffer.argb/idx, ram.bin, vram.bin, cram.bin, registers.txt
  (Z80, VDP, PSG, маппер, BIOS/картридж), hashes.txt, meta.json.
- [x] 7.4 Тесты `MasterSystemStateTests`, `MasterSystemDebuggerTests`,
  `MasterSystemIntegrationTests`.

## Этап 8. ROM-тесты, фронтенд, документация

- [x] 8.1 `MasterSystemRomTests`: реальные `.sms`-игры из `sms-roms`
  (если есть), smoke-проверка кадров/ввода/save.
- [x] 8.2 Обновить `README.md`, `ROADMAP.md`, добавить статус в
  `TODO-MASTER-SYSTEM.md`.
- [x] 8.3 Проверить `--smoke` и все существующие тесты (`AllTests`).

## Что подготовить для реализации

1. **Игры SMS** (локально, в git не коммитим). Положить в
   `sms-roms/` или `roms/mastersystem/`; подойдут `.sms` или `.bin`.
   Минимальный набор для проверки разных возможностей:
   - **Alex Kidd in Miracle World** — базовый платформер, VDP/скролл;
   - **Sonic the Hedgehog** (8-bit) — скролл, спрайты, Sega mapper;
   - **Wonder Boy III: The Dragon's Trap** — крупная игра, переключение
     банков;
   - **Phantasy Star** — большой ROM, RAM/маппер, сохранения;
   - **Streets of Rage** / **Shinobi** / **Golden Axe** — боевики,
     спрайты/IRQ;
   - **R-Type** или **OutRun** — скролл и тайминги;
   - **Castle of Illusion** / **Land of Illusion** — ещё один набор
     кода/графики;
   - **Psycho Fox**, **Zillion**, **Master of Darkness** — по желанию.
   Для начала достаточно 5–8 игр; если есть игры с батарейной RAM
   (Phantasy Star и др.) — особенно полезно.

2. **Тестовые/diagnostic ROM** (опционально, в `sms-roms/tests/`):
   - SMS Test Suite / VDP-тесты / 240p Test Suite (SMS) — если найдёте;
   - любые homebrew `.sms`, проверяющие VDP mode 4, спрайты, line IRQ,
     PSG и маппер;
   - существующие SG-1000 ROM из `roms/sg1000` пригодятся позже для
     проверки TMS-режимов 0–3 (не обязательны для mode 4).

3. **BIOS (необязательно)**: файл ровно **8 КБ** (обычно
   `sms_bios.bin` или `bios.sms`), положить в `bios/`. Для запуска
   большинства игр BIOS не обязателен — будет HLE-загрузка с `$0000`;
   BIOS нужен для проверки совместимости/встроенной игры. Файлы других
   размеров (в том числе `gba_bios.bin`, BIOS ColecoVision) не подходят.

Не нужно готовить: `.sav`, ссылки на скачивание, light gun / 3D-очки,
FM-модуль YM2413, игры Game Gear (для них будет отдельный этап).

## Критерии готовности

- `.sms` запускается из `Main`/`Frontend` без ручной настройки консоли;
  `.bin` запускается через `--console mastersystem`.
- Работают: VDP mode 4 (фон, скролл, спрайты, палитры, VBlank/line IRQ),
  Sega mapper и RAM, контроллеры, Pause NMI, PSG, save/restore, F12.
- BIOS опционален; неверный размер отклоняется с понятным сообщением.
- `mvn test` проходит, включая новые тесты и smoke на доступных ROM.
