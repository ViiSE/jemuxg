package ru.viise.jemuxg.console.colecovision;

import java.util.Objects;
import ru.viise.jemuxg.api.debug.StateReader;
import ru.viise.jemuxg.api.debug.StateWriter;
import ru.viise.jemuxg.api.hardware.Button;
import ru.viise.jemuxg.api.hardware.Controller;
import ru.viise.jemuxg.api.hardware.KeypadController;
import ru.viise.jemuxg.api.hardware.KeypadKey;
import ru.viise.jemuxg.api.hardware.PaddleController;
import ru.viise.jemuxg.console.colecovision.bios.ColecoVisionBiosSlot;
import ru.viise.jemuxg.console.colecovision.cartridge.ColecoVisionCartridgeSlot;
import ru.viise.jemuxg.core.memory.Ram;
import ru.viise.jemuxg.hardware.audio.sn76489.Sn76489;
import ru.viise.jemuxg.hardware.cpu.z80.Z80Bus;
import ru.viise.jemuxg.hardware.video.tms9918.Tms9918;

/**
 * Карта памяти и портов ColecoVision.
 *
 * <p>Память:</p>
 * <ul>
 *   <li>{@code $0000–$1FFF} — BIOS 8 КБ;</li>
 *   <li>{@code $6000–$7FFF} — 1 КБ RAM с зеркалами
 *       {@code $6000 | (address & $03FF)};</li>
 *   <li>{@code $8000–$FFFF} — картридж;</li>
 *   <li>остальные адреса читаются как {@code $FF}.</li>
 * </ul>
 *
 * <p>Порты:</p>
 * <ul>
 *   <li>{@code $80–$9F} (запись) — контроллеры в режиме клавиатуры;</li>
 *   <li>{@code $A0–$BF} — VDP: чётные данные, нечётные управление/статус;</li>
 *   <li>{@code $C0–$DF} (запись) — контроллеры в режиме джойстика;</li>
 *   <li>{@code $E0–$FF} (запись) — SN76489A;</li>
 *   <li>{@code $E0–$FF} (чтение) — контроллер 1 при бите 1 = 0,
 *       контроллер 2 при бите 1 = 1; остальные адреса читаются как
 *       {@code $FF}.</li>
 * </ul>
 *
 * <p>Контроллеры в режиме клавиатуры отдают младшую тетраду с кодом
 * нажатой клавиши (активный низкий уровень), биты 4–5 всегда единицы,
 * бит 6 — вторая кнопка огня, бит 7 — импульс спиннера. В режиме
 * джойстика активны направления (биты 0–3) и первая кнопка огня
 * (бит 6), бит 7 — также импульс спиннера.</p>
 */
public final class ColecoVisionBus implements Z80Bus {

    private static final int CONTROLLER_COUNT = 2;
    private static final int ADDRESS_MASK = 0xFFFF;
    private static final int PORT_MASK = 0xE0;
    private static final int KEYPAD_BUTTON_MASK = 0x40;
    private static final int SPINNER_MASK = 0x80;

    private static final int MODE_KEYPAD = 0;
    private static final int MODE_JOYSTICK = 1;

    private static final int[] KEYPAD_CODES = {
        0x0A, // 0
        0x0D, // 1
        0x07, // 2
        0x0C, // 3
        0x02, // 4
        0x03, // 5
        0x0E, // 6
        0x05, // 7
        0x01, // 8
        0x0B, // 9
        0x09, // *
        0x06  // #
    };

    private final ColecoVisionCartridgeSlot cartridgeSlot;
    private final ColecoVisionBiosSlot biosSlot;
    private final Ram ram;
    private final Tms9918 vdp;
    private final Sn76489 psg;
    private final Controller[] controllers = new Controller[CONTROLLER_COUNT];

    private final int[] lastPaddle = {-1, -1};
    private final int[] spinnerAccumulator = new int[CONTROLLER_COUNT];
    private final int[] pendingPulses = new int[CONTROLLER_COUNT];
    private final int[] pulseRemaining = new int[CONTROLLER_COUNT];
    private final int[] irqRemaining = new int[CONTROLLER_COUNT];
    private final int[] cooldownRemaining = new int[CONTROLLER_COUNT];

    private int joyMode = MODE_KEYPAD;
    private int spinnerScanCounter;

    public ColecoVisionBus(ColecoVisionCartridgeSlot cartridgeSlot,
            ColecoVisionBiosSlot biosSlot) {
        this(cartridgeSlot, biosSlot, new Tms9918(), new Sn76489());
    }

    public ColecoVisionBus(ColecoVisionCartridgeSlot cartridgeSlot,
            ColecoVisionBiosSlot biosSlot, Tms9918 vdp, Sn76489 psg) {
        this.cartridgeSlot = Objects.requireNonNull(cartridgeSlot, "cartridgeSlot");
        this.biosSlot = Objects.requireNonNull(biosSlot, "biosSlot");
        this.ram = new Ram(ColecoVisionConstants.RAM_SIZE);
        this.vdp = Objects.requireNonNull(vdp, "vdp");
        this.psg = Objects.requireNonNull(psg, "psg");
    }

    @Override
    public int read(int address) {
        if (address < 0 || address > ADDRESS_MASK) {
            return 0xFF;
        }
        if (address <= ColecoVisionConstants.BIOS_END) {
            return biosSlot.read(address);
        }
        if (address >= ColecoVisionConstants.RAM_START
                && address <= ColecoVisionConstants.RAM_MIRROR_END) {
            return ram.read(address & ColecoVisionConstants.RAM_MASK);
        }
        if (address >= ColecoVisionConstants.CARTRIDGE_START) {
            return cartridgeSlot.read(address - ColecoVisionConstants.CARTRIDGE_START);
        }
        return 0xFF;
    }

    @Override
    public void write(int address, int value) {
        if (address < 0 || address > ADDRESS_MASK) {
            return;
        }
        if (address >= ColecoVisionConstants.RAM_START
                && address <= ColecoVisionConstants.RAM_MIRROR_END) {
            ram.write(address & ColecoVisionConstants.RAM_MASK, value);
        }
    }

    /**
     * Сбрасывает RAM, режим контроллеров и состояние спиннеров.
     */
    public void reset() {
        ram.clear();
        joyMode = MODE_KEYPAD;
        spinnerScanCounter = 0;
        for (int i = 0; i < CONTROLLER_COUNT; i++) {
            lastPaddle[i] = -1;
            spinnerAccumulator[i] = 0;
            pendingPulses[i] = 0;
            pulseRemaining[i] = 0;
            irqRemaining[i] = 0;
            cooldownRemaining[i] = 0;
        }
    }

    @Override
    public int in(int port) {
        int normalized = port & 0xFF;
        int group = normalized & PORT_MASK;
        if (group == ColecoVisionConstants.VDP_PORT_START) {
            if ((normalized & 1) == 0) {
                return vdp.readData();
            }
            return vdp.readStatus();
        }
        if (group == ColecoVisionConstants.PORT_E0_START) {
            int controllerIndex = (normalized & 0x02) == 0 ? 0 : 1;
            return readController(controllerIndex);
        }
        return 0xFF;
    }

    @Override
    public void out(int port, int value) {
        int normalized = port & 0xFF;
        int group = normalized & PORT_MASK;
        if (group == ColecoVisionConstants.KEYPAD_MODE_PORT_START) {
            joyMode = MODE_KEYPAD;
            return;
        }
        if (group == ColecoVisionConstants.VDP_PORT_START) {
            if ((normalized & 1) == 0) {
                vdp.writeData(value);
            } else {
                vdp.writeControl(value);
            }
            return;
        }
        if (group == ColecoVisionConstants.JOYSTICK_MODE_PORT_START) {
            joyMode = MODE_JOYSTICK;
            return;
        }
        if (group == ColecoVisionConstants.PORT_E0_START) {
            psg.write(value);
        }
    }

    /**
     * Подключает контроллер к порту 0 или 1.
     */
    public void connectController(int port, Controller controller) {
        if (port < 0 || port >= CONTROLLER_COUNT) {
            throw new IllegalArgumentException(
                    "ColecoVision has " + CONTROLLER_COUNT
                            + " controller ports, got " + port);
        }
        controllers[port] = controller;
        lastPaddle[port] = -1;
    }

    private int readController(int port) {
        Controller controller = controllers[port];
        int value;
        if (joyMode == MODE_JOYSTICK) {
            value = 0x7F;
            if (controller != null) {
                if (controller.pressed(Button.UP)) {
                    value &= ~0x01;
                }
                if (controller.pressed(Button.RIGHT)) {
                    value &= ~0x02;
                }
                if (controller.pressed(Button.DOWN)) {
                    value &= ~0x04;
                }
                if (controller.pressed(Button.LEFT)) {
                    value &= ~0x08;
                }
                if (controller.pressed(Button.A)) {
                    value &= ~0x40;
                }
            }
        } else {
            int keyData = 0x0F;
            if (controller instanceof KeypadController keypad) {
                for (KeypadKey key : KeypadKey.values()) {
                    if (keypad.keyPressed(key)) {
                        keyData &= KEYPAD_CODES[key.ordinal()];
                    }
                }
            }
            int buttonTwo = controller != null && controller.pressed(Button.B)
                    ? 0 : KEYPAD_BUTTON_MASK;
            value = buttonTwo | 0x30 | keyData;
        }
        if (pulseRemaining[port] > 0) {
            value |= SPINNER_MASK;
        }
        return value & 0xFF;
    }

    /**
     * Продвигает таймеры спиннеров на указанное число тактов CPU и
     * периодически (каждые 20 мс) опрашивает положение ручки
     * {@link PaddleController} в режиме {@link PaddleController#paddleMode()}.
     *
     * <p>Движение спавнит ограниченное число импульсов бита 7: каждый
     * импульс удерживает бит 7 около 500 мкс и поднимает IRQ примерно на
     * 11 мкс, как в оригинальной схеме Super Action Controller.</p>
     */
    public void tickSpinner(int cpuCycles) {
        if (cpuCycles <= 0) {
            return;
        }
        int remaining = cpuCycles;
        while (remaining > 0) {
            int step = Math.min(
                    remaining, ColecoVisionConstants.SPINNER_SCAN_CYCLES - spinnerScanCounter);
            advanceSpinnerTimers(step);
            spinnerScanCounter += step;
            remaining -= step;
            if (spinnerScanCounter >= ColecoVisionConstants.SPINNER_SCAN_CYCLES) {
                spinnerScanCounter = 0;
                scanPaddles();
            }
        }
    }

    private void advanceSpinnerTimers(int cpuCycles) {
        for (int i = 0; i < CONTROLLER_COUNT; i++) {
            boolean pulseEnded = false;
            if (pulseRemaining[i] > 0) {
                pulseRemaining[i] = Math.max(0, pulseRemaining[i] - cpuCycles);
                pulseEnded = pulseRemaining[i] == 0;
            }
            if (irqRemaining[i] > 0) {
                irqRemaining[i] = Math.max(0, irqRemaining[i] - cpuCycles);
            }
            if (cooldownRemaining[i] > 0) {
                cooldownRemaining[i] = Math.max(0, cooldownRemaining[i] - cpuCycles);
            }
            if (pulseEnded) {
                cooldownRemaining[i] = ColecoVisionConstants.SPINNER_COOLDOWN_CYCLES;
            }
            startPulseIfReady(i);
        }
    }

    private void scanPaddles() {
        for (int i = 0; i < CONTROLLER_COUNT; i++) {
            Controller controller = controllers[i];
            if (controller instanceof PaddleController paddle && paddle.paddleMode()) {
                int position = Math.max(0, Math.min(1000, paddle.paddlePosition()));
                int previous = lastPaddle[i];
                if (previous >= 0) {
                    int delta = Math.abs(position - previous);
                    if (delta > 0) {
                        int total = spinnerAccumulator[i] + delta;
                        int pulses = total / ColecoVisionConstants.SPINNER_UNITS_PER_PULSE;
                        spinnerAccumulator[i] =
                                total % ColecoVisionConstants.SPINNER_UNITS_PER_PULSE;
                        pendingPulses[i] += pulses;
                        startPulseIfReady(i);
                    }
                }
                lastPaddle[i] = position;
            } else {
                lastPaddle[i] = -1;
                spinnerAccumulator[i] = 0;
            }
        }
    }

    private void startPulseIfReady(int port) {
        if (pulseRemaining[port] == 0
                && cooldownRemaining[port] == 0
                && pendingPulses[port] > 0) {
            pendingPulses[port]--;
            pulseRemaining[port] = ColecoVisionConstants.SPINNER_PULSE_CYCLES;
            irqRemaining[port] = ColecoVisionConstants.SPINNER_IRQ_CYCLES;
        }
    }

    /**
     * Активен ли импульс бита 7 спиннера на порту.
     */
    public boolean spinnerPulse(int port) {
        return pulseRemaining[port] > 0;
    }

    /**
     * Поднята ли линия IRQ спиннеров хотя бы одного порта.
     */
    public boolean spinnerIrq() {
        return irqRemaining[0] > 0 || irqRemaining[1] > 0;
    }

    /**
     * Текущий режим контроллеров: 0 — клавиатура, 1 — джойстик.
     */
    public int joyMode() {
        return joyMode;
    }

    /**
     * Сохраняет RAM, режим контроллеров и состояние спиннеров.
     */
    public void save(StateWriter writer) {
        ram.save(writer);
        writer.writeByte(joyMode);
        writer.writeInt(spinnerScanCounter);
        for (int i = 0; i < CONTROLLER_COUNT; i++) {
            writer.writeInt(lastPaddle[i]);
            writer.writeInt(spinnerAccumulator[i]);
            writer.writeInt(pendingPulses[i]);
            writer.writeInt(pulseRemaining[i]);
            writer.writeInt(irqRemaining[i]);
            writer.writeInt(cooldownRemaining[i]);
        }
    }

    /**
     * Восстанавливает RAM, режим контроллеров и состояние спиннеров.
     */
    public void restore(StateReader reader) {
        ram.restore(reader);
        int savedJoyMode = reader.readByte();
        if (savedJoyMode != MODE_KEYPAD && savedJoyMode != MODE_JOYSTICK) {
            throw new IllegalArgumentException(
                    "invalid ColecoVision controller mode in save state: " + savedJoyMode);
        }
        int savedScanCounter = reader.readInt();
        if (savedScanCounter < 0
                || savedScanCounter >= ColecoVisionConstants.SPINNER_SCAN_CYCLES) {
            throw new IllegalArgumentException(
                    "invalid ColecoVision spinner scan counter in save state: "
                            + savedScanCounter);
        }
        joyMode = savedJoyMode;
        spinnerScanCounter = savedScanCounter;
        for (int i = 0; i < CONTROLLER_COUNT; i++) {
            int savedLastPaddle = reader.readInt();
            int savedAccumulator = reader.readInt();
            int savedPending = reader.readInt();
            int savedPulse = reader.readInt();
            int savedIrq = reader.readInt();
            int savedCooldown = reader.readInt();
            if (savedLastPaddle < -1
                    || savedLastPaddle > 1000
                    || savedAccumulator < 0
                    || savedAccumulator >= ColecoVisionConstants.SPINNER_UNITS_PER_PULSE
                    || savedPending < 0
                    || savedPulse < 0
                    || savedPulse > ColecoVisionConstants.SPINNER_PULSE_CYCLES
                    || savedIrq < 0
                    || savedIrq > ColecoVisionConstants.SPINNER_IRQ_CYCLES
                    || savedCooldown < 0
                    || savedCooldown > ColecoVisionConstants.SPINNER_COOLDOWN_CYCLES) {
                throw new IllegalArgumentException(
                        "invalid ColecoVision spinner state in save state for port " + i);
            }
            lastPaddle[i] = savedLastPaddle;
            spinnerAccumulator[i] = savedAccumulator;
            pendingPulses[i] = savedPending;
            pulseRemaining[i] = savedPulse;
            irqRemaining[i] = savedIrq;
            cooldownRemaining[i] = savedCooldown;
        }
    }

    public Ram ram() {
        return ram;
    }

    public Tms9918 vdp() {
        return vdp;
    }

    public Sn76489 psg() {
        return psg;
    }

    public ColecoVisionCartridgeSlot cartridgeSlot() {
        return cartridgeSlot;
    }

    public ColecoVisionBiosSlot biosSlot() {
        return biosSlot;
    }
}
