package ru.viise.jemuxg.console.gameboycolor;

import ru.viise.jemuxg.console.gameboy.GameBoyConstants;

/**
 * Аппаратные константы Game Boy Color.
 */
public final class GameBoyColorConstants {

    public static final int CPU_CLOCK_HZ = 8_388_608;
    public static final int NORMAL_CLOCK_HZ = GameBoyConstants.CPU_CLOCK_HZ;
    public static final int FRAME_CYCLES = GameBoyConstants.FRAME_CYCLES;
    public static final int LINE_CYCLES = GameBoyConstants.DOTS_PER_LINE;
    public static final int LINES = GameBoyConstants.LINES;
    public static final int VISIBLE_WIDTH = GameBoyConstants.VISIBLE_WIDTH;
    public static final int VISIBLE_HEIGHT = GameBoyConstants.VISIBLE_HEIGHT;
    public static final int VRAM_SIZE = 16 * 1024;
    public static final int WRAM_SIZE = 32 * 1024;
    public static final int OAM_SIZE = GameBoyConstants.OAM_SIZE;
    public static final int HRAM_SIZE = GameBoyConstants.HRAM_SIZE;
    public static final int BOOT_ROM_SIZE = 2304;
    public static final int AUDIO_SAMPLE_RATE = GameBoyConstants.AUDIO_SAMPLE_RATE;

    private GameBoyColorConstants() {
    }
}
