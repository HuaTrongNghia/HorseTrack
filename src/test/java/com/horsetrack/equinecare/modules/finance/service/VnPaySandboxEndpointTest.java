package com.horsetrack.equinecare.modules.finance.service;

import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

class VnPaySandboxEndpointTest {
    private static final String OLD = "https://sandbox.vnpayment.vn";
    private static final String NEW = "https://sandbox.vnpaytest.vn";

    @Test
    void buildsSignedCheckoutUrlForEitherSandbox() {
        for (String base : new String[]{OLD, NEW}) {
            VnPayGateway gateway = gateway(base, base);
            URI payment = URI.create(gateway.buildPaymentUrl("test123", BigDecimal.valueOf(10000),
                    "HorseTrack test", "127.0.0.1", LocalDateTime.of(2026, 12, 7, 15, 0)));
            assertEquals(URI.create(base).getHost(), payment.getHost());
            assertEquals("/paymentv2/vpcpay.html", payment.getPath());
            assertTrue(payment.getRawQuery().contains("vnp_TmnCode=TEST1234"));
            assertTrue(payment.getRawQuery().contains("vnp_SecureHash="));
        }
    }

    @Test
    void refusesOtherHostsAndUnsafeEndpointSyntax() {
        for (String base : new String[]{"https://pay.vnpay.vn", "https://sandbox.vnpaytest.vn.example.org",
                "http://sandbox.vnpaytest.vn", "https://x@sandbox.vnpaytest.vn", "https://sandbox.vnpaytest.vn:8080"}) {
            assertThrows(IllegalStateException.class, () -> gateway(base, NEW));
            assertThrows(IllegalStateException.class, () -> gateway(NEW, base));
        }
    }

    private VnPayGateway gateway(String pay, String api) {
        return new VnPayGateway("TEST1234", "test-only-key", pay + "/paymentv2/vpcpay.html",
                api + "/merchant_webapi/api/transaction", "http://localhost:8080/api/v1/payments/vnpay/return", 15);
    }
}
