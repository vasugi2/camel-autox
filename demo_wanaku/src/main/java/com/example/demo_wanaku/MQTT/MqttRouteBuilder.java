package com.example.demo_wanaku.MQTT;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.camel.Exchange;
import org.apache.camel.builder.RouteBuilder;
import org.apache.camel.model.rest.RestBindingMode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class MqttRouteBuilder extends RouteBuilder {

    private static final Logger LOG = LoggerFactory.getLogger(MqttRouteBuilder.class);
    private final ObjectMapper objectMapper;

    public MqttRouteBuilder(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public void configure() {

        restConfiguration()
                .component("servlet")
                .contextPath("/api/Autox")
                .bindingMode(RestBindingMode.off);

        rest("/mqtt")
                .post()
                .consumes("application/json")
                .produces("application/json")
                .to("direct:handleMqtt");

        // ── Sub-route: SUBSCRIBE via pollEnrich (isolated to fix ExpressionNode issue) ──
        from("direct:mqttSubscribe")
                .routeId("MqttSubscribeRoute")
                .log("📡 Subscribing to topic: ${exchangeProperty.mqttTopic}")
                .pollEnrich()
                .simple("${exchangeProperty.mqttUri}")
                .timeout(5000)
                .convertBodyTo(String.class)
                .log("✅ MQTT SUBSCRIBE received: ${body}");

        // ── Main route ──
        from("direct:handleMqtt")
                .routeId("MqttDynamicExecutionRoute")
                .log("📥 Processing MQTT request: ${body}")

                .unmarshal().json(org.apache.camel.model.dataformat.JsonLibrary.Jackson)

                .process(exchange -> {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> payload = exchange.getIn().getBody(Map.class);

                    if (payload == null || payload.isEmpty()) {
                        throw new IllegalArgumentException("Payload cannot be null or empty");
                    }

                    String host    = (String) payload.remove("host");
                    Object portObj = payload.remove("port");
                    String clientId = payload.containsKey("clientId")
                            ? (String) payload.remove("clientId")
                            : "camel-client-" + System.currentTimeMillis();

                    if (host == null || host.trim().isEmpty())
                        throw new IllegalArgumentException("Missing required field: host");
                    if (portObj == null)
                        throw new IllegalArgumentException("Missing required field: port");

                    int port = Integer.parseInt(portObj.toString());

                    String operation = (String) payload.remove("object");
                    if (operation == null || operation.trim().isEmpty())
                        throw new IllegalArgumentException("Missing required field 'object' (e.g. PUBLISH, SUBSCRIBE)");

                    String topic = (String) payload.remove("topic");
                    if (topic == null || topic.trim().isEmpty())
                        throw new IllegalArgumentException("Missing required field: topic");

                    int qos = payload.containsKey("qos")
                            ? Integer.parseInt(payload.remove("qos").toString()) : 0;

                    String username = (String) payload.remove("username");
                    String password = (String) payload.remove("password");

                    StringBuilder mqttUri = new StringBuilder();
                    mqttUri.append("paho:")
                            .append(topic)
                            .append("?brokerUrl=tcp://").append(host).append(":").append(port)
                            .append("&clientId=").append(clientId)
                            .append("&qos=").append(qos);

                    if (username != null && !username.isEmpty())
                        mqttUri.append("&userName=").append(username);
                    if (password != null && !password.isEmpty())
                        mqttUri.append("&password=").append(password);

                    LOG.info("MQTT URI: {}", mqttUri);
                    LOG.info("MQTT Operation: {}", operation.toUpperCase());

                    exchange.setProperty("mqttUri",   mqttUri.toString());
                    exchange.setProperty("mqttOp",    operation.toUpperCase());
                    exchange.setProperty("mqttTopic", topic);

                    Object messageBody = payload.remove("message");
                    exchange.getIn().setBody(messageBody != null ? messageBody.toString() : "");
                })

                // ── choice() stays clean — no pollEnrich() inside ──
                .choice()
                .when(exchangeProperty("mqttOp").isEqualTo("PUBLISH"))
                .log("📤 Publishing to topic: ${exchangeProperty.mqttTopic}")
                .toD("${exchangeProperty.mqttUri}")
                .log("✅ MQTT PUBLISH completed")
                .when(exchangeProperty("mqttOp").isEqualTo("SUBSCRIBE"))
                .to("direct:mqttSubscribe")   // ← delegates, keeps chain type-safe
                .otherwise()
                .process(ex -> {
                    throw new IllegalArgumentException(
                            "Unsupported operation: " + ex.getProperty("mqttOp") +
                                    ". Use PUBLISH or SUBSCRIBE.");
                })
                .end()

                // ── Build JSON response ──
                .process(exchange -> {
                    Object result    = exchange.getIn().getBody();
                    String operation = exchange.getProperty("mqttOp", String.class);
                    String topic     = exchange.getProperty("mqttTopic", String.class);

                    String resultStr = result != null
                            ? result.toString()
                            .replace("\\", "\\\\")
                            .replace("\"", "\\\"")
                            .replace("\n", "\\n")
                            .replace("\r", "\\r")
                            .replace("\t", "\\t")
                            : null;

                    String json = String.format(
                            "{\"status\":\"success\",\"operation\":\"%s\",\"topic\":\"%s\",\"result\":%s}",
                            operation,
                            topic,
                            resultStr != null ? "\"" + resultStr + "\"" : "null"
                    );

                    exchange.getIn().setBody(json);
                    exchange.getIn().setHeader(Exchange.CONTENT_TYPE, "application/json");
                })

                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200));
    }
}