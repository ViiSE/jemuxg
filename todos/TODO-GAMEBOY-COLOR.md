# TODO: Game Boy Color (CGB)

## Цель и рамки

Сделать эмулятор Nintendo Game Boy Color (CGB) в существующей архитектуре
`jemuxg`: интерфейсы, `final`-классы, композиция, без abstract-классов.
DMG-эмулятор (`gameboy`) уже готов и не должен сломаться.

Первый этап — играбельный CGB:

- режим CGB с раздельным провайдером `gameboycolor` и расширением `.gbc`;
- Sharp LR35902 на 4,19 МГц и режим двойной скорости (8,39 МГц);
- память CGB: VRAM 16 КБ (2 банка), WRAM 32 КБ (8 банков), OAM, HRAM,
  echo RAM, I/O-регистры CGB;
- PPU CGB: 160×144, 15-битные палитры BGR555, 8 фоновых и 8 спрайтовых
  палитр, атрибуты тайлов/спрайтов, два банка VRAM, приоритет BG-to-OAM,
  STAT/LYC/VBlank, OAM DMA, HDMA/GDMA;
- APU CGB: те же 4 канала плюс CGB-особенности и регистры PCM12/PCM34;
- таймер и прерывания с учётом двойной скорости;
- картриджи `.gbc`: CGB-флаг в заголовке, MBC1, MBC2, MBC3/MBC30 с RTC,
  MBC5, батарейная RAM в save/restore;
- HLE-состояние после загрузки без boot ROM и опциональный CGB boot ROM;
- save/restore и F12 debug snapshot, как у остальных консолей.

Вне первого этапа:

- SGB (Super Game Boy) и его палитры/команды;
- инфракрасный порт (только заглушка регистров);
- link cable / многопользовательский режим;
- камера, принтер, tilt-датчик (Kirby Tilt 'n' Tumble), rumble;
- точная эмуляция всех CGB PPU/APU quirks (регистры FF72-FF77 и т.п.);
- постоянные `.sav`-файлы и RTC на хосте.

## Статус реализации

Реализовано в `console/gameboycolor` (`GameBoyColorProvider`,
`Console`, `Machine`, `DebugSnapshot`/`Debugger`),
`hardware/video/ppu_dmg/GameBoyPpu` в режиме `colorMode`,
`console/gameboy/GameBoyBus` в CGB-режиме (банки WRAM/VRAM, HDMA/GDMA,
KEY0/KEY1, двойная скорость) и общих `GameBoyCartridge`/`GameBoyApu`.
CGB boot ROM `bios/cgb_boot.bin` (2304 байта) поддерживается;
`gba_bios.bin` и DMG- boot ROM отклоняются. CLI/фронтенд определяют
`.gbc` как `gameboycolor`.

Исправлена также ошибка MBC3/MBC2: банк 0 теперь остаётся на
`-` (из-за неё Pokémon Crystal не проходил проверку логотипа
boot ROM).

Тесты: `GameBoyColorFrameworkTests`, `GameBoyColorMemoryTests`,
`GameBoyColorPpuTests`, `GameBoyColorStateTests` и опциональные
`GameBoyColorRomTests` (реальные ROM из `gbc-roms` при наличии
`bios/cgb_boot.bin`). Проверено на Zelda: Link's Awakening DX,
Pokémon Crystal, Super Mario Bros. Deluxe, Tetris DX, Wario Land 3.
`mvn test` проходит полностью.

Известные ограничения: SGB/IR/link/камера/принтер/tilt/rumble не
эмулируются; PPU/APU упрощены; нет постоянных `.sav`.
## Что уже готово и переиспользуется

- `hardware/cpu/lr35902/Lr35902` — процессор SM83: команды, CB, флаги,
  HALT/HALT bug, прерывания. Для CGB нужно добавить поддержку STOP и
  переключения скорости через шину, не ломая DMG.
- `hardware/audio/gameboy/GameBoyApu` — 4 канала, микширование 44,1 кГц,
  envelope/sweep/length, live-обновление частоты, DC-фильтр, save/restore.
- `console/gameboy/cartridge/GameBoyCartridge` — ROM-only, MBC1/2/3/5,
  RTC MBC3, внешняя RAM, save/restore; расширяется для CGB-флагов и MBC30.
- `console/gameboy/GameBoyBus` — карта памяти, I/O, DMA, serial, таймеры;
  логику CGB удобнее вынести в отдельную шину, чтобы не усложнять DMG.
- `console/gameboy/GameBoyMachine`, `GameBoyConsole`, `GameBoyProvider`,
  `debug/GameBoyDebugger` — образцы структуры машины/провайдера/отладчика.
- `GameBoyJoypad`, `GameBoyTimer`, `media`/`storage` API, Swing-фронтенд,
  `StateWriter`/`StateReader`, `SwingVideoSink`, `JavaSoundAudioSink`.
- `GameBoyTestSupport` и стиль тестов `main(args)` + `check(condition, msg)`.

## Ключевые отличия CGB от DMG

### Память и банки

- VRAM: 16 КБ, два банка по 8 КБ. Банк выбирается регистром `VBK`
  (`FF4F`, бит 0). Банк 0 — обычные тайлы/карты, банк 1 — атрибуты
  карт BG/Window и альтернативные тайлы.
- WRAM: 32 КБ, восемь банков по 4 КБ. `SVBK` (`FF70`, биты 0-2) выбирает
  банк для `$D000-$DFFF`; `$C000-$CFFF` всегда банк 0; значение 0 в
  `SVBK` означает банк 1. Echo RAM зеркалит выбранные банки.
- OAM: 160 байт, не банкуется. В CGB атрибуты спрайтов используют
  биты 0-2 как номер палитры OBJ (0-7), бит 3 — банк VRAM тайла,
  бит 5 — X-flip, бит 6 — Y-flip, бит 7 — приоритет OBJ над BG.
- Регистры палитр: `BCPS/BGPI` (`FF68`) и `BCPD/BGPD` (`FF69`) —
  64 байта BG-палитр (8 палитр × 4 цвета × 2 байта); `OCPS/OAM?`
  (`FF6A`) и `OCPD` (`FF6B`) — 64 байта OBJ-палитр. Бит 7 индексного
  регистра — автоинкремент. Цвет — 15-битный BGR555 (младшие 5 бит R,
  следующие 5 G, старшие 5 B).

### Регистры CGB

- `FF4C KEY0` — режим совместимости/загрузки (устанавливается boot ROM).
- `FF4D KEY1` — бит 7: текущая скорость (1 — двойная), бит 0: запрос
  переключения скорости (затем STOP).
- `FF4F VBK` — банк VRAM.
- `FF50` — отключение boot ROM (уже есть в DMG-шине).
- `FF51-FF55 HDMA1-5` — GDMA/HDMA: источник, приёмник (VRAM), длина и
  управление; чтение статуса — активность и остаток блоков.
- `FF56 RP` — инфракрасный порт (заглушка).
- `FF68-FF6B` — палитры BG/OBJ.
- `FF70 SVBK` — банк WRAM.
- `FF72-FF77` — недокументированные/CGB-регистры, включая `PCM12`
  (`FF76`) и `PCM34` (`FF77`) — текущие значения выходов каналов 1/2 и
  3/4 (по 4 бита на канал).
- `FF6C` — `OPRI` (приоритет OBJ в DMG-режиме) — минимум заглушка.

### Процессор и скорость

- В обычном режиме CPU тактируется 4 194 304 Гц, PPU и APU — в реальном
  времени.
- В двойной скорости CPU выполняет такты в 2 раза быстрее (8 388 608 Гц
  эквивалент): кадр PPU занимает вдвое меньше CPU-тактов (35 112 вместо
  70 224), а PPU/APU должны получать половину CPU-тактов, чтобы остаться
  в реальном времени. Таймер/DIV и последовательный порт требуют сверки
  по Pan Docs (в CGB double speed DIV/TIMA ускоряются относительно
  реального времени).
- `STOP` (`0x10`) на CGB с подготовленным `KEY1` переключает скорость;
  без подготовки — переводит систему в останов. Нужен хук процессора в
  шину, при этом на DMG поведение STOP остаётся прежним.

### PPU CGB

- 8 BG-палитр и 8 OBJ-палитр, цвет берётся из palette RAM.
- Атрибуты карты BG/Window (VRAM bank 1): биты 0-2 — палитра BG,
  бит 3 — банк VRAM тайла, бит 5 — X-flip, бит 6 — Y-flip,
  бит 7 — приоритет BG над OBJ (BG-to-OAM priority).
- Атрибуты OAM (CGB): биты 0-2 — палитра OBJ, бит 3 — банк VRAM,
  бит 5 — X-flip, бит 6 — Y-flip, бит 7 — приоритет OBJ над BG.
- Спрайты 8×8/8×16, до 10 спрайтов на строку, сортировка по X и OAM,
  прозрачность цвета 0 OBJ, приоритет BG-to-OAM.
- `LCDC` в CGB: бит 0 — BG/Window enable, бит 1 — OBJ enable, бит 2 —
  размер OBJ, бит 3 — карта BG, бит 4 — данные тайлов, бит 5 — окно,
  бит 6 — карта окна, бит 7 — LCD enable.
- Режимы PPU и прерывания VBlank/STAT/LYC сохраняются; тайминги mode 3
  можно оставить упрощёнными, как в DMG-ядре, но проверить, что
  HDMA/GDMA и палитры не ломают кадр.
- Выход — ARGB по таблице преобразования BGR555 → RGB888; для отладки
  полезно хранить и индекс/палитровый цвет.

### Картриджи CGB

- Заголовок `0x0143` (CGB flag): `0x80` — CGB-совместимый (может идти и
  на DMG), `0xC0` — только CGB. Для `.gbc` принимаем оба варианта;
  CGB-only картридж на DMG-консоли должен отклоняться с понятным текстом.
- MBC1/MBC2/MBC3 (RTC)/MBC5 уже есть; для CGB проверить MBC30 (MBC3 с
  RAM до 64 КБ / 8 банков, встречается в японском Pokémon Crystal) и
  корректную работу 9-битного ROM-банкинга MBC5 на ROM до 8 МБ.
- Внешняя RAM и RTC входят в save/restore; на первом этапе без `.sav`.

### APU CGB

- Каналы и микширование общие с DMG; добавить чтение `PCM12/PCM34` и
  проверить отличия CGB от DMG (поведение wave RAM, точные тайминги
  frame sequencer/envelope/sweep/length). Основной ориентир — Blargg
  `cgb_sound.gb`.

## Архитектурные решения

- Новый провайдер: id `gameboycolor`, name `Nintendo Game Boy Color`,
  media kind `CARTRIDGE`; регистрация в
  `META-INF/services/ru.viise.jemuxg.api.console.ConsoleProvider`.
- Пакеты:
  - `console/gameboycolor` — `GameBoyColorConstants`, `GameBoyColorBus`,
    `GameBoyColorMachine`, `GameBoyColorConsole`, `GameBoyColorProvider`,
    `GameBoyColorJoypad` (если понадобится отличие);
  - `console/gameboycolor/cartridge` — `GameBoyColorCartridge`,
    `GameBoyColorCartridgeSlot` (или расширение/композиция существующих
    классов без изменения поведения DMG);
  - `console/gameboycolor/bios` — `GameBoyColorBios` (CGB boot ROM),
    `GameBoyColorBiosSlot`;
  - `console/gameboycolor/debug` — `GameBoyColorDebugSnapshot`,
    `GameBoyColorDebugger`;
  - `hardware/video/ppu_cgb/GameBoyColorPpu` — отдельный PPU CGB на базе
    идей `GameBoyPpu`, чтобы не рисковать регрессией DMG;
  - `hardware/audio/gameboycolor/GameBoyColorApu` или параметризация
    `GameBoyApu` режимом CGB (решить по объёму отличий; API должен
    сохранить DMG-тесты).
- DMG-классы не ломать: общие изменения (STOP-хук в `Lr35902`, флаги
  заголовка в `GameBoyCartridge`, при необходимости CGB-режим APU)
  делать аддитивно и покрывать тестами DMG + CGB.
- `GameBoyColorMachine` хранит позицию в кадре в CPU-тактах с учётом
  скорости, все CGB-регистры, банки, palette RAM, HDMA-состояние,
  скорость CPU и флаг режима; save/restore — с magic/version и проверкой
  идентичности картриджа/BIOS по имени и размеру.

## Этап 1. Каркас, CLI, boot ROM и HLE

- [x] 1.1 Константы CGB: 4 194 304/8 388 608 Гц, 154×456 точек,
  размеры VRAM 16 КБ, WRAM 32 КБ, palette RAM 64+64 байта.
- [x] 1.2 `GameBoyColorProvider`/`Console`/`Machine`, слоты 0 (картридж)
  и 1 (boot ROM), 1 порт контроллера, видео 160×144, звук 44 100 Гц.
- [x] 1.3 `Main.consoleFor`: `.gbc` → `gameboycolor`; `.gb` поп-прежнему
  `gameboy` (или `--console gameboycolor` для CGB-совместимых `.gb`).
- [x] 1.4 `Frontend`: опциональный CGB boot ROM (`--bios`), автопоиск
  `cgb_boot.bin`/`gbc_boot.bin`/`bios/cgb_boot.bin`; принять только
  корректный размер CGB boot ROM; `gba_bios.bin` (16 КБ) отклонять.
- [x] 1.5 HLE-состояние CGB после загрузки (PC=`$0100`, регистры CGB,
  A=`$11`, начальные палитры, `KEY0`, `VBK/SVBK`, `LCDC`; сверить с
  Pan Docs/реальным boot ROM).
- [x] 1.6 Тесты `GameBoyColorFrameworkTests`: registry, слоты, размеры,
  `.gbc`-детект, валидация boot ROM, HLE-регистры, пустой кадр.

## Этап 2. CPU, STOP и двойная скорость

- [x] 2.1 Аддитивный STOP-хук в `Lr35902`: сообщить шине о выполнении
  `STOP`, не меняя поведение DMG-тестов.
- [x] 2.2 `KEY1`: подготовка переключения (бит 0), выполнение STOP,
  переключение normal ↔ double speed, бит 7 текущей скорости.
- [x] 2.3 Маршрутизация тактов в шине CGB: PPU/APU в реальном времени,
  таймер/DIV и serial по правилам double speed; расчёт длины кадра
  70 224/35 112 CPU-тактов.
- [x] 2.4 Тесты CPU/скорости: переключение скорости, STOP без KEY1,
  тайминги кадра, сохранение скорости в save/restore.

## Этап 3. Память, банки и регистры CGB

- [x] 3.1 `VBK` (`FF4F`): два банка VRAM, доступ CPU к `$8000-$9FFF`.
- [x] 3.2 `SVBK` (`FF70`): 8 банков WRAM, фиксированный банк 0 в
  `$C000-$CFFF`, переключение `$D000-$DFFF`, echo RAM.
- [x] 3.3 Palette RAM: `BCPS/BCPD`, `OCPS/OCPD`, автоинкремент,
  ограничения доступа, начальные значения после boot.
- [x] 3.4 `KEY0`, `RP` (заглушка), `PCM12/PCM34`, недокументированные
  регистры — чтение/запись без исключений.
- [x] 3.5 Тесты `GameBoyColorMemoryTests`: банки VRAM/WRAM, echo,
  палитры, KEY1, доступ к OAM/HRAM/IE.

## Этап 4. HDMA/GDMA

- [x] 4.1 Регистры `HDMA1-5` (`FF51-FF55`): источник, приёмник, длина,
  старт GDMA/HDMA, статус и декремент счётчика.
- [x] 4.2 GDMA: копирование блоков в VRAM текущего банка `VBK`, останов
  CPU на время передачи.
- [x] 4.3 HDMA: копирование 16 байт в каждый HBlank, пауза вне HBlank,
  при выключенном LCD работает как GDMA.
- [x] 4.4 Корректное поведение при `LCDC` off, окончании длины,
  повторном запуске; тесты `GameBoyColorHdmaTests`.

## Этап 5. Картриджи CGB

- [x] 5.1 Разбор CGB-флага `0x0143` (`0x80`/`0xC0`), заголовок и
  размеры `.gbc`; CGB-only на DMG отклонять.
- [x] 5.2 Поддержка MBC1/MBC2/MBC3/MBC5 в CGB-консоли, MBC30 (64 КБ
  RAM для MBC3), RTC и банков RAM.
- [x] 5.3 Проверка размера ROM до 8 МБ и RAM до 128 КБ; MBC5 9-битный
  ROM-банк, MBC1 quirks, MBC2 512×4 бит.
- [x] 5.4 Тесты `GameBoyColorCartridgeTests`: все мапперы, CGB-флаги,
  MBC30, save/restore RAM/RTC/банков.

## Этап 6. PPU CGB

- [x] 6.1 Регистры палитр и преобразование BGR555 → ARGB, 8 BG и 8 OBJ
  палитр, прозрачность OBJ color 0.
- [x] 6.2 Фон и окно: чтение атрибутов из банка 1 (`VBK`), палитра,
  X/Y-flip, банк тайлов, приоритет BG-to-OAM.
- [x] 6.3 Спрайты: 8×8/8×16, атрибуты CGB (палитра 0-7, банк VRAM,
  flips, priority), 10 спрайтов на строку, сортировка по X/OAM.
- [x] 6.4 Тайминги PPU в normal/double speed, STAT/LYC/VBlank, mode
  transitions, LCDC enable/disable, доступ CPU к VRAM/OAM/palette RAM.
- [x] 6.5 Тесты `GameBoyColorPpuTests`: палитры, банки, атрибуты,
  flips, priority, окно, спрайты, прерывания, double speed.

## Этап 7. APU CGB

- [x] 7.1 CGB-поведение каналов и регистров, `PCM12/PCM34`, wave RAM
  отличия CGB, корректные тайминги в double speed.
- [x] 7.2 Проверка на Blargg `cgb_sound.gb` и сохранение DMG-тестов APU.
- [x] 7.3 Тесты `GameBoyColorApuTests`: PCM-регистры, генерация звука,
  save/restore.

## Этап 8. Joypad, таймер, прерывания, serial

- [x] 8.1 Joypad `$FF00` как в DMG; проверить прерывание joypad в CGB.
- [x] 8.2 Таймер DIV/TIMA/TMA/TAC в normal/double speed.
- [x] 8.3 Векторы прерываний и приоритеты CGB; serial-заглушка/вывод.

## Этап 9. Машина, save/restore и отладчик

- [x] 9.1 `GameBoyColorMachine`: `runFrame`, `runCycles`, HLE/boot,
  слоты, контроллер, видео/аудио.
- [x] 9.2 Save/restore: CPU, WRAM все банки, VRAM все банки, OAM, HRAM,
  palette RAM, CGB-регистры, HDMA, скорость, PPU, APU, таймер, joypad,
  картридж (RAM/RTC/банки), boot ROM; проверка идентичности слотов.
- [x] 9.3 `GameBoyColorDebugSnapshot`/`GameBoyColorDebugger`: screenshot,
  framebuffer.argb/idx (цвет/индекс), wram/vram/oam/hram/cart-ram,
  registers.txt с CGB-регистрами/палитрами/скоростью, hashes, meta.
- [x] 9.4 Тесты `GameBoyColorStateTests`, `GameBoyColorDebuggerTests`,
  `GameBoyColorIntegrationTests`.

## Этап 10. ROM-тесты, фронтенд и документация

- [x] 10.1 `GameBoyColorRomTests`: Blargg `cgb_sound`, существующие
  CPU/тайминг ROM в CGB-режиме, игры `.gbc` (если лежат локально).
- [x] 10.2 `Main`/`Frontend`: `.gbc`, `--console gameboycolor`,
  `--bios` для CGB boot ROM, фильтр файлов, окно 480×432, управление.
- [x] 10.3 Проверка на играх: Zelda Link's Awakening DX, Pokémon
  Crystal/Gold/Silver, Super Mario Bros. Deluxe, Wario Land 3,
  Tetris DX, Game & Watch Gallery 3, Shantae (по наличию ROM).
- [x] 10.4 README/ROADMAP/TODO-GAMEBOY-COLOR, ограничения CGB.
- [x] 10.5 Добавить все новые тесты в `AllTests`.

## Что подготовить для реализации

Обязательный минимум:

1. **CGB boot ROM** (если хотите проверять настоящую загрузку):
   `cgb_boot.bin` — CGB boot ROM (обычно 2304 байта; точный размер
   проверим при интеграции). Положить, например, в
   `bios/cgb_boot.bin`. Без него будет использоваться HLE-состояние.
   `bios/gba_bios.bin` (16 КБ) — это BIOS GBA, он не подходит и будет
   отклонён.
2. **Тестовые ROM**:
   - уже есть `gameboy-roms/tests/cgb_sound.gb` — пригодится для APU CGB;
   - существующие Blargg `cpu_instrs.gb`, `instr_timing.gb`,
     `mem_timing.gb`, `halt_bug.gb` можно прогонять и в CGB-режиме.
3. **2–5 игр `.gbc`** для проверки реального железа (локально, не в git):
   желательно игры разных мапперов и с разными возможностями, например:
   - Zelda: Link's Awakening DX (MBC5, цвет, палитры);
   - Pokémon Crystal / Gold / Silver (MBC3/MBC30, RTC, цвет);
   - Super Mario Bros. Deluxe (MBC5, прокрутка/спрайты);
   - Wario Land 3 или Shantae (MBC5, крупные уровни/спрайты);
   - Tetris DX (простая проверка цвета/звука).
4. **Опционально диагностические ROM**:
   - Blargg `cgb_sound.gb` (уже есть);
   - Mooneye Test Suite или другие CGB-тесты PPU/HDMA/таймеров, если
     найдёте;
   - любые homebrew `.gbc`-демо с палитрами, HDMA и спрайтами.

Не нужно готовить: `.sav`-файлы, ссылки на скачивание ROM/BIOS, GBA BIOS,
SGB-программы, аксессуары (камера/принтер/tilt).

## Критерии готовности

- `.gbc` запускается через `Main`/`Frontend` без ручной настройки
  консоли; `gameboy` (DMG) и все его тесты не сломаны.
- CGB boot ROM опционален; неверный размер/`gba_bios.bin` отклоняются.
- Работают: 8 банков WRAM, 2 банка VRAM, палитры BG/OBJ, атрибуты,
  спрайты, HDMA/GDMA, double speed, MBC1/2/3/MBC3/RTC/MBC5/MBC30,
  save/restore и отладчик.
- `mvn test` проходит, включая `cgb_sound.gb` (насколько позволяют
  упрощённые PPU/APU-квирки), и smoke на выбранных `.gbc`-играх.
