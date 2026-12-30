package ru.viise.jemuxg.console.gameboy;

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
import ru.viise.jemuxg.console.gameboy.bios.GameBoyBios;
import ru.viise.jemuxg.console.gameboy.bios.GameBoyBiosSlot;
import ru.viise.jemuxg.console.gameboy.cartridge.GameBoyCartridge;
import ru.viise.jemuxg.console.gameboy.cartridge.GameBoyCartridgeSlot;
import ru.viise.jemuxg.console.gameboy.debug.GameBoyDebugSnapshot;
import ru.viise.jemuxg.hardware.audio.gameboy.GameBoyApu;
import ru.viise.jemuxg.hardware.cpu.lr35902.Lr35902;
import ru.viise.jemuxg.hardware.cpu.lr35902.Lr35902Registers;
import ru.viise.jemuxg.hardware.timer.gameboy.GameBoyTimer;
import ru.viise.jemuxg.hardware.video.ppu_dmg.GameBoyPpu;

/**
 * Машина Game Boy (DMG).
 *
 * <p>Тактовый генератор 4 194 304 Гц, кадр 154 строки по 456 точек
 * (70 224 такта). Процессор Sharp LR35902 работает с шиной
 * {@link GameBoyBus}; PPU, таймер и APU продвигаются шиной на каждом
 * машинном такте. Если загрузочный ROM не установлен, машина стартует
 * из состояния после штатной загрузки (HLE).</p>
 *
 * <p>Слот 0 — картридж, слот 1 — необязательный загрузочный ROM DMG
 * (ровно 256 байт).</p>
 */
public final class GameBoyMachine implements Machine, Stateful {

    private static final int CONTROLLER_PORTS = 1;
    private static final int STATE_MAGIC = 0x4742314D;
    private static final int STATE_VERSION = 1;

    private final GameBoyCartridgeSlot cartridgeSlot = new GameBoyCartridgeSlot();
    private final GameBoyBiosSlot biosSlot = new GameBoyBiosSlot();
    private final List<StorageSlot> slots = List.of(cartridgeSlot, biosSlot);
    private final GameBoyBus bus = new GameBoyBus(cartridgeSlot, biosSlot);
    private final Lr35902 cpu = new Lr35902(bus);

    private VideoSink videoSink;

    public GameBoyMachine() {
        reset();
    }

    @Override
    public void reset() {
        bus.reset();
        cpu.reset();
        if (!biosSlot.isPresent()) {
            cpu.resetPostBoot();
            bus.applyPostBoot();
        }
    }

    @Override
    public void runFrame() {
        long targetFrame = bus.frameCount();
        int remaining = GameBoyConstants.FRAME_CYCLES - bus.frameCycle();
        if (remaining <= 0) {
            remaining = GameBoyConstants.FRAME_CYCLES;
        }
        cpu.tick(remaining);
        bus.apu().flush();
        long currentFrame = bus.frameCount();
        if (videoSink != null && currentFrame != targetFrame) {
            videoSink.frameReady(new VideoFrame(
                    GameBoyPpu.WIDTH,
                    GameBoyPpu.HEIGHT,
                    bus.ppu().framebufferArgb()));
        }
    }

    /**
     * Выполнить указанное число T-тактов CPU (без завершения кадра).
     */
    public void runCycles(int cpuCycles) {
        if (cpuCycles < 0) {
            throw new IllegalArgumentException(
                    "cpuCycles must be non-negative: " + cpuCycles);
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
        return GameBoyConstants.AUDIO_SAMPLE_RATE;
    }

    @Override
    public int videoWidth() {
        return GameBoyConstants.VISIBLE_WIDTH;
    }

    @Override
    public int videoHeight() {
        return GameBoyConstants.VISIBLE_HEIGHT;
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
        // У Game Boy нет отдельной панели переключателей.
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
            throw new IllegalArgumentException("invalid Game Boy save state");
        }
        int version = reader.readByte();
        if (version != STATE_VERSION) {
            throw new IllegalArgumentException(
                    "unsupported Game Boy save state version: " + version);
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
                    "invalid Game Boy BIOS flag in save state: " + present);
        }
        GameBoyBios bios = biosSlot.bios();
        if (present == 0) {
            if (bios != null) {
                throw new IllegalStateException(
                        "Game Boy save state was captured without a boot ROM");
            }
            return;
        }
        if (bios == null) {
            throw new IllegalStateException("Game Boy save state requires a boot ROM");
        }
        int size = reader.readInt();
        String name = new String(reader.readBytes(), StandardCharsets.UTF_8);
        if (bios.size() != size || !bios.media().name().equals(name)) {
            throw new IllegalArgumentException(
                    "Game Boy save state boot ROM mismatch: expected "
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
                    "invalid Game Boy cartridge flag in save state: " + present);
        }
        GameBoyCartridge cartridge = cartridgeSlot.cartridge();
        if (present == 0) {
            if (cartridge != null) {
                throw new IllegalStateException(
                        "Game Boy save state was captured without a cartridge");
            }
            return;
        }
        if (cartridge == null) {
            throw new IllegalStateException("Game Boy save state requires a cartridge");
        }
        int size = reader.readInt();
        String name = new String(reader.readBytes(), StandardCharsets.UTF_8);
        if (cartridge.media().size() != size || !cartridge.media().name().equals(name)) {
            throw new IllegalArgumentException(
                    "Game Boy save state cartridge mismatch: expected "
                            + name + " (" + size + " bytes), got "
                            + cartridge.media().name() + " ("
                            + cartridge.media().size() + " bytes)");
        }
    }

    /**
     * Снимок состояния для отладчика и тестов.
     */
    public GameBoyDebugSnapshot debugSnapshot() {
        Lr35902Registers registers = cpu.registers();
        GameBoyCartridge cartridge = cartridgeSlot.cartridge();
        GameBoyBios bios = biosSlot.bios();
        int[] apuRegisters = new int[0x30];
        for (int i = 0; i < apuRegisters.length; i++) {
            apuRegisters[i] = bus.apu().read(i);
        }
        return new GameBoyDebugSnapshot(
                bus.frameCount(),
                GameBoyPpu.WIDTH,
                GameBoyPpu.HEIGHT,
                bus.ppu().framebufferArgb(),
                bus.ppu().framebufferIndices(),
                bus.wramSnapshot(),
                bus.ppu().vramSnapshot(),
                bus.ppu().oamSnapshot(),
                bus.hramSnapshot(),
                cartridge == null ? new byte[0] : cartridge.ramSnapshot(),
                registers,
                bus.ppu().lcdc(),
                bus.ppu().bgp(),
                bus.ppu().obp0(),
                bus.ppu().obp1(),
                bus.ppu().stat(),
                bus.ppu().mode(),
                bus.ppu().line(),
                bus.ppu().dot(),
                bus.ppu().frame(),
                bus.timer().div(),
                bus.timer().tima(),
                bus.timer().tma(),
                bus.timer().tac(),
                apuRegisters,
                bus.apu().waveRamSnapshot(),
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
                bus.serialOutput());
    }
}
