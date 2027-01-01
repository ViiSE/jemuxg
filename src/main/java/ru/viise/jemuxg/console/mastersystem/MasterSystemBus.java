package ru.viise.jemuxg.console.mastersystem;

import java.util.Objects;
import ru.viise.jemuxg.api.Stateful;
import ru.viise.jemuxg.api.debug.StateReader;
import ru.viise.jemuxg.api.debug.StateWriter;
import ru.viise.jemuxg.api.hardware.Button;
import ru.viise.jemuxg.api.hardware.Controller;
import ru.viise.jemuxg.api.hardware.PanelSwitch;
import ru.viise.jemuxg.api.hardware.SwitchPanel;
import ru.viise.jemuxg.console.mastersystem.bios.MasterSystemBiosSlot;
import ru.viise.jemuxg.console.mastersystem.cartridge.MasterSystemCartridgeSlot;
import ru.viise.jemuxg.core.memory.Ram;
import ru.viise.jemuxg.hardware.audio.sn76489.Sn76489;
import ru.viise.jemuxg.hardware.cpu.z80.Z80Bus;
import ru.viise.jemuxg.hardware.video.vdp_sms.SmsVdp;

/**
 * Шина Sega Master System: карта памяти, порты VDP/PSG/ввода,
 * Sega mapper через слот картриджа и BIOS overlay.
 */
public final class MasterSystemBus implements Z80Bus, Stateful {

    private static final int STATE_MAGIC = 0x534D5342;
    private static final int STATE_VERSION = 1;

    private final MasterSystemCartridgeSlot cartridgeSlot;
    private final MasterSystemBiosSlot biosSlot;
    private final Ram ram = new Ram(MasterSystemConstants.RAM_SIZE);
    private final SmsVdp vdp;
    private final Sn76489 psg;
    private final Controller[] controllers = new Controller[2];
    private SwitchPanel panel;
    private Runnable irqClear = () -> {
    };

    private int memoryControl;
    private int ioControl;

    public MasterSystemBus(MasterSystemCartridgeSlot cartridgeSlot,
            MasterSystemBiosSlot biosSlot, SmsVdp vdp, Sn76489 psg) {
        this.cartridgeSlot = Objects.requireNonNull(cartridgeSlot, "cartridgeSlot");
        this.biosSlot = Objects.requireNonNull(biosSlot, "biosSlot");
        this.vdp = Objects.requireNonNull(vdp, "vdp");
        this.psg = Objects.requireNonNull(psg, "psg");
        reset();
    }

    public void reset() {
        ram.clear();
        memoryControl = 0;
        ioControl = 0x0F;
        cartridgeSlot.resetMapper();
    }

    public int memoryControl() {
        return memoryControl;
    }

    public int ioControl() {
        return ioControl;
    }

    @Override
    public int read(int address) {
        address &= 0xFFFF;
        if (address < 0x2000 && biosSlot.isPresent()
                && (memoryControl & 0x08) == 0) {
            return biosSlot.read(address);
        }
        if (address < 0xC000) {
            return cartridgeSlot.read(address);
        }
        return ram.read(address & (MasterSystemConstants.RAM_SIZE - 1));
    }

    @Override
    public void write(int address, int value) {
        address &= 0xFFFF;
        value &= 0xFF;
        if (address < 0xC000) {
            cartridgeSlot.write(address, value);
            return;
        }
        int ramAddress = address & (MasterSystemConstants.RAM_SIZE - 1);
        ram.write(ramAddress, value);
        if (address >= 0xFFFC) {
            cartridgeSlot.writeMapper(address, value);
        }
    }

    @Override
    public int in(int port) {
        int p = port & 0xFF;
        int group = (p >> 6) & 3;
        boolean odd = (p & 1) != 0;
        switch (group) {
            case 0:
                return 0xFF;
            case 1:
                return odd ? vdp.hCounter() : vdp.vCounter();
            case 2:
                if (!odd) {
                    return vdp.readData();
                }
                int status = vdp.readStatus();
                irqClear.run();
                return status;
            default:
                return odd ? readPortB() : readPortA();
        }
    }

    @Override
    public void out(int port, int value) {
        int p = port & 0xFF;
        int group = (p >> 6) & 3;
        boolean odd = (p & 1) != 0;
        value &= 0xFF;
        switch (group) {
            case 0:
                if (!odd) {
                    memoryControl = value;
                } else {
                    ioControl = value;
                }
                break;
            case 1:
                psg.write(value);
                break;
            case 2:
                if (!odd) {
                    vdp.writeData(value);
                } else {
                    vdp.writeControl(value);
                }
                break;
            default:
                break;
        }
    }

    private int readPortA() {
        int value = 0xFF;
        Controller first = controllers[0];
        Controller second = controllers[1];
        if (first != null) {
            if (first.pressed(Button.UP)) {
                value &= ~0x01;
            }
            if (first.pressed(Button.DOWN)) {
                value &= ~0x02;
            }
            if (first.pressed(Button.LEFT)) {
                value &= ~0x04;
            }
            if (first.pressed(Button.RIGHT)) {
                value &= ~0x08;
            }
            if (first.pressed(Button.A)) {
                value &= ~0x10;
            }
            if (first.pressed(Button.B)) {
                value &= ~0x20;
            }
        }
        if (second != null) {
            if (second.pressed(Button.UP)) {
                value &= ~0x40;
            }
            if (second.pressed(Button.DOWN)) {
                value &= ~0x80;
            }
        }
        return value;
    }

    private int readPortB() {
        int value = 0xFF;
        Controller second = controllers[1];
        if (second != null) {
            if (second.pressed(Button.LEFT)) {
                value &= ~0x01;
            }
            if (second.pressed(Button.RIGHT)) {
                value &= ~0x02;
            }
            if (second.pressed(Button.A)) {
                value &= ~0x04;
            }
            if (second.pressed(Button.B)) {
                value &= ~0x08;
            }
        }
        if (panel != null && panel.pressed(PanelSwitch.RESET)) {
            value &= ~0x10;
        }
        boolean aThInput = (ioControl & 0x02) != 0;
        boolean bThInput = (ioControl & 0x08) != 0;
        int aTh = aThInput ? 1 : (((ioControl & 0x20) != 0) ? 1 : 0);
        int bTh = bThInput ? 1 : (((ioControl & 0x80) != 0) ? 1 : 0);
        if (aTh != 0) {
            value |= 0x40;
        } else {
            value &= ~0x40;
        }
        if (bTh != 0) {
            value |= 0x80;
        } else {
            value &= ~0x80;
        }
        return value;
    }

    public boolean pausePressed() {
        return panel != null && panel.pressed(PanelSwitch.PAUSE);
    }

    public void connectController(int port, Controller controller) {
        if (port < 0 || port >= controllers.length) {
            throw new IllegalArgumentException(
                    "Master System has " + controllers.length
                            + " controller ports, got " + port);
        }
        controllers[port] = controller;
    }

    public void connectPanel(SwitchPanel panel) {
        this.panel = panel;
    }

    public void setIrqClear(Runnable irqClear) {
        this.irqClear = Objects.requireNonNull(irqClear, "irqClear");
    }

    public Ram ram() {
        return ram;
    }

    public SmsVdp vdp() {
        return vdp;
    }

    public Sn76489 psg() {
        return psg;
    }

    public MasterSystemCartridgeSlot cartridgeSlot() {
        return cartridgeSlot;
    }

    public MasterSystemBiosSlot biosSlot() {
        return biosSlot;
    }

    @Override
    public void save(StateWriter writer) {
        writer.writeInt(STATE_MAGIC);
        writer.writeByte(STATE_VERSION);
        ram.save(writer);
        writer.writeByte(memoryControl);
        writer.writeByte(ioControl);
    }

    @Override
    public void restore(StateReader reader) {
        if (reader.readInt() != STATE_MAGIC) {
            throw new IllegalArgumentException("invalid Master System bus state");
        }
        int version = reader.readByte();
        if (version != STATE_VERSION) {
            throw new IllegalArgumentException(
                    "unsupported Master System bus state version: " + version);
        }
        ram.restore(reader);
        memoryControl = reader.readByte() & 0xFF;
        ioControl = reader.readByte() & 0xFF;
    }
}
