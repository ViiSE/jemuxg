package ru.viise.jemuxg.console.mastersystem.debug;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Objects;
import ru.viise.jemuxg.api.debug.ConsoleDebugger;
import ru.viise.jemuxg.api.debug.DebugSession;
import ru.viise.jemuxg.console.mastersystem.MasterSystemMachine;
import ru.viise.jemuxg.console.sg1000.debug.Z80RegisterSnapshot;

/**
 * Отладочный дамп Sega Master System.
 */
public final class MasterSystemDebugger implements ConsoleDebugger {

    private final MasterSystemMachine machine;

    public MasterSystemDebugger(MasterSystemMachine machine) {
        this.machine = Objects.requireNonNull(machine, "machine");
    }

    @Override
    public String consoleId() {
        return "mastersystem";
    }

    @Override
    public void capture(DebugSession session) throws IOException {
        MasterSystemDebugSnapshot s = machine.debugSnapshot();
        byte[] argb = argbBytes(s.framebufferArgb());
        byte[] idx = s.framebufferIndices().clone();
        byte[] ram = s.ram().clone();
        byte[] vram = s.vram().clone();
        byte[] cram = s.cram().clone();
        byte[] cartRam = s.cartRam().clone();

        session.writePng("screenshot.png", s.width(), s.height(), s.framebufferArgb());
        session.writeBytes("framebuffer.argb", argb);
        session.writeBytes("framebuffer.idx", idx);
        session.writeBytes("ram.bin", ram);
        session.writeBytes("vram.bin", vram);
        session.writeBytes("cram.bin", cram);
        session.writeBytes("cart-ram.bin", cartRam);
        session.writeText("registers.txt", registersText(s));
        session.writeText("hashes.txt", hashes(argb, idx, ram, vram, cram, cartRam));
        session.writeText("meta.json", meta(session, s));
    }

    private static byte[] argbBytes(int[] pixels) {
        ByteBuffer buffer = ByteBuffer.allocate(pixels.length * Integer.BYTES)
                .order(ByteOrder.LITTLE_ENDIAN);
        for (int pixel : pixels) {
            buffer.putInt(pixel);
        }
        return buffer.array();
    }

    private static String registersText(MasterSystemDebugSnapshot s) {
        Z80RegisterSnapshot r = s.registers();
        StringBuilder text = new StringBuilder(1200);
        text.append(String.format(
                "PC=%04X SP=%04X AF=%04X BC=%04X DE=%04X HL=%04X%n",
                r.pc(), r.sp(), r.af(), r.bc(), r.de(), r.hl()));
        text.append(String.format(
                "frame=%d scanline=%d dot=%d vdpMode=%d vdpStatus=%02X%n",
                s.frame(), s.scanline(), s.dot(), s.vdpMode(), s.vdpStatus()));
        text.append(String.format(
                "memoryControl=%02X ioControl=%02X%n",
                s.memoryControl(), s.ioControl()));
        text.append("VDP");
        for (int i = 0; i < s.vdpRegisters().length; i++) {
            text.append(String.format(" R%d=%02X", i, s.vdpRegisters()[i]));
        }
        text.append(System.lineSeparator()).append("PSG");
        for (int i = 0; i < s.psgRegisters().length; i++) {
            text.append(String.format(" R%d=%02X", i, s.psgRegisters()[i]));
        }
        text.append(System.lineSeparator());
        text.append(String.format("mapper=%02X %02X %02X %02X%n",
                s.mapperRegisters()[0], s.mapperRegisters()[1],
                s.mapperRegisters()[2], s.mapperRegisters()[3]));
        text.append(String.format("bios=%s size=%d%n", s.biosName(), s.biosSize()));
        text.append(String.format("cartridge=%s size=%d%n",
                s.cartridgeName(), s.cartridgeSize()));
        return text.toString();
    }

    private static String hashes(byte[]... arrays) {
        String[] names = {"framebuffer.argb", "framebuffer.idx", "ram.bin",
            "vram.bin", "cram.bin", "cart-ram.bin"};
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < arrays.length; i++) {
            result.append(names[i]).append(' ').append(sha256(arrays[i]))
                    .append(System.lineSeparator());
        }
        return result.toString();
    }

    private static String meta(DebugSession session, MasterSystemDebugSnapshot s) {
        return """
                {
                  "console": "mastersystem",
                  "rom": "%s",
                  "frame": %d,
                  "width": %d,
                  "height": %d,
                  "vdpMode": %d,
                  "vdpStatus": %d,
                  "cartridge": "%s",
                  "cartridgeSize": %d,
                  "bios": "%s",
                  "biosSize": %d,
                  "framebuffer.argb": "ARGB, 4 bytes per pixel, little-endian",
                  "framebuffer.idx": "SMS CRAM index 0..31, 1 byte per pixel",
                  "ram.bin": "8 KB work RAM",
                  "vram.bin": "16 KB VDP VRAM",
                  "cram.bin": "32 bytes palette RAM",
                  "cart-ram.bin": "16 KB cartridge RAM"
                }
                """.formatted(
                jsonEscape(session.romName()), session.frameNumber(),
                s.width(), s.height(), s.vdpMode(), s.vdpStatus(),
                jsonEscape(s.cartridgeName()), s.cartridgeSize(),
                jsonEscape(s.biosName()), s.biosSize());
    }

    private static String jsonEscape(String value) {
        StringBuilder result = new StringBuilder(value.length() + 8);
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"' -> result.append("\\\"");
                case '\\' -> result.append("\\\\");
                case '\n' -> result.append("\\n");
                case '\r' -> result.append("\\r");
                case '\t' -> result.append("\\t");
                default -> {
                    if (c < 0x20) {
                        result.append(String.format("\\u%04X", (int) c));
                    } else {
                        result.append(c);
                    }
                }
            }
        }
        return result.toString();
    }

    private static String sha256(byte[] data) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(data);
            StringBuilder result = new StringBuilder(digest.length * 2);
            for (byte value : digest) {
                result.append(String.format("%02x", value & 0xFF));
            }
            return result.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }
}
