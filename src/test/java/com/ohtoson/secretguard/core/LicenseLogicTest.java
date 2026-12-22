package com.ohtoson.secretguard.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class LicenseLogicTest {
    private static final String PRODUCT = "PRODUCT_ID_TEST==";
    private static final long NOW = 1797828000000L; // 2026-12-21T03:00:00Z
    private static final long DAY = 24L * 60 * 60 * 1000;

    private static String activeJson(String overrides) {
        String base = "{\"id\":\"purchase-1\",\"product_id\":\"" + PRODUCT + "\",\"product_name\":\"SecretGuard Pro\","
                + "\"email\":\"buyer@example.com\",\"refunded\":false,\"disputed\":false,\"chargebacked\":false";
        if (overrides != null && !overrides.isEmpty()) base += "," + overrides;
        return "{\"success\":true,\"purchase\":" + base + "}}";
    }

    private static LicenseLogic.VerificationResult eval(String json, int status) {
        return LicenseLogic.evaluateGumroadResponse(MiniJson.parse(json), status, NOW, PRODUCT);
    }

    @Test
    void productConfigIsWiredToTheRealGumroadProduct() {
        assertEquals("lBZzue4hhJ1LvcYE6du5rg==", Config.GUMROAD_PRODUCT_ID);
        assertEquals("https://gaiceson.gumroad.com/l/secretguard-pro", Config.GUMROAD_PRODUCT_URL);
        assertEquals("https://api.gumroad.com/v2/licenses/verify", Config.GUMROAD_VERIFY_URL);
        assertEquals(7 * 24 * 60 * 60 * 1000L, Config.OFFLINE_GRACE_MS);
        assertEquals(24 * 60 * 60 * 1000L, Config.REVERIFY_INTERVAL_MS);
        assertTrue(LicenseLogic.messageFor("invalid_key").contains("SecretGuard Pro"));
    }

    @Test
    void normalizesKeysAndBuildsBody() {
        assertEquals("ABCD-1234", LicenseLogic.normalizeLicenseKey("  abcd-1234 "));
        assertEquals("", LicenseLogic.normalizeLicenseKey(null));
        assertEquals("product_id=PRODUCT_ID_TEST%3D%3D&license_key=ABCD-1234&increment_uses_count=false",
                LicenseLogic.buildLicenseVerifyBody("abcd-1234", PRODUCT));
    }

    @Test
    void emptyStateIsFree() {
        LicenseLogic.LicenseState s = LicenseLogic.createEmptyLicenseState();
        assertEquals("free", s.status);
        assertEquals("", s.key);
        assertFalse(LicenseLogic.isLicenseActive(s, NOW));
    }

    @Test
    void activatesOnValidPurchase() {
        LicenseLogic.VerificationResult r = eval(activeJson(null), 200);
        assertEquals("active", r.outcome);
        assertEquals("none", r.reason);
        assertEquals("buyer@example.com", r.email);
        assertEquals("purchase-1", r.purchaseId);
        assertEquals("SecretGuard Pro", r.productName);
    }

    @Test
    void rejectsDifferentProduct() {
        LicenseLogic.VerificationResult r = eval(activeJson("\"product_id\":\"other\""), 200);
        assertEquals("invalid_key", r.outcome);
        assertEquals("product_mismatch", r.reason);
    }

    @Test
    void revokesRefundedDisputedChargebacked() {
        assertEquals("revoked", eval(activeJson("\"refunded\":true"), 200).outcome);
        assertEquals("refunded", eval(activeJson("\"refunded\":true"), 200).reason);
        assertEquals("disputed", eval(activeJson("\"disputed\":true"), 200).reason);
        assertEquals("chargebacked", eval(activeJson("\"chargebacked\":true"), 200).reason);
    }

    @Test
    void revokesEndedFailedCancelledSubscriptions() {
        String past = "\"2026-12-20T00:00:00Z\"";
        assertEquals("subscription_ended", eval(activeJson("\"subscription_ended_at\":" + past), 200).reason);
        assertEquals("subscription_failed", eval(activeJson("\"subscription_failed_at\":" + past), 200).reason);
        assertEquals("subscription_cancelled", eval(activeJson("\"subscription_cancelled_at\":" + past), 200).reason);
    }

    @Test
    void keepsActiveForFutureSubscriptionEnd() {
        String future = "\"2026-12-31T00:00:00Z\"";
        LicenseLogic.VerificationResult r = eval(activeJson("\"subscription_ended_at\":" + future), 200);
        assertEquals("active", r.outcome);
        assertEquals(1798675200000L, r.endsAt);
    }

    @Test
    void handlesHttpErrors() {
        LicenseLogic.VerificationResult nf = eval("{\"success\":false,\"message\":\"That license does not exist for the provided product.\"}", 404);
        assertEquals("invalid_key", nf.outcome);

        LicenseLogic.VerificationResult bad = eval("{\"success\":false,\"message\":\"That license does not exist for the provided product.\"}", 200);
        assertEquals("invalid_key", bad.outcome);

        LicenseLogic.VerificationResult s500 = eval("{\"message\":\"oops\"}", 500);
        assertEquals("server_error", s500.outcome);
        assertEquals("oops", s500.message);

        LicenseLogic.VerificationResult s429 = eval("", 429);
        assertEquals("server_error", s429.outcome);

        LicenseLogic.VerificationResult net = LicenseLogic.evaluateGumroadResponse(null, 0, NOW, PRODUCT);
        assertEquals("network_error", net.outcome);

        LicenseLogic.VerificationResult badJson = LicenseLogic.evaluateGumroadResponse(MiniJson.parse("not json"), 200, NOW, PRODUCT);
        assertEquals("invalid_response", badJson.outcome);
    }

    @Test
    void applyActiveThenOfflineGraceWithinSevenDays() {
        LicenseLogic.VerificationResult ok = eval(activeJson(null), 200);
        LicenseLogic.LicenseState active = LicenseLogic.applyLicenseVerification(null, "key-1", ok, NOW);
        assertEquals("active", active.status);
        assertTrue(LicenseLogic.isLicenseActive(active, NOW));
        assertFalse(active.offline);

        long threeDays = NOW + 3 * DAY;
        LicenseLogic.VerificationResult net = LicenseLogic.evaluateGumroadResponse(null, 0, threeDays, PRODUCT);
        LicenseLogic.LicenseState grace = LicenseLogic.applyLicenseVerification(active, "key-1", net, threeDays);
        assertEquals("active", grace.status);
        assertTrue(grace.offline);
        assertTrue(LicenseLogic.isLicenseActive(grace, threeDays));
        assertEquals(NOW + Config.OFFLINE_GRACE_MS, LicenseLogic.licenseGraceUntil(grace));

        long eightDays = NOW + 8 * DAY;
        LicenseLogic.VerificationResult net2 = LicenseLogic.evaluateGumroadResponse(null, 0, eightDays, PRODUCT);
        LicenseLogic.LicenseState expired = LicenseLogic.applyLicenseVerification(active, "key-1", net2, eightDays);
        assertEquals("free", expired.status);
        assertEquals("offline_grace_expired", expired.reason);
        assertFalse(LicenseLogic.isLicenseActive(expired, eightDays));
    }

    @Test
    void graceRequiresSameKey() {
        LicenseLogic.VerificationResult ok = eval(activeJson(null), 200);
        LicenseLogic.LicenseState active = LicenseLogic.applyLicenseVerification(null, "key-1", ok, NOW);
        long later = NOW + DAY;
        LicenseLogic.VerificationResult net = LicenseLogic.evaluateGumroadResponse(null, 0, later, PRODUCT);
        LicenseLogic.LicenseState other = LicenseLogic.applyLicenseVerification(active, "key-2", net, later);
        assertEquals("free", other.status);
    }

    @Test
    void revokedLocksImmediatelyEvenWithinGrace() {
        LicenseLogic.VerificationResult ok = eval(activeJson(null), 200);
        LicenseLogic.LicenseState active = LicenseLogic.applyLicenseVerification(null, "key-1", ok, NOW);
        long later = NOW + DAY;
        LicenseLogic.VerificationResult revoked = eval(activeJson("\"refunded\":true"), 200);
        LicenseLogic.LicenseState locked = LicenseLogic.applyLicenseVerification(active, "key-1", revoked, later);
        assertEquals("free", locked.status);
        assertEquals("refunded", locked.reason);
        assertFalse(LicenseLogic.isLicenseActive(locked, later));
    }

    @Test
    void clearsOfflineFlagAfterSuccessfulReverification() {
        LicenseLogic.VerificationResult ok = eval(activeJson(null), 200);
        LicenseLogic.LicenseState active = LicenseLogic.applyLicenseVerification(null, "key-1", ok, NOW);
        LicenseLogic.VerificationResult net = LicenseLogic.evaluateGumroadResponse(null, 0, NOW + DAY, PRODUCT);
        LicenseLogic.LicenseState grace = LicenseLogic.applyLicenseVerification(active, "key-1", net, NOW + DAY);
        assertTrue(grace.offline);
        LicenseLogic.VerificationResult again = eval(activeJson(null), 200);
        LicenseLogic.LicenseState back = LicenseLogic.applyLicenseVerification(grace, "key-1", again, NOW + 2 * DAY);
        assertEquals("active", back.status);
        assertFalse(back.offline);
        assertEquals(NOW, back.lastVerifiedAt);
    }

    @Test
    void reverifySchedule() {
        assertFalse(LicenseLogic.shouldReverify(null, NOW));
        LicenseLogic.LicenseState empty = LicenseLogic.createEmptyLicenseState();
        assertFalse(LicenseLogic.shouldReverify(empty, NOW));

        LicenseLogic.VerificationResult ok = eval(activeJson(null), 200);
        LicenseLogic.LicenseState active = LicenseLogic.applyLicenseVerification(null, "key-1", ok, NOW);
        assertFalse(LicenseLogic.shouldReverify(active, NOW + 12 * 60 * 60 * 1000));
        assertTrue(LicenseLogic.shouldReverify(active, NOW + DAY));
    }

    @Test
    void describeStates() {
        assertEquals("Free \u2014 no license key saved.", LicenseLogic.describeLicenseState(null, NOW));
        LicenseLogic.LicenseState s = LicenseLogic.createEmptyLicenseState();
        assertEquals("Free \u2014 no license key saved.", LicenseLogic.describeLicenseState(s, NOW));

        LicenseLogic.VerificationResult ok = eval(activeJson(null), 200);
        LicenseLogic.LicenseState active = LicenseLogic.applyLicenseVerification(null, "key-1", ok, NOW);
        assertTrue(LicenseLogic.describeLicenseState(active, NOW).contains("Pro active (buyer@example.com)"));
        assertTrue(LicenseLogic.describeLicenseState(active, NOW).contains("Lifetime license"));
    }
}
