package de.lamamc.sift.core.mob;

import java.util.regex.Pattern;

/** One sound from the config, written as "sound volume pitch", e.g. "minecraft:entity.phantom.hurt 0.9 0.6". */
public record MobSound(String key, float volume, float pitch) {

    private static final Pattern KEY = Pattern.compile("([a-z0-9_.-]+:)?[a-z0-9_./-]+");

    /** Volume and pitch may be left out (1). Returns null when the line is not a sound. */
    public static MobSound parse(String line) {
        String[] parts = line == null ? new String[0] : line.trim().split("\\s+");
        if (parts.length == 0 || parts.length > 3 || !KEY.matcher(parts[0]).matches()) {
            return null;
        }
        try {
            float volume = parts.length > 1 ? Float.parseFloat(parts[1]) : 1f;
            float pitch = parts.length > 2 ? Float.parseFloat(parts[2]) : 1f;
            return volume >= 0 && pitch > 0 ? new MobSound(parts[0], volume, pitch) : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
