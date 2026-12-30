package ru.viise.jemuxg.console.colecovision;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import ru.viise.jemuxg.api.Stateful;
import ru.viise.jemuxg.api.debug.StateReader;
import ru.viise.jemuxg.api.debug.StateWriter;
import ru.viise.jemuxg.api.hardware.AudioSink;
import ru.viise.jemuxg.api.hardware.Controller;
import ru.viise.jemuxg.api.hardware.InterruptType;
import ru.viise.jemuxg.api.hardware.SwitchPanel;
import ru.viise.jemuxg.api.hardware.VideoFrame;
import ru.viise.jemuxg.api.hardware.VideoSink;
import ru.viise.jemuxg.api.machine.Machine;
import ru.viise.jemuxg.api.storage.Media;
import ru.viise.jemuxg.api.storage.StorageSlot;
import ru.viise.jemuxg.console.colecovision.bios.ColecoVisionBios;
import ru.viise.jemuxg.console.colecovision.bios.ColecoVisionBiosSlot;
import ru.viise.jemuxg.console.colecovision.cartridge.ColecoVisionCartridge;
import ru.viise.jemuxg.console.colecovision.cartridge.ColecoVisionCartridgeSlot;
import ru.viise.jemuxg.console.colecovision.debug.ColecoVisionDebugSnapshot;
import ru.viise.jemuxg.console.sg1000.debug.Z80RegisterSnapshot;
import ru.viise.jemuxg.hardware.audio.sn76489.Sn76489;
import ru.viise.jemuxg.hardware.cpu.z80.Z80;
import ru.viise.jemuxg.hardware.cpu.z80.Z80Registers;
import ru.viise.jemuxg.hardware.video.tms9918.Tms9918;

/**
 * Сборка ColecoVision.
 *
 * <p>Z80 работает через {@link ColecoVisionBus}: {@code $0000–$1FFF} —
 * BIOS, {@code $6000–$7FFF} — 1 КБ RAM с зеркалами, {@code $8000–$FFFF}
 * — картридж. Кадр разбит на 262 строки по 228 тактов CPU; на строке 192
 * TMS9928A поднимает VBlank, который подключён к NMI Z80 (вектор
 * {@code $0066}). Импульсы спиннеров дополнительно поднимают маскируемый
 * IRQ. Видео выдаёт TMS9928A, звук — SN76489A.</p>
 *
 * <p>Слот 0 — картридж, слот 1 — BIOS. Машина хранит позицию внутри
 * кадра, поэтому {@link #save(StateWriter)} и
 * {@link #restore(StateReader)} восстанавливают эмуляцию с любого
 * места кадра.</p>
 */
public final class ColecoVisionMachine implements Machine, Stateful {

    private static final int CONTROLLER_PORTS = 2;
    private static final int STATE_MAGIC = 0x434F4C56;
    private static final int STATE_VERSION = 1;

    private final ColecoVisionCartridgeSlot cartridgeSlot = new ColecoVisionCartridgeSlot();
    private final ColecoVisionBiosSlot biosSlot = new ColecoVisionBiosSlot();
    private final List<StorageSlot> slots = List.of(cartridgeSlot, biosSlot);
    private final Controller[] controllers = new Controller[CONTROLLER_PORTS];
    private final Tms9918 vdp = new Tms9918();
    private final Sn76489 psg = new Sn76489();
    private final ColecoVisionBus bus = new ColecoVisionBus(cartridgeSlot, biosSlot, vdp, psg);
    private final Z80 cpu = new Z80(bus);

    private VideoSink videoSink;
    private long frameCount;
    private int frameLine;
    private int lineCycles;
    private boolean vdpNmiLine;

    public ColecoVisionMachine() {
        reset();
    }

    @Override
    public void reset() {
        bus.reset();
        cpu.reset();
        vdp.reset();
        psg.reset();
        frameCount = 0;
        frameLine = 0;
        lineCycles = 0;
        vdpNmiLine = false;
    }

    /**
     * Выполняет один полный кадр. Если машина уже стоит посреди кадра,
     * доигрывает его до конца.
     */
    @Override
    public void runFrame() {
        if (frameLine >= ColecoVisionConstants.SCREEN_LINES) {
            frameLine = 0;
            lineCycles = 0;
        }
        runCycles(remainingFrameCycles());
    }

    /**
     * Выполняет заданное число тактов CPU, не переходя в следующий кадр.
     * Используется для тестов и пошагового сохранения состояния.
     */
    public void runCycles(int cpuCycles) {
        if (cpuCycles < 0) {
            throw new IllegalArgumentException(
                    "cpuCycles must be non-negative: " + cpuCycles);
        }
        if (frameLine >= ColecoVisionConstants.SCREEN_LINES) {
            return;
        }

        int remaining = cpuCycles;
        while (remaining > 0 && frameLine < ColecoVisionConstants.SCREEN_LINES) {
            if (frameLine == 0 && lineCycles == 0) {
                vdp.beginFrame();
            }
            if (lineCycles == 0) {
                vdp.beginLine(frameLine);
                boolean vdpInterrupt = vdp.irq();
                if (vdpInterrupt && !vdpNmiLine) {
                    cpu.interrupt(InterruptType.NMI);
                }
                vdpNmiLine = vdpInterrupt;
                if (frameLine < ColecoVisionConstants.VISIBLE_HEIGHT) {
                    vdp.renderLine(frameLine);
                }
            }

            if (bus.spinnerIrq()) {
                cpu.interrupt(InterruptType.IRQ);
            } else {
                cpu.clearInterrupt(InterruptType.IRQ);
            }

            int slice = Math.min(
                    remaining,
                    ColecoVisionConstants.CPU_CYCLES_PER_LINE - lineCycles);
            int dotsBefore = lineCycles
                    * ColecoVisionConstants.VDP_DOTS_PER_LINE
                    / ColecoVisionConstants.CPU_CYCLES_PER_LINE;
            cpu.tick(slice);
            psg.tick(slice);
            bus.tickSpinner(slice);
            lineCycles += slice;
            int dotsAfter = lineCycles
                    * ColecoVisionConstants.VDP_DOTS_PER_LINE
                    / ColecoVisionConstants.CPU_CYCLES_PER_LINE;
            vdp.advanceDots(dotsAfter - dotsBefore);
            remaining -= slice;

            if (lineCycles == ColecoVisionConstants.CPU_CYCLES_PER_LINE) {
                lineCycles = 0;
                frameLine++;
                if (frameLine == ColecoVisionConstants.SCREEN_LINES) {
                    finishFrame();
                }
            }
        }
    }

    /**
     * Такты CPU, оставшиеся до конца текущего кадра.
     */
    public int remainingFrameCycles() {
        if (frameLine >= ColecoVisionConstants.SCREEN_LINES) {
            return 0;
        }
        return ColecoVisionConstants.CPU_CYCLES_PER_FRAME
                - frameLine * ColecoVisionConstants.CPU_CYCLES_PER_LINE
                - lineCycles;
    }

    private void finishFrame() {
        vdp.endFrame();
        psg.flush();
        frameCount++;
        if (videoSink != null) {
            videoSink.frameReady(new VideoFrame(
                    Tms9918.WIDTH,
                    Tms9918.HEIGHT,
                    vdp.framebufferArgb()));
        }
    }

    @Override
    public void connectVideo(VideoSink sink) {
        videoSink = Objects.requireNonNull(sink, "sink");
    }

    @Override
    public void connectAudio(AudioSink sink) {
        psg.connect(Objects.requireNonNull(sink, "sink"));
    }

    @Override
    public int audioSampleRate() {
        return ColecoVisionConstants.AUDIO_SAMPLE_RATE;
    }

    @Override
    public int videoWidth() {
        return ColecoVisionConstants.VISIBLE_WIDTH;
    }

    @Override
    public int videoHeight() {
        return ColecoVisionConstants.VISIBLE_HEIGHT;
    }

    @Override
    public void connectController(int port, Controller controller) {
        if (port < 0 || port >= CONTROLLER_PORTS) {
            throw new IllegalArgumentException(
                    "Invalid controller port " + port + ", available: 0.."
                            + (CONTROLLER_PORTS - 1));
        }
        controllers[port] = Objects.requireNonNull(controller, "controller");
        bus.connectController(port, controller);
    }

    @Override
    public void connectPanel(SwitchPanel panel) {
        // У ColecoVision нет корпусных переключателей, как у SG-1000.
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

    /**
     * Сохраняет полное состояние: CPU, RAM, режим контроллеров, спиннеры,
     * VDP, PSG, позицию внутри кадра, счётчики кадров, линию NMI и
     * идентичность BIOS и картриджа.
     */
    @Override
    public void save(StateWriter writer) {
        writer.writeInt(STATE_MAGIC);
        writer.writeByte(STATE_VERSION);
        cpu.save(writer);
        bus.save(writer);
        vdp.save(writer);
        psg.save(writer);
        writer.writeInt(frameLine);
        writer.writeInt(lineCycles);
        writer.writeLong(frameCount);
        writer.writeByte(vdpNmiLine ? 1 : 0);
        saveBiosIdentity(writer);
        saveCartridgeIdentity(writer);
    }

    @Override
    public void restore(StateReader reader) {
        int magic = reader.readInt();
        if (magic != STATE_MAGIC) {
            throw new IllegalArgumentException("invalid ColecoVision save state");
        }
        int version = reader.readByte();
        if (version != STATE_VERSION) {
            throw new IllegalArgumentException(
                    "unsupported ColecoVision save state version: " + version);
        }
        cpu.restore(reader);
        bus.restore(reader);
        vdp.restore(reader);
        psg.restore(reader);

        int savedFrameLine = reader.readInt();
        int savedLineCycles = reader.readInt();
        long savedFrameCount = reader.readLong();
        int savedNmiLine = reader.readByte();
        if (savedFrameLine < 0
                || savedFrameLine > ColecoVisionConstants.SCREEN_LINES) {
            throw new IllegalArgumentException(
                    "invalid ColecoVision frame line in save state: " + savedFrameLine);
        }
        if (savedLineCycles < 0
                || savedLineCycles >= ColecoVisionConstants.CPU_CYCLES_PER_LINE) {
            throw new IllegalArgumentException(
                    "invalid ColecoVision line cycles in save state: " + savedLineCycles);
        }
        if (savedFrameCount < 0) {
            throw new IllegalArgumentException(
                    "invalid ColecoVision frame counter in save state: " + savedFrameCount);
        }
        if (savedNmiLine != 0 && savedNmiLine != 1) {
            throw new IllegalArgumentException(
                    "invalid ColecoVision NMI line in save state: " + savedNmiLine);
        }
        frameLine = savedFrameLine;
        lineCycles = savedLineCycles;
        frameCount = savedFrameCount;
        vdpNmiLine = savedNmiLine == 1;
        restoreBiosIdentity(reader);
        restoreCartridgeIdentity(reader);
    }

    private void saveBiosIdentity(StateWriter writer) {
        ColecoVisionBios bios = biosSlot.bios();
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
                    "invalid ColecoVision BIOS flag in save state: " + present);
        }
        ColecoVisionBios bios = biosSlot.bios();
        if (present == 0) {
            if (bios != null) {
                throw new IllegalStateException(
                        "ColecoVision save state was captured without a BIOS");
            }
            return;
        }
        if (bios == null) {
            throw new IllegalStateException("ColecoVision save state requires a BIOS");
        }
        int size = reader.readInt();
        String name = new String(reader.readBytes(), StandardCharsets.UTF_8);
        if (bios.size() != size || !bios.media().name().equals(name)) {
            throw new IllegalArgumentException(
                    "ColecoVision save state BIOS mismatch: expected "
                            + name + " (" + size + " bytes), got "
                            + bios.media().name() + " (" + bios.size() + " bytes)");
        }
    }

    private void saveCartridgeIdentity(StateWriter writer) {
        ColecoVisionCartridge cartridge = cartridgeSlot.cartridge();
        writer.writeByte(cartridge == null ? 0 : 1);
        if (cartridge == null) {
            return;
        }
        writer.writeInt((int) cartridge.size());
        writer.writeBytes(cartridge.media().name().getBytes(StandardCharsets.UTF_8));
    }

    private void restoreCartridgeIdentity(StateReader reader) {
        int present = reader.readByte();
        if (present != 0 && present != 1) {
            throw new IllegalArgumentException(
                    "invalid ColecoVision cartridge flag in save state: " + present);
        }
        ColecoVisionCartridge cartridge = cartridgeSlot.cartridge();
        if (present == 0) {
            if (cartridge != null) {
                throw new IllegalStateException(
                        "ColecoVision save state was captured without a cartridge");
            }
            return;
        }
        if (cartridge == null) {
            throw new IllegalStateException("ColecoVision save state requires a cartridge");
        }
        int size = reader.readInt();
        String name = new String(reader.readBytes(), StandardCharsets.UTF_8);
        if (cartridge.size() != size || !cartridge.media().name().equals(name)) {
            throw new IllegalArgumentException(
                    "ColecoVision save state cartridge mismatch: expected "
                            + name + " (" + size + " bytes), got "
                            + cartridge.media().name() + " (" + cartridge.size() + " bytes)");
        }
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

    public ColecoVisionCartridgeSlot cartridgeSlot() {
        return cartridgeSlot;
    }

    public ColecoVisionBiosSlot biosSlot() {
        return biosSlot;
    }

    public ColecoVisionBus bus() {
        return bus;
    }

    public Z80 cpu() {
        return cpu;
    }

    public Tms9918 vdp() {
        return vdp;
    }

    public Sn76489 psg() {
        return psg;
    }

    public long frameCount() {
        return frameCount;
    }

    /**
     * Позиция внутри кадра: строка 0..261 и такты текущей строки.
     */
    public int frameLine() {
        return frameLine;
    }

    public int lineCycles() {
        return lineCycles;
    }

    /**
     * Снимок машины для отладочного дампа.
     */
    public ColecoVisionDebugSnapshot debugSnapshot() {
        Z80Registers registers = cpu.registers();
        int[] vdpRegisters = new int[8];
        for (int i = 0; i < vdpRegisters.length; i++) {
            vdpRegisters[i] = vdp.register(i);
        }
        int[] psgRegisters = new int[8];
        for (int i = 0; i < psgRegisters.length; i++) {
            psgRegisters[i] = psg.register(i);
        }
        ColecoVisionBios bios = biosSlot.bios();
        ColecoVisionCartridge cartridge = cartridgeSlot.cartridge();
        return new ColecoVisionDebugSnapshot(
                frameCount,
                vdp.line(),
                vdp.dot(),
                videoWidth(),
                videoHeight(),
                vdp.framebufferArgb().clone(),
                vdp.framebufferIndices().clone(),
                bus.ram().snapshot(),
                vdp.vramSnapshot(),
                vdpRegisters,
                vdp.status(),
                vdp.mode(),
                vdp.line(),
                vdp.frame(),
                psgRegisters,
                new Z80RegisterSnapshot(
                        registers.a,
                        registers.f,
                        registers.b,
                        registers.c,
                        registers.d,
                        registers.e,
                        registers.h,
                        registers.l,
                        registers.a2,
                        registers.f2,
                        registers.b2,
                        registers.c2,
                        registers.d2,
                        registers.e2,
                        registers.h2,
                        registers.l2,
                        registers.ix,
                        registers.iy,
                        registers.sp,
                        registers.pc,
                        registers.i,
                        registers.r,
                        registers.im,
                        registers.memptr,
                        registers.iff1,
                        registers.iff2,
                        cpu.halted(),
                        cpu.remainingCycles()),
                bios == null ? "none" : bios.media().name(),
                bios == null ? 0 : bios.size(),
                cartridge == null ? "none" : cartridge.media().name(),
                cartridge == null ? 0 : cartridge.size(),
                bus.joyMode());
    }
}
