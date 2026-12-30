package ru.viise.jemuxg.console.gameboycolor;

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
import ru.viise.jemuxg.console.gameboy.GameBoyTestSupport;
import ru.viise.jemuxg.console.gameboy.cartridge.GameBoyCartridge;
import ru.viise.jemuxg.console.gameboycolor.debug.GameBoyColorDebugSnapshot;
import ru.viise.jemuxg.core.registry.ConsoleRegistry;
import ru.viise.jemuxg.platform.audio.SilentAudioSink;
import ru.viise.jemuxg.platform.video.SwingVideoSink;
import ru.viise.jemuxg.storage.media.ByteArrayMedia;

/**
 * Контрактные тесты каркаса Game Boy Color: провайдер, слоты, HLE,
 * boot ROM, CLI и пустой кадр.
 */
public final class GameBoyColorFrameworkTests {

    private static int checks;

    private GameBoyColorFrameworkTests() {
    }

    public static void main(String[] args) throws Exception {
        registryAndConsole();
        postBootState();
        emptyFrame();
        bootRomValidation();
        mbc3BankZeroRegression();
        frontendExtensions();
        System.out.println("Game Boy Color framework tests OK, checks=" + checks);
    }

    private static void registryAndConsole() {
        ConsoleRegistry registry = ConsoleRegistry.load();
        ConsoleProvider provider = registry.require("gameboycolor");
        check("gameboycolor".equals(provider.info().id()),
                "provider id is gameboycolor");
        check("Nintendo Game Boy Color".equals(provider.info().name()),
                "provider name is Nintendo Game Boy Color");
        check(provider.info().supportedMedia().equals(Set.of(MediaKind.CARTRIDGE)),
                "provider accepts cartridges");
        Console console = provider.create(ConsoleConfig.empty());
        check(console.controllerPorts() == 1, "Game Boy Color has one controller port");
        List<StorageSlot> slots = console.slots();
        check(slots.size() == 2 && "cartridge".equals(slots.get(0).id())
                        && "bios".equals(slots.get(1).id()),
                "slots are cartridge (0) and bios (1)");
        check(console.machine().videoWidth() == 160
                        && console.machine().videoHeight() == 144,
                "machine video is 160x144");
        check(console.machine().audioSampleRate() == 44_100,
                "machine audio sample rate is 44100");
        ConsoleDebugger debugger = console.debugger().orElse(null);
        check(debugger != null && "gameboycolor".equals(debugger.consoleId()),
                "Game Boy Color debugger is registered");
    }

    private static void postBootState() {
        GameBoyColorMachine machine = GameBoyColorTestSupport.machine(
                GameBoyColorTestSupport.cart(new byte[0x8000]));
        GameBoyColorDebugSnapshot s = machine.debugSnapshot();
        check(s.registers().af() == 0x1180 && s.registers().bc() == 0x0000
                        && s.registers().de() == 0xFF56 && s.registers().hl() == 0x000D
                        && s.registers().sp() == 0xFFFE && s.registers().pc() == 0x0100,
                "HLE CGB post-boot CPU registers match documented values");
        check(s.ppuLcdc() == 0x91 && s.timerDiv() == 0xAB
                        && s.interruptFlag() == 0xE1,
                "HLE CGB post-boot PPU/timer/IF state");
        check(!machine.bus().bootRomActive() && !machine.bus().doubleSpeed(),
                "HLE starts without boot overlay and in normal speed");
    }

    private static void emptyFrame() {
        GameBoyColorMachine machine = GameBoyColorTestSupport.machine(
                GameBoyColorTestSupport.romWithProgram(0x8000, 0x00, 0, "LOOP",
                        new byte[]{(byte) 0x18, (byte) 0xFE}));
        FrameCapture video = new FrameCapture();
        SilentAudioSink audio = new SilentAudioSink();
        machine.connectVideo(video);
        machine.connectAudio(audio);
        machine.reset();
        machine.runFrame();
        check(video.frames.size() == 1, "empty CGB machine delivers one frame");
        check(video.frames.get(0).width() == 160 && video.frames.get(0).height() == 144,
                "empty CGB frame is 160x144");
        check(allPixels(video.frames.get(0), 0xFFFFFFFF),
                "empty CGB frame uses default white palette");
        check(machine.frameCount() == 1, "CGB frame counter increments");
        check(audio.samples() > 0 && audio.samples() <= 740,
                "empty CGB frame emits audio samples");
        GameBoyColorDebugSnapshot s = machine.debugSnapshot();
        check(s.wram().length == 32 * 1024 && s.vram().length == 8192
                        && s.vramBank1().length == 8192
                        && s.bgPalette().length == 64 && s.objPalette().length == 64,
                "CGB snapshot exposes 32 KB WRAM, two VRAM banks and palettes");
    }

    private static void bootRomValidation() {
        byte[] cart = GameBoyColorTestSupport.cart(new byte[0x8000]);
        GameBoyColorMachine machine = GameBoyColorTestSupport.machine(cart);
        // Синтетический CGB boot ROM: NOP по адресу 0, код на 0x200 и данные.
        byte[] bios = new byte[2304];
        bios[0x10] = 0x42;
        bios[0x200] = (byte) 0x99;
        bios[0x8FF] = 0x77;
        machine.insert(1, new ByteArrayMedia("cgb_boot.bin", MediaKind.CARTRIDGE, bios));
        check(machine.biosSlot().isPresent() && machine.bus().bootRomActive(),
                "2304-byte CGB boot ROM is accepted and active");
        check(machine.bus().read(0x0010) == 0x42,
                "CGB boot ROM is mapped at 0x0000-0x00FF");
        check(machine.bus().read(0x0200) == 0x99
                        && machine.bus().read(0x08FF) == 0x77,
                "CGB boot ROM is mapped at 0x0200-0x08FF");
        byte[] header = GameBoyColorTestSupport.cart(new byte[0x8000]);
        header[0x104] = (byte) 0xCE;
        machine.eject(0);
        machine.insert(0, new ByteArrayMedia("header.gb", MediaKind.CARTRIDGE, header));
        // После insert машина сброшена; заново вставляем bios.
        machine.insert(1, new ByteArrayMedia("cgb_boot.bin", MediaKind.CARTRIDGE, bios));
        check(machine.bus().read(0x0104) == 0xCE,
                "cartridge header 0x0100-0x01FF stays visible under boot ROM");
        machine.bus().write(0xFF50, 1);
        check(!machine.bus().bootRomActive() && machine.bus().read(0x0200) == 0x00,
                "writing FF50 disables CGB boot ROM overlay");

        expectIllegal(() -> machine.insert(1, new ByteArrayMedia(
                "dmg_boot.bin", MediaKind.CARTRIDGE, new byte[256])),
                "DMG 256-byte boot ROM is rejected by CGB slot");
        expectIllegal(() -> machine.insert(1, new ByteArrayMedia(
                "gba_bios.bin", MediaKind.CARTRIDGE, new byte[16_384])),
                "GBA BIOS is rejected by CGB slot");
        expectIllegal(() -> machine.insert(1, new ByteArrayMedia(
                "bios.cd", MediaKind.CD, bios)),
                "non-cartridge boot ROM media is rejected");
    }

    private static void frontendExtensions() throws Exception {
        check("gameboycolor".equals(detectConsole("game.gbc")),
                ".gbc is detected as gameboycolor");
        check("gameboycolor".equals(detectConsole("GAME.GBC")),
                ".gbc detection is case-insensitive");
        check("gameboy".equals(detectConsole("game.gb")),
                ".gb remains gameboy (DMG)");
        check("colecovision".equals(detectConsole("game.col")),
                ".col detection is unchanged");
        SwingVideoSink sink = new SwingVideoSink(160, 144);
        Dimension size = sink.getPreferredSize();
        check(size.width == 480 && size.height == 432,
                "frontend window scales 160x144 by 3x");
    }

    private static void mbc3BankZeroRegression() {
        byte[] rom = GameBoyColorTestSupport.bankedRom(4, 0x10, 3, "MBC3");
        GameBoyCartridge cartridge = new GameBoyCartridge(
                new ByteArrayMedia("mbc3.gb", MediaKind.CARTRIDGE, rom));
        check(cartridge.read(0x0100) == 0
                        && cartridge.read(0x0000) == 0
                        && cartridge.read(0x3FFF) == 0,
                "MBC3 keeps bank 0 mapped at 0x0000-0x3FFF");
        check(cartridge.read(0x7FFF) == 1,
                "MBC3 maps switchable bank at 0x4000-0x7FFF");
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

    private static boolean allPixels(VideoFrame frame, int color) {
        for (int pixel : frame.pixels()) {
            if (pixel != color) {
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
