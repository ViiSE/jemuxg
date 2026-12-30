package ru.viise.jemuxg.hardware.audio.gameboy;

import ru.viise.jemuxg.api.debug.StateReader;
import ru.viise.jemuxg.api.debug.StateWriter;
import ru.viise.jemuxg.api.hardware.AudioProcessor;
import ru.viise.jemuxg.api.hardware.AudioSink;
import ru.viise.jemuxg.console.gameboy.GameBoyConstants;

/**
 * Звуковой процессор DMG (APU): два импульсных канала, волновой канал
 * и канал шума.
 *
 * <p>Регистры занимают диапазон {@code FF10-FF3F}, волновая память
 * {@code FF30-FF3F}. Частоты каналов задаются в тактах CPU, а выборка
 * формируется с частотой {@link GameBoyConstants#AUDIO_SAMPLE_RATE}.</p>
 */
public final class GameBoyApu implements AudioProcessor {

    public static final int REGISTER_START = 0xFF10;
    public static final int REGISTER_END = 0xFF3F;
    public static final int SAMPLE_RATE = GameBoyConstants.AUDIO_SAMPLE_RATE;

    private static final int STATE_MAGIC = 0x47424150;
    private static final int STATE_VERSION = 2;
    private static final int FRAME_SEQUENCER_PERIOD = 8192;
    private static final int[] NOISE_DIVISORS = {8, 16, 32, 48, 64, 80, 96, 112};
    private static final int[][] DUTY_TABLES = {
            {0, 0, 0, 0, 0, 0, 0, 1},
            {1, 0, 0, 0, 0, 0, 0, 1},
            {1, 0, 0, 0, 0, 1, 1, 1},
            {0, 1, 1, 1, 1, 1, 1, 0}
    };

    private final int[] registers = new int[0x30];
    private final int[] waveRam = new int[16];
    private final boolean[] enabled = new boolean[4];
    private final int[] lengthCounter = new int[4];
    private final int[] frequency = new int[4];
    private final int[] timer = new int[4];
    private final int[] dutyPosition = new int[2];
    private final int[] wavePosition = new int[1];
    private final int[] volume = new int[4];
    private final int[] envelopeTimer = new int[4];
    private final int[] sweepShadow = new int[1];
    private final int[] sweepTimer = new int[1];
    private final boolean[] sweepEnabled = new boolean[1];
    private final int[] lfsr = new int[1];
    private final short[] buffer = new short[GameBoyConstants.AUDIO_BUFFER_SIZE];

    private AudioSink sink;
    private boolean power;
    private int frameSequencerCounter;
    private int frameSequencerStep;
    private long sampleAccumulator;
    private long pcmAccumulator;
    private long pcmCycles;
    private int dcOffset;
    private int bufferPosition;
    private int noiseControl;

    public GameBoyApu() {
        reset();
    }

    @Override
    public String name() {
        return "GameBoy APU";
    }

    @Override
    public int sampleRate() {
        return SAMPLE_RATE;
    }

    @Override
    public void connect(AudioSink sink) {
        this.sink = sink;
    }

    @Override
    public void reset() {
        java.util.Arrays.fill(registers, 0);
        java.util.Arrays.fill(waveRam, 0);
        java.util.Arrays.fill(enabled, false);
        java.util.Arrays.fill(lengthCounter, 0);
        java.util.Arrays.fill(frequency, 0);
        java.util.Arrays.fill(timer, 0);
        java.util.Arrays.fill(dutyPosition, 0);
        java.util.Arrays.fill(wavePosition, 0);
        java.util.Arrays.fill(volume, 0);
        java.util.Arrays.fill(envelopeTimer, 0);
        java.util.Arrays.fill(sweepShadow, 0);
        java.util.Arrays.fill(sweepTimer, 0);
        java.util.Arrays.fill(sweepEnabled, false);
        lfsr[0] = 0x7FFF;
        noiseControl = 0;
        power = false;
        frameSequencerCounter = 0;
        frameSequencerStep = 0;
        sampleAccumulator = 0;
        pcmAccumulator = 0;
        pcmCycles = 0;
        dcOffset = 0;
        bufferPosition = 0;
    }

    /**
     * Состояние после загрузки загрузочного ROM: APU включён, регистры
     * находятся в начальных значениях.
     */
    public void applyPostBoot() {
        reset();
        power = true;
    }

    /**
     * Запись в регистр APU по смещению от {@code FF10}.
     */
    public void write(int offset, int value) {
        value &= 0xFF;
        offset &= 0x3F;
        if (offset >= 0x20) {
            waveRam[offset - 0x20] = value;
            return;
        }
        offset += 0x10;
        if (offset == 0x26) {
            boolean newPower = (value & 0x80) != 0;
            if (!newPower) {
                powerOff();
            }
            power = newPower;
            return;
        }
        if (!power) {
            return;
        }
        registers[offset] = value;
        switch (offset) {
            case 0x10 -> {
                // NR10: перезагрузка таймера свипа выполняется при trigger.
            }
            case 0x11 -> {
                // NR11: запись данных длины сразу загружает счётчик длины.
                lengthCounter[0] = 64 - (value & 0x3F);
            }
            case 0x12 -> dacChanged(0, value);
            case 0x13 -> updatePulseFrequency(0);
            case 0x14 -> handlePulseControl(0, value);
            case 0x16 -> lengthCounter[1] = 64 - (value & 0x3F);
            case 0x17 -> dacChanged(1, value);
            case 0x18 -> updatePulseFrequency(1);
            case 0x19 -> handlePulseControl(1, value);
            case 0x1A -> {
                if ((value & 0x80) == 0) {
                    enabled[2] = false;
                }
            }
            case 0x1B -> lengthCounter[2] = 256 - value;
            case 0x1C -> {
                // NR32.
            }
            case 0x1D -> updateWaveFrequency();
            case 0x1E -> handleWaveControl(value);
            case 0x20 -> lengthCounter[3] = 64 - (value & 0x3F);
            case 0x21 -> dacChanged(3, value);
            case 0x22 -> noiseControl = value;
            case 0x23 -> handleNoiseControl(value);
            default -> {
                // NR50, NR51 обрабатываются при микшировании.
            }
        }
    }

    /**
     * Чтение регистра APU по смещению от {@code FF10}.
     */
    public int read(int offset) {
        offset &= 0x3F;
        if (offset >= 0x20) {
            return waveRam[offset - 0x20];
        }
        offset += 0x10;
        return switch (offset) {
            case 0x26 -> 0x70 | (power ? 0x80 : 0) | channelStatus();
            case 0x10, 0x11, 0x12, 0x13, 0x14, 0x16, 0x17, 0x18, 0x19,
                    0x1A, 0x1B, 0x1C, 0x1D, 0x1E, 0x20, 0x21, 0x22, 0x23,
                    0x24, 0x25 -> power ? (offset == 0x26 ? 0 : registers[offset] | orMask(offset)) : 0;
            default -> 0;
        };
    }

    private int orMask(int offset) {
        return switch (offset) {
            case 0x11 -> 0x3F;
            case 0x16 -> 0x3F;
            case 0x1B -> 0xFF;
            case 0x20 -> 0xFF;
            default -> 0;
        };
    }

    private int channelStatus() {
        int value = 0;
        for (int channel = 0; channel < 4; channel++) {
            if (enabled[channel]) {
                value |= 1 << channel;
            }
        }
        return value;
    }

    private void powerOff() {
        java.util.Arrays.fill(registers, 0);
        java.util.Arrays.fill(enabled, false);
        java.util.Arrays.fill(lengthCounter, 0);
        java.util.Arrays.fill(frequency, 0);
        java.util.Arrays.fill(timer, 0);
        java.util.Arrays.fill(volume, 0);
        frameSequencerCounter = 0;
        frameSequencerStep = 0;
        sampleAccumulator = 0;
        pcmAccumulator = 0;
        pcmCycles = 0;
        dcOffset = 0;
        bufferPosition = 0;
    }

    private void dacChanged(int channel, int value) {
        if ((value & 0xF8) == 0) {
            enabled[channel] = false;
        }
    }

    private void handlePulseControl(int channel, int value) {
        int offset = channel == 0 ? 0x14 : 0x19;
        int lengthOffset = channel == 0 ? 0x11 : 0x16;
        int frequencyOffset = channel == 0 ? 0x13 : 0x18;
        int envelopeOffset = channel == 0 ? 0x12 : 0x17;
        registers[offset] = value;
        int nrx1 = registers[lengthOffset];
        int nrx2 = registers[envelopeOffset];
        int freq = ((value & 0x07) << 8) | registers[frequencyOffset];
        // Запись NRx4 без trigger тоже меняет частоту звучащего канала.
        frequency[channel] = freq;
        if ((value & 0x80) != 0) {
            triggerPulse(channel, nrx1, nrx2, freq);
        }
    }

    private void updatePulseFrequency(int channel) {
        int lowOffset = channel == 0 ? 0x13 : 0x18;
        int controlOffset = channel == 0 ? 0x14 : 0x19;
        frequency[channel] = ((registers[controlOffset] & 0x07) << 8)
                | registers[lowOffset];
    }

    private void updateWaveFrequency() {
        frequency[2] = ((registers[0x1E] & 0x07) << 8) | registers[0x1D];
    }

    private void triggerPulse(int channel, int nrx1, int nrx2, int freq) {
        enabled[channel] = (nrx2 & 0xF8) != 0;
        frequency[channel] = freq;
        timer[channel] = (2048 - freq) * 4;
        dutyPosition[channel] = 0;
        volume[channel] = (nrx2 >> 4) & 0x0F;
        envelopeTimer[channel] = nrx2 & 0x07;
        if (lengthCounter[channel] == 0) {
            lengthCounter[channel] = 64;
        }
        if (channel == 0) {
            int sweep = registers[0x10];
            sweepShadow[0] = freq;
            int period = (sweep >> 4) & 0x07;
            sweepTimer[0] = period == 0 ? 8 : period;
            sweepEnabled[0] = period != 0 || (sweep & 0x07) != 0;
            if ((sweep & 0x07) != 0) {
                calculateSweep();
            }
        }
    }

    private void handleWaveControl(int value) {
        registers[0x1E] = value;
        int freq = ((value & 0x07) << 8) | registers[0x1D];
        frequency[2] = freq;
        if ((value & 0x80) != 0) {
            enabled[2] = (registers[0x1A] & 0x80) != 0;
            timer[2] = (2048 - freq) * 2;
            wavePosition[0] = 0;
            if (lengthCounter[2] == 0) {
                lengthCounter[2] = 256;
            }
        }
    }

    private void handleNoiseControl(int value) {
        registers[0x23] = value;
        if ((value & 0x80) != 0) {
            int nrx2 = registers[0x21];
            enabled[3] = (nrx2 & 0xF8) != 0;
            volume[3] = (nrx2 >> 4) & 0x0F;
            envelopeTimer[3] = nrx2 & 0x07;
            lfsr[0] = 0x7FFF;
            noiseControl = registers[0x22];
            timer[3] = noiseTimerPeriod();
            if (lengthCounter[3] == 0) {
                lengthCounter[3] = 64;
            }
        }
    }

    private int noiseTimerPeriod() {
        int shift = (noiseControl >> 4) & 0x0F;
        int divisor = NOISE_DIVISORS[noiseControl & 0x07];
        return divisor << shift;
    }

    @Override
    public void tick(long cycles) {
        if (cycles < 0) {
            throw new IllegalArgumentException("cycles must be non-negative");
        }
        long remaining = cycles;
        while (remaining > 0) {
            int toFrameSequencer = FRAME_SEQUENCER_PERIOD - frameSequencerCounter;
            if (toFrameSequencer <= 0) {
                toFrameSequencer = FRAME_SEQUENCER_PERIOD;
            }
            long untilSample = GameBoyConstants.CPU_CLOCK_HZ - sampleAccumulator;
            int toSample = (int) Math.max(1L,
                    (untilSample + SAMPLE_RATE - 1) / SAMPLE_RATE);
            int step = (int) Math.min(remaining, 4L);
            step = Math.min(step, toFrameSequencer);
            step = Math.min(step, toSample);
            advanceChannels(step);
            frameSequencerCounter += step;
            if (frameSequencerCounter >= FRAME_SEQUENCER_PERIOD) {
                frameSequencerCounter -= FRAME_SEQUENCER_PERIOD;
                clockFrameSequencer();
            }
            int mixed = mixOutput();
            pcmAccumulator += (long) mixed * step;
            pcmCycles += step;
            sampleAccumulator += (long) step * SAMPLE_RATE;
            while (sampleAccumulator >= GameBoyConstants.CPU_CLOCK_HZ) {
                sampleAccumulator -= GameBoyConstants.CPU_CLOCK_HZ;
                int average = pcmCycles == 0
                        ? 0 : (int) (pcmAccumulator / pcmCycles);
                emitSample(average);
                pcmAccumulator = 0;
                pcmCycles = 0;
            }
            remaining -= step;
        }
    }

    private void advanceChannels(int cycles) {
        if (!power) {
            return;
        }
        for (int channel = 0; channel < 2; channel++) {
            if (enabled[channel]) {
                int period = (2048 - frequency[channel]) * 4;
                if (period <= 0) {
                    period = 4;
                }
                timer[channel] -= cycles;
                while (timer[channel] <= 0) {
                    timer[channel] += period;
                    dutyPosition[channel] = (dutyPosition[channel] + 1) & 7;
                }
            }
        }
        if (enabled[2]) {
            int period = (2048 - frequency[2]) * 2;
            if (period <= 0) {
                period = 2;
            }
            timer[2] -= cycles;
            while (timer[2] <= 0) {
                timer[2] += period;
                wavePosition[0] = (wavePosition[0] + 1) & 31;
            }
        }
        if (enabled[3]) {
            int period = noiseTimerPeriod();
            if (period <= 0) {
                period = 8;
            }
            timer[3] -= cycles;
            while (timer[3] <= 0) {
                timer[3] += period;
                shiftLfsr();
            }
        }
    }

    private void shiftLfsr() {
        int feedbackBit = (noiseControl & 0x08) != 0 ? 6 : 1;
        int value = lfsr[0];
        int feedback = ((value & 1) ^ ((value >> feedbackBit) & 1)) & 1;
        value = (value >> 1) | (feedback << 14);
        lfsr[0] = value & 0x7FFF;
    }

    private void clockFrameSequencer() {
        if (!power) {
            return;
        }
        switch (frameSequencerStep) {
            case 0 -> clockLengths();
            case 2 -> {
                clockLengths();
                clockSweep();
            }
            case 4 -> clockLengths();
            case 6 -> {
                clockLengths();
                clockSweep();
            }
            case 7 -> clockEnvelopes();
            default -> {
                // Остальные шаги ничего не делают.
            }
        }
        frameSequencerStep = (frameSequencerStep + 1) & 7;
    }

    private void clockLengths() {
        for (int channel = 0; channel < 4; channel++) {
            boolean lengthEnable = switch (channel) {
                case 0 -> (registers[0x14] & 0x40) != 0;
                case 1 -> (registers[0x19] & 0x40) != 0;
                case 2 -> (registers[0x1E] & 0x40) != 0;
                default -> (registers[0x23] & 0x40) != 0;
            };
            if (lengthEnable && lengthCounter[channel] > 0) {
                lengthCounter[channel]--;
                if (lengthCounter[channel] == 0) {
                    enabled[channel] = false;
                }
            }
        }
    }

    private void clockEnvelopes() {
        for (int channel = 0; channel < 4; channel++) {
            int nrx2 = switch (channel) {
                case 0 -> registers[0x12];
                case 1 -> registers[0x17];
                case 2 -> 0;
                default -> registers[0x21];
            };
            if (channel == 2 || (nrx2 & 0x07) == 0) {
                continue;
            }
            if (envelopeTimer[channel] > 0) {
                envelopeTimer[channel]--;
            }
            if (envelopeTimer[channel] == 0) {
                envelopeTimer[channel] = nrx2 & 0x07;
                if ((nrx2 & 0x08) != 0) {
                    if (volume[channel] < 15) {
                        volume[channel]++;
                    }
                } else if (volume[channel] > 0) {
                    volume[channel]--;
                }
            }
        }
    }

    private void clockSweep() {
        if (!enabled[0] || !sweepEnabled[0]) {
            return;
        }
        int sweep = registers[0x10];
        int period = (sweep >> 4) & 0x07;
        if (period == 0) {
            period = 8;
        }
        if (sweepTimer[0] > 0) {
            sweepTimer[0]--;
        }
        if (sweepTimer[0] == 0) {
            sweepTimer[0] = period;
            calculateSweep();
        }
    }

    private void calculateSweep() {
        int sweep = registers[0x10];
        int shift = sweep & 0x07;
        if (shift == 0) {
            return;
        }
        int delta = sweepShadow[0] >> shift;
        int next = (sweep & 0x08) != 0 ? sweepShadow[0] - delta : sweepShadow[0] + delta;
        if (next > 2047 || next < 0) {
            enabled[0] = false;
            return;
        }
        sweepShadow[0] = next;
        if ((sweep & 0x08) == 0) {
            frequency[0] = next;
            registers[0x13] = next & 0xFF;
            registers[0x14] = (registers[0x14] & 0xF8) | ((next >> 8) & 0x07);
        }
    }

    private int channelOutput(int channel) {
        if (!enabled[channel]) {
            return 0;
        }
        return switch (channel) {
            case 0, 1 -> {
                int duty = (registers[channel == 0 ? 0x11 : 0x16] >> 6) & 0x03;
                yield DUTY_TABLES[duty][dutyPosition[channel]] != 0 ? volume[channel] : 0;
            }
            case 2 -> {
                int sample = waveRam[wavePosition[0] >> 1];
                sample = (wavePosition[0] & 1) == 0 ? (sample >> 4) & 0x0F : sample & 0x0F;
                int level = (registers[0x1C] >> 5) & 0x03;
                yield switch (level) {
                    case 1 -> sample;
                    case 2 -> sample >> 1;
                    case 3 -> sample >> 2;
                    default -> 0;
                };
            }
            default -> ((lfsr[0] & 1) == 0) ? volume[3] : 0;
        };
    }

    private int mixOutput() {
        if (!power) {
            return 0;
        }
        int left = 0;
        int right = 0;
        int nr51 = registers[0x25] & 0xFF;
        int nr50 = registers[0x24] & 0x77;
        for (int channel = 0; channel < 4; channel++) {
            int output = channelOutput(channel);
            int leftBit = 0x10 << channel;
            int rightBit = 0x01 << channel;
            if ((nr51 & leftBit) != 0) {
                left += output;
            }
            if ((nr51 & rightBit) != 0) {
                right += output;
            }
        }
        int leftVolume = ((nr50 >> 4) & 0x07) + 1;
        int rightVolume = (nr50 & 0x07) + 1;
        return (left * leftVolume + right * rightVolume) / 2;
    }

    private void emitSample(int mixed) {
        // 4 канала по 15 * громкость 8 = до 480; масштабируем в 16-бит
        // с запасом по амплитуде, без постоянного смещения.
        int scaled = mixed * 64;
        // Простой DC-фильтр (аналог разделительного конденсатора):
        // убирает постоянную составляющую импульсных каналов.
        dcOffset += (scaled - dcOffset) / 1024;
        int centered = scaled - dcOffset;
        if (centered > Short.MAX_VALUE) {
            centered = Short.MAX_VALUE;
        } else if (centered < Short.MIN_VALUE) {
            centered = Short.MIN_VALUE;
        }
        if (bufferPosition >= buffer.length) {
            flush();
        }
        buffer[bufferPosition++] = (short) centered;
    }

    public void flush() {
        if (bufferPosition > 0 && sink != null) {
            short[] copy = new short[bufferPosition];
            System.arraycopy(buffer, 0, copy, 0, bufferPosition);
            sink.samplesReady(copy, copy.length);
        }
        bufferPosition = 0;
    }

    public int readRegister(int offset) {
        return read(offset);
    }

    /**
     * Текущие значения выходов каналов 1/2 для CGB-регистра PCM12.
     */
    public int pcm12() {
        int ch1 = Math.min(15, Math.max(0, channelOutput(0)));
        int ch2 = Math.min(15, Math.max(0, channelOutput(1)));
        return ((ch1 & 0x0F) << 4) | (ch2 & 0x0F);
    }

    /**
     * Текущие значения выходов каналов 3/4 для CGB-регистра PCM34.
     */
    public int pcm34() {
        int ch3 = Math.min(15, Math.max(0, channelOutput(2)));
        int ch4 = Math.min(15, Math.max(0, channelOutput(3)));
        return ((ch3 & 0x0F) << 4) | (ch4 & 0x0F);
    }

    public boolean powered() {
        return power;
    }

    public boolean channelEnabled(int channel) {
        return channel >= 0 && channel < 4 && enabled[channel];
    }

    public int[] waveRamSnapshot() {
        return waveRam.clone();
    }

    public int[] registerSnapshot() {
        return registers.clone();
    }

    @Override
    public void save(StateWriter writer) {
        writer.writeInt(STATE_MAGIC);
        writer.writeInt(STATE_VERSION);
        writer.writeByte(power ? 1 : 0);
        writer.writeInt(frameSequencerCounter);
        writer.writeInt(frameSequencerStep);
        writer.writeLong(sampleAccumulator);
        writer.writeLong(pcmAccumulator);
        writer.writeLong(pcmCycles);
        writer.writeInt(dcOffset);
        writer.writeInt(bufferPosition);
        writer.writeInt(noiseControl);
        for (int register : registers) {
            writer.writeByte(register);
        }
        for (int value : waveRam) {
            writer.writeByte(value);
        }
        for (int channel = 0; channel < 4; channel++) {
            writer.writeByte(enabled[channel] ? 1 : 0);
            writer.writeInt(lengthCounter[channel]);
            writer.writeInt(frequency[channel]);
            writer.writeInt(timer[channel]);
            writer.writeInt(volume[channel]);
            writer.writeInt(envelopeTimer[channel]);
        }
        for (int channel = 0; channel < 2; channel++) {
            writer.writeInt(dutyPosition[channel]);
        }
        writer.writeInt(wavePosition[0]);
        writer.writeInt(sweepShadow[0]);
        writer.writeInt(sweepTimer[0]);
        writer.writeByte(sweepEnabled[0] ? 1 : 0);
        writer.writeInt(lfsr[0]);
        writer.writeInt(buffer.length);
        for (short sample : buffer) {
            writer.writeShort(sample);
        }
    }

    @Override
    public void restore(StateReader reader) {
        int magic = reader.readInt();
        int version = reader.readInt();
        if (magic != STATE_MAGIC || version != STATE_VERSION) {
            throw new IllegalStateException("Unsupported Game Boy APU state");
        }
        power = reader.readByte() != 0;
        frameSequencerCounter = reader.readInt();
        frameSequencerStep = reader.readInt();
        sampleAccumulator = reader.readLong();
        pcmAccumulator = reader.readLong();
        pcmCycles = reader.readLong();
        dcOffset = reader.readInt();
        bufferPosition = reader.readInt();
        noiseControl = reader.readInt();
        for (int i = 0; i < registers.length; i++) {
            registers[i] = reader.readByte();
        }
        for (int i = 0; i < waveRam.length; i++) {
            waveRam[i] = reader.readByte();
        }
        for (int channel = 0; channel < 4; channel++) {
            enabled[channel] = reader.readByte() != 0;
            lengthCounter[channel] = reader.readInt();
            frequency[channel] = reader.readInt();
            timer[channel] = reader.readInt();
            volume[channel] = reader.readInt();
            envelopeTimer[channel] = reader.readInt();
        }
        for (int channel = 0; channel < 2; channel++) {
            dutyPosition[channel] = reader.readInt();
        }
        wavePosition[0] = reader.readInt();
        sweepShadow[0] = reader.readInt();
        sweepTimer[0] = reader.readInt();
        sweepEnabled[0] = reader.readByte() != 0;
        lfsr[0] = reader.readInt();
        int length = reader.readInt();
        if (length != buffer.length) {
            throw new IllegalStateException("Unsupported Game Boy APU buffer length");
        }
        for (int i = 0; i < buffer.length; i++) {
            buffer[i] = (short) reader.readShort();
        }
    }
}
