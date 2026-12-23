package de.lamamc.sift.world.portal;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.lamamc.sift.core.portal.PortalFrame;
import org.junit.jupiter.api.Test;

class PortalServiceTest {

    /** The main portal of the Kingdom server: /sift tp puts the player at -43.5 104 -15.5, inside its opening. */
    private static final PortalFrame MAIN = new PortalFrame(PortalFrame.Axis.Z, -44, 103, -26, 22, 8);

    @Test
    void theArrivalPointOfTheMainPortalIsInsideItsSurface() {
        assertTrue(PortalService.standsIn(MAIN, -43.5, 104, -15.5));
        assertTrue(PortalService.standsIn(MAIN, -42.8, 104, -15.5), "the player's box still touches it");
    }

    @Test
    void besideThePortalIsOutside() {
        assertFalse(PortalService.standsIn(MAIN, -42.5, 104, -15.5));
        assertFalse(PortalService.standsIn(MAIN, -45, 104, -15.5));
        assertFalse(PortalService.standsIn(MAIN, 872, 200, 1475));
    }
}
