package ru.edu.pr13;

import java.util.*;
import java.util.concurrent.*;

public class BatchProcessor {
 private static final long SLOW_THRESHOLD_MS = 50L;

 private final DocumentProcessor processor;
 private ExecutorService lastExecutor;

 public BatchProcessor(DocumentProcessor p) {
  processor = p;
 }

 // Вспомогательный класс-обёртка результата задачи со временем выполнения (для Варианта 24)
 private static class TimedTaskResult {
  final ProcessingResult result;
  final long durationMs;

  TimedTaskResult(ProcessingResult result, long durationMs) {
   this.result = result;
   this.durationMs = durationMs;
  }
 }

 public BatchResult processAll(List<Document> docs, int poolSize) {
  // R1: приведение размера пула к диапазону 1..8
  int validPoolSize = Math.max(1, Math.min(poolSize, 8));

  BatchResult batchResult = new BatchResult();
  if (docs == null || docs.isEmpty()) {
   return batchResult;
  }

  ExecutorService executor = Executors.newFixedThreadPool(validPoolSize);
  this.lastExecutor = executor;

  try {
   List<Future<TimedTaskResult>> futures = new ArrayList<>();

   // Отправка задач Callable в пул
   for (int i = 0; i < docs.size(); i++) {
    final Document doc = docs.get(i);
    Callable<TimedTaskResult> task = new Callable<TimedTaskResult>() {
     @Override
     public TimedTaskResult call() throws Exception {
      long startMs = System.currentTimeMillis();
      ProcessingResult res = processor.process(doc);
      long elapsedMs = System.currentTimeMillis() - startMs;
      return new TimedTaskResult(res, elapsedMs);
     }
    };
    futures.add(executor.submit(task));
   }

   // Получение результатов и агрегация в основном потоке (R2, R3, R4)
   for (int i = 0; i < futures.size(); i++) {
    Document doc = docs.get(i);
    Future<TimedTaskResult> future = futures.get(i);
    String docId = (doc != null && doc.id() != null) ? doc.id() : "null_id_" + i;

    try {
     TimedTaskResult timedRes = future.get();
     batchResult.registerSuccess();
     // Вариант 24 (Часть А): обновление счётчика медленных документов в основном потоке
     if (timedRes.durationMs > SLOW_THRESHOLD_MS) {
      batchResult.registerSlowDocument();
     }
    } catch (ExecutionException e) {
     Throwable cause = e.getCause();
     String msg = (cause != null && cause.getMessage() != null)
             ? cause.getMessage()
             : "Ошибка обработки документа";
     batchResult.registerError(docId, msg);
    } catch (InterruptedException e) {
     Thread.currentThread().interrupt();
     batchResult.registerError(docId, "Ожидание прервано");
     break;
    }
   }
  } finally {
   // R5: гарантированное закрытие пула
   executor.shutdown();
   try {
    if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
     executor.shutdownNow();
    }
   } catch (InterruptedException e) {
    executor.shutdownNow();
    Thread.currentThread().interrupt();
   }
  }

  return batchResult;
 }

 public boolean isLastExecutorShutdown() {
  return lastExecutor == null || lastExecutor.isShutdown();
 }
}
