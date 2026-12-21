package ru.edu.pr12;

public class SmsChannel implements NotificationChannel {
    @Override
    public boolean supports(NotificationRequest r) {
        /* TODO 3: recipient начинается с «+», длина >= 11, только цифры */
        if (r == null || r.recipient() == null) {
            return false;
        }
        String phone = r.recipient();
        if (phone.length() < 11 || phone.charAt(0) != '+') {
            return false;
        }
        for (int i = 1; i < phone.length(); i++) {
            if (!Character.isDigit(phone.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    @Override
    public NotificationResult send(NotificationRequest r) {
        /* TODO 4: вернуть успешный результат с деталями */
        return new NotificationResult(true, "sms sent to " + r.recipient());
    }
}
