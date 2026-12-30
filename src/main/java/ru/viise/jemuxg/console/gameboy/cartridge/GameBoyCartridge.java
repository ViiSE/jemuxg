package ru.viise.jemuxg.console.gameboy.cartridge;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import ru.viise.jemuxg.api.Stateful;
import ru.viise.jemuxg.api.debug.StateReader;
import ru.viise.jemuxg.api.debug.StateWriter;
import ru.viise.jemuxg.api.hardware.Bus;
import ru.viise.jemuxg.api.storage.Cartridge;
import ru.viise.jemuxg.api.storage.Mapper;
import ru.viise.jemuxg.api.storage.Media;
import ru.viise.jemuxg.api.storage.MediaKind;
import ru.viise.jemuxg.console.gameboy.GameBoyConstants;

/**
 * Картридж Game Boy (DMG) с поддержкой MBC1, MBC2, MBC3 (включая RTC),
 * MBC5 и простых ROM-only картриджей.
 *
 * <p>Заголовок читается из ROM: название ({@code 0x134-0x143}), тип
 * маппера ({@code 0x147}) и коды размеров ROM/RAM ({@code 0x148-0x149}).
 * Адреса {@code 0x0000-0x7FFF} отведены под ROM, {@code 0xA000-0xBFFF}
 * под внешнюю RAM либо регистры часов RTC.</p>
 */
public final class GameBoyCartridge implements Cartridge, Bus, Stateful {

    private static final int STATE_MAGIC = 0x47424352;
    private static final int STATE_VERSION = 1;
    private static final int ROM_BANK_SIZE = GameBoyConstants.ROM_BANK_SIZE;
    private static final long RTC_CYCLES_PER_SECOND = GameBoyConstants.CPU_CLOCK_HZ;

    private static final int MAPPER_ROM_ONLY = 0;
    private static final int MAPPER_MBC1 = 1;
    private static final int MAPPER_MBC2 = 2;
    private static final int MAPPER_MBC3 = 3;
    private static final int MAPPER_MBC5 = 4;

    private final Media media;
    private final byte[] rom;
    private final String title;
    private final int mapperCode;
    private final boolean hasRtc;

    private byte[] ram;
    private int ramSize;
    private boolean ramEnabled;
    private int romBankLow;
    private int romBankHigh;
    private int ramBank;
    private int bankingMode;
    private int rtcSelect;
    private int latchPrevious;

    private int rtcSeconds;
    private int rtcMinutes;
    private int rtcHours;
    private int rtcDayCounter;
    private boolean rtcHalted;
    private boolean rtcCarry;
    private long rtcCycleAccumulator;
    private final int[] latchedRtc = new int[5];

    private final Mapper mapper = new Mapper() {
        @Override
        public long map(int address) {
            if (address >= 0 && address < 0x4000) {
                return romOffset(0) + address;
            }
            if (address >= 0x4000 && address < 0x8000) {
                return romOffset(1) + (address - 0x4000);
            }
            return -1;
        }
    };

    public GameBoyCartridge(Media media) {
        if (media.kind() != MediaKind.CARTRIDGE) {
            throw new IllegalArgumentException(
                    "Game Boy accepts cartridge media, got " + media.kind());
        }
        long size = media.size();
        if (size < GameBoyConstants.MIN_ROM_SIZE || size > GameBoyConstants.MAX_ROM_SIZE
                || size % ROM_BANK_SIZE != 0) {
            throw new IllegalArgumentException(
                    "Game Boy ROM size must be a multiple of 16 KB from 32 KB to 8 MB, got " + size);
        }
        this.media = media;
        this.rom = new byte[(int) size];
        media.read(0, rom, 0, rom.length);
        this.mapperCode = mapMapperType(rom[0x147] & 0xFF);
        this.hasRtc = mapperCode == MAPPER_MBC3
                && ((rom[0x147] & 0xFF) == 0x0F || (rom[0x147] & 0xFF) == 0x10);
        this.title = parseTitle(rom);
        this.ramSize = mapRamSize(rom[0x149] & 0xFF, mapperCode);
        this.ram = new byte[ramSize];
        resetMapper();
    }

    private static int mapMapperType(int type) {
        return switch (type) {
            case 0x00, 0x08, 0x09 -> MAPPER_ROM_ONLY;
            case 0x01, 0x02, 0x03 -> MAPPER_MBC1;
            case 0x05, 0x06 -> MAPPER_MBC2;
            case 0x0F, 0x10, 0x11, 0x12, 0x13 -> MAPPER_MBC3;
            case 0x19, 0x1A, 0x1B, 0x1C, 0x1D, 0x1E -> MAPPER_MBC5;
            default -> throw new IllegalArgumentException(
                    String.format("Unsupported Game Boy cartridge type 0x%02X", type));
        };
    }

    private static int mapRamSize(int code, int mapper) {
        if (mapper == MAPPER_MBC2) {
            return 512;
        }
        return switch (code) {
            case 0 -> 0;
            case 1 -> 2048;
            case 2 -> 8192;
            case 3 -> 32768;
            case 4 -> 131072;
            case 5 -> 65536;
            default -> throw new IllegalArgumentException(
                    String.format("Unsupported Game Boy RAM size code 0x%02X", code));
        };
    }

    private static String parseTitle(byte[] rom) {
        int length = 0;
        while (length < 16 && rom[0x134 + length] != 0) {
            length++;
        }
        return new String(rom, 0x134, length, StandardCharsets.US_ASCII);
    }

    private void resetMapper() {
        ramEnabled = false;
        romBankLow = 1;
        romBankHigh = 0;
        ramBank = 0;
        bankingMode = 0;
        rtcSelect = 0;
        latchPrevious = 0;
        rtcSeconds = 0;
        rtcMinutes = 0;
        rtcHours = 0;
        rtcDayCounter = 0;
        rtcHalted = false;
        rtcCarry = false;
        rtcCycleAccumulator = 0;
        Arrays.fill(latchedRtc, 0);
        latchedRtc[0] = 0;
        if (ram != null) {
            Arrays.fill(ram, (byte) 0);
        }
    }

    public String title() {
        return title;
    }

    public int mapperType() {
        return mapperCode;
    }

    public int ramSize() {
        return ramSize;
    }

    public int romBankCount() {
        return Math.max(2, rom.length / ROM_BANK_SIZE);
    }

    public boolean hasRtc() {
        return hasRtc;
    }

    public byte[] ramSnapshot() {
        return ram == null ? new byte[0] : ram.clone();
    }

    public int rtcSeconds() {
        return rtcSeconds;
    }

    public int rtcMinutes() {
        return rtcMinutes;
    }

    public int rtcHours() {
        return rtcHours;
    }

    public int rtcDayCounter() {
        return rtcDayCounter;
    }

    public boolean rtcHalted() {
        return rtcHalted;
    }

    @Override
    public Media media() {
        return media;
    }

    @Override
    public Mapper mapper() {
        return mapper;
    }

    @Override
    public Bus bus() {
        return this;
    }

    /**
     * Продвижение часов RTC на указанное число тактов CPU.
     */
    public void tickRtc(long cycles) {
        if (!hasRtc || rtcHalted) {
            return;
        }
        rtcCycleAccumulator += cycles;
        while (rtcCycleAccumulator >= RTC_CYCLES_PER_SECOND) {
            rtcCycleAccumulator -= RTC_CYCLES_PER_SECOND;
            advanceRtcSecond();
        }
    }

    private void advanceRtcSecond() {
        rtcSeconds++;
        if (rtcSeconds >= 60) {
            rtcSeconds = 0;
            rtcMinutes++;
            if (rtcMinutes >= 60) {
                rtcMinutes = 0;
                rtcHours++;
                if (rtcHours >= 24) {
                    rtcHours = 0;
                    rtcDayCounter++;
                    if (rtcDayCounter > 511) {
                        rtcDayCounter = 0;
                        rtcCarry = true;
                    }
                }
            }
        }
    }

    private long romOffset(int upperBank) {
        int banks = romBankCount();
        int bank;
        if (mapperCode == MAPPER_MBC1) {
            int low = romBankLow;
            if (upperBank == 0) {
                bank = bankingMode == 1 ? (romBankHigh << 5) : 0;
            } else {
                bank = ((romBankHigh << 5) | low) & 0x1F;
                if (bank == 0) {
                    bank = 1;
                }
            }
        } else if (mapperCode == MAPPER_MBC2) {
            if (upperBank == 0) {
                bank = 0;
            } else {
                bank = romBankLow & 0x0F;
                if (bank == 0) {
                    bank = 1;
                }
            }
        } else if (mapperCode == MAPPER_MBC3) {
            if (upperBank == 0) {
                bank = 0;
            } else {
                bank = romBankLow;
                if (bank == 0) {
                    bank = 1;
                }
            }
        } else if (mapperCode == MAPPER_MBC5) {
            bank = upperBank == 0 ? 0 : (romBankLow | (romBankHigh << 8));
        } else {
            bank = upperBank;
        }
        bank %= banks;
        return (long) bank * ROM_BANK_SIZE;
    }

    @Override
    public int read(int address) {
        if (address < 0) {
            return 0xFF;
        }
        if (address < 0x4000) {
            return rom[(int) (romOffset(0) + address)] & 0xFF;
        }
        if (address < 0x8000) {
            return rom[(int) (romOffset(1) + address - 0x4000)] & 0xFF;
        }
        if (address >= 0xA000 && address < 0xC000) {
            return readRam(address);
        }
        return 0xFF;
    }

    private int readRam(int address) {
        if (mapperCode == MAPPER_MBC2) {
            if (!ramEnabled) {
                return 0xFF;
            }
            int index = address & 0x01FF;
            return 0xF0 | (ram[index] & 0x0F);
        }
        if (!ramEnabled || ramSize == 0) {
            return 0xFF;
        }
        if (mapperCode == MAPPER_MBC3 && rtcSelect >= 0x08 && rtcSelect <= 0x0C) {
            return latchedRtc[rtcSelect - 0x08] & 0xFF;
        }
        int offset = ramOffset(address);
        return ram[offset] & 0xFF;
    }

    private int ramOffset(int address) {
        int offset = address & 0x1FFF;
        int bankSize = ramSize >= 0x2000 ? 0x2000 : Math.max(1, ramSize);
        int bank = switch (mapperCode) {
            case MAPPER_MBC1 -> bankingMode == 1 ? romBankHigh : 0;
            case MAPPER_MBC3 -> rtcSelect < 4 ? rtcSelect : 0;
            case MAPPER_MBC5 -> ramBank;
            default -> 0;
        };
        int maxBank = Math.max(1, ramSize / bankSize);
        bank %= maxBank;
        int addressInRam = bank * bankSize + (offset % bankSize);
        return Math.min(addressInRam, Math.max(0, ramSize - 1));
    }

    @Override
    public void write(int address, int value) {
        value &= 0xFF;
        if (address < 0x8000) {
            writeMapper(address, value);
        } else if (address >= 0xA000 && address < 0xC000) {
            writeRam(address, value);
        }
    }

    private void writeMapper(int address, int value) {
        switch (mapperCode) {
            case MAPPER_ROM_ONLY -> {
                // ROM-only картриджи не имеют переключателей.
            }
            case MAPPER_MBC1 -> {
                if (address < 0x2000) {
                    ramEnabled = (value & 0x0F) == 0x0A;
                } else if (address < 0x4000) {
                    int bank = value & 0x1F;
                    romBankLow = bank == 0 ? 1 : bank;
                } else if (address < 0x6000) {
                    romBankHigh = value & 0x03;
                } else {
                    bankingMode = value & 0x01;
                }
            }
            case MAPPER_MBC2 -> {
                if ((address & 0x0100) == 0) {
                    ramEnabled = (value & 0x0F) == 0x0A;
                } else {
                    int bank = value & 0x0F;
                    romBankLow = bank == 0 ? 1 : bank;
                }
            }
            case MAPPER_MBC3 -> {
                if (address < 0x2000) {
                    ramEnabled = (value & 0x0F) == 0x0A;
                } else if (address < 0x4000) {
                    int bank = value & 0x7F;
                    romBankLow = bank == 0 ? 1 : bank;
                } else if (address < 0x6000) {
                    rtcSelect = value & 0x0F;
                    if (rtcSelect < 4) {
                        ramBank = rtcSelect;
                    }
                } else {
                    if (latchPrevious == 0 && value == 1) {
                        latchRtc();
                    }
                    latchPrevious = value;
                }
            }
            case MAPPER_MBC5 -> {
                if (address < 0x2000) {
                    ramEnabled = (value & 0x0F) == 0x0A;
                } else if (address < 0x3000) {
                    romBankLow = value & 0xFF;
                } else if (address < 0x4000) {
                    romBankHigh = value & 0x01;
                } else if (address < 0x6000) {
                    ramBank = value & 0x0F;
                }
            }
            default -> {
                // Неизвестный маппер не встречается: проверен в конструкторе.
            }
        }
    }

    private void writeRam(int address, int value) {
        if (mapperCode == MAPPER_MBC2) {
            if (!ramEnabled) {
                return;
            }
            ram[address & 0x01FF] = (byte) (value & 0x0F);
            return;
        }
        if (!ramEnabled || ramSize == 0) {
            return;
        }
        if (mapperCode == MAPPER_MBC3 && rtcSelect >= 0x08 && rtcSelect <= 0x0C) {
            writeRtcRegister(rtcSelect - 0x08, value);
            return;
        }
        ram[ramOffset(address)] = (byte) value;
    }

    private void latchRtc() {
        latchedRtc[0] = rtcSeconds & 0x3F;
        latchedRtc[1] = rtcMinutes & 0x3F;
        latchedRtc[2] = rtcHours & 0x1F;
        latchedRtc[3] = rtcDayCounter & 0xFF;
        latchedRtc[4] = ((rtcDayCounter >> 8) & 0x01)
                | (rtcHalted ? 0x40 : 0)
                | (rtcCarry ? 0x80 : 0);
    }

    private void writeRtcRegister(int index, int value) {
        switch (index) {
            case 0 -> rtcSeconds = value % 60;
            case 1 -> rtcMinutes = value % 60;
            case 2 -> rtcHours = value % 24;
            case 3 -> rtcDayCounter = (rtcDayCounter & 0x100) | value;
            case 4 -> {
                rtcDayCounter = (rtcDayCounter & 0xFF) | ((value & 1) << 8);
                rtcHalted = (value & 0x40) != 0;
                rtcCarry = (value & 0x80) != 0;
            }
            default -> {
                // Нет такого регистра.
            }
        }
        latchRtc();
    }

    @Override
    public void save(StateWriter writer) {
        writer.writeInt(STATE_MAGIC);
        writer.writeInt(STATE_VERSION);
        writer.writeInt(mapperCode);
        writer.writeByte(ramEnabled ? 1 : 0);
        writer.writeByte(romBankLow);
        writer.writeByte(romBankHigh);
        writer.writeByte(ramBank);
        writer.writeByte(bankingMode);
        writer.writeByte(rtcSelect);
        writer.writeByte(latchPrevious);
        writer.writeInt(rtcSeconds);
        writer.writeInt(rtcMinutes);
        writer.writeInt(rtcHours);
        writer.writeInt(rtcDayCounter);
        writer.writeByte(rtcHalted ? 1 : 0);
        writer.writeByte(rtcCarry ? 1 : 0);
        writer.writeLong(rtcCycleAccumulator);
        for (int value : latchedRtc) {
            writer.writeByte(value);
        }
        writer.writeInt(ramSize);
        writer.writeInt(ram == null ? 0 : ram.length);
        if (ram != null) {
            writer.writeBytes(ram);
        }
    }

    @Override
    public void restore(StateReader reader) {
        int magic = reader.readInt();
        int version = reader.readInt();
        if (magic != STATE_MAGIC || version != STATE_VERSION) {
            throw new IllegalStateException("Unsupported Game Boy cartridge state");
        }
        int savedMapper = reader.readInt();
        if (savedMapper != mapperCode) {
            throw new IllegalArgumentException("Cartridge mapper does not match state");
        }
        ramEnabled = reader.readByte() != 0;
        romBankLow = reader.readByte() & 0xFF;
        romBankHigh = reader.readByte() & 0xFF;
        ramBank = reader.readByte() & 0xFF;
        bankingMode = reader.readByte() & 0xFF;
        rtcSelect = reader.readByte() & 0xFF;
        latchPrevious = reader.readByte() & 0xFF;
        rtcSeconds = reader.readInt();
        rtcMinutes = reader.readInt();
        rtcHours = reader.readInt();
        rtcDayCounter = reader.readInt();
        rtcHalted = reader.readByte() != 0;
        rtcCarry = reader.readByte() != 0;
        rtcCycleAccumulator = reader.readLong();
        for (int i = 0; i < latchedRtc.length; i++) {
            latchedRtc[i] = reader.readByte() & 0xFF;
        }
        int savedRamSize = reader.readInt();
        int length = reader.readInt();
        if (savedRamSize != ramSize || length != (ram == null ? 0 : ram.length)) {
            throw new IllegalArgumentException("Cartridge RAM size does not match state");
        }
        if (ram != null) {
            byte[] restored = reader.readBytes();
            if (restored.length != ram.length) {
                throw new IllegalArgumentException("Cartridge RAM length does not match state");
            }
            System.arraycopy(restored, 0, ram, 0, restored.length);
        }
    }
}
