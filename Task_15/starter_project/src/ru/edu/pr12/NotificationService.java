package ru.edu.pr12;

public class NotificationService {
    private final ChannelFactory factory;

    public NotificationService(ChannelFactory f) {
        factory = f;
    }

    public NotificationResult notify(NotificationRequest r) {
        if (r == null || r.type() == null) {
            throw new IllegalArgumentException("request or type is null");
        }
        if (r.recipient() == null || r.recipient().isBlank()) {
            return new NotificationResult(false, "empty recipient");
        }
        if (r.message() == null || r.message().isBlank()) {
            return new NotificationResult(false, "empty message");
        }

        NotificationChannel c = factory.get(r.type());
        if (!c.supports(r)) {
            // Вариант 24 (Часть А): при неудаче SMS повторяем отправку через EMAIL
            if (r.type() == ChannelType.SMS) {
                return tryEmailFallback(r);
            }
            return new NotificationResult(false, "invalid recipient");
        }

        NotificationResult res = c.send(r);
        if (!res.success() && r.type() == ChannelType.SMS) {
            return tryEmailFallback(r);
        }
        return res;
    }

    private NotificationResult tryEmailFallback(NotificationRequest r) {
        NotificationRequest emailReq = new NotificationRequest(ChannelType.EMAIL, r.recipient(), r.message());
        NotificationChannel emailChannel = factory.get(ChannelType.EMAIL);
        if (!emailChannel.supports(emailReq)) {
            return new NotificationResult(false, "fallback SMS->EMAIL failed: invalid recipient");
        }
        NotificationResult fallbackRes = emailChannel.send(emailReq);
        if (fallbackRes.success()) {
            return new NotificationResult(true, "fallback SMS->EMAIL: " + fallbackRes.details());
        }
        return new NotificationResult(false, "fallback SMS->EMAIL failed");
    }
}
