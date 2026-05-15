//****************************working wanaku and postman service now code**********************
//package com.example.demo_wanaku.Servicenow.Route;
//
//import com.fasterxml.jackson.databind.ObjectMapper;
//import org.apache.camel.Exchange;
//import org.apache.camel.builder.RouteBuilder;
//import org.apache.camel.model.rest.RestBindingMode;
//import org.slf4j.Logger;
//import org.slf4j.LoggerFactory;
//import org.springframework.stereotype.Component;
//
//import java.net.URLDecoder;
//import java.nio.charset.StandardCharsets;
//import java.util.*;
//
//@Component
//public class ServiceNowRouteBuilder extends RouteBuilder {
//
//    private static final Logger LOG = LoggerFactory.getLogger(ServiceNowRouteBuilder.class);
//    private final ObjectMapper objectMapper;
//
//    public ServiceNowRouteBuilder(ObjectMapper objectMapper) {
//        this.objectMapper = objectMapper;
//    }
//
//    @Override
//    public void configure() {
//
//        restConfiguration()
//                .component("servlet")
//                .contextPath("/api/Autox")
//                .bindingMode(RestBindingMode.off);
//
//        // ORIGINAL ROUTE - Accepts JSON body (for direct HTTP calls)
//        rest("/servicenow")
//                .post()
//                .consumes("application/json")
//                .produces("application/json")
//                .to("direct:handleServiceNowJson");
//
//        // NEW ROUTE - Accepts multiple HTTP methods (for Wanaku tool calls)
//        rest("/servicenow/tool")
//                .get()
//                .id("servicenow-tool-get")
//                .produces("application/json")
//                .to("direct:handleServiceNowFromHeaders");
//
//        rest("/servicenow/tool")
//                .post()
//                .id("servicenow-tool-post")
//                .produces("application/json")
//                .to("direct:handleServiceNowFromHeaders");
//
//        rest("/servicenow/tool")
//                .put()
//                .id("servicenow-tool-put")
//                .produces("application/json")
//                .to("direct:handleServiceNowFromHeaders");
//
//        rest("/servicenow/tool")
//                .delete()
//                .id("servicenow-tool-delete")
//                .produces("application/json")
//                .to("direct:handleServiceNowFromHeaders");
//
//        // Handler for JSON body requests
//        from("direct:handleServiceNowJson")
//                .routeId("serviceNowRoute")
//                .log("Incoming ServiceNow JSON request: ${body}")
//                .unmarshal().json(org.apache.camel.model.dataformat.JsonLibrary.Jackson)
//                .to("direct:processServiceNow");
//
//        // Handler for query parameter/header requests (from Wanaku)
//        from("direct:handleServiceNowFromHeaders")
//                .log("===== WANAKU REQUEST DEBUG =====")
//                .log("HTTP Method: ${header.CamelHttpMethod}")
//                .log("Content-Type: ${header.Content-Type}")
//                .log("Query String: ${header.CamelHttpQuery}")
//                .log("All Headers: ${headers}")
//                .log("Body: ${body}")
//                .log("================================")
//                .process(exchange -> {
//                    // Build JSON from query parameters and headers
//                    Map<String, Object> body = new HashMap<>();
//                    Map<String, Object> headers = exchange.getIn().getHeaders();
//
//                    // First, parse query parameters if present
//                    String queryString = (String) headers.get("CamelHttpQuery");
//                    if (queryString != null && !queryString.isEmpty()) {
//                        LOG.info("Processing query parameters: {}", queryString);
//                        String[] params = queryString.split("&");
//                        for (String param : params) {
//                            String[] keyValue = param.split("=", 2);
//                            if (keyValue.length == 2) {
//                                String key = keyValue[0];
//                                String value = URLDecoder.decode(keyValue[1], StandardCharsets.UTF_8);
//                                if (value != null && !value.isEmpty() && !"null".equals(value)) {
//                                    body.put(key, value);
//                                    LOG.info("Query param: {} = {}", key, value);
//                                }
//                            }
//                        }
//                    }
//
//                    LOG.info("Built request body from query params and headers: {}", body);
//                    exchange.getIn().setBody(body);
//                })
//                .to("direct:processServiceNow");
//
//        // Common processing logic
//        from("direct:processServiceNow")
//                .routeId("processServiceNow")
//                .log("Processing ServiceNow request: ${body}")
//                .process(exchange -> {
//                    Map<String, Object> body = exchange.getIn().getBody(Map.class);
//
//                    if (body == null || body.isEmpty()) {
//                        throw new IllegalArgumentException("Request body cannot be empty");
//                    }
//
//                    /* -------------------------------
//                     * Extract CONFIG fields
//                     * ------------------------------- */
//                    String username = (String) body.remove("username");
//                    String password = (String) body.remove("password");
//                    String serviceNowUrl = (String) body.remove("serviceNowUrl");
//                    String operation = (String) body.remove("operation"); // create, read, update, delete
//                    String objectType = (String) body.remove("object"); // e.g., "Incident"
//
//                    if (username == null || password == null || serviceNowUrl == null) {
//                        throw new IllegalArgumentException(
//                                "Missing required ServiceNow configuration fields: username, password, or serviceNowUrl");
//                    }
//
//                    // Default to "create" if not specified
//                    if (operation == null) {
//                        operation = "create";
//                    }
//
//                    // Default to "Incident" if not specified
//                    if (objectType == null) {
//                        objectType = "Incident";
//                    }
//
//                    /* -------------------------------
//                     * Add Basic Auth header
//                     * ------------------------------- */
//                    String auth = username + ":" + password;
//                    String encodedAuth = Base64.getEncoder().encodeToString(auth.getBytes());
//                    exchange.getIn().setHeader("Authorization", "Basic " + encodedAuth);
//                    exchange.getIn().setHeader("Content-Type", "application/json");
//
//                    /* -------------------------------
//                     * Determine HTTP Method
//                     * ------------------------------- */
//                    String httpMethod = "POST"; // default for create
//                    if ("read".equalsIgnoreCase(operation)) {
//                        httpMethod = "GET";
//                    } else if ("update".equalsIgnoreCase(operation)) {
//                        httpMethod = "PUT";
//                    } else if ("delete".equalsIgnoreCase(operation)) {
//                        httpMethod = "DELETE";
//                    }
//
//                    /* -------------------------------
//                     * Handle Record ID for update/delete/read
//                     * ------------------------------- */
//                    Object sysId = body.remove("sys_id");
//                    String endpoint = serviceNowUrl + "/api/now/table/" + objectType.toLowerCase();
//
//                    if (sysId != null &&
//                            ("update".equalsIgnoreCase(operation) ||
//                                    "delete".equalsIgnoreCase(operation) ||
//                                    "read".equalsIgnoreCase(operation))) {
//                        endpoint = endpoint + "/" + sysId;
//                    }
//
//                    /* -------------------------------
//                     * Remaining fields = ServiceNow payload
//                     * ------------------------------- */
//                    Map<String, Object> serviceNowData = new HashMap<>(body);
//                    Map<String, Object> transformedPayload = new HashMap<>();
//
//                    // Transform custom fields (add u_ prefix) - only for create/update
//                    if ("create".equalsIgnoreCase(operation) || "update".equalsIgnoreCase(operation)) {
//                        for (Map.Entry<String, Object> entry : serviceNowData.entrySet()) {
//                            String key = entry.getKey();
//                            Object value = entry.getValue();
//
//                            if (isCustomField(key)) {
//                                String customKey = "u_" + key.toLowerCase();
//                                transformedPayload.put(customKey, value);
//                            } else {
//                                transformedPayload.put(key, value);
//                            }
//                        }
//                    }
//
//                    LOG.info("ServiceNow Operation: {}", operation);
//                    LOG.info("ServiceNow Object Type: {}", objectType);
//                    LOG.info("ServiceNow URL: {}", endpoint);
//                    LOG.info("ServiceNow HTTP Method: {}", httpMethod);
//                    LOG.info("ServiceNow Transformed Payload: {}", transformedPayload);
//
//                    // Set headers
//                    exchange.getIn().setHeader("serviceNowEndpoint", endpoint);
//                    exchange.getIn().setHeader("httpMethod", httpMethod);
//                    exchange.getIn().setHeader("operation", operation);
//
//                    // Set body only for create/update operations
//                    if ("create".equalsIgnoreCase(operation) || "update".equalsIgnoreCase(operation)) {
//                        exchange.getIn().setBody(objectMapper.writeValueAsString(transformedPayload));
//                    } else {
//                        exchange.getIn().setBody(""); // Empty body for GET/DELETE
//                    }
//                })
//                .toD("${header.serviceNowEndpoint}?bridgeEndpoint=true&httpMethod=${header.httpMethod}")
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
//                .choice()
//                .when(simple("${header.operation} == 'read'"))
//                .log("ServiceNow READ response: ${body}")
//                .process(exchange -> {
//                    String responseBody = exchange.getIn().getBody(String.class);
//                    String successResponse = String.format(
//                            "{\"status\":\"success\", \"operation\":\"read\", \"data\":%s}",
//                            responseBody
//                    );
//                    exchange.getIn().setBody(successResponse);
//                })
//                .when(simple("${header.operation} == 'delete'"))
//                .log("ServiceNow DELETE response: ${body}")
//                .setBody(simple("{\"status\":\"success\", \"operation\":\"delete\", \"message\":\"Record deleted successfully\"}"))
//                .when(simple("${header.operation} == 'update'"))
//                .log("ServiceNow UPDATE response: ${body}")
//                .process(exchange -> {
//                    String responseBody = exchange.getIn().getBody(String.class);
//                    String successResponse = String.format(
//                            "{\"status\":\"success\", \"operation\":\"update\", \"message\":\"Record updated successfully\", \"response\":%s}",
//                            responseBody
//                    );
//                    exchange.getIn().setBody(successResponse);
//                })
//                .otherwise()
//                .log("ServiceNow CREATE response: ${body}")
//                .process(exchange -> {
//                    String responseBody = exchange.getIn().getBody(String.class);
//                    String successResponse = String.format(
//                            "{\"status\":\"success\", \"operation\":\"create\", \"message\":\"Record created successfully\", \"response\":%s}",
//                            responseBody
//                    );
//                    exchange.getIn().setBody(successResponse);
//                })
//                .end();
//    }
//
//    private boolean isCustomField(String key) {
//        Set<String> standardFields = new HashSet<>();
//        // Incident standard fields
//        standardFields.add("short_description");
//        standardFields.add("description");
//        standardFields.add("category");
//        standardFields.add("subcategory");
//        standardFields.add("urgency");
//        standardFields.add("impact");
//        standardFields.add("priority");
//        standardFields.add("assignment_group");
//        standardFields.add("assigned_to");
//        standardFields.add("caller_id");
//        standardFields.add("opened_by");
//        standardFields.add("state");
//        standardFields.add("close_code");
//        standardFields.add("close_notes");
//        standardFields.add("work_notes");
//        standardFields.add("additional_comments");
//        standardFields.add("contact_type");
//        standardFields.add("location");
//        standardFields.add("cmdb_ci");
//        standardFields.add("business_service");
//        standardFields.add("company");
//        standardFields.add("resolved_by");
//        standardFields.add("resolved_at");
//        standardFields.add("closed_by");
//        standardFields.add("closed_at");
//
//        return !standardFields.contains(key);
//    }
//}
//*********************************Below is the working code with the camel capabilities and with the wanaku and custom field***************************

//
//package com.example.demo_wanaku.Servicenow.Route;
//
//import com.fasterxml.jackson.core.type.TypeReference;
//import com.fasterxml.jackson.databind.ObjectMapper;
//import org.apache.camel.Exchange;
//import org.apache.camel.builder.RouteBuilder;
//import org.apache.camel.model.rest.RestBindingMode;
//import org.slf4j.Logger;
//import org.slf4j.LoggerFactory;
//import org.springframework.stereotype.Component;
//
//import java.util.*;
//
//@Component
//public class ServiceNowRouteBuilder extends RouteBuilder {
//
//    private static final Logger LOG = LoggerFactory.getLogger(ServiceNowRouteBuilder.class);
//    private final ObjectMapper objectMapper;
//
//    // Standard ServiceNow fields that do NOT need the u_ prefix
//    private static final Set<String> STANDARD_FIELDS = new HashSet<>(Arrays.asList(
//            "short_description", "description", "category", "urgency", "impact",
//            "assignment_group", "caller_id", "opened_by", "priority", "state",
//            "subcategory", "contact_type", "location", "cmdb_ci", "business_service",
//            "due_date", "work_notes", "comments", "close_notes", "close_code",
//            "resolved_by", "resolved_at", "sys_id", "number", "parent"
//    ));
//
//    public ServiceNowRouteBuilder(ObjectMapper objectMapper) {
//        this.objectMapper = objectMapper;
//    }
//
//    @Override
//    public void configure() {
//
//        restConfiguration()
//                .component("servlet")
//                .contextPath("/api/Autox")
//                .bindingMode(RestBindingMode.off);
//
//        rest("/servicenow")
//                .post()
//                .consumes("application/json")
//                .produces("application/json")
//                .to("direct:handleServiceNowJson");
//
//        from("direct:handleServiceNowJson")
//                .routeId("servicenow-json-route")
//                .log("Incoming ServiceNow JSON request: ${body}")
//
//                // Convert JSON → Map
//                .unmarshal().json(org.apache.camel.model.dataformat.JsonLibrary.Jackson)
//
//                .process(exchange -> {
//                    @SuppressWarnings("unchecked")
//                    Map<String, Object> body = exchange.getIn().getBody(Map.class);
//
//                    if (body == null || body.isEmpty()) {
//                        throw new IllegalArgumentException("Request body cannot be empty or failed to parse");
//                    }
//
//                    // ── Extract CONFIG fields ──
//                    String username      = (String) body.remove("username");
//                    String password      = (String) body.remove("password");
//                    String serviceNowUrl = (String) body.remove("serviceNowUrl");
//                    String operation     = (String) body.remove("operation");
//                    String objectType    = (String) body.remove("object");
//
//                    // ── Remove customFields from body (may be broken if embedded in simple: template)
//                    //    Always read the clean value from the original Camel message header instead ──
//                    body.remove("customFields");
//                    String customFieldsJson = exchange.getIn().getHeader("customFields", String.class);
//
//                    // ── Validate required fields ──
//                    if (username == null || username.trim().isEmpty() ||
//                            password == null || password.trim().isEmpty() ||
//                            serviceNowUrl == null || serviceNowUrl.trim().isEmpty()) {
//                        throw new IllegalArgumentException(
//                                "Missing required ServiceNow fields: username, password, serviceNowUrl");
//                    }
//
//                    // Default values
//                    if (operation == null || operation.trim().isEmpty()) {
//                        operation = "create";
//                    }
//                    if (objectType == null || objectType.trim().isEmpty()) {
//                        objectType = "incident";
//                    }
//
//                    // ── Basic Auth header ──
//                    String auth = username + ":" + password;
//                    String encodedAuth = Base64.getEncoder().encodeToString(auth.getBytes());
//                    exchange.getIn().setHeader("Authorization", "Basic " + encodedAuth);
//                    exchange.getIn().setHeader("Content-Type", "application/json");
//
//                    // ── Determine HTTP Method ──
//                    String httpMethod = "POST";
//                    if ("read".equalsIgnoreCase(operation) || "get".equalsIgnoreCase(operation)) {
//                        httpMethod = "GET";
//                    } else if ("update".equalsIgnoreCase(operation)) {
//                        httpMethod = "PUT";
//                    } else if ("delete".equalsIgnoreCase(operation)) {
//                        httpMethod = "DELETE";
//                    }
//
//                    // ── Handle sys_id for update/delete/read ──
//                    Object sysId = body.remove("sys_id");
//                    String endpoint = serviceNowUrl.trim() + "/api/now/table/" + objectType.toLowerCase().trim();
//
//                    if (sysId != null && !sysId.toString().trim().isEmpty()) {
//                        endpoint = endpoint + "/" + sysId.toString().trim();
//                    }
//
//                    // ── Build standard payload — remove null/empty values ──
//                    Map<String, Object> serviceNowData = new HashMap<>(body);
//                    serviceNowData.entrySet().removeIf(e ->
//                            e.getValue() == null ||
//                                    (e.getValue() instanceof String &&
//                                            ((String) e.getValue()).trim().isEmpty()));
//
//                    // ── Merge custom fields from clean header value ──
//                    // Custom fields provided by the user e.g. {"department":"IT","location":"NY"}
//                    if (customFieldsJson != null && !customFieldsJson.trim().isEmpty()
//                            && !customFieldsJson.trim().equals("null")) {
//                        try {
//                            String jsonToParse = customFieldsJson.trim();
//
//                            // Handle edge case: LLM wraps with extra quotes
//                            if (jsonToParse.startsWith("\"") && jsonToParse.endsWith("\"")) {
//                                jsonToParse = jsonToParse.substring(1, jsonToParse.length() - 1)
//                                        .replace("\\\"", "\"");
//                            }
//
//                            Map<String, Object> customFields = objectMapper.readValue(
//                                    jsonToParse,
//                                    new TypeReference<Map<String, Object>>() {}
//                            );
//
//                            customFields.entrySet().stream()
//                                    .filter(e -> e.getValue() != null &&
//                                            !e.getValue().toString().trim().isEmpty())
//                                    .forEach(e -> serviceNowData.put(e.getKey(), e.getValue()));
//
//                            LOG.info("Custom fields merged successfully: {}", customFields);
//
//                        } catch (Exception e) {
//                            LOG.warn("Could not parse customFields JSON '{}': {}", customFieldsJson, e.getMessage());
//                        }
//                    }
//
//                    // ── Transform fields for ServiceNow ──
//                    // Standard fields stay as-is, custom fields get the u_ prefix automatically
//                    Map<String, Object> transformedPayload = new HashMap<>();
//
//                    if ("create".equalsIgnoreCase(operation) || "update".equalsIgnoreCase(operation)) {
//                        for (Map.Entry<String, Object> entry : serviceNowData.entrySet()) {
//                            String key   = entry.getKey();
//                            Object value = entry.getValue();
//
//                            if (STANDARD_FIELDS.contains(key.toLowerCase())) {
//                                // Standard field — use as-is
//                                transformedPayload.put(key, value);
//                            } else {
//                                // Custom field — add u_ prefix automatically
//                                String customKey = "u_" + key.toLowerCase();
//                                transformedPayload.put(customKey, value);
//                                LOG.info("Custom field '{}' transformed to '{}'", key, customKey);
//                            }
//                        }
//                    }
//
//                    LOG.info("ServiceNow Object: {}", objectType);
//                    LOG.info("ServiceNow Operation: {}", operation);
//                    LOG.info("ServiceNow URL: {}", endpoint);
//                    LOG.info("ServiceNow HTTP Method: {}", httpMethod);
//                    LOG.info("ServiceNow Transformed Payload ({} fields): {}", transformedPayload.size(), transformedPayload);
//
//                    // ── Set headers and body ──
//                    exchange.getIn().setHeader("serviceNowEndpoint", endpoint);
//                    exchange.getIn().setHeader("httpMethod", httpMethod);
//                    exchange.getIn().setHeader("operation", operation);
//
//                    if ("create".equalsIgnoreCase(operation) || "update".equalsIgnoreCase(operation)) {
//                        exchange.getIn().setBody(objectMapper.writeValueAsString(transformedPayload));
//                    } else {
//                        exchange.getIn().setBody(""); // Empty body for GET/DELETE
//                    }
//                })
//
//                .toD("${header.serviceNowEndpoint}?bridgeEndpoint=true&httpMethod=${header.httpMethod}")
//
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
//
//                .choice()
//                .when(simple("${header.operation} == 'read' || ${header.operation} == 'get'"))
//                .log("ServiceNow READ/GET response: ${body}")
//                .process(exchange -> {
//                    String responseBody = exchange.getIn().getBody(String.class);
//                    exchange.getIn().setBody(String.format(
//                            "{\"status\":\"success\",\"operation\":\"read\",\"data\":%s}", responseBody));
//                })
//                .when(simple("${header.operation} == 'delete'"))
//                .log("ServiceNow DELETE response: ${body}")
//                .setBody(simple("{\"status\":\"success\",\"operation\":\"delete\",\"message\":\"Record deleted successfully\"}"))
//                .when(simple("${header.operation} == 'update'"))
//                .log("ServiceNow UPDATE response: ${body}")
//                .process(exchange -> {
//                    String responseBody = exchange.getIn().getBody(String.class);
//                    exchange.getIn().setBody(String.format(
//                            "{\"status\":\"success\",\"operation\":\"update\",\"message\":\"Record updated successfully\",\"response\":%s}", responseBody));
//                })
//                .otherwise()
//                .log("ServiceNow CREATE response: ${body}")
//                .process(exchange -> {
//                    String responseBody = exchange.getIn().getBody(String.class);
//                    exchange.getIn().setBody(String.format(
//                            "{\"status\":\"success\",\"operation\":\"create\",\"message\":\"Record created successfully\",\"response\":%s}", responseBody));
//                })
//                .end();
//    }
//}

//package com.example.demo_wanaku.Servicenow.Route;
//
//import com.fasterxml.jackson.core.type.TypeReference;
//import com.fasterxml.jackson.databind.ObjectMapper;
//import org.apache.camel.Exchange;
//import org.apache.camel.builder.RouteBuilder;
//import org.apache.camel.model.rest.RestBindingMode;
//import org.slf4j.Logger;
//import org.slf4j.LoggerFactory;
//import org.springframework.stereotype.Component;
//
//import java.util.*;
//
//@Component
//public class ServiceNowRouteBuilder extends RouteBuilder {
//
//    private static final Logger LOG = LoggerFactory.getLogger(ServiceNowRouteBuilder.class);
//    private final ObjectMapper objectMapper;
//
//    // Standard ServiceNow fields that do NOT need the u_ prefix
//    private static final Set<String> STANDARD_FIELDS = new HashSet<>(Arrays.asList(
//            "short_description", "description", "category", "urgency", "impact",
//            "assignment_group", "caller_id", "opened_by", "priority", "state",
//            "subcategory", "contact_type", "location", "cmdb_ci", "business_service",
//            "due_date", "work_notes", "comments", "close_notes", "close_code",
//            "resolved_by", "resolved_at", "sys_id", "number", "parent"
//    ));
//
//    // Fields that use CONTAINS matching in SOQL-style ServiceNow query
//    private static final Set<String> CONTAINS_FIELDS = new HashSet<>(Arrays.asList(
//            "short_description", "description", "comments", "work_notes", "close_notes"
//    ));
//
//    // Fields supported as query filters
//    private static final List<String> QUERY_FILTER_FIELDS = Arrays.asList(
//            "short_description", "description", "caller_id", "state",
//            "urgency", "impact", "priority", "category", "assignment_group",
//            "number", "opened_by", "resolved_by", "cmdb_ci",
//            "business_service", "subcategory", "contact_type"
//    );
//
//    public ServiceNowRouteBuilder(ObjectMapper objectMapper) {
//        this.objectMapper = objectMapper;
//    }
//
//    @Override
//    public void configure() {
//
//        restConfiguration()
//                .component("servlet")
//                .contextPath("/api/Autox")
//                .bindingMode(RestBindingMode.off);
//
//        rest("/servicenow")
//                .post()
//                .consumes("application/json")
//                .produces("application/json")
//                .to("direct:handleServiceNowJson");
//
//        from("direct:handleServiceNowJson")
//                .routeId("servicenow-json-route")
//                .log("Incoming ServiceNow JSON request: ${body}")
//
//                // Convert JSON → Map
//                .unmarshal().json(org.apache.camel.model.dataformat.JsonLibrary.Jackson)
//
//                .process(exchange -> {
//                    @SuppressWarnings("unchecked")
//                    Map<String, Object> body = exchange.getIn().getBody(Map.class);
//
//                    if (body == null || body.isEmpty()) {
//                        throw new IllegalArgumentException("Request body cannot be empty or failed to parse");
//                    }
//
//                    // ── Extract CONFIG fields ──────────────────────────────────────────────
//                    String username      = (String) body.remove("username");
//                    String password      = (String) body.remove("password");
//                    String serviceNowUrl = (String) body.remove("serviceNowUrl");
//                    String operation     = (String) body.remove("operation");
//                    String objectType    = (String) body.remove("object");
//
//                    // ── Remove customFields from body (may be broken if embedded in simple: template)
//                    //    Always read the clean value from the original Camel message header instead ──
//                    body.remove("customFields");
//                    String customFieldsJson = exchange.getIn().getHeader("customFields", String.class);
//
//                    // ── Validate required fields ──────────────────────────────────────────
//                    if (username == null || username.trim().isEmpty() ||
//                            password == null || password.trim().isEmpty() ||
//                            serviceNowUrl == null || serviceNowUrl.trim().isEmpty()) {
//                        throw new IllegalArgumentException(
//                                "Missing required ServiceNow fields: username, password, serviceNowUrl");
//                    }
//
//                    // ── Default values ────────────────────────────────────────────────────
//                    if (operation == null || operation.trim().isEmpty()) {
//                        operation = "create";
//                    }
//                    if (objectType == null || objectType.trim().isEmpty()) {
//                        objectType = "incident";
//                    }
//
//                    // ── Basic Auth header ─────────────────────────────────────────────────
//                    String auth = username + ":" + password;
//                    String encodedAuth = Base64.getEncoder().encodeToString(auth.getBytes());
//                    exchange.getIn().setHeader("Authorization", "Basic " + encodedAuth);
//                    exchange.getIn().setHeader("Content-Type", "application/json");
//
//                    // ── Determine HTTP Method ─────────────────────────────────────────────
//                    String httpMethod = "POST";
//                    if ("read".equalsIgnoreCase(operation) || "get".equalsIgnoreCase(operation)) {
//                        httpMethod = "GET";
//                    } else if ("update".equalsIgnoreCase(operation)) {
//                        httpMethod = "PUT";
//                    } else if ("delete".equalsIgnoreCase(operation)) {
//                        httpMethod = "DELETE";
//                    } else if ("query".equalsIgnoreCase(operation) || "search".equalsIgnoreCase(operation)) {
//                        httpMethod = "GET";
//                    }
//
//                    // ── Build standard data map — remove null/empty values ────────────────
//                    Map<String, Object> serviceNowData = new HashMap<>(body);
//                    serviceNowData.entrySet().removeIf(e ->
//                            e.getValue() == null ||
//                                    (e.getValue() instanceof String &&
//                                            ((String) e.getValue()).trim().isEmpty()));
//
//                    // ════════════════════════════════════════════════════════════════════
//                    //  QUERY / SEARCH branch
//                    //  Builds a sysparm_query string from the provided filter fields
//                    //  and issues a GET to /api/now/table/<object>?sysparm_query=...
//                    // ════════════════════════════════════════════════════════════════════
//                    if ("query".equalsIgnoreCase(operation) || "search".equalsIgnoreCase(operation)) {
//
//                        StringBuilder sysparmQuery = new StringBuilder();
//                        int filterCount = 0;
//
//                        for (String field : QUERY_FILTER_FIELDS) {
//                            Object val = serviceNowData.get(field);
//                            if (val == null || val.toString().trim().isEmpty()) continue;
//
//                            String fieldValue = val.toString().trim();
//
//                            if (filterCount > 0) {
//                                sysparmQuery.append("^");   // ServiceNow AND operator
//                            }
//
//                            if (CONTAINS_FIELDS.contains(field)) {
//                                // Partial text search for description-type fields
//                                sysparmQuery.append(field).append("CONTAINS").append(fieldValue);
//                            } else {
//                                // Exact match for state, priority, number, ids etc.
//                                sysparmQuery.append(field).append("=").append(fieldValue);
//                            }
//                            filterCount++;
//                        }
//
//                        // sysparm_limit — default 50, cap at 200
//                        Object limitObj = body.remove("limit");
//                        int limit = 50;
//                        if (limitObj != null && !limitObj.toString().trim().isEmpty()) {
//                            try {
//                                limit = Math.min(Integer.parseInt(limitObj.toString().trim()), 200);
//                            } catch (NumberFormatException ignored) {}
//                        }
//
//                        // Build full query endpoint URL
//                        String queryEndpoint = serviceNowUrl.trim()
//                                + "/api/now/table/"
//                                + objectType.toLowerCase().trim();
//
//                        if (sysparmQuery.length() > 0) {
//                            String encodedQuery = java.net.URLEncoder.encode(
//                                    sysparmQuery.toString(),
//                                    java.nio.charset.StandardCharsets.UTF_8);
//                            queryEndpoint += "?sysparm_query=" + encodedQuery
//                                    + "&sysparm_limit=" + limit
//                                    + "&sysparm_display_value=true";
//                        } else {
//                            // No filters — fetch all records up to limit
//                            queryEndpoint += "?sysparm_limit=" + limit
//                                    + "&sysparm_display_value=true";
//                            LOG.info("No query filters — fetching all '{}' records (limit {})",
//                                    objectType, limit);
//                        }
//
//                        LOG.info("ServiceNow QUERY → URL: {}", queryEndpoint);
//                        LOG.info("ServiceNow QUERY → filter count: {}, raw query: {}", filterCount, sysparmQuery);
//
//                        exchange.getIn().setHeader("serviceNowEndpoint", queryEndpoint);
//                        exchange.getIn().setHeader("httpMethod", "GET");
//                        exchange.getIn().setHeader("operation", "query");
//                        exchange.getIn().setBody("");   // GET has no body
//
//                        // Return here — skip the create/update transform block below
//                        return;
//                    }
//
//                    // ════════════════════════════════════════════════════════════════════
//                    //  READ / GET / DELETE branch
//                    //  Appends sys_id to the endpoint URL
//                    // ════════════════════════════════════════════════════════════════════
//
//                    // ── Handle sys_id for update/delete/read ──────────────────────────
//                    Object sysId = body.remove("sys_id");
//                    String endpoint = serviceNowUrl.trim() + "/api/now/table/" + objectType.toLowerCase().trim();
//
//                    if (sysId != null && !sysId.toString().trim().isEmpty()) {
//                        endpoint = endpoint + "/" + sysId.toString().trim();
//                    }
//
//                    // ── Merge custom fields from clean header value ───────────────────
//                    if (customFieldsJson != null && !customFieldsJson.trim().isEmpty()
//                            && !customFieldsJson.trim().equals("null")) {
//                        try {
//                            String jsonToParse = customFieldsJson.trim();
//
//                            // Handle edge case: LLM wraps with extra quotes
//                            if (jsonToParse.startsWith("\"") && jsonToParse.endsWith("\"")) {
//                                jsonToParse = jsonToParse.substring(1, jsonToParse.length() - 1)
//                                        .replace("\\\"", "\"");
//                            }
//
//                            Map<String, Object> customFields = objectMapper.readValue(
//                                    jsonToParse,
//                                    new TypeReference<Map<String, Object>>() {}
//                            );
//
//                            customFields.entrySet().stream()
//                                    .filter(e -> e.getValue() != null &&
//                                            !e.getValue().toString().trim().isEmpty())
//                                    .forEach(e -> serviceNowData.put(e.getKey(), e.getValue()));
//
//                            LOG.info("Custom fields merged successfully: {}", customFields);
//
//                        } catch (Exception e) {
//                            LOG.warn("Could not parse customFields JSON '{}': {}", customFieldsJson, e.getMessage());
//                        }
//                    }
//
//                    // ── Transform fields for ServiceNow ──────────────────────────────
//                    // Standard fields stay as-is, unknown fields get the u_ prefix automatically
//                    Map<String, Object> transformedPayload = new HashMap<>();
//
//                    if ("create".equalsIgnoreCase(operation) || "update".equalsIgnoreCase(operation)) {
//                        for (Map.Entry<String, Object> entry : serviceNowData.entrySet()) {
//                            String key   = entry.getKey();
//                            Object value = entry.getValue();
//
//                            if (STANDARD_FIELDS.contains(key.toLowerCase())) {
//                                transformedPayload.put(key, value);
//                            } else {
//                                String customKey = "u_" + key.toLowerCase();
//                                transformedPayload.put(customKey, value);
//                                LOG.info("Custom field '{}' transformed to '{}'", key, customKey);
//                            }
//                        }
//                    }
//
//                    LOG.info("ServiceNow Object: {}", objectType);
//                    LOG.info("ServiceNow Operation: {}", operation);
//                    LOG.info("ServiceNow URL: {}", endpoint);
//                    LOG.info("ServiceNow HTTP Method: {}", httpMethod);
//                    LOG.info("ServiceNow Transformed Payload ({} fields): {}", transformedPayload.size(), transformedPayload);
//
//                    // ── Set headers and body ──────────────────────────────────────────
//                    exchange.getIn().setHeader("serviceNowEndpoint", endpoint);
//                    exchange.getIn().setHeader("httpMethod", httpMethod);
//                    exchange.getIn().setHeader("operation", operation);
//
//                    if ("create".equalsIgnoreCase(operation) || "update".equalsIgnoreCase(operation)) {
//                        exchange.getIn().setBody(objectMapper.writeValueAsString(transformedPayload));
//                    } else {
//                        exchange.getIn().setBody(""); // Empty body for GET/DELETE
//                    }
//                })
//
//                .toD("${header.serviceNowEndpoint}?bridgeEndpoint=true&httpMethod=${header.httpMethod}")
//
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
//
//                .choice()
//                .when(simple("${header.operation} == 'query' || ${header.operation} == 'search'"))
//                .log("ServiceNow QUERY response: ${body}")
//                .process(exchange -> {
//                    String responseBody = exchange.getIn().getBody(String.class);
//                    exchange.getIn().setBody(String.format(
//                            "{\"status\":\"success\",\"operation\":\"query\",\"data\":%s}", responseBody));
//                })
//                .when(simple("${header.operation} == 'read' || ${header.operation} == 'get'"))
//                .log("ServiceNow READ/GET response: ${body}")
//                .process(exchange -> {
//                    String responseBody = exchange.getIn().getBody(String.class);
//                    exchange.getIn().setBody(String.format(
//                            "{\"status\":\"success\",\"operation\":\"read\",\"data\":%s}", responseBody));
//                })
//                .when(simple("${header.operation} == 'delete'"))
//                .log("ServiceNow DELETE response: ${body}")
//                .setBody(simple("{\"status\":\"success\",\"operation\":\"delete\",\"message\":\"Record deleted successfully\"}"))
//                .when(simple("${header.operation} == 'update'"))
//                .log("ServiceNow UPDATE response: ${body}")
//                .process(exchange -> {
//                    String responseBody = exchange.getIn().getBody(String.class);
//                    exchange.getIn().setBody(String.format(
//                            "{\"status\":\"success\",\"operation\":\"update\",\"message\":\"Record updated successfully\",\"response\":%s}", responseBody));
//                })
//                .otherwise()
//                .log("ServiceNow CREATE response: ${body}")
//                .process(exchange -> {
//                    String responseBody = exchange.getIn().getBody(String.class);
//                    exchange.getIn().setBody(String.format(
//                            "{\"status\":\"success\",\"operation\":\"create\",\"message\":\"Record created successfully\",\"response\":%s}", responseBody));
//                })
//                .end();
//    }
//}



package com.example.demo_wanaku.Servicenow.Route;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.camel.Exchange;
import org.apache.camel.builder.RouteBuilder;
import org.apache.camel.model.rest.RestBindingMode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.*;

@Component
public class ServiceNowRouteBuilder extends RouteBuilder {

    private static final Logger LOG = LoggerFactory.getLogger(ServiceNowRouteBuilder.class);
    private final ObjectMapper objectMapper;

    // Standard ServiceNow fields that do NOT need the u_ prefix
    private static final Set<String> STANDARD_FIELDS = new HashSet<>(Arrays.asList(
            "short_description", "description", "category", "urgency", "impact",
            "assignment_group", "caller_id", "opened_by", "priority", "state",
            "subcategory", "contact_type", "location", "cmdb_ci", "business_service",
            "due_date", "work_notes", "comments", "close_notes", "close_code",
            "resolved_by", "resolved_at", "sys_id", "number", "parent"
    ));

    // Fields that use CONTAINS matching in ServiceNow query (partial text search)
    private static final Set<String> CONTAINS_FIELDS = new HashSet<>(Arrays.asList(
            "short_description", "description", "comments", "work_notes", "close_notes"
    ));

    // Fields supported as query filters
    private static final List<String> QUERY_FILTER_FIELDS = Arrays.asList(
            "short_description", "description", "caller_id", "state",
            "urgency", "impact", "priority", "category", "assignment_group",
            "number", "opened_by", "resolved_by", "cmdb_ci",
            "business_service", "subcategory", "contact_type"
    );

    public ServiceNowRouteBuilder(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public void configure() {

        restConfiguration()
                .component("servlet")
                .contextPath("/api/Autox")
                .bindingMode(RestBindingMode.off);

        rest("/servicenow")
                .post()
                .consumes("application/json")
                .produces("application/json")
                .to("direct:handleServiceNowJson");

        from("direct:handleServiceNowJson")
                .routeId("servicenow-json-route")
                .log("Incoming ServiceNow JSON request: ${body}")

                // Convert JSON → Map
                .unmarshal().json(org.apache.camel.model.dataformat.JsonLibrary.Jackson)

                .process(exchange -> {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> body = exchange.getIn().getBody(Map.class);

                    if (body == null || body.isEmpty()) {
                        throw new IllegalArgumentException("Request body cannot be empty or failed to parse");
                    }

                    // ── Extract CONFIG fields ─────────────────────────────────────────
                    String username      = (String) body.remove("username");
                    String password      = (String) body.remove("password");
                    String serviceNowUrl = (String) body.remove("serviceNowUrl");
                    String operation     = (String) body.remove("operation");
                    String objectType    = (String) body.remove("object");

                    // ── Remove customFields from body (may be broken if embedded in simple: template)
                    //    Always read the clean value from the original Camel message header instead ──
                    body.remove("customFields");
                    String customFieldsJson = exchange.getIn().getHeader("customFields", String.class);

                    // ── Validate required fields ──────────────────────────────────────
                    if (username == null || username.trim().isEmpty() ||
                            password == null || password.trim().isEmpty() ||
                            serviceNowUrl == null || serviceNowUrl.trim().isEmpty()) {
                        throw new IllegalArgumentException(
                                "Missing required ServiceNow fields: username, password, serviceNowUrl");
                    }

                    // ── Default values ────────────────────────────────────────────────
                    if (operation == null || operation.trim().isEmpty()) {
                        operation = "create";
                    }
                    if (objectType == null || objectType.trim().isEmpty()) {
                        objectType = "incident";
                    }

                    // ── Basic Auth header ─────────────────────────────────────────────
                    String auth = username + ":" + password;
                    String encodedAuth = Base64.getEncoder().encodeToString(auth.getBytes());
                    exchange.getIn().setHeader("Authorization", "Basic " + encodedAuth);
                    exchange.getIn().setHeader("Content-Type", "application/json");

                    // ── Determine HTTP Method ─────────────────────────────────────────
                    String httpMethod = "POST";
                    if ("read".equalsIgnoreCase(operation) || "get".equalsIgnoreCase(operation)) {
                        httpMethod = "GET";
                    } else if ("update".equalsIgnoreCase(operation)) {
                        httpMethod = "PUT";
                    } else if ("delete".equalsIgnoreCase(operation)) {
                        httpMethod = "DELETE";
                    } else if ("query".equalsIgnoreCase(operation) || "search".equalsIgnoreCase(operation)) {
                        httpMethod = "GET";
                    }

                    // ── Build standard data map — remove null/empty values ────────────
                    Map<String, Object> serviceNowData = new HashMap<>(body);
                    serviceNowData.entrySet().removeIf(e ->
                            e.getValue() == null ||
                                    (e.getValue() instanceof String &&
                                            ((String) e.getValue()).trim().isEmpty()));

                    // ════════════════════════════════════════════════════════════════════
                    //  QUERY / SEARCH branch
                    //
                    //  ROOT CAUSE OF THE PREVIOUS ERROR:
                    //  When serviceNowEndpoint already contains '?sysparm_query=...',
                    //  the .toD("${header.serviceNowEndpoint}?bridgeEndpoint=true&...")
                    //  appends a second '?' producing an invalid URL:
                    //    ...sysparm_display_value=true?bridgeEndpoint=true   ← invalid
                    //
                    //  FIX:
                    //  Store ONLY the clean base URL in serviceNowEndpoint (no '?').
                    //  Store the query string separately in Exchange.HTTP_QUERY.
                    //  Camel's HTTP component automatically appends Exchange.HTTP_QUERY
                    //  to the base URL before making the outgoing request, so the final
                    //  call becomes:
                    //    GET https://<instance>/api/now/table/incident
                    //         ?sysparm_query=short_descriptionCONTAINSServer+Down
                    //         &sysparm_limit=50
                    //         &sysparm_display_value=true
                    //  — with exactly one '?', which is valid.
                    // ════════════════════════════════════════════════════════════════════
                    if ("query".equalsIgnoreCase(operation) || "search".equalsIgnoreCase(operation)) {

                        StringBuilder sysparmQuery = new StringBuilder();
                        int filterCount = 0;

                        for (String field : QUERY_FILTER_FIELDS) {
                            Object val = serviceNowData.get(field);
                            if (val == null || val.toString().trim().isEmpty()) continue;

                            String fieldValue = val.toString().trim();

                            if (filterCount > 0) {
                                sysparmQuery.append("^");   // ServiceNow AND operator
                            }

                            if (CONTAINS_FIELDS.contains(field)) {
                                // Partial text search for description-type fields
                                sysparmQuery.append(field).append("CONTAINS").append(fieldValue);
                            } else {
                                // Exact match for state, priority, number, ids etc.
                                sysparmQuery.append(field).append("=").append(fieldValue);
                            }
                            filterCount++;
                        }

                        // sysparm_limit — default 50, cap at 200
                        Object limitObj = body.remove("limit");
                        int limit = 50;
                        if (limitObj != null && !limitObj.toString().trim().isEmpty()) {
                            try {
                                limit = Math.min(Integer.parseInt(limitObj.toString().trim()), 200);
                            } catch (NumberFormatException ignored) {}
                        }

                        // ── Clean base URL — no '?' here ─────────────────────────────
                        String baseEndpoint = serviceNowUrl.trim()
                                + "/api/now/table/"
                                + objectType.toLowerCase().trim();

                        // ── Query string stored separately in Exchange.HTTP_QUERY ─────
                        // Camel HTTP component appends this to the base URL automatically.
                        StringBuilder queryString = new StringBuilder();
                        if (sysparmQuery.length() > 0) {
                            String encodedQuery = java.net.URLEncoder.encode(
                                    sysparmQuery.toString(),
                                    java.nio.charset.StandardCharsets.UTF_8);
                            queryString.append("sysparm_query=").append(encodedQuery).append("&");
                        } else {
                            LOG.info("No query filters — fetching all '{}' records (limit {})",
                                    objectType, limit);
                        }
                        queryString.append("sysparm_limit=").append(limit);
                        queryString.append("&sysparm_display_value=true");

                        LOG.info("ServiceNow QUERY → base URL   : {}", baseEndpoint);
                        LOG.info("ServiceNow QUERY → query string: {}", queryString);
                        LOG.info("ServiceNow QUERY → filter count: {}, raw sysparm_query: {}",
                                filterCount, sysparmQuery);

                        // serviceNowEndpoint = clean base URL (no '?')
                        exchange.getIn().setHeader("serviceNowEndpoint", baseEndpoint);

                        // Exchange.HTTP_QUERY is appended by Camel automatically
                        exchange.getIn().setHeader(Exchange.HTTP_QUERY, queryString.toString());

                        exchange.getIn().setHeader("httpMethod", "GET");
                        exchange.getIn().setHeader("operation", "query");
                        exchange.getIn().setBody("");   // GET has no body

                        // Return here — skip the create/update transform block below
                        return;
                    }

                    // ════════════════════════════════════════════════════════════════════
                    //  CREATE / UPDATE / READ / DELETE branch
                    // ════════════════════════════════════════════════════════════════════

                    // Clear any leftover Exchange.HTTP_QUERY header (safety guard)
                    exchange.getIn().removeHeader(Exchange.HTTP_QUERY);

                    // ── Handle sys_id for update/delete/read ──────────────────────────
                    Object sysId = body.remove("sys_id");
                    String endpoint = serviceNowUrl.trim()
                            + "/api/now/table/"
                            + objectType.toLowerCase().trim();

                    if (sysId != null && !sysId.toString().trim().isEmpty()) {
                        endpoint = endpoint + "/" + sysId.toString().trim();
                    }

                    // ── Merge custom fields from clean header value ───────────────────
                    if (customFieldsJson != null && !customFieldsJson.trim().isEmpty()
                            && !customFieldsJson.trim().equals("null")) {
                        try {
                            String jsonToParse = customFieldsJson.trim();

                            // Handle edge case: LLM wraps with extra quotes
                            if (jsonToParse.startsWith("\"") && jsonToParse.endsWith("\"")) {
                                jsonToParse = jsonToParse.substring(1, jsonToParse.length() - 1)
                                        .replace("\\\"", "\"");
                            }

                            Map<String, Object> customFields = objectMapper.readValue(
                                    jsonToParse,
                                    new TypeReference<Map<String, Object>>() {}
                            );

                            customFields.entrySet().stream()
                                    .filter(e -> e.getValue() != null &&
                                            !e.getValue().toString().trim().isEmpty())
                                    .forEach(e -> serviceNowData.put(e.getKey(), e.getValue()));

                            LOG.info("Custom fields merged successfully: {}", customFields);

                        } catch (Exception e) {
                            LOG.warn("Could not parse customFields JSON '{}': {}",
                                    customFieldsJson, e.getMessage());
                        }
                    }

                    // ── Transform fields for ServiceNow ──────────────────────────────
                    // Standard fields stay as-is, unknown fields get the u_ prefix automatically
                    Map<String, Object> transformedPayload = new HashMap<>();

                    if ("create".equalsIgnoreCase(operation) || "update".equalsIgnoreCase(operation)) {
                        for (Map.Entry<String, Object> entry : serviceNowData.entrySet()) {
                            String key   = entry.getKey();
                            Object value = entry.getValue();

                            if (STANDARD_FIELDS.contains(key.toLowerCase())) {
                                transformedPayload.put(key, value);
                            } else {
                                String customKey = "u_" + key.toLowerCase();
                                transformedPayload.put(customKey, value);
                                LOG.info("Custom field '{}' transformed to '{}'", key, customKey);
                            }
                        }
                    }

                    LOG.info("ServiceNow Object: {}", objectType);
                    LOG.info("ServiceNow Operation: {}", operation);
                    LOG.info("ServiceNow URL: {}", endpoint);
                    LOG.info("ServiceNow HTTP Method: {}", httpMethod);
                    LOG.info("ServiceNow Transformed Payload ({} fields): {}",
                            transformedPayload.size(), transformedPayload);

                    // ── Set headers and body ──────────────────────────────────────────
                    exchange.getIn().setHeader("serviceNowEndpoint", endpoint);
                    exchange.getIn().setHeader("httpMethod", httpMethod);
                    exchange.getIn().setHeader("operation", operation);

                    if ("create".equalsIgnoreCase(operation) || "update".equalsIgnoreCase(operation)) {
                        exchange.getIn().setBody(objectMapper.writeValueAsString(transformedPayload));
                    } else {
                        exchange.getIn().setBody(""); // Empty body for GET/DELETE
                    }
                })

                .toD("${header.serviceNowEndpoint}?bridgeEndpoint=true&httpMethod=${header.httpMethod}")

                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))

                .choice()
                .when(simple("${header.operation} == 'query' || ${header.operation} == 'search'"))
                .log("ServiceNow QUERY response: ${body}")
                .process(exchange -> {
                    String responseBody = exchange.getIn().getBody(String.class);
                    exchange.getIn().setBody(String.format(
                            "{\"status\":\"success\",\"operation\":\"query\",\"data\":%s}",
                            responseBody));
                })
                .when(simple("${header.operation} == 'read' || ${header.operation} == 'get'"))
                .log("ServiceNow READ/GET response: ${body}")
                .process(exchange -> {
                    String responseBody = exchange.getIn().getBody(String.class);
                    exchange.getIn().setBody(String.format(
                            "{\"status\":\"success\",\"operation\":\"read\",\"data\":%s}",
                            responseBody));
                })
                .when(simple("${header.operation} == 'delete'"))
                .log("ServiceNow DELETE response: ${body}")
                .setBody(simple(
                        "{\"status\":\"success\",\"operation\":\"delete\","
                                + "\"message\":\"Record deleted successfully\"}"))
                .when(simple("${header.operation} == 'update'"))
                .log("ServiceNow UPDATE response: ${body}")
                .process(exchange -> {
                    String responseBody = exchange.getIn().getBody(String.class);
                    exchange.getIn().setBody(String.format(
                            "{\"status\":\"success\",\"operation\":\"update\","
                                    + "\"message\":\"Record updated successfully\","
                                    + "\"response\":%s}",
                            responseBody));
                })
                .otherwise()
                .log("ServiceNow CREATE response: ${body}")
                .process(exchange -> {
                    String responseBody = exchange.getIn().getBody(String.class);
                    exchange.getIn().setBody(String.format(
                            "{\"status\":\"success\",\"operation\":\"create\","
                                    + "\"message\":\"Record created successfully\","
                                    + "\"response\":%s}",
                            responseBody));
                })
                .end();
    }
}