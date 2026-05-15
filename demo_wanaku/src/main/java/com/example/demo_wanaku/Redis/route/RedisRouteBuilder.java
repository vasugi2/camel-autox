//package com.example.demo_wanaku.Redis.route;
//
//import com.fasterxml.jackson.databind.ObjectMapper;
//import org.apache.camel.Exchange;
//import org.apache.camel.builder.RouteBuilder;
//import org.apache.camel.component.redis.RedisConstants;
//import org.apache.camel.model.rest.RestBindingMode;
//import org.slf4j.Logger;
//import org.slf4j.LoggerFactory;
//import org.springframework.stereotype.Component;
//import java.util.Collections;
//import java.util.Map;
//
//@Component
//public class RedisRouteBuilder extends RouteBuilder {
//
//    private static final Logger LOG = LoggerFactory.getLogger(RedisRouteBuilder.class);
//
//    private final ObjectMapper objectMapper;
//
//    public RedisRouteBuilder(ObjectMapper objectMapper) {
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
//        rest("/redis")
//                .post()
//                .consumes("application/json")
//                .produces("application/json")
//                .to("direct:handleRedis");
//
//        from("direct:handleRedis")
//                .routeId("RedisDynamicExecutionRoute")
//                .log("📥 Processing Redis request: ${body}")
//
//                // Convert JSON → Map
//                .unmarshal().json(org.apache.camel.model.dataformat.JsonLibrary.Jackson)
//
//                .process(exchange -> {
//                    @SuppressWarnings("unchecked")
//                    Map<String, Object> payload = exchange.getIn().getBody(Map.class);
//
//                    if (payload == null || payload.isEmpty()) {
//                        throw new IllegalArgumentException("Payload cannot be null or empty");
//                    }
//
//                    // ── Extract connection fields from body ──
//                    String host    = (String) payload.remove("host");
//                    Object portObj = payload.remove("port");
//                    Object dbObj   = payload.remove("database");
//
//                    if (host == null || host.trim().isEmpty())
//                        throw new IllegalArgumentException("Missing required field: host");
//                    if (portObj == null)
//                        throw new IllegalArgumentException("Missing required field: port");
//
//                    int port     = Integer.parseInt(portObj.toString());
//                    int database = dbObj != null ? Integer.parseInt(dbObj.toString()) : 0;
//
//                    // ── Extract operation ──
//                    String operation = (String) payload.remove("object");
//                    if (operation == null || operation.trim().isEmpty())
//                        throw new IllegalArgumentException("Missing required field 'object' (Redis command e.g. SET, GET)");
//
//                    // ── Build Redis URI ──
//                    String redisUri = String.format(
//                            "spring-redis://%s:%d?redisTemplate=#redisTemplate",
//                            host, port
//                    );
//
//                    LOG.info("Redis URI: {}", redisUri);
//                    LOG.info("Redis Operation: {}", operation.toUpperCase());
//
//                    exchange.setProperty("redisUri", redisUri);
//                    exchange.getIn().setHeader("operation", operation.toUpperCase());
//                    exchange.getIn().setHeader(RedisConstants.COMMAND, operation.toUpperCase());
//
//                    // ── key / keys ──
//                    if (payload.containsKey("key")) {
//                        String op = operation.toUpperCase();
//                        if ("DEL".equals(op) || "MGET".equals(op)) {
//                            exchange.getIn().setHeader(RedisConstants.KEYS,
//                                    Collections.singletonList(payload.remove("key")));
//                        } else {
//                            exchange.getIn().setHeader(RedisConstants.KEY, payload.remove("key"));
//                        }
//                    }
//
//                    // ── string / list / pubsub value ──
//                    if (payload.containsKey("value"))
//                        exchange.getIn().setHeader(RedisConstants.VALUE, payload.remove("value"));
//
//                    if (payload.containsKey("values"))
//                        exchange.getIn().setHeader(RedisConstants.VALUES, payload.remove("values"));
//
//                    // ── hash field ──
//                    if (payload.containsKey("field"))
//                        exchange.getIn().setHeader(RedisConstants.FIELD, payload.remove("field"));
//
//                    // ── set / zset member → maps to RedisConstants.VALUE internally ──
//                    // NOTE: Do NOT change rules.yaml member field — Java correctly maps member → VALUE here
//                    if (payload.containsKey("member"))
//                        exchange.getIn().setHeader(RedisConstants.VALUE, payload.remove("member"));
//
//                    // ── ✅ FIX 1: score must be Double for ZADD ──
//                    // ✅ Fixed — only parse score if it's a non-empty value
//                    // ✅ Replace the score block with this:
//                    if (payload.containsKey("score")) {
//                        String scoreStr = payload.remove("score").toString().trim();
//                        if (!scoreStr.isEmpty()) {
//                            exchange.getIn().setHeader(RedisConstants.SCORE,
//                                    Double.parseDouble(scoreStr));
//                        }
//                    }
//
//                    if (payload.containsKey("pattern"))
//                        exchange.getIn().setHeader(RedisConstants.PATTERN, payload.remove("pattern"));
//
//                    if (payload.containsKey("channel"))
//                        exchange.getIn().setHeader(RedisConstants.CHANNEL, payload.remove("channel"));
//
//                    // ── ✅ FIX 2: LRANGE and ZRANGE require START and END as Long ──
//                    // Camel's RedisClient.lrange() calls start.longValue() internally.
//                    // If START is null → NullPointerException. Default to 0 → -1 (full list/set).
//                    if (payload.containsKey("start")) {
//                        exchange.getIn().setHeader(RedisConstants.START,
//                                Long.parseLong(payload.remove("start").toString()));
//                    } else if ("LRANGE".equals(operation.toUpperCase()) ||
//                            "ZRANGE".equals(operation.toUpperCase())) {
//                        exchange.getIn().setHeader(RedisConstants.START, 0L);
//                        exchange.getIn().setHeader(RedisConstants.END,  -1L);
//                    }
//
//                    if (payload.containsKey("end")) {
//                        exchange.getIn().setHeader(RedisConstants.END,
//                                Long.parseLong(payload.remove("end").toString()));
//                    }
//
//                    exchange.getIn().setBody(null);
//                })
//
//                // ── Dynamic routing ──
//                .toD("${exchangeProperty.redisUri}")
//
//                .log("✅ Redis operation completed. Result: ${body}")
//
//                .process(exchange -> {
//                    Object result    = exchange.getIn().getBody();
//                    String operation = exchange.getIn().getHeader("operation", String.class);
//
//                    StringBuilder response = new StringBuilder();
//                    response.append("{\"status\":\"success\",\"operation\":\"").append(operation).append("\",");
//
//                    if (result != null) {
//                        String resultStr = result.toString()
//                                .replace("\\", "\\\\")
//                                .replace("\"", "\\\"")
//                                .replace("\n", "\\n")
//                                .replace("\r", "\\r")
//                                .replace("\t", "\\t");
//                        response.append("\"result\":\"").append(resultStr).append("\"");
//                    } else {
//                        response.append("\"result\":null");
//                    }
//
//                    response.append("}");
//
//                    exchange.getIn().setBody(response.toString());
//                    exchange.getIn().setHeader(Exchange.CONTENT_TYPE, "application/json");
//                })
//
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200));
//    }
//}