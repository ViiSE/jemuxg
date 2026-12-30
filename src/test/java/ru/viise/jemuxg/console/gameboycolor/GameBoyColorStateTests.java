package ru.viise.jemuxg.console.gameboycolor;

import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.imageio.ImageIO;
import ru.viise.jemuxg.api.hardware.AudioSink;
import ru.viise.jemuxg.api.hardware.VideoFrame;
import ru.viise.jemuxg.api.hardware.VideoSink;
import ru.viise.jemuxg.api.storage.MediaKind;
import ru.viise.jemuxg.console.gameboycolor.debug.GameBoyColorDebugSnapshot;
import ru.viise.jemuxg.console.gameboycolor.debug.GameBoyColorDebugger;
import ru.viise.jemuxg.core.debug.FileDebugSession;
import ru.viise.jemuxg.core.state.BinaryStateReader;
import ru.viise.jemuxg.core.state.BinaryStateWriter;
import ru.viise.jemuxg.storage.media.ByteArrayMedia;

/**
 * Тесты save/restore и отладочного дампа Game Boy Color.
 */
public final class GameBoyColorStateTests {

    private static int checks;

    private GameBoyColorStateTests() {
    }

    public static void main(String[] args) throws Exception {
        midFrameRoundTrip();
        identityValidation();
        debuggerDump();
        System.out.println("Game Boy Color state tests OK, checks=" + checks);
    }

    private static GameBoyColorMachine machine() {
        byte[] program = {
                0x3E, 0x00,
                (byte) 0xE0, 0x40,                    // LCDC off для доступа к VRAM
                0x3E, 0x5A,
                (byte) 0xEA, 0x00, (byte) 0xC0,       // WRAM bank0
                0x3E, 0x02,
                (byte) 0xE0, 0x70,                    // SVBK=2
                0x3E, (byte) 0xA5,
                (byte) 0xEA, 0x00, (byte) 0xD0,       // WRAM bank2
                0x3E, 0x01,
                (byte) 0xE0, 0x4F,                    // VBK=1
                0x3E, (byte) 0x77,
                (byte) 0xEA, 0x00, (byte) 0x80,       // VRAM bank1
                0x3E, (byte) 0x91,
                (byte) 0xE0, 0x40,                    // LCDC on
                (byte) 0x18, (byte) 0xFE
        };
        GameBoyColorMachine m = GameBoyColorTestSupport.machine(
                GameBoyColorTestSupport.romWithProgram(0x8000, 0x00, 0, "CGBSTATE", program));
        m.runCycles(5_000);
        return m;
    }

    private static void midFrameRoundTrip() {
        GameBoyColorMachine m = machine();
        FrameCapture video = new FrameCapture();
        CaptureAudio audio = new CaptureAudio();
        m.connectVideo(video);
        m.connectAudio(audio);
        GameBoyColorDebugSnapshot before = m.debugSnapshot();
        int savedCycle = m.frameCycle();
        check((before.wram()[0] & 0xFF) == 0x5A,
                "program wrote WRAM bank 0 before save");
        check((before.wram()[2 * 0x1000] & 0xFF) == 0xA5,
                "program wrote WRAM bank 2 before save");
        check((before.vramBank1()[0] & 0xFF) == 0x77,
                "program wrote VRAM bank 1 before save");
        check(before.svbk() == 2 && before.vbk() == 1,
                "CGB bank registers captured in snapshot");

        BinaryStateWriter writer = new BinaryStateWriter();
        m.save(writer);
        byte[] state = writer.toByteArray();

        m.runFrame();
        check(video.frames.size() == 1, "partial CGB frame completes once");
        int[] expectedFrame = video.frames.get(0).clone();
        short[] expectedAudio = audio.lastChunk.clone();

        m.restore(new BinaryStateReader(state));
        GameBoyColorDebugSnapshot after = m.debugSnapshot();
        check(m.frameCycle() == savedCycle && after.frame() == before.frame(),
                "frame position and counter restored");
        check(after.registers().equals(before.registers()), "CPU registers restored");
        check(Arrays.equals(after.wram(), before.wram()), "32 KB WRAM restored");
        check(Arrays.equals(after.vram(), before.vram())
                        && Arrays.equals(after.vramBank1(), before.vramBank1()),
                "both VRAM banks restored");
        check(Arrays.equals(after.bgPalette(), before.bgPalette())
                        && Arrays.equals(after.objPalette(), before.objPalette()),
                "BG/OBJ palette RAM restored");
        check(after.svbk() == before.svbk() && after.vbk() == before.vbk()
                        && after.key1() == before.key1()
                        && after.doubleSpeed() == before.doubleSpeed(),
                "CGB registers restored");
        check(after.hdmaActive() == before.hdmaActive()
                        && after.hdmaRemaining() == before.hdmaRemaining(),
                "HDMA state restored");
        check(Arrays.equals(after.framebufferArgb(), before.framebufferArgb()),
                "CGB ARGB framebuffer restored");

        m.runFrame();
        check(video.frames.size() == 2, "frame after restore is delivered");
        check(Arrays.equals(video.frames.get(1), expectedFrame),
                "CGB frame after restore matches the original");
        check(Arrays.equals(audio.lastChunk, expectedAudio),
                "CGB audio after restore matches the original");
    }

    private static void identityValidation() {
        GameBoyColorMachine m = machine();
        BinaryStateWriter writer = new BinaryStateWriter();
        m.save(writer);
        byte[] state = writer.toByteArray();
        m.eject(0);
        m.insert(0, new ByteArrayMedia("other.gbc", MediaKind.CARTRIDGE,
                GameBoyColorTestSupport.romWithProgram(0x8000, 0, 0, "OTHER",
                        new byte[]{(byte) 0x18, (byte) 0xFE})));
        expectFailure(m, state, "different CGB cartridge name is rejected",
                IllegalArgumentException.class);
        m.eject(0);
        expectFailure(m, state, "missing CGB cartridge is rejected",
                IllegalStateException.class);

        byte[] bios = new byte[2304];
        m.insert(0, new ByteArrayMedia("test.gbc", MediaKind.CARTRIDGE,
                GameBoyColorTestSupport.romWithProgram(0x8000, 0, 0, "CGBSTATE",
                        new byte[]{(byte) 0x18, (byte) 0xFE})));
        m.insert(1, new ByteArrayMedia("cgb_boot.bin", MediaKind.CARTRIDGE, bios));
        expectFailure(m, state, "unexpected CGB boot ROM is rejected",
                IllegalStateException.class);
    }

    private static void debuggerDump() throws Exception {
        GameBoyColorMachine m = machine();
        m.runFrame();
        GameBoyColorDebugger debugger = new GameBoyColorDebugger(m);
        Path tempDir = Files.createTempDirectory("jemuxg-gbc-debug-");
        FileDebugSession session = new FileDebugSession(tempDir, "test.gbc", 7);
        debugger.capture(session);
        Path dir = session.directory();
        BufferedImage image = ImageIO.read(dir.resolve("screenshot.png").toFile());
        check(image.getWidth() == 160 && image.getHeight() == 144,
                "CGB screenshot is 160x144");
        check(Files.size(dir.resolve("wram.bin")) == 32_768
                        && Files.size(dir.resolve("vram.bin")) == 8192
                        && Files.size(dir.resolve("vram-bank1.bin")) == 8192,
                "CGB debugger writes 32 KB WRAM and two VRAM banks");
        check(Files.size(dir.resolve("bg-palette.bin")) == 64
                        && Files.size(dir.resolve("obj-palette.bin")) == 64,
                "CGB debugger writes palette RAM");
        String registers = Files.readString(dir.resolve("registers.txt"),
                StandardCharsets.UTF_8);
        check(registers.contains("doubleSpeed=") && registers.contains("SVBK=")
                        && registers.contains("VBK=") && registers.contains("HDMA="),
                "registers.txt contains CGB state");
        String hashes = Files.readString(dir.resolve("hashes.txt"),
                StandardCharsets.UTF_8);
        long lines = Arrays.stream(hashes.split("\\R"))
                .filter(line -> !line.isBlank()).count();
        check(lines == 10, "hashes.txt has ten SHA-256 lines");
        String meta = Files.readString(dir.resolve("meta.json"),
                StandardCharsets.UTF_8);
        check(meta.contains("\"console\": \"gameboycolor\"")
                        && meta.contains("\"doubleSpeed\":"),
                "meta.json identifies gameboycolor and speed mode");
    }

    private static void expectFailure(GameBoyColorMachine m, byte[] state,
            String message, Class<? extends RuntimeException> type) {
        boolean thrown = false;
        try {
            m.restore(new BinaryStateReader(state));
        } catch (RuntimeException error) {
            thrown = type.isInstance(error);
        }
        check(thrown, message);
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
        private short[] lastChunk = new short[0];

        @Override
        public void samplesReady(short[] samples, int count) {
            lastChunk = Arrays.copyOf(samples, count);
        }
    }
}
