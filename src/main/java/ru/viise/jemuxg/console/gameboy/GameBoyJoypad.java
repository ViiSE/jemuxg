package ru.viise.jemuxg.console.gameboy;

import java.util.function.IntConsumer;
import ru.viise.jemuxg.api.hardware.Button;
import ru.viise.jemuxg.api.hardware.Controller;
import ru.viise.jemuxg.api.debug.StateReader;
import ru.viise.jemuxg.api.debug.StateWriter;

/**
 * Джойпад Game Boy (порт {@code 0xFF00}).
 *
 * <p>Биты 4 и 5 выбирают группу кнопок (0 — выбрана). Младшие четыре
 * бита активны низким уровнем. Прерывание joypad запрашивается по
 * спадающему фронту любой выбранной линии.</p>
 */
public final class GameBoyJoypad {

    private final IntConsumer interruptRequest;

    private Controller controller;
    private int select;
    private int previousLines;

    public GameBoyJoypad(IntConsumer interruptRequest) {
        this.interruptRequest = interruptRequest;
        this.select = 0;
        this.previousLines = 0x0F;
    }

    public void reset() {
        select = 0;
        previousLines = 0x0F;
    }

    public void setController(Controller controller) {
        this.controller = controller;
    }

    public Controller controller() {
        return controller;
    }

    public int read() {
        int lines = lines();
        return 0xC0 | (select & 0x30) | lines;
    }

    public void write(int value) {
        select = value & 0x30;
        update();
    }

    /**
     * Проверяет изменение линий и при необходимости запрашивает прерывание.
     */
    public void update() {
        int lines = lines();
        if (((previousLines & ~lines) & 0x0F) != 0) {
            interruptRequest.accept(4);
        }
        previousLines = lines;
    }

    private int lines() {
        int dirMask = 0;
        int actionMask = 0;
        if (controller != null) {
            if ((select & 0x10) == 0) {
                if (controller.pressed(Button.RIGHT)) {
                    dirMask |= 0x01;
                }
                if (controller.pressed(Button.LEFT)) {
                    dirMask |= 0x02;
                }
                if (controller.pressed(Button.UP)) {
                    dirMask |= 0x04;
                }
                if (controller.pressed(Button.DOWN)) {
                    dirMask |= 0x08;
                }
            }
            if ((select & 0x20) == 0) {
                if (controller.pressed(Button.A)) {
                    actionMask |= 0x01;
                }
                if (controller.pressed(Button.B)) {
                    actionMask |= 0x02;
                }
                if (controller.pressed(Button.SELECT)) {
                    actionMask |= 0x04;
                }
                if (controller.pressed(Button.START)) {
                    actionMask |= 0x08;
                }
            }
        }
        int pressed = dirMask | actionMask;
        return (~pressed) & 0x0F;
    }

    public int select() {
        return select & 0x30;
    }

    public int previousLines() {
        return previousLines & 0x0F;
    }

    public void save(StateWriter writer) {
        writer.writeByte(select);
        writer.writeByte(previousLines);
    }

    public void restore(StateReader reader) {
        select = reader.readByte() & 0x30;
        previousLines = reader.readByte() & 0x0F;
    }
}
