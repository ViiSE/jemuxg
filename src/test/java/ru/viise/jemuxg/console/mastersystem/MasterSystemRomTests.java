package ru.viise.jemuxg.console.mastersystem;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import ru.viise.jemuxg.api.storage.MediaKind;
import ru.viise.jemuxg.console.mastersystem.debug.MasterSystemDebugSnapshot;
import ru.viise.jemuxg.storage.media.FileMedia;

/**
 * Опциональные smoke-тесты на реальных ROM Sega Master System.
 */
public final class MasterSystemRomTests {

    private static int checks;

    private MasterSystemRomTests() {
    }

    public static void main(String[] args) throws Exception {
        Path dir = Path.of("sms-roms");
        if (!Files.isDirectory(dir)) {
            String prop = System.getProperty("jemuxg.sms.roms");
            if (prop != null && !prop.isBlank() && Files.isDirectory(Path.of(prop))) {
                dir = Path.of(prop);
            } else {
                System.out.println("Master System ROM tests skipped: no sms-roms directory");
                return;
            }
        }
        Path bios = findBios();
        List<Path> roms;
        try (Stream<Path> stream = Files.list(dir)) {
            roms = stream.filter(p -> p.getFileName().toString().toLowerCase().endsWith(".sms"))
                    .filter(Files::isRegularFile).sorted().toList();
        }
        for (Path rom : roms) {
            run(rom, bios, 300);
        }
        Path test = dir.resolve("tests").resolve("SMSTestSuite.sms");
        if (Files.isRegularFile(test)) {
            run(test, bios, 320);
        }
        System.out.println("Master System ROM tests OK, checks=" + checks);
    }

    private static Path findBios() throws Exception {
        Path biosDir = Path.of("bios");
        if (!Files.isDirectory(biosDir)) {
            return null;
        }
        try (Stream<Path> stream = Files.list(biosDir)) {
            return stream.filter(p -> p.getFileName().toString().toLowerCase().endsWith(".sms"))
                    .filter(Files::isRegularFile)
                    .filter(p -> {
                        try {
                            return Files.size(p) == 8192;
                        } catch (Exception e) {
                            return false;
                        }
                    })
                    .sorted().findFirst().orElse(null);
        }
    }

    private static void run(Path rom, Path biosPath, int frames) throws Exception {
        MasterSystemMachine machine = new MasterSystemMachine();
        FileMedia cart = FileMedia.open(rom, MediaKind.CARTRIDGE);
        FileMedia bios = biosPath == null ? null
                : FileMedia.open(biosPath, MediaKind.CARTRIDGE);
        try {
            machine.insert(0, cart);
            if (bios != null) {
                machine.insert(1, bios);
            }
            machine.connectAudio((samples, count) -> { });
            machine.reset();
            for (int i = 0; i < frames; i++) {
                machine.runFrame();
            }
            MasterSystemDebugSnapshot s = machine.debugSnapshot();
            Set<Integer> colors = new HashSet<>();
            for (int pixel : s.framebufferArgb()) {
                colors.add(pixel & 0xFFFFFF);
            }
            check(s.vdpMode() == 4 && colors.size() >= 3,
                    rom.getFileName() + " runs in Mode 4 and renders graphics");
            check(s.frame() >= frames - 2,
                    rom.getFileName() + " advances frames");
        } finally {
            cart.close();
            if (bios != null) {
                bios.close();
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
