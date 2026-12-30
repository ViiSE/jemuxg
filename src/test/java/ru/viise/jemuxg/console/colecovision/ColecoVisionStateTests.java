package ru.viise.jemuxg.console.colecovision;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import ru.viise.jemuxg.api.hardware.AudioSink;
import ru.viise.jemuxg.api.hardware.Button;
import ru.viise.jemuxg.api.hardware.VideoFrame;
import ru.viise.jemuxg.api.hardware.VideoSink;
import ru.viise.jemuxg.api.storage.MediaKind;
import ru.viise.jemuxg.console.colecovision.debug.ColecoVisionDebugSnapshot;
import ru.viise.jemuxg.core.input.SimpleController;
import ru.viise.jemuxg.core.state.BinaryStateReader;
import ru.viise.jemuxg.core.state.BinaryStateWriter;
import ru.viise.jemuxg.storage.media.ByteArrayMedia;

/**
 * Тесты save/restore ColecoVision, включая середину кадра, BIOS и
 * картридж, режим контроллеров и состояние спиннера.
 */
public final class ColecoVisionStateTests {

    private static int checks;

    private ColecoVisionStateTests() {
    }

    public static void main(String[] args) {
        midFrameRoundTrip();
        spinnerStateRoundTrip();
        slotValidation();
        System.out.println("ColecoVision state tests OK, checks=" + checks);
    }

    private static void midFrameRoundTrip() {
        ColecoVisionMachine machine = machine(stateBios(), stateCart(), "state.col");
        FrameCapture video = new FrameCapture();
        CaptureAudio audio = new CaptureAudio();
        machine.connectVideo(video);
        machine.connectAudio(audio);

        int beforeCycles = 5_000;
        machine.runCycles(beforeCycles);
        ColecoVisionDebugSnapshot before = machine.debugSnapshot();
        int savedLine = machine.frameLine();
        int savedLineCycles = machine.lineCycles();
        check(before.frame() == 0 && before.scanline() == savedLine,
                "mid-frame snapshot reports the active VDP line");
        check(before.dot() == savedLineCycles
                        * ColecoVisionConstants.VDP_DOTS_PER_LINE
                        / ColecoVisionConstants.CPU_CYCLES_PER_LINE,
                "VDP dot follows CPU line timing");
        check(before.ram()[0] == (byte) 0x5A,
                "program wrote system RAM before save");
        check(before.vram()[0] == (byte) 0xA5,
                "program wrote VRAM before save");
        check(before.vdpRegisters()[7] == 0x04,
                "program configured VDP backdrop");
        check(before.psgRegisters()[0] == 0x2E,
                "program configured PSG tone");

        BinaryStateWriter writer = new BinaryStateWriter();
        machine.save(writer);
        byte[] state = writer.toByteArray();
        int remaining = machine.remainingFrameCycles();
        check(remaining == ColecoVisionConstants.CPU_CYCLES_PER_FRAME - beforeCycles,
                "remaining frame cycles are tracked");

        machine.runCycles(remaining);
        check(video.frames.size() == 1, "partial frame completes exactly once");
        int[] expectedFrame = video.frames.get(0).clone();
        short[] expectedAudio = audio.chunk(0);
        check(video.frames.get(0).length == 256 * 192,
                "completed frame has 256x192 pixels");
        check(expectedAudio.length >= ColecoVisionConstants.AUDIO_SAMPLES_PER_FRAME
                        && expectedAudio.length <= ColecoVisionConstants.AUDIO_SAMPLES_PER_FRAME + 1,
                "completed frame flushes about 735 audio samples");

        machine.restore(new BinaryStateReader(state));
        ColecoVisionDebugSnapshot after = machine.debugSnapshot();
        check(machine.frameLine() == savedLine
                        && machine.lineCycles() == savedLineCycles,
                "machine intra-frame timing restored");
        check(after.frame() == before.frame(), "machine frame counter restored");
        check(after.registers().equals(before.registers()), "Z80 registers restored");
        check(Arrays.equals(after.ram(), before.ram()), "1 KB RAM restored");
        check(Arrays.equals(after.vram(), before.vram()), "16 KB VRAM restored");
        check(Arrays.equals(after.vdpRegisters(), before.vdpRegisters()),
                "VDP registers restored");
        check(after.vdpStatus() == before.vdpStatus()
                        && after.vdpMode() == before.vdpMode()
                        && after.vdpLine() == before.vdpLine()
                        && after.vdpFrame() == before.vdpFrame(),
                "VDP status, mode and counters restored");
        check(Arrays.equals(after.psgRegisters(), before.psgRegisters()),
                "PSG registers restored");
        check(Arrays.equals(after.framebufferIndices(), before.framebufferIndices()),
                "index framebuffer restored");
        check(Arrays.equals(after.framebufferArgb(), before.framebufferArgb()),
                "ARGB framebuffer restored");
        check(after.biosName().equals("coleco.rom") && after.biosSize() == 8192,
                "BIOS identity captured in the snapshot");
        check(after.cartridgeName().equals("state.col")
                        && after.cartridgeSize() == 8192,
                "cartridge identity captured in the snapshot");
        check(after.joyMode() == 0, "controller mode captured in the snapshot");

        machine.runCycles(remaining);
        check(video.frames.size() == 2, "frame after restore is delivered");
        check(Arrays.equals(video.frames.get(1), expectedFrame),
                "frame after restore matches the original");
        check(Arrays.equals(audio.chunk(1), expectedAudio),
                "audio after restore matches the original");
    }

    private static void spinnerStateRoundTrip() {
        ColecoVisionMachine machine = machine(stateBios(), stateCart(), "spinner.col");
        SimpleController controller = new SimpleController();
        machine.connectController(0, controller);
        controller.setPaddleMode(true);
        controller.setPaddlePosition(400);
        machine.bus().tickSpinner(ColecoVisionConstants.SPINNER_SCAN_CYCLES);
        controller.setPaddlePosition(416);
        machine.bus().tickSpinner(ColecoVisionConstants.SPINNER_SCAN_CYCLES);
        machine.bus().out(0xC0, 0);
        check(machine.bus().joyMode() == 1, "joystick mode set before save");
        check(machine.bus().spinnerPulse(0) && machine.bus().spinnerIrq(),
                "spinner pulse active before save");
        check(machine.bus().in(0xE0) == 0xFF,
                "spinner D7 visible before save");

        BinaryStateWriter writer = new BinaryStateWriter();
        machine.save(writer);
        byte[] state = writer.toByteArray();
        ColecoVisionDebugSnapshot before = machine.debugSnapshot();

        machine.bus().tickSpinner(10_000);
        machine.bus().out(0x80, 0);
        machine.restore(new BinaryStateReader(state));

        ColecoVisionDebugSnapshot after = machine.debugSnapshot();
        check(after.joyMode() == 1, "controller mode restored");
        check(after.registers().equals(before.registers()), "CPU restored with spinner");
        check(machine.bus().spinnerPulse(0) && machine.bus().spinnerIrq(),
                "spinner pulse and IRQ restored");
        check(machine.bus().in(0xE0) == 0xFF,
                "spinner D7 restored on controller read");
        machine.runCycles(2_000);
        ColecoVisionDebugSnapshot continuation = machine.debugSnapshot();
        check(continuation.joyMode() == 1
                        && machine.frameLine() > 0,
                "restored machine continues from saved state");
    }

    private static void slotValidation() {
        byte[] bios = stateBios();
        byte[] cart = stateCart();
        ColecoVisionMachine machine = machine(bios, cart, "original.col");
        machine.runCycles(2_000);
        BinaryStateWriter writer = new BinaryStateWriter();
        machine.save(writer);
        byte[] state = writer.toByteArray();

        machine.eject(0);
        machine.insert(0, new ByteArrayMedia(
                "other.col", MediaKind.CARTRIDGE, cart));
        expectFailure(machine, state,
                "different cartridge name is rejected", IllegalArgumentException.class);

        machine.eject(0);
        machine.insert(0, new ByteArrayMedia(
                "original.col", MediaKind.CARTRIDGE, new byte[16_384]));
        expectFailure(machine, state,
                "different cartridge size is rejected", IllegalArgumentException.class);

        machine.eject(0);
        expectFailure(machine, state,
                "missing cartridge is rejected", IllegalStateException.class);

        ColecoVisionMachine other = machine(bios, cart, "original.col");
        other.eject(1);
        other.insert(1, new ByteArrayMedia(
                "other.rom", MediaKind.CARTRIDGE, bios));
        expectFailure(other, state,
                "different BIOS name is rejected", IllegalArgumentException.class);

        ColecoVisionMachine noBios = machine(bios, cart, "original.col");
        noBios.eject(1);
        expectFailure(noBios, state,
                "missing BIOS is rejected", IllegalStateException.class);
    }

    private static void expectFailure(ColecoVisionMachine machine, byte[] state,
            String message, Class<? extends RuntimeException> type) {
        boolean thrown = false;
        try {
            machine.restore(new BinaryStateReader(state));
        } catch (RuntimeException error) {
            thrown = type.isInstance(error);
        }
        check(thrown, message);
    }

    private static ColecoVisionMachine machine(byte[] bios, byte[] cart, String name) {
        ColecoVisionMachine machine = new ColecoVisionMachine();
        machine.insert(1, new ByteArrayMedia("coleco.rom", MediaKind.CARTRIDGE, bios));
        machine.insert(0, new ByteArrayMedia(name, MediaKind.CARTRIDGE, cart));
        return machine;
    }

    /**
     * BIOS-программа: пишет 0x5A в RAM[0], 0xA5 в VRAM[0], R7=0x04 и
     * PSG-тон 0x2E, затем зацикливается.
     */
    private static byte[] stateBios() {
        byte[] rom = new byte[ColecoVisionConstants.BIOS_SIZE];
        byte[] code = {
            0x3E, 0x5A,             // LD A,0x5A
            0x32, 0x00, 0x60,       // LD (0x6000),A
            0x3E, 0x00,             // LD A,0x00
            (byte) 0xD3, (byte) 0xA1, // OUT (0xA1),A
            0x3E, 0x40,             // LD A,0x40
            (byte) 0xD3, (byte) 0xA1, // OUT (0xA1),A
            0x3E, (byte) 0xA5,      // LD A,0xA5
            (byte) 0xD3, (byte) 0xA0, // OUT (0xA0),A
            0x3E, 0x04,             // LD A,0x04
            (byte) 0xD3, (byte) 0xA1, // OUT (0xA1),A
            0x3E, (byte) 0x87,      // LD A,0x87
            (byte) 0xD3, (byte) 0xA1, // OUT (0xA1),A
            0x3E, (byte) 0x8E,      // LD A,0x8E
            (byte) 0xD3, (byte) 0xE0, // OUT (0xE0),A
            0x3E, 0x02,             // LD A,0x02
            (byte) 0xD3, (byte) 0xE0, // OUT (0xE0),A
            0x18, (byte) 0xFE        // JR -2
        };
        System.arraycopy(code, 0, rom, 0, code.length);
        return rom;
    }

    private static byte[] stateCart() {
        byte[] rom = new byte[ColecoVisionConstants.MIN_ROM_SIZE];
        Arrays.fill(rom, (byte) 0xEA);
        return rom;
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError("FAILED: " + message);
        }
        checks++;
        System.out.println("OK: " + message);
    }

    private static final class FrameCapture implements VideoSink {
        private final List<int[]> frames = new ArrayList<>();

        @Override
        public void frameReady(VideoFrame frame) {
            frames.add(frame.pixels().clone());
        }
    }

    private static final class CaptureAudio implements AudioSink {
        private final List<short[]> chunks = new ArrayList<>();

        @Override
        public void samplesReady(short[] samples, int count) {
            chunks.add(Arrays.copyOf(samples, count));
        }

        short[] chunk(int index) {
            return chunks.get(index);
        }
    }
}
