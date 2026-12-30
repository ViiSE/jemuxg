package ru.viise.jemuxg.console.colecovision.bios;

import ru.viise.jemuxg.api.hardware.Bus;
import ru.viise.jemuxg.api.storage.Media;
import ru.viise.jemuxg.api.storage.MediaKind;
import ru.viise.jemuxg.api.storage.Storage;
import ru.viise.jemuxg.console.colecovision.ColecoVisionConstants;

/**
 * BIOS ColecoVision.
 *
 * <p>BIOS занимает ровно 8 КБ и отображается по адресам {@code $0000–$1FFF}.
 * Запись в BIOS игнорируется, чтение за пределами образа возвращает
 * {@code $FF}.</p>
 */
public final class ColecoVisionBios implements Storage, Bus {

    private final Media media;

    public ColecoVisionBios(Media media) {
        if (media.kind() != MediaKind.CARTRIDGE) {
            throw new IllegalArgumentException(
                    "ColecoVision BIOS accepts cartridge media, got " + media.kind());
        }
        if (media.size() != ColecoVisionConstants.BIOS_SIZE) {
            throw new IllegalArgumentException(
                    "ColecoVision BIOS must be exactly "
                            + ColecoVisionConstants.BIOS_SIZE
                            + " bytes, got " + media.size());
        }
        this.media = media;
    }

    /**
     * Размер BIOS в байтах.
     */
    public long size() {
        return media.size();
    }

    @Override
    public Media media() {
        return media;
    }

    @Override
    public Bus bus() {
        return this;
    }

    @Override
    public int read(int address) {
        if (address < 0 || address >= ColecoVisionConstants.BIOS_SIZE) {
            return 0xFF;
        }
        int value = media.readByte(address);
        return value < 0 ? 0xFF : value;
    }

    @Override
    public void write(int address, int value) {
        // BIOS — масочный ROM, запись игнорируется.
    }
}
