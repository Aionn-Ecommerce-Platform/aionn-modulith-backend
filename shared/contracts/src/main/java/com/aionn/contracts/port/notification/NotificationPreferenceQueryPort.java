package com.aionn.contracts.port.notification;






public interface NotificationPreferenceQueryPort {

    NotificationPreferenceSnapshot find(String userId);

    record NotificationPreferenceSnapshot(
            boolean orderUpdatesEnabled,
            boolean promotionsEnabled,
            boolean chatEnabled,
            boolean systemEnabled) {

        public static NotificationPreferenceSnapshot defaults() {
            return new NotificationPreferenceSnapshot(true, true, true, true);
        }
    }
}
