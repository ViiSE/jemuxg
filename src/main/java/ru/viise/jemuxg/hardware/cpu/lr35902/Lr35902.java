package ru.viise.jemuxg.hardware.cpu.lr35902;

import java.util.Objects;
import ru.viise.jemuxg.api.debug.StateReader;
import ru.viise.jemuxg.api.debug.StateWriter;

/**
 * Процессор Sharp LR35902 (SM83), используемый в Game Boy DMG.
 *
 * <p>Инструкция выполняется атомарно, но каждое обращение к памяти и
 * каждый внутренний машинный цикл продвигают шину на 4 T-цикла.
 * Благодаря этому таймер, PPU и APU видят точное время выполнения
 * инструкций.</p>
 */
public final class Lr35902 {

    public static final int FLAG_Z = 0x80;
    public static final int FLAG_N = 0x40;
    public static final int FLAG_H = 0x20;
    public static final int FLAG_C = 0x10;

    private static final int[][] DUTY_TABLE = {
            {0, 0, 0, 0, 0, 0, 0, 1},
            {1, 0, 0, 0, 0, 0, 0, 1},
            {1, 0, 0, 0, 0, 1, 1, 1},
            {0, 1, 1, 1, 1, 1, 1, 0}
    };

    private final Lr35902Bus bus;

    private int a;
    private int f;
    private int b;
    private int c;
    private int d;
    private int e;
    private int h;
    private int l;
    private int sp;
    private int pc;
    private boolean ime;
    private boolean halted;
    private boolean haltBug;
    private int eiDelay;

    public Lr35902(Lr35902Bus bus) {
        this.bus = Objects.requireNonNull(bus, "bus");
    }

    /**
     * Сброс процессора в состояние включения питания.
     */
    public void reset() {
        a = 0;
        f = 0;
        b = 0;
        c = 0;
        d = 0;
        e = 0;
        h = 0;
        l = 0;
        sp = 0xFFFE;
        pc = 0x0000;
        ime = false;
        halted = false;
        haltBug = false;
        eiDelay = 0;
    }

    /**
     * Состояние регистров после штатного boot ROM DMG.
     */
    public void resetPostBoot() {
        a = 0x01;
        f = 0xB0;
        b = 0x00;
        c = 0x13;
        d = 0x00;
        e = 0xD8;
        h = 0x01;
        l = 0x4D;
        sp = 0xFFFE;
        pc = 0x0100;
        ime = false;
        halted = false;
        haltBug = false;
        eiDelay = 0;
    }

    /**
     * Состояние регистров после штатной загрузки Game Boy Color.
     */
    public void resetPostBootCgb() {
        a = 0x11;
        f = 0x80;
        b = 0x00;
        c = 0x00;
        d = 0xFF;
        e = 0x56;
        h = 0x00;
        l = 0x0D;
        sp = 0xFFFE;
        pc = 0x0100;
        ime = false;
        halted = false;
        haltBug = false;
        eiDelay = 0;
    }

    /**
     * Продвигает процессор во времени не менее чем на указанное число
     * T-циклов (инструкции выполняются целиком).
     */
    public void tick(int cycles) {
        if (cycles <= 0) {
            return;
        }
        long target = bus.cycles() + cycles;
        while (bus.cycles() < target) {
            step();
        }
    }

    /**
     * Выполняет один шаг: обслуживание прерывания, один такт HALT или
     * одну инструкцию.
     */
    public void step() {
        if (halted) {
            int pending = bus.pendingInterrupts();
            if (pending == 0) {
                bus.tick(4);
                return;
            }
            halted = false;
            if (ime) {
                dispatchInterrupt(pending);
                return;
            }
        }

        if (ime) {
            int pending = bus.pendingInterrupts();
            if (pending != 0) {
                dispatchInterrupt(pending);
                return;
            }
        }

        executeInstruction();

        if (eiDelay > 0) {
            eiDelay--;
            if (eiDelay == 0) {
                ime = true;
            }
        }
    }

    private void dispatchInterrupt(int pending) {
        int bit = Integer.numberOfTrailingZeros(pending);
        bus.acknowledgeInterrupt(bit);
        ime = false;
        eiDelay = 0;
        bus.tick(4);
        bus.tick(4);
        bus.tick(4);
        push16(pc);
        pc = 0x0040 + (bit << 3);
    }

    private int fetchOpcode() {
        if (haltBug) {
            haltBug = false;
            return read8(pc);
        }
        int value = read8(pc);
        pc = (pc + 1) & 0xFFFF;
        return value;
    }

    private int fetch8() {
        int value = read8(pc);
        pc = (pc + 1) & 0xFFFF;
        return value;
    }

    private int fetch16() {
        int low = fetch8();
        int high = fetch8();
        return low | (high << 8);
    }

    private int read8(int address) {
        int value = bus.read(address & 0xFFFF) & 0xFF;
        bus.tick(4);
        return value;
    }

    private void write8(int address, int value) {
        bus.write(address & 0xFFFF, value & 0xFF);
        bus.tick(4);
    }

    private void idle() {
        bus.tick(4);
    }

    private int getBC() {
        return ((b & 0xFF) << 8) | (c & 0xFF);
    }

    private void setBC(int value) {
        b = (value >>> 8) & 0xFF;
        c = value & 0xFF;
    }

    private int getDE() {
        return ((d & 0xFF) << 8) | (e & 0xFF);
    }

    private void setDE(int value) {
        d = (value >>> 8) & 0xFF;
        e = value & 0xFF;
    }

    private int getHL() {
        return ((h & 0xFF) << 8) | (l & 0xFF);
    }

    private void setHL(int value) {
        h = (value >>> 8) & 0xFF;
        l = value & 0xFF;
    }

    private int getAF() {
        return ((a & 0xFF) << 8) | (f & 0xF0);
    }

    private void setAF(int value) {
        a = (value >>> 8) & 0xFF;
        f = value & 0xF0;
    }

    private int readR8(int index) {
        switch (index) {
            case 0:
                return b;
            case 1:
                return c;
            case 2:
                return d;
            case 3:
                return e;
            case 4:
                return h;
            case 5:
                return l;
            case 6:
                return read8(getHL());
            default:
                return a;
        }
    }

    private void writeR8(int index, int value) {
        int v = value & 0xFF;
        switch (index) {
            case 0:
                b = v;
                break;
            case 1:
                c = v;
                break;
            case 2:
                d = v;
                break;
            case 3:
                e = v;
                break;
            case 4:
                h = v;
                break;
            case 5:
                l = v;
                break;
            case 6:
                write8(getHL(), v);
                break;
            default:
                a = v;
                break;
        }
    }

    private void setFlags(boolean z, boolean n, boolean hf, boolean cf) {
        f = (z ? FLAG_Z : 0)
                | (n ? FLAG_N : 0)
                | (hf ? FLAG_H : 0)
                | (cf ? FLAG_C : 0);
    }

    private boolean cond(int cc) {
        switch (cc & 3) {
            case 0:
                return (f & FLAG_Z) == 0;
            case 1:
                return (f & FLAG_Z) != 0;
            case 2:
                return (f & FLAG_C) == 0;
            default:
                return (f & FLAG_C) != 0;
        }
    }

    private void push16(int value) {
        sp = (sp - 1) & 0xFFFF;
        write8(sp, (value >>> 8) & 0xFF);
        sp = (sp - 1) & 0xFFFF;
        write8(sp, value & 0xFF);
    }

    private int pop16() {
        int low = read8(sp);
        sp = (sp + 1) & 0xFFFF;
        int high = read8(sp);
        sp = (sp + 1) & 0xFFFF;
        return low | (high << 8);
    }

    private int increment8(int value) {
        int v = value & 0xFF;
        int result = (v + 1) & 0xFF;
        f = (f & FLAG_C)
                | (result == 0 ? FLAG_Z : 0)
                | ((v & 0x0F) == 0x0F ? FLAG_H : 0);
        return result;
    }

    private int decrement8(int value) {
        int v = value & 0xFF;
        int result = (v - 1) & 0xFF;
        f = (f & FLAG_C)
                | FLAG_N
                | (result == 0 ? FLAG_Z : 0)
                | ((v & 0x0F) == 0 ? FLAG_H : 0);
        return result;
    }

    private void addA(int value, boolean withCarry) {
        int carry = withCarry && (f & FLAG_C) != 0 ? 1 : 0;
        int v = value & 0xFF;
        int result = a + v + carry;
        setFlags((result & 0xFF) == 0,
                false,
                ((a & 0x0F) + (v & 0x0F) + carry) > 0x0F,
                result > 0xFF);
        a = result & 0xFF;
    }

    private void subA(int value, boolean withCarry) {
        int carry = withCarry && (f & FLAG_C) != 0 ? 1 : 0;
        int v = value & 0xFF;
        int result = a - v - carry;
        setFlags((result & 0xFF) == 0,
                true,
                ((a & 0x0F) - (v & 0x0F) - carry) < 0,
                result < 0);
        a = result & 0xFF;
    }

    private void andA(int value) {
        a &= value & 0xFF;
        setFlags(a == 0, false, true, false);
    }

    private void xorA(int value) {
        a = (a ^ (value & 0xFF)) & 0xFF;
        setFlags(a == 0, false, false, false);
    }

    private void orA(int value) {
        a = (a | (value & 0xFF)) & 0xFF;
        setFlags(a == 0, false, false, false);
    }

    private void cpA(int value) {
        int v = value & 0xFF;
        int result = a - v;
        setFlags((result & 0xFF) == 0,
                true,
                ((a & 0x0F) - (v & 0x0F)) < 0,
                result < 0);
    }

    private void addHL(int value) {
        int hl = getHL();
        int result = hl + (value & 0xFFFF);
        boolean carry = result > 0xFFFF;
        boolean half = ((hl & 0x0FFF) + ((value & 0xFFFF) & 0x0FFF)) > 0x0FFF;
        f = (f & FLAG_Z)
                | (half ? FLAG_H : 0)
                | (carry ? FLAG_C : 0);
        setHL(result & 0xFFFF);
    }

    private int addSpOffset(int rawOffset) {
        int unsignedOffset = rawOffset & 0xFF;
        int signedOffset = (byte) unsignedOffset;
        int result = (sp + signedOffset) & 0xFFFF;
        boolean half = ((sp & 0x0F) + (unsignedOffset & 0x0F)) > 0x0F;
        boolean carry = ((sp & 0xFF) + unsignedOffset) > 0xFF;
        setFlags(false, false, half, carry);
        return result;
    }

    private void daa() {
        int value = a & 0xFF;
        boolean carry = (f & FLAG_C) != 0;
        boolean half = (f & FLAG_H) != 0;
        if ((f & FLAG_N) == 0) {
            if (carry || value > 0x99) {
                value += 0x60;
                carry = true;
            }
            if (half || (value & 0x0F) > 0x09) {
                value += 0x06;
            }
        } else {
            if (carry) {
                value -= 0x60;
            }
            if (half) {
                value -= 0x06;
            }
        }
        a = value & 0xFF;
        f = (f & FLAG_N)
                | (a == 0 ? FLAG_Z : 0)
                | (carry ? FLAG_C : 0);
    }

    private void rotateLeftA() {
        int carry = (a >>> 7) & 1;
        a = ((a << 1) | carry) & 0xFF;
        setFlags(false, false, false, carry != 0);
    }

    private void rotateRightA() {
        int carry = a & 1;
        a = ((a >>> 1) | (carry << 7)) & 0xFF;
        setFlags(false, false, false, carry != 0);
    }

    private void rotateLeftThroughCarryA() {
        int oldCarry = (f & FLAG_C) != 0 ? 1 : 0;
        int carry = (a >>> 7) & 1;
        a = ((a << 1) | oldCarry) & 0xFF;
        setFlags(false, false, false, carry != 0);
    }

    private void rotateRightThroughCarryA() {
        int oldCarry = (f & FLAG_C) != 0 ? 1 : 0;
        int carry = a & 1;
        a = ((a >>> 1) | (oldCarry << 7)) & 0xFF;
        setFlags(false, false, false, carry != 0);
    }

    private void executeInstruction() {
        int op = fetchOpcode();
        switch (op) {
            case 0x00:
                break;
            case 0x01:
                setBC(fetch16());
                break;
            case 0x02:
                write8(getBC(), a);
                break;
            case 0x03:
                setBC((getBC() + 1) & 0xFFFF);
                idle();
                break;
            case 0x04:
                b = increment8(b);
                break;
            case 0x05:
                b = decrement8(b);
                break;
            case 0x06:
                b = fetch8();
                break;
            case 0x07:
                rotateLeftA();
                break;
            case 0x08: {
                int address = fetch16();
                write8(address, sp & 0xFF);
                write8((address + 1) & 0xFFFF, (sp >>> 8) & 0xFF);
                break;
            }
            case 0x09:
                addHL(getBC());
                idle();
                break;
            case 0x0A:
                a = read8(getBC());
                break;
            case 0x0B:
                setBC((getBC() - 1) & 0xFFFF);
                idle();
                break;
            case 0x0C:
                c = increment8(c);
                break;
            case 0x0D:
                c = decrement8(c);
                break;
            case 0x0E:
                c = fetch8();
                break;
            case 0x0F:
                rotateRightA();
                break;
            case 0x10:
                // STOP: пропускает следующий байт как padding; на CGB шина
                // может переключить двойную скорость.
                pc = (pc + 1) & 0xFFFF;
                bus.onStop();
                break;
            case 0x11:
                setDE(fetch16());
                break;
            case 0x12:
                write8(getDE(), a);
                break;
            case 0x13:
                setDE((getDE() + 1) & 0xFFFF);
                idle();
                break;
            case 0x14:
                d = increment8(d);
                break;
            case 0x15:
                d = decrement8(d);
                break;
            case 0x16:
                d = fetch8();
                break;
            case 0x17:
                rotateLeftThroughCarryA();
                break;
            case 0x18: {
                int offset = (byte) fetch8();
                idle();
                pc = (pc + offset) & 0xFFFF;
                break;
            }
            case 0x19:
                addHL(getDE());
                idle();
                break;
            case 0x1A:
                a = read8(getDE());
                break;
            case 0x1B:
                setDE((getDE() - 1) & 0xFFFF);
                idle();
                break;
            case 0x1C:
                e = increment8(e);
                break;
            case 0x1D:
                e = decrement8(e);
                break;
            case 0x1E:
                e = fetch8();
                break;
            case 0x1F:
                rotateRightThroughCarryA();
                break;
            case 0x20:
                jrConditional(cond(0));
                break;
            case 0x21:
                setHL(fetch16());
                break;
            case 0x22:
                write8(getHL(), a);
                setHL((getHL() + 1) & 0xFFFF);
                break;
            case 0x23:
                setHL((getHL() + 1) & 0xFFFF);
                idle();
                break;
            case 0x24:
                h = increment8(h);
                break;
            case 0x25:
                h = decrement8(h);
                break;
            case 0x26:
                h = fetch8();
                break;
            case 0x27:
                daa();
                break;
            case 0x28:
                jrConditional(cond(1));
                break;
            case 0x29:
                addHL(getHL());
                idle();
                break;
            case 0x2A:
                a = read8(getHL());
                setHL((getHL() + 1) & 0xFFFF);
                break;
            case 0x2B:
                setHL((getHL() - 1) & 0xFFFF);
                idle();
                break;
            case 0x2C:
                l = increment8(l);
                break;
            case 0x2D:
                l = decrement8(l);
                break;
            case 0x2E:
                l = fetch8();
                break;
            case 0x2F:
                a = (~a) & 0xFF;
                f = (f & (FLAG_Z | FLAG_C)) | FLAG_N | FLAG_H;
                break;
            case 0x30:
                jrConditional(cond(2));
                break;
            case 0x31:
                sp = fetch16();
                break;
            case 0x32:
                write8(getHL(), a);
                setHL((getHL() - 1) & 0xFFFF);
                break;
            case 0x33:
                sp = (sp + 1) & 0xFFFF;
                idle();
                break;
            case 0x34: {
                int address = getHL();
                int value = read8(address);
                write8(address, increment8(value));
                break;
            }
            case 0x35: {
                int address = getHL();
                int value = read8(address);
                write8(address, decrement8(value));
                break;
            }
            case 0x36: {
                int value = fetch8();
                write8(getHL(), value);
                break;
            }
            case 0x37:
                f = (f & FLAG_Z) | FLAG_C;
                break;
            case 0x38:
                jrConditional(cond(3));
                break;
            case 0x39:
                addHL(sp);
                idle();
                break;
            case 0x3A:
                a = read8(getHL());
                setHL((getHL() - 1) & 0xFFFF);
                break;
            case 0x3B:
                sp = (sp - 1) & 0xFFFF;
                idle();
                break;
            case 0x3C:
                a = increment8(a);
                break;
            case 0x3D:
                a = decrement8(a);
                break;
            case 0x3E:
                a = fetch8();
                break;
            case 0x3F:
                f = (f & FLAG_Z) | (((f & FLAG_C) != 0) ? 0 : FLAG_C);
                break;
            case 0x76:
                executeHalt();
                break;
            case 0xC0:
                retConditional(cond(0));
                break;
            case 0xC1:
                setBC(pop16());
                break;
            case 0xC2:
                jpConditional(cond(0));
                break;
            case 0xC3: {
                int address = fetch16();
                idle();
                pc = address & 0xFFFF;
                break;
            }
            case 0xC4:
                callConditional(cond(0));
                break;
            case 0xC5:
                idle();
                push16(getBC());
                break;
            case 0xC6:
                addA(fetch8(), false);
                break;
            case 0xC7:
            case 0xCF:
            case 0xD7:
            case 0xDF:
            case 0xE7:
            case 0xEF:
            case 0xF7:
            case 0xFF:
                idle();
                push16(pc);
                pc = op & 0x38;
                break;
            case 0xC8:
                retConditional(cond(1));
                break;
            case 0xC9:
                pc = pop16();
                idle();
                break;
            case 0xCA:
                jpConditional(cond(1));
                break;
            case 0xCB:
                executeCb();
                break;
            case 0xCC:
                callConditional(cond(1));
                break;
            case 0xCD: {
                int address = fetch16();
                idle();
                push16(pc);
                pc = address & 0xFFFF;
                break;
            }
            case 0xCE:
                addA(fetch8(), true);
                break;
            case 0xD0:
                retConditional(cond(2));
                break;
            case 0xD1:
                setDE(pop16());
                break;
            case 0xD2:
                jpConditional(cond(2));
                break;
            case 0xD4:
                callConditional(cond(2));
                break;
            case 0xD5:
                idle();
                push16(getDE());
                break;
            case 0xD6:
                subA(fetch8(), false);
                break;
            case 0xD8:
                retConditional(cond(3));
                break;
            case 0xD9:
                pc = pop16();
                idle();
                ime = true;
                eiDelay = 0;
                break;
            case 0xDA:
                jpConditional(cond(3));
                break;
            case 0xDC:
                callConditional(cond(3));
                break;
            case 0xDE:
                subA(fetch8(), true);
                break;
            case 0xE0: {
                int offset = fetch8();
                write8(0xFF00 | offset, a);
                break;
            }
            case 0xE1:
                setHL(pop16());
                break;
            case 0xE2:
                write8(0xFF00 | (c & 0xFF), a);
                break;
            case 0xE5:
                idle();
                push16(getHL());
                break;
            case 0xE6:
                andA(fetch8());
                break;
            case 0xE8: {
                int offset = fetch8();
                int result = addSpOffset(offset);
                idle();
                idle();
                sp = result;
                break;
            }
            case 0xE9:
                pc = getHL();
                break;
            case 0xEA: {
                int address = fetch16();
                write8(address, a);
                break;
            }
            case 0xEE:
                xorA(fetch8());
                break;
            case 0xF0: {
                int offset = fetch8();
                a = read8(0xFF00 | offset);
                break;
            }
            case 0xF1:
                setAF(pop16());
                break;
            case 0xF2:
                a = read8(0xFF00 | (c & 0xFF));
                break;
            case 0xF3:
                ime = false;
                eiDelay = 0;
                break;
            case 0xF5:
                idle();
                push16(getAF());
                break;
            case 0xF6:
                orA(fetch8());
                break;
            case 0xF8: {
                int offset = fetch8();
                int result = addSpOffset(offset);
                idle();
                setHL(result);
                break;
            }
            case 0xF9:
                sp = getHL();
                idle();
                break;
            case 0xFA: {
                int address = fetch16();
                a = read8(address);
                break;
            }
            case 0xFB:
                eiDelay = 2;
                break;
            case 0xFE:
                cpA(fetch8());
                break;
            default:
                if (op >= 0x40 && op <= 0x7F) {
                    int dst = (op >>> 3) & 7;
                    int src = op & 7;
                    int value = readR8(src);
                    writeR8(dst, value);
                } else if (op >= 0x80 && op <= 0xBF) {
                    executeAlu((op >>> 3) & 7, readR8(op & 7));
                } else {
                    // Неопределённые коды на DMG ведут себя как NOP.
                }
                break;
        }
    }

    private void executeAlu(int alu, int value) {
        switch (alu) {
            case 0:
                addA(value, false);
                break;
            case 1:
                addA(value, true);
                break;
            case 2:
                subA(value, false);
                break;
            case 3:
                subA(value, true);
                break;
            case 4:
                andA(value);
                break;
            case 5:
                xorA(value);
                break;
            case 6:
                orA(value);
                break;
            default:
                cpA(value);
                break;
        }
    }

    private void jrConditional(boolean take) {
        int offset = (byte) fetch8();
        if (take) {
            idle();
            pc = (pc + offset) & 0xFFFF;
        }
    }

    private void jpConditional(boolean take) {
        int address = fetch16();
        if (take) {
            idle();
            pc = address & 0xFFFF;
        }
    }

    private void callConditional(boolean take) {
        int address = fetch16();
        if (take) {
            idle();
            push16(pc);
            pc = address & 0xFFFF;
        }
    }

    private void retConditional(boolean take) {
        idle();
        if (take) {
            pc = pop16();
            idle();
        }
    }

    private void executeHalt() {
        if (ime) {
            halted = true;
        } else if (bus.pendingInterrupts() != 0) {
            haltBug = true;
        } else {
            halted = true;
        }
    }

    private void executeCb() {
        int op = fetch8();
        int index = op & 7;
        if (op >= 0x40 && op <= 0x7F) {
            int bit = (op >>> 3) & 7;
            int value = readR8(index);
            f = (f & FLAG_C)
                    | FLAG_H
                    | ((((value >>> bit) & 1) == 0) ? FLAG_Z : 0);
            return;
        }
        int value = readR8(index);
        if (op >= 0x80 && op <= 0xBF) {
            int bit = (op >>> 3) & 7;
            writeR8(index, value & ~(1 << bit));
            return;
        }
        if (op >= 0xC0) {
            int bit = (op >>> 3) & 7;
            writeR8(index, value | (1 << bit));
            return;
        }

        int group = op >>> 3;
        int result;
        int carry;
        switch (group) {
            case 0: // RLC
                carry = (value >>> 7) & 1;
                result = ((value << 1) | carry) & 0xFF;
                setFlags(result == 0, false, false, carry != 0);
                break;
            case 1: // RRC
                carry = value & 1;
                result = ((value >>> 1) | (carry << 7)) & 0xFF;
                setFlags(result == 0, false, false, carry != 0);
                break;
            case 2: { // RL
                int oldCarry = (f & FLAG_C) != 0 ? 1 : 0;
                carry = (value >>> 7) & 1;
                result = ((value << 1) | oldCarry) & 0xFF;
                setFlags(result == 0, false, false, carry != 0);
                break;
            }
            case 3: { // RR
                int oldCarry = (f & FLAG_C) != 0 ? 1 : 0;
                carry = value & 1;
                result = ((value >>> 1) | (oldCarry << 7)) & 0xFF;
                setFlags(result == 0, false, false, carry != 0);
                break;
            }
            case 4: // SLA
                carry = (value >>> 7) & 1;
                result = (value << 1) & 0xFF;
                setFlags(result == 0, false, false, carry != 0);
                break;
            case 5: // SRA
                carry = value & 1;
                result = ((value >>> 1) | (value & 0x80)) & 0xFF;
                setFlags(result == 0, false, false, carry != 0);
                break;
            case 6: // SWAP
                result = ((value & 0x0F) << 4) | ((value >>> 4) & 0x0F);
                setFlags(result == 0, false, false, false);
                break;
            default: // SRL
                carry = value & 1;
                result = (value >>> 1) & 0xFF;
                setFlags(result == 0, false, false, carry != 0);
                break;
        }
        writeR8(index, result);
    }

    public Lr35902Registers registers() {
        return new Lr35902Registers(a, f, b, c, d, e, h, l, sp, pc, ime, halted, haltBug);
    }

    public int a() {
        return a;
    }

    public int f() {
        return f;
    }

    public int b() {
        return b;
    }

    public int c() {
        return c;
    }

    public int d() {
        return d;
    }

    public int e() {
        return e;
    }

    public int h() {
        return h;
    }

    public int l() {
        return l;
    }

    public int sp() {
        return sp;
    }

    public int pc() {
        return pc;
    }

    public boolean ime() {
        return ime;
    }

    public boolean halted() {
        return halted;
    }

    public boolean haltBug() {
        return haltBug;
    }

    public void save(StateWriter writer) {
        writer.writeByte(a);
        writer.writeByte(f);
        writer.writeByte(b);
        writer.writeByte(c);
        writer.writeByte(d);
        writer.writeByte(e);
        writer.writeByte(h);
        writer.writeByte(l);
        writer.writeShort(sp);
        writer.writeShort(pc);
        writer.writeByte(ime ? 1 : 0);
        writer.writeByte(halted ? 1 : 0);
        writer.writeByte(haltBug ? 1 : 0);
        writer.writeByte(eiDelay);
    }

    public void restore(StateReader reader) {
        a = reader.readByte() & 0xFF;
        f = reader.readByte() & 0xF0;
        b = reader.readByte() & 0xFF;
        c = reader.readByte() & 0xFF;
        d = reader.readByte() & 0xFF;
        e = reader.readByte() & 0xFF;
        h = reader.readByte() & 0xFF;
        l = reader.readByte() & 0xFF;
        sp = reader.readShort() & 0xFFFF;
        pc = reader.readShort() & 0xFFFF;
        ime = reader.readByte() != 0;
        halted = reader.readByte() != 0;
        haltBug = reader.readByte() != 0;
        eiDelay = reader.readByte() & 0xFF;
    }

    /**
     * Статическая таблица скважностей для тестов APU не используется;
     * оставлена приватной константой, чтобы не дублировать её в APU.
     */
    static int dutyBit(int duty, int position) {
        return DUTY_TABLE[duty & 3][position & 7];
    }
}
