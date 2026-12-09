package com.bluemoon.recovery;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TwilioSmsSenderTest {
    @Test
    void validatesRecipientsAndEnvironmentValuesOffline() {
        assertEquals("+84903123401", TwilioSmsSender.toE164("0903 123 401"));
        assertEquals("+84903123401", TwilioSmsSender.toE164("+84 0903 123 401"));
        assertEquals("+14155552671", TwilioSmsSender.toE164("+14155552671"));
        assertThrows(IllegalArgumentException.class, () -> TwilioSmsSender.toE164("090312340"));
        assertThrows(IllegalArgumentException.class, () -> TwilioSmsSender.toE164("++84903123401"));

        String sid = "0123456789abcdef0123456789abcdef";
        assertTrue(TwilioSmsSender.validAccountSid("AC" + sid));
        assertTrue(TwilioSmsSender.validMessagingSid("MG" + sid));
        assertFalse(TwilioSmsSender.validAccountSid("AC" + sid + "/Messages.json"));
        assertFalse(TwilioSmsSender.validMessagingSid("AC" + sid));
        assertTrue(TwilioSmsSender.validAuthToken("example-token"));
        assertFalse(TwilioSmsSender.validAuthToken("example\r\ntoken"));
    }
}
