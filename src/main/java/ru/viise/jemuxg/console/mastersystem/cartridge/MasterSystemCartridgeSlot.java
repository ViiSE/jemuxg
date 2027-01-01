package ru.viise.jemuxg.console.mastersystem.cartridge;

import java.util.Optional;
import ru.viise.jemuxg.api.hardware.Bus;
import ru.viise.jemuxg.api.storage.Media;
import ru.viise.jemuxg.api.storage.Storage;
import ru.viise.jemuxg.api.storage.StorageSlot;

/**
 * Слот картриджа Sega Master System.
 */
public final class MasterSystemCartridgeSlot implements StorageSlot, Bus {

    private MasterSystemCartridge cartridge;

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
        cartridge = new MasterSystemCartridge(media);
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
        return cartridge == null ? 0xFF : cartridge.readRom(address);
    }

    @Override
    public void write(int address, int value) {
        if (cartridge != null) {
            cartridge.writeRomArea(address, value);
        }
    }

    public void writeMapper(int address, int value) {
        if (cartridge != null && address >= 0xFFFC && address <= 0xFFFF) {
            cartridge.writeMapperRegister(address - 0xFFFC, value);
        }
    }

    public void resetMapper() {
        if (cartridge != null) {
            cartridge.resetMapper();
        }
    }

    public MasterSystemCartridge cartridge() {
        return cartridge;
    }
}
