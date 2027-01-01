package ru.viise.jemuxg.hardware.video.vdp_sms;

import java.util.Arrays;
import ru.viise.jemuxg.api.Stateful;
import ru.viise.jemuxg.api.debug.StateReader;
import ru.viise.jemuxg.api.debug.StateWriter;

/**
 * VDP Sega Master System (315-5124) в режиме Mode 4.
 *
 * <p>16 КБ VRAM, 32 байта CRAM (2 палитры по 16 цветов, формат --BBGGRR),
 * регистры R0-R10, name table 32x28, 4bpp тайлы, до 64 спрайтов
 * (8 на строку), VBlank и line IRQ.</p>
 */
public final class SmsVdp implements Stateful {

    public static final int WIDTH = 256;
    public static final int HEIGHT = 192;
    public static final int VRAM_SIZE = 16 * 1024;
    public static final int CRAM_SIZE = 32;
    public static final int DOTS_PER_LINE = 342;
    public static final int REGISTER_COUNT = 11;

    public static final int STATUS_VBLANK = 0x80;
    public static final int STATUS_LINE = 0x40;
    public static final int STATUS_COLLISION = 0x20;
    public static final int STATUS_OVERFLOW = 0x10;

    private static final int STATE_MAGIC = 0x534D5356;
    private static final int STATE_VERSION = 1;

    private final byte[] vram = new byte[VRAM_SIZE];
    private final byte[] cram = new byte[CRAM_SIZE];
    private final int[] cramArgb = new int[CRAM_SIZE];
    private final int[] registers = new int[REGISTER_COUNT];
    private final byte[] framebufferIndices = new byte[WIDTH * HEIGHT];
    private final int[] framebufferArgb = new int[WIDTH * HEIGHT];

    private int status;
    private boolean irq;
    private int latchValue;
    private boolean latchStage;
    private int currentAddress;
    private int accessMode; // 0=vram read, 1=vram write, 2=cram write
    private int readBuffer;
    private int line;
    private int dot;
    private int frame;
    private int lineCounter;
    private int spritePixel = -1;

    public SmsVdp() {
        reset();
    }

    public void reset() {
        Arrays.fill(vram, (byte) 0);
        Arrays.fill(cram, (byte) 0);
        Arrays.fill(registers, 0);
        Arrays.fill(framebufferIndices, (byte) 0);
        for (int i = 0; i < CRAM_SIZE; i++) {
            cramArgb[i] = colorToArgb(0);
        }
        Arrays.fill(framebufferArgb, cramArgb[0]);
        status = 0;
        irq = false;
        latchValue = 0;
        latchStage = false;
        currentAddress = 0;
        accessMode = 1;
        readBuffer = 0;
        line = 0;
        dot = 0;
        frame = 0;
        lineCounter = 0;
        spritePixel = -1;
    }

    public static int colorToArgb(int value) {
        int r = value & 0x03;
        int g = (value >>> 2) & 0x03;
        int b = (value >>> 4) & 0x03;
        int rr = r * 85;
        int gg = g * 85;
        int bb = b * 85;
        return 0xFF000000 | (rr << 16) | (gg << 8) | bb;
    }

    public void beginFrame() {
        status &= ~(STATUS_COLLISION | STATUS_OVERFLOW);
        line = 0;
        dot = 0;
        lineCounter = registers[10] & 0xFF;
    }

    public void beginLine(int scanline) {
        this.line = scanline;
        this.dot = 0;
        if (scanline < HEIGHT) {
            renderLine(scanline);
        }
        if (scanline == HEIGHT) {
            status |= STATUS_VBLANK;
            if ((registers[1] & 0x20) != 0) {
                irq = true;
            }
        }
        if (scanline <= HEIGHT) {
            lineCounter--;
            if (lineCounter < 0) {
                lineCounter = registers[10] & 0xFF;
                if ((registers[0] & 0x10) != 0) {
                    status |= STATUS_LINE;
                    irq = true;
                }
            }
        } else {
            lineCounter = registers[10] & 0xFF;
        }
    }

    public void advanceDots(int dots) {
        if (dots < 0) {
            throw new IllegalArgumentException("dots must be non-negative: " + dots);
        }
        dot = (dot + dots) % DOTS_PER_LINE;
    }

    public void endFrame() {
        frame++;
    }

    public void writeData(int value) {
        value &= 0xFF;
        latchStage = false;
        if (accessMode == 2) {
            int index = currentAddress & (CRAM_SIZE - 1);
            cram[index] = (byte) (value & 0x3F);
            cramArgb[index] = colorToArgb(value & 0x3F);
        } else {
            vram[currentAddress & (VRAM_SIZE - 1)] = (byte) value;
        }
        readBuffer = value;
        currentAddress = (currentAddress + 1) & 0x3FFF;
    }

    public int readData() {
        latchStage = false;
        if (accessMode == 2) {
            return 0xFF;
        }
        int result = readBuffer & 0xFF;
        readBuffer = vram[currentAddress & (VRAM_SIZE - 1)] & 0xFF;
        currentAddress = (currentAddress + 1) & 0x3FFF;
        return result;
    }

    public void writeControl(int value) {
        value &= 0xFF;
        if (!latchStage) {
            latchValue = value;
            latchStage = true;
            return;
        }
        latchStage = false;
        if ((value & 0x80) != 0) {
            if ((value & 0x40) != 0) {
                currentAddress = (latchValue | ((value & 0x3F) << 8)) & 0x3FFF;
                accessMode = 2;
            } else {
                int reg = value & 0x0F;
                if (reg < REGISTER_COUNT) {
                    registers[reg] = latchValue & 0xFF;
                    if (reg == 10) {
                        lineCounter = registers[10] & 0xFF;
                    }
                }
            }
        } else {
            currentAddress = (latchValue | ((value & 0x3F) << 8)) & 0x3FFF;
            if ((value & 0x40) != 0) {
                accessMode = 1;
            } else {
                accessMode = 0;
                readBuffer = vram[currentAddress & (VRAM_SIZE - 1)] & 0xFF;
                currentAddress = (currentAddress + 1) & 0x3FFF;
            }
        }
    }

    public int readStatus() {
        int result = status;
        status &= ~0xF0;
        latchStage = false;
        irq = false;
        return result;
    }

    public boolean irq() {
        return irq;
    }

    public int status() {
        return status;
    }

    public int register(int index) {
        if (index < 0 || index >= REGISTER_COUNT) {
            return 0;
        }
        return registers[index] & 0xFF;
    }

    public void setRegister(int index, int value) {
        if (index >= 0 && index < REGISTER_COUNT) {
            registers[index] = value & 0xFF;
        }
    }

    public boolean displayEnabled() {
        return (registers[1] & 0x40) != 0;
    }

    public boolean mode4() {
        return (registers[0] & 0x04) != 0;
    }

    public boolean leftColumnBlank() {
        return (registers[0] & 0x20) != 0;
    }

    public int mode() {
        return mode4() ? 4 : 0;
    }

    public int line() {
        return line;
    }

    public int dot() {
        return dot;
    }

    public int frame() {
        return frame;
    }

    public int vCounter() {
        return line & 0xFF;
    }

    public int hCounter() {
        return ((dot * 256) / DOTS_PER_LINE) & 0xFF;
    }

    public int cramValue(int index) {
        return cram[index & 31] & 0x3F;
    }

    public int vramValue(int address) {
        return vram[address & (VRAM_SIZE - 1)] & 0xFF;
    }

    public void setVram(int address, int value) {
        vram[address & (VRAM_SIZE - 1)] = (byte) (value & 0xFF);
    }

    public void setCram(int index, int value) {
        int i = index & 31;
        cram[i] = (byte) (value & 0x3F);
        cramArgb[i] = colorToArgb(value & 0x3F);
    }

    public byte[] vramSnapshot() {
        return vram.clone();
    }

    public byte[] cramSnapshot() {
        return cram.clone();
    }

    public int[] framebufferArgb() {
        return framebufferArgb.clone();
    }

    public byte[] framebufferIndices() {
        return framebufferIndices.clone();
    }

    private int nameBase() {
        return (registers[2] & 0x0E) << 10;
    }

    private int patternBase() {
        // В Modе 4 фоновая таблица шаблонов всегда начинается с $0000;
        // младшие биты R4 на SMS1 являются маской битпланов 2-3.
        return 0;
    }

    private int spriteAttributeBase() {
        return (registers[5] & 0x7E) << 7;
    }

    private int spritePatternBase() {
        return (registers[6] & 0x04) << 11;
    }

    private int backdropIndex() {
        return 16 + (registers[7] & 0x0F);
    }

    private int tileColor(int patternAddress, int localX, int localY) {
        int rowAddress = patternAddress + localY * 4;
        int color = 0;
        for (int plane = 0; plane < 4; plane++) {
            int value = vram[(rowAddress + plane) & (VRAM_SIZE - 1)] & 0xFF;
            int bit = (value >>> (7 - localX)) & 1;
            color |= bit << plane;
        }
        return color;
    }

    private void renderLine(int y) {
        int rowOffset = y * WIDTH;
        int backdrop = backdropIndex();
        if (!displayEnabled()) {
            for (int x = 0; x < WIDTH; x++) {
                framebufferIndices[rowOffset + x] = (byte) backdrop;
                framebufferArgb[rowOffset + x] = cramArgb[backdrop];
            }
            return;
        }
        int[] bgIndices = new int[WIDTH];
        boolean[] bgPriority = new boolean[WIDTH];
        int scrollX = registers[8] & 0xFF;
        int scrollY = registers[9] & 0xFF;
        int nameBase = nameBase();
        int patternBase = patternBase();
        boolean leftBlank = (registers[0] & 0x20) != 0;
        boolean lockTop = (registers[0] & 0x40) != 0;
        boolean lockRight = (registers[0] & 0x80) != 0;

        for (int x = 0; x < WIDTH; x++) {
            if (leftBlank && x < 8) {
                bgIndices[x] = backdrop;
                bgPriority[x] = false;
                continue;
            }
            int sx = scrollX;
            if (lockTop && y < 16) {
                sx = 0;
            }
            int sy = scrollY;
            if (lockRight && x >= 248) {
                sy = 0;
            }
            // Горизонтальный scroll вычитается (Sega-конвенция R8),
            // вертикальный — прибавляется (R9).
            int worldX = (x - sx) & 0xFF;
            int worldY = (y + sy) % 224;
            if (worldY < 0) {
                worldY += 224;
            }
            int tileColumn = worldX >>> 3;
            int tileRow = worldY >>> 3;
            int entryAddress = (nameBase + ((tileRow & 31) * 32 + tileColumn) * 2) & 0x3FFF;
            int entry = (vram[entryAddress] & 0xFF)
                    | ((vram[(entryAddress + 1) & 0x3FFF] & 0xFF) << 8);
            int tileIndex = entry & 0x1FF;
            boolean flipX = (entry & 0x0200) != 0;
            boolean flipY = (entry & 0x0400) != 0;
            int palette = (entry & 0x0800) != 0 ? 1 : 0;
            boolean priority = (entry & 0x1000) != 0;
            int localX = worldX & 7;
            int localY = worldY & 7;
            if (flipX) {
                localX = 7 - localX;
            }
            if (flipY) {
                localY = 7 - localY;
            }
            int color = tileColor(patternBase + tileIndex * 32, localX, localY);
            int colorIndex = palette * 16 + color;
            bgIndices[x] = colorIndex;
            bgPriority[x] = priority && color != 0;
        }

        int[] spriteLine = new int[WIDTH];
        Arrays.fill(spriteLine, -1);
        int satBase = spriteAttributeBase();
        int spritePatternBase = spritePatternBase();
        int height = (registers[1] & 0x02) != 0 ? 16 : 8;
        boolean zoom = (registers[1] & 0x01) != 0;
        int heightPixels = zoom ? height * 2 : height;
        boolean spriteShift = (registers[0] & 0x08) != 0;
        int spriteCount = 0;
        int[] spriteTops = new int[8];
        int[] spriteXs = new int[8];
        int[] spriteTiles = new int[8];

        for (int i = 0; i < 64; i++) {
            int yByte = vram[(satBase + i) & 0x3FFF] & 0xFF;
            if (yByte == 0xD0) {
                break;
            }
            int top = (yByte + 1) & 0xFF;
            if (top >= 0xE0) {
                top -= 0x100;
            }
            if (y < top || y >= top + heightPixels) {
                continue;
            }
            if (spriteCount >= 8) {
                status |= STATUS_OVERFLOW;
                break;
            }
            int xByte = vram[(satBase + 0x80 + i * 2) & 0x3FFF] & 0xFF;
            int tile = vram[(satBase + 0x80 + i * 2 + 1) & 0x3FFF] & 0xFF;
            if (spriteShift) {
                xByte -= 8;
            }
            spriteTops[spriteCount] = top;
            spriteXs[spriteCount] = xByte;
            spriteTiles[spriteCount] = tile;
            spriteCount++;
        }
        for (int s = 0; s < spriteCount; s++) {
            int top = spriteTops[s];
            int xBase = spriteXs[s];
            int tile = spriteTiles[s];
            int localY = y - top;
            if (zoom) {
                localY /= 2;
            }
            if (height == 16) {
                tile = (tile & 0xFE) | ((localY >= 8) ? 1 : 0);
                localY &= 7;
            }
            int patternAddress = spritePatternBase + tile * 32;
            int widthPixels = zoom ? 16 : 8;
            for (int px = 0; px < widthPixels; px++) {
                int screenX = xBase + px;
                if (screenX < 0 || screenX >= WIDTH) {
                    continue;
                }
                int localX = zoom ? (px / 2) : px;
                int color = tileColor(patternAddress, localX, localY);
                if (color == 0) {
                    continue;
                }
                if (spriteLine[screenX] != -1) {
                    status |= STATUS_COLLISION;
                } else {
                    spriteLine[screenX] = 16 + color;
                }
            }
        }

        for (int x = 0; x < WIDTH; x++) {
            int index;
            if (leftBlank && x < 8) {
                index = backdrop;
            } else if (spriteLine[x] != -1 && !bgPriority[x]) {
                index = spriteLine[x];
            } else {
                index = bgIndices[x];
            }
            framebufferIndices[rowOffset + x] = (byte) index;
            framebufferArgb[rowOffset + x] = cramArgb[index & 31];
        }
    }

    @Override
    public void save(StateWriter writer) {
        writer.writeInt(STATE_MAGIC);
        writer.writeByte(STATE_VERSION);
        writer.writeBytes(vram);
        writer.writeBytes(cram);
        for (int value : registers) {
            writer.writeByte(value);
        }
        writer.writeByte(status);
        writer.writeByte(irq ? 1 : 0);
        writer.writeByte(latchValue);
        writer.writeByte(latchStage ? 1 : 0);
        writer.writeInt(currentAddress);
        writer.writeInt(accessMode);
        writer.writeInt(readBuffer);
        writer.writeInt(line);
        writer.writeInt(dot);
        writer.writeInt(frame);
        writer.writeInt(lineCounter);
        writer.writeBytes(framebufferIndices);
        writer.writeInt(framebufferArgb.length);
        for (int pixel : framebufferArgb) {
            writer.writeInt(pixel);
        }
    }

    @Override
    public void restore(StateReader reader) {
        if (reader.readInt() != STATE_MAGIC) {
            throw new IllegalArgumentException("not an SMS VDP save state");
        }
        int version = reader.readByte();
        if (version != STATE_VERSION) {
            throw new IllegalArgumentException(
                    "unsupported SMS VDP save state version: " + version);
        }
        byte[] savedVram = reader.readBytes();
        byte[] savedCram = reader.readBytes();
        if (savedVram.length != VRAM_SIZE || savedCram.length != CRAM_SIZE) {
            throw new IllegalArgumentException("SMS VDP memory size mismatch");
        }
        System.arraycopy(savedVram, 0, vram, 0, VRAM_SIZE);
        System.arraycopy(savedCram, 0, cram, 0, CRAM_SIZE);
        for (int i = 0; i < CRAM_SIZE; i++) {
            cramArgb[i] = colorToArgb(cram[i] & 0x3F);
        }
        for (int i = 0; i < REGISTER_COUNT; i++) {
            registers[i] = reader.readByte() & 0xFF;
        }
        status = reader.readByte() & 0xFF;
        irq = reader.readByte() != 0;
        latchValue = reader.readByte() & 0xFF;
        latchStage = reader.readByte() != 0;
        currentAddress = reader.readInt() & 0x3FFF;
        accessMode = reader.readInt();
        readBuffer = reader.readInt() & 0xFF;
        line = reader.readInt();
        dot = reader.readInt();
        frame = reader.readInt();
        lineCounter = reader.readInt();
        byte[] savedFrame = reader.readBytes();
        if (savedFrame.length != framebufferIndices.length) {
            throw new IllegalArgumentException("SMS VDP framebuffer size mismatch");
        }
        System.arraycopy(savedFrame, 0, framebufferIndices, 0,
                framebufferIndices.length);
        int argbLength = reader.readInt();
        if (argbLength != framebufferArgb.length) {
            throw new IllegalArgumentException("SMS VDP ARGB framebuffer size mismatch");
        }
        for (int i = 0; i < framebufferArgb.length; i++) {
            framebufferArgb[i] = reader.readInt();
        }
    }
}
