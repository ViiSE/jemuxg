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
    private static final int STATE_VERSION = 2;

    private final boolean cgb;
    private final byte[] wram = new byte[32 * 1024];
    private final byte[] hram = new byte[GameBoyConstants.HRAM_SIZE];
    private final GameBoyCartridgeSlot cartridgeSlot;
    private final GameBoyBiosSlot biosSlot;
    private final GameBoyPpu ppu;
    private final GameBoyTimer timer;
    private final GameBoyApu apu;
    private final GameBoyJoypad joypad;

    private boolean doubleSpeed;
    private int key0;
    private int key1;
    private int vbk;
    private int svbk;
    private int rp;
    private int opri;
    private final int[] cgbRegisters = new int[6];
    private int hdmaSource;
    private int hdmaDest;
    private int hdmaRemaining;
    private boolean hdmaActive;
    private boolean hdmaHblank;
    private int hdmaStall;
    private int lastPpuMode;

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
        this(cartridgeSlot, biosSlot, false);
    }

    public GameBoyBus(GameBoyCartridgeSlot cartridgeSlot, GameBoyBiosSlot biosSlot,
            boolean cgb) {
        this.cartridgeSlot = cartridgeSlot;
        this.biosSlot = biosSlot;
        this.cgb = cgb;
        this.ppu = new GameBoyPpu(this::requestInterrupt, cgb);
        this.timer = new GameBoyTimer(this::requestInterrupt);
        this.apu = new GameBoyApu();
        this.joypad = new GameBoyJoypad(this::requestInterrupt);
        reset();
    }

    public boolean isCgb() {
        return cgb;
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
        doubleSpeed = false;
        key0 = 0;
        key1 = 0;
        vbk = 0;
        svbk = 0;
        rp = 0;
        opri = 0;
        java.util.Arrays.fill(cgbRegisters, 0);
        hdmaSource = 0;
        hdmaDest = 0;
        hdmaRemaining = 0;
        hdmaActive = false;
        hdmaHblank = false;
        hdmaStall = 0;
        lastPpuMode = ppu.mode();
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

    /**
     * HLE-состояние после загрузки Game Boy Color.
     */
    public void applyPostBootCgb() {
        bootRomActive = false;
        interruptFlag = 0xE1;
        interruptEnable = 0;
        key0 = 0x80;
        key1 = 0;
        vbk = 0;
        svbk = 0;
        ppu.setVramBank(0);
        timer.applyPostBoot();
        ppu.applyPostBootCgb();
        apu.applyPostBoot();
        lastPpuMode = ppu.mode();
    }

    public boolean doubleSpeed() {
        return doubleSpeed;
    }

    public int key1() {
        return (doubleSpeed ? 0x80 : 0) | (key1 & 1);
    }

    public int vbk() {
        return vbk & 1;
    }

    public int svbk() {
        return svbk & 7;
    }

    private int selectedWramBank() {
        int bank = svbk & 7;
        return bank == 0 ? 1 : bank;
    }

    @Override
    public void onStop() {
        if (cgb && (key1 & 1) != 0) {
            doubleSpeed = !doubleSpeed;
            key1 = 0;
        }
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
        if (hdmaStall > 0) {
            int stall = Math.min(hdmaStall, amount);
            hdmaStall -= stall;
            cycles += amount;
            // Во время GDMA процессор ждёт; системное время идёт.
            boolean wasDouble = doubleSpeed;
            int peripheral = wasDouble ? amount / 2 : amount;
            frameCycle += peripheral;
            timer.tick(amount);
            ppu.tick(peripheral);
            apu.tick(peripheral);
            joypad.update();
            advanceSerial(amount);
            advanceDma(amount);
            cartridgeSlot.tickRtc(amount);
            while (frameCycle >= GameBoyConstants.FRAME_CYCLES) {
                frameCycle -= GameBoyConstants.FRAME_CYCLES;
                frameCount++;
            }
            lastPpuMode = ppu.mode();
            return;
        }
        cycles += amount;
        int peripheral = doubleSpeed ? amount / 2 : amount;
        frameCycle += peripheral;
        timer.tick(amount);
        int beforeMode = lastPpuMode;
        int beforeLine = ppu.line();
        ppu.tick(peripheral);
        if (cgb && hdmaActive && hdmaHblank && !doubleSpeed) {
            if ((ppu.lcdc() & 0x80) == 0) {
                while (hdmaActive) {
                    runHdmaBlock();
                }
            } else if (ppu.mode() == GameBoyPpu.MODE_HBLANK
                    && (beforeMode != GameBoyPpu.MODE_HBLANK
                            || ppu.line() != beforeLine)) {
                runHdmaBlock();
            }
        } else if (cgb && hdmaActive && hdmaHblank && doubleSpeed) {
            if ((ppu.lcdc() & 0x80) == 0) {
                while (hdmaActive) {
                    runHdmaBlock();
                }
            } else if (ppu.mode() == GameBoyPpu.MODE_HBLANK
                    && (beforeMode != GameBoyPpu.MODE_HBLANK
                            || ppu.line() != beforeLine)) {
                runHdmaBlock();
            }
        }
        apu.tick(peripheral);
        joypad.update();
        advanceSerial(amount);
        advanceDma(amount);
        cartridgeSlot.tickRtc(amount);
        while (frameCycle >= GameBoyConstants.FRAME_CYCLES) {
            frameCycle -= GameBoyConstants.FRAME_CYCLES;
            frameCount++;
        }
        lastPpuMode = ppu.mode();
    }

    private void runHdmaBlock() {
        if (!hdmaActive || hdmaRemaining <= 0) {
            hdmaActive = false;
            return;
        }
        int bank = vbk & 1;
        int src = hdmaSource & 0xFFFF;
        int dst = hdmaDest & 0x1FFF;
        for (int i = 0; i < 16; i++) {
            int value = readBus((src + i) & 0xFFFF);
            ppu.writeVramBankRaw(bank, (dst + i) & 0x1FFF, value);
        }
        hdmaSource = (src + 16) & 0xFFFF;
        hdmaDest = (dst + 16) & 0x1FFF;
        hdmaRemaining--;
        if (hdmaRemaining <= 0) {
            hdmaActive = false;
            hdmaHblank = false;
            hdmaRemaining = 0;
        }
    }

    private void writeHdma5(int value) {
        if ((value & 0x80) == 0) {
            if (hdmaActive) {
                hdmaActive = false;
                hdmaHblank = false;
                hdmaRemaining = 0;
                return;
            }
            int blocks = (value & 0x7F) + 1;
            hdmaRemaining = blocks;
            hdmaActive = true;
            hdmaHblank = false;
            while (hdmaActive) {
                runHdmaBlock();
            }
            hdmaStall += blocks * 8;
        } else {
            int blocks = (value & 0x7F) + 1;
            hdmaRemaining = blocks;
            hdmaActive = true;
            hdmaHblank = true;
            if ((ppu.lcdc() & 0x80) == 0) {
                while (hdmaActive) {
                    runHdmaBlock();
                }
            }
        }
    }

    private int readHdma5() {
        if (hdmaActive) {
            return (hdmaRemaining - 1) & 0x7F;
        }
        return 0xFF;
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
            if (cgb && bootRomActive && address < 0x900
                    && !(address >= 0x100 && address < 0x200)) {
                return biosSlot.read(address);
            }
            if (!cgb && address < 0x100 && bootRomActive) {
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
        if (address < 0xD000) {
            return wram[address - 0xC000] & 0xFF;
        }
        if (address < 0xE000) {
            if (cgb) {
                return wram[selectedWramBank() * 0x1000 + (address - 0xD000)] & 0xFF;
            }
            return wram[address - 0xC000] & 0xFF;
        }
        if (address < 0xFE00) {
            if (cgb) {
                int offset = address - 0xE000;
                if (offset < 0x1000) {
                    return wram[offset] & 0xFF;
                }
                return wram[selectedWramBank() * 0x1000
                        + (offset - 0x1000)] & 0xFF;
            }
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
        if (address < 0xD000) {
            return wram[address - 0xC000] & 0xFF;
        }
        if (address < 0xE000) {
            if (cgb) {
                return wram[selectedWramBank() * 0x1000 + (address - 0xD000)] & 0xFF;
            }
            return wram[address - 0xC000] & 0xFF;
        }
        if (address < 0xFE00) {
            if (cgb) {
                int offset = address - 0xE000;
                if (offset < 0x1000) {
                    return wram[offset] & 0xFF;
                }
                return wram[selectedWramBank() * 0x1000
                        + (offset - 0x1000)] & 0xFF;
            }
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
            case 0xFF4C -> cgb ? key0 : 0xFF;
            case 0xFF4D -> cgb ? (key1() | 0x7E) : 0xFF;
            case 0xFF4F -> cgb ? (0xFE | (vbk & 1)) : 0xFF;
            case 0xFF50 -> 0xFF;
            case 0xFF51 -> cgb ? ((hdmaSource >>> 8) & 0xFF) : 0xFF;
            case 0xFF52 -> cgb ? (hdmaSource & 0xF0) : 0xFF;
            case 0xFF53 -> cgb ? ((hdmaDest >>> 8) & 0x1F) : 0xFF;
            case 0xFF54 -> cgb ? (hdmaDest & 0xF0) : 0xFF;
            case 0xFF55 -> cgb ? readHdma5() : 0xFF;
            case 0xFF56 -> cgb ? (rp | 0x3E) : 0xFF;
            case 0xFF68, 0xFF69, 0xFF6A, 0xFF6B ->
                    cgb ? ppu.readColorRegister(address - 0xFF68) : 0xFF;
            case 0xFF6C -> cgb ? (opri | 0xFE) : 0xFF;
            case 0xFF70 -> cgb ? (0xF8 | (svbk & 7)) : 0xFF;
            case 0xFF72, 0xFF73, 0xFF74, 0xFF75 ->
                    cgb ? cgbRegisters[address - 0xFF72] : 0xFF;
            case 0xFF76 -> cgb ? apu.pcm12() : 0xFF;
            case 0xFF77 -> cgb ? apu.pcm34() : 0xFF;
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
        if (address < 0xD000) {
            wram[address - 0xC000] = (byte) value;
            return;
        }
        if (address < 0xE000) {
            if (cgb) {
                wram[selectedWramBank() * 0x1000 + (address - 0xD000)]
                        = (byte) value;
            } else {
                wram[address - 0xC000] = (byte) value;
            }
            return;
        }
        if (address < 0xFE00) {
            if (cgb) {
                int offset = address - 0xE000;
                if (offset < 0x1000) {
                    wram[offset] = (byte) value;
                } else {
                    wram[selectedWramBank() * 0x1000
                            + (offset - 0x1000)] = (byte) value;
                }
            } else {
                wram[address - 0xE000] = (byte) value;
            }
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
            case 0xFF4C -> {
                if (cgb) {
                    key0 = value;
                }
            }
            case 0xFF4D -> {
                if (cgb) {
                    key1 = value & 1;
                }
            }
            case 0xFF4F -> {
                if (cgb) {
                    vbk = value & 1;
                    ppu.setVramBank(vbk);
                }
            }
            case 0xFF50 -> {
                if (value != 0) {
                    bootRomActive = false;
                }
            }
            case 0xFF51 -> {
                if (cgb) {
                    hdmaSource = (hdmaSource & 0x00FF) | ((value & 0xFF) << 8);
                }
            }
            case 0xFF52 -> {
                if (cgb) {
                    hdmaSource = (hdmaSource & 0xFF00) | (value & 0xF0);
                }
            }
            case 0xFF53 -> {
                if (cgb) {
                    hdmaDest = (hdmaDest & 0x00FF) | ((value & 0x1F) << 8);
                }
            }
            case 0xFF54 -> {
                if (cgb) {
                    hdmaDest = (hdmaDest & 0x1F00) | (value & 0xF0);
                }
            }
            case 0xFF55 -> {
                if (cgb) {
                    writeHdma5(value);
                }
            }
            case 0xFF56 -> {
                if (cgb) {
                    rp = value & 0xC1;
                }
            }
            case 0xFF68, 0xFF69, 0xFF6A, 0xFF6B -> {
                if (cgb) {
                    ppu.writeColorRegister(address - 0xFF68, value);
                }
            }
            case 0xFF6C -> {
                if (cgb) {
                    opri = value & 1;
                }
            }
            case 0xFF70 -> {
                if (cgb) {
                    svbk = value & 7;
                }
            }
            case 0xFF72, 0xFF73, 0xFF74, 0xFF75 -> {
                if (cgb) {
                    cgbRegisters[address - 0xFF72] = value;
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
        return java.util.Arrays.copyOf(wram, cgb ? wram.length : GameBoyConstants.WRAM_SIZE);
    }

    public int hdmaRemaining() {
        return hdmaRemaining;
    }

    public boolean hdmaActive() {
        return hdmaActive;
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
        writer.writeByte(doubleSpeed ? 1 : 0);
        writer.writeByte(key0);
        writer.writeByte(key1);
        writer.writeByte(vbk);
        writer.writeByte(svbk);
        writer.writeByte(rp);
        writer.writeByte(opri);
        for (int value : cgbRegisters) {
            writer.writeByte(value);
        }
        writer.writeInt(hdmaSource);
        writer.writeInt(hdmaDest);
        writer.writeInt(hdmaRemaining);
        writer.writeByte(hdmaActive ? 1 : 0);
        writer.writeByte(hdmaHblank ? 1 : 0);
        writer.writeInt(hdmaStall);
        writer.writeInt(lastPpuMode);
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
        doubleSpeed = reader.readByte() != 0;
        key0 = reader.readByte() & 0xFF;
        key1 = reader.readByte() & 0xFF;
        vbk = reader.readByte() & 1;
        svbk = reader.readByte() & 7;
        rp = reader.readByte() & 0xFF;
        opri = reader.readByte() & 0xFF;
        for (int i = 0; i < cgbRegisters.length; i++) {
            cgbRegisters[i] = reader.readByte() & 0xFF;
        }
        hdmaSource = reader.readInt() & 0xFFFF;
        hdmaDest = reader.readInt() & 0x1FFF;
        hdmaRemaining = reader.readInt();
        hdmaActive = reader.readByte() != 0;
        hdmaHblank = reader.readByte() != 0;
        hdmaStall = reader.readInt();
        lastPpuMode = reader.readInt();
        ppu.setVramBank(vbk);
        unused00 = unused01 = unused02 = unused04 = 0;
    }
}
