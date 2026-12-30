package ru.viise.jemuxg.console.gameboy;

import ru.viise.jemuxg.api.hardware.Button;
import ru.viise.jemuxg.core.input.SimpleController;

/**
 * Тесты таймера (DIV/TIMA/TMA/TAC) и джойпада Game Boy.
 */
public final class GameBoyTimerInputTests {

    private static int checks;

    private GameBoyTimerInputTests() {
    }

    public static void main(String[] args) {
        dividerAndTima();
        timerInterrupt();
        joypadDirections();
        joypadActions();
        System.out.println("Game Boy timer/input tests OK, checks=" + checks);
    }

    private static GameBoyMachine machine() {
        return GameBoyTestSupport.machine(
                GameBoyTestSupport.romWithProgram(0x8000, 0x00, 0, "TIMER",
                        new byte[]{(byte) 0x18, (byte) 0xFE}));
    }

    private static void dividerAndTima() {
        GameBoyMachine machine = machine();
        GameBoyBus bus = machine.bus();
        bus.write(0xFFFF, 0x00);
        check(bus.read(0xFF04) == 0xAB, "DIV starts at 0xAB after HLE boot");
        bus.write(0xFF04, 0x00);
        check(bus.read(0xFF04) == 0x00, "writing DIV resets it to zero");
        bus.tick(1024);
        check(bus.read(0xFF04) == 4, "DIV increments once every 256 T-cycles");

        bus.write(0xFF04, 0x00);
        bus.write(0xFF05, 0xFE);
        bus.write(0xFF06, 0x55);
        bus.write(0xFF07, 0x00);
        bus.tick(4096);
        check(bus.read(0xFF05) == 0xFE, "TIMA does not increment while TAC is disabled");
        check(bus.read(0xFF07) == 0xF8, "TAC disabled reads back with upper bits set");

        bus.write(0xFF04, 0x00);
        bus.write(0xFF05, 0xFE);
        bus.write(0xFF07, 0x04);
        check(bus.read(0xFF07) == 0xFC, "TAC keeps enable and clock select bits");
        bus.tick(1024);
        check(bus.read(0xFF05) == 0xFF, "TIMA increments every 1024 cycles in mode 00");
        bus.tick(1024 + 8);
        check(bus.read(0xFF05) == 0x55, "TIMA overflow reloads from TMA");
        check(bus.read(0xFF06) == 0x55, "TMA keeps its reload value");
    }

    private static void timerInterrupt() {
        GameBoyMachine machine = machine();
        GameBoyBus bus = machine.bus();
        bus.write(0xFF0F, 0x00);
        bus.write(0xFFFF, 0x04);
        bus.write(0xFF05, 0xFF);
        bus.write(0xFF06, 0x00);
        bus.write(0xFF07, 0x04);
        bus.tick(1024 + 8);
        check((bus.interruptFlag() & 0x04) != 0,
                "TIMA overflow sets interrupt flag bit 2");
        check(bus.pendingInterrupts() == 0x04,
                "pending interrupts combine IF and IE");
        bus.acknowledgeInterrupt(2);
        check((bus.interruptFlag() & 0x04) == 0
                        && bus.pendingInterrupts() == 0,
                "acknowledging clears the interrupt flag bit");
    }

    private static void joypadDirections() {
        GameBoyMachine machine = machine();
        GameBoyBus bus = machine.bus();
        SimpleController controller = new SimpleController();
        machine.connectController(0, controller);
        bus.write(0xFF0F, 0x00);
        bus.write(0xFF00, 0x20);
        check(bus.read(0xFF00) == 0xEF, "no buttons pressed reads lines high");
        controller.press(Button.RIGHT);
        check(bus.read(0xFF00) == 0xEE, "Right pulls bit 0 low");
        controller.releaseAll();
        controller.press(Button.LEFT);
        check(bus.read(0xFF00) == 0xED, "Left pulls bit 1 low");
        controller.releaseAll();
        controller.press(Button.UP);
        check(bus.read(0xFF00) == 0xEB, "Up pulls bit 2 low");
        controller.releaseAll();
        controller.press(Button.DOWN);
        check(bus.read(0xFF00) == 0xE7, "Down pulls bit 3 low");
        controller.releaseAll();

        bus.tick(4);
        bus.write(0xFF0F, 0x00);
        controller.press(Button.A);
        bus.tick(4);
        check(bus.read(0xFF00) == 0xEF,
                "action buttons are not visible while directions are selected");
        check((bus.interruptFlag() & 0x10) == 0,
                "unselected action button does not raise joypad IRQ");
        bus.write(0xFF00, 0x10);
        check(bus.read(0xFF00) == 0xDE, "A pulls bit 0 low in action group");
        check((bus.interruptFlag() & 0x10) != 0,
                "selected button transition raises joypad IRQ bit 4");
        controller.releaseAll();
    }

    private static void joypadActions() {
        GameBoyMachine machine = machine();
        GameBoyBus bus = machine.bus();
        SimpleController controller = new SimpleController();
        machine.connectController(0, controller);
        bus.write(0xFF00, 0x10);
        bus.write(0xFF0F, 0x00);
        controller.press(Button.A);
        check(bus.read(0xFF00) == 0xDE, "A maps to bit 0");
        controller.releaseAll();
        controller.press(Button.B);
        check(bus.read(0xFF00) == 0xDD, "B maps to bit 1");
        controller.releaseAll();
        controller.press(Button.SELECT);
        check(bus.read(0xFF00) == 0xDB, "Select maps to bit 2");
        controller.releaseAll();
        controller.press(Button.START);
        check(bus.read(0xFF00) == 0xD7, "Start maps to bit 3");
        controller.releaseAll();
        check(bus.read(0xFF00) == 0xDF, "no action buttons pressed reads lines high");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError("FAILED: " + message);
        }
        checks++;
        System.out.println("OK: " + message);
    }
}
