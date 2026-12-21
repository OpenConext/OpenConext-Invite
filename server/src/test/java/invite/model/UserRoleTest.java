package invite.model;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.junit.jupiter.api.Assertions.*;

class UserRoleTest {

    @Test
    void isExpired() {
        UserRole userRole = new UserRole(Authority.MANAGER, new Role());
        assertNull(userRole.getEndDate());
        assertFalse(userRole.isExpired());

        userRole.setEndDate(Instant.now().plusSeconds(60));
        assertFalse(userRole.isExpired());

        userRole.setEndDate(Instant.now().minusSeconds(60));
        assertTrue(userRole.isExpired());
    }

    @Test
    void renew() {
        UserRole userRole = expiredUserRole();
        userRole.renew(Instant.now().plus(1, ChronoUnit.DAYS));

        assertFalse(userRole.isDeprovisioned());
        assertEquals(0, userRole.getExpiryNotifications());
    }

    @Test
    void renewWithoutEndDate() {
        UserRole userRole = expiredUserRole();
        userRole.renew(null);

        assertFalse(userRole.isExpired());
        assertFalse(userRole.isDeprovisioned());
    }

    @Test
    void renewInThePast() {
        UserRole userRole = expiredUserRole();
        userRole.renew(Instant.now().minus(1, ChronoUnit.DAYS));

        assertTrue(userRole.isDeprovisioned());
        assertEquals(1, userRole.getExpiryNotifications());
    }

    @Test
    void reactivate() {
        UserRole userRole = expiredUserRole();
        userRole.setGuestRoleIncluded(true);
        userRole.reactivate("inviter", Authority.GUEST, false, null);

        assertEquals("inviter", userRole.getInviter());
        assertEquals(Authority.GUEST, userRole.getAuthority());
        assertFalse(userRole.isGuestRoleIncluded());
        assertFalse(userRole.isDeprovisioned());
        //Default for guests
        assertEquals(364, Instant.now().until(userRole.getEndDate(), ChronoUnit.DAYS));
    }

    private UserRole expiredUserRole() {
        UserRole userRole = new UserRole(Authority.MANAGER, new Role());
        userRole.setEndDate(Instant.now().minus(10, ChronoUnit.DAYS));
        userRole.setExpiryNotifications(1);
        userRole.setDeprovisioned(true);
        return userRole;
    }
}
