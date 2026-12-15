package com.dataforge.studio.export;

import com.dataforge.studio.database.connection.ActiveConnectionSession;
import com.dataforge.studio.database.metadata.MetadataService;
import com.dataforge.studio.model.DatabaseEngine;
import com.dataforge.studio.model.DatabaseObject;
import com.dataforge.studio.model.QueryExecutionResult.ResultGrid;
import com.dataforge.studio.repository.AuditHistoryRepository;
import com.fasterxml.jackson.core.JsonEncoding;
import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonGenerator;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/**
 * Streams query results, table rows, SQL INSERTs, and schema DDL to CSV, JSON, or SQL files.
 */
public class DataExportService {

    private final AuditHistoryRepository auditRepository;
    private final MetadataService metadataService;

    public DataExportService(AuditHistoryRepository auditRepository, MetadataService metadataService) {
        this.auditRepository = auditRepository;
        this.metadataService = metadataService;
    }

    public long exportGridToCsv(ResultGrid grid, Path target, char delimiter, String nullRepresentation,
                                Charset charset, Long connectionId, String sourceName) throws IOException {
        CSVFormat format = CSVFormat.DEFAULT.builder()
                .setDelimiter(delimiter)
                .setHeader(grid.getColumnNames().toArray(String[]::new))
                .build();
        long count = 0;
        try (BufferedWriter writer = Files.newBufferedWriter(target, charset == null ? StandardCharsets.UTF_8 : charset);
             CSVPrinter printer = new CSVPrinter(writer, format)) {
            for (List<Object> row : grid.getRows()) {
                List<Object> formatted = new ArrayList<>(row.size());
                for (Object val : row) {
                    formatted.add(val == null ? nullRepresentation : val);
                }
                printer.printRecord(formatted);
                count++;
            }
        }
        recordAudit(connectionId, "CSV", sourceName, target, count, "SUCCESS");
        return count;
    }

    public long exportGridToJson(ResultGrid grid, Path target, Long connectionId, String sourceName) throws IOException {
        JsonFactory factory = new JsonFactory();
        long count = 0;
        try (JsonGenerator gen = factory.createGenerator(target.toFile(), JsonEncoding.UTF8)) {
            gen.useDefaultPrettyPrinter();
            gen.writeStartArray();
            List<String> cols = grid.getColumnNames();
            for (List<Object> row : grid.getRows()) {
                gen.writeStartObject();
                for (int i = 0; i < cols.size(); i++) {
                    Object val = i < row.size() ? row.get(i) : null;
                    writeJsonField(gen, cols.get(i), val);
                }
                gen.writeEndObject();
                count++;
            }
            gen.writeEndArray();
        }
        recordAudit(connectionId, "JSON", sourceName, target, count, "SUCCESS");
        return count;
    }

    public long exportGridToSqlInserts(ResultGrid grid, String tableName, DatabaseEngine engine,
                                       Path target, Long connectionId) throws IOException {
        long count = 0;
        String quotedTable = engine.quoteIdentifier(tableName == null || tableName.isBlank() ? "exported_table" : tableName);
        String colList = grid.getColumnNames().stream()
                .map(engine::quoteIdentifier)
                .collect(java.util.stream.Collectors.joining(", "));
        try (BufferedWriter writer = Files.newBufferedWriter(target, StandardCharsets.UTF_8)) {
            writer.write("-- DataForge Studio SQL Export\n");
            for (List<Object> row : grid.getRows()) {
                StringBuilder vals = new StringBuilder();
                for (int i = 0; i < row.size(); i++) {
                    if (i > 0) vals.append(", ");
                    vals.append(formatSqlLiteral(row.get(i)));
                }
                writer.write("INSERT INTO " + quotedTable + " (" + colList + ") VALUES (" + vals + ");\n");
                count++;
            }
        }
        recordAudit(connectionId, "SQL_INSERT", tableName, target, count, "SUCCESS");
        return count;
    }

    /**
     * Streams a table directly from JDBC to CSV without loading the full table into memory.
     */
    public long streamTableToCsv(ActiveConnectionSession session, String schema, String tableName,
                                 Path target, char delimiter, String nullText) throws SQLException, IOException {
        String qualified = session.getDialect().qualifyTable(schema, tableName);
        String sql = "SELECT * FROM " + qualified;
        long count = 0;
        Connection conn = session.borrowMetadataConnection();
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery(sql)) {
            st.setFetchSize(500);
            ResultSetMetaData meta = rs.getMetaData();
            int cols = meta.getColumnCount();
            String[] headers = new String[cols];
            for (int i = 0; i < cols; i++) {
                headers[i] = meta.getColumnLabel(i + 1);
            }
            CSVFormat format = CSVFormat.DEFAULT.builder().setDelimiter(delimiter).setHeader(headers).build();
            try (BufferedWriter writer = Files.newBufferedWriter(target, StandardCharsets.UTF_8);
                 CSVPrinter printer = new CSVPrinter(writer, format)) {
                while (rs.next()) {
                    List<Object> row = new ArrayList<>(cols);
                    for (int i = 1; i <= cols; i++) {
                        Object val = rs.getObject(i);
                        row.add(val == null ? nullText : val);
                    }
                    printer.printRecord(row);
                    count++;
                }
            }
        } finally {
            if (session.shouldCloseMetadataConnection(conn)) {
                conn.close();
            }
        }
        recordAudit(session.getProfile().getId(), "CSV", tableName, target, count, "SUCCESS");
        return count;
    }

    /**
     * Streams a table directly from JDBC to JSON without buffering all rows in heap.
     */
    public long streamTableToJson(ActiveConnectionSession session, String schema, String tableName,
                                  Path target) throws SQLException, IOException {
        String qualified = session.getDialect().qualifyTable(schema, tableName);
        String sql = "SELECT * FROM " + qualified;
        long count = 0;
        JsonFactory factory = new JsonFactory();
        Connection conn = session.borrowMetadataConnection();
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery(sql);
             JsonGenerator gen = factory.createGenerator(target.toFile(), JsonEncoding.UTF8)) {
            st.setFetchSize(500);
            gen.useDefaultPrettyPrinter();
            gen.writeStartArray();
            ResultSetMetaData meta = rs.getMetaData();
            int cols = meta.getColumnCount();
            while (rs.next()) {
                gen.writeStartObject();
                for (int i = 1; i <= cols; i++) {
                    writeJsonField(gen, meta.getColumnLabel(i), rs.getObject(i));
                }
                gen.writeEndObject();
                count++;
            }
            gen.writeEndArray();
        } finally {
            if (session.shouldCloseMetadataConnection(conn)) {
                conn.close();
            }
        }
        recordAudit(session.getProfile().getId(), "JSON", tableName, target, count, "SUCCESS");
        return count;
    }

    public int exportSchemaDdl(ActiveConnectionSession session, String catalog, String schema,
                               Path target) throws SQLException, IOException {
        List<DatabaseObject> tables = metadataService.getTables(session, catalog, schema);
        int count = 0;
        try (BufferedWriter writer = Files.newBufferedWriter(target, StandardCharsets.UTF_8)) {
            writer.write("-- DataForge Studio Schema DDL Export\n");
            writer.write("-- Connection: " + session.getProfile().getName() + "\n\n");
            for (DatabaseObject t : tables) {
                String ddl = metadataService.generateTableDdl(session, catalog, schema, t.getName());
                writer.write(ddl);
                writer.write("\n\n");
                count++;
            }
        }
        recordAudit(session.getProfile().getId(), "SQL_SCHEMA", schema == null ? "default" : schema, target, count, "SUCCESS");
        return count;
    }

    private void writeJsonField(JsonGenerator gen, String name, Object val) throws IOException {
        if (val == null) {
            gen.writeNullField(name);
        } else if (val instanceof Integer v) {
            gen.writeNumberField(name, v);
        } else if (val instanceof Long v) {
            gen.writeNumberField(name, v);
        } else if (val instanceof Double v) {
            gen.writeNumberField(name, v);
        } else if (val instanceof Float v) {
            gen.writeNumberField(name, v);
        } else if (val instanceof Boolean v) {
            gen.writeBooleanField(name, v);
        } else if (val instanceof java.math.BigDecimal v) {
            gen.writeNumberField(name, v);
        } else {
            gen.writeStringField(name, String.valueOf(val));
        }
    }

    public static String formatSqlLiteral(Object value) {
        if (value == null) {
            return "NULL";
        }
        if (value instanceof Number || value instanceof Boolean) {
            return String.valueOf(value);
        }
        String text = String.valueOf(value).replace("'", "''");
        return "'" + text + "'";
    }

    private void recordAudit(Long connectionId, String format, String source, Path target, long rows, String status) {
        if (auditRepository != null) {
            auditRepository.recordExport(connectionId, format, source, target.toAbsolutePath().toString(), rows, status);
        }
    }
}
