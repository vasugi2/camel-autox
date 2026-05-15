// **************************** working code with the wanaku as a http header*****************************
//package com.example.demo_wanaku.Postgresql.Route;
//
//import com.example.demo_wanaku.Postgresql.service.DynamicDataSourceService;
//import com.fasterxml.jackson.databind.ObjectMapper;
//import org.apache.camel.Exchange;
//import org.apache.camel.builder.RouteBuilder;
//import org.apache.camel.model.rest.RestBindingMode;
//import org.slf4j.Logger;
//import org.slf4j.LoggerFactory;
//import org.springframework.beans.factory.annotation.Autowired;
//import org.springframework.stereotype.Component;
//
//import javax.sql.DataSource;
//import java.net.URLDecoder;
//import java.nio.charset.StandardCharsets;
//import java.util.HashMap;
//import java.util.Map;
//import java.util.StringJoiner;
//
//@Component
//public class PostgresRouteBuilder extends RouteBuilder {
//
//    private static final Logger LOG = LoggerFactory.getLogger(PostgresRouteBuilder.class);
//
//    private final ObjectMapper objectMapper;
//    private final DynamicDataSourceService dynamicDataSourceService;
//
//    @Autowired
//    public PostgresRouteBuilder(ObjectMapper objectMapper,
//                                DynamicDataSourceService dynamicDataSourceService) {
//        this.objectMapper = objectMapper;
//        this.dynamicDataSourceService = dynamicDataSourceService;
//    }
//
//    @Override
//    public void configure() {
//
//        // ═══════════════════════════════════════════════════════════════
//        // CRITICAL: Must match Wanaku's URL exactly
//        // Wanaku calls: /api/Autox/postgres/tool (capital 'A')
//        // ═══════════════════════════════════════════════════════════════
//        restConfiguration()
//                .component("servlet")
//                .contextPath("/api/Autox")
//                .bindingMode(RestBindingMode.off);
//
//        // ──────────────────────────────────────────────────────────────
//        // WANAKU TOOL ENDPOINT — support ALL HTTP methods
//        // ──────────────────────────────────────────────────────────────
//        rest("/postgres/tool")
//                .get()
//                .id("rest-postgres-tool-get")
//                .produces("application/json")
//                .to("direct:parse-query-params");
//
//        rest("/postgres/tool")
//                .post()
//                .id("rest-postgres-tool-post")
//                .produces("application/json")
//                .to("direct:parse-query-params");
//
//        rest("/postgres/tool")
//                .put()
//                .id("rest-postgres-tool-put")
//                .produces("application/json")
//                .to("direct:parse-query-params");
//
//        rest("/postgres/tool")
//                .delete()
//                .id("rest-postgres-tool-delete")
//                .produces("application/json")
//                .to("direct:parse-query-params");
//
//        // Optional: Keep JSON endpoint for testing/direct calls
//        rest("/postgres")
//                .post()
//                .consumes("application/json")
//                .produces("application/json")
//                .id("rest-postgres-json")
//                .to("direct:handle-postgres-json");
//
//        // ──────────────────────────────────────────────────────────────
//        // Parse query parameters (Wanaku style)
//        // ──────────────────────────────────────────────────────────────
//        from("direct:parse-query-params")
//                .log("===== WANAKU REQUEST DEBUG =====")
//                .log("HTTP Method: ${header.CamelHttpMethod}")
//                .log("Content-Type: ${header.Content-Type}")
//                .log("Query String: ${header.CamelHttpQuery}")
//                .log("All Headers: ${headers}")
//                .log("Body: ${body}")
//                .log("================================")
//                .process(exchange -> {
//                    Map<String, Object> params = new HashMap<>();
//                    String query = exchange.getIn().getHeader("CamelHttpQuery", String.class);
//
//                    if (query != null && !query.isEmpty()) {
//                        LOG.info("Raw query string: {}", query);
//                        String[] pairs = query.split("&");
//                        for (String pair : pairs) {
//                            String[] kv = pair.split("=", 2);
//                            if (kv.length == 2) {
//                                String key = kv[0];
//                                String value = URLDecoder.decode(kv[1], StandardCharsets.UTF_8);
//                                if (value != null && !value.isEmpty() && !"null".equals(value)) {
//                                    // Handle both 'table' and 'tableName' parameters
//                                    if ("tableName".equals(key)) {
//                                        params.put("table", value);
//                                        LOG.info("Mapped tableName -> table: {}", value);
//                                    } else {
//                                        params.put(key, value);
//                                    }
//                                    LOG.info("Query param: {} = {}", key, value);
//                                }
//                            }
//                        }
//                    }
//
//                    // ═══════════════════════════════════════════════════════════════
//                    // NEW: Parse the 'data' parameter if present (for dynamic columns)
//                    // ═══════════════════════════════════════════════════════════════
//                    String dataJson = (String) params.remove("data");
//                    if (dataJson != null && !dataJson.trim().isEmpty()) {
//                        try {
//                            LOG.info("Parsing data JSON: {}", dataJson);
//                            @SuppressWarnings("unchecked")
//                            Map<String, Object> dataMap = objectMapper.readValue(dataJson, Map.class);
//                            params.putAll(dataMap);
//                            LOG.info("✓ Merged data columns into params: {}", dataMap);
//                        } catch (Exception e) {
//                            LOG.error("Failed to parse data JSON: {}", dataJson, e);
//                            throw new IllegalArgumentException("Invalid JSON in 'data' parameter: " + e.getMessage());
//                        }
//                    }
//
//                    if (params.isEmpty()) {
//                        LOG.error("No parameters extracted from query string!");
//                        throw new IllegalArgumentException("No parameters provided in query string");
//                    }
//
//                    LOG.info("Final parsed query params: {}", params);
//                    exchange.getIn().setBody(params);
//                })
//                .to("direct:process-postgres");
//
//        // ──────────────────────────────────────────────────────────────
//        // Optional JSON body handler (for direct testing)
//        // ──────────────────────────────────────────────────────────────
//        from("direct:handle-postgres-json")
//                .log("Incoming JSON body: ${body}")
//                .unmarshal().json(org.apache.camel.model.dataformat.JsonLibrary.Jackson)
//                .process(exchange -> {
//                    @SuppressWarnings("unchecked")
//                    Map<String, Object> body = exchange.getIn().getBody(Map.class);
//
//                    // Handle both 'table' and 'tableName' in JSON too
//                    if (body.containsKey("tableName") && !body.containsKey("table")) {
//                        body.put("table", body.remove("tableName"));
//                        LOG.info("Mapped tableName -> table in JSON body");
//                    }
//
//                    exchange.getIn().setBody(body);
//                })
//                .to("direct:process-postgres");
//
//        // ──────────────────────────────────────────────────────────────
//        // Core processing logic
//        // ──────────────────────────────────────────────────────────────
//        from("direct:process-postgres")
//                .onException(Exception.class)
//                .handled(true)
//                .process(exchange -> {
//                    Exception ex = exchange.getProperty(Exchange.EXCEPTION_CAUGHT, Exception.class);
//                    LOG.error("Error processing PostgreSQL request", ex);
//
//                    Map<String, Object> err = new HashMap<>();
//                    err.put("status", "error");
//                    err.put("message", ex.getMessage());
//                    err.put("type", ex.getClass().getSimpleName());
//
//                    exchange.getIn().setBody(objectMapper.writeValueAsString(err));
//                    exchange.getIn().setHeader(Exchange.CONTENT_TYPE, "application/json");
//                    exchange.getIn().setHeader(Exchange.HTTP_RESPONSE_CODE, 400);
//                })
//                .end()
//                .process(exchange -> {
//                    @SuppressWarnings("unchecked")
//                    Map<String, Object> params = exchange.getIn().getBody(Map.class);
//
//                    LOG.info("Processing PostgreSQL request with params: {}", params);
//
//                    if (params == null || params.isEmpty()) {
//                        throw new IllegalArgumentException("No parameters received");
//                    }
//
//                    String hostname     = (String) params.remove("hostname");
//                    String portStr      = (String) params.remove("port");
//                    String databaseName = (String) params.remove("databaseName");
//                    String dbUsername   = (String) params.remove("dbUsername");
//                    String dbPassword   = (String) params.remove("dbPassword");
//                    String operation    = (String) params.remove("operation");
//                    String table        = (String) params.remove("table");
//
//                    LOG.info("Extracted - hostname: {}, port: {}, db: {}, user: {}, operation: {}, table: {}",
//                            hostname, portStr, databaseName, dbUsername, operation, table);
//
//                    if (hostname == null || portStr == null || databaseName == null ||
//                            dbUsername == null || dbPassword == null ||
//                            operation == null || table == null) {
//
//                        String missing = String.format(
//                                "Missing fields - hostname:%s port:%s db:%s user:%s pass:%s op:%s table:%s",
//                                hostname, portStr, databaseName, dbUsername,
//                                (dbPassword != null ? "***" : "null"), operation, table
//                        );
//                        LOG.error(missing);
//                        throw new IllegalArgumentException(missing);
//                    }
//
//                    int port = Integer.parseInt(portStr.trim());
//
//                    String jdbcUrl = String.format("jdbc:postgresql://%s:%d/%s", hostname, port, databaseName);
//                    LOG.info("Creating/Getting datasource for: {}", jdbcUrl);
//
//                    String dsName = dynamicDataSourceService.getOrCreateAndRegister(jdbcUrl, dbUsername, dbPassword);
//
//                    exchange.getIn().setHeader("dataSourceName", dsName);
//                    exchange.getIn().setHeader("operation", operation.toLowerCase());
//                    exchange.getIn().setHeader("table", table);
//
//                    String sql;
//                    boolean isSelect = false;
//                    boolean skipSql = false;
//
//                    switch (operation.toLowerCase()) {
//                        case "createtable":
//                            String columnsDef = (String) params.get("columns");
//                            if (columnsDef == null || columnsDef.trim().isEmpty()) {
//                                throw new IllegalArgumentException("'columns' required for createtable");
//                            }
//                            sql = String.format("CREATE TABLE IF NOT EXISTS %s (%s)", table, columnsDef);
//                            skipSql = true;
//                            break;
//
//                        case "droptable":
//                            sql = String.format("DROP TABLE IF EXISTS %s", table);
//                            skipSql = true;
//                            break;
//
//                        case "create":
//                            StringJoiner cols = new StringJoiner(", ");
//                            StringJoiner vals = new StringJoiner(", ");
//                            for (String key : params.keySet()) {
//                                cols.add(key);
//                                vals.add(":#" + key);
//                            }
//                            if (cols.length() == 0) {
//                                throw new IllegalArgumentException("No fields provided for insert. Use 'data' parameter with JSON.");
//                            }
//                            sql = String.format("INSERT INTO %s (%s) VALUES (%s)", table, cols, vals);
//                            LOG.info("Generated INSERT SQL: {}", sql);
//                            LOG.info("Insert params: {}", params);
//                            break;
//
//                        case "update":
//                            String id = (String) params.remove("id");
//                            if (id == null) throw new IllegalArgumentException("id required for update");
//                            StringJoiner sets = new StringJoiner(", ");
//                            for (String key : params.keySet()) {
//                                sets.add(key + " = :#" + key);
//                            }
//                            if (sets.length() == 0) throw new IllegalArgumentException("No fields to update. Use 'data' parameter with JSON.");
//                            sql = String.format("UPDATE %s SET %s WHERE id = :#id", table, sets);
//                            params.put("id", id);
//                            LOG.info("Generated UPDATE SQL: {}", sql);
//                            LOG.info("Update params: {}", params);
//                            break;
//
//                        case "delete":
//                            String delId = (String) params.remove("id");
//                            if (delId == null) throw new IllegalArgumentException("id required for delete");
//                            sql = String.format("DELETE FROM %s WHERE id = :#id", table);
//                            params.put("id", delId);
//                            break;
//
//                        case "read":
//                            String readId = (String) params.get("id");
//                            StringBuilder sb = new StringBuilder("SELECT * FROM ").append(table);
//                            if (readId != null) {
//                                sb.append(" WHERE id = :#id");
//                            }
//                            sql = sb.toString();
//                            isSelect = true;
//                            break;
//
//                        case "readall":
//                            sql = String.format("SELECT * FROM %s", table);
//                            isSelect = true;
//                            break;
//
//                        default:
//                            throw new IllegalArgumentException("Unsupported operation: " + operation);
//                    }
//
//                    exchange.getIn().setHeader("sqlQuery", sql);
//                    exchange.getIn().setHeader("isSelect", isSelect);
//                    exchange.getIn().setHeader("skipSql", skipSql);
//
//                    exchange.getIn().setBody(params);
//
//                    LOG.info("Operation: {} | Table: {} | SQL: {}", operation, table, sql);
//                })
//                .choice()
//                .when(header("skipSql").isEqualTo(true))
//                .process(exchange -> {
//                    String sql = exchange.getIn().getHeader("sqlQuery", String.class);
//                    String dsName = exchange.getIn().getHeader("dataSourceName", String.class);
//                    DataSource ds = exchange.getContext().getRegistry()
//                            .lookupByNameAndType(dsName, DataSource.class);
//
//                    try (var conn = ds.getConnection();
//                         var stmt = conn.createStatement()) {
//                        LOG.info("Executing DDL: {}", sql);
//                        stmt.execute(sql);
//
//                        String op = exchange.getIn().getHeader("operation", String.class);
//                        String table = exchange.getIn().getHeader("table", String.class);
//                        String msg = "createtable".equalsIgnoreCase(op) ? "created" : "dropped";
//
//                        String json = String.format(
//                                "{\"status\":\"success\",\"operation\":\"%s\",\"message\":\"Table %s %s successfully\"}",
//                                op, table, msg
//                        );
//                        exchange.getIn().setBody(json);
//                        LOG.info("DDL executed successfully: {}", json);
//                    } catch (Exception e) {
//                        LOG.error("DDL execution failed", e);
//                        throw new RuntimeException("DDL execution failed: " + e.getMessage(), e);
//                    }
//                })
//                .otherwise()
//                .choice()
//                .when(header("isSelect").isEqualTo(true))
//                .toD("sql:${header.sqlQuery}?dataSource=#${header.dataSourceName}&outputType=SelectList")
//                .otherwise()
//                .toD("sql:${header.sqlQuery}?dataSource=#${header.dataSourceName}")
//                .end()
//                .process(exchange -> {
//                    String op = exchange.getIn().getHeader("operation", String.class);
//                    Object result = exchange.getIn().getBody();
//
//                    Map<String, Object> resp = new HashMap<>();
//                    resp.put("status", "success");
//                    resp.put("operation", op);
//
//                    if ("read".equalsIgnoreCase(op) || "readall".equalsIgnoreCase(op)) {
//                        resp.put("data", result);
//                    } else {
//                        int count = (result instanceof Number) ? ((Number) result).intValue() : 0;
//                        resp.put("affectedRows", count);
//                    }
//
//                    exchange.getIn().setBody(objectMapper.writeValueAsString(resp));
//                    LOG.info("Operation completed successfully: {}", op);
//                })
//                .end()
//                .setHeader(Exchange.CONTENT_TYPE, constant("application/json"))
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200));
//    }
//}
//Below code works based on id purpose for the wanaku it doesn't have the query and dynamic select
//package com.example.demo_wanaku.Postgresql.Route;
//
//import com.example.demo_wanaku.Postgresql.service.DynamicDataSourceService;
//import com.fasterxml.jackson.databind.ObjectMapper;
//import org.apache.camel.Exchange;
//import org.apache.camel.builder.RouteBuilder;
//import org.apache.camel.model.rest.RestBindingMode;
//import org.slf4j.Logger;
//import org.slf4j.LoggerFactory;
//import org.springframework.beans.factory.annotation.Autowired;
//import org.springframework.stereotype.Component;
//
//import javax.sql.DataSource;
//import java.math.BigDecimal;
//import java.sql.*;
//import java.util.HashMap;
//import java.util.Map;
//import java.util.StringJoiner;
//
//@Component
//public class PostgresRouteBuilder extends RouteBuilder {
//
//    private static final Logger LOG = LoggerFactory.getLogger(PostgresRouteBuilder.class);
//
//    private final ObjectMapper objectMapper;
//    private final DynamicDataSourceService dynamicDataSourceService;
//
//    @Autowired
//    public PostgresRouteBuilder(ObjectMapper objectMapper,
//                                DynamicDataSourceService dynamicDataSourceService) {
//        this.objectMapper = objectMapper;
//        this.dynamicDataSourceService = dynamicDataSourceService;
//    }
//    private Map<String, Integer> getColumnTypes(DataSource ds, String table) {
//        Map<String, Integer> types = new HashMap<>();
//        try (Connection conn = ds.getConnection()) {
//            DatabaseMetaData meta = conn.getMetaData();
//            ResultSet rs = meta.getColumns(null, null, table, null);
//            if (!rs.isBeforeFirst()) {           // retry with lowercase if not found
//                rs.close();
//                rs = meta.getColumns(null, null, table.toLowerCase(), null);
//            }
//            while (rs.next()) {
//                types.put(rs.getString("COLUMN_NAME").toLowerCase(), rs.getInt("DATA_TYPE"));
//            }
//            rs.close();
//        } catch (Exception e) {
//            LOG.warn("Could not fetch column types for '{}': {}", table, e.getMessage());
//        }
//        LOG.info("Column types for '{}': {}", table, types);
//        return types;
//    }
//
//    // ─────────────────────────────────────────────────────────────────
//    // Casts a raw value to the correct Java type based on the SQL type
//    // If value is already the right type (e.g. Integer from JSON), kept as-is
//    // ─────────────────────────────────────────────────────────────────
//    private Object castValue(String col, Object raw, Map<String, Integer> types) {
//        if (raw == null)              return null;
//        if (!(raw instanceof String)) return raw;   // already typed by Jackson
//
//        String val     = ((String) raw).trim();
//        Integer sqlType = types.getOrDefault(col.toLowerCase(), Types.VARCHAR);
//
//        try {
//            switch (sqlType) {
//                case Types.INTEGER:
//                case Types.SMALLINT:
//                case Types.TINYINT:              return Integer.parseInt(val);
//                case Types.BIGINT:               return Long.parseLong(val);
//                case Types.NUMERIC:
//                case Types.DECIMAL:              return new BigDecimal(val);
//                case Types.FLOAT:
//                case Types.DOUBLE:
//                case Types.REAL:                 return Double.parseDouble(val);
//                case Types.BOOLEAN:
//                case Types.BIT:                  return Boolean.parseBoolean(val);
//                case Types.DATE:                 return java.sql.Date.valueOf(val);       // "yyyy-MM-dd"
//                case Types.TIME:                 return java.sql.Time.valueOf(val);       // "HH:mm:ss"
//                case Types.TIMESTAMP:
//                case Types.TIMESTAMP_WITH_TIMEZONE: return java.sql.Timestamp.valueOf(val); // "yyyy-MM-dd HH:mm:ss"
//                default:                         return val;   // VARCHAR, TEXT, CHAR, etc.
//            }
//        } catch (Exception e) {
//            throw new IllegalArgumentException(
//                    String.format("Cannot cast '%s' for column '%s' (SQL type %d): %s", val, col, sqlType, e.getMessage()));
//        }
//    }
//
//    // ─────────────────────────────────────────────────────────────────
//    // Applies castValue to every entry in the params map
//    // ─────────────────────────────────────────────────────────────────
//    private void castAllParams(Map<String, Object> params, DataSource ds, String table) {
//        Map<String, Integer> types = getColumnTypes(ds, table);
//        params.replaceAll((col, val) -> castValue(col, val, types));
//        LOG.info("Typed params after casting: {}", params);
//    }
//
//    // ─────────────────────────────────────────────────────────────────
//    // Unwraps the optional 'data' field (Map or JSON string) into params
//    // ─────────────────────────────────────────────────────────────────
//    private void unwrapDataField(Map<String, Object> body) throws Exception {
//        Object dataField = body.remove("data");
//        if (dataField == null) return;
//
//        Map<String, Object> dataMap;
//        if (dataField instanceof Map) {
//            //noinspection unchecked
//            dataMap = (Map<String, Object>) dataField;
//        } else {
//            String json = ((String) dataField).trim();
//            //noinspection unchecked
//            dataMap = objectMapper.readValue(json, Map.class);
//        }
//        body.putAll(dataMap);
//        LOG.info("Unwrapped 'data' field into params: {}", dataMap);
//    }
//
//    // ─────────────────────────────────────────────────────────────────
//    // Camel route configuration
//    // ─────────────────────────────────────────────────────────────────
//    @Override
//    public void configure() {
//
//        restConfiguration()
//                .component("servlet")
//                .contextPath("/api/Autox")
//                .bindingMode(RestBindingMode.off);
//
//        rest("/postgres")
//                .post()
//                .consumes("application/json")
//                .produces("application/json")
//                .id("rest-postgres-json")
//                .to("direct:handle-postgres-json");
//
//        // ── Parse & normalise incoming JSON body ──
//        from("direct:handle-postgres-json")
//                .routeId("postgres-json-route")
//                .log("Incoming request: ${body}")
//                .unmarshal().json(org.apache.camel.model.dataformat.JsonLibrary.Jackson)
//                .process(exchange -> {
//                    //noinspection unchecked
//                    Map<String, Object> body = exchange.getIn().getBody(Map.class);
//                    if (body == null || body.isEmpty())
//                        throw new IllegalArgumentException("Request body cannot be empty");
//
//                    // Normalise 'tableName' → 'table'
//                    if (body.containsKey("tableName") && !body.containsKey("table"))
//                        body.put("table", body.remove("tableName"));
//
//                    // Flatten 'data' nested object into root params
//                    unwrapDataField(body);
//
//                    exchange.getIn().setBody(body);
//                })
//                .to("direct:process-postgres");
//
//        // ── Global error handler ──
//        from("direct:process-postgres")
//                .onException(Exception.class)
//                .handled(true)
//                .process(exchange -> {
//                    Exception ex = exchange.getProperty(Exchange.EXCEPTION_CAUGHT, Exception.class);
//                    LOG.error("PostgreSQL error", ex);
//                    Map<String, Object> err = new HashMap<>();
//                    err.put("status", "error");
//                    err.put("message", ex.getMessage());
//                    err.put("type", ex.getClass().getSimpleName());
//                    exchange.getIn().setBody(objectMapper.writeValueAsString(err));
//                    exchange.getIn().setHeader(Exchange.CONTENT_TYPE, "application/json");
//                    exchange.getIn().setHeader(Exchange.HTTP_RESPONSE_CODE, 400);
//                })
//                .end()
//
//                // ── Extract config fields, build SQL ──
//                .process(exchange -> {
//                    //noinspection unchecked
//                    Map<String, Object> p = exchange.getIn().getBody(Map.class);
//                    if (p == null || p.isEmpty())
//                        throw new IllegalArgumentException("No parameters received");
//
//                    String hostname     = (String) p.remove("hostname");
//                    String portStr      = (String) p.remove("port");
//                    String databaseName = (String) p.remove("databaseName");
//                    String dbUsername   = (String) p.remove("dbUsername");
//                    String dbPassword   = (String) p.remove("dbPassword");
//                    String operation    = (String) p.remove("operation");
//                    String table        = (String) p.remove("table");
//
//                    if (hostname == null || portStr == null || databaseName == null ||
//                            dbUsername == null || dbPassword == null ||
//                            operation == null || table == null) {
//                        throw new IllegalArgumentException(String.format(
//                                "Missing fields — hostname:%s port:%s db:%s user:%s pass:%s op:%s table:%s",
//                                hostname, portStr, databaseName, dbUsername,
//                                dbPassword != null ? "***" : "null", operation, table));
//                    }
//
//                    String jdbcUrl = String.format("jdbc:postgresql://%s:%s/%s", hostname, portStr.trim(), databaseName);
//                    String dsName  = dynamicDataSourceService.getOrCreateAndRegister(jdbcUrl, dbUsername, dbPassword);
//                    DataSource ds  = exchange.getContext().getRegistry().lookupByNameAndType(dsName, DataSource.class);
//
//                    LOG.info("Operation={} table={} db={}", operation, table, jdbcUrl);
//
//                    String  sql      = null;
//                    boolean isSelect = false;
//                    boolean skipSql  = false;
//
//                    switch (operation.toLowerCase()) {
//
//                        case "createtable": {
//                            String cols = (String) p.get("columns");
//                            if (cols == null || cols.trim().isEmpty())
//                                throw new IllegalArgumentException("'columns' required for createtable");
//                            sql     = String.format("CREATE TABLE IF NOT EXISTS %s (%s)", table, cols);
//                            skipSql = true;
//                            break;
//                        }
//
//                        case "droptable":
//                            sql     = String.format("DROP TABLE IF EXISTS %s", table);
//                            skipSql = true;
//                            break;
//
//                        case "create": {
//                            castAllParams(p, ds, table);
//                            StringJoiner cols = new StringJoiner(", ");
//                            StringJoiner vals = new StringJoiner(", ");
//                            p.forEach((k, v) -> { cols.add(k); vals.add(":#" + k); });
//                            if (cols.length() == 0)
//                                throw new IllegalArgumentException("No fields provided for insert.");
//                            sql = String.format("INSERT INTO %s (%s) VALUES (%s)", table, cols, vals);
//                            break;
//                        }
//
//                        case "update": {
//                            Object rawId = p.remove("id");
//                            if (rawId == null) throw new IllegalArgumentException("'id' required for update");
//                            castAllParams(p, ds, table);
//                            StringJoiner sets = new StringJoiner(", ");
//                            p.forEach((k, v) -> sets.add(k + " = :#" + k));
//                            if (sets.length() == 0)
//                                throw new IllegalArgumentException("No fields to update.");
//                            p.put("id", castValue("id", rawId, getColumnTypes(ds, table)));
//                            sql = String.format("UPDATE %s SET %s WHERE id = :#id", table, sets);
//                            break;
//                        }
//
//                        case "delete": {
//                            Object rawId = p.remove("id");
//                            if (rawId == null) throw new IllegalArgumentException("'id' required for delete");
//                            p.put("id", castValue("id", rawId, getColumnTypes(ds, table)));
//                            sql = String.format("DELETE FROM %s WHERE id = :#id", table);
//                            break;
//                        }
//
//                        case "read": {
//                            Object rawId = p.get("id");
//                            StringBuilder sb = new StringBuilder("SELECT * FROM ").append(table);
//                            if (rawId != null) {
//                                p.put("id", castValue("id", rawId, getColumnTypes(ds, table)));
//                                sb.append(" WHERE id = :#id");
//                            }
//                            sql      = sb.toString();
//                            isSelect = true;
//                            break;
//                        }
//
//                        case "readall":
//                            sql      = String.format("SELECT * FROM %s", table);
//                            isSelect = true;
//                            break;
//
//                        default:
//                            throw new IllegalArgumentException("Unsupported operation: " + operation);
//                    }
//
//                    LOG.info("SQL: {}", sql);
//                    exchange.getIn().setHeader("dataSourceName", dsName);
//                    exchange.getIn().setHeader("operation",       operation.toLowerCase());
//                    exchange.getIn().setHeader("sqlQuery",        sql);
//                    exchange.getIn().setHeader("isSelect",        isSelect);
//                    exchange.getIn().setHeader("skipSql",         skipSql);
//                    exchange.getIn().setBody(p);
//                })
//
//                // ── Execute DDL directly, or route DML ──
//                .choice()
//                .when(header("skipSql").isEqualTo(true))
//                .process(exchange -> {
//                    String sql    = exchange.getIn().getHeader("sqlQuery",      String.class);
//                    String dsName = exchange.getIn().getHeader("dataSourceName", String.class);
//                    String op     = exchange.getIn().getHeader("operation",      String.class);
//                    String tbl    = exchange.getIn().getHeader("table",          String.class);
//                    DataSource ds = exchange.getContext().getRegistry()
//                            .lookupByNameAndType(dsName, DataSource.class);
//
//                    try (Connection conn = ds.getConnection();
//                         Statement  stmt = conn.createStatement()) {
//                        stmt.execute(sql);
//                        String msg  = "createtable".equalsIgnoreCase(op) ? "created" : "dropped";
//                        String json = String.format(
//                                "{\"status\":\"success\",\"operation\":\"%s\",\"message\":\"Table %s %s successfully\"}",
//                                op, tbl, msg);
//                        exchange.getIn().setBody(json);
//                        LOG.info("DDL success: {}", json);
//                    }
//                })
//                .otherwise()
//                .choice()
//                .when(header("isSelect").isEqualTo(true))
//                .toD("sql:${header.sqlQuery}?dataSource=#${header.dataSourceName}&outputType=SelectList")
//                .otherwise()
//                .toD("sql:${header.sqlQuery}?dataSource=#${header.dataSourceName}")
//                .end()
//                .process(exchange -> {
//                    String op     = exchange.getIn().getHeader("operation", String.class);
//                    Object result = exchange.getIn().getBody();
//                    Map<String, Object> resp = new HashMap<>();
//                    resp.put("status",    "success");
//                    resp.put("operation", op);
//                    if ("read".equalsIgnoreCase(op) || "readall".equalsIgnoreCase(op)) {
//                        resp.put("data", result);
//                    } else {
//                        resp.put("affectedRows", result instanceof Number ? ((Number) result).intValue() : 0);
//                    }
//                    exchange.getIn().setBody(objectMapper.writeValueAsString(resp));
//                    LOG.info("Done: {}", op);
//                })
//                .end()
//                .setHeader(Exchange.CONTENT_TYPE,      constant("application/json"))
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200));
//    }
//}

package com.example.demo_wanaku.Postgresql.Route;

import com.example.demo_wanaku.Postgresql.service.DynamicDataSourceService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.camel.Exchange;
import org.apache.camel.builder.RouteBuilder;
import org.apache.camel.model.rest.RestBindingMode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.*;
import java.util.HashMap;
import java.util.Map;
import java.util.StringJoiner;

@Component
public class PostgresRouteBuilder extends RouteBuilder {

    private static final Logger LOG = LoggerFactory.getLogger(PostgresRouteBuilder.class);

    private final ObjectMapper objectMapper;
    private final DynamicDataSourceService dynamicDataSourceService;

    @Autowired
    public PostgresRouteBuilder(ObjectMapper objectMapper,
                                DynamicDataSourceService dynamicDataSourceService) {
        this.objectMapper = objectMapper;
        this.dynamicDataSourceService = dynamicDataSourceService;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Helper: Get column → SQL type mapping
    // ─────────────────────────────────────────────────────────────────────────
    private Map<String, Integer> getColumnTypes(DataSource ds, String table) {
        Map<String, Integer> types = new HashMap<>();
        try (Connection conn = ds.getConnection()) {
            DatabaseMetaData meta = conn.getMetaData();
            ResultSet rs = meta.getColumns(null, null, table, null);
            if (!rs.isBeforeFirst()) {
                rs = meta.getColumns(null, null, table.toLowerCase(), null);
            }
            while (rs.next()) {
                types.put(rs.getString("COLUMN_NAME").toLowerCase(), rs.getInt("DATA_TYPE"));
            }
        } catch (Exception e) {
            LOG.warn("Failed to fetch column types for '{}': {}", table, e.getMessage());
        }
        LOG.info("Column types for '{}': {}", table, types);
        return types;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Cast value with special handling: empty string → null for non-text types
    // ─────────────────────────────────────────────────────────────────────────
    private Object castValue(String col, Object raw, Map<String, Integer> types) {
        if (raw == null) return null;
        if (!(raw instanceof String str)) return raw;

        String val = str.trim();
        if (val.isEmpty()) {
            int sqlType = types.getOrDefault(col.toLowerCase(), Types.VARCHAR);
            if (isNumericOrTemporalType(sqlType)) {
                return null;
            }
        }

        int sqlType = types.getOrDefault(col.toLowerCase(), Types.VARCHAR);
        try {
            return switch (sqlType) {
                case Types.INTEGER, Types.SMALLINT, Types.TINYINT -> Integer.parseInt(val);
                case Types.BIGINT -> Long.parseLong(val);
                case Types.NUMERIC, Types.DECIMAL -> new BigDecimal(val);
                case Types.FLOAT, Types.DOUBLE, Types.REAL -> Double.parseDouble(val);
                case Types.BOOLEAN, Types.BIT -> Boolean.parseBoolean(val);
                case Types.DATE -> java.sql.Date.valueOf(val);
                case Types.TIME -> java.sql.Time.valueOf(val);
                case Types.TIMESTAMP, Types.TIMESTAMP_WITH_TIMEZONE -> java.sql.Timestamp.valueOf(val);
                default -> val;
            };
        } catch (Exception e) {
            throw new IllegalArgumentException(
                    "Cannot cast '%s' → column '%s' (SQL type %d): %s"
                            .formatted(val, col, sqlType, e.getMessage()));
        }
    }

    private boolean isNumericOrTemporalType(int sqlType) {
        return sqlType == Types.INTEGER || sqlType == Types.BIGINT ||
                sqlType == Types.SMALLINT || sqlType == Types.TINYINT ||
                sqlType == Types.NUMERIC || sqlType == Types.DECIMAL ||
                sqlType == Types.FLOAT || sqlType == Types.DOUBLE || sqlType == Types.REAL ||
                sqlType == Types.BOOLEAN ||
                sqlType == Types.DATE || sqlType == Types.TIME ||
                sqlType == Types.TIMESTAMP || sqlType == Types.TIMESTAMP_WITH_TIMEZONE;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Cast all params (used mainly by insert)
    // ─────────────────────────────────────────────────────────────────────────
    private void castAllParams(Map<String, Object> params, DataSource ds, String table) {
        if (params.isEmpty()) return;
        Map<String, Integer> types = getColumnTypes(ds, table);
        params.replaceAll((col, val) -> castValue(col, val, types));
        LOG.debug("Typed params: {}", params);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Require non-blank value
    // ─────────────────────────────────────────────────────────────────────────
    private void require(String value, String fieldName) {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException("'%s' is required".formatted(fieldName));
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Unwrap optional "data" field
    // ─────────────────────────────────────────────────────────────────────────
    private void unwrapDataField(Map<String, Object> body) throws Exception {
        Object data = body.remove("data");
        if (data == null) return;

        @SuppressWarnings("unchecked")
        Map<String, Object> dataMap = (data instanceof Map)
                ? (Map<String, Object>) data
                : objectMapper.readValue(((String) data).trim(), Map.class);

        body.putAll(dataMap);
        LOG.debug("Unwrapped data: {}", dataMap);
    }

    @Override
    public void configure() {

        restConfiguration()
                .component("servlet")
                .contextPath("/api/Autox")
                .bindingMode(RestBindingMode.off);

        rest("/postgres")
                .post()
                .consumes("application/json")
                .produces("application/json")
                .to("direct:handle-postgres-json");

        // ── Parse & normalize ──────────────────────────────────────────────
        from("direct:handle-postgres-json")
                .routeId("postgres-json-route")
                .log("Incoming → ${body}")
                .unmarshal().json()
                .process(exchange -> {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> body = exchange.getIn().getBody(Map.class);
                    if (body == null || body.isEmpty()) {
                        throw new IllegalArgumentException("Empty request body");
                    }

                    if (body.containsKey("tableName") && !body.containsKey("table")) {
                        body.put("table", body.remove("tableName"));
                    }

                    String op = (String) body.get("operation");
                    if (!"executequery".equalsIgnoreCase(op)) {
                        unwrapDataField(body);
                    }

                    exchange.getIn().setBody(body);
                })
                .to("direct:process-postgres");

        // ── Main processing with global error handler ──────────────────────
        from("direct:process-postgres")
                .onException(Exception.class)
                .handled(true)
                .process(exchange -> {
                    Exception ex = exchange.getProperty(Exchange.EXCEPTION_CAUGHT, Exception.class);
                    LOG.error("PostgreSQL route error", ex);

                    Map<String, Object> err = new HashMap<>();
                    err.put("status", "error");
                    err.put("message", ex.getMessage());
                    err.put("type", ex.getClass().getSimpleName());

                    exchange.getIn().setBody(objectMapper.writeValueAsString(err));
                    exchange.getIn().setHeader(Exchange.CONTENT_TYPE, "application/json");
                    exchange.getIn().setHeader(Exchange.HTTP_RESPONSE_CODE, 400);
                })
                .end()

                // ── Build SQL ──────────────────────────────────────────────────
                .process(exchange -> {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> p = exchange.getIn().getBody(Map.class);

                    String hostname     = (String) p.remove("hostname");
                    String portStr      = (String) p.remove("port");
                    String databaseName = (String) p.remove("databaseName");
                    String dbUsername   = (String) p.remove("dbUsername");
                    String dbPassword   = (String) p.remove("dbPassword");
                    String operation    = ((String) p.remove("operation")).toLowerCase().trim();
                    String table        = (String) p.remove("table");

                    require(hostname,     "hostname");
                    require(portStr,      "port");
                    require(databaseName, "databaseName");
                    require(dbUsername,   "dbUsername");
                    require(dbPassword,   "dbPassword");
                    require(operation,    "operation");

                    if (!"executequery".equals(operation)) {
                        require(table, "table");
                    }

                    String jdbcUrl = "jdbc:postgresql://%s:%s/%s".formatted(
                            hostname, portStr.trim(), databaseName);

                    String dsName = dynamicDataSourceService.getOrCreateAndRegister(
                            jdbcUrl, dbUsername, dbPassword);

                    DataSource ds = exchange.getContext().getRegistry()
                            .lookupByNameAndType(dsName, DataSource.class);

                    LOG.info("op='{}' table='{}' db='{}'", operation, table, jdbcUrl);

                    String sql = null;
                    boolean isSelect = false;
                    boolean isDDL = false;

                    switch (operation) {

                        case "createtable": {
                            String cols = (String) p.get("columns");
                            require(cols, "columns");
                            sql = "CREATE TABLE IF NOT EXISTS %s (%s)".formatted(table, cols.trim());
                            isDDL = true;
                            break;
                        }

                        case "droptable": {
                            sql = "DROP TABLE IF EXISTS %s".formatted(table);
                            isDDL = true;
                            break;
                        }

                        case "insert": {
                            String conflictColumn = (String) p.remove("conflictColumn");
                            castAllParams(p, ds, table);

                            if (p.isEmpty()) {
                                throw new IllegalArgumentException("No columns provided for insert");
                            }

                            StringJoiner cols = new StringJoiner(", ");
                            StringJoiner vals = new StringJoiner(", ");
                            p.forEach((k, v) -> {
                                cols.add(k);
                                vals.add(":#" + k);
                            });

                            if (conflictColumn != null && !conflictColumn.trim().isEmpty()) {
                                String fc = conflictColumn.trim();
                                StringJoiner updates = new StringJoiner(", ");
                                p.forEach((k, v) -> {
                                    if (!k.equalsIgnoreCase(fc)) {
                                        updates.add(k + " = EXCLUDED." + k);
                                    }
                                });
                                if (updates.length() == 0) {
                                    throw new IllegalArgumentException(
                                            "No updatable fields for upsert");
                                }
                                sql = "INSERT INTO %s (%s) VALUES (%s) ON CONFLICT (%s) DO UPDATE SET %s"
                                        .formatted(table, cols, vals, fc, updates);
                            } else {
                                sql = "INSERT INTO %s (%s) VALUES (%s)".formatted(table, cols, vals);
                            }
                            break;
                        }

                        case "delete": {
                            String whereStr = (String) p.remove("where");

                            if (whereStr == null || whereStr.trim().isEmpty()) {
                                throw new IllegalArgumentException(
                                        "Non-empty 'where' clause is required for delete " +
                                                "to prevent accidental full-table deletion.");
                            }

                            sql = "DELETE FROM %s WHERE %s".formatted(table, whereStr.trim());
                            break;
                        }

                        case "select": {
                            String whereStr = (String) p.remove("where");
                            String orderBy  = (String) p.remove("orderBy");
                            String limit    = (String) p.remove("limit");
                            String columns  = (String) p.remove("columns");

                            String selectCols = (columns != null && !columns.trim().isEmpty())
                                    ? columns.trim() : "*";

                            StringBuilder sb = new StringBuilder("SELECT ")
                                    .append(selectCols)
                                    .append(" FROM ").append(table);

                            if (whereStr != null && !whereStr.trim().isEmpty()) {
                                sb.append(" WHERE ").append(whereStr.trim());
                            }

                            if (orderBy != null && !orderBy.trim().isEmpty()) {
                                sb.append(" ORDER BY ").append(orderBy.trim());
                            }

                            if (limit != null && !limit.trim().isEmpty()) {
                                try {
                                    int lim = Integer.parseInt(limit.trim());
                                    if (lim > 0) {
                                        sb.append(" LIMIT ").append(lim);
                                    }
                                } catch (NumberFormatException e) {
                                    throw new IllegalArgumentException(
                                            "Invalid 'limit' value: must be positive integer, got: " + limit);
                                }
                            }

                            sql = sb.toString();
                            isSelect = true;
                            break;
                        }

                        case "executequery": {
                            String query = (String) p.remove("query");
                            require(query, "query");
                            sql = query.trim();
                            isSelect = sql.toLowerCase().startsWith("select");
                            break;
                        }

                        default:
                            throw new IllegalArgumentException(
                                    "Unknown operation: " + operation +
                                            ". Allowed: createtable, droptable, insert, delete, select, executequery");
                    }

                    LOG.info("Generated SQL: {}", sql);

                    exchange.getIn().setHeader("dataSourceName", dsName);
                    exchange.getIn().setHeader("operation", operation);
                    exchange.getIn().setHeader("sqlQuery", sql);
                    exchange.getIn().setHeader("isSelect", isSelect);
                    exchange.getIn().setHeader("isDDL", isDDL);
                    exchange.getIn().setHeader("table", table);
                    exchange.getIn().setBody(p); // bind params
                })

                // ── Execute & respond ──────────────────────────────────────────
                .choice()
                .when(header("isDDL").isEqualTo(true))
                .process(exchange -> {
                    String sql    = exchange.getIn().getHeader("sqlQuery", String.class);
                    String dsName = exchange.getIn().getHeader("dataSourceName", String.class);
                    String op     = exchange.getIn().getHeader("operation", String.class);
                    String tbl    = exchange.getIn().getHeader("table", String.class);

                    DataSource ds = exchange.getContext().getRegistry()
                            .lookupByNameAndType(dsName, DataSource.class);

                    try (Connection c = ds.getConnection(); Statement s = c.createStatement()) {
                        s.execute(sql);
                    }

                    Map<String, Object> resp = new HashMap<>();
                    resp.put("status", "success");
                    resp.put("operation", op);
                    resp.put("message", "Table '%s' %s successfully."
                            .formatted(tbl, "createtable".equals(op) ? "created" : "dropped"));

                    exchange.getIn().setBody(objectMapper.writeValueAsString(resp));
                })

                .when(header("isSelect").isEqualTo(true))
                .toD("sql:${header.sqlQuery}?dataSource=#${header.dataSourceName}&outputType=SelectList")
                .process(exchange -> {
                    String op = exchange.getIn().getHeader("operation", String.class);
                    Map<String, Object> resp = new HashMap<>();
                    resp.put("status", "success");
                    resp.put("operation", op);
                    resp.put("data", exchange.getIn().getBody());
                    exchange.getIn().setBody(objectMapper.writeValueAsString(resp));
                })

                .otherwise()
                .toD("sql:${header.sqlQuery}?dataSource=#${header.dataSourceName}")
                .process(exchange -> {
                    String op = exchange.getIn().getHeader("operation", String.class);

                    // ✅ FIX: Read affected row count from Camel SQL header,
                    //         NOT from the body. For DML statements (INSERT/UPDATE/DELETE),
                    //         Camel SQL stores the affected row count in "CamelSqlUpdateCount".
                    //         The body after DML is the original params map, not a number.
                    Integer affected = exchange.getIn()
                            .getHeader("CamelSqlUpdateCount", Integer.class);
                    if (affected == null) affected = 0;

                    LOG.info("Operation '{}' affected {} row(s)", op, affected);

                    Map<String, Object> resp = new HashMap<>();
                    resp.put("status", "success");
                    resp.put("operation", op);
                    resp.put("affectedRows", affected);
                    exchange.getIn().setBody(objectMapper.writeValueAsString(resp));
                })

                .end()
                .setHeader(Exchange.CONTENT_TYPE, constant("application/json"))
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200));
    }
}