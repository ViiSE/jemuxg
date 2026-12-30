package ru.viise.jemuxg.console.colecovision;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import ru.viise.jemuxg.api.hardware.VideoFrame;
import ru.viise.jemuxg.api.hardware.VideoSink;
import ru.viise.jemuxg.api.storage.MediaKind;
import ru.viise.jemuxg.console.colecovision.debug.ColecoVisionDebugSnapshot;
import ru.viise.jemuxg.core.input.SimpleController;
import ru.viise.jemuxg.storage.media.ByteArrayMedia;

/**
 * Интеграционные тесты ColecoVision: VBlank NMI, чтение статуса VDP
 * сбрасывает линию NMI, IRQ спиннера доставляется в Z80.
 */
public final class ColecoVisionIntegrationTests {

    private static int checks;

    private ColecoVisionIntegrationTests() {
    }

    public static void main(String[] args) {
        vblankNmiOncePerFrame();
        spinnerIrqDelivered();
        resetClearsState();
        System.out.println("ColecoVision integration tests OK, checks=" + checks);
    }

    private static void vblankNmiOncePerFrame() {
        byte[] bios = nmiBios(true);
        ColecoVisionMachine machine = machine(bios, "nmi.col");
        FrameCapture video = new FrameCapture();
        machine.connectVideo(video);

        machine.runFrame();
        check(video.frames.size() == 1, "first frame delivered");
        check(machine.debugSnapshot().ram()[0] == 1,
                "VBlank NMI handler ran once in the first frame");
        machine.runFrame();
        check(machine.debugSnapshot().ram()[0] == 2,
                "VBlank NMI handler ran once in the second frame");
        machine.runFrame();
        check(machine.debugSnapshot().ram()[0] == 3,
                "VBlank NMI handler ran once in the third frame");
        check(machine.frameCount() == 3, "frame counter is 3");

        byte[] noReadBios = nmiBios(false);
        ColecoVisionMachine noRead = machine(noReadBios, "nmi2.col");
        noRead.runFrame();
        noRead.runFrame();
        check(noRead.debugSnapshot().ram()[0] == 1,
                "NMI is edge-triggered and does not retrigger while status is unread");
    }

    private static void spinnerIrqDelivered() {
        byte[] bios = new byte[ColecoVisionConstants.BIOS_SIZE];
        byte[] init = {
            0x31, 0x00, 0x70,        // LD SP,0x7000
            (byte) 0xED, 0x56,       // IM 1
            (byte) 0xFB,             // EI
            0x18, (byte) 0xFE        // JR -2
        };
        System.arraycopy(init, 0, bios, 0, init.length);
        byte[] handler = {
            (byte) 0xF5,             // PUSH AF
            0x3A, 0x01, 0x60,        // LD A,(0x6001)
            0x3C,                    // INC A
            0x32, 0x01, 0x60,        // LD (0x6001),A
            (byte) 0xF1,             // POP AF
            (byte) 0xFB,             // EI
            (byte) 0xED, 0x4D        // RETI
        };
        System.arraycopy(handler, 0, bios, 0x0038, handler.length);
        ColecoVisionMachine machine = machine(bios, "irq.col");
        SimpleController controller = new SimpleController();
        controller.setPaddleMode(true);
        controller.setPaddlePosition(300);
        machine.connectController(0, controller);

        machine.bus().tickSpinner(ColecoVisionConstants.SPINNER_SCAN_CYCLES);
        check(machine.debugSnapshot().ram()[1] == 0,
                "no spinner IRQ without movement");
        controller.setPaddlePosition(316);
        machine.bus().tickSpinner(ColecoVisionConstants.SPINNER_SCAN_CYCLES);
        check(machine.bus().spinnerPulse(0) && machine.bus().spinnerIrq(),
                "spinner scan schedules pulse and IRQ");
        machine.runCycles(1_000);
        int count = machine.debugSnapshot().ram()[1];
        check(count >= 1,
                "spinner IRQ reached Z80 handler at 0x0038 (count=" + count + ")");
    }

    private static void resetClearsState() {
        ColecoVisionMachine machine = machine(nmiBios(true), "reset.col");
        machine.runFrame();
        machine.runFrame();
        check(machine.frameCount() == 2
                        && machine.debugSnapshot().ram()[0] == 2,
                "machine state advances before reset");
        machine.reset();
        ColecoVisionDebugSnapshot snapshot = machine.debugSnapshot();
        check(machine.frameCount() == 0 && machine.frameLine() == 0
                        && machine.lineCycles() == 0,
                "reset clears frame counters");
        check(snapshot.ram()[0] == 0,
                "reset clears RAM");
        machine.runFrame();
        check(machine.debugSnapshot().ram()[0] == 1,
                "program restarts from BIOS after reset");
    }

    /**
     * BIOS: включает VBlank-прерывание VDP (R1=0x20), ждёт в цикле.
     * Обработчик NMI на 0x0066 инкрементирует RAM[0]; при readStatus
     * дополнительно читает статус VDP (сбрасывает линию INT).
     */
    private static byte[] nmiBios(boolean readStatus) {
        byte[] bios = new byte[ColecoVisionConstants.BIOS_SIZE];
        byte[] start = {
            0x31, 0x00, 0x70,        // LD SP,0x7000
            0x3E, 0x20,              // LD A,0x20
            (byte) 0xD3, (byte) 0xA1, // OUT (0xA1),A
            0x3E, (byte) 0x81,       // LD A,0x81
            (byte) 0xD3, (byte) 0xA1, // OUT (0xA1),A
            0x18, (byte) 0xFE         // JR -2
        };
        System.arraycopy(start, 0, bios, 0, start.length);
        byte[] handler = readStatus
                ? new byte[] {
                    (byte) 0xF5,
                    0x3A, 0x00, 0x60,
                    0x3C,
                    0x32, 0x00, 0x60,
                    (byte) 0xDB, (byte) 0xA1, // IN A,(0xA1)
                    (byte) 0xF1,
                    (byte) 0xED, 0x45        // RETN
                }
                : new byte[] {
                    (byte) 0xF5,
                    0x3A, 0x00, 0x60,
                    0x3C,
                    0x32, 0x00, 0x60,
                    (byte) 0xF1,
                    (byte) 0xED, 0x45
                };
        System.arraycopy(handler, 0, bios, 0x0066, handler.length);
        return bios;
    }

    private static ColecoVisionMachine machine(byte[] bios, String cartName) {
        byte[] cart = new byte[ColecoVisionConstants.MIN_ROM_SIZE];
        Arrays.fill(cart, (byte) 0xEA);
        ColecoVisionMachine machine = new ColecoVisionMachine();
        machine.insert(1, new ByteArrayMedia("coleco.rom", MediaKind.CARTRIDGE, bios));
        machine.insert(0, new ByteArrayMedia(cartName, MediaKind.CARTRIDGE, cart));
        return machine;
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
}
