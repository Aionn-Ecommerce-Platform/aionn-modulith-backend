package com.aionn.notification.infrastructure.config.properties;

import com.aionn.notification.domain.valueobject.NotificationChannel;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class NotificationChannelPropertiesTest {

    private final NotificationChannelProperties properties = new NotificationChannelProperties();

    @Test
    void missingChannelSettingsFallBackToEnabled() {
        properties.setEmail(null);
        properties.setPush(null);
        properties.setInApp(null);

        assertThat(properties.isEnabled(NotificationChannel.EMAIL)).isTrue();
        assertThat(properties.isEnabled(NotificationChannel.PUSH)).isTrue();
        assertThat(properties.isEnabled(NotificationChannel.IN_APP)).isTrue();
    }

    @Test
    void enabledFlagIsReadPerChannel() {
        NotificationChannelProperties.Channel email = new NotificationChannelProperties.Channel();
        email.setEnabled(false);
        NotificationChannelProperties.Channel push = new NotificationChannelProperties.Channel();
        push.setEnabled(false);
        properties.setEmail(email);
        properties.setPush(push);

        assertThat(properties.isEnabled(NotificationChannel.EMAIL)).isFalse();
        assertThat(properties.isEnabled(NotificationChannel.PUSH)).isFalse();
        assertThat(properties.isEnabled(NotificationChannel.SMS)).isTrue();
        assertThat(properties.isEnabled(NotificationChannel.IN_APP)).isTrue();
    }

    @Test
    void channelDefaultsToEnabledUntilChanged() {
        NotificationChannelProperties.Channel channel = new NotificationChannelProperties.Channel();

        assertThat(channel.isEnabled()).isTrue();

        channel.setEnabled(false);

        assertThat(channel.isEnabled()).isFalse();
    }
}
