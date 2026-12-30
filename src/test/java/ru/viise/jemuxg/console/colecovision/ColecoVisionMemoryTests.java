package ru.viise.jemuxg.console.colecovision;

import java.util.Arrays;
import ru.viise.jemuxg.api.storage.MediaKind;
import ru.viise.jemuxg.console.colecovision.bios.ColecoVisionBiosSlot;
import ru.viise.jemuxg.console.colecovision.cartridge.ColecoVisionCartridgeSlot;
import ru.viise.jemuxg.storage.media.ByteArrayMedia;

/**
 * Тесты карты памяти и портов ColecoVision без запуска CPU.
 */
public final class ColecoVisionMemoryTests {

    private static int checks;

    private ColecoVisionMemoryTests() {
    }

    public static void main(String[] args) {
        memoryMap();
        ramMirrors();
        romWritesIgnored();
        vdpPorts();
        psgPort();
        modePorts();
        resetClearsRam();
        System.out.println("ColecoVision memory tests OK, checks=" + checks);
    }

    private static void memoryMap() {
        byte[] bios = new byte[ColecoVisionConstants.BIOS_SIZE];
        byte[] cart = new byte[ColecoVisionConstants.MIN_ROM_SIZE];
        for (int i = 0; i < bios.length; i++) {
            bios[i] = (byte) (0x10 + (i & 0x0F));
        }
        for (int i = 0; i < cart.length; i++) {
            cart[i] = (byte) (0x80 + (i & 0x3F));
        }
        Fixture f = new Fixture(bios, cart);
        check(f.bus.read(0x0000) == 0x10 && f.bus.read(0x1FFF) == 0x1F,
                "BIOS occupies 0x0000-0x1FFF");
        check(f.bus.read(0x2000) == 0xFF && f.bus.read(0x5FFF) == 0xFF,
                "unmapped 0x2000-0x5FFF reads 0xFF");
        check(f.bus.read(0x6000) == 0x00 && f.bus.read(0x63FF) == 0x00,
                "RAM starts zeroed at 0x6000-0x63FF");
        check(f.bus.read(0x8000) == 0x80 && f.bus.read(0x9FFF) == 0xBF,
                "cartridge starts at 0x8000");
        check(f.bus.read(0xA000) == 0xFF,
                "addresses past an 8 KB cartridge read 0xFF");
        check(f.bus.read(-1) == 0xFF && f.bus.read(0x10000) == 0xFF,
                "out-of-range reads return 0xFF");
    }

    private static void ramMirrors() {
        Fixture f = new Fixture(new byte[ColecoVisionConstants.BIOS_SIZE],
                new byte[ColecoVisionConstants.MIN_ROM_SIZE]);
        int[] addresses = {0x6000, 0x6001, 0x63FF, 0x6400, 0x6801, 0x7FFF};
        for (int i = 0; i < addresses.length; i++) {
            f.bus.write(addresses[i], 0xA0 + i);
        }
        check(f.bus.read(0x6000) == 0xA3, "0x6400 mirrors 0x6000");
        check(f.bus.read(0x6001) == 0xA4, "0x6801 mirrors 0x6001");
        check(f.bus.read(0x63FF) == 0xA5, "0x7FFF mirrors 0x63FF");
        check(f.bus.read(0x6400) == 0xA3 && f.bus.read(0x7FFF) == 0xA5,
                "all RAM mirrors return the same bytes");
        f.bus.write(0x2000, 0x99);
        f.bus.write(0x5FFF, 0x99);
        check(f.bus.read(0x2000) == 0xFF && f.bus.read(0x5FFF) == 0xFF,
                "writes to unmapped memory are ignored");
    }

    private static void romWritesIgnored() {
        byte[] bios = new byte[ColecoVisionConstants.BIOS_SIZE];
        byte[] cart = new byte[ColecoVisionConstants.MIN_ROM_SIZE];
        Arrays.fill(bios, (byte) 0x11);
        Arrays.fill(cart, (byte) 0x22);
        Fixture f = new Fixture(bios, cart);
        f.bus.write(0x0000, 0x55);
        f.bus.write(0x1FFF, 0x55);
        f.bus.write(0x8000, 0x55);
        f.bus.write(0xFFFF, 0x55);
        check(f.bus.read(0x0000) == 0x11 && f.bus.read(0x1FFF) == 0x11,
                "writes to BIOS are ignored");
        check(f.bus.read(0x8000) == 0x22 && f.bus.read(0x9FFF) == 0x22,
                "writes to cartridge ROM are ignored");
        check(f.bus.read(0xFFFF) == 0xFF,
                "past the end of an 8 KB cartridge reads 0xFF");
    }

    private static void vdpPorts() {
        Fixture f = new Fixture(new byte[ColecoVisionConstants.BIOS_SIZE],
                new byte[ColecoVisionConstants.MIN_ROM_SIZE]);
        f.bus.out(0xBF, 0x04);
        f.bus.out(0xBF, 0x87);
        check(f.bus.vdp().register(7) == 0x04,
                "odd VDP port writes a register (mirror 0xBF)");
        f.bus.out(0xA3, 0x20);
        f.bus.out(0xA3, 0x81);
        check(f.bus.vdp().register(1) == 0x20,
                "VDP control port mirrors on all odd addresses");
        f.bus.out(0xA1, 0x00);
        f.bus.out(0xA1, 0x40);
        f.bus.out(0xA0, 0xAB);
        check(f.bus.vdp().vramSnapshot()[0] == (byte) 0xAB,
                "VDP data port writes VRAM");
        int status = f.bus.in(0xA1);
        check((status & 0x80) == 0, "VDP status port is readable");
        check(f.bus.in(0xBF) == 0, "VDP status port mirrors on odd addresses");
    }

    private static void psgPort() {
        Fixture f = new Fixture(new byte[ColecoVisionConstants.BIOS_SIZE],
                new byte[ColecoVisionConstants.MIN_ROM_SIZE]);
        f.bus.out(0xE0, 0x8E);
        f.bus.out(0xE0, 0x02);
        check(f.bus.psg().register(0) == 0x2E,
                "PSG port 0xE0 writes latch/data");
        f.bus.out(0xFE, 0x90);
        f.bus.out(0xFE, 0x05);
        check(f.bus.psg().register(1) == 0x05,
                "PSG port mirrors across 0xE0-0xFF on write");
    }

    private static void modePorts() {
        Fixture f = new Fixture(new byte[ColecoVisionConstants.BIOS_SIZE],
                new byte[ColecoVisionConstants.MIN_ROM_SIZE]);
        check(f.bus.joyMode() == 0, "reset selects keypad mode");
        f.bus.out(0xC0, 0);
        check(f.bus.joyMode() == 1, "write to 0xC0 selects joystick mode");
        f.bus.out(0xDF, 0);
        check(f.bus.joyMode() == 1, "write to 0xDF mirror selects joystick mode");
        f.bus.out(0x80, 0);
        check(f.bus.joyMode() == 0, "write to 0x80 selects keypad mode");
        f.bus.out(0x9F, 0);
        check(f.bus.joyMode() == 0, "write to 0x9F mirror selects keypad mode");
    }

    private static void resetClearsRam() {
        Fixture f = new Fixture(new byte[ColecoVisionConstants.BIOS_SIZE],
                new byte[ColecoVisionConstants.MIN_ROM_SIZE]);
        f.bus.write(0x6000, 0x5A);
        f.bus.write(0x63FF, 0xA5);
        f.bus.out(0xC0, 0);
        f.bus.reset();
        check(f.bus.read(0x6000) == 0 && f.bus.read(0x63FF) == 0,
                "reset clears all RAM");
        check(f.bus.joyMode() == 0,
                "reset returns controllers to keypad mode");
    }

    private static final class Fixture {
        private final ColecoVisionCartridgeSlot cartridgeSlot = new ColecoVisionCartridgeSlot();
        private final ColecoVisionBiosSlot biosSlot = new ColecoVisionBiosSlot();
        private final ColecoVisionBus bus;

        private Fixture(byte[] bios, byte[] cart) {
            cartridgeSlot.insert(new ByteArrayMedia("test.col", MediaKind.CARTRIDGE, cart));
            biosSlot.insert(new ByteArrayMedia("coleco.rom", MediaKind.CARTRIDGE, bios));
            bus = new ColecoVisionBus(cartridgeSlot, biosSlot);
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError("FAILED: " + message);
        }
        checks++;
        System.out.println("OK: " + message);
    }
}
