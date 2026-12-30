package ru.viise.jemuxg.console.colecovision;

import java.util.List;
import java.util.Optional;
import ru.viise.jemuxg.api.console.Console;
import ru.viise.jemuxg.api.console.ConsoleInfo;
import ru.viise.jemuxg.api.debug.ConsoleDebugger;
import ru.viise.jemuxg.api.machine.Machine;
import ru.viise.jemuxg.api.storage.StorageSlot;
import ru.viise.jemuxg.console.colecovision.debug.ColecoVisionDebugger;

/**
 * Консоль ColecoVision: корпус, слоты картриджа и BIOS, машина.
 */
public final class ColecoVisionConsole implements Console {

    private static final int CONTROLLER_PORTS = 2;

    private final ConsoleInfo info;
    private final ColecoVisionMachine machine = new ColecoVisionMachine();
    private final ColecoVisionDebugger debugger = new ColecoVisionDebugger(machine);

    ColecoVisionConsole(ConsoleInfo info) {
        this.info = info;
    }

    @Override
    public ConsoleInfo info() {
        return info;
    }

    @Override
    public Machine machine() {
        return machine;
    }

    @Override
    public List<StorageSlot> slots() {
        return machine.slots();
    }

    @Override
    public int controllerPorts() {
        return CONTROLLER_PORTS;
    }

    @Override
    public Optional<ConsoleDebugger> debugger() {
        return Optional.of(debugger);
    }
}
