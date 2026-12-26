package de.lamamc.sift.world;

import java.nio.charset.StandardCharsets;
import org.bukkit.NamespacedKey;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

/**
 * Texts of any length in persistent data. An NBT string holds at most 65535 bytes; a longer one is written as an
 * empty string (only an error in the log) and is gone after the next restart. Long texts are therefore kept as a
 * byte array. Short ones stay strings, so older data and older plugin versions keep working.
 */
public final class LongText {

    /** Below the limit of 65535, as NBT counts a few characters longer than UTF-8 does. */
    static final int MAX_STRING_BYTES = 60_000;

    private LongText() {
    }

    public static String get(PersistentDataContainer data, NamespacedKey key) {
        if (data.has(key, PersistentDataType.BYTE_ARRAY)) {
            return new String(data.get(key, PersistentDataType.BYTE_ARRAY), StandardCharsets.UTF_8);
        }
        return data.get(key, PersistentDataType.STRING);
    }

    public static void set(PersistentDataContainer data, NamespacedKey key, String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_STRING_BYTES) {
            data.set(key, PersistentDataType.BYTE_ARRAY, bytes);
        } else {
            data.set(key, PersistentDataType.STRING, text);
        }
    }
}
