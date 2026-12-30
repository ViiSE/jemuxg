package ru.viise.jemuxg.console.colecovision;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.List;
import ru.viise.jemuxg.api.console.Console;
import ru.viise.jemuxg.api.console.ConsoleConfig;
import ru.viise.jemuxg.api.console.ConsoleProvider;
import ru.viise.jemuxg.api.debug.ConsoleDebugger;
import ru.viise.jemuxg.api.hardware.AudioSink;
import ru.viise.jemuxg.api.hardware.VideoFrame;
import ru.viise.jemuxg.api.storage.MediaKind;
import ru.viise.jemuxg.api.storage.StorageSlot;
import ru.viise.jemuxg.app.Main;
import ru.viise.jemuxg.console.colecovision.debug.ColecoVisionDebugSnapshot;
import ru.viise.jemuxg.core.registry.ConsoleRegistry;
import ru.viise.jemuxg.platform.audio.SilentAudioSink;
import ru.viise.jemuxg.storage.media.ByteArrayMedia;

/**
 * Контрактные тесты каркаса ColecoVision: провайдер, консоль, слоты,
 * пустой кадр, выбор консоли фронтендом.
 */
public final class ColecoVisionFrameworkTests {

    private static int checks;

    private ColecoVisionFrameworkTests() {
    }

    public static void main(String[] args) throws Exception {
        constants();
        registryAndConsole();
        emptyFrame();
        cartridgeValidation();
        biosValidation();
        frontendExtensions();
        System.out.println("ColecoVision framework tests OK, checks=" + checks);
    }

    private static void constants() {
        check(ColecoVisionConstants.CPU_CLOCK_HZ == 3_579_545,
                "CPU clock is 3.579545 MHz");
        check(ColecoVisionConstants.SCREEN_LINES == 262
                        && ColecoVisionConstants.CPU_CYCLES_PER_LINE == 228,
                "frame is 262 lines of 228 cycles");
        check(ColecoVisionConstants.CPU_CYCLES_PER_FRAME == 59_736,
                "frame has 59,736 CPU cycles");
        check(ColecoVisionConstants.VISIBLE_WIDTH == 256
                        && ColecoVisionConstants.VISIBLE_HEIGHT == 192,
                "visible area is 256x192");
        check(ColecoVisionConstants.BIOS_SIZE == 8192
                        && ColecoVisionConstants.RAM_SIZE == 1024
                        && ColecoVisionConstants.VDP_VRAM_SIZE == 16_384,
                "BIOS, RAM and VRAM sizes");
        check(ColecoVisionConstants.NMI_VECTOR == 0x0066,
                "VDP interrupt is wired to NMI vector 0x0066");
    }

    private static void registryAndConsole() {
        ConsoleRegistry registry = ConsoleRegistry.load();
        ConsoleProvider provider = registry.require("colecovision");
        check("colecovision".equals(provider.info().id()),
                "provider id is colecovision");
        check("ColecoVision".equals(provider.info().name()),
                "provider name is ColecoVision");
        check(provider.info().supportedMedia().equals(java.util.Set.of(MediaKind.CARTRIDGE)),
                "provider accepts cartridges");

        Console console = provider.create(ConsoleConfig.empty());
        check(console.controllerPorts() == 2,
                "ColecoVision has two controller ports");
        List<StorageSlot> slots = console.slots();
        check(slots.size() == 2
                        && "cartridge".equals(slots.get(0).id())
                        && "bios".equals(slots.get(1).id()),
                "slots are cartridge (0) and bios (1)");
        check(console.machine().videoWidth() == 256
                        && console.machine().videoHeight() == 192,
                "machine video is 256x192");
        check(console.machine().audioSampleRate() == 44_100,
                "machine audio sample rate is 44100");
        ConsoleDebugger debugger = console.debugger().orElse(null);
        check(debugger != null && "colecovision".equals(debugger.consoleId()),
                "ColecoVision debugger is registered");
    }

    private static void emptyFrame() {
        ColecoVisionMachine machine = new ColecoVisionMachine();
        FrameCapture video = new FrameCapture();
        SilentAudioSink audio = new SilentAudioSink();
        machine.connectVideo(video);
        machine.connectAudio(audio);
        machine.reset();
        machine.runFrame();

        check(video.frames.size() == 1,
                "empty machine delivers one frame");
        check(video.frames.get(0).width() == 256
                        && video.frames.get(0).height() == 192,
                "empty frame is 256x192");
        check(allBlack(video.frames.get(0)),
                "empty frame is black");
        check(machine.frameCount() == 1,
                "frame counter increments");
        check(audio.samples() >= ColecoVisionConstants.AUDIO_SAMPLES_PER_FRAME
                        && audio.samples() <= ColecoVisionConstants.AUDIO_SAMPLES_PER_FRAME + 1,
                "empty frame flushes about 735 audio samples");
        ColecoVisionDebugSnapshot snapshot = machine.debugSnapshot();
        check(snapshot.biosName().equals("none") && snapshot.biosSize() == 0
                        && snapshot.cartridgeName().equals("none")
                        && snapshot.cartridgeSize() == 0,
                "empty slots reported in snapshot");
    }

    private static void cartridgeValidation() {
        ColecoVisionMachine machine = new ColecoVisionMachine();
        machine.insert(0, new ByteArrayMedia(
                "cart.col", MediaKind.CARTRIDGE, new byte[ColecoVisionConstants.MIN_ROM_SIZE]));
        check(machine.cartridgeSlot().isPresent(),
                "minimum 8 KB cartridge is accepted");
        check(machine.cartridgeSlot().read(0) == 0,
                "cartridge byte is readable through the slot");
        machine.runFrame();

        machine.insert(0, new ByteArrayMedia(
                "max.col", MediaKind.CARTRIDGE, new byte[ColecoVisionConstants.MAX_ROM_SIZE]));
        check(machine.cartridgeSlot().isPresent(),
                "maximum 32 KB cartridge is accepted");
        check(machine.eject(0).name().equals("max.col"),
                "cartridge can be ejected");
        check(!machine.cartridgeSlot().isPresent(),
                "ejected slot is empty");
        check(machine.bus().read(0x8000) == 0xFF,
                "empty cartridge slot reads 0xFF");

        expectIllegal(() -> machine.insert(0, new ByteArrayMedia(
                "small.col", MediaKind.CARTRIDGE, new byte[0x1000])),
                "cartridge smaller than 8 KB is rejected");
        expectIllegal(() -> machine.insert(0, new ByteArrayMedia(
                "odd.col", MediaKind.CARTRIDGE, new byte[0x2001])),
                "cartridge not aligned to 8 KB is rejected");
        expectIllegal(() -> machine.insert(0, new ByteArrayMedia(
                "large.col", MediaKind.CARTRIDGE, new byte[0x8001])),
                "cartridge larger than 32 KB is rejected");
        expectIllegal(() -> machine.insert(0, new ByteArrayMedia(
                "cart.cd", MediaKind.CD, new byte[0x2000])),
                "non-cartridge media is rejected");
        expectIllegal(() -> machine.insert(7, new ByteArrayMedia(
                "cart.col", MediaKind.CARTRIDGE, new byte[0x2000])),
                "invalid slot index is rejected");
    }

    private static void biosValidation() {
        ColecoVisionMachine machine = new ColecoVisionMachine();
        byte[] bios = new byte[ColecoVisionConstants.BIOS_SIZE];
        for (int i = 0; i < bios.length; i++) {
            bios[i] = (byte) (i & 0xFF);
        }
        machine.insert(1, new ByteArrayMedia("coleco.rom", MediaKind.CARTRIDGE, bios));
        check(machine.biosSlot().isPresent(),
                "8 KB BIOS is accepted into slot 1");
        check(machine.bus().read(0x0000) == 0x00
                        && machine.bus().read(0x0123) == 0x23
                        && machine.bus().read(0x1FFF) == 0xFF,
                "BIOS is mapped at 0x0000-0x1FFF");
        machine.bus().write(0x0000, 0x77);
        check(machine.bus().read(0x0000) == 0x00,
                "writes to BIOS are ignored");
        check(machine.eject(1).name().equals("coleco.rom"),
                "BIOS can be ejected");
        check(machine.bus().read(0x0000) == 0xFF,
                "empty BIOS slot reads 0xFF for the CPU");

        expectIllegal(() -> machine.insert(1, new ByteArrayMedia(
                "short.rom", MediaKind.CARTRIDGE, new byte[0x1000])),
                "BIOS smaller than 8 KB is rejected");
        expectIllegal(() -> machine.insert(1, new ByteArrayMedia(
                "large.rom", MediaKind.CARTRIDGE, new byte[0x2001])),
                "BIOS larger than 8 KB is rejected");
        expectIllegal(() -> machine.insert(1, new ByteArrayMedia(
                "bios.cd", MediaKind.CD, new byte[0x2000])),
                "non-cartridge BIOS media is rejected");
    }

    private static void frontendExtensions() throws Exception {
        check("colecovision".equals(detectConsole("game.col")),
                ".col is detected as ColecoVision");
        check("colecovision".equals(detectConsole("GAME.COL")),
                ".col detection is case-insensitive");
        check("sg1000".equals(detectConsole("game.sg")),
                ".sg detection is unchanged");
        check("nes".equals(detectConsole("game.nes")),
                ".nes detection is unchanged");
        check("atari2600".equals(detectConsole("game.a26")),
                ".a26 detection is unchanged");

        boolean rejected = false;
        try {
            detectConsole("game.bin");
        } catch (InvocationTargetException e) {
            rejected = e.getCause() instanceof IllegalArgumentException;
        }
        check(rejected, ".bin still needs --console");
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

    private static boolean allBlack(VideoFrame frame) {
        for (int pixel : frame.pixels()) {
            if (pixel != 0xFF000000) {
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

    private static final class FrameCapture implements ru.viise.jemuxg.api.hardware.VideoSink {

        private final List<VideoFrame> frames = new java.util.ArrayList<>();

        @Override
        public void frameReady(VideoFrame frame) {
            frames.add(frame);
        }
    }
}
