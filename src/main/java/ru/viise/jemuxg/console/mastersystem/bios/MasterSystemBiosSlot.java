package ru.viise.jemuxg.console.mastersystem.bios;

import java.util.Optional;
import ru.viise.jemuxg.api.storage.Media;
import ru.viise.jemuxg.api.storage.Storage;
import ru.viise.jemuxg.api.storage.StorageSlot;

/**
 * Слот BIOS Sega Master System.
 */
public final class MasterSystemBiosSlot implements StorageSlot {

    private MasterSystemBios bios;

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
        return Optional.empty();
    }

    @Override
    public void insert(Media media) {
        bios = new MasterSystemBios(media);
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

    public int read(int address) {
        return bios == null ? 0xFF : bios.read(address);
    }

    public MasterSystemBios bios() {
        return bios;
    }
}
