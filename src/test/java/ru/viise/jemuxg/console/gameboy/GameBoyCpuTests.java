package ru.viise.jemuxg.console.gameboy;

/**
 * Тесты процессора Sharp LR35902 на синтетических программах:
 * ALU/DAA, 16-битная арифметика, стек и вызовы, прерывания, HALT и HALT bug.
 */
public final class GameBoyCpuTests {

    private static int checks;

    private GameBoyCpuTests() {
    }

    public static void main(String[] args) {
        aluAndRotates();
        callAndStack();
        vblankInterrupt();
        haltBug();
        registersSnapshot();
        System.out.println("Game Boy CPU tests OK, checks=" + checks);
    }

    private static void aluAndRotates() {
        byte[] program = {
                0x3E, 0x0F,             // LD A,0x0F
                (byte) 0xC6, 0x01,      // ADD A,0x01
                0x27,                   // DAA -> 0x16
                (byte) 0xEA, 0x00, (byte) 0xC0, // LD (C000),A
                0x3E, (byte) 0x99,      // LD A,0x99
                (byte) 0xD6, 0x01,      // SUB 0x01
                0x27,                   // DAA -> 0x98
                (byte) 0xEA, 0x01, (byte) 0xC0,
                0x21, 0x34, 0x12,       // LD HL,0x1234
                0x01, 0x01, 0x00,       // LD BC,0x0001
                0x09,                   // ADD HL,BC -> 0x1235
                0x7C,                   // LD A,H
                (byte) 0xEA, 0x02, (byte) 0xC0,
                0x7D,                   // LD A,L
                (byte) 0xEA, 0x03, (byte) 0xC0,
                0x37,                   // SCF
                0x3E, (byte) 0x80,      // LD A,0x80
                0x17,                   // RLA -> 0x01, carry=1
                (byte) 0xEA, 0x04, (byte) 0xC0,
                (byte) 0xCB, 0x37,      // SWAP A -> 0x10
                (byte) 0xEA, 0x05, (byte) 0xC0,
                0x06, 0x05,             // LD B,5
                (byte) 0x80,             // ADD A,B -> 0x15
                (byte) 0xEA, 0x06, (byte) 0xC0,
                (byte) 0x18, (byte) 0xFE // JR -2
        };
        GameBoyMachine machine = GameBoyTestSupport.machine(
                GameBoyTestSupport.romWithProgram(0x8000, 0x00, 0, "ALU", program));
        machine.runCycles(400);
        byte[] wram = machine.bus().wramSnapshot();
        check((wram[0] & 0xFF) == 0x16, "DAA after ADD gives 0x16");
        check((wram[1] & 0xFF) == 0x98, "DAA after SUB gives 0x98");
        check((wram[2] & 0xFF) == 0x12 && (wram[3] & 0xFF) == 0x35,
                "16-bit ADD HL,BC result is stored");
        check((wram[4] & 0xFF) == 0x01, "RLA rotates through carry");
        check((wram[5] & 0xFF) == 0x10, "CB SWAP A swaps nibbles");
        check((wram[6] & 0xFF) == 0x15, "8-bit register addition works");
    }

    private static void callAndStack() {
        byte[] rom = GameBoyTestSupport.romWithProgram(0x8000, 0x00, 0, "CALL",
                new byte[]{
                        (byte) 0xCD, 0x00, 0x02, // CALL 0x0200
                        0x3E, (byte) 0xAA,       // LD A,0xAA
                        (byte) 0xEA, 0x11, (byte) 0xC0,
                        (byte) 0x18, (byte) 0xFE
                });
        byte[] subroutine = {
                0x3E, 0x7E,
                (byte) 0xEA, 0x10, (byte) 0xC0,
                (byte) 0xC9                   // RET
        };
        System.arraycopy(subroutine, 0, rom, 0x0200, subroutine.length);
        GameBoyMachine machine = GameBoyTestSupport.machine(rom);
        machine.runCycles(300);
        byte[] wram = machine.bus().wramSnapshot();
        check((wram[0x10] & 0xFF) == 0x7E, "CALL enters the subroutine");
        check((wram[0x11] & 0xFF) == 0xAA, "RET returns to the caller");
        check(machine.cpu().sp() == 0xFFFE,
                "stack pointer is restored after CALL/RET");
    }

    private static void vblankInterrupt() {
        byte[] rom = GameBoyTestSupport.romWithProgram(0x8000, 0x00, 0, "IRQ",
                new byte[]{
                        0x3E, 0x01,
                        (byte) 0xEA, (byte) 0xFF, (byte) 0xFF, // IE=1 VBlank
                        (byte) 0xAF,                  // XOR A
                        (byte) 0xE0, 0x0F,            // clear IF
                        (byte) 0xFB,                  // EI
                        0x76,                         // HALT
                        0x3E, 0x55,
                        (byte) 0xEA, 0x20, (byte) 0xC0,
                        (byte) 0x18, (byte) 0xFE
                });
        byte[] handler = {
                (byte) 0xF5,                  // PUSH AF
                0x3E, 0x42,
                (byte) 0xEA, 0x21, (byte) 0xC0,
                (byte) 0xF1,                  // POP AF
                (byte) 0xD9                   // RETI
        };
        System.arraycopy(handler, 0, rom, 0x0040, handler.length);
        GameBoyMachine machine = GameBoyTestSupport.machine(rom);
        machine.runFrame();
        machine.runFrame();
        byte[] wram = machine.bus().wramSnapshot();
        check((wram[0x21] & 0xFF) == 0x42, "VBlank interrupt jumps to 0x0040");
        check((wram[0x20] & 0xFF) == 0x55, "RETI returns after HALT");
        check(machine.cpu().ime(), "IME is enabled again after RETI");
    }

    private static void haltBug() {
        byte[] program = {
                0x3E, 0x04,
                (byte) 0xEA, (byte) 0xFF, (byte) 0xFF, // IE = timer
                (byte) 0xEA, 0x0F, (byte) 0xFF,       // IF = timer pending
                0x3E, 0x01,                           // A = 1
                0x76,                                 // HALT with IME=0 and pending IRQ
                0x3C,                                 // INC A (executed twice due to halt bug)
                (byte) 0xEA, 0x30, (byte) 0xC0,
                (byte) 0x18, (byte) 0xFE
        };
        GameBoyMachine machine = GameBoyTestSupport.machine(
                GameBoyTestSupport.romWithProgram(0x8000, 0x00, 0, "HALTBUG", program));
        machine.runCycles(200);
        check((machine.bus().wramSnapshot()[0x30] & 0xFF) == 3,
                "HALT bug executes the following INC A twice");
    }

    private static void registersSnapshot() {
        GameBoyMachine machine = GameBoyTestSupport.machine(
                GameBoyTestSupport.romWithProgram(0x8000, 0x00, 0, "REGS",
                        new byte[]{(byte) 0x18, (byte) 0xFE}));
        var registers = machine.cpu().registers();
        check(registers.pc() == 0x0100 && registers.sp() == 0xFFFE,
                "CPU register snapshot reports PC and SP");
        check(registers.af() == 0x01B0 && registers.bc() == 0x0013
                        && registers.de() == 0x00D8 && registers.hl() == 0x014D,
                "CPU register snapshot reports 16-bit pairs");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError("FAILED: " + message);
        }
        checks++;
        System.out.println("OK: " + message);
    }
}
