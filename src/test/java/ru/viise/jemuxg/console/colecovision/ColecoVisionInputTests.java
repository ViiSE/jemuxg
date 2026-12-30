package ru.viise.jemuxg.console.colecovision;

import java.awt.event.KeyEvent;
import ru.viise.jemuxg.api.hardware.Button;
import ru.viise.jemuxg.api.hardware.KeypadKey;
import ru.viise.jemuxg.core.input.SimpleController;
import ru.viise.jemuxg.platform.input.SwingKeyboardController;

/**
 * Тесты ввода ColecoVision: режим джойстика, цифровая клавиатура,
 * выбор порта, спиннеры (D7 и IRQ), а также привязки клавиатуры.
 */
public final class ColecoVisionInputTests {

    private static int checks;

    private ColecoVisionInputTests() {
    }

    public static void main(String[] args) {
        defaultPorts();
        joystickMode();
        keypadMode();
        portSelection();
        spinner();
        keyboardBindings();
        System.out.println("ColecoVision input tests OK, checks=" + checks);
    }

    private static void defaultPorts() {
        Fixture f = new Fixture();
        check(f.bus.joyMode() == 0, "controllers start in keypad mode");
        check(f.bus.in(0xE0) == 0x7F && f.bus.in(0xE2) == 0x7F,
                "unconnected controllers read 0x7F");
        check(f.bus.in(0x80) == 0xFF && f.bus.in(0xC0) == 0xFF,
                "mode ports are write-only and read 0xFF");
        check(f.bus.in(0x00) == 0xFF && f.bus.in(0x7F) == 0xFF,
                "unmapped ports read 0xFF");
    }

    private static void joystickMode() {
        Fixture f = new Fixture();
        f.bus.connectController(0, f.controller);
        f.bus.out(0xC0, 0);
        check(f.bus.joyMode() == 1, "write 0xC0 selects joystick mode");
        check(f.bus.in(0xE0) == 0x7F, "unpressed joystick reads 0x7F");

        f.controller.press(Button.UP);
        check(f.bus.in(0xE0) == 0x7E, "joystick up clears bit 0");
        f.controller.press(Button.RIGHT);
        check(f.bus.in(0xE0) == 0x7C, "joystick right clears bit 1");
        f.controller.press(Button.DOWN);
        check(f.bus.in(0xE0) == 0x78, "joystick down clears bit 2");
        f.controller.press(Button.LEFT);
        check(f.bus.in(0xE0) == 0x70, "joystick left clears bit 3");
        f.controller.press(Button.A);
        check(f.bus.in(0xE0) == 0x30, "button A (left fire) clears bit 6");
        f.controller.press(Button.B);
        check(f.bus.in(0xE0) == 0x30, "button B is ignored in joystick mode");
        f.controller.pressKey(KeypadKey.KEY_5);
        check(f.bus.in(0xE0) == 0x30, "keypad is ignored in joystick mode");
        f.controller.releaseAll();
        check(f.bus.in(0xE0) == 0x7F, "all directions released returns 0x7F");
    }

    private static void keypadMode() {
        Fixture f = new Fixture();
        f.bus.connectController(0, f.controller);
        f.bus.out(0xC0, 0); // joystick
        f.bus.out(0x80, 0); // back to keypad
        check(f.bus.joyMode() == 0, "write 0x80 selects keypad mode");
        check(f.bus.in(0xE0) == 0x7F, "unpressed keypad reads 0x7F");

        int[] expected = {
            0x7A, 0x7D, 0x77, 0x7C, 0x72, 0x73,
            0x7E, 0x75, 0x71, 0x7B, 0x79, 0x76
        };
        for (KeypadKey key : KeypadKey.values()) {
            f.controller.releaseAll();
            f.controller.pressKey(key);
            int actual = f.bus.in(0xE0);
            check(actual == expected[key.ordinal()],
                    "key " + key + " reads 0x" + Integer.toHexString(expected[key.ordinal()])
                            + " (got 0x" + Integer.toHexString(actual) + ")");
        }

        f.controller.releaseAll();
        f.controller.pressKey(KeypadKey.KEY_0);
        f.controller.pressKey(KeypadKey.KEY_1);
        check(f.bus.in(0xE0) == 0x78,
                "multiple keys are ANDed like real hardware");

        f.controller.releaseAll();
        f.controller.press(Button.B);
        check(f.bus.in(0xE0) == 0x3F,
                "button B (right fire) clears bit 6 in keypad mode");
        f.controller.pressKey(KeypadKey.KEY_5);
        check(f.bus.in(0xE0) == 0x33,
                "key 5 and fire 2 combine in keypad mode");
        f.controller.releaseAll();
        f.controller.press(Button.UP);
        check(f.bus.in(0xE0) == 0x7F,
                "directions are ignored in keypad mode");
    }

    private static void portSelection() {
        Fixture f = new Fixture();
        SimpleController second = new SimpleController();
        f.bus.connectController(0, f.controller);
        f.bus.connectController(1, second);
        f.bus.out(0xC0, 0);

        f.controller.press(Button.UP);
        second.press(Button.DOWN);
        check(f.bus.in(0xE0) == 0x7E && f.bus.in(0xE1) == 0x7E,
                "bit 1 = 0 selects controller 1 on mirrors 0xE0/0xE1");
        check(f.bus.in(0xE2) == 0x7B && f.bus.in(0xE3) == 0x7B,
                "bit 1 = 1 selects controller 2 on 0xE2/0xE3");
        check(f.bus.in(0xE4) == 0x7E && f.bus.in(0xE5) == 0x7E,
                "0xE4/0xE5 mirror controller 1");
        check(f.bus.in(0xE6) == 0x7B && f.bus.in(0xE7) == 0x7B,
                "0xE6/0xE7 mirror controller 2");
        check(f.bus.in(0xEC) == 0x7E && f.bus.in(0xEE) == 0x7B,
                "higher port mirrors keep bit 1 selection");
    }

    private static void spinner() {
        Fixture f = new Fixture();
        f.controller.setPaddlePosition(500);
        f.controller.setPaddleMode(true);
        f.bus.connectController(0, f.controller);
        f.bus.tickSpinner(ColecoVisionConstants.SPINNER_SCAN_CYCLES);
        check(!f.bus.spinnerPulse(0) && !f.bus.spinnerIrq(),
                "first scan only captures the initial position");
        check(f.bus.in(0xE0) == 0x7F,
                "stationary spinner does not set D7");

        f.controller.setPaddlePosition(516); // 16 units -> 2 pulses
        f.bus.tickSpinner(ColecoVisionConstants.SPINNER_SCAN_CYCLES);
        check(f.bus.spinnerPulse(0),
                "spinner movement starts a D7 pulse");
        check(f.bus.spinnerIrq(),
                "spinner pulse raises IRQ");
        check(f.bus.in(0xE0) == 0xFF,
                "D7 pulse sets bit 7 on controller read");
        check(!f.bus.spinnerPulse(1),
                "spinner port 1 stays idle");

        f.bus.tickSpinner(ColecoVisionConstants.SPINNER_PULSE_CYCLES);
        check(!f.bus.spinnerPulse(0),
                "D7 pulse ends after about 500 microseconds");
        check(!f.bus.spinnerIrq(),
                "IRQ pulse ends after about 11 microseconds");
        check(f.bus.in(0xE0) == 0x7F,
                "D7 returns low after the pulse");

        f.bus.tickSpinner(ColecoVisionConstants.SPINNER_COOLDOWN_CYCLES + 1);
        check(f.bus.spinnerPulse(0),
                "the second queued pulse starts after cooldown");
        f.bus.tickSpinner(ColecoVisionConstants.SPINNER_PULSE_CYCLES);
        f.bus.tickSpinner(ColecoVisionConstants.SPINNER_COOLDOWN_CYCLES + 1);
        check(!f.bus.spinnerPulse(0),
                "no extra pulses are generated without movement");

        Fixture off = new Fixture();
        off.controller.setPaddlePosition(500);
        off.controller.setPaddleMode(false);
        off.bus.connectController(0, off.controller);
        off.bus.tickSpinner(ColecoVisionConstants.SPINNER_SCAN_CYCLES);
        off.controller.setPaddlePosition(700);
        off.bus.tickSpinner(ColecoVisionConstants.SPINNER_SCAN_CYCLES);
        check(!off.bus.spinnerPulse(0) && !off.bus.spinnerIrq(),
                "paddleMode=false disables spinner pulses");
        check(off.bus.in(0xE0) == 0x7F,
                "standard controller never sets D7");

        Fixture secondPort = new Fixture();
        secondPort.controller.setPaddleMode(true);
        secondPort.bus.connectController(1, secondPort.controller);
        secondPort.bus.tickSpinner(ColecoVisionConstants.SPINNER_SCAN_CYCLES);
        secondPort.controller.setPaddlePosition(200);
        secondPort.bus.tickSpinner(ColecoVisionConstants.SPINNER_SCAN_CYCLES);
        check(secondPort.bus.spinnerPulse(1) && secondPort.bus.spinnerIrq(),
                "spinner works on port 2");
        check(secondPort.bus.in(0xE2) == 0xFF && secondPort.bus.in(0xE0) == 0x7F,
                "port 2 spinner sets D7 only on port 2 reads");
    }

    private static void keyboardBindings() {
        SimpleController controller = new SimpleController();
        SwingKeyboardController keyboard = new SwingKeyboardController(controller);

        check(controller.pressed(Button.LEFT) == false
                        && controller.keyPressed(KeypadKey.KEY_0) == false,
                "controller starts released");
        check(keyboard.handleKeyPressed(KeyEvent.VK_LEFT)
                        && controller.pressed(Button.LEFT),
                "arrow keys still map to joystick direction");
        check(keyboard.handleKeyPressed(KeyEvent.VK_Z) && controller.pressed(Button.A),
                "Z maps to button A");
        check(keyboard.handleKeyPressed(KeyEvent.VK_X) && controller.pressed(Button.B),
                "X maps to button B");
        check(keyboard.handleKeyPressed(KeyEvent.VK_ENTER)
                        && controller.pressed(Button.START),
                "Enter maps to Start");
        check(keyboard.handleKeyPressed(KeyEvent.VK_BACK_SPACE)
                        && controller.pressed(Button.SELECT),
                "Backspace maps to Select");
        check(keyboard.handleKeyPressed(KeyEvent.VK_7)
                        && controller.keyPressed(KeypadKey.KEY_7),
                "digit 7 maps to keypad 7");
        check(keyboard.handleKeyPressed(KeyEvent.VK_NUMPAD3)
                        && controller.keyPressed(KeypadKey.KEY_3),
                "numpad 3 maps to keypad 3");
        check(keyboard.handleKeyPressed(KeyEvent.VK_MULTIPLY)
                        && controller.keyPressed(KeypadKey.STAR),
                "numpad multiply maps to *");
        check(keyboard.handleKeyPressed(KeyEvent.VK_ADD)
                        && controller.keyPressed(KeypadKey.HASH),
                "numpad add maps to #");
        check(keyboard.handleKeyReleased(KeyEvent.VK_7)
                        && !controller.keyPressed(KeypadKey.KEY_7),
                "releasing digit 7 clears keypad 7");
        check(keyboard.handleKeyReleased(KeyEvent.VK_LEFT)
                        && !controller.pressed(Button.LEFT),
                "releasing arrow clears joystick direction");
        check(!keyboard.handleKeyPressed(KeyEvent.VK_F1),
                "unbound key is ignored");
        keyboard.releaseAll();
        check(!controller.pressed(Button.A) && !controller.keyPressed(KeypadKey.STAR),
                "releaseAll clears buttons and keypad keys");
    }

    private static final class Fixture {
        private final ColecoVisionBus bus = new ColecoVisionBus(
                new ru.viise.jemuxg.console.colecovision.cartridge
                        .ColecoVisionCartridgeSlot(),
                new ru.viise.jemuxg.console.colecovision.bios.ColecoVisionBiosSlot());
        private final SimpleController controller = new SimpleController();
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError("FAILED: " + message);
        }
        checks++;
        System.out.println("OK: " + message);
    }
}
