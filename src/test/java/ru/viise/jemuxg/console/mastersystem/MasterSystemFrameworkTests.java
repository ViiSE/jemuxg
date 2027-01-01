package ru.viise.jemuxg.console.mastersystem;

import java.awt.Dimension;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import ru.viise.jemuxg.api.console.Console;
import ru.viise.jemuxg.api.console.ConsoleConfig;
import ru.viise.jemuxg.api.console.ConsoleProvider;
import ru.viise.jemuxg.api.debug.ConsoleDebugger;
import ru.viise.jemuxg.api.hardware.VideoFrame;
import ru.viise.jemuxg.api.hardware.VideoSink;
import ru.viise.jemuxg.api.storage.MediaKind;
import ru.viise.jemuxg.api.storage.StorageSlot;
import ru.viise.jemuxg.app.Main;
import ru.viise.jemuxg.core.registry.ConsoleRegistry;
import ru.viise.jemuxg.platform.audio.SilentAudioSink;
import ru.viise.jemuxg.platform.video.SwingVideoSink;
import ru.viise.jemuxg.storage.media.ByteArrayMedia;

/**
 * Контрактные тесты каркаса Sega Master System.
 */
public final class MasterSystemFrameworkTests {

    private static int checks;

    private MasterSystemFrameworkTests() {
    }

    public static void main(String[] args) throws Exception {
        constants();
        registryAndConsole();
        emptyFrame();
        slotValidation();
        frontend();
        System.out.println("Master System framework tests OK, checks=" + checks);
    }

    private static void constants() {
        check(MasterSystemConstants.CPU_CLOCK_HZ == 3_579_545,
                "SMS CPU clock is 3.579545 MHz");
        check(MasterSystemConstants.SCREEN_LINES == 262
                        && MasterSystemConstants.CPU_CYCLES_PER_LINE == 228
                        && MasterSystemConstants.CPU_CYCLES_PER_FRAME == 59_736,
                "SMS frame is 262 lines of 228 CPU cycles");
        check(MasterSystemConstants.VISIBLE_WIDTH == 256
                        && MasterSystemConstants.VISIBLE_HEIGHT == 192,
                "SMS visible area is 256x192");
        check(MasterSystemConstants.VRAM_SIZE == 16_384
                        && MasterSystemConstants.CRAM_SIZE == 32
                        && MasterSystemConstants.RAM_SIZE == 8192
                        && MasterSystemConstants.BIOS_SIZE == 8192,
                "SMS memory sizes");
    }

    private static void registryAndConsole() {
        ConsoleProvider provider = ConsoleRegistry.load().require("mastersystem");
        check("mastersystem".equals(provider.info().id()),
                "provider id is mastersystem");
        check("Sega Master System".equals(provider.info().name()),
                "provider name is Sega Master System");
        check(provider.info().supportedMedia().equals(Set.of(MediaKind.CARTRIDGE)),
                "provider accepts cartridges");
        Console console = provider.create(ConsoleConfig.empty());
        check(console.controllerPorts() == 2, "SMS has two controller ports");
        List<StorageSlot> slots = console.slots();
        check(slots.size() == 2 && "cartridge".equals(slots.get(0).id())
                        && "bios".equals(slots.get(1).id()),
                "slots are cartridge (0) and bios (1)");
        check(console.machine().videoWidth() == 256
                        && console.machine().videoHeight() == 192,
                "machine video is 256x192");
        check(console.machine().audioSampleRate() == 44_100,
                "machine audio sample rate is 44100");
        ConsoleDebugger debugger = console.debugger().orElse(null);
        check(debugger != null && "mastersystem".equals(debugger.consoleId()),
                "Master System debugger is registered");
    }

    private static void emptyFrame() {
        MasterSystemMachine machine = MasterSystemTestSupport.machine(
                MasterSystemTestSupport.loopRom());
        FrameCapture video = new FrameCapture();
        SilentAudioSink audio = new SilentAudioSink();
        machine.connectVideo(video);
        machine.connectAudio(audio);
        machine.reset();
        machine.runFrame();
        check(video.frames.size() == 1, "empty SMS machine delivers one frame");
        check(video.frames.get(0).width() == 256 && video.frames.get(0).height() == 192,
                "empty SMS frame is 256x192");
        boolean black = true;
        for (int pixel : video.frames.get(0).pixels()) {
            if (pixel != 0xFF000000) {
                black = false;
                break;
            }
        }
        check(black, "empty SMS frame is black");
        check(machine.frameCount() == 1, "SMS frame counter increments");
        check(audio.samples() >= 730 && audio.samples() <= 740,
                "SMS frame emits about 735 audio samples");

        MasterSystemMachine cropped = MasterSystemTestSupport.machine(
                MasterSystemTestSupport.loopRom());
        cropped.vdp().setRegister(0, 0x24); // Mode 4 + left column blank
        FrameCapture croppedVideo = new FrameCapture();
        cropped.connectVideo(croppedVideo);
        cropped.connectAudio(new SilentAudioSink());
        cropped.runFrame();
        check(croppedVideo.frames.size() == 1
                        && croppedVideo.frames.get(0).width() == 248
                        && croppedVideo.frames.get(0).height() == 192,
                "left blank column is cropped from the visible frame");
    }

    private static void slotValidation() {
        MasterSystemMachine machine = new MasterSystemMachine();
        machine.insert(0, MasterSystemTestSupport.cart("a.sms",
                MasterSystemTestSupport.romWithProgram(8192, new byte[]{(byte) 0x18, (byte) 0xFE})));
        check(machine.cartridgeSlot().isPresent(), "8 KB cartridge is accepted");
        check(machine.eject(0).name().equals("a.sms"), "cartridge can be ejected");
        check(machine.bus().read(0) == 0xFF, "empty cartridge reads 0xFF");
        expectIllegal(() -> machine.insert(0, new ByteArrayMedia(
                "small.sms", MediaKind.CARTRIDGE, new byte[4096])),
                "ROM smaller than 8 KB is rejected");
        expectIllegal(() -> machine.insert(0, new ByteArrayMedia(
                "odd.sms", MediaKind.CARTRIDGE, new byte[8193])),
                "ROM not aligned to 8 KB is rejected");
        expectIllegal(() -> machine.insert(0, new ByteArrayMedia(
                "cd.sms", MediaKind.CD, new byte[8192])),
                "non-cartridge media is rejected");
        expectIllegal(() -> machine.insert(9, MasterSystemTestSupport.cart("a.sms",
                new byte[8192])), "invalid slot index is rejected");
        // 512-байтный copier-заголовок допускается.
        machine.insert(0, new ByteArrayMedia("header.sms", MediaKind.CARTRIDGE,
                new byte[262144 + 512]));
        check(machine.cartridgeSlot().isPresent(),
                "ROM with 512-byte header is accepted");

        byte[] bios = new byte[8192];
        bios[0] = 0x42;
        machine.insert(1, new ByteArrayMedia("bios.sms", MediaKind.CARTRIDGE, bios));
        check(machine.biosSlot().isPresent()
                        && machine.bus().read(0) == 0x42,
                "8 KB BIOS is accepted and overlaid at 0x0000");
        expectIllegal(() -> machine.insert(1, new ByteArrayMedia(
                "short.bin", MediaKind.CARTRIDGE, new byte[4096])),
                "BIOS smaller than 8 KB is rejected");
        expectIllegal(() -> machine.insert(1, new ByteArrayMedia(
                "bios.cd", MediaKind.CD, bios)),
                "non-cartridge BIOS media is rejected");
    }

    private static void frontend() throws Exception {
        check("mastersystem".equals(detectConsole("game.sms")),
                ".sms is detected as mastersystem");
        check("mastersystem".equals(detectConsole("GAME.SMS")),
                ".sms detection is case-insensitive");
        check("gameboycolor".equals(detectConsole("game.gbc")),
                ".gbc detection is unchanged");
        boolean rejected = false;
        try {
            detectConsole("game.bin");
        } catch (java.lang.reflect.InvocationTargetException e) {
            rejected = e.getCause() instanceof IllegalArgumentException;
        }
        check(rejected, ".bin still needs --console");
        SwingVideoSink sink = new SwingVideoSink(256, 192);
        Dimension size = sink.getPreferredSize();
        check(size.width == 768 && size.height == 576,
                "frontend window scales 256x192 by 3x");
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
