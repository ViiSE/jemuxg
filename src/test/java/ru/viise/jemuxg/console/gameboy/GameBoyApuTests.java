package ru.viise.jemuxg.console.gameboy;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import ru.viise.jemuxg.api.hardware.AudioSink;
import ru.viise.jemuxg.hardware.audio.gameboy.GameBoyApu;

/**
 * Тесты APU DMG: питание и регистры, волновая память, каналы и генерация
 * ненулевых сэмплов с частотой 44100 Гц.
 */
public final class GameBoyApuTests {

    private static int checks;

    private GameBoyApuTests() {
    }

    public static void main(String[] args) {
        powerAndRegisters();
        silentOutputIsCentered();
        pulseChannel();
        liveFrequencyUpdates();
        waveAndNoiseChannels();
        System.out.println("Game Boy APU tests OK, checks=" + checks);
    }

    private static void silentOutputIsCentered() {
        GameBoyApu apu = new GameBoyApu();
        CaptureAudio sink = new CaptureAudio();
        apu.connect(sink);
        apu.write(0x16, 0x80);
        apu.write(0x14, 0x77);
        apu.write(0x15, 0xFF);
        apu.tick(8192);
        apu.flush();
        check(sink.samples.size() >= 80, "silent APU still emits samples");
        boolean allZero = true;
        for (short sample : sink.samples) {
            if (sample != 0) {
                allZero = false;
                break;
            }
        }
        check(allZero, "APU with no active channels outputs true zero (no DC offset)");
    }

    private static void powerAndRegisters() {
        GameBoyApu apu = new GameBoyApu();
        check("GameBoy APU".equals(apu.name()) && apu.sampleRate() == 44_100,
                "APU metadata reports name and 44100 Hz");
        check((apu.read(0x16) & 0x80) == 0, "APU starts powered off");
        apu.write(0x01, 0x80);
        check(apu.read(0x01) == 0, "registers ignore writes while powered off");

        apu.write(0x16, 0x80);
        check((apu.read(0x16) & 0x80) != 0 && (apu.read(0x16) & 0x70) == 0x70,
                "NR52 power bit enables the APU and unused bits read 1");
        apu.write(0x20, 0xAB);
        apu.write(0x2F, 0xCD);
        check(apu.read(0x20) == 0xAB && apu.read(0x2F) == 0xCD,
                "wave RAM FF30-FF3F is readable and writable");
        check(apu.waveRamSnapshot().length == 16
                        && (apu.waveRamSnapshot()[0] & 0xFF) == 0xAB,
                "wave RAM snapshot exposes all 16 bytes");
        check(apu.registerSnapshot().length == 0x30,
                "register snapshot covers FF10-FF3F");

        apu.write(0x16, 0x00);
        check((apu.read(0x16) & 0x80) == 0 && apu.read(0x20) == 0xAB,
                "powering off clears channels but preserves wave RAM");
    }

    private static void pulseChannel() {
        GameBoyApu apu = new GameBoyApu();
        CaptureAudio sink = new CaptureAudio();
        apu.connect(sink);
        apu.write(0x16, 0x80);
        apu.write(0x14, 0x77);
        apu.write(0x15, 0xFF);
        apu.write(0x01, 0x80);
        apu.write(0x02, 0xF0);
        apu.write(0x03, 0x00);
        apu.write(0x04, 0x87);
        check((apu.read(0x16) & 0x01) != 0, "pulse channel 1 is enabled after trigger");
        apu.tick(262_144);
        apu.flush();
        check(sink.samples.size() >= 2750 && sink.samples.size() <= 2765,
                "262144 cycles produce about 2756 samples at 44100 Hz");
        boolean nonzero = false;
        int maxAbs = 0;
        long sum = 0;
        for (short sample : sink.samples) {
            if (sample != 0) {
                nonzero = true;
            }
            maxAbs = Math.max(maxAbs, Math.abs(sample));
            sum += sample;
        }
        check(nonzero, "triggered pulse channel produces non-zero samples");
        check(maxAbs < Short.MAX_VALUE, "pulse channel output is not clipped");
        check(Math.abs(sum / Math.max(1, sink.samples.size())) < 2000,
                "pulse channel output has no large DC offset");
        int rising = 0;
        for (int i = 501; i < sink.samples.size(); i++) {
            if (sink.samples.get(i - 1) <= 0 && sink.samples.get(i) > 0) {
                rising++;
            }
        }
        check(rising >= 22 && rising <= 31,
                "pulse channel with frequency 0x700 produces ~512 Hz (not an octave low)");
    }

    private static void liveFrequencyUpdates() {
        GameBoyApu apu = new GameBoyApu();
        CaptureAudio sink = new CaptureAudio();
        apu.connect(sink);
        apu.write(0x16, 0x80);
        apu.write(0x14, 0x77);
        apu.write(0x15, 0xFF);
        apu.write(0x01, 0x80);
        apu.write(0x02, 0xF0);
        apu.write(0x03, 0x00);
        apu.write(0x04, 0x87); // trigger, frequency 0x700 = 512 Hz
        apu.tick(200_000);
        // Меняем частоту записями NR13/NR14 без trigger (как в SFX прыжка).
        apu.write(0x03, 0x80);
        apu.write(0x04, 0x07); // frequency 0x780 = 1024 Hz, trigger bit clear
        sink.samples.clear();
        apu.tick(131_072);
        apu.flush();
        int rising = 0;
        for (int i = 1; i < sink.samples.size(); i++) {
            if (sink.samples.get(i - 1) <= 0 && sink.samples.get(i) > 0) {
                rising++;
            }
        }
        check(rising >= 26 && rising <= 40,
                "writing NR13/NR14 without trigger updates pitch of active pulse channel (~1024 Hz)");
    }

    private static void waveAndNoiseChannels() {
        GameBoyApu apu = new GameBoyApu();
        CaptureAudio sink = new CaptureAudio();
        apu.connect(sink);
        apu.write(0x16, 0x80);
        apu.write(0x14, 0x77);
        apu.write(0x15, 0xFF);
        for (int i = 0; i < 16; i++) {
            apu.write(0x20 + i, (i & 1) == 0 ? 0xFF : 0x00);
        }
        apu.write(0x0A, 0x80);
        apu.write(0x0B, 0x00);
        apu.write(0x0C, 0x20);
        apu.write(0x0D, 0x00);
        apu.write(0x0E, 0x86);
        check((apu.read(0x16) & 0x04) != 0, "wave channel is enabled after trigger");
        apu.write(0x11, 0xF0);
        apu.write(0x12, 0x05);
        apu.write(0x13, 0x81);
        check((apu.read(0x16) & 0x08) != 0, "noise channel is enabled after trigger");
        apu.tick(16384);
        apu.flush();
        boolean nonzero = false;
        for (short sample : sink.samples) {
            if (sample != 0) {
                nonzero = true;
                break;
            }
        }
        check(nonzero, "wave and noise channels produce non-zero samples");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError("FAILED: " + message);
        }
        checks++;
        System.out.println("OK: " + message);
    }

    private static final class CaptureAudio implements AudioSink {

        private final List<Short> samples = new ArrayList<>();
        private short[] lastChunk = new short[0];

        @Override
        public void samplesReady(short[] samples, int count) {
            lastChunk = Arrays.copyOf(samples, count);
            for (int i = 0; i < count; i++) {
                this.samples.add(samples[i]);
            }
        }
    }
}
