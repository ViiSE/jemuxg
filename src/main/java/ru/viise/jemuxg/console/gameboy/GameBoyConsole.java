package ru.viise.jemuxg.console.gameboy;

import java.util.List;
import java.util.Optional;
import ru.viise.jemuxg.api.console.Console;
import ru.viise.jemuxg.api.console.ConsoleInfo;
import ru.viise.jemuxg.api.debug.ConsoleDebugger;
import ru.viise.jemuxg.api.machine.Machine;
import ru.viise.jemuxg.api.storage.StorageSlot;
import ru.viise.jemuxg.console.gameboy.debug.GameBoyDebugger;

/**
 * Консоль Game Boy (DMG): картридж, необязательный загрузочный ROM и
 * один порт контроллера.
 */
public final class GameBoyConsole implements Console {

    private static final int CONTROLLER_PORTS = 1;

    private final ConsoleInfo info;
    private final GameBoyMachine machine = new GameBoyMachine();
    private final GameBoyDebugger debugger = new GameBoyDebugger(machine);

    GameBoyConsole(ConsoleInfo info) {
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
