package ru.viise.jemuxg.console.gameboy;

import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import javax.imageio.ImageIO;
import ru.viise.jemuxg.console.gameboy.debug.GameBoyDebugSnapshot;
import ru.viise.jemuxg.console.gameboy.debug.GameBoyDebugger;
import ru.viise.jemuxg.core.debug.FileDebugSession;

/**
 * Тесты отладочного дампа Game Boy.
 */
public final class GameBoyDebuggerTests {

    private static int checks;

    private GameBoyDebuggerTests() {
    }

    public static void main(String[] args) throws Exception {
        snapshot();
        dumpFiles();
        System.out.println("Game Boy debugger tests OK, checks=" + checks);
    }

    private static GameBoyMachine machine() {
        byte[] program = {
                0x3E, 0x00,
                (byte) 0xE0, 0x40,
                0x3E, 0x5A,
                (byte) 0xEA, 0x00, (byte) 0xC0,
                0x3E, (byte) 0xA5,
                (byte) 0xEA, 0x00, (byte) 0x80,
                0x3E, (byte) 0x80,
                (byte) 0xE0, 0x26,
                0x3E, 0x77,
                (byte) 0xE0, 0x24,
                0x3E, (byte) 0x91,
                (byte) 0xE0, 0x40,
                (byte) 0x18, (byte) 0xFE
        };
        byte[] rom = GameBoyTestSupport.romWithProgram(
                0x8000, 0x00, 0, "DEBUG", program);
        GameBoyMachine machine = new GameBoyMachine();
        machine.insert(0, GameBoyTestSupport.cart("debug.gb", rom));
        return machine;
    }

    private static void snapshot() {
        GameBoyMachine machine = machine();
        machine.runFrame();
        GameBoyDebugSnapshot snapshot = machine.debugSnapshot();

        check(snapshot.frame() == 1, "debug snapshot reports frame 1");
        check(snapshot.width() == 160 && snapshot.height() == 144,
                "debug snapshot reports 160x144");
        check((snapshot.wram()[0] & 0xFF) == 0x5A,
                "debug snapshot sees work RAM write");
        check((snapshot.vram()[0] & 0xFF) == 0xA5,
                "debug snapshot sees VRAM write");
        check(snapshot.ppuLcdc() == 0x91, "debug snapshot sees LCDC write");
        check(snapshot.apuRegisters()[0x16] == 0xF0,
                "debug snapshot sees APU power register");
        check(snapshot.registers().pc() >= 0,
                "debug snapshot has LR35902 registers");
        check("none".equals(snapshot.biosName()) && snapshot.biosSize() == 0,
                "debug snapshot has absent BIOS identity");
        check("debug.gb".equals(snapshot.cartridgeName())
                        && snapshot.cartridgeSize() == 0x8000
                        && "DEBUG".equals(snapshot.cartridgeTitle())
                        && snapshot.mapperType() == 0,
                "debug snapshot has cartridge identity");
        check(snapshot.framebufferArgb().length == 160 * 144
                        && snapshot.framebufferIndices().length == 160 * 144,
                "debug snapshot framebuffers have 160x144 pixels");
        check(snapshot.oam().length == 160 && snapshot.hram().length == 127,
                "debug snapshot memory sizes match DMG");
    }

    private static void dumpFiles() throws Exception {
        GameBoyMachine machine = machine();
        machine.runFrame();
        GameBoyDebugger debugger = new GameBoyDebugger(machine);

        Path tempDir = Files.createTempDirectory("jemuxg-gameboy-debug-");
        FileDebugSession session = new FileDebugSession(tempDir, "debug.gb", 42);
        debugger.capture(session);
        Path dir = session.directory();

        check(Files.isRegularFile(dir.resolve("screenshot.png")),
                "screenshot.png is written");
        BufferedImage image = ImageIO.read(dir.resolve("screenshot.png").toFile());
        check(image.getWidth() == 160 && image.getHeight() == 144,
                "screenshot.png is 160x144");
        check(Files.size(dir.resolve("framebuffer.argb")) == 160L * 144L * 4L,
                "framebuffer.argb has 4 bytes per pixel");
        check(Files.size(dir.resolve("framebuffer.idx")) == 160L * 144L,
                "framebuffer.idx has 1 byte per pixel");
        check(Files.size(dir.resolve("wram.bin")) == 8192,
                "wram.bin is 8 KB");
        check(Files.size(dir.resolve("vram.bin")) == 8192,
                "vram.bin is 8 KB");
        check(Files.size(dir.resolve("oam.bin")) == 160,
                "oam.bin is 160 bytes");
        check(Files.size(dir.resolve("hram.bin")) == 127,
                "hram.bin is 127 bytes");
        check(Files.isRegularFile(dir.resolve("cart-ram.bin")),
                "cart-ram.bin is written even for zero-size RAM");

        byte[] argb = Files.readAllBytes(dir.resolve("framebuffer.argb"));
        int firstPixel = ByteBuffer.wrap(argb).order(ByteOrder.LITTLE_ENDIAN).getInt(0);
        check(firstPixel == machine.debugSnapshot().framebufferArgb()[0],
                "framebuffer.argb stores little-endian ARGB");

        String registers = Files.readString(dir.resolve("registers.txt"),
                StandardCharsets.UTF_8);
        check(registers.contains("PC=") && registers.contains("SP=")
                        && registers.contains("IME="),
                "registers.txt contains LR35902 registers");
        check(registers.contains("LCDC=91") && registers.contains("BGP="),
                "registers.txt contains PPU registers");
        check(registers.contains("DIV=") && registers.contains("TIMA="),
                "registers.txt contains timer registers");
        check(registers.contains("APU") && registers.contains("WAVE"),
                "registers.txt contains APU and wave RAM");
        check(registers.contains("bios=none size=0"),
                "registers.txt contains BIOS identity");
        check(registers.contains("cartridge=debug.gb size=32768 title=DEBUG mapper=0"),
                "registers.txt contains cartridge identity");
        check(registers.contains("frame=1 line="),
                "registers.txt contains frame and line");

        String hashes = Files.readString(dir.resolve("hashes.txt"),
                StandardCharsets.UTF_8);
        long hashLines = Arrays.stream(hashes.split("\\R"))
                .filter(line -> !line.isBlank()).count();
        check(hashLines == 7, "hashes.txt has seven SHA-256 lines");
        check(hashes.contains("framebuffer.argb")
                        && hashes.contains("framebuffer.idx")
                        && hashes.contains("wram.bin")
                        && hashes.contains("vram.bin")
                        && hashes.contains("oam.bin")
                        && hashes.contains("hram.bin")
                        && hashes.contains("cart-ram.bin"),
                "hashes.txt names all binary artifacts");

        String meta = Files.readString(dir.resolve("meta.json"),
                StandardCharsets.UTF_8);
        check(meta.contains("\"console\": \"gameboy\""),
                "meta.json has console id");
        check(meta.contains("\"rom\": \"debug.gb\""),
                "meta.json has ROM name");
        check(meta.contains("\"frame\": 42"), "meta.json has frame number");
        check(meta.contains("\"width\": 160") && meta.contains("\"height\": 144"),
                "meta.json has dimensions");
        check(meta.contains("\"bios\": \"none\"") && meta.contains("\"biosSize\": 0"),
                "meta.json has BIOS info");
        check(meta.contains("\"cartridge\": \"debug.gb\"")
                        && meta.contains("\"cartridgeSize\": 32768")
                        && meta.contains("\"cartridgeTitle\": \"DEBUG\""),
                "meta.json has cartridge info");
        check(meta.contains("\"ppuMode\":") && meta.contains("\"ppuStatus\":"),
                "meta.json has PPU state");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError("FAILED: " + message);
        }
        checks++;
        System.out.println("OK: " + message);
    }
}
