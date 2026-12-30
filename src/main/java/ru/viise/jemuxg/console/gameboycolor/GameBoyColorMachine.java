package ru.viise.jemuxg.console.gameboycolor;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import ru.viise.jemuxg.api.Stateful;
import ru.viise.jemuxg.api.debug.StateReader;
import ru.viise.jemuxg.api.debug.StateWriter;
import ru.viise.jemuxg.api.hardware.AudioSink;
import ru.viise.jemuxg.api.hardware.Controller;
import ru.viise.jemuxg.api.hardware.SwitchPanel;
import ru.viise.jemuxg.api.hardware.VideoFrame;
import ru.viise.jemuxg.api.hardware.VideoSink;
import ru.viise.jemuxg.api.machine.Machine;
import ru.viise.jemuxg.api.storage.Media;
import ru.viise.jemuxg.api.storage.StorageSlot;
import ru.viise.jemuxg.console.gameboy.GameBoyBus;
import ru.viise.jemuxg.console.gameboy.GameBoyConstants;
import ru.viise.jemuxg.console.gameboy.bios.GameBoyBios;
import ru.viise.jemuxg.console.gameboy.bios.GameBoyBiosSlot;
import ru.viise.jemuxg.console.gameboy.cartridge.GameBoyCartridge;
import ru.viise.jemuxg.console.gameboy.cartridge.GameBoyCartridgeSlot;
import ru.viise.jemuxg.console.gameboy.debug.GameBoyDebugSnapshot;
import ru.viise.jemuxg.console.gameboycolor.debug.GameBoyColorDebugSnapshot;
import ru.viise.jemuxg.hardware.audio.gameboy.GameBoyApu;
import ru.viise.jemuxg.hardware.cpu.lr35902.Lr35902;
import ru.viise.jemuxg.hardware.cpu.lr35902.Lr35902Registers;
import ru.viise.jemuxg.hardware.timer.gameboy.GameBoyTimer;
import ru.viise.jemuxg.hardware.video.ppu_dmg.GameBoyPpu;

/**
 * Машина Game Boy Color (CGB): CPU, шина с банками памяти, PPU CGB,
 * APU и слоты картриджа/загрузочного ROM.
 */
public final class GameBoyColorMachine implements Machine, Stateful {

    private static final int CONTROLLER_PORTS = 1;
    private static final int STATE_MAGIC = 0x47424331;
    private static final int STATE_VERSION = 1;

    private final GameBoyCartridgeSlot cartridgeSlot = new GameBoyCartridgeSlot();
    private final GameBoyBiosSlot biosSlot = new GameBoyBiosSlot(true);
    private final List<StorageSlot> slots = List.of(cartridgeSlot, biosSlot);
    private final GameBoyBus bus = new GameBoyBus(cartridgeSlot, biosSlot, true);
    private final Lr35902 cpu = new Lr35902(bus);

    private VideoSink videoSink;

    public GameBoyColorMachine() {
        reset();
    }

    @Override
    public void reset() {
        bus.reset();
        cpu.reset();
        if (!biosSlot.isPresent()) {
            cpu.resetPostBootCgb();
            bus.applyPostBootCgb();
        }
    }

    @Override
    public void runFrame() {
        long targetFrame = bus.frameCount();
        int remainingPeripheral = GameBoyConstants.FRAME_CYCLES - bus.frameCycle();
        if (remainingPeripheral <= 0) {
            remainingPeripheral = GameBoyConstants.FRAME_CYCLES;
        }
        int remainingCpu = bus.doubleSpeed() ? remainingPeripheral * 2 : remainingPeripheral;
        cpu.tick(remainingCpu);
        bus.apu().flush();
        long currentFrame = bus.frameCount();
        if (videoSink != null && currentFrame != targetFrame) {
            videoSink.frameReady(new VideoFrame(
                    GameBoyColorConstants.VISIBLE_WIDTH,
                    GameBoyColorConstants.VISIBLE_HEIGHT,
                    bus.ppu().framebufferArgb()));
        }
    }

    public void runCycles(int cpuCycles) {
        if (cpuCycles < 0) {
            throw new IllegalArgumentException("cpuCycles must be non-negative: " + cpuCycles);
        }
        if (cpuCycles == 0) {
            return;
        }
        cpu.tick(cpuCycles);
    }

    @Override
    public void connectVideo(VideoSink sink) {
        videoSink = Objects.requireNonNull(sink, "sink");
    }

    @Override
    public void connectAudio(AudioSink sink) {
        bus.connectAudio(Objects.requireNonNull(sink, "sink"));
    }

    @Override
    public int audioSampleRate() {
        return GameBoyColorConstants.AUDIO_SAMPLE_RATE;
    }

    @Override
    public int videoWidth() {
        return GameBoyColorConstants.VISIBLE_WIDTH;
    }

    @Override
    public int videoHeight() {
        return GameBoyColorConstants.VISIBLE_HEIGHT;
    }

    @Override
    public void connectController(int port, Controller controller) {
        if (port < 0 || port >= CONTROLLER_PORTS) {
            throw new IllegalArgumentException(
                    "Invalid controller port " + port + ", available: 0.."
                            + (CONTROLLER_PORTS - 1));
        }
        bus.connectController(Objects.requireNonNull(controller, "controller"));
    }

    @Override
    public void connectPanel(SwitchPanel panel) {
        // У Game Boy Color нет отдельной панели переключателей.
    }

    @Override
    public void insert(int slot, Media media) {
        slot(slot).insert(media);
        reset();
    }

    @Override
    public Media eject(int slot) {
        return slot(slot).eject();
    }

    private StorageSlot slot(int index) {
        if (index < 0 || index >= slots.size()) {
            throw new IllegalArgumentException(
                    "Invalid slot index " + index + ", available: 0.." + (slots.size() - 1));
        }
        return slots.get(index);
    }

    public List<StorageSlot> slots() {
        return slots;
    }

    public GameBoyCartridgeSlot cartridgeSlot() {
        return cartridgeSlot;
    }

    public GameBoyBiosSlot biosSlot() {
        return biosSlot;
    }

    public GameBoyBus bus() {
        return bus;
    }

    public Lr35902 cpu() {
        return cpu;
    }

    public GameBoyPpu ppu() {
        return bus.ppu();
    }

    public GameBoyApu apu() {
        return bus.apu();
    }

    public GameBoyTimer timer() {
        return bus.timer();
    }

    public long frameCount() {
        return bus.frameCount();
    }

    public int frameCycle() {
        return bus.frameCycle();
    }

    @Override
    public void save(StateWriter writer) {
        writer.writeInt(STATE_MAGIC);
        writer.writeByte(STATE_VERSION);
        saveBiosIdentity(writer);
        saveCartridgeIdentity(writer);
        cpu.save(writer);
        bus.save(writer);
        bus.ppu().save(writer);
        bus.timer().save(writer);
        bus.apu().save(writer);
        bus.joypad().save(writer);
        GameBoyCartridge cartridge = cartridgeSlot.cartridge();
        if (cartridge != null) {
            cartridge.save(writer);
        }
    }

    @Override
    public void restore(StateReader reader) {
        int magic = reader.readInt();
        if (magic != STATE_MAGIC) {
            throw new IllegalArgumentException("invalid Game Boy Color save state");
        }
        int version = reader.readByte();
        if (version != STATE_VERSION) {
            throw new IllegalArgumentException(
                    "unsupported Game Boy Color save state version: " + version);
        }
        restoreBiosIdentity(reader);
        restoreCartridgeIdentity(reader);
        cpu.restore(reader);
        bus.restore(reader);
        bus.ppu().restore(reader);
        bus.timer().restore(reader);
        bus.apu().restore(reader);
        bus.joypad().restore(reader);
        GameBoyCartridge cartridge = cartridgeSlot.cartridge();
        if (cartridge != null) {
            cartridge.restore(reader);
        }
    }

    private void saveBiosIdentity(StateWriter writer) {
        GameBoyBios bios = biosSlot.bios();
        writer.writeByte(bios == null ? 0 : 1);
        if (bios == null) {
            return;
        }
        writer.writeInt((int) bios.size());
        writer.writeBytes(bios.media().name().getBytes(StandardCharsets.UTF_8));
    }

    private void restoreBiosIdentity(StateReader reader) {
        int present = reader.readByte();
        if (present != 0 && present != 1) {
            throw new IllegalArgumentException(
                    "invalid Game Boy Color BIOS flag in save state: " + present);
        }
        GameBoyBios bios = biosSlot.bios();
        if (present == 0) {
            if (bios != null) {
                throw new IllegalStateException(
                        "Game Boy Color save state was captured without a boot ROM");
            }
            return;
        }
        if (bios == null) {
            throw new IllegalStateException("Game Boy Color save state requires a boot ROM");
        }
        int size = reader.readInt();
        String name = new String(reader.readBytes(), StandardCharsets.UTF_8);
        if (bios.size() != size || !bios.media().name().equals(name)) {
            throw new IllegalArgumentException(
                    "Game Boy Color save state boot ROM mismatch: expected "
                            + name + " (" + size + " bytes), got "
                            + bios.media().name() + " (" + bios.size() + " bytes)");
        }
    }

    private void saveCartridgeIdentity(StateWriter writer) {
        GameBoyCartridge cartridge = cartridgeSlot.cartridge();
        writer.writeByte(cartridge == null ? 0 : 1);
        if (cartridge == null) {
            return;
        }
        writer.writeInt((int) cartridge.media().size());
        writer.writeBytes(cartridge.media().name().getBytes(StandardCharsets.UTF_8));
    }

    private void restoreCartridgeIdentity(StateReader reader) {
        int present = reader.readByte();
        if (present != 0 && present != 1) {
            throw new IllegalArgumentException(
                    "invalid Game Boy Color cartridge flag in save state: " + present);
        }
        GameBoyCartridge cartridge = cartridgeSlot.cartridge();
        if (present == 0) {
            if (cartridge != null) {
                throw new IllegalStateException(
                        "Game Boy Color save state was captured without a cartridge");
            }
            return;
        }
        if (cartridge == null) {
            throw new IllegalStateException("Game Boy Color save state requires a cartridge");
        }
        int size = reader.readInt();
        String name = new String(reader.readBytes(), StandardCharsets.UTF_8);
        if (cartridge.media().size() != size || !cartridge.media().name().equals(name)) {
            throw new IllegalArgumentException(
                    "Game Boy Color save state cartridge mismatch: expected "
                            + name + " (" + size + " bytes), got "
                            + cartridge.media().name() + " ("
                            + cartridge.media().size() + " bytes)");
        }
    }

    public GameBoyColorDebugSnapshot debugSnapshot() {
        Lr35902Registers registers = cpu.registers();
        GameBoyCartridge cartridge = cartridgeSlot.cartridge();
        GameBoyBios bios = biosSlot.bios();
        int[] apuRegisters = new int[0x30];
        for (int i = 0; i < apuRegisters.length; i++) {
            apuRegisters[i] = apu().read(i);
        }
        return new GameBoyColorDebugSnapshot(
                bus.frameCount(),
                GameBoyColorConstants.VISIBLE_WIDTH,
                GameBoyColorConstants.VISIBLE_HEIGHT,
                ppu().framebufferArgb(),
                ppu().framebufferIndices(),
                bus.wramSnapshot(),
                ppu().vramSnapshot(),
                ppu().vramBank1Snapshot(),
                ppu().oamSnapshot(),
                bus.hramSnapshot(),
                cartridge == null ? new byte[0] : cartridge.ramSnapshot(),
                ppu().bgPaletteRawSnapshot(),
                ppu().objPaletteRawSnapshot(),
                registers,
                ppu().lcdc(),
                ppu().stat(),
                ppu().mode(),
                ppu().line(),
                ppu().dot(),
                ppu().frame(),
                timer().div(),
                timer().tima(),
                timer().tma(),
                timer().tac(),
                apuRegisters,
                apu().waveRamSnapshot(),
                bus.interruptFlag(),
                bus.interruptEnable(),
                cartridge != null,
                cartridge == null ? "none" : cartridge.media().name(),
                cartridge == null ? 0 : cartridge.media().size(),
                cartridge == null ? "" : cartridge.title(),
                cartridge == null ? -1 : cartridge.mapperType(),
                bios != null,
                bios == null ? "none" : bios.media().name(),
                bios == null ? 0 : bios.size(),
                bus.serialOutput(),
                bus.doubleSpeed(),
                bus.vbk(),
                bus.svbk(),
                bus.key1(),
                bus.hdmaActive(),
                bus.hdmaRemaining());
    }
}
