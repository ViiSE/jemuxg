package ru.viise.jemuxg.console.mastersystem;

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
import ru.viise.jemuxg.console.mastersystem.debug.MasterSystemDebugSnapshot;
import ru.viise.jemuxg.console.mastersystem.debug.MasterSystemDebugger;
import ru.viise.jemuxg.core.debug.FileDebugSession;
import ru.viise.jemuxg.core.state.BinaryStateReader;
import ru.viise.jemuxg.core.state.BinaryStateWriter;
import ru.viise.jemuxg.storage.media.ByteArrayMedia;

/**
 * Тесты save/restore и отладочного дампа Sega Master System.
 */
public final class MasterSystemStateTests {

    private static int checks;

    private MasterSystemStateTests() {
    }

    public static void main(String[] args) throws Exception {
        midFrameRoundTrip();
        identityValidation();
        debuggerDump();
        System.out.println("Master System state tests OK, checks=" + checks);
    }

    private static MasterSystemMachine machine() {
        byte[] program = {
                0x3E, 0x5A,
                0x32, 0x00, (byte) 0xC0,       // LD (C000),A
                0x3E, 0x34,
                (byte) 0xD3, (byte) 0xBF,      // VDP control low
                0x3E, 0x52,
                (byte) 0xD3, (byte) 0xBF,      // адрес 0x1234, запись VRAM
                0x3E, (byte) 0xA5,
                (byte) 0xD3, (byte) 0xBE,      // VRAM[0x1234]=A5
                0x3E, 0x00,
                (byte) 0xD3, (byte) 0xBF,
                0x3E, (byte) 0xC0,
                (byte) 0xD3, (byte) 0xBF,
                0x3E, 0x0C,
                (byte) 0xD3, (byte) 0xBE,      // CRAM[0]=0x0C
                0x18, (byte) 0xFE
        };
        MasterSystemMachine m = MasterSystemTestSupport.machine(
                MasterSystemTestSupport.romWithProgram(16384, program));
        // Включаем RAM картриджа и пишем байт.
        m.bus().write(0xFFFC, 0x08);
        m.bus().write(0x8000, 0x77);
        m.runCycles(5_000);
        return m;
    }

    private static void midFrameRoundTrip() {
        MasterSystemMachine m = machine();
        FrameCapture video = new FrameCapture();
        CaptureAudio audio = new CaptureAudio();
        m.connectVideo(video);
        m.connectAudio(audio);
        MasterSystemDebugSnapshot before = m.debugSnapshot();
        int savedLine = m.frameLine();
        int savedCycles = m.lineCycles();
        check(before.frame() == 0 && savedLine == m.frameLine(),
                "mid-frame snapshot reports active frame");
        check(before.ram()[0] == 0x5A, "program wrote RAM before save");
        check(before.vram()[0x1234] == (byte) 0xA5, "program wrote VRAM before save");
        check(before.cram()[0] == 0x0C, "program wrote CRAM before save");
        check(before.cartRam()[0] == 0x77, "cartridge RAM written before save");

        BinaryStateWriter writer = new BinaryStateWriter();
        m.save(writer);
        byte[] state = writer.toByteArray();

        m.runFrame();
        check(video.frames.size() == 1, "partial SMS frame completes once");
        int[] expectedFrame = video.frames.get(0).clone();
        short[] expectedAudio = audio.lastChunk.clone();

        m.restore(new BinaryStateReader(state));
        MasterSystemDebugSnapshot after = m.debugSnapshot();
        check(m.frameLine() == savedLine && m.lineCycles() == savedCycles,
                "SMS frame line and cycles restored");
        check(after.frame() == before.frame() && after.registers().equals(before.registers()),
                "SMS frame counter and CPU restored");
        check(Arrays.equals(after.ram(), before.ram()), "SMS RAM restored");
        check(Arrays.equals(after.vram(), before.vram()), "SMS VRAM restored");
        check(Arrays.equals(after.cram(), before.cram()), "SMS CRAM restored");
        check(Arrays.equals(after.cartRam(), before.cartRam()),
                "SMS cartridge RAM restored");
        check(Arrays.equals(after.mapperRegisters(), before.mapperRegisters())
                        && after.memoryControl() == before.memoryControl()
                        && after.ioControl() == before.ioControl(),
                "SMS mapper and port control restored");
        check(Arrays.equals(after.vdpRegisters(), before.vdpRegisters())
                        && after.vdpStatus() == before.vdpStatus()
                        && after.vdpMode() == before.vdpMode(),
                "SMS VDP registers and status restored");
        check(Arrays.equals(after.psgRegisters(), before.psgRegisters()),
                "SMS PSG restored");
        check(Arrays.equals(after.framebufferArgb(), before.framebufferArgb()),
                "SMS framebuffer restored");

        m.runFrame();
        check(video.frames.size() == 2, "SMS frame after restore is delivered");
        check(Arrays.equals(video.frames.get(1), expectedFrame),
                "SMS frame after restore matches the original");
        check(Arrays.equals(audio.lastChunk, expectedAudio),
                "SMS audio after restore matches the original");
    }

    private static void identityValidation() {
        MasterSystemMachine m = machine();
        BinaryStateWriter writer = new BinaryStateWriter();
        m.save(writer);
        byte[] state = writer.toByteArray();
        byte[] rom = MasterSystemTestSupport.loopRom();
        m.eject(0);
        m.insert(0, new ByteArrayMedia("other.sms", MediaKind.CARTRIDGE, rom));
        expectFailure(m, state, "different cartridge is rejected",
                IllegalArgumentException.class);
        m.eject(0);
        expectFailure(m, state, "missing cartridge is rejected",
                IllegalStateException.class);

        byte[] bios = new byte[8192];
        m.insert(0, new ByteArrayMedia("test.sms", MediaKind.CARTRIDGE,
                MasterSystemTestSupport.romWithProgram(16384,
                        new byte[]{(byte) 0x18, (byte) 0xFE})));
        m.insert(1, new ByteArrayMedia("bios.sms", MediaKind.CARTRIDGE, bios));
        expectFailure(m, state, "unexpected BIOS is rejected",
                IllegalStateException.class);
    }

    private static void debuggerDump() throws Exception {
        MasterSystemMachine m = machine();
        m.runFrame();
        MasterSystemDebugger debugger = new MasterSystemDebugger(m);
        Path dir = Files.createTempDirectory("jemuxg-sms-debug-");
        FileDebugSession session = new FileDebugSession(dir, "test.sms", 9);
        debugger.capture(session);
        Path out = session.directory();
        BufferedImage image = ImageIO.read(out.resolve("screenshot.png").toFile());
        check(image.getWidth() == 256 && image.getHeight() == 192,
                "SMS screenshot is 256x192");
        check(Files.size(out.resolve("ram.bin")) == 8192
                        && Files.size(out.resolve("vram.bin")) == 16384
                        && Files.size(out.resolve("cram.bin")) == 32,
                "SMS debugger writes RAM, VRAM and CRAM");
        String registers = Files.readString(out.resolve("registers.txt"),
                StandardCharsets.UTF_8);
        check(registers.contains("VDP R0=") && registers.contains("PSG R0=")
                        && registers.contains("mapper=") && registers.contains("memoryControl="),
                "registers.txt contains SMS state");
        String hashes = Files.readString(out.resolve("hashes.txt"),
                StandardCharsets.UTF_8);
        long lines = Arrays.stream(hashes.split("\\R"))
                .filter(line -> !line.isBlank()).count();
        check(lines == 6, "hashes.txt has six SHA-256 lines");
        String meta = Files.readString(out.resolve("meta.json"),
                StandardCharsets.UTF_8);
        check(meta.contains("\"console\": \"mastersystem\"")
                        && meta.contains("\"vdpMode\":"),
                "meta.json identifies mastersystem");
    }

    private static void expectFailure(MasterSystemMachine m, byte[] state,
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
