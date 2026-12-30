package ru.viise.jemuxg.console.gameboy.debug;

import java.util.Objects;
import ru.viise.jemuxg.console.gameboy.GameBoyConstants;
import ru.viise.jemuxg.hardware.cpu.lr35902.Lr35902Registers;

/**
 * Снимок состояния Game Boy для отладки и тестов.
 */
public record GameBoyDebugSnapshot(
        long frame,
        int width,
        int height,
        int[] framebufferArgb,
        byte[] framebufferIndices,
        byte[] wram,
        byte[] vram,
        byte[] oam,
        byte[] hram,
        byte[] cartRam,
        Lr35902Registers registers,
        int ppuLcdc,
        int ppuBgp,
        int ppuObp0,
        int ppuObp1,
        int ppuStat,
        int ppuMode,
        int ppuLine,
        int ppuDot,
        long ppuFrame,
        int timerDiv,
        int timerTima,
        int timerTma,
        int timerTac,
        int[] apuRegisters,
        int[] waveRam,
        int interruptFlag,
        int interruptEnable,
        boolean cartridgePresent,
        String cartridgeName,
        long cartridgeSize,
        String cartridgeTitle,
        int mapperType,
        boolean biosPresent,
        String biosName,
        long biosSize,
        String serialOutput) {

    public GameBoyDebugSnapshot {
        if (frame < 0) {
            throw new IllegalArgumentException("frame must be non-negative: " + frame);
        }
        if (width != GameBoyConstants.VISIBLE_WIDTH
                || height != GameBoyConstants.VISIBLE_HEIGHT) {
            throw new IllegalArgumentException(
                    "invalid Game Boy frame size: " + width + "x" + height);
        }
        Objects.requireNonNull(framebufferArgb, "framebufferArgb");
        Objects.requireNonNull(framebufferIndices, "framebufferIndices");
        if (framebufferArgb.length != width * height) {
            throw new IllegalArgumentException("ARGB frame size mismatch");
        }
        if (framebufferIndices.length != width * height) {
            throw new IllegalArgumentException("index frame size mismatch");
        }
        Objects.requireNonNull(wram, "wram");
        if (wram.length != GameBoyConstants.WRAM_SIZE) {
            throw new IllegalArgumentException("WRAM must be 8 KB");
        }
        Objects.requireNonNull(vram, "vram");
        if (vram.length != GameBoyConstants.VRAM_SIZE) {
            throw new IllegalArgumentException("VRAM must be 8 KB");
        }
        Objects.requireNonNull(oam, "oam");
        if (oam.length != GameBoyConstants.OAM_SIZE) {
            throw new IllegalArgumentException("OAM must be 160 bytes");
        }
        Objects.requireNonNull(hram, "hram");
        if (hram.length != GameBoyConstants.HRAM_SIZE) {
            throw new IllegalArgumentException("HRAM must be 127 bytes");
        }
        Objects.requireNonNull(cartRam, "cartRam");
        Objects.requireNonNull(registers, "registers");
        if (ppuLine < 0 || ppuLine >= GameBoyConstants.LINES) {
            throw new IllegalArgumentException("invalid PPU line: " + ppuLine);
        }
        if (ppuDot < 0 || ppuDot >= GameBoyConstants.DOTS_PER_LINE) {
            throw new IllegalArgumentException("invalid PPU dot: " + ppuDot);
        }
        Objects.requireNonNull(apuRegisters, "apuRegisters");
        if (apuRegisters.length != 0x30) {
            throw new IllegalArgumentException("APU registers must be 0x30 bytes");
        }
        Objects.requireNonNull(waveRam, "waveRam");
        if (waveRam.length != 16) {
            throw new IllegalArgumentException("wave RAM must be 16 bytes");
        }
        Objects.requireNonNull(cartridgeName, "cartridgeName");
        Objects.requireNonNull(cartridgeTitle, "cartridgeTitle");
        Objects.requireNonNull(biosName, "biosName");
        Objects.requireNonNull(serialOutput, "serialOutput");
    }
}
