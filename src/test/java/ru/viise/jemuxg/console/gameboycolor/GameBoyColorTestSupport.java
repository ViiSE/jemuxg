package ru.viise.jemuxg.console.gameboycolor;

import ru.viise.jemuxg.api.storage.MediaKind;
import ru.viise.jemuxg.console.gameboy.GameBoyTestSupport;
import ru.viise.jemuxg.storage.media.ByteArrayMedia;

/**
 * Общие построители CGB-картриджей для тестов.
 */
public final class GameBoyColorTestSupport {

    private GameBoyColorTestSupport() {
    }

    public static byte[] cart(byte[] rom) {
        return rom;
    }

    public static byte[] romWithProgram(int size, int mapperType, int ramCode,
            String title, byte[] program) {
        return GameBoyTestSupport.romWithProgram(size, mapperType, ramCode, title, program);
    }

    public static byte[] bankedRom(int bankCount, int mapperType, int ramCode,
            String title) {
        return GameBoyTestSupport.bankedRom(bankCount, mapperType, ramCode, title);
    }

    public static ByteArrayMedia media(String name, byte[] rom) {
        return new ByteArrayMedia(name, MediaKind.CARTRIDGE, rom);
    }

    public static GameBoyColorMachine machine(byte[] rom) {
        GameBoyColorMachine machine = new GameBoyColorMachine();
        machine.insert(0, media("test.gbc", rom));
        return machine;
    }
}
