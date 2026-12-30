package ru.viise.jemuxg.console.gameboy;

/**
 * Тесты карты памяти и ввода-вывода Game Boy: VRAM, WRAM с эхом, OAM,
 * HRAM, IE, недоступная область, OAM DMA и последовательный порт.
 */
public final class GameBoyMemoryTests {

    private static int checks;

    private GameBoyMemoryTests() {
    }

    public static void main(String[] args) {
        memoryMap();
        echoAndUnusable();
        oamDma();
        serialPort();
        System.out.println("Game Boy memory tests OK, checks=" + checks);
    }

    private static void memoryMap() {
        GameBoyMachine machine = GameBoyTestSupport.machine(
                GameBoyTestSupport.romWithProgram(0x8000, 0x00, 0, "MEM",
                        new byte[]{(byte) 0x18, (byte) 0xFE}));
        GameBoyBus bus = machine.bus();
        bus.write(0xFF40, 0x00);

        bus.write(0x8000, 0x11);
        bus.write(0x9FFF, 0x22);
        check(bus.read(0x8000) == 0x11 && bus.read(0x9FFF) == 0x22,
                "VRAM 0x8000-0x9FFF is readable and writable");
        check(bus.ppu().readVramRaw(0) == 0x11
                        && bus.ppu().readVramRaw(GameBoyConstants.VRAM_SIZE - 1) == 0x22,
                "VRAM writes reach the PPU");

        bus.write(0xC000, 0x33);
        bus.write(0xDFFF, 0x44);
        check(bus.read(0xC000) == 0x33 && bus.read(0xDFFF) == 0x44,
                "WRAM 0xC000-0xDFFF is readable and writable");

        bus.write(0xFE00, 0x55);
        bus.write(0xFE9F, 0x66);
        check(bus.read(0xFE00) == 0x55 && bus.read(0xFE9F) == 0x66,
                "OAM 0xFE00-0xFE9F is accessible while LCD is off");
        check(bus.ppu().readOamRaw(0) == 0x55
                        && bus.ppu().readOamRaw(GameBoyConstants.OAM_SIZE - 1) == 0x66,
                "OAM writes reach the PPU");

        bus.write(0xFF80, 0x77);
        bus.write(0xFFFE, 0x88);
        check(bus.read(0xFF80) == 0x77 && bus.read(0xFFFE) == 0x88,
                "HRAM 0xFF80-0xFFFE is readable and writable");

        bus.write(0xFFFF, 0x1F);
        check(bus.read(0xFFFF) == 0x1F && bus.interruptEnable() == 0x1F,
                "IE register 0xFFFF stores interrupt enables");

        bus.write(0xFF0F, 0x05);
        check(bus.read(0xFF0F) == 0xE5 && bus.interruptFlag() == 0x05,
                "IF register keeps low five bits and reads upper bits as 1");
        check(bus.read(0xFF50) == 0xFF,
                "FF50 reads 0xFF");
        check(bus.read(0xFF03) == 0xFF,
                "unmapped IO register reads 0xFF");
    }

    private static void echoAndUnusable() {
        GameBoyBus bus = GameBoyTestSupport.machine(
                GameBoyTestSupport.romWithProgram(0x8000, 0x00, 0, "ECHO",
                        new byte[]{(byte) 0x18, (byte) 0xFE})).bus();
        bus.write(0xFF40, 0x00);
        bus.write(0xC000, 0xA1);
        bus.write(0xC123, 0xB2);
        bus.write(0xDDFF, 0xC3);
        check(bus.read(0xE000) == 0xA1 && bus.read(0xE123) == 0xB2
                        && bus.read(0xFDFF) == 0xC3,
                "echo RAM 0xE000-0xFDFF mirrors 0xC000-0xDDFF");
        bus.write(0xE000, 0x5D);
        check(bus.read(0xC000) == 0x5D,
                "writes to echo RAM modify work RAM");
        check(bus.read(0xDFFF) == 0x00,
                "0xDFFF is not mirrored because 0xFDFF mirrors 0xDDFF");

        bus.write(0xFEA0, 0x12);
        bus.write(0xFEFF, 0x34);
        check(bus.read(0xFEA0) == 0x00 && bus.read(0xFEFF) == 0x00,
                "unusable area 0xFEA0-0xFEFF reads 0 and ignores writes");
    }

    private static void oamDma() {
        GameBoyMachine machine = GameBoyTestSupport.machine(
                GameBoyTestSupport.romWithProgram(0x8000, 0x00, 0, "DMA",
                        new byte[]{(byte) 0x18, (byte) 0xFE}));
        GameBoyBus bus = machine.bus();
        bus.write(0xFF40, 0x00);
        for (int i = 0; i < 160; i++) {
            bus.write(0xC200 + i, (i * 3 + 7) & 0xFF);
        }
        bus.write(0xFF46, 0xC2);
        check(bus.dmaActive(), "writing FF46 starts OAM DMA");
        bus.tick(100);
        check(bus.dmaIndex() == 25,
                "OAM DMA copies one byte every four CPU cycles");
        bus.tick(540);
        check(!bus.dmaActive() && bus.dmaIndex() == 160,
                "OAM DMA completes after 640 cycles");
        boolean copied = true;
        for (int i = 0; i < 160; i++) {
            if (bus.ppu().readOamRaw(i) != ((i * 3 + 7) & 0xFF)) {
                copied = false;
                break;
            }
        }
        check(copied, "OAM DMA copies all 160 bytes from the source page");
    }

    private static void serialPort() {
        GameBoyMachine machine = GameBoyTestSupport.machine(
                GameBoyTestSupport.romWithProgram(0x8000, 0x00, 0, "SERIAL",
                        new byte[]{(byte) 0x18, (byte) 0xFE}));
        GameBoyBus bus = machine.bus();
        bus.write(0xFFFF, 0x00);
        bus.write(0xFF01, 'H');
        check(bus.read(0xFF02) == 0x7E, "SC reads unused bits as 1");
        bus.write(0xFF02, 0x81);
        bus.tick(4096);
        check("H".equals(bus.serialOutput()),
                "serial transfer appends the transmitted byte");
        check((bus.interruptFlag() & 0x08) != 0,
                "serial transfer completion raises interrupt bit 3");
        check(bus.read(0xFF01) == 0xFF, "serial data becomes 0xFF after transfer");
        check((bus.read(0xFF02) & 0x80) == 0, "transfer start bit clears after completion");
        bus.clearSerialOutput();
        check(bus.serialOutput().isEmpty(), "serial output buffer can be cleared");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError("FAILED: " + message);
        }
        checks++;
        System.out.println("OK: " + message);
    }
}
