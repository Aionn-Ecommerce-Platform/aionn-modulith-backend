package com.aionn.notification.infrastructure.config.properties;

import com.aionn.notification.domain.valueobject.NotificationChannel;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "notification.channels")
public class NotificationChannelProperties {

    private Channel email = new Channel();
    private Channel sms = new Channel();
    private Channel push = new Channel();
    private Channel inApp = new Channel();

    public Channel getEmail() {
        return email;
    }

    public void setEmail(Channel email) {
        this.email = email;
    }

    public Channel getSms() {
        return sms;
    }

    public void setSms(Channel sms) {
        this.sms = sms;
    }

    public Channel getPush() {
        return push;
    }

    public void setPush(Channel push) {
        this.push = push;
    }

    public Channel getInApp() {
        return inApp;
    }

    public void setInApp(Channel inApp) {
        this.inApp = inApp;
    }

    public boolean isEnabled(NotificationChannel channel) {
        Channel settings = switch (channel) {
            case EMAIL -> email;
            case SMS -> sms;
            case PUSH -> push;
            case IN_APP -> inApp;
        };
        return settings == null || settings.isEnabled();
    }

    public static class Channel {

        private boolean enabled = true;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }
    }
}
