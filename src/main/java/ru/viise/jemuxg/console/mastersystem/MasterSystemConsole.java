package ru.viise.jemuxg.console.mastersystem;

import java.util.List;
import java.util.Optional;
import ru.viise.jemuxg.api.console.Console;
import ru.viise.jemuxg.api.console.ConsoleInfo;
import ru.viise.jemuxg.api.debug.ConsoleDebugger;
import ru.viise.jemuxg.api.storage.StorageSlot;
import ru.viise.jemuxg.console.mastersystem.debug.MasterSystemDebugger;

/**
 * Консоль Sega Master System.
 */
public final class MasterSystemConsole implements Console {

    private final MasterSystemMachine machine = new MasterSystemMachine();
    private final MasterSystemDebugger debugger = new MasterSystemDebugger(machine);
    private final ConsoleInfo info;

    public MasterSystemConsole(ConsoleInfo info) {
        this.info = info;
    }

    @Override
    public ConsoleInfo info() {
        return info;
    }

    @Override
    public MasterSystemMachine machine() {
        return machine;
    }

    @Override
    public List<StorageSlot> slots() {
        return machine.slots();
    }

    @Override
    public int controllerPorts() {
        return 2;
    }

    @Override
    public Optional<ConsoleDebugger> debugger() {
        return Optional.of(debugger);
    }
}
