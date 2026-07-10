package com.autox.mcp.virustotal;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.camel.Exchange;
import org.apache.camel.builder.RouteBuilder;
import org.apache.camel.model.rest.RestBindingMode;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

@Component
public class VirusTotalRouteBuilder extends RouteBuilder {

    private static final String VT_BASE_URL = "https://www.virustotal.com/api/v3";
    private static final String VT_ENDPOINT_OPTIONS =
            "?throwExceptionOnFailure=false&bridgeEndpoint=true&connectTimeout=10000&responseTimeout=30000";
    private static final int MAX_DOMAIN_LENGTH = 253;
    private static final int MAX_DOMAIN_LABEL_LENGTH = 63;
    private static final Pattern HASH_PATTERN = Pattern.compile("(?i)^[a-f0-9]{32}$|^[a-f0-9]{40}$|^[a-f0-9]{64}$");
    private static final Pattern DOMAIN_LABEL_PATTERN = Pattern.compile("^[A-Za-z0-9-]+$");
    private static final Pattern IPV4_PATTERN = Pattern.compile(
            "^(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)(\\.(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)){3}$");
    private static final Pattern IPV6_PATTERN = Pattern.compile("^[0-9A-Fa-f:.]+$");

    private final ObjectMapper objectMapper;

    public VirusTotalRouteBuilder(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public void configure() {

        onException(IllegalArgumentException.class)
                .handled(true)
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(400))
                .setBody(exchange -> buildErrorJson(
                        400,
                        "Bad Request",
                        exchange.getProperty(Exchange.EXCEPTION_CAUGHT, Exception.class).getMessage()
                ));

        onException(Exception.class)
                .handled(true)
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(500))
                .setBody(exchange -> buildErrorJson(
                        500,
                        "Internal Server Error",
                        "Unexpected error while processing VirusTotal request"
                ));

        restConfiguration()
                .component("servlet")
                .contextPath("/api/Autox")
                .bindingMode(RestBindingMode.off);

        rest("/virustotal")
                .post()
                .consumes("application/json")
                .produces("application/json")
                .to("direct:handleVirusTotalJson");

        rest("/virustotal")
                .post("/test")
                .consumes("application/json")
                .produces("application/json")
                .to("direct:testVirusTotalConnection");

        from("direct:testVirusTotalConnection")
                .routeId("virustotal-connection-test")
                .process(this::sanitizeJsonBody)
                .unmarshal().json(org.apache.camel.model.dataformat.JsonLibrary.Jackson)
                .process(this::prepareTestRequest)
                .toD("${header.vtUrl}")
                .process(this::handleTestResponse);

        from("direct:handleVirusTotalJson")
                .routeId("virustotal-universal-route")
                .process(this::sanitizeJsonBody)
                .unmarshal().json(org.apache.camel.model.dataformat.JsonLibrary.Jackson)
                .process(this::processRequest)
                .toD("${header.vtUrl}")
                .process(this::handleVirusTotalResponse);
    }

    @SuppressWarnings("unchecked")
    private void processRequest(Exchange exchange) throws Exception {

        Map<String, Object> request = exchange.getIn().getBody(Map.class);

        if (request == null || request.isEmpty()) {
            throw new IllegalArgumentException("Request body cannot be empty");
        }

        String apiKey    = pullString(request, "apiKey");
        String operation = pullString(request, "operation");
        String object    = pullString(request, "object");

        requireNonBlank(apiKey,    "apiKey");
        requireNonBlank(operation, "operation");
        requireNonBlank(object,    "object");

        String normalizedOperation = normalizeOperation(operation);
        String normalizedObject    = object.trim().toLowerCase();

        String endpoint = buildEndpoint(request, normalizedOperation, normalizedObject);
        String method   = httpMethod(normalizedOperation, normalizedObject);

        exchange.getIn().setHeader("vtUrl", VT_BASE_URL + endpoint + VT_ENDPOINT_OPTIONS);
        exchange.getIn().setHeader(Exchange.HTTP_METHOD, method);
        exchange.getIn().setHeader("x-apikey", apiKey);
        exchange.getIn().setHeader(Exchange.ACCEPT_CONTENT_TYPE, "application/json");

        if ("url".equals(normalizedObject) && "scan".equals(normalizedOperation)) {
            String url = pullString(request, "url");
            requireNonBlank(url, "url");
            validateUrl(url);
            exchange.getIn().setHeader(Exchange.CONTENT_TYPE, "application/x-www-form-urlencoded");
            exchange.getIn().setBody("url=" + encode(url));
        } else {
            exchange.getIn().setHeader(Exchange.CONTENT_TYPE, "application/json");
            exchange.getIn().setBody(null);
        }
    }

    @SuppressWarnings("unchecked")
    private void prepareTestRequest(Exchange exchange) {

        Map<String, Object> request = exchange.getIn().getBody(Map.class);

        if (request == null || request.isEmpty()) {
            throw new IllegalArgumentException("Request body cannot be empty");
        }

        String apiKey = pullString(request, "apiKey");
        requireNonBlank(apiKey, "apiKey");

        exchange.getIn().setHeader("vtUrl", VT_BASE_URL + "/ip_addresses/8.8.8.8" + VT_ENDPOINT_OPTIONS);
        exchange.getIn().setHeader(Exchange.HTTP_METHOD, "GET");
        exchange.getIn().setHeader("x-apikey", apiKey);
        exchange.getIn().setHeader(Exchange.ACCEPT_CONTENT_TYPE, "application/json");
        exchange.getIn().setBody(null);
    }

    private String buildEndpoint(Map<String, Object> request, String operation, String object) {

        switch (object) {

            case "file":
            case "files": {
                String hash = pullString(request, "hash");
                requireNonBlank(hash, "hash");
                validateHash(hash);

                switch (operation) {
                    case "read": return "/files/" + encode(hash);
                    case "behaviours": return "/files/" + encode(hash) + "/behaviour_summary";
                    case "relationships": return "/files/" + encode(hash) + "/contacted_domains";
                    case "comments": return "/files/" + encode(hash) + "/comments";
                    case "contacted_ips": return "/files/" + encode(hash) + "/contacted_ips";
                    case "contacted_urls": return "/files/" + encode(hash) + "/contacted_urls";
                    case "execution_parents": return "/files/" + encode(hash) + "/execution_parents";
                    case "bundled_files": return "/files/" + encode(hash) + "/bundled_files";
                }
                break;
            }

            case "url":
            case "urls": {
                switch (operation) {
                    case "scan": return "/urls";
                    case "read": {
                        String id = pullString(request, "id");
                        requireNonBlank(id, "id");
                        validateVirusTotalId(id, "id");
                        return "/urls/" + encode(id);
                    }
                    case "comments": {
                        String id = pullString(request, "id");
                        requireNonBlank(id, "id");
                        validateVirusTotalId(id, "id");
                        return "/urls/" + encode(id) + "/comments";
                    }
                    case "network_location": {
                        String id = pullString(request, "id");
                        requireNonBlank(id, "id");
                        validateVirusTotalId(id, "id");
                        return "/urls/" + encode(id) + "/network_location";
                    }
                    case "related": {
                        String id = pullString(request, "id");
                        requireNonBlank(id, "id");
                        validateVirusTotalId(id, "id");
                        return "/urls/" + encode(id) + "/related_threats";
                    }
                }
                break;
            }

            case "domain":
            case "domains": {
                String domain = pullString(request, "domain");
                requireNonBlank(domain, "domain");
                validateDomain(domain);

                switch (operation) {
                    case "read": return "/domains/" + encode(domain);
                    case "resolutions": return "/domains/" + encode(domain) + "/resolutions";
                    case "subdomains": return "/domains/" + encode(domain) + "/subdomains";
                    case "comments": return "/domains/" + encode(domain) + "/comments";
                    case "related": return "/domains/" + encode(domain) + "/related_threat_actors";
                    case "historical_whois": return "/domains/" + encode(domain) + "/historical_whois";
                    case "siblings": return "/domains/" + encode(domain) + "/siblings";
                }
                break;
            }

            case "ip":
            case "ip_address":
            case "ip_addresses": {
                String ip = pullString(request, "ip");
                requireNonBlank(ip, "ip");
                validateIp(ip);

                switch (operation) {
                    case "read": return "/ip_addresses/" + encode(ip);
                    case "resolutions": return "/ip_addresses/" + encode(ip) + "/resolutions";
                    case "comments": return "/ip_addresses/" + encode(ip) + "/comments";
                    case "ssl": return "/ip_addresses/" + encode(ip) + "/historical_ssl_certificates";
                    case "historical_whois": return "/ip_addresses/" + encode(ip) + "/historical_whois";
                    case "related": return "/ip_addresses/" + encode(ip) + "/related_threat_actors";
                }
                break;
            }
        }

        throw new IllegalArgumentException(
                "Unsupported VirusTotal operation/object combination: operation="
                        + operation + ", object=" + object
        );
    }

    private String httpMethod(String operation, String object) {
        if ("scan".equals(operation) && ("url".equals(object) || "urls".equals(object))) {
            return "POST";
        }
        return "GET";
    }

    private String normalizeOperation(String operation) {
        switch (operation.trim().toLowerCase()) {
            case "read": case "get": case "search": return "read";
            case "scan": case "create": return "scan";
            case "behaviours": case "relationships": case "comments": case "resolutions":
            case "subdomains": case "network_location": case "related": case "ssl":
            case "historical_whois": case "siblings": case "contacted_ips":
            case "contacted_urls": case "execution_parents": case "bundled_files":
                return operation.trim().toLowerCase();
            default:
                throw new IllegalArgumentException(
                        "Unknown operation '" + operation + "'. Supported: read, scan, behaviours, " +
                                "relationships, comments, resolutions, subdomains, network_location, " +
                                "related, ssl, historical_whois, siblings, contacted_ips, " +
                                "contacted_urls, execution_parents, bundled_files."
                );
        }
    }

    private void sanitizeJsonBody(Exchange exchange) throws Exception {
        String raw = exchange.getIn().getBody(String.class);
        if (raw == null || raw.isBlank()) {
            exchange.getIn().setBody("{}");
            return;
        }
        Map<String, Object> parsed;
        try {
            parsed = objectMapper.readValue(raw.trim(), new TypeReference<Map<String, Object>>() {});
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Request body is not valid JSON");
        }
        Map<String, Object> clean = deepClean(parsed);
        exchange.getIn().setBody(objectMapper.writeValueAsString(clean));
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> deepClean(Map<String, Object> input) {
        Map<String, Object> result = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : input.entrySet()) {
            Object value = entry.getValue();
            if (value == null) continue;
            if (value instanceof String) {
                String stringValue = value.toString().trim();
                if (stringValue.isEmpty() || "null".equalsIgnoreCase(stringValue)) continue;
                result.put(entry.getKey(), stringValue);
            } else if (value instanceof Map) {
                Map<String, Object> nested = deepClean((Map<String, Object>) value);
                if (!nested.isEmpty()) result.put(entry.getKey(), nested);
            } else {
                result.put(entry.getKey(), value);
            }
        }
        return result;
    }

    private String pullString(Map<String, Object> map, String key) {
        Object value = map.remove(key);
        if (value == null) return null;
        String stringValue = value.toString().trim();
        return stringValue.isEmpty() ? null : stringValue;
    }

    private void requireNonBlank(String value, String fieldName) {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException("Missing required field: '" + fieldName + "'");
        }
    }

    private String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private void handleTestResponse(Exchange exchange) throws Exception {
        Integer status = exchange.getIn().getHeader(Exchange.HTTP_RESPONSE_CODE, Integer.class);
        if (isSuccess(status)) {
            exchange.getIn().setHeader(Exchange.HTTP_RESPONSE_CODE, 200);
            exchange.getIn().setHeader(Exchange.CONTENT_TYPE, "application/json");
            exchange.getIn().setBody(buildSuccessJson("VirusTotal connection successful"));
            return;
        }
        writeVirusTotalError(exchange, status);
    }

    private void handleVirusTotalResponse(Exchange exchange) throws Exception {
        Integer status = exchange.getIn().getHeader(Exchange.HTTP_RESPONSE_CODE, Integer.class);
        exchange.getIn().setHeader(Exchange.CONTENT_TYPE, "application/json");
        if (isSuccess(status)) {
            if (status != null) {
                exchange.getIn().setHeader(Exchange.HTTP_RESPONSE_CODE, status);
            }
            return;
        }
        writeVirusTotalError(exchange, status);
    }

    private boolean isSuccess(Integer status) {
        return status != null && status >= 200 && status < 300;
    }

    private void writeVirusTotalError(Exchange exchange, Integer status) throws Exception {
        int responseCode = status != null ? status : 502;
        String message = virusTotalErrorMessage(responseCode);

        exchange.getIn().setHeader(Exchange.HTTP_RESPONSE_CODE, responseCode);
        exchange.getIn().setHeader(Exchange.CONTENT_TYPE, "application/json");
        exchange.getIn().setBody(buildErrorJson(responseCode, "VirusTotal Error", message));
    }

    private String virusTotalErrorMessage(int status) {
        switch (status) {
            case 400:
                return "VirusTotal rejected the request. Check the object, operation, and required fields.";
            case 401:
                return "Invalid or unauthorized VirusTotal API key.";
            case 403:
                return "VirusTotal denied access for this API key or subscription.";
            case 404:
                return "VirusTotal resource was not found.";
            case 409:
                return "VirusTotal request conflicts with current resource state.";
            case 429:
                return "VirusTotal rate limit exceeded. Retry later or reduce request volume.";
            case 502:
                return "VirusTotal did not return a usable response.";
            default:
                if (status >= 500) {
                    return "VirusTotal service is temporarily unavailable.";
                }
                return "VirusTotal request failed with status " + status + ".";
        }
    }

    private void validateHash(String hash) {
        if (!HASH_PATTERN.matcher(hash).matches()) {
            throw new IllegalArgumentException("Field 'hash' must be a valid MD5, SHA-1, or SHA-256 hex value");
        }
    }

    private void validateDomain(String domain) {
        String normalized = domain.endsWith(".") ? domain.substring(0, domain.length() - 1) : domain;
        if (normalized.isEmpty() || normalized.length() > MAX_DOMAIN_LENGTH || normalized.contains("..")) {
            throw new IllegalArgumentException("Field 'domain' is not a valid domain name");
        }

        for (String label : normalized.split("\\.", -1)) {
            if (!isValidDomainLabel(label)) {
                throw new IllegalArgumentException("Field 'domain' is not a valid domain name");
            }
        }
    }

    private boolean isValidDomainLabel(String label) {
        return !label.isEmpty()
                && label.length() <= MAX_DOMAIN_LABEL_LENGTH
                && label.charAt(0) != '-'
                && label.charAt(label.length() - 1) != '-'
                && DOMAIN_LABEL_PATTERN.matcher(label).matches();
    }

    private void validateIp(String ip) {
        if (ip.contains(":")) {
            if (!IPV6_PATTERN.matcher(ip).matches() || ip.chars().filter(ch -> ch == ':').count() < 2) {
                throw new IllegalArgumentException("Field 'ip' is not a valid IP address");
            }
            return;
        }
        if (!IPV4_PATTERN.matcher(ip).matches()) {
            throw new IllegalArgumentException("Field 'ip' is not a valid IP address");
        }
    }

    private void validateUrl(String url) {
        try {
            URI uri = URI.create(url);
            String scheme = uri.getScheme();
            if (scheme == null || uri.getHost() == null
                    || (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme))) {
                throw new IllegalArgumentException("Field 'url' must be an absolute http or https URL");
            }
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Field 'url' must be an absolute http or https URL");
        }
    }

    private void validateVirusTotalId(String id, String fieldName) {
        if (id.length() > 2048 || id.contains("/") || id.contains("?") || id.contains("#")) {
            throw new IllegalArgumentException("Field '" + fieldName + "' is not a valid VirusTotal identifier");
        }
    }

    private String buildSuccessJson(String message) {
        try {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("status", "ok");
            body.put("message", message);
            return objectMapper.writeValueAsString(body);
        } catch (JsonProcessingException e) {
            return "{\"status\":\"ok\",\"message\":\"Success\"}";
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
        } catch (JsonProcessingException e) {
            return "{\"status\":\"error\",\"code\":" + code + ",\"message\":\"Serialization error\"}";
        }
    }
}
