
package com.autox.mcp.salesforce;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.core.JsonProcessingException;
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

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.Set;

@Component
@SuppressWarnings({"java:S1192", "java:S135", "java:S3776"})
public class SalesforceRouteBuilder extends RouteBuilder {

    private static final Logger LOGGER = LoggerFactory.getLogger(SalesforceRouteBuilder.class);
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {};
    private static final String DEFAULT_LOGIN_URL = "https://login.salesforce.com";
    private static final Duration SALESFORCE_AUTH_TIMEOUT = Duration.ofSeconds(20);
    private static final int SOQL_MAX_LIMIT = 200;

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

    private static final List<String> SENSITIVE_INTERNAL_HEADERS = Arrays.asList(
            "sfInternalClientId",
            "sfInternalClientSecret",
            "sfInternalUsername",
            "sfInternalPassword",
            "sfInternalLoginUrl"
    );

    private final ObjectMapper objectMapper;
    private final Registry registry = new Registry();

    public SalesforceRouteBuilder(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    static class SalesforceRequestException extends RuntimeException {
        SalesforceRequestException(String message) {
            super(message);
        }

        SalesforceRequestException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    static class SalesforceComponentException extends RuntimeException {
        SalesforceComponentException(String message, Throwable cause) {
            super(message, cause);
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
                    && fieldName.matches("[A-Za-z_]\\w*(?:\\.[A-Za-z_]\\w*)?");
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

        /*
         * Every normal route execution gets a unique Salesforce component.
         * This cleanup prevents stale STOPPED SalesforceHttpClient instances from being reused.
         */
        onCompletion()
                .process(this::cleanupRequestScopedSalesforceComponent);

        onException(SalesforceRequestException.class, IllegalArgumentException.class)
                .handled(true)
                .process(this::removeSensitiveInternalHeaders)
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(400))
                .setBody(exchange -> {
                    Exception ex = exchange.getProperty(Exchange.EXCEPTION_CAUGHT, Exception.class);
                    String msg = ex != null ? ex.getMessage() : "Bad request";
                    return buildErrorJson(400, "Bad Request", msg);
                })
                .log("Validation error: ${exception.message}");

        onException(SalesforceException.class, SalesforceComponentException.class)
                .handled(true)
                .process(exchange -> {
                    Exception ex = exchange.getProperty(Exchange.EXCEPTION_CAUGHT, Exception.class);

                    if (isStoppedSalesforceClientError(ex)) {
                        LOGGER.warn("Salesforce client stopped during request. Request-scoped component will be cleaned up.");
                    }

                    cleanupRequestScopedSalesforceComponent(exchange);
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

                    if (isStoppedSalesforceClientError(ex)) {
                        LOGGER.warn("Stopped Salesforce client detected in generic exception. Request-scoped component will be cleaned up.");
                    }

                    cleanupRequestScopedSalesforceComponent(exchange);
                    removeSensitiveInternalHeaders(exchange);
                })
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(500))
                .setBody(exchange -> {
                    Exception ex = exchange.getProperty(Exchange.EXCEPTION_CAUGHT, Exception.class);
                    LOGGER.error("Unexpected Salesforce route error: {}", ex != null ? ex.getMessage() : "unknown", ex);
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
    private void prepareSalesforceConnectionTest(Exchange exchange) {

        Map<String, Object> body = exchange.getIn().getBody(Map.class);
        if (body == null || body.isEmpty()) {
            throw new SalesforceRequestException("Request body cannot be empty");
        }

        String clientId     = pullString(body, "clientId");
        String clientSecret = pullString(body, "clientSecret");
        String username     = pullString(body, "username");
        String password     = pullString(body, "password");
        String loginUrl = normalizeLoginUrl(Optional.ofNullable(pullString(body, "loginUrl"))
                .orElse(DEFAULT_LOGIN_URL));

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

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(loginUrl + "/services/oauth2/token"))
                .timeout(SALESFORCE_AUTH_TIMEOUT)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(formBody))
                .build();

        HttpResponse<String> response;
        try {
            response = HttpClient.newBuilder()
                    .connectTimeout(SALESFORCE_AUTH_TIMEOUT)
                    .build()
                    .send(request, HttpResponse.BodyHandlers.ofString());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new SalesforceComponentException("Salesforce authentication was interrupted", ex);
        } catch (IOException ex) {
            throw new SalesforceComponentException("Salesforce authentication request failed", ex);
        }

        if (response.statusCode() != 200) {
            throw new SalesforceRequestException(
                    "Salesforce authentication failed with status " + response.statusCode()
                            + ". Check clientId/clientSecret/username/password/loginUrl.");
        }

        LOGGER.info("Salesforce connection test passed for username={}", username);
    }
    private String createRequestScopedSalesforceComponent(
            String clientId,
            String clientSecret,
            String username,
            String password,
            String loginUrl,
            CamelContext context) {

        String componentName = "sf-" + UUID.randomUUID().toString().replace("-", "");

        SalesforceLoginConfig loginConfig = new SalesforceLoginConfig();
        loginConfig.setClientId(clientId);
        loginConfig.setClientSecret(clientSecret);
        loginConfig.setUserName(username);
        loginConfig.setPassword(password);
        loginConfig.setLoginUrl(normalizeLoginUrl(loginUrl));

        SalesforceComponent component = new SalesforceComponent(context);
        component.setLoginConfig(loginConfig);

        try {
            context.addComponent(componentName, component);
            component.start();

            LOGGER.info("Request-scoped Salesforce component started: {}", componentName);
            return componentName;

        } catch (Exception ex) {
            safeRemoveComponent(componentName, context, component);
            throw new SalesforceComponentException("Failed to initialize Salesforce component", ex);
        }
    }

    private void cleanupRequestScopedSalesforceComponent(Exchange exchange) {
        if (exchange == null) {
            return;
        }

        String componentName = exchange.getIn().getHeader("salesforceComponentName", String.class);
        if (componentName == null || componentName.trim().isEmpty()) {
            componentName = exchange.getMessage().getHeader("salesforceComponentName", String.class);
        }

        if (componentName == null || componentName.trim().isEmpty()) {
            return;
        }

        try {
            SalesforceComponent component = null;
            if (exchange.getContext().hasComponent(componentName) != null) {
                component = exchange.getContext().getComponent(componentName, SalesforceComponent.class);
            }

            safeRemoveComponent(componentName, exchange.getContext(), component);
            LOGGER.info("Request-scoped Salesforce component cleaned up: {}", componentName);

        } catch (Exception ex) {
            LOGGER.warn("Failed to cleanup Salesforce component '{}': {}", componentName, ex.getMessage());
        } finally {
            exchange.getIn().removeHeader("salesforceComponentName");
            exchange.getMessage().removeHeader("salesforceComponentName");
        }
    }

    private void safeRemoveComponent(String componentName, CamelContext context, SalesforceComponent component) {
        if (componentName == null || componentName.trim().isEmpty() || context == null) {
            return;
        }

        try {
            if (component != null && component.isStarted()) {
                component.stop();
            }
        } catch (Exception stopEx) {
            LOGGER.warn("Error stopping Salesforce component '{}': {}", componentName, stopEx.getMessage());
        }

        try {
            if (context.hasComponent(componentName) != null) {
                context.removeComponent(componentName);
            }
        } catch (Exception removeEx) {
            LOGGER.warn("Error removing Salesforce component '{}': {}", componentName, removeEx.getMessage());
        }
    }

    private void executeSalesforceWithRetry(Exchange exchange) {
        String operation = exchange.getIn().getHeader("sfOperation", String.class);
        requireNonBlank(operation, "sfOperation");

        Exception firstFailure = null;

        for (int attempt = 1; attempt <= 2; attempt++) {
            String componentName = exchange.getIn().getHeader("salesforceComponentName", String.class);
            requireNonBlank(componentName, "salesforceComponentName");

            String endpointUri = buildSalesforceEndpointUri(exchange, componentName, operation);

            try (ProducerTemplate template = exchange.getContext().createProducerTemplate()) {
                LOGGER.info("Executing Salesforce operation='{}', attempt={}", operation, attempt);

                Exchange response = template.request(endpointUri, request -> {
                    request.getIn().setHeaders(new HashMap<>(exchange.getIn().getHeaders()));
                    request.getIn().setBody(exchange.getIn().getBody());
                });

                if (response.getException() != null) {
                    throw new SalesforceComponentException("Salesforce endpoint returned an exception",
                            response.getException());
                }

                exchange.getMessage().setHeaders(new HashMap<>(exchange.getIn().getHeaders()));
                exchange.getMessage().setBody(response.getMessage().getBody());
                return;

            } catch (Exception ex) {
                firstFailure = ex;

                if (attempt == 1 && isStoppedSalesforceClientError(ex)) {
                    LOGGER.warn("Stopped Salesforce client detected. Recreating request-scoped component and retrying once.");

                    cleanupRequestScopedSalesforceComponent(exchange);

                    String newComponentName = createRequestScopedSalesforceComponent(
                            exchange.getIn().getHeader("sfInternalClientId", String.class),
                            exchange.getIn().getHeader("sfInternalClientSecret", String.class),
                            exchange.getIn().getHeader("sfInternalUsername", String.class),
                            exchange.getIn().getHeader("sfInternalPassword", String.class),
                            exchange.getIn().getHeader("sfInternalLoginUrl", String.class),
                            exchange.getContext()
                    );

                    exchange.getIn().setHeader("salesforceComponentName", newComponentName);
                    continue;
                }

                throw new SalesforceComponentException("Salesforce operation failed", ex);
            }
        }

        throw new SalesforceComponentException("Salesforce operation failed", firstFailure);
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
                throw new SalesforceRequestException("Unknown Salesforce operation: " + operation);
        }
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

    // ════════════════════════════════════════════════════════════════════════
    //  JSON Sanitizer
    // ════════════════════════════════════════════════════════════════════════
    private void sanitizeJsonBody(Exchange exchange) {
        String raw = exchange.getIn().getBody(String.class);

        if (raw == null || raw.isBlank()) {
            LOGGER.warn("Sanitizer: received empty body - replacing with empty JSON object");
            exchange.getIn().setBody("{}");
            return;
        }

        String working = raw.trim();
        working = working.replaceAll("\"[^\"]+\"\\s*:\\s*(?=[,}\\]])", "");
        working = working.replaceAll(",\\s*}", "}");
        working = working.replaceAll(",\\s*]", "]");
        working = working.replaceAll(",+", ",");
        working = working.replace("{,", "{");
        working = working.replace(",}", "}");

        Map<String, Object> parsed;
        try {
            parsed = objectMapper.readValue(working, MAP_TYPE);
        } catch (JsonProcessingException parseEx) {
            throw new SalesforceRequestException("Request body is not valid JSON.", parseEx);
        }

        Map<String, Object> clean     = deepClean(parsed);
        String sanitized = writeJson(clean, "Failed to serialize sanitized Salesforce request body");
        LOGGER.info("Sanitizer: {} keys kept (dropped {} null/empty keys)",
                clean.size(), parsed.size() - clean.size());
        exchange.getIn().setBody(sanitized);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> deepClean(Map<String, Object> input) {
        Map<String, Object> result = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : input.entrySet()) {
            Object val = entry.getValue();
            if (val == null) continue;
            if (val instanceof String string) {
                String s = string.trim();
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
    private void buildBodyFromHeaders(Exchange exchange) {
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

        String safeJson = writeJson(body, "Failed to serialize Salesforce request body from headers");
        exchange.getIn().setBody(safeJson);
        LOGGER.debug("buildBodyFromHeaders → built body for operation={} object={}",
                body.get("operation"), body.get("object"));
    }

    private String requireHeader(Exchange exchange, String name) {
        Object val = exchange.getIn().getHeader(name);
        if (val == null || val.toString().trim().isEmpty()) {
            throw new SalesforceRequestException("Missing required header: " + name);
        }
        return val.toString().trim();
    }

    // ════════════════════════════════════════════════════════════════════════
    //  Core Processor
    // ════════════════════════════════════════════════════════════════════════
    @SuppressWarnings("unchecked")
    private void processRequest(Exchange exchange) {

        Map<String, Object> body = exchange.getIn().getBody(Map.class);
        if (body == null || body.isEmpty()) {
            throw new SalesforceRequestException("Request body cannot be empty");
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

        loginUrl = normalizeLoginUrl(loginUrl);

        exchange.getIn().setHeader("sfInternalClientId", clientId);
        exchange.getIn().setHeader("sfInternalClientSecret", clientSecret);
        exchange.getIn().setHeader("sfInternalUsername", username);
        exchange.getIn().setHeader("sfInternalPassword", password);
        exchange.getIn().setHeader("sfInternalLoginUrl", loginUrl);

        if (objectType != null && !registry.isKnownObject(objectType)) {
            LOGGER.warn("SObject '{}' not in registry — field filtering uses generic fallback", objectType);
        }

        exchange.getIn().setHeader("sfOperation", sfOperation);
        exchange.getIn().setHeader("sObjectType", objectType != null ? objectType.trim() : "");

        LOGGER.info("SF request — operation={} object={}", sfOperation, objectType);

        if ("query".equals(sfOperation)) {
            handleQuery(exchange, body, objectType, soql);

            String componentName = createRequestScopedSalesforceComponent(
                    clientId,
                    clientSecret,
                    username,
                    password,
                    loginUrl,
                    exchange.getContext()
            );
            exchange.getIn().setHeader("salesforceComponentName", componentName);
            return;
        }

        Map<String, Object> payload = registry.filterPayload(objectType, new HashMap<>(body));

        if (customFields != null && !customFields.isEmpty()) {
            mergeCustomFields(payload, customFields);
        }

        if (isIdRequired(sfOperation)) {
            Object id = payload.remove("Id");
            if (id == null || id.toString().trim().isEmpty()) {
                throw new SalesforceRequestException(
                        "Missing 'Id' for operation '" + sfOperation + "'. "
                                + "Run a query first to find the record Id.");
            }
            exchange.getIn().setHeader("sObjectId", id.toString().trim());
        } else {
            SYSTEM_READ_ONLY_FIELDS.forEach(payload::remove);
            exchange.getIn().setHeader("sObjectId", "");
        }

        if (payload.isEmpty() && !"delete".equals(sfOperation) && !"get".equals(sfOperation)) {
            throw new SalesforceRequestException(
                    "No writable fields found in the request payload for object '" + objectType + "'.");
        }

        LOGGER.info("SF {} | object={} | fields={} | payloadSize={}",
                sfOperation, objectType, payload.keySet(), payload.size());
        exchange.getIn().setBody(writeJson(payload, "Failed to serialize Salesforce payload"));

        String componentName = createRequestScopedSalesforceComponent(
                clientId,
                clientSecret,
                username,
                password,
                loginUrl,
                exchange.getContext()
        );
        exchange.getIn().setHeader("salesforceComponentName", componentName);
    }

    // ════════════════════════════════════════════════════════════════════════
    //  Query Handler
    // ════════════════════════════════════════════════════════════════════════
    private void handleQuery(Exchange exchange,
                             Map<String, Object> body,
                             String objectType,
                             String soql) {
        if (soql == null || soql.trim().isEmpty()) {

            requireNonBlank(objectType, "object (required for query without soql)");

            Map<String, Object> filters = new LinkedHashMap<>();
            for (Map.Entry<String, Object> e : body.entrySet()) {
                Object v = e.getValue();
                if (v == null) continue;
                String s = v.toString().trim();
                if (s.isEmpty() || "null".equalsIgnoreCase(s)) continue;
                if (!registry.isValidField(objectType, e.getKey())) {
                    LOGGER.warn("Skipping invalid or unsafe SOQL filter field: {}", e.getKey());
                    continue;
                }
                filters.put(e.getKey(), s);
            }

            String selectClause = registry.buildSelectClause(objectType);

            if (filters.isEmpty()) {
                soql = "SELECT " + selectClause + " FROM " + objectType.trim() + " LIMIT " + SOQL_MAX_LIMIT;
                LOGGER.info("No filters — fetching all '{}' records (LIMIT 200)", objectType);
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
                LOGGER.info("Auto-SOQL for '{}' with {} filter(s)", objectType, filters.size());
            }
        } else {
            if (!soql.toUpperCase(Locale.ROOT).contains(" LIMIT ")) {
                soql = soql.trim() + " LIMIT " + SOQL_MAX_LIMIT;
                LOGGER.info("Appended LIMIT {} to raw SOQL", SOQL_MAX_LIMIT);
            }
            LOGGER.info("Using raw SOQL, length={}", soql.length());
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
                LOGGER.info("Converted Java Map format to JSON: {}", json);
            }

            if (json.startsWith("\"") && json.endsWith("\"") && json.length() > 2) {
                json = json.substring(1, json.length() - 1)
                        .replace("\\\\", "\\")
                        .replace("\\\"", "\"");
            }

            if (json.isEmpty() || "null".equalsIgnoreCase(json) || !json.startsWith("{")) {
                LOGGER.warn("customFields not a valid JSON object after processing: {}", json);
                return;
            }

            Map<String, Object> custom = objectMapper.readValue(json, MAP_TYPE);

            int merged = 0;
            for (Map.Entry<String, Object> e : custom.entrySet()) {
                Object val = e.getValue();
                if (val == null || val.toString().trim().isEmpty()) continue;
                String key = e.getKey().trim();
                if (!key.endsWith("__c")) {
                    key = key + "__c";
                    LOGGER.info("Auto-appended __c: {} → {}", e.getKey(), key);
                }
                if (!registry.isSafeFieldName(key) || SYSTEM_READ_ONLY_FIELDS.contains(key)) {
                    LOGGER.warn("Skipping invalid or read-only custom field: {}", key);
                    continue;
                }
                target.put(key, val);
                merged++;
            }
            LOGGER.info("Successfully merged {} custom field(s) into payload", merged);

        } catch (Exception ex) {
            LOGGER.warn("Failed to parse customFields: {}", ex.getMessage());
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
            LOGGER.warn("Failed to convert Java Map format '{}': {}", javaMapStr, e.getMessage());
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

        SENSITIVE_INTERNAL_HEADERS.forEach(message::removeHeader);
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
            throw new SalesforceRequestException("Missing required field: '" + fieldName + "'");
        }
    }

    private String normalizeOperation(String operation) {
        switch (operation.trim().toLowerCase()) {
            case "create": return "create";
            case "update": return "update";
            case "get", "read": return "get";
            case "delete": return "delete";
            case "query":  return "query";
            default:
                throw new SalesforceRequestException(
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
        } catch (JsonProcessingException ignored) {
            return "{\"status\":\"error\",\"code\":" + code + ",\"message\":\"Serialization error\"}";
        }
    }

    private String writeJson(Map<String, Object> body, String failureMessage) {
        try {
            return objectMapper.writeValueAsString(body);
        } catch (JsonProcessingException ex) {
            throw new SalesforceComponentException(failureMessage, ex);
        }
    }

    private String normalizeLoginUrl(String loginUrl) {
        String normalized = loginUrl == null || loginUrl.trim().isEmpty()
                ? DEFAULT_LOGIN_URL
                : loginUrl.trim();

        URI uri;
        try {
            uri = URI.create(normalized);
        } catch (IllegalArgumentException ex) {
            throw new SalesforceRequestException("loginUrl is not a valid URI.", ex);
        }

        String scheme = uri.getScheme();
        if (!"https".equalsIgnoreCase(scheme)) {
            throw new SalesforceRequestException("loginUrl must use HTTPS.");
        }

        if (uri.getHost() == null || uri.getHost().isBlank()) {
            throw new SalesforceRequestException("loginUrl must include a host.");
        }

        /*
         * SalesforceLoginConfig expects the login host/base URL only.
         * If the caller accidentally sends /services/oauth2/token, strip the path here
         * so the code does not build /services/oauth2/token/services/oauth2/token.
         */
        return URI.create(scheme.toLowerCase(Locale.ROOT) + "://" + uri.getAuthority()).toString();
    }

    private String urlEncode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
