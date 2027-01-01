package ru.viise.jemuxg.console.mastersystem;

import ru.viise.jemuxg.api.storage.MediaKind;
import ru.viise.jemuxg.storage.media.ByteArrayMedia;

/**
 * Тесты памяти SMS, Sega mapper, RAM картриджа и BIOS overlay.
 */
public final class MasterSystemMemoryTests {

    private static int checks;

    private MasterSystemMemoryTests() {
    }

    public static void main(String[] args) {
        ramMirrors();
        segaMapper();
        cartridgeRam();
        biosOverlay();
        System.out.println("Master System memory tests OK, checks=" + checks);
    }

    private static void ramMirrors() {
        MasterSystemMachine m = MasterSystemTestSupport.machine(
                MasterSystemTestSupport.bankedRom(4, new byte[8192]));
        m.bus().write(0xC123, 0x55);
        m.bus().write(0xD123, 0x66);
        check(m.bus().read(0xE123) == 0x55
                        && m.bus().read(0xF123) == 0x66
                        && m.bus().read(0xC123) == 0x55
                        && m.bus().read(0xD123) == 0x66,
                "8 KB RAM is mirrored through 0xC000-0xFFFF");
    }

    private static void segaMapper() {
        MasterSystemMachine m = MasterSystemTestSupport.machine(
                MasterSystemTestSupport.bankedRom(4, new byte[8192]));
        check(m.cartridgeSlot().cartridge().mapperRegister(0) == 0
                        && m.cartridgeSlot().cartridge().mapperRegister(1) == 0
                        && m.cartridgeSlot().cartridge().mapperRegister(2) == 1
                        && m.cartridgeSlot().cartridge().mapperRegister(3) == 2,
                "Sega mapper resets to banks 0,1,2");
        check(m.bus().read(0x0000) == 0 && m.bus().read(0x3FFF) == 0
                        && m.bus().read(0x4000) == 1 && m.bus().read(0x8000) == 2,
                "default mapper maps bank 0,1,2 into slots");
        m.bus().write(0xFFFD, 2);
        check(m.bus().read(0x03FF) == 0 && m.bus().read(0x0400) == 2
                        && m.bus().read(0x3FFF) == 2,
                "slot 0 keeps first 1 KB of bank 0 and pages the rest");
        m.bus().write(0xFFFE, 3);
        check(m.bus().read(0x4000) == 3 && m.bus().read(0x7FFF) == 3,
                "slot 1 selects ROM bank via FFFE");
        m.bus().write(0xFFFF, 1);
        check(m.bus().read(0x8000) == 1 && m.bus().read(0xBFFF) == 1,
                "slot 2 selects ROM bank via FFFF");
        check(m.bus().read(0xFFFD) == 2 && m.bus().read(0xDFFD) == 2,
                "mapper writes are mirrored into RAM and readable back");
        m.bus().write(0xDFFE, 0);
        check(m.bus().read(0x4000) == 3,
                "writes to RAM mirror do not change mapper registers");
    }

    private static void cartridgeRam() {
        MasterSystemMachine m = MasterSystemTestSupport.machine(
                MasterSystemTestSupport.bankedRom(4, new byte[8192]));
        m.bus().write(0xFFFC, 0x08);
        m.bus().write(0x8000, 0xAB);
        check(m.bus().read(0x8000) == 0xAB,
                "FFFC bit 3 maps cartridge RAM into slot 2");
        m.bus().write(0xFFFC, 0x0C);
        m.bus().write(0x8000, 0xCD);
        m.bus().write(0xFFFC, 0x08);
        check(m.bus().read(0x8000) == 0xAB,
                "cartridge RAM bank 0 is preserved");
        m.bus().write(0xFFFC, 0x0C);
        check(m.bus().read(0x8000) == 0xCD,
                "FFFC bit 2 selects second cartridge RAM bank");
        m.bus().write(0xFFFC, 0x00);
        check(m.bus().read(0x8000) == 2,
                "clearing RAM enable returns ROM slot 2");
    }

    private static void biosOverlay() {
        byte[] bios = new byte[8192];
        for (int i = 0; i < bios.length; i++) {
            bios[i] = (byte) (i & 0xFF);
        }
        MasterSystemMachine m = MasterSystemTestSupport.machine(
                MasterSystemTestSupport.bankedRom(4, new byte[8192]));
        m.insert(1, new ByteArrayMedia("bios.sms", MediaKind.CARTRIDGE, bios));
        check(m.bus().read(0x0000) == 0x00 && m.bus().read(0x0123) == 0x23
                        && m.bus().read(0x1FFF) == 0xFF,
                "BIOS is mapped at 0x0000-0x1FFF");
        check(m.bus().read(0x2000) == 0,
                "cartridge is visible after BIOS area");
        m.bus().out(0x3E, 0xAB);
        check(m.bus().read(0x0000) == 0,
                "port 3E bit 3 disables BIOS overlay");
        m.bus().out(0x3E, 0x00);
        check(m.bus().read(0x0123) == 0x23,
                "port 3E with BIOS bit clear re-enables overlay");
        m.eject(1);
        check(m.bus().read(0x0123) == 0x00,
                "without BIOS slot the cartridge is mapped from 0x0000");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError("FAILED: " + message);
        }
        checks++;
        System.out.println("OK: " + message);
    }
}
