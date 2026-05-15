//package com.example.demo_wanaku.googlesheet;
//
//import com.fasterxml.jackson.databind.JsonNode;
//import com.fasterxml.jackson.databind.ObjectMapper;
//import com.google.api.client.googleapis.auth.oauth2.GoogleCredential;
//import com.google.api.client.http.javanet.NetHttpTransport;
//import com.google.api.client.json.jackson2.JacksonFactory;
//import com.google.api.services.sheets.v4.Sheets;
//import com.google.api.services.sheets.v4.model.*;
//import org.apache.camel.Exchange;
//import org.apache.camel.builder.RouteBuilder;
//import org.apache.camel.component.google.sheets.GoogleSheetsComponent;
//import org.apache.camel.component.google.sheets.GoogleSheetsConfiguration;
//import org.apache.camel.model.rest.RestBindingMode;
//import org.slf4j.Logger;
//import org.slf4j.LoggerFactory;
//import org.springframework.stereotype.Component;
//
//import java.io.*;
//import java.net.HttpURLConnection;
//import java.net.URL;
//import java.net.URLEncoder;
//import java.nio.charset.StandardCharsets;
//import java.util.*;
//import java.util.concurrent.ConcurrentHashMap;
//
//@Component
//public class GoogleSheetsRouteBuilder extends RouteBuilder {
//
//    private static final Logger LOG = LoggerFactory.getLogger(GoogleSheetsRouteBuilder.class);
//    private final ObjectMapper objectMapper;
//    private final Map<String, GoogleSheetsComponent> dynamicComponents = new ConcurrentHashMap<>();
//
//    public GoogleSheetsRouteBuilder(ObjectMapper objectMapper) {
//        this.objectMapper = objectMapper;
//    }
//
//    // =========================================================================
//    // PAYLOAD CONVENTION (unified across all integrations):
//    //
//    //   "object"    — replaces "apiName" — always "spreadsheet" for Sheets
//    //   "operation" — the specific action to perform
//    //
//    // Example:
//    //   {
//    //     "object":        "spreadsheet",
//    //     "operation":     "appendRow",
//    //     "spreadsheetId": "my-sheet-name-or-id",
//    //     "sheetName":     "Sheet1",
//    //     "range":         "A1",
//    //     "values":        [["Alice", "30"]]
//    //   }
//    //
//    // =========================================================================
//    // SUPPORTED OPERATIONS
//    //
//    // CREDENTIALS  →  read from Camel HEADERS only
//    //   clientId, clientSecret, refreshToken, applicationName
//    //   Set by DynamicHeaderProcessor before this route runs.
//    //
//    // OPERATION FIELDS  →  read from request BODY only
//    //   object, operation, spreadsheetId, sheetName, range, values, …
//    //
//    // Document-level:
//    //   "createSpreadsheet"   — create a new spreadsheet
//    //   "deleteSpreadsheet"   — permanently delete a spreadsheet (Drive API)
//    //
//    // Sheet-within-document:
//    //   "appendOrUpdateRow"   — upsert: update matching row or append new one
//    //   "appendRow"           — always append a new row
//    //   "clearSheet"          — clear ALL data from a sheet (no range needed)
//    //   "createSheet"         — add a new sheet tab inside a spreadsheet
//    //   "deleteSheet"         — remove a sheet tab by name
//    //   "deleteRowsOrColumns" — delete rows or columns by index range
//    //   "getRows"             — read all rows from a sheet (no range needed)
//    //   "updateRow"           — overwrite values in a specific range
//    // =========================================================================
//
//    @Override
//    public void configure() {
//
//        // ── REST config ──────────────────────────────────────────────────────
//        // NOTE: Remove this block if restConfiguration() is already declared
//        //       in another RouteBuilder (e.g. MailRouteBuilder) — Camel only
//        //       needs it once per application context.
//        restConfiguration()
//                .component("servlet")
//                .contextPath("/api/Autox")
//                .bindingMode(RestBindingMode.off);
//
//        // ── REST endpoint ─────────────────────────────────────────────────────
//        rest("/googlesheets")
//                .post()
//                .consumes("application/json")
//                .produces("application/json")
//                .to("direct:handleGoogleSheets");
//
//        // ══════════════════════════════════════════════════════════════════════
//        //  PRODUCER ROUTE
//        // ══════════════════════════════════════════════════════════════════════
//        from("direct:handleGoogleSheets")
//                .routeId("googleSheetsRoute")
//                .log("Processing Google Sheets request: ${body}")
//
//                // ── Step 1: Parse JSON body into Map ──────────────────────────
//                .unmarshal().json(org.apache.camel.model.dataformat.JsonLibrary.Jackson)
//
//                .process(exchange -> {
//                    Map<String, Object> payload = exchange.getIn().getBody(Map.class);
//
//                    // ==========================================================
//                    // STEP 1 — Credentials from Camel HEADERS only.
//                    // ==========================================================
//                    String clientId        = exchange.getIn().getHeader("clientId",        String.class);
//                    String clientSecret    = exchange.getIn().getHeader("clientSecret",    String.class);
//                    String refreshToken    = exchange.getIn().getHeader("refreshToken",    String.class);
//                    String applicationName = exchange.getIn().getHeader("applicationName", String.class);
//
//                    // ==========================================================
//                    // STEP 2 — Operation fields from request BODY only.
//                    //          "object" is accepted but not required for Sheets
//                    //          since there is only one resource type.
//                    //          "operation" drives all routing.
//                    // ==========================================================
//                    String operation     = str(payload, "operation");
//                    String spreadsheetId = str(payload, "spreadsheetId");
//                    String sheetName     = str(payload, "sheetName");
//                    String range         = str(payload, "range");
//
//                    // ==========================================================
//                    // STEP 3 — Validate required fields.
//                    // ==========================================================
//                    if (clientId == null || clientSecret == null || refreshToken == null) {
//                        throw new IllegalArgumentException(
//                                "Missing required credentials in Camel headers: "
//                                        + "clientId, clientSecret, refreshToken.");
//                    }
//                    if (operation == null) {
//                        throw new IllegalArgumentException(
//                                "Missing required body field: 'operation'");
//                    }
//
//                    // ==========================================================
//                    // STEP 4 — Refresh OAuth2 access token.
//                    // ==========================================================
//                    String accessToken = refreshAccessToken(clientId, clientSecret, refreshToken);
//                    LOG.info("Access token obtained successfully");
//
//                    // ==========================================================
//                    // STEP 5 — Resolve spreadsheet name -> ID if needed.
//                    // ==========================================================
//                    if (spreadsheetId != null && !spreadsheetId.trim().isEmpty()
//                            && !"createSpreadsheet".equals(operation)) {
//                        spreadsheetId = resolveSpreadsheetId(spreadsheetId.trim(), accessToken);
//                    }
//
//                    // ==========================================================
//                    // STEP 6 — Route by operation.
//                    // ==========================================================
//                    switch (operation) {
//
//                        // ------------------------------------------------------
//                        // createSpreadsheet
//                        // Body: object (optional), title (required),
//                        //       sheets (optional list of tabs)
//                        // ------------------------------------------------------
//                        case "createSpreadsheet": {
//                            String title = str(payload, "title");
//                            if (title == null)
//                                throw new IllegalArgumentException(
//                                        "Missing required body field 'title' for createSpreadsheet");
//
//                            @SuppressWarnings("unchecked")
//                            List<Map<String, Object>> sheets =
//                                    (List<Map<String, Object>>) payload.get("sheets");
//
//                            String componentName = registerComponent(
//                                    clientId, clientSecret, accessToken, applicationName);
//                            exchange.getIn().setHeader("sheetsComponentName", componentName);
//                            exchange.getIn().setHeader("CamelGoogleSheetsUri",
//                                    componentName + "://spreadsheets/create");
//                            exchange.getIn().setHeader("CamelGoogleSheets.content",
//                                    buildSpreadsheet(title, sheets));
//                            break;
//                        }
//
//                        // ------------------------------------------------------
//                        // deleteSpreadsheet
//                        // Body: object (optional), spreadsheetId (name or ID)
//                        // ------------------------------------------------------
//                        case "deleteSpreadsheet": {
//                            if (spreadsheetId == null)
//                                throw new IllegalArgumentException(
//                                        "Missing required body field 'spreadsheetId' "
//                                                + "for deleteSpreadsheet");
//
//                            deleteSpreadsheetViaDrive(spreadsheetId, accessToken);
//                            LOG.info("Spreadsheet '{}' deleted successfully", spreadsheetId);
//
//                            exchange.getIn().setHeader("operationComplete", true);
//                            exchange.getIn().setHeader("operationResult", Map.of(
//                                    "success", true,
//                                    "message", "Spreadsheet deleted successfully",
//                                    "spreadsheetId", spreadsheetId));
//                            break;
//                        }
//
//                        // ------------------------------------------------------
//                        // appendOrUpdateRow  (upsert)
//                        // ------------------------------------------------------
//                        case "appendOrUpdateRow": {
//                            requireFields(operation, spreadsheetId, sheetName, range);
//                            List<List<Object>> values = requireValues(payload, operation);
//                            String lookupColumn = str(payload, "lookupColumn");
//                            String lookupValue  = str(payload, "lookupValue");
//                            if (lookupColumn == null || lookupValue == null)
//                                throw new IllegalArgumentException(
//                                        "Missing 'lookupColumn' or 'lookupValue' "
//                                                + "for appendOrUpdateRow");
//
//                            String componentName = registerComponent(
//                                    clientId, clientSecret, accessToken, applicationName);
//                            exchange.getIn().setHeader("sheetsComponentName", componentName);
//
//                            String getUri = buildDataUri(componentName, "get",
//                                    spreadsheetId, sheetName, range);
//                            ValueRange existingData = fetchRange(getUri, exchange);
//
//                            int columnIndex = lookupColumn.matches("[A-Za-z]+")
//                                    ? columnLetterToIndex(lookupColumn.toUpperCase())
//                                    : Integer.parseInt(lookupColumn);
//
//                            int rowIndex = -1;
//                            if (existingData != null && existingData.getValues() != null) {
//                                List<List<Object>> rows = existingData.getValues();
//                                for (int i = 0; i < rows.size(); i++) {
//                                    List<Object> row = rows.get(i);
//                                    if (row.size() > columnIndex
//                                            && lookupValue.equals(
//                                            String.valueOf(row.get(columnIndex)))) {
//                                        rowIndex = i + 1;
//                                        break;
//                                    }
//                                }
//                            }
//
//                            if (rowIndex > 0) {
//                                String endCol  = indexToColumnLetter(values.get(0).size() - 1);
//                                String upRange = sheetName + "!A" + rowIndex
//                                        + ":" + endCol + rowIndex;
//                                ValueRange vr = new ValueRange()
//                                        .setRange(upRange)
//                                        .setValues(Collections.singletonList(values.get(0)))
//                                        .setMajorDimension("ROWS");
//                                String updateUri = buildDataUri(componentName, "update",
//                                        spreadsheetId, sheetName,
//                                        "A" + rowIndex + ":" + endCol + rowIndex);
//                                setDataHeaders(exchange, vr, spreadsheetId, upRange);
//                                exchange.getIn().setHeader("CamelGoogleSheetsUri", updateUri);
//                                LOG.info("appendOrUpdateRow -> UPDATE row {}: {}", rowIndex, upRange);
//                            } else {
//                                ValueRange vr = new ValueRange()
//                                        .setValues(values)
//                                        .setMajorDimension("ROWS");
//                                String appendUri = buildDataUri(componentName, "append",
//                                        spreadsheetId, sheetName, range);
//                                setDataHeaders(exchange, vr, spreadsheetId,
//                                        sheetName + "!" + range);
//                                exchange.getIn().setHeader("CamelGoogleSheetsUri", appendUri);
//                                LOG.info("appendOrUpdateRow -> APPEND: {}", sheetName + "!" + range);
//                            }
//                            break;
//                        }
//
//                        // ------------------------------------------------------
//                        // appendRow
//                        // ------------------------------------------------------
//                        case "appendRow": {
//                            requireFields(operation, spreadsheetId, sheetName, range);
//                            List<List<Object>> values = requireValues(payload, operation);
//
//                            String componentName = registerComponent(
//                                    clientId, clientSecret, accessToken, applicationName);
//                            exchange.getIn().setHeader("sheetsComponentName", componentName);
//
//                            ValueRange vr = new ValueRange()
//                                    .setValues(values)
//                                    .setMajorDimension("ROWS");
//                            String uri = buildDataUri(componentName, "append",
//                                    spreadsheetId, sheetName, range);
//                            setDataHeaders(exchange, vr, spreadsheetId,
//                                    sheetName + "!" + range);
//                            exchange.getIn().setHeader("CamelGoogleSheetsUri", uri);
//                            LOG.info("appendRow: {}, rows={}", sheetName + "!" + range, values.size());
//                            break;
//                        }
//
//                        // ------------------------------------------------------
//                        // clearSheet
//                        // ------------------------------------------------------
//                        case "clearSheet": {
//                            if (spreadsheetId == null)
//                                throw new IllegalArgumentException(
//                                        "Missing 'spreadsheetId' for clearSheet");
//                            if (sheetName == null)
//                                throw new IllegalArgumentException(
//                                        "Missing 'sheetName' for clearSheet");
//
//                            String componentName = registerComponent(
//                                    clientId, clientSecret, accessToken, applicationName);
//                            exchange.getIn().setHeader("sheetsComponentName", componentName);
//
//                            String uri = componentName + "://data/clear?spreadsheetId="
//                                    + URLEncoder.encode(spreadsheetId, StandardCharsets.UTF_8)
//                                    + "&range="
//                                    + URLEncoder.encode(sheetName, StandardCharsets.UTF_8);
//                            exchange.getIn().setHeader("CamelGoogleSheetsUri", uri);
//                            exchange.getIn().setHeader(
//                                    "CamelGoogleSheets.clearValuesRequest",
//                                    new ClearValuesRequest());
//                            LOG.info("clearSheet: clearing entire sheet '{}'", sheetName);
//                            break;
//                        }
//
//                        // ------------------------------------------------------
//                        // createSheet
//                        // ------------------------------------------------------
//                        case "createSheet": {
//                            if (spreadsheetId == null)
//                                throw new IllegalArgumentException(
//                                        "Missing 'spreadsheetId' for createSheet");
//                            if (sheetName == null)
//                                throw new IllegalArgumentException(
//                                        "Missing 'sheetName' for createSheet");
//
//                            String componentName = registerComponent(
//                                    clientId, clientSecret, accessToken, applicationName);
//                            exchange.getIn().setHeader("sheetsComponentName", componentName);
//
//                            BatchUpdateSpreadsheetRequest req =
//                                    new BatchUpdateSpreadsheetRequest()
//                                            .setRequests(Collections.singletonList(
//                                                    new Request().setAddSheet(
//                                                            new AddSheetRequest()
//                                                                    .setProperties(
//                                                                            new SheetProperties()
//                                                                                    .setTitle(sheetName)))));
//
//                            String uri = componentName + "://spreadsheets/batchUpdate"
//                                    + "?spreadsheetId="
//                                    + URLEncoder.encode(spreadsheetId, StandardCharsets.UTF_8);
//                            exchange.getIn().setHeader("CamelGoogleSheetsUri", uri);
//                            exchange.getIn().setHeader(
//                                    "CamelGoogleSheets.batchUpdateSpreadsheetRequest", req);
//                            LOG.info("createSheet: '{}' in '{}'", sheetName, spreadsheetId);
//                            break;
//                        }
//
//                        // ------------------------------------------------------
//                        // deleteSheet
//                        // ------------------------------------------------------
//                        case "deleteSheet": {
//                            if (spreadsheetId == null)
//                                throw new IllegalArgumentException(
//                                        "Missing 'spreadsheetId' for deleteSheet");
//                            if (sheetName == null)
//                                throw new IllegalArgumentException(
//                                        "Missing 'sheetName' for deleteSheet");
//
//                            Integer sheetId = getSheetId(
//                                    spreadsheetId, sheetName, accessToken, applicationName);
//                            if (sheetId == null)
//                                throw new IllegalArgumentException(
//                                        "Sheet tab not found: '" + sheetName + "'");
//
//                            String componentName = registerComponent(
//                                    clientId, clientSecret, accessToken, applicationName);
//                            exchange.getIn().setHeader("sheetsComponentName", componentName);
//
//                            BatchUpdateSpreadsheetRequest req =
//                                    new BatchUpdateSpreadsheetRequest()
//                                            .setRequests(Collections.singletonList(
//                                                    new Request().setDeleteSheet(
//                                                            new DeleteSheetRequest()
//                                                                    .setSheetId(sheetId))));
//
//                            String uri = componentName + "://spreadsheets/batchUpdate"
//                                    + "?spreadsheetId="
//                                    + URLEncoder.encode(spreadsheetId, StandardCharsets.UTF_8);
//                            exchange.getIn().setHeader("CamelGoogleSheetsUri", uri);
//                            exchange.getIn().setHeader(
//                                    "CamelGoogleSheets.batchUpdateSpreadsheetRequest", req);
//                            LOG.info("deleteSheet: '{}' (sheetId={}) from '{}'",
//                                    sheetName, sheetId, spreadsheetId);
//                            break;
//                        }
//
//                        // ------------------------------------------------------
//                        // deleteRowsOrColumns
//                        // ------------------------------------------------------
//                        case "deleteRowsOrColumns": {
//                            if (spreadsheetId == null)
//                                throw new IllegalArgumentException(
//                                        "Missing 'spreadsheetId' for deleteRowsOrColumns");
//                            if (sheetName == null)
//                                throw new IllegalArgumentException(
//                                        "Missing 'sheetName' for deleteRowsOrColumns");
//
//                            String dimension = str(payload, "dimension");
//                            if (dimension == null)
//                                throw new IllegalArgumentException(
//                                        "Missing 'dimension' for deleteRowsOrColumns. "
//                                                + "Use \"ROWS\" or \"COLUMNS\".");
//                            dimension = dimension.toUpperCase();
//                            if (!dimension.equals("ROWS") && !dimension.equals("COLUMNS"))
//                                throw new IllegalArgumentException(
//                                        "'dimension' must be \"ROWS\" or \"COLUMNS\"");
//
//                            Integer startIndex = intVal(payload, "startIndex");
//                            Integer endIndex   = intVal(payload, "endIndex");
//                            if (startIndex == null || endIndex == null)
//                                throw new IllegalArgumentException(
//                                        "Missing 'startIndex' or 'endIndex' "
//                                                + "for deleteRowsOrColumns");
//                            if (startIndex < 0 || endIndex <= startIndex)
//                                throw new IllegalArgumentException(
//                                        "'startIndex' must be >= 0 and "
//                                                + "'endIndex' must be > 'startIndex'");
//
//                            Integer sheetId = getSheetId(
//                                    spreadsheetId, sheetName, accessToken, applicationName);
//                            if (sheetId == null)
//                                throw new IllegalArgumentException(
//                                        "Sheet tab not found: '" + sheetName + "'");
//
//                            String componentName = registerComponent(
//                                    clientId, clientSecret, accessToken, applicationName);
//                            exchange.getIn().setHeader("sheetsComponentName", componentName);
//
//                            BatchUpdateSpreadsheetRequest req =
//                                    new BatchUpdateSpreadsheetRequest()
//                                            .setRequests(Collections.singletonList(
//                                                    new Request().setDeleteDimension(
//                                                            new DeleteDimensionRequest()
//                                                                    .setRange(new DimensionRange()
//                                                                            .setSheetId(sheetId)
//                                                                            .setDimension(dimension)
//                                                                            .setStartIndex(startIndex)
//                                                                            .setEndIndex(endIndex)))));
//
//                            String uri = componentName + "://spreadsheets/batchUpdate"
//                                    + "?spreadsheetId="
//                                    + URLEncoder.encode(spreadsheetId, StandardCharsets.UTF_8);
//                            exchange.getIn().setHeader("CamelGoogleSheetsUri", uri);
//                            exchange.getIn().setHeader(
//                                    "CamelGoogleSheets.batchUpdateSpreadsheetRequest", req);
//                            LOG.info("deleteRowsOrColumns: sheet='{}' id={} dim={} [{},{})",
//                                    sheetName, sheetId, dimension, startIndex, endIndex);
//                            break;
//                        }
//
//                        // ------------------------------------------------------
//                        // getRows
//                        // ------------------------------------------------------
//                        case "getRows": {
//                            if (spreadsheetId == null)
//                                throw new IllegalArgumentException(
//                                        "Missing 'spreadsheetId' for getRows");
//                            if (sheetName == null)
//                                throw new IllegalArgumentException(
//                                        "Missing 'sheetName' for getRows");
//
//                            String componentName = registerComponent(
//                                    clientId, clientSecret, accessToken, applicationName);
//                            exchange.getIn().setHeader("sheetsComponentName", componentName);
//
//                            String uri = componentName + "://data/get?spreadsheetId="
//                                    + URLEncoder.encode(spreadsheetId, StandardCharsets.UTF_8)
//                                    + "&range="
//                                    + URLEncoder.encode(sheetName, StandardCharsets.UTF_8);
//                            exchange.getIn().setHeader("CamelGoogleSheetsUri", uri);
//                            exchange.getIn().setBody(null);
//                            LOG.info("getRows: all rows from sheet '{}'", sheetName);
//                            break;
//                        }
//
//                        // ------------------------------------------------------
//                        // updateRow
//                        // ------------------------------------------------------
//                        case "updateRow": {
//                            requireFields(operation, spreadsheetId, sheetName, range);
//                            List<List<Object>> values = requireValues(payload, operation);
//
//                            String componentName = registerComponent(
//                                    clientId, clientSecret, accessToken, applicationName);
//                            exchange.getIn().setHeader("sheetsComponentName", componentName);
//
//                            String fullRange = sheetName + "!" + range;
//                            ValueRange vr = new ValueRange()
//                                    .setRange(fullRange)
//                                    .setValues(values)
//                                    .setMajorDimension("ROWS");
//                            String uri = buildDataUri(componentName, "update",
//                                    spreadsheetId, sheetName, range);
//                            setDataHeaders(exchange, vr, spreadsheetId, fullRange);
//                            exchange.getIn().setHeader("CamelGoogleSheetsUri", uri);
//                            LOG.info("updateRow: range={}, rows={}", fullRange, values.size());
//                            break;
//                        }
//
//                        default:
//                            throw new IllegalArgumentException(
//                                    "Unsupported operation: '" + operation + "'. Supported: "
//                                            + "createSpreadsheet, deleteSpreadsheet, appendOrUpdateRow, "
//                                            + "appendRow, clearSheet, createSheet, deleteSheet, "
//                                            + "deleteRowsOrColumns, getRows, updateRow");
//                    }
//                })
//
//                .process(exchange -> {
//                    Object body = exchange.getIn().getBody();
//                    if (body instanceof ValueRange vr) {
//                        LOG.info("Body before toD: range={}, rows={}, majorDimension={}",
//                                vr.getRange(),
//                                vr.getValues() != null ? vr.getValues().size() : 0,
//                                vr.getMajorDimension());
//                    } else {
//                        LOG.info("Body before toD: {}", body);
//                    }
//                    LOG.debug("Headers before toD: {}", exchange.getIn().getHeaders());
//                })
//
//                .choice()
//                .when(header("operationComplete").isEqualTo(true))
//                .process(exchange -> {
//                    exchange.getIn().setBody(
//                            exchange.getIn().getHeader("operationResult"));
//                    exchange.getIn().setHeader(Exchange.HTTP_RESPONSE_CODE, 200);
//                })
//                .otherwise()
//                .toD("${header.CamelGoogleSheetsUri}")
//                .process(exchange -> {
//                    Exception ex = exchange.getException();
//                    if (ex != null) {
//                        LOG.error("Error after toD: {}", ex.getMessage(), ex);
//                    } else {
//                        LOG.info("Response after toD: {}", exchange.getIn().getBody());
//                    }
//                })
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
//                .process(exchange -> {
//                    Object responseBody = exchange.getIn().getBody();
//                    Map<String, Object> response = new LinkedHashMap<>();
//                    response.put("success", true);
//                    response.put("message", "Operation completed successfully");
//
//                    if (responseBody instanceof ValueRange vr) {
//                        response.put("range",  vr.getRange());
//                        response.put("values", vr.getValues());
//                    } else {
//                        response.put("response", responseBody);
//                    }
//                    exchange.getIn().setBody(response);
//                })
//                .end()
//
//                .process(exchange -> {
//                    String componentName =
//                            exchange.getIn().getHeader("sheetsComponentName", String.class);
//                    if (componentName != null) {
//                        try {
//                            GoogleSheetsComponent comp = dynamicComponents.remove(componentName);
//                            if (comp != null) {
//                                getContext().removeComponent(componentName);
//                                LOG.info("Removed dynamic component: {}", componentName);
//                            }
//                        } catch (Exception e) {
//                            LOG.warn("Error removing component {}: {}. Continuing.",
//                                    componentName, e.getMessage());
//                        }
//                    }
//                });
//    }
//
//    // ==========================================================================
//    // REGISTER A SHORT-LIVED GoogleSheetsComponent
//    // ==========================================================================
//    private String registerComponent(String clientId, String clientSecret,
//                                     String accessToken, String applicationName) {
//        GoogleSheetsConfiguration config = new GoogleSheetsConfiguration();
//        config.setClientId(clientId);
//        config.setClientSecret(clientSecret);
//        config.setAccessToken(accessToken);
//        config.setApplicationName(applicationName != null ? applicationName : "AutoX");
//
//        GoogleSheetsComponent component = new GoogleSheetsComponent(getContext());
//        component.setConfiguration(config);
//
//        String name = "googlesheets-" + System.currentTimeMillis()
//                + "-" + Math.abs(clientId.hashCode());
//        dynamicComponents.put(name, component);
//        getContext().addComponent(name, component);
//        LOG.debug("Registered dynamic component: {}", name);
//        return name;
//    }
//
//    private String buildDataUri(String componentName, String method,
//                                String spreadsheetId, String sheetName, String range) {
//        StringBuilder sb = new StringBuilder(componentName + "://data/" + method);
//        boolean first = true;
//        if (spreadsheetId != null) {
//            sb.append("?spreadsheetId=")
//                    .append(URLEncoder.encode(spreadsheetId, StandardCharsets.UTF_8));
//            first = false;
//        }
//        if (sheetName != null && range != null) {
//            sb.append(first ? "?" : "&")
//                    .append("range=")
//                    .append(URLEncoder.encode(sheetName + "!" + range, StandardCharsets.UTF_8));
//        }
//        return sb.toString();
//    }
//
//    private void setDataHeaders(Exchange exchange, ValueRange vr,
//                                String spreadsheetId, String fullRange) {
//        exchange.getIn().setBody(vr);
//        exchange.getIn().setHeader("CamelGoogleSheets.spreadsheetId", spreadsheetId);
//        exchange.getIn().setHeader("CamelGoogleSheets.range",          fullRange);
//        exchange.getIn().setHeader("CamelGoogleSheets.values",         vr);
//        exchange.getIn().setHeader("CamelGoogleSheets.valueInputOption", "USER_ENTERED");
//        exchange.getIn().setHeader("CamelGoogleSheets.majorDimension", "ROWS");
//    }
//
//    private ValueRange fetchRange(String getUri, Exchange exchange) {
//        try {
//            Exchange copy = exchange.copy();
//            copy.getIn().setBody(null);
//            Exchange result = getContext().createProducerTemplate().send(getUri, copy);
//            return result.getIn().getBody(ValueRange.class);
//        } catch (Exception e) {
//            LOG.warn("Could not fetch existing data for upsert check: {}", e.getMessage());
//            return null;
//        }
//    }
//
//    private void requireFields(String operation,
//                               String spreadsheetId, String sheetName, String range) {
//        if (spreadsheetId == null)
//            throw new IllegalArgumentException("Missing 'spreadsheetId' for " + operation);
//        if (sheetName == null)
//            throw new IllegalArgumentException("Missing 'sheetName' for " + operation);
//        if (range == null)
//            throw new IllegalArgumentException("Missing 'range' for " + operation);
//    }
//
//    @SuppressWarnings("unchecked")
//    private List<List<Object>> requireValues(Map<String, Object> payload, String operation) {
//        Object raw = payload.getOrDefault("values", payload.get("data"));
//        if (!(raw instanceof List) || ((List<?>) raw).isEmpty())
//            throw new IllegalArgumentException(
//                    "Missing or empty 'values' for " + operation);
//        return (List<List<Object>>) raw;
//    }
//
//    private String str(Map<String, Object> map, String key) {
//        Object v = map.get(key);
//        if (v == null) return null;
//        String s = v.toString().trim();
//        return s.isEmpty() ? null : s;
//    }
//
//    private Integer intVal(Map<String, Object> map, String key) {
//        Object v = map.get(key);
//        if (v == null) return null;
//        if (v instanceof Number) return ((Number) v).intValue();
//        try { return Integer.parseInt(v.toString().trim()); }
//        catch (NumberFormatException e) { return null; }
//    }
//
//    private String resolveSpreadsheetId(String nameOrId, String accessToken) throws Exception {
//        if (isSpreadsheetId(nameOrId)) {
//            LOG.info("'{}' is already a spreadsheet ID — skipping resolution", nameOrId);
//            return nameOrId;
//        }
//        LOG.info("Resolving spreadsheet name '{}' to ID via Drive API", nameOrId);
//
//        String query = URLEncoder.encode(
//                "name = '" + nameOrId.replace("'", "\\'") + "'"
//                        + " and mimeType = 'application/vnd.google-apps.spreadsheet'"
//                        + " and trashed = false",
//                StandardCharsets.UTF_8);
//        String urlStr = "https://www.googleapis.com/drive/v3/files"
//                + "?q=" + query + "&fields=files(id,name)&pageSize=10";
//
//        JsonNode root = driveApiGet(urlStr, accessToken);
//
//        if (root.has("error"))
//            throw new IllegalArgumentException(
//                    "Google Drive API error resolving '" + nameOrId + "': "
//                            + root.path("error").path("message").asText());
//
//        JsonNode files = root.path("files");
//        if (!files.isArray() || files.size() == 0)
//            throw new IllegalArgumentException(
//                    "No spreadsheet named '" + nameOrId + "' found in Google Drive.");
//
//        if (files.size() > 1)
//            LOG.warn("Multiple spreadsheets named '{}' — using the first match.", nameOrId);
//
//        String id = files.get(0).path("id").asText();
//        LOG.info("Resolved '{}' -> ID '{}'", nameOrId, id);
//        return id;
//    }
//
//    private boolean isSpreadsheetId(String value) {
//        return value != null && value.matches("^[a-zA-Z0-9_-]{25,50}$");
//    }
//
//    private void deleteSpreadsheetViaDrive(String spreadsheetId,
//                                           String accessToken) throws IOException {
//        LOG.info("Deleting spreadsheet '{}' via Drive API", spreadsheetId);
//        String urlStr = "https://www.googleapis.com/drive/v3/files/"
//                + URLEncoder.encode(spreadsheetId, StandardCharsets.UTF_8);
//
//        URL url = new URL(urlStr);
//        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
//        conn.setRequestMethod("DELETE");
//        conn.setRequestProperty("Authorization", "Bearer " + accessToken);
//
//        int status = conn.getResponseCode();
//        conn.disconnect();
//
//        if (status != 204 && status != 404)
//            throw new IOException(
//                    "Failed to delete spreadsheet '" + spreadsheetId
//                            + "'. Drive API returned HTTP " + status);
//
//        LOG.info("Drive DELETE returned HTTP {} for '{}'", status, spreadsheetId);
//    }
//
//    private String refreshAccessToken(String clientId, String clientSecret,
//                                      String refreshToken) throws IOException {
//        LOG.info("Refreshing access token for clientId: {}", clientId);
//        GoogleCredential credential = new GoogleCredential.Builder()
//                .setTransport(new NetHttpTransport())
//                .setJsonFactory(JacksonFactory.getDefaultInstance())
//                .setClientSecrets(clientId, clientSecret)
//                .build()
//                .setRefreshToken(refreshToken);
//
//        boolean ok = credential.refreshToken();
//        if (!ok || credential.getAccessToken() == null)
//            throw new IOException(
//                    "OAuth2 token refresh failed — check clientId, clientSecret, refreshToken");
//
//        LOG.info("Access token refreshed successfully");
//        return credential.getAccessToken();
//    }
//
//    private Integer getSheetId(String spreadsheetId, String sheetName,
//                               String accessToken, String applicationName) throws IOException {
//        GoogleCredential credential = new GoogleCredential.Builder()
//                .setTransport(new NetHttpTransport())
//                .setJsonFactory(JacksonFactory.getDefaultInstance())
//                .build()
//                .setAccessToken(accessToken);
//
//        Sheets service = new Sheets.Builder(
//                new NetHttpTransport(), JacksonFactory.getDefaultInstance(), credential)
//                .setApplicationName(applicationName != null ? applicationName : "AutoX")
//                .build();
//
//        Spreadsheet spreadsheet = service.spreadsheets().get(spreadsheetId).execute();
//        for (Sheet sheet : spreadsheet.getSheets()) {
//            if (sheetName.equals(sheet.getProperties().getTitle()))
//                return sheet.getProperties().getSheetId();
//        }
//        return null;
//    }
//
//    private JsonNode driveApiGet(String urlStr, String accessToken) throws IOException {
//        URL url = new URL(urlStr);
//        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
//        conn.setRequestMethod("GET");
//        conn.setRequestProperty("Authorization", "Bearer " + accessToken);
//        conn.setRequestProperty("Accept", "application/json");
//
//        int status = conn.getResponseCode();
//        InputStream is = (status >= 200 && status < 300)
//                ? conn.getInputStream() : conn.getErrorStream();
//
//        String body;
//        try (Scanner scanner = new Scanner(is, "UTF-8")) {
//            body = scanner.useDelimiter("\\A").next();
//        }
//        conn.disconnect();
//        return objectMapper.readTree(body);
//    }
//
//    private Spreadsheet buildSpreadsheet(String title,
//                                         List<Map<String, Object>> sheetsData) {
//        Spreadsheet spreadsheet = new Spreadsheet()
//                .setProperties(new SpreadsheetProperties().setTitle(title));
//
//        if (sheetsData != null && !sheetsData.isEmpty()) {
//            List<Sheet> sheets = new ArrayList<>();
//            for (Map<String, Object> sd : sheetsData) {
//                SheetProperties sp = new SheetProperties();
//                Object propsRaw = sd.get("properties");
//                if (propsRaw instanceof Map) {
//                    @SuppressWarnings("unchecked")
//                    Map<String, Object> props = (Map<String, Object>) propsRaw;
//                    if (props.containsKey("title"))
//                        sp.setTitle(props.get("title").toString());
//                }
//                sheets.add(new Sheet().setProperties(sp));
//            }
//            spreadsheet.setSheets(sheets);
//        }
//        return spreadsheet;
//    }
//
//    private int columnLetterToIndex(String column) {
//        int index = 0;
//        for (char c : column.toUpperCase().toCharArray())
//            index = index * 26 + (c - 'A' + 1);
//        return index - 1;
//    }
//
//    private String indexToColumnLetter(int index) {
//        StringBuilder sb = new StringBuilder();
//        index++;
//        while (index > 0) {
//            int rem = (index - 1) % 26;
//            sb.insert(0, (char) ('A' + rem));
//            index = (index - 1) / 26;
//        }
//        return sb.toString();
//    }
//}

package com.example.demo_wanaku.googlesheet;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.api.client.googleapis.auth.oauth2.GoogleCredential;
import com.google.api.client.http.javanet.NetHttpTransport;
import com.google.api.client.json.jackson2.JacksonFactory;
import com.google.api.services.sheets.v4.Sheets;
import com.google.api.services.sheets.v4.model.*;
import org.apache.camel.Exchange;
import org.apache.camel.ProducerTemplate;
import org.apache.camel.builder.RouteBuilder;
import org.apache.camel.component.google.sheets.GoogleSheetsComponent;
import org.apache.camel.component.google.sheets.GoogleSheetsConfiguration;
import org.apache.camel.model.rest.RestBindingMode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

@Component
public class GoogleSheetsRouteBuilder extends RouteBuilder {

    private static final Logger LOG = LoggerFactory.getLogger(GoogleSheetsRouteBuilder.class);
    private final ObjectMapper objectMapper;
    private final Map<String, GoogleSheetsComponent> dynamicComponents = new ConcurrentHashMap<>();
    private final AtomicLong componentCounter = new AtomicLong(0);

    public GoogleSheetsRouteBuilder(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    // =========================================================================
    // ROOT CAUSE — WHY text="" REACHED THE LLM DESPITE CORRECT JAVA LOGS
    // =========================================================================
    //
    // The Java logs showed "getRows → ValueRange with 4 rows" ✅
    // But Wanaku returned text="" to the LLM ❌
    //
    // This is NOT a Java logic bug. It is a serialization bug at the Camel
    // servlet boundary.
    //
    // HOW ServiceNow works (correct pattern):
    //   .process(exchange -> {
    //       String responseBody = exchange.getIn().getBody(String.class);
    //       exchange.getIn().setBody("{\"status\":\"success\",\"data\":" + responseBody + "}");
    //       //                      ↑ body set as a JSON STRING
    //   })
    //   // Camel writes the String as-is → Wanaku receives valid JSON
    //
    // HOW GoogleSheets was broken:
    //   exchange.getIn().setBody(result);   // result = Map<String, Object>
    //   //                      ↑ body set as a Java Map OBJECT
    //
    // With bindingMode=off, Camel does NOT auto-serialize the Map to JSON.
    // It calls Map.toString() which produces Java's debug format:
    //   {success=true, text=Found 4 rows in sheet 'Sheet1':...}
    //                 ↑ note = not : and no quotes — NOT valid JSON
    //
    // Wanaku receives this string and tries to JSON-parse it to extract "text".
    // JSON parsing fails → Wanaku silently returns text="" → LLM sees nothing.
    //
    // THE FIX — two lines at the end of the processor (identical to ServiceNow):
    //   String jsonBody = objectMapper.writeValueAsString(result);  // Map → JSON string
    //   exchange.getIn().setBody(jsonBody);                         // set the STRING
    //
    // Plus a safety-net .marshal().json() after the processor, in case any code
    // path leaves an object in the body.
    // =========================================================================

    @Override
    public void configure() {

        restConfiguration()
                .component("servlet")
                .contextPath("/api/Autox")
                .bindingMode(RestBindingMode.off);

        rest("/googlesheets")
                .post()
                .consumes("application/json")
                .produces("application/json")
                .to("direct:handleGoogleSheets");

        from("direct:handleGoogleSheets")
                .routeId("googleSheetsRoute")
                .log("Processing Google Sheets request: ${body}")
                .unmarshal().json(org.apache.camel.model.dataformat.JsonLibrary.Jackson)
                .process(exchange -> {

                    Map<String, Object> payload = exchange.getIn().getBody(Map.class);

                    // ── Credentials from headers ──────────────────────────────────────
                    String clientId        = exchange.getIn().getHeader("clientId",        String.class);
                    String clientSecret    = exchange.getIn().getHeader("clientSecret",    String.class);
                    String refreshToken    = exchange.getIn().getHeader("refreshToken",    String.class);
                    String applicationName = exchange.getIn().getHeader("applicationName", String.class);

                    // ── Operation fields from body ────────────────────────────────────
                    String operation     = str(payload, "operation");
                    String spreadsheetId = str(payload, "spreadsheetId");
                    String sheetName     = str(payload, "sheetName");
                    String range         = str(payload, "range");

                    // ── Validate ──────────────────────────────────────────────────────
                    if (clientId == null || clientSecret == null || refreshToken == null)
                        throw new IllegalArgumentException(
                                "Missing required credentials in Camel headers: clientId, clientSecret, refreshToken.");
                    if (operation == null)
                        throw new IllegalArgumentException("Missing required body field: 'operation'");

                    // ── Refresh OAuth2 access token ───────────────────────────────────
                    String accessToken = refreshAccessToken(clientId, clientSecret, refreshToken);
                    LOG.info("Access token obtained successfully");

                    // ── Resolve spreadsheet name → ID ─────────────────────────────────
                    if (spreadsheetId != null && !spreadsheetId.trim().isEmpty()
                            && !"createSpreadsheet".equals(operation)) {
                        spreadsheetId = resolveSpreadsheetId(spreadsheetId.trim(), accessToken);
                    }

                    String componentName = null;
                    Map<String, Object> result;

                    try {
                        switch (operation) {

                            // ── createSpreadsheet ─────────────────────────────────────
                            case "createSpreadsheet": {
                                String title = str(payload, "title");
                                if (title == null)
                                    throw new IllegalArgumentException(
                                            "Missing required body field 'title' for createSpreadsheet");

                                @SuppressWarnings("unchecked")
                                List<Map<String, Object>> sheets =
                                        (List<Map<String, Object>>) payload.get("sheets");

                                componentName = registerComponent(clientId, clientSecret, accessToken, applicationName);

                                final String uri = componentName + "://spreadsheets/create";
                                final Spreadsheet spreadsheet = buildSpreadsheet(title, sheets);
                                Exchange out = sendSync(exchange, uri, ex -> {
                                    ex.getIn().setHeader("CamelGoogleSheets.content", spreadsheet);
                                    ex.getIn().setBody(null);
                                });

                                result = buildResult("createSpreadsheet", out.getIn().getBody());
                                result.put("text", "Spreadsheet '" + title + "' created successfully.");
                                break;
                            }

                            // ── deleteSpreadsheet ─────────────────────────────────────
                            case "deleteSpreadsheet": {
                                if (spreadsheetId == null)
                                    throw new IllegalArgumentException(
                                            "Missing 'spreadsheetId' for deleteSpreadsheet");

                                deleteSpreadsheetViaDrive(spreadsheetId, accessToken);
                                LOG.info("Spreadsheet '{}' deleted successfully", spreadsheetId);

                                result = new LinkedHashMap<>();
                                result.put("success",       true);
                                result.put("operation",     "deleteSpreadsheet");
                                result.put("spreadsheetId", spreadsheetId);
                                result.put("text",          "Spreadsheet '" + spreadsheetId + "' deleted successfully.");
                                break;
                            }

                            // ── appendOrUpdateRow (upsert) ────────────────────────────
                            case "appendOrUpdateRow": {
                                requireFields(operation, spreadsheetId, sheetName, range);
                                List<List<Object>> values = requireValues(payload, operation);
                                String lookupColumn = str(payload, "lookupColumn");
                                String lookupValue  = str(payload, "lookupValue");
                                if (lookupColumn == null || lookupValue == null)
                                    throw new IllegalArgumentException(
                                            "Missing 'lookupColumn' or 'lookupValue' for appendOrUpdateRow");

                                componentName = registerComponent(clientId, clientSecret, accessToken, applicationName);

                                String getUri = buildDataUri(componentName, "get", spreadsheetId, sheetName, range);
                                Exchange getRes = sendSync(exchange, getUri, ex -> ex.getIn().setBody(null));
                                ValueRange existingData = getRes.getIn().getBody(ValueRange.class);

                                int columnIndex = lookupColumn.matches("[A-Za-z]+")
                                        ? columnLetterToIndex(lookupColumn.toUpperCase())
                                        : Integer.parseInt(lookupColumn);

                                int rowIndex = -1;
                                if (existingData != null && existingData.getValues() != null) {
                                    List<List<Object>> rows = existingData.getValues();
                                    for (int i = 0; i < rows.size(); i++) {
                                        List<Object> row = rows.get(i);
                                        if (row.size() > columnIndex
                                                && lookupValue.equals(String.valueOf(row.get(columnIndex)))) {
                                            rowIndex = i + 1;
                                            break;
                                        }
                                    }
                                }

                                Exchange out;
                                String action;
                                if (rowIndex > 0) {
                                    String endCol  = indexToColumnLetter(values.get(0).size() - 1);
                                    String upRange = sheetName + "!A" + rowIndex + ":" + endCol + rowIndex;
                                    ValueRange vr  = new ValueRange()
                                            .setRange(upRange)
                                            .setValues(Collections.singletonList(values.get(0)))
                                            .setMajorDimension("ROWS");
                                    String updateUri = buildDataUri(componentName, "update",
                                            spreadsheetId, sheetName, "A" + rowIndex + ":" + endCol + rowIndex);
                                    final String sid1 = spreadsheetId;
                                    out = sendSync(exchange, updateUri, ex -> setDataHeaders(ex, vr, sid1, upRange));
                                    action = "updated at row " + rowIndex;
                                } else {
                                    ValueRange vr = new ValueRange().setValues(values).setMajorDimension("ROWS");
                                    String appendUri = buildDataUri(componentName, "append", spreadsheetId, sheetName, range);
                                    final String sid2 = spreadsheetId;
                                    final String fullRange = sheetName + "!" + range;
                                    out = sendSync(exchange, appendUri, ex -> setDataHeaders(ex, vr, sid2, fullRange));
                                    action = "appended as new row";
                                }
                                result = buildResult("appendOrUpdateRow", out.getIn().getBody());
                                result.put("text", "Row " + action + " in sheet '" + sheetName + "' successfully.");
                                break;
                            }

                            // ── appendRow ─────────────────────────────────────────────
                            case "appendRow": {
                                requireFields(operation, spreadsheetId, sheetName, range);
                                List<List<Object>> values = requireValues(payload, operation);

                                componentName = registerComponent(clientId, clientSecret, accessToken, applicationName);

                                ValueRange vr    = new ValueRange().setValues(values).setMajorDimension("ROWS");
                                String uri       = buildDataUri(componentName, "append", spreadsheetId, sheetName, range);
                                final String sid = spreadsheetId;
                                final String fr  = sheetName + "!" + range;
                                Exchange out     = sendSync(exchange, uri, ex -> setDataHeaders(ex, vr, sid, fr));

                                result = buildResult("appendRow", out.getIn().getBody());
                                result.put("text", values.size() + " row(s) appended to '" + fr + "' successfully.");
                                break;
                            }

                            // ── clearSheet ────────────────────────────────────────────
                            case "clearSheet": {
                                if (spreadsheetId == null)
                                    throw new IllegalArgumentException("Missing 'spreadsheetId' for clearSheet");
                                if (sheetName == null)
                                    throw new IllegalArgumentException("Missing 'sheetName' for clearSheet");

                                componentName = registerComponent(clientId, clientSecret, accessToken, applicationName);

                                String uri = componentName + "://data/clear?spreadsheetId="
                                        + URLEncoder.encode(spreadsheetId, StandardCharsets.UTF_8)
                                        + "&range=" + URLEncoder.encode(sheetName, StandardCharsets.UTF_8);

                                Exchange out = sendSync(exchange, uri, ex -> {
                                    ex.getIn().setHeader("CamelGoogleSheets.clearValuesRequest", new ClearValuesRequest());
                                    ex.getIn().setBody(null);
                                });

                                result = buildResult("clearSheet", out.getIn().getBody());
                                result.put("text", "Sheet '" + sheetName + "' cleared. All data removed successfully.");
                                break;
                            }

                            // ── createSheet ───────────────────────────────────────────
                            case "createSheet": {
                                if (spreadsheetId == null)
                                    throw new IllegalArgumentException("Missing 'spreadsheetId' for createSheet");
                                if (sheetName == null)
                                    throw new IllegalArgumentException("Missing 'sheetName' for createSheet");

                                componentName = registerComponent(clientId, clientSecret, accessToken, applicationName);

                                BatchUpdateSpreadsheetRequest req = new BatchUpdateSpreadsheetRequest()
                                        .setRequests(Collections.singletonList(
                                                new Request().setAddSheet(new AddSheetRequest()
                                                        .setProperties(new SheetProperties().setTitle(sheetName)))));
                                String uri = componentName + "://spreadsheets/batchUpdate?spreadsheetId="
                                        + URLEncoder.encode(spreadsheetId, StandardCharsets.UTF_8);

                                Exchange out = sendSync(exchange, uri, ex -> {
                                    ex.getIn().setHeader("CamelGoogleSheets.batchUpdateSpreadsheetRequest", req);
                                    ex.getIn().setBody(null);
                                });

                                result = buildResult("createSheet", out.getIn().getBody());
                                result.put("text", "Sheet tab '" + sheetName + "' created successfully.");
                                break;
                            }

                            // ── deleteSheet ───────────────────────────────────────────
                            case "deleteSheet": {
                                if (spreadsheetId == null)
                                    throw new IllegalArgumentException("Missing 'spreadsheetId' for deleteSheet");
                                if (sheetName == null)
                                    throw new IllegalArgumentException("Missing 'sheetName' for deleteSheet");

                                Integer sheetId = getSheetId(spreadsheetId, sheetName, accessToken, applicationName);
                                if (sheetId == null)
                                    throw new IllegalArgumentException("Sheet tab not found: '" + sheetName + "'");

                                componentName = registerComponent(clientId, clientSecret, accessToken, applicationName);

                                BatchUpdateSpreadsheetRequest req = new BatchUpdateSpreadsheetRequest()
                                        .setRequests(Collections.singletonList(
                                                new Request().setDeleteSheet(
                                                        new DeleteSheetRequest().setSheetId(sheetId))));
                                String uri = componentName + "://spreadsheets/batchUpdate?spreadsheetId="
                                        + URLEncoder.encode(spreadsheetId, StandardCharsets.UTF_8);

                                Exchange out = sendSync(exchange, uri, ex -> {
                                    ex.getIn().setHeader("CamelGoogleSheets.batchUpdateSpreadsheetRequest", req);
                                    ex.getIn().setBody(null);
                                });

                                result = buildResult("deleteSheet", out.getIn().getBody());
                                result.put("text", "Sheet tab '" + sheetName + "' deleted successfully.");
                                break;
                            }

                            // ── deleteRowsOrColumns ───────────────────────────────────
                            case "deleteRowsOrColumns": {
                                if (spreadsheetId == null)
                                    throw new IllegalArgumentException("Missing 'spreadsheetId' for deleteRowsOrColumns");
                                if (sheetName == null)
                                    throw new IllegalArgumentException("Missing 'sheetName' for deleteRowsOrColumns");

                                String dimension = str(payload, "dimension");
                                if (dimension == null)
                                    throw new IllegalArgumentException("Missing 'dimension'. Use \"ROWS\" or \"COLUMNS\".");
                                dimension = dimension.toUpperCase();
                                if (!dimension.equals("ROWS") && !dimension.equals("COLUMNS"))
                                    throw new IllegalArgumentException("'dimension' must be \"ROWS\" or \"COLUMNS\"");

                                Integer startIndex = intVal(payload, "startIndex");
                                Integer endIndex   = intVal(payload, "endIndex");
                                if (startIndex == null || endIndex == null)
                                    throw new IllegalArgumentException("Missing 'startIndex' or 'endIndex'");
                                if (startIndex < 0 || endIndex <= startIndex)
                                    throw new IllegalArgumentException(
                                            "'startIndex' must be >= 0 and 'endIndex' must be > 'startIndex'");

                                Integer sheetId = getSheetId(spreadsheetId, sheetName, accessToken, applicationName);
                                if (sheetId == null)
                                    throw new IllegalArgumentException("Sheet tab not found: '" + sheetName + "'");

                                componentName = registerComponent(clientId, clientSecret, accessToken, applicationName);

                                final String finalDim   = dimension;
                                final int    finalStart = startIndex;
                                final int    finalEnd   = endIndex;

                                BatchUpdateSpreadsheetRequest req = new BatchUpdateSpreadsheetRequest()
                                        .setRequests(Collections.singletonList(
                                                new Request().setDeleteDimension(
                                                        new DeleteDimensionRequest()
                                                                .setRange(new DimensionRange()
                                                                        .setSheetId(sheetId)
                                                                        .setDimension(finalDim)
                                                                        .setStartIndex(finalStart)
                                                                        .setEndIndex(finalEnd)))));
                                String uri = componentName + "://spreadsheets/batchUpdate?spreadsheetId="
                                        + URLEncoder.encode(spreadsheetId, StandardCharsets.UTF_8);

                                Exchange out = sendSync(exchange, uri, ex -> {
                                    ex.getIn().setHeader("CamelGoogleSheets.batchUpdateSpreadsheetRequest", req);
                                    ex.getIn().setBody(null);
                                });

                                result = buildResult("deleteRowsOrColumns", out.getIn().getBody());
                                result.put("text", (finalEnd - finalStart) + " " + finalDim.toLowerCase()
                                        + " (index " + finalStart + " to " + (finalEnd - 1)
                                        + ") deleted from sheet '" + sheetName + "' successfully.");
                                break;
                            }

                            // ── getRows ───────────────────────────────────────────────
                            case "getRows": {
                                if (spreadsheetId == null)
                                    throw new IllegalArgumentException("Missing 'spreadsheetId' for getRows");
                                if (sheetName == null)
                                    throw new IllegalArgumentException("Missing 'sheetName' for getRows");

                                componentName = registerComponent(clientId, clientSecret, accessToken, applicationName);

                                String uri = componentName + "://data/get?spreadsheetId="
                                        + URLEncoder.encode(spreadsheetId, StandardCharsets.UTF_8)
                                        + "&range=" + URLEncoder.encode(sheetName, StandardCharsets.UTF_8);

                                Exchange out = sendSync(exchange, uri, ex -> ex.getIn().setBody(null));

                                Object responseBody = out.getIn().getBody();
                                LOG.info("getRows response type : {}",
                                        responseBody != null ? responseBody.getClass().getName() : "null");
                                LOG.info("getRows response body : {}", responseBody);

                                result = buildGetRowsResult(responseBody, sheetName);
                                break;
                            }

                            // ── updateRow ─────────────────────────────────────────────
                            case "updateRow": {
                                requireFields(operation, spreadsheetId, sheetName, range);
                                List<List<Object>> values = requireValues(payload, operation);

                                componentName = registerComponent(clientId, clientSecret, accessToken, applicationName);

                                String fullRange = sheetName + "!" + range;
                                ValueRange vr    = new ValueRange().setRange(fullRange).setValues(values).setMajorDimension("ROWS");
                                String uri       = buildDataUri(componentName, "update", spreadsheetId, sheetName, range);
                                final String sid = spreadsheetId;
                                Exchange out     = sendSync(exchange, uri, ex -> setDataHeaders(ex, vr, sid, fullRange));

                                result = buildResult("updateRow", out.getIn().getBody());
                                result.put("text", "Row(s) updated successfully at range '" + fullRange + "'.");
                                break;
                            }

                            default:
                                throw new IllegalArgumentException(
                                        "Unsupported operation: '" + operation + "'. Supported: "
                                                + "createSpreadsheet, deleteSpreadsheet, appendOrUpdateRow, "
                                                + "appendRow, clearSheet, createSheet, deleteSheet, "
                                                + "deleteRowsOrColumns, getRows, updateRow");
                        }

                    } finally {
                        if (componentName != null) {
                            try {
                                GoogleSheetsComponent comp = dynamicComponents.remove(componentName);
                                if (comp != null) {
                                    getContext().removeComponent(componentName);
                                    LOG.info("Removed dynamic component: {}", componentName);
                                }
                            } catch (Exception e) {
                                LOG.warn("Error removing component {}: {}. Continuing.", componentName, e.getMessage());
                            }
                        }
                    }

                    // ══════════════════════════════════════════════════════════════════
                    // THE CRITICAL FIX
                    // ══════════════════════════════════════════════════════════════════
                    // Convert Map → proper JSON String using ObjectMapper, then set it
                    // as the body. This mirrors the ServiceNow pattern exactly.
                    //
                    // Without this, Camel writes Map.toString() → invalid JSON →
                    // Wanaku JSON parse fails → text="" → LLM sees empty response.
                    // ══════════════════════════════════════════════════════════════════
                    String jsonBody = objectMapper.writeValueAsString(result);
                    LOG.info("Response JSON ({} chars): {}", jsonBody.length(), jsonBody);

                    exchange.getIn().setBody(jsonBody);                      // ← String, not Map
                    exchange.getIn().setHeader(Exchange.HTTP_RESPONSE_CODE, 200);
                    exchange.getIn().setHeader("Content-Type", "application/json");
                })
                // Safety net: marshals any leftover object body to JSON
                .marshal().json(org.apache.camel.model.dataformat.JsonLibrary.Jackson);
    }

    // ==========================================================================
    // SYNCHRONOUS SEND
    // ==========================================================================

    @FunctionalInterface
    interface ExchangeConfigurer {
        void configure(Exchange exchange);
    }

    private Exchange sendSync(Exchange originalExchange, String uri, ExchangeConfigurer configurer) {
        ProducerTemplate producer = getContext().createProducerTemplate();
        try {
            Exchange copy = originalExchange.copy();
            copy.getIn().removeHeaders("*");
            configurer.configure(copy);
            LOG.debug("sendSync → {}", uri);
            Exchange result = producer.send(uri, copy);
            if (result.getException() != null)
                throw new RuntimeException("Google Sheets call failed: "
                        + result.getException().getMessage(), result.getException());
            return result;
        } finally {
            try { producer.stop(); } catch (Exception ignore) {}
        }
    }

    // ==========================================================================
    // RESULT BUILDERS
    // ==========================================================================

    /**
     * getRows-specific result builder.
     * Handles ValueRange object, JSON string, and null (empty sheet).
     * Always sets a non-empty human-readable "text" field.
     */
    private Map<String, Object> buildGetRowsResult(Object responseBody, String sheetName) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success",   true);
        result.put("operation", "getRows");

        // Case 1 — Camel SDK returned a proper ValueRange object
        if (responseBody instanceof ValueRange vr) {
            List<List<Object>> vals = vr.getValues();
            result.put("range",    vr.getRange());
            result.put("values",   vals);
            result.put("rowCount", vals != null ? vals.size() : 0);
            result.put("text",     buildTextSummary(vals, sheetName));
            LOG.info("getRows result built — rows: {}", vals != null ? vals.size() : 0);
            return result;
        }

        // Case 2 — response came back as a JSON string
        if (responseBody != null) {
            String bodyStr = responseBody.toString().trim();
            if (!bodyStr.isEmpty() && (bodyStr.startsWith("{") || bodyStr.startsWith("["))) {
                try {
                    JsonNode node       = objectMapper.readTree(bodyStr);
                    JsonNode valuesNode = node.path("values");
                    if (!valuesNode.isMissingNode() && valuesNode.isArray()) {
                        List<List<Object>> vals = objectMapper.convertValue(
                                valuesNode,
                                objectMapper.getTypeFactory()
                                        .constructCollectionType(List.class,
                                                objectMapper.getTypeFactory()
                                                        .constructCollectionType(List.class, Object.class)));
                        result.put("range",    node.path("range").asText(null));
                        result.put("values",   vals);
                        result.put("rowCount", vals.size());
                        result.put("text",     buildTextSummary(vals, sheetName));
                        return result;
                    }
                } catch (Exception parseEx) {
                    LOG.warn("Could not parse getRows response as JSON: {}", parseEx.getMessage());
                }
            }
            result.put("rowCount", 0);
            result.put("text", "Response from sheet '" + sheetName + "': " + bodyStr);
            return result;
        }

        // Case 3 — null body → sheet is empty
        result.put("values",   Collections.emptyList());
        result.put("rowCount", 0);
        result.put("text",     "Sheet '" + sheetName + "' is empty — no data found.");
        return result;
    }

    /**
     * Generic result builder for non-getRows operations.
     * Caller must override "text" with an operation-specific message.
     */
    private Map<String, Object> buildResult(String operation, Object responseBody) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success",   true);
        result.put("operation", operation);

        if (responseBody instanceof ValueRange vr) {
            List<List<Object>> vals = vr.getValues();
            result.put("range",    vr.getRange());
            result.put("values",   vals);
            result.put("rowCount", vals != null ? vals.size() : 0);
        } else if (responseBody != null) {
            result.put("response", responseBody.toString());
        }

        result.put("text", operation + " completed successfully.");
        return result;
    }

    /**
     * Converts rows into a human-readable plain-text summary.
     * This is the string Wanaku surfaces to the LLM — never null, never empty.
     */
    private String buildTextSummary(List<List<Object>> vals, String sheetName) {
        if (vals == null || vals.isEmpty())
            return "Sheet '" + sheetName + "' is empty — no data found.";

        StringBuilder sb = new StringBuilder();
        sb.append("Found ").append(vals.size()).append(" row(s) in sheet '")
                .append(sheetName).append("':\n\n");

        int limit = Math.min(vals.size(), 50);
        for (int i = 0; i < limit; i++) {
            sb.append("Row ").append(i + 1).append(": ").append(vals.get(i)).append("\n");
        }
        if (vals.size() > limit) {
            sb.append("\n... and ").append(vals.size() - limit).append(" more row(s).");
        }
        return sb.toString();
    }

    // ==========================================================================
    // REGISTER A SHORT-LIVED GoogleSheetsComponent
    // ==========================================================================

    private String registerComponent(String clientId, String clientSecret,
                                     String accessToken, String applicationName) {
        GoogleSheetsConfiguration config = new GoogleSheetsConfiguration();
        config.setClientId(clientId);
        config.setClientSecret(clientSecret);
        config.setAccessToken(accessToken);
        config.setApplicationName(
                (applicationName != null && !applicationName.isBlank()) ? applicationName : "AutoX");

        GoogleSheetsComponent component = new GoogleSheetsComponent(getContext());
        component.setConfiguration(config);

        String name = "gs-" + componentCounter.incrementAndGet()
                + "-" + Long.toHexString(System.nanoTime());
        dynamicComponents.put(name, component);
        getContext().addComponent(name, component);
        LOG.debug("Registered dynamic component: {}", name);
        return name;
    }

    // ==========================================================================
    // HELPERS
    // ==========================================================================

    private String buildDataUri(String componentName, String method,
                                String spreadsheetId, String sheetName, String range) {
        StringBuilder sb = new StringBuilder(componentName + "://data/" + method);
        boolean first = true;
        if (spreadsheetId != null) {
            sb.append("?spreadsheetId=").append(URLEncoder.encode(spreadsheetId, StandardCharsets.UTF_8));
            first = false;
        }
        if (sheetName != null && range != null) {
            sb.append(first ? "?" : "&").append("range=")
                    .append(URLEncoder.encode(sheetName + "!" + range, StandardCharsets.UTF_8));
        }
        return sb.toString();
    }

    private void setDataHeaders(Exchange exchange, ValueRange vr,
                                String spreadsheetId, String fullRange) {
        exchange.getIn().setBody(vr);
        exchange.getIn().setHeader("CamelGoogleSheets.spreadsheetId",   spreadsheetId);
        exchange.getIn().setHeader("CamelGoogleSheets.range",            fullRange);
        exchange.getIn().setHeader("CamelGoogleSheets.values",           vr);
        exchange.getIn().setHeader("CamelGoogleSheets.valueInputOption", "USER_ENTERED");
        exchange.getIn().setHeader("CamelGoogleSheets.majorDimension",   "ROWS");
    }

    private void requireFields(String op, String spreadsheetId, String sheetName, String range) {
        if (spreadsheetId == null) throw new IllegalArgumentException("Missing 'spreadsheetId' for " + op);
        if (sheetName == null)     throw new IllegalArgumentException("Missing 'sheetName' for " + op);
        if (range == null)         throw new IllegalArgumentException("Missing 'range' for " + op);
    }

    @SuppressWarnings("unchecked")
    private List<List<Object>> requireValues(Map<String, Object> payload, String operation) {
        Object raw = payload.getOrDefault("values", payload.get("data"));
        if (!(raw instanceof List) || ((List<?>) raw).isEmpty())
            throw new IllegalArgumentException("Missing or empty 'values' for " + operation);
        return (List<List<Object>>) raw;
    }

    private String str(Map<String, Object> map, String key) {
        Object v = map.get(key);
        if (v == null) return null;
        String s = v.toString().trim();
        return s.isEmpty() ? null : s;
    }

    private Integer intVal(Map<String, Object> map, String key) {
        Object v = map.get(key);
        if (v == null) return null;
        if (v instanceof Number) return ((Number) v).intValue();
        try { return Integer.parseInt(v.toString().trim()); }
        catch (NumberFormatException e) { return null; }
    }

    private String resolveSpreadsheetId(String nameOrId, String accessToken) throws Exception {
        if (isSpreadsheetId(nameOrId)) {
            LOG.info("'{}' is already a spreadsheet ID — skipping resolution", nameOrId);
            return nameOrId;
        }
        LOG.info("Resolving spreadsheet name '{}' to ID via Drive API", nameOrId);

        String query = URLEncoder.encode(
                "name = '" + nameOrId.replace("'", "\\'") + "'"
                        + " and mimeType = 'application/vnd.google-apps.spreadsheet'"
                        + " and trashed = false",
                StandardCharsets.UTF_8);
        String urlStr = "https://www.googleapis.com/drive/v3/files"
                + "?q=" + query + "&fields=files(id,name)&pageSize=10";

        JsonNode root = driveApiGet(urlStr, accessToken);

        if (root.has("error"))
            throw new IllegalArgumentException("Google Drive API error resolving '" + nameOrId + "': "
                    + root.path("error").path("message").asText());

        JsonNode files = root.path("files");
        if (!files.isArray() || files.size() == 0)
            throw new IllegalArgumentException("No spreadsheet named '" + nameOrId + "' found in Google Drive.");

        if (files.size() > 1)
            LOG.warn("Multiple spreadsheets named '{}' — using the first match.", nameOrId);

        String id = files.get(0).path("id").asText();
        LOG.info("Resolved '{}' -> ID '{}'", nameOrId, id);
        return id;
    }

    private boolean isSpreadsheetId(String value) {
        return value != null && value.matches("^[a-zA-Z0-9_-]{25,50}$");
    }

    private void deleteSpreadsheetViaDrive(String spreadsheetId, String accessToken) throws IOException {
        String urlStr = "https://www.googleapis.com/drive/v3/files/"
                + URLEncoder.encode(spreadsheetId, StandardCharsets.UTF_8);
        URL url = new URL(urlStr);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestMethod("DELETE");
        conn.setRequestProperty("Authorization", "Bearer " + accessToken);
        int status = conn.getResponseCode();
        conn.disconnect();
        if (status != 204 && status != 404)
            throw new IOException("Failed to delete spreadsheet '" + spreadsheetId
                    + "'. Drive API returned HTTP " + status);
        LOG.info("Drive DELETE returned HTTP {} for '{}'", status, spreadsheetId);
    }

    private String refreshAccessToken(String clientId, String clientSecret,
                                      String refreshToken) throws IOException {
        GoogleCredential credential = new GoogleCredential.Builder()
                .setTransport(new NetHttpTransport())
                .setJsonFactory(JacksonFactory.getDefaultInstance())
                .setClientSecrets(clientId, clientSecret)
                .build()
                .setRefreshToken(refreshToken);
        boolean ok = credential.refreshToken();
        if (!ok || credential.getAccessToken() == null)
            throw new IOException("OAuth2 token refresh failed — check clientId, clientSecret, refreshToken");
        LOG.info("Access token refreshed successfully");
        return credential.getAccessToken();
    }

    private Integer getSheetId(String spreadsheetId, String sheetName,
                               String accessToken, String applicationName) throws IOException {
        GoogleCredential credential = new GoogleCredential.Builder()
                .setTransport(new NetHttpTransport())
                .setJsonFactory(JacksonFactory.getDefaultInstance())
                .build()
                .setAccessToken(accessToken);

        Sheets service = new Sheets.Builder(
                new NetHttpTransport(), JacksonFactory.getDefaultInstance(), credential)
                .setApplicationName(
                        (applicationName != null && !applicationName.isBlank()) ? applicationName : "AutoX")
                .build();

        Spreadsheet spreadsheet = service.spreadsheets().get(spreadsheetId).execute();
        for (Sheet sheet : spreadsheet.getSheets()) {
            if (sheetName.equals(sheet.getProperties().getTitle()))
                return sheet.getProperties().getSheetId();
        }
        return null;
    }

    private JsonNode driveApiGet(String urlStr, String accessToken) throws IOException {
        URL url = new URL(urlStr);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestMethod("GET");
        conn.setRequestProperty("Authorization", "Bearer " + accessToken);
        conn.setRequestProperty("Accept", "application/json");
        int status = conn.getResponseCode();
        InputStream is = (status >= 200 && status < 300)
                ? conn.getInputStream() : conn.getErrorStream();
        String body;
        try (Scanner scanner = new Scanner(is, StandardCharsets.UTF_8)) {
            body = scanner.useDelimiter("\\A").next();
        }
        conn.disconnect();
        return objectMapper.readTree(body);
    }

    private Spreadsheet buildSpreadsheet(String title, List<Map<String, Object>> sheetsData) {
        Spreadsheet spreadsheet = new Spreadsheet()
                .setProperties(new SpreadsheetProperties().setTitle(title));
        if (sheetsData != null && !sheetsData.isEmpty()) {
            List<Sheet> sheets = new ArrayList<>();
            for (Map<String, Object> sd : sheetsData) {
                SheetProperties sp = new SheetProperties();
                Object propsRaw = sd.get("properties");
                if (propsRaw instanceof Map) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> props = (Map<String, Object>) propsRaw;
                    if (props.containsKey("title")) sp.setTitle(props.get("title").toString());
                }
                sheets.add(new Sheet().setProperties(sp));
            }
            spreadsheet.setSheets(sheets);
        }
        return spreadsheet;
    }

    private int columnLetterToIndex(String column) {
        int index = 0;
        for (char c : column.toUpperCase().toCharArray())
            index = index * 26 + (c - 'A' + 1);
        return index - 1;
    }

    private String indexToColumnLetter(int index) {
        StringBuilder sb = new StringBuilder();
        index++;
        while (index > 0) {
            int rem = (index - 1) % 26;
            sb.insert(0, (char) ('A' + rem));
            index = (index - 1) / 26;
        }
        return sb.toString();
    }
}