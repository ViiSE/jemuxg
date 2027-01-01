package ru.viise.jemuxg.console.mastersystem;

import java.util.Arrays;
import ru.viise.jemuxg.api.storage.MediaKind;
import ru.viise.jemuxg.storage.media.ByteArrayMedia;

/**
 * Построители синтетических ROM для тестов Sega Master System.
 */
public final class MasterSystemTestSupport {

    private MasterSystemTestSupport() {
    }

    public static byte[] romWithProgram(int size, byte[] program) {
        byte[] rom = new byte[size];
        Arrays.fill(rom, (byte) 0xFF);
        System.arraycopy(program, 0, rom, 0, Math.min(program.length, size));
        return rom;
    }

    /**
     * ROM из нескольких 16-КБ банков, заполненных номером банка;
     * программа пишется в начало банка 0.
     */
    public static byte[] bankedRom(int banks, byte[] program) {
        byte[] rom = new byte[banks * 0x4000];
        for (int bank = 0; bank < banks; bank++) {
            Arrays.fill(rom, bank * 0x4000, (bank + 1) * 0x4000,
                    (byte) (bank & 0xFF));
        }
        if (program != null) {
            System.arraycopy(program, 0, rom, 0, Math.min(program.length, rom.length));
        }
        return rom;
    }

    public static ByteArrayMedia cart(String name, byte[] rom) {
        return new ByteArrayMedia(name, MediaKind.CARTRIDGE, rom);
    }

    public static MasterSystemMachine machine(byte[] rom) {
        MasterSystemMachine machine = new MasterSystemMachine();
        machine.insert(0, cart("test.sms", rom));
        return machine;
    }

    public static byte[] loopRom() {
        return romWithProgram(8192, new byte[]{(byte) 0x18, (byte) 0xFE});
    }
}
