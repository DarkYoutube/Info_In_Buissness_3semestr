package ru.edu.pr12;

public class EmailChannel implements NotificationChannel {
    @Override
    public boolean supports(NotificationRequest r) {
        /* TODO 1: recipient содержит «@» и не пустой */
        if (r == null || r.recipient() == null || r.recipient().isBlank()) {
            return false;
        }
        return r.recipient().contains("@");
    }

    @Override
    public NotificationResult send(NotificationRequest r) {
        /* TODO 2: вернуть успешный результат с деталями */
        return new NotificationResult(true, "email sent to " + r.recipient());
    }
}
