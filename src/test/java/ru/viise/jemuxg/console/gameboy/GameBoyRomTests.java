package ru.viise.jemuxg.console.gameboy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import ru.viise.jemuxg.api.storage.MediaKind;
import ru.viise.jemuxg.console.gameboy.debug.GameBoyDebugSnapshot;
import ru.viise.jemuxg.storage.media.FileMedia;

/**
 * Опциональные тесты на внешних ROM Game Boy.
 *
 * <p>Если каталог {@code gameboy-roms/tests} (или свойство
 * {@code -Djemuxg.gameboy.roms=<dir>}) не содержит ROM, тесты пропускаются.
 * Blargg cpu_instrs и instr_timing проверяются по серийному выводу; игры из
 * {@code gameboy-roms} прокручиваются несколько кадров без исключений.</p>
 */
public final class GameBoyRomTests {

    private static int checks;

    private GameBoyRomTests() {
    }

    public static void main(String[] args) throws Exception {
        Path testsDir = romsDir();
        if (testsDir == null) {
            System.out.println("Game Boy ROM tests skipped: no ROM directory supplied");
            return;
        }
        runBlargg(testsDir.resolve("cpu_instrs.gb"), "Passed all", 20_000);
        runBlargg(testsDir.resolve("instr_timing.gb"), "Passed", 2_000);
        runGames(testsDir.getParent());
        System.out.println("Game Boy ROM tests OK, checks=" + checks);
    }

    private static Path romsDir() {
        String property = System.getProperty("jemuxg.gameboy.roms");
        if (property != null && !property.isBlank()) {
            Path path = Path.of(property);
            if (Files.isDirectory(path)) {
                return path;
            }
        }
        Path local = Path.of("gameboy-roms", "tests");
        return Files.isDirectory(local) ? local : null;
    }

    private static void runBlargg(Path rom, String expected, int maxFrames) throws Exception {
        if (!Files.isRegularFile(rom)) {
            return;
        }
        GameBoyMachine machine = new GameBoyMachine();
        machine.insert(0, FileMedia.open(rom, MediaKind.CARTRIDGE));
        machine.connectAudio((samples, count) -> { });
        machine.reset();
        boolean passed = false;
        for (int i = 0; i < maxFrames; i++) {
            machine.runFrame();
            String serial = machine.debugSnapshot().serialOutput();
            if (serial.contains(expected)) {
                passed = true;
                break;
            }
            if (serial.contains("Failed") || serial.contains("Error")) {
                break;
            }
        }
        check(passed, rom.getFileName() + " reports \"" + expected + "\"");
    }

    private static void runGames(Path root) throws Exception {
        if (root == null || !Files.isDirectory(root)) {
            return;
        }
        List<Path> games;
        try (Stream<Path> stream = Files.list(root)) {
            games = stream.filter(path -> path.getFileName().toString().toLowerCase()
                            .endsWith(".gb"))
                    .filter(Files::isRegularFile)
                    .limit(5)
                    .toList();
        }
        for (Path game : games) {
            GameBoyMachine machine = new GameBoyMachine();
            FileMedia media = FileMedia.open(game, MediaKind.CARTRIDGE);
            try {
                machine.insert(0, media);
                machine.connectAudio((samples, count) -> { });
                machine.reset();
                for (int i = 0; i < 120; i++) {
                    machine.runFrame();
                }
                GameBoyDebugSnapshot snapshot = machine.debugSnapshot();
                int different = 0;
                int[] pixels = snapshot.framebufferArgb();
                for (int i = 1; i < pixels.length; i++) {
                    if (pixels[i] != pixels[0]) {
                        different++;
                    }
                }
                check(snapshot.frame() == 120 && different > 100,
                        game.getFileName() + " renders a non-blank frame after 120 frames");
            } finally {
                media.close();
            }
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError("FAILED: " + message);
        }
        checks++;
        System.out.println("OK: " + message);
    }
}
