package ru.viise.jemuxg.console.gameboy.bios;

import java.util.Optional;
import ru.viise.jemuxg.api.storage.Media;
import ru.viise.jemuxg.api.storage.Storage;
import ru.viise.jemuxg.api.storage.StorageSlot;

/**
 * Необязательный слот загрузочного ROM Game Boy.
 */
public final class GameBoyBiosSlot implements StorageSlot {

    private final boolean cgb;
    private GameBoyBios bios;

    public GameBoyBiosSlot() {
        this(false);
    }

    public GameBoyBiosSlot(boolean cgb) {
        this.cgb = cgb;
    }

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
        bios = new GameBoyBios(media, cgb);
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

    public void reset() {
        bios = null;
    }

    public int read(int address) {
        return bios == null ? 0xFF : bios.read(address);
    }

    public GameBoyBios bios() {
        return bios;
    }
}
