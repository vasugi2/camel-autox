//package com.example.demo_wanaku.saphana.route;
//
//import com.fasterxml.jackson.databind.ObjectMapper;
//import com.fasterxml.jackson.core.type.TypeReference;
//import com.zaxxer.hikari.HikariDataSource;
//import org.apache.camel.Exchange;
//import org.apache.camel.builder.RouteBuilder;
//import org.apache.camel.model.rest.RestBindingMode;
//import org.springframework.jdbc.core.JdbcTemplate;
//import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
//import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
//import org.springframework.stereotype.Component;
//
//import java.util.*;
//import java.util.concurrent.ThreadLocalRandom;
//
//@Component
//public class SapHanaRouteBuilder extends RouteBuilder {
//
//    private static final List<Map<String, Object>> SHIPMENT_MOCK_DATA = Arrays.asList(
//            Map.of("urgency_level", "High",   "sla_hours", 48),
//            Map.of("urgency_level", "Medium", "sla_hours", 72),
//            Map.of("urgency_level", "Low",    "sla_hours", 96)
//    );
//
//    private final ObjectMapper objectMapper = new ObjectMapper();
//
//    @Override
//    public void configure() throws Exception {
//
//        // ─────────────────────────────────────────
//        // REST CONFIGURATION
//        // ─────────────────────────────────────────
//        restConfiguration()
//                .component("servlet")
//                .bindingMode(RestBindingMode.off)
//                .dataFormatProperty("prettyPrint", "true")
//                .contextPath("/api")
//                .port(8080);
//
//        // ─────────────────────────────────────────
//        // REST ENDPOINT: POST /api/saphana
//        //
//        // Required body fields:
//        //   object   – create | read | update | delete
//        //   table    – target table name
//        //   url      – SAP HANA JDBC URL
//        //   username – DB username
//        //   password – DB password
//        // ─────────────────────────────────────────
//        rest("/saphana")
//                .post()
//                .description("Execute a SAP HANA operation")
//                .consumes("application/json")
//                .produces("application/json")
//                .to("direct:parseSapHanaRequest");
//
//        // ─────────────────────────────────────────
//        // BRIDGE ROUTE: Parse raw HTTP body → Map, then forward
//        // ─────────────────────────────────────────
//        from("direct:parseSapHanaRequest")
//                .routeId("sapHanaRestBridge")
//                .process(exchange -> {
//                    String rawBody = exchange.getIn().getBody(String.class);
//                    if (rawBody == null || rawBody.isBlank()) {
//                        throw new IllegalArgumentException("Request body must not be empty");
//                    }
//                    Map<String, Object> bodyMap = objectMapper.readValue(rawBody, Map.class);
//                    exchange.getIn().setBody(bodyMap);
//
//                    // Promote known fields from body → Camel headers
//                    for (String key : List.of(
//                            "object", "table",
//                            "url", "username", "password"
//                    )) {
//                        promoteHeaderFromBody(exchange, bodyMap, key);
//                    }
//                })
//                .to("direct:handleSapHana")
//                .process(exchange -> {
//                    Object body = exchange.getIn().getBody();
//                    if (!(body instanceof String)) {
//                        exchange.getIn().setBody(objectMapper.writeValueAsString(body));
//                    }
//                    exchange.getIn().setHeader(Exchange.CONTENT_TYPE, "application/json");
//                });
//
//        // ─────────────────────────────────────────
//        // MAIN ROUTE
//        // ─────────────────────────────────────────
//        from("direct:handleSapHana")
//                .log("Processing SAP HANA request: ${body}")
//                .process(exchange -> {
//                    Map<String, Object> request = exchange.getIn().getBody(Map.class);
//
//                    if (request == null || request.isEmpty()) {
//                        throw new IllegalArgumentException("Request cannot be null or empty");
//                    }
//
//                    Map<String, Object> payload;
//                    if (request.containsKey("type") && request.containsKey("payload")) {
//                        payload = (Map<String, Object>) request.get("payload");
//                    } else {
//                        payload = request;
//                    }
//
//                    if (payload == null || payload.isEmpty()) {
//                        throw new IllegalArgumentException("Payload data is missing");
//                    }
//
//                    String url      = (String) payload.get("url");
//                    String username = (String) payload.get("username");
//                    String password = (String) payload.get("password");
//                    String operation = (String) payload.get("object");
//
//                    if (url == null) {
//                        url = exchange.getIn().getHeader("url", String.class);
//                    }
//                    if (username == null) {
//                        username = exchange.getIn().getHeader("username", String.class);
//                    }
//                    if (password == null) {
//                        password = exchange.getIn().getHeader("password", String.class);
//                    }
//                    if (operation == null) {
//                        operation = exchange.getIn().getHeader("object", String.class);
//                    }
//
//                    if (url == null || username == null || password == null) {
//                        throw new IllegalArgumentException("Missing required configuration (url, username, password)");
//                    }
//
//                    if (operation == null) {
//                        throw new IllegalArgumentException("Operation (object) is required in payload");
//                    }
//
//                    Map<String, Object> extractedJson = null;
//                    if (payload.containsKey("value") && payload.get("value") instanceof Map) {
//                        Map<String, Object> valueMap = (Map<String, Object>) payload.get("value");
//                        extractedJson = (Map<String, Object>) valueMap.get("extracted_json");
//                    }
//
//                    exchange.setProperty("url",           url);
//                    exchange.setProperty("username",      username);
//                    exchange.setProperty("password",      password);
//                    exchange.setProperty("operation",     operation.toLowerCase());
//                    exchange.setProperty("payload",       payload);
//                    exchange.setProperty("extractedJson", extractedJson);
//                })
//                .choice()
//                .when(simple("${exchangeProperty.operation} == 'create'"))
//                .to("direct:handleCreate")
//                .when(simple("${exchangeProperty.operation} == 'read'"))
//                .to("direct:handleRead")
//                .when(simple("${exchangeProperty.operation} == 'update'"))
//                .to("direct:handleUpdate")
//                .when(simple("${exchangeProperty.operation} == 'delete'"))
//                .to("direct:handleDelete")
//                .otherwise()
//                .throwException(new IllegalArgumentException("Unsupported operation"))
//                .end()
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200));
//
//        from("direct:handleCreate")
//                .process(exchange -> {
//                    Map<String, Object> payload     = exchange.getProperty("payload",      Map.class);
//                    Map<String, Object> extractedJson = exchange.getProperty("extractedJson", Map.class);
//
//                    String tableName   = (String) payload.get("table");
//                    boolean isShipment = "SHIPMENTS".equalsIgnoreCase(tableName);
//
//                    if (isShipment) {
//                        processShipmentCreate(exchange, payload);
//                    } else if (extractedJson != null && !extractedJson.isEmpty()) {
//                        processExtractedJsonCreate(exchange, payload, extractedJson);
//                    } else {
//                        processDynamicCreate(exchange, payload);
//                    }
//                })
//                .choice()
//                .when(simple("${exchangeProperty.isShipmentCreate} == true"))
//                .to("direct:executeSimpleQuery")
//                .otherwise()
//                .to("direct:executeDynamicQuery")
//                .end()
//                .process(this::buildCreateResponse);
//
//        from("direct:handleRead")
//                .process(this::processDynamicRead)
//                .to("direct:executeDynamicQuery")
//                .process(this::buildReadResponse);
//
//        from("direct:handleUpdate")
//                .process(this::processDynamicUpdate)
//                .to("direct:executeDynamicQuery")
//                .process(this::buildUpdateResponse);
//
//        from("direct:handleDelete")
//                .process(this::processDynamicDelete)
//                .to("direct:executeDynamicQuery")
//                .process(this::buildDeleteResponse);
//
//        from("direct:executeSimpleQuery")
//                .process(this::executeSimpleQuery);
//
//        from("direct:executeDynamicQuery")
//                .process(this::executeDynamicQuery);
//    }
//
//    // ─────────────────────────────────────────
//    // HELPER: Promote header from body map (mirrors Salesforce pattern)
//    // ─────────────────────────────────────────
//    private void promoteHeaderFromBody(Exchange exchange, Map<String, Object> body, String key) {
//        if (exchange.getIn().getHeader(key) == null && body.containsKey(key)) {
//            Object val = body.get(key);
//            if (val != null) {
//                exchange.getIn().setHeader(key, val.toString());
//            }
//        }
//    }
//
//    // ─────────────────────────────────────────
//    // CREATE processors
//    // ─────────────────────────────────────────
//    private void processShipmentCreate(Exchange exchange, Map<String, Object> payload) {
//        String shipmentId = (String) payload.get("shipmentId");
//        if (shipmentId == null || shipmentId.trim().isEmpty()) {
//            throw new IllegalArgumentException("ShipmentID is required");
//        }
//
//        Map<String, Object> randomMockData = SHIPMENT_MOCK_DATA.get(
//                ThreadLocalRandom.current().nextInt(SHIPMENT_MOCK_DATA.size())
//        );
//
//        String  urgencyLevel = (String)  randomMockData.get("urgency_level");
//        Integer slaHours     = (Integer) randomMockData.get("sla_hours");
//
//        String query = String.format(
//                "INSERT INTO SHIPMENTS (ShipmentID, urgency_level, sla_hours) VALUES ('%s', '%s', %d)",
//                shipmentId, urgencyLevel, slaHours
//        );
//
//        exchange.getIn().setBody(query);
//        exchange.setProperty("generatedData", Map.of(
//                "ShipmentID",    shipmentId,
//                "urgency_level", urgencyLevel,
//                "sla_hours",     slaHours
//        ));
//        exchange.setProperty("isShipmentCreate", true);
//    }
//
//    private void processExtractedJsonCreate(Exchange exchange, Map<String, Object> payload,
//                                            Map<String, Object> extractedJson) {
//        String tableName = (String) payload.get("table");
//        if (tableName == null || tableName.trim().isEmpty()) {
//            throw new IllegalArgumentException("Table name is required");
//        }
//
//        Map<String, Object> mappedData = mapExtractedJsonToTable(extractedJson, tableName);
//
//        // Extract 5 scalar fields directly from value{}
//        if (payload.containsKey("value") && payload.get("value") instanceof Map) {
//            Map<String, Object> valueMap = (Map<String, Object>) payload.get("value");
//            for (String field : List.of("po_number", "vendor_name", "s3_url", "total", "currency")) {
//                if (valueMap.containsKey(field) && valueMap.get(field) != null) {
//                    mappedData.put(field, valueMap.get(field));
//                }
//            }
//        }
//
//        // Store full extracted_json as serialized JSON string (NCLOB)
//        try {
//            mappedData.put("extracted_json", objectMapper.writeValueAsString(extractedJson));
//        } catch (Exception e) {
//            throw new RuntimeException("Failed to serialize extracted_json", e);
//        }
//
//        StringBuilder queryBuilder  = new StringBuilder("INSERT INTO " + tableName.toUpperCase() + " (");
//        StringBuilder valuesBuilder = new StringBuilder(" VALUES (");
//        MapSqlParameterSource params = new MapSqlParameterSource();
//        List<String> insertedColumns = new ArrayList<>();
//
//        int paramIndex = 0;
//        for (Map.Entry<String, Object> entry : mappedData.entrySet()) {
//            String column = entry.getKey();
//            Object value  = entry.getValue();
//            if (value != null) {
//                insertedColumns.add(column);
//                queryBuilder.append(column).append(", ");
//                String paramName = "p" + paramIndex++;
//                valuesBuilder.append(":").append(paramName).append(", ");
//                params.addValue(paramName, processValueForDatabase(value));
//            }
//        }
//
//        if (insertedColumns.isEmpty()) {
//            throw new IllegalArgumentException("No data to insert");
//        }
//
//        queryBuilder.delete(queryBuilder.length()  - 2, queryBuilder.length()).append(")");
//        valuesBuilder.delete(valuesBuilder.length() - 2, valuesBuilder.length()).append(")");
//
//        exchange.getIn().setBody(queryBuilder.toString() + valuesBuilder.toString());
//        exchange.setProperty("queryParams",        params);
//        exchange.setProperty("tableName",          tableName);
//        exchange.setProperty("insertedColumns",    insertedColumns);
//        exchange.setProperty("isShipmentCreate",   false);
//        exchange.setProperty("isExtractedJsonCreate", true);
//        exchange.setProperty("extractedJsonData",  mappedData);
//    }
//
//    private Map<String, Object> mapExtractedJsonToTable(Map<String, Object> extractedJson, String tableName) {
//        Map<String, Object> mappedData = new HashMap<>();
//
//        if ("ORDERS_NEW".equalsIgnoreCase(tableName) || "ORDERS".equalsIgnoreCase(tableName)) {
//
//            if (extractedJson.containsKey("po_number")) {
//                mappedData.put("po_number", extractedJson.get("po_number"));
//            } else {
//                for (String key : extractedJson.keySet()) {
//                    String norm = key.toLowerCase().replace(".", "").replace(" ", "").replace("_", "");
//                    if (norm.equals("ponumber") || norm.contains("ponumber")) {
//                        mappedData.put("po_number", extractedJson.get(key));
//                        break;
//                    }
//                }
//                if (!mappedData.containsKey("po_number")) {
//                    for (String key : extractedJson.keySet()) {
//                        if (key.toLowerCase().contains("number") || key.toLowerCase().contains("id")) {
//                            mappedData.put("po_number", extractedJson.get(key));
//                            break;
//                        }
//                    }
//                }
//            }
//
//            try {
//                for (String field : List.of("invoice_metadata", "buyer", "supplier", "items")) {
//                    if (extractedJson.containsKey(field)) {
//                        mappedData.put(field, objectMapper.writeValueAsString(extractedJson.get(field)));
//                    }
//                }
//            } catch (Exception e) {
//                throw new RuntimeException("Failed to serialize JSON objects", e);
//            }
//
//        } else {
//            for (Map.Entry<String, Object> entry : extractedJson.entrySet()) {
//                Object value = entry.getValue();
//                if (value instanceof Map || value instanceof List) {
//                    try {
//                        mappedData.put(entry.getKey(), objectMapper.writeValueAsString(value));
//                    } catch (Exception e) {
//                        mappedData.put(entry.getKey(), value.toString());
//                    }
//                } else {
//                    mappedData.put(entry.getKey(), value);
//                }
//            }
//        }
//
//        return mappedData;
//    }
//
//    private void processDynamicCreate(Exchange exchange, Map<String, Object> payload) {
//        String tableName = (String) payload.get("table");
//        if (tableName == null || tableName.trim().isEmpty()) {
//            throw new IllegalArgumentException("Table name is required");
//        }
//
//        Map<String, Object> data = extractDataFromPayload(payload);
//        if (data.isEmpty()) {
//            throw new IllegalArgumentException("Data is required");
//        }
//
//        StringBuilder queryBuilder  = new StringBuilder("INSERT INTO " + tableName.toUpperCase() + " (");
//        StringBuilder valuesBuilder = new StringBuilder(" VALUES (");
//        MapSqlParameterSource params = new MapSqlParameterSource();
//        List<String> insertedColumns = new ArrayList<>();
//
//        int paramIndex = 0;
//        for (Map.Entry<String, Object> entry : data.entrySet()) {
//            String column = entry.getKey();
//            Object value  = entry.getValue();
//            if (value != null) {
//                insertedColumns.add(column);
//                queryBuilder.append(column).append(", ");
//                String paramName = "p" + paramIndex++;
//                valuesBuilder.append(":").append(paramName).append(", ");
//                params.addValue(paramName, processValueForDatabase(value));
//            }
//        }
//
//        if (insertedColumns.isEmpty()) {
//            throw new IllegalArgumentException("No data to insert");
//        }
//
//        queryBuilder.delete(queryBuilder.length()  - 2, queryBuilder.length()).append(")");
//        valuesBuilder.delete(valuesBuilder.length() - 2, valuesBuilder.length()).append(")");
//
//        exchange.getIn().setBody(queryBuilder.toString() + valuesBuilder.toString());
//        exchange.setProperty("queryParams",           params);
//        exchange.setProperty("tableName",             tableName);
//        exchange.setProperty("insertedColumns",       insertedColumns);
//        exchange.setProperty("isShipmentCreate",      false);
//        exchange.setProperty("isExtractedJsonCreate", false);
//    }
//
//    // ─────────────────────────────────────────
//    // READ / UPDATE / DELETE processors
//    // ─────────────────────────────────────────
//    private void processDynamicRead(Exchange exchange) {
//        Map<String, Object> payload   = exchange.getProperty("payload", Map.class);
//        String tableName = (String) payload.get("table");
//
//        if (tableName == null || tableName.trim().isEmpty()) {
//            throw new IllegalArgumentException("Table name is required for read");
//        }
//
//        Map<String, Object> data = extractDataFromPayload(payload);
//        StringBuilder queryBuilder   = new StringBuilder("SELECT * FROM " + tableName.toUpperCase());
//        MapSqlParameterSource params = new MapSqlParameterSource();
//        List<String> whereConditions = new ArrayList<>();
//
//        int paramIndex = 0;
//        for (Map.Entry<String, Object> entry : data.entrySet()) {
//            String key   = entry.getKey();
//            Object value = entry.getValue();
//            if (!isMetadataField(key) && value != null) {
//                String paramName = "p" + paramIndex++;
//                whereConditions.add(key + " = :" + paramName);
//                params.addValue(paramName, value);
//            }
//        }
//
//        if (!whereConditions.isEmpty()) {
//            queryBuilder.append(" WHERE ").append(String.join(" AND ", whereConditions));
//        }
//        if (payload.containsKey("limit"))           queryBuilder.append(" LIMIT ")    .append(payload.get("limit"));
//        if (payload.containsKey("offset"))          queryBuilder.append(" OFFSET ")   .append(payload.get("offset"));
//        if (payload.containsKey("order_by")) {
//            queryBuilder.append(" ORDER BY ").append(payload.get("order_by"));
//            if (payload.containsKey("order_direction")) queryBuilder.append(" ").append(payload.get("order_direction"));
//        }
//
//        exchange.getIn().setBody(queryBuilder.toString());
//        exchange.setProperty("queryParams", params);
//        exchange.setProperty("tableName",   tableName);
//    }
//
//    private void processDynamicUpdate(Exchange exchange) {
//        Map<String, Object> payload   = exchange.getProperty("payload", Map.class);
//        String tableName = (String) payload.get("table");
//
//        if (tableName == null || tableName.trim().isEmpty()) {
//            throw new IllegalArgumentException("Table name is required for update");
//        }
//
//        Map<String, Object> data        = extractDataFromPayload(payload);
//        Map<String, Object> whereClause = new HashMap<>();
//        Map<String, Object> updateData  = new HashMap<>();
//
//        if (payload.containsKey("where") && payload.get("where") instanceof Map) {
//            whereClause.putAll((Map<String, Object>) payload.get("where"));
//            data.entrySet().stream()
//                    .filter(e -> !e.getKey().equals("where"))
//                    .forEach(e -> updateData.put(e.getKey(), e.getValue()));
//        } else {
//            for (Map.Entry<String, Object> entry : data.entrySet()) {
//                String key = entry.getKey().toLowerCase();
//                if (key.endsWith("id") || key.endsWith("_id")) {
//                    whereClause.put(entry.getKey(), entry.getValue());
//                } else {
//                    updateData.put(entry.getKey(), entry.getValue());
//                }
//            }
//        }
//
//        if (whereClause.isEmpty()) throw new IllegalArgumentException("WHERE clause is required");
//        if (updateData.isEmpty())  throw new IllegalArgumentException("No fields to update");
//
//        StringBuilder queryBuilder   = new StringBuilder("UPDATE " + tableName.toUpperCase() + " SET ");
//        MapSqlParameterSource params = new MapSqlParameterSource();
//        List<String> setClauses      = new ArrayList<>();
//        int paramIndex = 0;
//
//        for (Map.Entry<String, Object> entry : updateData.entrySet()) {
//            String paramName = "set_" + paramIndex++;
//            setClauses.add(entry.getKey() + " = :" + paramName);
//            params.addValue(paramName, processValueForDatabase(entry.getValue()));
//        }
//        queryBuilder.append(String.join(", ", setClauses));
//
//        List<String> whereConditions = new ArrayList<>();
//        for (Map.Entry<String, Object> entry : whereClause.entrySet()) {
//            String paramName = "where_" + paramIndex++;
//            whereConditions.add(entry.getKey() + " = :" + paramName);
//            params.addValue(paramName, entry.getValue());
//        }
//        queryBuilder.append(" WHERE ").append(String.join(" AND ", whereConditions));
//
//        exchange.getIn().setBody(queryBuilder.toString());
//        exchange.setProperty("queryParams",    params);
//        exchange.setProperty("tableName",      tableName);
//        exchange.setProperty("updatedFields",  updateData.keySet());
//    }
//
//    private void processDynamicDelete(Exchange exchange) {
//        Map<String, Object> payload   = exchange.getProperty("payload", Map.class);
//        String tableName = (String) payload.get("table");
//
//        if (tableName == null || tableName.trim().isEmpty()) {
//            throw new IllegalArgumentException("Table name is required for delete");
//        }
//
//        Map<String, Object> whereClause = new HashMap<>();
//        if (payload.containsKey("where") && payload.get("where") instanceof Map) {
//            whereClause.putAll((Map<String, Object>) payload.get("where"));
//        } else {
//            whereClause.putAll(extractDataFromPayload(payload));
//        }
//
//        if (whereClause.isEmpty()) throw new IllegalArgumentException("WHERE clause is required");
//
//        StringBuilder queryBuilder   = new StringBuilder("DELETE FROM " + tableName.toUpperCase() + " WHERE ");
//        MapSqlParameterSource params = new MapSqlParameterSource();
//        List<String> whereConditions = new ArrayList<>();
//        int paramIndex = 0;
//
//        for (Map.Entry<String, Object> entry : whereClause.entrySet()) {
//            String paramName = "p" + paramIndex++;
//            whereConditions.add(entry.getKey() + " = :" + paramName);
//            params.addValue(paramName, entry.getValue());
//        }
//        queryBuilder.append(String.join(" AND ", whereConditions));
//
//        exchange.getIn().setBody(queryBuilder.toString());
//        exchange.setProperty("queryParams", params);
//        exchange.setProperty("tableName",   tableName);
//    }
//
//    // ─────────────────────────────────────────
//    // Response builders
//    // ─────────────────────────────────────────
//    private void buildCreateResponse(Exchange exchange) {
//        if (Boolean.TRUE.equals(exchange.getProperty("isShipmentCreate", Boolean.class))) {
//            exchange.getIn().setBody(Map.of(
//                    "status",        "success",
//                    "message",       "Shipment created successfully with SLA rules",
//                    "data_inserted", exchange.getProperty("generatedData", Map.class)
//            ));
//        } else if (Boolean.TRUE.equals(exchange.getProperty("isExtractedJsonCreate", Boolean.class))) {
//            exchange.getIn().setBody(Map.of(
//                    "status",        "success",
//                    "message",       "Order created successfully from extracted JSON",
//                    "table",         exchange.getProperty("tableName", String.class),
//                    "data_inserted", exchange.getProperty("extractedJsonData", Map.class)
//            ));
//        } else {
//            exchange.getIn().setBody(Map.of(
//                    "status",           "success",
//                    "message",          "Record created successfully",
//                    "table",            exchange.getProperty("tableName", String.class),
//                    "inserted_columns", exchange.getProperty("insertedColumns", List.class)
//            ));
//        }
//    }
//
//    private void buildReadResponse(Exchange exchange) {
//        Object result    = exchange.getIn().getBody();
//        String tableName = exchange.getProperty("tableName", String.class);
//
//        if (result instanceof List) {
//            List<Map<String, Object>> parsedResult = new ArrayList<>();
//            for (Object item : (List<?>) result) {
//                if (item instanceof Map) {
//                    Map<String, Object> parsedItem = new HashMap<>();
//                    for (Map.Entry<String, Object> entry : ((Map<String, Object>) item).entrySet()) {
//                        String key   = entry.getKey();
//                        Object value = entry.getValue();
//                        if (value instanceof String s && s.trim().startsWith("{")) {
//                            try { parsedItem.put(key, objectMapper.readValue(s, new TypeReference<Map<String, Object>>() {})); }
//                            catch (Exception e) { parsedItem.put(key, value); }
//                        } else if (value instanceof String s && s.trim().startsWith("[")) {
//                            try { parsedItem.put(key, objectMapper.readValue(s, new TypeReference<List<Object>>() {})); }
//                            catch (Exception e) { parsedItem.put(key, value); }
//                        } else {
//                            parsedItem.put(key, value);
//                        }
//                    }
//                    parsedResult.add(parsedItem);
//                } else {
//                    parsedResult.add(Map.of("data", item));
//                }
//            }
//            result = parsedResult;
//        }
//
//        exchange.getIn().setBody(Map.of(
//                "status", "success",
//                "table",  tableName,
//                "data",   result,
//                "count",  result instanceof List ? ((List<?>) result).size() : 0
//        ));
//    }
//
//    private void buildUpdateResponse(Exchange exchange) {
//        exchange.getIn().setBody(Map.of(
//                "status",         "success",
//                "message",        "Record updated successfully",
//                "table",          exchange.getProperty("tableName",     String.class),
//                "updated_fields", exchange.getProperty("updatedFields", Set.class)
//        ));
//    }
//
//    private void buildDeleteResponse(Exchange exchange) {
//        exchange.getIn().setBody(Map.of(
//                "status",  "success",
//                "message", "Record(s) deleted successfully",
//                "table",   exchange.getProperty("tableName", String.class)
//        ));
//    }
//
//    // ─────────────────────────────────────────
//    // Query executors
//    // ─────────────────────────────────────────
//    private void executeSimpleQuery(Exchange exchange) throws Exception {
//        String url      = exchange.getProperty("url",      String.class);
//        String username = exchange.getProperty("username", String.class);
//        String password = exchange.getProperty("password", String.class);
//        String query    = exchange.getIn().getBody(String.class);
//
//        HikariDataSource dataSource = createDataSource(url, username, password);
//        JdbcTemplate jdbcTemplate   = new JdbcTemplate(dataSource);
//        try {
//            if (query.trim().toUpperCase().startsWith("SELECT")) {
//                exchange.getIn().setBody(jdbcTemplate.queryForList(query));
//            } else {
//                exchange.getIn().setBody(jdbcTemplate.update(query));
//            }
//        } finally {
//            dataSource.close();
//        }
//    }
//
//    private void executeDynamicQuery(Exchange exchange) throws Exception {
//        String url      = exchange.getProperty("url",      String.class);
//        String username = exchange.getProperty("username", String.class);
//        String password = exchange.getProperty("password", String.class);
//        String query    = exchange.getIn().getBody(String.class);
//        MapSqlParameterSource params = exchange.getProperty("queryParams", MapSqlParameterSource.class);
//
//        HikariDataSource dataSource = createDataSource(url, username, password);
//        try {
//            NamedParameterJdbcTemplate jdbcTemplate = new NamedParameterJdbcTemplate(dataSource);
//            if (query.trim().toUpperCase().startsWith("SELECT")) {
//                exchange.getIn().setBody(jdbcTemplate.queryForList(query, params));
//            } else {
//                exchange.getIn().setBody(jdbcTemplate.update(query, params));
//            }
//        } finally {
//            dataSource.close();
//        }
//    }
//
//    // ─────────────────────────────────────────
//    // Utility helpers
//    // ─────────────────────────────────────────
//    private Map<String, Object> extractDataFromPayload(Map<String, Object> payload) {
//        Map<String, Object> data = new HashMap<>();
//        for (Map.Entry<String, Object> entry : payload.entrySet()) {
//            if (!isMetadataField(entry.getKey()) && entry.getValue() != null) {
//                data.put(entry.getKey(), entry.getValue());
//            }
//        }
//        return data;
//    }
//
//    private boolean isMetadataField(String fieldName) {
//        String lf = fieldName.toLowerCase();
//        return lf.equals("object")        || lf.equals("type")       || lf.equals("table")   ||
//                lf.equals("url")           || lf.equals("username")   || lf.equals("password") ||
//                lf.equals("where")         || lf.equals("limit")      || lf.equals("offset")   ||
//                lf.equals("order_by")      || lf.equals("order_direction") ||
//                lf.equals("operation")     || lf.equals("extracted_json")  || lf.equals("summary");
//    }
//
//    private Object processValueForDatabase(Object value) {
//        if (value == null) return null;
//        if (value instanceof Map || value instanceof List) {
//            try { return objectMapper.writeValueAsString(value); }
//            catch (Exception e) { throw new RuntimeException("Failed to serialize object to JSON", e); }
//        }
//        return value;
//    }
//
//    private HikariDataSource createDataSource(String url, String username, String password) {
//        HikariDataSource ds = new HikariDataSource();
//        ds.setJdbcUrl(constructJdbcUrl(url));
//        ds.setUsername(username);
//        ds.setPassword(password);
//        ds.setDriverClassName("com.sap.db.jdbc.Driver");
//        ds.setMaximumPoolSize(3);
//        ds.setMinimumIdle(1);
//        ds.setConnectionTimeout(30000);
//        ds.setIdleTimeout(30000);
//        ds.setMaxLifetime(60000);
//        ds.setAutoCommit(true);
//        return ds;
//    }
//
//    private String constructJdbcUrl(String url) {
//        if (url == null || url.trim().isEmpty()) {
//            throw new IllegalArgumentException("URL cannot be null or empty");
//        }
//        url = url.trim();
//        if (url.startsWith("jdbc:")) url = url.substring(5);
//        if (url.startsWith("sap://"))  url = url.substring(6);
//        return String.format("jdbc:sap://%s/?encrypt=true&validateCertificate=false", url);
//    }
//}


package com.example.demo_wanaku.saphana.route;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.zaxxer.hikari.HikariDataSource;
import org.apache.camel.Exchange;
import org.apache.camel.builder.RouteBuilder;
import org.apache.camel.model.rest.RestBindingMode;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

@Component
public class SapHanaRouteBuilder extends RouteBuilder {

    private static final List<Map<String, Object>> SHIPMENT_MOCK_DATA = Arrays.asList(
            Map.of("urgency_level", "High",   "sla_hours", 48),
            Map.of("urgency_level", "Medium", "sla_hours", 72),
            Map.of("urgency_level", "Low",    "sla_hours", 96)
    );

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public void configure() throws Exception {

        // ─────────────────────────────────────────
        // REST CONFIGURATION
        // ─────────────────────────────────────────
        restConfiguration()
                .component("servlet")
                .bindingMode(RestBindingMode.off)
                .dataFormatProperty("prettyPrint", "true")
                .contextPath("/api")
                .port(8080);

        // ─────────────────────────────────────────
        // REST ENDPOINT: POST /api/saphana
        //
        // Required body fields:
        //   object   – create | read | update | delete
        //   table    – target table name
        //   url      – SAP HANA JDBC URL
        //   username – DB username
        //   password – DB password
        // ─────────────────────────────────────────
        rest("/saphana")
                .post()
                .description("Execute a SAP HANA operation")
                .consumes("application/json")
                .produces("application/json")
                .to("direct:parseSapHanaRequest");

        // ─────────────────────────────────────────
        // BRIDGE ROUTE: Parse raw HTTP body → Map, then forward
        // ─────────────────────────────────────────
        from("direct:parseSapHanaRequest")
                .routeId("sapHanaRestBridge")
                .process(exchange -> {
                    String rawBody = exchange.getIn().getBody(String.class);
                    if (rawBody == null || rawBody.isBlank()) {
                        throw new IllegalArgumentException("Request body must not be empty");
                    }
                    Map<String, Object> bodyMap = objectMapper.readValue(rawBody, Map.class);
                    exchange.getIn().setBody(bodyMap);

                    // Promote known fields from body → Camel headers
                    for (String key : List.of(
                            "object", "table",
                            "url", "username", "password"
                    )) {
                        promoteHeaderFromBody(exchange, bodyMap, key);
                    }
                })
                .to("direct:handleSapHana")
                .process(exchange -> {
                    Object body = exchange.getIn().getBody();
                    if (!(body instanceof String)) {
                        exchange.getIn().setBody(objectMapper.writeValueAsString(body));
                    }
                    exchange.getIn().setHeader(Exchange.CONTENT_TYPE, "application/json");
                });

        // ─────────────────────────────────────────
        // MAIN ROUTE
        // ─────────────────────────────────────────
        from("direct:handleSapHana")
                .log("Processing SAP HANA request: ${body}")
                .process(exchange -> {
                    Map<String, Object> request = exchange.getIn().getBody(Map.class);

                    if (request == null || request.isEmpty()) {
                        throw new IllegalArgumentException("Request cannot be null or empty");
                    }

                    Map<String, Object> payload;
                    if (request.containsKey("type") && request.containsKey("payload")) {
                        payload = (Map<String, Object>) request.get("payload");
                    } else {
                        payload = request;
                    }

                    if (payload == null || payload.isEmpty()) {
                        throw new IllegalArgumentException("Payload data is missing");
                    }

                    String url      = (String) payload.get("url");
                    String username = (String) payload.get("username");
                    String password = (String) payload.get("password");
                    String operation = (String) payload.get("object");

                    if (url == null) {
                        url = exchange.getIn().getHeader("url", String.class);
                    }
                    if (username == null) {
                        username = exchange.getIn().getHeader("username", String.class);
                    }
                    if (password == null) {
                        password = exchange.getIn().getHeader("password", String.class);
                    }
                    if (operation == null) {
                        operation = exchange.getIn().getHeader("object", String.class);
                    }

                    if (url == null || username == null || password == null) {
                        throw new IllegalArgumentException("Missing required configuration (url, username, password)");
                    }

                    if (operation == null) {
                        throw new IllegalArgumentException("Operation (object) is required in payload");
                    }

                    Map<String, Object> extractedJson = null;
                    if (payload.containsKey("value") && payload.get("value") instanceof Map) {
                        Map<String, Object> valueMap = (Map<String, Object>) payload.get("value");
                        extractedJson = (Map<String, Object>) valueMap.get("extracted_json");
                    }

                    // ── NEW: extract s3_url, policy_number, extracted_json from payload ──
                    // Fallback: check top-level payload if not found inside value{}
                    String s3Url = null;
                    String policyNumber = null;

                    if (payload.containsKey("value") && payload.get("value") instanceof Map) {
                        Map<String, Object> valueMap = (Map<String, Object>) payload.get("value");
                        if (valueMap.containsKey("s3_url"))       s3Url       = (String) valueMap.get("s3_url");
                        if (valueMap.containsKey("policy_number")) policyNumber = (String) valueMap.get("policy_number");
                    }
                    // Top-level payload fallback
                    if (s3Url == null && payload.containsKey("s3_url"))
                        s3Url = (String) payload.get("s3_url");
                    if (policyNumber == null && payload.containsKey("policy_number"))
                        policyNumber = (String) payload.get("policy_number");

                    exchange.setProperty("url",           url);
                    exchange.setProperty("username",      username);
                    exchange.setProperty("password",      password);
                    exchange.setProperty("operation",     operation.toLowerCase());
                    exchange.setProperty("payload",       payload);
                    exchange.setProperty("extractedJson", extractedJson);
                    exchange.setProperty("s3Url",         s3Url);
                    exchange.setProperty("policyNumber",  policyNumber);
                })
                .choice()
                .when(simple("${exchangeProperty.operation} == 'create'"))
                .to("direct:handleCreate")
                .when(simple("${exchangeProperty.operation} == 'read'"))
                .to("direct:handleRead")
                .when(simple("${exchangeProperty.operation} == 'update'"))
                .to("direct:handleUpdate")
                .when(simple("${exchangeProperty.operation} == 'delete'"))
                .to("direct:handleDelete")
                .otherwise()
                .throwException(new IllegalArgumentException("Unsupported operation"))
                .end()
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200));

        from("direct:handleCreate")
                .process(exchange -> {
                    Map<String, Object> payload      = exchange.getProperty("payload",      Map.class);
                    Map<String, Object> extractedJson = exchange.getProperty("extractedJson", Map.class);

                    String tableName   = (String) payload.get("table");
                    boolean isShipment = "SHIPMENTS".equalsIgnoreCase(tableName);

                    if (isShipment) {
                        processShipmentCreate(exchange, payload);
                    } else if (extractedJson != null && !extractedJson.isEmpty()) {
                        processExtractedJsonCreate(exchange, payload, extractedJson);
                    } else {
                        processDynamicCreate(exchange, payload);
                    }
                })
                .choice()
                .when(simple("${exchangeProperty.isShipmentCreate} == true"))
                .to("direct:executeSimpleQuery")
                .otherwise()
                .to("direct:executeDynamicQuery")
                .end()
                .process(this::buildCreateResponse);

        from("direct:handleRead")
                .process(this::processDynamicRead)
                .to("direct:executeDynamicQuery")
                .process(this::buildReadResponse);

        from("direct:handleUpdate")
                .process(this::processDynamicUpdate)
                .to("direct:executeDynamicQuery")
                .process(this::buildUpdateResponse);

        from("direct:handleDelete")
                .process(this::processDynamicDelete)
                .to("direct:executeDynamicQuery")
                .process(this::buildDeleteResponse);

        from("direct:executeSimpleQuery")
                .process(this::executeSimpleQuery);

        from("direct:executeDynamicQuery")
                .process(this::executeDynamicQuery);
    }

    // ─────────────────────────────────────────
    // HELPER: Promote header from body map
    // ─────────────────────────────────────────
    private void promoteHeaderFromBody(Exchange exchange, Map<String, Object> body, String key) {
        if (exchange.getIn().getHeader(key) == null && body.containsKey(key)) {
            Object val = body.get(key);
            if (val != null) {
                exchange.getIn().setHeader(key, val.toString());
            }
        }
    }

    // ─────────────────────────────────────────
    // CREATE processors
    // ─────────────────────────────────────────
    private void processShipmentCreate(Exchange exchange, Map<String, Object> payload) {
        String shipmentId = (String) payload.get("shipmentId");
        if (shipmentId == null || shipmentId.trim().isEmpty()) {
            throw new IllegalArgumentException("ShipmentID is required");
        }

        Map<String, Object> randomMockData = SHIPMENT_MOCK_DATA.get(
                ThreadLocalRandom.current().nextInt(SHIPMENT_MOCK_DATA.size())
        );

        String  urgencyLevel = (String)  randomMockData.get("urgency_level");
        Integer slaHours     = (Integer) randomMockData.get("sla_hours");

        String query = String.format(
                "INSERT INTO SHIPMENTS (ShipmentID, urgency_level, sla_hours) VALUES ('%s', '%s', %d)",
                shipmentId, urgencyLevel, slaHours
        );

        exchange.getIn().setBody(query);
        exchange.setProperty("generatedData", Map.of(
                "ShipmentID",    shipmentId,
                "urgency_level", urgencyLevel,
                "sla_hours",     slaHours
        ));
        exchange.setProperty("isShipmentCreate", true);
    }

    private void processExtractedJsonCreate(Exchange exchange, Map<String, Object> payload,
                                            Map<String, Object> extractedJson) {
        String tableName = (String) payload.get("table");
        if (tableName == null || tableName.trim().isEmpty()) {
            throw new IllegalArgumentException("Table name is required");
        }

        Map<String, Object> mappedData = mapExtractedJsonToTable(extractedJson, tableName);

        // ── Extract scalar fields from value{} ──
        // Includes s3_url, policy_number in addition to existing fields
        if (payload.containsKey("value") && payload.get("value") instanceof Map) {
            Map<String, Object> valueMap = (Map<String, Object>) payload.get("value");
            for (String field : List.of(
                    "po_number", "vendor_name", "s3_url", "total", "currency", "policy_number"
            )) {
                if (valueMap.containsKey(field) && valueMap.get(field) != null) {
                    mappedData.put(field, valueMap.get(field));
                }
            }
        }

        // ── Fallback: pull s3_url and policy_number from top-level payload ──
        for (String field : List.of("s3_url", "policy_number")) {
            if (!mappedData.containsKey(field) && payload.containsKey(field) && payload.get(field) != null) {
                mappedData.put(field, payload.get(field));
            }
        }

        // ── Also check exchange properties set in main route ──
        if (!mappedData.containsKey("s3_url")) {
            String s3Url = exchange.getProperty("s3Url", String.class);
            if (s3Url != null) mappedData.put("s3_url", s3Url);
        }
        if (!mappedData.containsKey("policy_number")) {
            String policyNumber = exchange.getProperty("policyNumber", String.class);
            if (policyNumber != null) mappedData.put("policy_number", policyNumber);
        }

        // ── Store full extracted_json as serialized JSON string (NCLOB) ──
        try {
            mappedData.put("extracted_json", objectMapper.writeValueAsString(extractedJson));
        } catch (Exception e) {
            throw new RuntimeException("Failed to serialize extracted_json", e);
        }

        StringBuilder queryBuilder  = new StringBuilder("INSERT INTO " + tableName.toUpperCase() + " (");
        StringBuilder valuesBuilder = new StringBuilder(" VALUES (");
        MapSqlParameterSource params = new MapSqlParameterSource();
        List<String> insertedColumns = new ArrayList<>();

        int paramIndex = 0;
        for (Map.Entry<String, Object> entry : mappedData.entrySet()) {
            String column = entry.getKey();
            Object value  = entry.getValue();
            if (value != null) {
                insertedColumns.add(column);
                queryBuilder.append(column).append(", ");
                String paramName = "p" + paramIndex++;
                valuesBuilder.append(":").append(paramName).append(", ");
                params.addValue(paramName, processValueForDatabase(value));
            }
        }

        if (insertedColumns.isEmpty()) {
            throw new IllegalArgumentException("No data to insert");
        }

        queryBuilder.delete(queryBuilder.length()  - 2, queryBuilder.length()).append(")");
        valuesBuilder.delete(valuesBuilder.length() - 2, valuesBuilder.length()).append(")");

        exchange.getIn().setBody(queryBuilder.toString() + valuesBuilder.toString());
        exchange.setProperty("queryParams",           params);
        exchange.setProperty("tableName",             tableName);
        exchange.setProperty("insertedColumns",       insertedColumns);
        exchange.setProperty("isShipmentCreate",      false);
        exchange.setProperty("isExtractedJsonCreate", true);
        exchange.setProperty("extractedJsonData",     mappedData);
    }

    private Map<String, Object> mapExtractedJsonToTable(Map<String, Object> extractedJson, String tableName) {
        Map<String, Object> mappedData = new HashMap<>();

        if ("ORDERS_NEW".equalsIgnoreCase(tableName) || "ORDERS".equalsIgnoreCase(tableName)) {

            if (extractedJson.containsKey("po_number")) {
                mappedData.put("po_number", extractedJson.get("po_number"));
            } else {
                for (String key : extractedJson.keySet()) {
                    String norm = key.toLowerCase().replace(".", "").replace(" ", "").replace("_", "");
                    if (norm.equals("ponumber") || norm.contains("ponumber")) {
                        mappedData.put("po_number", extractedJson.get(key));
                        break;
                    }
                }
                if (!mappedData.containsKey("po_number")) {
                    for (String key : extractedJson.keySet()) {
                        if (key.toLowerCase().contains("number") || key.toLowerCase().contains("id")) {
                            mappedData.put("po_number", extractedJson.get(key));
                            break;
                        }
                    }
                }
            }

            try {
                for (String field : List.of("invoice_metadata", "buyer", "supplier", "items")) {
                    if (extractedJson.containsKey(field)) {
                        mappedData.put(field, objectMapper.writeValueAsString(extractedJson.get(field)));
                    }
                }
            } catch (Exception e) {
                throw new RuntimeException("Failed to serialize JSON objects", e);
            }

        } else {
            for (Map.Entry<String, Object> entry : extractedJson.entrySet()) {
                Object value = entry.getValue();
                if (value instanceof Map || value instanceof List) {
                    try {
                        mappedData.put(entry.getKey(), objectMapper.writeValueAsString(value));
                    } catch (Exception e) {
                        mappedData.put(entry.getKey(), value.toString());
                    }
                } else {
                    mappedData.put(entry.getKey(), value);
                }
            }
        }

        return mappedData;
    }

    private void processDynamicCreate(Exchange exchange, Map<String, Object> payload) {
        String tableName = (String) payload.get("table");
        if (tableName == null || tableName.trim().isEmpty()) {
            throw new IllegalArgumentException("Table name is required");
        }

        Map<String, Object> data = extractDataFromPayload(payload);
        if (data.isEmpty()) {
            throw new IllegalArgumentException("Data is required");
        }

        StringBuilder queryBuilder  = new StringBuilder("INSERT INTO " + tableName.toUpperCase() + " (");
        StringBuilder valuesBuilder = new StringBuilder(" VALUES (");
        MapSqlParameterSource params = new MapSqlParameterSource();
        List<String> insertedColumns = new ArrayList<>();

        int paramIndex = 0;
        for (Map.Entry<String, Object> entry : data.entrySet()) {
            String column = entry.getKey();
            Object value  = entry.getValue();
            if (value != null) {
                insertedColumns.add(column);
                queryBuilder.append(column).append(", ");
                String paramName = "p" + paramIndex++;
                valuesBuilder.append(":").append(paramName).append(", ");
                params.addValue(paramName, processValueForDatabase(value));
            }
        }

        if (insertedColumns.isEmpty()) {
            throw new IllegalArgumentException("No data to insert");
        }

        queryBuilder.delete(queryBuilder.length()  - 2, queryBuilder.length()).append(")");
        valuesBuilder.delete(valuesBuilder.length() - 2, valuesBuilder.length()).append(")");

        exchange.getIn().setBody(queryBuilder.toString() + valuesBuilder.toString());
        exchange.setProperty("queryParams",           params);
        exchange.setProperty("tableName",             tableName);
        exchange.setProperty("insertedColumns",       insertedColumns);
        exchange.setProperty("isShipmentCreate",      false);
        exchange.setProperty("isExtractedJsonCreate", false);
    }

    // ─────────────────────────────────────────
    // READ / UPDATE / DELETE processors
    // ─────────────────────────────────────────
    private void processDynamicRead(Exchange exchange) {
        Map<String, Object> payload  = exchange.getProperty("payload", Map.class);
        String tableName = (String) payload.get("table");

        if (tableName == null || tableName.trim().isEmpty()) {
            throw new IllegalArgumentException("Table name is required for read");
        }

        Map<String, Object> data     = extractDataFromPayload(payload);
        StringBuilder queryBuilder   = new StringBuilder("SELECT * FROM " + tableName.toUpperCase());
        MapSqlParameterSource params = new MapSqlParameterSource();
        List<String> whereConditions = new ArrayList<>();

        int paramIndex = 0;
        for (Map.Entry<String, Object> entry : data.entrySet()) {
            String key   = entry.getKey();
            Object value = entry.getValue();
            if (!isMetadataField(key) && value != null) {
                String paramName = "p" + paramIndex++;
                whereConditions.add(key + " = :" + paramName);
                params.addValue(paramName, value);
            }
        }

        if (!whereConditions.isEmpty()) {
            queryBuilder.append(" WHERE ").append(String.join(" AND ", whereConditions));
        }
        if (payload.containsKey("limit"))    queryBuilder.append(" LIMIT ") .append(payload.get("limit"));
        if (payload.containsKey("offset"))   queryBuilder.append(" OFFSET ").append(payload.get("offset"));
        if (payload.containsKey("order_by")) {
            queryBuilder.append(" ORDER BY ").append(payload.get("order_by"));
            if (payload.containsKey("order_direction"))
                queryBuilder.append(" ").append(payload.get("order_direction"));
        }

        exchange.getIn().setBody(queryBuilder.toString());
        exchange.setProperty("queryParams", params);
        exchange.setProperty("tableName",   tableName);
    }

    private void processDynamicUpdate(Exchange exchange) {
        Map<String, Object> payload  = exchange.getProperty("payload", Map.class);
        String tableName = (String) payload.get("table");

        if (tableName == null || tableName.trim().isEmpty()) {
            throw new IllegalArgumentException("Table name is required for update");
        }

        Map<String, Object> data        = extractDataFromPayload(payload);
        Map<String, Object> whereClause = new HashMap<>();
        Map<String, Object> updateData  = new HashMap<>();

        if (payload.containsKey("where") && payload.get("where") instanceof Map) {
            whereClause.putAll((Map<String, Object>) payload.get("where"));
            data.entrySet().stream()
                    .filter(e -> !e.getKey().equals("where"))
                    .forEach(e -> updateData.put(e.getKey(), e.getValue()));
        } else {
            for (Map.Entry<String, Object> entry : data.entrySet()) {
                String key = entry.getKey().toLowerCase();
                if (key.endsWith("id") || key.endsWith("_id")) {
                    whereClause.put(entry.getKey(), entry.getValue());
                } else {
                    updateData.put(entry.getKey(), entry.getValue());
                }
            }
        }

        if (whereClause.isEmpty()) throw new IllegalArgumentException("WHERE clause is required");
        if (updateData.isEmpty())  throw new IllegalArgumentException("No fields to update");

        StringBuilder queryBuilder   = new StringBuilder("UPDATE " + tableName.toUpperCase() + " SET ");
        MapSqlParameterSource params = new MapSqlParameterSource();
        List<String> setClauses      = new ArrayList<>();
        int paramIndex = 0;

        for (Map.Entry<String, Object> entry : updateData.entrySet()) {
            String paramName = "set_" + paramIndex++;
            setClauses.add(entry.getKey() + " = :" + paramName);
            params.addValue(paramName, processValueForDatabase(entry.getValue()));
        }
        queryBuilder.append(String.join(", ", setClauses));

        List<String> whereConditions = new ArrayList<>();
        for (Map.Entry<String, Object> entry : whereClause.entrySet()) {
            String paramName = "where_" + paramIndex++;
            whereConditions.add(entry.getKey() + " = :" + paramName);
            params.addValue(paramName, entry.getValue());
        }
        queryBuilder.append(" WHERE ").append(String.join(" AND ", whereConditions));

        exchange.getIn().setBody(queryBuilder.toString());
        exchange.setProperty("queryParams",    params);
        exchange.setProperty("tableName",      tableName);
        exchange.setProperty("updatedFields",  updateData.keySet());
    }

    private void processDynamicDelete(Exchange exchange) {
        Map<String, Object> payload  = exchange.getProperty("payload", Map.class);
        String tableName = (String) payload.get("table");

        if (tableName == null || tableName.trim().isEmpty()) {
            throw new IllegalArgumentException("Table name is required for delete");
        }

        Map<String, Object> whereClause = new HashMap<>();
        if (payload.containsKey("where") && payload.get("where") instanceof Map) {
            whereClause.putAll((Map<String, Object>) payload.get("where"));
        } else {
            whereClause.putAll(extractDataFromPayload(payload));
        }

        if (whereClause.isEmpty()) throw new IllegalArgumentException("WHERE clause is required");

        StringBuilder queryBuilder   = new StringBuilder("DELETE FROM " + tableName.toUpperCase() + " WHERE ");
        MapSqlParameterSource params = new MapSqlParameterSource();
        List<String> whereConditions = new ArrayList<>();
        int paramIndex = 0;

        for (Map.Entry<String, Object> entry : whereClause.entrySet()) {
            String paramName = "p" + paramIndex++;
            whereConditions.add(entry.getKey() + " = :" + paramName);
            params.addValue(paramName, entry.getValue());
        }
        queryBuilder.append(String.join(" AND ", whereConditions));

        exchange.getIn().setBody(queryBuilder.toString());
        exchange.setProperty("queryParams", params);
        exchange.setProperty("tableName",   tableName);
    }

    // ─────────────────────────────────────────
    // Response builders
    // ─────────────────────────────────────────
    private void buildCreateResponse(Exchange exchange) {
        if (Boolean.TRUE.equals(exchange.getProperty("isShipmentCreate", Boolean.class))) {
            exchange.getIn().setBody(Map.of(
                    "status",        "success",
                    "message",       "Shipment created successfully with SLA rules",
                    "data_inserted", exchange.getProperty("generatedData", Map.class)
            ));
        } else if (Boolean.TRUE.equals(exchange.getProperty("isExtractedJsonCreate", Boolean.class))) {
            exchange.getIn().setBody(Map.of(
                    "status",        "success",
                    "message",       "Order created successfully from extracted JSON",
                    "table",         exchange.getProperty("tableName",      String.class),
                    "data_inserted", exchange.getProperty("extractedJsonData", Map.class)
            ));
        } else {
            exchange.getIn().setBody(Map.of(
                    "status",           "success",
                    "message",          "Record created successfully",
                    "table",            exchange.getProperty("tableName",      String.class),
                    "inserted_columns", exchange.getProperty("insertedColumns", List.class)
            ));
        }
    }

    private void buildReadResponse(Exchange exchange) {
        Object result    = exchange.getIn().getBody();
        String tableName = exchange.getProperty("tableName", String.class);

        if (result instanceof List) {
            List<Map<String, Object>> parsedResult = new ArrayList<>();
            for (Object item : (List<?>) result) {
                if (item instanceof Map) {
                    Map<String, Object> parsedItem = new HashMap<>();
                    for (Map.Entry<String, Object> entry : ((Map<String, Object>) item).entrySet()) {
                        String key   = entry.getKey();
                        Object value = entry.getValue();
                        if (value instanceof String s && s.trim().startsWith("{")) {
                            try { parsedItem.put(key, objectMapper.readValue(s, new TypeReference<Map<String, Object>>() {})); }
                            catch (Exception e) { parsedItem.put(key, value); }
                        } else if (value instanceof String s && s.trim().startsWith("[")) {
                            try { parsedItem.put(key, objectMapper.readValue(s, new TypeReference<List<Object>>() {})); }
                            catch (Exception e) { parsedItem.put(key, value); }
                        } else {
                            parsedItem.put(key, value);
                        }
                    }
                    parsedResult.add(parsedItem);
                } else {
                    parsedResult.add(Map.of("data", item));
                }
            }
            result = parsedResult;
        }

        exchange.getIn().setBody(Map.of(
                "status", "success",
                "table",  tableName,
                "data",   result,
                "count",  result instanceof List ? ((List<?>) result).size() : 0
        ));
    }

    private void buildUpdateResponse(Exchange exchange) {
        exchange.getIn().setBody(Map.of(
                "status",         "success",
                "message",        "Record updated successfully",
                "table",          exchange.getProperty("tableName",     String.class),
                "updated_fields", exchange.getProperty("updatedFields", Set.class)
        ));
    }

    private void buildDeleteResponse(Exchange exchange) {
        exchange.getIn().setBody(Map.of(
                "status",  "success",
                "message", "Record(s) deleted successfully",
                "table",   exchange.getProperty("tableName", String.class)
        ));
    }

    // ─────────────────────────────────────────
    // Query executors
    // ─────────────────────────────────────────
    private void executeSimpleQuery(Exchange exchange) throws Exception {
        String url      = exchange.getProperty("url",      String.class);
        String username = exchange.getProperty("username", String.class);
        String password = exchange.getProperty("password", String.class);
        String query    = exchange.getIn().getBody(String.class);

        HikariDataSource dataSource = createDataSource(url, username, password);
        JdbcTemplate jdbcTemplate   = new JdbcTemplate(dataSource);
        try {
            if (query.trim().toUpperCase().startsWith("SELECT")) {
                exchange.getIn().setBody(jdbcTemplate.queryForList(query));
            } else {
                exchange.getIn().setBody(jdbcTemplate.update(query));
            }
        } finally {
            dataSource.close();
        }
    }

    private void executeDynamicQuery(Exchange exchange) throws Exception {
        String url      = exchange.getProperty("url",      String.class);
        String username = exchange.getProperty("username", String.class);
        String password = exchange.getProperty("password", String.class);
        String query    = exchange.getIn().getBody(String.class);
        MapSqlParameterSource params = exchange.getProperty("queryParams", MapSqlParameterSource.class);

        HikariDataSource dataSource = createDataSource(url, username, password);
        try {
            NamedParameterJdbcTemplate jdbcTemplate = new NamedParameterJdbcTemplate(dataSource);
            if (query.trim().toUpperCase().startsWith("SELECT")) {
                exchange.getIn().setBody(jdbcTemplate.queryForList(query, params));
            } else {
                exchange.getIn().setBody(jdbcTemplate.update(query, params));
            }
        } finally {
            dataSource.close();
        }
    }

    // ─────────────────────────────────────────
    // Utility helpers
    // ─────────────────────────────────────────
    private Map<String, Object> extractDataFromPayload(Map<String, Object> payload) {
        Map<String, Object> data = new HashMap<>();
        for (Map.Entry<String, Object> entry : payload.entrySet()) {
            if (!isMetadataField(entry.getKey()) && entry.getValue() != null) {
                data.put(entry.getKey(), entry.getValue());
            }
        }
        return data;
    }

    private boolean isMetadataField(String fieldName) {
        String lf = fieldName.toLowerCase();
        return lf.equals("object")           || lf.equals("type")             || lf.equals("table")         ||
                lf.equals("url")              || lf.equals("username")         || lf.equals("password")      ||
                lf.equals("where")            || lf.equals("limit")            || lf.equals("offset")        ||
                lf.equals("order_by")         || lf.equals("order_direction")  ||
                lf.equals("operation")        || lf.equals("extracted_json")   || lf.equals("summary")       ||
                lf.equals("s3_url")           || lf.equals("policy_number");   // ← added to prevent duplicate insert
    }

    private Object processValueForDatabase(Object value) {
        if (value == null) return null;
        if (value instanceof Map || value instanceof List) {
            try { return objectMapper.writeValueAsString(value); }
            catch (Exception e) { throw new RuntimeException("Failed to serialize object to JSON", e); }
        }
        return value;
    }

    private HikariDataSource createDataSource(String url, String username, String password) {
        HikariDataSource ds = new HikariDataSource();
        ds.setJdbcUrl(constructJdbcUrl(url));
        ds.setUsername(username);
        ds.setPassword(password);
        ds.setDriverClassName("com.sap.db.jdbc.Driver");
        ds.setMaximumPoolSize(3);
        ds.setMinimumIdle(1);
        ds.setConnectionTimeout(30000);
        ds.setIdleTimeout(30000);
        ds.setMaxLifetime(60000);
        ds.setAutoCommit(true);
        return ds;
    }

    private String constructJdbcUrl(String url) {
        if (url == null || url.trim().isEmpty()) {
            throw new IllegalArgumentException("URL cannot be null or empty");
        }
        url = url.trim();
        if (url.startsWith("jdbc:")) url = url.substring(5);
        if (url.startsWith("sap://"))  url = url.substring(6);
        return String.format("jdbc:sap://%s/?encrypt=true&validateCertificate=false", url);
    }
}




//Saphana original code
//
//package com.example.AutoX.Saphana.route;
//import org.apache.camel.Exchange;
//import org.apache.camel.builder.RouteBuilder;
//import org.springframework.jdbc.core.JdbcTemplate;
//import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
//import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
//import org.springframework.stereotype.Component;
//import java.util.*;
//import java.util.concurrent.ThreadLocalRandom;
//import com.fasterxml.jackson.databind.ObjectMapper;
//import com.fasterxml.jackson.core.type.TypeReference;
//import com.zaxxer.hikari.HikariDataSource;
//
//@Component
//public class SapHanaRouteBuilder extends RouteBuilder {
//
//    private static final List<Map<String, Object>> SHIPMENT_MOCK_DATA = Arrays.asList(
//            Map.of("urgency_level", "High", "sla_hours", 48),
//            Map.of("urgency_level", "Medium", "sla_hours", 72),
//            Map.of("urgency_level", "Low", "sla_hours", 96)
//    );
//
//    private final ObjectMapper objectMapper = new ObjectMapper();
//
//    @Override
//    public void configure() throws Exception {
//
//        from("direct:handleSapHana")
//                .log("Processing SAP HANA request: ${body}")
//                .process(exchange -> {
//                    Map<String, Object> request = exchange.getIn().getBody(Map.class);
//
//                    if (request == null || request.isEmpty()) {
//                        throw new IllegalArgumentException("Request cannot be null or empty");
//                    }
//
//                    Map<String, Object> payload;
//                    if (request.containsKey("type") && request.containsKey("payload")) {
//                        payload = (Map<String, Object>) request.get("payload");
//                    } else {
//                        payload = request;
//                    }
//
//                    if (payload == null || payload.isEmpty()) {
//                        throw new IllegalArgumentException("Payload data is missing");
//                    }
//
//                    String url = (String) payload.get("url");
//                    String username = (String) payload.get("username");
//                    String password = (String) payload.get("password");
//                    String operation = (String) payload.get("object");
//
//                    if (url == null) {
//                        url = exchange.getIn().getHeader("url", String.class);
//                    }
//                    if (username == null) {
//                        username = exchange.getIn().getHeader("username", String.class);
//                    }
//                    if (password == null) {
//                        password = exchange.getIn().getHeader("password", String.class);
//                    }
//
//                    if (url == null || username == null || password == null) {
//                        throw new IllegalArgumentException("Missing required configuration (url, username, password)");
//                    }
//
//                    if (operation == null) {
//                        throw new IllegalArgumentException("Operation (object) is required in payload");
//                    }
//
//                    Map<String, Object> extractedJson = null;
//                    if (payload.containsKey("value") && payload.get("value") instanceof Map) {
//                        Map<String, Object> valueMap = (Map<String, Object>) payload.get("value");
//                        extractedJson = (Map<String, Object>) valueMap.get("extracted_json");
//                    }
//                    exchange.setProperty("url", url);
//                    exchange.setProperty("username", username);
//                    exchange.setProperty("password", password);
//                    exchange.setProperty("operation", operation.toLowerCase());
//                    exchange.setProperty("payload", payload);
//                    exchange.setProperty("extractedJson", extractedJson);
//                })
//                .choice()
//                .when(simple("${exchangeProperty.operation} == 'create'"))
//                .to("direct:handleCreate")
//                .when(simple("${exchangeProperty.operation} == 'read'"))
//                .to("direct:handleRead")
//                .when(simple("${exchangeProperty.operation} == 'update'"))
//                .to("direct:handleUpdate")
//                .when(simple("${exchangeProperty.operation} == 'delete'"))
//                .to("direct:handleDelete")
//                .otherwise()
//                .throwException(new IllegalArgumentException("Unsupported operation: ${exchangeProperty.operation}"))
//                .end()
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200));
//
//        from("direct:handleCreate")
//                .process(exchange -> {
//                    Map<String, Object> payload = exchange.getProperty("payload", Map.class);
//                    Map<String, Object> extractedJson = exchange.getProperty("extractedJson", Map.class);
//
//                    String tableName = (String) payload.get("table");
//                    boolean isShipment = "SHIPMENTS".equalsIgnoreCase(tableName);
//
//                    if (isShipment) {
//                        processShipmentCreate(exchange, payload);
//                    } else if (extractedJson != null && !extractedJson.isEmpty()) {
//                        // Handle the extracted JSON structure
//                        processExtractedJsonCreate(exchange, payload, extractedJson);
//                    } else {
//                        processDynamicCreate(exchange, payload);
//                    }
//                })
//                .choice()
//                .when(simple("${exchangeProperty.isShipmentCreate} == true"))
//                .to("direct:executeSimpleQuery")
//                .when(simple("${exchangeProperty.isExtractedJsonCreate} == true"))
//                .to("direct:executeDynamicQuery")
//                .otherwise()
//                .to("direct:executeDynamicQuery")
//                .end()
//                .process(this::buildCreateResponse);
//
//        from("direct:handleRead")
//                .process(this::processDynamicRead)
//                .to("direct:executeDynamicQuery")
//                .process(this::buildReadResponse);
//
//        from("direct:handleUpdate")
//                .process(this::processDynamicUpdate)
//                .to("direct:executeDynamicQuery")
//                .process(this::buildUpdateResponse);
//
//        from("direct:handleDelete")
//                .process(this::processDynamicDelete)
//                .to("direct:executeDynamicQuery")
//                .process(this::buildDeleteResponse);
//
//        from("direct:executeSimpleQuery")
//                .process(this::executeSimpleQuery);
//
//        from("direct:executeDynamicQuery")
//                .process(this::executeDynamicQuery);
//    }
//
//    private void processShipmentCreate(Exchange exchange, Map<String, Object> payload) {
//        String shipmentId = (String) payload.get("shipmentId");
//        if (shipmentId == null || shipmentId.trim().isEmpty()) {
//            throw new IllegalArgumentException("ShipmentID is required");
//        }
//
//        Map<String, Object> randomMockData = SHIPMENT_MOCK_DATA.get(
//                ThreadLocalRandom.current().nextInt(SHIPMENT_MOCK_DATA.size())
//        );
//
//        String urgencyLevel = (String) randomMockData.get("urgency_level");
//        Integer slaHours = (Integer) randomMockData.get("sla_hours");
//
//        String query = String.format(
//                "INSERT INTO SHIPMENTS (ShipmentID, urgency_level, sla_hours) VALUES ('%s', '%s', %d)",
//                shipmentId, urgencyLevel, slaHours
//        );
//
//        exchange.getIn().setBody(query);
//        exchange.setProperty("generatedData", Map.of(
//                "ShipmentID", shipmentId,
//                "urgency_level", urgencyLevel,
//                "sla_hours", slaHours
//        ));
//        exchange.setProperty("isShipmentCreate", true);
//    }
//
//    private void processExtractedJsonCreate(Exchange exchange, Map<String, Object> payload, Map<String, Object> extractedJson) {
//        String tableName = (String) payload.get("table");
//        if (tableName == null || tableName.trim().isEmpty()) {
//            throw new IllegalArgumentException("Table name is required");
//        }
//
//        // Map the extracted JSON to your ORDERS_NEW table structure
//        Map<String, Object> mappedData = mapExtractedJsonToTable(extractedJson, tableName);
//
//        StringBuilder queryBuilder = new StringBuilder("INSERT INTO " + tableName.toUpperCase() + " (");
//        StringBuilder valuesBuilder = new StringBuilder(" VALUES (");
//        MapSqlParameterSource params = new MapSqlParameterSource();
//        List<String> insertedColumns = new ArrayList<>();
//
//        int paramIndex = 0;
//        for (Map.Entry<String, Object> entry : mappedData.entrySet()) {
//            String column = entry.getKey();
//            Object value = entry.getValue();
//
//            if (value != null) {
//                insertedColumns.add(column);
//                queryBuilder.append(column).append(", ");
//
//                String paramName = "p" + paramIndex++;
//                valuesBuilder.append(":").append(paramName).append(", ");
//                params.addValue(paramName, processValueForDatabase(value));
//            }
//        }
//
//        if (insertedColumns.isEmpty()) {
//            throw new IllegalArgumentException("No data to insert");
//        }
//
//        queryBuilder.delete(queryBuilder.length() - 2, queryBuilder.length()).append(")");
//        valuesBuilder.delete(valuesBuilder.length() - 2, valuesBuilder.length()).append(")");
//
//        String query = queryBuilder.toString() + valuesBuilder.toString();
//
//        exchange.getIn().setBody(query);
//        exchange.setProperty("queryParams", params);
//        exchange.setProperty("tableName", tableName);
//        exchange.setProperty("insertedColumns", insertedColumns);
//        exchange.setProperty("isShipmentCreate", false);
//        exchange.setProperty("isExtractedJsonCreate", true);
//        exchange.setProperty("extractedJsonData", mappedData);
//    }
//
//    private Map<String, Object> mapExtractedJsonToTable(Map<String, Object> extractedJson, String tableName) {
//        Map<String, Object> mappedData = new HashMap<>();
//
//        // Check if this is the ORDERS_NEW table
//        if ("ORDERS_NEW".equalsIgnoreCase(tableName) || "ORDERS".equalsIgnoreCase(tableName)) {
//            // Map fields according to ORDERS_NEW table structure
//            if (extractedJson.containsKey("po_number")) {
//                mappedData.put("po_number", extractedJson.get("po_number"));
//            } else {
//                // Try to find a suitable primary key
//                for (String key : extractedJson.keySet()) {
//                    if (key.toLowerCase().contains("number") || key.toLowerCase().contains("id")) {
//                        mappedData.put("po_number", extractedJson.get(key));
//                        break;
//                    }
//                }
//            }
//
//            // Convert nested objects to JSON strings
//            try {
//                if (extractedJson.containsKey("invoice_metadata")) {
//                    mappedData.put("invoice_metadata",
//                            objectMapper.writeValueAsString(extractedJson.get("invoice_metadata")));
//                }
//
//                if (extractedJson.containsKey("buyer")) {
//                    mappedData.put("buyer",
//                            objectMapper.writeValueAsString(extractedJson.get("buyer")));
//                }
//
//                if (extractedJson.containsKey("supplier")) {
//                    mappedData.put("supplier",
//                            objectMapper.writeValueAsString(extractedJson.get("supplier")));
//                }
//
//                if (extractedJson.containsKey("items")) {
//                    mappedData.put("items",
//                            objectMapper.writeValueAsString(extractedJson.get("items")));
//                }
//
////                if (extractedJson.containsKey("summary")) {
////                    mappedData.put("summary",
////                            objectMapper.writeValueAsString(extractedJson.get("summary")));
////                }
//
////                if (extractedJson.containsKey("payment_details")) {
////                    mappedData.put("payment_details",
////                            objectMapper.writeValueAsString(extractedJson.get("payment_details")));
////                }
////
////                if (extractedJson.containsKey("additional_info")) {
////                    mappedData.put("additional_info",
////                            objectMapper.writeValueAsString(extractedJson.get("additional_info")));
////                }
//            } catch (Exception e) {
//                throw new RuntimeException("Failed to serialize JSON objects", e);
//            }
//        } else {
//            // For other tables, use a generic mapping
//            for (Map.Entry<String, Object> entry : extractedJson.entrySet()) {
//                String key = entry.getKey();
//                Object value = entry.getValue();
//
//                if (value instanceof Map || value instanceof List) {
//                    try {
//                        mappedData.put(key, objectMapper.writeValueAsString(value));
//                    } catch (Exception e) {
//                        mappedData.put(key, value.toString());
//                    }
//                } else {
//                    mappedData.put(key, value);
//                }
//            }
//        }
//
//        return mappedData;
//    }
//
//    private void processDynamicCreate(Exchange exchange, Map<String, Object> payload) {
//        String tableName = (String) payload.get("table");
//        if (tableName == null || tableName.trim().isEmpty()) {
//            throw new IllegalArgumentException("Table name is required");
//        }
//
//        Map<String, Object> data = extractDataFromPayload(payload);
//        if (data.isEmpty()) {
//            throw new IllegalArgumentException("Data is required");
//        }
//
//        StringBuilder queryBuilder = new StringBuilder("INSERT INTO " + tableName.toUpperCase() + " (");
//        StringBuilder valuesBuilder = new StringBuilder(" VALUES (");
//        MapSqlParameterSource params = new MapSqlParameterSource();
//        List<String> insertedColumns = new ArrayList<>();
//
//        int paramIndex = 0;
//        for (Map.Entry<String, Object> entry : data.entrySet()) {
//            String column = entry.getKey();
//            Object value = entry.getValue();
//
//            if (value != null) {
//                insertedColumns.add(column);
//                queryBuilder.append(column).append(", ");
//
//                String paramName = "p" + paramIndex++;
//                valuesBuilder.append(":").append(paramName).append(", ");
//                params.addValue(paramName, processValueForDatabase(value));
//            }
//        }
//
//        if (insertedColumns.isEmpty()) {
//            throw new IllegalArgumentException("No data to insert");
//        }
//
//        queryBuilder.delete(queryBuilder.length() - 2, queryBuilder.length()).append(")");
//        valuesBuilder.delete(valuesBuilder.length() - 2, valuesBuilder.length()).append(")");
//
//        String query = queryBuilder.toString() + valuesBuilder.toString();
//
//        exchange.getIn().setBody(query);
//        exchange.setProperty("queryParams", params);
//        exchange.setProperty("tableName", tableName);
//        exchange.setProperty("insertedColumns", insertedColumns);
//        exchange.setProperty("isShipmentCreate", false);
//        exchange.setProperty("isExtractedJsonCreate", false);
//    }
//
//    private void processDynamicRead(Exchange exchange) {
//        Map<String, Object> payload = exchange.getProperty("payload", Map.class);
//        String tableName = (String) payload.get("table");
//
//        if (tableName == null || tableName.trim().isEmpty()) {
//            throw new IllegalArgumentException("Table name is required for read");
//        }
//
//        Map<String, Object> data = extractDataFromPayload(payload);
//        StringBuilder queryBuilder = new StringBuilder("SELECT * FROM " + tableName.toUpperCase());
//        MapSqlParameterSource params = new MapSqlParameterSource();
//        List<String> whereConditions = new ArrayList<>();
//
//        int paramIndex = 0;
//        for (Map.Entry<String, Object> entry : data.entrySet()) {
//            String key = entry.getKey();
//            Object value = entry.getValue();
//
//            if (!isMetadataField(key) && value != null) {
//                String paramName = "p" + paramIndex++;
//                whereConditions.add(key + " = :" + paramName);
//                params.addValue(paramName, value);
//            }
//        }
//
//        if (!whereConditions.isEmpty()) {
//            queryBuilder.append(" WHERE ").append(String.join(" AND ", whereConditions));
//        }
//
//        if (payload.containsKey("limit")) {
//            queryBuilder.append(" LIMIT ").append(payload.get("limit"));
//        }
//
//        if (payload.containsKey("offset")) {
//            queryBuilder.append(" OFFSET ").append(payload.get("offset"));
//        }
//
//        if (payload.containsKey("order_by")) {
//            queryBuilder.append(" ORDER BY ").append(payload.get("order_by"));
//            if (payload.containsKey("order_direction")) {
//                queryBuilder.append(" ").append(payload.get("order_direction"));
//            }
//        }
//
//        exchange.getIn().setBody(queryBuilder.toString());
//        exchange.setProperty("queryParams", params);
//        exchange.setProperty("tableName", tableName);
//    }
//
//    private void processDynamicUpdate(Exchange exchange) {
//        Map<String, Object> payload = exchange.getProperty("payload", Map.class);
//        String tableName = (String) payload.get("table");
//
//        if (tableName == null || tableName.trim().isEmpty()) {
//            throw new IllegalArgumentException("Table name is required for update");
//        }
//
//        Map<String, Object> data = extractDataFromPayload(payload);
//        Map<String, Object> whereClause = new HashMap<>();
//        Map<String, Object> updateData = new HashMap<>();
//
//        if (payload.containsKey("where") && payload.get("where") instanceof Map) {
//            whereClause.putAll((Map<String, Object>) payload.get("where"));
//            for (Map.Entry<String, Object> entry : data.entrySet()) {
//                if (!entry.getKey().equals("where")) {
//                    updateData.put(entry.getKey(), entry.getValue());
//                }
//            }
//        } else {
//            for (Map.Entry<String, Object> entry : data.entrySet()) {
//                String key = entry.getKey().toLowerCase();
//                if (key.endsWith("id") || key.endsWith("_id")) {
//                    whereClause.put(entry.getKey(), entry.getValue());
//                } else {
//                    updateData.put(entry.getKey(), entry.getValue());
//                }
//            }
//        }
//
//        if (whereClause.isEmpty()) {
//            throw new IllegalArgumentException("WHERE clause is required");
//        }
//
//        if (updateData.isEmpty()) {
//            throw new IllegalArgumentException("No fields to update");
//        }
//
//        StringBuilder queryBuilder = new StringBuilder("UPDATE " + tableName.toUpperCase() + " SET ");
//        MapSqlParameterSource params = new MapSqlParameterSource();
//
//        List<String> setClauses = new ArrayList<>();
//        int paramIndex = 0;
//        for (Map.Entry<String, Object> entry : updateData.entrySet()) {
//            String paramName = "set_" + paramIndex++;
//            setClauses.add(entry.getKey() + " = :" + paramName);
//            params.addValue(paramName, processValueForDatabase(entry.getValue()));
//        }
//        queryBuilder.append(String.join(", ", setClauses));
//
//        queryBuilder.append(" WHERE ");
//        List<String> whereConditions = new ArrayList<>();
//        for (Map.Entry<String, Object> entry : whereClause.entrySet()) {
//            String paramName = "where_" + paramIndex++;
//            whereConditions.add(entry.getKey() + " = :" + paramName);
//            params.addValue(paramName, entry.getValue());
//        }
//        queryBuilder.append(String.join(" AND ", whereConditions));
//
//        exchange.getIn().setBody(queryBuilder.toString());
//        exchange.setProperty("queryParams", params);
//        exchange.setProperty("tableName", tableName);
//        exchange.setProperty("updatedFields", updateData.keySet());
//    }
//
//    private void processDynamicDelete(Exchange exchange) {
//        Map<String, Object> payload = exchange.getProperty("payload", Map.class);
//        String tableName = (String) payload.get("table");
//
//        if (tableName == null || tableName.trim().isEmpty()) {
//            throw new IllegalArgumentException("Table name is required for delete");
//        }
//
//        Map<String, Object> whereClause = new HashMap<>();
//        if (payload.containsKey("where") && payload.get("where") instanceof Map) {
//            whereClause.putAll((Map<String, Object>) payload.get("where"));
//        } else {
//            Map<String, Object> data = extractDataFromPayload(payload);
//            whereClause.putAll(data);
//        }
//
//        if (whereClause.isEmpty()) {
//            throw new IllegalArgumentException("WHERE clause is required");
//        }
//
//        StringBuilder queryBuilder = new StringBuilder("DELETE FROM " + tableName.toUpperCase() + " WHERE ");
//        MapSqlParameterSource params = new MapSqlParameterSource();
//
//        List<String> whereConditions = new ArrayList<>();
//        int paramIndex = 0;
//        for (Map.Entry<String, Object> entry : whereClause.entrySet()) {
//            String paramName = "p" + paramIndex++;
//            whereConditions.add(entry.getKey() + " = :" + paramName);
//            params.addValue(paramName, entry.getValue());
//        }
//        queryBuilder.append(String.join(" AND ", whereConditions));
//
//        exchange.getIn().setBody(queryBuilder.toString());
//        exchange.setProperty("queryParams", params);
//        exchange.setProperty("tableName", tableName);
//    }
//
//    private void buildCreateResponse(Exchange exchange) {
//        if (exchange.getProperty("isShipmentCreate", Boolean.class)) {
//            Map<String, Object> generatedData = exchange.getProperty("generatedData", Map.class);
//            exchange.getIn().setBody(Map.of(
//                    "status", "success",
//                    "message", "Shipment created successfully with SLA rules",
//                    "data_inserted", generatedData
//            ));
//        } else if (exchange.getProperty("isExtractedJsonCreate", Boolean.class)) {
//            Map<String, Object> extractedJsonData = exchange.getProperty("extractedJsonData", Map.class);
//            String tableName = exchange.getProperty("tableName", String.class);
//
//            exchange.getIn().setBody(Map.of(
//                    "status", "success",
//                    "message", "Order created successfully from extracted JSON",
//                    "table", tableName,
//                    "data_inserted", extractedJsonData
//            ));
//        } else {
//            String tableName = exchange.getProperty("tableName", String.class);
//            List<String> insertedColumns = exchange.getProperty("insertedColumns", List.class);
//
//            exchange.getIn().setBody(Map.of(
//                    "status", "success",
//                    "message", "Record created successfully",
//                    "table", tableName,
//                    "inserted_columns", insertedColumns
//            ));
//        }
//    }
//
//    private void buildReadResponse(Exchange exchange) {
//        Object result = exchange.getIn().getBody();
//        String tableName = exchange.getProperty("tableName", String.class);
//
//        // Parse JSON strings back to objects for better readability
//        if (result instanceof List) {
//            List<Map<String, Object>> parsedResult = new ArrayList<>();
//            for (Object item : (List<?>) result) {
//                if (item instanceof Map) {
//                    Map<String, Object> itemMap = (Map<String, Object>) item;
//                    Map<String, Object> parsedItem = new HashMap<>();
//
//                    for (Map.Entry<String, Object> entry : itemMap.entrySet()) {
//                        String key = entry.getKey();
//                        Object value = entry.getValue();
//
//                        // Check if the value is a JSON string that needs parsing
//                        if (value instanceof String && ((String) value).trim().startsWith("{")) {
//                            try {
//                                parsedItem.put(key, objectMapper.readValue((String) value,
//                                        new TypeReference<Map<String, Object>>() {}));
//                            } catch (Exception e) {
//                                parsedItem.put(key, value);
//                            }
//                        } else if (value instanceof String && ((String) value).trim().startsWith("[")) {
//                            try {
//                                parsedItem.put(key, objectMapper.readValue((String) value,
//                                        new TypeReference<List<Object>>() {}));
//                            } catch (Exception e) {
//                                parsedItem.put(key, value);
//                            }
//                        } else {
//                            parsedItem.put(key, value);
//                        }
//                    }
//                    parsedResult.add(parsedItem);
//                } else {
//                    parsedResult.add(Map.of("data", item));
//                }
//            }
//            result = parsedResult;
//        }
//
//        exchange.getIn().setBody(Map.of(
//                "status", "success",
//                "table", tableName,
//                "data", result,
//                "count", result instanceof List ? ((List<?>) result).size() : 0
//        ));
//    }
//
//    private void buildUpdateResponse(Exchange exchange) {
//        String tableName = exchange.getProperty("tableName", String.class);
//        Set<String> updatedFields = exchange.getProperty("updatedFields", Set.class);
//
//        exchange.getIn().setBody(Map.of(
//                "status", "success",
//                "message", "Record updated successfully",
//                "table", tableName,
//                "updated_fields", updatedFields
//        ));
//    }
//
//    private void buildDeleteResponse(Exchange exchange) {
//        String tableName = exchange.getProperty("tableName", String.class);
//
//        exchange.getIn().setBody(Map.of(
//                "status", "success",
//                "message", "Record(s) deleted successfully",
//                "table", tableName
//        ));
//    }
//
//    private void executeSimpleQuery(Exchange exchange) throws Exception {
//        String url = exchange.getProperty("url", String.class);
//        String username = exchange.getProperty("username", String.class);
//        String password = exchange.getProperty("password", String.class);
//        String query = exchange.getIn().getBody(String.class);
//
//        HikariDataSource dataSource = createDataSource(url, username, password);
//        JdbcTemplate jdbcTemplate = new JdbcTemplate(dataSource);
//
//        try {
//            if (query.trim().toUpperCase().startsWith("SELECT")) {
//                List<Map<String, Object>> result = jdbcTemplate.queryForList(query);
//                exchange.getIn().setBody(result);
//            } else {
//                int rowsAffected = jdbcTemplate.update(query);
//                exchange.getIn().setBody(rowsAffected);
//            }
//        } finally {
//            dataSource.close();
//        }
//    }
//
//    private void executeDynamicQuery(Exchange exchange) throws Exception {
//        String url = exchange.getProperty("url", String.class);
//        String username = exchange.getProperty("username", String.class);
//        String password = exchange.getProperty("password", String.class);
//        String query = exchange.getIn().getBody(String.class);
//        MapSqlParameterSource params = exchange.getProperty("queryParams", MapSqlParameterSource.class);
//
//        HikariDataSource dataSource = createDataSource(url, username, password);
//
//        try {
//            NamedParameterJdbcTemplate jdbcTemplate = new NamedParameterJdbcTemplate(dataSource);
//
//            if (query.trim().toUpperCase().startsWith("SELECT")) {
//                List<Map<String, Object>> result = jdbcTemplate.queryForList(query, params);
//                exchange.getIn().setBody(result);
//            } else {
//                int rowsAffected = jdbcTemplate.update(query, params);
//                exchange.getIn().setBody(rowsAffected);
//            }
//        } finally {
//            dataSource.close();
//        }
//    }
//
//    private Map<String, Object> extractDataFromPayload(Map<String, Object> payload) {
//        Map<String, Object> data = new HashMap<>();
//
//        for (Map.Entry<String, Object> entry : payload.entrySet()) {
//            String key = entry.getKey();
//            if (!isMetadataField(key) && entry.getValue() != null) {
//                data.put(key, entry.getValue());
//            }
//        }
//
//        return data;
//    }
//
//    private boolean isMetadataField(String fieldName) {
//        String lowerField = fieldName.toLowerCase();
//        return lowerField.equals("object") ||
//                lowerField.equals("type") ||
//                lowerField.equals("table") ||
//                lowerField.equals("url") ||
//                lowerField.equals("username") ||
//                lowerField.equals("password") ||
//                lowerField.equals("where") ||
//                lowerField.equals("limit") ||
//                lowerField.equals("offset") ||
//                lowerField.equals("order_by") ||
//                lowerField.equals("order_direction") ||
//                lowerField.equals("operation") ||
//                lowerField.equals("extracted_json") ||
//                lowerField.equals("SUMMARY");
//    }
//
//    private Object processValueForDatabase(Object value) {
//        if (value == null) {
//            return null;
//        }
//
//        if (value instanceof Map || value instanceof List) {
//            try {
//                return objectMapper.writeValueAsString(value);
//            } catch (Exception e) {
//                throw new RuntimeException("Failed to serialize object to JSON", e);
//            }
//        }
//
//        return value;
//    }
//
//    private HikariDataSource createDataSource(String url, String username, String password) {
//        String jdbcUrl = constructJdbcUrl(url);
//
//        HikariDataSource ds = new HikariDataSource();
//        ds.setJdbcUrl(jdbcUrl);
//        ds.setUsername(username);
//        ds.setPassword(password);
//        ds.setDriverClassName("com.sap.db.jdbc.Driver");
//        ds.setMaximumPoolSize(3);
//        ds.setMinimumIdle(1);
//        ds.setConnectionTimeout(30000);
//        ds.setIdleTimeout(30000);
//        ds.setMaxLifetime(60000);
//        ds.setAutoCommit(true);
//
//        return ds;
//    }
//
//    private String constructJdbcUrl(String url) {
//        if (url == null || url.trim().isEmpty()) {
//            throw new IllegalArgumentException("URL cannot be null or empty");
//        }
//
//        url = url.trim();
//
//        if (url.startsWith("jdbc:")) {
//            url = url.substring(5);
//        }
//
//        if (url.startsWith("sap://")) {
//            url = url.substring(6);
//        }
//        return String.format("jdbc:sap://%s/?encrypt=true&validateCertificate=false", url);
//    }
//}

//Above is the current Working saphana code in autox

//Below is the changed working code in saphana for the autox with s3_url and extraction_json

//package com.example.AutoX.Saphana.route;
//import org.apache.camel.Exchange;
//import org.apache.camel.builder.RouteBuilder;
//import org.springframework.jdbc.core.JdbcTemplate;
//import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
//import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
//import org.springframework.stereotype.Component;
//import java.util.*;
//import java.util.concurrent.ThreadLocalRandom;
//import com.fasterxml.jackson.databind.ObjectMapper;
//import com.fasterxml.jackson.core.type.TypeReference;
//import com.zaxxer.hikari.HikariDataSource;
//
//@Component
//public class SapHanaRouteBuilder extends RouteBuilder {
//
//    private static final List<Map<String, Object>> SHIPMENT_MOCK_DATA = Arrays.asList(
//            Map.of("urgency_level", "High", "sla_hours", 48),
//            Map.of("urgency_level", "Medium", "sla_hours", 72),
//            Map.of("urgency_level", "Low", "sla_hours", 96)
//    );
//
//    private final ObjectMapper objectMapper = new ObjectMapper();
//
//    @Override
//    public void configure() throws Exception {
//
//        from("direct:handleSapHana")
//                .log("Processing SAP HANA request: ${body}")
//                .process(exchange -> {
//                    Map<String, Object> request = exchange.getIn().getBody(Map.class);
//
//                    if (request == null || request.isEmpty()) {
//                        throw new IllegalArgumentException("Request cannot be null or empty");
//                    }
//
//                    Map<String, Object> payload;
//                    if (request.containsKey("type") && request.containsKey("payload")) {
//                        payload = (Map<String, Object>) request.get("payload");
//                    } else {
//                        payload = request;
//                    }
//
//                    if (payload == null || payload.isEmpty()) {
//                        throw new IllegalArgumentException("Payload data is missing");
//                    }
//
//                    String url = (String) payload.get("url");
//                    String username = (String) payload.get("username");
//                    String password = (String) payload.get("password");
//                    String operation = (String) payload.get("object");
//
//                    if (url == null) {
//                        url = exchange.getIn().getHeader("url", String.class);
//                    }
//                    if (username == null) {
//                        username = exchange.getIn().getHeader("username", String.class);
//                    }
//                    if (password == null) {
//                        password = exchange.getIn().getHeader("password", String.class);
//                    }
//
//                    if (url == null || username == null || password == null) {
//                        throw new IllegalArgumentException("Missing required configuration (url, username, password)");
//                    }
//
//                    if (operation == null) {
//                        throw new IllegalArgumentException("Operation (object) is required in payload");
//                    }
//
//                    Map<String, Object> extractedJson = null;
//                    if (payload.containsKey("value") && payload.get("value") instanceof Map) {
//                        Map<String, Object> valueMap = (Map<String, Object>) payload.get("value");
//                        extractedJson = (Map<String, Object>) valueMap.get("extracted_json");
//                    }
//                    exchange.setProperty("url", url);
//                    exchange.setProperty("username", username);
//                    exchange.setProperty("password", password);
//                    exchange.setProperty("operation", operation.toLowerCase());
//                    exchange.setProperty("payload", payload);
//                    exchange.setProperty("extractedJson", extractedJson);
//                })
//                .choice()
//                .when(simple("${exchangeProperty.operation} == 'create'"))
//                .to("direct:handleCreate")
//                .when(simple("${exchangeProperty.operation} == 'read'"))
//                .to("direct:handleRead")
//                .when(simple("${exchangeProperty.operation} == 'update'"))
//                .to("direct:handleUpdate")
//                .when(simple("${exchangeProperty.operation} == 'delete'"))
//                .to("direct:handleDelete")
//                .otherwise()
//                .throwException(new IllegalArgumentException("Unsupported operation: ${exchangeProperty.operation}"))
//                .end()
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200));
//
//        from("direct:handleCreate")
//                .process(exchange -> {
//                    Map<String, Object> payload = exchange.getProperty("payload", Map.class);
//                    Map<String, Object> extractedJson = exchange.getProperty("extractedJson", Map.class);
//
//                    String tableName = (String) payload.get("table");
//                    boolean isShipment = "SHIPMENTS".equalsIgnoreCase(tableName);
//
//                    if (isShipment) {
//                        processShipmentCreate(exchange, payload);
//                    } else if (extractedJson != null && !extractedJson.isEmpty()) {
//                        processExtractedJsonCreate(exchange, payload, extractedJson);
//                    } else {
//                        processDynamicCreate(exchange, payload);
//                    }
//                })
//                .choice()
//                .when(simple("${exchangeProperty.isShipmentCreate} == true"))
//                .to("direct:executeSimpleQuery")
//                .when(simple("${exchangeProperty.isExtractedJsonCreate} == true"))
//                .to("direct:executeDynamicQuery")
//                .otherwise()
//                .to("direct:executeDynamicQuery")
//                .end()
//                .process(this::buildCreateResponse);
//
//        from("direct:handleRead")
//                .process(this::processDynamicRead)
//                .to("direct:executeDynamicQuery")
//                .process(this::buildReadResponse);
//
//        from("direct:handleUpdate")
//                .process(this::processDynamicUpdate)
//                .to("direct:executeDynamicQuery")
//                .process(this::buildUpdateResponse);
//
//        from("direct:handleDelete")
//                .process(this::processDynamicDelete)
//                .to("direct:executeDynamicQuery")
//                .process(this::buildDeleteResponse);
//
//        from("direct:executeSimpleQuery")
//                .process(this::executeSimpleQuery);
//
//        from("direct:executeDynamicQuery")
//                .process(this::executeDynamicQuery);
//    }
//
//    private void processShipmentCreate(Exchange exchange, Map<String, Object> payload) {
//        String shipmentId = (String) payload.get("shipmentId");
//        if (shipmentId == null || shipmentId.trim().isEmpty()) {
//            throw new IllegalArgumentException("ShipmentID is required");
//        }
//
//        Map<String, Object> randomMockData = SHIPMENT_MOCK_DATA.get(
//                ThreadLocalRandom.current().nextInt(SHIPMENT_MOCK_DATA.size())
//        );
//
//        String urgencyLevel = (String) randomMockData.get("urgency_level");
//        Integer slaHours = (Integer) randomMockData.get("sla_hours");
//
//        String query = String.format(
//                "INSERT INTO SHIPMENTS (ShipmentID, urgency_level, sla_hours) VALUES ('%s', '%s', %d)",
//                shipmentId, urgencyLevel, slaHours
//        );
//
//        exchange.getIn().setBody(query);
//        exchange.setProperty("generatedData", Map.of(
//                "ShipmentID", shipmentId,
//                "urgency_level", urgencyLevel,
//                "sla_hours", slaHours
//        ));
//        exchange.setProperty("isShipmentCreate", true);
//    }
//
//    // ===================== CHANGE 1 =====================
//    // Updated processExtractedJsonCreate to also capture s3_url from value
//    // and store the full extracted_json as NCLOB
//    private void processExtractedJsonCreate(Exchange exchange, Map<String, Object> payload, Map<String, Object> extractedJson) {
//        String tableName = (String) payload.get("table");
//        if (tableName == null || tableName.trim().isEmpty()) {
//            throw new IllegalArgumentException("Table name is required");
//        }
//
//        Map<String, Object> mappedData = mapExtractedJsonToTable(extractedJson, tableName);
//
//        // ===== NEW: get s3_url from value object =====
//        if (payload.containsKey("value") && payload.get("value") instanceof Map) {
//            Map<String, Object> valueMap = (Map<String, Object>) payload.get("value");
//            if (valueMap.containsKey("s3_url")) {
//                mappedData.put("s3_url", valueMap.get("s3_url"));
//            }
//        }
//
//        // ===== NEW: store full extracted_json as JSON string =====
//        try {
//            mappedData.put("extracted_json", objectMapper.writeValueAsString(extractedJson));
//        } catch (Exception e) {
//            throw new RuntimeException("Failed to serialize extracted_json", e);
//        }
//        // ===== END NEW =====
//
//        StringBuilder queryBuilder = new StringBuilder("INSERT INTO " + tableName.toUpperCase() + " (");
//        StringBuilder valuesBuilder = new StringBuilder(" VALUES (");
//        MapSqlParameterSource params = new MapSqlParameterSource();
//        List<String> insertedColumns = new ArrayList<>();
//
//        int paramIndex = 0;
//        for (Map.Entry<String, Object> entry : mappedData.entrySet()) {
//            String column = entry.getKey();
//            Object value = entry.getValue();
//
//            if (value != null) {
//                insertedColumns.add(column);
//                queryBuilder.append(column).append(", ");
//
//                String paramName = "p" + paramIndex++;
//                valuesBuilder.append(":").append(paramName).append(", ");
//                params.addValue(paramName, processValueForDatabase(value));
//            }
//        }
//
//        if (insertedColumns.isEmpty()) {
//            throw new IllegalArgumentException("No data to insert");
//        }
//
//        queryBuilder.delete(queryBuilder.length() - 2, queryBuilder.length()).append(")");
//        valuesBuilder.delete(valuesBuilder.length() - 2, valuesBuilder.length()).append(")");
//
//        String query = queryBuilder.toString() + valuesBuilder.toString();
//
//        exchange.getIn().setBody(query);
//        exchange.setProperty("queryParams", params);
//        exchange.setProperty("tableName", tableName);
//        exchange.setProperty("insertedColumns", insertedColumns);
//        exchange.setProperty("isShipmentCreate", false);
//        exchange.setProperty("isExtractedJsonCreate", true);
//        exchange.setProperty("extractedJsonData", mappedData);
//    }
//
//    // ===================== CHANGE 2 =====================
//    // Updated mapExtractedJsonToTable to better detect po_number from keys
//    // like "PO Number", "P.O. Number" etc.
//    private Map<String, Object> mapExtractedJsonToTable(Map<String, Object> extractedJson, String tableName) {
//        Map<String, Object> mappedData = new HashMap<>();
//
//        if ("ORDERS_NEW".equalsIgnoreCase(tableName) || "ORDERS".equalsIgnoreCase(tableName)) {
//
//            // ===== CHANGED: improved po_number detection =====
//            if (extractedJson.containsKey("po_number")) {
//                mappedData.put("po_number", extractedJson.get("po_number"));
//            } else {
//                // Handles "PO Number", "P.O. Number", "po number" etc.
//                for (String key : extractedJson.keySet()) {
//                    String normalizedKey = key.toLowerCase().replace(".", "").replace(" ", "").replace("_", "");
//                    if (normalizedKey.equals("ponumber") || normalizedKey.contains("ponumber")) {
//                        mappedData.put("po_number", extractedJson.get(key));
//                        break;
//                    }
//                }
//                // fallback — any key containing "number" or "id"
//                if (!mappedData.containsKey("po_number")) {
//                    for (String key : extractedJson.keySet()) {
//                        if (key.toLowerCase().contains("number") || key.toLowerCase().contains("id")) {
//                            mappedData.put("po_number", extractedJson.get(key));
//                            break;
//                        }
//                    }
//                }
//            }
//            // ===== END CHANGED =====
//
//            try {
//                if (extractedJson.containsKey("invoice_metadata")) {
//                    mappedData.put("invoice_metadata",
//                            objectMapper.writeValueAsString(extractedJson.get("invoice_metadata")));
//                }
//
//                if (extractedJson.containsKey("buyer")) {
//                    mappedData.put("buyer",
//                            objectMapper.writeValueAsString(extractedJson.get("buyer")));
//                }
//
//                if (extractedJson.containsKey("supplier")) {
//                    mappedData.put("supplier",
//                            objectMapper.writeValueAsString(extractedJson.get("supplier")));
//                }
//
//                if (extractedJson.containsKey("items")) {
//                    mappedData.put("items",
//                            objectMapper.writeValueAsString(extractedJson.get("items")));
//                }
//
//            } catch (Exception e) {
//                throw new RuntimeException("Failed to serialize JSON objects", e);
//            }
//        } else {
//            for (Map.Entry<String, Object> entry : extractedJson.entrySet()) {
//                String key = entry.getKey();
//                Object value = entry.getValue();
//
//                if (value instanceof Map || value instanceof List) {
//                    try {
//                        mappedData.put(key, objectMapper.writeValueAsString(value));
//                    } catch (Exception e) {
//                        mappedData.put(key, value.toString());
//                    }
//                } else {
//                    mappedData.put(key, value);
//                }
//            }
//        }
//
//        return mappedData;
//    }
//
//    private void processDynamicCreate(Exchange exchange, Map<String, Object> payload) {
//        String tableName = (String) payload.get("table");
//        if (tableName == null || tableName.trim().isEmpty()) {
//            throw new IllegalArgumentException("Table name is required");
//        }
//
//        Map<String, Object> data = extractDataFromPayload(payload);
//        if (data.isEmpty()) {
//            throw new IllegalArgumentException("Data is required");
//        }
//
//        StringBuilder queryBuilder = new StringBuilder("INSERT INTO " + tableName.toUpperCase() + " (");
//        StringBuilder valuesBuilder = new StringBuilder(" VALUES (");
//        MapSqlParameterSource params = new MapSqlParameterSource();
//        List<String> insertedColumns = new ArrayList<>();
//
//        int paramIndex = 0;
//        for (Map.Entry<String, Object> entry : data.entrySet()) {
//            String column = entry.getKey();
//            Object value = entry.getValue();
//
//            if (value != null) {
//                insertedColumns.add(column);
//                queryBuilder.append(column).append(", ");
//
//                String paramName = "p" + paramIndex++;
//                valuesBuilder.append(":").append(paramName).append(", ");
//                params.addValue(paramName, processValueForDatabase(value));
//            }
//        }
//
//        if (insertedColumns.isEmpty()) {
//            throw new IllegalArgumentException("No data to insert");
//        }
//
//        queryBuilder.delete(queryBuilder.length() - 2, queryBuilder.length()).append(")");
//        valuesBuilder.delete(valuesBuilder.length() - 2, valuesBuilder.length()).append(")");
//
//        String query = queryBuilder.toString() + valuesBuilder.toString();
//
//        exchange.getIn().setBody(query);
//        exchange.setProperty("queryParams", params);
//        exchange.setProperty("tableName", tableName);
//        exchange.setProperty("insertedColumns", insertedColumns);
//        exchange.setProperty("isShipmentCreate", false);
//        exchange.setProperty("isExtractedJsonCreate", false);
//    }
//
//    private void processDynamicRead(Exchange exchange) {
//        Map<String, Object> payload = exchange.getProperty("payload", Map.class);
//        String tableName = (String) payload.get("table");
//
//        if (tableName == null || tableName.trim().isEmpty()) {
//            throw new IllegalArgumentException("Table name is required for read");
//        }
//
//        Map<String, Object> data = extractDataFromPayload(payload);
//        StringBuilder queryBuilder = new StringBuilder("SELECT * FROM " + tableName.toUpperCase());
//        MapSqlParameterSource params = new MapSqlParameterSource();
//        List<String> whereConditions = new ArrayList<>();
//
//        int paramIndex = 0;
//        for (Map.Entry<String, Object> entry : data.entrySet()) {
//            String key = entry.getKey();
//            Object value = entry.getValue();
//
//            if (!isMetadataField(key) && value != null) {
//                String paramName = "p" + paramIndex++;
//                whereConditions.add(key + " = :" + paramName);
//                params.addValue(paramName, value);
//            }
//        }
//
//        if (!whereConditions.isEmpty()) {
//            queryBuilder.append(" WHERE ").append(String.join(" AND ", whereConditions));
//        }
//
//        if (payload.containsKey("limit")) {
//            queryBuilder.append(" LIMIT ").append(payload.get("limit"));
//        }
//
//        if (payload.containsKey("offset")) {
//            queryBuilder.append(" OFFSET ").append(payload.get("offset"));
//        }
//
//        if (payload.containsKey("order_by")) {
//            queryBuilder.append(" ORDER BY ").append(payload.get("order_by"));
//            if (payload.containsKey("order_direction")) {
//                queryBuilder.append(" ").append(payload.get("order_direction"));
//            }
//        }
//
//        exchange.getIn().setBody(queryBuilder.toString());
//        exchange.setProperty("queryParams", params);
//        exchange.setProperty("tableName", tableName);
//    }
//
//    private void processDynamicUpdate(Exchange exchange) {
//        Map<String, Object> payload = exchange.getProperty("payload", Map.class);
//        String tableName = (String) payload.get("table");
//
//        if (tableName == null || tableName.trim().isEmpty()) {
//            throw new IllegalArgumentException("Table name is required for update");
//        }
//
//        Map<String, Object> data = extractDataFromPayload(payload);
//        Map<String, Object> whereClause = new HashMap<>();
//        Map<String, Object> updateData = new HashMap<>();
//
//        if (payload.containsKey("where") && payload.get("where") instanceof Map) {
//            whereClause.putAll((Map<String, Object>) payload.get("where"));
//            for (Map.Entry<String, Object> entry : data.entrySet()) {
//                if (!entry.getKey().equals("where")) {
//                    updateData.put(entry.getKey(), entry.getValue());
//                }
//            }
//        } else {
//            for (Map.Entry<String, Object> entry : data.entrySet()) {
//                String key = entry.getKey().toLowerCase();
//                if (key.endsWith("id") || key.endsWith("_id")) {
//                    whereClause.put(entry.getKey(), entry.getValue());
//                } else {
//                    updateData.put(entry.getKey(), entry.getValue());
//                }
//            }
//        }
//
//        if (whereClause.isEmpty()) {
//            throw new IllegalArgumentException("WHERE clause is required");
//        }
//
//        if (updateData.isEmpty()) {
//            throw new IllegalArgumentException("No fields to update");
//        }
//
//        StringBuilder queryBuilder = new StringBuilder("UPDATE " + tableName.toUpperCase() + " SET ");
//        MapSqlParameterSource params = new MapSqlParameterSource();
//
//        List<String> setClauses = new ArrayList<>();
//        int paramIndex = 0;
//        for (Map.Entry<String, Object> entry : updateData.entrySet()) {
//            String paramName = "set_" + paramIndex++;
//            setClauses.add(entry.getKey() + " = :" + paramName);
//            params.addValue(paramName, processValueForDatabase(entry.getValue()));
//        }
//        queryBuilder.append(String.join(", ", setClauses));
//
//        queryBuilder.append(" WHERE ");
//        List<String> whereConditions = new ArrayList<>();
//        for (Map.Entry<String, Object> entry : whereClause.entrySet()) {
//            String paramName = "where_" + paramIndex++;
//            whereConditions.add(entry.getKey() + " = :" + paramName);
//            params.addValue(paramName, entry.getValue());
//        }
//        queryBuilder.append(String.join(" AND ", whereConditions));
//
//        exchange.getIn().setBody(queryBuilder.toString());
//        exchange.setProperty("queryParams", params);
//        exchange.setProperty("tableName", tableName);
//        exchange.setProperty("updatedFields", updateData.keySet());
//    }
//
//    private void processDynamicDelete(Exchange exchange) {
//        Map<String, Object> payload = exchange.getProperty("payload", Map.class);
//        String tableName = (String) payload.get("table");
//
//        if (tableName == null || tableName.trim().isEmpty()) {
//            throw new IllegalArgumentException("Table name is required for delete");
//        }
//
//        Map<String, Object> whereClause = new HashMap<>();
//        if (payload.containsKey("where") && payload.get("where") instanceof Map) {
//            whereClause.putAll((Map<String, Object>) payload.get("where"));
//        } else {
//            Map<String, Object> data = extractDataFromPayload(payload);
//            whereClause.putAll(data);
//        }
//
//        if (whereClause.isEmpty()) {
//            throw new IllegalArgumentException("WHERE clause is required");
//        }
//
//        StringBuilder queryBuilder = new StringBuilder("DELETE FROM " + tableName.toUpperCase() + " WHERE ");
//        MapSqlParameterSource params = new MapSqlParameterSource();
//
//        List<String> whereConditions = new ArrayList<>();
//        int paramIndex = 0;
//        for (Map.Entry<String, Object> entry : whereClause.entrySet()) {
//            String paramName = "p" + paramIndex++;
//            whereConditions.add(entry.getKey() + " = :" + paramName);
//            params.addValue(paramName, entry.getValue());
//        }
//        queryBuilder.append(String.join(" AND ", whereConditions));
//
//        exchange.getIn().setBody(queryBuilder.toString());
//        exchange.setProperty("queryParams", params);
//        exchange.setProperty("tableName", tableName);
//    }
//
//    private void buildCreateResponse(Exchange exchange) {
//        if (exchange.getProperty("isShipmentCreate", Boolean.class)) {
//            Map<String, Object> generatedData = exchange.getProperty("generatedData", Map.class);
//            exchange.getIn().setBody(Map.of(
//                    "status", "success",
//                    "message", "Shipment created successfully with SLA rules",
//                    "data_inserted", generatedData
//            ));
//        } else if (exchange.getProperty("isExtractedJsonCreate", Boolean.class)) {
//            Map<String, Object> extractedJsonData = exchange.getProperty("extractedJsonData", Map.class);
//            String tableName = exchange.getProperty("tableName", String.class);
//
//            exchange.getIn().setBody(Map.of(
//                    "status", "success",
//                    "message", "Order created successfully from extracted JSON",
//                    "table", tableName,
//                    "data_inserted", extractedJsonData
//            ));
//        } else {
//            String tableName = exchange.getProperty("tableName", String.class);
//            List<String> insertedColumns = exchange.getProperty("insertedColumns", List.class);
//
//            exchange.getIn().setBody(Map.of(
//                    "status", "success",
//                    "message", "Record created successfully",
//                    "table", tableName,
//                    "inserted_columns", insertedColumns
//            ));
//        }
//    }
//
//    private void buildReadResponse(Exchange exchange) {
//        Object result = exchange.getIn().getBody();
//        String tableName = exchange.getProperty("tableName", String.class);
//
//        if (result instanceof List) {
//            List<Map<String, Object>> parsedResult = new ArrayList<>();
//            for (Object item : (List<?>) result) {
//                if (item instanceof Map) {
//                    Map<String, Object> itemMap = (Map<String, Object>) item;
//                    Map<String, Object> parsedItem = new HashMap<>();
//
//                    for (Map.Entry<String, Object> entry : itemMap.entrySet()) {
//                        String key = entry.getKey();
//                        Object value = entry.getValue();
//
//                        if (value instanceof String && ((String) value).trim().startsWith("{")) {
//                            try {
//                                parsedItem.put(key, objectMapper.readValue((String) value,
//                                        new TypeReference<Map<String, Object>>() {}));
//                            } catch (Exception e) {
//                                parsedItem.put(key, value);
//                            }
//                        } else if (value instanceof String && ((String) value).trim().startsWith("[")) {
//                            try {
//                                parsedItem.put(key, objectMapper.readValue((String) value,
//                                        new TypeReference<List<Object>>() {}));
//                            } catch (Exception e) {
//                                parsedItem.put(key, value);
//                            }
//                        } else {
//                            parsedItem.put(key, value);
//                        }
//                    }
//                    parsedResult.add(parsedItem);
//                } else {
//                    parsedResult.add(Map.of("data", item));
//                }
//            }
//            result = parsedResult;
//        }
//
//        exchange.getIn().setBody(Map.of(
//                "status", "success",
//                "table", tableName,
//                "data", result,
//                "count", result instanceof List ? ((List<?>) result).size() : 0
//        ));
//    }
//
//    private void buildUpdateResponse(Exchange exchange) {
//        String tableName = exchange.getProperty("tableName", String.class);
//        Set<String> updatedFields = exchange.getProperty("updatedFields", Set.class);
//
//        exchange.getIn().setBody(Map.of(
//                "status", "success",
//                "message", "Record updated successfully",
//                "table", tableName,
//                "updated_fields", updatedFields
//        ));
//    }
//
//    private void buildDeleteResponse(Exchange exchange) {
//        String tableName = exchange.getProperty("tableName", String.class);
//
//        exchange.getIn().setBody(Map.of(
//                "status", "success",
//                "message", "Record(s) deleted successfully",
//                "table", tableName
//        ));
//    }
//
//    private void executeSimpleQuery(Exchange exchange) throws Exception {
//        String url = exchange.getProperty("url", String.class);
//        String username = exchange.getProperty("username", String.class);
//        String password = exchange.getProperty("password", String.class);
//        String query = exchange.getIn().getBody(String.class);
//
//        HikariDataSource dataSource = createDataSource(url, username, password);
//        JdbcTemplate jdbcTemplate = new JdbcTemplate(dataSource);
//
//        try {
//            if (query.trim().toUpperCase().startsWith("SELECT")) {
//                List<Map<String, Object>> result = jdbcTemplate.queryForList(query);
//                exchange.getIn().setBody(result);
//            } else {
//                int rowsAffected = jdbcTemplate.update(query);
//                exchange.getIn().setBody(rowsAffected);
//            }
//        } finally {
//            dataSource.close();
//        }
//    }
//
//    private void executeDynamicQuery(Exchange exchange) throws Exception {
//        String url = exchange.getProperty("url", String.class);
//        String username = exchange.getProperty("username", String.class);
//        String password = exchange.getProperty("password", String.class);
//        String query = exchange.getIn().getBody(String.class);
//        MapSqlParameterSource params = exchange.getProperty("queryParams", MapSqlParameterSource.class);
//
//        HikariDataSource dataSource = createDataSource(url, username, password);
//
//        try {
//            NamedParameterJdbcTemplate jdbcTemplate = new NamedParameterJdbcTemplate(dataSource);
//
//            if (query.trim().toUpperCase().startsWith("SELECT")) {
//                List<Map<String, Object>> result = jdbcTemplate.queryForList(query, params);
//                exchange.getIn().setBody(result);
//            } else {
//                int rowsAffected = jdbcTemplate.update(query, params);
//                exchange.getIn().setBody(rowsAffected);
//            }
//        } finally {
//            dataSource.close();
//        }
//    }
//
//    private Map<String, Object> extractDataFromPayload(Map<String, Object> payload) {
//        Map<String, Object> data = new HashMap<>();
//
//        for (Map.Entry<String, Object> entry : payload.entrySet()) {
//            String key = entry.getKey();
//            if (!isMetadataField(key) && entry.getValue() != null) {
//                data.put(key, entry.getValue());
//            }
//        }
//
//        return data;
//    }
//
//    private boolean isMetadataField(String fieldName) {
//        String lowerField = fieldName.toLowerCase();
//        return lowerField.equals("object") ||
//                lowerField.equals("type") ||
//                lowerField.equals("table") ||
//                lowerField.equals("url") ||
//                lowerField.equals("username") ||
//                lowerField.equals("password") ||
//                lowerField.equals("where") ||
//                lowerField.equals("limit") ||
//                lowerField.equals("offset") ||
//                lowerField.equals("order_by") ||
//                lowerField.equals("order_direction") ||
//                lowerField.equals("operation") ||
//                lowerField.equals("extracted_json") ||
//                lowerField.equals("SUMMARY");
//    }
//
//    private Object processValueForDatabase(Object value) {
//        if (value == null) {
//            return null;
//        }
//
//        if (value instanceof Map || value instanceof List) {
//            try {
//                return objectMapper.writeValueAsString(value);
//            } catch (Exception e) {
//                throw new RuntimeException("Failed to serialize object to JSON", e);
//            }
//        }
//
//        return value;
//    }
//
//    private HikariDataSource createDataSource(String url, String username, String password) {
//        String jdbcUrl = constructJdbcUrl(url);
//
//        HikariDataSource ds = new HikariDataSource();
//        ds.setJdbcUrl(jdbcUrl);
//        ds.setUsername(username);
//        ds.setPassword(password);
//        ds.setDriverClassName("com.sap.db.jdbc.Driver");
//        ds.setMaximumPoolSize(3);
//        ds.setMinimumIdle(1);
//        ds.setConnectionTimeout(30000);
//        ds.setIdleTimeout(30000);
//        ds.setMaxLifetime(60000);
//        ds.setAutoCommit(true);
//
//        return ds;
//    }
//
//    private String constructJdbcUrl(String url) {
//        if (url == null || url.trim().isEmpty()) {
//            throw new IllegalArgumentException("URL cannot be null or empty");
//        }
//
//        url = url.trim();
//
//        if (url.startsWith("jdbc:")) {
//            url = url.substring(5);
//        }
//
//        if (url.startsWith("sap://")) {
//            url = url.substring(6);
//        }
//        return String.format("jdbc:sap://%s/?encrypt=true&validateCertificate=false", url);
//    }
//}
//



//
//package com.example.AutoX.Saphana.route;
//import org.apache.camel.Exchange;
//import org.apache.camel.builder.RouteBuilder;
//import org.springframework.jdbc.core.JdbcTemplate;
//import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
//import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
//import org.springframework.stereotype.Component;
//import java.util.*;
//import java.util.concurrent.ThreadLocalRandom;
//import com.fasterxml.jackson.databind.ObjectMapper;
//import com.fasterxml.jackson.core.type.TypeReference;
//import com.zaxxer.hikari.HikariDataSource;
//
//@Component
//public class SapHanaRouteBuilder extends RouteBuilder {
//
//    private static final List<Map<String, Object>> SHIPMENT_MOCK_DATA = Arrays.asList(
//            Map.of("urgency_level", "High", "sla_hours", 48),
//            Map.of("urgency_level", "Medium", "sla_hours", 72),
//            Map.of("urgency_level", "Low", "sla_hours", 96)
//    );
//
//    private final ObjectMapper objectMapper = new ObjectMapper();
//
//    @Override
//    public void configure() throws Exception {
//
//        from("direct:handleSapHana")
//                .log("Processing SAP HANA request: ${body}")
//                .process(exchange -> {
//                    Map<String, Object> request = exchange.getIn().getBody(Map.class);
//
//                    if (request == null || request.isEmpty()) {
//                        throw new IllegalArgumentException("Request cannot be null or empty");
//                    }
//
//                    Map<String, Object> payload;
//                    if (request.containsKey("type") && request.containsKey("payload")) {
//                        payload = (Map<String, Object>) request.get("payload");
//                    } else {
//                        payload = request;
//                    }
//
//                    if (payload == null || payload.isEmpty()) {
//                        throw new IllegalArgumentException("Payload data is missing");
//                    }
//
//                    String url = (String) payload.get("url");
//                    String username = (String) payload.get("username");
//                    String password = (String) payload.get("password");
//                    String operation = (String) payload.get("object");
//
//                    if (url == null) {
//                        url = exchange.getIn().getHeader("url", String.class);
//                    }
//                    if (username == null) {
//                        username = exchange.getIn().getHeader("username", String.class);
//                    }
//                    if (password == null) {
//                        password = exchange.getIn().getHeader("password", String.class);
//                    }
//
//                    if (url == null || username == null || password == null) {
//                        throw new IllegalArgumentException("Missing required configuration (url, username, password)");
//                    }
//
//                    if (operation == null) {
//                        throw new IllegalArgumentException("Operation (object) is required in payload");
//                    }
//
//                    Map<String, Object> extractedJson = null;
//                    if (payload.containsKey("value") && payload.get("value") instanceof Map) {
//                        Map<String, Object> valueMap = (Map<String, Object>) payload.get("value");
//                        extractedJson = (Map<String, Object>) valueMap.get("extracted_json");
//                    }
//
//                    exchange.setProperty("url", url);
//                    exchange.setProperty("username", username);
//                    exchange.setProperty("password", password);
//                    exchange.setProperty("operation", operation.toLowerCase());
//                    exchange.setProperty("payload", payload);
//                    exchange.setProperty("extractedJson", extractedJson);
//                })
//                .choice()
//                .when(simple("${exchangeProperty.operation} == 'create'"))
//                .to("direct:handleCreate")
//                .when(simple("${exchangeProperty.operation} == 'read'"))
//                .to("direct:handleRead")
//                .when(simple("${exchangeProperty.operation} == 'update'"))
//                .to("direct:handleUpdate")
//                .when(simple("${exchangeProperty.operation} == 'delete'"))
//                .to("direct:handleDelete")
//                .otherwise()
//                .throwException(new IllegalArgumentException("Unsupported operation: ${exchangeProperty.operation}"))
//                .end()
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200));
//
//        from("direct:handleCreate")
//                .process(exchange -> {
//                    Map<String, Object> payload = exchange.getProperty("payload", Map.class);
//                    Map<String, Object> extractedJson = exchange.getProperty("extractedJson", Map.class);
//
//                    String tableName = (String) payload.get("table");
//                    boolean isShipment = "SHIPMENTS".equalsIgnoreCase(tableName);
//
//                    if (isShipment) {
//                        processShipmentCreate(exchange, payload);
//                    } else if (extractedJson != null && !extractedJson.isEmpty()) {
//                        processExtractedJsonCreate(exchange, payload, extractedJson);
//                    } else {
//                        processDynamicCreate(exchange, payload);
//                    }
//                })
//                .choice()
//                .when(simple("${exchangeProperty.isShipmentCreate} == true"))
//                .to("direct:executeSimpleQuery")
//                .when(simple("${exchangeProperty.isExtractedJsonCreate} == true"))
//                .to("direct:executeDynamicQuery")
//                .otherwise()
//                .to("direct:executeDynamicQuery")
//                .end()
//                .process(this::buildCreateResponse);
//
//        from("direct:handleRead")
//                .process(this::processDynamicRead)
//                .to("direct:executeDynamicQuery")
//                .process(this::buildReadResponse);
//
//        from("direct:handleUpdate")
//                .process(this::processDynamicUpdate)
//                .to("direct:executeDynamicQuery")
//                .process(this::buildUpdateResponse);
//
//        from("direct:handleDelete")
//                .process(this::processDynamicDelete)
//                .to("direct:executeDynamicQuery")
//                .process(this::buildDeleteResponse);
//
//        from("direct:executeSimpleQuery")
//                .process(this::executeSimpleQuery);
//
//        from("direct:executeDynamicQuery")
//                .process(this::executeDynamicQuery);
//    }
//
//    private void processShipmentCreate(Exchange exchange, Map<String, Object> payload) {
//        String shipmentId = (String) payload.get("shipmentId");
//        if (shipmentId == null || shipmentId.trim().isEmpty()) {
//            throw new IllegalArgumentException("ShipmentID is required");
//        }
//
//        Map<String, Object> randomMockData = SHIPMENT_MOCK_DATA.get(
//                ThreadLocalRandom.current().nextInt(SHIPMENT_MOCK_DATA.size())
//        );
//
//        String urgencyLevel = (String) randomMockData.get("urgency_level");
//        Integer slaHours = (Integer) randomMockData.get("sla_hours");
//
//        String query = String.format(
//                "INSERT INTO SHIPMENTS (ShipmentID, urgency_level, sla_hours) VALUES ('%s', '%s', %d)",
//                shipmentId, urgencyLevel, slaHours
//        );
//
//        exchange.getIn().setBody(query);
//        exchange.setProperty("generatedData", Map.of(
//                "ShipmentID", shipmentId,
//                "urgency_level", urgencyLevel,
//                "sla_hours", slaHours
//        ));
//        exchange.setProperty("isShipmentCreate", true);
//    }
//
//    // ===================== CHANGED: processExtractedJsonCreate =====================
//    // Extracts po_number, vendor_name, s3_url, total, currency directly from value{}
//    // and stores the full extracted_json as NCLOB.
//    // Everything else is original.
//    private void processExtractedJsonCreate(Exchange exchange, Map<String, Object> payload, Map<String, Object> extractedJson) {
//        String tableName = (String) payload.get("table");
//        if (tableName == null || tableName.trim().isEmpty()) {
//            throw new IllegalArgumentException("Table name is required");
//        }
//
//        Map<String, Object> mappedData = mapExtractedJsonToTable(extractedJson, tableName);
//
//        // ===== Extract 5 scalar fields directly from value{} =====
//        if (payload.containsKey("value") && payload.get("value") instanceof Map) {
//            Map<String, Object> valueMap = (Map<String, Object>) payload.get("value");
//
//            if (valueMap.containsKey("po_number") && valueMap.get("po_number") != null) {
//                mappedData.put("po_number", valueMap.get("po_number"));
//            }
//
//            if (valueMap.containsKey("vendor_name") && valueMap.get("vendor_name") != null) {
//                mappedData.put("vendor_name", valueMap.get("vendor_name"));
//            }
//
//            if (valueMap.containsKey("s3_url") && valueMap.get("s3_url") != null) {
//                mappedData.put("s3_url", valueMap.get("s3_url"));
//            }
//
//            if (valueMap.containsKey("total") && valueMap.get("total") != null) {
//                mappedData.put("total", valueMap.get("total"));
//            }
//
//            if (valueMap.containsKey("currency") && valueMap.get("currency") != null) {
//                mappedData.put("currency", valueMap.get("currency"));
//            }
//        }
//        // ===== END =====
//
//        // ===== Store full extracted_json as serialized JSON string (NCLOB) =====
//        try {
//            mappedData.put("extracted_json", objectMapper.writeValueAsString(extractedJson));
//        } catch (Exception e) {
//            throw new RuntimeException("Failed to serialize extracted_json", e);
//        }
//        // ===== END =====
//
//        StringBuilder queryBuilder = new StringBuilder("INSERT INTO " + tableName.toUpperCase() + " (");
//        StringBuilder valuesBuilder = new StringBuilder(" VALUES (");
//        MapSqlParameterSource params = new MapSqlParameterSource();
//        List<String> insertedColumns = new ArrayList<>();
//
//        int paramIndex = 0;
//        for (Map.Entry<String, Object> entry : mappedData.entrySet()) {
//            String column = entry.getKey();
//            Object value = entry.getValue();
//
//            if (value != null) {
//                insertedColumns.add(column);
//                queryBuilder.append(column).append(", ");
//
//                String paramName = "p" + paramIndex++;
//                valuesBuilder.append(":").append(paramName).append(", ");
//                params.addValue(paramName, processValueForDatabase(value));
//            }
//        }
//
//        if (insertedColumns.isEmpty()) {
//            throw new IllegalArgumentException("No data to insert");
//        }
//
//        queryBuilder.delete(queryBuilder.length() - 2, queryBuilder.length()).append(")");
//        valuesBuilder.delete(valuesBuilder.length() - 2, valuesBuilder.length()).append(")");
//
//        String query = queryBuilder.toString() + valuesBuilder.toString();
//
//        exchange.getIn().setBody(query);
//        exchange.setProperty("queryParams", params);
//        exchange.setProperty("tableName", tableName);
//        exchange.setProperty("insertedColumns", insertedColumns);
//        exchange.setProperty("isShipmentCreate", false);
//        exchange.setProperty("isExtractedJsonCreate", true);
//        exchange.setProperty("extractedJsonData", mappedData);
//    }
//
//    // Original mapExtractedJsonToTable — completely untouched
//    private Map<String, Object> mapExtractedJsonToTable(Map<String, Object> extractedJson, String tableName) {
//        Map<String, Object> mappedData = new HashMap<>();
//
//        if ("ORDERS_NEW".equalsIgnoreCase(tableName) || "ORDERS".equalsIgnoreCase(tableName)) {
//
//            if (extractedJson.containsKey("po_number")) {
//                mappedData.put("po_number", extractedJson.get("po_number"));
//            } else {
//                for (String key : extractedJson.keySet()) {
//                    String normalizedKey = key.toLowerCase().replace(".", "").replace(" ", "").replace("_", "");
//                    if (normalizedKey.equals("ponumber") || normalizedKey.contains("ponumber")) {
//                        mappedData.put("po_number", extractedJson.get(key));
//                        break;
//                    }
//                }
//                if (!mappedData.containsKey("po_number")) {
//                    for (String key : extractedJson.keySet()) {
//                        if (key.toLowerCase().contains("number") || key.toLowerCase().contains("id")) {
//                            mappedData.put("po_number", extractedJson.get(key));
//                            break;
//                        }
//                    }
//                }
//            }
//
//            try {
//                if (extractedJson.containsKey("invoice_metadata")) {
//                    mappedData.put("invoice_metadata",
//                            objectMapper.writeValueAsString(extractedJson.get("invoice_metadata")));
//                }
//
//                if (extractedJson.containsKey("buyer")) {
//                    mappedData.put("buyer",
//                            objectMapper.writeValueAsString(extractedJson.get("buyer")));
//                }
//
//                if (extractedJson.containsKey("supplier")) {
//                    mappedData.put("supplier",
//                            objectMapper.writeValueAsString(extractedJson.get("supplier")));
//                }
//
//                if (extractedJson.containsKey("items")) {
//                    mappedData.put("items",
//                            objectMapper.writeValueAsString(extractedJson.get("items")));
//                }
//
//            } catch (Exception e) {
//                throw new RuntimeException("Failed to serialize JSON objects", e);
//            }
//
//        } else {
//            for (Map.Entry<String, Object> entry : extractedJson.entrySet()) {
//                String key = entry.getKey();
//                Object value = entry.getValue();
//
//                if (value instanceof Map || value instanceof List) {
//                    try {
//                        mappedData.put(key, objectMapper.writeValueAsString(value));
//                    } catch (Exception e) {
//                        mappedData.put(key, value.toString());
//                    }
//                } else {
//                    mappedData.put(key, value);
//                }
//            }
//        }
//
//        return mappedData;
//    }
//
//    private void processDynamicCreate(Exchange exchange, Map<String, Object> payload) {
//        String tableName = (String) payload.get("table");
//        if (tableName == null || tableName.trim().isEmpty()) {
//            throw new IllegalArgumentException("Table name is required");
//        }
//
//        Map<String, Object> data = extractDataFromPayload(payload);
//        if (data.isEmpty()) {
//            throw new IllegalArgumentException("Data is required");
//        }
//
//        StringBuilder queryBuilder = new StringBuilder("INSERT INTO " + tableName.toUpperCase() + " (");
//        StringBuilder valuesBuilder = new StringBuilder(" VALUES (");
//        MapSqlParameterSource params = new MapSqlParameterSource();
//        List<String> insertedColumns = new ArrayList<>();
//
//        int paramIndex = 0;
//        for (Map.Entry<String, Object> entry : data.entrySet()) {
//            String column = entry.getKey();
//            Object value = entry.getValue();
//
//            if (value != null) {
//                insertedColumns.add(column);
//                queryBuilder.append(column).append(", ");
//
//                String paramName = "p" + paramIndex++;
//                valuesBuilder.append(":").append(paramName).append(", ");
//                params.addValue(paramName, processValueForDatabase(value));
//            }
//        }
//
//        if (insertedColumns.isEmpty()) {
//            throw new IllegalArgumentException("No data to insert");
//        }
//
//        queryBuilder.delete(queryBuilder.length() - 2, queryBuilder.length()).append(")");
//        valuesBuilder.delete(valuesBuilder.length() - 2, valuesBuilder.length()).append(")");
//
//        String query = queryBuilder.toString() + valuesBuilder.toString();
//
//        exchange.getIn().setBody(query);
//        exchange.setProperty("queryParams", params);
//        exchange.setProperty("tableName", tableName);
//        exchange.setProperty("insertedColumns", insertedColumns);
//        exchange.setProperty("isShipmentCreate", false);
//        exchange.setProperty("isExtractedJsonCreate", false);
//    }
//
//    private void processDynamicRead(Exchange exchange) {
//        Map<String, Object> payload = exchange.getProperty("payload", Map.class);
//        String tableName = (String) payload.get("table");
//
//        if (tableName == null || tableName.trim().isEmpty()) {
//            throw new IllegalArgumentException("Table name is required for read");
//        }
//
//        Map<String, Object> data = extractDataFromPayload(payload);
//        StringBuilder queryBuilder = new StringBuilder("SELECT * FROM " + tableName.toUpperCase());
//        MapSqlParameterSource params = new MapSqlParameterSource();
//        List<String> whereConditions = new ArrayList<>();
//
//        int paramIndex = 0;
//        for (Map.Entry<String, Object> entry : data.entrySet()) {
//            String key = entry.getKey();
//            Object value = entry.getValue();
//
//            if (!isMetadataField(key) && value != null) {
//                String paramName = "p" + paramIndex++;
//                whereConditions.add(key + " = :" + paramName);
//                params.addValue(paramName, value);
//            }
//        }
//
//        if (!whereConditions.isEmpty()) {
//            queryBuilder.append(" WHERE ").append(String.join(" AND ", whereConditions));
//        }
//
//        if (payload.containsKey("limit")) {
//            queryBuilder.append(" LIMIT ").append(payload.get("limit"));
//        }
//
//        if (payload.containsKey("offset")) {
//            queryBuilder.append(" OFFSET ").append(payload.get("offset"));
//        }
//
//        if (payload.containsKey("order_by")) {
//            queryBuilder.append(" ORDER BY ").append(payload.get("order_by"));
//            if (payload.containsKey("order_direction")) {
//                queryBuilder.append(" ").append(payload.get("order_direction"));
//            }
//        }
//
//        exchange.getIn().setBody(queryBuilder.toString());
//        exchange.setProperty("queryParams", params);
//        exchange.setProperty("tableName", tableName);
//    }
//
//    private void processDynamicUpdate(Exchange exchange) {
//        Map<String, Object> payload = exchange.getProperty("payload", Map.class);
//        String tableName = (String) payload.get("table");
//
//        if (tableName == null || tableName.trim().isEmpty()) {
//            throw new IllegalArgumentException("Table name is required for update");
//        }
//
//        Map<String, Object> data = extractDataFromPayload(payload);
//        Map<String, Object> whereClause = new HashMap<>();
//        Map<String, Object> updateData = new HashMap<>();
//
//        if (payload.containsKey("where") && payload.get("where") instanceof Map) {
//            whereClause.putAll((Map<String, Object>) payload.get("where"));
//            for (Map.Entry<String, Object> entry : data.entrySet()) {
//                if (!entry.getKey().equals("where")) {
//                    updateData.put(entry.getKey(), entry.getValue());
//                }
//            }
//        } else {
//            for (Map.Entry<String, Object> entry : data.entrySet()) {
//                String key = entry.getKey().toLowerCase();
//                if (key.endsWith("id") || key.endsWith("_id")) {
//                    whereClause.put(entry.getKey(), entry.getValue());
//                } else {
//                    updateData.put(entry.getKey(), entry.getValue());
//                }
//            }
//        }
//
//        if (whereClause.isEmpty()) {
//            throw new IllegalArgumentException("WHERE clause is required");
//        }
//
//        if (updateData.isEmpty()) {
//            throw new IllegalArgumentException("No fields to update");
//        }
//
//        StringBuilder queryBuilder = new StringBuilder("UPDATE " + tableName.toUpperCase() + " SET ");
//        MapSqlParameterSource params = new MapSqlParameterSource();
//
//        List<String> setClauses = new ArrayList<>();
//        int paramIndex = 0;
//        for (Map.Entry<String, Object> entry : updateData.entrySet()) {
//            String paramName = "set_" + paramIndex++;
//            setClauses.add(entry.getKey() + " = :" + paramName);
//            params.addValue(paramName, processValueForDatabase(entry.getValue()));
//        }
//        queryBuilder.append(String.join(", ", setClauses));
//
//        queryBuilder.append(" WHERE ");
//        List<String> whereConditions = new ArrayList<>();
//        for (Map.Entry<String, Object> entry : whereClause.entrySet()) {
//            String paramName = "where_" + paramIndex++;
//            whereConditions.add(entry.getKey() + " = :" + paramName);
//            params.addValue(paramName, entry.getValue());
//        }
//        queryBuilder.append(String.join(" AND ", whereConditions));
//
//        exchange.getIn().setBody(queryBuilder.toString());
//        exchange.setProperty("queryParams", params);
//        exchange.setProperty("tableName", tableName);
//        exchange.setProperty("updatedFields", updateData.keySet());
//    }
//
//    private void processDynamicDelete(Exchange exchange) {
//        Map<String, Object> payload = exchange.getProperty("payload", Map.class);
//        String tableName = (String) payload.get("table");
//
//        if (tableName == null || tableName.trim().isEmpty()) {
//            throw new IllegalArgumentException("Table name is required for delete");
//        }
//
//        Map<String, Object> whereClause = new HashMap<>();
//        if (payload.containsKey("where") && payload.get("where") instanceof Map) {
//            whereClause.putAll((Map<String, Object>) payload.get("where"));
//        } else {
//            Map<String, Object> data = extractDataFromPayload(payload);
//            whereClause.putAll(data);
//        }
//
//        if (whereClause.isEmpty()) {
//            throw new IllegalArgumentException("WHERE clause is required");
//        }
//
//        StringBuilder queryBuilder = new StringBuilder("DELETE FROM " + tableName.toUpperCase() + " WHERE ");
//        MapSqlParameterSource params = new MapSqlParameterSource();
//
//        List<String> whereConditions = new ArrayList<>();
//        int paramIndex = 0;
//        for (Map.Entry<String, Object> entry : whereClause.entrySet()) {
//            String paramName = "p" + paramIndex++;
//            whereConditions.add(entry.getKey() + " = :" + paramName);
//            params.addValue(paramName, entry.getValue());
//        }
//        queryBuilder.append(String.join(" AND ", whereConditions));
//
//        exchange.getIn().setBody(queryBuilder.toString());
//        exchange.setProperty("queryParams", params);
//        exchange.setProperty("tableName", tableName);
//    }
//
//    private void buildCreateResponse(Exchange exchange) {
//        if (exchange.getProperty("isShipmentCreate", Boolean.class)) {
//            Map<String, Object> generatedData = exchange.getProperty("generatedData", Map.class);
//            exchange.getIn().setBody(Map.of(
//                    "status", "success",
//                    "message", "Shipment created successfully with SLA rules",
//                    "data_inserted", generatedData
//            ));
//        } else if (exchange.getProperty("isExtractedJsonCreate", Boolean.class)) {
//            Map<String, Object> extractedJsonData = exchange.getProperty("extractedJsonData", Map.class);
//            String tableName = exchange.getProperty("tableName", String.class);
//
//            exchange.getIn().setBody(Map.of(
//                    "status", "success",
//                    "message", "Order created successfully from extracted JSON",
//                    "table", tableName,
//                    "data_inserted", extractedJsonData
//            ));
//        } else {
//            String tableName = exchange.getProperty("tableName", String.class);
//            List<String> insertedColumns = exchange.getProperty("insertedColumns", List.class);
//
//            exchange.getIn().setBody(Map.of(
//                    "status", "success",
//                    "message", "Record created successfully",
//                    "table", tableName,
//                    "inserted_columns", insertedColumns
//            ));
//        }
//    }
//
//    private void buildReadResponse(Exchange exchange) {
//        Object result = exchange.getIn().getBody();
//        String tableName = exchange.getProperty("tableName", String.class);
//
//        if (result instanceof List) {
//            List<Map<String, Object>> parsedResult = new ArrayList<>();
//            for (Object item : (List<?>) result) {
//                if (item instanceof Map) {
//                    Map<String, Object> itemMap = (Map<String, Object>) item;
//                    Map<String, Object> parsedItem = new HashMap<>();
//
//                    for (Map.Entry<String, Object> entry : itemMap.entrySet()) {
//                        String key = entry.getKey();
//                        Object value = entry.getValue();
//
//                        if (value instanceof String && ((String) value).trim().startsWith("{")) {
//                            try {
//                                parsedItem.put(key, objectMapper.readValue((String) value,
//                                        new TypeReference<Map<String, Object>>() {}));
//                            } catch (Exception e) {
//                                parsedItem.put(key, value);
//                            }
//                        } else if (value instanceof String && ((String) value).trim().startsWith("[")) {
//                            try {
//                                parsedItem.put(key, objectMapper.readValue((String) value,
//                                        new TypeReference<List<Object>>() {}));
//                            } catch (Exception e) {
//                                parsedItem.put(key, value);
//                            }
//                        } else {
//                            parsedItem.put(key, value);
//                        }
//                    }
//                    parsedResult.add(parsedItem);
//                } else {
//                    parsedResult.add(Map.of("data", item));
//                }
//            }
//            result = parsedResult;
//        }
//
//        exchange.getIn().setBody(Map.of(
//                "status", "success",
//                "table", tableName,
//                "data", result,
//                "count", result instanceof List ? ((List<?>) result).size() : 0
//        ));
//    }
//
//    private void buildUpdateResponse(Exchange exchange) {
//        String tableName = exchange.getProperty("tableName", String.class);
//        Set<String> updatedFields = exchange.getProperty("updatedFields", Set.class);
//
//        exchange.getIn().setBody(Map.of(
//                "status", "success",
//                "message", "Record updated successfully",
//                "table", tableName,
//                "updated_fields", updatedFields
//        ));
//    }
//
//    private void buildDeleteResponse(Exchange exchange) {
//        String tableName = exchange.getProperty("tableName", String.class);
//
//        exchange.getIn().setBody(Map.of(
//                "status", "success",
//                "message", "Record(s) deleted successfully",
//                "table", tableName
//        ));
//    }
//
//    private void executeSimpleQuery(Exchange exchange) throws Exception {
//        String url = exchange.getProperty("url", String.class);
//        String username = exchange.getProperty("username", String.class);
//        String password = exchange.getProperty("password", String.class);
//        String query = exchange.getIn().getBody(String.class);
//
//        HikariDataSource dataSource = createDataSource(url, username, password);
//        JdbcTemplate jdbcTemplate = new JdbcTemplate(dataSource);
//
//        try {
//            if (query.trim().toUpperCase().startsWith("SELECT")) {
//                List<Map<String, Object>> result = jdbcTemplate.queryForList(query);
//                exchange.getIn().setBody(result);
//            } else {
//                int rowsAffected = jdbcTemplate.update(query);
//                exchange.getIn().setBody(rowsAffected);
//            }
//        } finally {
//            dataSource.close();
//        }
//    }
//
//    private void executeDynamicQuery(Exchange exchange) throws Exception {
//        String url = exchange.getProperty("url", String.class);
//        String username = exchange.getProperty("username", String.class);
//        String password = exchange.getProperty("password", String.class);
//        String query = exchange.getIn().getBody(String.class);
//        MapSqlParameterSource params = exchange.getProperty("queryParams", MapSqlParameterSource.class);
//
//        HikariDataSource dataSource = createDataSource(url, username, password);
//
//        try {
//            NamedParameterJdbcTemplate jdbcTemplate = new NamedParameterJdbcTemplate(dataSource);
//
//            if (query.trim().toUpperCase().startsWith("SELECT")) {
//                List<Map<String, Object>> result = jdbcTemplate.queryForList(query, params);
//                exchange.getIn().setBody(result);
//            } else {
//                int rowsAffected = jdbcTemplate.update(query, params);
//                exchange.getIn().setBody(rowsAffected);
//            }
//        } finally {
//            dataSource.close();
//        }
//    }
//
//    private Map<String, Object> extractDataFromPayload(Map<String, Object> payload) {
//        Map<String, Object> data = new HashMap<>();
//
//        for (Map.Entry<String, Object> entry : payload.entrySet()) {
//            String key = entry.getKey();
//            if (!isMetadataField(key) && entry.getValue() != null) {
//                data.put(key, entry.getValue());
//            }
//        }
//
//        return data;
//    }
//
//    private boolean isMetadataField(String fieldName) {
//        String lowerField = fieldName.toLowerCase();
//        return lowerField.equals("object") ||
//                lowerField.equals("type") ||
//                lowerField.equals("table") ||
//                lowerField.equals("url") ||
//                lowerField.equals("username") ||
//                lowerField.equals("password") ||
//                lowerField.equals("where") ||
//                lowerField.equals("limit") ||
//                lowerField.equals("offset") ||
//                lowerField.equals("order_by") ||
//                lowerField.equals("order_direction") ||
//                lowerField.equals("operation") ||
//                lowerField.equals("extracted_json") ||
//                lowerField.equals("SUMMARY");
//    }
//
//    private Object processValueForDatabase(Object value) {
//        if (value == null) {
//            return null;
//        }
//
//        if (value instanceof Map || value instanceof List) {
//            try {
//                return objectMapper.writeValueAsString(value);
//            } catch (Exception e) {
//                throw new RuntimeException("Failed to serialize object to JSON", e);
//            }
//        }
//
//        return value;
//    }
//
//    private HikariDataSource createDataSource(String url, String username, String password) {
//        String jdbcUrl = constructJdbcUrl(url);
//
//        HikariDataSource ds = new HikariDataSource();
//        ds.setJdbcUrl(jdbcUrl);
//        ds.setUsername(username);
//        ds.setPassword(password);
//        ds.setDriverClassName("com.sap.db.jdbc.Driver");
//        ds.setMaximumPoolSize(3);
//        ds.setMinimumIdle(1);
//        ds.setConnectionTimeout(30000);
//        ds.setIdleTimeout(30000);
//        ds.setMaxLifetime(60000);
//        ds.setAutoCommit(true);
//
//        return ds;
//    }
//
//    private String constructJdbcUrl(String url) {
//        if (url == null || url.trim().isEmpty()) {
//            throw new IllegalArgumentException("URL cannot be null or empty");
//        }
//
//        url = url.trim();
//
//        if (url.startsWith("jdbc:")) {
//            url = url.substring(5);
//        }
//
//        if (url.startsWith("sap://")) {
//            url = url.substring(6);
//        }
//        return String.format("jdbc:sap://%s/?encrypt=true&validateCertificate=false", url);
//    }
//}

