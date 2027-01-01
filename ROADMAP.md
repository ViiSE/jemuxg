# Roadmap: консоли jemuxg

Цель — эмуляция консолей от самых простых к самым сложным, максимум до
поколения PlayStation 1 включительно.

## Уже реализовано

- [x] **NES** — 6502 (Ricoh 2A03), PPU 2C02, APU, мапперы, save/restore.
- [x] **Atari 2600** — 6507, RIOT 6532, TIA (цикл-точный порт Stella),
  мапперы, аналоговые paddle, save/restore.
- [x] **Sega SG-1000** — Z80, TMS9918A, SN76489, ввод, save/restore,
  отладка; запуск проверен на Bomb Jack, H.E.R.O., Flicky, Girl's Garden,
  Monaco GP, Zaxxon, Q-bert и Hustle Chumy.
- [x] **ColecoVision** — Z80, TMS9928A (VBlank → NMI), SN76489, BIOS,
  картриджи, кейпад и спиннер контроллеров, save/restore, отладка.
- [x] **Game Boy (DMG)** — Sharp LR35902, PPU 160×144, APU, таймер,
  MBC1/2/3 (RTC)/5, joypad, загрузочный ROM/HLE, save/restore, отладка.
- [x] **Game Boy Color (CGB)** — банки WRAM/VRAM, BG/OBJ-палитры и
  атрибуты, HDMA/GDMA, двойная скорость, CGB boot ROM/HLE, save/restore,
  отладка; проверено на Zelda DX, Pokémon Crystal, SMB Deluxe, Tetris DX,
  Wario Land 3.
- [x] **Sega Master System (SMS)** — Z80, VDP Mode 4 (CRAM, спрайты,
  скролл, line IRQ), Sega mapper и RAM, BIOS 8 КБ, два контроллера,
  Pause → NMI, SN76489, save/restore, отладка; проверено на OutRun,
  Phantasy Star, Sonic, Streets of Rage, SMSTestSuite.

## Принципы приоритезации

1. **Переиспользование уже написанного кода.** 6502, TIA, аналоговые
   входы и инфраструктура save/restore уже есть — платформы, которые
   цепляются за них, идут раньше.
2. **Общие чипсеты.** Один раз написанный Z80, TMS9918 или SN76489
   открывает сразу несколько консолей.
3. **Проверяемость.** В приоритете платформы с качественными тестовыми
   ROM и эталонными эмуляторами.
4. **Отдача.** Сначала консоли с большой библиотекой игр и понятным
   поведением, затем нишевые и требующие редкого железа.

## Общий список

Сложность: ★☆☆☆☆ — самая простая, ★★★★★★★★★★ — самая сложная.

| #  | Приставка                      | Год       | Железо                                   | Сложность            | Что переиспользуем               |
|----|--------------------------------|-----------|------------------------------------------|----------------------|----------------------------------|
| 1  | Sega SG-1000                   | 1983      | Z80, TMS9918A, SN76489                   | ★★☆☆☆           | —                                |
| 2  | ColecoVision                   | 1982      | Z80, TMS9928A, SN76489, BIOS             | ★★☆☆☆           | SG-1000 целиком                  |
| 3  | Game Boy (DMG)                 | 1989      | Sharp LR35902, PPU, 4-канальный APU, MBC | ★★★☆☆           | Controller, AudioSink, VideoSink |
| 4  | Sega Master System / Game Gear | 1985/1990 | Z80, VDP 315-5124, SN76489, YM2413 опц.  | ★★★☆☆           | Z80 и PSG из SG-1000             |
| 5  | Atari 7800                     | 1986      | 6502C, MARIA, TIA (звук)                 | ★★★★☆           | 6502, TIA, палитра               |
| 6  | Magnavox Odyssey²              | 1978      | Intel 8048, 8244/8245                    | ★★★★☆           | почти ничего                     |
| 7  | Atari 5200                     | 1982      | 6502C, ANTIC, GTIA, POKEY, BIOS          | ★★★★★           | 6502, аналоговые входы           |
| 8  | Intellivision                  | 1979      | GI CP1610, STIC, AY-3-8910, Exec ROM     | ★★★★★           | только инфраструктура            |
| 9  | PC Engine / TurboGrafx-16      | 1987      | HuC6280, VDC/VCE, 6-канальный PSG        | ★★★★★☆         | база 6502/65C02                  |
| 10 | Sega Genesis / Mega Drive      | 1988      | 68000, Z80, VDP, YM2612                  | ★★★★★★         | Z80 (звук)                       |
| 11 | SNES                           | 1990      | 65C816, PPU, SPC700 + DSP, сопроцессоры  | ★★★★★★★       | 6502-семейство частично          |
| 12 | Neo Geo AES/MVS                | 1990      | 68000, Z80, LSPC, YM2610                 | ★★★★★★★★     | 68000 из Genesis                 |
| 13 | PlayStation 1                  | 1994      | R3000A, GTE, GPU, SPU, CD-ROM, MDEC      | ★★★★★★★★★   | ничего, кроме API                |
| 14 | Sega Saturn                    | 1994      | 2×SH-2, VDP1/VDP2, SCU DSP, SCSP         | ★★★★★★★★★★ | —                                |
| 15 | Nintendo 64                    | 1996      | R4300i, RSP/RDP, RDRAM                   | ★★★★★★★★★★ | —                                |

Saturn и N64 относятся к пятому поколению вместе с PS1. Если понимать
ограничение «до поколения PS1» буквально, они входят в цель, но по
сложности стоят после неё и рассматриваются как финальная планка.

## Почему такой порядок

### 1–2. Sega SG-1000 и ColecoVision

Один и тот же чипсет: TMS9918 + SN76489. Сначала пишется Z80-ядро —
самый большой кусок. Затем VDP (256×192, 32 спрайта, 16 цветов) и
PSG (3 квадратных канала + шум). ColecoVision добавляет BIOS, матрицу
клавиатуры на контроллере и спиннер.

Это лучший первый шаг по соотношению трудозатрат и переиспользования:
Z80 потом понадобится в SMS, Genesis и Neo Geo, а TMS9918 — в SMS и MSX.

Основные ловушки: флаги и тайминги Z80, sprite collision/5th sprite в
VDP, таблица громкости SN76489.

### 3. Game Boy

Хорошо документирован (Pan Docs), небольшая память, простой PPU.
CPU — Sharp LR35902, не Z80, но близок по духу. Главные сложности:
тайминги PPU (mode 3), frame sequencer APU и MBC-мапперы.
Проверяется тестами mooneye и blargg.

### 4. Sega Master System / Game Gear

После SG-1000 остаётся VDP mode 4 (фон, спрайты, скролл, line IRQ),
банковские мапперы и кнопка Pause (NMI). Game Gear — тот же VDP с окном
160×144. Опциональный YM2413 FM можно добавить позже.

### 5. Atari 7800

Максимальное переиспользование: 6502 уже есть, TIA — для звука и режима
совместимости с Atari 2600. Новое — MARIA с display list DMA и режимами
160/320. Основная боль — тайминги DMA и схемы банковского переключения
картриджей.

### 6. Magnavox Odyssey²

Железо простое, но Intel 8048 (MCS-48) — очень необычный CPU, мало
качественных тестов и документации. Сложность не в объёме, а в отладке.
Низкая отдача по количеству игр.

### 7. Atari 5200

6502C переиспользуется, аналоговые джойстики ложатся на существующий
`PaddleController` (POKEY pot scan). Но ANTIC, GTIA и POKEY — три сложных
чипа с DMA, display list, спрайтами и таймингами. Заметно выше 7800,
зато открывает дорогу к Atari 8-bit.

### 8. Intellivision

16-битный CP1610, STIC с backtab/GRAM, Exec ROM. Своеобразная
архитектура и мало тестовых ROM. Интересно, но дорого.

### 9. PC Engine / TurboGrafx-16

HuC6280 — это 65C02 с расширениями, поэтому большая часть 6502-ядра
переиспользуется. Дальше VDC (фон + 64 спрайта), VCE-палитра и
6-канальный PSG. HuCard-версия — средняя сложность; CD-ROM² с ADPCM и
CD-DA — отдельный большой этап.

### 10. Sega Genesis / Mega Drive

Новый большой CPU — 68000, сложный VDP (плоскости, окно, DMA,
shadow/highlight) и YM2612, точность которого сама по себе проект.
Z80 для звука уже будет. После Genesis 68000 пригодится для Neo Geo.

### 11. SNES

65C816 — уже не «ещё немного 6502»: 16-битные регистры, новые режимы
адресации и особая эмуляция. PPU с восемью режимами, Mode 7, HDMA,
окнами и color math. Отдельная вселенная — SPC700 + DSP (BRR-сэмплы,
эхо, интерполяция). Плюс сопроцессоры в картриджах: SuperFX, SA-1,
DSP-1. Один из самых дорогих 16-битных проектов.

### 12. Neo Geo AES/MVS

68000 и Z80 уже есть, но LSPC (380 спрайтов, зум, fix layer), YM2610
с ADPCM-A/B, огромные ROM и сложный банкинг. Дорого и по коду, и по
тестовой базе.

### 13. PlayStation 1

Порог входа качественно другой: MIPS R3000A, GTE с фиксированной
точкой, GPU-растеризатор с текстурами, CLUT и полупрозрачностью,
SPU с ADPCM и реверберацией, CD-ROM с XA-аудио и таймингами, MDEC
для FMV, BIOS. Для нормальной скорости на Java почти обязателен
динамический рекомпилятор. Самый большой проект из списка.

### 14–15. Sega Saturn и Nintendo 64

Saturn — два SH-2, VDP1/VDP2, SCU DSP и SCSP; считается сложнее PS1.
N64 — RSP/RDP с микрокодом, то есть фактически нужно эмулировать
графический конвейер на уровне HLE. Финальная планка роадмапа.

## Карта переиспользования

| Компонент        | Открывает                                                 |
|------------------|-----------------------------------------------------------|
| Z80              | SG-1000, ColecoVision, SMS/GG, звук Genesis, звук Neo Geo |
| TMS9918          | SG-1000, ColecoVision, MSX, частично SMS                  |
| SN76489          | SG-1000, ColecoVision, SMS/GG, Genesis                    |
| 6502 / 6507      | NES, Atari 2600, Atari 7800, Atari 5200                   |
| TIA              | Atari 2600, звук и режим совместимости Atari 7800         |
| PaddleController | paddle Atari 2600, аналоговые джойстики Atari 5200        |
| HuC6280 (65C02)  | PC Engine                                                 |
| 68000            | Sega Genesis, Neo Geo                                     |
| MIPS             | PlayStation 1, Nintendo 64                                |

## Что понадобится добавить в архитектуру

- **Z80-ядро** — ключ к SG-1000, ColecoVision, SMS, звуку Genesis и
  Neo Geo.
- **TMS9918 + SN76489** — один раз, потом используется в трёх
  платформах.
- **BIOS-слот** — ColecoVision, PC Engine CD, PS1 (или HLE-BIOS).
- **CD-образы** — `MediaKind.CD` уже есть, но нужен слой ISO/CUE/BIN,
  XA-аудио и тайминги привода.
- **Ввод** — клавиатура и кейпад (ColecoVision, SC-3000), мышь и
  light gun (SMS, SNES), два аналоговых стика и вибрация (PS1),
  memory card.
- **Save state** — для 68000/MIPS-рекомпиляторов и CD-привода это
  отдельная задача.
- **Производительность** — интерпретатор тянет 8- и большинство
  16-битных систем, но PS1, Saturn и N64 без JIT не поедут.

## Этапы

### Этап 1. Восьмибитные (ориентир: 1–2 месяца)

Подробный план: [todos/TODO-SG-1000.md](todos/TODO-SG-1000.md).

- [x] Каркас SG-1000: провайдер, слот, 256×192, `.sg`/`.sc`.
- [x] Z80-ядро + тесты.
- [x] Память и картриджи SG-1000: ROM `$0000–$BFFF`, RAM 1 КБ с
      зеркалами, 8–48 КБ кратно 8 КБ и Sega My Card.
- [x] TMS9918A: текстовый режим, graphics I/II, multicolor, sprites,
      collision, VBlank IRQ и save/restore.
- [x] SN76489: 3 тона + шум, таблица громкости, LFSR, save/restore.
- [x] Ввод SG-1000: P1/P2 через `$DC/$DD`, зеркала, активный низкий уровень, Reset.
- [x] Машина SG-1000: кадр 262×228 тактов, VDP 342 точки/строку,
      VBlank IRQ, save/restore с восстановлением посреди кадра.
- [x] Отладка SG-1000: `Sg1000Debugger`, RAM/VRAM/VDP/PSG,
      framebuffer и F12-снимок.
- [x] Sega SG-1000: полная интеграция, save/restore, отладка и запуск
      игр (Bomb Jack, H.E.R.O., Flicky, Girl's Garden, Monaco GP, Zaxxon,
      Q-bert, Hustle Chumy; остальные требуют ROM).
- [x] ColecoVision: BIOS-слот 8 КБ, картриджи 8–32 КБ, карта памяти
      `$0000–$1FFF`/`$6000–$7FFF`/`$8000–$FFFF`, VDP на `$A0–$BF`,
      VBlank → NMI `$0066`, PSG на `$E0–$FF`, кейпад и джойстики
      контроллеров, спиннер (D7 + IRQ `$0038`), save/restore, `ColecoVisionDebugger`.

### Этап 2. Портативные и Sega (ориентир: 1–2 месяца)

- [x] Game Boy (DMG): LR35902, PPU, APU, MBC1/2/3 (RTC)/5, таймер,
      joypad, save/restore, отладка; `.gb`.
- [x] Game Boy Color (CGB): банки WRAM/VRAM, палитры и атрибуты,
      HDMA/GDMA, двойная скорость, CGB boot ROM/HLE, save/restore; `.gbc`.
- [x] Sega Master System (SMS): VDP mode 4, Sega mapper, BIOS, Pause/NMI,
      save/restore, отладка; `.sms`.
- [ ] Sega Game Gear: 160×144, стартовый экран, стерео-выход.

### Этап 3. Atari (ориентир: 2–3 месяца)

- [ ] Atari 7800: MARIA, display list DMA, TIA-совместимость.
- [ ] Atari 5200: ANTIC, GTIA, POKEY, аналоговые джойстики.

### Этап 4. Экзотика (ориентир: 2–3 месяца)

- [ ] Odyssey²: Intel 8048, чип 8244/8245.
- [ ] Intellivision: CP1610, STIC.

### Этап 5. Шестнадцатибитные (ориентир: 6–9 месяцев)

- [ ] PC Engine: HuC6280, VDC/VCE, HuCard.
- [ ] Sega Genesis: 68000, VDP, YM2612.
- [ ] SNES: 65C816, PPU, SPC700 + DSP, сопроцессоры.
- [ ] Neo Geo: LSPC, YM2610, банкинг.

### Этап 6. Пятое поколение (ориентир: 12+ месяцев)

- [ ] PlayStation 1: R3000A, GTE, GPU, SPU, CD-ROM, MDEC, JIT.
- [ ] Sega Saturn: два SH-2, VDP1/VDP2, SCSP.
- [ ] Nintendo 64: R4300i, RSP/RDP.

## Ближайший шаг

Этап 1 закрыт: **Sega SG-1000** и **ColecoVision** готовы, общий
фундамент Z80 + TMS9918/9928 + SN76489 теперь используется дальше.
**Game Boy (DMG)**, **Game Boy Color** и **Sega Master System** также
готовы: LR35902/PPU/APU, банки и палитры CGB, HDMA/GDMA, двойная скорость,
VDP SMS Mode 4, Sega mapper, BIOS, Pause/NMI, save/restore и отладка.
Следующий шаг — **Sega Game Gear** и Atari 7800/5200 на уже готовых
компонентах.

Альтернативы:

- **Atari 7800** — если нужен максимально быстрый результат на уже
  написанном коде (6502 + TIA).
- **SMS/Game Gear** — если нужно продолжить портативную/сеговскую линию
  и подготовить VDP mode 4.
