package ru.viise.jemuxg.console.gameboy.debug;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Objects;
import ru.viise.jemuxg.api.debug.ConsoleDebugger;
import ru.viise.jemuxg.api.debug.DebugSession;
import ru.viise.jemuxg.console.gameboy.GameBoyMachine;
import ru.viise.jemuxg.hardware.cpu.lr35902.Lr35902Registers;

/**
 * Отладчик-снимок Game Boy: CPU, память, PPU, APU, таймер и картридж.
 *
 * <p>Артефакты записываются в каталог, переданный {@link DebugSession},
 * обычно {@code debug/<rom>/frame-N/}.</p>
 */
public final class GameBoyDebugger implements ConsoleDebugger {

    private final GameBoyMachine machine;

    public GameBoyDebugger(GameBoyMachine machine) {
        this.machine = Objects.requireNonNull(machine, "machine");
    }

    @Override
    public String consoleId() {
        return "gameboy";
    }

    @Override
    public void capture(DebugSession session) throws IOException {
        GameBoyDebugSnapshot snapshot = machine.debugSnapshot();

        byte[] argb = argbBytes(snapshot.framebufferArgb());
        byte[] indices = snapshot.framebufferIndices().clone();
        byte[] wram = snapshot.wram().clone();
        byte[] vram = snapshot.vram().clone();
        byte[] oam = snapshot.oam().clone();
        byte[] hram = snapshot.hram().clone();
        byte[] cartRam = snapshot.cartRam().clone();

        session.writePng("screenshot.png", snapshot.width(), snapshot.height(),
                snapshot.framebufferArgb());
        session.writeBytes("framebuffer.argb", argb);
        session.writeBytes("framebuffer.idx", indices);
        session.writeBytes("wram.bin", wram);
        session.writeBytes("vram.bin", vram);
        session.writeBytes("oam.bin", oam);
        session.writeBytes("hram.bin", hram);
        session.writeBytes("cart-ram.bin", cartRam);
        session.writeText("registers.txt", registersText(snapshot));
        session.writeText("hashes.txt", hashes(argb, indices, wram, vram, oam, hram, cartRam));
        session.writeText("meta.json", meta(session, snapshot));
    }

    private static byte[] argbBytes(int[] pixels) {
        ByteBuffer buffer = ByteBuffer.allocate(pixels.length * Integer.BYTES)
                .order(ByteOrder.LITTLE_ENDIAN);
        for (int pixel : pixels) {
            buffer.putInt(pixel);
        }
        return buffer.array();
    }

    private static String registersText(GameBoyDebugSnapshot snapshot) {
        Lr35902Registers registers = snapshot.registers();
        StringBuilder text = new StringBuilder(1024);
        text.append(String.format(
                "PC=%04X SP=%04X AF=%04X BC=%04X DE=%04X HL=%04X%n",
                registers.pc(),
                registers.sp(),
                registers.af(),
                registers.bc(),
                registers.de(),
                registers.hl()));
        text.append(String.format(
                "IME=%d HALT=%s HALT_BUG=%s%n",
                registers.ime() ? 1 : 0,
                registers.halted() ? "yes" : "no",
                registers.haltBug() ? "yes" : "no"));
        text.append(String.format(
                "frame=%d line=%d dot=%d ppuMode=%d ppuStat=%02X LCDC=%02X BGP=%02X OBP0=%02X OBP1=%02X%n",
                snapshot.frame(),
                snapshot.ppuLine(),
                snapshot.ppuDot(),
                snapshot.ppuMode(),
                snapshot.ppuStat(),
                snapshot.ppuLcdc(),
                snapshot.ppuBgp(),
                snapshot.ppuObp0(),
                snapshot.ppuObp1()));
        text.append(String.format(
                "DIV=%02X TIMA=%02X TMA=%02X TAC=%02X IF=%02X IE=%02X%n",
                snapshot.timerDiv(),
                snapshot.timerTima(),
                snapshot.timerTma(),
                snapshot.timerTac(),
                snapshot.interruptFlag(),
                snapshot.interruptEnable()));
        text.append("APU");
        for (int i = 0; i < snapshot.apuRegisters().length; i++) {
            text.append(String.format(" %02X", snapshot.apuRegisters()[i]));
        }
        text.append(System.lineSeparator());
        text.append("WAVE");
        for (int value : snapshot.waveRam()) {
            text.append(String.format(" %02X", value));
        }
        text.append(System.lineSeparator());
        text.append(String.format(
                "bios=%s size=%d%n", snapshot.biosName(), snapshot.biosSize()));
        text.append(String.format(
                "cartridge=%s size=%d title=%s mapper=%d%n",
                snapshot.cartridgeName(),
                snapshot.cartridgeSize(),
                snapshot.cartridgeTitle(),
                snapshot.mapperType()));
        if (!snapshot.serialOutput().isEmpty()) {
            text.append("serial=").append(snapshot.serialOutput().replace("\n", "\\n")).append(System.lineSeparator());
        }
        return text.toString();
    }

    private static String hashes(
            byte[] argb,
            byte[] indices,
            byte[] wram,
            byte[] vram,
            byte[] oam,
            byte[] hram,
            byte[] cartRam) {
        return """
                framebuffer.argb %s
                framebuffer.idx  %s
                wram.bin         %s
                vram.bin         %s
                oam.bin          %s
                hram.bin         %s
                cart-ram.bin     %s
                """.formatted(
                sha256(argb),
                sha256(indices),
                sha256(wram),
                sha256(vram),
                sha256(oam),
                sha256(hram),
                sha256(cartRam));
    }

    private static String meta(DebugSession session, GameBoyDebugSnapshot snapshot) {
        return """
                {
                  "console": "gameboy",
                  "rom": "%s",
                  "frame": %d,
                  "width": %d,
                  "height": %d,
                  "ppuMode": %d,
                  "ppuLine": %d,
                  "ppuDot": %d,
                  "ppuStatus": %d,
                  "lcdc": %d,
                  "cartridge": "%s",
                  "cartridgeSize": %d,
                  "cartridgeTitle": "%s",
                  "mapper": %d,
                  "bios": "%s",
                  "biosSize": %d,
                  "framebuffer.argb": "ARGB, 4 bytes per pixel, little-endian",
                  "framebuffer.idx": "DMG shade 0..3, 1 byte per pixel",
                  "wram.bin": "8 KB work RAM at 0xC000-0xDFFF",
                  "vram.bin": "8 KB PPU VRAM",
                  "oam.bin": "160 bytes sprite attribute table",
                  "hram.bin": "127 bytes high RAM",
                  "cart-ram.bin": "external cartridge RAM"
                }
                """.formatted(
                jsonEscape(session.romName()),
                session.frameNumber(),
                snapshot.width(),
                snapshot.height(),
                snapshot.ppuMode(),
                snapshot.ppuLine(),
                snapshot.ppuDot(),
                snapshot.ppuStat(),
                snapshot.ppuLcdc(),
                jsonEscape(snapshot.cartridgeName()),
                snapshot.cartridgeSize(),
                jsonEscape(snapshot.cartridgeTitle()),
                snapshot.mapperType(),
                jsonEscape(snapshot.biosName()),
                snapshot.biosSize());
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
