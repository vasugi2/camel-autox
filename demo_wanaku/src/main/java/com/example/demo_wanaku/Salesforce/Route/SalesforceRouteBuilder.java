
//for wanaku working code

package com.example.demo_wanaku.Salesforce.Route;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.camel.CamelContext;
import org.apache.camel.Exchange;
import org.apache.camel.builder.RouteBuilder;
import org.apache.camel.component.salesforce.SalesforceComponent;
import org.apache.camel.component.salesforce.SalesforceLoginConfig;
import org.apache.camel.model.rest.RestBindingMode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class SalesforceRouteBuilder extends RouteBuilder {

    private static final Logger LOG = LoggerFactory.getLogger(SalesforceRouteBuilder.class);

    private static final long TOKEN_TTL_MS = 90 * 60 * 1000L;

    private static final Set<String> SYSTEM_READ_ONLY_FIELDS = new HashSet<>(Arrays.asList(
            "Id", "CreatedDate", "LastModifiedDate", "SystemModstamp",
            "IsDeleted", "IsClosed", "IsWon", "IsConverted",
            "CaseNumber", "ForecastCategory", "NumberOfLeads",
            "NumberOfContacts", "NumberOfOpportunities"
    ));

    private static final Set<String> CONTROL_FIELDS = new HashSet<>(Arrays.asList(
            "clientId", "clientSecret", "username", "password",
            "loginUrl", "operation", "object", "soql", "customFields", "_trigger"
    ));

    private static final List<String> KNOWN_DATA_HEADERS = Arrays.asList(
            "object", "soql", "loginUrl", "Id",
            "FirstName", "LastName", "Name", "Email", "Phone", "MobilePhone", "Fax",
            "Website", "Title", "Department", "Birthdate", "Company",
            "LeadSource", "Industry", "Rating", "Status",
            "AnnualRevenue", "NumberOfEmployees",
            "Street", "City", "State", "PostalCode", "Country",
            "MailingStreet", "MailingCity", "MailingState", "MailingPostalCode", "MailingCountry",
            "BillingStreet", "BillingCity", "BillingState", "BillingPostalCode", "BillingCountry",
            "AccountId", "ContactId", "StageName", "CloseDate", "Amount",
            "Subject", "Priority", "Origin", "Type", "Description",
            "NextStep", "CampaignId", "OwnerId", "ParentId", "AccountSource",
            "WhoId", "WhatId", "ActivityDate", "IsActive",
            "StartDate", "EndDate", "BudgetedCost", "ActualCost", "ExpectedRevenue",
            "customFields"
    );

    private final ObjectMapper objectMapper;

    // Registry is now an inner class — no external dependency needed
    private final Registry registry = new Registry();

    private static final ConcurrentHashMap<String, SalesforceComponentEntry> componentCache =
            new ConcurrentHashMap<>();

    public SalesforceRouteBuilder(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    static class Registry {

        private static final Logger RLOG = LoggerFactory.getLogger(Registry.class);

        private static final Map<String, List<String>> OBJECT_FIELDS = new HashMap<>();

        static {

            // ── Lead ──────────────────────────────────────────────────────────
            OBJECT_FIELDS.put("lead", Arrays.asList(
                    "Id", "FirstName", "LastName", "Email", "Phone", "Company",
                    "Status", "LeadSource", "Industry", "Title", "Rating",
                    "Website", "MobilePhone", "Fax",
                    "Street", "City", "State", "PostalCode", "Country",
                    "Description", "AnnualRevenue", "NumberOfEmployees",
                    "CreatedDate", "LastModifiedDate"
            ));

            // ── Contact ───────────────────────────────────────────────────────
            OBJECT_FIELDS.put("contact", Arrays.asList(
                    "Id", "FirstName", "LastName", "Email", "Phone", "Title",
                    "Department", "AccountId", "MobilePhone", "Fax",
                    "MailingStreet", "MailingCity", "MailingState",
                    "MailingPostalCode", "MailingCountry",
                    "OtherStreet", "OtherCity", "OtherState",
                    "OtherPostalCode", "OtherCountry",
                    "Description", "Birthdate", "LeadSource",
                    "CreatedDate", "LastModifiedDate"
            ));

            // ── Account ───────────────────────────────────────────────────────
            OBJECT_FIELDS.put("account", Arrays.asList(
                    "Id", "Name", "Phone", "Fax", "Website", "Industry",
                    "Type", "Rating", "OwnerId", "ParentId",
                    "BillingStreet", "BillingCity", "BillingState",
                    "BillingPostalCode", "BillingCountry",
                    "ShippingStreet", "ShippingCity", "ShippingState",
                    "ShippingPostalCode", "ShippingCountry",
                    "AnnualRevenue", "NumberOfEmployees",
                    "Description", "AccountSource",
                    "CreatedDate", "LastModifiedDate"
            ));

            // ── Opportunity ───────────────────────────────────────────────────
            OBJECT_FIELDS.put("opportunity", Arrays.asList(
                    "Id", "Name", "AccountId", "StageName", "CloseDate",
                    "Amount", "Probability", "LeadSource", "Type",
                    "NextStep", "Description", "IsClosed", "IsWon",
                    "ForecastCategory", "CampaignId", "OwnerId",
                    "CreatedDate", "LastModifiedDate"
            ));

            // ── Case ──────────────────────────────────────────────────────────
            OBJECT_FIELDS.put("case", Arrays.asList(
                    "Id", "CaseNumber", "Subject", "Description", "Status",
                    "Priority", "Origin", "AccountId", "ContactId",
                    "Type", "Reason", "IsEscalated", "OwnerId",
                    "SuppliedEmail", "SuppliedName", "SuppliedPhone",
                    "CreatedDate", "LastModifiedDate"
            ));

            // ── Campaign ──────────────────────────────────────────────────────
            OBJECT_FIELDS.put("campaign", Arrays.asList(
                    "Id", "Name", "Type", "Status", "StartDate", "EndDate",
                    "BudgetedCost", "ActualCost", "ExpectedRevenue",
                    "NumberOfLeads", "NumberOfContacts", "NumberOfOpportunities",
                    "Description", "IsActive", "OwnerId",
                    "CreatedDate", "LastModifiedDate"
            ));

            // ── Task ──────────────────────────────────────────────────────────
            OBJECT_FIELDS.put("task", Arrays.asList(
                    "Id", "Subject", "Status", "Priority", "WhoId",
                    "WhatId", "OwnerId", "ActivityDate", "Description",
                    "Type", "IsHighPriority", "IsClosed",
                    "CreatedDate", "LastModifiedDate"
            ));

            // ── Event ─────────────────────────────────────────────────────────
            OBJECT_FIELDS.put("event", Arrays.asList(
                    "Id", "Subject", "WhoId", "WhatId", "OwnerId",
                    "StartDateTime", "EndDateTime", "DurationInMinutes",
                    "Location", "Description", "IsAllDayEvent",
                    "IsPrivate", "ShowAs",
                    "CreatedDate", "LastModifiedDate"
            ));

            // ── Product2 ──────────────────────────────────────────────────────
            OBJECT_FIELDS.put("product2", Arrays.asList(
                    "Id", "Name", "ProductCode", "Description", "IsActive",
                    "Family", "StockKeepingUnit",
                    "CreatedDate", "LastModifiedDate"
            ));

            // ── Pricebook2 ────────────────────────────────────────────────────
            OBJECT_FIELDS.put("pricebook2", Arrays.asList(
                    "Id", "Name", "IsActive", "IsStandard",
                    "Description", "CreatedDate", "LastModifiedDate"
            ));

            // ── PricebookEntry ────────────────────────────────────────────────
            OBJECT_FIELDS.put("pricebookentry", Arrays.asList(
                    "Id", "Name", "Pricebook2Id", "Product2Id",
                    "UnitPrice", "IsActive", "UseStandardPrice",
                    "CreatedDate", "LastModifiedDate"
            ));

            // ── Contract ──────────────────────────────────────────────────────
            OBJECT_FIELDS.put("contract", Arrays.asList(
                    "Id", "AccountId", "Status", "StartDate",
                    "ContractTerm", "OwnerId", "Description",
                    "BillingStreet", "BillingCity", "BillingState",
                    "BillingPostalCode", "BillingCountry",
                    "CreatedDate", "LastModifiedDate"
            ));
        }

        /** Returns the registered fields for the given SObject type. */
        public List<String> getFields(String objectType) {
            if (objectType == null || objectType.trim().isEmpty()) return Collections.emptyList();
            List<String> fields = OBJECT_FIELDS.get(objectType.trim().toLowerCase());
            if (fields == null) {
                RLOG.warn("Unknown SObject '{}' — using generic field fallback", objectType);
                return Arrays.asList("Id", "Name", "CreatedDate", "LastModifiedDate");
            }
            return fields;
        }

        /** Builds a comma-separated SELECT clause for the given SObject type. */
        public String buildSelectClause(String objectType) {
            return String.join(", ", getFields(objectType));
        }

        /** Returns true if the field name is valid for the given SObject type. */
        public boolean isValidField(String objectType, String fieldName) {
            if (fieldName == null || fieldName.trim().isEmpty()) return false;
            if (fieldName.endsWith("__c")) return true;
            return getFields(objectType).stream().anyMatch(f -> f.equalsIgnoreCase(fieldName));
        }

        /**
         * Filters a payload map to only the fields valid for the given SObject type.
         * Drops null / blank / "null" values and unknown standard fields.
         */
        public Map<String, Object> filterPayload(String objectType, Map<String, Object> payload) {
            if (payload == null || payload.isEmpty()) return Collections.emptyMap();
            Map<String, Object> filtered = new LinkedHashMap<>();
            for (Map.Entry<String, Object> entry : payload.entrySet()) {
                String key   = entry.getKey();
                Object value = entry.getValue();
                if (value == null) continue;
                String strVal = value.toString().trim();
                if (strVal.isEmpty() || "null".equalsIgnoreCase(strVal)) continue;
                if (isValidField(objectType, key)) {
                    filtered.put(key, value);
                } else {
                    RLOG.debug("Dropping field '{}' — not valid for SObject '{}'", key, objectType);
                }
            }
            return filtered;
        }

        /** Returns true if the SObject type is explicitly registered. */
        public boolean isKnownObject(String objectType) {
            if (objectType == null) return false;
            return OBJECT_FIELDS.containsKey(objectType.trim().toLowerCase());
        }

        /** Returns all registered SObject type names (lower-cased keys). */
        public Set<String> getSupportedObjects() {
            return Collections.unmodifiableSet(OBJECT_FIELDS.keySet());
        }

        /**
         * Escapes a string value for safe embedding inside a SOQL WHERE clause.
         * Prevents SOQL injection via crafted filter values.
         */
        public String escapeSoqlValue(String raw) {
            if (raw == null) return "";
            return raw
                    .replace("\\", "\\\\")
                    .replace("'",  "\\'")
                    .replace("\"", "\\\"")
                    .replace("\n", "\\n")
                    .replace("\r", "\\r")
                    .replace("\t", "\\t")
                    .replace("\0", "\\0");
        }
    }

    // ════════════════════════════════════════════════════════════════════════
    //  Route Configuration
    // ════════════════════════════════════════════════════════════════════════

    @Override
    public void configure() {

        onException(IllegalArgumentException.class)
                .handled(true)
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(400))
                .setBody(exchange -> {
                    String msg = exchange.getProperty(Exchange.EXCEPTION_CAUGHT, Exception.class).getMessage();
                    return buildErrorJson(400, "Bad Request", msg);
                })
                .log("Validation error: ${exception.message}");

        onException(Exception.class)
                .handled(true)
                .maximumRedeliveries(2)
                .redeliveryDelay(500)
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(500))
                .setBody(exchange -> {
                    String msg = exchange.getProperty(Exchange.EXCEPTION_CAUGHT, Exception.class).getMessage();
                    return buildErrorJson(500, "Internal Server Error", msg);
                })
                .log("Unexpected error: ${exception.message}");

        restConfiguration()
                .component("servlet")
                .contextPath("/api/Autox")
                .bindingMode(RestBindingMode.off);

        rest("/salesforce")
                .post()
                .consumes("application/json")
                .produces("application/json")
                .to("direct:handleSalesforceJson");

        from("direct:buildBodyFromHeaders")
                .routeId("salesforce-body-builder")
                .process(this::buildBodyFromHeaders);

        from("direct:handleSalesforceJson")
                .routeId("salesforce-universal-route")
                .log("Incoming SF request — operation= object=")
                .process(this::sanitizeJsonBody)
                .unmarshal().json(org.apache.camel.model.dataformat.JsonLibrary.Jackson)
                .process(this::processRequest)

                .choice()

                .when(simple("${header.sfOperation} == 'query'"))
                .toD("${header.salesforceComponentName}://query"
                        + "?sObjectQuery=${header.encodedSoqlQuery}"
                        + "&rawPayload=true")
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
                .log("QUERY OK → ${body}")

                .when(simple("${header.sfOperation} == 'delete'"))
                .toD("${header.salesforceComponentName}://deleteSObject"
                        + "?sObjectName=${header.sObjectType}"
                        + "&sObjectId=${header.sObjectId}"
                        + "&rawPayload=true")
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
                .setBody(simple("{\"status\":\"success\",\"operation\":\"delete\","
                        + "\"object\":\"${header.sObjectType}\","
                        + "\"id\":\"${header.sObjectId}\"}"))
                .log("DELETE OK → ${body}")

                .when(simple("${header.sfOperation} == 'create'"))
                .toD("${header.salesforceComponentName}://createSObject"
                        + "?sObjectName=${header.sObjectType}"
                        + "&rawPayload=true")
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(201))
                .log("CREATE OK → ${body}")

                .when(simple("${header.sfOperation} == 'get'"))
                .toD("${header.salesforceComponentName}://getSObject"
                        + "?sObjectName=${header.sObjectType}"
                        + "&sObjectId=${header.sObjectId}"
                        + "&rawPayload=true")
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
                .log("GET OK → ${body}")

                .when(simple("${header.sfOperation} == 'update'"))
                .toD("${header.salesforceComponentName}://updateSObject"
                        + "?sObjectName=${header.sObjectType}"
                        + "&sObjectId=${header.sObjectId}"
                        + "&rawPayload=true")
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
                .setBody(simple("{\"status\":\"success\",\"operation\":\"update\","
                        + "\"object\":\"${header.sObjectType}\","
                        + "\"id\":\"${header.sObjectId}\"}"))
                .log("UPDATE OK → ${body}")

                .otherwise()
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(400))
                .setBody(simple("{\"status\":\"error\",\"message\":"
                        + "\"Unknown operation: ${header.sfOperation}\"}"))
                .end();
    }

    // ════════════════════════════════════════════════════════════════════════
    //  JSON Sanitizer
    // ════════════════════════════════════════════════════════════════════════
    private void sanitizeJsonBody(Exchange exchange) throws Exception {
        String raw = exchange.getIn().getBody(String.class);

        if (raw == null || raw.isBlank()) {
            LOG.warn("Sanitizer: received empty body — replacing with {}");
            exchange.getIn().setBody("{}");
            return;
        }

        String working = raw.trim();

        working = working.replaceAll("\"[^\"]+\"\\s*:\\s*(?=[,}\\]])", "");
        working = working.replaceAll(",\\s*}", "}");
        working = working.replaceAll(",\\s*]", "]");
        working = working.replaceAll(",+", ",");
        working = working.replaceAll("\\{,", "{");
        working = working.replaceAll(",}", "}");

        Map<String, Object> parsed;
        try {
            parsed = objectMapper.readValue(working, new TypeReference<Map<String, Object>>() {});
        } catch (Exception parseEx) {
            LOG.error("Sanitizer: could not parse body after regex fix. Raw={} Error={}", raw, parseEx.getMessage());
            exchange.getIn().setBody("{}");
            return;
        }

        Map<String, Object> clean     = deepClean(parsed);
        String              sanitized = objectMapper.writeValueAsString(clean);
        LOG.info("Sanitizer: {} keys kept (dropped {} null/empty keys)",
                clean.size(), parsed.size() - clean.size());
        exchange.getIn().setBody(sanitized);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> deepClean(Map<String, Object> input) {
        Map<String, Object> result = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : input.entrySet()) {
            Object val = entry.getValue();
            if (val == null) continue;
            if (val instanceof String) {
                String s = ((String) val).trim();
                if (s.isEmpty() || "null".equalsIgnoreCase(s)) continue;
                result.put(entry.getKey(), s);
            } else if (val instanceof Map) {
                Map<String, Object> nested = deepClean((Map<String, Object>) val);
                if (!nested.isEmpty()) result.put(entry.getKey(), nested);
            } else {
                result.put(entry.getKey(), val);
            }
        }
        return result;
    }

    // ════════════════════════════════════════════════════════════════════════
    //  Body Builder
    // ════════════════════════════════════════════════════════════════════════
    private void buildBodyFromHeaders(Exchange exchange) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();

        body.put("clientId",     requireHeader(exchange, "sf_clientId"));
        body.put("clientSecret", requireHeader(exchange, "sf_clientSecret"));
        body.put("username",     requireHeader(exchange, "sf_username"));
        body.put("password",     requireHeader(exchange, "sf_password"));
        body.put("operation",    requireHeader(exchange, "sf_operation"));

        String loginUrl = exchange.getIn().getHeader("loginUrl", String.class);
        if (loginUrl != null && !loginUrl.trim().isEmpty()) {
            body.put("loginUrl", loginUrl.trim());
        }

        for (String headerName : KNOWN_DATA_HEADERS) {
            Object val = exchange.getIn().getHeader(headerName);
            if (val == null) continue;
            String strVal = val.toString().trim();
            if (strVal.isEmpty() || "null".equalsIgnoreCase(strVal)) continue;
            body.put(headerName, strVal);
        }

        String safeJson = objectMapper.writeValueAsString(body);
        exchange.getIn().setBody(safeJson);
        LOG.debug("buildBodyFromHeaders → built body for operation={} object={}",
                body.get("operation"), body.get("object"));
    }

    private String requireHeader(Exchange exchange, String name) {
        Object val = exchange.getIn().getHeader(name);
        if (val == null || val.toString().trim().isEmpty()) {
            throw new IllegalStateException("Missing required header: " + name);
        }
        return val.toString().trim();
    }

    // ════════════════════════════════════════════════════════════════════════
    //  Core Processor
    // ════════════════════════════════════════════════════════════════════════
    @SuppressWarnings("unchecked")
    private void processRequest(Exchange exchange) throws Exception {

        Map<String, Object> body = exchange.getIn().getBody(Map.class);
        if (body == null || body.isEmpty()) {
            throw new IllegalArgumentException("Request body cannot be empty");
        }

        String clientId     = pullString(body, "clientId");
        String clientSecret = pullString(body, "clientSecret");
        String username     = pullString(body, "username");
        String password     = pullString(body, "password");
        String loginUrl     = pullString(body, "loginUrl");
        String operation    = pullString(body, "operation");
        String objectType   = pullString(body, "object");
        String soql         = pullString(body, "soql");
        String customFields = pullString(body, "customFields");

        CONTROL_FIELDS.forEach(body::remove);

        requireNonBlank(clientId,     "clientId");
        requireNonBlank(clientSecret, "clientSecret");
        requireNonBlank(username,     "username");
        requireNonBlank(password,     "password");
        requireNonBlank(operation,    "operation");

        String sfOperation = normalizeOperation(operation);

        if (!"query".equals(sfOperation)) requireNonBlank(objectType, "object");

        if (loginUrl == null || loginUrl.isEmpty()) loginUrl = "https://login.salesforce.com";

        if (objectType != null && !registry.isKnownObject(objectType)) {
            LOG.warn("SObject '{}' not in registry — field filtering uses generic fallback", objectType);
        }

        String componentKey = "sf-" + Math.abs((clientId + "|" + username).hashCode());
        getOrCreateSalesforceComponent(componentKey, clientId, clientSecret,
                username, password, loginUrl, exchange.getContext());

        exchange.getIn().setHeader("salesforceComponentName", componentKey);
        exchange.getIn().setHeader("sfOperation", sfOperation);
        exchange.getIn().setHeader("sObjectType", objectType != null ? objectType.trim() : "");

        LOG.info("Incoming SF request — operation={} object={}", sfOperation, objectType);

        if ("query".equals(sfOperation)) {
            handleQuery(exchange, body, objectType, soql);
            return;
        }

        Map<String, Object> payload = registry.filterPayload(objectType, new HashMap<>(body));

        if (customFields != null && !customFields.isEmpty()) {
            mergeCustomFields(payload, customFields);
        }

        if (isIdRequired(sfOperation)) {
            Object id = payload.remove("Id");
            if (id == null || id.toString().trim().isEmpty()) {
                throw new IllegalArgumentException(
                        "Missing 'Id' for operation '" + sfOperation + "'. "
                                + "Run a query first to find the record Id.");
            }
            exchange.getIn().setHeader("sObjectId", id.toString().trim());
        } else {
            SYSTEM_READ_ONLY_FIELDS.forEach(payload::remove);
            exchange.getIn().setHeader("sObjectId", "");
        }

        LOG.info("SF {} | object={} | fields={} | payloadSize={}",
                sfOperation, objectType, payload.keySet(), payload.size());
        exchange.getIn().setBody(objectMapper.writeValueAsString(payload));
    }

    // ════════════════════════════════════════════════════════════════════════
    //  Query Handler
    // ════════════════════════════════════════════════════════════════════════
    private void handleQuery(Exchange exchange,
                             Map<String, Object> body,
                             String objectType,
                             String soql) throws Exception {
        if (soql == null || soql.trim().isEmpty()) {

            requireNonBlank(objectType, "object (required for query without soql)");

            Map<String, Object> filters = new LinkedHashMap<>();
            for (Map.Entry<String, Object> e : body.entrySet()) {
                Object v = e.getValue();
                if (v == null) continue;
                String s = v.toString().trim();
                if (s.isEmpty() || "null".equalsIgnoreCase(s)) continue;
                filters.put(e.getKey(), s);
            }

            String selectClause = registry.buildSelectClause(objectType);

            if (filters.isEmpty()) {
                soql = "SELECT " + selectClause + " FROM " + objectType.trim() + " LIMIT 200";
                LOG.info("No filters — fetching all '{}' records (LIMIT 200)", objectType);
            } else {
                StringBuilder where = new StringBuilder();
                int i = 0;
                for (Map.Entry<String, Object> e : filters.entrySet()) {
                    if (i++ > 0) where.append(" AND ");
                    String safeVal = registry.escapeSoqlValue(e.getValue().toString());
                    where.append(e.getKey()).append(" = '").append(safeVal).append("'");
                }
                soql = "SELECT " + selectClause + " FROM " + objectType.trim() + " WHERE " + where;
                LOG.info("Auto-SOQL for '{}': {}", objectType, soql);
            }
        } else {
            LOG.info("Using raw SOQL: {}", soql);
        }

        String encoded = java.net.URLEncoder.encode(soql.trim(), java.nio.charset.StandardCharsets.UTF_8);
        exchange.getIn().setHeader("encodedSoqlQuery", encoded);
        exchange.getIn().setBody("");
    }

    // ════════════════════════════════════════════════════════════════════════
    //  Custom Fields Merger
    // ════════════════════════════════════════════════════════════════════════
    private void mergeCustomFields(Map<String, Object> target, String customFieldsJson) {
        if (customFieldsJson == null) return;
        try {
            String json = customFieldsJson.trim();

            if (json.startsWith("{") && !json.startsWith("{\"")) {
                json = convertJavaMapFormatToJson(json);
                LOG.info("Converted Java Map format to JSON: {}", json);
            }

            if (json.startsWith("\"") && json.endsWith("\"") && json.length() > 2) {
                json = json.substring(1, json.length() - 1)
                        .replace("\\\\", "\\")
                        .replace("\\\"", "\"");
            }

            if (json.isEmpty() || "null".equalsIgnoreCase(json) || !json.startsWith("{")) {
                LOG.warn("customFields not a valid JSON object after processing: {}", json);
                return;
            }

            Map<String, Object> custom =
                    objectMapper.readValue(json, new TypeReference<Map<String, Object>>() {});

            int merged = 0;
            for (Map.Entry<String, Object> e : custom.entrySet()) {
                Object val = e.getValue();
                if (val == null || val.toString().trim().isEmpty()) continue;
                String key = e.getKey().trim();
                if (!key.endsWith("__c")) {
                    key = key + "__c";
                    LOG.info("Auto-appended __c: {} → {}", e.getKey(), key);
                }
                target.put(key, val);
                merged++;
                LOG.info("Custom field merged: {} = {}", key, val);
            }
            LOG.info("Successfully merged {} custom field(s) into payload", merged);

        } catch (Exception ex) {
            LOG.warn("Failed to parse customFields '{}': {}", customFieldsJson, ex.getMessage());
        }
    }

    private String convertJavaMapFormatToJson(String javaMapStr) {
        try {
            String inner = javaMapStr.substring(1, javaMapStr.length() - 1).trim();
            if (inner.isEmpty()) return "{}";

            StringBuilder json  = new StringBuilder("{");
            String[]      pairs = inner.split(",(?![^{]*})");

            for (int i = 0; i < pairs.length; i++) {
                String pair    = pairs[i].trim();
                int    eqIndex = pair.indexOf('=');
                if (eqIndex < 0) continue;
                String key = pair.substring(0, eqIndex).trim();
                String val = pair.substring(eqIndex + 1).trim();
                if (i > 0) json.append(",");
                json.append("\"").append(key).append("\":")
                        .append("\"").append(val.replace("\"", "\\\"")).append("\"");
            }
            json.append("}");
            return json.toString();
        } catch (Exception e) {
            LOG.warn("Failed to convert Java Map format '{}': {}", javaMapStr, e.getMessage());
            return "{}";
        }
    }

    // ════════════════════════════════════════════════════════════════════════
    //  Salesforce Component (TTL cache)
    // ════════════════════════════════════════════════════════════════════════
    private void getOrCreateSalesforceComponent(
            String componentName,
            String clientId,
            String clientSecret,
            String username,
            String password,
            String loginUrl,
            CamelContext context) {

        RuntimeException[] error = {null};

        componentCache.compute(componentName, (key, existing) -> {
            if (existing != null && !existing.isExpired()) {
                LOG.debug("Reusing cached SalesforceComponent: {}", componentName);
                return existing;
            }

            if (existing != null) {
                LOG.info("SalesforceComponent TTL expired — recreating: {}", componentName);
                try { existing.component.stop(); } catch (Exception ignore) {
                    LOG.warn("Error stopping expired component: {}", ignore.getMessage());
                }
                context.removeComponent(componentName);
            }

            SalesforceLoginConfig loginConfig = new SalesforceLoginConfig();
            loginConfig.setClientId(clientId);
            loginConfig.setClientSecret(clientSecret);
            loginConfig.setUserName(username);
            loginConfig.setPassword(password);
            loginConfig.setLoginUrl(loginUrl);

            SalesforceComponent component = new SalesforceComponent(context);
            component.setLoginConfig(loginConfig);
            context.addComponent(componentName, component);

            try {
                component.start();
                LOG.info("Created and started SalesforceComponent: {}", componentName);
            } catch (Exception startEx) {
                try { context.removeComponent(componentName); } catch (Exception ignore) {}
                error[0] = new RuntimeException(
                        "Failed to start SalesforceComponent '" + componentName + "': "
                                + startEx.getMessage(), startEx);
                return null;
            }

            return new SalesforceComponentEntry(component);
        });

        if (error[0] != null) throw error[0];
    }

    // ════════════════════════════════════════════════════════════════════════
    //  Helpers
    // ════════════════════════════════════════════════════════════════════════
    private String pullString(Map<String, Object> map, String key) {
        Object val = map.remove(key);
        if (val == null) return null;
        String s = val.toString().trim();
        return s.isEmpty() ? null : s;
    }

    private void requireNonBlank(String value, String fieldName) {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException("Missing required field: '" + fieldName + "'");
        }
    }

    private String normalizeOperation(String operation) {
        switch (operation.trim().toLowerCase()) {
            case "create": return "create";
            case "update": return "update";
            case "get":
            case "read":   return "get";
            case "delete": return "delete";
            case "query":  return "query";
            default:
                throw new IllegalArgumentException(
                        "Unknown operation '" + operation + "'. "
                                + "Must be one of: create, update, get, read, delete, query.");
        }
    }

    private boolean isIdRequired(String sfOperation) {
        return "update".equals(sfOperation)
                || "delete".equals(sfOperation)
                || "get".equals(sfOperation);
    }

    private String buildErrorJson(int code, String error, String message) {
        String safeMsg = (message == null ? "Unknown error" : message)
                .replace("\\", "\\\\")
                .replace("\"", "'");
        return String.format(
                "{\"status\":\"error\",\"code\":%d,\"error\":\"%s\",\"message\":\"%s\"}",
                code, error, safeMsg);
    }

    // ════════════════════════════════════════════════════════════════════════
    //  TTL Cache Entry
    // ════════════════════════════════════════════════════════════════════════
    private static class SalesforceComponentEntry {
        final SalesforceComponent component;
        final long                createdAt;

        SalesforceComponentEntry(SalesforceComponent component) {
            this.component = component;
            this.createdAt = System.currentTimeMillis();
        }

        boolean isExpired() {
            return (System.currentTimeMillis() - createdAt) > TOKEN_TTL_MS;
        }
    }
}








//
//package com.example.demo_wanaku.Salesforce.Route;
//
//import com.fasterxml.jackson.databind.ObjectMapper;
//import org.apache.camel.CamelContext;
//import org.apache.camel.Exchange;
//import org.apache.camel.builder.RouteBuilder;
//import org.apache.camel.component.salesforce.SalesforceComponent;
//import org.apache.camel.component.salesforce.SalesforceLoginConfig;
//import org.apache.camel.model.rest.RestBindingMode;
//import org.slf4j.Logger;
//import org.slf4j.LoggerFactory;
//import org.springframework.stereotype.Component;
//
//import java.net.URI;
//import java.net.URLEncoder;
//import java.net.http.HttpClient;
//import java.net.http.HttpRequest;
//import java.net.http.HttpResponse;
//import java.nio.charset.StandardCharsets;
//import java.util.ArrayList;
//import java.util.HashMap;
//import java.util.List;
//import java.util.Map;
//import java.util.concurrent.ConcurrentHashMap;
//import java.util.regex.Matcher;
//import java.util.regex.Pattern;
//
//@Component
//public class SalesforceRouteBuilder extends RouteBuilder {
//
//    private static final Logger LOG = LoggerFactory.getLogger(SalesforceRouteBuilder.class);
//    private final ObjectMapper objectMapper;
//
//    private static final Map<String, SalesforceComponent> componentCache = new ConcurrentHashMap<>();
//
//    public SalesforceRouteBuilder(ObjectMapper objectMapper) {
//        this.objectMapper = objectMapper;
//    }
//
//    @Override
//    public void configure() {
//
//        // ─────────────────────────────────────────
//        // REST CONFIGURATION
//        // ─────────────────────────────────────────
//        restConfiguration()
//                .component("servlet")                  // uses Spring Boot's embedded servlet (Tomcat/Jetty)
//                .bindingMode(RestBindingMode.off)       // we handle JSON manually via ObjectMapper
//                .dataFormatProperty("prettyPrint", "true")
//                .contextPath("/api")                   // all endpoints prefixed with /api
//                .port(8080);
//
//        // ─────────────────────────────────────────
//        // REST ENDPOINT: POST /api/salesforce
//        //
//        // Required headers (passed as HTTP headers):
//        //   operation   – create | update | delete | read | convertLead |
//        //                 getOpportunity | getConvertedLead
//        //   object      – SObject type, e.g. Lead, Contact, Account …
//        //   clientId    – Salesforce Connected App client ID
//        //   clientSecret
//        //   username
//        //   password
//        //   loginUrl    – (optional) defaults to https://login.salesforce.com
//        // ─────────────────────────────────────────
//        rest("/salesforce")
//                .post()
//                .description("Execute a Salesforce operation")
//                .consumes("application/json")
//                .produces("application/json")
//                .to("direct:parseSalesforceRequest");
//
//        // ─────────────────────────────────────────
//        // BRIDGE ROUTE: Parse raw HTTP body → Map, then forward
//        // ─────────────────────────────────────────
//        from("direct:parseSalesforceRequest")
//                .routeId("salesforceRestBridge")
//                .process(exchange -> {
//                    String rawBody = exchange.getIn().getBody(String.class);
//                    if (rawBody == null || rawBody.isBlank()) {
//                        throw new IllegalArgumentException("Request body must not be empty");
//                    }
//                    Map<String, Object> bodyMap = objectMapper.readValue(rawBody, Map.class);
//                    exchange.getIn().setBody(bodyMap);
//
//                    // Promote ALL known headers from body → Camel headers
//                    for (String key : List.of(
//                            "operation", "object",
//                            "clientId", "clientSecret",
//                            "username", "password", "loginUrl"   // ← these were missing
//                    )) {
//                        promoteHeaderFromBody(exchange, bodyMap, key);
//                    }
//                })
//                .to("direct:handleSalesforce")
//                .process(exchange -> {
//                    Object body = exchange.getIn().getBody();
//                    if (!(body instanceof String)) {
//                        exchange.getIn().setBody(objectMapper.writeValueAsString(body));
//                    }
//                    exchange.getIn().setHeader(Exchange.CONTENT_TYPE, "application/json");
//                });
//        // ─────────────────────────────────────────
//        // MAIN ROUTE: Handle different Salesforce operations
//        // ─────────────────────────────────────────
//        from("direct:handleSalesforce")
//                .routeId("salesforceRoute")
//                .log("Processing Salesforce request - Operation: ${header.operation}, Object: ${header.object}")
//                .choice()
//                .when(simple("${header.operation.toLowerCase()} == 'convertlead'"))
//                .to("direct:convertLead")
//                .when(simple("${header.operation.toLowerCase()} == 'getopportunity'"))
//                .to("direct:getOpportunityByStage")
//                .when(simple("${header.operation.toLowerCase()} == 'getconvertedlead'"))
//                .to("direct:getConvertedLead")
//                .otherwise()
//                .process(this::generalSalesforceProcessor)
//                .toD("${header.salesforceComponentName}://${header.operation}SObject" +
//                        "?sObjectName=${header.sObjectType}" +
//                        "&sObjectId=${header.sObjectId}" +
//                        "&rawPayload=true")
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
//                .choice()
//                .when(simple("${header.operation} == 'read'"))
//                .log("Returning read response: ${body}")
//                .otherwise()
//                .setBody(simple("{\"status\":\"success\", \"operation\":\"${header.operation}\"}"))
//                .endChoice()
//                .end();
//
//        // ─────────────────────────────────────────
//        // ROUTE: Convert Lead via SOAP API
//        // ─────────────────────────────────────────
//        from("direct:convertLead")
//                .routeId("salesforceConvertLeadRoute")
//                .log("Processing Lead Conversion via SOAP API: ${body}")
//                .process(exchange -> {
//                    Map<String, Object> payload = exchange.getIn().getBody(Map.class);
//
//                    String clientId     = exchange.getIn().getHeader("clientId", String.class);
//                    String clientSecret = exchange.getIn().getHeader("clientSecret", String.class);
//                    String username     = exchange.getIn().getHeader("username", String.class);
//                    String password     = exchange.getIn().getHeader("password", String.class);
//                    String loginUrl     = exchange.getIn().getHeader("loginUrl", String.class);
//                    if (loginUrl == null || loginUrl.isBlank()) {
//                        loginUrl = "https://login.salesforce.com";
//                    }
//
//                    String tokenUrl = loginUrl + "/services/oauth2/token";
//                    String tokenRequestBody = "grant_type=password"
//                            + "&client_id="     + URLEncoder.encode(clientId,     StandardCharsets.UTF_8)
//                            + "&client_secret=" + URLEncoder.encode(clientSecret, StandardCharsets.UTF_8)
//                            + "&username="      + URLEncoder.encode(username,     StandardCharsets.UTF_8)
//                            + "&password="      + URLEncoder.encode(password,     StandardCharsets.UTF_8);
//
//                    HttpClient httpClient = HttpClient.newHttpClient();
//                    HttpRequest tokenRequest = HttpRequest.newBuilder()
//                            .uri(URI.create(tokenUrl))
//                            .header("Content-Type", "application/x-www-form-urlencoded")
//                            .POST(HttpRequest.BodyPublishers.ofString(tokenRequestBody))
//                            .build();
//
//                    HttpResponse<String> tokenResponse = httpClient.send(tokenRequest, HttpResponse.BodyHandlers.ofString());
//                    Map<String, Object> tokenJson = objectMapper.readValue(tokenResponse.body(), Map.class);
//                    String accessToken = (String) tokenJson.get("access_token");
//                    String instanceUrl = (String) tokenJson.get("instance_url");
//
//                    if (accessToken == null) {
//                        throw new RuntimeException("Failed to obtain Salesforce access token");
//                    }
//
//                    String leadId = (String) payload.get("leadId");
//                    if (leadId == null || leadId.isBlank()) {
//                        throw new IllegalArgumentException("leadId is required for convertLead");
//                    }
//
//                    String convertedStatus        = payload.getOrDefault("convertedStatus", "Closed - Converted").toString();
//                    String accountId              = (String) payload.get("accountId");
//                    String contactId              = (String) payload.get("contactId");
//                    String opportunityId          = (String) payload.get("opportunityId");
//                    boolean doNotCreateOpportunity = (opportunityId == null);
//
//                    StringBuilder soap = new StringBuilder();
//                    soap.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>")
//                            .append("<soapenv:Envelope xmlns:soapenv=\"http://schemas.xmlsoap.org/soap/envelope/\" xmlns:urn=\"urn:enterprise.soap.sforce.com\">")
//                            .append("<soapenv:Header>")
//                            .append("  <urn:CallOptions><urn:client>AutoX</urn:client></urn:CallOptions>")
//                            .append("  <urn:SessionHeader><urn:sessionId>").append(accessToken).append("</urn:sessionId></urn:SessionHeader>")
//                            .append("</soapenv:Header>")
//                            .append("<soapenv:Body>")
//                            .append("  <urn:convertLead>")
//                            .append("    <urn:leadConverts>")
//                            .append("      <urn:convertedStatus>").append(convertedStatus).append("</urn:convertedStatus>")
//                            .append("      <urn:doNotCreateOpportunity>").append(doNotCreateOpportunity).append("</urn:doNotCreateOpportunity>")
//                            .append("      <urn:leadId>").append(leadId).append("</urn:leadId>")
//                            .append("      <urn:overwriteLeadSource>false</urn:overwriteLeadSource>")
//                            .append("      <urn:sendNotificationEmail>false</urn:sendNotificationEmail>");
//                    if (accountId    != null) soap.append("      <urn:accountId>").append(accountId).append("</urn:accountId>");
//                    if (contactId    != null) soap.append("      <urn:contactId>").append(contactId).append("</urn:contactId>");
//                    if (opportunityId != null) soap.append("      <urn:opportunityId>").append(opportunityId).append("</urn:opportunityId>");
//                    soap.append("    </urn:leadConverts>")
//                            .append("  </urn:convertLead>")
//                            .append("</soapenv:Body>")
//                            .append("</soapenv:Envelope>");
//
//                    String soapUrl = instanceUrl + "/services/Soap/c/59.0";
//                    HttpRequest soapRequest = HttpRequest.newBuilder()
//                            .uri(URI.create(soapUrl))
//                            .header("Content-Type", "text/xml; charset=UTF-8")
//                            .header("SOAPAction", "convertLead")
//                            .POST(HttpRequest.BodyPublishers.ofString(soap.toString()))
//                            .build();
//
//                    HttpResponse<String> soapResponse = httpClient.send(soapRequest, HttpResponse.BodyHandlers.ofString());
//
//                    Map<String, Object> response = new HashMap<>();
//                    String responseXml = soapResponse.body();
//
//                    if (soapResponse.statusCode() == 200) {
//                        boolean success = !responseXml.contains("<success>false</success>");
//                        response.put("success",       success);
//                        response.put("leadId",        extractXmlValue(responseXml, "leadId"));
//                        response.put("accountId",     extractXmlValue(responseXml, "accountId"));
//                        response.put("contactId",     extractXmlValue(responseXml, "contactId"));
//                        response.put("opportunityId", extractXmlValue(responseXml, "opportunityId"));
//                    } else {
//                        response.put("success", false);
//                        response.put("errors",  List.of(Map.of("message", responseXml)));
//                    }
//
//                    exchange.getIn().setBody(response);
//                    exchange.getIn().setHeader(Exchange.HTTP_RESPONSE_CODE, 200);
//                });
//
//        // ─────────────────────────────────────────
//        // ROUTE: Get Opportunity by Stage
//        // ─────────────────────────────────────────
//        from("direct:getOpportunityByStage")
//                .routeId("salesforceGetOpportunityRoute")
//                .log("Fetching Opportunities for Account: ${body[AccountName]}")
//                .process(exchange -> {
//                    Map<String, Object> payload = exchange.getIn().getBody(Map.class);
//
//                    String clientId     = exchange.getIn().getHeader("clientId", String.class);
//                    String clientSecret = exchange.getIn().getHeader("clientSecret", String.class);
//                    String username     = exchange.getIn().getHeader("username", String.class);
//                    String password     = exchange.getIn().getHeader("password", String.class);
//                    String loginUrl     = exchange.getIn().getHeader("loginUrl", String.class);
//
//                    String componentName = "salesforce" + clientId.hashCode();
//                    getOrCreateSalesforceComponent(componentName, clientId, clientSecret,
//                            username, password, loginUrl, exchange.getContext());
//
//                    exchange.getIn().setHeader("salesforceComponentName", componentName);
//
//                    String selectFields = "SELECT Id, Name, StageName, Amount, CloseDate, AccountId, Account.Name, " +
//                            "OwnerId, Owner.Name, ContactId, Probability, Description, LeadSource, Type, NextStep, " +
//                            "ForecastCategory, IsClosed, IsWon, CreatedDate, LastModifiedDate FROM Opportunity";
//
//                    List<String> conditions = new ArrayList<>();
//                    if (payload.get("AccountName") != null)
//                        conditions.add("Account.Name = '" + escapeSOQL(payload.get("AccountName").toString()) + "'");
//                    if (payload.get("StageName")   != null)
//                        conditions.add("StageName = '"    + payload.get("StageName")   + "'");
//                    if (payload.get("Name")        != null)
//                        conditions.add("Name = '"         + payload.get("Name")        + "'");
//                    if (payload.get("AccountId")   != null)
//                        conditions.add("AccountId = '"    + payload.get("AccountId")   + "'");
//
//                    String query = selectFields;
//                    if (!conditions.isEmpty()) query += " WHERE " + String.join(" AND ", conditions);
//                    query += " ORDER BY CreatedDate DESC";
//
//                    exchange.getIn().setHeader("sObjectQuery", query);
//                })
//                .toD("${header.salesforceComponentName}://query?sObjectQuery=${header.sObjectQuery}&rawPayload=true")
//                .process(exchange -> {
//                    String raw = exchange.getIn().getBody(String.class);
//                    Map<String, Object> result = objectMapper.readValue(raw, Map.class);
//                    exchange.getIn().setBody(result);
//                    exchange.getIn().setHeader(Exchange.HTTP_RESPONSE_CODE, 200);
//                });
//    }
//
//    // ── Helpers ──────────────────────────────────────────────────────────────
//
//    /**
//     * If the HTTP header is absent, try to pull the value from the JSON body map
//     * and set it as a Camel header (does NOT remove it from the body map).
//     */
//    private void promoteHeaderFromBody(Exchange exchange, Map<String, Object> body, String key) {
//        if (exchange.getIn().getHeader(key) == null && body.containsKey(key)) {
//            exchange.getIn().setHeader(key, body.get(key).toString());
//        }
//    }
//
//    private void generalSalesforceProcessor(Exchange exchange) throws Exception {
//        Map<String, Object> payload = exchange.getIn().getBody(Map.class);
//
//        if (payload == null || payload.isEmpty()) {
//            throw new IllegalArgumentException("Payload cannot be null or empty");
//        }
//
//        String objectType   = exchange.getIn().getHeader("object",       String.class);
//        String operation    = exchange.getIn().getHeader("operation",     String.class);
//        String clientId     = exchange.getIn().getHeader("clientId",     String.class);
//        String clientSecret = exchange.getIn().getHeader("clientSecret", String.class);
//        String username     = exchange.getIn().getHeader("username",     String.class);
//        String password     = exchange.getIn().getHeader("password",     String.class);
//        String loginUrl     = exchange.getIn().getHeader("loginUrl",     String.class);
//
//        if (objectType == null || operation == null || clientId == null ||
//                clientSecret == null || username == null || password == null) {
//            throw new IllegalArgumentException("Missing required headers");
//        }
//
//        String componentName = "salesforce" + clientId.hashCode();
//        getOrCreateSalesforceComponent(componentName, clientId, clientSecret,
//                username, password, loginUrl, exchange.getContext());
//
//        exchange.getIn().setHeader("sObjectType",             objectType);
//        exchange.getIn().setHeader("operation",               operation);
//        exchange.getIn().setHeader("salesforceComponentName", componentName);
//
//        Object id = payload.get("Id");
//        if (id != null && ("update".equalsIgnoreCase(operation) ||
//                "delete".equalsIgnoreCase(operation) ||
//                "read".equalsIgnoreCase(operation))) {
//            exchange.getIn().setHeader("sObjectId", id);
//            payload.remove("Id");
//        }
//
//        exchange.getIn().setBody(objectMapper.writeValueAsString(payload));
//    }
//
//    private String escapeSOQL(String value) {
//        if (value == null) return "";
//        return value.replace("'", "\\'").replace("\\", "\\\\");
//    }
//
//    private String extractXmlValue(String xml, String tagName) {
//        Pattern pattern = Pattern.compile(
//                "<(?:[^:>]+:)?" + Pattern.quote(tagName) + ">(.*?)</(?:[^:>]+:)?" + Pattern.quote(tagName) + ">",
//                Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
//        Matcher matcher = pattern.matcher(xml);
//        return matcher.find() ? matcher.group(1).trim() : null;
//    }
//
//    private synchronized SalesforceComponent getOrCreateSalesforceComponent(
//            String componentName, String clientId, String clientSecret,
//            String username, String password, String loginUrl, CamelContext context) {
//
//        SalesforceComponent cached = componentCache.get(componentName);
//        if (cached != null) return cached;
//
//        org.apache.camel.Component existing = context.hasComponent(componentName);
//        if (existing instanceof SalesforceComponent sfComponent) {
//            componentCache.put(componentName, sfComponent);
//            return sfComponent;
//        }
//
//        SalesforceComponent salesforceComponent = new SalesforceComponent(context);
//        SalesforceLoginConfig loginConfig = new SalesforceLoginConfig();
//        loginConfig.setClientId(clientId);
//        loginConfig.setClientSecret(clientSecret);
//        loginConfig.setUserName(username);
//        loginConfig.setPassword(password);
//        loginConfig.setLoginUrl(loginUrl != null ? loginUrl : "https://login.salesforce.com");
//
//        salesforceComponent.setLoginConfig(loginConfig);
//        context.addComponent(componentName, salesforceComponent);
//        componentCache.put(componentName, salesforceComponent);
//
//        return salesforceComponent;
//    }
//
//    public static void clearComponentCache() {
//        LOG.info("Clearing Salesforce component cache");
//        componentCache.clear();
//    }
//}