package ru.edu.pr12;

public class ChannelFactory {
    public NotificationChannel get(ChannelType t) {
        /* TODO 5: switch по t -> new EmailChannel/SmsChannel/InternalChannel */
        if (t == null) {
            throw new IllegalArgumentException("ChannelType is null");
        }
        return switch (t) {
            case EMAIL -> new EmailChannel();
            case SMS -> new SmsChannel();
            case INTERNAL -> new InternalChannel();
        };
    }
}
