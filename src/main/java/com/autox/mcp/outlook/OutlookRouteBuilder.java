//package com.example.demo_wanaku.Outlook.Route;
//
//import com.fasterxml.jackson.databind.ObjectMapper;
//import com.microsoft.aad.msal4j.ClientCredentialFactory;
//import com.microsoft.aad.msal4j.ClientCredentialParameters;
//import com.microsoft.aad.msal4j.ConfidentialClientApplication;
//import org.apache.camel.Exchange;
//import org.apache.camel.builder.RouteBuilder;
//import org.apache.camel.model.dataformat.JsonLibrary;
//import org.apache.camel.model.rest.RestBindingMode;
//import org.springframework.stereotype.Component;
//
//import java.net.URLEncoder;
//import java.nio.charset.StandardCharsets;
//import java.util.ArrayList;
//import java.util.Collections;
//import java.util.LinkedHashMap;
//import java.util.List;
//import java.util.Map;
//
//@Component
//public class OutlookRouteBuilder extends RouteBuilder {
//
//    private static final String GRAPH_ROOT = "https://graph.microsoft.com/v1.0";
//    private static final String GRAPH_SCOPE = "https://graph.microsoft.com/.default";
//
//    private final ObjectMapper objectMapper;
//
//    public OutlookRouteBuilder(ObjectMapper objectMapper) {
//        this.objectMapper = objectMapper;
//    }
//
//    @Override
//    public void configure() {
//        restConfiguration()
//                .component("servlet")
//                .contextPath("/api/Autox")
//                .bindingMode(RestBindingMode.off);
//
//        rest("/outlook")
//                .post()
//                .consumes("application/json")
//                .produces("application/json")
//                .to("direct:handleOutlookJson");
//
//        onException(Exception.class)
//                .handled(true)
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(400))
//                .setHeader(Exchange.CONTENT_TYPE, constant("application/json"))
//                .process(exchange -> {
//                    Exception ex = exchange.getProperty(Exchange.EXCEPTION_CAUGHT, Exception.class);
//                    exchange.getMessage().setBody(jsonError(ex == null ? "Unknown error" : ex.getMessage()));
//                });
//
//        from("direct:handleOutlookJson")
//                .routeId("outlook-graph-route")
//                .unmarshal().json(JsonLibrary.Jackson)
//                .process(this::prepareGraphRequest)
//                .toD("${header.graphEndpoint}?bridgeEndpoint=true&throwExceptionOnFailure=false&httpMethod=${header.httpMethod}")
//                .process(this::wrapGraphResponse);
//    }
//
//    @SuppressWarnings("unchecked")
//    private void prepareGraphRequest(Exchange exchange) throws Exception {
//        Map<String, Object> body = exchange.getIn().getBody(Map.class);
//        if (body == null || body.isEmpty()) {
//            throw new IllegalArgumentException("Request body cannot be empty");
//        }
//
//        String accessToken = credential(exchange, body, "accessToken");
//        if (isBlank(accessToken)) {
//            accessToken = acquireToken(
//                    requireCredential(exchange, body, "tenantId"),
//                    requireCredential(exchange, body, "clientId"),
//                    requireCredential(exchange, body, "clientSecret"));
//        }
//
//        String object = str(remove(body, "object", "resource"));
//        String operation = str(remove(body, "operation", "action"));
//        if (isBlank(object)) object = "message";
//        if (isBlank(operation)) operation = "list";
//
//        String userPath = userPath(body);
//        String method;
//        String endpoint;
//        String query = null;
//        Object requestBody = "";
//
//        switch (object.toLowerCase()) {
//            case "message":
//            case "messages":
//            case "mail":
//                if (matches(operation, "list", "query", "search")) {
//                    method = "GET";
//                    endpoint = GRAPH_ROOT + userPath + "/messages";
//                    query = messageQuery(body);
//                } else if (matches(operation, "get", "read")) {
//                    method = "GET";
//                    endpoint = GRAPH_ROOT + userPath + "/messages/" + seg(required(body, "messageId"));
//                } else if (matches(operation, "send", "sendmail", "sendMail")) {
//                    method = "POST";
//                    endpoint = GRAPH_ROOT + userPath + "/sendMail";
//                    requestBody = objectMapper.writeValueAsString(sendMailPayload(body));
//                } else if (matches(operation, "delete", "remove")) {
//                    method = "DELETE";
//                    endpoint = GRAPH_ROOT + userPath + "/messages/" + seg(required(body, "messageId"));
//                } else {
//                    throw new IllegalArgumentException("Outlook messages supports: list, get, send, delete");
//                }
//                break;
//
//            case "folder":
//            case "folders":
//            case "mailfolder":
//            case "mailfolders":
//                if (matches(operation, "list", "query")) {
//                    method = "GET";
//                    endpoint = GRAPH_ROOT + userPath + "/mailFolders";
//                    query = optionalQuery(body, "top", "$top", null);
//                } else if (matches(operation, "get", "read")) {
//                    method = "GET";
//                    endpoint = GRAPH_ROOT + userPath + "/mailFolders/" + seg(required(body, "folderId"));
//                } else {
//                    throw new IllegalArgumentException("Outlook folders supports: list, get");
//                }
//                break;
//
//            case "event":
//            case "events":
//            case "calendar":
//                if (matches(operation, "list", "query")) {
//                    method = "GET";
//                    endpoint = GRAPH_ROOT + userPath + "/events";
//                    query = eventQuery(body);
//                } else if (matches(operation, "get", "read")) {
//                    method = "GET";
//                    endpoint = GRAPH_ROOT + userPath + "/events/" + seg(required(body, "eventId"));
//                } else if (matches(operation, "create", "add")) {
//                    method = "POST";
//                    endpoint = GRAPH_ROOT + userPath + "/events";
//                    requestBody = objectMapper.writeValueAsString(eventPayload(body));
//                } else if (matches(operation, "delete", "remove")) {
//                    method = "DELETE";
//                    endpoint = GRAPH_ROOT + userPath + "/events/" + seg(required(body, "eventId"));
//                } else {
//                    throw new IllegalArgumentException("Outlook events supports: list, get, create, delete");
//                }
//                break;
//
//            default:
//                throw new IllegalArgumentException("Unknown Outlook object '" + object + "'. Supported: messages, folders, events");
//        }
//
//        exchange.getIn().setHeader("Authorization", "Bearer " + accessToken);
//        exchange.getIn().setHeader("Accept", "application/json");
//        exchange.getIn().setHeader(Exchange.CONTENT_TYPE, "application/json");
//        exchange.getIn().setHeader("httpMethod", method);
//        exchange.getIn().setHeader("graphEndpoint", endpoint);
//        exchange.getIn().setHeader("graphOperation", operation);
//        if (query != null) exchange.getIn().setHeader(Exchange.HTTP_QUERY, query);
//        else exchange.getIn().removeHeader(Exchange.HTTP_QUERY);
//        exchange.getIn().setBody(requestBody);
//    }
//
//    private String userPath(Map<String, Object> body) {
//        String userId = first(body, "userId", "mailbox", "userPrincipalName");
//        return isBlank(userId) ? "/me" : "/users/" + seg(userId);
//    }
//
//    private String messageQuery(Map<String, Object> body) {
//        String query = null;
//        query = optionalQuery(body, "top", "$top", query);
//        query = optionalQuery(body, "select", "$select", query);
//
//        String search = str(body.get("search"));
//        if (!isBlank(search)) {
//            query = append(query, "$search=" + enc("\"" + search + "\""));
//        }
//
//        String filter = str(body.get("filter"));
//        if (!isBlank(filter)) {
//            query = append(query, "$filter=" + enc(filter));
//        } else {
//            String from = str(body.get("from"));
//            if (!isBlank(from)) {
//                query = append(query, "$filter=" + enc("from/emailAddress/address eq '" + from.replace("'", "''") + "'"));
//            }
//        }
//        return query;
//    }
//
//    private String eventQuery(Map<String, Object> body) {
//        String query = null;
//        query = optionalQuery(body, "top", "$top", query);
//        query = optionalQuery(body, "select", "$select", query);
//        query = optionalQuery(body, "filter", "$filter", query);
//        return query;
//    }
//
//    private Map<String, Object> sendMailPayload(Map<String, Object> body) {
//        Map<String, Object> message = new LinkedHashMap<>();
//        message.put("subject", valueOr(body.get("subject"), ""));
//
//        Map<String, Object> content = new LinkedHashMap<>();
//        content.put("contentType", valueOr(body.get("contentType"), "Text"));
//        content.put("content", valueOr(firstObject(body, "body", "content"), ""));
//        message.put("body", content);
//
//        message.put("toRecipients", recipients(required(body, "to")));
//        Object cc = body.get("cc");
//        if (cc != null) message.put("ccRecipients", recipients(cc));
//        Object bcc = body.get("bcc");
//        if (bcc != null) message.put("bccRecipients", recipients(bcc));
//
//        Map<String, Object> payload = new LinkedHashMap<>();
//        payload.put("message", message);
//        payload.put("saveToSentItems", booleanValue(body.get("saveToSentItems"), true));
//        return payload;
//    }
//
//    private Map<String, Object> eventPayload(Map<String, Object> body) {
//        Map<String, Object> event = new LinkedHashMap<>();
//        event.put("subject", required(body, "subject"));
//
//        Map<String, Object> eventBody = new LinkedHashMap<>();
//        eventBody.put("contentType", valueOr(body.get("contentType"), "Text"));
//        eventBody.put("content", valueOr(firstObject(body, "body", "content"), ""));
//        event.put("body", eventBody);
//
//        event.put("start", dateTime(required(body, "startDateTime"), valueOr(body.get("timeZone"), "UTC")));
//        event.put("end", dateTime(required(body, "endDateTime"), valueOr(body.get("timeZone"), "UTC")));
//
//        String location = str(body.get("location"));
//        if (!isBlank(location)) event.put("location", Map.of("displayName", location));
//
//        Object attendees = body.get("attendees");
//        if (attendees != null) event.put("attendees", attendees(attendees));
//        return event;
//    }
//
//    private Map<String, String> dateTime(String value, String timeZone) {
//        Map<String, String> map = new LinkedHashMap<>();
//        map.put("dateTime", value);
//        map.put("timeZone", timeZone);
//        return map;
//    }
//
//    private List<Map<String, Object>> attendees(Object value) {
//        List<Map<String, Object>> list = new ArrayList<>();
//        for (String address : stringList(value)) {
//            Map<String, Object> attendee = new LinkedHashMap<>();
//            attendee.put("type", "required");
//            attendee.put("emailAddress", Map.of("address", address));
//            list.add(attendee);
//        }
//        return list;
//    }
//
//    private List<Map<String, Object>> recipients(Object value) {
//        List<Map<String, Object>> list = new ArrayList<>();
//        for (String address : stringList(value)) {
//            list.add(Map.of("emailAddress", Map.of("address", address)));
//        }
//        return list;
//    }
//
//    @SuppressWarnings("unchecked")
//    private List<String> stringList(Object value) {
//        if (value instanceof List<?> rawList) {
//            List<String> result = new ArrayList<>();
//            for (Object item : rawList) {
//                if (item instanceof Map<?, ?> map && map.get("address") != null) {
//                    result.add(map.get("address").toString().trim());
//                } else if (item != null && !item.toString().trim().isEmpty()) {
//                    result.add(item.toString().trim());
//                }
//            }
//            return result;
//        }
//        String s = value == null ? "" : value.toString().trim();
//        if (s.startsWith("[") && s.endsWith("]")) {
//            try {
//                return objectMapper.readValue(s, List.class);
//            } catch (Exception ignored) {
//                s = s.substring(1, s.length() - 1);
//            }
//        }
//        List<String> result = new ArrayList<>();
//        for (String part : s.replace("\"", "").split(",")) {
//            String address = part.trim();
//            if (!address.isEmpty()) result.add(address);
//        }
//        return result;
//    }
//
//    private String acquireToken(String tenantId, String clientId, String clientSecret) throws Exception {
//        ConfidentialClientApplication app = ConfidentialClientApplication
//                .builder(clientId, ClientCredentialFactory.createFromSecret(clientSecret))
//                .authority("https://login.microsoftonline.com/" + tenantId)
//                .build();
//        ClientCredentialParameters params = ClientCredentialParameters
//                .builder(Collections.singleton(GRAPH_SCOPE))
//                .build();
//        return app.acquireToken(params).get().accessToken();
//    }
//
//    private void wrapGraphResponse(Exchange exchange) throws Exception {
//        int code = exchange.getMessage().getHeader(Exchange.HTTP_RESPONSE_CODE, 200, Integer.class);
//        String raw = exchange.getMessage().getBody(String.class);
//        exchange.getMessage().setHeader(Exchange.CONTENT_TYPE, "application/json");
//        exchange.getMessage().setHeader(Exchange.HTTP_RESPONSE_CODE, code >= 200 && code < 300 ? 200 : code);
//        exchange.getMessage().setBody(jsonEnvelope(code >= 200 && code < 300 ? "success" : "error", raw));
//    }
//
//    private String jsonEnvelope(String status, String raw) throws Exception {
//        String data = isJson(raw) ? raw : objectMapper.writeValueAsString(raw == null ? "" : raw);
//        return "{\"status\":\"" + status + "\",\"data\":" + data + "}";
//    }
//
//    private String jsonError(String message) throws Exception {
//        return objectMapper.writeValueAsString(Map.of("status", "error", "message", message));
//    }
//
//    private String requireCredential(Exchange exchange, Map<String, Object> body, String name) {
//        String value = credential(exchange, body, name);
//        if (isBlank(value)) throw new IllegalArgumentException("Missing required credential: '" + name + "'");
//        return value;
//    }
//
//    private String credential(Exchange exchange, Map<String, Object> body, String name) {
//        String value = exchange.getIn().getHeader(name, String.class);
//        if (isBlank(value)) value = str(body.remove(name));
//        return value;
//    }
//
//    private Object remove(Map<String, Object> body, String first, String second) {
//        Object value = body.remove(first);
//        return value != null ? value : body.remove(second);
//    }
//
//    private String required(Map<String, Object> body, String name) {
//        String value = str(body.get(name));
//        if (isBlank(value)) throw new IllegalArgumentException("Missing required field: '" + name + "'");
//        return value;
//    }
//
//    private String first(Map<String, Object> body, String... names) {
//        for (String name : names) {
//            String value = str(body.get(name));
//            if (!isBlank(value)) return value;
//        }
//        return null;
//    }
//
//    private Object firstObject(Map<String, Object> body, String... names) {
//        for (String name : names) {
//            Object value = body.get(name);
//            if (value != null && !value.toString().trim().isEmpty()) return value;
//        }
//        return null;
//    }
//
//    private String optionalQuery(Map<String, Object> body, String field, String param, String previous) {
//        String value = str(body.get(field));
//        if (isBlank(value)) return previous;
//        return append(previous, param + "=" + enc(value));
//    }
//
//    private String append(String previous, String entry) {
//        return isBlank(previous) ? entry : previous + "&" + entry;
//    }
//
//    private boolean matches(String value, String... options) {
//        for (String option : options) {
//            if (option.equalsIgnoreCase(value)) return true;
//        }
//        return false;
//    }
//
//    private boolean booleanValue(Object value, boolean fallback) {
//        String s = str(value);
//        return isBlank(s) ? fallback : Boolean.parseBoolean(s);
//    }
//
//    private String valueOr(Object value, String fallback) {
//        String s = str(value);
//        return isBlank(s) ? fallback : s;
//    }
//
//    private String str(Object value) {
//        if (value == null) return null;
//        String s = value.toString().trim();
//        return s.isEmpty() || "null".equalsIgnoreCase(s) ? null : s;
//    }
//
//    private boolean isBlank(String value) {
//        return value == null || value.trim().isEmpty();
//    }
//
//    private boolean isJson(String value) {
//        if (value == null) return false;
//        String s = value.trim();
//        return s.startsWith("{") || s.startsWith("[");
//    }
//
//    private String enc(String value) {
//        return URLEncoder.encode(value, StandardCharsets.UTF_8);
//    }
//
//    private String seg(String value) {
//        return enc(value).replace("+", "%20");
//    }
//}



package com.autox.mcp.outlook;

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
import java.util.*;

@Component
public class OutlookRouteBuilder extends RouteBuilder {

    private static final String GRAPH_ROOT = "https://graph.microsoft.com/v1.0";
    private static final String TOKEN_URL_TEMPLATE = "https://login.microsoftonline.com/%s/oauth2/v2.0/token";
    private static final String GRAPH_SCOPE = "https://graph.microsoft.com/.default";
    private static final Set<String> OPERATIONS = Set.of(
            "outlook-calendar-create", "outlook-calendar-delete", "outlook-calendar-get", "outlook-calendar-get-many",
            "outlook-calendar-update", "outlook-contact-create", "outlook-contact-delete", "outlook-contact-get",
            "outlook-contact-get-many", "outlook-contact-update", "outlook-draft-create", "outlook-draft-delete",
            "outlook-draft-get", "outlook-draft-send", "outlook-draft-update", "outlook-event-create",
            "outlook-event-delete", "outlook-event-get", "outlook-event-get-many", "outlook-event-update",
            "outlook-folder-create", "outlook-folder-delete", "outlook-folder-get", "outlook-folder-get-many",
            "outlook-folder-update", "outlook-folder-message-get-many", "outlook-message-delete",
            "outlook-message-get", "outlook-message-get-many", "outlook-message-move", "outlook-message-reply",
            "outlook-message-send", "outlook-message-send-and-wait", "outlook-message-update",
            "outlook-message-attachment-add", "outlook-message-attachment-download", "outlook-message-attachment-get",
            "outlook-message-attachment-get-many", "outlook-mail-send", "outlook-mail-query");

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient = HttpClient.newHttpClient();

    public OutlookRouteBuilder(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public void configure() {
        onException(Exception.class).handled(true).process(this::writeException);
        restConfiguration().component("servlet").contextPath("/api/Autox").bindingMode(RestBindingMode.off);
        rest("/outlook").post().consumes("application/json").produces("application/json")
                .to("direct:outlook-dispatch");
        from("direct:outlook-dispatch").routeId("outlook-dispatch")
                .unmarshal().json().process(this::dispatch);
    }

    @SuppressWarnings("unchecked")
    private void dispatch(Exchange exchange) throws Exception {
        Map<String, Object> body = exchange.getMessage().getBody(Map.class);
        String requestedOperation = required(body, "operation").toLowerCase(Locale.ROOT);
        String operation = normalizeOperation(optional(body, "object"), requestedOperation);
        if (!OPERATIONS.contains(operation)) throw new IllegalArgumentException("Unsupported Outlook operation: " + operation);

        GraphRequest request = switch (operation) {
            case "outlook-mail-send", "outlook-message-send", "outlook-message-send-and-wait" ->
                    post(user(body) + "/sendMail", Map.of("message", messagePayload(body),
                            "saveToSentItems", bool(body, "saveToSentItems", true)), true);
            case "outlook-mail-query", "outlook-message-get-many" ->
                    get(user(body) + "/messages" + query().add("$top", limit(body))
                            .add("$select", valueOr(optional(body, "select"), "id,subject,from,receivedDateTime,isRead"))
                            .add("$orderby", valueOr(optional(body, "orderBy"), "receivedDateTime desc"))
                            .add("$filter", optional(body, "filter")).build());
            case "outlook-calendar-create" -> post(user(body) + "/calendars", namedPayload(body));
            case "outlook-calendar-delete" -> delete(user(body) + "/calendars/" + ep(body, "calendarId"));
            case "outlook-calendar-get" -> get(user(body) + "/calendars/" + ep(body, "calendarId"));
            case "outlook-calendar-get-many" -> get(user(body) + "/calendars" + topQuery(body));
            case "outlook-calendar-update" -> patch(user(body) + "/calendars/" + ep(body, "calendarId"), namedPayload(body));
            case "outlook-contact-create" -> post(user(body) + "/contacts", contactPayload(body));
            case "outlook-contact-delete" -> delete(user(body) + "/contacts/" + ep(body, "contactId"));
            case "outlook-contact-get" -> get(user(body) + "/contacts/" + ep(body, "contactId"));
            case "outlook-contact-get-many" -> get(user(body) + "/contacts" + topQuery(body));
            case "outlook-contact-update" -> patch(user(body) + "/contacts/" + ep(body, "contactId"), contactPayload(body));
            case "outlook-draft-create" -> post(user(body) + "/messages", messagePayload(body));
            case "outlook-draft-delete", "outlook-message-delete" -> delete(messagePath(body));
            case "outlook-draft-get", "outlook-message-get" -> get(messagePath(body));
            case "outlook-draft-send" -> post(messagePath(body) + "/send", Map.of(), true);
            case "outlook-draft-update", "outlook-message-update" -> patch(messagePath(body), messagePayload(body));
            case "outlook-event-create" -> post(user(body) + "/events", eventPayload(body));
            case "outlook-event-delete" -> delete(user(body) + "/events/" + ep(body, "eventId"));
            case "outlook-event-get" -> get(user(body) + "/events/" + ep(body, "eventId"));
            case "outlook-event-get-many" -> get(user(body) + "/events" + filteredQuery(body));
            case "outlook-event-update" -> patch(user(body) + "/events/" + ep(body, "eventId"), eventPayload(body));
            case "outlook-folder-create" -> post(folderBase(body), namedPayload(body));
            case "outlook-folder-delete" -> delete(folderBase(body) + "/" + ep(body, "folderId"));
            case "outlook-folder-get" -> get(folderBase(body) + "/" + ep(body, "folderId"));
            case "outlook-folder-get-many" -> get(folderBase(body) + topQuery(body));
            case "outlook-folder-update" -> patch(folderBase(body) + "/" + ep(body, "folderId"), namedPayload(body));
            case "outlook-folder-message-get-many" ->
                    get(folderBase(body) + "/" + ep(body, "folderId") + "/messages" + filteredQuery(body));
            case "outlook-message-move" -> post(messagePath(body) + "/move",
                    Map.of("destinationId", required(body, "destinationId")));
            case "outlook-message-reply" -> post(messagePath(body) + "/reply",
                    Map.of("comment", required(body, "comment")), true);
            case "outlook-message-attachment-add" -> post(messagePath(body) + "/attachments", attachmentPayload(body));
            case "outlook-message-attachment-download", "outlook-message-attachment-get" ->
                    get(messagePath(body) + "/attachments/" + ep(body, "attachmentId"));
            case "outlook-message-attachment-get-many" -> get(messagePath(body) + "/attachments" + topQuery(body));
            default -> throw new IllegalArgumentException("Unsupported Outlook operation: " + operation);
        };

        GraphResponse response = execute(request, accessToken(exchange, body));
        writeResponse(exchange, operation, request, response);
    }

    private Map<String, Object> messagePayload(Map<String, Object> body) {
        Map<String, Object> payload = new LinkedHashMap<>();
        copy(body, payload, "subject");
        String content = optional(body, "body");
        if (content != null) payload.put("body", Map.of(
                "contentType", valueOr(optional(body, "contentType"), "Text"), "content", content));
        String to = optional(body, "to");
        if (to != null) payload.put("toRecipients", recipients(to));
        String cc = optional(body, "cc");
        if (cc != null) payload.put("ccRecipients", recipients(cc));
        if (payload.isEmpty()) throw new IllegalArgumentException("No Outlook message fields were provided");
        return payload;
    }

    private Object recipients(String raw) {
        return Arrays.stream(raw.split(",")).map(String::trim).filter(value -> !value.isBlank())
                .map(value -> Map.of("emailAddress", Map.of("address", value))).toList();
    }

    private Map<String, Object> eventPayload(Map<String, Object> body) {
        Map<String, Object> payload = new LinkedHashMap<>();
        copy(body, payload, "subject");
        payload.put("body", Map.of("contentType", valueOr(optional(body, "contentType"), "Text"),
                "content", valueOr(optional(body, "body"), "")));
        payload.put("start", Map.of("dateTime", required(body, "startDateTime"),
                "timeZone", valueOr(optional(body, "timeZone"), "UTC")));
        payload.put("end", Map.of("dateTime", required(body, "endDateTime"),
                "timeZone", valueOr(optional(body, "timeZone"), "UTC")));
        String location = optional(body, "location");
        if (location != null) payload.put("location", Map.of("displayName", location));
        String attendees = optional(body, "attendees");
        if (attendees != null) payload.put("attendees", recipients(attendees));
        return payload;
    }

    private Map<String, Object> contactPayload(Map<String, Object> body) {
        Map<String, Object> payload = new LinkedHashMap<>();
        for (String field : Set.of("givenName", "surname", "displayName", "companyName", "jobTitle")) copy(body, payload, field);
        String email = optional(body, "email");
        if (email != null) payload.put("emailAddresses", java.util.List.of(
                Map.of("address", email, "name", valueOr(optional(body, "displayName"), email))));
        if (payload.isEmpty()) throw new IllegalArgumentException("No Outlook contact fields were provided");
        return payload;
    }

    private Map<String, Object> namedPayload(Map<String, Object> body) {
        Map<String, Object> payload = new LinkedHashMap<>();
        copy(body, payload, "name");
        copy(body, payload, "displayName");
        if (payload.isEmpty()) throw new IllegalArgumentException("'name' or 'displayName' is required");
        return payload;
    }

    private Map<String, Object> attachmentPayload(Map<String, Object> body) {
        return Map.of("@odata.type", "#microsoft.graph.fileAttachment",
                "name", required(body, "name"), "contentBytes", required(body, "contentBytes"));
    }

    private String accessToken(Exchange exchange, Map<String, Object> body) throws Exception {
        String authorization = exchange.getMessage().getHeader("Authorization", String.class);
        if (authorization != null && authorization.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return authorization.substring(7).trim();
        }
        String token = optional(body, "accessToken");
        if (token != null) return token;
        String tenantId = required(body, "tenantId");
        String form = "grant_type=client_credentials&client_id=" + enc(required(body, "clientId"))
                + "&client_secret=" + enc(required(body, "clientSecret"))
                + "&scope=" + enc(GRAPH_SCOPE);
        HttpRequest request = HttpRequest.newBuilder(URI.create(String.format(TOKEN_URL_TEMPLATE, path(tenantId))))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form)).build();
        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() / 100 != 2) throw new IllegalArgumentException("Token request failed: " + response.body());
        String accessToken = objectMapper.readTree(response.body()).path("access_token").asText();
        if (accessToken.isBlank()) throw new IllegalArgumentException("Token response did not contain access_token");
        return accessToken;
    }

    private GraphResponse execute(GraphRequest request, String token) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(GRAPH_ROOT + request.path()))
                .header("Authorization", "Bearer " + token).header("Accept", "application/json");
        if (request.body() == null) builder.method(request.method(), HttpRequest.BodyPublishers.noBody());
        else builder.header("Content-Type", "application/json").method(request.method(),
                HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(request.body())));
        HttpResponse<String> response = httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        String authChallenge = response.headers().firstValue("WWW-Authenticate").orElse(null);
        return new GraphResponse(response.statusCode(), response.body() == null ? "" : response.body(), authChallenge);
    }

    private void writeResponse(Exchange exchange, String operation, GraphRequest request, GraphResponse response) throws Exception {
        boolean ok = response.status() / 100 == 2;
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("status", ok ? "success" : "error");
        result.put("service", "Outlook");
        result.put("operation", operation);
        if (ok) result.put("data", response.body().isBlank() ? Map.of() : parse(response.body()));
        else result.put("message", graphError(response.body(), response.status(), response.authChallenge()));
        if (ok && request.noContentSuccess() && response.body().isBlank()) result.put("message", "Operation completed");
        exchange.getMessage().setHeader(Exchange.HTTP_RESPONSE_CODE, Optional.of(ok ? 200 : response.status()));
        exchange.getMessage().setHeader(Exchange.CONTENT_TYPE, "application/json");
        exchange.getMessage().setBody(objectMapper.writeValueAsString(result));
    }

    private void writeException(Exchange exchange) throws Exception {
        Exception ex = exchange.getProperty(Exchange.EXCEPTION_CAUGHT, Exception.class);
        exchange.getMessage().setHeader(Exchange.HTTP_RESPONSE_CODE, Optional.of(400));
        exchange.getMessage().setHeader(Exchange.CONTENT_TYPE, "application/json");
        exchange.getMessage().setBody(objectMapper.writeValueAsString(
                Map.of("status", "error", "service", "Outlook", "message", ex == null ? "Unknown error" : ex.getMessage())));
    }

    private Object parse(String raw) {
        try { return objectMapper.readValue(raw, Object.class); } catch (Exception ignored) { return raw; }
    }

    private String graphError(String raw, int status, String authChallenge) {
        try {
            JsonNode root = objectMapper.readTree(raw);
            String message = root.path("error").path("message").asText();
            if (!message.isBlank()) return message;
        } catch (Exception ignored) {
            if (raw != null && !raw.isBlank()) return raw;
        }
        return authChallenge == null || authChallenge.isBlank()
                ? "Microsoft Graph returned HTTP " + status
                : "Microsoft Graph returned HTTP " + status + ": " + authChallenge;
    }

    private String user(Map<String, Object> body) {
        String mailbox = optionalAny(body, "mailbox", "userId", "userPrincipalName");
        if (mailbox == null) {
            throw new IllegalArgumentException(
                    "Missing required field: 'mailbox'. App-only Outlook access must use /users/{mailbox}, not /me");
        }
        return "/users/" + path(mailbox);
    }

    private String messagePath(Map<String, Object> body) { return user(body) + "/messages/" + ep(body, "messageId"); }

    private String folderBase(Map<String, Object> body) {
        String parent = optional(body, "parentFolderId");
        return parent == null ? user(body) + "/mailFolders" : user(body) + "/mailFolders/" + path(parent) + "/childFolders";
    }

    private String topQuery(Map<String, Object> body) { return query().add("$top", limit(body)).build(); }

    private String filteredQuery(Map<String, Object> body) {
        return query().add("$top", limit(body)).add("$filter", optional(body, "filter"))
                .add("$orderby", optional(body, "orderBy")).build();
    }

    private String limit(Map<String, Object> body) {
        String value = optional(body, "top");
        if (value == null) value = optional(body, "limit");
        if (value == null) return "50";
        try { return String.valueOf(Math.max(1, Math.min(Integer.parseInt(value), 200))); }
        catch (NumberFormatException ex) { throw new IllegalArgumentException("'limit' must be a positive integer"); }
    }

    private String normalizeOperation(String object, String operation) {
        if (operation.startsWith("outlook-")) return operation;
        String resource = object == null ? "messages" : object.toLowerCase(Locale.ROOT);
        return switch (resource) {
            case "message", "messages", "mail" -> switch (operation) {
                case "list", "query", "search" -> "outlook-message-get-many";
                case "get", "read" -> "outlook-message-get";
                case "send", "sendmail" -> "outlook-message-send";
                case "update" -> "outlook-message-update";
                case "delete", "remove" -> "outlook-message-delete";
                case "move" -> "outlook-message-move";
                case "reply" -> "outlook-message-reply";
                default -> throw unsupportedObjectOperation(resource, operation);
            };
            case "calendar", "calendars" -> basicCrudOperation("calendar", resource, operation);
            case "contact", "contacts" -> basicCrudOperation("contact", resource, operation);
            case "draft", "drafts" -> switch (operation) {
                case "create" -> "outlook-draft-create";
                case "get", "read" -> "outlook-draft-get";
                case "update" -> "outlook-draft-update";
                case "delete", "remove" -> "outlook-draft-delete";
                case "send" -> "outlook-draft-send";
                default -> throw unsupportedObjectOperation(resource, operation);
            };
            case "event", "events" -> basicCrudOperation("event", resource, operation);
            case "folder", "folders", "mailfolder", "mailfolders" -> basicCrudOperation("folder", resource, operation);
            case "foldermessage", "foldermessages", "folder-message", "folder-messages" -> switch (operation) {
                case "list", "query" -> "outlook-folder-message-get-many";
                default -> throw unsupportedObjectOperation(resource, operation);
            };
            case "attachment", "attachments" -> switch (operation) {
                case "add", "create" -> "outlook-message-attachment-add";
                case "get", "read" -> "outlook-message-attachment-get";
                case "list" -> "outlook-message-attachment-get-many";
                case "download" -> "outlook-message-attachment-download";
                default -> throw unsupportedObjectOperation(resource, operation);
            };
            default -> throw new IllegalArgumentException("Unsupported Outlook object: " + resource);
        };
    }

    private String basicCrudOperation(String prefix, String resource, String operation) {
        return switch (operation) {
            case "create", "add" -> "outlook-" + prefix + "-create";
            case "get", "read" -> "outlook-" + prefix + "-get";
            case "list", "query" -> "outlook-" + prefix + "-get-many";
            case "update" -> "outlook-" + prefix + "-update";
            case "delete", "remove" -> "outlook-" + prefix + "-delete";
            default -> throw unsupportedObjectOperation(resource, operation);
        };
    }

    private IllegalArgumentException unsupportedObjectOperation(String object, String operation) {
        return new IllegalArgumentException("Unsupported Outlook operation '" + operation + "' for object '" + object + "'");
    }

    private void copy(Map<String, Object> source, Map<String, Object> target, String field) {
        Object value = source.get(field);
        if (value != null && !value.toString().isBlank() && !"null".equalsIgnoreCase(value.toString())) target.put(field, value);
    }

    private String required(Map<String, Object> body, String field) {
        String value = optional(body, field);
        if (value == null) throw new IllegalArgumentException("Missing required field: '" + field + "'");
        return value;
    }

    private String optional(Map<String, Object> body, String field) {
        Object value = body == null ? null : body.get(field);
        if (value == null) return null;
        String text = value.toString().trim();
        return text.isEmpty() || "null".equalsIgnoreCase(text) ? null : text;
    }

    private String optionalAny(Map<String, Object> body, String... fields) {
        for (String field : fields) {
            String value = optional(body, field);
            if (value != null) return value;
        }
        return null;
    }

    private boolean bool(Map<String, Object> body, String field, boolean fallback) {
        String value = optional(body, field);
        return value == null ? fallback : Boolean.parseBoolean(value);
    }

    private String valueOr(String value, String fallback) { return value == null ? fallback : value; }
    private String ep(Map<String, Object> body, String field) { return path(required(body, field)); }
    private String path(String value) { return enc(value).replace("+", "%20").replace("%2F", "/"); }
    private String enc(String value) { return URLEncoder.encode(value, StandardCharsets.UTF_8); }
    private Query query() { return new Query(); }
    private GraphRequest get(String path) { return new GraphRequest("GET", path, null, false); }
    private GraphRequest post(String path, Object body) { return post(path, body, false); }
    private GraphRequest post(String path, Object body, boolean noContent) { return new GraphRequest("POST", path, body, noContent); }
    private GraphRequest patch(String path, Object body) { return new GraphRequest("PATCH", path, body, true); }
    private GraphRequest delete(String path) { return new GraphRequest("DELETE", path, null, true); }

    private final class Query {
        private final StringJoiner values = new StringJoiner("&", "?", "");
        private Query add(String key, String value) { if (value != null && !value.isBlank()) values.add(enc(key) + "=" + enc(value)); return this; }
        private String build() { return values.length() == 1 ? "" : values.toString(); }
    }

    private record GraphRequest(String method, String path, Object body, boolean noContentSuccess) {}
    private record GraphResponse(int status, String body, String authChallenge) {}
}
