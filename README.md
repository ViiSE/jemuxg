[![build](https://github.com/ViiSE/jemuxg/actions/workflows/build.yml/badge.svg)](https://github.com/ViiSE/jemuxg/actions/workflows/build.yml)

<img src="static/jemuxg_logo2.png" width="256" height="256">

# jemuxg

Эмулятор старых консолей. Реализованы NES, Atari 2600, Sega SG-1000,
ColecoVision, Game Boy (DMG), Game Boy Color (CGB) и Sega Master System
(SMS). Для SG-1000
поддерживаются NTSC-картриджи `.sg`/`.sc`; запуск проверен на Bomb Jack,
H.E.R.O., Flicky, Girl's Garden, Monaco GP, Zaxxon, Q-bert и Hustle Chumy.
Для ColecoVision поддерживаются картриджи `.col` и BIOS 8 КБ. Для Game Boy
поддерживаются картриджи `.gb` с MBC1/2/3 (включая RTC) и MBC5; для Game
Boy Color — `.gbc` с цветными палитрами, банками VRAM/WRAM, HDMA/GDMA и
двойной скоростью; для Sega Master System — `.sms` с VDP Mode 4, Sega
mapper и BIOS 8 КБ.

## Сборка

Нужен JDK 25.

```bash
JAVA_HOME=/path/to/temurin-25 mvn clean package
```

## Запуск

Без аргументов открывается окно выбора ROM:

```bash
java -cp target/classes ru.viise.jemuxg.app.Main
```

Можно передать ROM сразу. Консоль определяется по расширению:
`.nes` → NES, `.a26` → Atari 2600, `.sg`/`.sc` → Sega SG-1000,
`.col` → ColecoVision, `.gb` → Game Boy (DMG), `.gbc` → Game Boy Color,
`.sms` → Sega Master System.

```bash
java -cp target/classes ru.viise.jemuxg.app.Main game.nes
java -cp target/classes ru.viise.jemuxg.app.Main game.a26
java -cp target/classes ru.viise.jemuxg.app.Main game.sg
java -cp target/classes ru.viise.jemuxg.app.Main game.col --bios coleco.rom
java -cp target/classes ru.viise.jemuxg.app.Main game.gb
java -cp target/classes ru.viise.jemuxg.app.Main game.gbc
java -cp target/classes ru.viise.jemuxg.app.Main game.sms
# или
java -cp target/classes ru.viise.jemuxg.app.Main --rom game.nes
```

Локальную коллекцию удобно держать в `roms/nes`, `roms/atari2600`,
`roms/sg1000`, `roms/colecovision`, `roms/gameboy`, `roms/gameboycolor` и `roms/mastersystem` — папка `roms/` исключена из git,
чтобы не коммитить ROM. Например:

```bash
java -cp target/classes ru.viise.jemuxg.app.Main "roms/sg1000/Bomb Jack (Japan).sg"
```

Для ColecoVision нужен BIOS-файл ровно 8 КБ. Его можно передать через
`--bios <path>`; если параметр не задан, эмулятор ищет `coleco.rom` рядом
с ROM, затем `bios/coleco.rom`, `bios/colecovision.rom` и
`roms/coleco/coleco.rom`. BIOS не входит в репозиторий.

Для Game Boy загрузочный ROM DMG необязателен: без него используется
состояние после штатной загрузки (HLE). Если нужен настоящий boot ROM,
передайте `--bios <path>` — он должен быть ровно 256 байт; файл
`gba_bios.bin` (16 КБ) является BIOS Game Boy Advance и не подходит.
Также автоматически ищутся `dmg_boot.bin` / `gb_boot.bin` рядом с ROM и
в `bios/`.

Для Game Boy Color загрузочный ROM тоже необязателен: `--bios` принимает
CGB boot ROM ровно 2304 байта (`cgb_boot.bin`), также ищутся
`cgb_boot.bin` / `gbc_boot.bin` рядом с ROM и `bios/cgb_boot.bin`.
Без него используется HLE-состояние. `gba_bios.bin` (16 КБ) не подходит.

Для Sega Master System BIOS 8 КБ необязателен: `--bios` или автопоиск
`sms_bios.bin`/`bios.sms` рядом с ROM, в `bios/`, а также любого файла
`*.sms` размером 8 КБ в каталоге `bios/`. Без BIOS картридж стартует
напрямую с `$0000`.

Для неоднозначных файлов консоль можно указать явно:

```bash
java -cp target/classes ru.viise.jemuxg.app.Main --console atari2600 game.bin
java -cp target/classes ru.viise.jemuxg.app.Main --console sg1000 game.bin
java -cp target/classes ru.viise.jemuxg.app.Main --console colecovision --bios coleco.rom game.bin
```

Схему картриджа Atari 2600 можно задать явно:

```bash
java -cp target/classes ru.viise.jemuxg.app.Main game.a26 --mapper e0
```

Поддерживаются `auto` (по умолчанию), `2k`, `4k`, `f8`, `f6`, `f4`,
`f8sc`, `f6sc`, `f4sc`, `3f`, `3e`, `e0`, `e7`, `fe`, `dpc`. Автоопределение
идёт по размеру: 2K/4K — фиксированные, 8K — F8, 10K/10495 — DPC, 12K — E7, 16K — F6,
32K — F4. Для 8K имя файла может подсказать `e0`, `fe` или `f8sc`;
16K — `e7`/`f6sc`; 32K — `f4sc`. Схемы 3F/3E неоднозначны и задаются
только явно.

Проверка без окна (headless):

```bash
java -Djava.awt.headless=true -cp target/classes ru.viise.jemuxg.app.Main --smoke
```

## Управление

| Клавиша | Кнопка |
| --- | --- |
| Стрелки | Крестовина / джойстик / paddle; на ColecoVision также спиннер |
| Z / A / Space | A (на Atari 2600 — fire; на ColecoVision — левая кнопка огня) |
| X / S | B (на ColecoVision — правая кнопка огня) |
| Enter | Start |
| Shift / Backspace | Select |
| 0–9 (верхний ряд и numpad) | ColecoVision: кейпад 0–9 |
| Numpad * / + | ColecoVision: кейпад `*` / `#` |
| Мышь / трекпад | Atari 2600: paddle; ЛКМ — fire и перетаскивание paddle |
| F2 | Atari 2600 и SG-1000: Reset |
| F3 | Atari 2600: Select |
| F4 | Atari 2600: Color/B&W |
| F10 | Пауза / режим шага по кадрам |
| Стрелки ↑ / ↓ | В режиме паузы: следующий / предыдущий кадр |
| F12 | Отладочный снимок текущего кадра |

На Game Boy и Game Boy Color стрелки — крестовина, Z/A/Space — A, X/S — B,
Enter — Start, Shift/Backspace — Select. На Sega Master System стрелки —
крестовина, Z/A/Space — кнопка 1, X/S — кнопка 2, `P` — Pause (NMI),
`F2` — Reset.

Звук выводится через `javax.sound.sampled`; при отсутствии аудиоустройства
эмулятор продолжает работать без звука.

Окно открывается в трёхкратном размере кадра консоли: NES — 768×720,
Atari 2600 — 480×576, Sega SG-1000, ColecoVision и Sega Master System —
768×576, Game Boy и Game Boy Color — 480×432. При изменении
размера окна картинка масштабируется с сохранением пропорций.

## Тесты

Контрактные тесты и тестовые ROM запускаются на фазе `test`:

```bash
JAVA_HOME=/path/to/temurin-25 mvn test
```

`mvn package` также прогоняет их перед сборкой jar. При необходимости весь
набор можно запустить вручную:

```bash
JAVA_HOME=/path/to/temurin-25 mvn -q -B test-compile
java -cp target/classes:target/test-classes \
  ru.viise.jemuxg.console.AllTests
```

Набор включает:

- PPU: рендеринг, mirroring, NMI, sprite 0 hit, save/restore.
- APU: каналы, frame counter, IRQ, DC removal, save/restore.
- Мапперы: NROM, MMC1, CNROM, MMC3, PRG/CHR banking, PRG RAM, IRQ.
- Ввод: `$4016/$4017`, strobe, два порта, сброс.
- nestest: полный golden-log на 8991 инструкцию.
- Blargg PPU и sprite-hit ROM: проверка `framebuffer.idx` по эталонному
  SHA-256. ROM лежат в `src/test/resources/test-roms/`.
- Atari 2600: 6507, карта памяти, RIOT, TIA (видео, звук, коллизии,
  ввод), мапперы, save/restore и интеграция машины.
- Atari reference ROM: сравнение кадров `colors` и `score-mode` из
  missingno-vcs-tests с эталонными PNG Stella. Эталоны лежат в
  `src/test/resources/test-roms/atari/`.
- SG-1000: каркас, карта памяти и картриджи, Z80, TMS9918A (Graphics
  I/II, Multicolor, Text, спрайты, IRQ, save/restore), SN76489
  (три тона, шум, громкость, save/restore), ввод P1/P2/Reset,
  save/restore машины, отладочные снимки, синтетический интеграционный
  тест и опциональный smoke реальных ROM.
- ColecoVision: BIOS-слот и картриджи 8–32 КБ, карта памяти и портов,
  TMS9928A с VBlank → NMI, кейпад и два огня, спиннер (D7 + IRQ),
  save/restore с BIOS/картриджем/режимом контроллеров/спиннером,
  отладочные снимки и интеграционные тесты NMI/IRQ.
- Game Boy (DMG): каркас, карта памяти и I/O, LR35902 (команды, HALT
  bug, прерывания), картриджи MBC1/MBC2/MBC3 с RTC/MBC5, таймер,
  PPU (фон, окно, спрайты, STAT/LYC/VBlank), APU, joypad, save/restore,
  отладочные снимки и опциональные тесты Blargg ROM и игр.
- Game Boy Color: банки WRAM/VRAM, 15-битные BG/OBJ-палитры, атрибуты
  тайлов и спрайтов, HDMA/GDMA, STOP и двойная скорость, CGB boot ROM и
  HLE, save/restore, отладчик и опциональные тесты реальных `.gbc`-игр.
- Sega Master System: VDP Mode 4 (CRAM, спрайты, скролл, line IRQ), Sega
  mapper и RAM, BIOS 8 КБ, два контроллера, Pause/NMI, PSG, save/restore,
  отладчик и опциональные smoke-тесты `.sms`-игр.
- Z80: набор команд, флаги, такты, прерывания, все префиксы и
  опциональный харнесс для zexdoc/zexall.

## Atari 2600

Реализована NTSC-модель: 160×192 видимых пикселя, 262 строки по 228
цветовых тактов, CPU 6507 на 1,19 МГц. TIA — цикл-точный порт модели
Stella: задержки регистров, playfield/player/missile/ball, VDEL, HMOVE
с comb-эффектом, коллизии, WSYNC и аналоговые paddle-входы.
Поддерживаются картриджи 2K/4K, F8/F6/F4, 3F, 3E, E0, E7, FE, DPC
(Pitfall II) и SuperChip, а также автоопределение схемы по размеру и
имени файла. Схему можно задать через `--mapper`.

Ограничения текущей реализации:

- нет PAL/SECAM и переключения частоты кадров;
- CPU 6507 не является полностью цикл-точным на уровне отдельных тактов;
- save/restore доступен через API `Stateful`, но в UI пока нет хоткея
  сохранения/загрузки.

## Sega SG-1000

Каркас консоли: провайдер `sg1000`, слот картриджа 8–48 КБ, видео
256×192 и звуковой выход 44,1 кГц. Ядро Z80 готово: документированные
команды, префиксы CB/ED/DD/FD/DDCB/FDCB, флаги, такты, прерывания и
тесты всех групп команд. Z80 подключён к карте памяти: ROM
`$0000–$BFFF`, RAM 1 КБ в `$C000–$C3FF` с зеркалами до `$FFFF`,
картриджи 8–48 КБ кратно 8 КБ (включая 40 КБ) и Sega My Card.

Видеоядро TMS9918A готово: 16 КБ VRAM, порты `$BE/$BF` с зеркалами,
режимы Graphics I/II, Multicolor и Text, 32 спрайта с увеличением,
early clock, флагом 5-го спрайта и коллизиями, VBlank IRQ и палитра
TMS9918. Машина выполняет по 228 тактов CPU на строку и отдаёт кадр
256×192. Звук — SN76489AN: три тональных канала, шум, 15-битный LFSR,
нелинейная громкость и микширование в 44,1 кГц. Ввод готов: джойстики
P1/P2 через `$DC/$DD` с зеркалами, активный низкий уровень и Reset через
F2. Машина поддерживает полный save/restore (Z80, RAM, VDP, PSG, позиция
внутри кадра, счётчики и картридж), поэтому F10/↑/↓ работают и для SG-1000.
F12 сохраняет отладочный снимок с Z80/VDP/PSG, RAM, VRAM и framebuffer в
`debug/<rom>/frame-N/`. Запуск проверен на Bomb Jack, H.E.R.O., Flicky,
Girl's Garden, Monaco GP, Zaxxon, Q-bert и Hustle Chumy; другие игры
требуют ROM. Подробный план — `todos/TODO-SG-1000.md`.

Ограничения SG-1000:

- только NTSC, без PAL/SECAM;
- нет SC-3000 (клавиатура, BASIC), кассет и расширений RAM;
- тайминги доступа к VRAM 8/2 мкс не блокируют CPU;
- save/restore проверяет картридж по размеру и имени, не по хэшу;
- эталонные скриншоты автоматизированы только для синтетического ROM и
  smoke-тестов семи игр.

## ColecoVision

Каркас консоли: провайдер `colecovision`, два порта контроллеров, слот 0 —
картридж `.col` 8–32 КБ кратно 8 КБ, слот 1 — BIOS ровно 8 КБ (`.rom`/`.bin`
через `--bios` или автопоиск `coleco.rom`). Память: BIOS
`$0000–$1FFF`, RAM 1 КБ в `$6000–$63FF` с зеркалами до `$7FFF`, картридж
`$8000–$FFFF`, остальное читается как `$FF`. Видео — TMS9928A:
порты `$A0–$BF` с зеркалами (чётные — данные, нечётные — управление/статус),
16 КБ VRAM и все режимы TMS9918; VBlank подключён ко входу NMI Z80
(вектор `$0066`), чтение статуса VDP сбрасывает линию INT. Звук — SN76489A
на портах `$E0–$FF` (запись). Ввод: запись в `$80–$9F` переключает
контроллеры в режим кейпада, в `$C0–$DF` — в режим джойстика; чтение
`$E0–$FF` выбирает контроллер 1/2 битом 1. Кейпад отдаёт коды 12 клавиш
(0–9, `*`, `#`), джойстик — направления и кнопку A, кнопка B работает в
режиме кейпада. Спиннер эмулируется через `PaddleController` в режиме
`paddleMode`: движение положения 0..1000 порождает импульсы D7 (~500 мкс)
и маскируемый IRQ (~11 мкс), как у Super Action Controller. Машина
поддерживает полный save/restore (CPU, RAM, VDP, PSG, BIOS, картридж,
режим контроллеров, таймеры спиннера, позиция в кадре, линия NMI), поэтому
F10/↑/↓ работают и для ColecoVision. F12 пишет снимок в
`debug/<rom>/frame-N/` (screenshot.png, framebuffer.argb/idx, ram.bin,
vram.bin, registers.txt, hashes.txt, meta.json). Подробный план —
`todos/TODO-COLECOVISION.md`.

Ограничения ColecoVision:

- только NTSC;
- поддерживаются только линейные картриджи 8–32 КБ (нет Megacart/SGM и
  других банк-переключаемых схем);
- BIOS не входит в поставку — нужен внешний файл 8 КБ;
- кейпад и базовый спиннер есть, но дополнительные кнопки/слайдеры
  Super Action Controller, Driving Controller и Roller Controller не
  эмулируются;
- линия PSG READY (WAIT Z80) не моделируется;
- save/restore проверяет BIOS и картридж по размеру и имени, не по хэшу;
- в UI нет хоткея сохранения/загрузки состояния.

## Game Boy (DMG)

Провайдер `gameboy`, слот 0 — картридж `.gb` от 32 КБ до 8 МБ кратно
16 КБ, слот 1 — необязательный загрузочный ROM DMG ровно 256 байт.
Без загрузочного ROM машина стартует из HLE-состояния после штатной
загрузки (PC=`$0100`, регистры и видеорегистры DMG). Память: ROM
`$0000–$7FFF`, VRAM 8 КБ `$8000–$9FFF`, внешняя RAM `$A000–$BFFF`,
WRAM 8 КБ `$C000–$DFFF`, echo RAM, OAM 160 байт, HRAM 127 байт, IE
`$FFFF`. Прерывания: VBlank `$0040`, STAT `$0048`, Timer `$0050`, Serial
`$0058`, Joypad `$0060`.

Процессор Sharp LR35902 работает на 4 194 304 Гц: все опкоды и префикс
CB, DAA, HALT/HALT bug, EI-задержка, STOP как 2-байтовый NOP. Таймер
DIV/TIMA/TMA/TAC с перезагрузкой из TMA и прерыванием, PPU 160×144 с
фоном, окном, спрайтами 8×8/8×16, приоритетами, BGP/OBP0/OBP1,
OAM DMA и STAT/LYC/VBlank, APU с двумя pulse-каналами, wave, noise и
микшированием в 44,1 кГц, joypad через `$FF00`. Картриджи: ROM-only,
MBC1, MBC2, MBC3 (RAM-банки и RTC-регистры с защёлкой, halt и carry) и
MBC5. Машина поддерживает save/restore (CPU, WRAM, VRAM, OAM, HRAM,
PPU, таймер, APU, joypad, позицию в кадре, маппер, RAM и RTC, картридж
и boot ROM по имени/размеру). F12 пишет снимок в
`debug/<rom>/frame-N/`: screenshot.png, framebuffer.argb/idx, wram.bin,
vram.bin, oam.bin, hram.bin, cart-ram.bin, registers.txt, hashes.txt,
meta.json. Подробный план — `todos/TODO-GAMEBOY.md`.

Ограничения Game Boy:

- только DMG; Game Boy Color (`.gbc`), SGB, двойная скорость и CGB-регистры
  не поддерживаются;
- PPU/APU не полностью цикл-точны на уровне отдельных клоков: режим 3
  фиксированной длины, часть редких OAM/STAT quirks и точные тайминги APU
  (sweep/length/envelope) упрощены — Blargg `dmg_sound` и `oam_bug`
  проходят не полностью, при этом `cpu_instrs`, `instr_timing`,
  `mem_timing` и `halt_bug` проходят;
- нет link cable / последовательного многопользовательского режима;
- нет постоянных `.sav`-файлов батарейной RAM и RTC на хосте;
- save/restore проверяет картридж и boot ROM по размеру и имени, не по хэшу;
- загрузочный ROM DMG в поставку не входит.

## Game Boy Color

Провайдер `gameboycolor`, слот 0 — картридж `.gbc` (32 КБ–8 МБ кратно
16 КБ), слот 1 — необязательный CGB boot ROM ровно 2304 байта
(`cgb_boot.bin`). Без boot ROM используется HLE-состояние CGB (A=`$11`,
AF=`$1180`, BC=`$0000`, DE=`$FF56`, HL=`$000D`, PC=`$0100`). Boot ROM
отображается на `$0000–$00FF` и `$0200–$08FF`, оставляя заголовок
картриджа `$0100–$01FF` видимым, и отключается записью в `$FF50`.

Реализовано: 8 банков WRAM (`SVBK`/`$FF70`, банк 0 в `$C000–$CFFF`),
2 банка VRAM (`VBK`/`$FF4F`), 8 BG- и 8 OBJ-палитр (`$FF68–$FF6B`,
BGR555 → ARGB), атрибуты карт и спрайтов (палитра, банк тайлов, X/Y-flip,
приоритет BG-to-OAM), спрайты 8×8/8×16, HDMA/GDMA (`$FF51–$FF55`),
`KEY0`/`KEY1`, переключение двойной скорости через `STOP`, таймер/APU с
учётом скорости, картриджи MBC1/2/3 (RTC)/5, save/restore (включая банки,
палитры, HDMA и скорость), отладчик F12. Проверено с настоящим
`cgb_boot.bin` на Zelda: Link's Awakening DX, Pokémon Crystal, Super
Mario Bros. Deluxe, Tetris DX и Wario Land 3 — все загружаются и рисуют
цветные кадры. Подробный план — `todos/TODO-GAMEBOY-COLOR.md`.

Ограничения Game Boy Color:

- SGB, инфракрасный порт, link cable, камера, принтер, tilt и rumble не
  эмулируются;
- PPU/APU остаются упрощёнными по сравнению с точным железом (часть
  редких CGB-квирков и тайминговых эффектов не воспроизводится);
- нет постоянных `.sav`-файлов и RTC на хосте;
- save/restore проверяет картридж и boot ROM по размеру и имени, не по хэшу;
- загрузочный ROM CGB в поставку не входит.

## Sega Master System

Провайдер `mastersystem`, слот 0 — картридж `.sms` (8 КБ–4 МБ; также
поддерживаются `.bin` через `--console mastersystem` и ROM с 512-байтным
copier-заголовком), слот 1 — необязательный BIOS ровно 8 КБ. Без BIOS
используется HLE-загрузка картриджа с `$0000`; BIOS отображается на
`$0000–$1FFF` и отключается битом 3 порта `$3E`.

Реализовано: Z80 на 3,58 МГц, VDP SMS 315-5124 Mode 4 — 256×192, 16 КБ
VRAM, 32 байта CRAM (2 палитры по 16 цветов, `--BBGGRR`), name table
32×28 с 4bpp-тайлами и атрибутами flip/palette/priority, скролл X/Y,
маска левой колонки, 64 спрайта (до 8 на строку, 8×8/8×16, zoom,
overflow/collision), VBlank IRQ и line IRQ (R10), PSG SN76489, 8 КБ RAM
с зеркалами, Sega mapper (`$FFFC–$FFFF`, 16-КБ банки, 2×8 КБ RAM
картриджа с write-through в RAM), два контроллера (`$DC/$DD` и
`$3E/$3F`), Pause → NMI через клавишу `P` (`PanelSwitch.PAUSE`),
save/restore (CPU, RAM, VDP, CRAM, PSG, mapper/RAM, BIOS/картридж) и
F12-отладчик. Если игра включает маску левой колонки (R0 bit5), при
выводе во фронтенд эти 8 пикселей автоматически обрезаются, чтобы
картинка не выглядела сдвинутой вправо; внутренний кадр VDP остаётся
256×192. Проверено с `bios/Japanese SMS BIOS v2.1 (J) [!].sms` на
OutRun, Phantasy Star, Sonic the Hedgehog, Streets of Rage и
SMSTestSuite. Подробный план — `todos/TODO-MASTER-SYSTEM.md`.

Ограничения Sega Master System:

- TMS-режимы 0–3 (совместимость с SG-1000) пока не реализованы;
- только NTSC, без PAL/SECAM;
- нет FM-модуля YM2413, light gun, 3D-очков, paddle/Sports Pad;
- Codemasters и другие не-Sega mapper не поддерживаются;
- точные тайминги VDP упрощены; определение модели/региона в
  SMSTestSuite не полностью точное;
- Game Gear будет отдельным этапом;
- save/restore проверяет BIOS и картридж по имени/размеру, не по хэшу.

## Отладка

F10 включает режим паузы. В нём стрелка вверх выполняет один кадр вперёд,
стрелка вниз — один кадр назад (если консоль поддерживает сохранение полного
состояния). F12 сохраняет снимок текущего кадра в каталог `debug/` рядом с
рабочим каталогом запуска. Для машин с полным состоянием дополнительно
записывается `machine-state.bin`.

Снимок кадра:

```text
debug/<имя-ROM>/frame-<номер>/
├── screenshot.png      # скриншот 256×240
├── framebuffer.argb    # ARGB, 4 байта на пиксель, little-endian
├── framebuffer.idx     # индекс палитры NES (0..63), 1 байт на пиксель
├── cpu-ram.bin
├── prg-ram.bin
├── vram.bin
├── palette.bin
├── oam.bin
├── registers.txt       # PC, A, X, Y, SP, P
├── hashes.txt          # SHA-256 для бинарных файлов
└── meta.json           # ROM, кадр, размеры, маппер, формат буферов
```

`framebuffer.idx` удобно сравнивать с эталонным эмулятором: он не зависит
от RGB-палитры и различий в цветовых каналах.

Для SG-1000 и ColecoVision снимок содержит `screenshot.png` 256×192,
`framebuffer.argb`, `framebuffer.idx`, `ram.bin` (1 КБ), `vram.bin` (16 КБ),
`registers.txt` (Z80, VDP, PSG, BIOS/картридж и для ColecoVision `joyMode`),
`hashes.txt` и `meta.json`. Для ColecoVision в `meta.json` дополнительно
пишутся `bios`, `biosSize` и `joyMode`.

Для Game Boy снимок содержит `screenshot.png` 160×144, `framebuffer.argb`,
`framebuffer.idx` (оттенки DMG 0..3), `wram.bin` (8 КБ), `vram.bin`
(8 КБ), `oam.bin` (160 байт), `hram.bin` (127 байт), `cart-ram.bin`,
`registers.txt` (LR35902, PPU, таймер, APU, BIOS/картридж), `hashes.txt`
и `meta.json`. Для Game Boy Color дополнительно пишутся `vram-bank1.bin`,
`bg-palette.bin`, `obj-palette.bin`, 32 КБ `wram.bin`, а `framebuffer.idx`
хранит индекс палитры CGB 0..31.

Для Sega Master System снимок содержит `screenshot.png` 256×192,
`framebuffer.argb/idx` (индекс CRAM 0..31), `ram.bin` (8 КБ), `vram.bin`
(16 КБ), `cram.bin` (32 байта), `cart-ram.bin`, `registers.txt` (Z80,
VDP R0–R10, PSG, mapper, memoryControl/ioControl, BIOS/картридж),
`hashes.txt` и `meta.json`.

Для Atari 2600 снимок содержит:

```text
debug/<имя-ROM>/frame-<номер>/
├── screenshot.png      # скриншот 160×192
├── framebuffer.argb    # ARGB, 4 байта на пиксель, little-endian
├── framebuffer.idx     # индекс палитры TIA (0..127), 1 байт на пиксель
├── riot-ram.bin        # 128 байт RAM RIOT
├── tia-registers.bin   # 64 регистра TIA (защёлки и текущие позиции)
├── riot-registers.bin  # 32 регистра RIOT
├── mapper-ram.bin      # RAM маппера (пустой для схем без RAM)
├── registers.txt       # CPU, TIA, RIOT, маппер
├── hashes.txt          # SHA-256 для бинарных файлов
└── meta.json           # ROM, кадр, размеры, маппер
```

## nestest

Для проверки CPU можно запустить диагностический ROM nestest и сравнить его
с эталонным логом:

```bash
java -cp target/jemuxg-1.0-SNAPSHOT.jar \
  ru.viise.jemuxg.console.nes.debug.NestestRunner \
  nestest.nes nestest.log
```

Runner стартует с `PC=$C000`, `SP=$FD`, `P=$24`, выполняет по одной инструкции
и сравнивает `PC/A/X/Y/P/SP`, байты опкодов и накопленные циклы.

Чтобы сохранить фактический лог:

```bash
java -cp target/jemuxg-1.0-SNAPSHOT.jar \
  ru.viise.jemuxg.console.nes.debug.NestestRunner \
  nestest.nes nestest.log --write-log nestest.actual.log
```

Формат фактического лога:

```text
# jemuxg nestest CPU log: PC, opcode bytes, A, X, Y, P, SP, cumulative CYC
C000  4C F5 C5  A:00 X:00 Y:00 P:24 SP:FD CYC:7
C5F5  A2 00     A:00 X:00 Y:00 P:24 SP:FD CYC:10
```

При первом расхождении runner печатает номер строки и что ожидалось/получилось,
завершается с кодом 1, а `--write-log` сохраняет пре-состояние проблемной
инструкции. Nestest проверяет только CPU, не PPU, APU или мапперы.

### Авторы:
- @viise
- @knbik

## Благодарности

TIA Atari 2600 в jemuxg портирована из проекта
[Stella](https://github.com/stella-emu/stella) — открытого эмулятора
Atari 2600. За основу взяты `TIA.cxx`, `Player.hxx/.cxx`,
`Missile.hxx/.cxx`, `Ball.hxx/.cxx`, `Playfield.hxx/.cxx` и палитра NTSC
из `PaletteHandler.cxx`.

Особая благодарность авторам и участникам проекта Stella за их
многолетнюю работу, документацию и точную эмуляцию оборудования Atari 2600.
