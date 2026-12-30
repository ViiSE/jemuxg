package ru.viise.jemuxg.console.gameboy;

import java.util.ArrayList;
import java.util.List;
import ru.viise.jemuxg.api.hardware.AudioSink;
import ru.viise.jemuxg.api.hardware.Button;
import ru.viise.jemuxg.api.hardware.VideoFrame;
import ru.viise.jemuxg.api.hardware.VideoSink;
import ru.viise.jemuxg.core.input.SimpleController;
import ru.viise.jemuxg.hardware.video.ppu_dmg.GameBoyPpu;

/**
 * Интеграционные тесты Game Boy: отрисовка кадра программой, серийный
 * вывод, ввод с контроллера и согласованность audio/video потоков.
 */
public final class GameBoyIntegrationTests {

    private static int checks;

    private GameBoyIntegrationTests() {
    }

    public static void main(String[] args) {
        programRendersFrame();
        programWritesSerial();
        controllerInput();
        audioVideoStreams();
        System.out.println("Game Boy integration tests OK, checks=" + checks);
    }

    private static void programRendersFrame() {
        // Программа заполняет тайл 0 (цвет 1 в первом столбце всех 8 рядов)
        // и зацикливается.
        byte[] program = {
                0x3E, 0x00,
                (byte) 0xE0, 0x40,             // LCDC off
                0x21, 0x00, (byte) 0x80,       // HL = 0x8000 (тайл 0)
                0x06, 0x08,                    // B = 8 рядов
                0x3E, (byte) 0x80,             // loop: A = 0x80
                0x22,                          // LD (HL+),A
                (byte) 0xAF,                   // XOR A
                0x22,                          // LD (HL+),A
                0x05,                          // DEC B
                0x20, (byte) 0xF8,             // JR NZ, loop
                0x3E, (byte) 0xE4,
                (byte) 0xE0, 0x47,             // BGP
                0x3E, (byte) 0x93,
                (byte) 0xE0, 0x40,             // LCDC on, BG+OBJ, unsigned tiles
                (byte) 0x18, (byte) 0xFE
        };
        GameBoyMachine machine = GameBoyTestSupport.machine(
                GameBoyTestSupport.romWithProgram(0x8000, 0x00, 0, "RENDER", program));
        FrameCapture video = new FrameCapture();
        CaptureAudio audio = new CaptureAudio();
        machine.connectVideo(video);
        machine.connectAudio(audio);
        machine.reset();
        machine.runFrame();
        check(video.frames.size() == 1, "program run delivers one frame");
        int[] pixels = video.frames.get(0);
        check(pixels.length == 160 * 144, "frame is 160x144");
        int nonLight = 0;
        for (int pixel : pixels) {
            if (pixel == GameBoyPpu.colorForShade(1)) {
                nonLight++;
            }
        }
        check(nonLight == 2880,
                "program-rendered tiles draw 2880 non-background pixels");
        check(audio.totalSamples >= 736 && audio.totalSamples <= 740,
                "frame delivers about 738 audio samples");
    }

    private static void programWritesSerial() {
        byte[] program = {
                0x3E, (byte) 'H',
                (byte) 0xE0, 0x01,             // SB='H'
                0x3E, (byte) 0x81,
                (byte) 0xE0, 0x02,             // SC=0x81 start transfer
                (byte) 0x18, (byte) 0xFE
        };
        GameBoyMachine machine = GameBoyTestSupport.machine(
                GameBoyTestSupport.romWithProgram(0x8000, 0x00, 0, "SERIAL", program));
        machine.runFrame();
        check("H".equals(machine.debugSnapshot().serialOutput()),
                "program serial output is captured");
    }

    private static void controllerInput() {
        byte[] program = {
                0x3E, 0x20,
                (byte) 0xE0, 0x00,             // select direction keys
                (byte) 0xF0, 0x00,             // LDH A,(FF00)
                (byte) 0xE6, 0x0F,
                (byte) 0xEA, 0x00, (byte) 0xC0, // WRAM[0] = lines
                (byte) 0x18, (byte) 0xFE
        };
        GameBoyMachine machine = GameBoyTestSupport.machine(
                GameBoyTestSupport.romWithProgram(0x8000, 0x00, 0, "INPUT", program));
        SimpleController controller = new SimpleController();
        machine.connectController(0, controller);
        controller.press(Button.RIGHT);
        machine.runCycles(200);
        check((machine.bus().wramSnapshot()[0] & 0xFF) == 0x0E,
                "program reads pressed Right from FF00");
        controller.releaseAll();
    }

    private static void audioVideoStreams() {
        GameBoyMachine machine = GameBoyTestSupport.machine(
                GameBoyTestSupport.romWithProgram(0x8000, 0x00, 0, "STREAM",
                        new byte[]{(byte) 0x18, (byte) 0xFE}));
        FrameCapture video = new FrameCapture();
        CaptureAudio audio = new CaptureAudio();
        machine.connectVideo(video);
        machine.connectAudio(audio);
        machine.reset();
        for (int i = 0; i < 5; i++) {
            machine.runFrame();
        }
        check(video.frames.size() == 5, "five runFrame calls deliver five frames");
        check(machine.frameCount() == 5, "frame counter reaches five");
        check(audio.totalSamples >= 5 * 736 && audio.totalSamples <= 5 * 740,
                "five frames deliver about five frame worth of samples");
        check(machine.frameCycle() == 0, "frame cycle is aligned after full frames");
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
        private int totalSamples;

        @Override
        public void samplesReady(short[] samples, int count) {
            totalSamples += count;
        }
    }
}
