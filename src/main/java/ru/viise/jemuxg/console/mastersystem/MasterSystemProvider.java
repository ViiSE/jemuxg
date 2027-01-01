package ru.viise.jemuxg.console.mastersystem;

import java.util.Set;
import ru.viise.jemuxg.api.console.Console;
import ru.viise.jemuxg.api.console.ConsoleConfig;
import ru.viise.jemuxg.api.console.ConsoleInfo;
import ru.viise.jemuxg.api.console.ConsoleProvider;
import ru.viise.jemuxg.api.storage.MediaKind;

/**
 * Провайдер консоли Sega Master System.
 */
public final class MasterSystemProvider implements ConsoleProvider {

    private static final ConsoleInfo INFO = new Info(
            "mastersystem",
            "Sega Master System",
            Set.of(MediaKind.CARTRIDGE));

    @Override
    public ConsoleInfo info() {
        return INFO;
    }

    @Override
    public Console create(ConsoleConfig config) {
        return new MasterSystemConsole(INFO);
    }

    private record Info(String id, String name, Set<MediaKind> supportedMedia)
            implements ConsoleInfo {
    }
}
