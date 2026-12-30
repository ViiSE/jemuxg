package ru.viise.jemuxg.console.gameboy;

import java.awt.Dimension;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import ru.viise.jemuxg.api.console.Console;
import ru.viise.jemuxg.api.console.ConsoleConfig;
import ru.viise.jemuxg.api.console.ConsoleProvider;
import ru.viise.jemuxg.api.debug.ConsoleDebugger;
import ru.viise.jemuxg.api.hardware.AudioSink;
import ru.viise.jemuxg.api.hardware.VideoFrame;
import ru.viise.jemuxg.api.hardware.VideoSink;
import ru.viise.jemuxg.api.storage.MediaKind;
import ru.viise.jemuxg.api.storage.StorageSlot;
import ru.viise.jemuxg.app.Main;
import ru.viise.jemuxg.console.gameboy.debug.GameBoyDebugSnapshot;
import ru.viise.jemuxg.core.registry.ConsoleRegistry;
import ru.viise.jemuxg.platform.audio.SilentAudioSink;
import ru.viise.jemuxg.platform.video.SwingVideoSink;
import ru.viise.jemuxg.storage.media.ByteArrayMedia;

/**
 * Контрактные тесты каркаса Game Boy (DMG): провайдер, консоль, слоты,
 * пустой кадр, HLE-состояние, валидация картриджа и загрузочного ROM.
 */
public final class GameBoyFrameworkTests {

    private static int checks;

    private GameBoyFrameworkTests() {
    }

    public static void main(String[] args) throws Exception {
        constants();
        registryAndConsole();
        postBootState();
        emptyFrame();
        cartridgeValidation();
        biosValidation();
        frontendExtensions();
        frontendWindow();
        System.out.println("Game Boy framework tests OK, checks=" + checks);
    }

    private static void constants() {
        check(GameBoyConstants.CPU_CLOCK_HZ == 4_194_304,
                "CPU clock is 4.194304 MHz");
        check(GameBoyConstants.LINES == 154 && GameBoyConstants.DOTS_PER_LINE == 456
                        && GameBoyConstants.FRAME_CYCLES == 70_224,
                "frame is 154 lines of 456 dots = 70,224 cycles");
        check(GameBoyConstants.VISIBLE_WIDTH == 160
                        && GameBoyConstants.VISIBLE_HEIGHT == 144,
                "visible area is 160x144");
        check(GameBoyConstants.VRAM_SIZE == 8192 && GameBoyConstants.WRAM_SIZE == 8192
                        && GameBoyConstants.OAM_SIZE == 160 && GameBoyConstants.HRAM_SIZE == 127,
                "memory block sizes");
        check(GameBoyConstants.BOOT_ROM_SIZE == 256
                        && GameBoyConstants.MIN_ROM_SIZE == 0x8000
                        && GameBoyConstants.ROM_BANK_SIZE == 0x4000,
                "boot ROM and cartridge sizes");
        check(GameBoyConstants.INTERRUPT_VBLANK == 0x40
                        && GameBoyConstants.INTERRUPT_STAT == 0x48
                        && GameBoyConstants.INTERRUPT_TIMER == 0x50
                        && GameBoyConstants.INTERRUPT_SERIAL == 0x58
                        && GameBoyConstants.INTERRUPT_JOYPAD == 0x60,
                "interrupt vectors");
    }

    private static void registryAndConsole() {
        ConsoleRegistry registry = ConsoleRegistry.load();
        ConsoleProvider provider = registry.require("gameboy");
        check("gameboy".equals(provider.info().id()), "provider id is gameboy");
        check("Nintendo Game Boy (DMG)".equals(provider.info().name()),
                "provider name is Nintendo Game Boy (DMG)");
        check(provider.info().supportedMedia().equals(Set.of(MediaKind.CARTRIDGE)),
                "provider accepts cartridges");

        Console console = provider.create(ConsoleConfig.empty());
        check(console.controllerPorts() == 1, "Game Boy has one controller port");
        List<StorageSlot> slots = console.slots();
        check(slots.size() == 2
                        && "cartridge".equals(slots.get(0).id())
                        && "bios".equals(slots.get(1).id()),
                "slots are cartridge (0) and bios (1)");
        check(console.machine().videoWidth() == 160
                        && console.machine().videoHeight() == 144,
                "machine video is 160x144");
        check(console.machine().audioSampleRate() == 44_100,
                "machine audio sample rate is 44100");
        ConsoleDebugger debugger = console.debugger().orElse(null);
        check(debugger != null && "gameboy".equals(debugger.consoleId()),
                "Game Boy debugger is registered");
    }

    private static void postBootState() {
        GameBoyMachine machine = GameBoyTestSupport.machine(
                GameBoyTestSupport.romWithProgram(0x8000, 0x00, 0, "POSTBOOT",
                        new byte[]{(byte) 0x18, (byte) 0xFE}));
        GameBoyDebugSnapshot snapshot = machine.debugSnapshot();
        check(snapshot.registers().af() == 0x01B0
                        && snapshot.registers().bc() == 0x0013
                        && snapshot.registers().de() == 0x00D8
                        && snapshot.registers().hl() == 0x014D
                        && snapshot.registers().sp() == 0xFFFE
                        && snapshot.registers().pc() == 0x0100,
                "HLE post-boot CPU registers match DMG boot state");
        check(snapshot.ppuLcdc() == 0x91 && snapshot.ppuBgp() == 0xFC
                        && snapshot.ppuObp0() == 0xFF && snapshot.ppuObp1() == 0xFF,
                "HLE post-boot PPU registers match DMG boot state");
        check(snapshot.timerDiv() == 0xAB,
                "HLE post-boot DIV is 0xAB");
        check(snapshot.interruptFlag() == 0xE1,
                "HLE post-boot IF is 0xE1");
        check(!machine.bus().bootRomActive(),
                "HLE boot does not overlay boot ROM on cartridge");
    }

    private static void emptyFrame() {
        GameBoyMachine machine = new GameBoyMachine();
        FrameCapture video = new FrameCapture();
        SilentAudioSink audio = new SilentAudioSink();
        machine.connectVideo(video);
        machine.connectAudio(audio);
        machine.reset();
        machine.runFrame();

        check(video.frames.size() == 1, "empty machine delivers one frame");
        check(video.frames.get(0).width() == 160 && video.frames.get(0).height() == 144,
                "empty frame is 160x144");
        check(allLightest(video.frames.get(0)),
                "empty frame uses lightest DMG shade");
        check(machine.frameCount() == 1, "frame counter increments");
        check(audio.samples() > 0 && audio.samples() <= 740,
                "empty frame flushes audio samples (up to one frame worth)");
        GameBoyDebugSnapshot snapshot = machine.debugSnapshot();
        check(snapshot.biosName().equals("none") && snapshot.biosSize() == 0
                        && snapshot.cartridgeName().equals("none")
                        && snapshot.cartridgeSize() == 0,
                "empty slots reported in snapshot");
    }

    private static void cartridgeValidation() {
        GameBoyMachine machine = new GameBoyMachine();
        byte[] rom = GameBoyTestSupport.bankedRom(2, 0x00, 0, "CART");
        rom[0x150] = 0x5A;
        machine.insert(0, GameBoyTestSupport.cart("cart.gb", rom));
        check(machine.cartridgeSlot().isPresent(),
                "32 KB cartridge is accepted into slot 0");
        check(machine.bus().read(0x0150) == 0x5A,
                "cartridge bytes are readable through the bus");
        check(machine.cartridgeSlot().cartridge().romBankCount() == 2,
                "32 KB cartridge has two ROM banks");
        check("CART".equals(machine.cartridgeSlot().cartridge().title()),
                "cartridge title is parsed from header");
        check(machine.eject(0).name().equals("cart.gb"),
                "cartridge can be ejected");
        check(!machine.cartridgeSlot().isPresent(), "ejected slot is empty");
        check(machine.bus().read(0x0150) == 0xFF,
                "empty cartridge slot reads 0xFF");

        expectIllegal(() -> machine.insert(0, new ByteArrayMedia(
                "small.gb", MediaKind.CARTRIDGE, new byte[0x7FFF])),
                "cartridge smaller than 32 KB is rejected");
        expectIllegal(() -> machine.insert(0, new ByteArrayMedia(
                "odd.gb", MediaKind.CARTRIDGE, new byte[0x8001])),
                "cartridge not aligned to 16 KB is rejected");
        byte[] badType = new byte[0x8000];
        GameBoyTestSupport.writeHeader(badType, 0x99, 0, "BAD");
        expectIllegal(() -> machine.insert(0, GameBoyTestSupport.cart("bad.gb", badType)),
                "unsupported mapper type is rejected");
        expectIllegal(() -> machine.insert(0, new ByteArrayMedia(
                "cart.cd", MediaKind.CD, new byte[0x8000])),
                "non-cartridge media is rejected");
        expectIllegal(() -> machine.insert(7, GameBoyTestSupport.cart("cart.gb", rom)),
                "invalid slot index is rejected");
    }

    private static void biosValidation() {
        byte[] bios = new byte[256];
        for (int i = 0; i < bios.length; i++) {
            bios[i] = (byte) (i ^ 0x5A);
        }
        byte[] cart = GameBoyTestSupport.romWithProgram(0x8000, 0x00, 0, "BOOT",
                new byte[]{0x3E, 0x42, (byte) 0x18, (byte) 0xFE});
        GameBoyMachine machine = new GameBoyMachine();
        machine.insert(0, GameBoyTestSupport.cart("boot.gb", cart));
        machine.insert(1, new ByteArrayMedia("dmg_boot.bin", MediaKind.CARTRIDGE, bios));
        check(machine.biosSlot().isPresent(),
                "256-byte boot ROM is accepted into slot 1");
        check(machine.bus().bootRomActive(),
                "boot ROM is active right after reset");
        check(machine.bus().read(0x0000) == (bios[0] & 0xFF)
                        && machine.bus().read(0x00FF) == (bios[0xFF] & 0xFF),
                "boot ROM is mapped at 0x0000-0x00FF");
        check(machine.bus().read(0x0100) == 0x3E,
                "cartridge is mapped at 0x0100 even with boot ROM");
        machine.bus().write(0x0000, 0x77);
        check(machine.bus().read(0x0000) == (bios[0] & 0xFF),
                "writes to the boot ROM area go to the cartridge, not the boot ROM");
        machine.bus().write(0xFF50, 1);
        check(!machine.bus().bootRomActive()
                        && machine.bus().read(0x0000) == 0x00,
                "writing FF50 disables the boot ROM overlay");
        check(machine.eject(1).name().equals("dmg_boot.bin"),
                "boot ROM can be ejected");
        check(machine.bus().read(0x0000) == 0x00,
                "empty boot ROM slot falls back to the cartridge");

        expectIllegal(() -> machine.insert(1, new ByteArrayMedia(
                "gba_bios.bin", MediaKind.CARTRIDGE, new byte[16_384])),
                "16 KB GBA BIOS is rejected with a clear explanation");
        boolean explained = false;
        try {
            machine.insert(1, new ByteArrayMedia(
                    "gba_bios.bin", MediaKind.CARTRIDGE, new byte[16_384]));
        } catch (IllegalArgumentException error) {
            explained = error.getMessage().contains("256")
                    && error.getMessage().contains("gba_bios.bin");
        }
        check(explained, "GBA BIOS rejection mentions 256 bytes and gba_bios.bin");
        expectIllegal(() -> machine.insert(1, new ByteArrayMedia(
                "short.bin", MediaKind.CARTRIDGE, new byte[128])),
                "boot ROM shorter than 256 bytes is rejected");
        expectIllegal(() -> machine.insert(1, new ByteArrayMedia(
                "boot.cd", MediaKind.CD, bios)),
                "non-cartridge boot ROM media is rejected");
    }

    private static void frontendExtensions() throws Exception {
        check("gameboy".equals(detectConsole("game.gb")),
                ".gb is detected as gameboy");
        check("gameboy".equals(detectConsole("GAME.GB")),
                ".gb detection is case-insensitive");
        check("colecovision".equals(detectConsole("game.col")),
                ".col detection is unchanged");
        check("sg1000".equals(detectConsole("game.sg")),
                ".sg detection is unchanged");
        check("nes".equals(detectConsole("game.nes")),
                ".nes detection is unchanged");
        check("atari2600".equals(detectConsole("game.a26")),
                ".a26 detection is unchanged");

        boolean rejected = false;
        try {
            detectConsole("game.gbc");
        } catch (InvocationTargetException e) {
            rejected = e.getCause() instanceof IllegalArgumentException
                    && e.getCause().getMessage().contains(".gbc");
        }
        check(rejected, ".gbc is explicitly reported as unsupported");
    }

    private static void frontendWindow() {
        SwingVideoSink sink = new SwingVideoSink(160, 144);
        Dimension size = sink.getPreferredSize();
        check(size.width == 480 && size.height == 432,
                "frontend window scales 160x144 by 3x");
    }

    private static String detectConsole(String fileName) throws Exception {
        Method method = Main.class.getDeclaredMethod("consoleFor", Path.class);
        method.setAccessible(true);
        return (String) method.invoke(null, Path.of(fileName));
    }

    private static void expectIllegal(Runnable action, String message) {
        boolean thrown = false;
        try {
            action.run();
        } catch (IllegalArgumentException expected) {
            thrown = true;
        }
        check(thrown, message);
    }

    private static boolean allLightest(VideoFrame frame) {
        for (int pixel : frame.pixels()) {
            if (pixel != 0xFFE0F8D0) {
                return false;
            }
        }
        return true;
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError("FAILED: " + message);
        }
        checks++;
        System.out.println("OK: " + message);
    }

    private static final class FrameCapture implements VideoSink {

        private final List<VideoFrame> frames = new ArrayList<>();

        @Override
        public void frameReady(VideoFrame frame) {
            frames.add(frame);
        }
    }
}
