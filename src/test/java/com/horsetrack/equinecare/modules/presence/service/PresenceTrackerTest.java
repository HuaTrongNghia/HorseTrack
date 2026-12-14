package com.horsetrack.equinecare.modules.presence.service;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class PresenceTrackerTest {

    private static final String WINDOWS_CHROME = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0 Safari/537.36";
    private static final String IPHONE_SAFARI = "Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Mobile/15E148 Safari/604.1";

    private LocalDateTime now = LocalDateTime.of(2026, 12, 12, 18, 0);
    private final PresenceTracker tracker = new PresenceTracker(() -> now);

    @Test
    void sameBrowserIsOneDeviceAndKeepsItsConnectedTime() {
        tracker.touch("admin", "device-0001", WINDOWS_CHROME);
        now = now.plusMinutes(1);
        tracker.touch("admin", "device-0001", WINDOWS_CHROME);

        assertThat(tracker.online()).singleElement().satisfies(d -> {
            assertThat(d.connectedAt()).isEqualTo(now.minusMinutes(1));
            assertThat(d.lastSeenAt()).isEqualTo(now);
        });
    }

    @Test
    void twoDevicesOfOneUserAreCountedSeparately() {
        tracker.touch("admin", "device-0001", WINDOWS_CHROME);
        tracker.touch("admin", "device-0002", WINDOWS_CHROME);
        assertThat(tracker.online()).hasSize(2);
    }

    @Test
    void deviceDisappearsAfterTheOnlineWindowOrOnLogout() {
        tracker.touch("admin", "device-0001", WINDOWS_CHROME);
        tracker.touch("groom", "device-0002", IPHONE_SAFARI);
        tracker.leave("admin", "device-0001", WINDOWS_CHROME);
        assertThat(tracker.online()).extracting(PresenceTracker.Device::username).containsExactly("groom");

        now = now.plus(PresenceTracker.ONLINE_WINDOW).plusSeconds(1);
        assertThat(tracker.online()).isEmpty();
    }

    @Test
    void oneUserCannotFillMemoryWithFakeDevices() {
        for (int i = 0; i < 100; i++) {
            tracker.touch("admin", "device-" + (1000 + i), WINDOWS_CHROME);
        }
        assertThat(tracker.online()).hasSize(PresenceTracker.MAX_DEVICES_PER_USER);
    }

    @Test
    void invalidDeviceIdFallsBackToTheBrowser() {
        tracker.touch("admin", "<script>", WINDOWS_CHROME);
        tracker.touch("admin", null, WINDOWS_CHROME);
        assertThat(tracker.online()).hasSize(1);
    }

    @Test
    void readsDeviceFromUserAgent() {
        assertThat(DeviceInfo.of(WINDOWS_CHROME)).isEqualTo(new DeviceInfo("DESKTOP", "Chrome", "Windows"));
        assertThat(DeviceInfo.of(IPHONE_SAFARI)).isEqualTo(new DeviceInfo("MOBILE", "Safari", "iOS"));
        assertThat(DeviceInfo.of(WINDOWS_CHROME + " Edg/140.0").browser()).isEqualTo("Edge");
        assertThat(DeviceInfo.of(null).type()).isEqualTo("UNKNOWN");
    }
}
