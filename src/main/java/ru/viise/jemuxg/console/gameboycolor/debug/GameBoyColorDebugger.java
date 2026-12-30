package ru.viise.jemuxg.console.gameboycolor.debug;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Objects;
import ru.viise.jemuxg.api.debug.ConsoleDebugger;
import ru.viise.jemuxg.api.debug.DebugSession;
import ru.viise.jemuxg.console.gameboycolor.GameBoyColorMachine;
import ru.viise.jemuxg.hardware.cpu.lr35902.Lr35902Registers;

/**
 * Отладочный дамп Game Boy Color.
 */
public final class GameBoyColorDebugger implements ConsoleDebugger {

    private final GameBoyColorMachine machine;

    public GameBoyColorDebugger(GameBoyColorMachine machine) {
        this.machine = Objects.requireNonNull(machine, "machine");
    }

    @Override
    public String consoleId() {
        return "gameboycolor";
    }

    @Override
    public void capture(DebugSession session) throws IOException {
        GameBoyColorDebugSnapshot snapshot = machine.debugSnapshot();
        byte[] argb = argbBytes(snapshot.framebufferArgb());
        byte[] indices = snapshot.framebufferIndices().clone();
        byte[] wram = snapshot.wram().clone();
        byte[] vram = snapshot.vram().clone();
        byte[] vram1 = snapshot.vramBank1().clone();
        byte[] oam = snapshot.oam().clone();
        byte[] hram = snapshot.hram().clone();
        byte[] cartRam = snapshot.cartRam().clone();
        byte[] bgPal = snapshot.bgPalette().clone();
        byte[] objPal = snapshot.objPalette().clone();

        session.writePng("screenshot.png", snapshot.width(), snapshot.height(),
                snapshot.framebufferArgb());
        session.writeBytes("framebuffer.argb", argb);
        session.writeBytes("framebuffer.idx", indices);
        session.writeBytes("wram.bin", wram);
        session.writeBytes("vram.bin", vram);
        session.writeBytes("vram-bank1.bin", vram1);
        session.writeBytes("oam.bin", oam);
        session.writeBytes("hram.bin", hram);
        session.writeBytes("cart-ram.bin", cartRam);
        session.writeBytes("bg-palette.bin", bgPal);
        session.writeBytes("obj-palette.bin", objPal);
        session.writeText("registers.txt", registersText(snapshot));
        session.writeText("hashes.txt", hashes(argb, indices, wram, vram, vram1,
                oam, hram, cartRam, bgPal, objPal));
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

    private static String registersText(GameBoyColorDebugSnapshot snapshot) {
        Lr35902Registers r = snapshot.registers();
        StringBuilder text = new StringBuilder(1200);
        text.append(String.format(
                "PC=%04X SP=%04X AF=%04X BC=%04X DE=%04X HL=%04X%n",
                r.pc(), r.sp(), r.af(), r.bc(), r.de(), r.hl()));
        text.append(String.format(
                "IME=%d HALT=%s HALT_BUG=%s doubleSpeed=%s%n",
                r.ime() ? 1 : 0, r.halted() ? "yes" : "no",
                r.haltBug() ? "yes" : "no", snapshot.doubleSpeed()));
        text.append(String.format(
                "frame=%d line=%d dot=%d ppuMode=%d ppuStat=%02X LCDC=%02X%n",
                snapshot.frame(), snapshot.ppuLine(), snapshot.ppuDot(),
                snapshot.ppuMode(), snapshot.ppuStat(), snapshot.ppuLcdc()));
        text.append(String.format(
                "DIV=%02X TIMA=%02X TMA=%02X TAC=%02X IF=%02X IE=%02X%n",
                snapshot.timerDiv(), snapshot.timerTima(), snapshot.timerTma(),
                snapshot.timerTac(), snapshot.interruptFlag(),
                snapshot.interruptEnable()));
        text.append(String.format(
                "VBK=%d SVBK=%d KEY1=%02X HDMA=%s remaining=%d%n",
                snapshot.vbk(), snapshot.svbk(), snapshot.key1(),
                snapshot.hdmaActive() ? "yes" : "no", snapshot.hdmaRemaining()));
        text.append("APU");
        for (int value : snapshot.apuRegisters()) {
            text.append(String.format(" %02X", value));
        }
        text.append(System.lineSeparator());
        text.append(String.format("bios=%s size=%d%n", snapshot.biosName(),
                snapshot.biosSize()));
        text.append(String.format("cartridge=%s size=%d title=%s mapper=%d%n",
                snapshot.cartridgeName(), snapshot.cartridgeSize(),
                snapshot.cartridgeTitle(), snapshot.mapperType()));
        if (!snapshot.serialOutput().isEmpty()) {
            text.append("serial=").append(snapshot.serialOutput()
                    .replace("\n", "\\n")).append(System.lineSeparator());
        }
        return text.toString();
    }

    private static String hashes(byte[]... arrays) {
        String[] names = {
            "framebuffer.argb", "framebuffer.idx", "wram.bin", "vram.bin",
            "vram-bank1.bin", "oam.bin", "hram.bin", "cart-ram.bin",
            "bg-palette.bin", "obj-palette.bin"
        };
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < arrays.length; i++) {
            result.append(names[i]).append(' ').append(sha256(arrays[i]))
                    .append(System.lineSeparator());
        }
        return result.toString();
    }

    private static String meta(DebugSession session, GameBoyColorDebugSnapshot snapshot) {
        return """
                {
                  "console": "gameboycolor",
                  "rom": "%s",
                  "frame": %d,
                  "width": %d,
                  "height": %d,
                  "ppuMode": %d,
                  "ppuLine": %d,
                  "ppuDot": %d,
                  "doubleSpeed": %s,
                  "cartridge": "%s",
                  "cartridgeSize": %d,
                  "cartridgeTitle": "%s",
                  "mapper": %d,
                  "bios": "%s",
                  "biosSize": %d,
                  "framebuffer.argb": "ARGB, 4 bytes per pixel, little-endian",
                  "framebuffer.idx": "CGB palette index 0..31, 1 byte per pixel",
                  "wram.bin": "32 KB work RAM, 8 banks",
                  "vram.bin": "8 KB VRAM bank 0",
                  "vram-bank1.bin": "8 KB VRAM bank 1 (attributes)",
                  "oam.bin": "160 bytes sprite attribute table",
                  "hram.bin": "127 bytes high RAM",
                  "cart-ram.bin": "external cartridge RAM",
                  "bg-palette.bin": "64 bytes BG palette RAM",
                  "obj-palette.bin": "64 bytes OBJ palette RAM"
                }
                """.formatted(
                jsonEscape(session.romName()), session.frameNumber(),
                snapshot.width(), snapshot.height(), snapshot.ppuMode(),
                snapshot.ppuLine(), snapshot.ppuDot(), snapshot.doubleSpeed(),
                jsonEscape(snapshot.cartridgeName()), snapshot.cartridgeSize(),
                jsonEscape(snapshot.cartridgeTitle()), snapshot.mapperType(),
                jsonEscape(snapshot.biosName()), snapshot.biosSize());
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
