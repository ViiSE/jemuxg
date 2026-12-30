package ru.viise.jemuxg.console.gameboy;

import java.util.Set;
import ru.viise.jemuxg.api.console.Console;
import ru.viise.jemuxg.api.console.ConsoleConfig;
import ru.viise.jemuxg.api.console.ConsoleInfo;
import ru.viise.jemuxg.api.console.ConsoleProvider;
import ru.viise.jemuxg.api.storage.MediaKind;

/**
 * Провайдер Game Boy (DMG). Регистрируется через META-INF/services.
 */
public final class GameBoyProvider implements ConsoleProvider {

    private static final ConsoleInfo INFO = new Info(
            "gameboy",
            "Nintendo Game Boy (DMG)",
            Set.of(MediaKind.CARTRIDGE));

    @Override
    public ConsoleInfo info() {
        return INFO;
    }

    @Override
    public Console create(ConsoleConfig config) {
        return new GameBoyConsole(INFO);
    }

    private record Info(String id, String name, Set<MediaKind> supportedMedia) implements ConsoleInfo {
    }
}
