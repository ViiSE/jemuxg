package ru.viise.jemuxg.console.colecovision.bios;

import java.util.Optional;
import ru.viise.jemuxg.api.hardware.Bus;
import ru.viise.jemuxg.api.storage.Media;
import ru.viise.jemuxg.api.storage.Storage;
import ru.viise.jemuxg.api.storage.StorageSlot;

/**
 * Слот BIOS ColecoVision.
 *
 * <p>Принимает только {@link ru.viise.jemuxg.api.storage.MediaKind#CARTRIDGE}
 * размером ровно 8 КБ. Пустой слот читается как {@code 0xFF}, запись
 * игнорируется. Без BIOS машина запускается с нулевого адреса, но
 * реальные игры требуют загруженный BIOS.</p>
 */
public final class ColecoVisionBiosSlot implements StorageSlot, Bus {

    private ColecoVisionBios bios;

    @Override
    public String id() {
        return "bios";
    }

    @Override
    public boolean isPresent() {
        return bios != null;
    }

    @Override
    public Optional<Storage> storage() {
        return Optional.ofNullable(bios);
    }

    @Override
    public void insert(Media media) {
        bios = new ColecoVisionBios(media);
    }

    @Override
    public Media eject() {
        if (bios == null) {
            return null;
        }
        Media ejected = bios.media();
        bios = null;
        return ejected;
    }

    @Override
    public int read(int address) {
        return bios == null ? 0xFF : bios.read(address);
    }

    @Override
    public void write(int address, int value) {
        if (bios != null) {
            bios.write(address, value);
        }
    }

    public ColecoVisionBios bios() {
        return bios;
    }
}
