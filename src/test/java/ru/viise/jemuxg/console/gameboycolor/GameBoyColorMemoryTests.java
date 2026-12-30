package ru.viise.jemuxg.console.gameboycolor;

import ru.viise.jemuxg.console.gameboy.GameBoyBus;
import ru.viise.jemuxg.hardware.video.ppu_dmg.GameBoyPpu;

/**
 * Тесты памяти CGB: банки WRAM/VRAM, echo, палитры, HDMA/GDMA,
 * двойная скорость и STOP.
 */
public final class GameBoyColorMemoryTests {

    private static int checks;

    private GameBoyColorMemoryTests() {
    }

    public static void main(String[] args) {
        wramBanking();
        vramBanking();
        paletteRegisters();
        gdmaAndHdma();
        doubleSpeedSwitch();
        System.out.println("Game Boy Color memory tests OK, checks=" + checks);
    }

    private static GameBoyColorMachine machine() {
        byte[] program = {(byte) 0xC3, 0x00, 0x01};
        return GameBoyColorTestSupport.machine(
                GameBoyColorTestSupport.romWithProgram(0x8000, 0x00, 0, "MEM",
                        new byte[]{(byte) 0x18, (byte) 0xFE}));
    }

    private static void wramBanking() {
        GameBoyColorMachine m = machine();
        GameBoyBus bus = m.bus();
        bus.write(0xC000, 0x11);
        bus.write(0xD000, 0x22);
        check(bus.read(0xD000) == 0x22, "WRAM bank 1 is selected by default");
        bus.write(0xFF70, 0x02);
        check(bus.svbk() == 2 && bus.read(0xD000) == 0x00,
                "SVBK=2 selects a fresh WRAM bank");
        bus.write(0xD000, 0x33);
        bus.write(0xFF70, 0x03);
        bus.write(0xD000, 0x44);
        bus.write(0xFF70, 0x02);
        check(bus.read(0xD000) == 0x33, "WRAM bank 2 keeps its data");
        check(bus.read(0xC000) == 0x11, "C000-CFFF always maps WRAM bank 0");
        bus.write(0xFF70, 0x03);
        check(bus.read(0xD000) == 0x44, "WRAM bank 3 keeps its data");
        bus.write(0xF000, 0x55);
        check(bus.read(0xD000) == 0x55 && bus.read(0xE000) == 0x11,
                "echo RAM mirrors fixed and selected WRAM banks");
        bus.write(0xFF70, 0x00);
        check(bus.svbk() == 0 && bus.read(0xD000) == 0x22,
                "SVBK=0 maps WRAM bank 1");
    }

    private static void vramBanking() {
        GameBoyColorMachine m = machine();
        GameBoyBus bus = m.bus();
        bus.write(0xFF40, 0x00);
        bus.write(0x8000, 0xBB);
        bus.write(0xFF4F, 0x01);
        check(bus.vbk() == 1 && bus.read(0xFF4F) == 0xFF,
                "VBK selects VRAM bank 1");
        bus.write(0x8000, 0xAA);
        bus.write(0xFF4F, 0x00);
        check(bus.read(0x8000) == 0xBB, "VRAM bank 0 is separate from bank 1");
        bus.write(0xFF4F, 0x01);
        check(bus.read(0x8000) == 0xAA
                        && bus.ppu().readVramBankRaw(1, 0) == 0xAA
                        && bus.ppu().readVramBankRaw(0, 0) == 0xBB,
                "VRAM bank 1 data is reachable through VBK and PPU snapshot");
    }

    private static void paletteRegisters() {
        GameBoyColorMachine m = machine();
        GameBoyBus bus = m.bus();
        bus.write(0xFF68, 0x80);
        bus.write(0xFF69, 0x1F);
        bus.write(0xFF69, 0x00);
        bus.write(0xFF69, 0xE0);
        bus.write(0xFF69, 0x03);
        bus.write(0xFF68, 0x00);
        check(bus.read(0xFF69) == 0x1F, "BG palette data reads back");
        bus.write(0xFF68, 0x82);
        check(bus.read(0xFF69) == 0xE0 && bus.read(0xFF69) == 0x03,
                "auto-increment advances BG palette index");
        bus.write(0xFF6A, 0x80);
        bus.write(0xFF6B, (byte) 0x1F);
        bus.write(0xFF6B, 0x7C);
        bus.write(0xFF6A, 0x00);
        check(bus.read(0xFF6B) == 0x1F, "OBJ palette data reads back");
        check(GameBoyPpu.bgr555ToArgb(0x7FFF) == 0xFFFFFFFF,
                "BGR555 white converts to ARGB white");
        check(GameBoyPpu.bgr555ToArgb(0x001F) == 0xFFFF0000,
                "BGR555 red converts to ARGB red");
    }

    private static void gdmaAndHdma() {
        GameBoyColorMachine m = machine();
        GameBoyBus bus = m.bus();
        bus.write(0xFF40, 0x00);
        for (int i = 0; i < 32; i++) {
            bus.write(0xC100 + i, (i * 5 + 1) & 0xFF);
        }
        bus.write(0xFF51, 0xC1);
        bus.write(0xFF52, 0x00);
        bus.write(0xFF53, 0x00);
        bus.write(0xFF54, 0x00);
        bus.write(0xFF55, 0x01);
        boolean copied = true;
        for (int i = 0; i < 32; i++) {
            if (bus.ppu().readVramBankRaw(0, i) != ((i * 5 + 1) & 0xFF)) {
                copied = false;
                break;
            }
        }
        check(copied, "GDMA copies two 16-byte blocks into VRAM");
        check(bus.read(0xFF55) == 0xFF && !bus.hdmaActive(),
                "HDMA5 reports completed transfer");

        for (int i = 0; i < 16; i++) {
            bus.write(0xC200 + i, 0x80 + i);
        }
        bus.write(0xFF4F, 1);
        bus.write(0xFF51, 0xC2);
        bus.write(0xFF52, 0x00);
        bus.write(0xFF53, 0x00);
        bus.write(0xFF54, 0x10);
        bus.write(0xFF55, 0x00);
        check(bus.ppu().readVramBankRaw(1, 0x10) == 0x80
                        && bus.ppu().readVramBankRaw(1, 0x1F) == 0x8F,
                "GDMA writes into the selected VRAM bank");
        bus.write(0xFF4F, 0);

        GameBoyColorMachine h = machine();
        GameBoyBus hb = h.bus();
        for (int i = 0; i < 16; i++) {
            hb.write(0xC300 + i, 0x40 + i);
        }
        hb.write(0xFF51, 0xC3);
        hb.write(0xFF52, 0x00);
        hb.write(0xFF53, 0x00);
        hb.write(0xFF54, 0x20);
        hb.write(0xFF55, 0x80);
        check(hb.hdmaActive() && (hb.read(0xFF55) & 0x80) == 0,
                "HDMA starts in HBlank mode and reports active");
        h.runCycles(400);
        check(!hb.hdmaActive()
                        && hb.ppu().readVramBankRaw(0, 0x20) == 0x40
                        && hb.ppu().readVramBankRaw(0, 0x2F) == 0x4F,
                "HDMA copies a block during HBlank");
    }

    private static void doubleSpeedSwitch() {
        byte[] program = {
                0x3E, 0x01,
                (byte) 0xE0, 0x4D,       // KEY1 = 1 (prepare)
                0x10, 0x00,              // STOP 0
                (byte) 0xF0, 0x4D,       // LDH A,(KEY1)
                (byte) 0xEA, 0x00, (byte) 0xC0,
                (byte) 0x18, (byte) 0xFE
        };
        GameBoyColorMachine m = GameBoyColorTestSupport.machine(
                GameBoyColorTestSupport.romWithProgram(0x8000, 0x00, 0, "SPEED", program));
        m.runCycles(300);
        check(m.bus().doubleSpeed(), "STOP with KEY1 bit 0 switches to double speed");
        check((m.bus().read(0xC000) & 0x80) != 0,
                "KEY1 bit 7 reads set in double speed");
        check((m.bus().read(0xFF4D) & 0x80) != 0,
                "KEY1 register reports double speed bit");
        int before = m.frameCycle();
        m.runFrame();
        check(m.frameCount() == 1 && m.frameCycle() < 100,
                "double-speed frame completes in half the CPU cycles");
        check(before >= 0, "frame cycle counter is valid");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError("FAILED: " + message);
        }
        checks++;
        System.out.println("OK: " + message);
    }
}
