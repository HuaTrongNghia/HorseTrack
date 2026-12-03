package com.horsetrack.equinecare.modules.notification.service;

import com.horsetrack.equinecare.modules.auth.service.StaffAccountService;
import jakarta.mail.*;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Properties;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class EmailBounceWatcherTest {
    @Test void oldUnparseableMessagesDoNotStarveNewBounces() throws Exception {
        var staff = mock(StaffAccountService.class);
        var watcher = new EmailBounceWatcher(staff, "sender@gmail.com", "password", "sender@gmail.com");
        Message[] candidates = new Message[101];
        for (int i = 0; i < candidates.length; i++) {
            var message = new MimeMessage(Session.getInstance(new Properties()));
            message.setFrom("mailer-daemon@googlemail.com");
            message.setSubject("Delivery Status Notification (Failure)");
            message.setText(i == 100 ? "Final-Recipient: rfc822; missing@gmail.com" : "Old delivery status without recipient");
            candidates[i] = message;
        }
        assertThat(watcher.processBounces(candidates)).isEqualTo(1);
        assertThat(candidates[100].isSet(Flags.Flag.DELETED)).isTrue();
        verify(staff).recordBouncedStaffEmail(eq("missing@gmail.com"), anyString(), anyString(), anyBoolean());
    }

    @Test void alreadyReadDsnStillProducesSystemFailureNotification() throws Exception {
        var staff = mock(StaffAccountService.class);
        var watcher = new EmailBounceWatcher(staff, "sender@gmail.com", "password", "sender@gmail.com");
        String raw = """
                From: Mail Delivery Subsystem <mailer-daemon@googlemail.com>
                Subject: Delivery Status Notification (Failure)
                MIME-Version: 1.0
                Content-Type: multipart/report; report-type=delivery-status; boundary="bounce"

                --bounce
                Content-Type: text/plain; charset=UTF-8

                Failed delivery of staff account confirmation.
                --bounce
                Content-Type: message/delivery-status

                Reporting-MTA: dns; googlemail.com

                Final-Recipient: rfc822; missing@gmail.com
                Action: failed
                Status: 5.1.1

                --bounce--
                """;
        var msg = new MimeMessage(Session.getInstance(new Properties()), new ByteArrayInputStream(raw.getBytes(StandardCharsets.UTF_8)));
        msg.setFlag(Flags.Flag.SEEN, true);
        assertThat(watcher.processBounce(msg)).isTrue();
        assertThat(msg.isSet(Flags.Flag.DELETED)).isTrue();
        verify(staff).recordBouncedStaffEmail(eq("missing@gmail.com"), anyString(), anyString(), anyBoolean());
    }
}
