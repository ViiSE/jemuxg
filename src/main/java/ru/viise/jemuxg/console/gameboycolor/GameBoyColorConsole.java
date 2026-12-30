package ru.viise.jemuxg.console.gameboycolor;

import java.util.List;
import java.util.Optional;
import ru.viise.jemuxg.api.console.Console;
import ru.viise.jemuxg.api.console.ConsoleInfo;
import ru.viise.jemuxg.api.debug.ConsoleDebugger;
import ru.viise.jemuxg.api.storage.StorageSlot;
import ru.viise.jemuxg.console.gameboycolor.debug.GameBoyColorDebugger;

/**
 * Консоль Game Boy Color.
 */
public final class GameBoyColorConsole implements Console {

    private final GameBoyColorMachine machine = new GameBoyColorMachine();
    private final GameBoyColorDebugger debugger = new GameBoyColorDebugger(machine);
    private final ConsoleInfo info;

    public GameBoyColorConsole(ConsoleInfo info) {
        this.info = info;
    }

    @Override
    public ConsoleInfo info() {
        return info;
    }

    @Override
    public GameBoyColorMachine machine() {
        return machine;
    }

    @Override
    public List<StorageSlot> slots() {
        return machine.slots();
    }

    @Override
    public int controllerPorts() {
        return 1;
    }

    @Override
    public Optional<ConsoleDebugger> debugger() {
        return Optional.of(debugger);
    }
}
