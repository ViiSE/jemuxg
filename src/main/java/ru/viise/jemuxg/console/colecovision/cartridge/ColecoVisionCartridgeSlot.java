package ru.viise.jemuxg.console.colecovision.cartridge;

import java.util.Optional;
import ru.viise.jemuxg.api.hardware.Bus;
import ru.viise.jemuxg.api.storage.Media;
import ru.viise.jemuxg.api.storage.Storage;
import ru.viise.jemuxg.api.storage.StorageSlot;

/**
 * Слот картриджа ColecoVision.
 *
 * <p>Принимает только {@link ru.viise.jemuxg.api.storage.MediaKind#CARTRIDGE}.
 * Пустой слот читается как {@code 0xFF}, запись игнорируется.</p>
 */
public final class ColecoVisionCartridgeSlot implements StorageSlot, Bus {

    private ColecoVisionCartridge cartridge;

    @Override
    public String id() {
        return "cartridge";
    }

    @Override
    public boolean isPresent() {
        return cartridge != null;
    }

    @Override
    public Optional<Storage> storage() {
        return Optional.ofNullable(cartridge);
    }

    @Override
    public void insert(Media media) {
        cartridge = new ColecoVisionCartridge(media);
    }

    @Override
    public Media eject() {
        if (cartridge == null) {
            return null;
        }
        Media ejected = cartridge.media();
        cartridge = null;
        return ejected;
    }

    @Override
    public int read(int address) {
        return cartridge == null ? 0xFF : cartridge.read(address);
    }

    @Override
    public void write(int address, int value) {
        if (cartridge != null) {
            cartridge.write(address, value);
        }
    }

    public ColecoVisionCartridge cartridge() {
        return cartridge;
    }
}
