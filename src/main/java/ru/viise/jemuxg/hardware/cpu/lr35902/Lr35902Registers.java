package ru.viise.jemuxg.hardware.cpu.lr35902;

/**
 * Снимок регистров LR35902 для отладчика и тестов.
 */
public record Lr35902Registers(
        int a,
        int f,
        int b,
        int c,
        int d,
        int e,
        int h,
        int l,
        int sp,
        int pc,
        boolean ime,
        boolean halted,
        boolean haltBug) {

    public int af() {
        return ((a & 0xFF) << 8) | (f & 0xF0);
    }

    public int bc() {
        return ((b & 0xFF) << 8) | (c & 0xFF);
    }

    public int de() {
        return ((d & 0xFF) << 8) | (e & 0xFF);
    }

    public int hl() {
        return ((h & 0xFF) << 8) | (l & 0xFF);
    }
}
