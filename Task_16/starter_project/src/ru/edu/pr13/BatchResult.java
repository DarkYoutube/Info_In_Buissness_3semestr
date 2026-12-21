package ru.edu.pr13;

import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

public class BatchResult {
    private final AtomicInteger success = new AtomicInteger();
    private final ConcurrentMap<String, String> errors = new ConcurrentHashMap<>();
    // Вариант 24: потокобезопасный счётчик документов, обработанных дольше 50 мс
    private final AtomicInteger slowDocuments = new AtomicInteger();

    public void registerSuccess() {
        success.incrementAndGet();
    }

    public void registerError(String id, String msg) {
        errors.put(id, msg);
    }

    public void registerSlowDocument() {
        slowDocuments.incrementAndGet();
    }

    public int successCount() {
        return success.get();
    }

    public ConcurrentMap<String, String> errors() {
        return errors;
    }

    // Вариант 24 (Часть Б): количество медленных документов (> 50 мс)
    public static int addSlowDocumentCount(BatchResult r) {
        if (r == null) {
            return 0;
        }
        return r.slowDocuments.get();
    }
}
