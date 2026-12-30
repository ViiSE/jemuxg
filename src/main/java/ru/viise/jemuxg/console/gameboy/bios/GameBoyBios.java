package ru.viise.jemuxg.console.gameboy.bios;

import ru.viise.jemuxg.api.storage.Media;
import ru.viise.jemuxg.api.storage.MediaKind;
import ru.viise.jemuxg.console.gameboy.GameBoyConstants;

/**
 * Загрузочный ROM Game Boy (DMG).
 *
 * <p>Загрузочный ROM DMG имеет размер ровно 256 байт и отображается в
 * адреса {@code 0x0000-0x00FF}, пока не будет отключён записью в
 * регистр {@code FF50}. Файл {@code gba_bios.bin} размером 16 КБ —
 * это BIOS Game Boy Advance, а не DMG, и не принимается.</p>
 */
public final class GameBoyBios {

    public static final int DMG_BOOT_ROM_SIZE = GameBoyConstants.BOOT_ROM_SIZE;
    public static final int CGB_BOOT_ROM_SIZE = 2304;

    private final Media media;
    private final byte[] data;
    private final boolean cgb;

    public GameBoyBios(Media media) {
        this(media, false);
    }

    public GameBoyBios(Media media, boolean cgb) {
        if (media.kind() != MediaKind.CARTRIDGE) {
            throw new IllegalArgumentException(
                    "Game Boy boot ROM must be provided as cartridge media, got " + media.kind());
        }
        int expected = cgb ? CGB_BOOT_ROM_SIZE : DMG_BOOT_ROM_SIZE;
        if (media.size() != expected) {
            String kind = cgb ? "CGB" : "DMG";
            String example = cgb
                    ? "files such as gba_bios.bin (16 KB) are Game Boy Advance BIOS"
                    : "files such as gba_bios.bin (16 KB) are Game Boy Advance BIOS";
            throw new IllegalArgumentException(
                    "Game Boy " + kind + " boot ROM must be exactly " + expected
                            + " bytes, got " + media.size() + " bytes; " + example
                            + ", not a " + kind + " boot ROM");
        }
        this.media = media;
        this.cgb = cgb;
        this.data = new byte[expected];
        media.read(0, data, 0, data.length);
    }

    public boolean cgb() {
        return cgb;
    }

    public Media media() {
        return media;
    }

    public long size() {
        return data.length;
    }

    public int read(int address) {
        if (address < 0 || address >= data.length) {
            return 0xFF;
        }
        return data[address] & 0xFF;
    }
}
