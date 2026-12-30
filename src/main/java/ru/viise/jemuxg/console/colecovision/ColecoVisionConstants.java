package ru.viise.jemuxg.console.colecovision;

/**
 * Константы ColecoVision (NTSC).
 *
 * <p>ColecoVision использует Z80A, TMS9928A (совместим с TMS9918A по
 * регистрам и VRAM) и SN76489A. В отличие от SG-1000, здесь есть BIOS
 * 8 КБ по адресам {@code $0000–$1FFF}, RAM 1 КБ с зеркалами в
 * {@code $6000–$7FFF}, а картридж расположен в {@code $8000–$FFFF}.
 * Прерывание VDP подключено ко входу NMI Z80 (вектор {@code $0066}),
 * поэтому игры и BIOS ждут его как немаскируемое прерывание.</p>
 */
public final class ColecoVisionConstants {

    private ColecoVisionConstants() {
    }

    /** Тактовая частота Z80A. */
    public static final int CPU_CLOCK_HZ = 3_579_545;

    /** Количество строк в кадре NTSC. */
    public static final int SCREEN_LINES = 262;

    /** Количество тактов CPU на одну строку. */
    public static final int CPU_CYCLES_PER_LINE = 228;

    /** Такты CPU на кадр: 262 * 228 = 59 736. */
    public static final int CPU_CYCLES_PER_FRAME = SCREEN_LINES * CPU_CYCLES_PER_LINE;

    /** Точек VDP на строку (включая невидимую часть). */
    public static final int VDP_DOTS_PER_LINE = 342;

    /** Ширина видимой области. */
    public static final int VISIBLE_WIDTH = 256;

    /** Высота видимой области. */
    public static final int VISIBLE_HEIGHT = 192;

    /** Размер VRAM TMS9928A. */
    public static final int VDP_VRAM_SIZE = 16 * 1024;

    /** Размер системной RAM. */
    public static final int RAM_SIZE = 1024;

    public static final int RAM_START = 0x6000;
    public static final int RAM_END = 0x63FF;
    public static final int RAM_MASK = RAM_SIZE - 1;

    /** Конец области зеркал RAM. */
    public static final int RAM_MIRROR_END = 0x7FFF;

    public static final int BIOS_START = 0x0000;
    public static final int BIOS_END = 0x1FFF;
    public static final int BIOS_SIZE = 0x2000;

    public static final int CARTRIDGE_START = 0x8000;
    public static final int CARTRIDGE_END = 0xFFFF;

    /** Минимальный размер картриджа: 8 КБ. */
    public static final int MIN_ROM_SIZE = 0x2000;

    /** Максимальный размер линейного картриджа: 32 КБ. */
    public static final int MAX_ROM_SIZE = 0x8000;

    /** Шаг размера ROM: 8 КБ. */
    public static final int ROM_BANK_SIZE = 0x2000;

    /** Начало портов VDP (A0 = данные, A1 = управление/статус). */
    public static final int VDP_PORT_START = 0xA0;

    /** Конец портов VDP. */
    public static final int VDP_PORT_END = 0xBF;

    /** Начало портов контроллеров (чтение) и PSG (запись). */
    public static final int PORT_E0_START = 0xE0;

    /** Конец портов контроллеров (чтение) и PSG (запись). */
    public static final int PORT_E0_END = 0xFF;

    /** Порт записи SN76489A. */
    public static final int PSG_PORT = 0xE0;

    /** Начало портов выбора режима клавиатуры (keypad). */
    public static final int KEYPAD_MODE_PORT_START = 0x80;

    /** Конец портов выбора режима клавиатуры (keypad). */
    public static final int KEYPAD_MODE_PORT_END = 0x9F;

    /** Начало портов выбора режима джойстика. */
    public static final int JOYSTICK_MODE_PORT_START = 0xC0;

    /** Конец портов выбора режима джойстика. */
    public static final int JOYSTICK_MODE_PORT_END = 0xDF;

    /** Вектор NMI Z80 (VDP VBlank и импульс спиннера/контроллера). */
    public static final int NMI_VECTOR = 0x0066;

    /** Адрес сброса: начало BIOS. */
    public static final int RESET_PC = 0x0000;

    /** Частота дискретизации звука фронтенда. */
    public static final int AUDIO_SAMPLE_RATE = 44_100;

    /** Количество сэмплов на кадр при 60 Гц. */
    public static final int AUDIO_SAMPLES_PER_FRAME = AUDIO_SAMPLE_RATE / 60;

    /** Период опроса аналоговых контроллеров: 20 мс в тактах CPU. */
    public static final int SPINNER_SCAN_CYCLES = 71_591;

    /** Изменение положения 0..1000 на один импульс D7 спиннера. */
    public static final int SPINNER_UNITS_PER_PULSE = 8;

    /** Длительность импульса D7 (примерно 500 мкс в тактах CPU). */
    public static final int SPINNER_PULSE_CYCLES = 1_790;

    /** Длительность IRQ-импульса спиннера (примерно 11 мкс). */
    public static final int SPINNER_IRQ_CYCLES = 39;

    /** Минимальный интервал между импульсами D7. */
    public static final int SPINNER_COOLDOWN_CYCLES = 1_790;
}
