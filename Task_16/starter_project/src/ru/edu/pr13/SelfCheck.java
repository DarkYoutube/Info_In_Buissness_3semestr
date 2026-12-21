package ru.edu.pr13;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

public class SelfCheck {
    private static int pass = 0;
    private static int fail = 0;

    public static void main(String[] args) {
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

    private static void runUnitTests() {
        DocumentProcessor docProc = new DocumentProcessor();

        // 1. new Document("D1", 120, "PDF")
        Document d1 = new Document("D1", 120, "PDF");
        check("unit/01_document_record",
                d1.id().equals("D1") && d1.sizeKb() == 120 && d1.type().equals("PDF"));

        // 2. DocumentProcessor.process с sizeKb=120
        ProcessingResult pr1 = docProc.process(d1);
        check("unit/02_process_valid", pr1.documentId().equals("D1"));

        // 3. DocumentProcessor.process с sizeKb=-1 -> IAE
        boolean threwNeg = false;
        try {
            docProc.process(new Document("D_BAD", -1, "PDF"));
        } catch (IllegalArgumentException e) {
            threwNeg = true;
        }
        check("unit/03_process_negative_size", threwNeg);

        // 4. BatchResult.registerSuccess 3 раза
        BatchResult br4 = new BatchResult();
        br4.registerSuccess();
        br4.registerSuccess();
        br4.registerSuccess();
        check("unit/04_register_success_3", br4.successCount() == 3);

        // 5. BatchResult.registerError 2 раза
        BatchResult br5 = new BatchResult();
        br5.registerError("D1", "err1");
        br5.registerError("D2", "err2");
        check("unit/05_register_error_2", br5.errors().size() == 2);

        // 6. registerSuccess из 4 потоков -> 4 без гонки (R4)
        final BatchResult br6 = new BatchResult();
        Thread[] threads = new Thread[4];
        for (int i = 0; i < 4; i++) {
            threads[i] = new Thread(new Runnable() {
                @Override
                public void run() {
                    br6.registerSuccess();
                }
            });
            threads[i].start();
        }
        for (int i = 0; i < 4; i++) {
            try {
                threads[i].join();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        check("unit/06_concurrent_4_threads", br6.successCount() == 4);

        // 7. BatchProcessor с poolSize=0 -> приведение к 1 (R1)
        BatchProcessor bp = new BatchProcessor(docProc);
        List<Document> twoDocs = List.of(new Document("D1", 10, "PDF"), new Document("D2", 20, "TXT"));
        check("unit/07_pool_size_0_clamped", bp.processAll(twoDocs, 0).successCount() == 2);

        // 8. BatchProcessor с poolSize=20 -> приведение к 8 (R1)
        check("unit/08_pool_size_20_clamped", bp.processAll(twoDocs, 20).successCount() == 2);

        // 9. processAll с пустым списком -> пустой BatchResult
        BatchResult emptyRes = bp.processAll(new ArrayList<Document>(), 2);
        check("unit/09_empty_list", emptyRes.successCount() == 0 && emptyRes.errors().isEmpty());

        // 10. processAll с одним документом -> successCount()==1
        check("unit/10_single_doc", bp.processAll(List.of(d1), 2).successCount() == 1);

        // 11. processAll с 4 документами, poolSize=2 -> successCount()==4
        List<Document> fourDocs = List.of(
                new Document("D1", 10, "PDF"),
                new Document("D2", 20, "DOCX"),
                new Document("D3", 30, "TXT"),
                new Document("D4", 40, "PDF")
        );
        check("unit/11_four_docs_pool_2", bp.processAll(fourDocs, 2).successCount() == 4);

        // 12. документ с sizeKb=-1 в партии -> errors содержит id, остальные обработаны (R2)
        List<Document> mixedDocs = List.of(
                new Document("D1", 10, "PDF"),
                new Document("D_ERR", -1, "PDF"),
                new Document("D2", 20, "TXT")
        );
        BatchResult mixedRes = bp.processAll(mixedDocs, 2);
        check("unit/12_partial_failure", mixedRes.successCount() == 2 && mixedRes.errors().containsKey("D_ERR"));

        // 13. после processAll executor.isShutdown()==true (R5)
        check("unit/13_executor_shutdown", bp.isLastExecutorShutdown());

        // 14. документ с id=null -> контролируемая ошибка
        List<Document> nullIdDocs = List.of(new Document(null, 50, "PDF"));
        BatchResult nullIdRes = bp.processAll(nullIdDocs, 2);
        check("unit/14_null_id_error", nullIdRes.successCount() == 0 && nullIdRes.errors().size() == 1);

        // 15. 100 документов, poolSize=8 -> successCount()==100 (без гонки, R4)
        List<Document> hundredDocs = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            hundredDocs.add(new Document("DOC-" + i, 10 + i, "PDF"));
        }
        check("unit/15_100_docs_pool_8", bp.processAll(hundredDocs, 8).successCount() == 100);

        // 16. документ с type="PDF" -> обработан успешно
        check("unit/16_type_pdf", bp.processAll(List.of(new Document("D1", 10, "PDF")), 2).successCount() == 1);

        // 17. документ с type="UNKNOWN" -> обработан успешно
        check("unit/17_type_unknown", bp.processAll(List.of(new Document("D1", 10, "UNKNOWN")), 2).successCount() == 1);

        // 18. повторный processAll на том же BatchProcessor -> новый BatchResult
        BatchResult firstRun = bp.processAll(List.of(d1), 2);
        BatchResult secondRun = bp.processAll(twoDocs, 2);
        check("unit/18_repeated_processAll", firstRun.successCount() == 1 && secondRun.successCount() == 2);

        // --- ПРОВЕРКИ ИНДИВИДУАЛЬНОГО ВАРИАНТА 24 ---
        // Создаём обработчик с имитацией задержки для крупных документов (sizeKb > 1000 -> задержка 70 мс)
        DocumentProcessor timedProcessor = new DocumentProcessor() {
            @Override
            public ProcessingResult process(Document d) {
                ProcessingResult r = super.process(d);
                if (d.sizeKb() > 1000) {
                    try {
                        Thread.sleep(70);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
                return r;
            }
        };
        BatchProcessor timedBp = new BatchProcessor(timedProcessor);

        // 19 (Часть А - 1): быстрая задача (<= 50 мс) -> не попадает в счётчик медленных
        BatchResult fastRes = timedBp.processAll(List.of(new Document("FAST-1", 100, "PDF")), 2);
        check("unit/19_var24_A_fast_task", fastRes.successCount() == 1 && BatchResult.addSlowDocumentCount(fastRes) == 0);

        // 20 (Часть А - 2): медленная задача (> 50 мс) -> учитывается и не мешает успеху
        BatchResult slowRes = timedBp.processAll(List.of(new Document("SLOW-1", 2000, "PDF")), 2);
        check("unit/20_var24_A_slow_task", slowRes.successCount() == 1 && BatchResult.addSlowDocumentCount(slowRes) == 1);

        // 21 (Часть Б - 1): addSlowDocumentCount для партии без медленных задач -> 0
        check("unit/21_var24_B_slow_count_zero", BatchResult.addSlowDocumentCount(fourDocs.isEmpty() ? null : bp.processAll(fourDocs, 2)) == 0);

        // 22 (Часть Б - 2): addSlowDocumentCount для смешанной партии (1 медленный, 2 быстрых) -> 1
        List<Document> mixedSpeedDocs = List.of(
                new Document("F1", 100, "PDF"),
                new Document("S1", 1500, "DOCX"),
                new Document("F2", 200, "TXT")
        );
        BatchResult mixedSpeedRes = timedBp.processAll(mixedSpeedDocs, 2);
        check("unit/22_var24_B_slow_count_one",
                mixedSpeedRes.successCount() == 3 && BatchResult.addSlowDocumentCount(mixedSpeedRes) == 1);
    }

    private static void runDataDriven() {
        List<Document> docs = new ArrayList<>();
        try {
            List<String> lines = Files.readAllLines(Paths.get("/home/dark/Desktop/Info_In_Buissness_3semestr/Task_16/starter_project/data/sample.csv"));
            for (int i = 1; i < lines.size(); i++) {
                String line = lines.get(i).trim();
                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }
                String[] parts = line.split(";", -1);
                String id = parts[0].isEmpty() ? null : parts[0];
                int sizeKb = Integer.parseInt(parts[1]);
                String type = parts[2];
                docs.add(new Document(id, sizeKb, type));
            }

            BatchProcessor bp = new BatchProcessor(new DocumentProcessor());
            long t1 = System.nanoTime();
            BatchResult seqRes = bp.processAll(docs, 1);
            long seqTime = System.nanoTime() - t1;

            long t2 = System.nanoTime();
            BatchResult parRes = bp.processAll(docs, 4);
            long parTime = System.nanoTime() - t2;

            System.out.println("DATA-DRIVEN: success=" + parRes.successCount()
                    + ", errors=" + parRes.errors().size()
                    + ", slowDocs=" + BatchResult.addSlowDocumentCount(parRes)
                    + " (seq=" + (seqTime / 1000) + "us, par=" + (parTime / 1000) + "us)");

            boolean ok = (parRes.successCount() == 6)
                    && (parRes.errors().size() == 2)
                    && (seqRes.successCount() == parRes.successCount());
            check("data/sample_csv_batch", ok);
        } catch (Exception e) {
            check("data/read_error", false);
        }
    }
}
