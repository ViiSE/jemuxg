package ru.viise.jemuxg.console.colecovision;

import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import javax.imageio.ImageIO;
import ru.viise.jemuxg.api.storage.MediaKind;
import ru.viise.jemuxg.console.colecovision.debug.ColecoVisionDebugSnapshot;
import ru.viise.jemuxg.console.colecovision.debug.ColecoVisionDebugger;
import ru.viise.jemuxg.core.debug.FileDebugSession;
import ru.viise.jemuxg.storage.media.ByteArrayMedia;

/**
 * Тесты отладочного дампа ColecoVision.
 */
public final class ColecoVisionDebuggerTests {

    private static int checks;

    private ColecoVisionDebuggerTests() {
    }

    public static void main(String[] args) throws Exception {
        snapshot();
        dumpFiles();
        System.out.println("ColecoVision debugger tests OK, checks=" + checks);
    }

    private static void snapshot() {
        ColecoVisionMachine machine = machine();
        machine.runFrame();
        ColecoVisionDebugSnapshot snapshot = machine.debugSnapshot();

        check(snapshot.frame() == 1, "debug snapshot reports frame 1");
        check(snapshot.width() == 256 && snapshot.height() == 192,
                "debug snapshot reports 256x192");
        check(snapshot.ram()[0] == (byte) 0x5A, "debug snapshot sees RAM write");
        check(snapshot.vram()[0] == (byte) 0xA5, "debug snapshot sees VRAM write");
        check(snapshot.vdpRegisters()[7] == 0x04,
                "debug snapshot sees VDP register write");
        check(snapshot.psgRegisters()[0] == 0x2E,
                "debug snapshot sees PSG register write");
        check(snapshot.registers().pc() >= 0, "debug snapshot has Z80 registers");
        check("coleco.rom".equals(snapshot.biosName()) && snapshot.biosSize() == 8192,
                "debug snapshot has BIOS identity");
        check("debug.col".equals(snapshot.cartridgeName())
                        && snapshot.cartridgeSize() == 8192,
                "debug snapshot has cartridge identity");
        check(snapshot.joyMode() == 0, "debug snapshot has controller mode");
        check(snapshot.framebufferArgb().length == 256 * 192
                        && snapshot.framebufferIndices().length == 256 * 192,
                "debug snapshot framebuffers have 256x192 pixels");
    }

    private static void dumpFiles() throws Exception {
        ColecoVisionMachine machine = machine();
        machine.runFrame();
        ColecoVisionDebugger debugger = new ColecoVisionDebugger(machine);

        Path tempDir = Files.createTempDirectory("jemuxg-coleco-debug-");
        FileDebugSession session = new FileDebugSession(tempDir, "debug.col", 42);
        debugger.capture(session);
        Path dir = session.directory();

        check(Files.isRegularFile(dir.resolve("screenshot.png")),
                "screenshot.png is written");
        BufferedImage image = ImageIO.read(dir.resolve("screenshot.png").toFile());
        check(image.getWidth() == 256 && image.getHeight() == 192,
                "screenshot.png is 256x192");
        check(Files.size(dir.resolve("framebuffer.argb")) == 256L * 192L * 4L,
                "framebuffer.argb has 4 bytes per pixel");
        check(Files.size(dir.resolve("framebuffer.idx")) == 256L * 192L,
                "framebuffer.idx has 1 byte per pixel");
        check(Files.size(dir.resolve("ram.bin")) == 1024,
                "ram.bin is 1 KB");
        check(Files.size(dir.resolve("vram.bin")) == 16_384,
                "vram.bin is 16 KB");

        byte[] argb = Files.readAllBytes(dir.resolve("framebuffer.argb"));
        int firstPixel = ByteBuffer.wrap(argb).order(ByteOrder.LITTLE_ENDIAN).getInt(0);
        check(firstPixel == machine.debugSnapshot().framebufferArgb()[0],
                "framebuffer.argb stores little-endian ARGB");

        String registers = Files.readString(dir.resolve("registers.txt"),
                StandardCharsets.UTF_8);
        check(registers.contains("PC=") && registers.contains("SP="),
                "registers.txt contains Z80 registers");
        check(registers.contains("joyMode=0"), "registers.txt contains joyMode");
        check(registers.contains("VDP R0=") && registers.contains("PSG R0="),
                "registers.txt contains VDP and PSG registers");
        check(registers.contains("bios=coleco.rom size=8192"),
                "registers.txt contains BIOS identity");
        check(registers.contains("cartridge=debug.col size=8192"),
                "registers.txt contains cartridge identity");
        check(registers.contains("frame=1 scanline="),
                "registers.txt contains frame and scanline");

        String hashes = Files.readString(dir.resolve("hashes.txt"),
                StandardCharsets.UTF_8);
        long hashLines = Arrays.stream(hashes.split("\\R"))
                .filter(line -> !line.isBlank()).count();
        check(hashLines == 4, "hashes.txt has four SHA-256 lines");
        check(hashes.contains("framebuffer.argb")
                        && hashes.contains("framebuffer.idx")
                        && hashes.contains("ram.bin")
                        && hashes.contains("vram.bin"),
                "hashes.txt names all binary artifacts");

        String meta = Files.readString(dir.resolve("meta.json"),
                StandardCharsets.UTF_8);
        check(meta.contains("\"console\": \"colecovision\""),
                "meta.json has console id");
        check(meta.contains("\"rom\": \"debug.col\""),
                "meta.json has ROM name");
        check(meta.contains("\"frame\": 42"), "meta.json has frame number");
        check(meta.contains("\"width\": 256") && meta.contains("\"height\": 192"),
                "meta.json has dimensions");
        check(meta.contains("\"bios\": \"coleco.rom\"")
                        && meta.contains("\"biosSize\": 8192"),
                "meta.json has BIOS info");
        check(meta.contains("\"cartridge\": \"debug.col\"")
                        && meta.contains("\"cartridgeSize\": 8192"),
                "meta.json has cartridge info");
        check(meta.contains("\"joyMode\": 0"), "meta.json has joyMode");
        check(meta.contains("\"vdpMode\":"), "meta.json has VDP mode");
    }

    private static ColecoVisionMachine machine() {
        byte[] bios = new byte[ColecoVisionConstants.BIOS_SIZE];
        byte[] code = {
            0x3E, 0x5A,
            0x32, 0x00, 0x60,
            0x3E, 0x00,
            (byte) 0xD3, (byte) 0xA1,
            0x3E, 0x40,
            (byte) 0xD3, (byte) 0xA1,
            0x3E, (byte) 0xA5,
            (byte) 0xD3, (byte) 0xA0,
            0x3E, 0x04,
            (byte) 0xD3, (byte) 0xA1,
            0x3E, (byte) 0x87,
            (byte) 0xD3, (byte) 0xA1,
            0x3E, (byte) 0x8E,
            (byte) 0xD3, (byte) 0xE0,
            0x3E, 0x02,
            (byte) 0xD3, (byte) 0xE0,
            0x18, (byte) 0xFE
        };
        System.arraycopy(code, 0, bios, 0, code.length);
        byte[] cart = new byte[ColecoVisionConstants.MIN_ROM_SIZE];
        Arrays.fill(cart, (byte) 0xEA);
        ColecoVisionMachine machine = new ColecoVisionMachine();
        machine.insert(1, new ByteArrayMedia("coleco.rom", MediaKind.CARTRIDGE, bios));
        machine.insert(0, new ByteArrayMedia("debug.col", MediaKind.CARTRIDGE, cart));
        return machine;
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError("FAILED: " + message);
        }
        checks++;
        System.out.println("OK: " + message);
    }
}
