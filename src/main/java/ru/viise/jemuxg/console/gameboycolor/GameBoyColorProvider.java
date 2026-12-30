package ru.viise.jemuxg.console.gameboycolor;

import java.util.Set;
import ru.viise.jemuxg.api.console.Console;
import ru.viise.jemuxg.api.console.ConsoleConfig;
import ru.viise.jemuxg.api.console.ConsoleInfo;
import ru.viise.jemuxg.api.console.ConsoleProvider;
import ru.viise.jemuxg.api.storage.MediaKind;

/**
 * Провайдер консоли Game Boy Color.
 */
public final class GameBoyColorProvider implements ConsoleProvider {

    private static final ConsoleInfo INFO = new Info(
            "gameboycolor",
            "Nintendo Game Boy Color",
            Set.of(MediaKind.CARTRIDGE));

    @Override
    public ConsoleInfo info() {
        return INFO;
    }

    @Override
    public Console create(ConsoleConfig config) {
        return new GameBoyColorConsole(INFO);
    }

    private record Info(String id, String name, Set<MediaKind> supportedMedia)
            implements ConsoleInfo {
    }
}
