CREATE TABLE notification_templates (
    template_id  VARCHAR(50) PRIMARY KEY,
    event_type   VARCHAR(100) NOT NULL,
    channel      VARCHAR(20)  NOT NULL,
    category     VARCHAR(20)  NOT NULL,
    locale       VARCHAR(20)  NOT NULL DEFAULT 'vi-VN',
    subject      TEXT,
    content      TEXT NOT NULL,
    placeholders JSONB NOT NULL DEFAULT '[]'::jsonb,
    version      INT  NOT NULL DEFAULT 1,
    is_active    BOOLEAN NOT NULL DEFAULT TRUE,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at   TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE UNIQUE INDEX idx_notification_templates_event_channel_locale
    ON notification_templates(event_type, channel, locale);

CREATE TABLE notifications (
    noti_id              VARCHAR(50) PRIMARY KEY,
    user_id              VARCHAR(50) NOT NULL,
    template_id          VARCHAR(50),
    channel              VARCHAR(20) NOT NULL,
    category             VARCHAR(20) NOT NULL,
    priority             VARCHAR(20) NOT NULL,
    subject              TEXT,
    content              TEXT NOT NULL,
    campaign_id          VARCHAR(50),
    status               VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    retry_count          INT NOT NULL DEFAULT 0,
    last_failure_reason  TEXT,
    version              BIGINT      NOT NULL DEFAULT 0,
    created_at           TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at           TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    sent_at              TIMESTAMPTZ,
    read_at              TIMESTAMPTZ,
    deleted_at           TIMESTAMPTZ
);
CREATE INDEX idx_notifications_user_status         ON notifications(user_id, status);
CREATE INDEX idx_notifications_user_channel_status ON notifications(user_id, channel, status);
CREATE INDEX idx_notifications_campaign_status     ON notifications(campaign_id, status);
CREATE INDEX idx_notifications_status_retry        ON notifications(status, retry_count);

CREATE TABLE notification_delivery_attempts (
    attempt_id         VARCHAR(150) PRIMARY KEY,
    notification_id    VARCHAR(50)  NOT NULL REFERENCES notifications(noti_id),
    channel            VARCHAR(20)  NOT NULL,
    attempt_number     INTEGER      NOT NULL,
    status             VARCHAR(20)  NOT NULL,
    provider_message_id VARCHAR(255),
    error              TEXT,
    started_at         TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    completed_at       TIMESTAMPTZ,
    updated_at         TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_notification_delivery_attempt UNIQUE (notification_id, attempt_number)
);
CREATE INDEX idx_notification_delivery_attempt_status
    ON notification_delivery_attempts(notification_id, status);

CREATE TABLE device_tokens (
    token_id      VARCHAR(50) PRIMARY KEY,
    user_id       VARCHAR(50) NOT NULL,
    device_token  VARCHAR(512) NOT NULL,
    os            VARCHAR(20),
    is_active     BOOLEAN NOT NULL DEFAULT TRUE,
    version       BIGINT      NOT NULL DEFAULT 0,
    registered_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at    TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_device_tokens_user              ON device_tokens(user_id);
CREATE UNIQUE INDEX idx_device_tokens_user_token ON device_tokens(user_id, device_token);

CREATE TABLE notification_subscriptions (
    user_id    VARCHAR(50) PRIMARY KEY,
    settings   JSONB NOT NULL DEFAULT '{}'::jsonb,
    version    BIGINT      NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE notification_configurations (
    provider_id           VARCHAR(50) PRIMARY KEY,
    channel               VARCHAR(20) NOT NULL,
    provider_type         VARCHAR(50) NOT NULL,
    config                JSONB NOT NULL DEFAULT '{}'::jsonb,
    is_active             BOOLEAN NOT NULL DEFAULT TRUE,
    rate_limit_per_minute INT NOT NULL DEFAULT 60,
    configured_by         VARCHAR(50),
    version               BIGINT      NOT NULL DEFAULT 0,
    created_at            TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at            TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_provider_channel_active ON notification_configurations(channel, is_active);

-- Default identity-driven templates (vi-VN). Event-type strings match
-- IdentityNotificationAdapter and IdentityEventListener.
INSERT INTO notification_templates (template_id, event_type, channel, category, locale, subject, content, placeholders, version, is_active)
VALUES
('idn_pwd_reset_em_vi',
 'identity.password-reset-requested', 'EMAIL', 'SECURITY', 'vi-VN',
 'Yeu cau dat lai mat khau',
 'Ban vua yeu cau dat lai mat khau. Token: {{resetToken}}. Neu khong phai ban, vui long bo qua email nay.',
 '["resetToken"]'::jsonb, 1, TRUE),

('idn_pwd_changed_em_vi',
 'identity.password-changed', 'EMAIL', 'SECURITY', 'vi-VN',
 'Mat khau da duoc thay doi',
 'Mat khau tai khoan Aionn cua ban vua duoc thay doi (kenh: {{channelHint}}). Neu khong phai ban, hay lien he ho tro ngay.',
 '["channelHint"]'::jsonb, 1, TRUE),

('idn_pwd_changed_in_vi',
 'identity.password-changed', 'IN_APP', 'SECURITY', 'vi-VN',
 'Mat khau da duoc thay doi',
 'Mat khau cua ban vua duoc thay doi qua {{channelHint}}.',
 '["channelHint"]'::jsonb, 1, TRUE),

('idn_email_changed_em_vi',
 'identity.email-changed', 'EMAIL', 'SECURITY', 'vi-VN',
 'Email da duoc cap nhat',
 'Email tai khoan Aionn vua doi tu {{oldEmail}} sang {{newEmail}}. Neu khong phai ban, hay lien he ho tro ngay.',
 '["oldEmail","newEmail"]'::jsonb, 1, TRUE),

('idn_email_changed_in_vi',
 'identity.email-changed', 'IN_APP', 'SECURITY', 'vi-VN',
 'Email da duoc cap nhat',
 'Email tai khoan vua doi sang {{newEmail}}.',
 '["newEmail"]'::jsonb, 1, TRUE),

('idn_phone_changed_sms_vi',
 'identity.phone-changed', 'SMS', 'SECURITY', 'vi-VN',
 NULL,
 'Aionn: so dien thoai tai khoan vua doi tu {{oldPhone}} sang {{newPhone}}.',
 '["oldPhone","newPhone"]'::jsonb, 1, TRUE),

('idn_phone_changed_in_vi',
 'identity.phone-changed', 'IN_APP', 'SECURITY', 'vi-VN',
 'So dien thoai da thay doi',
 'So dien thoai tai khoan vua doi sang {{newPhone}}.',
 '["newPhone"]'::jsonb, 1, TRUE),

('idn_email_otp_em_vi',
 'identity.email-otp', 'EMAIL', 'SECURITY', 'vi-VN',
 'Ma xac thuc Aionn',
 'Ma xac thuc email cua ban la {{otpCode}}. Hieu luc 5 phut. Vui long khong chia se voi nguoi khac.',
 '["otpCode"]'::jsonb, 1, TRUE),

('idn_phone_otp_sms_vi',
 'identity.phone-otp', 'SMS', 'SECURITY', 'vi-VN',
 NULL,
 'Aionn: ma xac thuc cua ban la {{otpCode}}. Hieu luc 5 phut. Khong chia se voi ai.',
 '["otpCode"]'::jsonb, 1, TRUE),

('idn_reg_otp_sms_vi',
 'identity.registration-otp', 'SMS', 'SECURITY', 'vi-VN',
 NULL,
 'Aionn: ma OTP dang ky cua ban la {{otpCode}}. Hieu luc 5 phut. Khong chia se voi ai.',
 '["otpCode"]'::jsonb, 1, TRUE);

-- Chat -> notification fan-out templates. Triggered by
-- MessageSentIntegrationEvent for offline recipients only.
INSERT INTO notification_templates (template_id, event_type, channel, category, locale, subject, content, placeholders, version, is_active)
VALUES
('chat_msg_in_app_vi',
 'chat.message-received', 'IN_APP', 'CHAT', 'vi-VN',
 '{{senderName}} vừa gửi tin nhắn',
 '{{messagePreview}}',
 '["senderName","messagePreview","conversationId"]'::jsonb, 1, TRUE),

('chat_msg_email_vi',
 'chat.message-received', 'EMAIL', 'CHAT', 'vi-VN',
 'Tin nhắn mới từ {{senderName}}',
 '{{senderName}} đã gửi cho bạn một tin nhắn:\n\n{{messagePreview}}\n\nMở Aionn để trả lời.',
 '["senderName","messagePreview","conversationId"]'::jsonb, 1, FALSE),

('chat_msg_push_vi',
 'chat.message-received', 'PUSH', 'CHAT', 'vi-VN',
 '{{senderName}}',
 '{{messagePreview}}',
 '["senderName","messagePreview","conversationId"]'::jsonb, 1, TRUE);

-- English counterparts for the built-in templates.

INSERT INTO notification_templates (template_id, event_type, channel, category, locale, subject, content, placeholders, version, is_active)
VALUES
('idn_pwd_reset_em_en',
 'identity.password-reset-requested', 'EMAIL', 'SECURITY', 'en-US',
 'Password Reset Request',
 'You have requested a password reset. Token: {{resetToken}}. If this was not you, please ignore this email.',
 '["resetToken"]'::jsonb, 1, TRUE),

('idn_pwd_changed_em_en',
 'identity.password-changed', 'EMAIL', 'SECURITY', 'en-US',
 'Your password has been changed',
 'Your Aionn account password has been changed (channel: {{channelHint}}). If this was not you, please contact support immediately.',
 '["channelHint"]'::jsonb, 1, TRUE),

('idn_pwd_changed_in_en',
 'identity.password-changed', 'IN_APP', 'SECURITY', 'en-US',
 'Password Changed',
 'Your password has been changed via {{channelHint}}.',
 '["channelHint"]'::jsonb, 1, TRUE),

('idn_email_changed_em_en',
 'identity.email-changed', 'EMAIL', 'SECURITY', 'en-US',
 'Email Address Updated',
 'Your Aionn account email address was changed from {{oldEmail}} to {{newEmail}}. If this was not you, please contact support immediately.',
 '["oldEmail","newEmail"]'::jsonb, 1, TRUE),

('idn_email_changed_in_en',
 'identity.email-changed', 'IN_APP', 'SECURITY', 'en-US',
 'Email Address Updated',
 'Your account email address has been updated to {{newEmail}}.',
 '["newEmail"]'::jsonb, 1, TRUE),

('idn_phone_changed_sms_en',
 'identity.phone-changed', 'SMS', 'SECURITY', 'en-US',
 NULL,
 'Aionn: your account phone number has been changed from {{oldPhone}} to {{newPhone}}.',
 '["oldPhone","newPhone"]'::jsonb, 1, TRUE),

('idn_phone_changed_in_en',
 'identity.phone-changed', 'IN_APP', 'SECURITY', 'en-US',
 'Phone Number Updated',
 'Your account phone number has been updated to {{newPhone}}.',
 '["newPhone"]'::jsonb, 1, TRUE),

('idn_email_otp_em_en',
 'identity.email-otp', 'EMAIL', 'SECURITY', 'en-US',
 'Aionn Verification Code',
 'Your email verification code is {{otpCode}}. Valid for 5 minutes. Please do not share it with others.',
 '["otpCode"]'::jsonb, 1, TRUE),

('idn_phone_otp_sms_en',
 'identity.phone-otp', 'SMS', 'SECURITY', 'en-US',
 NULL,
 'Aionn: your verification code is {{otpCode}}. Valid for 5 minutes. Do not share it.',
 '["otpCode"]'::jsonb, 1, TRUE),

('idn_reg_otp_sms_en',
 'identity.registration-otp', 'SMS', 'SECURITY', 'en-US',
 NULL,
 'Aionn: your registration OTP is {{otpCode}}. Valid for 5 minutes. Do not share it.',
 '["otpCode"]'::jsonb, 1, TRUE),

('chat_msg_in_app_en',
 'chat.message-received', 'IN_APP', 'CHAT', 'en-US',
 '{{senderName}} sent a message',
 '{{messagePreview}}',
 '["senderName","messagePreview","conversationId"]'::jsonb, 1, TRUE),

('chat_msg_email_en',
 'chat.message-received', 'EMAIL', 'CHAT', 'en-US',
 'New message from {{senderName}}',
 '{{senderName}} has sent you a message:\n\n{{messagePreview}}\n\nOpen Aionn to reply.',
 '["senderName","messagePreview","conversationId"]'::jsonb, 1, FALSE),

('chat_msg_push_en',
 'chat.message-received', 'PUSH', 'CHAT', 'en-US',
 '{{senderName}}',
 '{{messagePreview}}',
 '["senderName","messagePreview","conversationId"]'::jsonb, 1, TRUE);

INSERT INTO notification_templates (
    template_id, event_type, channel, category, locale, subject, content,
    placeholders, version, is_active
) VALUES
('inv_safety_stock_in_vi',
 'inventory.safety-stock-breached', 'IN_APP', 'SYSTEM', 'vi-VN',
 'Cảnh báo tồn kho thấp',
 'SKU {{skuId}} tại kho {{warehouseId}} chỉ còn {{availableQty}} sản phẩm (ngưỡng an toàn {{safetyStockQty}}).',
 '["skuId","warehouseId","availableQty","safetyStockQty"]'::jsonb, 1, TRUE),
('inv_safety_stock_in_en',
 'inventory.safety-stock-breached', 'IN_APP', 'SYSTEM', 'en-US',
 'Low stock warning',
 'SKU {{skuId}} in warehouse {{warehouseId}} has only {{availableQty}} units left (safety stock {{safetyStockQty}}).',
 '["skuId","warehouseId","availableQty","safetyStockQty"]'::jsonb, 1, TRUE)
ON CONFLICT (event_type, channel, locale) DO NOTHING;

INSERT INTO notification_templates (
    template_id, event_type, channel, category, locale, subject, content,
    placeholders, version, is_active
) VALUES
('merchant_follower_in_vi',
 'catalog.merchant-follower-update', 'IN_APP', 'PROMOTION', 'vi-VN',
 '{{title}}', '{{message}}',
 '["title","message","targetUrl","merchantId"]'::jsonb, 1, TRUE),
('merchant_follower_push_vi',
 'catalog.merchant-follower-update', 'PUSH', 'PROMOTION', 'vi-VN',
 '{{title}}', '{{message}}',
 '["title","message","targetUrl","merchantId"]'::jsonb, 1, TRUE),
('merchant_follower_in_en',
 'catalog.merchant-follower-update', 'IN_APP', 'PROMOTION', 'en-US',
 '{{title}}', '{{message}}',
 '["title","message","targetUrl","merchantId"]'::jsonb, 1, TRUE),
('merchant_follower_push_en',
 'catalog.merchant-follower-update', 'PUSH', 'PROMOTION', 'en-US',
 '{{title}}', '{{message}}',
 '["title","message","targetUrl","merchantId"]'::jsonb, 1, TRUE)
ON CONFLICT (event_type, channel, locale) DO NOTHING;

INSERT INTO notification_templates (
    template_id, event_type, channel, category, locale, subject, content,
    placeholders, version, is_active
) VALUES
('product_back_in_stock_in_vi',
 'catalog.product-back-in-stock', 'IN_APP', 'PROMOTION', 'vi-VN',
 'Sản phẩm bạn quan tâm đã có hàng',
 '{{productName}} đã có hàng trở lại. Mua ngay kẻo lỡ!',
 '["productName","skuId","productId","targetUrl"]'::jsonb, 1, TRUE),
('product_back_in_stock_push_vi',
 'catalog.product-back-in-stock', 'PUSH', 'PROMOTION', 'vi-VN',
 'Sản phẩm bạn quan tâm đã có hàng',
 '{{productName}} đã có hàng trở lại. Mua ngay kẻo lỡ!',
 '["productName","skuId","productId","targetUrl"]'::jsonb, 1, TRUE),
('product_back_in_stock_in_en',
 'catalog.product-back-in-stock', 'IN_APP', 'PROMOTION', 'en-US',
 'A product you wanted is back in stock',
 '{{productName}} is available again. Grab it before it sells out!',
 '["productName","skuId","productId","targetUrl"]'::jsonb, 1, TRUE),
('product_back_in_stock_push_en',
 'catalog.product-back-in-stock', 'PUSH', 'PROMOTION', 'en-US',
 'A product you wanted is back in stock',
 '{{productName}} is available again. Grab it before it sells out!',
 '["productName","skuId","productId","targetUrl"]'::jsonb, 1, TRUE)
ON CONFLICT (event_type, channel, locale) DO NOTHING;

INSERT INTO notification_templates (
    template_id, event_type, channel, category, locale, subject, content,
    placeholders, version, is_active
) VALUES
('shipping_delivery_failed_in_vi',
 'shipping.delivery-failed', 'IN_APP', 'SHIPPING', 'vi-VN',
 'Giao hàng chưa thành công',
 'Đơn hàng {{orderId}} giao thất bại lần {{attemptCount}}: {{reason}}. Chúng tôi sẽ thử giao lại hoặc liên hệ hỗ trợ nếu cần.',
 '["orderId","reason","attemptCount"]'::jsonb, 1, TRUE),
('shipping_delivery_failed_push_vi',
 'shipping.delivery-failed', 'PUSH', 'SHIPPING', 'vi-VN',
 'Giao hàng chưa thành công',
 'Đơn hàng {{orderId}} giao thất bại lần {{attemptCount}}: {{reason}}.',
 '["orderId","reason","attemptCount"]'::jsonb, 1, TRUE),
('shipping_delivery_failed_in_en',
 'shipping.delivery-failed', 'IN_APP', 'SHIPPING', 'en-US',
 'Delivery attempt failed',
 'Order {{orderId}} delivery attempt {{attemptCount}} failed: {{reason}}. We will retry delivery or contact you for support.',
 '["orderId","reason","attemptCount"]'::jsonb, 1, TRUE),
('shipping_delivery_failed_push_en',
 'shipping.delivery-failed', 'PUSH', 'SHIPPING', 'en-US',
 'Delivery attempt failed',
 'Order {{orderId}} delivery attempt {{attemptCount}} failed: {{reason}}.',
 '["orderId","reason","attemptCount"]'::jsonb, 1, TRUE)
ON CONFLICT (event_type, channel, locale) DO NOTHING;

INSERT INTO notification_templates (
    template_id, event_type, channel, category, locale, subject, content,
    placeholders, version, is_active
) VALUES
('shipping_returned_in_vi',
 'shipping.returned', 'IN_APP', 'SHIPPING', 'vi-VN',
 'Đơn hàng đã được hoàn về',
 'Đơn hàng {{orderId}} đã được hoàn về: {{reason}}. Vui lòng kiểm tra và xử lý return/refund.',
 '["orderId","shipmentId","reason"]'::jsonb, 1, TRUE),
('shipping_returned_push_vi',
 'shipping.returned', 'PUSH', 'SHIPPING', 'vi-VN',
 'Đơn hàng đã được hoàn về',
 'Đơn hàng {{orderId}} đã được hoàn về: {{reason}}.',
 '["orderId","shipmentId","reason"]'::jsonb, 1, TRUE),
('shipping_returned_in_en',
 'shipping.returned', 'IN_APP', 'SHIPPING', 'en-US',
 'Order returned',
 'Order {{orderId}} was returned: {{reason}}. Please review and process the return/refund.',
 '["orderId","shipmentId","reason"]'::jsonb, 1, TRUE),
('shipping_returned_push_en',
 'shipping.returned', 'PUSH', 'SHIPPING', 'en-US',
 'Order returned',
 'Order {{orderId}} was returned: {{reason}}.',
 '["orderId","shipmentId","reason"]'::jsonb, 1, TRUE)
ON CONFLICT (event_type, channel, locale) DO NOTHING;

-- V9.1__notification_dedupe_key.sql
-- Chat notifications are accumulated per conversation instead of creating a new
-- row for every message. dedupe_key carries "chat:<conversationId>" for in-app
-- chat notifications; other notification types leave it NULL.
ALTER TABLE notifications
    ADD COLUMN IF NOT EXISTS dedupe_key VARCHAR(120);

CREATE INDEX IF NOT EXISTS idx_notifications_dedupe
    ON notifications(user_id, dedupe_key, channel, status);

-- V900.16.0__drop_notification_configurations.sql
-- Provider credentials and sender selection live in application-notification.yml.
-- The DB-backed provider screen has been removed.
-- Version stays above the demo seeds (900.9.2 inserts provider rows) so a fresh
-- dev database can apply the demo data before this cleanup runs.
DROP TABLE IF EXISTS notification_configurations;
