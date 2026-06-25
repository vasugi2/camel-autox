package com.autox.mcp.slack;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.camel.Exchange;
import org.apache.camel.LoggingLevel;
import org.apache.camel.builder.RouteBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

@Component
public class SlackRouteBuilder extends RouteBuilder {

    // =====================================================
    // LOGGER
    // =====================================================
    private static final Logger LOG = LoggerFactory.getLogger(SlackRouteBuilder.class);

    private static final String SLACK_BASE = "https://slack.com/api/";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Override
    public void configure() {

        // =====================================================
        // GLOBAL ERROR HANDLER
        // =====================================================
        onException(Exception.class)
                .handled(true)
                .log(LoggingLevel.ERROR, "Slack Error: ${exception.message}")
                .process(e -> {
                    Exception ex = e.getProperty(Exchange.EXCEPTION_CAUGHT, Exception.class);
                    LOG.error("Slack unhandled exception: {}", ex.getMessage(), ex);

                    Map<String, Object> err = new HashMap<>();
                    err.put("status", "error");
                    err.put("message", ex.getMessage());
                    e.getIn().setBody(MAPPER.writeValueAsString(err));
                    e.getIn().setHeader(Exchange.CONTENT_TYPE, "application/json");
                    e.getIn().setHeader(Exchange.HTTP_RESPONSE_CODE, 400);
                });

        // =====================================================
        // REST ENTRY
        // =====================================================
        restConfiguration()
                .component("servlet")
                .contextPath("/api/Autox");

        rest("/slack")
                .post()
                .to("direct:slack-dispatch");

        from("direct:slack-dispatch")
                .routeId("slack-enterprise-dispatcher")
                .unmarshal().json()
                .process(this::prepareSlackCall)
                .toD("${header.slackApiEndpoint}")
                .process(this::handleSlackResponse)
                .setHeader(Exchange.CONTENT_TYPE, constant("application/json"))
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200));
    }

    // =====================================================
    // PREPARE SLACK API CALL
    // =====================================================
    private void prepareSlackCall(Exchange exchange) throws Exception {

        Map<String, Object> body = exchange.getIn().getBody(Map.class);

        if (body == null || body.isEmpty()) {
            throw new IllegalArgumentException("Request body cannot be empty or failed to parse");
        }

        String object    = body.get("object").toString().toUpperCase();
        String operation = body.getOrDefault("operation", "").toString().toUpperCase();
        String token     = body.get("userOAuthToken").toString();

        // Validate required fields
        if (token == null || token.trim().isEmpty()) {
            throw new IllegalArgumentException("Missing required field: userOAuthToken");
        }
        if (object == null || object.trim().isEmpty()) {
            throw new IllegalArgumentException("Missing required field: object");
        }

        LOG.info("Slack Request - Object: {}, Operation: {}", object, operation);

        exchange.getIn().setHeader("Authorization", "Bearer " + token);
        exchange.getIn().setHeader("Accept-Encoding", "identity");

        String apiMethod = resolveApiMethod(object, operation);
        LOG.info("Slack API Method resolved: {}", apiMethod);

        // Remove routing fields from payload
        Map<String, Object> payload = new HashMap<>(body);
        payload.remove("object");
        payload.remove("operation");
        payload.remove("userOAuthToken");

        // Remove null or empty values from payload
        payload.entrySet().removeIf(e ->
                e.getValue() == null ||
                        (e.getValue() instanceof String && ((String) e.getValue()).trim().isEmpty()));

        LOG.info("Slack Payload ({} fields): {}", payload.size(), payload);

        // =====================================================
        // ROUTE TO CORRECT HTTP METHOD
        //
        // GET Operations (params must go in URL, NOT in body):
        //   MESSAGE  : SEARCH, PERMALINK
        //   CHANNEL  : INFO, LIST, MEMBERS, REPLIES
        //   FILE     : GET, LIST
        //   USER     : INFO, LIST, PROFILE_GET, STATUS_GET
        //   USERGROUP: LIST
        //   REACTION : GET
        //
        // POST Operations (params go in JSON body):
        //   Everything else
        // =====================================================

        if ("MESSAGE".equals(object) && "SEARCH".equals(operation)) {
            String query = payload.getOrDefault("query", "").toString();
            LOG.info("Slack MESSAGE/SEARCH - GET. Query: {}", query);
            exchange.getIn().setHeader(Exchange.HTTP_METHOD, "GET");
            exchange.getIn().setHeader("slackApiEndpoint",
                    SLACK_BASE + apiMethod + "?query=" + query + "&bridgeEndpoint=true");
            exchange.getIn().setBody(null);

        } else if ("MESSAGE".equals(object) && "PERMALINK".equals(operation)) {
            String channel   = payload.getOrDefault("channel", "").toString();
            String messageTs = payload.getOrDefault("message_ts", "").toString();
            LOG.info("Slack MESSAGE/PERMALINK - GET. Channel: {}, message_ts: {}", channel, messageTs);
            exchange.getIn().setHeader(Exchange.HTTP_METHOD, "GET");
            exchange.getIn().setHeader("slackApiEndpoint",
                    SLACK_BASE + apiMethod + "?channel=" + channel + "&message_ts=" + messageTs + "&bridgeEndpoint=true");
            exchange.getIn().setBody(null);

        } else if ("CHANNEL".equals(object) && isChannelGetOperation(operation)) {
            String queryParams = buildQueryParams(payload);
            LOG.info("Slack CHANNEL/{} - GET. Params: {}", operation, queryParams);
            exchange.getIn().setHeader(Exchange.HTTP_METHOD, "GET");
            exchange.getIn().setHeader("slackApiEndpoint",
                    SLACK_BASE + apiMethod + "?bridgeEndpoint=true" + queryParams);
            exchange.getIn().setBody(null);

        } else if ("FILE".equals(object)) {
            String queryParams = buildQueryParams(payload);
            LOG.info("Slack FILE/{} - GET. Params: {}", operation, queryParams);
            exchange.getIn().setHeader(Exchange.HTTP_METHOD, "GET");
            exchange.getIn().setHeader("slackApiEndpoint",
                    SLACK_BASE + apiMethod + "?bridgeEndpoint=true" + queryParams);
            exchange.getIn().setBody(null);

        } else if ("USER".equals(object) && isUserGetOperation(operation)) {
            String queryParams = buildQueryParams(payload);
            LOG.info("Slack USER/{} - GET. Params: {}", operation, queryParams);
            exchange.getIn().setHeader(Exchange.HTTP_METHOD, "GET");
            exchange.getIn().setHeader("slackApiEndpoint",
                    SLACK_BASE + apiMethod + "?bridgeEndpoint=true" + queryParams);
            exchange.getIn().setBody(null);

        } else if ("USERGROUP".equals(object) && "LIST".equals(operation)) {
            LOG.info("Slack USERGROUP/LIST - GET");
            exchange.getIn().setHeader(Exchange.HTTP_METHOD, "GET");
            exchange.getIn().setHeader("slackApiEndpoint",
                    SLACK_BASE + apiMethod + "?bridgeEndpoint=true");
            exchange.getIn().setBody(null);

        } else if ("REACTION".equals(object) && "GET".equals(operation)) {
            // =====================================================
            // REACTION GET - must be GET with query params
            // =====================================================
            String queryParams = buildQueryParams(payload);
            LOG.info("Slack REACTION/GET - GET. Params: {}", queryParams);
            exchange.getIn().setHeader(Exchange.HTTP_METHOD, "GET");
            exchange.getIn().setHeader("slackApiEndpoint",
                    SLACK_BASE + apiMethod + "?bridgeEndpoint=true" + queryParams);
            exchange.getIn().setBody(null);

        } else {
            LOG.info("Slack {}/{} - POST to: {}", object, operation, SLACK_BASE + apiMethod);
            exchange.getIn().setHeader(Exchange.HTTP_METHOD, "POST");
            exchange.getIn().setHeader(Exchange.CONTENT_TYPE, "application/json");
            exchange.getIn().setHeader("slackApiEndpoint",
                    SLACK_BASE + apiMethod + "?bridgeEndpoint=true");
            exchange.getIn().setBody(MAPPER.writeValueAsString(payload));
        }
    }

    // =====================================================
    // HELPER - BUILD QUERY PARAMS FROM PAYLOAD MAP
    // =====================================================
    private String buildQueryParams(Map<String, Object> payload) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Object> entry : payload.entrySet()) {
            sb.append("&").append(entry.getKey()).append("=").append(entry.getValue());
        }
        return sb.toString();
    }

    // =====================================================
    // HELPER - CHANNEL GET OPERATIONS
    // =====================================================
    private boolean isChannelGetOperation(String operation) {
        switch (operation) {
            case "INFO":
            case "LIST":
            case "MEMBERS":
            case "REPLIES":
                return true;
            default:
                return false;
        }
    }

    // =====================================================
    // HELPER - USER GET OPERATIONS
    // =====================================================
    private boolean isUserGetOperation(String operation) {
        switch (operation) {
            case "INFO":
            case "LIST":
            case "PROFILE_GET":
            case "STATUS_GET":
                return true;
            default:
                return false;
        }
    }

    // =====================================================
    // RESOLVE SLACK API METHOD
    // =====================================================
    private String resolveApiMethod(String object, String operation) {

        LOG.info("Resolving Slack API method for Object: {}, Operation: {}", object, operation);

        switch (object) {

            // ================= FILE =================
            case "FILE":
                switch (operation) {
                    case "GET":  return "files.info";
                    case "LIST": return "files.list";
                }
                break;

            // ================= MESSAGE =================
            case "MESSAGE":
                switch (operation) {
                    case "SEND":          return "chat.postMessage";
                    case "UPDATE":        return "chat.update";
                    case "DELETE":        return "chat.delete";
                    case "PERMALINK":     return "chat.getPermalink";
                    case "SEARCH":        return "search.messages";
                    case "SEND_AND_WAIT": return "chat.postMessage";
                }
                break;

            // ================= REACTION =================
            case "REACTION":
                switch (operation) {
                    case "ADD":    return "reactions.add";
                    case "REMOVE": return "reactions.remove";
                    case "GET":    return "reactions.get";
                }
                break;

            // ================= USER =================
            case "USER":
                switch (operation) {
                    case "INFO":        return "users.info";
                    case "LIST":        return "users.list";
                    case "PROFILE_GET": return "users.profile.get";
                    case "PROFILE_SET": return "users.profile.set";
                    case "STATUS_GET":  return "users.profile.get";
                }
                break;

            // ================= USER GROUP =================
            case "USERGROUP":
                switch (operation) {
                    case "CREATE":  return "usergroups.create";
                    case "DISABLE": return "usergroups.disable";
                    case "ENABLE":  return "usergroups.enable";
                    case "LIST":    return "usergroups.list";
                    case "UPDATE":  return "usergroups.update";
                }
                break;

            // ================= CHANNEL =================
            case "CHANNEL":
                switch (operation) {
                    case "ARCHIVE":    return "conversations.archive";
                    case "CLOSE":      return "conversations.close";
                    case "CREATE":     return "conversations.create";
                    case "INFO":       return "conversations.info";
                    case "LIST":       return "conversations.list";
                    case "INVITE":     return "conversations.invite";
                    case "JOIN":       return "conversations.join";
                    case "KICK":       return "conversations.kick";
                    case "LEAVE":      return "conversations.leave";
                    case "MEMBERS":    return "conversations.members";
                    case "OPEN":       return "conversations.open";
                    case "RENAME":     return "conversations.rename";
                    case "REPLIES":    return "conversations.replies";
                    case "SETPURPOSE": return "conversations.setPurpose";
                    case "SETTOPIC":   return "conversations.setTopic";
                    case "UNARCHIVE":  return "conversations.unarchive";
                }
                break;
        }

        String errorMsg = "Unsupported Slack operation: " + object + "/" + operation;
        LOG.error(errorMsg);
        throw new IllegalArgumentException(errorMsg);
    }

    // =====================================================
    // HANDLE SLACK RESPONSE
    // =====================================================
    private void handleSlackResponse(Exchange exchange) throws Exception {

        String rawResponse = exchange.getIn().getBody(String.class);
        LOG.info("Slack Raw Response: {}", rawResponse);

        JsonNode root = MAPPER.readTree(rawResponse);

        Map<String, Object> result = new HashMap<>();

        if (root.path("ok").asBoolean()) {
            LOG.info("Slack API call SUCCESS");
            result.put("status", "success");
            result.put("response", MAPPER.convertValue(root, Map.class));
        } else {
            String errorText = root.path("error").asText();
            LOG.error("Slack API call FAILED. Error: {}", errorText);
            result.put("status", "error");
            result.put("error", errorText);
        }

        exchange.getIn().setBody(MAPPER.writeValueAsString(result));
    }
}