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

    private final Media media;
    private final byte[] data;

    public GameBoyBios(Media media) {
        if (media.kind() != MediaKind.CARTRIDGE) {
            throw new IllegalArgumentException(
                    "Game Boy boot ROM must be provided as cartridge media, got " + media.kind());
        }
        if (media.size() != GameBoyConstants.BOOT_ROM_SIZE) {
            throw new IllegalArgumentException(
                    "Game Boy DMG boot ROM must be exactly 256 bytes, got " + media.size()
                            + " bytes; files such as gba_bios.bin (16 KB) are Game Boy Advance BIOS,"
                            + " not a DMG boot ROM");
        }
        this.media = media;
        this.data = new byte[GameBoyConstants.BOOT_ROM_SIZE];
        media.read(0, data, 0, data.length);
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
