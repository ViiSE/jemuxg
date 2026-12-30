package ru.viise.jemuxg.hardware.video.ppu_dmg;

import java.util.function.IntConsumer;
import ru.viise.jemuxg.api.debug.StateReader;
import ru.viise.jemuxg.api.debug.StateWriter;
import ru.viise.jemuxg.console.gameboy.GameBoyConstants;

/**
 * Пиксельный процессор Game Boy DMG (PPU).
 *
 * <p>Реализует 154 строки по 456 точек, режимы STAT 2/3/0/1,
 * фоновой слой, окно, спрайты 8x8/8x16, приоритеты, палитры и
 * прерывания VBlank/STAT/LYC. Кадр хранится как индексы оттенков
 * 0..3 и как ARGB с классической зеленоватой палитрой DMG.</p>
 */
public final class GameBoyPpu {

    public static final int WIDTH = GameBoyConstants.VISIBLE_WIDTH;
    public static final int HEIGHT = GameBoyConstants.VISIBLE_HEIGHT;
    public static final int VRAM_SIZE = GameBoyConstants.VRAM_SIZE;
    public static final int OAM_SIZE = GameBoyConstants.OAM_SIZE;
    public static final int FRAMEBUFFER_SIZE = WIDTH * HEIGHT;

    public static final int MODE_HBLANK = 0;
    public static final int MODE_VBLANK = 1;
    public static final int MODE_OAM = 2;
    public static final int MODE_TRANSFER = 3;

    public static final int COLOR_LIGHTEST = 0xFFE0F8D0;
    public static final int COLOR_LIGHT = 0xFF88C070;
    public static final int COLOR_DARK = 0xFF346856;
    public static final int COLOR_DARKEST = 0xFF081820;

    private static final int[] PALETTE = {
            COLOR_LIGHTEST, COLOR_LIGHT, COLOR_DARK, COLOR_DARKEST
    };

    private final IntConsumer interruptRequest;

    private final byte[] vram = new byte[VRAM_SIZE];
    private final byte[] oam = new byte[OAM_SIZE];
    private final byte[] framebufferIndices = new byte[FRAMEBUFFER_SIZE];
    private final int[] framebufferArgb = new int[FRAMEBUFFER_SIZE];

    private final int[] bgIndices = new int[WIDTH];
    private final int[] spriteY = new int[10];
    private final int[] spriteX = new int[10];
    private final int[] spriteTile = new int[10];
    private final int[] spriteAttr = new int[10];
    private final int[] spriteOamIndex = new int[10];

    private int lcdc;
    private int statEnable;
    private int scy;
    private int scx;
    private int ly;
    private int lyc;
    private int dma;
    private int bgp;
    private int obp0;
    private int obp1;
    private int wy;
    private int wx;

    private int mode;
    private int dot;
    private int line;
    private int frame;
    private int windowLine;
    private boolean statIrqLine;

    public GameBoyPpu(IntConsumer interruptRequest) {
        this.interruptRequest = interruptRequest;
        reset();
    }

    public static int colorForShade(int shade) {
        return PALETTE[shade & 3];
    }

    public void reset() {
        java.util.Arrays.fill(vram, (byte) 0);
        java.util.Arrays.fill(oam, (byte) 0);
        lcdc = 0;
        statEnable = 0;
        scy = 0;
        scx = 0;
        ly = 0;
        lyc = 0;
        dma = 0;
        bgp = 0;
        obp0 = 0;
        obp1 = 0;
        wy = 0;
        wx = 0;
        mode = MODE_HBLANK;
        dot = 0;
        line = 0;
        frame = 0;
        windowLine = 0;
        statIrqLine = false;
        clearFramebuffer();
    }

    /**
     * Состояние после штатного boot ROM DMG.
     */
    public void applyPostBoot() {
        reset();
        lcdc = 0x91;
        bgp = 0xFC;
        obp0 = 0xFF;
        obp1 = 0xFF;
        mode = MODE_OAM;
        dot = 0;
        line = 0;
    }

    private void clearFramebuffer() {
        java.util.Arrays.fill(framebufferIndices, (byte) 0);
        java.util.Arrays.fill(framebufferArgb, COLOR_LIGHTEST);
    }

    /**
     * Продвигает PPU на указанное число T-циклов (точек).
     */
    public void tick(int cycles) {
        for (int i = 0; i < cycles; i++) {
            if ((lcdc & 0x80) == 0) {
                continue;
            }
            if (line < HEIGHT) {
                if (dot == 80) {
                    mode = MODE_TRANSFER;
                    updateStatIrq();
                    renderLine(line);
                } else if (dot == 252) {
                    mode = MODE_HBLANK;
                    updateStatIrq();
                }
            }
            dot++;
            if (dot >= GameBoyConstants.DOTS_PER_LINE) {
                dot = 0;
                line++;
                if (line == HEIGHT) {
                    mode = MODE_VBLANK;
                    interruptRequest.accept(GameBoyConstants.INTERRUPT_VBLANK_BIT);
                    updateStatIrq();
                } else if (line > HEIGHT) {
                    if (line >= GameBoyConstants.LINES) {
                        line = 0;
                        frame++;
                        windowLine = 0;
                        mode = MODE_OAM;
                        updateStatIrq();
                    }
                } else {
                    if (line < HEIGHT) {
                        mode = MODE_OAM;
                        updateStatIrq();
                    }
                }
            }
        }
    }

    private void updateStatIrq() {
        boolean lcdOn = (lcdc & 0x80) != 0;
        boolean lineNow;
        if (!lcdOn) {
            lineNow = false;
        } else {
            boolean hblank = mode == MODE_HBLANK && (statEnable & 0x08) != 0;
            boolean vblank = mode == MODE_VBLANK && (statEnable & 0x10) != 0;
            boolean oam = mode == MODE_OAM && (statEnable & 0x20) != 0;
            boolean lycEq = (line & 0xFF) == (lyc & 0xFF) && (statEnable & 0x40) != 0;
            lineNow = hblank || vblank || oam || lycEq;
        }
        if (lineNow && !statIrqLine) {
            interruptRequest.accept(GameBoyConstants.INTERRUPT_STAT_BIT);
        }
        statIrqLine = lineNow;
    }

    private void renderLine(int y) {
        boolean windowEnabled = (lcdc & 0x20) != 0;
        int windowStartX = (wx & 0xFF) - 7;
        boolean windowUsed = false;
        int bgMapBase = (lcdc & 0x08) != 0 ? 0x1C00 : 0x1800;
        int windowMapBase = (lcdc & 0x40) != 0 ? 0x1C00 : 0x1800;
        boolean unsignedTiles = (lcdc & 0x10) != 0;
        boolean bgEnabled = (lcdc & 0x01) != 0;

        for (int x = 0; x < WIDTH; x++) {
            boolean useWindow = windowEnabled
                    && (y & 0xFF) >= (wy & 0xFF)
                    && x >= windowStartX;
            int mapX;
            int mapY;
            int mapBase;
            if (useWindow) {
                windowUsed = true;
                mapX = (x - windowStartX) & 0xFF;
                mapY = windowLine & 0xFF;
                mapBase = windowMapBase;
            } else {
                mapX = (x + (scx & 0xFF)) & 0xFF;
                mapY = (y + (scy & 0xFF)) & 0xFF;
                mapBase = bgMapBase;
            }
            int tileIndex = vram[mapBase + ((mapY >>> 3) * 32) + (mapX >>> 3)] & 0xFF;
            int tileAddress;
            if (unsignedTiles) {
                tileAddress = tileIndex * 16;
            } else {
                int signedIndex = (tileIndex & 0x80) != 0 ? tileIndex - 256 : tileIndex;
                tileAddress = 0x1000 + signedIndex * 16;
            }
            int row = mapY & 7;
            int lo = vram[tileAddress + row * 2] & 0xFF;
            int hi = vram[tileAddress + row * 2 + 1] & 0xFF;
            int bit = 7 - (mapX & 7);
            int raw = ((lo >>> bit) & 1) | (((hi >>> bit) & 1) << 1);
            if (!bgEnabled) {
                raw = 0;
            }
            bgIndices[x] = raw;
            int shade = bgEnabled ? ((bgp >>> (raw * 2)) & 3) : 0;
            framebufferIndices[y * WIDTH + x] = (byte) shade;
            framebufferArgb[y * WIDTH + x] = PALETTE[shade];
        }
        if (windowUsed) {
            windowLine++;
        }

        if ((lcdc & 0x02) != 0) {
            renderSprites(y, bgEnabled);
        }
    }

    private void renderSprites(int y, boolean bgEnabled) {
        int height = (lcdc & 0x04) != 0 ? 16 : 8;
        int count = 0;
        for (int i = 0; i < 40 && count < 10; i++) {
            int base = i * 4;
            int oamY = oam[base] & 0xFF;
            int spriteTop = oamY - 16;
            if (y < spriteTop || y >= spriteTop + height) {
                continue;
            }
            spriteY[count] = spriteTop;
            spriteX[count] = (oam[base + 1] & 0xFF) - 8;
            spriteTile[count] = oam[base + 2] & 0xFF;
            spriteAttr[count] = oam[base + 3] & 0xFF;
            spriteOamIndex[count] = i;
            count++;
        }
        if (count == 0) {
            return;
        }
        // Устойчивая сортировка по X: при равных X приоритет у более
        // раннего спрайта в OAM.
        for (int i = 1; i < count; i++) {
            int keyX = spriteX[i];
            int keyY = spriteY[i];
            int keyTile = spriteTile[i];
            int keyAttr = spriteAttr[i];
            int keyOam = spriteOamIndex[i];
            int j = i - 1;
            while (j >= 0 && spriteX[j] > keyX) {
                spriteX[j + 1] = spriteX[j];
                spriteY[j + 1] = spriteY[j];
                spriteTile[j + 1] = spriteTile[j];
                spriteAttr[j + 1] = spriteAttr[j];
                spriteOamIndex[j + 1] = spriteOamIndex[j];
                j--;
            }
            spriteX[j + 1] = keyX;
            spriteY[j + 1] = keyY;
            spriteTile[j + 1] = keyTile;
            spriteAttr[j + 1] = keyAttr;
            spriteOamIndex[j + 1] = keyOam;
        }

        int rowOffset = y * WIDTH;
        for (int x = 0; x < WIDTH; x++) {
            for (int s = 0; s < count; s++) {
                int left = spriteX[s];
                if (x < left || x >= left + 8) {
                    continue;
                }
                int localX = x - left;
                int localY = y - spriteY[s];
                int attr = spriteAttr[s];
                if ((attr & 0x20) != 0) {
                    localX = 7 - localX;
                }
                if ((attr & 0x40) != 0) {
                    localY = height - 1 - localY;
                }
                int tile = spriteTile[s];
                if (height == 16) {
                    tile = (tile & 0xFE) | (localY >= 8 ? 1 : 0);
                    localY &= 7;
                }
                int address = tile * 16 + localY * 2;
                int lo = vram[address] & 0xFF;
                int hi = vram[address + 1] & 0xFF;
                int bit = 7 - localX;
                int raw = ((lo >>> bit) & 1) | (((hi >>> bit) & 1) << 1);
                if (raw == 0) {
                    continue;
                }
                boolean behind = (attr & 0x80) != 0;
                if (behind && bgEnabled && bgIndices[x] != 0) {
                    break;
                }
                int palette = (attr & 0x10) != 0 ? obp1 : obp0;
                int shade = (palette >>> (raw * 2)) & 3;
                framebufferIndices[rowOffset + x] = (byte) shade;
                framebufferArgb[rowOffset + x] = PALETTE[shade];
                break;
            }
        }
    }

    /**
     * Чтение VRAM процессором с учётом блокировки в режиме 3.
     */
    public int cpuReadVram(int index) {
        if (isVramBlocked() || index < 0 || index >= VRAM_SIZE) {
            return 0xFF;
        }
        return vram[index] & 0xFF;
    }

    public void cpuWriteVram(int index, int value) {
        if (isVramBlocked() || index < 0 || index >= VRAM_SIZE) {
            return;
        }
        vram[index] = (byte) (value & 0xFF);
    }

    private boolean isVramBlocked() {
        return (lcdc & 0x80) != 0 && mode == MODE_TRANSFER;
    }

    private boolean isOamBlocked() {
        return (lcdc & 0x80) != 0 && (mode == MODE_OAM || mode == MODE_TRANSFER);
    }

    public int cpuReadOam(int index) {
        if (isOamBlocked() || index < 0 || index >= OAM_SIZE) {
            return 0xFF;
        }
        return oam[index] & 0xFF;
    }

    public void cpuWriteOam(int index, int value) {
        if (isOamBlocked() || index < 0 || index >= OAM_SIZE) {
            return;
        }
        oam[index] = (byte) (value & 0xFF);
    }

    public void writeOamDirect(int index, int value) {
        if (index >= 0 && index < OAM_SIZE) {
            oam[index] = (byte) (value & 0xFF);
        }
    }

    public int readVramRaw(int index) {
        if (index < 0 || index >= VRAM_SIZE) {
            return 0xFF;
        }
        return vram[index] & 0xFF;
    }

    public void writeVramRaw(int index, int value) {
        if (index >= 0 && index < VRAM_SIZE) {
            vram[index] = (byte) (value & 0xFF);
        }
    }

    public int readOamRaw(int index) {
        if (index < 0 || index >= OAM_SIZE) {
            return 0xFF;
        }
        return oam[index] & 0xFF;
    }

    public int readRegister(int offset) {
        switch (offset) {
            case 0x00:
                return lcdc & 0xFF;
            case 0x01:
                return 0x80 | (statEnable & 0x78)
                        | ((line & 0xFF) == (lyc & 0xFF) ? 0x04 : 0)
                        | (((lcdc & 0x80) != 0 ? mode : 0) & 3);
            case 0x02:
                return scy & 0xFF;
            case 0x03:
                return scx & 0xFF;
            case 0x04:
                return line & 0xFF;
            case 0x05:
                return lyc & 0xFF;
            case 0x06:
                return dma & 0xFF;
            case 0x07:
                return bgp & 0xFF;
            case 0x08:
                return obp0 & 0xFF;
            case 0x09:
                return obp1 & 0xFF;
            case 0x0A:
                return wy & 0xFF;
            case 0x0B:
                return wx & 0xFF;
            default:
                return 0xFF;
        }
    }

    public void writeRegister(int offset, int value) {
        int v = value & 0xFF;
        switch (offset) {
            case 0x00:
                writeLcdc(v);
                break;
            case 0x01:
                statEnable = v & 0x78;
                updateStatIrq();
                break;
            case 0x02:
                scy = v;
                break;
            case 0x03:
                scx = v;
                break;
            case 0x04:
                break;
            case 0x05:
                lyc = v;
                updateStatIrq();
                break;
            case 0x06:
                setDma(v);
                break;
            case 0x07:
                bgp = v;
                break;
            case 0x08:
                obp0 = v;
                break;
            case 0x09:
                obp1 = v;
                break;
            case 0x0A:
                wy = v;
                break;
            case 0x0B:
                wx = v;
                break;
            default:
                break;
        }
    }

    private void writeLcdc(int value) {
        boolean wasOn = (lcdc & 0x80) != 0;
        boolean nowOn = (value & 0x80) != 0;
        lcdc = value;
        if (wasOn && !nowOn) {
            ly = 0;
            line = 0;
            dot = 0;
            mode = MODE_HBLANK;
            windowLine = 0;
            statIrqLine = false;
            clearFramebuffer();
        } else if (!wasOn && nowOn) {
            ly = 0;
            line = 0;
            dot = 0;
            mode = MODE_OAM;
            windowLine = 0;
            statIrqLine = false;
            updateStatIrq();
        }
    }

    public void setDma(int value) {
        dma = value & 0xFF;
    }

    public int lcdc() {
        return lcdc & 0xFF;
    }

    public int stat() {
        return readRegister(0x01);
    }

    public int scy() {
        return scy & 0xFF;
    }

    public int scx() {
        return scx & 0xFF;
    }

    public int ly() {
        return line & 0xFF;
    }

    public int lyc() {
        return lyc & 0xFF;
    }

    public int dma() {
        return dma & 0xFF;
    }

    public int bgp() {
        return bgp & 0xFF;
    }

    public int obp0() {
        return obp0 & 0xFF;
    }

    public int obp1() {
        return obp1 & 0xFF;
    }

    public int wy() {
        return wy & 0xFF;
    }

    public int wx() {
        return wx & 0xFF;
    }

    public int mode() {
        return mode;
    }

    public int dot() {
        return dot;
    }

    public int line() {
        return line;
    }

    public int frame() {
        return frame;
    }

    public int windowLine() {
        return windowLine;
    }

    public boolean lcdEnabled() {
        return (lcdc & 0x80) != 0;
    }

    public byte[] framebufferIndices() {
        return framebufferIndices.clone();
    }

    public int[] framebufferArgb() {
        return framebufferArgb.clone();
    }

    public byte[] vramSnapshot() {
        return vram.clone();
    }

    public byte[] oamSnapshot() {
        return oam.clone();
    }

    public byte[] vramArray() {
        return vram;
    }

    public byte[] oamArray() {
        return oam;
    }

    public void save(StateWriter writer) {
        writer.writeByte(lcdc);
        writer.writeByte(statEnable);
        writer.writeByte(scy);
        writer.writeByte(scx);
        writer.writeByte(ly);
        writer.writeByte(lyc);
        writer.writeByte(dma);
        writer.writeByte(bgp);
        writer.writeByte(obp0);
        writer.writeByte(obp1);
        writer.writeByte(wy);
        writer.writeByte(wx);
        writer.writeByte(mode);
        writer.writeShort(dot);
        writer.writeByte(line);
        writer.writeInt(frame);
        writer.writeByte(windowLine);
        writer.writeByte(statIrqLine ? 1 : 0);
        writer.writeBytes(vram);
        writer.writeBytes(oam);
        writer.writeBytes(framebufferIndices);
    }

    public void restore(StateReader reader) {
        lcdc = reader.readByte() & 0xFF;
        statEnable = reader.readByte() & 0x78;
        scy = reader.readByte() & 0xFF;
        scx = reader.readByte() & 0xFF;
        ly = reader.readByte() & 0xFF;
        lyc = reader.readByte() & 0xFF;
        dma = reader.readByte() & 0xFF;
        bgp = reader.readByte() & 0xFF;
        obp0 = reader.readByte() & 0xFF;
        obp1 = reader.readByte() & 0xFF;
        wy = reader.readByte() & 0xFF;
        wx = reader.readByte() & 0xFF;
        mode = reader.readByte() & 3;
        dot = reader.readShort() & 0xFFFF;
        line = reader.readByte() & 0xFF;
        ly = line;
        frame = reader.readInt();
        windowLine = reader.readByte() & 0xFF;
        statIrqLine = reader.readByte() != 0;
        byte[] savedVram = reader.readBytes();
        byte[] savedOam = reader.readBytes();
        byte[] savedFb = reader.readBytes();
        if (savedVram.length != VRAM_SIZE
                || savedOam.length != OAM_SIZE
                || savedFb.length != FRAMEBUFFER_SIZE) {
            throw new IllegalArgumentException("Invalid Game Boy PPU state sizes");
        }
        System.arraycopy(savedVram, 0, vram, 0, VRAM_SIZE);
        System.arraycopy(savedOam, 0, oam, 0, OAM_SIZE);
        System.arraycopy(savedFb, 0, framebufferIndices, 0, FRAMEBUFFER_SIZE);
        for (int i = 0; i < FRAMEBUFFER_SIZE; i++) {
            framebufferArgb[i] = PALETTE[framebufferIndices[i] & 3];
        }
    }
}
