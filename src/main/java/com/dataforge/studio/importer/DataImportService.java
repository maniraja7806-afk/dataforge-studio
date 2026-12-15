package com.dataforge.studio.importer;

import com.dataforge.studio.database.connection.ActiveConnectionSession;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Streaming and batched CSV/JSON importer with preview support, column mapping,
 * null-marker translation, transaction wrapping, and row error reporting.
 */
public class DataImportService {

    public record ImportPreview(
            List<String> sourceColumns,
            List<List<String>> sampleRows,
            long estimatedRows
    ) {
    }

    public record ImportReport(
            long totalRead,
            long insertedRows,
            long failedRows,
            List<String> errors
    ) {
    }

    private final ObjectMapper mapper = new ObjectMapper();

    public ImportPreview previewCsv(Path file, char delimiter, boolean hasHeader,
                                    Charset charset, int maxPreviewRows) throws IOException {
        List<String> columns = new ArrayList<>();
        List<List<String>> samples = new ArrayList<>();
        long total = 0;

        CSVFormat format = CSVFormat.DEFAULT.builder().setDelimiter(delimiter).build();
        try (BufferedReader reader = Files.newBufferedReader(file, charset);
             CSVParser parser = new CSVParser(reader, format)) {
            for (CSVRecord record : parser) {
                if (total == 0 && hasHeader) {
                    for (int i = 0; i < record.size(); i++) {
                        columns.add(record.get(i));
                    }
                } else {
                    if (columns.isEmpty()) {
                        for (int i = 0; i < record.size(); i++) {
                            columns.add("col_" + (i + 1));
                        }
                    }
                    if (samples.size() < maxPreviewRows) {
                        List<String> row = new ArrayList<>();
                        for (int i = 0; i < record.size(); i++) {
                            row.add(record.get(i));
                        }
                        samples.add(row);
                    }
                }
                total++;
            }
        }
        long dataRows = hasHeader ? Math.max(0, total - 1) : total;
        return new ImportPreview(columns, samples, dataRows);
    }

    public ImportPreview previewJson(Path file, int maxPreviewRows) throws IOException {
        Set<String> keys = new LinkedHashSet<>();
        List<Map<String, Object>> previewObjects = new ArrayList<>();
        long count = 0;

        try (JsonParser parser = mapper.getFactory().createParser(file.toFile())) {
            if (parser.nextToken() != JsonToken.START_ARRAY) {
                throw new IOException("JSON import expects a top-level JSON array of objects.");
            }
            while (parser.nextToken() == JsonToken.START_OBJECT) {
                @SuppressWarnings("unchecked")
                Map<String, Object> obj = mapper.readValue(parser, Map.class);
                keys.addAll(obj.keySet());
                if (previewObjects.size() < maxPreviewRows) {
                    previewObjects.add(obj);
                }
                count++;
            }
        }

        List<String> columns = new ArrayList<>(keys);
        List<List<String>> rows = new ArrayList<>();
        for (Map<String, Object> obj : previewObjects) {
            List<String> row = new ArrayList<>(columns.size());
            for (String col : columns) {
                Object val = obj.get(col);
                row.add(val == null ? null : String.valueOf(val));
            }
            rows.add(row);
        }
        return new ImportPreview(columns, rows, count);
    }

    public ImportReport importCsv(ActiveConnectionSession session,
                                  Path file,
                                  String schema,
                                  String targetTable,
                                  char delimiter,
                                  boolean hasHeader,
                                  Charset charset,
                                  String nullMarker,
                                  Map<String, String> sourceToTargetColumns,
                                  int batchSize,
                                  boolean wrapInTransaction) throws IOException, SQLException {
        ImportPreview headerInfo = previewCsv(file, delimiter, hasHeader, charset, 1);
        List<String> sourceCols = headerInfo.sourceColumns();

        List<Integer> sourceIndexes = new ArrayList<>();
        List<String> targetCols = new ArrayList<>();
        for (int i = 0; i < sourceCols.size(); i++) {
            String src = sourceCols.get(i);
            String tgt = sourceToTargetColumns != null ? sourceToTargetColumns.get(src) : src;
            if (tgt != null && !tgt.isBlank()) {
                sourceIndexes.add(i);
                targetCols.add(tgt);
            }
        }
        if (targetCols.isEmpty()) {
            throw new IllegalArgumentException("At least one column mapping must be selected for import.");
        }

        String insertSql = buildInsertSql(session, schema, targetTable, targetCols);
        Connection conn = session.getSessionConnection();
        boolean originalAutoCommit = conn.getAutoCommit();
        if (wrapInTransaction) {
            conn.setAutoCommit(false);
        }

        long totalRead = 0;
        long inserted = 0;
        long failed = 0;
        List<String> errors = new ArrayList<>();

        try (BufferedReader reader = Files.newBufferedReader(file, charset);
             CSVParser parser = new CSVParser(reader, CSVFormat.DEFAULT.builder().setDelimiter(delimiter).build());
             PreparedStatement ps = conn.prepareStatement(insertSql)) {
            int inBatch = 0;
            boolean firstRow = true;
            for (CSVRecord record : parser) {
                if (firstRow && hasHeader) {
                    firstRow = false;
                    continue;
                }
                firstRow = false;
                totalRead++;
                try {
                    for (int p = 0; p < sourceIndexes.size(); p++) {
                        int srcIdx = sourceIndexes.get(p);
                        String raw = srcIdx < record.size() ? record.get(srcIdx) : null;
                        if (raw != null && nullMarker != null && !nullMarker.isEmpty() && raw.equals(nullMarker)) {
                            raw = null;
                        }
                        ps.setObject(p + 1, raw);
                    }
                    ps.addBatch();
                    inBatch++;
                    if (inBatch >= Math.max(1, batchSize)) {
                        int[] res = ps.executeBatch();
                        inserted += countBatchSuccess(res);
                        inBatch = 0;
                    }
                } catch (SQLException e) {
                    failed++;
                    if (errors.size() < 50) {
                        errors.add("Row " + totalRead + ": " + e.getMessage());
                    }
                }
            }
            if (inBatch > 0) {
                int[] res = ps.executeBatch();
                inserted += countBatchSuccess(res);
            }
            if (wrapInTransaction) {
                conn.commit();
            }
        } catch (SQLException e) {
            if (wrapInTransaction) {
                try {
                    conn.rollback();
                } catch (SQLException ignored) {
                }
            }
            throw e;
        } finally {
            if (wrapInTransaction) {
                conn.setAutoCommit(originalAutoCommit);
            }
        }

        return new ImportReport(totalRead, inserted, failed, errors);
    }

    public ImportReport importJson(ActiveConnectionSession session,
                                   Path file,
                                   String schema,
                                   String targetTable,
                                   Map<String, String> sourceToTargetColumns,
                                   int batchSize,
                                   boolean wrapInTransaction) throws IOException, SQLException {
        ImportPreview preview = previewJson(file, 1);
        List<String> sourceCols = new ArrayList<>();
        List<String> targetCols = new ArrayList<>();
        for (String src : preview.sourceColumns()) {
            String tgt = sourceToTargetColumns != null ? sourceToTargetColumns.get(src) : src;
            if (tgt != null && !tgt.isBlank()) {
                sourceCols.add(src);
                targetCols.add(tgt);
            }
        }
        if (targetCols.isEmpty()) {
            throw new IllegalArgumentException("At least one JSON field mapping is required.");
        }

        String insertSql = buildInsertSql(session, schema, targetTable, targetCols);
        Connection conn = session.getSessionConnection();
        boolean originalAutoCommit = conn.getAutoCommit();
        if (wrapInTransaction) {
            conn.setAutoCommit(false);
        }

        long totalRead = 0;
        long inserted = 0;
        long failed = 0;
        List<String> errors = new ArrayList<>();

        try (JsonParser parser = mapper.getFactory().createParser(file.toFile());
             PreparedStatement ps = conn.prepareStatement(insertSql)) {
            if (parser.nextToken() != JsonToken.START_ARRAY) {
                throw new IOException("Expected JSON array.");
            }
            int inBatch = 0;
            while (parser.nextToken() == JsonToken.START_OBJECT) {
                @SuppressWarnings("unchecked")
                Map<String, Object> obj = mapper.readValue(parser, Map.class);
                totalRead++;
                try {
                    for (int p = 0; p < sourceCols.size(); p++) {
                        ps.setObject(p + 1, obj.get(sourceCols.get(p)));
                    }
                    ps.addBatch();
                    inBatch++;
                    if (inBatch >= Math.max(1, batchSize)) {
                        inserted += countBatchSuccess(ps.executeBatch());
                        inBatch = 0;
                    }
                } catch (SQLException e) {
                    failed++;
                    if (errors.size() < 50) {
                        errors.add("Record " + totalRead + ": " + e.getMessage());
                    }
                }
            }
            if (inBatch > 0) {
                inserted += countBatchSuccess(ps.executeBatch());
            }
            if (wrapInTransaction) {
                conn.commit();
            }
        } catch (SQLException e) {
            if (wrapInTransaction) {
                try {
                    conn.rollback();
                } catch (SQLException ignored) {
                }
            }
            throw e;
        } finally {
            if (wrapInTransaction) {
                conn.setAutoCommit(originalAutoCommit);
            }
        }

        return new ImportReport(totalRead, inserted, failed, errors);
    }

    private String buildInsertSql(ActiveConnectionSession session, String schema,
                                  String targetTable, List<String> targetCols) {
        String qualified = session.getDialect().qualifyTable(schema, targetTable);
        String cols = targetCols.stream()
                .map(session.getEngine()::quoteIdentifier)
                .collect(Collectors.joining(", "));
        String placeholders = targetCols.stream().map(c -> "?").collect(Collectors.joining(", "));
        return "INSERT INTO " + qualified + " (" + cols + ") VALUES (" + placeholders + ")";
    }

    private long countBatchSuccess(int[] counts) {
        long sum = 0;
        for (int c : counts) {
            if (c >= 0 || c == PreparedStatement.SUCCESS_NO_INFO) {
                sum++;
            }
        }
        return sum;
    }
}
