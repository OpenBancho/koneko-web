package com.osuserverlist.koneko.auth;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class StaffTwoFactorTest {

    @Test
    void requiredNeedsAnAuthenticatorAndARecentCode() {
        assertTrue(StaffTwoFactor.allows(true, true, true, true));
        assertFalse(StaffTwoFactor.allows(true, true, true, false));
        assertFalse(StaffTwoFactor.allows(true, false, true, true));
    }

    @Test
    void notRequiredLetsOnlyAccountsWithoutAnAuthenticatorIn() {
        assertTrue(StaffTwoFactor.allows(false, false, true, false));
        assertFalse(StaffTwoFactor.allows(false, true, true, false));
        assertTrue(StaffTwoFactor.allows(false, true, true, true));
    }

    @Test
    void thePanelStaysShutWhileTheApiCouldNotBeAsked() {
        assertFalse(StaffTwoFactor.allows(false, false, false, false));
    }
}
