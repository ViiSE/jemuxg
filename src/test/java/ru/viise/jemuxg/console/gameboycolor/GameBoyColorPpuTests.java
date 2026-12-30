package ru.viise.jemuxg.console.gameboycolor;

import java.util.ArrayList;
import java.util.List;
import ru.viise.jemuxg.hardware.video.ppu_dmg.GameBoyPpu;

/**
 * Тесты PPU CGB: палитры BGR555, атрибуты тайлов, банк VRAM и спрайты.
 */
public final class GameBoyColorPpuTests {

    private static int checks;

    private GameBoyColorPpuTests() {
    }

    public static void main(String[] args) {
        backgroundPaletteAndAttributes();
        spritePaletteAndBank();
        System.out.println("Game Boy Color PPU tests OK, checks=" + checks);
    }

    private static void writeBgColor(GameBoyPpu ppu, int palette, int color,
            int bgr555) {
        int byteIndex = (palette * 4 + color) * 2;
        ppu.writeColorRegister(0, 0x80 | byteIndex);
        ppu.writeColorRegister(1, bgr555 & 0xFF);
        ppu.writeColorRegister(1, (bgr555 >>> 8) & 0x7F);
    }

    private static void writeObjColor(GameBoyPpu ppu, int palette, int color,
            int bgr555) {
        int byteIndex = (palette * 4 + color) * 2;
        ppu.writeColorRegister(2, 0x80 | byteIndex);
        ppu.writeColorRegister(3, bgr555 & 0xFF);
        ppu.writeColorRegister(3, (bgr555 >>> 8) & 0x7F);
    }

    private static void backgroundPaletteAndAttributes() {
        List<Integer> irq = new ArrayList<>();
        GameBoyPpu ppu = new GameBoyPpu(irq::add, true);
        ppu.applyPostBootCgb();
        check(ppu.colorMode(), "PPU reports CGB color mode");
        writeBgColor(ppu, 0, 1, 0x001F); // красный
        writeBgColor(ppu, 1, 1, 0x7C00); // синий
        // Тайл 1 в банке 0: пиксель 0 ряда 0 цвета 1.
        ppu.writeVramBankRaw(0, 16, 0x80);
        // Тайл 2 в банке 1: пиксель 0 ряда 0 цвета 1.
        ppu.writeVramBankRaw(1, 32, 0x80);
        // Карта 0x1800: (0,0)=тайл1 с палитрой 0, (1,0)=тайл2 с палитрой 1 и банком 1.
        ppu.writeVramBankRaw(0, 0x1800, 1);
        ppu.writeVramBankRaw(1, 0x1800, 0x00);
        ppu.writeVramBankRaw(0, 0x1801, 2);
        ppu.writeVramBankRaw(1, 0x1801, 0x09); // палитра 1 + банк тайлов 1
        ppu.tick(ru.viise.jemuxg.console.gameboy.GameBoyConstants.FRAME_CYCLES);
        int[] fb = ppu.framebufferArgb();
        byte[] idx = ppu.framebufferIndices();
        check((idx[0] & 0xFF) == 1 && fb[0] == 0xFFFF0000,
                "CGB background uses palette color 1 from BG palette 0");
        check((idx[8] & 0xFF) == 5 && fb[8] == 0xFF0000FF,
                "CGB BG attribute palette selects BG palette 1");
        check(ppu.readVramBankRaw(1, 32) == 0x80
                        && ppu.vramBank1Snapshot().length == 8192,
                "CGB tile data can come from VRAM bank 1");
    }

    private static void spritePaletteAndBank() {
        GameBoyPpu ppu = new GameBoyPpu(bit -> { }, true);
        ppu.applyPostBootCgb();
        ppu.writeRegister(0x00, 0x93); // LCD + BG + OBJ
        writeObjColor(ppu, 2, 1, 0x03E0); // зелёный
        // Тайл 3 в банке 0.
        ppu.writeVramBankRaw(0, 3 * 16, 0x80);
        // Спрайт: Y=16, X=8+16, tile=3, палитра 2.
        ppu.writeOamDirect(0, 16);
        ppu.writeOamDirect(1, 24);
        ppu.writeOamDirect(2, 3);
        ppu.writeOamDirect(3, 0x02);
        ppu.tick(ru.viise.jemuxg.console.gameboy.GameBoyConstants.FRAME_CYCLES);
        int index = 16; // строка 0, x=16
        check(ppu.framebufferArgb()[index] == 0xFF00FF00,
                "CGB sprite uses OBJ palette 2 color 1");
        check((ppu.framebufferIndices()[index] & 0xFF) == 9,
                "CGB framebuffer index encodes OBJ palette and color");

        // Проверка приоритета BG-to-OAM: атрибут бит 7 у фонового тайла.
        GameBoyPpu p2 = new GameBoyPpu(bit -> { }, true);
        p2.applyPostBootCgb();
        p2.writeRegister(0x00, 0x93);
        writeBgColor(p2, 0, 1, 0x001F);
        writeObjColor(p2, 0, 1, 0x03E0);
        // Фон: в позиции (2,0) тайл 4 с приоритетом над OBJ.
        p2.writeVramBankRaw(0, 4 * 16, 0x80);
        p2.writeVramBankRaw(0, 0x1802, 4);
        p2.writeVramBankRaw(1, 0x1802, 0x80);
        p2.writeVramBankRaw(0, 3 * 16, 0x80);
        p2.writeOamDirect(0, 16);
        p2.writeOamDirect(1, 24);
        p2.writeOamDirect(2, 3);
        p2.writeOamDirect(3, 0x00);
        p2.tick(ru.viise.jemuxg.console.gameboy.GameBoyConstants.FRAME_CYCLES);
        int pos = 16;
        check(p2.framebufferArgb()[pos] == 0xFFFF0000,
                "CGB BG-to-OAM priority bit keeps BG over sprite");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError("FAILED: " + message);
        }
        checks++;
        System.out.println("OK: " + message);
    }
}
