package ru.viise.jemuxg.hardware.timer.gameboy;

import java.util.function.IntConsumer;
import ru.viise.jemuxg.api.debug.StateReader;
import ru.viise.jemuxg.api.debug.StateWriter;

/**
 * Таймер Game Boy DMG: DIV, TIMA, TMA, TAC.
 *
 * <p>Внутренний 16-битный счётчик увеличивается на 1 каждый T-цикл.
 * DIV — его старший байт. TIMA увеличивается по спадающему фронту
 * выбранного бита счётчика. Переполнение TIMA откладывает перезагрузку
 * из TMA и запрос прерывания на 4 T-цикла.</p>
 */
public final class GameBoyTimer {

    private final IntConsumer interruptRequest;

    private int internalCounter;
    private int tima;
    private int tma;
    private int tac;
    private int overflowDelay;

    public GameBoyTimer(IntConsumer interruptRequest) {
        this.interruptRequest = interruptRequest;
    }

    public void reset() {
        internalCounter = 0;
        tima = 0;
        tma = 0;
        tac = 0;
        overflowDelay = 0;
    }

    /**
     * Состояние сразу после загрузки штатного boot ROM DMG.
     */
    public void applyPostBoot() {
        reset();
        internalCounter = 0xAB00;
    }

    /**
     * Продвигает таймер на указанное число T-циклов.
     */
    public void tick(int cycles) {
        for (int i = 0; i < cycles; i++) {
            if (overflowDelay > 0) {
                overflowDelay--;
                if (overflowDelay == 0) {
                    tima = tma & 0xFF;
                    interruptRequest.accept(2);
                }
            }
            int before = internalCounter;
            internalCounter = (internalCounter + 1) & 0xFFFF;
            if ((tac & 0x04) != 0) {
                if (selectedBit(before, tac) && !selectedBit(internalCounter, tac)) {
                    incrementTima();
                }
            }
        }
    }

    private void incrementTima() {
        if (tima == 0xFF) {
            tima = 0;
            overflowDelay = 4;
        } else {
            tima = (tima + 1) & 0xFF;
        }
    }

    private static boolean selectedBit(int counter, int tac) {
        int bit;
        switch (tac & 0x03) {
            case 0:
                bit = 9;
                break;
            case 1:
                bit = 3;
                break;
            case 2:
                bit = 5;
                break;
            default:
                bit = 7;
                break;
        }
        return ((counter >> bit) & 1) != 0;
    }

    public int read(int offset) {
        switch (offset) {
            case 0:
                return (internalCounter >>> 8) & 0xFF;
            case 1:
                return tima & 0xFF;
            case 2:
                return tma & 0xFF;
            case 3:
                return 0xF8 | (tac & 0x07);
            default:
                return 0xFF;
        }
    }

    public void write(int offset, int value) {
        int v = value & 0xFF;
        switch (offset) {
            case 0:
                writeDiv();
                break;
            case 1:
                tima = v;
                overflowDelay = 0;
                break;
            case 2:
                tma = v;
                break;
            case 3:
                writeTac(v);
                break;
            default:
                break;
        }
    }

    private void writeDiv() {
        int before = internalCounter;
        internalCounter = 0;
        if ((tac & 0x04) != 0
                && selectedBit(before, tac)
                && !selectedBit(0, tac)) {
            incrementTima();
        }
    }

    private void writeTac(int value) {
        int oldTac = tac;
        boolean oldEnabled = (oldTac & 0x04) != 0;
        int newTac = value & 0x07;
        boolean newEnabled = (newTac & 0x04) != 0;
        tac = newTac;
        if (oldEnabled
                && selectedBit(internalCounter, oldTac)
                && !(newEnabled && selectedBit(internalCounter, newTac))) {
            incrementTima();
        }
    }

    public int div() {
        return (internalCounter >>> 8) & 0xFF;
    }

    public int tima() {
        return tima & 0xFF;
    }

    public int tma() {
        return tma & 0xFF;
    }

    public int tac() {
        return tac & 0x07;
    }

    public int internalCounter() {
        return internalCounter;
    }

    public int overflowDelay() {
        return overflowDelay;
    }

    public void save(StateWriter writer) {
        writer.writeInt(internalCounter);
        writer.writeByte(tima);
        writer.writeByte(tma);
        writer.writeByte(tac);
        writer.writeByte(overflowDelay);
    }

    public void restore(StateReader reader) {
        internalCounter = reader.readInt() & 0xFFFF;
        tima = reader.readByte() & 0xFF;
        tma = reader.readByte() & 0xFF;
        tac = reader.readByte() & 0x07;
        overflowDelay = reader.readByte() & 0xFF;
    }
}
