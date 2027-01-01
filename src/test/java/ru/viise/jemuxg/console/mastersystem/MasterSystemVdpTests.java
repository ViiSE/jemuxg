package ru.viise.jemuxg.console.mastersystem;

import ru.viise.jemuxg.hardware.video.vdp_sms.SmsVdp;

/**
 * Тесты VDP SMS: порты, CRAM, регистры, прерывания и рендер Mode 4.
 */
public final class MasterSystemVdpTests {

    private static int checks;

    private MasterSystemVdpTests() {
    }

    public static void main(String[] args) {
        portsAndCram();
        registersAndInterrupts();
        lineInterrupt();
        backgroundAndScroll();
        sprites();
        System.out.println("Master System VDP tests OK, checks=" + checks);
    }

    private static SmsVdp baseVdp() {
        SmsVdp vdp = new SmsVdp();
        vdp.setRegister(0, 0x04);
        vdp.setRegister(1, 0x60);
        vdp.setRegister(2, 0xFF);
        vdp.setRegister(5, 0xFF);
        vdp.setRegister(6, 0xFB);
        vdp.setRegister(7, 0x00);
        return vdp;
    }

    private static void setColor(SmsVdp vdp, int index, int value) {
        vdp.setCram(index, value);
    }

    private static void portsAndCram() {
        MasterSystemMachine m = MasterSystemTestSupport.machine(
                MasterSystemTestSupport.loopRom());
        m.bus().out(0xBF, 0x00);
        m.bus().out(0xBF, 0xC0);
        m.bus().out(0xBE, 0x03); // красный
        m.bus().out(0xBE, 0x0C); // зелёный
        byte[] cram = m.vdp().cramSnapshot();
        check((cram[0] & 0xFF) == 0x03 && (cram[1] & 0xFF) == 0x0C,
                "CRAM is written through data port with command 0xC0");
        check(SmsVdp.colorToArgb(0x03) == 0xFFFF0000
                        && SmsVdp.colorToArgb(0x0C) == 0xFF00FF00
                        && SmsVdp.colorToArgb(0x30) == 0xFF0000FF,
                "SMS --BBGGRR color converts to ARGB");
        m.bus().out(0xBF, 0x34);
        m.bus().out(0xBF, 0x52); // адрес 0x1234, запись VRAM
        m.bus().out(0xBE, 0xAA);
        m.bus().out(0xBE, 0xBB);
        check(m.vdp().vramValue(0x1234) == 0xAA
                        && m.vdp().vramValue(0x1235) == 0xBB,
                "VRAM write auto-increments the address");
        m.bus().out(0xBF, 0x34);
        m.bus().out(0xBF, 0x12); // чтение VRAM
        check(m.bus().in(0xBE) == 0xAA && m.bus().in(0xBE) == 0xBB,
                "VRAM read returns sequential bytes");
        check(m.bus().in(0x7E) == m.vdp().vCounter()
                        && m.bus().in(0x7F) == m.vdp().hCounter(),
                "V/H counter ports are readable");
    }

    private static void registersAndInterrupts() {
        MasterSystemMachine m = MasterSystemTestSupport.machine(
                MasterSystemTestSupport.loopRom());
        m.bus().out(0xBF, 0x36);
        m.bus().out(0xBF, 0x80); // R0=0x36
        m.bus().out(0xBF, 0xE0);
        m.bus().out(0xBF, 0x81); // R1=0xE0 (display + VBlank IRQ)
        check(m.vdp().register(0) == 0x36 && m.vdp().register(1) == 0xE0,
                "control port writes VDP registers");
        check(m.vdp().displayEnabled() && m.vdp().mode4(),
                "R0/R1 enable Mode 4 and display");

        SmsVdp vdp = new SmsVdp();
        vdp.setRegister(0, 0x04);
        vdp.setRegister(1, 0xE0);
        vdp.beginFrame();
        for (int line = 0; line <= 191; line++) {
            vdp.beginLine(line);
        }
        check((vdp.status() & SmsVdp.STATUS_VBLANK) == 0 && !vdp.irq(),
                "VBlank flag is clear during active display");
        vdp.beginLine(192);
        check((vdp.status() & SmsVdp.STATUS_VBLANK) != 0 && vdp.irq(),
                "line 192 sets VBlank flag and IRQ");
        int status = vdp.readStatus();
        check((status & SmsVdp.STATUS_VBLANK) != 0
                        && (vdp.status() & SmsVdp.STATUS_VBLANK) == 0
                        && !vdp.irq(),
                "reading status clears VBlank flag and IRQ");

        SmsVdp masked = new SmsVdp();
        masked.setRegister(0, 0x04);
        masked.setRegister(1, 0xC0); // VBlank IRQ disabled
        masked.beginFrame();
        for (int line = 0; line <= 192; line++) {
            masked.beginLine(line);
        }
        check((masked.status() & SmsVdp.STATUS_VBLANK) != 0 && !masked.irq(),
                "VBlank flag sets without IRQ when R1 bit 5 is clear");
    }

    private static void lineInterrupt() {
        SmsVdp vdp = new SmsVdp();
        vdp.setRegister(0, 0x14); // Mode 4 + line IRQ enable
        vdp.setRegister(1, 0x60);
        vdp.setRegister(10, 0x05);
        vdp.beginFrame();
        for (int line = 0; line < 5; line++) {
            vdp.beginLine(line);
        }
        check((vdp.status() & SmsVdp.STATUS_LINE) == 0 && !vdp.irq(),
                "line IRQ is not raised before counter underflow");
        vdp.beginLine(5);
        check((vdp.status() & SmsVdp.STATUS_LINE) != 0 && vdp.irq(),
                "line IRQ is raised when counter reaches R10");
        vdp.readStatus();
        check(!vdp.irq(), "reading status clears line IRQ");
    }

    private static void backgroundAndScroll() {
        SmsVdp vdp = baseVdp();
        setColor(vdp, 0, 0x00);          // фон
        setColor(vdp, 1, 0x03);          // красный
        setColor(vdp, 16, 0x30);         // backdrop синий
        // Тайл 1: пиксель 0 ряда 0 цвета 1 (красный).
        vdp.setVram(32, 0x80);
        // Name table: (0,0) = tile 1.
        vdp.setVram(0x3800, 0x01);
        vdp.setVram(0x3801, 0x00);
        vdp.beginFrame();
        vdp.beginLine(0);
        int[] fb = vdp.framebufferArgb();
        check(fb[0] == 0xFFFF0000 && fb[1] == 0xFF000000,
                "Mode 4 background tile renders with palette 0 color 1");

        // Scroll X = 8: тайл из колонки 0 появляется у правого края.
        vdp.setRegister(8, 8);
        vdp.beginLine(0);
        check(vdp.framebufferArgb()[8] == 0xFFFF0000,
                "horizontal scroll shifts background tiles in Sega direction");
        vdp.setRegister(8, 0);

        // Вертикальный scroll: R9=8 показывает строку name table 1 вверху.
        vdp.setVram(0x3840, 0x01);
        vdp.setVram(0x3841, 0x00);
        vdp.setRegister(9, 8);
        vdp.beginLine(0);
        check(vdp.framebufferArgb()[0] == 0xFFFF0000,
                "vertical scroll uses R9 addition direction");
        vdp.setRegister(9, 0);

        // Левая колонка скрыта (R0 bit5): в x<8 backdrop.
        vdp.setRegister(0, 0x24);
        vdp.beginLine(16);
        check(vdp.framebufferArgb()[16 * 256 + 0] == 0xFF0000FF,
                "R0 bit 5 blanks leftmost 8 pixels with backdrop color");
        vdp.setRegister(0, 0x04);
    }

    private static void sprites() {
        SmsVdp vdp = baseVdp();
        setColor(vdp, 16 + 1, 0x0C); // палитра спрайтов: зелёный
        // Спрайт-тайл 2 в области спрайтовых паттернов (R6=FB -> 0x0000).
        vdp.setVram(2 * 32, 0x80);
        // SAT: Y[0]=0 (верх на строке 1), X[0]=0, tile[0]=2.
        vdp.setVram(0x3F00, 0x00);
        vdp.setVram(0x3F80, 0x00);
        vdp.setVram(0x3F81, 0x02);
        vdp.beginFrame();
        vdp.beginLine(0);
        check(vdp.framebufferArgb()[0] == 0xFF000000,
                "sprite is not visible on line 0 when Y+1 = 1");
        vdp.beginLine(1);
        check(vdp.framebufferArgb()[256] == 0xFF00FF00,
                "sprite at Y=0 is drawn from line 1 with sprite palette");

        // Overflow: 9 спрайтов на строке.
        SmsVdp over = baseVdp();
        for (int i = 0; i < 9; i++) {
            over.setVram(0x3F00 + i, 10);
            over.setVram(0x3F80 + i * 2, (i * 10) & 0xFF);
            over.setVram(0x3F80 + i * 2 + 1, 2);
        }
        over.beginFrame();
        over.beginLine(11);
        check((over.status() & SmsVdp.STATUS_OVERFLOW) != 0,
                "ninth sprite on a line sets overflow flag");

        // Collision: два непрозрачных спрайта в одной точке.
        SmsVdp col = baseVdp();
        setColor(col, 16 + 1, 0x0C);
        col.setVram(2 * 32, 0x80);
        for (int i = 0; i < 2; i++) {
            col.setVram(0x3F00 + i, 20);
            col.setVram(0x3F80 + i * 2, 30);
            col.setVram(0x3F80 + i * 2 + 1, 2);
        }
        col.beginFrame();
        col.beginLine(21);
        check((col.status() & SmsVdp.STATUS_COLLISION) != 0,
                "overlapping opaque sprites set collision flag");

        // Приоритет фонового тайла (bit 12) над спрайтом.
        SmsVdp prio = baseVdp();
        setColor(prio, 1, 0x03);       // красный BG
        setColor(prio, 16 + 1, 0x0C);  // зелёный спрайт
        prio.setVram(32, 0x80);        // BG tile 1, row 0
        prio.setVram(36, 0x80);        // BG tile 1, row 1
        prio.setVram(2 * 32, 0x80);    // sprite tile 2
        prio.setVram(0x3800, 0x01);
        prio.setVram(0x3801, 0x10);    // priority bit 12
        prio.setVram(0x3F00, 0x00);
        prio.setVram(0x3F80, 0x00);
        prio.setVram(0x3F81, 0x02);
        prio.beginFrame();
        prio.beginLine(1);
        check(prio.framebufferArgb()[256] == 0xFFFF0000,
                "background priority bit hides sprite");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError("FAILED: " + message);
        }
        checks++;
        System.out.println("OK: " + message);
    }
}
