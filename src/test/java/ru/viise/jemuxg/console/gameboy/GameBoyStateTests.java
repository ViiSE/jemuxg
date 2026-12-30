package ru.viise.jemuxg.console.gameboy;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import ru.viise.jemuxg.api.hardware.AudioSink;
import ru.viise.jemuxg.api.hardware.VideoFrame;
import ru.viise.jemuxg.api.hardware.VideoSink;
import ru.viise.jemuxg.api.storage.MediaKind;
import ru.viise.jemuxg.console.gameboy.debug.GameBoyDebugSnapshot;
import ru.viise.jemuxg.core.state.BinaryStateReader;
import ru.viise.jemuxg.core.state.BinaryStateWriter;
import ru.viise.jemuxg.storage.media.ByteArrayMedia;

/**
 * Тесты save/restore Game Boy: середина кадра, картриджная RAM с MBC1,
 * RTC MBC3, BIOS и проверка идентичности слотов.
 */
public final class GameBoyStateTests {

    private static int checks;

    private GameBoyStateTests() {
    }

    public static void main(String[] args) {
        midFrameRoundTrip();
        cartridgeRamRoundTrip();
        slotValidation();
        System.out.println("Game Boy state tests OK, checks=" + checks);
    }

    private static void midFrameRoundTrip() {
        byte[] program = {
                0x3E, 0x00,
                (byte) 0xE0, 0x40,             // LCDC = 0 (LCD off)
                0x3E, 0x5A,
                (byte) 0xEA, 0x00, (byte) 0xC0, // WRAM[0] = 0x5A
                0x3E, (byte) 0xA5,
                (byte) 0xEA, 0x00, (byte) 0x80, // VRAM[0] = 0xA5
                0x3E, (byte) 0x91,
                (byte) 0xE0, 0x40,             // LCDC = 0x91
                (byte) 0x18, (byte) 0xFE
        };
        byte[] rom = GameBoyTestSupport.romWithProgram(
                0x8000, 0x01, 0x02, "STATE", program);
        GameBoyMachine machine = GameBoyTestSupport.machine(rom);
        FrameCapture video = new FrameCapture();
        CaptureAudio audio = new CaptureAudio();
        machine.connectVideo(video);
        machine.connectAudio(audio);
        // Картриджная RAM MBC1: включаем и пишем байт.
        machine.cartridgeSlot().write(0x0000, 0x0A);
        machine.cartridgeSlot().write(0xA000, 0x77);

        machine.runCycles(5_000);
        GameBoyDebugSnapshot before = machine.debugSnapshot();
        int savedFrameCycle = machine.frameCycle();
        check(before.frame() == 0 && savedFrameCycle >= 5_000
                        && savedFrameCycle < 5_100,
                "mid-frame snapshot reports active frame cycle");
        check((before.wram()[0] & 0xFF) == 0x5A,
                "program wrote work RAM before save");
        check((before.vram()[0] & 0xFF) == 0xA5,
                "program wrote VRAM before save");
        check((before.cartRam()[0] & 0xFF) == 0x77,
                "cartridge RAM written before save");
        check((before.ppuLcdc() & 0x80) != 0, "LCD is enabled before save");

        BinaryStateWriter writer = new BinaryStateWriter();
        machine.save(writer);
        byte[] state = writer.toByteArray();

        machine.runFrame();
        check(video.frames.size() == 1, "partial frame completes once");
        int[] expectedFrame = video.frames.get(0).clone();
        short[] expectedAudio = audio.lastChunk.clone();
        check(expectedFrame.length == 160 * 144,
                "completed frame has 160x144 pixels");

        machine.restore(new BinaryStateReader(state));
        GameBoyDebugSnapshot after = machine.debugSnapshot();
        check(machine.frameCycle() == savedFrameCycle,
                "machine frame cycle restored");
        check(after.frame() == before.frame(), "frame counter restored");
        check(after.registers().equals(before.registers()),
                "LR35902 registers restored");
        check(Arrays.equals(after.wram(), before.wram()), "8 KB WRAM restored");
        check(Arrays.equals(after.hram(), before.hram()), "127-byte HRAM restored");
        check(Arrays.equals(after.vram(), before.vram()), "8 KB VRAM restored");
        check(Arrays.equals(after.oam(), before.oam()), "160-byte OAM restored");
        check(Arrays.equals(after.cartRam(), before.cartRam()),
                "cartridge RAM restored");
        check(after.ppuLcdc() == before.ppuLcdc()
                        && after.ppuBgp() == before.ppuBgp()
                        && after.ppuStat() == before.ppuStat()
                        && after.ppuMode() == before.ppuMode()
                        && after.ppuLine() == before.ppuLine()
                        && after.ppuDot() == before.ppuDot()
                        && after.ppuFrame() == before.ppuFrame(),
                "PPU registers and timing restored");
        check(after.timerDiv() == before.timerDiv()
                        && after.timerTima() == before.timerTima()
                        && after.timerTma() == before.timerTma()
                        && after.timerTac() == before.timerTac(),
                "timer registers restored");
        check(Arrays.equals(after.apuRegisters(), before.apuRegisters())
                        && Arrays.equals(after.waveRam(), before.waveRam()),
                "APU registers and wave RAM restored");
        check(after.interruptFlag() == before.interruptFlag()
                        && after.interruptEnable() == before.interruptEnable(),
                "IF and IE restored");
        check(Arrays.equals(after.framebufferIndices(), before.framebufferIndices())
                        && Arrays.equals(after.framebufferArgb(), before.framebufferArgb()),
                "framebuffers restored");
        check(after.cartridgeName().equals("test.gb")
                        && after.cartridgeSize() == 0x8000
                        && after.cartridgeTitle().equals("STATE"),
                "cartridge identity captured in snapshot");
        check(after.biosName().equals("none") && after.biosSize() == 0,
                "absent boot ROM captured in snapshot");

        machine.runFrame();
        check(video.frames.size() == 2, "frame after restore is delivered");
        check(Arrays.equals(video.frames.get(1), expectedFrame),
                "frame after restore matches the original");
        check(Arrays.equals(audio.lastChunk, expectedAudio),
                "audio after restore matches the original");
    }

    private static void cartridgeRamRoundTrip() {
        byte[] rom = GameBoyTestSupport.bankedRom(4, 0x0F, 3, "RTCCART");
        GameBoyMachine machine = GameBoyTestSupport.machine(rom);
        machine.cartridgeSlot().write(0x0000, 0x0A);
        machine.cartridgeSlot().write(0x4000, 0x08);
        machine.cartridgeSlot().write(0x6000, 0x00);
        machine.cartridgeSlot().write(0x6000, 0x01);
        machine.cartridgeSlot().write(0xA000, 30);
        machine.cartridgeSlot().write(0x6000, 0x00);
        machine.cartridgeSlot().write(0x6000, 0x01);
        machine.runCycles(4_200_000);
        machine.cartridgeSlot().write(0x6000, 0x00);
        machine.cartridgeSlot().write(0x6000, 0x01);
        check(machine.cartridgeSlot().read(0xA000) == 31,
                "MBC3 RTC ticked during emulation");
        BinaryStateWriter writer = new BinaryStateWriter();
        machine.save(writer);
        byte[] state = writer.toByteArray();
        int secondsBefore = machine.cartridgeSlot().cartridge().rtcSeconds();
        int daysBefore = machine.cartridgeSlot().cartridge().rtcDayCounter();

        machine.runCycles(8_388_608);
        machine.restore(new BinaryStateReader(state));
        var cart = machine.cartridgeSlot().cartridge();
        check(cart.rtcSeconds() == secondsBefore,
                "RTC seconds restored in cartridge state");
        check(cart.rtcDayCounter() == daysBefore,
                "RTC day counter restored in cartridge state");
    }

    private static void slotValidation() {
        byte[] program = new byte[]{(byte) 0x18, (byte) 0xFE};
        byte[] rom = GameBoyTestSupport.romWithProgram(0x8000, 0x00, 0, "ORIG", program);
        GameBoyMachine machine = GameBoyTestSupport.machine(rom);
        machine.runCycles(2_000);
        BinaryStateWriter writer = new BinaryStateWriter();
        machine.save(writer);
        byte[] state = writer.toByteArray();

        machine.eject(0);
        machine.insert(0, GameBoyTestSupport.cart("other.gb", rom));
        expectFailure(machine, state, "different cartridge name is rejected",
                IllegalArgumentException.class);

        machine.eject(0);
        machine.insert(0, GameBoyTestSupport.cart("test.gb", new byte[0x10000]));
        expectFailure(machine, state, "different cartridge size is rejected",
                IllegalArgumentException.class);

        machine.eject(0);
        expectFailure(machine, state, "missing cartridge is rejected",
                IllegalStateException.class);

        byte[] bios = new byte[256];
        bios[0] = (byte) 0xC3;
        bios[1] = 0x00;
        bios[2] = 0x01;
        GameBoyMachine withBios = new GameBoyMachine();
        withBios.insert(0, GameBoyTestSupport.cart("test.gb", rom));
        withBios.insert(1, new ByteArrayMedia("dmg_boot.bin", MediaKind.CARTRIDGE, bios));
        expectFailure(withBios, state, "unexpected boot ROM is rejected",
                IllegalStateException.class);

        GameBoyMachine biosMachine = new GameBoyMachine();
        biosMachine.insert(0, GameBoyTestSupport.cart("test.gb", rom));
        biosMachine.insert(1, new ByteArrayMedia("dmg_boot.bin", MediaKind.CARTRIDGE, bios));
        biosMachine.runCycles(100);
        BinaryStateWriter biosWriter = new BinaryStateWriter();
        biosMachine.save(biosWriter);
        byte[] biosState = biosWriter.toByteArray();
        biosMachine.eject(1);
        expectFailure(biosMachine, biosState, "missing boot ROM is rejected",
                IllegalStateException.class);
        biosMachine.insert(1, new ByteArrayMedia(
                "other_boot.bin", MediaKind.CARTRIDGE, bios));
        expectFailure(biosMachine, biosState, "different boot ROM name is rejected",
                IllegalArgumentException.class);
    }

    private static void expectFailure(GameBoyMachine machine, byte[] state,
            String message, Class<? extends RuntimeException> type) {
        boolean thrown = false;
        try {
            machine.restore(new BinaryStateReader(state));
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
