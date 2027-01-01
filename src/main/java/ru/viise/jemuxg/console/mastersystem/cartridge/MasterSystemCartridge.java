package ru.viise.jemuxg.console.mastersystem.cartridge;

import java.util.Arrays;
import ru.viise.jemuxg.api.Stateful;
import ru.viise.jemuxg.api.debug.StateReader;
import ru.viise.jemuxg.api.debug.StateWriter;
import ru.viise.jemuxg.api.hardware.Bus;
import ru.viise.jemuxg.api.storage.Cartridge;
import ru.viise.jemuxg.api.storage.Mapper;
import ru.viise.jemuxg.api.storage.Media;
import ru.viise.jemuxg.api.storage.MediaKind;
import ru.viise.jemuxg.console.mastersystem.MasterSystemConstants;

/**
 * Картридж Sega Master System: Sega mapper, до 4 МБ ROM (16-КБ банки)
 * и 16 КБ батарейной RAM (два 8-КБ банка).
 */
public final class MasterSystemCartridge implements Cartridge, Bus, Stateful {

    private static final int STATE_MAGIC = 0x534D5343;
    private static final int STATE_VERSION = 1;
    private static final int CART_RAM_SIZE = 16 * 1024;

    private final Media media;
    private final byte[] rom;
    private final int bankCount;
    private final byte[] cartRam = new byte[CART_RAM_SIZE];
    private final int[] mapperRegs = new int[4];
    private final Mapper linearMapper = new Mapper() {
        @Override
        public long map(int address) {
            return address;
        }
    };

    public MasterSystemCartridge(Media media) {
        if (media.kind() != MediaKind.CARTRIDGE) {
            throw new IllegalArgumentException(
                    "Master System accepts cartridge media, got " + media.kind());
        }
        long rawSize = media.size();
        long headerOffset = 0;
        if (rawSize > 512 && (rawSize - 512) % 8192 == 0 && rawSize % 8192 != 0) {
            headerOffset = 512;
        }
        long size = rawSize - headerOffset;
        if (size < MasterSystemConstants.MIN_ROM_SIZE
                || size > MasterSystemConstants.MAX_ROM_SIZE
                || size % 8192 != 0) {
            throw new IllegalArgumentException(
                    "Master System ROM size must be 8 KB..4 MB in 8 KB steps, got " + rawSize);
        }
        this.media = media;
        int padded = (int) (((size + 0x3FFF) / 0x4000) * 0x4000);
        this.rom = new byte[padded];
        Arrays.fill(this.rom, (byte) 0xFF);
        media.read((int) headerOffset, this.rom, 0, (int) size);
        this.bankCount = Math.max(1, padded / 0x4000);
        resetMapper();
    }

    public long size() {
        return media.size();
    }

    public int bankCount() {
        return bankCount;
    }

    public void resetMapper() {
        mapperRegs[0] = 0; // FFFC: RAM control
        mapperRegs[1] = 0; // FFFD: slot 0
        mapperRegs[2] = 1; // FFFE: slot 1
        mapperRegs[3] = 2; // FFFF: slot 2
    }

    public int mapperRegister(int index) {
        return mapperRegs[index & 3] & 0xFF;
    }

    public byte[] cartRamSnapshot() {
        return cartRam.clone();
    }

    public int readRom(int address) {
        address &= 0xFFFF;
        if (address < 0xC000) {
            if (address < 0x0400) {
                return rom[address] & 0xFF;
            }
            if (address < 0x4000) {
                return romBank(mapperRegs[1], address);
            }
            if (address < 0x8000) {
                return romBank(mapperRegs[2], address - 0x4000);
            }
            if ((mapperRegs[0] & 0x08) != 0) {
                int bank = (mapperRegs[0] & 0x04) != 0 ? 1 : 0;
                int offset = (address - 0x8000) & 0x1FFF;
                return cartRam[bank * 0x2000 + offset] & 0xFF;
            }
            return romBank(mapperRegs[3], address - 0x8000);
        }
        return 0xFF;
    }

    private int romBank(int bank, int offset) {
        int selected = bank % bankCount;
        int index = selected * 0x4000 + (offset & 0x3FFF);
        if (index < 0 || index >= rom.length) {
            return 0xFF;
        }
        return rom[index] & 0xFF;
    }

    public void writeRomArea(int address, int value) {
        address &= 0xFFFF;
        if (address >= 0x8000 && address < 0xC000
                && (mapperRegs[0] & 0x08) != 0) {
            int bank = (mapperRegs[0] & 0x04) != 0 ? 1 : 0;
            int offset = (address - 0x8000) & 0x1FFF;
            cartRam[bank * 0x2000 + offset] = (byte) (value & 0xFF);
        }
    }

    public void writeMapperRegister(int register, int value) {
        int reg = register & 3;
        mapperRegs[reg] = value & 0xFF;
    }

    @Override
    public Media media() {
        return media;
    }

    @Override
    public Mapper mapper() {
        return linearMapper;
    }

    @Override
    public Bus bus() {
        return this;
    }

    @Override
    public int read(int address) {
        return readRom(address);
    }

    @Override
    public void write(int address, int value) {
        address &= 0xFFFF;
        if (address >= 0xFFFC) {
            writeMapperRegister(address - 0xFFFC, value);
        } else {
            writeRomArea(address, value);
        }
    }

    @Override
    public void save(StateWriter writer) {
        writer.writeInt(STATE_MAGIC);
        writer.writeByte(STATE_VERSION);
        for (int value : mapperRegs) {
            writer.writeByte(value);
        }
        writer.writeBytes(cartRam);
    }

    @Override
    public void restore(StateReader reader) {
        if (reader.readInt() != STATE_MAGIC) {
            throw new IllegalArgumentException("not a Master System cartridge save state");
        }
        int version = reader.readByte();
        if (version != STATE_VERSION) {
            throw new IllegalArgumentException(
                    "unsupported Master System cartridge save state version: " + version);
        }
        for (int i = 0; i < mapperRegs.length; i++) {
            mapperRegs[i] = reader.readByte() & 0xFF;
        }
        byte[] savedRam = reader.readBytes();
        if (savedRam.length != cartRam.length) {
            throw new IllegalArgumentException("Master System cartridge RAM size mismatch");
        }
        System.arraycopy(savedRam, 0, cartRam, 0, cartRam.length);
    }
}
