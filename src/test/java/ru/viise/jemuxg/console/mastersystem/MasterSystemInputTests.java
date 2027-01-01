package ru.viise.jemuxg.console.mastersystem;

import ru.viise.jemuxg.api.hardware.Button;
import ru.viise.jemuxg.api.hardware.PanelSwitch;
import ru.viise.jemuxg.api.hardware.SwitchPanel;
import ru.viise.jemuxg.core.input.SimpleController;

/**
 * Тесты ввода SMS: порты DC/DD, TH/TR и Pause NMI.
 */
public final class MasterSystemInputTests {

    private static int checks;

    private MasterSystemInputTests() {
    }

    public static void main(String[] args) {
        controllerPorts();
        ioControlPins();
        pauseNmi();
        System.out.println("Master System input tests OK, checks=" + checks);
    }

    private static void controllerPorts() {
        MasterSystemMachine m = MasterSystemTestSupport.machine(
                MasterSystemTestSupport.loopRom());
        SimpleController p1 = new SimpleController();
        SimpleController p2 = new SimpleController();
        m.connectController(0, p1);
        m.connectController(1, p2);
        check(m.bus().in(0xDC) == 0xFF && m.bus().in(0xDD) == 0xFF,
                "released controllers read active-high lines");
        p1.press(Button.UP);
        check((m.bus().in(0xDC) & 0x01) == 0, "P1 Up is bit 0 of DC");
        p1.releaseAll();
        p1.press(Button.DOWN);
        check((m.bus().in(0xDC) & 0x02) == 0, "P1 Down is bit 1 of DC");
        p1.releaseAll();
        p1.press(Button.LEFT);
        check((m.bus().in(0xDC) & 0x04) == 0, "P1 Left is bit 2 of DC");
        p1.releaseAll();
        p1.press(Button.RIGHT);
        check((m.bus().in(0xDC) & 0x08) == 0, "P1 Right is bit 3 of DC");
        p1.releaseAll();
        p1.press(Button.A);
        check((m.bus().in(0xDC) & 0x10) == 0, "P1 Button 1 is bit 4 of DC");
        p1.releaseAll();
        p1.press(Button.B);
        check((m.bus().in(0xDC) & 0x20) == 0, "P1 Button 2 is bit 5 of DC");
        p1.releaseAll();
        p2.press(Button.UP);
        check((m.bus().in(0xDC) & 0x40) == 0
                        && (m.bus().in(0xDD) & 0x40) != 0,
                "P2 Up is bit 6 of DC");
        p2.releaseAll();
        p2.press(Button.DOWN);
        check((m.bus().in(0xDC) & 0x80) == 0, "P2 Down is bit 7 of DC");
        p2.releaseAll();
        p2.press(Button.LEFT);
        check((m.bus().in(0xDD) & 0x01) == 0, "P2 Left is bit 0 of DD");
        p2.releaseAll();
        p2.press(Button.RIGHT);
        check((m.bus().in(0xDD) & 0x02) == 0, "P2 Right is bit 1 of DD");
        p2.releaseAll();
        p2.press(Button.A);
        check((m.bus().in(0xDD) & 0x04) == 0, "P2 Button 1 is bit 2 of DD");
        p2.releaseAll();
        p2.press(Button.B);
        check((m.bus().in(0xDD) & 0x08) == 0, "P2 Button 2 is bit 3 of DD");
        p2.releaseAll();
        check(m.bus().in(0xC0) == m.bus().in(0xDC)
                        && m.bus().in(0xC1) == m.bus().in(0xDD),
                "controller ports mirror through 0xC0-0xFF");
    }

    private static void ioControlPins() {
        MasterSystemMachine m = MasterSystemTestSupport.machine(
                MasterSystemTestSupport.loopRom());
        // Port A TH output low, direction output (bit1=0), B TH input.
        m.bus().out(0x3F, 0x08); // B TH input, A TH output low
        check((m.bus().in(0xDD) & 0x40) == 0,
                "output TH pin low reads 0 in DD bit 6");
        m.bus().out(0x3F, 0x28); // A TH output high
        check((m.bus().in(0xDD) & 0x40) != 0,
                "output TH pin high reads 1 in DD bit 6");
        m.bus().out(0x3F, 0x0F); // both TH inputs
        check((m.bus().in(0xDD) & 0xC0) == 0xC0,
                "input TH pins read 1 without light gun");
    }

    private static void pauseNmi() {
        byte[] program = new byte[0x90];
        // JP 0x0080
        program[0] = (byte) 0xC3;
        program[1] = (byte) 0x80;
        program[2] = 0x00;
        // NMI handler at 0x0066: INC (C000); RETN
        int h = 0x66;
        program[h++] = 0x21; // LD HL,C000
        program[h++] = 0x00;
        program[h++] = (byte) 0xC0;
        program[h++] = 0x34; // INC (HL)
        program[h++] = (byte) 0xED;
        program[h++] = 0x45; // RETN
        // loop at 0x0080
        program[0x80] = 0x18;
        program[0x81] = (byte) 0xFE;
        MasterSystemMachine m = MasterSystemTestSupport.machine(
                MasterSystemTestSupport.romWithProgram(8192, program));
        TestPanel panel = new TestPanel();
        m.connectPanel(panel);
        m.reset();
        m.runFrame();
        check(m.bus().ram().read(0) == 0,
                "NMI does not fire without Pause press");
        panel.pause = true;
        m.runFrame();
        check(m.bus().ram().read(0) == 1,
                "Pause button fires NMI handler");
        m.runFrame();
        check(m.bus().ram().read(0) == 1,
                "held Pause does not retrigger NMI every frame");
        panel.pause = false;
        m.runFrame();
        panel.pause = true;
        m.runFrame();
        check(m.bus().ram().read(0) == 2,
                "second Pause press fires another NMI");
    }

    private static final class TestPanel implements SwitchPanel {
        private boolean pause;

        @Override
        public boolean pressed(PanelSwitch button) {
            return button == PanelSwitch.PAUSE && pause;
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
