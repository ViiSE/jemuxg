# TODO: Game Boy (DMG)

## Цель и рамки

Сделать эмулятор Nintendo Game Boy (DMG, оригинальная модель) в
существующей архитектуре `jemuxg`: интерфейсы, `final`-классы, композиция,
без abstract-классов.

Первая цель — играбельный MVP:

- Sharp LR35902 (SM83) на 4,19 МГц: все опкоды, префикс CB, тайминги,
  прерывания, HALT/STOP, HALT bug, DAA;
- память DMG: 8 КБ VRAM, 8 КБ WRAM, 160 байт OAM, 127 байт HRAM,
  echo RAM, I/O-регистры, ROM картриджа;
- таймер DIV/TIMA/TMA/TAC с прерыванием по переполнению;
- PPU: 160×144, 4 оттенка DMG, фон, окно, спрайты 8×8/8×16,
  приоритеты, палитры BGP/OBP0/OBP1, STAT/LYC/VBlank-прерывания,
  OAM DMA;
- APU: 2 pulse-канала (со sweep), wave-канал, noise-канал, frame
  sequencer, микширование в 44,1 кГц;
- ввод joypad через `$FF00`: крестовина, A, B, Start, Select;
- картриджи `.gb` с MBC1, MBC2, MBC3 (включая RTC-регистры) и MBC5;
- загрузка `.gb` из Swing-фронтенда;
- save/restore и F12 debug snapshot, как у NES/Atari/SG-1000/ColecoVision.

Вне MVP (следующие этапы, если понадобятся):

- Game Boy Color (CGB): двойная скорость, VRAM/WRAM-банки, CGB-палитры,
  HDMA, GBC-регистры;
- Super Game Boy (SGB);
- link cable / serial multiplayer;
- печать, камера, аксессуары;
- точная эмуляция режима 3 PPU и редких OAM/STAT quirks;
- постоянные файлы батарейной RAM (`.sav`) и RTC на хосте.

## Статус реализации

DMG-ядро реализовано в пакетах `console/gameboy` (машина, шина,
joypad, картридж/BIOS-слоты, отладчик), `hardware/cpu/lr35902`,
`hardware/video/ppu_dmg`, `hardware/audio/gameboy` и
`hardware/timer/gameboy`. Провайдер зарегистрирован под id `gameboy`,
CLI и Swing-фронтенд поддерживают `.gb`; `.gbc` явно отклоняется.
Загрузочный ROM DMG необязателен (без него используется HLE-состояние
после загрузки); принимается только файл ровно 256 байт, поэтому
`gba_bios.bin` (16 КБ, BIOS GBA) не подходит и отклоняется с понятным
сообщением.

Тесты: `GameBoyFrameworkTests`, `GameBoyMemoryTests`,
`GameBoyCpuTests`, `GameBoyCartridgeTests`, `GameBoyTimerInputTests`,
`GameBoyPpuTests`, `GameBoyApuTests`, `GameBoyStateTests`,
`GameBoyDebuggerTests`, `GameBoyIntegrationTests` и опциональные
`GameBoyRomTests` (ищут `gameboy-roms/tests` или свойство
`-Djemuxg.gameboy.roms`). Проверено на Blargg `cpu_instrs` (Passed all),
`instr_timing` (Passed), `mem_timing` (Passed на экране) и
`halt_bug` (Passed на экране); `oam_bug` и `dmg_sound` проходят не
полностью из-за упрощённых PPU/APU-квирков. Игры Tetris, Super Mario Land
и Kirby's Star Stacker запускаются и рисуют непустой кадр.
## Ключевые константы и допущения

- CPU: Sharp LR35902, тактовая частота 4 194 304 Гц.
- Кадр: 154 строки × 456 точек = 70 224 такта; частота ~59,7275 Гц.
  Видимая область — строки 0–143 (144 строки по 160 пикселей),
  VBlank — строки 144–153.
- PPU dot = T-такту CPU; одна M-команда CPU = 4 T-такта.
- VRAM: 8 КБ, `$8000–$9FFF`; WRAM: 8 КБ, `$C000–$DFFF`;
  echo RAM: `$E000–$FDFF`; OAM: `$FE00–$FE9F` (160 байт);
  запрещённые адреса `$FEA0–$FEFF`.
- HRAM: 127 байт, `$FF80–$FFFE`; I/O: `$FF00–$FF7F`;
  IE: `$FFFF`.
- Векторы прерываний: VBlank `$0040`, STAT `$0048`, Timer `$0050`,
  Serial `$0058`, Joypad `$0060`.
- ROM картриджа обычно `$0000–$7FFF`, переключаемые банки — через MBC.
  Внешняя RAM картриджа — `$A000–$BFFF`.
- Game Boy не Z80: у LR35902 нет `EXX`, `AF'`, `IX/IY`, `I`, `R`, IM-режимов
  и части ED/DD/FD-префиксов, зато есть собственные `LDH`, `LD (C),A`,
  `LD HL,SP+r8`, `ADD SP,r8`, `STOP` и 4-флаговое `AF` (`Z N H C`).
  Существующий Z80-код не переиспользуется как CPU, только как образец
  структуры и тестов.
- Boot ROM DMG (256 байт) не входит в проект. Для MVP используется
  HLE-состояние после загрузки (регистры/PC/SP как у реального DMG после
  boot ROM), а опциональный внешний boot ROM можно добавить через слот 1
  и `--bios`, как у ColecoVision. Это не обязательно для запуска игр.
- Палитра DMG по умолчанию — 4 оттенка зелёного; `framebuffer.idx` хранит
  индекс оттенка 0..3.

## Что переиспользовать

- `ConsoleProvider`, `Console`, `ConsoleInfo`, `ConsoleConfig`,
  `ConsoleRegistry`, `META-INF/services`.
- `Machine`, `StorageSlot`, `MediaKind.CARTRIDGE`.
- `FileMedia`, `ByteArrayMedia`.
- `SwingVideoSink`, `JavaSoundAudioSink`, `SilentAudioSink`,
  `HeadlessVideoSink`.
- `VideoFrame`, `VideoSink`, `AudioSink`.
- `SimpleController`, `SwingKeyboardController` (стрелки → крестовина,
  Z/A/Space → A, X/S → B, Enter → Start, Shift/Backspace → Select),
  `SwingKeyboardPanel` не нужен — корпусных переключателей у DMG нет.
- `ConsoleDebugger`, `DebugSession`, `FileDebugSession`,
  `CpuDebugger`/`CpuRegisters` — если подходят по формату.
- `BinaryStateWriter` / `BinaryStateReader`.
- `Ram`, `Mirror`, `SimpleBus` — где подходят по разрядности.
- `Frontend`: F10-пауза, шаг вперёд/назад, F12-снимок, масштабирование
  окна 3× (160×144 → 480×432).
- `AllTests` — добавить новые тестовые классы в общий прогон.

## Внешние материалы и что нужно от пользователя

Публичные спецификации и тестовые наборы (можно клонировать или
положить локально, в репозиторий ROM не коммитим):

- **Pan Docs** — основная спецификация DMG:
  <https://github.com/gbdev/pandocs> (сайт <https://gbdev.io/pandocs/>).
- **The Cycle-Accurate Game Boy Docs** (TCAGBD) — тайминги PPU/CPU.
- **Game Boy: Complete Technical Reference** (gekkio) — детали CPU/PPU.
- **Blargg test ROMs** — `cpu_instrs`, `instr_timing`, `mem_timing`,
  `dmg_sound`, `halt_bug`, `oam_bug`:
  <https://github.com/retrio/gb-test-roms>.
- **Mooneye Test Suite** — acceptance-тесты CPU/таймеров/прерываний:
  <https://github.com/Gekkio/mooneye-test-suite>.
- **dmg-acid2** — эталонный тест рендеринга BG/Window/спрайтов:
  <https://github.com/Hacktix/dmg-acid2>.
- Опционально для сверки поведения: **SameBoy**
  <https://github.com/LIJI32/SameBoy> и **Mooneye GB**
  <https://github.com/Gekkio/mooneye-gb>.

Что желательно получить от пользователя (если есть):

1. Тестовые ROM-наборы Blargg/Mooneye/dmg-acid2 — положить в
   `roms/gameboy/tests/` или дать пути/репозитории, откуда их взять.
   Без них соответствующая часть тестов будет опциональной и пропускаться,
   как SG-1000/Atari ROM-тесты сейчас.
2. Несколько лицензионных игровых ROM для smoke-проверки (не обязательно,
   но полезно): Tetris, Super Mario Land, The Legend of Zelda: Link's
   Awakening, Kirby's Dream Land, Pokemon Red/Blue (проверка MBC3+RTC),
   Wario Land. Пути можно передать через `-Djemuxg.gameboy.rom=...` или
   положить в `roms/gameboy/`.
3. Ответ, нужен ли **boot ROM** (256 байт `dmg_boot.bin`/`dmg0_rom.bin`)
   для анимации заставки и проверки начального состояния — или достаточно
   HLE-состояния без boot ROM.
4. Ответ, нужна ли в MVP поддержка **RTC MBC3** как реального времени
   (для Pokemon Gold/Silver/Crystal, но это уже GBC) или достаточно
   детерминированных latch/счётчиков, сдвигаемых от кадров/тактов.
5. Нужна ли в перспективе поддержка **Game Boy Color** — от этого зависит,
   закладывать ли сразу CGB-банки VRAM/WRAM и двойную скорость.

## Этап 1. Каркас консоли

- [x] 1.1 Зафиксировать константы и допущения DMG:
  - тактовая частота, 154×456, 160×144, размеры памяти, карта адресов,
    векторы прерываний, порты joypad/PPU/APU/таймера;
  - вынести в `GameBoyConstants` без магических чисел;
  - описать в комментариях отличия DMG от CGB и от Z80.

- [x] 1.2 Создать пакеты и контракты:
  - `console/gameboy`;
  - `console/gameboy/cartridge`;
  - `console/gameboy/debug`;
  - `hardware/cpu/lr35902`;
  - `hardware/video/ppu_dmg`;
  - `hardware/audio/apu_dmg` (или `gameboy/apu`);
  - `hardware/timer/gb_timer`.
  - Добавить `GameBoyProvider`, `GameBoyConsole`, `GameBoyMachine`,
    `GameBoyCartridgeSlot`, `GameBoyCartridge`.
  - Никаких abstract-классов.
  - Пустая машина пока отдаёт чёрный кадр 160×144 и тишину; затем
    подключаются CPU/PPU/APU/таймер.

- [x] 1.3 Зарегистрировать провайдер:
  - id `gameboy`, имя `Nintendo Game Boy (DMG)`;
  - `MediaKind.CARTRIDGE`;
  - `META-INF/services/ru.viise.jemuxg.api.console.ConsoleProvider`;
  - `Main --smoke` запускает консоль без ROM и без исключений.

- [x] 1.4 Фронтенд и CLI:
  - `.gb` → `gameboy`; `.gbc` пока не угадывать (или вести на `gameboy`
    с ошибкой о неподдерживаемом CGB — решить на этапе реализации);
  - `.bin` не угадывать, требовать `--console gameboy`;
  - фильтры `JFileChooser`, `usage()`;
  - слот 0 — картридж; опциональный слот 1 — boot ROM (если решим
    поддержать `--bios` для Game Boy);
  - не ломать `.nes`, `.a26`, `.sg`/`.sc`, `.col`.

- [x] 1.5 Тесты каркаса `GameBoyFrameworkTests`:
  - константы, регистрация провайдера, размеры видео/аудио, слоты;
  - пустой кадр 160×144 и отсутствие исключений;
  - определение `.gb` через `Main.consoleFor`;
  - размер окна 480×432 при 3×.

## Этап 2. CPU Sharp LR35902 (SM83)

- [x] 2.1 Регистровый файл и сброс:
  - `AF`, `BC`, `DE`, `HL`, `SP`, `PC`;
  - флаги только `Z`, `N`, `H`, `C` (младшие 4 бита `F`);
  - HLE-состояние после boot ROM (или загрузка boot ROM и выполнение
    с `PC=0` до записи в `$FF50`);
  - сброс IME, флагов, регистров.

- [x] 2.2 Полный набор инструкций:
  - 8-битные загрузки/арифметика/логика: `LD`, `LDH (n),A`/`A,(n)`,
    `LD (C),A`/`A,(C)`, `INC/DEC`, `ADD/ADC/SUB/SBC/AND/OR/XOR/CP`,
    `ADD HL,rr`, `INC/DEC rr`, `ADD SP,r8`, `LD HL,SP+r8`, `CPL`, `SCF`,
    `CCF`, `DAA`;
  - 16-битные загрузки, `PUSH/POP`, `JP/JR/CALL/RET/RETI/RST`,
    все условия (`NZ/Z/NC/C`);
  - `LD (nn),SP`, `LD SP,HL`, `HALT`, `STOP`, `NOP`, `DI`, `EI`;
  - CB-префикс: `RLC/RRC/RL/RR/SLA/SRA/SWAP/SRL`, `BIT`, `RES`, `SET`;
  - недокументированные/нелегальные коды — предсказуемое поведение
    (HALT/фиксированный такт), как в реальном железе.

- [x] 2.3 Тайминги и поведение:
  - каждый шаг возвращает число T-тактов (4/8/12/16/20/24);
  - M-циклы для обращений к памяти/вводу;
  - `EI` с задержкой на одну инструкцию;
  - `HALT`: остановка до прерывания; `HALT bug` при IME=0 и
    `(IE & IF) != 0`;
  - `STOP` и выход из него;
  - диспетчеризация прерываний: приоритет VBlank > STAT > Timer >
    Serial > Joypad, 20 T-тактов на вход, сброс IME, push PC,
    переход на вектор, `RETI`;
  - `DAA` по всем комбинациям флагов;
  - прерывание по фронту/уровню согласно DMG.

- [x] 2.4 Шина CPU:
  - 64 КБ адресного пространства: ROM, VRAM, внешняя RAM, WRAM,
    echo, OAM, запрещённые адреса, I/O, HRAM, IE;
  - чтение/запись с корректными масками регистров I/O;
  - OAM DMA и его влияние на доступ к памяти;
  - хуки для таймера, PPU, APU, joypad, serial.

- [x] 2.5 Тесты CPU:
  - `Lr35902Tests`: все опкоды/префиксы, флаги, такты, HALT/HALT bug,
    EI-задержка, DAA, прерывания, save/restore регистров;
  - опциональный харнесс `GameBoyCpuRomTests` для Blargg
    `cpu_instrs`/`instr_timing`/`mem_timing` — ROM не в репозитории,
    пропуск при отсутствии файлов;
  - опциональный харнесс Mooneye CPU/instructions.

## Этап 3. Память и I/O

- [x] 3.1 Карта адресов DMG:
  - `$0000–$3FFF` ROM bank 0 (или boot ROM `$0000–$00FF` при загрузке);
  - `$4000–$7FFF` переключаемый ROM bank;
  - `$8000–$9FFF` VRAM 8 КБ;
  - `$A000–$BFFF` внешняя RAM картриджа (если есть);
  - `$C000–$DFFF` WRAM 8 КБ;
  - `$E000–$FDFF` echo RAM (`addr & 0xDFFF`);
  - `$FE00–$FE9F` OAM 160 байт;
  - `$FEA0–$FEFF` запрещённая область (читается как 0x00/0xFF
    согласно выбранной модели, зафиксировать тестами);
  - `$FF00–$FF7F` I/O-регистры;
  - `$FF80–$FFFE` HRAM 127 байт;
  - `$FFFF` IE.

- [x] 3.2 I/O-регистры и маски:
  - joypad `$FF00`, serial `$FF01–$FF02`, timer `$FF04–$FF07`;
  - IF `$FF0F`;
  - APU `$FF10–$FF26`, `$FF30–$FF3F` (wave RAM);
  - PPU/LCD `$FF40–$FF4B` (включая LY, LYC, STAT, DMA, палитры);
  - `$FF50` (disable boot ROM), неиспользуемые биты читаются как 1;
  - поведение записи в read-only регистры.

- [x] 3.3 Тесты памяти `GameBoyMemoryTests`: все границы, зеркала
  echo RAM, VRAM/WRAM/OAM/HRAM, маски I/O, boot ROM overlay.

## Этап 4. Картриджи и MBC

- [x] 4.1 Заголовок и валидация:
  - размер ROM и RAM из `$0148`/`$0149`, тип картриджа `$0147`;
  - чтение заголовка через `Media` без загрузки гигантских образов;
  - поддержка размеров ROM от 32 КБ до 2/4/8 МБ (кратно 16 КБ
    согласно заголовку, допускать образы без точного размера — с
    предупреждением/дополнением);
  - `eject`, пустой слот читает `0xFF`.

- [x] 4.2 MBC1:
  - ROM-банки 5 бит + 2 старших бита режима, банк 0 → 1
    (quirk MBC1);
  - RAM enable `$0000–$1FFF` (значение `0x0A`), выбор RAM-банка;
  - banking mode 0/1 (simple/advanced);
  - RAM 2/8/32 КБ.

- [x] 4.3 MBC2:
  - встроенная RAM 512×4 бит (только младшая тетрада байта);
  - выбор банка и RAM enable через адресные биты;
  - корректная маска адресов внешней RAM.

- [x] 4.4 MBC3:
  - ROM/RAM-банки;
  - RTC-регистры (секунды, минуты, часы, дни, флаги halt/carry);
  - latch по последовательности записей `0x00`/`0x01` в `$6000–$7FFF`;
  - детерминированный источник времени или привязка к хосту —
    зафиксировать решение и покрыть тестами.

- [x] 4.5 MBC5:
  - 9-битный ROM-банк, RAM-банк 4 бита, RAM enable;
  - игнорирование rumble-бита (или зарезервировать).

- [x] 4.6 Общие тесты `GameBoyCartridgeTests`:
  - парсинг заголовка, неверные размеры/типы, MBC1 quirk, MBC2
    полубайты, MBC3 latch, MBC5 банки;
  - `MediaKind.CARTRIDGE` обязателен;
  - save/restore RAM и состояния MBC (позже — в тестах машины).

## Этап 5. Таймер DIV/TIMA и система прерываний

- [x] 5.1 Таймер:
  - внутренний 16-битный счётчик, DIV = старший байт;
  - запись в DIV сбрасывает счётчик;
  - TAC: enable и выбор частоты (4096/262144/65536/16384 Гц);
  - падающий фронт выбранного бита увеличивает TIMA;
  - переполнение TIMA: 4 T-такта reload из TMA, установка IF timer;
  - запись в TIMA в момент переполнения — корректный DMG quirk
    (по возможности по Mooneye).

- [x] 5.2 Контроллер прерываний:
  - IF `$FF0F` (биты 0–4), IE `$FFFF`;
  - приоритет, латчинг, сброс при обслуживании;
  - прерывание joypad по falling edge выбранных линий;
  - прерывания STAT, VBlank, Timer;
  - тесты Mooneye timer/interrupts (опционально).

## Этап 6. PPU DMG

- [x] 6.1 Регистры и режимы:
  - LCDC `$FF40`, STAT `$FF41`, SCY/SCX, LY `$FF44`, LYC `$FF45`,
    DMA `$FF46`, BGP/OBP0/OBP1, WY/WX;
  - LCD enable/disable, сброс счётчиков при выключении;
  - режимы 0/1/2/3 и STAT-прерывания (mode0/1/2, LYC=LY);
  - точная последовательность: OAM scan (~80 точек), pixel transfer
    (~172+), HBlank (~204), строки 0–143, VBlank строки 144–153;
  - счётчик LY, совпадение LYC и флаг в STAT.

- [x] 6.2 Рендеринг:
  - фон: tile map `$9800/$9C00`, tile data `$8000/$8800`,
    SCX/SCY, 8×8 тайлы, палитра BGP;
  - окно: WY/WX, window tile map, внутренний window line counter;
  - спрайты: OAM 40 записей, до 10 спрайтов на строку, 8×8 и 8×16,
    X/Y flip, OBP0/OBP1, приоритет BG/OBJ, прозрачный цвет 0,
    сортировка по X и приоритет по OAM-индексу;
  - DMG 4 оттенка и палитра ARGB (настраиваемая позже);
  - запрещённый доступ к VRAM/OAM в modes 2/3 — по мере сил,
    зафиксировать упрощения;
  - framebuffer indices 0..3 размером 160×144 и ARGB.

- [x] 6.3 OAM DMA:
  - запись в `$FF46` запускает копирование 160 байт из
    `XX00–XX9F` в OAM;
  - длительность DMA (~640 T-тактов) и блокировка доступа CPU к
    OAM/HRAM на время (или упрощённая модель с тестами);
  - корректное поведение при повторном запуске.

- [x] 6.4 Тесты PPU:
  - `GameBoyPpuTests`: палитры, тайлы, скролл, окно, спрайты,
    приоритеты, LIMIT 10 спрайтов, flip, 8×16, STAT/LYC/VBlank;
  - `dmg-acid2` — опциональный эталонный PNG/сравнение кадра
    (ROM не в репозитории);
  - опционально Blargg `oam_bug`/Mooneye PPU-тесты.

## Этап 7. APU DMG

- [x] 7.1 Общая структура:
  - регистры `$FF10–$FF26`, wave RAM `$FF30–$FF3F`;
  - frame sequencer 512 Гц: length 256 Гц, envelope 64 Гц,
    sweep 128 Гц;
  - NR52 power control, сброс регистров при выключении;
  - микширование каналов, master volume NR50, панорама NR51;
  - генерация сэмплов в `AudioSink` на 44,1 кГц через накопление
    тактов CPU; ~738 сэмплов на кадр.

- [x] 7.2 Каналы:
  - pulse 1: duty 12.5/25/50/75%, length, envelope, sweep;
  - pulse 2: duty, length, envelope (без sweep);
  - wave: 32 4-битных сэмпла, length, громкость, чтение/запись
    wave RAM с DMG-quirk;
  - noise: LFSR 15/7 бит, divisor, clock shift, length, envelope.

- [x] 7.3 Тесты APU:
  - `GameBoyApuTests`: длины, огибающие, sweep, wave, noise, NR52,
    микширование, save/restore, количество сэмплов на кадр;
  - опциональный харнесс Blargg `dmg_sound` (01–12) по путям к ROM.

## Этап 8. Ввод joypad

- [x] 8.1 Регистр `$FF00`:
  - биты 4–5 выбирают крестовину (`bit4=0`) или кнопки (`bit5=0`);
  - биты 0–7 (младшие 4) активны низким уровнем;
  - нельзя одновременно выбрать оба набора — активны оба поля
    согласно логике DMG;
  - неиспользуемые биты читаются как 1;
  - joypad-прерывание при переходе выбранной линии в низкий уровень.

- [x] 8.2 Маппинг существующего `Controller`:
  - `UP/DOWN/LEFT/RIGHT` → крестовина;
  - `Button.A` → A, `Button.B` → B;
  - `Button.START` → Start, `Button.SELECT` → Select;
  - новых интерфейсов не требуется; проверить, что `SwingKeyboardController`
    покрывает все кнопки.

- [x] 8.3 Тесты `GameBoyInputTests`: выбор крестовины/кнопок, активный
  низкий уровень, комбинации, joypad IF, сброс/подключение контроллера.

## Этап 9. Машина, save/restore и отладка

- [x] 9.1 `GameBoyMachine`:
  - кадр 70 224 такта, `runFrame()` и `runCycles(int)`;
  - порядок тиков: CPU/таймер/PPU/APU в пределах такта, детерминированно;
  - `connectVideo`, `connectAudio`, `connectController`, `insert/eject`;
  - `videoWidth()=160`, `videoHeight()=144`, `audioSampleRate()=44100`;
  - `reset()` сбрасывает RAM/VRAM/HRAM/OAM/регистры/таймеры/APU/IME
    и не выгружает картридж.

- [x] 9.2 Save/restore:
  - magic/version, CPU, WRAM, VRAM, OAM, HRAM, I/O-регистры,
    PPU-тайминги/режим/LY/флаги, APU-состояние и буферы,
    таймер/DIV, IF/IE/IME, joypad, OAM DMA, MBC-банки и RAM,
    RTC-состояние;
  - идентичность картриджа (имя, размер) с валидацией;
  - восстановление посреди кадра и детерминированное продолжение
    (кадр и звук после restore совпадают).

- [x] 9.3 Отладочный снимок `GameBoyDebugger`:
  - `screenshot.png` 160×144;
  - `framebuffer.argb` (LE, 4 байта/пиксель), `framebuffer.idx`
    (0..3, 1 байт/пиксель);
  - `wram.bin`, `vram.bin`, `oam.bin`, `hram.bin`, `cart-ram.bin`;
  - `registers.txt`: CPU (PC/SP/AF/BC/DE/HL, флаги, IME/HALT),
    PPU (LCDC/STAT/LY/LYC/mode), таймер (DIV/TIMA/TMA/TAC),
    APU-регистры, MBC-банки, размеры и имя картриджа;
  - `hashes.txt` SHA-256, `meta.json` (console=`gameboy`, ROM, frame,
    размеры, MBC, размеры ROM/RAM);
  - `GameBoyDebugSnapshot` с копиями массивов.

- [x] 9.4 Тесты save/restore и отладчика:
  - `GameBoyStateTests`: середина кадра, детерминированное продолжение,
    проверка несовпадения картриджа;
  - `GameBoyDebuggerTests`: состав файлов, размеры, содержимое
    registers/meta, эталонный framebuffer.

## Этап 10. Интеграция, тестовые ROM и фронтенд

- [x] 10.1 Синтетические интеграционные тесты:
  - ROM, который инициализирует VRAM/палитру, пишет в WRAM, настраивает
    таймер и обрабатывает VBlank-прерывание;
  - проверка кадра, звука, таймера, NMI/IF, OAM DMA.

- [x] 10.2 Опциональные ROM-харнессы:
  - `GameBoyRomTests` — Blargg/Mooneye/dmg-acid2/игры, пути через
    `roms/gameboy` или `-Djemuxg.gameboy.rom=...`;
  - при отсутствии ROM тест печатает `skipped` и не падает;
  - не коммитить ROM и эталонные коммерческие скриншоты.

- [x] 10.3 Frontend/CLI:
  - `Main.consoleFor`: `.gb` → `gameboy`;
  - `chooseRom()`, `usage()`, `--smoke` (в списке консолей);
  - окно 480×432 (3×), корректное масштабирование;
  - опционально `--bios` для boot ROM, если решим поддержать;
  - проверить, что старые консоли и их тесты не затронуты.

- [x] 10.4 Обновить документацию:
  - `README.md`: запуск `.gb`, управление, ограничения, тесты;
  - `ROADMAP.md`: отметить этап Game Boy;
  - этот файл `todos/TODO-GAMEBOY.md` — актуализировать статусы.

- [x] 10.5 Финальная проверка:
  - `mvn test` (весь `AllTests`) и `Main --smoke`;
  - ручной запуск Tetris/Super Mario Land и др. при наличии ROM;
  - проверить отсутствие регрессий NES/Atari 2600/SG-1000/ColecoVision.

## Порядок работ и критерии готовности MVP

Рекомендуемый порядок:

1. Каркас + CPU LR35902 (без него не проверить остальное).
2. Память/таймер/прерывания + минимальный картридж без MBC.
3. PPU с рендерингом BG и VBlank.
4. Joypad + простой ROM-запуск (Tetris-подобный синтетический ROM).
5. MBC1/2/3/5.
6. APU.
7. Save/restore и debugger.
8. ROM-тесты, dmg-acid2, фронтенд и документация.

MVP готов, когда:

- синтетический ROM проходит кадр и рисует 160×144 с 4 оттенками;
- Blargg `cpu_instrs` и базовые Mooneye acceptance-тесты проходят
  (если ROM предоставлены);
- dmg-acid2 даёт эталонное изображение (если ROM предоставлен);
- MBC1/2/3/5 покрыты юнит-тестами, RAM и банки сохраняются в state;
- save/restore восстанавливает игру посреди кадра без расхождений;
- F12 пишет полный отладочный набор, F10/шаг по кадрам работают;
- `mvn test` и `Main --smoke` зелёные, старые консоли не сломаны.
