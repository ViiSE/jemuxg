package ru.viise.jemuxg.console.gameboycolor.debug;

import ru.viise.jemuxg.hardware.cpu.lr35902.Lr35902Registers;

/**
 * Снимок состояния Game Boy Color для отладки.
 */
public record GameBoyColorDebugSnapshot(
        long frame,
        int width,
        int height,
        int[] framebufferArgb,
        byte[] framebufferIndices,
        byte[] wram,
        byte[] vram,
        byte[] vramBank1,
        byte[] oam,
        byte[] hram,
        byte[] cartRam,
        byte[] bgPalette,
        byte[] objPalette,
        Lr35902Registers registers,
        int ppuLcdc,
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
        String serialOutput,
        boolean doubleSpeed,
        int vbk,
        int svbk,
        int key1,
        boolean hdmaActive,
        int hdmaRemaining) {
}
