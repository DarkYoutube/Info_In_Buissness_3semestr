package ru.edu.pr12;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Scanner;

public class SelfCheck {
    private static int pass = 0;
    private static int fail = 0;

    public static void main(String[] args) {
        if (args.length > 0 && args[0].equals("--interactive")) {
            runInteractive();
            return;
        }
        runUnitTests();
        runDataDriven();
        System.out.println("PASS: " + pass + ", FAIL: " + fail);
    }

    private static void check(String name, boolean ok) {
        if (ok) {
            pass++;
            System.out.println("PASS " + name);
        } else {
            fail++;
            System.out.println("FAIL " + name);
        }
    }

    // Вариант 24 (Часть Б): подсчёт переключений SMS -> EMAIL по результату отправки
    public static int addSmsToEmailFallbackCount(NotificationResult r) {
        if (r != null && r.success() && r.details() != null && r.details().contains("fallback SMS->EMAIL")) {
            return 1;
        }
        return 0;
    }

    private static void runUnitTests() {
        EmailChannel emailCh = new EmailChannel();
        SmsChannel smsCh = new SmsChannel();
        InternalChannel intCh = new InternalChannel();
        ChannelFactory factory = new ChannelFactory();
        NotificationService service = new NotificationService(factory);

        // 1. NotificationRequest: создание record и accessor-методы
        NotificationRequest req1 = new NotificationRequest(ChannelType.EMAIL, "user@example.com", "hello");
        check("unit/01_request_record",
                req1.type() == ChannelType.EMAIL
                        && req1.recipient().equals("user@example.com")
                        && req1.message().equals("hello"));

        // 2-4. EmailChannel
        check("unit/02_email_supports_ok", emailCh.supports(req1));
        check("unit/03_email_supports_bad", !emailCh.supports(new NotificationRequest(ChannelType.EMAIL, "user", "hi")));
        check("unit/04_email_send", emailCh.send(req1).success());

        // 5-7. SmsChannel
        NotificationRequest smsOk = new NotificationRequest(ChannelType.SMS, "+79990000000", "code");
        check("unit/05_sms_supports_ok", smsCh.supports(smsOk));
        check("unit/06_sms_supports_bad", !smsCh.supports(new NotificationRequest(ChannelType.SMS, "89990000000", "code")));
        check("unit/07_sms_send", smsCh.send(smsOk).success());

        // 8-9. InternalChannel
        check("unit/08_internal_supports_ok", intCh.supports(new NotificationRequest(ChannelType.INTERNAL, "u-100", "msg")));
        check("unit/09_internal_supports_empty", !intCh.supports(new NotificationRequest(ChannelType.INTERNAL, "", "msg")));

        // 10-12. ChannelFactory
        check("unit/10_factory_email", factory.get(ChannelType.EMAIL) instanceof EmailChannel);
        check("unit/11_factory_sms", factory.get(ChannelType.SMS) instanceof SmsChannel);
        check("unit/12_factory_internal", factory.get(ChannelType.INTERNAL) instanceof InternalChannel);

        // 13. NotificationService: успешная EMAIL-отправка
        check("unit/13_service_email_ok", service.notify(req1).success());

        // 14. NotificationService: SMS с некорректным телефоном (и не email) -> success=false
        NotificationResult badSms = service.notify(new NotificationRequest(ChannelType.SMS, "89990000000", "code"));
        check("unit/14_service_sms_bad", !badSms.success());

        // 15. NotificationService: INTERNAL с пустым recipient -> success=false
        NotificationResult badInt = service.notify(new NotificationRequest(ChannelType.INTERNAL, "", "msg"));
        check("unit/15_service_internal_empty", !badInt.success());

        // 16. NotificationService: запрос с type=null -> IllegalArgumentException
        boolean threwNullType = false;
        try {
            service.notify(new NotificationRequest(null, "u-1", "msg"));
        } catch (IllegalArgumentException e) {
            threwNullType = true;
        }
        check("unit/16_service_null_type", threwNullType);

        // 17. NotificationService: запрос с пустым message -> success=false (R2)
        NotificationResult emptyMsg = service.notify(new NotificationRequest(ChannelType.EMAIL, "a@b.ru", ""));
        check("unit/17_service_empty_message", !emptyMsg.success());

        // 18. NotificationService (DI): фейковая фабрика в конструкторе
        Map<ChannelType, NotificationChannel> fakeMap = new HashMap<>();
        fakeMap.put(ChannelType.EMAIL, new NotificationChannel() {
            @Override
            public boolean supports(NotificationRequest r) {
                return true;
            }

            @Override
            public NotificationResult send(NotificationRequest r) {
                return new NotificationResult(true, "fake_sent");
            }
        });
        ChannelFactory fakeFactory = new ChannelFactory() {
            @Override
            public NotificationChannel get(ChannelType t) {
                return fakeMap.get(t);
            }
        };
        NotificationService fakeService = new NotificationService(fakeFactory);
        NotificationResult fakeRes = fakeService.notify(new NotificationRequest(ChannelType.EMAIL, "any", "hi"));
        check("unit/18_service_di_fake", fakeRes.success() && fakeRes.details().equals("fake_sent"));

        // --- ПРОВЕРКИ ИНДИВИДУАЛЬНОГО ВАРИАНТА 24 ---
        // 19 (Часть А - 1): неудача SMS (адресат - email), успешный повтор через EMAIL
        NotificationResult fbOk = service.notify(new NotificationRequest(ChannelType.SMS, "user@example.com", "Alert"));
        check("unit/19_var24_A_fallback_ok", fbOk.success() && fbOk.details().contains("fallback SMS->EMAIL"));

        // 20 (Часть А - 2): неудача SMS (некорректный адресат "bad_addr"), повтор через EMAIL тоже не проходит -> success=false
        NotificationResult fbFail = service.notify(new NotificationRequest(ChannelType.SMS, "bad_addr", "Alert"));
        check("unit/20_var24_A_fallback_fail", !fbFail.success());

        // 21 (Часть Б - 1): addSmsToEmailFallbackCount на обычной отправке без переключения -> 0
        NotificationResult normalSms = service.notify(smsOk);
        check("unit/21_var24_B_count_zero", addSmsToEmailFallbackCount(normalSms) == 0);

        // 22 (Часть Б - 2): addSmsToEmailFallbackCount при переключении SMS->EMAIL -> 1
        check("unit/22_var24_B_count_one", addSmsToEmailFallbackCount(fbOk) == 1);
    }

    private static void runDataDriven() {
        NotificationService service = new NotificationService(new ChannelFactory());
        try {
            List<String> lines = Files.readAllLines(Paths.get("/home/dark/Desktop/Info_In_Buissness_3semestr/Task_15/starter_project/data/sample.csv"));
            int row = 0;
            for (int i = 1; i < lines.size(); i++) {
                String line = lines.get(i).trim();
                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }
                row++;
                String[] parts = line.split(";", -1);
                ChannelType type = ChannelType.valueOf(parts[0]);
                String recipient = parts[1];
                String message = parts[2];
                boolean expectedSuccess = Boolean.parseBoolean(parts[3]);

                NotificationResult res = service.notify(new NotificationRequest(type, recipient, message));
                check("data/" + row + "_" + type, res.success() == expectedSuccess);
            }
        } catch (Exception e) {
            check("data/read_error", false);
        }
    }

    private static void runInteractive() {
        NotificationService service = new NotificationService(new ChannelFactory());
        Scanner sc = new Scanner(System.in);
        System.out.println("Format: <CHANNEL> <recipient> <message> (or exit)");
        while (sc.hasNextLine()) {
            String line = sc.nextLine().trim();
            if (line.isEmpty() || line.equalsIgnoreCase("exit")) {
                break;
            }
            try {
                String[] p = line.split(" ", 3);
                ChannelType type = ChannelType.valueOf(p[0].toUpperCase());
                NotificationResult res = service.notify(new NotificationRequest(type, p[1], p[2]));
                System.out.println("Success: " + res.success() + " | Details: " + res.details()
                        + " | FallbackCount: " + addSmsToEmailFallbackCount(res));
            } catch (Exception e) {
                System.out.println("Error: " + e.getMessage());
            }
        }
    }
}
