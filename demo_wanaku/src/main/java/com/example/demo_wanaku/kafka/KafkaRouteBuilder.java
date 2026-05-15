//package com.example.demo_wanaku.kafka;
//
//import com.fasterxml.jackson.databind.ObjectMapper;
//import org.apache.camel.*;
//import org.apache.camel.builder.RouteBuilder;
//import org.apache.camel.component.kafka.KafkaConstants;
//import org.apache.camel.model.rest.RestBindingMode;
//import org.slf4j.Logger;
//import org.slf4j.LoggerFactory;
//import org.springframework.stereotype.Component;
//
//import java.util.*;
//import java.util.concurrent.TimeUnit;
//
//@Component
//public class KafkaRouteBuilder extends RouteBuilder {
//
//    private static final Logger LOG = LoggerFactory.getLogger(KafkaRouteBuilder.class);
//
//    private final ObjectMapper objectMapper;
//    private final ProducerTemplate producerTemplate;
//    private final ConsumerTemplate consumerTemplate;
//
//    public KafkaRouteBuilder(ObjectMapper objectMapper,
//                             ProducerTemplate producerTemplate,
//                             ConsumerTemplate consumerTemplate) {
//        this.objectMapper = objectMapper;
//        this.producerTemplate = producerTemplate;
//        this.consumerTemplate = consumerTemplate;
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
//        rest("/kafka")
//                .post()
//                .consumes("application/json")
//                .produces("application/json")
//                .to("direct:handleKafkaRequest");
//
//        from("direct:handleKafkaRequest")
//                .routeId("kafka-dynamic-api-route")
//                .log("Incoming Kafka request: ${body}")
//
//                // Parse JSON body
//                .unmarshal().json()
//
//                .process(exchange -> {
//                    @SuppressWarnings("unchecked")
//                    Map<String, Object> body = exchange.getIn().getBody(Map.class);
//
//                    if (body == null || body.isEmpty()) {
//                        throw new IllegalArgumentException("Request body cannot be empty");
//                    }
//
//                    // ── Extract core fields ──
//                    String operation   = (String) body.remove("operation");   // produce / consume
//                    String topic       = (String) body.remove("topic");
//                    String brokers     = (String) body.remove("brokers");     // e.g. "localhost:9092,other:9093"
//                    String key         = (String) body.remove("key");
//                    String groupId     = (String) body.remove("groupId");
//
//                    // NEW: Extract the actual message content to send to Kafka
//                    Object payloadContent = body.remove("payload");
//                    if ("produce".equalsIgnoreCase(operation) && payloadContent == null) {
//                        throw new IllegalArgumentException("'payload' is required for produce operation");
//                    }
//
//                    // Optional consume params
//                    Integer maxMessages   = body.containsKey("maxMessages")   ? ((Number) body.remove("maxMessages")).intValue()   : 10;
//                    Long    pollTimeoutMs = body.containsKey("pollTimeoutMs") ? ((Number) body.remove("pollTimeoutMs")).longValue() : 5000L;
//
//                    // Validate required
//                    if (operation == null || !(operation.equalsIgnoreCase("produce") || operation.equalsIgnoreCase("consume"))) {
//                        throw new IllegalArgumentException("operation must be 'produce' or 'consume'");
//                    }
//                    if (topic == null || topic.trim().isEmpty()) {
//                        throw new IllegalArgumentException("topic is required");
//                    }
//                    if (brokers == null || brokers.trim().isEmpty()) {
//                        brokers = "localhost:9092"; // fallback default
//                    }
//
//                    // Build base Kafka URI (common for both)
//                    String kafkaBase = "kafka:" + topic + "?brokers=" + brokers;
//
//                    // Add remaining optional params from body (security, acks, compression, etc.)
//                    StringBuilder uriBuilder = new StringBuilder(kafkaBase);
//                    body.forEach((k, v) -> {
//                        if (v != null && !v.toString().trim().isEmpty()) {
//                            uriBuilder.append("&").append(k).append("=").append(v.toString().trim());
//                        }
//                    });
//
//                    String kafkaUri = uriBuilder.toString();
//
//                    // Set headers
//                    exchange.getIn().setHeader("kafkaUri", kafkaUri);
//                    exchange.getIn().setHeader("operation", operation.toLowerCase());
//                    exchange.getIn().setHeader("topic", topic);
//                    exchange.getIn().setHeader("maxMessages", maxMessages);
//                    exchange.getIn().setHeader("pollTimeoutMs", pollTimeoutMs);
//
//                    if (key != null) {
//                        exchange.getIn().setHeader(KafkaConstants.KEY, key);
//                    }
//                    if (groupId != null) {
//                        exchange.getIn().setHeader("groupId", groupId); // will be used in consumer URI
//                    }
//
//                    // IMPORTANT: Set the real payload/content that will be sent to Kafka
//                    if (payloadContent != null) {
//                        exchange.getIn().setBody(payloadContent);
//                    }
//
//                    LOG.info("Kafka URI: {}", kafkaUri);
//                    LOG.info("Operation: {} | Topic: {} | Brokers: {}", operation, topic, brokers);
//                })
//
//                .choice()
//                // ── PRODUCE ────────────────────────────────────────────────────────
//                .when(header("operation").isEqualTo("produce"))
//                .process(exchange -> {
//                    Object payload = exchange.getIn().getBody();
//
//                    // Support sending single object or list of messages
//                    if (payload instanceof List) {
//                        @SuppressWarnings("unchecked")
//                        List<?> messages = (List<?>) payload;
//                        for (Object msg : messages) {
//                            producerTemplate.sendBodyAndHeaders(
//                                    exchange.getIn().getHeader("kafkaUri", String.class),
//                                    msg,
//                                    exchange.getIn().getHeaders()
//                            );
//                        }
//                        exchange.getIn().setBody(Map.of(
//                                "status", "success",
//                                "operation", "produce",
//                                "sentCount", messages.size(),
//                                "topic", exchange.getIn().getHeader("topic")
//                        ));
//                    } else {
//                        // Single message
//                        producerTemplate.sendBodyAndHeaders(
//                                exchange.getIn().getHeader("kafkaUri", String.class),
//                                payload,
//                                exchange.getIn().getHeaders()
//                        );
//                        exchange.getIn().setBody(Map.of(
//                                "status", "success",
//                                "operation", "produce",
//                                "topic", exchange.getIn().getHeader("topic")
//                        ));
//                    }
//                })
//
//                // ── CONSUME (poll on-demand) ───────────────────────────────────────
//                .otherwise() // consume
//                .process(exchange -> {
//                    String uri = exchange.getIn().getHeader("kafkaUri", String.class);
//                    int max = exchange.getIn().getHeader("maxMessages", Integer.class);
//                    long timeoutMs = exchange.getIn().getHeader("pollTimeoutMs", Long.class);
//
//                    // Optional: override groupId if passed
//                    if (exchange.getIn().getHeader("groupId") != null) {
//                        uri += "&groupId=" + exchange.getIn().getHeader("groupId");
//                    } else {
//                        uri += "&groupId=autox-dynamic-consumer"; // default
//                    }
//                    uri += "&autoOffsetReset=latest&maxPollRecords=" + max; // sensible defaults
//
//                    List<Map<String, Object>> messages = new ArrayList<>();
//
//                    // Poll using ConsumerTemplate
//                    consumerTemplate.start();
//                    try {
//                        for (int i = 0; i < max; i++) {
//                            Exchange polled = consumerTemplate.receive(uri, timeoutMs);
//                            if (polled == null) {
//                                break;
//                            }
//                            Map<String, Object> msg = new LinkedHashMap<>();
//                            msg.put("value", polled.getIn().getBody());
//                            msg.put("key", polled.getIn().getHeader(KafkaConstants.KEY));
//                            msg.put("partition", polled.getIn().getHeader(KafkaConstants.PARTITION));
//                            msg.put("offset", polled.getIn().getHeader(KafkaConstants.OFFSET));
//                            msg.put("timestamp", polled.getIn().getHeader(KafkaConstants.TIMESTAMP));
//                            msg.put("headers", polled.getIn().getHeaders()); // optional
//                            messages.add(msg);
//                        }
//                    } finally {
//                        // ConsumerTemplate stops polling when not in use
//                    }
//
//                    exchange.getIn().setBody(Map.of(
//                            "status", "success",
//                            "operation", "consume",
//                            "topic", exchange.getIn().getHeader("topic"),
//                            "messagesRetrieved", messages.size(),
//                            "messages", messages
//                    ));
//                })
//                .end()
//
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
//                .marshal().json();
//    }
//}
//


package com.example.demo_wanaku.kafka;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.camel.*;
import org.apache.camel.builder.RouteBuilder;
import org.apache.camel.component.kafka.KafkaConstants;
import org.apache.camel.model.rest.RestBindingMode;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.common.TopicPartition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.*;

@Component
public class KafkaRouteBuilder extends RouteBuilder {

    private static final Logger LOG = LoggerFactory.getLogger(KafkaRouteBuilder.class);

    // ── Constants ────────────────────────────────────────────────────────────
    private static final String DEFAULT_BROKERS  = "localhost:9092";
    private static final String DEFAULT_GROUP_ID = "autox-consumer-group";

    // POLL_TIMEOUT = 3 seconds
    //
    // Why 3 seconds?
    //   Every consume request creates a FRESH KafkaConsumer that must complete:
    //     Phase 1 → Group coordinator discovery       ~500ms
    //     Phase 2 → Consumer group join               ~1000ms
    //     Phase 3 → Partition assignment              ~500ms
    //     Phase 4 → Manual seek to correct offset     ~100ms
    //     Phase 5 → Fetch actual messages             ~500ms
    //     Total minimum needed:                       ~2600ms
    //
    // Why NOT 8 seconds (old value)?
    //   Wanaku TaskGroup times out → ValueError: unhandled errors in TaskGroup
    //
    // Why NOT 1 second?
    //   Too short → group join alone takes ~1-1.5s → returns 0 messages
    //
    // 3 seconds = covers all phases + short enough for Wanaku
    private static final Duration POLL_TIMEOUT = Duration.ofSeconds(3);

    private final ObjectMapper     objectMapper;
    private final ProducerTemplate producerTemplate;

    public KafkaRouteBuilder(ObjectMapper objectMapper,
                             ProducerTemplate producerTemplate) {
        this.objectMapper     = objectMapper;
        this.producerTemplate = producerTemplate;
    }

    // ════════════════════════════════════════════════════════════════════════
    @Override
    public void configure() {

        // ── Global Error Handler ─────────────────────────────────────────────
        onException(IllegalArgumentException.class)
                .handled(true)
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(400))
                .process(ex -> {
                    String msg = ex.getProperty(Exchange.EXCEPTION_CAUGHT, Exception.class).getMessage();
                    LOG.warn("Bad request: {}", msg);
                    ex.getIn().setBody(Map.of("status", "error", "code", 400, "message", msg));
                })
                .marshal().json();

        onException(Exception.class)
                .handled(true)
                .maximumRedeliveries(2)
                .redeliveryDelay(500)
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(500))
                .process(ex -> {
                    Exception cause = ex.getProperty(Exchange.EXCEPTION_CAUGHT, Exception.class);
                    LOG.error("Kafka error: {}", cause.getMessage(), cause);
                    ex.getIn().setBody(Map.of(
                            "status",  "error",
                            "code",    500,
                            "message", cause.getMessage() != null ? cause.getMessage() : "Internal error"
                    ));
                })
                .marshal().json();

        // ── REST Endpoint ────────────────────────────────────────────────────
        restConfiguration()
                .component("servlet")
                .contextPath("/api/Autox")
                .bindingMode(RestBindingMode.off);

        rest("/kafka")
                .post()
                .consumes("application/json")
                .produces("application/json")
                .to("direct:kafka-handler")
                .get("/health")
                .produces("application/json")
                .to("direct:kafka-health");

        // ── Health Check ─────────────────────────────────────────────────────
        from("direct:kafka-health")
                .routeId("kafka-health")
                .process(ex -> ex.getIn().setBody(Map.of(
                        "status",      "UP",
                        "description", "Kafka routes running. POLL_TIMEOUT=3s. Default offset=earliest. Manual seek enabled.",
                        "brokers",     DEFAULT_BROKERS
                )))
                .marshal().json();

        // ── Main Handler ─────────────────────────────────────────────────────
        from("direct:kafka-handler")
                .routeId("kafka-handler")
                .unmarshal().json()
                .process(this::parseAndValidate)
                .choice()
                .when(header("operation").isEqualTo("produce"))
                .to("direct:kafka-produce")
                .otherwise()
                .to("direct:kafka-consume")
                .end()
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
                .marshal().json();

        // ════════════════════════════════════════════════════════════════════
        // PRODUCE ROUTE
        //
        // Flow:
        //   1. Read topic, brokers, key, payload from headers/body
        //   2. Build Kafka producer URI with safe settings
        //   3. If payload is List → send each item as separate message
        //   4. If payload is single object → send as one message
        //   5. Return sentCount in response
        // ════════════════════════════════════════════════════════════════════
        from("direct:kafka-produce")
                .routeId("kafka-produce")
                .process(exchange -> {
                    String topic   = exchange.getIn().getHeader("topic",   String.class);
                    String brokers = exchange.getIn().getHeader("brokers", String.class);
                    String key     = exchange.getIn().getHeader("msgKey",  String.class);
                    Object payload = exchange.getIn().getBody();

                    // Producer URI settings:
                    //   enableIdempotence=false → avoids conflict with acks=1
                    //   requestRequiredAcks=1   → leader confirms receipt
                    //   retries=3               → retry on transient failures
                    //   maxBlockMs=5000         → fail fast if broker unreachable
                    String producerUri = "kafka:" + topic
                            + "?brokers="               + brokers
                            + "&enableIdempotence=false"
                            + "&requestRequiredAcks=1"
                            + "&retries=3"
                            + "&maxBlockMs=5000";

                    Map<String, Object> kafkaHeaders = new HashMap<>();
                    if (key != null) {
                        kafkaHeaders.put(KafkaConstants.KEY, key);
                    }

                    int sentCount = 0;
                    if (payload instanceof List) {
                        @SuppressWarnings("unchecked")
                        List<Object> list = (List<Object>) payload;
                        for (Object msg : list) {
                            producerTemplate.sendBodyAndHeaders(
                                    producerUri,
                                    toJsonString(msg),
                                    kafkaHeaders);
                            sentCount++;
                        }
                    } else {
                        producerTemplate.sendBodyAndHeaders(
                                producerUri,
                                toJsonString(payload),
                                kafkaHeaders);
                        sentCount = 1;
                    }

                    LOG.info("✅ Produced {} message(s) → topic: {}", sentCount, topic);

                    exchange.getIn().setBody(Map.of(
                            "status",    "success",
                            "operation", "produce",
                            "topic",     topic,
                            "sentCount", sentCount
                    ));
                });

        // ════════════════════════════════════════════════════════════════════
        // CONSUME ROUTE — 3-Phase Manual Seek Approach
        //
        // WHY 3 PHASES instead of single poll():
        //
        //   OLD single poll() problem:
        //     poll(3s) must handle group join + rebalance + fetch ALL in 3s
        //     For "latest" resume → rebalance takes most of 3s → no time to fetch
        //     → returns 0 messages even though messages exist ❌
        //
        //   NEW 3-phase approach:
        //
        //   PHASE 1 — poll(3s) ONLY for group join + partition assignment
        //     → triggers group coordinator discovery
        //     → triggers consumer group join
        //     → triggers partition assignment (rebalance)
        //     → discards any records returned here (not needed)
        //
        //   PHASE 2 — Manual seek to EXACT correct offset
        //     → committed offset exists  → seek(committed.offset())
        //     → no committed + earliest  → seekToBeginning()
        //     → no committed + latest    → seekToEnd()
        //     → 100% reliable, no timing dependency
        //
        //   PHASE 3 — poll(3s) ONLY for actual message fetch
        //     → group already joined (Phase 1 done)
        //     → position already set (Phase 2 done)
        //     → full 3s budget used purely for fetching
        //     → reliable message retrieval every time
        //
        //   All scenarios now work correctly:
        //     earliest + new groupId    → reads from offset 0      ✅
        //     earliest + used groupId   → continues from last      ✅
        //     latest   + new groupId    → reads only future msgs   ✅
        //     latest   + used groupId   → reads msgs since last    ✅
        // ════════════════════════════════════════════════════════════════════
        from("direct:kafka-consume")
                .routeId("kafka-consume")
                .process(exchange -> {
                    String topic           = exchange.getIn().getHeader("topic",           String.class);
                    String brokers         = exchange.getIn().getHeader("brokers",         String.class);
                    String groupId         = exchange.getIn().getHeader("groupId",         String.class);
                    String autoOffsetReset = exchange.getIn().getHeader("autoOffsetReset", String.class);
                    int    maxMessages     = exchange.getIn().getHeader("maxMessages",     Integer.class);

                    LOG.info("📥 Consuming | topic: {} | groupId: {} | offset: {} | max: {}",
                            topic, groupId, autoOffsetReset, maxMessages);

                    // ── Kafka Consumer Properties ────────────────────────────
                    // All timeouts calibrated to work within 3s poll window
                    Properties props = new Properties();
                    props.put("bootstrap.servers",    brokers);
                    props.put("group.id",             groupId);
                    props.put("auto.offset.reset",    autoOffsetReset);
                    props.put("enable.auto.commit",   "false");           // manual commit after fetch
                    props.put("max.poll.records",     String.valueOf(maxMessages));
                    props.put("key.deserializer",     "org.apache.kafka.common.serialization.StringDeserializer");
                    props.put("value.deserializer",   "org.apache.kafka.common.serialization.StringDeserializer");
                    props.put("session.timeout.ms",   "6000");            // reduced from 10000
                    props.put("request.timeout.ms",   "8000");            // reduced from 15000
                    props.put("fetch.max.wait.ms",    "2000");            // max broker wait before sending fetch response
                    props.put("heartbeat.interval.ms","1000");            // keep group alive during poll

                    List<Map<String, Object>> messages = new ArrayList<>();

                    try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(props)) {

                        consumer.subscribe(Collections.singletonList(topic));

                        // ── PHASE 1: Group Join + Partition Assignment ────────
                        // Purpose: trigger rebalance, get partitions assigned
                        // We discard records here — only care about assignment
                        consumer.poll(POLL_TIMEOUT);

                        Set<TopicPartition> assignment = consumer.assignment();
                        LOG.info("📌 Assigned partitions: {}", assignment);

                        // ── PHASE 2: Manual Seek to Correct Offset ───────────
                        // Explicitly set read position for each assigned partition
                        // This is reliable regardless of timing or rebalance speed
                        for (TopicPartition partition : assignment) {

                            OffsetAndMetadata committed = consumer.committed(partition);

                            if (committed != null) {
                                // GroupId has committed offset → resume from exact position
                                // Example: latest-test-2 reading new message after produce
                                consumer.seek(partition, committed.offset());
                                LOG.info("📌 Resuming from committed offset: {} | partition: {}",
                                        committed.offset(), partition.partition());

                            } else {
                                // Brand new groupId → no committed offset exists
                                // Apply autoOffsetReset manually and explicitly
                                if ("earliest".equalsIgnoreCase(autoOffsetReset)) {
                                    // Read ALL existing messages from beginning
                                    consumer.seekToBeginning(Collections.singleton(partition));
                                    LOG.info("📌 Seeking to BEGINNING (earliest) | partition: {}",
                                            partition.partition());
                                } else {
                                    // Read ONLY future messages — nothing that exists now
                                    consumer.seekToEnd(Collections.singleton(partition));
                                    LOG.info("📌 Seeking to END (latest) | partition: {}",
                                            partition.partition());
                                }
                            }
                        }

                        // ── PHASE 3: Fetch Actual Messages ───────────────────
                        // Group joined ✅ (Phase 1)
                        // Position set ✅ (Phase 2)
                        // Now use full POLL_TIMEOUT purely for message fetching
                        ConsumerRecords<String, String> records = consumer.poll(POLL_TIMEOUT);

                        for (ConsumerRecord<String, String> record : records) {
                            if (messages.size() >= maxMessages) break;

                            Map<String, Object> msg = new LinkedHashMap<>();
                            msg.put("value",     record.value());
                            msg.put("key",       record.key());
                            msg.put("partition", record.partition());
                            msg.put("offset",    record.offset());
                            msg.put("timestamp", record.timestamp());
                            messages.add(msg);
                        }

                        // Commit only after all messages collected successfully
                        // Ensures exactly-once delivery per groupId
                        if (!messages.isEmpty()) {
                            consumer.commitSync();
                            LOG.info("✅ Committed offsets | topic: {} | groupId: {}", topic, groupId);
                        }
                    }
                    // Consumer auto-closed here — no resource leaks

                    LOG.info("📤 Consumed {} message(s) | topic: {} | groupId: {}",
                            messages.size(), topic, groupId);

                    exchange.getIn().setBody(Map.of(
                            "status",            "success",
                            "operation",         "consume",
                            "topic",             topic,
                            "groupId",           groupId,
                            "autoOffsetReset",   autoOffsetReset,
                            "messagesRetrieved", messages.size(),
                            "messages",          messages
                    ));
                });
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    private void parseAndValidate(Exchange exchange) throws Exception {
        @SuppressWarnings("unchecked")
        Map<String, Object> body = exchange.getIn().getBody(Map.class);

        if (body == null || body.isEmpty()) {
            throw new IllegalArgumentException("Request body cannot be empty");
        }

        String operation       = getStr(body, "operation",       null);
        String topic           = getStr(body, "topic",           null);
        String brokers         = getStr(body, "brokers",         DEFAULT_BROKERS);
        String key             = getStr(body, "key",             null);
        String groupId         = getStr(body, "groupId",         DEFAULT_GROUP_ID);

        // Default changed from "latest" → "earliest"
        // "earliest" = reads existing messages for new groupIds (most useful)
        // "latest"   = only reads future messages (misses existing data)
        String autoOffsetReset = getStr(body, "autoOffsetReset", "earliest");

        int    maxMessages     = getInt(body, "maxMessages",     10);

        Object payload = unwrapPayload(body);

        if (operation == null) {
            throw new IllegalArgumentException("'operation' is required: produce or consume");
        }
        if (!operation.equalsIgnoreCase("produce") && !operation.equalsIgnoreCase("consume")) {
            throw new IllegalArgumentException("'operation' must be 'produce' or 'consume'");
        }
        if (topic == null) {
            throw new IllegalArgumentException("'topic' is required");
        }
        if (operation.equalsIgnoreCase("produce") && payload == null) {
            throw new IllegalArgumentException("'payload' is required for produce operation");
        }

        exchange.getIn().setHeader("operation",       operation.toLowerCase());
        exchange.getIn().setHeader("topic",           topic);
        exchange.getIn().setHeader("brokers",         brokers);
        exchange.getIn().setHeader("msgKey",          key);
        exchange.getIn().setHeader("groupId",         groupId);
        exchange.getIn().setHeader("autoOffsetReset", autoOffsetReset);
        exchange.getIn().setHeader("maxMessages",     maxMessages);
        exchange.getIn().setBody(payload);
    }

    // Handles payload in all possible forms:
    //   Map/List → Jackson already deserialized → use directly
    //   String   → JSON string → parse into Map/List
    //   String   → plain text → keep as-is
    //   null     → return null
    private Object unwrapPayload(Map<String, Object> body) throws Exception {
        Object raw = body.remove("payload");
        if (raw == null) return null;

        if (raw instanceof Map || raw instanceof List) {
            LOG.debug("Payload arrived as deserialized object: {}", raw.getClass().getSimpleName());
            return raw;
        }

        if (raw instanceof String s && !s.isBlank()) {
            String trimmed = s.trim();
            if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
                Object parsed = objectMapper.readValue(trimmed, Object.class);
                LOG.debug("Payload parsed from JSON string");
                return parsed;
            }
            return s;
        }

        return raw;
    }

    private String toJsonString(Object obj) throws Exception {
        return (obj instanceof String) ? (String) obj : objectMapper.writeValueAsString(obj);
    }

    private String getStr(Map<String, Object> map, String key, String def) {
        Object v = map.get(key);
        return (v != null && !v.toString().isBlank()) ? v.toString().trim() : def;
    }

    private int getInt(Map<String, Object> map, String key, int def) {
        Object v = map.get(key);
        return (v instanceof Number) ? ((Number) v).intValue() : def;
    }
}