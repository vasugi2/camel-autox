package com.autox.mcp.openedr;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.camel.Exchange;
import org.apache.camel.builder.RouteBuilder;
import org.apache.camel.model.rest.RestBindingMode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

@Component
public class OpenEdrRouteBuilder extends RouteBuilder {

    private static final Logger LOG = LoggerFactory.getLogger(OpenEdrRouteBuilder.class);

    private final ObjectMapper objectMapper;

    public OpenEdrRouteBuilder(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public void configure() {

        onException(IllegalArgumentException.class)
                .handled(true)
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(400))
                .setHeader(Exchange.CONTENT_TYPE, constant("application/json"))
                .setBody(exchange -> {
                    Exception ex = exchange.getProperty(
                            Exchange.EXCEPTION_CAUGHT,
                            Exception.class
                    );
                    return buildErrorJson(400, "Bad Request", ex.getMessage());
                });

        onException(Exception.class)
                .handled(true)
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(500))
                .setHeader(Exchange.CONTENT_TYPE, constant("application/json"))
                .setBody(exchange -> {
                    Exception ex = exchange.getProperty(
                            Exchange.EXCEPTION_CAUGHT,
                            Exception.class
                    );
                    return buildErrorJson(500, "Internal Server Error", ex.getMessage());
                });

        restConfiguration()
                .component("servlet")
                .contextPath("/api/Autox")
                .bindingMode(RestBindingMode.off);

        rest("/openedr")
                .post()
                .consumes("application/json")
                .produces("application/json")
                .to("direct:handleOpenEdrJson");

        rest("/openedr")
                .post("/test")
                .consumes("application/json")
                .produces("application/json")
                .to("direct:testOpenEdrConnection");

        /*
         * Test endpoint.
         *
         * This now REALLY calls the external API.
         * Use apiPath in Postman to test the real Xcitium endpoint.
         */
        from("direct:testOpenEdrConnection")
                .routeId("openedr-connection-test")
                .log("Incoming OpenEDR connection test request")
                .process(this::sanitizeJsonBody)
                .unmarshal().json(org.apache.camel.model.dataformat.JsonLibrary.Jackson)
                .process(this::prepareOpenEdrConnectionTest)
                .setHeader(Exchange.HTTP_METHOD, constant("GET"))
                .toD("${header.openEdrBaseUrl}${header.apiPath}"
                        + "?bridgeEndpoint=true"
                        + "&throwExceptionOnFailure=false")
                .process(this::handleOpenEdrResponse);

        /*
         * Main universal OpenEDR/Xcitium route.
         */
        from("direct:handleOpenEdrJson")
                .routeId("openedr-universal-route")
                .log("Incoming OpenEDR request")
                .process(this::sanitizeJsonBody)
                .unmarshal().json(org.apache.camel.model.dataformat.JsonLibrary.Jackson)
                .process(this::processOpenEdrRequest)

                .choice()

                .when(simple("${header.openEdrOperation} == 'getAlerts'"))
                .setHeader(Exchange.HTTP_METHOD, constant("GET"))
                .toD("${header.openEdrBaseUrl}/api/alerts"
                        + "?bridgeEndpoint=true"
                        + "&throwExceptionOnFailure=false")
                .process(this::handleOpenEdrResponse)

                .when(simple("${header.openEdrOperation} == 'getAlertById'"))
                .setHeader(Exchange.HTTP_METHOD, constant("GET"))
                .toD("${header.openEdrBaseUrl}/api/alerts/${header.alertId}"
                        + "?bridgeEndpoint=true"
                        + "&throwExceptionOnFailure=false")
                .process(this::handleOpenEdrResponse)

                .when(simple("${header.openEdrOperation} == 'getEndpoints'"))
                .setHeader(Exchange.HTTP_METHOD, constant("GET"))
                .toD("${header.openEdrBaseUrl}/api/endpoints"
                        + "?bridgeEndpoint=true"
                        + "&throwExceptionOnFailure=false")
                .process(this::handleOpenEdrResponse)

                .when(simple("${header.openEdrOperation} == 'getEvents'"))
                .setHeader(Exchange.HTTP_METHOD, constant("GET"))
                .setHeader(Exchange.HTTP_QUERY, simple("query=${header.encodedQuery}"))
                .toD("${header.openEdrBaseUrl}/api/events"
                        + "?bridgeEndpoint=true"
                        + "&throwExceptionOnFailure=false")
                .process(this::handleOpenEdrResponse)

                /*
                 * Flexible real API testing.
                 * Use this when you don't know the exact Xcitium/OpenEDR endpoint.
                 */
                .when(simple("${header.openEdrOperation} == 'customGet'"))
                .setHeader(Exchange.HTTP_METHOD, constant("GET"))
                .toD("${header.openEdrBaseUrl}${header.apiPath}"
                        + "?bridgeEndpoint=true"
                        + "&throwExceptionOnFailure=false")
                .process(this::handleOpenEdrResponse)

                .when(simple("${header.openEdrOperation} == 'customPost'"))
                .setHeader(Exchange.HTTP_METHOD, constant("POST"))
                .setHeader(Exchange.CONTENT_TYPE, constant("application/json"))
                .toD("${header.openEdrBaseUrl}${header.apiPath}"
                        + "?bridgeEndpoint=true"
                        + "&throwExceptionOnFailure=false")
                .process(this::handleOpenEdrResponse)

                .when(simple("${header.openEdrOperation} == 'customPut'"))
                .setHeader(Exchange.HTTP_METHOD, constant("PUT"))
                .setHeader(Exchange.CONTENT_TYPE, constant("application/json"))
                .toD("${header.openEdrBaseUrl}${header.apiPath}"
                        + "?bridgeEndpoint=true"
                        + "&throwExceptionOnFailure=false")
                .process(this::handleOpenEdrResponse)

                .when(simple("${header.openEdrOperation} == 'customDelete'"))
                .setHeader(Exchange.HTTP_METHOD, constant("DELETE"))
                .toD("${header.openEdrBaseUrl}${header.apiPath}"
                        + "?bridgeEndpoint=true"
                        + "&throwExceptionOnFailure=false")
                .process(this::handleOpenEdrResponse)

                .otherwise()
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(400))
                .setHeader(Exchange.CONTENT_TYPE, constant("application/json"))
                .setBody(simple("{\"status\":\"error\",\"message\":\"Unknown OpenEDR operation: ${header.openEdrOperation}\"}"))

                .end();
    }

    private void prepareOpenEdrConnectionTest(Exchange exchange) throws Exception {
        Map<String, Object> body = exchange.getIn().getBody(Map.class);

        if (body == null || body.isEmpty()) {
            throw new IllegalArgumentException("Request body cannot be empty");
        }

        String baseUrl = pullString(body, "baseUrl");
        String token = pullToken(body);
        String apiPath = pullString(body, "apiPath");
        String authType = pullString(body, "authType");
        String apiKeyHeaderName = pullString(body, "apiKeyHeaderName");
        Object extraHeaders = body.remove("headers");

        requireNonBlank(baseUrl, "baseUrl");
        requireNonBlank(token, "token");

        if (apiPath == null || apiPath.isBlank()) {
            apiPath = "/";
        }

        exchange.getIn().setHeader("openEdrBaseUrl", normalizeBaseUrl(baseUrl));
        exchange.getIn().setHeader("apiPath", normalizeApiPath(apiPath));
        exchange.getIn().removeHeader(Exchange.HTTP_QUERY);

        applyAuthenticationHeaders(exchange, token, authType, apiKeyHeaderName);
        applyExtraHeaders(exchange, extraHeaders);

        exchange.getIn().setHeader("Accept", "application/json");
        exchange.getIn().setBody(null);

        LOG.info("OpenEDR connection test prepared. path={}", apiPath);
    }

    private void processOpenEdrRequest(Exchange exchange) throws Exception {
        Map<String, Object> body = exchange.getIn().getBody(Map.class);

        if (body == null || body.isEmpty()) {
            throw new IllegalArgumentException("Request body cannot be empty");
        }

        String baseUrl = pullString(body, "baseUrl");
        String token = pullToken(body);
        String operation = pullString(body, "operation");
        String alertId = pullString(body, "alertId");
        String query = pullString(body, "query");

        /*
         * Flexible fields for real Xcitium/OpenEDR API testing.
         */
        String apiPath = pullString(body, "apiPath");
        String queryString = pullString(body, "queryString");
        String authType = pullString(body, "authType");
        String apiKeyHeaderName = pullString(body, "apiKeyHeaderName");
        Object extraHeaders = body.remove("headers");

        requireNonBlank(baseUrl, "baseUrl");
        requireNonBlank(token, "token");
        requireNonBlank(operation, "operation");

        String normalizedOperation = normalizeOperation(operation);

        if ("getAlertById".equals(normalizedOperation)) {
            requireNonBlank(alertId, "alertId");
        }

        if (isCustomOperation(normalizedOperation)) {
            requireNonBlank(apiPath, "apiPath");
        }

        exchange.getIn().setHeader("openEdrBaseUrl", normalizeBaseUrl(baseUrl));
        exchange.getIn().setHeader("openEdrOperation", normalizedOperation);
        exchange.getIn().setHeader("Accept", "application/json");

        applyAuthenticationHeaders(exchange, token, authType, apiKeyHeaderName);
        applyExtraHeaders(exchange, extraHeaders);

        if (alertId != null) {
            exchange.getIn().setHeader("alertId", urlEncode(alertId));
        }

        if (query != null && !query.isBlank()) {
            exchange.getIn().setHeader("encodedQuery", urlEncode(query));
        } else {
            exchange.getIn().setHeader("encodedQuery", "");
        }

        if (apiPath != null && !apiPath.isBlank()) {
            exchange.getIn().setHeader("apiPath", normalizeApiPath(apiPath));
        } else {
            exchange.getIn().setHeader("apiPath", "");
        }

        String normalizedQueryString = normalizeQueryString(queryString);
        if (normalizedQueryString.isBlank()) {
            exchange.getIn().removeHeader(Exchange.HTTP_QUERY);
        } else {
            exchange.getIn().setHeader(Exchange.HTTP_QUERY, normalizedQueryString);
        }

        /*
         * For customPost/customPut, whatever remains in body becomes request payload.
         * Example: requestBody: { "name": "test" }
         */
        Object requestBody = body.get("requestBody");

        if ("customPost".equals(normalizedOperation) || "customPut".equals(normalizedOperation)) {
            if (requestBody == null) {
                exchange.getIn().setBody("{}");
            } else {
                exchange.getIn().setBody(objectMapper.writeValueAsString(requestBody));
            }
        } else {
            exchange.getIn().setBody(null);
        }

        LOG.info("OpenEDR request prepared. operation={} apiPath={}", normalizedOperation, apiPath);
    }

    private void applyAuthenticationHeaders(
            Exchange exchange,
            String token,
            String authType,
            String apiKeyHeaderName
    ) {
        String normalizedAuthType = authType == null || authType.isBlank()
                ? "bearer"
                : authType.trim().toLowerCase(Locale.ROOT);

        /*
         * Supported authType values:
         *
         * xcitium:
         *   Authorization: Bearer <token>
         *
         * bearer:
         *   Authorization: Bearer <token>
         *
         * apikey:
         *   x-api-key: <token>
         *
         * authorization:
         *   Authorization: <token>
         *
         * basic:
         *   Authorization: Basic <token>
         *
         * custom:
         *   <apiKeyHeaderName>: <token>
         */
        switch (normalizedAuthType) {
            case "xcitium":
            case "bearer":
                exchange.getIn().setHeader("Authorization", "Bearer " + token);
                break;

            case "apikey":
            case "api_key":
            case "x-api-key":
                exchange.getIn().setHeader("x-api-key", token);
                break;

            case "authorization":
            case "raw":
                exchange.getIn().setHeader("Authorization", token);
                break;

            case "basic":
                exchange.getIn().setHeader("Authorization", "Basic " + token);
                break;

            case "custom":
                requireNonBlank(apiKeyHeaderName, "apiKeyHeaderName");
                exchange.getIn().setHeader(apiKeyHeaderName, token);
                break;

            default:
                throw new IllegalArgumentException(
                        "Unknown authType '" + authType + "'. " +
                                "Allowed values: xcitium, bearer, apikey, authorization, basic, custom."
                );
        }
    }

    @SuppressWarnings("unchecked")
    private void applyExtraHeaders(Exchange exchange, Object headers) {
        if (!(headers instanceof Map)) {
            return;
        }

        Map<String, Object> headerMap = (Map<String, Object>) headers;

        for (Map.Entry<String, Object> entry : headerMap.entrySet()) {
            String name = entry.getKey();
            Object value = entry.getValue();

            if (name == null || value == null) {
                continue;
            }

            String cleanName = name.trim();
            String cleanValue = value.toString().trim();

            if (!cleanName.isEmpty() && !cleanValue.isEmpty()) {
                exchange.getIn().setHeader(cleanName, cleanValue);
            }
        }
    }

    private void handleOpenEdrResponse(Exchange exchange) throws Exception {
        Integer responseCode = exchange.getMessage().getHeader(
                Exchange.HTTP_RESPONSE_CODE,
                Integer.class
        );

        String responseBody = exchange.getMessage().getBody(String.class);
        String redirectLocation = exchange.getMessage().getHeader("Location", String.class);
        String contentType = exchange.getMessage().getHeader(Exchange.CONTENT_TYPE, String.class);

        boolean htmlResponse = looksLikeHtml(responseBody);
        boolean success = responseCode != null && responseCode >= 200 && responseCode < 300 && !htmlResponse;

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("status", success
                ? "success"
                : "error");
        result.put("code", responseCode);
        result.put("source", "OpenEDR/Xcitium");
        result.put("contentType", contentType);

        if (redirectLocation != null && !redirectLocation.isBlank()) {
            result.put("redirectLocation", redirectLocation);
        }

        if (htmlResponse) {
            result.put("message", "Xcitium returned an HTML web page, not API JSON. Check baseUrl/apiPath; this usually means the request hit the portal or public website instead of the API endpoint.");
        }

        result.put("data", tryParseJson(responseBody));

        exchange.getMessage().setHeader(
                Exchange.HTTP_RESPONSE_CODE,
                htmlResponse ? 502 : responseCode != null ? responseCode : 500
        );
        exchange.getMessage().setHeader(Exchange.CONTENT_TYPE, "application/json");
        exchange.getMessage().setBody(objectMapper.writeValueAsString(result));
    }

    private Object tryParseJson(String body) {
        if (body == null || body.isBlank()) {
            return Map.of();
        }

        try {
            return objectMapper.readValue(body, new TypeReference<Map<String, Object>>() {});
        } catch (Exception ignored) {
            return body;
        }
    }

    private boolean looksLikeHtml(String body) {
        if (body == null) {
            return false;
        }

        String value = body.stripLeading().toLowerCase(Locale.ROOT);
        return value.startsWith("<!doctype html")
                || value.startsWith("<html")
                || value.contains("<title>#1 zero trust cybersecurity platform | xcitium</title>");
    }

    private void sanitizeJsonBody(Exchange exchange) throws Exception {
        String raw = exchange.getIn().getBody(String.class);

        if (raw == null || raw.isBlank()) {
            exchange.getIn().setBody("{}");
            return;
        }

        Map<String, Object> parsed =
                objectMapper.readValue(raw.trim(), new TypeReference<Map<String, Object>>() {});

        Map<String, Object> clean = deepClean(parsed);

        exchange.getIn().setBody(objectMapper.writeValueAsString(clean));
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> deepClean(Map<String, Object> input) {
        Map<String, Object> result = new LinkedHashMap<>();

        if (input == null || input.isEmpty()) {
            return result;
        }

        for (Map.Entry<String, Object> entry : input.entrySet()) {
            Object value = entry.getValue();

            if (value == null) {
                continue;
            }

            if (value instanceof String) {
                String text = value.toString().trim();

                if (text.isEmpty() || "null".equalsIgnoreCase(text)) {
                    continue;
                }

                result.put(entry.getKey(), text);
            } else if (value instanceof Map) {
                Map<String, Object> nested = deepClean((Map<String, Object>) value);

                if (!nested.isEmpty()) {
                    result.put(entry.getKey(), nested);
                }
            } else {
                result.put(entry.getKey(), value);
            }
        }

        return result;
    }

    private String normalizeOperation(String operation) {
        switch (operation.trim().toLowerCase(Locale.ROOT)) {
            case "alerts":
            case "getalerts":
            case "get_alerts":
                return "getAlerts";

            case "alert":
            case "getalertbyid":
            case "get_alert_by_id":
                return "getAlertById";

            case "endpoints":
            case "getendpoints":
            case "get_endpoints":
            case "devices":
            case "getdevices":
            case "get_devices":
                return "getEndpoints";

            case "events":
            case "getevents":
            case "get_events":
                return "getEvents";

            case "customget":
            case "custom_get":
            case "get":
                return "customGet";

            case "custompost":
            case "custom_post":
            case "post":
                return "customPost";

            case "customput":
            case "custom_put":
            case "put":
                return "customPut";

            case "customdelete":
            case "custom_delete":
            case "delete":
                return "customDelete";

            default:
                throw new IllegalArgumentException(
                        "Unknown operation '" + operation + "'. " +
                                "Allowed values: getAlerts, getAlertById, getEndpoints, getEvents, " +
                                "customGet, customPost, customPut, customDelete."
                );
        }
    }

    private boolean isCustomOperation(String operation) {
        return "customGet".equals(operation)
                || "customPost".equals(operation)
                || "customPut".equals(operation)
                || "customDelete".equals(operation);
    }

    private String normalizeBaseUrl(String baseUrl) {
        String value = baseUrl.trim();

        if (value.endsWith("/")) {
            value = value.substring(0, value.length() - 1);
        }

        return value;
    }

    private String normalizeApiPath(String apiPath) {
        String value = apiPath.trim();

        if (!value.startsWith("/")) {
            value = "/" + value;
        }

        return value;
    }

    private String normalizeQueryString(String queryString) {
        if (queryString == null || queryString.isBlank()) {
            return "";
        }

        String value = queryString.trim();

        if (value.startsWith("?")) {
            return value.substring(1);
        }

        return value;
    }

    private String pullString(Map<String, Object> map, String key) {
        if (map == null) {
            return null;
        }

        Object value = map.remove(key);

        if (value == null) {
            return null;
        }

        String text = value.toString().trim();

        return text.isEmpty() || "null".equalsIgnoreCase(text) ? null : text;
    }

    private String pullToken(Map<String, Object> map) {
        String token = pullString(map, "token");
        if (token != null) {
            return token;
        }

        token = pullString(map, "apiKey");
        if (token != null) {
            return token;
        }

        return pullString(map, "accessToken");
    }

    private void requireNonBlank(String value, String fieldName) {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException("Missing required field: '" + fieldName + "'");
        }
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

    private String urlEncode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
