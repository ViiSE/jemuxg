package ru.viise.jemuxg.console.mastersystem;

/**
 * Аппаратные константы Sega Master System (NTSC).
 */
public final class MasterSystemConstants {

    public static final int CPU_CLOCK_HZ = 3_579_545;
    public static final int SCREEN_LINES = 262;
    public static final int CPU_CYCLES_PER_LINE = 228;
    public static final int CPU_CYCLES_PER_FRAME = 59_736;
    public static final int VDP_DOTS_PER_LINE = 342;
    public static final int VISIBLE_WIDTH = 256;
    public static final int VISIBLE_HEIGHT = 192;

    public static final int VRAM_SIZE = 16 * 1024;
    public static final int CRAM_SIZE = 32;
    public static final int RAM_SIZE = 8 * 1024;
    public static final int RAM_START = 0xC000;
    public static final int RAM_END = 0xFFFF;
    public static final int BIOS_SIZE = 8 * 1024;
    public static final int MIN_ROM_SIZE = 8 * 1024;
    public static final int MAX_ROM_SIZE = 4 * 1024 * 1024;
    public static final int ROM_BANK_SIZE = 16 * 1024;
    public static final int AUDIO_SAMPLE_RATE = 44_100;
    public static final int AUDIO_SAMPLES_PER_FRAME = 735;

    private MasterSystemConstants() {
    }
}
