package ru.viise.jemuxg.console.mastersystem.bios;

import ru.viise.jemuxg.api.storage.Media;
import ru.viise.jemuxg.api.storage.MediaKind;
import ru.viise.jemuxg.console.mastersystem.MasterSystemConstants;

/**
 * BIOS Sega Master System (8 КБ).
 */
public final class MasterSystemBios {

    private final Media media;
    private final byte[] data;

    public MasterSystemBios(Media media) {
        if (media.kind() != MediaKind.CARTRIDGE) {
            throw new IllegalArgumentException(
                    "Master System BIOS must be cartridge media, got " + media.kind());
        }
        if (media.size() != MasterSystemConstants.BIOS_SIZE) {
            throw new IllegalArgumentException(
                    "Master System BIOS must be exactly 8192 bytes, got " + media.size());
        }
        this.media = media;
        this.data = new byte[MasterSystemConstants.BIOS_SIZE];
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
