package ru.viise.jemuxg.console;

import ru.viise.jemuxg.console.atari2600.Atari2600BusTests;
import ru.viise.jemuxg.console.atari2600.AtariBankedCartridgeTests;
import ru.viise.jemuxg.console.atari2600.Atari6507Tests;
import ru.viise.jemuxg.console.atari2600.AtariCartridgeTests;
import ru.viise.jemuxg.console.atari2600.AtariDebuggerTests;
import ru.viise.jemuxg.console.atari2600.AtariDpcTests;
import ru.viise.jemuxg.console.atari2600.AtariExtraMapperTests;
import ru.viise.jemuxg.console.atari2600.AtariFrontendTests;
import ru.viise.jemuxg.console.atari2600.AtariInputTests;
import ru.viise.jemuxg.console.atari2600.AtariIntegrationTests;
import ru.viise.jemuxg.console.atari2600.AtariMapperSelectionTests;
import ru.viise.jemuxg.console.atari2600.AtariMachineTests;
import ru.viise.jemuxg.console.atari2600.AtariRiotPortsTests;
import ru.viise.jemuxg.console.atari2600.AtariRiotRamTests;
import ru.viise.jemuxg.console.atari2600.AtariReferenceTests;
import ru.viise.jemuxg.console.atari2600.AtariRiotTimerTests;
import ru.viise.jemuxg.console.atari2600.AtariStateTests;
import ru.viise.jemuxg.console.atari2600.AtariTiaAudioTests;
import ru.viise.jemuxg.console.atari2600.AtariTiaTests;
import ru.viise.jemuxg.console.colecovision.ColecoVisionDebuggerTests;
import ru.viise.jemuxg.console.colecovision.ColecoVisionFrameworkTests;
import ru.viise.jemuxg.console.colecovision.ColecoVisionInputTests;
import ru.viise.jemuxg.console.colecovision.ColecoVisionIntegrationTests;
import ru.viise.jemuxg.console.colecovision.ColecoVisionMemoryTests;
import ru.viise.jemuxg.console.colecovision.ColecoVisionStateTests;
import ru.viise.jemuxg.console.gameboy.GameBoyApuTests;
import ru.viise.jemuxg.console.gameboy.GameBoyCartridgeTests;
import ru.viise.jemuxg.console.gameboy.GameBoyCpuTests;
import ru.viise.jemuxg.console.gameboy.GameBoyDebuggerTests;
import ru.viise.jemuxg.console.gameboy.GameBoyFrameworkTests;
import ru.viise.jemuxg.console.gameboy.GameBoyIntegrationTests;
import ru.viise.jemuxg.console.gameboy.GameBoyMemoryTests;
import ru.viise.jemuxg.console.gameboy.GameBoyPpuTests;
import ru.viise.jemuxg.console.gameboy.GameBoyRomTests;
import ru.viise.jemuxg.console.gameboy.GameBoyStateTests;
import ru.viise.jemuxg.console.gameboy.GameBoyTimerInputTests;
import ru.viise.jemuxg.console.gameboycolor.GameBoyColorFrameworkTests;
import ru.viise.jemuxg.console.gameboycolor.GameBoyColorMemoryTests;
import ru.viise.jemuxg.console.gameboycolor.GameBoyColorPpuTests;
import ru.viise.jemuxg.console.gameboycolor.GameBoyColorRomTests;
import ru.viise.jemuxg.console.gameboycolor.GameBoyColorStateTests;
import ru.viise.jemuxg.console.nes.ApuTests;
import ru.viise.jemuxg.console.nes.InputTests;
import ru.viise.jemuxg.console.nes.MapperTests;
import ru.viise.jemuxg.console.nes.PpuTests;
import ru.viise.jemuxg.console.nes.TestRomTests;
import ru.viise.jemuxg.console.sg1000.Sg1000DebuggerTests;
import ru.viise.jemuxg.console.sg1000.Sg1000FrameworkTests;
import ru.viise.jemuxg.console.sg1000.Sg1000InputTests;
import ru.viise.jemuxg.console.sg1000.Sg1000IntegrationTests;
import ru.viise.jemuxg.console.sg1000.Sg1000MemoryTests;
import ru.viise.jemuxg.console.sg1000.Sg1000RomTests;
import ru.viise.jemuxg.console.sg1000.Sg1000StateTests;
import ru.viise.jemuxg.hardware.audio.sn76489.Sn76489Tests;
import ru.viise.jemuxg.hardware.cpu.z80.Z80Tests;
import ru.viise.jemuxg.hardware.cpu.z80.Z80ZexTests;
import ru.viise.jemuxg.hardware.video.tms9918.Tms9918Tests;

/**
 * Запуск всех контрактных тестов и тестовых ROM всех консолей одной командой.
 */
public final class AllTests {

    private AllTests() {
    }

    public static void main(String[] args) throws Exception {
        PpuTests.main(args);
        ApuTests.main(args);
        MapperTests.main(args);
        InputTests.main(args);
        TestRomTests.main(args);
        Atari6507Tests.main(args);
        Atari2600BusTests.main(args);
        AtariCartridgeTests.main(args);
        AtariBankedCartridgeTests.main(args);
        AtariDebuggerTests.main(args);
        AtariDpcTests.main(args);
        AtariExtraMapperTests.main(args);
        AtariFrontendTests.main(args);
        AtariInputTests.main(args);
        AtariIntegrationTests.main(args);
        AtariMapperSelectionTests.main(args);
        AtariMachineTests.main(args);
        AtariRiotRamTests.main(args);
        AtariRiotTimerTests.main(args);
        AtariRiotPortsTests.main(args);
        AtariReferenceTests.main(args);
        AtariStateTests.main(args);
        ru.viise.jemuxg.console.atari2600.StellaTiaPlayerTests.main(args);
        ru.viise.jemuxg.console.atari2600.StellaTiaMissileTests.main(args);
        ru.viise.jemuxg.console.atari2600.StellaTiaBallTests.main(args);
        ru.viise.jemuxg.console.atari2600.StellaTiaPlayfieldTests.main(args);
        ru.viise.jemuxg.console.atari2600.StellaTiaFrameTests.main(args);
        ru.viise.jemuxg.console.atari2600.StellaTiaHmoveTests.main(args);
        ru.viise.jemuxg.console.atari2600.StellaTiaReferenceTests.main(args);
        ru.viise.jemuxg.console.atari2600.StellaTiaMachineTests.main(args);
        ru.viise.jemuxg.console.atari2600.StellaTiaTests.main(args);
        AtariTiaTests.main(args);
        AtariTiaAudioTests.main(args);
        Z80Tests.main(args);
        Z80ZexTests.main(args);
        Sg1000FrameworkTests.main(args);
        Sg1000MemoryTests.main(args);
        Tms9918Tests.main(args);
        Sn76489Tests.main(args);
        Sg1000InputTests.main(args);
        Sg1000StateTests.main(args);
        Sg1000DebuggerTests.main(args);
        Sg1000IntegrationTests.main(args);
        Sg1000RomTests.main(args);
        ColecoVisionFrameworkTests.main(args);
        ColecoVisionMemoryTests.main(args);
        ColecoVisionInputTests.main(args);
        ColecoVisionStateTests.main(args);
        ColecoVisionDebuggerTests.main(args);
        ColecoVisionIntegrationTests.main(args);
        GameBoyFrameworkTests.main(args);
        GameBoyMemoryTests.main(args);
        GameBoyCpuTests.main(args);
        GameBoyCartridgeTests.main(args);
        GameBoyTimerInputTests.main(args);
        GameBoyPpuTests.main(args);
        GameBoyApuTests.main(args);
        GameBoyStateTests.main(args);
        GameBoyDebuggerTests.main(args);
        GameBoyIntegrationTests.main(args);
        GameBoyRomTests.main(args);
        GameBoyColorFrameworkTests.main(args);
        GameBoyColorMemoryTests.main(args);
        GameBoyColorPpuTests.main(args);
        GameBoyColorStateTests.main(args);
        GameBoyColorRomTests.main(args);
        System.out.println("All jemuxg tests OK");
    }
}
