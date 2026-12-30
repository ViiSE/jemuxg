package ru.viise.jemuxg.console.gameboy;

/**
 * Аппаратные константы Game Boy (DMG).
 */
public final class GameBoyConstants {

    public static final int CPU_CLOCK_HZ = 4_194_304;
    public static final int FRAME_CYCLES = 70_224;
    public static final int LINES = 154;
    public static final int DOTS_PER_LINE = 456;
    public static final int VISIBLE_WIDTH = 160;
    public static final int VISIBLE_HEIGHT = 144;

    public static final int VRAM_SIZE = 8 * 1024;
    public static final int WRAM_SIZE = 8 * 1024;
    public static final int OAM_SIZE = 160;
    public static final int HRAM_SIZE = 127;

    public static final int ROM_START = 0x0000;
    public static final int ROM_END = 0x7FFF;
    public static final int VRAM_START = 0x8000;
    public static final int VRAM_END = 0x9FFF;
    public static final int CARTRIDGE_RAM_START = 0xA000;
    public static final int CARTRIDGE_RAM_END = 0xBFFF;
    public static final int WRAM_START = 0xC000;
    public static final int WRAM_END = 0xDFFF;
    public static final int ECHO_START = 0xE000;
    public static final int ECHO_END = 0xFDFF;
    public static final int OAM_START = 0xFE00;
    public static final int OAM_END = 0xFE9F;
    public static final int UNUSABLE_START = 0xFEA0;
    public static final int UNUSABLE_END = 0xFEFF;
    public static final int IO_START = 0xFF00;
    public static final int IO_END = 0xFF7F;
    public static final int HRAM_START = 0xFF80;
    public static final int HRAM_END = 0xFFFE;
    public static final int IE_ADDRESS = 0xFFFF;

    public static final int JOYPAD_PORT = 0xFF00;
    public static final int SERIAL_DATA = 0xFF01;
    public static final int SERIAL_CONTROL = 0xFF02;
    public static final int TIMER_DIV = 0xFF04;
    public static final int TIMER_TIMA = 0xFF05;
    public static final int TIMER_TMA = 0xFF06;
    public static final int TIMER_TAC = 0xFF07;
    public static final int INTERRUPT_FLAG = 0xFF0F;
    public static final int AUDIO_START = 0xFF10;
    public static final int AUDIO_END = 0xFF3F;
    public static final int PPU_START = 0xFF40;
    public static final int PPU_END = 0xFF4B;
    public static final int DMA_REGISTER = 0xFF46;
    public static final int BOOT_DISABLE = 0xFF50;
    public static final int INTERRUPT_ENABLE = 0xFFFF;

    public static final int INTERRUPT_VBLANK = 0x0040;
    public static final int INTERRUPT_STAT = 0x0048;
    public static final int INTERRUPT_TIMER = 0x0050;
    public static final int INTERRUPT_SERIAL = 0x0058;
    public static final int INTERRUPT_JOYPAD = 0x0060;

    public static final int INTERRUPT_VBLANK_BIT = 0;
    public static final int INTERRUPT_STAT_BIT = 1;
    public static final int INTERRUPT_TIMER_BIT = 2;
    public static final int INTERRUPT_SERIAL_BIT = 3;
    public static final int INTERRUPT_JOYPAD_BIT = 4;

    public static final int BOOT_ROM_SIZE = 256;
    public static final int MIN_ROM_SIZE = 0x8000;
    public static final int ROM_BANK_SIZE = 0x4000;
    public static final int MAX_ROM_SIZE = 8 * 1024 * 1024;

    public static final int AUDIO_SAMPLE_RATE = 44_100;
    public static final int AUDIO_BUFFER_SIZE = 2048;

    private GameBoyConstants() {
    }
}
