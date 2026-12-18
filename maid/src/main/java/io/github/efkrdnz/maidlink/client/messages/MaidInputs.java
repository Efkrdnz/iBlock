package io.github.efkrdnz.maidlink.client.messages;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.function.Predicate;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.Mixer;
import javax.sound.sampled.TargetDataLine;
import org.jetbrains.annotations.Nullable;

/** Queries line capabilities only. The capture thread opens a line when a call starts. */
public final class MaidInputs {
    static final List<Integer> RATES = List.of(48000, 16000, 44100);
    public record Device(String id, String label, Mixer.Info info) {}

    private MaidInputs() {}

    static DataLine.Info line(int rate) {
        return new DataLine.Info(TargetDataLine.class, new AudioFormat(rate, 16, 1, true, false));
    }

    public static List<Device> available() {
        try {
            return devices(AudioSystem.getMixerInfo(), info -> {
                Mixer mixer = AudioSystem.getMixer(info);
                return RATES.stream().anyMatch(rate -> mixer.isLineSupported(line(rate)));
            });
        } catch (RuntimeException unavailable) {
            return List.of();
        }
    }

    public static List<Device> devices(Mixer.Info[] mixers, Predicate<Mixer.Info> supported) {
        List<Device> result = new ArrayList<>();
        var counts = new HashMap<String, Integer>();
        for (Mixer.Info info : mixers) {
            try {
                if (!supported.test(info)) continue;
            } catch (RuntimeException disconnected) {
                continue;
            }
            String name = info.getName();
            int index = counts.merge(name, 1, Integer::sum);
            String label = index == 1 ? name : name + " (" + index + ")";
            result.add(new Device(info.getVendor() + "|" + label, label, info));
        }
        return List.copyOf(result);
    }

    @Nullable
    public static Mixer.Info resolve(List<Device> devices, String id) {
        for (Device device : devices) {
            if (device.id().equals(id)) return device.info();
        }
        return null;
    }
}
