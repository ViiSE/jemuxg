package ru.viise.jemuxg.console.gameboy;

import ru.viise.jemuxg.api.debug.StateReader;
import ru.viise.jemuxg.api.debug.StateWriter;
import ru.viise.jemuxg.api.hardware.AudioSink;
import ru.viise.jemuxg.api.hardware.Controller;
import ru.viise.jemuxg.console.gameboy.bios.GameBoyBiosSlot;
import ru.viise.jemuxg.console.gameboy.cartridge.GameBoyCartridgeSlot;
import ru.viise.jemuxg.hardware.audio.gameboy.GameBoyApu;
import ru.viise.jemuxg.hardware.cpu.lr35902.Lr35902Bus;
import ru.viise.jemuxg.hardware.timer.gameboy.GameBoyTimer;
import ru.viise.jemuxg.hardware.video.ppu_dmg.GameBoyPpu;

/**
 * Системная шина Game Boy (DMG).
 *
 * <p>Объединяет карту памяти, регистры ввода-вывода, таймер, PPU, APU,
 * контроллер ввода, последовательный порт и OAM DMA. Продвижение
 * системного времени выполняется через {@link #tick(int)}: каждый вызов
 * синхронизирует все компоненты на указанное число T-тактов.</p>
 */
public final class GameBoyBus implements Lr35902Bus {

    private static final int STATE_MAGIC = 0x47424253;
    private static final int STATE_VERSION = 1;

    private final byte[] wram = new byte[GameBoyConstants.WRAM_SIZE];
    private final byte[] hram = new byte[GameBoyConstants.HRAM_SIZE];
    private final GameBoyCartridgeSlot cartridgeSlot;
    private final GameBoyBiosSlot biosSlot;
    private final GameBoyPpu ppu;
    private final GameBoyTimer timer;
    private final GameBoyApu apu;
    private final GameBoyJoypad joypad;

    private long cycles;
    private int frameCycle;
    private long frameCount;
    private int interruptFlag;
    private int interruptEnable;
    private int serialData;
    private int serialControl;
    private int serialTimer;
    private int serialTransferByte;
    private boolean serialTransferActive;
    private final StringBuilder serialLog = new StringBuilder();

    private boolean bootRomActive;
    private int dmaSource;
    private int dmaIndex;
    private int dmaCycleAccumulator;

    private int unused00;
    private int unused01;
    private int unused02;
    private int unused04;

    public GameBoyBus(GameBoyCartridgeSlot cartridgeSlot, GameBoyBiosSlot biosSlot) {
        this.cartridgeSlot = cartridgeSlot;
        this.biosSlot = biosSlot;
        this.ppu = new GameBoyPpu(this::requestInterrupt);
        this.timer = new GameBoyTimer(this::requestInterrupt);
        this.apu = new GameBoyApu();
        this.joypad = new GameBoyJoypad(this::requestInterrupt);
        reset();
    }

    public void reset() {
        java.util.Arrays.fill(wram, (byte) 0);
        java.util.Arrays.fill(hram, (byte) 0);
        ppu.reset();
        timer.reset();
        apu.reset();
        joypad.reset();
        cycles = 0;
        frameCycle = 0;
        frameCount = 0;
        interruptFlag = 0;
        interruptEnable = 0;
        serialData = 0;
        serialControl = 0;
        serialTimer = 0;
        serialTransferByte = 0;
        serialTransferActive = false;
        serialLog.setLength(0);
        bootRomActive = biosSlot.isPresent();
        dmaSource = -1;
        dmaIndex = 0;
        dmaCycleAccumulator = 0;
        unused00 = 0;
        unused01 = 0;
        unused02 = 0;
        unused04 = 0;
    }

    /**
     * Состояние после штатной загрузки без загрузочного ROM (HLE).
     */
    public void applyPostBoot() {
        bootRomActive = false;
        interruptFlag = 0xE1;
        interruptEnable = 0;
        timer.applyPostBoot();
        ppu.applyPostBoot();
        apu.applyPostBoot();
    }

    public GameBoyPpu ppu() {
        return ppu;
    }

    public GameBoyTimer timer() {
        return timer;
    }

    public GameBoyApu apu() {
        return apu;
    }

    public GameBoyJoypad joypad() {
        return joypad;
    }

    public GameBoyCartridgeSlot cartridgeSlot() {
        return cartridgeSlot;
    }

    public GameBoyBiosSlot biosSlot() {
        return biosSlot;
    }

    public void connectAudio(AudioSink sink) {
        apu.connect(sink);
    }

    public void connectController(Controller controller) {
        joypad.setController(controller);
    }

    public boolean bootRomActive() {
        return bootRomActive;
    }

    public int interruptFlag() {
        return interruptFlag;
    }

    public int interruptEnable() {
        return interruptEnable;
    }

    public String serialOutput() {
        return serialLog.toString();
    }

    public void clearSerialOutput() {
        serialLog.setLength(0);
    }

    public long frameCount() {
        return frameCount;
    }

    public int frameCycle() {
        return frameCycle;
    }

    public int dmaIndex() {
        return dmaIndex;
    }

    public boolean dmaActive() {
        return dmaIndex < GameBoyConstants.OAM_SIZE && dmaSource >= 0;
    }

    public void tick(long amount) {
        if (amount <= 0) {
            return;
        }
        long remaining = amount;
        while (remaining > 0) {
            int step = 4;
            // Компоненты рассчитаны на небольшие порции, но допускают и больше.
            if (remaining < step) {
                step = (int) remaining;
            }
            advance(step);
            remaining -= step;
        }
    }

    @Override
    public void tick(int cycles) {
        if (cycles > 0) {
            advance(cycles);
        }
    }

    private void advance(int amount) {
        cycles += amount;
        frameCycle += amount;
        timer.tick(amount);
        ppu.tick(amount);
        apu.tick(amount);
        joypad.update();
        advanceSerial(amount);
        advanceDma(amount);
        cartridgeSlot.tickRtc(amount);
        while (frameCycle >= GameBoyConstants.FRAME_CYCLES) {
            frameCycle -= GameBoyConstants.FRAME_CYCLES;
            frameCount++;
        }
    }

    private void advanceSerial(int amount) {
        if (!serialTransferActive) {
            return;
        }
        serialTimer -= amount;
        while (serialTimer <= 0 && serialTransferActive) {
            serialTransferActive = false;
            serialTimer = 0;
            serialData = 0xFF;
            serialControl &= 0x7F;
            if (serialTransferByte >= 0 && serialTransferByte < 0x100) {
                serialLog.append((char) serialTransferByte);
            }
            requestInterrupt(3);
        }
    }

    private void advanceDma(int amount) {
        if (dmaSource < 0 || dmaIndex >= GameBoyConstants.OAM_SIZE) {
            return;
        }
        dmaCycleAccumulator += amount;
        while (dmaCycleAccumulator >= 4 && dmaIndex < GameBoyConstants.OAM_SIZE) {
            dmaCycleAccumulator -= 4;
            int source = (dmaSource << 8) + dmaIndex;
            int value = readBus(source);
            ppu.writeOamDirect(dmaIndex, value);
            dmaIndex++;
        }
        if (dmaIndex >= GameBoyConstants.OAM_SIZE) {
            dmaIndex = GameBoyConstants.OAM_SIZE;
        }
    }

    private void requestInterrupt(int bit) {
        if (bit >= 0 && bit < 5) {
            interruptFlag |= 1 << bit;
        }
    }

    @Override
    public int pendingInterrupts() {
        return (interruptFlag & interruptEnable) & 0x1F;
    }

    @Override
    public void acknowledgeInterrupt(int bit) {
        if (bit >= 0 && bit < 5) {
            interruptFlag &= ~(1 << bit);
        }
    }

    @Override
    public long cycles() {
        return cycles;
    }

    @Override
    public int read(int address) {
        address &= 0xFFFF;
        if (address < 0x8000) {
            if (address < 0x100 && bootRomActive) {
                return biosSlot.read(address);
            }
            return cartridgeSlot.read(address);
        }
        if (address < 0xA000) {
            return ppu.cpuReadVram(address - 0x8000);
        }
        if (address < 0xC000) {
            return cartridgeSlot.read(address);
        }
        if (address < 0xE000) {
            return wram[address - 0xC000] & 0xFF;
        }
        if (address < 0xFE00) {
            return wram[address - 0xE000] & 0xFF;
        }
        if (address < 0xFEA0) {
            return ppu.cpuReadOam(address - 0xFE00);
        }
        if (address < 0xFF00) {
            return 0x00;
        }
        if (address < 0xFF80) {
            return readIo(address);
        }
        if (address < 0xFFFF) {
            return hram[address - 0xFF80] & 0xFF;
        }
        return interruptEnable & 0xFF;
    }

    private int readBus(int address) {
        address &= 0xFFFF;
        if (address < 0x8000) {
            return cartridgeSlot.read(address);
        }
        if (address < 0xA000) {
            return ppu.cpuReadVram(address - 0x8000);
        }
        if (address < 0xC000) {
            return cartridgeSlot.read(address);
        }
        if (address < 0xE000) {
            return wram[address - 0xC000] & 0xFF;
        }
        if (address < 0xFE00) {
            return wram[address - 0xE000] & 0xFF;
        }
        if (address < 0xFEA0) {
            return ppu.cpuReadOam(address - 0xFE00);
        }
        if (address >= 0xFF80 && address < 0xFFFF) {
            return hram[address - 0xFF80] & 0xFF;
        }
        return 0xFF;
    }

    private int readIo(int address) {
        return switch (address) {
            case 0xFF00 -> joypad.read();
            case 0xFF01 -> serialData;
            case 0xFF02 -> serialControl | 0x7E;
            case 0xFF04 -> timer.read(0);
            case 0xFF05 -> timer.read(1);
            case 0xFF06 -> timer.read(2);
            case 0xFF07 -> timer.read(3);
            case 0xFF0F -> interruptFlag | 0xE0;
            case 0xFF40, 0xFF41, 0xFF42, 0xFF43, 0xFF44, 0xFF45,
                    0xFF47, 0xFF48, 0xFF49, 0xFF4A, 0xFF4B ->
                    ppu.readRegister(address - 0xFF40);
            case 0xFF46 -> ppu.dma();
            case 0xFF50 -> 0xFF;
            default -> {
                if (address >= 0xFF10 && address <= 0xFF3F) {
                    yield apu.read(address - 0xFF10);
                }
                yield 0xFF;
            }
        };
    }

    @Override
    public void write(int address, int value) {
        address &= 0xFFFF;
        value &= 0xFF;
        if (address < 0x8000) {
            cartridgeSlot.write(address, value);
            return;
        }
        if (address < 0xA000) {
            ppu.cpuWriteVram(address - 0x8000, value);
            return;
        }
        if (address < 0xC000) {
            cartridgeSlot.write(address, value);
            return;
        }
        if (address < 0xE000) {
            wram[address - 0xC000] = (byte) value;
            return;
        }
        if (address < 0xFE00) {
            wram[address - 0xE000] = (byte) value;
            return;
        }
        if (address < 0xFEA0) {
            ppu.cpuWriteOam(address - 0xFE00, value);
            return;
        }
        if (address < 0xFF00) {
            return;
        }
        if (address < 0xFF80) {
            writeIo(address, value);
            return;
        }
        if (address < 0xFFFF) {
            hram[address - 0xFF80] = (byte) value;
            return;
        }
        interruptEnable = value;
    }

    private void writeIo(int address, int value) {
        switch (address) {
            case 0xFF00 -> joypad.write(value);
            case 0xFF01 -> serialData = value;
            case 0xFF02 -> {
                serialControl = value;
                if ((value & 0x81) == 0x81) {
                    serialTransferActive = true;
                    serialTransferByte = serialData;
                    serialTimer = 4096;
                }
            }
            case 0xFF04, 0xFF05, 0xFF06, 0xFF07 -> timer.write(address - 0xFF04, value);
            case 0xFF0F -> interruptFlag = value & 0x1F;
            case 0xFF40, 0xFF41, 0xFF42, 0xFF43, 0xFF45,
                    0xFF47, 0xFF48, 0xFF49, 0xFF4A, 0xFF4B ->
                    ppu.writeRegister(address - 0xFF40, value);
            case 0xFF44 -> {
                // LY только для чтения.
            }
            case 0xFF46 -> {
                ppu.setDma(value);
                dmaSource = value;
                dmaIndex = 0;
                dmaCycleAccumulator = 0;
            }
            case 0xFF50 -> {
                if (value != 0) {
                    bootRomActive = false;
                }
            }
            default -> {
                if (address >= 0xFF10 && address <= 0xFF3F) {
                    apu.write(address - 0xFF10, value);
                }
            }
        }
    }

    public byte[] wramSnapshot() {
        return wram.clone();
    }

    public byte[] hramSnapshot() {
        return hram.clone();
    }

    public void save(StateWriter writer) {
        writer.writeInt(STATE_MAGIC);
        writer.writeInt(STATE_VERSION);
        writer.writeBytes(wram);
        writer.writeBytes(hram);
        writer.writeLong(cycles);
        writer.writeInt(frameCycle);
        writer.writeLong(frameCount);
        writer.writeByte(interruptFlag);
        writer.writeByte(interruptEnable);
        writer.writeByte(serialData);
        writer.writeByte(serialControl);
        writer.writeInt(serialTimer);
        writer.writeInt(serialTransferByte);
        writer.writeByte(serialTransferActive ? 1 : 0);
        writer.writeByte(bootRomActive ? 1 : 0);
        writer.writeInt(dmaSource);
        writer.writeInt(dmaIndex);
        writer.writeInt(dmaCycleAccumulator);
        writer.writeBytes(serialLog.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    public void restore(StateReader reader) {
        int magic = reader.readInt();
        int version = reader.readInt();
        if (magic != STATE_MAGIC || version != STATE_VERSION) {
            throw new IllegalStateException("Unsupported Game Boy bus state");
        }
        byte[] savedWram = reader.readBytes();
        byte[] savedHram = reader.readBytes();
        if (savedWram.length != wram.length || savedHram.length != hram.length) {
            throw new IllegalStateException("Game Boy memory size does not match state");
        }
        System.arraycopy(savedWram, 0, wram, 0, wram.length);
        System.arraycopy(savedHram, 0, hram, 0, hram.length);
        cycles = reader.readLong();
        frameCycle = reader.readInt();
        frameCount = reader.readLong();
        interruptFlag = reader.readByte() & 0xFF;
        interruptEnable = reader.readByte() & 0xFF;
        serialData = reader.readByte() & 0xFF;
        serialControl = reader.readByte() & 0xFF;
        serialTimer = reader.readInt();
        serialTransferByte = reader.readInt();
        serialTransferActive = reader.readByte() != 0;
        bootRomActive = reader.readByte() != 0;
        dmaSource = reader.readInt();
        dmaIndex = reader.readInt();
        dmaCycleAccumulator = reader.readInt();
        byte[] log = reader.readBytes();
        serialLog.setLength(0);
        serialLog.append(new String(log, java.nio.charset.StandardCharsets.UTF_8));
        unused00 = unused01 = unused02 = unused04 = 0;
    }
}
