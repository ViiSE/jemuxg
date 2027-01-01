package ru.viise.jemuxg.console.mastersystem;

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
import ru.viise.jemuxg.console.mastersystem.bios.MasterSystemBios;
import ru.viise.jemuxg.console.mastersystem.bios.MasterSystemBiosSlot;
import ru.viise.jemuxg.console.mastersystem.cartridge.MasterSystemCartridge;
import ru.viise.jemuxg.console.mastersystem.cartridge.MasterSystemCartridgeSlot;
import ru.viise.jemuxg.console.mastersystem.debug.MasterSystemDebugSnapshot;
import ru.viise.jemuxg.console.sg1000.debug.Z80RegisterSnapshot;
import ru.viise.jemuxg.hardware.audio.sn76489.Sn76489;
import ru.viise.jemuxg.hardware.cpu.z80.Z80;
import ru.viise.jemuxg.hardware.cpu.z80.Z80Registers;
import ru.viise.jemuxg.hardware.video.vdp_sms.SmsVdp;

/**
 * Машина Sega Master System (NTSC): Z80, VDP mode 4, SN76489, Sega mapper,
 * BIOS/HLE и два контроллера.
 */
public final class MasterSystemMachine implements Machine, Stateful {

    private static final int CONTROLLER_PORTS = 2;
    private static final int STATE_MAGIC = 0x534D5330;
    private static final int STATE_VERSION = 1;

    private final MasterSystemCartridgeSlot cartridgeSlot = new MasterSystemCartridgeSlot();
    private final MasterSystemBiosSlot biosSlot = new MasterSystemBiosSlot();
    private final List<StorageSlot> slots = List.of(cartridgeSlot, biosSlot);
    private final SmsVdp vdp = new SmsVdp();
    private final Sn76489 psg = new Sn76489();
    private final MasterSystemBus bus = new MasterSystemBus(cartridgeSlot, biosSlot, vdp, psg);
    private final Z80 cpu = new Z80(bus);

    private VideoSink videoSink;
    private long frameCount;
    private int frameLine;
    private int lineCycles;
    private boolean pauseWasPressed;

    public MasterSystemMachine() {
        bus.setIrqClear(() -> cpu.clearInterrupt(InterruptType.IRQ));
        reset();
    }

    @Override
    public void reset() {
        cpu.reset();
        bus.reset();
        vdp.reset();
        psg.reset();
        frameCount = 0;
        frameLine = 0;
        lineCycles = 0;
        pauseWasPressed = false;
    }

    @Override
    public void runFrame() {
        if (frameLine >= MasterSystemConstants.SCREEN_LINES) {
            frameLine = 0;
            lineCycles = 0;
        }
        runCycles(remainingFrameCycles());
    }

    public void runCycles(int cpuCycles) {
        if (cpuCycles < 0) {
            throw new IllegalArgumentException("cpuCycles must be non-negative: " + cpuCycles);
        }
        int remaining = cpuCycles;
        while (remaining > 0 && frameLine < MasterSystemConstants.SCREEN_LINES) {
            if (frameLine == 0 && lineCycles == 0) {
                vdp.beginFrame();
            }
            if (lineCycles == 0) {
                vdp.beginLine(frameLine);
                if (vdp.irq()) {
                    cpu.interrupt(InterruptType.IRQ);
                }
                boolean pause = bus.pausePressed();
                if (pause && !pauseWasPressed) {
                    cpu.interrupt(InterruptType.NMI);
                }
                pauseWasPressed = pause;
            }
            int slice = Math.min(remaining,
                    MasterSystemConstants.CPU_CYCLES_PER_LINE - lineCycles);
            int dotsBefore = lineCycles * MasterSystemConstants.VDP_DOTS_PER_LINE
                    / MasterSystemConstants.CPU_CYCLES_PER_LINE;
            cpu.tick(slice);
            psg.tick(slice);
            lineCycles += slice;
            int dotsAfter = lineCycles * MasterSystemConstants.VDP_DOTS_PER_LINE
                    / MasterSystemConstants.CPU_CYCLES_PER_LINE;
            vdp.advanceDots(dotsAfter - dotsBefore);
            remaining -= slice;
            if (lineCycles == MasterSystemConstants.CPU_CYCLES_PER_LINE) {
                lineCycles = 0;
                frameLine++;
                if (frameLine == MasterSystemConstants.SCREEN_LINES) {
                    finishFrame();
                }
            }
        }
    }

    public int remainingFrameCycles() {
        if (frameLine >= MasterSystemConstants.SCREEN_LINES) {
            return 0;
        }
        return MasterSystemConstants.CPU_CYCLES_PER_FRAME
                - frameLine * MasterSystemConstants.CPU_CYCLES_PER_LINE
                - lineCycles;
    }

    private void finishFrame() {
        vdp.endFrame();
        psg.flush();
        frameCount++;
        if (videoSink != null) {
            videoSink.frameReady(visibleFrame());
        }
    }

    /**
     * Кадр для фронтенда: если активна маска левой колонки (R0 bit5),
     * скрываем её 8 пикселей, чтобы картинка не выглядела срезанной слева.
     * Внутренний framebuffer VDP остаётся 256x192 для отладки.
     */
    private VideoFrame visibleFrame() {
        int[] pixels = vdp.framebufferArgb();
        if (!vdp.leftColumnBlank()) {
            return new VideoFrame(SmsVdp.WIDTH, SmsVdp.HEIGHT, pixels);
        }
        int width = SmsVdp.WIDTH - 8;
        int[] cropped = new int[width * SmsVdp.HEIGHT];
        for (int y = 0; y < SmsVdp.HEIGHT; y++) {
            System.arraycopy(pixels, y * SmsVdp.WIDTH + 8,
                    cropped, y * width, width);
        }
        return new VideoFrame(width, SmsVdp.HEIGHT, cropped);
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
        return MasterSystemConstants.AUDIO_SAMPLE_RATE;
    }

    @Override
    public int videoWidth() {
        return MasterSystemConstants.VISIBLE_WIDTH;
    }

    @Override
    public int videoHeight() {
        return MasterSystemConstants.VISIBLE_HEIGHT;
    }

    @Override
    public void connectController(int port, Controller controller) {
        if (port < 0 || port >= CONTROLLER_PORTS) {
            throw new IllegalArgumentException(
                    "Invalid controller port " + port + ", available: 0.."
                            + (CONTROLLER_PORTS - 1));
        }
        bus.connectController(port, Objects.requireNonNull(controller, "controller"));
    }

    @Override
    public void connectPanel(SwitchPanel panel) {
        bus.connectPanel(panel);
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

    public MasterSystemCartridgeSlot cartridgeSlot() {
        return cartridgeSlot;
    }

    public MasterSystemBiosSlot biosSlot() {
        return biosSlot;
    }

    public MasterSystemBus bus() {
        return bus;
    }

    public Z80 cpu() {
        return cpu;
    }

    public SmsVdp vdp() {
        return vdp;
    }

    public Sn76489 psg() {
        return psg;
    }

    public long frameCount() {
        return frameCount;
    }

    public int frameLine() {
        return frameLine;
    }

    public int lineCycles() {
        return lineCycles;
    }

    @Override
    public void save(StateWriter writer) {
        writer.writeInt(STATE_MAGIC);
        writer.writeByte(STATE_VERSION);
        saveBiosIdentity(writer);
        saveCartridgeIdentity(writer);
        cpu.save(writer);
        bus.save(writer);
        vdp.save(writer);
        psg.save(writer);
        writer.writeLong(frameCount);
        writer.writeInt(frameLine);
        writer.writeInt(lineCycles);
        writer.writeByte(pauseWasPressed ? 1 : 0);
        MasterSystemCartridge cartridge = cartridgeSlot.cartridge();
        if (cartridge != null) {
            cartridge.save(writer);
        }
    }

    @Override
    public void restore(StateReader reader) {
        if (reader.readInt() != STATE_MAGIC) {
            throw new IllegalArgumentException("invalid Master System save state");
        }
        int version = reader.readByte();
        if (version != STATE_VERSION) {
            throw new IllegalArgumentException(
                    "unsupported Master System save state version: " + version);
        }
        restoreBiosIdentity(reader);
        restoreCartridgeIdentity(reader);
        cpu.restore(reader);
        bus.restore(reader);
        vdp.restore(reader);
        psg.restore(reader);
        long savedFrameCount = reader.readLong();
        int savedFrameLine = reader.readInt();
        int savedLineCycles = reader.readInt();
        if (savedFrameCount < 0 || savedFrameLine < 0
                || savedFrameLine > MasterSystemConstants.SCREEN_LINES
                || savedLineCycles < 0
                || savedLineCycles >= MasterSystemConstants.CPU_CYCLES_PER_LINE) {
            throw new IllegalArgumentException("invalid Master System frame state");
        }
        frameCount = savedFrameCount;
        frameLine = savedFrameLine;
        lineCycles = savedLineCycles;
        pauseWasPressed = reader.readByte() != 0;
        MasterSystemCartridge cartridge = cartridgeSlot.cartridge();
        if (cartridge != null) {
            cartridge.restore(reader);
        }
    }

    private void saveBiosIdentity(StateWriter writer) {
        MasterSystemBios bios = biosSlot.bios();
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
            throw new IllegalArgumentException("invalid Master System BIOS flag");
        }
        MasterSystemBios bios = biosSlot.bios();
        if (present == 0) {
            if (bios != null) {
                throw new IllegalStateException(
                        "Master System save state was captured without BIOS");
            }
            return;
        }
        if (bios == null) {
            throw new IllegalStateException("Master System save state requires BIOS");
        }
        int size = reader.readInt();
        String name = new String(reader.readBytes(), StandardCharsets.UTF_8);
        if (bios.size() != size || !bios.media().name().equals(name)) {
            throw new IllegalArgumentException("Master System save state BIOS mismatch");
        }
    }

    private void saveCartridgeIdentity(StateWriter writer) {
        MasterSystemCartridge cartridge = cartridgeSlot.cartridge();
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
            throw new IllegalArgumentException("invalid Master System cartridge flag");
        }
        MasterSystemCartridge cartridge = cartridgeSlot.cartridge();
        if (present == 0) {
            if (cartridge != null) {
                throw new IllegalStateException(
                        "Master System save state was captured without a cartridge");
            }
            return;
        }
        if (cartridge == null) {
            throw new IllegalStateException("Master System save state requires a cartridge");
        }
        int size = reader.readInt();
        String name = new String(reader.readBytes(), StandardCharsets.UTF_8);
        if (cartridge.size() != size || !cartridge.media().name().equals(name)) {
            throw new IllegalArgumentException("Master System save state cartridge mismatch");
        }
    }

    public MasterSystemDebugSnapshot debugSnapshot() {
        Z80Registers r = cpu.registers();
        int[] vdpRegs = new int[SmsVdp.REGISTER_COUNT];
        for (int i = 0; i < vdpRegs.length; i++) {
            vdpRegs[i] = vdp.register(i);
        }
        int[] psgRegs = new int[8];
        for (int i = 0; i < psgRegs.length; i++) {
            psgRegs[i] = psg.register(i);
        }
        MasterSystemCartridge cart = cartridgeSlot.cartridge();
        MasterSystemBios bios = biosSlot.bios();
        int[] mapper = new int[4];
        if (cart != null) {
            for (int i = 0; i < 4; i++) {
                mapper[i] = cart.mapperRegister(i);
            }
        }
        return new MasterSystemDebugSnapshot(
                frameCount,
                vdp.line(),
                vdp.dot(),
                videoWidth(),
                videoHeight(),
                vdp.framebufferArgb(),
                vdp.framebufferIndices(),
                bus.ram().snapshot(),
                vdp.vramSnapshot(),
                vdp.cramSnapshot(),
                vdpRegs,
                vdp.status(),
                vdp.mode(),
                vdp.frame(),
                psgRegs,
                cart == null ? new byte[0] : cart.cartRamSnapshot(),
                mapper,
                bus.memoryControl(),
                bus.ioControl(),
                new Z80RegisterSnapshot(
                        r.a, r.f, r.b, r.c, r.d, r.e, r.h, r.l,
                        r.a2, r.f2, r.b2, r.c2, r.d2, r.e2, r.h2, r.l2,
                        r.ix, r.iy, r.sp, r.pc, r.i, r.r, r.im, r.memptr,
                        r.iff1, r.iff2, cpu.halted(), cpu.remainingCycles()),
                cart == null ? "none" : cart.media().name(),
                cart == null ? 0 : cart.size(),
                bios == null ? "none" : bios.media().name(),
                bios == null ? 0 : bios.size());
    }
}
