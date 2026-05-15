//package com.example.demo_wanaku.Slack;
//
//import com.fasterxml.jackson.databind.JsonNode;
//import com.fasterxml.jackson.databind.ObjectMapper;
//import org.apache.camel.Exchange;
//import org.apache.camel.LoggingLevel;
//import org.apache.camel.builder.RouteBuilder;
//import org.apache.camel.http.base.HttpOperationFailedException;
//import org.apache.camel.model.rest.RestBindingMode;
//import com.slack.api.methods.SlackApiException;
//import org.slf4j.Logger;
//import org.slf4j.LoggerFactory;
//import org.springframework.stereotype.Component;
//
//import java.util.HashMap;
//import java.util.Map;
//
//@Component
//public class SlackRouteBuilder extends RouteBuilder {
//    private static final Logger LOG = LoggerFactory.getLogger(SlackRouteBuilder.class);
//
//    @Override
//    public void configure() throws Exception {
//
//        // ── Rate-limit handlers ──────────────────────────────────────────────────
//        onException(HttpOperationFailedException.class)
//                .onWhen(exchange -> {
//                    Integer code = exchange.getIn().getHeader(Exchange.HTTP_RESPONSE_CODE, Integer.class);
//                    return code != null && code == 429;
//                })
//                .maximumRedeliveries(2)
//                .redeliveryDelay(20000L)
//                .backOffMultiplier(4)
//                .retryAttemptedLogLevel(LoggingLevel.WARN)
//                .process(exchange -> {
//                    String retryAfter = exchange.getIn().getHeader("Retry-After", String.class);
//                    long delayMillis = 20000L;
//                    if (retryAfter != null) {
//                        try { delayMillis = Long.parseLong(retryAfter) * 1000L; }
//                        catch (NumberFormatException e) { LOG.warn("Invalid Retry-After header value: {}", retryAfter); }
//                    }
//                    LOG.warn("HTTP 429 rate limit hit. Pausing for {} ms", delayMillis);
//                    Thread.sleep(delayMillis);
//                })
//                .handled(true);
//
//        onException(SlackApiException.class)
//                .onWhen(exchange -> {
//                    SlackApiException ex = exchange.getProperty(Exchange.EXCEPTION_CAUGHT, SlackApiException.class);
//                    return ex != null && ex.getResponse() != null && ex.getResponse().code() == 429;
//                })
//                .maximumRedeliveries(2)
//                .redeliveryDelay(20000L)
//                .backOffMultiplier(4)
//                .retryAttemptedLogLevel(LoggingLevel.WARN)
//                .process(exchange -> {
//                    SlackApiException ex = exchange.getProperty(Exchange.EXCEPTION_CAUGHT, SlackApiException.class);
//                    long delayMillis = 20000L;
//                    if (ex.getResponse() != null && ex.getResponse().headers() != null) {
//                        String retryAfter = ex.getResponse().header("Retry-After");
//                        if (retryAfter != null) {
//                            try { delayMillis = Long.parseLong(retryAfter) * 1000L; }
//                            catch (NumberFormatException e) { LOG.warn("Invalid Retry-After header value: {}", retryAfter); }
//                        }
//                    }
//                    LOG.warn("Slack 429 rate limit (API). Waiting {} ms", delayMillis);
//                    Thread.sleep(delayMillis);
//                })
//                .handled(true);
//
//        // ── Global error handler for the REST route ──────────────────────────────
//        onException(Exception.class)
//                .handled(true)
//                .process(exchange -> {
//                    Exception ex = exchange.getProperty(Exchange.EXCEPTION_CAUGHT, Exception.class);
//                    LOG.error("Slack route error", ex);
//                    Map<String, Object> err = new HashMap<>();
//                    err.put("status", "error");
//                    err.put("message", ex.getMessage());
//                    err.put("type", ex.getClass().getSimpleName());
//                    ObjectMapper mapper = new ObjectMapper();
//                    exchange.getIn().setBody(mapper.writeValueAsString(err));
//                    exchange.getIn().setHeader(Exchange.CONTENT_TYPE, "application/json");
//                    exchange.getIn().setHeader(Exchange.HTTP_RESPONSE_CODE, 400);
//                });
//
//        // ── REST endpoint (mirrors /postgres, /salesforce, /servicenow) ──────────
//        restConfiguration()
//                .component("servlet")
//                .contextPath("/api/Autox")
//                .bindingMode(RestBindingMode.off);
//
//        rest("/slack")
//                .post()
//                .consumes("application/json")
//                .produces("application/json")
//                .id("rest-slack-json")
//                .to("direct:handle-slack-rest");
//
//        // ── Parse incoming JSON body and lift connection fields into headers ──────
//        from("direct:handle-slack-rest")
//                .routeId("slack-rest-entry")
//                .log("Slack REST → incoming body: ${body}")
//                .unmarshal().json(org.apache.camel.model.dataformat.JsonLibrary.Jackson)
//                .process(exchange -> {
//                    @SuppressWarnings("unchecked")
//                    Map<String, Object> body = exchange.getIn().getBody(Map.class);
//                    if (body == null || body.isEmpty())
//                        throw new IllegalArgumentException("Request body cannot be empty");
//
//                    // Lift connection-level fields from body → headers (matches camel.yaml pattern)
//                    String webhookUrl    = (String) body.remove("webhookUrl");
//                    String oauthToken    = (String) body.remove("userOAuthToken");
//
//                    if (webhookUrl  != null) exchange.getIn().setHeader("webhookUrl",      webhookUrl);
//                    if (oauthToken  != null) exchange.getIn().setHeader("userOAuthToken",  oauthToken);
//
//                    // Remaining fields (object, channel, message) stay in body
//                    // — direct:handleSlack reads them from the body Map
//                    exchange.getIn().setBody(body);
//                    LOG.info("Slack REST → dispatching to direct:handleSlack, body={}", body);
//                })
//                .to("direct:handleSlack")
//                .setHeader(Exchange.CONTENT_TYPE,       constant("application/json"))
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200));
//
//        // ── Core Slack handler (unchanged logic) ─────────────────────────────────
//        from("direct:handleSlack")
//                .routeId("slack-handler")
//                .log("Incoming Slack request: ${body}")
//                .process(exchange -> {
//                    @SuppressWarnings("unchecked")
//                    Map<String, Object> payload = exchange.getIn().getBody(Map.class);
//
//                    String webhookUrl  = exchange.getIn().getHeader("webhookUrl",      String.class);
//                    String oauthToken  = exchange.getIn().getHeader("userOAuthToken",  String.class);
//
//                    String operation   = (String) payload.get("object");
//                    String channel     = (String) payload.get("channel");
//                    String message     = (String) payload.get("message");
//
//                    if (operation == null || channel == null)
//                        throw new IllegalArgumentException("Missing required fields: operation or channel");
//
//                    exchange.getIn().setHeader("slackChannel", channel);
//
//                    if ("PRODUCER".equalsIgnoreCase(operation)) {
//                        if (webhookUrl == null || message == null)
//                            throw new IllegalArgumentException("Producer requires webhookUrl and message");
//                        exchange.getIn().setHeader("slackMode",       "producer");
//                        exchange.getIn().setHeader("slackWebhookUrl", webhookUrl);
//                        exchange.getIn().setBody(message);
//
//                    } else if ("CONSUMER".equalsIgnoreCase(operation)) {
//                        if (oauthToken == null)
//                            throw new IllegalArgumentException("Consumer requires userOAuthToken");
//                        exchange.getIn().setHeader("slackMode",    "consumer");
//                        exchange.getIn().setHeader("Authorization", "Bearer " + oauthToken);
//                        exchange.getIn().setBody(null);
//
//                    } else {
//                        throw new IllegalArgumentException("Unsupported Slack operation: " + operation);
//                    }
//                })
//
//                .choice()
//
//                .when(header("slackMode").isEqualTo("producer"))
//                .toD("slack:${header.slackChannel}?webhookUrl=${header.slackWebhookUrl}")
//                .setBody(simple("{\"status\":\"success\",\"operation\":\"PRODUCER\",\"message\":\"Slack message sent\"}"))
//
//                .when(header("slackMode").isEqualTo("consumer"))
//                .setHeader(Exchange.HTTP_METHOD, constant("GET"))
//                .setHeader("Accept-Encoding",    constant("identity"))
//                .toD("https://slack.com/api/conversations.history"
//                        + "?channel=${header.slackChannel}&limit=1&bridgeEndpoint=true")
//                .process(exchange -> {
//                    ObjectMapper mapper = new ObjectMapper();
//                    JsonNode root = mapper.readTree(exchange.getIn().getBody(String.class));
//                    if (root.path("ok").asBoolean()) {
//                        exchange.getIn().setBody(root.path("messages").toString());
//                    } else {
//                        exchange.getIn().setBody("{\"error\":\"Slack API returned error\"}");
//                    }
//                })
//
//                .otherwise()
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(400))
//                .setBody(simple("{\"error\":\"Invalid Slack operation\"}"))
//
//                .end();
//    }
//}

//Above is the original working cde with wanaku logic

//Below is adding new object and operation in the slack

//package com.example.demo_wanaku.Slack;
//
//import com.fasterxml.jackson.databind.JsonNode;
//import com.fasterxml.jackson.databind.ObjectMapper;
//import org.apache.camel.Exchange;
//import org.apache.camel.LoggingLevel;
//import org.apache.camel.builder.RouteBuilder;
//import org.apache.camel.http.base.HttpOperationFailedException;
//import org.apache.camel.model.rest.RestBindingMode;
//import com.slack.api.methods.SlackApiException;
//import org.slf4j.Logger;
//import org.slf4j.LoggerFactory;
//import org.springframework.stereotype.Component;
//
//import java.util.HashMap;
//import java.util.Map;
//
//@Component
//public class SlackRouteBuilder extends RouteBuilder {
//
//    private static final Logger LOG = LoggerFactory.getLogger(SlackRouteBuilder.class);
//
//    // HOST + PATH only — NO https:// prefix.
//    // The scheme is prepended in toD() so Camel can identify the HTTP component.
//    private static final String SLACK_API_BASE = "slack.com/api/";
//
//    private static final String CH_CREATE  = "conversations.create";
//    private static final String CH_HISTORY = "conversations.history";
//    private static final String USER_INFO  = "users.info";
//
//    @Override
//    public void configure() throws Exception {
//
//        // ── Rate-limit: HTTP 429 ─────────────────────────────────────────────
//        onException(HttpOperationFailedException.class)
//                .onWhen(exchange -> {
//                    Integer code = exchange.getIn().getHeader(Exchange.HTTP_RESPONSE_CODE, Integer.class);
//                    return code != null && code == 429;
//                })
//                .maximumRedeliveries(2).redeliveryDelay(20_000L).backOffMultiplier(4)
//                .retryAttemptedLogLevel(LoggingLevel.WARN)
//                .process(exchange -> {
//                    String ra = exchange.getIn().getHeader("Retry-After", String.class);
//                    long d = 20_000L;
//                    if (ra != null) try { d = Long.parseLong(ra) * 1_000L; } catch (NumberFormatException ignored) {}
//                    Thread.sleep(d);
//                }).handled(true);
//
//        // ── Rate-limit: Slack SDK 429 ────────────────────────────────────────
//        onException(SlackApiException.class)
//                .onWhen(exchange -> {
//                    SlackApiException ex = exchange.getProperty(Exchange.EXCEPTION_CAUGHT, SlackApiException.class);
//                    return ex != null && ex.getResponse() != null && ex.getResponse().code() == 429;
//                })
//                .maximumRedeliveries(2).redeliveryDelay(20_000L).backOffMultiplier(4)
//                .retryAttemptedLogLevel(LoggingLevel.WARN)
//                .process(exchange -> {
//                    SlackApiException ex = exchange.getProperty(Exchange.EXCEPTION_CAUGHT, SlackApiException.class);
//                    long d = 20_000L;
//                    if (ex.getResponse() != null) {
//                        String ra = ex.getResponse().header("Retry-After");
//                        if (ra != null) try { d = Long.parseLong(ra) * 1_000L; } catch (NumberFormatException ignored) {}
//                    }
//                    Thread.sleep(d);
//                }).handled(true);
//
//        // ── Global error handler ─────────────────────────────────────────────
//        onException(Exception.class)
//                .handled(true)
//                .process(exchange -> {
//                    Exception ex = exchange.getProperty(Exchange.EXCEPTION_CAUGHT, Exception.class);
//                    LOG.error("Slack route error", ex);
//                    Map<String, Object> err = new HashMap<>();
//                    err.put("status",  "error");
//                    err.put("message", ex.getMessage());
//                    err.put("type",    ex.getClass().getSimpleName());
//                    exchange.getIn().setBody(new ObjectMapper().writeValueAsString(err));
//                    exchange.getIn().setHeader(Exchange.CONTENT_TYPE,       "application/json");
//                    exchange.getIn().setHeader(Exchange.HTTP_RESPONSE_CODE, 400);
//                });
//
//        // ════════════════════════════════════════════════════════════════════
//        // ROUTE 1 – REST endpoint
//        // ════════════════════════════════════════════════════════════════════
//        restConfiguration()
//                .component("servlet")
//                .contextPath("/api/Autox")
//                .bindingMode(RestBindingMode.off);
//
//        rest("/slack")
//                .post()
//                .consumes("application/json")
//                .produces("application/json")
//                .id("rest-slack-json")
//                .to("direct:handleSlack");
//
//        // ════════════════════════════════════════════════════════════════════
//        // ROUTE 2 – Unified handler
//        // ════════════════════════════════════════════════════════════════════
//        from("direct:handleSlack")
//                .routeId("slack-handler")
//                .log("Slack → body: ${body}")
//                .unmarshal().json(org.apache.camel.model.dataformat.JsonLibrary.Jackson)
//                .process(exchange -> {
//                    @SuppressWarnings("unchecked")
//                    Map<String, Object> body = exchange.getIn().getBody(Map.class);
//                    if (body == null || body.isEmpty())
//                        throw new IllegalArgumentException("Request body cannot be empty");
//
//                    // ── lift credentials into headers ───────────────────────
//                    String webhookUrl = (String) body.remove("webhookUrl");
//                    String oauthToken = (String) body.remove("userOAuthToken");
//                    if (webhookUrl != null) exchange.getIn().setHeader("webhookUrl",     webhookUrl);
//                    if (oauthToken != null) exchange.getIn().setHeader("userOAuthToken", oauthToken);
//
//                    // ── resolve object + operation ──────────────────────────
//                    String object    = ((String) body.getOrDefault("object",    "")).toUpperCase();
//                    String operation = ((String) body.getOrDefault("operation", "")).toUpperCase();
//                    LOG.info("Slack → object={} operation={}", object, operation);
//
//                    ObjectMapper mapper = new ObjectMapper();
//
//                    // ── PRODUCER ────────────────────────────────────────────
//                    if ("PRODUCER".equals(object)) {
//                        String wh  = exchange.getIn().getHeader("webhookUrl", String.class);
//                        String ch  = (String) body.get("channel");
//                        String msg = (String) body.get("message");
//                        if (wh == null || ch == null || msg == null)
//                            throw new IllegalArgumentException("PRODUCER requires webhookUrl, channel, message");
//                        exchange.getIn().setHeader("slackChannel",    ch);
//                        exchange.getIn().setHeader("slackWebhookUrl", wh);
//                        exchange.getIn().setHeader("slackMode",       "webhook");
//                        exchange.getIn().setBody(msg);
//
//                        // ── CONSUMER ────────────────────────────────────────────
//                    } else if ("CONSUMER".equals(object)) {
//                        setAuthHeaders(exchange, requireToken(exchange, "CONSUMER"));
//                        exchange.getIn().setHeader("slackChannel", requireField(body, "channel", "CONSUMER"));
//                        exchange.getIn().setHeader("slackMode",    "consumer");
//                        exchange.getIn().setBody(null);
//
//                        // ── CHANNEL ─────────────────────────────────────────────
//                    } else if ("CHANNEL".equals(object)) {
//                        setAuthHeaders(exchange, requireToken(exchange, "CHANNEL"));
//                        switch (operation) {
//                            case "CREATE": {
//                                Map<String, Object> req = new HashMap<>();
//                                req.put("name", requireField(body, "name", "CHANNEL/CREATE"));
//                                // Default false = PUBLIC channel
//                                boolean isPrivate = false;
//                                Object isPrivateRaw = body.get("is_private");
//                                if (isPrivateRaw != null) {
//                                    isPrivate = Boolean.parseBoolean(isPrivateRaw.toString());
//                                }
//                                req.put("is_private", isPrivate);
//                                setPostJson(exchange, CH_CREATE, req, mapper);
//                                break;
//                            }
//                            case "HISTORY": {
//                                String channel = requireField(body, "channel", "CHANNEL/HISTORY");
//                                String limit   = body.getOrDefault("limit", "10").toString();
//                                setGetUrl(exchange, CH_HISTORY, "channel=" + channel + "&limit=" + limit);
//                                break;
//                            }
//                            default: throw new IllegalArgumentException(
//                                    "Unsupported CHANNEL operation: " + operation + ". Supported: CREATE, HISTORY");
//                        }
//
//                        // ── USER ────────────────────────────────────────────────
//                    } else if ("USER".equals(object)) {
//                        setAuthHeaders(exchange, requireToken(exchange, "USER"));
//                        if (!"INFO".equals(operation)) throw new IllegalArgumentException(
//                                "Unsupported USER operation: " + operation + ". Supported: INFO");
//                        setGetUrl(exchange, USER_INFO, "user=" + requireField(body, "user", "USER/INFO"));
//
//                    } else {
//                        throw new IllegalArgumentException(
//                                "Unsupported object: " + object
//                                        + ". Supported: PRODUCER, CONSUMER, CHANNEL, USER");
//                    }
//
//                    exchange.getIn().setHeader("slackObject",    object);
//                    exchange.getIn().setHeader("slackOperation", operation);
//                })
//
//                // ── Dispatch ──────────────────────────────────────────────
//                .choice()
//
//                // PRODUCER → Camel Slack webhook component
//                .when(header("slackMode").isEqualTo("webhook"))
//                .toD("slack:${header.slackChannel}?webhookUrl=${header.slackWebhookUrl}")
//                .setBody(simple("{\"status\":\"success\",\"operation\":\"PRODUCER\",\"message\":\"Slack message sent\"}"))
//
//                // CONSUMER → GET conversations.history
//                .when(header("slackMode").isEqualTo("consumer"))
//                .setHeader(Exchange.HTTP_METHOD, constant("GET"))
//                .toD("https://slack.com/api/conversations.history?channel=${header.slackChannel}&limit=1&bridgeEndpoint=true")
//                .process(exchange -> {
//                    JsonNode root = new ObjectMapper().readTree(exchange.getIn().getBody(String.class));
//                    exchange.getIn().setBody(
//                            root.path("ok").asBoolean()
//                                    ? root.path("messages").toString()
//                                    : "{\"error\":\"" + root.path("error").asText("unknown_error") + "\"}"
//                    );
//                })
//
//                // Web API calls (CHANNEL CREATE, CHANNEL HISTORY, USER INFO)
//                .otherwise()
//                .toD("https://${header.slackApiUrl}")
//                .process(exchange -> {
//                    ObjectMapper mapper  = new ObjectMapper();
//                    JsonNode     root    = mapper.readTree(exchange.getIn().getBody(String.class));
//                    String       object  = exchange.getIn().getHeader("slackObject",    String.class);
//                    String       op      = exchange.getIn().getHeader("slackOperation", String.class);
//
//                    if (root.path("ok").asBoolean()) {
//                        Map<String, Object> result = new HashMap<>();
//                        result.put("status",    "success");
//                        result.put("object",    object);
//                        result.put("operation", op);
//                        result.put("response",  mapper.convertValue(root, Map.class));
//                        exchange.getIn().setBody(mapper.writeValueAsString(result));
//                    } else {
//                        String warning = root.path("warning").asText(null);
//                        Map<String, Object> err = new HashMap<>();
//                        err.put("status",    "error");
//                        err.put("object",    object);
//                        err.put("operation", op);
//                        err.put("error",     root.path("error").asText("unknown_error"));
//                        if (warning != null) err.put("warning", warning);
//                        LOG.warn("Slack API error {}/{}: {}", object, op, err.get("error"));
//                        exchange.getIn().setBody(mapper.writeValueAsString(err));
//                        exchange.getIn().setHeader(Exchange.HTTP_RESPONSE_CODE, 400);
//                    }
//                })
//                .end()
//                .setHeader(Exchange.CONTENT_TYPE,       constant("application/json"))
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200));
//    }
//
//    // ── Helpers ───────────────────────────────────────────────────────────────
//
//    private String requireToken(Exchange exchange, String ctx) {
//        String t = exchange.getIn().getHeader("userOAuthToken", String.class);
//        if (t == null || t.isBlank()) throw new IllegalArgumentException(ctx + " requires userOAuthToken");
//        return t;
//    }
//
//    private void setAuthHeaders(Exchange exchange, String token) {
//        exchange.getIn().setHeader("Authorization",   "Bearer " + token);
//        exchange.getIn().setHeader("Accept-Encoding", "identity");
//    }
//
//    private void setPostJson(Exchange exchange, String method, Map<String, Object> body, ObjectMapper mapper)
//            throws Exception {
//        exchange.getIn().setHeader(Exchange.HTTP_METHOD,  "POST");
//        exchange.getIn().setHeader(Exchange.CONTENT_TYPE, "application/json; charset=utf-8");
//        exchange.getIn().setHeader("slackApiUrl", SLACK_API_BASE + method + "?bridgeEndpoint=true");
//        exchange.getIn().setBody(mapper.writeValueAsString(body));
//    }
//
//    private void setGetUrl(Exchange exchange, String method, String queryParams) {
//        exchange.getIn().setHeader(Exchange.HTTP_METHOD, "GET");
//        exchange.getIn().setHeader("slackApiUrl",
//                SLACK_API_BASE + method + "?" + queryParams + "&bridgeEndpoint=true");
//        exchange.getIn().setBody(null);
//    }
//
//    private String requireField(Map<String, Object> body, String field, String ctx) {
//        Object v = body.get(field);
//        if (v == null || v.toString().isBlank())
//            throw new IllegalArgumentException(ctx + " requires field: " + field);
//        return v.toString();
//    }
//}

package com.example.demo_wanaku.Slack;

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