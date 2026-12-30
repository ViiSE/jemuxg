package ru.viise.jemuxg.console.gameboycolor;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import ru.viise.jemuxg.api.storage.MediaKind;
import ru.viise.jemuxg.console.gameboycolor.debug.GameBoyColorDebugSnapshot;
import ru.viise.jemuxg.storage.media.FileMedia;

/**
 * Опциональные тесты на реальных ROM Game Boy Color из {@code gbc-roms}.
 */
public final class GameBoyColorRomTests {

    private static int checks;

    private GameBoyColorRomTests() {
    }

    public static void main(String[] args) throws Exception {
        Path dir = Path.of("gbc-roms");
        if (!Files.isDirectory(dir)) {
            String prop = System.getProperty("jemuxg.gbc.roms");
            if (prop != null && !prop.isBlank() && Files.isDirectory(Path.of(prop))) {
                dir = Path.of(prop);
            } else {
                System.out.println("Game Boy Color ROM tests skipped: no gbc-roms directory");
                return;
            }
        }
        Path biosPath = Path.of("bios", "cgb_boot.bin");
        if (!Files.isRegularFile(biosPath)) {
            System.out.println("Game Boy Color ROM tests skipped: no bios/cgb_boot.bin");
            return;
        }
        List<Path> roms;
        try (Stream<Path> stream = Files.list(dir)) {
            roms = stream.filter(p -> p.getFileName().toString().toLowerCase().endsWith(".gbc"))
                    .filter(Files::isRegularFile).sorted().toList();
        }
        for (Path rom : roms) {
            run(rom, biosPath);
        }
        System.out.println("Game Boy Color ROM tests OK, checks=" + checks);
    }

    private static void run(Path rom, Path biosPath) throws Exception {
        GameBoyColorMachine machine = new GameBoyColorMachine();
        FileMedia cart = FileMedia.open(rom, MediaKind.CARTRIDGE);
        FileMedia bios = FileMedia.open(biosPath, MediaKind.CARTRIDGE);
        try {
            machine.insert(0, cart);
            machine.insert(1, bios);
            machine.connectAudio((samples, count) -> { });
            machine.reset();
            String name = rom.getFileName().toString().toLowerCase();
            int frames = name.contains("pokemon") ? 600 : 320;
            for (int i = 0; i < frames; i++) {
                machine.runFrame();
            }
            GameBoyColorDebugSnapshot snapshot = machine.debugSnapshot();
            Set<Integer> colors = new HashSet<>();
            for (int pixel : snapshot.framebufferArgb()) {
                colors.add(pixel & 0xFFFFFF);
            }
            check(snapshot.frame() >= frames - 3 && colors.size() >= 2,
                    rom.getFileName() + " boots and renders a color frame");
            check(!"none".equals(snapshot.biosName()) && snapshot.biosSize() == 2304
                            && !machine.bus().bootRomActive(),
                    rom.getFileName() + " completes CGB boot ROM boot");
        } finally {
            cart.close();
            bios.close();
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
