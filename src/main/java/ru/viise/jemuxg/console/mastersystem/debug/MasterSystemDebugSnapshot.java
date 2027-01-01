package ru.viise.jemuxg.console.mastersystem.debug;

import ru.viise.jemuxg.console.sg1000.debug.Z80RegisterSnapshot;

/**
 * Снимок состояния Sega Master System для отладочного дампа.
 */
public record MasterSystemDebugSnapshot(
        long frame,
        int scanline,
        int dot,
        int width,
        int height,
        int[] framebufferArgb,
        byte[] framebufferIndices,
        byte[] ram,
        byte[] vram,
        byte[] cram,
        int[] vdpRegisters,
        int vdpStatus,
        int vdpMode,
        long vdpFrame,
        int[] psgRegisters,
        byte[] cartRam,
        int[] mapperRegisters,
        int memoryControl,
        int ioControl,
        Z80RegisterSnapshot registers,
        String cartridgeName,
        long cartridgeSize,
        String biosName,
        long biosSize) {
}
