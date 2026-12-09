package com.fincore.notification_service.email;

import java.time.OffsetDateTime;
import java.util.UUID;

public record EmailLogResponse(
        UUID id,
        UUID customerId,
        String recipientEmail,
        String emailType,
        String subject,
        String maskedAccount,
        String referenceId,
        boolean hasAttachment,
        String attachmentName,
        String status,
        String provider,
        String errorMessage,
        OffsetDateTime sentAt,
        OffsetDateTime createdAt
) {
    public static EmailLogResponse from(EmailLog e) {
        return new EmailLogResponse(
                e.getId(),
                e.getCustomerId(),
                e.getRecipientEmail(),
                e.getEmailType(),
                e.getSubject(),
                e.getMaskedAccount(),
                e.getReferenceId(),
                e.isHasAttachment(),
                e.getAttachmentName(),
                e.getStatus(),
                e.getProvider(),
                e.getErrorMessage(),
                e.getSentAt(),
                e.getCreatedAt()
        );
    }
}
