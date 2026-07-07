
package com.autox.mcp.salesforce;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.camel.CamelContext;
import org.apache.camel.Exchange;
import org.apache.camel.ProducerTemplate;
import org.apache.camel.builder.RouteBuilder;
import org.apache.camel.component.salesforce.SalesforceComponent;
import org.apache.camel.component.salesforce.SalesforceLoginConfig;
import org.apache.camel.component.salesforce.api.SalesforceException;
import org.apache.camel.model.rest.RestBindingMode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class SalesforceRouteBuilder extends RouteBuilder {

    private static final Logger LOG = LoggerFactory.getLogger(SalesforceRouteBuilder.class);
    private static final long CACHE_TTL_MS = 90L * 60L * 1000L;
    private static final int SOQL_MAX_LIMIT = 200;

    // ════════════════════════════════════════════════════════════════════════
    //  Component Cache  (merged from Document 1)
    // ════════════════════════════════════════════════════════════════════════
    private static final Map<String, CachedSalesforceComponent> COMPONENT_CACHE =
            new ConcurrentHashMap<>();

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
    private final Registry registry = new Registry();

    public SalesforceRouteBuilder(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    static class CachedSalesforceComponent {
        private final SalesforceComponent component;
        private final long createdAtMs;

        CachedSalesforceComponent(SalesforceComponent component, long createdAtMs) {
            this.component = component;
            this.createdAtMs = createdAtMs;
        }

        boolean isExpired(long nowMs) {
            return nowMs - createdAtMs > CACHE_TTL_MS;
        }

        boolean isUsable(CamelContext context, String componentName) {
            return component != null
                    && component.isStarted()
                    && context.hasComponent(componentName) != null;
        }
    }

    // ════════════════════════════════════════════════════════════════════════
    //  Registry
    // ════════════════════════════════════════════════════════════════════════
    static class Registry {

        private static final Logger RLOG = LoggerFactory.getLogger(Registry.class);
        private static final Map<String, List<String>> OBJECT_FIELDS = new HashMap<>();

        static {
            OBJECT_FIELDS.put("lead", Arrays.asList(
                    "Id", "FirstName", "LastName", "Email", "Phone", "Company",
                    "Status", "LeadSource", "Industry", "Title", "Rating",
                    "Website", "MobilePhone", "Fax",
                    "Street", "City", "State", "PostalCode", "Country",
                    "Description", "AnnualRevenue", "NumberOfEmployees",
                    "CreatedDate", "LastModifiedDate"
            ));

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

            OBJECT_FIELDS.put("opportunity", Arrays.asList(
                    "Id", "Name", "AccountId", "StageName", "CloseDate",
                    "Amount", "Probability", "LeadSource", "Type",
                    "NextStep", "Description", "IsClosed", "IsWon",
                    "ForecastCategory", "CampaignId", "OwnerId",
                    "CreatedDate", "LastModifiedDate"
            ));

            OBJECT_FIELDS.put("case", Arrays.asList(
                    "Id", "CaseNumber", "Subject", "Description", "Status",
                    "Priority", "Origin", "AccountId", "ContactId",
                    "Type", "Reason", "IsEscalated", "OwnerId",
                    "SuppliedEmail", "SuppliedName", "SuppliedPhone",
                    "CreatedDate", "LastModifiedDate"
            ));

            OBJECT_FIELDS.put("campaign", Arrays.asList(
                    "Id", "Name", "Type", "Status", "StartDate", "EndDate",
                    "BudgetedCost", "ActualCost", "ExpectedRevenue",
                    "NumberOfLeads", "NumberOfContacts", "NumberOfOpportunities",
                    "Description", "IsActive", "OwnerId",
                    "CreatedDate", "LastModifiedDate"
            ));

            OBJECT_FIELDS.put("task", Arrays.asList(
                    "Id", "Subject", "Status", "Priority", "WhoId",
                    "WhatId", "OwnerId", "ActivityDate", "Description",
                    "Type", "IsHighPriority", "IsClosed",
                    "CreatedDate", "LastModifiedDate"
            ));

            OBJECT_FIELDS.put("event", Arrays.asList(
                    "Id", "Subject", "WhoId", "WhatId", "OwnerId",
                    "StartDateTime", "EndDateTime", "DurationInMinutes",
                    "Location", "Description", "IsAllDayEvent",
                    "IsPrivate", "ShowAs",
                    "CreatedDate", "LastModifiedDate"
            ));

            OBJECT_FIELDS.put("product2", Arrays.asList(
                    "Id", "Name", "ProductCode", "Description", "IsActive",
                    "Family", "StockKeepingUnit",
                    "CreatedDate", "LastModifiedDate"
            ));

            OBJECT_FIELDS.put("pricebook2", Arrays.asList(
                    "Id", "Name", "IsActive", "IsStandard",
                    "Description", "CreatedDate", "LastModifiedDate"
            ));

            OBJECT_FIELDS.put("pricebookentry", Arrays.asList(
                    "Id", "Name", "Pricebook2Id", "Product2Id",
                    "UnitPrice", "IsActive", "UseStandardPrice",
                    "CreatedDate", "LastModifiedDate"
            ));

            OBJECT_FIELDS.put("contract", Arrays.asList(
                    "Id", "AccountId", "Status", "StartDate",
                    "ContractTerm", "OwnerId", "Description",
                    "BillingStreet", "BillingCity", "BillingState",
                    "BillingPostalCode", "BillingCountry",
                    "CreatedDate", "LastModifiedDate"
            ));
        }

        public List<String> getFields(String objectType) {
            if (objectType == null || objectType.trim().isEmpty()) return Collections.emptyList();
            List<String> fields = OBJECT_FIELDS.get(objectType.trim().toLowerCase());
            if (fields == null) {
                RLOG.warn("Unknown SObject '{}' — using generic field fallback", objectType);
                return Arrays.asList("Id", "Name", "CreatedDate", "LastModifiedDate");
            }
            return fields;
        }

        public String buildSelectClause(String objectType) {
            return String.join(", ", getFields(objectType));
        }

        public boolean isValidField(String objectType, String fieldName) {
            if (fieldName == null || fieldName.trim().isEmpty()) return false;
            String trimmed = fieldName.trim();
            if (!isSafeFieldName(trimmed)) return false;
            if (trimmed.endsWith("__c")) return true;
            return getFields(objectType).stream().anyMatch(f -> f.equalsIgnoreCase(trimmed));
        }

        public boolean isSafeFieldName(String fieldName) {
            return fieldName != null
                    && fieldName.matches("[A-Za-z_][A-Za-z0-9_]*(?:\\.[A-Za-z_][A-Za-z0-9_]*)?");
        }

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

        public boolean isKnownObject(String objectType) {
            if (objectType == null) return false;
            return OBJECT_FIELDS.containsKey(objectType.trim().toLowerCase());
        }

        public Set<String> getSupportedObjects() {
            return Collections.unmodifiableSet(OBJECT_FIELDS.keySet());
        }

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
                .process(this::removeSensitiveInternalHeaders)
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(400))
                .setBody(exchange -> {
                    Exception ex = exchange.getProperty(Exchange.EXCEPTION_CAUGHT, Exception.class);
                    String msg = ex != null ? ex.getMessage() : "Bad request";
                    return buildErrorJson(400, "Bad Request", msg);
                })
                .log("Validation error: ${exception.message}");

        onException(SalesforceException.class)
                .handled(true)
                .process(exchange -> {
                    String componentName = exchange.getIn().getHeader("salesforceComponentName", String.class);
                    Exception ex = exchange.getProperty(Exchange.EXCEPTION_CAUGHT, Exception.class);

                    if (isStoppedSalesforceClientError(ex)) {
                        LOG.warn("Salesforce client stopped during request. Removing cached component: {}", componentName);
                        removeBrokenSalesforceComponent(componentName, exchange.getContext());
                    }

                    removeSensitiveInternalHeaders(exchange);
                })
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(502))
                .setBody(exchange -> buildErrorJson(
                        502,
                        "Salesforce Error",
                        "Salesforce request failed. Please retry. If it continues, check credentials, Salesforce availability, and requested object/fields."
                ))
                .log("Salesforce error: ${exception.message}");

        onException(Exception.class)
                .handled(true)
                .process(exchange -> {
                    Exception ex = exchange.getProperty(Exchange.EXCEPTION_CAUGHT, Exception.class);
                    String componentName = exchange.getIn().getHeader("salesforceComponentName", String.class);

                    if (isStoppedSalesforceClientError(ex)) {
                        LOG.warn("Stopped Salesforce client detected in generic exception. Removing cached component: {}", componentName);
                        removeBrokenSalesforceComponent(componentName, exchange.getContext());
                    }

                    removeSensitiveInternalHeaders(exchange);
                })
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(500))
                .setBody(exchange -> {
                    Exception ex = exchange.getProperty(Exchange.EXCEPTION_CAUGHT, Exception.class);
                    LOG.error("Unexpected Salesforce route error: {}", ex != null ? ex.getMessage() : "unknown", ex);
                    return buildErrorJson(
                            500,
                            "Internal Server Error",
                            "Request failed due to an internal processing error."
                    );
                });

        restConfiguration()
                .component("servlet")
                .contextPath("/api/Autox")
                .bindingMode(RestBindingMode.off);

        rest("/salesforce")
                .post()
                .consumes("application/json")
                .produces("application/json")
                .to("direct:handleSalesforceJson");

        rest("/salesforce")
                .post("/test")
                .consumes("application/json")
                .produces("application/json")
                .to("direct:testSalesforceConnection");

        from("direct:buildBodyFromHeaders")
                .routeId("salesforce-body-builder")
                .process(this::buildBodyFromHeaders);

        from("direct:testSalesforceConnection")
                .routeId("salesforce-connection-test")
                .process(this::sanitizeJsonBody)
                .unmarshal().json(org.apache.camel.model.dataformat.JsonLibrary.Jackson)
                .process(this::prepareSalesforceConnectionTest)
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
                .process(exchange -> exchange.getMessage().setBody(objectMapper.writeValueAsString(Map.of(
                        "status", "success",
                        "message", "Salesforce connection test passed"
                ))))
                .process(this::removeSensitiveInternalHeaders);

        from("direct:handleSalesforceJson")
                .routeId("salesforce-universal-route")
                .log("Incoming Salesforce request")
                .process(this::sanitizeJsonBody)
                .unmarshal().json(org.apache.camel.model.dataformat.JsonLibrary.Jackson)
                .process(this::processRequest)

                .choice()

                .when(simple("${header.sfOperation} == 'query'"))
                .process(this::executeSalesforceWithRetry)
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
                .log("QUERY OK")

                .when(simple("${header.sfOperation} == 'delete'"))
                .process(this::executeSalesforceWithRetry)
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
                .setBody(simple("{\"status\":\"success\",\"operation\":\"delete\","
                        + "\"object\":\"${header.sObjectType}\","
                        + "\"id\":\"${header.sObjectId}\"}"))
                .log("DELETE OK")

                .when(simple("${header.sfOperation} == 'create'"))
                .process(this::executeSalesforceWithRetry)
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(201))
                .log("CREATE OK")

                .when(simple("${header.sfOperation} == 'get'"))
                .process(this::executeSalesforceWithRetry)
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
                .log("GET OK")

                .when(simple("${header.sfOperation} == 'update'"))
                .process(this::executeSalesforceWithRetry)
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
                .setBody(simple("{\"status\":\"success\",\"operation\":\"update\","
                        + "\"object\":\"${header.sObjectType}\","
                        + "\"id\":\"${header.sObjectId}\"}"))
                .log("UPDATE OK")

                .otherwise()
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(400))
                .setBody(simple("{\"status\":\"error\",\"message\":"
                        + "\"Unknown operation: ${header.sfOperation}\"}"))
                .end()
                .process(this::removeSensitiveInternalHeaders);
    }

    // ════════════════════════════════════════════════════════════════════════
    //  Salesforce Connection Test (health check — bypasses cache)
    // ════════════════════════════════════════════════════════════════════════
    private void prepareSalesforceConnectionTest(Exchange exchange) throws Exception {

        Map<String, Object> body = exchange.getIn().getBody(Map.class);
        if (body == null || body.isEmpty()) {
            throw new IllegalArgumentException("Request body cannot be empty");
        }

        String clientId     = pullString(body, "clientId");
        String clientSecret = pullString(body, "clientSecret");
        String username     = pullString(body, "username");
        String password     = pullString(body, "password");
        String loginUrl     = Optional.ofNullable(pullString(body, "loginUrl"))
                .orElse("https://login.salesforce.com");

        requireNonBlank(clientId,     "clientId");
        requireNonBlank(clientSecret, "clientSecret");
        requireNonBlank(username,     "username");
        requireNonBlank(password,     "password");

        String formBody = String.join("&",
                "grant_type=password",
                "client_id="     + urlEncode(clientId),
                "client_secret=" + urlEncode(clientSecret),
                "username="      + urlEncode(username),
                "password="      + urlEncode(password)
        );

        var request = java.net.http.HttpRequest.newBuilder()
                .uri(java.net.URI.create(loginUrl + "/services/oauth2/token"))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(java.net.http.HttpRequest.BodyPublishers.ofString(formBody))
                .build();

        var response = java.net.http.HttpClient.newHttpClient()
                .send(request, java.net.http.HttpResponse.BodyHandlers.ofString());

        if (response.statusCode() != 200) {
            throw new IllegalArgumentException(
                    "Salesforce authentication failed with status " + response.statusCode()
                            + ". Check clientId/clientSecret/username/password/loginUrl.");
        }

        LOG.info("Salesforce connection test passed for username={}", username);
    }
    private void getOrCreateSalesforceComponent(
            String componentName,
            String clientId,
            String clientSecret,
            String username,
            String password,
            String loginUrl,
            CamelContext context) {

        long nowMs = System.currentTimeMillis();

        synchronized (COMPONENT_CACHE) {
            CachedSalesforceComponent cached = COMPONENT_CACHE.get(componentName);

            if (cached != null) {
                if (!cached.isExpired(nowMs) && cached.isUsable(context, componentName)) {
                    LOG.debug("Salesforce component cache HIT: {}", componentName);
                    return;
                }

                LOG.warn("Salesforce component cache entry expired/stopped/missing. Recreating: {}", componentName);
                COMPONENT_CACHE.remove(componentName);
                safeRemoveComponent(componentName, context, cached.component);
            }

            LOG.info("Creating Salesforce component: {}", componentName);

            SalesforceLoginConfig loginConfig = new SalesforceLoginConfig();
            loginConfig.setClientId(clientId);
            loginConfig.setClientSecret(clientSecret);
            loginConfig.setUserName(username);
            loginConfig.setPassword(password);
            loginConfig.setLoginUrl(
                    loginUrl != null && !loginUrl.trim().isEmpty()
                            ? loginUrl.trim()
                            : "https://login.salesforce.com"
            );

            SalesforceComponent component = new SalesforceComponent(context);
            component.setLoginConfig(loginConfig);

            try {
                context.addComponent(componentName, component);
                component.start();

                COMPONENT_CACHE.put(componentName, new CachedSalesforceComponent(component, nowMs));
                LOG.info("Salesforce component registered and started: {}", componentName);

            } catch (Exception ex) {
                LOG.error("Failed to initialize Salesforce component '{}': {}", componentName, ex.getMessage(), ex);
                safeRemoveComponent(componentName, context, component);
                throw new IllegalStateException("Failed to initialize Salesforce component", ex);
            }
        }
    }

    /**
     * Do not call this method inside active request flow. Use only from a controlled scheduled cleanup
     * if you later add reference tracking or can guarantee no in-flight request is using the component.
     */
    private void cleanupExpiredComponents(CamelContext context, long nowMs) {
        for (Map.Entry<String, CachedSalesforceComponent> entry : COMPONENT_CACHE.entrySet()) {
            CachedSalesforceComponent cached = entry.getValue();
            if (cached != null && cached.isExpired(nowMs) && COMPONENT_CACHE.remove(entry.getKey(), cached)) {
                safeRemoveComponent(entry.getKey(), context, cached.component);
            }
        }
    }

    private void safeRemoveComponent(String componentName, CamelContext context, SalesforceComponent component) {
        try {
            if (component != null && component.isStarted()) {
                component.stop();
            }
        } catch (Exception stopEx) {
            LOG.warn("Error stopping Salesforce component '{}': {}", componentName, stopEx.getMessage());
        }

        try {
            if (context.hasComponent(componentName) != null) {
                context.removeComponent(componentName);
            }
        } catch (Exception removeEx) {
            LOG.warn("Error removing Salesforce component '{}': {}", componentName, removeEx.getMessage());
        }
    }

    private void executeSalesforceWithRetry(Exchange exchange) throws Exception {
        String componentName = exchange.getIn().getHeader("salesforceComponentName", String.class);
        String operation = exchange.getIn().getHeader("sfOperation", String.class);

        requireNonBlank(componentName, "salesforceComponentName");
        requireNonBlank(operation, "sfOperation");

        String endpointUri = buildSalesforceEndpointUri(exchange, componentName, operation);
        Exception firstFailure = null;

        for (int attempt = 1; attempt <= 2; attempt++) {
            ProducerTemplate template = null;

            try {
                LOG.info("Executing Salesforce operation='{}', attempt={}", operation, attempt);

                template = exchange.getContext().createProducerTemplate();
                Exchange response = template.request(endpointUri, request -> {
                    request.getIn().setHeaders(new HashMap<>(exchange.getIn().getHeaders()));
                    request.getIn().setBody(exchange.getIn().getBody());
                });

                if (response.getException() != null) {
                    throw response.getException();
                }

                exchange.getMessage().setHeaders(new HashMap<>(exchange.getIn().getHeaders()));
                exchange.getMessage().setBody(response.getMessage().getBody());
                return;

            } catch (Exception ex) {
                firstFailure = ex;

                if (attempt == 1 && isStoppedSalesforceClientError(ex)) {
                    LOG.warn("Detected stopped Salesforce client for component '{}'. Recreating and retrying once.",
                            componentName);

                    removeBrokenSalesforceComponent(componentName, exchange.getContext());
                    recreateSalesforceComponentFromExchange(exchange);

                    componentName = exchange.getIn().getHeader("salesforceComponentName", String.class);
                    endpointUri = buildSalesforceEndpointUri(exchange, componentName, operation);
                    continue;
                }

                throw ex;

            } finally {
                if (template != null) {
                    try {
                        template.stop();
                    } catch (Exception stopEx) {
                        LOG.warn("Error stopping ProducerTemplate: {}", stopEx.getMessage());
                    }
                }
            }
        }

        throw firstFailure;
    }

    private String buildSalesforceEndpointUri(Exchange exchange, String componentName, String operation) {
        String objectType = exchange.getIn().getHeader("sObjectType", String.class);
        String objectId = exchange.getIn().getHeader("sObjectId", String.class);
        String encodedSoql = exchange.getIn().getHeader("encodedSoqlQuery", String.class);

        switch (operation) {
            case "query":
                requireNonBlank(encodedSoql, "encodedSoqlQuery");
                return componentName + "://query"
                        + "?sObjectQuery=" + encodedSoql
                        + "&rawPayload=true";

            case "delete":
                requireNonBlank(objectType, "sObjectType");
                requireNonBlank(objectId, "sObjectId");
                return componentName + "://deleteSObject"
                        + "?sObjectName=" + urlEncode(objectType)
                        + "&sObjectId=" + urlEncode(objectId)
                        + "&rawPayload=true";

            case "create":
                requireNonBlank(objectType, "sObjectType");
                return componentName + "://createSObject"
                        + "?sObjectName=" + urlEncode(objectType)
                        + "&rawPayload=true";

            case "get":
                requireNonBlank(objectType, "sObjectType");
                requireNonBlank(objectId, "sObjectId");
                return componentName + "://getSObject"
                        + "?sObjectName=" + urlEncode(objectType)
                        + "&sObjectId=" + urlEncode(objectId)
                        + "&rawPayload=true";

            case "update":
                requireNonBlank(objectType, "sObjectType");
                requireNonBlank(objectId, "sObjectId");
                return componentName + "://updateSObject"
                        + "?sObjectName=" + urlEncode(objectType)
                        + "&sObjectId=" + urlEncode(objectId)
                        + "&rawPayload=true";

            default:
                throw new IllegalArgumentException("Unknown Salesforce operation: " + operation);
        }
    }

    private void recreateSalesforceComponentFromExchange(Exchange exchange) {
        String clientId = exchange.getIn().getHeader("sfInternalClientId", String.class);
        String clientSecret = exchange.getIn().getHeader("sfInternalClientSecret", String.class);
        String username = exchange.getIn().getHeader("sfInternalUsername", String.class);
        String password = exchange.getIn().getHeader("sfInternalPassword", String.class);
        String loginUrl = exchange.getIn().getHeader("sfInternalLoginUrl", String.class);

        if (loginUrl == null || loginUrl.trim().isEmpty()) {
            loginUrl = "https://login.salesforce.com";
        }

        requireNonBlank(clientId, "clientId");
        requireNonBlank(clientSecret, "clientSecret");
        requireNonBlank(username, "username");
        requireNonBlank(password, "password");

        String componentKey = buildComponentKey(clientId, clientSecret, username, password, loginUrl);

        getOrCreateSalesforceComponent(
                componentKey,
                clientId,
                clientSecret,
                username,
                password,
                loginUrl,
                exchange.getContext()
        );

        exchange.getIn().setHeader("salesforceComponentName", componentKey);
    }

    private boolean isStoppedSalesforceClientError(Throwable throwable) {
        Throwable current = throwable;

        while (current != null) {
            String message = current.getMessage();

            if (message != null) {
                String lower = message.toLowerCase(Locale.ROOT);

                if (lower.contains("salesforcehttpclient") && lower.contains("stopped")) {
                    return true;
                }

                if (lower.contains("salesforce") && lower.contains("is stopped")) {
                    return true;
                }
            }

            current = current.getCause();
        }

        return false;
    }

    private void removeBrokenSalesforceComponent(String componentName, CamelContext context) {
        if (componentName == null || componentName.trim().isEmpty()) {
            return;
        }

        synchronized (COMPONENT_CACHE) {
            CachedSalesforceComponent cached = COMPONENT_CACHE.remove(componentName);

            if (cached != null) {
                LOG.warn("Removing broken Salesforce component from cache: {}", componentName);
                safeRemoveComponent(componentName, context, cached.component);
                return;
            }

            try {
                if (context.hasComponent(componentName) != null) {
                    LOG.warn("Removing broken Salesforce component from Camel context: {}", componentName);
                    context.removeComponent(componentName);
                }
            } catch (Exception ex) {
                LOG.warn("Error removing broken Salesforce component '{}': {}", componentName, ex.getMessage());
            }
        }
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
            LOG.warn("Sanitizer: invalid JSON - {}", parseEx.getMessage());
            throw new IllegalArgumentException("Request body is not valid JSON.");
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

        exchange.getIn().setHeader("sfInternalClientId", clientId);
        exchange.getIn().setHeader("sfInternalClientSecret", clientSecret);
        exchange.getIn().setHeader("sfInternalUsername", username);
        exchange.getIn().setHeader("sfInternalPassword", password);
        exchange.getIn().setHeader("sfInternalLoginUrl", loginUrl);

        if (objectType != null && !registry.isKnownObject(objectType)) {
            LOG.warn("SObject '{}' not in registry — field filtering uses generic fallback", objectType);
        }

        String componentKey = buildComponentKey(clientId, clientSecret, username, password, loginUrl);
        getOrCreateSalesforceComponent(componentKey, clientId, clientSecret,
                username, password, loginUrl, exchange.getContext());

        exchange.getIn().setHeader("salesforceComponentName", componentKey);
        exchange.getIn().setHeader("sfOperation", sfOperation);
        exchange.getIn().setHeader("sObjectType", objectType != null ? objectType.trim() : "");

        LOG.info("SF request — operation={} object={}", sfOperation, objectType);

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

        if (payload.isEmpty() && !"delete".equals(sfOperation) && !"get".equals(sfOperation)) {
            throw new IllegalArgumentException(
                    "No writable fields found in the request payload for object '" + objectType + "'.");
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
                if (!registry.isValidField(objectType, e.getKey())) {
                    LOG.warn("Skipping invalid or unsafe SOQL filter field: {}", e.getKey());
                    continue;
                }
                filters.put(e.getKey(), s);
            }

            String selectClause = registry.buildSelectClause(objectType);

            if (filters.isEmpty()) {
                soql = "SELECT " + selectClause + " FROM " + objectType.trim() + " LIMIT " + SOQL_MAX_LIMIT;
                LOG.info("No filters — fetching all '{}' records (LIMIT 200)", objectType);
            } else {
                StringBuilder where = new StringBuilder();
                int i = 0;
                for (Map.Entry<String, Object> e : filters.entrySet()) {
                    if (i++ > 0) where.append(" AND ");
                    String safeVal = registry.escapeSoqlValue(e.getValue().toString());
                    where.append(e.getKey()).append(" = '").append(safeVal).append("'");
                }
                soql = "SELECT " + selectClause + " FROM " + objectType.trim()
                        + " WHERE " + where
                        + " LIMIT " + SOQL_MAX_LIMIT;
                LOG.info("Auto-SOQL for '{}' with {} filter(s)", objectType, filters.size());
            }
        } else {
            if (!soql.toUpperCase(Locale.ROOT).contains(" LIMIT ")) {
                soql = soql.trim() + " LIMIT " + SOQL_MAX_LIMIT;
                LOG.info("Appended LIMIT {} to raw SOQL", SOQL_MAX_LIMIT);
            }
            LOG.info("Using raw SOQL, length={}", soql.length());
        }

        String encoded = URLEncoder.encode(soql.trim(), StandardCharsets.UTF_8);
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
            }
            LOG.info("Successfully merged {} custom field(s) into payload", merged);

        } catch (Exception ex) {
            LOG.warn("Failed to parse customFields: {}", ex.getMessage());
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

    private void removeSensitiveInternalHeaders(Exchange exchange) {
        if (exchange == null) return;

        removeSensitiveHeadersFromMessage(exchange.getIn());
        removeSensitiveHeadersFromMessage(exchange.getMessage());
    }

    private void removeSensitiveHeadersFromMessage(org.apache.camel.Message message) {
        if (message == null) return;

        message.removeHeader("sfInternalClientId");
        message.removeHeader("sfInternalClientSecret");
        message.removeHeader("sfInternalUsername");
        message.removeHeader("sfInternalPassword");
        message.removeHeader("sfInternalLoginUrl");
    }

    // ════════════════════════════════════════════════════════════════════════
    //  Helpers
    // ════════════════════════════════════════════════════════════════════════
    private String pullString(Map<String, Object> map, String key) {
        Object val = map.remove(key);
        if (val == null) return null;
        String s = val.toString().trim();
        return (s.isEmpty() || "null".equalsIgnoreCase(s)) ? null : s;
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
        try {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("status", "error");
            body.put("code", code);
            body.put("error", error);
            body.put("message", message != null ? message : "Unknown error");
            return objectMapper.writeValueAsString(body);
        } catch (Exception ignored) {
            return "{\"status\":\"error\",\"code\":" + code + ",\"message\":\"Serialization error\"}";
        }
    }

    private String buildComponentKey(String clientId,
                                     String clientSecret,
                                     String username,
                                     String password,
                                     String loginUrl) {
        String fingerprint = String.join("|",
                nullToEmpty(clientId),
                nullToEmpty(clientSecret),
                nullToEmpty(username),
                nullToEmpty(password),
                nullToEmpty(loginUrl));
        return "sf-" + sha256(fingerprint);
    }

    private String nullToEmpty(String value) {
        return value == null ? "" : value.trim();
    }

    private String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }

    private String urlEncode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
