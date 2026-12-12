package com.aionn.notification.infrastructure.policy;

import com.aionn.notification.domain.valueobject.NotificationChannel;
import com.aionn.notification.infrastructure.config.properties.NotificationChannelProperties;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SpringNotificationChannelPolicyTest {

    private final NotificationChannelProperties properties = new NotificationChannelProperties();
    private final SpringNotificationChannelPolicy policy = new SpringNotificationChannelPolicy(properties);

    @Test
    void channelsAreEnabledByDefault() {
        assertThat(policy.isEnabled(NotificationChannel.EMAIL)).isTrue();
        assertThat(policy.isEnabled(NotificationChannel.SMS)).isTrue();
        assertThat(policy.isEnabled(NotificationChannel.PUSH)).isTrue();
        assertThat(policy.isEnabled(NotificationChannel.IN_APP)).isTrue();
    }

    @Test
    void disabledChannelIsReportedAsDisabled() {
        NotificationChannelProperties.Channel sms = new NotificationChannelProperties.Channel();
        sms.setEnabled(false);
        properties.setSms(sms);

        assertThat(policy.isEnabled(NotificationChannel.SMS)).isFalse();
        assertThat(policy.isEnabled(NotificationChannel.EMAIL)).isTrue();
    }
}
