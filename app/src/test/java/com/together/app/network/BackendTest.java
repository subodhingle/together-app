package com.together.app.network;

import org.junit.Test;
import static org.junit.Assert.*;

public class BackendTest {
    @Test public void distinguishesEmailDeliveryFailuresFromOtherRateLimits() {
        assertEquals("Signup email limit reached", Backend.signupEmailProblem("over_email_send_rate_limit", ""));
        assertEquals("Signup email limit reached", Backend.signupEmailProblem("429", "email rate limit exceeded"));
        assertEquals("Signup email unavailable for this address", Backend.signupEmailProblem("email_address_not_authorized", ""));
        assertNull(Backend.signupEmailProblem("over_request_rate_limit", "Too many requests"));
        assertNull(Backend.signupEmailProblem("weak_password", "Password is too short"));
    }
}
