package ru.viise.jemuxg.console.gameboy;

import java.util.ArrayList;
import java.util.List;
import ru.viise.jemuxg.hardware.video.ppu_dmg.GameBoyPpu;

/**
 * Тесты PPU DMG: тайминг кадра, режимы, VBlank/STAT прерывания,
 * фон, окно и спрайты.
 */
public final class GameBoyPpuTests {

    private static int checks;

    private GameBoyPpuTests() {
    }

    public static void main(String[] args) {
        backgroundRendering();
        spriteRendering();
        windowRendering();
        statLycInterrupt();
        modeTransitions();
        lcdDisable();
        System.out.println("Game Boy PPU tests OK, checks=" + checks);
    }

    private static void backgroundRendering() {
        List<Integer> irq = new ArrayList<>();
        GameBoyPpu ppu = new GameBoyPpu(irq::add);
        ppu.reset();
        ppu.writeRegister(0x00, 0x91);
        ppu.writeRegister(0x07, 0xE4);
        // Тайл 0: в каждом ряду пиксель 0 имеет цвет 1, остальные — 0.
        for (int row = 0; row < 8; row++) {
            ppu.writeVramRaw(row * 2, 0x80);
            ppu.writeVramRaw(row * 2 + 1, 0x00);
        }
        ppu.tick(GameBoyConstants.FRAME_CYCLES);
        check(ppu.frame() == 1, "PPU completes one frame in 70,224 dots");
        check(ppu.line() == 0 && ppu.mode() == GameBoyPpu.MODE_OAM,
                "PPU returns to line 0 in OAM search mode");
        check((ppu.framebufferIndices()[0] & 0xFF) == 1
                        && (ppu.framebufferIndices()[1] & 0xFF) == 0,
                "background tile pixels use BGP shade mapping");
        check(ppu.framebufferArgb()[0] == GameBoyPpu.colorForShade(1)
                        && ppu.framebufferArgb()[1] == GameBoyPpu.colorForShade(0),
                "ARGB framebuffer matches DMG palette");
        check(irq.contains(GameBoyConstants.INTERRUPT_VBLANK_BIT),
                "VBlank raises interrupt bit 0");
    }

    private static void spriteRendering() {
        GameBoyPpu ppu = new GameBoyPpu(bit -> { });
        ppu.reset();
        ppu.writeRegister(0x00, 0x93);
        ppu.writeRegister(0x07, 0xE4);
        ppu.writeRegister(0x08, 0xE4);
        // Тайл 1: цвет 1 в первом столбце каждого ряда.
        for (int row = 0; row < 8; row++) {
            ppu.writeVramRaw(16 + row * 2, 0x80);
        }
        ppu.writeOamDirect(0, 16);
        ppu.writeOamDirect(1, 18);
        ppu.writeOamDirect(2, 1);
        ppu.writeOamDirect(3, 0x00);
        ppu.tick(GameBoyConstants.FRAME_CYCLES);
        byte[] indices = ppu.framebufferIndices();
        check((indices[10] & 0xFF) == 1,
                "sprite opaque pixel is drawn over the background");
        check((indices[11] & 0xFF) == 0,
                "sprite transparent pixel falls through to the background");
        check((indices[9] & 0xFF) == 0,
                "sprite does not draw left of its X coordinate");
    }

    private static void windowRendering() {
        GameBoyPpu ppu = new GameBoyPpu(bit -> { });
        ppu.reset();
        ppu.writeRegister(0x00, 0xF1);
        ppu.writeRegister(0x07, 0xE4);
        ppu.writeRegister(0x0A, 0x00);
        ppu.writeRegister(0x0B, 0x0C);
        // Оконная карта 0x1C00 использует тайл 0, фон использует тайл 1.
        ppu.writeVramRaw(0x1C00, 0x00);
        ppu.writeVramRaw(0x1800, 0x01);
        for (int row = 0; row < 8; row++) {
            ppu.writeVramRaw(16 + row * 2, 0x80);
        }
        ppu.tick(GameBoyConstants.FRAME_CYCLES);
        byte[] indices = ppu.framebufferIndices();
        check((indices[0] & 0xFF) == 1,
                "background outside the window uses the BG map");
        check((indices[5] & 0xFF) == 0,
                "window starts at WX-7 and shows its own map");
    }

    private static void statLycInterrupt() {
        List<Integer> irq = new ArrayList<>();
        GameBoyPpu ppu = new GameBoyPpu(irq::add);
        ppu.reset();
        ppu.writeRegister(0x05, 2);
        ppu.writeRegister(0x01, 0x40);
        ppu.writeRegister(0x00, 0x80);
        ppu.tick(456 * 2 + 8);
        check(ppu.line() == 2, "LY reaches the LYC value");
        check((ppu.readRegister(0x01) & 0x04) != 0,
                "STAT coincidence flag is set when LY == LYC");
        check(irq.contains(GameBoyConstants.INTERRUPT_STAT_BIT),
                "LY == LYC raises STAT interrupt bit 1");
    }

    private static void modeTransitions() {
        GameBoyPpu ppu = new GameBoyPpu(bit -> { });
        ppu.reset();
        ppu.writeRegister(0x00, 0x80);
        check(ppu.mode() == GameBoyPpu.MODE_OAM, "LCD enable starts in mode 2");
        ppu.tick(80);
        check(ppu.dot() == 80 && ppu.mode() == GameBoyPpu.MODE_OAM,
                "OAM search lasts until dot 80");
        ppu.tick(1);
        check(ppu.mode() == GameBoyPpu.MODE_TRANSFER,
                "dot 80 switches to pixel transfer mode 3");
        ppu.tick(171);
        check(ppu.dot() == 252 && ppu.mode() == GameBoyPpu.MODE_TRANSFER,
                "pixel transfer lasts until dot 252");
        ppu.tick(1);
        check(ppu.mode() == GameBoyPpu.MODE_HBLANK,
                "dot 252 switches to horizontal blank mode 0");
        ppu.tick(204);
        check(ppu.line() == 1 && ppu.mode() == GameBoyPpu.MODE_OAM,
                "next line starts in OAM search mode 2");
        ppu.tick(456 * 143);
        check(ppu.mode() == GameBoyPpu.MODE_VBLANK,
                "line 144 enters VBlank mode 1");
        check(ppu.readRegister(0x04) == 144, "LY reads 144 during VBlank");
        check((ppu.readRegister(0x01) & 3) == GameBoyPpu.MODE_VBLANK,
                "STAT mode bits report mode 1");
    }

    private static void lcdDisable() {
        GameBoyPpu ppu = new GameBoyPpu(bit -> { });
        ppu.reset();
        ppu.writeRegister(0x00, 0x91);
        ppu.writeRegister(0x07, 0xE4);
        ppu.writeVramRaw(0, 0x80);
        ppu.tick(456 * 2 + 100);
        check(ppu.line() > 0, "LCD is running before disable");
        ppu.writeRegister(0x00, 0x00);
        check(ppu.line() == 0 && ppu.dot() == 0,
                "disabling LCD resets LY and dot counter");
        check(ppu.mode() == GameBoyPpu.MODE_HBLANK,
                "disabling LCD puts PPU in mode 0");
        boolean lightest = true;
        for (int pixel : ppu.framebufferArgb()) {
            if (pixel != GameBoyPpu.colorForShade(0)) {
                lightest = false;
                break;
            }
        }
        check(lightest, "disabling LCD clears the framebuffer");
        int frameBefore = ppu.frame();
        ppu.tick(10_000);
        check(ppu.frame() == frameBefore && ppu.line() == 0,
                "PPU does not advance while LCD is off");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError("FAILED: " + message);
        }
        checks++;
        System.out.println("OK: " + message);
    }
}
