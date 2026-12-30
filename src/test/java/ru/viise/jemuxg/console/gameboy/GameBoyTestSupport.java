package ru.viise.jemuxg.console.gameboy;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import ru.viise.jemuxg.api.storage.MediaKind;
import ru.viise.jemuxg.storage.media.ByteArrayMedia;

/**
 * Общие построители синтетических ROM и картриджей для тестов Game Boy.
 */
public final class GameBoyTestSupport {

    private GameBoyTestSupport() {
    }

    /**
     * Создаёт ROM указанного размера с заголовком и программой по адресу
     * {@code 0x0100} (точка входа после HLE-загрузки).
     */
    public static byte[] romWithProgram(int size, int mapperType, int ramCode,
            String title, byte[] program) {
        byte[] rom = new byte[size];
        writeHeader(rom, mapperType, ramCode, title);
        if (program != null) {
            System.arraycopy(program, 0, rom, 0x0100, Math.min(program.length, size - 0x0100));
        }
        return rom;
    }

    /**
     * Создаёт ROM из нескольких банков по 16 КБ; в каждом банке по
     * смещению {@code 0x3FFF} размещён номер банка, чтобы различать
     * переключение банков.
     */
    public static byte[] bankedRom(int bankCount, int mapperType, int ramCode,
            String title) {
        byte[] rom = new byte[bankCount * 0x4000];
        for (int bank = 0; bank < bankCount; bank++) {
            int base = bank * 0x4000;
            for (int i = 0; i < 0x4000; i++) {
                rom[base + i] = (byte) bank;
            }
            rom[base + 0x3FFF] = (byte) bank;
        }
        writeHeader(rom, mapperType, ramCode, title);
        return rom;
    }

    public static void writeHeader(byte[] rom, int mapperType, int ramCode, String title) {
        byte[] titleBytes = title.getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(titleBytes, 0, rom, 0x0134, Math.min(titleBytes.length, 16));
        rom[0x0147] = (byte) mapperType;
        rom[0x0148] = (byte) romSizeCode(rom.length);
        rom[0x0149] = (byte) ramCode;
    }

    private static int romSizeCode(int size) {
        return switch (size) {
            case 0x8000 -> 0;
            case 0x10000 -> 1;
            case 0x20000 -> 2;
            case 0x40000 -> 3;
            case 0x80000 -> 4;
            case 0x100000 -> 5;
            case 0x200000 -> 6;
            case 0x400000 -> 7;
            case 0x800000 -> 8;
            default -> 0;
        };
    }

    public static ByteArrayMedia cart(String name, byte[] rom) {
        return new ByteArrayMedia(name, MediaKind.CARTRIDGE, rom);
    }

    public static GameBoyMachine machine(byte[] cartRom) {
        GameBoyMachine machine = new GameBoyMachine();
        machine.insert(0, cart("test.gb", cartRom));
        return machine;
    }

    public static byte[] repeat(int value, int length) {
        byte[] result = new byte[length];
        Arrays.fill(result, (byte) value);
        return result;
    }
}
