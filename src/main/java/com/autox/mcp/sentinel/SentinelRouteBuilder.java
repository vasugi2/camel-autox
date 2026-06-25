package com.autox.mcp.sentinel;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.camel.Exchange;
import org.apache.camel.builder.RouteBuilder;
import org.apache.camel.model.rest.RestBindingMode;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;

@Component
public class SentinelRouteBuilder extends RouteBuilder {

    private static final String GRAPH_ROOT = "https://graph.microsoft.com/v1.0";
    private static final String TOKEN_URL_TEMPLATE = "https://login.microsoftonline.com/%s/oauth2/v2.0/token";
    private static final String GRAPH_SCOPE = "https://graph.microsoft.com/.default";

    private static final Set<String> OPERATIONS = Set.of(
            "sentinel-incident-create",
            "sentinel-incident-delete",
            "sentinel-incident-get",
            "sentinel-incident-get-many",
            "sentinel-incident-update",
            "sentinel-incident-query",
            "sentinel-alert-get",
            "sentinel-alert-get-many",
            "sentinel-secure-score-get",
            "sentinel-secure-score-get-many",
            "sentinel-secure-score-control-profile-get",
            "sentinel-secure-score-control-profile-get-many",
            "sentinel-secure-score-control-profile-update"
    );

    private static final Set<String> INCIDENT_UPDATE_FIELDS = Set.of(
            "assignedTo",
            "classification",
            "determination",
            "severity",
            "status"
    );

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient = HttpClient.newHttpClient();

    public SentinelRouteBuilder(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public void configure() {

        onException(Exception.class)
                .handled(true)
                .process(this::writeException);

        restConfiguration()
                .component("servlet")
                .contextPath("/api/Autox")
                .bindingMode(RestBindingMode.off);

        rest("/sentinel")
                .post()
                .consumes("application/json")
                .produces("application/json")
                .to("direct:microsoft-sentinel-dispatch");

        from("direct:microsoft-sentinel-dispatch")
                .routeId("microsoft-sentinel-dispatch")
                .unmarshal().json()
                .process(this::dispatch);
    }

    @SuppressWarnings("unchecked")
    private void dispatch(Exchange exchange) throws Exception {
        Map<String, Object> body = exchange.getMessage().getBody(Map.class);

        String operation = required(body, "operation").toLowerCase(Locale.ROOT);

        if (!OPERATIONS.contains(operation)) {
            throw new IllegalArgumentException("Unsupported Microsoft Sentinel operation: " + operation);
        }

        GraphRequest request = switch (operation) {

            case "sentinel-incident-query", "sentinel-incident-get-many" ->
                    sentinelIncidentQuery(body);

            case "sentinel-incident-get" ->
                    get("/security/incidents/" + ep(body, "incidentId"));

            case "sentinel-incident-create" ->
                    post("/security/incidents", incidentCreatePayload(body));

            case "sentinel-incident-update" ->
                    patch("/security/incidents/" + ep(body, "incidentId"), incidentUpdatePayload(body));

            case "sentinel-incident-delete" ->
                    delete("/security/incidents/" + ep(body, "incidentId"));

            case "sentinel-alert-get" ->
                    get("/security/alerts_v2/" + ep(body, "alertId"));

            case "sentinel-alert-get-many" ->
                    get("/security/alerts_v2" + topFilterQuery(body));

            case "sentinel-secure-score-get" ->
                    get("/security/secureScores/" + ep(body, "secureScoreId"));

            case "sentinel-secure-score-get-many" ->
                    get("/security/secureScores" + topQuery(body));

            case "sentinel-secure-score-control-profile-get" ->
                    get("/security/secureScoreControlProfiles/" + ep(body, "profileId"));

            case "sentinel-secure-score-control-profile-get-many" ->
                    get("/security/secureScoreControlProfiles" + topQuery(body));

            case "sentinel-secure-score-control-profile-update" ->
                    patch(
                            "/security/secureScoreControlProfiles/" + ep(body, "profileId"),
                            controlProfilePayload(body)
                    );

            default ->
                    throw new IllegalArgumentException("Unsupported Microsoft Sentinel operation: " + operation);
        };

        GraphResponse response = execute(request, accessToken(exchange, body));
        writeResponse(exchange, operation, request, response);
    }

    private GraphRequest sentinelIncidentQuery(Map<String, Object> body) {
        Query query = query().add("$top", limit(body));

        String filter = optional(body, "filter");

        if (filter == null) {
            StringJoiner filters = new StringJoiner(" and ");

            addEqualsFilter(body, filters, "status");
            addEqualsFilter(body, filters, "severity");
            addEqualsFilter(body, filters, "assignedTo");

            filter = filters.length() == 0 ? null : filters.toString();
        }

        query.add("$filter", filter);
        query.add("$orderby", valueOr(optional(body, "orderBy"), "lastUpdateDateTime desc"));

        return get("/security/incidents" + query.build());
    }

    private String topQuery(Map<String, Object> body) {
        return query()
                .add("$top", limit(body))
                .build();
    }

    private String topFilterQuery(Map<String, Object> body) {
        return query()
                .add("$top", limit(body))
                .add("$filter", optional(body, "filter"))
                .add("$orderby", optional(body, "orderBy"))
                .build();
    }

    private void addEqualsFilter(Map<String, Object> body, StringJoiner filters, String field) {
        String value = optional(body, field);
        if (value != null) {
            filters.add(field + " eq '" + value.replace("'", "''") + "'");
        }
    }

    private Map<String, Object> incidentCreatePayload(Map<String, Object> body) {
        Map<String, Object> payload = new LinkedHashMap<>();

        payload.put("displayName", required(body, "displayName"));
        copyIfPresent(body, payload, "description");
        copyIfPresent(body, payload, "assignedTo");
        copyIfPresent(body, payload, "classification");
        copyIfPresent(body, payload, "determination");
        copyIfPresent(body, payload, "severity");
        copyIfPresent(body, payload, "status");

        return payload;
    }

    private Map<String, Object> incidentUpdatePayload(Map<String, Object> body) {
        Map<String, Object> payload = new LinkedHashMap<>();

        for (String field : INCIDENT_UPDATE_FIELDS) {
            copyIfPresent(body, payload, field);
        }

        if (payload.isEmpty()) {
            throw new IllegalArgumentException("No writable Sentinel incident fields were provided");
        }

        return payload;
    }

    private Map<String, Object> controlProfilePayload(Map<String, Object> body) {
        Map<String, Object> payload = new LinkedHashMap<>();

        copyIfPresent(body, payload, "assignedTo");
        copyIfPresent(body, payload, "comment");
        copyIfPresent(body, payload, "state");

        if (payload.isEmpty()) {
            throw new IllegalArgumentException("No secure score control profile fields were provided");
        }

        return payload;
    }

    private String accessToken(Exchange exchange, Map<String, Object> body) throws Exception {
        String authorization = exchange.getMessage().getHeader("Authorization", String.class);

        if (authorization != null && authorization.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return authorization.substring(7).trim();
        }

        String token = optional(body, "accessToken");
        if (token != null) {
            return token;
        }

        String tenantId = required(body, "tenantId");
        String clientId = required(body, "clientId");
        String clientSecret = required(body, "clientSecret");

        String form = "grant_type=client_credentials"
                + "&client_id=" + enc(clientId)
                + "&client_secret=" + enc(clientSecret)
                + "&scope=" + enc(GRAPH_SCOPE);

        HttpRequest request = HttpRequest.newBuilder(
                        URI.create(String.format(TOKEN_URL_TEMPLATE, path(tenantId)))
                )
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form))
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

        if (response.statusCode() / 100 != 2) {
            throw new IllegalArgumentException("Token request failed: " + response.body());
        }

        String accessToken = objectMapper.readTree(response.body())
                .path("access_token")
                .asText();

        if (accessToken == null || accessToken.isBlank()) {
            throw new IllegalArgumentException("Token response did not contain access_token");
        }

        return accessToken;
    }

    private GraphResponse execute(GraphRequest request, String token) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(
                        URI.create(GRAPH_ROOT + request.path())
                )
                .header("Authorization", "Bearer " + token)
                .header("Accept", "application/json");

        if (request.body() == null) {
            builder.method(request.method(), HttpRequest.BodyPublishers.noBody());
        } else {
            builder.header("Content-Type", "application/json")
                    .method(
                            request.method(),
                            HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(request.body()))
                    );
        }

        HttpResponse<String> response = httpClient.send(
                builder.build(),
                HttpResponse.BodyHandlers.ofString()
        );

        String authChallenge = response.headers()
                .firstValue("WWW-Authenticate")
                .orElse(null);

        return new GraphResponse(
                response.statusCode(),
                response.body() == null ? "" : response.body(),
                authChallenge
        );
    }

    private void writeResponse(
            Exchange exchange,
            String operation,
            GraphRequest request,
            GraphResponse response
    ) throws Exception {

        boolean ok = response.status() / 100 == 2;

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("status", ok ? "success" : "error");
        result.put("service", "Microsoft Sentinel");
        result.put("operation", operation);

        if (ok) {
            result.put("data", response.body().isBlank() ? Map.of() : parse(response.body()));
        } else {
            result.put("message", graphError(response.body(), response.status(), response.authChallenge()));
        }

        if (ok && request.noContentSuccess() && response.body().isBlank()) {
            result.put("message", "Operation completed");
        }

        exchange.getMessage().setHeader(Exchange.HTTP_RESPONSE_CODE, ok ? 200 : response.status());
        exchange.getMessage().setHeader(Exchange.CONTENT_TYPE, "application/json");
        exchange.getMessage().setBody(objectMapper.writeValueAsString(result));
    }

    private void writeException(Exchange exchange) throws Exception {
        Exception ex = exchange.getProperty(Exchange.EXCEPTION_CAUGHT, Exception.class);

        exchange.getMessage().setHeader(Exchange.HTTP_RESPONSE_CODE, 400);
        exchange.getMessage().setHeader(Exchange.CONTENT_TYPE, "application/json");

        exchange.getMessage().setBody(objectMapper.writeValueAsString(
                Map.of(
                        "status", "error",
                        "service", "Microsoft Sentinel",
                        "message", ex == null ? "Unknown error" : ex.getMessage()
                )
        ));
    }

    private Object parse(String raw) {
        try {
            return objectMapper.readValue(raw, Object.class);
        } catch (Exception ignored) {
            return raw;
        }
    }

    private String graphError(String raw, int status, String authChallenge) {
        try {
            JsonNode root = objectMapper.readTree(raw);
            String message = root.path("error").path("message").asText();

            if (!message.isBlank()) {
                return message;
            }
        } catch (Exception ignored) {
            if (raw != null && !raw.isBlank()) {
                return raw;
            }
        }

        return authChallenge == null || authChallenge.isBlank()
                ? "Microsoft Graph returned HTTP " + status
                : "Microsoft Graph returned HTTP " + status + ": " + authChallenge;
    }

    private void copyIfPresent(Map<String, Object> source, Map<String, Object> target, String field) {
        String value = optional(source, field);
        if (value != null) {
            target.put(field, value);
        }
    }

    private String required(Map<String, Object> body, String field) {
        String value = optional(body, field);

        if (value == null) {
            throw new IllegalArgumentException("Missing required field: '" + field + "'");
        }

        return value;
    }

    private String optional(Map<String, Object> body, String field) {
        Object value = body == null ? null : body.get(field);

        if (value == null) {
            return null;
        }

        String text = value.toString().trim();

        return text.isEmpty() || "null".equalsIgnoreCase(text) ? null : text;
    }

    private String valueOr(String value, String fallback) {
        return value == null ? fallback : value;
    }

    private String limit(Map<String, Object> body) {
        String value = optional(body, "top");

        if (value == null) {
            value = optional(body, "limit");
        }

        if (value == null) {
            return "50";
        }

        try {
            return String.valueOf(Math.max(1, Math.min(Integer.parseInt(value), 200)));
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("'limit' must be a positive integer");
        }
    }

    private String ep(Map<String, Object> body, String field) {
        return path(required(body, field));
    }

    private String path(String value) {
        return enc(value)
                .replace("+", "%20")
                .replace("%2F", "/");
    }

    private String enc(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private Query query() {
        return new Query();
    }

    private GraphRequest get(String path) {
        return new GraphRequest("GET", path, null, false);
    }

    private GraphRequest post(String path, Object body) {
        return new GraphRequest("POST", path, body, false);
    }

    private GraphRequest patch(String path, Object body) {
        return new GraphRequest("PATCH", path, body, true);
    }

    private GraphRequest delete(String path) {
        return new GraphRequest("DELETE", path, null, true);
    }

    private final class Query {
        private final StringJoiner values = new StringJoiner("&", "?", "");

        private Query add(String key, String value) {
            if (value != null && !value.isBlank()) {
                values.add(enc(key) + "=" + enc(value));
            }
            return this;
        }

        private String build() {
            return values.length() == 1 ? "" : values.toString();
        }
    }

    private record GraphRequest(
            String method,
            String path,
            Object body,
            boolean noContentSuccess
    ) {}

    private record GraphResponse(
            int status,
            String body,
            String authChallenge
    ) {}
}
