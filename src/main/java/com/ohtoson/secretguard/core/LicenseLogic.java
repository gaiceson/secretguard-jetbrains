package com.ohtoson.secretguard.core;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

/**
 * Gumroad license verification + 7-day offline grace cache (pure logic, no IDE imports).
 */
public final class LicenseLogic {
    private LicenseLogic() {}

    public static final class LicenseState {
        public String key = "";
        public String status = "free"; // free | active
        public long lastVerifiedAt = 0;
        public long lastAttemptAt = 0;
        public String email = "";
        public String purchaseId = "";
        public String productName = "";
        public String reason = "missing_key";
        public String message = "";
        public boolean offline = false;
    }

    public static final class VerificationResult {
        public String outcome = "invalid_response"; // active | missing_key | invalid_key | revoked | network_error | server_error | invalid_response
        public String reason = "invalid_response"; // none | missing_key | invalid_key | product_mismatch | refunded | disputed | chargebacked | subscription_* | network_error | server_error | invalid_response
        public long checkedAt;
        public String email = "";
        public String purchaseId = "";
        public String productName = "";
        public String message = "";
        public Long endsAt = null;
        public int httpStatus = 0;
    }

    public static String messageFor(String reason) {
        switch (reason == null ? "" : reason) {
            case "none": return "Pro is active.";
            case "missing_key": return "Enter your Gumroad license key to activate SecretGuard Pro.";
            case "invalid_key": return "That license key was not recognized for SecretGuard Pro. Check the key on your Gumroad receipt and try again.";
            case "product_mismatch": return "That license key belongs to a different product.";
            case "refunded": return "This purchase was refunded, so Pro is no longer active.";
            case "disputed": return "This purchase is under dispute, so Pro is locked.";
            case "chargebacked": return "This purchase was charged back, so Pro is locked.";
            case "subscription_ended": return "This membership has ended, so Pro is locked.";
            case "subscription_failed": return "This membership could not be renewed, so Pro is locked.";
            case "subscription_cancelled": return "This membership has been cancelled, so Pro is locked.";
            case "network_error": return "Could not reach Gumroad to verify the license. Check your connection and try again.";
            case "server_error": return "Gumroad could not verify the license right now. Try again in a moment.";
            case "invalid_response": return "Gumroad returned an unexpected response. Try again in a moment.";
            case "offline_grace_expired": return "Gumroad could not be reached for more than 7 days. Connect to the internet and verify again.";
            default: return "Enter your Gumroad license key to activate SecretGuard Pro.";
        }
    }

    public static LicenseState createEmptyLicenseState() {
        LicenseState s = new LicenseState();
        s.reason = "missing_key";
        s.message = messageFor("missing_key");
        return s;
    }

    public static String normalizeLicenseKey(String key) {
        return key == null ? "" : key.trim().toUpperCase(java.util.Locale.ROOT);
    }

    public static String buildLicenseVerifyBody(String key, String productId) {
        return "product_id=" + URLEncoder.encode(productId, StandardCharsets.UTF_8)
                + "&license_key=" + URLEncoder.encode(normalizeLicenseKey(key), StandardCharsets.UTF_8)
                + "&increment_uses_count=false";
    }

    private static Long parseTime(Object value) {
        if (value == null) return null;
        if (value instanceof Double d) {
            double v = d;
            if (Double.isNaN(v) || Double.isInfinite(v)) return null;
            return v < 1e12 ? (long) (v * 1000) : (long) v;
        }
        if (value instanceof Number n) {
            long v = n.longValue();
            return v < 1e12 ? v * 1000 : v;
        }
        if (value instanceof String s) {
            if (s.trim().isEmpty()) return null;
            try {
                return Instant.parse(s.trim()).toEpochMilli();
            } catch (RuntimeException e) {
                try {
                    return Instant.parse(s.trim().replace(" ", "T") + (s.trim().endsWith("Z") ? "" : "Z")).toEpochMilli();
                } catch (RuntimeException e2) {
                    return null;
                }
            }
        }
        return null;
    }

    private static VerificationResult toResult(String outcome, String reason, long now, int httpStatus) {
        VerificationResult r = new VerificationResult();
        r.outcome = outcome;
        r.reason = reason;
        r.checkedAt = now;
        r.message = messageFor(reason);
        r.httpStatus = httpStatus;
        return r;
    }

    private static boolean isTrue(Object v) {
        if (Boolean.TRUE.equals(v)) return true;
        if (v instanceof Double d) return d != 0;
        return false;
    }

    private static boolean isNonFalseString(Object v) {
        return v instanceof String s && !s.isEmpty() && !s.equalsIgnoreCase("false");
    }

    private static String asString(Object v) {
        if (v == null) return "";
        if (v instanceof Double d && d == Math.rint(d)) return String.valueOf(d.longValue());
        return String.valueOf(v).trim();
    }

    /** Evaluates a Gumroad `/v2/licenses/verify` response. */
    @SuppressWarnings("unchecked")
    public static VerificationResult evaluateGumroadResponse(Object data, int httpStatus, long now, String expectedProductId) {
        if (httpStatus == 0) return toResult("network_error", "network_error", now, 0);
        if (httpStatus >= 500 || httpStatus == 429) {
            VerificationResult r = toResult("server_error", "server_error", now, httpStatus);
            if (data instanceof Map<?, ?> m && m.get("message") instanceof String msg && !msg.trim().isEmpty()) {
                r.message = msg.trim();
            }
            return r;
        }
        if (httpStatus == 404) {
            VerificationResult r = toResult("invalid_key", "invalid_key", now, httpStatus);
            if (data instanceof Map<?, ?> m && m.get("message") instanceof String msg && !msg.isEmpty()) r.message = msg;
            return r;
        }
        if (httpStatus >= 400) return toResult("invalid_key", "invalid_key", now, httpStatus);
        if (!(data instanceof Map<?, ?> payload)) return toResult("invalid_response", "invalid_response", now, httpStatus);

        if (!Boolean.TRUE.equals(payload.get("success"))) {
            Object msg = payload.get("message");
            if (msg instanceof String s) {
                if (s.trim().toLowerCase(java.util.Locale.ROOT).contains("does not exist")) {
                    return toResult("invalid_key", "invalid_key", now, httpStatus);
                }
                if (!s.isEmpty()) {
                    VerificationResult r = toResult("invalid_key", "invalid_key", now, httpStatus);
                    r.message = s;
                    return r;
                }
            }
            return toResult("invalid_response", "invalid_response", now, httpStatus);
        }

        Object purchaseObj = payload.get("purchase");
        if (!(purchaseObj instanceof Map<?, ?> purchase)) return toResult("invalid_response", "invalid_response", now, httpStatus);

        String purchaseProductId = purchase.get("product_id") instanceof String s ? s.trim() : "";
        if (expectedProductId != null && !expectedProductId.isEmpty() && !purchaseProductId.isEmpty()
                && !purchaseProductId.equals(expectedProductId)) {
            return toResult("invalid_key", "product_mismatch", now, httpStatus);
        }

        String email = purchase.get("email") instanceof String s ? s.trim() : "";
        String purchaseId = purchase.get("id") != null ? asString(purchase.get("id")) : "";
        String productName = purchase.get("product_name") instanceof String s ? s.trim() : "";

        if (isTrue(purchase.get("refunded")) || isNonFalseString(purchase.get("refunded"))) {
            VerificationResult r = toResult("revoked", "refunded", now, httpStatus);
            r.email = email; r.purchaseId = purchaseId; r.productName = productName;
            return r;
        }
        if (isTrue(purchase.get("disputed"))) {
            VerificationResult r = toResult("revoked", "disputed", now, httpStatus);
            r.email = email; r.purchaseId = purchaseId; r.productName = productName;
            return r;
        }
        if (isTrue(purchase.get("chargebacked"))) {
            VerificationResult r = toResult("revoked", "chargebacked", now, httpStatus);
            r.email = email; r.purchaseId = purchaseId; r.productName = productName;
            return r;
        }

        Long endedAt = parseTime(purchase.get("subscription_ended_at"));
        if (endedAt != null && endedAt <= now) {
            VerificationResult r = toResult("revoked", "subscription_ended", now, httpStatus);
            r.email = email; r.purchaseId = purchaseId; r.productName = productName;
            return r;
        }
        Long failedAt = parseTime(purchase.get("subscription_failed_at"));
        if (failedAt != null && failedAt <= now) {
            VerificationResult r = toResult("revoked", "subscription_failed", now, httpStatus);
            r.email = email; r.purchaseId = purchaseId; r.productName = productName;
            return r;
        }
        Long cancelledAt = parseTime(purchase.get("subscription_cancelled_at"));
        if (cancelledAt != null && cancelledAt <= now) {
            VerificationResult r = toResult("revoked", "subscription_cancelled", now, httpStatus);
            r.email = email; r.purchaseId = purchaseId; r.productName = productName;
            return r;
        }

        Long futureEnd = null;
        for (Long t : new Long[]{endedAt, cancelledAt}) {
            if (t != null && t > now && (futureEnd == null || t < futureEnd)) futureEnd = t;
        }

        VerificationResult r = toResult("active", "none", now, httpStatus);
        r.email = email;
        r.purchaseId = purchaseId;
        r.productName = productName;
        r.endsAt = futureEnd;
        return r;
    }

    /** Applies a verification result to the stored license state (offline grace for network/server errors). */
    public static LicenseState applyLicenseVerification(LicenseState previous, String key, VerificationResult result, long now) {
        LicenseState prev = previous == null ? createEmptyLicenseState() : previous;
        String normalizedKey = normalizeLicenseKey(key);

        if (normalizedKey.isEmpty()) {
            LicenseState s = createEmptyLicenseState();
            s.lastAttemptAt = now;
            return s;
        }

        if ("active".equals(result.outcome)) {
            LicenseState s = new LicenseState();
            s.key = normalizedKey;
            s.status = "active";
            s.lastVerifiedAt = result.checkedAt > 0 ? result.checkedAt : now;
            s.lastAttemptAt = now;
            s.email = !result.email.isEmpty() ? result.email : (prev.email == null ? "" : prev.email);
            s.purchaseId = !result.purchaseId.isEmpty() ? result.purchaseId : (prev.purchaseId == null ? "" : prev.purchaseId);
            s.productName = !result.productName.isEmpty() ? result.productName : (prev.productName == null ? "" : prev.productName);
            s.reason = "none";
            s.message = messageFor("none");
            s.offline = false;
            return s;
        }

        boolean sameKey = normalizedKey.equals(normalizeLicenseKey(prev.key));

        if ("network_error".equals(result.outcome) || "server_error".equals(result.outcome)) {
            boolean withinGrace = sameKey && "active".equals(prev.status) && prev.lastVerifiedAt > 0
                    && now - prev.lastVerifiedAt <= Config.OFFLINE_GRACE_MS;

            LicenseState s = new LicenseState();
            s.key = normalizedKey;
            s.lastAttemptAt = now;
            if (withinGrace) {
                s.status = "active";
                s.lastVerifiedAt = prev.lastVerifiedAt;
                s.email = prev.email;
                s.purchaseId = prev.purchaseId;
                s.productName = prev.productName;
                s.offline = true;
                s.reason = result.reason;
                s.message = "network_error".equals(result.outcome)
                        ? "Could not reach Gumroad. Pro stays active during the 7-day offline grace period."
                        : "Gumroad could not verify the license right now. Pro stays active during the 7-day offline grace period.";
                return s;
            }
            boolean expiredGrace = sameKey && "active".equals(prev.status) && prev.lastVerifiedAt > 0
                    && now - prev.lastVerifiedAt > Config.OFFLINE_GRACE_MS;
            s.status = "free";
            s.lastVerifiedAt = sameKey ? prev.lastVerifiedAt : 0;
            s.email = "";
            s.purchaseId = "";
            s.productName = "";
            s.offline = false;
            s.reason = expiredGrace ? "offline_grace_expired" : result.reason;
            s.message = expiredGrace ? messageFor("offline_grace_expired") : result.message;
            return s;
        }

        LicenseState s = new LicenseState();
        s.key = normalizedKey;
        s.status = "free";
        s.lastVerifiedAt = sameKey ? prev.lastVerifiedAt : 0;
        s.lastAttemptAt = now;
        s.reason = result.reason;
        s.message = result.message;
        return s;
    }

    /** True when Pro features are unlocked now (including 7-day offline grace). */
    public static boolean isLicenseActive(LicenseState state, long now) {
        if (state == null || !"active".equals(state.status)) return false;
        if (state.lastVerifiedAt <= 0) return false;
        return now - state.lastVerifiedAt <= Config.OFFLINE_GRACE_MS;
    }

    public static long licenseGraceUntil(LicenseState state) {
        if (state == null || state.lastVerifiedAt <= 0) return 0;
        return state.lastVerifiedAt + Config.OFFLINE_GRACE_MS;
    }

    public static boolean shouldReverify(LicenseState state, long now) {
        if (state == null) return false;
        if (normalizeLicenseKey(state.key).isEmpty()) return false;
        if (state.lastAttemptAt <= 0) return true;
        return now - state.lastAttemptAt >= Config.REVERIFY_INTERVAL_MS;
    }

    public static String describeLicenseState(LicenseState state, long now) {
        if (state == null || normalizeLicenseKey(state.key).isEmpty()) {
            return "Free — no license key saved.";
        }
        if (isLicenseActive(state, now)) {
            String who = state.email != null && !state.email.isEmpty() ? " (" + state.email + ")" : "";
            if (state.offline) {
                String until = DateTimeFormatter.ISO_LOCAL_DATE.withZone(ZoneOffset.UTC)
                        .format(Instant.ofEpochMilli(licenseGraceUntil(state)));
                return "Pro active — offline grace until " + until + ". Reconnect to verify.";
            }
            return "Pro active" + who + ". Lifetime license.";
        }
        if ("active".equals(state.status)) {
            return "Free — offline grace expired. " + messageFor("offline_grace_expired");
        }
        String msg = state.message != null && !state.message.isEmpty() ? state.message : messageFor(state.reason);
        return "Free — " + msg;
    }

    /** Calls Gumroad's license verification API over HTTPS (blocking). */
    public static VerificationResult verifyGumroadLicense(String key, long now) {
        String normalizedKey = normalizeLicenseKey(key);
        if (normalizedKey.isEmpty()) return toResult("missing_key", "missing_key", now, 0);
        String body = buildLicenseVerifyBody(normalizedKey, Config.GUMROAD_PRODUCT_ID);
        try {
            HttpClient client = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofMillis(Config.LICENSE_REQUEST_TIMEOUT_MS))
                    .followRedirects(HttpClient.Redirect.NORMAL)
                    .build();
            HttpRequest request = HttpRequest.newBuilder(URI.create(Config.GUMROAD_VERIFY_URL))
                    .timeout(Duration.ofMillis(Config.LICENSE_REQUEST_TIMEOUT_MS))
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .header("Accept", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                    .build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            int status = response.statusCode();
            Object data = MiniJson.parse(response.body());
            if (status >= 500 || status == 429) return evaluateGumroadResponse(data, status, now, Config.GUMROAD_PRODUCT_ID);
            if (status == 200 && data == null) return toResult("invalid_response", "invalid_response", now, status);
            return evaluateGumroadResponse(data, status, now, Config.GUMROAD_PRODUCT_ID);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return toResult("network_error", "network_error", now, 0);
        } catch (Exception e) {
            return toResult("network_error", "network_error", now, 0);
        }
    }
}
