package ru.viise.jemuxg.console.gameboy;

import ru.viise.jemuxg.console.gameboy.cartridge.GameBoyCartridge;

/**
 * Тесты картриджей Game Boy: ROM-only, MBC1, MBC2, MBC3 с RTC и MBC5.
 */
public final class GameBoyCartridgeTests {

    private static int checks;

    private GameBoyCartridgeTests() {
    }

    public static void main(String[] args) {
        romOnly();
        mbc1();
        mbc2();
        mbc3AndRtc();
        mbc5();
        System.out.println("Game Boy cartridge tests OK, checks=" + checks);
    }

    private static GameBoyCartridge cartridge(int banks, int type, int ramCode, String title) {
        return new GameBoyCartridge(GameBoyTestSupport.cart(
                "test.gb", GameBoyTestSupport.bankedRom(banks, type, ramCode, title)));
    }

    private static void romOnly() {
        GameBoyCartridge cart = cartridge(2, 0x00, 0, "ROMONLY");
        check(cart.mapperType() == 0, "ROM-only mapper is detected");
        check(cart.read(0x3FFF) == 0 && cart.read(0x4000) == 1,
                "ROM-only maps bank 0 at 0x0000 and bank 1 at 0x4000");
        check(cart.read(0x7FFF) == 1, "ROM-only upper bank covers 0x4000-0x7FFF");
        check(cart.read(0xA000) == 0xFF, "ROM-only without RAM reads 0xFF");

        GameBoyCartridge noRam = cartridge(2, 0x01, 0, "NORAM");
        noRam.write(0x0000, 0x0A);
        noRam.write(0xA000, 0x55);
        check(noRam.ramSize() == 0 && noRam.read(0xA000) == 0xFF,
                "cartridge without RAM ignores RAM writes");
    }

    private static void mbc1() {
        GameBoyCartridge cart = cartridge(4, 0x01, 3, "MBC1");
        check(cart.ramSize() == 32_768, "MBC1 RAM size code 3 gives 32 KB");
        check(cart.read(0x4000) == 1 && cart.read(0x7FFF) == 1,
                "MBC1 starts with bank 1 mapped at 0x4000");

        cart.write(0x2000, 0x00);
        check(cart.read(0x7FFF) == 1, "MBC1 bank 0 selection is translated to bank 1");
        cart.write(0x2000, 0x03);
        check(cart.read(0x7FFF) == 3, "MBC1 selects ROM bank 3");
        cart.write(0x2000, 0x04);
        check(cart.read(0x7FFF) == 0, "MBC1 wraps ROM bank modulo ROM size");

        cart.write(0x0000, 0x0A);
        cart.write(0x4000, 0x00);
        cart.write(0xA000, 0x11);
        check(cart.read(0xA000) == 0x11, "MBC1 RAM writes and reads in bank 0");
        cart.write(0x6000, 0x01);
        cart.write(0x4000, 0x01);
        check(cart.read(0xA000) == 0xFF || cart.read(0xA000) == 0x00,
                "MBC1 banking mode 1 switches to RAM bank 1");
        cart.write(0xA000, 0x22);
        cart.write(0x4000, 0x00);
        check(cart.read(0xA000) == 0x11, "MBC1 RAM bank 0 keeps its value");
        cart.write(0x4000, 0x01);
        check(cart.read(0xA000) == 0x22, "MBC1 RAM bank 1 keeps its value");

        cart.write(0x0000, 0x00);
        check(cart.read(0xA000) == 0xFF, "MBC1 disables RAM when enable register changes");
        cart.write(0xA000, 0x99);
        cart.write(0x0000, 0x0A);
        cart.write(0x4000, 0x01);
        check(cart.read(0xA000) == 0x22, "MBC1 ignores RAM writes while disabled");
    }

    private static void mbc2() {
        GameBoyCartridge cart = cartridge(4, 0x05, 0, "MBC2");
        check(cart.ramSize() == 512, "MBC2 has built-in 512-byte RAM");
        check(cart.read(0xA000) == 0xFF, "MBC2 RAM is disabled after reset");
        cart.write(0x0000, 0x0A);
        cart.write(0xA000, 0xAB);
        check(cart.read(0xA000) == 0xFB, "MBC2 stores only the low nibble of RAM");
        cart.write(0x0001, 0x00);
        check(cart.read(0xA000) == 0xFF, "MBC2 RAM enable ignores addresses with bit 8 set");
        cart.write(0x0000, 0x0A);
        cart.write(0x2100, 0x02);
        check(cart.read(0x7FFF) == 2, "MBC2 bank select uses address bit 8 = 1");
    }

    private static void mbc3AndRtc() {
        GameBoyCartridge cart = cartridge(4, 0x0F, 3, "MBC3RTC");
        check(cart.hasRtc(), "MBC3 type 0x0F reports RTC presence");
        check(cart.mapperType() == 3 && cart.ramSize() == 32_768,
                "MBC3 mapper and RAM size are detected");
        cart.write(0x2000, 0x02);
        check(cart.read(0x7FFF) == 2, "MBC3 selects ROM bank 2");
        cart.write(0x0000, 0x0A);
        cart.write(0x4000, 0x00);
        cart.write(0xA000, 0x3C);
        check(cart.read(0xA000) == 0x3C, "MBC3 writes RAM bank 0");

        cart.write(0x4000, 0x08);
        latch(cart);
        check(cart.read(0xA000) == 0, "MBC3 RTC seconds start at zero");
        cart.tickRtc(GameBoyConstants.CPU_CLOCK_HZ);
        latch(cart);
        check(cart.read(0xA000) == 1, "MBC3 RTC advances one second after 4194304 cycles");
        cart.tickRtc(59L * GameBoyConstants.CPU_CLOCK_HZ);
        latch(cart);
        check(cart.read(0xA000) == 0 && cart.rtcMinutes() == 1,
                "MBC3 RTC wraps 60 seconds into one minute");
        cart.write(0x4000, 0x09);
        check(cart.read(0xA000) == 1, "MBC3 latched minutes are readable");
        cart.write(0x4000, 0x0A);
        check(cart.read(0xA000) == 0, "MBC3 latched hours are readable");
        cart.write(0x4000, 0x0C);
        check((cart.read(0xA000) & 0x80) == 0, "MBC3 latched day high has carry clear");
        cart.write(0x4000, 0x08);
        cart.write(0x4000, 0x0C);
        cart.write(0xA000, 0x40);
        check(cart.rtcHalted(), "MBC3 RTC halt bit stops the clock");
        cart.tickRtc(10L * GameBoyConstants.CPU_CLOCK_HZ);
        latch(cart);
        cart.write(0x4000, 0x08);
        check(cart.read(0xA000) == 0, "halted MBC3 RTC does not advance");
        cart.write(0x4000, 0x0C);
        cart.write(0xA000, 0x00);
        check(!cart.rtcHalted(), "MBC3 RTC can be resumed");
        cart.tickRtc(GameBoyConstants.CPU_CLOCK_HZ);
        latch(cart);
        cart.write(0x4000, 0x08);
        check(cart.read(0xA000) == 1, "resumed MBC3 RTC advances again");
    }

    private static void latch(GameBoyCartridge cart) {
        cart.write(0x6000, 0x00);
        cart.write(0x6000, 0x01);
    }

    private static void mbc5() {
        GameBoyCartridge cart = cartridge(4, 0x19, 3, "MBC5");
        check(cart.mapperType() == 4, "MBC5 mapper is detected");
        cart.write(0x2000, 0x00);
        check(cart.read(0x7FFF) == 0, "MBC5 can map ROM bank 0 at 0x4000");
        cart.write(0x2000, 0x03);
        check(cart.read(0x7FFF) == 3, "MBC5 selects ROM bank 3");
        cart.write(0x0000, 0x0A);
        cart.write(0x4000, 0x01);
        cart.write(0xA000, 0x44);
        check(cart.read(0xA000) == 0x44, "MBC5 selects RAM bank 1");
        cart.write(0x4000, 0x00);
        check(cart.read(0xA000) == 0x00, "MBC5 RAM bank 0 is separate");
        cart.write(0xA000, 0x33);
        cart.write(0x4000, 0x01);
        check(cart.read(0xA000) == 0x44, "MBC5 RAM bank 1 keeps its value");
        cart.write(0x4000, 0x00);
        check(cart.read(0xA000) == 0x33, "MBC5 RAM bank 0 keeps its value");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError("FAILED: " + message);
        }
        checks++;
        System.out.println("OK: " + message);
    }
}
