package de.lamamc.sift.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import org.bukkit.NamespacedKey;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.junit.jupiter.api.Test;

class LongTextTest {

    private static final NamespacedKey KEY = new NamespacedKey("the_sift", "test");

    private final Map<Object, Object> stored = new HashMap<>();
    private final PersistentDataContainer data = (PersistentDataContainer) Proxy.newProxyInstance(
            getClass().getClassLoader(), new Class<?>[] {PersistentDataContainer.class}, (proxy, method, args) -> {
                switch (method.getName()) {
                    case "set" -> {
                        stored.put(args[0], args[2]);
                        return null;
                    }
                    case "has" -> {
                        return ((PersistentDataType<?, ?>) args[1]).getPrimitiveType().isInstance(stored.get(args[0]));
                    }
                    case "get" -> {
                        Object value = stored.get(args[0]);
                        // like the server: another type than the stored one is an error
                        return value == null ? null : ((PersistentDataType<?, ?>) args[1]).getPrimitiveType().cast(value);
                    }
                    default -> throw new UnsupportedOperationException(method.getName());
                }
            });

    @Test
    void shortTextStaysAString() {
        assertNull(LongText.get(data, KEY));
        LongText.set(data, KEY, "city-1 ANCIENT_CITY LOCKED");
        assertInstanceOf(String.class, stored.get(KEY));
        assertEquals("city-1 ANCIENT_CITY LOCKED", LongText.get(data, KEY));
    }

    @Test
    void textOverTheNbtLimitSurvives() {
        String text = "Höhle zu klein\n".repeat(6000);
        LongText.set(data, KEY, text);
        assertInstanceOf(byte[].class, stored.get(KEY));
        assertEquals(text, LongText.get(data, KEY));
        // and back to a string once it is short again
        LongText.set(data, KEY, "kurz");
        assertInstanceOf(String.class, stored.get(KEY));
        assertEquals("kurz", LongText.get(data, KEY));
    }

    @Test
    void bytesCountNotCharacters() {
        LongText.set(data, KEY, "ß".repeat(40_000));
        assertInstanceOf(byte[].class, stored.get(KEY));
    }
}
