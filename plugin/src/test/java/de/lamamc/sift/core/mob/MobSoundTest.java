package de.lamamc.sift.core.mob;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

class MobSoundTest {

    @Test
    void readsSoundVolumeAndPitch() {
        assertEquals(new MobSound("minecraft:entity.phantom.hurt", 0.9f, 0.6f), MobSound.parse("minecraft:entity.phantom.hurt 0.9 0.6"));
        assertEquals(new MobSound("the_sift:entity.singer.hurt", 1f, 1f), MobSound.parse(" the_sift:entity.singer.hurt "));
    }

    @Test
    void skipsWhatIsNotASound() {
        assertNull(MobSound.parse(null));
        assertNull(MobSound.parse(""));
        assertNull(MobSound.parse("Not A Sound"));
        assertNull(MobSound.parse("minecraft:entity.phantom.hurt loud"));
        assertNull(MobSound.parse("minecraft:entity.phantom.hurt 1 0"));
        assertNull(MobSound.parse("minecraft:entity.phantom.hurt 1 1 1"));
    }
}
