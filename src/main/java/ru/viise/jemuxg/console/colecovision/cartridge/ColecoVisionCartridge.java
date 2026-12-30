package ru.viise.jemuxg.console.colecovision.cartridge;

import ru.viise.jemuxg.api.hardware.Bus;
import ru.viise.jemuxg.api.storage.Cartridge;
import ru.viise.jemuxg.api.storage.Mapper;
import ru.viise.jemuxg.api.storage.Media;
import ru.viise.jemuxg.api.storage.MediaKind;
import ru.viise.jemuxg.console.colecovision.ColecoVisionConstants;

/**
 * Картридж ColecoVision.
 *
 * <p>Поддерживается линейный ROM размером от 8 до 32 КБ кратно 8 КБ
 * (8, 16, 24 и 32 КБ). ROM отображается с {@code $8000}; адреса вне
 * образа читаются как {@code $FF}. Банк-переключаемые форматы (Megacart
 * и т. п.) пока не эмулируются.</p>
 */
public final class ColecoVisionCartridge implements Cartridge, Bus {

    private static final Mapper LINEAR_ROM = new Mapper() {
        @Override
        public long map(int address) {
            return address;
        }
    };

    private final Media media;

    public ColecoVisionCartridge(Media media) {
        if (media.kind() != MediaKind.CARTRIDGE) {
            throw new IllegalArgumentException(
                    "ColecoVision accepts cartridge media, got " + media.kind());
        }
        long size = media.size();
        if (!isSupportedSize(size)) {
            throw new IllegalArgumentException(
                    "ColecoVision ROM size must be 8..32 KB in 8 KB steps, got " + size);
        }
        this.media = media;
    }

    private static boolean isSupportedSize(long size) {
        return size >= ColecoVisionConstants.MIN_ROM_SIZE
                && size <= ColecoVisionConstants.MAX_ROM_SIZE
                && size % ColecoVisionConstants.ROM_BANK_SIZE == 0;
    }

    /**
     * Размер ROM в байтах.
     */
    public long size() {
        return media.size();
    }

    @Override
    public Media media() {
        return media;
    }

    @Override
    public Mapper mapper() {
        return LINEAR_ROM;
    }

    @Override
    public Bus bus() {
        return this;
    }

    @Override
    public int read(int address) {
        if (address < 0 || address >= media.size()) {
            return 0xFF;
        }
        int value = media.readByte(address);
        return value < 0 ? 0xFF : value;
    }

    @Override
    public void write(int address, int value) {
        // Линейный ROM не имеет регистров.
    }
}
