//package com.example.demo_wanaku.Gmail;
//
//import com.fasterxml.jackson.databind.ObjectMapper;
//import com.google.api.services.gmail.model.*;
//import com.google.api.services.gmail.model.Thread;
//import jakarta.mail.Session;
//import jakarta.mail.internet.InternetAddress;
//import jakarta.mail.internet.MimeMessage;
//import org.apache.camel.Exchange;
//import org.apache.camel.builder.RouteBuilder;
//import org.apache.camel.model.dataformat.JsonLibrary;
//import org.apache.camel.model.rest.RestBindingMode;
//import org.springframework.stereotype.Component;
//
//import java.io.ByteArrayOutputStream;
//import java.util.*;
//import java.util.stream.Collectors;
//
///**
// * GmailRoute — Camel Google Mail Component
// *
// * ══════════════════════════════════════════════════════════════
// * REST ENDPOINT:
// *   POST /api/Autox/gmail
// *   Content-Type: application/json
// *
// * PAYLOAD CONVENTION (unified across all integrations):
// *
// *   "object"    — identifies the Gmail resource group
// *   "operation" — the specific action to perform
// *
// * Example:
// *   {
// *     "object":    "message",
// *     "operation": "send",
// *     "to":        "someone@example.com",
// *     "subject":   "Hello",
// *     "body":      "Hi there"
// *   }
// *
// * ══════════════════════════════════════════════════════════════
// * Supported object / operation pairs:
// *
// *   message  → send, get, getMany, delete, trash, untrash,
// *               markRead, markUnread, addLabel, removeLabel, reply
// *   draft    → create, get, getMany, delete, send
// *   label    → create, get, getMany, delete
// *   thread   → get, getMany, delete, trash, untrash,
// *               addLabel, removeLabel, reply
// *
// * Headers required upstream (set before calling direct:handleGmail):
// *   clientId, clientSecret, refreshToken, applicationName
// *
// * FIX: All response bodies are now serialized via Jackson ObjectMapper
// *      instead of Camel Simple expression interpolation. This ensures
// *      Map/List objects are rendered as proper JSON (not Java .toString()).
// */
//@Component
//public class GmailRoute extends RouteBuilder {
//
//    private final ObjectMapper objectMapper = new ObjectMapper();
//
//    // ─────────────────────────────────────────────────────────────────────────
//    // URI BUILDER
//    // ─────────────────────────────────────────────────────────────────────────
//
//    private String gmailUri(String apiName, String operation) {
//        return "google-mail://" + apiName + "/" + operation
//                + "?clientId=${header.clientId}"
//                + "&clientSecret=${header.clientSecret}"
//                + "&refreshToken=${header.refreshToken}"
//                + "&applicationName=${header.applicationName}";
//    }
//
//    // ─────────────────────────────────────────────────────────────────────────
//    // RESPONSE HELPERS — build proper JSON via Jackson
//    // ─────────────────────────────────────────────────────────────────────────
//
//    /** Writes {"status":"success","data":<data>} as a JSON string. */
//    private String successData(Object data) throws Exception {
//        Map<String, Object> resp = new LinkedHashMap<>();
//        resp.put("status", "success");
//        resp.put("data", data);
//        return objectMapper.writeValueAsString(resp);
//    }
//
//    /** Writes {"status":"success","message":<msg>} as a JSON string. */
//    private String successMsg(String message) throws Exception {
//        Map<String, Object> resp = new LinkedHashMap<>();
//        resp.put("status", "success");
//        resp.put("message", message);
//        return objectMapper.writeValueAsString(resp);
//    }
//
//    /** Writes {"status":"success","message":<msg>,"data":<data>} as a JSON string. */
//    private String successMsgData(String message, Object data) throws Exception {
//        Map<String, Object> resp = new LinkedHashMap<>();
//        resp.put("status", "success");
//        resp.put("message", message);
//        resp.put("data", data);
//        return objectMapper.writeValueAsString(resp);
//    }
//
//    /** Writes {"status":"error","message":<msg>} as a JSON string. */
//    private String errorMsg(String message) throws Exception {
//        Map<String, Object> resp = new LinkedHashMap<>();
//        resp.put("status", "error");
//        resp.put("message", message);
//        return objectMapper.writeValueAsString(resp);
//    }
//
//    /** Sets exchange body to a JSON string and marks Content-Type. */
//    private void setJsonBody(Exchange exchange, int httpCode, String json) {
//        exchange.getMessage().setBody(json);
//        exchange.getMessage().setHeader(Exchange.HTTP_RESPONSE_CODE, httpCode);
//        exchange.getMessage().setHeader(Exchange.CONTENT_TYPE, "application/json");
//    }
//
//    // ─────────────────────────────────────────────────────────────────────────
//    // ROUTE
//    // ─────────────────────────────────────────────────────────────────────────
//
//    @Override
//    public void configure() {
//
//        // ══════════════════════════════════════════════════════════════════════
//        // REST CONFIGURATION
//        // ══════════════════════════════════════════════════════════════════════
//        restConfiguration()
//                .component("servlet")
//                .contextPath("/api/Autox")
//                .bindingMode(RestBindingMode.off);
//
//        // ══════════════════════════════════════════════════════════════════════
//        // REST ENDPOINT
//        //   POST /api/Autox/gmail
//        // ══════════════════════════════════════════════════════════════════════
//        rest("/gmail")
//                .post()
//                .consumes("application/json")
//                .produces("application/json")
//                .to("direct:handleGmail");
//
//        // ══════════════════════════════════════════════════════════════════════
//        // ERROR HANDLER
//        // ══════════════════════════════════════════════════════════════════════
//        onException(Exception.class)
//                .handled(true)
//                .log("Error in GmailRoute: ${exception.message}")
//                .process(exchange -> {
//                    Exception ex = exchange.getProperty(Exchange.EXCEPTION_CAUGHT, Exception.class);
//                    setJsonBody(exchange, 400, errorMsg(ex != null ? ex.getMessage() : "Unknown error"));
//                });
//
//        // ══════════════════════════════════════════════════════════════════════
//        // MAIN ROUTE
//        // ══════════════════════════════════════════════════════════════════════
//        from("direct:handleGmail")
//                .unmarshal().json(JsonLibrary.Jackson)
//                .log("Gmail → object=${body[object]}, operation=${body[operation]}")
//                .process(this::validateRequest)
//                .choice()
//
//                // ══════════════════════════════════════════════════════════════
//                // object: message
//                // ══════════════════════════════════════════════════════════════
//                .when(simple("${body[object]} == 'message'"))
//                .choice()
//
//                // ── message / send ────────────────────────────────────────────
//                .when(simple("${body[operation]} == 'send'"))
//                .process(exchange -> {
//                    Map<String, Object> p = extractBody(exchange);
//                    exchange.getIn().setHeader("CamelGoogleMail.userId",  "me");
//                    exchange.getIn().setHeader("CamelGoogleMail.content", buildMimeAsGmailMessage(p));
//                })
//                .toD(gmailUri("messages", "send"))
//                .process(exchange -> {
//                    Message sent = exchange.getIn().getBody(Message.class);
//                    Map<String, Object> data = new LinkedHashMap<>();
//                    if (sent != null) {
//                        data.put("id",       nvl(sent.getId()));
//                        data.put("threadId", nvl(sent.getThreadId()));
//                    }
//                    setJsonBody(exchange, 200, successMsgData("Email sent successfully", data));
//                })
//
//                // ── message / get ─────────────────────────────────────────────
//                .when(simple("${body[operation]} == 'get'"))
//                .process(exchange -> {
//                    Map<String, Object> p = extractBody(exchange);
//                    exchange.getIn().setHeader("CamelGoogleMail.userId",  "me");
//                    exchange.getIn().setHeader("CamelGoogleMail.id",      require(p, "id"));
//                    exchange.getIn().setHeader("CamelGoogleMail.format",  safeFormat(p.get("format")));
//                })
//                .toD(gmailUri("messages", "get"))
//                .process(exchange -> {
//                    Object raw = exchange.getIn().getBody();
//                    Map<String, Object> data;
//                    if (raw instanceof Message msg && msg.getPayload() != null) {
//                        data = toMap(msg);
//                    } else {
//                        data = Map.of("error", "Message not found or payload null");
//                    }
//                    setJsonBody(exchange, 200, successData(data));
//                })
//
//                // ── message / getMany ─────────────────────────────────────────
//                .when(simple("${body[operation]} == 'getMany'"))
//                .process(exchange -> {
//                    Map<String, Object> p = extractBody(exchange);
//                    exchange.getIn().setHeader("CamelGoogleMail.userId", "me");
//                    if (p.get("maxResults")       != null) exchange.getIn().setHeader("CamelGoogleMail.maxResults",       p.get("maxResults"));
//                    if (p.get("pageToken")        != null) exchange.getIn().setHeader("CamelGoogleMail.pageToken",        p.get("pageToken"));
//                    if (notBlankStr(p.get("q")))           exchange.getIn().setHeader("CamelGoogleMail.q",                p.get("q"));
//                    if (notBlankStr(p.get("labelIds")))    exchange.getIn().setHeader("CamelGoogleMail.labelIds",         parseOptionalList(p.get("labelIds")));
//                    if (p.get("includeSpamTrash") != null) exchange.getIn().setHeader("CamelGoogleMail.includeSpamTrash", p.get("includeSpamTrash"));
//                })
//                .toD(gmailUri("messages", "list"))
//                .process(exchange -> {
//                    List<Map<String, Object>> messages = fetchFullMessages(exchange);
//                    setJsonBody(exchange, 200, successData(messages));
//                })
//
//                // ── message / delete ──────────────────────────────────────────
//                .when(simple("${body[operation]} == 'delete'"))
//                .process(exchange -> {
//                    Map<String, Object> p = extractBody(exchange);
//                    exchange.getIn().setHeader("CamelGoogleMail.userId", "me");
//                    exchange.getIn().setHeader("CamelGoogleMail.id",     require(p, "id"));
//                })
//                .toD(gmailUri("messages", "delete"))
//                .process(exchange -> setJsonBody(exchange, 200, successMsg("Message permanently deleted")))
//
//                // ── message / trash ───────────────────────────────────────────
//                .when(simple("${body[operation]} == 'trash'"))
//                .process(exchange -> {
//                    Map<String, Object> p = extractBody(exchange);
//                    exchange.getIn().setHeader("CamelGoogleMail.userId", "me");
//                    exchange.getIn().setHeader("CamelGoogleMail.id",     require(p, "id"));
//                })
//                .toD(gmailUri("messages", "trash"))
//                .process(exchange -> setJsonBody(exchange, 200, successMsg("Message moved to trash")))
//
//                // ── message / untrash ─────────────────────────────────────────
//                .when(simple("${body[operation]} == 'untrash'"))
//                .process(exchange -> {
//                    Map<String, Object> p = extractBody(exchange);
//                    exchange.getIn().setHeader("CamelGoogleMail.userId", "me");
//                    exchange.getIn().setHeader("CamelGoogleMail.id",     require(p, "id"));
//                })
//                .toD(gmailUri("messages", "untrash"))
//                .process(exchange -> setJsonBody(exchange, 200, successMsg("Message restored from trash")))
//
//                // ── message / markRead ────────────────────────────────────────
//                .when(simple("${body[operation]} == 'markRead'"))
//                .process(exchange -> {
//                    Map<String, Object> p = extractBody(exchange);
//                    exchange.getIn().setHeader("CamelGoogleMail.userId", "me");
//                    exchange.getIn().setHeader("CamelGoogleMail.id",     require(p, "id"));
//                    ModifyMessageRequest req = new ModifyMessageRequest();
//                    req.setRemoveLabelIds(List.of("UNREAD"));
//                    exchange.getIn().setHeader("CamelGoogleMail.modifyMessageRequest", req);
//                })
//                .toD(gmailUri("messages", "modify"))
//                .process(exchange -> setJsonBody(exchange, 200, successMsg("Message marked as read")))
//
//                // ── message / markUnread ──────────────────────────────────────
//                .when(simple("${body[operation]} == 'markUnread'"))
//                .process(exchange -> {
//                    Map<String, Object> p = extractBody(exchange);
//                    exchange.getIn().setHeader("CamelGoogleMail.userId", "me");
//                    exchange.getIn().setHeader("CamelGoogleMail.id",     require(p, "id"));
//                    ModifyMessageRequest req = new ModifyMessageRequest();
//                    req.setAddLabelIds(List.of("UNREAD"));
//                    exchange.getIn().setHeader("CamelGoogleMail.modifyMessageRequest", req);
//                })
//                .toD(gmailUri("messages", "modify"))
//                .process(exchange -> setJsonBody(exchange, 200, successMsg("Message marked as unread")))
//
//                // ── message / addLabel ────────────────────────────────────────
//                .when(simple("${body[operation]} == 'addLabel'"))
//                .process(exchange -> {
//                    Map<String, Object> p = extractBody(exchange);
//                    exchange.getIn().setHeader("CamelGoogleMail.userId", "me");
//                    exchange.getIn().setHeader("CamelGoogleMail.id",     require(p, "id"));
//                    ModifyMessageRequest req = new ModifyMessageRequest();
//                    req.setAddLabelIds(toStringList(require(p, "labelIds")));
//                    exchange.getIn().setHeader("CamelGoogleMail.modifyMessageRequest", req);
//                })
//                .toD(gmailUri("messages", "modify"))
//                .process(exchange -> setJsonBody(exchange, 200, successMsg("Label(s) added to message")))
//
//                // ── message / removeLabel ─────────────────────────────────────
//                .when(simple("${body[operation]} == 'removeLabel'"))
//                .process(exchange -> {
//                    Map<String, Object> p = extractBody(exchange);
//                    exchange.getIn().setHeader("CamelGoogleMail.userId", "me");
//                    exchange.getIn().setHeader("CamelGoogleMail.id",     require(p, "id"));
//                    ModifyMessageRequest req = new ModifyMessageRequest();
//                    req.setRemoveLabelIds(toStringList(require(p, "labelIds")));
//                    exchange.getIn().setHeader("CamelGoogleMail.modifyMessageRequest", req);
//                })
//                .toD(gmailUri("messages", "modify"))
//                .process(exchange -> setJsonBody(exchange, 200, successMsg("Label(s) removed from message")))
//
//                // ── message / reply ───────────────────────────────────────────
//                .when(simple("${body[operation]} == 'reply'"))
//                .process(exchange -> {
//                    Map<String, Object> p = extractBody(exchange);
//                    require(p, "threadId");
//                    require(p, "inReplyTo");
//                    exchange.getIn().setHeader("CamelGoogleMail.userId",  "me");
//                    exchange.getIn().setHeader("CamelGoogleMail.content", buildMimeAsGmailMessage(p));
//                })
//                .toD(gmailUri("messages", "send"))
//                .process(exchange -> {
//                    Message sent = exchange.getIn().getBody(Message.class);
//                    Map<String, Object> data = new LinkedHashMap<>();
//                    if (sent != null) {
//                        data.put("id",       nvl(sent.getId()));
//                        data.put("threadId", nvl(sent.getThreadId()));
//                    }
//                    setJsonBody(exchange, 200, successMsgData("Reply sent successfully", data));
//                })
//
//                .otherwise()
//                .process(exchange -> setJsonBody(exchange, 400,
//                        errorMsg("message supports: send, get, getMany, delete, trash, untrash, markRead, markUnread, addLabel, removeLabel, reply")))
//                .endChoice()
//
//                // ══════════════════════════════════════════════════════════════
//                // object: draft
//                // ══════════════════════════════════════════════════════════════
//                .when(simple("${body[object]} == 'draft'"))
//                .choice()
//
//                // ── draft / create ────────────────────────────────────────────
//                .when(simple("${body[operation]} == 'create'"))
//                .process(exchange -> {
//                    Map<String, Object> p = extractBody(exchange);
//                    Draft draft = new Draft();
//                    draft.setMessage(buildMimeAsGmailMessage(p));
//                    exchange.getIn().setHeader("CamelGoogleMail.userId",  "me");
//                    exchange.getIn().setHeader("CamelGoogleMail.content", draft);
//                })
//                .toD(gmailUri("drafts", "create"))
//                .process(exchange -> {
//                    Draft draft = exchange.getIn().getBody(Draft.class);
//                    Map<String, Object> data = new LinkedHashMap<>();
//                    if (draft != null) {
//                        data.put("id", nvl(draft.getId()));
//                        if (draft.getMessage() != null) {
//                            data.put("messageId",       nvl(draft.getMessage().getId()));
//                            data.put("messageThreadId", nvl(draft.getMessage().getThreadId()));
//                        }
//                    }
//                    setJsonBody(exchange, 200, successMsgData("Draft created", data));
//                })
//
//                // ── draft / get ───────────────────────────────────────────────
//                .when(simple("${body[operation]} == 'get'"))
//                .process(exchange -> {
//                    Map<String, Object> p = extractBody(exchange);
//                    exchange.getIn().setHeader("CamelGoogleMail.userId", "me");
//                    exchange.getIn().setHeader("CamelGoogleMail.id",     require(p, "id"));
//                    if (notBlankStr(p.get("format")))
//                        exchange.getIn().setHeader("CamelGoogleMail.format", safeFormat(p.get("format")));
//                })
//                .toD(gmailUri("drafts", "get"))
//                .process(exchange -> {
//                    Draft draft = exchange.getIn().getBody(Draft.class);
//                    Map<String, Object> data = new LinkedHashMap<>();
//                    if (draft != null) {
//                        data.put("id", nvl(draft.getId()));
//                        if (draft.getMessage() != null) {
//                            Message msg = draft.getMessage();
//                            data.put("message", msg.getPayload() != null ? toMap(msg) : Map.of("id", nvl(msg.getId())));
//                        }
//                    }
//                    setJsonBody(exchange, 200, successData(data));
//                })
//
//                // ── draft / getMany ───────────────────────────────────────────
//                .when(simple("${body[operation]} == 'getMany'"))
//                .process(exchange -> {
//                    Map<String, Object> p = extractBody(exchange);
//                    exchange.getIn().setHeader("CamelGoogleMail.userId", "me");
//                    if (p.get("maxResults")       != null) exchange.getIn().setHeader("CamelGoogleMail.maxResults",       p.get("maxResults"));
//                    if (p.get("pageToken")        != null) exchange.getIn().setHeader("CamelGoogleMail.pageToken",        p.get("pageToken"));
//                    if (notBlankStr(p.get("q")))           exchange.getIn().setHeader("CamelGoogleMail.q",                p.get("q"));
//                    if (p.get("includeSpamTrash") != null) exchange.getIn().setHeader("CamelGoogleMail.includeSpamTrash", p.get("includeSpamTrash"));
//                })
//                .toD(gmailUri("drafts", "list"))
//                .process(exchange -> {
//                    Object raw = exchange.getIn().getBody();
//                    // ListDraftsResponse or Map depending on Camel version
//                    List<Map<String, Object>> drafts = new ArrayList<>();
//                    if (raw instanceof ListDraftsResponse ldr && ldr.getDrafts() != null) {
//                        for (Draft d : ldr.getDrafts()) {
//                            Map<String, Object> entry = new LinkedHashMap<>();
//                            entry.put("id", nvl(d.getId()));
//                            if (d.getMessage() != null) entry.put("messageId", nvl(d.getMessage().getId()));
//                            drafts.add(entry);
//                        }
//                    }
//                    setJsonBody(exchange, 200, successData(drafts));
//                })
//
//                // ── draft / delete ────────────────────────────────────────────
//                .when(simple("${body[operation]} == 'delete'"))
//                .process(exchange -> {
//                    Map<String, Object> p = extractBody(exchange);
//                    exchange.getIn().setHeader("CamelGoogleMail.userId", "me");
//                    exchange.getIn().setHeader("CamelGoogleMail.id",     require(p, "id"));
//                })
//                .toD(gmailUri("drafts", "delete"))
//                .process(exchange -> setJsonBody(exchange, 200, successMsg("Draft deleted")))
//
//                // ── draft / send ──────────────────────────────────────────────
//                .when(simple("${body[operation]} == 'send'"))
//                .process(exchange -> {
//                    Map<String, Object> p = extractBody(exchange);
//                    exchange.getIn().setHeader("CamelGoogleMail.userId", "me");
//                    Draft draft = new Draft();
//                    draft.setId((String) require(p, "id"));
//                    exchange.getIn().setHeader("CamelGoogleMail.content", draft);
//                })
//                .toD(gmailUri("drafts", "send"))
//                .process(exchange -> {
//                    Message sent = exchange.getIn().getBody(Message.class);
//                    Map<String, Object> data = new LinkedHashMap<>();
//                    if (sent != null) {
//                        data.put("id",       nvl(sent.getId()));
//                        data.put("threadId", nvl(sent.getThreadId()));
//                    }
//                    setJsonBody(exchange, 200, successMsgData("Draft sent", data));
//                })
//
//                .otherwise()
//                .process(exchange -> setJsonBody(exchange, 400,
//                        errorMsg("draft supports: create, get, getMany, delete, send")))
//                .endChoice()
//
//                // ══════════════════════════════════════════════════════════════
//                // object: label
//                // ══════════════════════════════════════════════════════════════
//                .when(simple("${body[object]} == 'label'"))
//                .choice()
//
//                // ── label / create ────────────────────────────────────────────
//                .when(simple("${body[operation]} == 'create'"))
//                .process(exchange -> {
//                    Map<String, Object> p = extractBody(exchange);
//                    exchange.getIn().setHeader("CamelGoogleMail.userId", "me");
//                    Label label = new Label();
//                    label.setName((String) require(p, "name"));
//                    if (notBlankStr(p.get("messageListVisibility")))
//                        label.setMessageListVisibility((String) p.get("messageListVisibility"));
//                    if (notBlankStr(p.get("labelListVisibility")))
//                        label.setLabelListVisibility((String) p.get("labelListVisibility"));
//                    exchange.getIn().setHeader("CamelGoogleMail.content", label);
//                })
//                .toD(gmailUri("labels", "create"))
//                .process(exchange -> {
//                    Label label = exchange.getIn().getBody(Label.class);
//                    Map<String, Object> data = new LinkedHashMap<>();
//                    if (label != null) {
//                        data.put("id",   nvl(label.getId()));
//                        data.put("name", nvl(label.getName()));
//                        data.put("type", nvl(label.getType()));
//                    }
//                    setJsonBody(exchange, 200, successMsgData("Label created", data));
//                })
//
//                // ── label / get ───────────────────────────────────────────────
//                .when(simple("${body[operation]} == 'get'"))
//                .process(exchange -> {
//                    Map<String, Object> p = extractBody(exchange);
//                    exchange.getIn().setHeader("CamelGoogleMail.userId", "me");
//                    exchange.getIn().setHeader("CamelGoogleMail.id",     require(p, "id"));
//                })
//                .toD(gmailUri("labels", "get"))
//                .process(exchange -> {
//                    Label label = exchange.getIn().getBody(Label.class);
//                    Map<String, Object> data = new LinkedHashMap<>();
//                    if (label != null) {
//                        data.put("id",                    nvl(label.getId()));
//                        data.put("name",                  nvl(label.getName()));
//                        data.put("type",                  nvl(label.getType()));
//                        data.put("messageListVisibility", nvl(label.getMessageListVisibility()));
//                        data.put("labelListVisibility",   nvl(label.getLabelListVisibility()));
//                    }
//                    setJsonBody(exchange, 200, successData(data));
//                })
//
//                // ── label / getMany ───────────────────────────────────────────
//                .when(simple("${body[operation]} == 'getMany'"))
//                .process(exchange -> exchange.getIn().setHeader("CamelGoogleMail.userId", "me"))
//                .toD(gmailUri("labels", "list"))
//                .process(exchange -> {
//                    Object raw = exchange.getIn().getBody();
//                    List<Map<String, Object>> labels = new ArrayList<>();
//                    if (raw instanceof ListLabelsResponse llr && llr.getLabels() != null) {
//                        for (Label l : llr.getLabels()) {
//                            Map<String, Object> entry = new LinkedHashMap<>();
//                            entry.put("id",   nvl(l.getId()));
//                            entry.put("name", nvl(l.getName()));
//                            entry.put("type", nvl(l.getType()));
//                            labels.add(entry);
//                        }
//                    }
//                    setJsonBody(exchange, 200, successData(labels));
//                })
//
//                // ── label / delete ────────────────────────────────────────────
//                .when(simple("${body[operation]} == 'delete'"))
//                .process(exchange -> {
//                    Map<String, Object> p = extractBody(exchange);
//                    exchange.getIn().setHeader("CamelGoogleMail.userId", "me");
//                    exchange.getIn().setHeader("CamelGoogleMail.id",     require(p, "id"));
//                })
//                .toD(gmailUri("labels", "delete"))
//                .process(exchange -> setJsonBody(exchange, 200, successMsg("Label deleted")))
//
//                .otherwise()
//                .process(exchange -> setJsonBody(exchange, 400,
//                        errorMsg("label supports: create, get, getMany, delete")))
//                .endChoice()
//
//                // ══════════════════════════════════════════════════════════════
//                // object: thread
//                // ══════════════════════════════════════════════════════════════
//                .when(simple("${body[object]} == 'thread'"))
//                .choice()
//
//                // ── thread / get ──────────────────────────────────────────────
//                .when(simple("${body[operation]} == 'get'"))
//                .process(exchange -> {
//                    Map<String, Object> p = extractBody(exchange);
//                    exchange.getIn().setHeader("CamelGoogleMail.userId",  "me");
//                    exchange.getIn().setHeader("CamelGoogleMail.id",      require(p, "id"));
//                    exchange.getIn().setHeader("CamelGoogleMail.format",  safeFormat(p.get("format")));
//                    if (p.get("metadataHeaders") != null)
//                        exchange.getIn().setHeader("CamelGoogleMail.metadataHeaders", p.get("metadataHeaders"));
//                })
//                .toD(gmailUri("threads", "get"))
//                .process(exchange -> {
//                    Thread thread = exchange.getIn().getBody(Thread.class);
//                    Map<String, Object> data = new LinkedHashMap<>();
//                    if (thread != null) {
//                        data.put("id",       nvl(thread.getId()));
//                        data.put("snippet",  nvl(thread.getSnippet()));
//                        data.put("historyId", thread.getHistoryId() != null ? thread.getHistoryId().toString() : "");
//                        if (thread.getMessages() != null) {
//                            List<Map<String, Object>> msgs = new ArrayList<>();
//                            for (Message m : thread.getMessages()) {
//                                msgs.add(m.getPayload() != null ? toMap(m) : Map.of("id", nvl(m.getId())));
//                            }
//                            data.put("messages", msgs);
//                        }
//                    }
//                    setJsonBody(exchange, 200, successData(data));
//                })
//
//                // ── thread / getMany ──────────────────────────────────────────
//                .when(simple("${body[operation]} == 'getMany'"))
//                .process(exchange -> {
//                    Map<String, Object> p = extractBody(exchange);
//                    exchange.getIn().setHeader("CamelGoogleMail.userId", "me");
//                    if (p.get("maxResults")       != null) exchange.getIn().setHeader("CamelGoogleMail.maxResults",       p.get("maxResults"));
//                    if (p.get("pageToken")        != null) exchange.getIn().setHeader("CamelGoogleMail.pageToken",        p.get("pageToken"));
//                    if (notBlankStr(p.get("q")))           exchange.getIn().setHeader("CamelGoogleMail.q",                p.get("q"));
//                    if (notBlankStr(p.get("labelIds")))    exchange.getIn().setHeader("CamelGoogleMail.labelIds",         parseOptionalList(p.get("labelIds")));
//                    if (p.get("includeSpamTrash") != null) exchange.getIn().setHeader("CamelGoogleMail.includeSpamTrash", p.get("includeSpamTrash"));
//                })
//                .toD(gmailUri("threads", "list"))
//                .process(exchange -> {
//                    Object raw = exchange.getIn().getBody();
//                    List<Map<String, Object>> threads = new ArrayList<>();
//                    if (raw instanceof ListThreadsResponse ltr && ltr.getThreads() != null) {
//                        for (Thread t : ltr.getThreads()) {
//                            Map<String, Object> entry = new LinkedHashMap<>();
//                            entry.put("id",      nvl(t.getId()));
//                            entry.put("snippet", nvl(t.getSnippet()));
//                            threads.add(entry);
//                        }
//                    }
//                    setJsonBody(exchange, 200, successData(threads));
//                })
//
//                // ── thread / delete ───────────────────────────────────────────
//                .when(simple("${body[operation]} == 'delete'"))
//                .process(exchange -> {
//                    Map<String, Object> p = extractBody(exchange);
//                    exchange.getIn().setHeader("CamelGoogleMail.userId", "me");
//                    exchange.getIn().setHeader("CamelGoogleMail.id",     require(p, "id"));
//                })
//                .toD(gmailUri("threads", "delete"))
//                .process(exchange -> setJsonBody(exchange, 200, successMsg("Thread permanently deleted")))
//
//                // ── thread / trash ────────────────────────────────────────────
//                .when(simple("${body[operation]} == 'trash'"))
//                .process(exchange -> {
//                    Map<String, Object> p = extractBody(exchange);
//                    exchange.getIn().setHeader("CamelGoogleMail.userId", "me");
//                    exchange.getIn().setHeader("CamelGoogleMail.id",     require(p, "id"));
//                })
//                .toD(gmailUri("threads", "trash"))
//                .process(exchange -> setJsonBody(exchange, 200, successMsg("Thread moved to trash")))
//
//                // ── thread / untrash ──────────────────────────────────────────
//                .when(simple("${body[operation]} == 'untrash'"))
//                .process(exchange -> {
//                    Map<String, Object> p = extractBody(exchange);
//                    exchange.getIn().setHeader("CamelGoogleMail.userId", "me");
//                    exchange.getIn().setHeader("CamelGoogleMail.id",     require(p, "id"));
//                })
//                .toD(gmailUri("threads", "untrash"))
//                .process(exchange -> setJsonBody(exchange, 200, successMsg("Thread restored from trash")))
//
//                // ── thread / addLabel ─────────────────────────────────────────
//                .when(simple("${body[operation]} == 'addLabel'"))
//                .process(exchange -> {
//                    Map<String, Object> p = extractBody(exchange);
//                    exchange.getIn().setHeader("CamelGoogleMail.userId", "me");
//                    exchange.getIn().setHeader("CamelGoogleMail.id",     require(p, "id"));
//                    ModifyThreadRequest req = new ModifyThreadRequest();
//                    req.setAddLabelIds(toStringList(require(p, "labelIds")));
//                    exchange.getIn().setHeader("CamelGoogleMail.content", req);
//                })
//                .toD(gmailUri("threads", "modify"))
//                .process(exchange -> setJsonBody(exchange, 200, successMsg("Label(s) added to thread")))
//
//                // ── thread / removeLabel ──────────────────────────────────────
//                .when(simple("${body[operation]} == 'removeLabel'"))
//                .process(exchange -> {
//                    Map<String, Object> p = extractBody(exchange);
//                    exchange.getIn().setHeader("CamelGoogleMail.userId", "me");
//                    exchange.getIn().setHeader("CamelGoogleMail.id",     require(p, "id"));
//                    ModifyThreadRequest req = new ModifyThreadRequest();
//                    req.setRemoveLabelIds(toStringList(require(p, "labelIds")));
//                    exchange.getIn().setHeader("CamelGoogleMail.content", req);
//                })
//                .toD(gmailUri("threads", "modify"))
//                .process(exchange -> setJsonBody(exchange, 200, successMsg("Label(s) removed from thread")))
//
//                // ── thread / reply ────────────────────────────────────────────
//                .when(simple("${body[operation]} == 'reply'"))
//                .process(exchange -> {
//                    Map<String, Object> p = extractBody(exchange);
//                    require(p, "threadId");
//                    require(p, "inReplyTo");
//                    exchange.getIn().setHeader("CamelGoogleMail.userId",  "me");
//                    exchange.getIn().setHeader("CamelGoogleMail.content", buildMimeAsGmailMessage(p));
//                })
//                .toD(gmailUri("messages", "send"))
//                .process(exchange -> {
//                    Message sent = exchange.getIn().getBody(Message.class);
//                    Map<String, Object> data = new LinkedHashMap<>();
//                    if (sent != null) {
//                        data.put("id",       nvl(sent.getId()));
//                        data.put("threadId", nvl(sent.getThreadId()));
//                    }
//                    setJsonBody(exchange, 200, successMsgData("Thread reply sent successfully", data));
//                })
//
//                .otherwise()
//                .process(exchange -> setJsonBody(exchange, 400,
//                        errorMsg("thread supports: get, getMany, delete, trash, untrash, addLabel, removeLabel, reply")))
//                .endChoice()
//
//                // ── Unknown object ────────────────────────────────────────────
//                .otherwise()
//                .process(exchange -> setJsonBody(exchange, 400,
//                        errorMsg("Unknown object '" + extractBody(exchange).get("object")
//                                + "'. Supported: message, draft, label, thread")))
//                .end();
//    }
//
//    // ─────────────────────────────────────────────────────────────────────────
//    // PROCESSORS
//    // ─────────────────────────────────────────────────────────────────────────
//
//    private void validateRequest(Exchange exchange) {
//        Map<String, Object> p = extractBody(exchange);
//        if (p.get("object") == null || p.get("object").toString().isBlank())
//            throw new IllegalArgumentException("Missing required field: 'object'. Supported: message, draft, label, thread");
//        if (p.get("operation") == null || p.get("operation").toString().isBlank())
//            throw new IllegalArgumentException("Missing required field: 'operation'");
//    }
//
//    /**
//     * Fetches full message details for each item returned by messages/list.
//     * Returns a List<Map> ready to be serialized by Jackson.
//     */
//    @SuppressWarnings("unchecked")
//    private List<Map<String, Object>> fetchFullMessages(Exchange exchange) {
//        Object raw = exchange.getIn().getBody();
//        List<Map<String, String>> messageMetas = null;
//
//        if (raw instanceof ListMessagesResponse lmr) {
//            if (lmr.getMessages() != null) {
//                messageMetas = lmr.getMessages().stream()
//                        .map(m -> Map.of("id", nvl(m.getId()), "threadId", nvl(m.getThreadId())))
//                        .collect(Collectors.toList());
//            }
//        } else if (raw instanceof Map<?, ?> mapRaw) {
//            messageMetas = (List<Map<String, String>>) ((Map<?, ?>) mapRaw).get("messages");
//        }
//
//        if (messageMetas == null || messageMetas.isEmpty()) {
//            return Collections.emptyList();
//        }
//
//        String clientId        = exchange.getIn().getHeader("clientId",        String.class);
//        String clientSecret    = exchange.getIn().getHeader("clientSecret",    String.class);
//        String refreshToken    = exchange.getIn().getHeader("refreshToken",    String.class);
//        String applicationName = exchange.getIn().getHeader("applicationName", String.class);
//
//        List<Map<String, Object>> result = new ArrayList<>();
//
//        for (Map<String, String> meta : messageMetas) {
//            try {
//                String uri = "google-mail://messages/get"
//                        + "?clientId="        + clientId
//                        + "&clientSecret="    + clientSecret
//                        + "&refreshToken="    + refreshToken
//                        + "&applicationName=" + (applicationName != null ? applicationName : "");
//
//                Exchange res = exchange.getContext().createProducerTemplate().request(uri, ex -> {
//                    ex.getIn().setHeader("CamelGoogleMail.userId", "me");
//                    ex.getIn().setHeader("CamelGoogleMail.id",     meta.get("id"));
//                    ex.getIn().setHeader("CamelGoogleMail.format", "full");
//                });
//
//                Object body = res.getMessage().getBody();
//                Message full = null;
//                if (body instanceof Message m) {
//                    full = m;
//                } else if (body instanceof Map) {
//                    full = deserializeFromMap((Map<String, Object>) body);
//                }
//
//                result.add((full != null && full.getPayload() != null)
//                        ? toMap(full)
//                        : Map.of("id", nvl(meta.get("id")), "error", "Payload null"));
//
//            } catch (Exception e) {
//                result.add(Map.of("id", nvl(meta.get("id")), "error", e.getMessage() != null ? e.getMessage() : "Unknown error"));
//            }
//        }
//        return result;
//    }
//
//    // ─────────────────────────────────────────────────────────────────────────
//    // HELPERS
//    // ─────────────────────────────────────────────────────────────────────────
//
//    @SuppressWarnings("unchecked")
//    private Map<String, Object> extractBody(Exchange exchange) {
//        return exchange.getIn().getBody(Map.class);
//    }
//
//    private Object require(Map<String, Object> map, String key) {
//        Object v = map.get(key);
//        if (v == null || v.toString().isBlank())
//            throw new IllegalArgumentException("Missing required field: '" + key + "'");
//        return v;
//    }
//
//    /**
//     * Handles all forms cc/bcc/labelIds may arrive in:
//     *   - null or empty string  → returns null
//     *   - List<String>          → returns as-is
//     *   - JSON array string     → parses and returns list
//     *   - comma-separated string → splits and returns list
//     */
//    @SuppressWarnings("unchecked")
//    private List<String> parseOptionalList(Object value) {
//        if (value == null) return null;
//        String s = value.toString().trim();
//        if (s.isBlank() || s.equals("null") || s.equals("[]")) return null;
//        if (value instanceof List) return (List<String>) value;
//        return Arrays.stream(s.replaceAll("[\\[\\]\"]", "").split(","))
//                .map(String::trim)
//                .filter(v -> !v.isBlank())
//                .collect(Collectors.toList());
//    }
//
//    @SuppressWarnings("unchecked")
//    private List<String> toStringList(Object value) {
//        if (value instanceof List) return (List<String>) value;
//        if (value == null) return Collections.emptyList();
//        String s = value.toString().trim();
//        if (s.isBlank() || s.equals("null") || s.equals("[]")) return Collections.emptyList();
//        return Arrays.stream(s.replaceAll("[\\[\\]\"]", "").split(","))
//                .map(String::trim)
//                .filter(v -> !v.isBlank())
//                .collect(Collectors.toList());
//    }
//
//    /**
//     * Builds a MIME Gmail message from the request payload.
//     * cc/bcc are parsed via parseOptionalList so empty strings don't cause exceptions.
//     */
//    private Message buildMimeAsGmailMessage(Map<String, Object> p) throws Exception {
//        String from      = (String) p.get("from");
//        String to        = (String) p.get("to");
//        String subject   = (String) p.get("subject");
//        String body      = (String) p.get("body");
//        String threadId  = (String) p.get("threadId");
//        String inReplyTo = (String) p.get("inReplyTo");
//
//        List<String> cc  = parseOptionalList(p.get("cc"));
//        List<String> bcc = parseOptionalList(p.get("bcc"));
//
//        MimeMessage mime = new MimeMessage(Session.getInstance(new Properties()));
//        mime.setFrom(new InternetAddress(notBlank(from) ? from : "me"));
//        if (notBlank(to))      mime.addRecipient(jakarta.mail.Message.RecipientType.TO,  new InternetAddress(to));
//        if (cc  != null) for (String c : cc)  if (notBlank(c)) mime.addRecipient(jakarta.mail.Message.RecipientType.CC,  new InternetAddress(c));
//        if (bcc != null) for (String b : bcc) if (notBlank(b)) mime.addRecipient(jakarta.mail.Message.RecipientType.BCC, new InternetAddress(b));
//        if (notBlank(subject))   mime.setSubject(subject);
//        if (notBlank(body))      mime.setText(body);
//        if (notBlank(inReplyTo)) mime.setHeader("In-Reply-To", inReplyTo);
//
//        ByteArrayOutputStream buf = new ByteArrayOutputStream();
//        mime.writeTo(buf);
//        String encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(buf.toByteArray());
//        buf.close();
//
//        Message gmailMsg = new Message();
//        gmailMsg.setRaw(encoded);
//        if (notBlank(threadId)) gmailMsg.setThreadId(threadId);
//        return gmailMsg;
//    }
//
//    /** Converts a Gmail Message to a plain Map for Jackson serialization. */
//    private Map<String, Object> toMap(Message msg) {
//        Map<String, Object> map = new LinkedHashMap<>();
//        map.put("id",       nvl(msg.getId()));
//        map.put("threadId", nvl(msg.getThreadId()));
//        map.put("from",     header(msg, "From"));
//        map.put("to",       header(msg, "To"));
//        map.put("subject",  header(msg, "Subject"));
//        map.put("date",     header(msg, "Date"));
//        map.put("body",     plainText(msg));
//        return map;
//    }
//
//    private String header(Message msg, String name) {
//        if (msg.getPayload() == null || msg.getPayload().getHeaders() == null) return "";
//        return msg.getPayload().getHeaders().stream()
//                .filter(h -> h != null && name.equalsIgnoreCase(h.getName()))
//                .map(MessagePartHeader::getValue)
//                .findFirst().orElse("");
//    }
//
//    private String plainText(Message msg) {
//        try {
//            if (msg.getPayload() == null) return "";
//            if ("text/plain".equalsIgnoreCase(msg.getPayload().getMimeType())
//                    && msg.getPayload().getBody() != null
//                    && msg.getPayload().getBody().getData() != null)
//                return new String(Base64.getUrlDecoder().decode(msg.getPayload().getBody().getData()));
//            if (msg.getPayload().getParts() != null)
//                for (var part : msg.getPayload().getParts())
//                    if ("text/plain".equalsIgnoreCase(part.getMimeType())
//                            && part.getBody() != null && part.getBody().getData() != null)
//                        return new String(Base64.getUrlDecoder().decode(part.getBody().getData()));
//        } catch (Exception e) {
//            return "(decode error: " + e.getMessage() + ")";
//        }
//        return "";
//    }
//
//    private boolean notBlankStr(Object o) {
//        return o != null && !o.toString().isBlank() && !o.toString().equals("null");
//    }
//
//    private boolean notBlank(String s) { return s != null && !s.isBlank(); }
//    private String  nvl(String s)      { return s != null ? s : ""; }
//
//    /**
//     * Safely resolves the Gmail message/thread format parameter.
//     * p.getOrDefault("format", "full") is WRONG — it returns "" when the key
//     * exists with an empty value, which causes a 400 Bad Request from the Gmail API.
//     * This method always falls back to "full" when the value is null or blank.
//     * Valid values: full, metadata, minimal, raw
//     */
//    private String safeFormat(Object raw) {
//        if (raw == null) return "full";
//        String s = raw.toString().trim();
//        return s.isBlank() ? "full" : s;
//    }
//
//    @SuppressWarnings("unchecked")
//    private Message deserializeFromMap(Map<String, Object> raw) {
//        Message msg = new Message();
//        msg.setId((String) raw.get("id"));
//        msg.setThreadId((String) raw.get("threadId"));
//        Map<String, Object> pm = (Map<String, Object>) raw.get("payload");
//        if (pm == null) return msg;
//        var payload = new com.google.api.services.gmail.model.MessagePart();
//        payload.setMimeType((String) pm.get("mimeType"));
//        List<Map<String, String>> hl = (List<Map<String, String>>) pm.get("headers");
//        if (hl != null) {
//            List<MessagePartHeader> headers = new ArrayList<>();
//            for (var h : hl) {
//                var hdr = new MessagePartHeader();
//                hdr.setName(h.get("name"));
//                hdr.setValue(h.get("value"));
//                headers.add(hdr);
//            }
//            payload.setHeaders(headers);
//        }
//        List<Map<String, Object>> parts = (List<Map<String, Object>>) pm.get("parts");
//        if (parts != null) {
//            List<com.google.api.services.gmail.model.MessagePart> pl = new ArrayList<>();
//            for (var p : parts) {
//                var part = new com.google.api.services.gmail.model.MessagePart();
//                part.setMimeType((String) p.get("mimeType"));
//                Map<String, String> b = (Map<String, String>) p.get("body");
//                if (b != null) {
//                    var bp = new com.google.api.services.gmail.model.MessagePartBody();
//                    bp.setData(b.get("data"));
//                    part.setBody(bp);
//                }
//                pl.add(part);
//            }
//            payload.setParts(pl);
//        }
//        Map<String, String> bm = (Map<String, String>) pm.get("body");
//        if (bm != null) {
//            var bp = new com.google.api.services.gmail.model.MessagePartBody();
//            bp.setData(bm.get("data"));
//            payload.setBody(bp);
//        }
//        msg.setPayload(payload);
//        return msg;
//    }
//}







package com.example.demo_wanaku.Gmail;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.api.services.gmail.model.*;
import com.google.api.services.gmail.model.Thread;
import jakarta.mail.Session;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import org.apache.camel.Exchange;
import org.apache.camel.builder.RouteBuilder;
import org.apache.camel.model.dataformat.JsonLibrary;
import org.apache.camel.model.rest.RestBindingMode;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.util.*;
import java.util.stream.Collectors;

/**
 * GmailRoute — Camel Google Mail Component
 *
 * ══════════════════════════════════════════════════════════════
 * REST ENDPOINT:
 *   POST /api/Autox/gmail
 *   Content-Type: application/json
 *
 * PAYLOAD CONVENTION (unified across all integrations):
 *
 *   "object"    — identifies the Gmail resource group
 *   "operation" — the specific action to perform
 *
 * Example:
 *   {
 *     "object":    "message",
 *     "operation": "send",
 *     "to":        "someone@example.com",
 *     "subject":   "Hello",
 *     "body":      "Hi there"
 *   }
 *
 * ══════════════════════════════════════════════════════════════
 * Supported object / operation pairs:
 *
 *   message  → send, get, getMany, delete, trash, untrash,
 *               markRead, markUnread, addLabel, removeLabel, reply
 *   draft    → create, get, getMany, delete, send
 *   label    → create, get, getMany, delete
 *   thread   → get, getMany, delete, trash, untrash,
 *               addLabel, removeLabel, reply
 *
 * Headers required upstream (set before calling direct:handleGmail):
 *   clientId, clientSecret, refreshToken, applicationName
 *
 * FIX: All response bodies are now serialized via Jackson ObjectMapper
 *      instead of Camel Simple expression interpolation. This ensures
 *      Map/List objects are rendered as proper JSON (not Java .toString()).
 */
@Component
public class GmailRoute extends RouteBuilder {

    private final ObjectMapper objectMapper = new ObjectMapper();

    // ─────────────────────────────────────────────────────────────────────────
    // URI BUILDER
    // ─────────────────────────────────────────────────────────────────────────

    private String gmailUri(String apiName, String operation) {
        return "google-mail://" + apiName + "/" + operation
                + "?clientId=${header.clientId}"
                + "&clientSecret=${header.clientSecret}"
                + "&refreshToken=${header.refreshToken}"
                + "&applicationName=${header.applicationName}";
    }

    // ─────────────────────────────────────────────────────────────────────────
    // RESPONSE HELPERS — build proper JSON via Jackson
    // ─────────────────────────────────────────────────────────────────────────

    /** Writes {"status":"success","data":<data>} as a JSON string. */
    private String successData(Object data) throws Exception {
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("status", "success");
        resp.put("data", data);
        return objectMapper.writeValueAsString(resp);
    }

    /** Writes {"status":"success","message":<msg>} as a JSON string. */
    private String successMsg(String message) throws Exception {
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("status", "success");
        resp.put("message", message);
        return objectMapper.writeValueAsString(resp);
    }

    /** Writes {"status":"success","message":<msg>,"data":<data>} as a JSON string. */
    private String successMsgData(String message, Object data) throws Exception {
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("status", "success");
        resp.put("message", message);
        resp.put("data", data);
        return objectMapper.writeValueAsString(resp);
    }

    /** Writes {"status":"error","message":<msg>} as a JSON string. */
    private String errorMsg(String message) throws Exception {
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("status", "error");
        resp.put("message", message);
        return objectMapper.writeValueAsString(resp);
    }

    /** Sets exchange body to a JSON string and marks Content-Type. */
    private void setJsonBody(Exchange exchange, int httpCode, String json) {
        exchange.getMessage().setBody(json);
        exchange.getMessage().setHeader(Exchange.HTTP_RESPONSE_CODE, httpCode);
        exchange.getMessage().setHeader(Exchange.CONTENT_TYPE, "application/json");
    }

    // ─────────────────────────────────────────────────────────────────────────
    // ROUTE
    // ─────────────────────────────────────────────────────────────────────────

    @Override
    public void configure() {

        // ══════════════════════════════════════════════════════════════════════
        // REST CONFIGURATION
        // ══════════════════════════════════════════════════════════════════════
        restConfiguration()
                .component("servlet")
                .contextPath("/api/Autox")
                .bindingMode(RestBindingMode.off);

        // ══════════════════════════════════════════════════════════════════════
        // REST ENDPOINT
        //   POST /api/Autox/gmail
        // ══════════════════════════════════════════════════════════════════════
        rest("/gmail")
                .post()
                .consumes("application/json")
                .produces("application/json")
                .to("direct:handleGmail");

        // ══════════════════════════════════════════════════════════════════════
        // ERROR HANDLER
        // ══════════════════════════════════════════════════════════════════════
        onException(Exception.class)
                .handled(true)
                .log("Error in GmailRoute: ${exception.message}")
                .process(exchange -> {
                    Exception ex = exchange.getProperty(Exchange.EXCEPTION_CAUGHT, Exception.class);
                    setJsonBody(exchange, 400, errorMsg(ex != null ? ex.getMessage() : "Unknown error"));
                });

        // ══════════════════════════════════════════════════════════════════════
        // MAIN ROUTE
        // ══════════════════════════════════════════════════════════════════════
        from("direct:handleGmail")
                .unmarshal().json(JsonLibrary.Jackson)
                .log("Gmail → object=${body[object]}, operation=${body[operation]}")
                .process(this::validateRequest)
                .choice()

                // ══════════════════════════════════════════════════════════════
                // object: message
                // ══════════════════════════════════════════════════════════════
                .when(simple("${body[object]} == 'message'"))
                .choice()

                // ── message / send ────────────────────────────────────────────
                .when(simple("${body[operation]} == 'send'"))
                .process(exchange -> {
                    Map<String, Object> p = extractBody(exchange);
                    exchange.getIn().setHeader("CamelGoogleMail.userId",  "me");
                    exchange.getIn().setHeader("CamelGoogleMail.content", buildMimeAsGmailMessage(p));
                })
                .toD(gmailUri("messages", "send"))
                .process(exchange -> {
                    Message sent = exchange.getIn().getBody(Message.class);
                    Map<String, Object> data = new LinkedHashMap<>();
                    if (sent != null) {
                        data.put("id",       nvl(sent.getId()));
                        data.put("threadId", nvl(sent.getThreadId()));
                    }
                    setJsonBody(exchange, 200, successMsgData("Email sent successfully", data));
                })

                // ── message / get ─────────────────────────────────────────────
                .when(simple("${body[operation]} == 'get'"))
                .process(exchange -> {
                    Map<String, Object> p = extractBody(exchange);
                    exchange.getIn().setHeader("CamelGoogleMail.userId",  "me");
                    exchange.getIn().setHeader("CamelGoogleMail.id",      require(p, "id"));
                    exchange.getIn().setHeader("CamelGoogleMail.format",  safeFormat(p.get("format")));
                })
                .toD(gmailUri("messages", "get"))
                .process(exchange -> {
                    Object raw = exchange.getIn().getBody();
                    Map<String, Object> data;
                    if (raw instanceof Message msg && msg.getPayload() != null) {
                        data = toMap(msg);
                    } else {
                        data = Map.of("error", "Message not found or payload null");
                    }
                    setJsonBody(exchange, 200, successData(data));
                })

                // ── message / getMany ─────────────────────────────────────────
                .when(simple("${body[operation]} == 'getMany'"))
                .process(exchange -> {
                    Map<String, Object> p = extractBody(exchange);
                    exchange.getIn().setHeader("CamelGoogleMail.userId", "me");
                    if (p.get("maxResults")       != null) exchange.getIn().setHeader("CamelGoogleMail.maxResults",       p.get("maxResults"));
                    if (p.get("pageToken")        != null) exchange.getIn().setHeader("CamelGoogleMail.pageToken",        p.get("pageToken"));
                    if (notBlankStr(p.get("q")))           exchange.getIn().setHeader("CamelGoogleMail.q",                p.get("q"));
                    if (notBlankStr(p.get("labelIds")))    exchange.getIn().setHeader("CamelGoogleMail.labelIds",         parseOptionalList(p.get("labelIds")));
                    if (p.get("includeSpamTrash") != null) exchange.getIn().setHeader("CamelGoogleMail.includeSpamTrash", p.get("includeSpamTrash"));
                })
                .toD(gmailUri("messages", "list"))
                .process(exchange -> {
                    List<Map<String, Object>> messages = fetchFullMessages(exchange);
                    setJsonBody(exchange, 200, successData(messages));
                })

                // ── message / delete ──────────────────────────────────────────
                .when(simple("${body[operation]} == 'delete'"))
                .process(exchange -> {
                    Map<String, Object> p = extractBody(exchange);
                    exchange.getIn().setHeader("CamelGoogleMail.userId", "me");
                    exchange.getIn().setHeader("CamelGoogleMail.id",     require(p, "id"));
                })
                .toD(gmailUri("messages", "delete"))
                .process(exchange -> setJsonBody(exchange, 200, successMsg("Message permanently deleted")))

                // ── message / trash ───────────────────────────────────────────
                .when(simple("${body[operation]} == 'trash'"))
                .process(exchange -> {
                    Map<String, Object> p = extractBody(exchange);
                    exchange.getIn().setHeader("CamelGoogleMail.userId", "me");
                    exchange.getIn().setHeader("CamelGoogleMail.id",     require(p, "id"));
                })
                .toD(gmailUri("messages", "trash"))
                .process(exchange -> setJsonBody(exchange, 200, successMsg("Message moved to trash")))

                // ── message / untrash ─────────────────────────────────────────
                .when(simple("${body[operation]} == 'untrash'"))
                .process(exchange -> {
                    Map<String, Object> p = extractBody(exchange);
                    exchange.getIn().setHeader("CamelGoogleMail.userId", "me");
                    exchange.getIn().setHeader("CamelGoogleMail.id",     require(p, "id"));
                })
                .toD(gmailUri("messages", "untrash"))
                .process(exchange -> setJsonBody(exchange, 200, successMsg("Message restored from trash")))

                // ── message / markRead ────────────────────────────────────────
                .when(simple("${body[operation]} == 'markRead'"))
                .process(exchange -> {
                    Map<String, Object> p = extractBody(exchange);
                    exchange.getIn().setHeader("CamelGoogleMail.userId", "me");
                    exchange.getIn().setHeader("CamelGoogleMail.id",     require(p, "id"));
                    ModifyMessageRequest req = new ModifyMessageRequest();
                    req.setRemoveLabelIds(List.of("UNREAD"));
                    exchange.getIn().setHeader("CamelGoogleMail.modifyMessageRequest", req);
                })
                .toD(gmailUri("messages", "modify"))
                .process(exchange -> setJsonBody(exchange, 200, successMsg("Message marked as read")))

                // ── message / markUnread ──────────────────────────────────────
                .when(simple("${body[operation]} == 'markUnread'"))
                .process(exchange -> {
                    Map<String, Object> p = extractBody(exchange);
                    exchange.getIn().setHeader("CamelGoogleMail.userId", "me");
                    exchange.getIn().setHeader("CamelGoogleMail.id",     require(p, "id"));
                    ModifyMessageRequest req = new ModifyMessageRequest();
                    req.setAddLabelIds(List.of("UNREAD"));
                    exchange.getIn().setHeader("CamelGoogleMail.modifyMessageRequest", req);
                })
                .toD(gmailUri("messages", "modify"))
                .process(exchange -> setJsonBody(exchange, 200, successMsg("Message marked as unread")))

                // ── message / addLabel ────────────────────────────────────────
                .when(simple("${body[operation]} == 'addLabel'"))
                .process(exchange -> {
                    Map<String, Object> p = extractBody(exchange);
                    exchange.getIn().setHeader("CamelGoogleMail.userId", "me");
                    exchange.getIn().setHeader("CamelGoogleMail.id",     require(p, "id"));
                    ModifyMessageRequest req = new ModifyMessageRequest();
                    req.setAddLabelIds(toStringList(require(p, "labelIds")));
                    exchange.getIn().setHeader("CamelGoogleMail.modifyMessageRequest", req);
                })
                .toD(gmailUri("messages", "modify"))
                .process(exchange -> setJsonBody(exchange, 200, successMsg("Label(s) added to message")))

                // ── message / removeLabel ─────────────────────────────────────
                .when(simple("${body[operation]} == 'removeLabel'"))
                .process(exchange -> {
                    Map<String, Object> p = extractBody(exchange);
                    exchange.getIn().setHeader("CamelGoogleMail.userId", "me");
                    exchange.getIn().setHeader("CamelGoogleMail.id",     require(p, "id"));
                    ModifyMessageRequest req = new ModifyMessageRequest();
                    req.setRemoveLabelIds(toStringList(require(p, "labelIds")));
                    exchange.getIn().setHeader("CamelGoogleMail.modifyMessageRequest", req);
                })
                .toD(gmailUri("messages", "modify"))
                .process(exchange -> setJsonBody(exchange, 200, successMsg("Label(s) removed from message")))

                // ── message / reply ───────────────────────────────────────────
                .when(simple("${body[operation]} == 'reply'"))
                .process(exchange -> {
                    Map<String, Object> p = extractBody(exchange);
                    require(p, "threadId");
                    require(p, "inReplyTo");
                    exchange.getIn().setHeader("CamelGoogleMail.userId",  "me");
                    exchange.getIn().setHeader("CamelGoogleMail.content", buildMimeAsGmailMessage(p));
                })
                .toD(gmailUri("messages", "send"))
                .process(exchange -> {
                    Message sent = exchange.getIn().getBody(Message.class);
                    Map<String, Object> data = new LinkedHashMap<>();
                    if (sent != null) {
                        data.put("id",       nvl(sent.getId()));
                        data.put("threadId", nvl(sent.getThreadId()));
                    }
                    setJsonBody(exchange, 200, successMsgData("Reply sent successfully", data));
                })

                .otherwise()
                .process(exchange -> setJsonBody(exchange, 400,
                        errorMsg("message supports: send, get, getMany, delete, trash, untrash, markRead, markUnread, addLabel, removeLabel, reply")))
                .endChoice()

                // ══════════════════════════════════════════════════════════════
                // object: draft
                // ══════════════════════════════════════════════════════════════
                .when(simple("${body[object]} == 'draft'"))
                .choice()

                // ── draft / create ────────────────────────────────────────────
                .when(simple("${body[operation]} == 'create'"))
                .process(exchange -> {
                    Map<String, Object> p = extractBody(exchange);
                    Draft draft = new Draft();
                    draft.setMessage(buildMimeAsGmailMessage(p));
                    exchange.getIn().setHeader("CamelGoogleMail.userId",  "me");
                    exchange.getIn().setHeader("CamelGoogleMail.content", draft);
                })
                .toD(gmailUri("drafts", "create"))
                .process(exchange -> {
                    Draft draft = exchange.getIn().getBody(Draft.class);
                    Map<String, Object> data = new LinkedHashMap<>();
                    if (draft != null) {
                        data.put("id", nvl(draft.getId()));
                        if (draft.getMessage() != null) {
                            data.put("messageId",       nvl(draft.getMessage().getId()));
                            data.put("messageThreadId", nvl(draft.getMessage().getThreadId()));
                        }
                    }
                    setJsonBody(exchange, 200, successMsgData("Draft created", data));
                })

                // ── draft / get ───────────────────────────────────────────────
                .when(simple("${body[operation]} == 'get'"))
                .process(exchange -> {
                    Map<String, Object> p = extractBody(exchange);
                    exchange.getIn().setHeader("CamelGoogleMail.userId", "me");
                    exchange.getIn().setHeader("CamelGoogleMail.id",     require(p, "id"));
                    if (notBlankStr(p.get("format")))
                        exchange.getIn().setHeader("CamelGoogleMail.format", safeFormat(p.get("format")));
                })
                .toD(gmailUri("drafts", "get"))
                .process(exchange -> {
                    Draft draft = exchange.getIn().getBody(Draft.class);
                    Map<String, Object> data = new LinkedHashMap<>();
                    if (draft != null) {
                        data.put("id", nvl(draft.getId()));
                        if (draft.getMessage() != null) {
                            Message msg = draft.getMessage();
                            data.put("message", msg.getPayload() != null ? toMap(msg) : Map.of("id", nvl(msg.getId())));
                        }
                    }
                    setJsonBody(exchange, 200, successData(data));
                })

                // ── draft / getMany ───────────────────────────────────────────
                .when(simple("${body[operation]} == 'getMany'"))
                .process(exchange -> {
                    Map<String, Object> p = extractBody(exchange);
                    exchange.getIn().setHeader("CamelGoogleMail.userId", "me");
                    if (p.get("maxResults")       != null) exchange.getIn().setHeader("CamelGoogleMail.maxResults",       p.get("maxResults"));
                    if (p.get("pageToken")        != null) exchange.getIn().setHeader("CamelGoogleMail.pageToken",        p.get("pageToken"));
                    if (notBlankStr(p.get("q")))           exchange.getIn().setHeader("CamelGoogleMail.q",                p.get("q"));
                    if (p.get("includeSpamTrash") != null) exchange.getIn().setHeader("CamelGoogleMail.includeSpamTrash", p.get("includeSpamTrash"));
                })
                .toD(gmailUri("drafts", "list"))
                .process(exchange -> {
                    Object raw = exchange.getIn().getBody();
                    // ListDraftsResponse or Map depending on Camel version
                    List<Map<String, Object>> drafts = new ArrayList<>();
                    if (raw instanceof ListDraftsResponse ldr && ldr.getDrafts() != null) {
                        for (Draft d : ldr.getDrafts()) {
                            Map<String, Object> entry = new LinkedHashMap<>();
                            entry.put("id", nvl(d.getId()));
                            if (d.getMessage() != null) entry.put("messageId", nvl(d.getMessage().getId()));
                            drafts.add(entry);
                        }
                    }
                    setJsonBody(exchange, 200, successData(drafts));
                })

                // ── draft / delete ────────────────────────────────────────────
                .when(simple("${body[operation]} == 'delete'"))
                .process(exchange -> {
                    Map<String, Object> p = extractBody(exchange);
                    exchange.getIn().setHeader("CamelGoogleMail.userId", "me");
                    exchange.getIn().setHeader("CamelGoogleMail.id",     require(p, "id"));
                })
                .toD(gmailUri("drafts", "delete"))
                .process(exchange -> setJsonBody(exchange, 200, successMsg("Draft deleted")))

                // ── draft / send ──────────────────────────────────────────────
                .when(simple("${body[operation]} == 'send'"))
                .process(exchange -> {
                    Map<String, Object> p = extractBody(exchange);
                    exchange.getIn().setHeader("CamelGoogleMail.userId", "me");
                    Draft draft = new Draft();
                    draft.setId((String) require(p, "id"));
                    exchange.getIn().setHeader("CamelGoogleMail.content", draft);
                })
                .toD(gmailUri("drafts", "send"))
                .process(exchange -> {
                    Message sent = exchange.getIn().getBody(Message.class);
                    Map<String, Object> data = new LinkedHashMap<>();
                    if (sent != null) {
                        data.put("id",       nvl(sent.getId()));
                        data.put("threadId", nvl(sent.getThreadId()));
                    }
                    setJsonBody(exchange, 200, successMsgData("Draft sent", data));
                })

                .otherwise()
                .process(exchange -> setJsonBody(exchange, 400,
                        errorMsg("draft supports: create, get, getMany, delete, send")))
                .endChoice()

                // ══════════════════════════════════════════════════════════════
                // object: label
                // ══════════════════════════════════════════════════════════════
                .when(simple("${body[object]} == 'label'"))
                .choice()

                // ── label / create ────────────────────────────────────────────
                // NOTE: The Camel Google Mail component requires BOTH
                // labelListVisibility and messageListVisibility to be set.
                // Valid values for labelListVisibility:   labelShow, labelShowIfUnread, labelHide
                // Valid values for messageListVisibility: show, hide
                .when(simple("${body[operation]} == 'create'"))
                .process(exchange -> {
                    Map<String, Object> p = extractBody(exchange);
                    exchange.getIn().setHeader("CamelGoogleMail.userId", "me");
                    Label label = new Label();
                    label.setName((String) require(p, "name"));
                    // Always set both visibility fields — required by Camel component
                    String msgVis   = notBlankStr(p.get("messageListVisibility"))
                            ? (String) p.get("messageListVisibility") : "show";
                    String labelVis = notBlankStr(p.get("labelListVisibility"))
                            ? (String) p.get("labelListVisibility")   : "labelShow";
                    label.setMessageListVisibility(msgVis);
                    label.setLabelListVisibility(labelVis);
                    exchange.getIn().setHeader("CamelGoogleMail.content", label);
                })
                .toD(gmailUri("labels", "create"))
                .process(exchange -> {
                    Label label = exchange.getIn().getBody(Label.class);
                    Map<String, Object> data = new LinkedHashMap<>();
                    if (label != null) {
                        data.put("id",   nvl(label.getId()));
                        data.put("name", nvl(label.getName()));
                        data.put("type", nvl(label.getType()));
                    }
                    setJsonBody(exchange, 200, successMsgData("Label created", data));
                })

                // ── label / get ───────────────────────────────────────────────
                .when(simple("${body[operation]} == 'get'"))
                .process(exchange -> {
                    Map<String, Object> p = extractBody(exchange);
                    exchange.getIn().setHeader("CamelGoogleMail.userId", "me");
                    exchange.getIn().setHeader("CamelGoogleMail.id",     require(p, "id"));
                })
                .toD(gmailUri("labels", "get"))
                .process(exchange -> {
                    Label label = exchange.getIn().getBody(Label.class);
                    Map<String, Object> data = new LinkedHashMap<>();
                    if (label != null) {
                        data.put("id",                    nvl(label.getId()));
                        data.put("name",                  nvl(label.getName()));
                        data.put("type",                  nvl(label.getType()));
                        data.put("messageListVisibility", nvl(label.getMessageListVisibility()));
                        data.put("labelListVisibility",   nvl(label.getLabelListVisibility()));
                    }
                    setJsonBody(exchange, 200, successData(data));
                })

                // ── label / getMany ───────────────────────────────────────────
                .when(simple("${body[operation]} == 'getMany'"))
                .process(exchange -> exchange.getIn().setHeader("CamelGoogleMail.userId", "me"))
                .toD(gmailUri("labels", "list"))
                .process(exchange -> {
                    Object raw = exchange.getIn().getBody();
                    List<Map<String, Object>> labels = new ArrayList<>();
                    if (raw instanceof ListLabelsResponse llr && llr.getLabels() != null) {
                        for (Label l : llr.getLabels()) {
                            Map<String, Object> entry = new LinkedHashMap<>();
                            entry.put("id",   nvl(l.getId()));
                            entry.put("name", nvl(l.getName()));
                            entry.put("type", nvl(l.getType()));
                            labels.add(entry);
                        }
                    }
                    setJsonBody(exchange, 200, successData(labels));
                })

                // ── label / delete ────────────────────────────────────────────
                .when(simple("${body[operation]} == 'delete'"))
                .process(exchange -> {
                    Map<String, Object> p = extractBody(exchange);
                    exchange.getIn().setHeader("CamelGoogleMail.userId", "me");
                    exchange.getIn().setHeader("CamelGoogleMail.id",     require(p, "id"));
                })
                .toD(gmailUri("labels", "delete"))
                .process(exchange -> setJsonBody(exchange, 200, successMsg("Label deleted")))

                .otherwise()
                .process(exchange -> setJsonBody(exchange, 400,
                        errorMsg("label supports: create, get, getMany, delete")))
                .endChoice()

                // ══════════════════════════════════════════════════════════════
                // object: thread
                // ══════════════════════════════════════════════════════════════
                .when(simple("${body[object]} == 'thread'"))
                .choice()

                // ── thread / get ──────────────────────────────────────────────
                .when(simple("${body[operation]} == 'get'"))
                .process(exchange -> {
                    Map<String, Object> p = extractBody(exchange);
                    exchange.getIn().setHeader("CamelGoogleMail.userId",  "me");
                    exchange.getIn().setHeader("CamelGoogleMail.id",      require(p, "id"));
                    exchange.getIn().setHeader("CamelGoogleMail.format",  safeFormat(p.get("format")));
                    if (p.get("metadataHeaders") != null)
                        exchange.getIn().setHeader("CamelGoogleMail.metadataHeaders", p.get("metadataHeaders"));
                })
                .toD(gmailUri("threads", "get"))
                .process(exchange -> {
                    Thread thread = exchange.getIn().getBody(Thread.class);
                    Map<String, Object> data = new LinkedHashMap<>();
                    if (thread != null) {
                        data.put("id",       nvl(thread.getId()));
                        data.put("snippet",  nvl(thread.getSnippet()));
                        data.put("historyId", thread.getHistoryId() != null ? thread.getHistoryId().toString() : "");
                        if (thread.getMessages() != null) {
                            List<Map<String, Object>> msgs = new ArrayList<>();
                            for (Message m : thread.getMessages()) {
                                msgs.add(m.getPayload() != null ? toMap(m) : Map.of("id", nvl(m.getId())));
                            }
                            data.put("messages", msgs);
                        }
                    }
                    setJsonBody(exchange, 200, successData(data));
                })

                // ── thread / getMany ──────────────────────────────────────────
                .when(simple("${body[operation]} == 'getMany'"))
                .process(exchange -> {
                    Map<String, Object> p = extractBody(exchange);
                    exchange.getIn().setHeader("CamelGoogleMail.userId", "me");
                    if (p.get("maxResults")       != null) exchange.getIn().setHeader("CamelGoogleMail.maxResults",       p.get("maxResults"));
                    if (p.get("pageToken")        != null) exchange.getIn().setHeader("CamelGoogleMail.pageToken",        p.get("pageToken"));
                    if (notBlankStr(p.get("q")))           exchange.getIn().setHeader("CamelGoogleMail.q",                p.get("q"));
                    if (notBlankStr(p.get("labelIds")))    exchange.getIn().setHeader("CamelGoogleMail.labelIds",         parseOptionalList(p.get("labelIds")));
                    if (p.get("includeSpamTrash") != null) exchange.getIn().setHeader("CamelGoogleMail.includeSpamTrash", p.get("includeSpamTrash"));
                })
                .toD(gmailUri("threads", "list"))
                .process(exchange -> {
                    Object raw = exchange.getIn().getBody();
                    List<Map<String, Object>> threads = new ArrayList<>();
                    if (raw instanceof ListThreadsResponse ltr && ltr.getThreads() != null) {
                        for (Thread t : ltr.getThreads()) {
                            Map<String, Object> entry = new LinkedHashMap<>();
                            entry.put("id",      nvl(t.getId()));
                            entry.put("snippet", nvl(t.getSnippet()));
                            threads.add(entry);
                        }
                    }
                    setJsonBody(exchange, 200, successData(threads));
                })

                // ── thread / delete ───────────────────────────────────────────
                .when(simple("${body[operation]} == 'delete'"))
                .process(exchange -> {
                    Map<String, Object> p = extractBody(exchange);
                    exchange.getIn().setHeader("CamelGoogleMail.userId", "me");
                    exchange.getIn().setHeader("CamelGoogleMail.id",     require(p, "id"));
                })
                .toD(gmailUri("threads", "delete"))
                .process(exchange -> setJsonBody(exchange, 200, successMsg("Thread permanently deleted")))

                // ── thread / trash ────────────────────────────────────────────
                .when(simple("${body[operation]} == 'trash'"))
                .process(exchange -> {
                    Map<String, Object> p = extractBody(exchange);
                    exchange.getIn().setHeader("CamelGoogleMail.userId", "me");
                    exchange.getIn().setHeader("CamelGoogleMail.id",     require(p, "id"));
                })
                .toD(gmailUri("threads", "trash"))
                .process(exchange -> setJsonBody(exchange, 200, successMsg("Thread moved to trash")))

                // ── thread / untrash ──────────────────────────────────────────
                .when(simple("${body[operation]} == 'untrash'"))
                .process(exchange -> {
                    Map<String, Object> p = extractBody(exchange);
                    exchange.getIn().setHeader("CamelGoogleMail.userId", "me");
                    exchange.getIn().setHeader("CamelGoogleMail.id",     require(p, "id"));
                })
                .toD(gmailUri("threads", "untrash"))
                .process(exchange -> setJsonBody(exchange, 200, successMsg("Thread restored from trash")))

                // ── thread / addLabel ─────────────────────────────────────────
                .when(simple("${body[operation]} == 'addLabel'"))
                .process(exchange -> {
                    Map<String, Object> p = extractBody(exchange);
                    exchange.getIn().setHeader("CamelGoogleMail.userId", "me");
                    exchange.getIn().setHeader("CamelGoogleMail.id",     require(p, "id"));
                    ModifyThreadRequest req = new ModifyThreadRequest();
                    req.setAddLabelIds(toStringList(require(p, "labelIds")));
                    exchange.getIn().setHeader("CamelGoogleMail.content", req);
                })
                .toD(gmailUri("threads", "modify"))
                .process(exchange -> setJsonBody(exchange, 200, successMsg("Label(s) added to thread")))

                // ── thread / removeLabel ──────────────────────────────────────
                .when(simple("${body[operation]} == 'removeLabel'"))
                .process(exchange -> {
                    Map<String, Object> p = extractBody(exchange);
                    exchange.getIn().setHeader("CamelGoogleMail.userId", "me");
                    exchange.getIn().setHeader("CamelGoogleMail.id",     require(p, "id"));
                    ModifyThreadRequest req = new ModifyThreadRequest();
                    req.setRemoveLabelIds(toStringList(require(p, "labelIds")));
                    exchange.getIn().setHeader("CamelGoogleMail.content", req);
                })
                .toD(gmailUri("threads", "modify"))
                .process(exchange -> setJsonBody(exchange, 200, successMsg("Label(s) removed from thread")))

                // ── thread / reply ────────────────────────────────────────────
                .when(simple("${body[operation]} == 'reply'"))
                .process(exchange -> {
                    Map<String, Object> p = extractBody(exchange);
                    require(p, "threadId");
                    require(p, "inReplyTo");
                    exchange.getIn().setHeader("CamelGoogleMail.userId",  "me");
                    exchange.getIn().setHeader("CamelGoogleMail.content", buildMimeAsGmailMessage(p));
                })
                .toD(gmailUri("messages", "send"))
                .process(exchange -> {
                    Message sent = exchange.getIn().getBody(Message.class);
                    Map<String, Object> data = new LinkedHashMap<>();
                    if (sent != null) {
                        data.put("id",       nvl(sent.getId()));
                        data.put("threadId", nvl(sent.getThreadId()));
                    }
                    setJsonBody(exchange, 200, successMsgData("Thread reply sent successfully", data));
                })

                .otherwise()
                .process(exchange -> setJsonBody(exchange, 400,
                        errorMsg("thread supports: get, getMany, delete, trash, untrash, addLabel, removeLabel, reply")))
                .endChoice()

                // ── Unknown object ────────────────────────────────────────────
                .otherwise()
                .process(exchange -> setJsonBody(exchange, 400,
                        errorMsg("Unknown object '" + extractBody(exchange).get("object")
                                + "'. Supported: message, draft, label, thread")))
                .end();
    }

    // ─────────────────────────────────────────────────────────────────────────
    // PROCESSORS
    // ─────────────────────────────────────────────────────────────────────────

    private void validateRequest(Exchange exchange) {
        Map<String, Object> p = extractBody(exchange);
        if (p.get("object") == null || p.get("object").toString().isBlank())
            throw new IllegalArgumentException("Missing required field: 'object'. Supported: message, draft, label, thread");
        if (p.get("operation") == null || p.get("operation").toString().isBlank())
            throw new IllegalArgumentException("Missing required field: 'operation'");
    }

    /**
     * Fetches full message details for each item returned by messages/list.
     * Returns a List<Map> ready to be serialized by Jackson.
     */
    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> fetchFullMessages(Exchange exchange) {
        Object raw = exchange.getIn().getBody();
        List<Map<String, String>> messageMetas = null;

        if (raw instanceof ListMessagesResponse lmr) {
            if (lmr.getMessages() != null) {
                messageMetas = lmr.getMessages().stream()
                        .map(m -> Map.of("id", nvl(m.getId()), "threadId", nvl(m.getThreadId())))
                        .collect(Collectors.toList());
            }
        } else if (raw instanceof Map<?, ?> mapRaw) {
            messageMetas = (List<Map<String, String>>) ((Map<?, ?>) mapRaw).get("messages");
        }

        if (messageMetas == null || messageMetas.isEmpty()) {
            return Collections.emptyList();
        }

        String clientId        = exchange.getIn().getHeader("clientId",        String.class);
        String clientSecret    = exchange.getIn().getHeader("clientSecret",    String.class);
        String refreshToken    = exchange.getIn().getHeader("refreshToken",    String.class);
        String applicationName = exchange.getIn().getHeader("applicationName", String.class);

        List<Map<String, Object>> result = new ArrayList<>();

        for (Map<String, String> meta : messageMetas) {
            try {
                String uri = "google-mail://messages/get"
                        + "?clientId="        + clientId
                        + "&clientSecret="    + clientSecret
                        + "&refreshToken="    + refreshToken
                        + "&applicationName=" + (applicationName != null ? applicationName : "");

                Exchange res = exchange.getContext().createProducerTemplate().request(uri, ex -> {
                    ex.getIn().setHeader("CamelGoogleMail.userId", "me");
                    ex.getIn().setHeader("CamelGoogleMail.id",     meta.get("id"));
                    ex.getIn().setHeader("CamelGoogleMail.format", "full");
                });

                Object body = res.getMessage().getBody();
                Message full = null;
                if (body instanceof Message m) {
                    full = m;
                } else if (body instanceof Map) {
                    full = deserializeFromMap((Map<String, Object>) body);
                }

                result.add((full != null && full.getPayload() != null)
                        ? toMap(full)
                        : Map.of("id", nvl(meta.get("id")), "error", "Payload null"));

            } catch (Exception e) {
                result.add(Map.of("id", nvl(meta.get("id")), "error", e.getMessage() != null ? e.getMessage() : "Unknown error"));
            }
        }
        return result;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // HELPERS
    // ─────────────────────────────────────────────────────────────────────────

    @SuppressWarnings("unchecked")
    private Map<String, Object> extractBody(Exchange exchange) {
        return exchange.getIn().getBody(Map.class);
    }

    private Object require(Map<String, Object> map, String key) {
        Object v = map.get(key);
        if (v == null || v.toString().isBlank())
            throw new IllegalArgumentException("Missing required field: '" + key + "'");
        return v;
    }

    /**
     * Handles all forms cc/bcc/labelIds may arrive in:
     *   - null or empty string  → returns null
     *   - List<String>          → returns as-is
     *   - JSON array string     → parses and returns list
     *   - comma-separated string → splits and returns list
     */
    @SuppressWarnings("unchecked")
    private List<String> parseOptionalList(Object value) {
        if (value == null) return null;
        String s = value.toString().trim();
        if (s.isBlank() || s.equals("null") || s.equals("[]")) return null;
        if (value instanceof List) return (List<String>) value;
        return Arrays.stream(s.replaceAll("[\\[\\]\"]", "").split(","))
                .map(String::trim)
                .filter(v -> !v.isBlank())
                .collect(Collectors.toList());
    }

    @SuppressWarnings("unchecked")
    private List<String> toStringList(Object value) {
        if (value instanceof List) return (List<String>) value;
        if (value == null) return Collections.emptyList();
        String s = value.toString().trim();
        if (s.isBlank() || s.equals("null") || s.equals("[]")) return Collections.emptyList();
        return Arrays.stream(s.replaceAll("[\\[\\]\"]", "").split(","))
                .map(String::trim)
                .filter(v -> !v.isBlank())
                .collect(Collectors.toList());
    }

    /**
     * Builds a MIME Gmail message from the request payload.
     * cc/bcc are parsed via parseOptionalList so empty strings don't cause exceptions.
     */
    private Message buildMimeAsGmailMessage(Map<String, Object> p) throws Exception {
        String from      = (String) p.get("from");
        String to        = (String) p.get("to");
        String subject   = (String) p.get("subject");
        String body      = (String) p.get("body");
        String threadId  = (String) p.get("threadId");
        String inReplyTo = (String) p.get("inReplyTo");

        List<String> cc  = parseOptionalList(p.get("cc"));
        List<String> bcc = parseOptionalList(p.get("bcc"));

        MimeMessage mime = new MimeMessage(Session.getInstance(new Properties()));
        mime.setFrom(new InternetAddress(notBlank(from) ? from : "me"));
        if (notBlank(to))      mime.addRecipient(jakarta.mail.Message.RecipientType.TO,  new InternetAddress(to));
        if (cc  != null) for (String c : cc)  if (notBlank(c)) mime.addRecipient(jakarta.mail.Message.RecipientType.CC,  new InternetAddress(c));
        if (bcc != null) for (String b : bcc) if (notBlank(b)) mime.addRecipient(jakarta.mail.Message.RecipientType.BCC, new InternetAddress(b));
        if (notBlank(subject))   mime.setSubject(subject);
        if (notBlank(body))      mime.setText(body);
        if (notBlank(inReplyTo)) mime.setHeader("In-Reply-To", inReplyTo);

        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        mime.writeTo(buf);
        String encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(buf.toByteArray());
        buf.close();

        Message gmailMsg = new Message();
        gmailMsg.setRaw(encoded);
        if (notBlank(threadId)) gmailMsg.setThreadId(threadId);
        return gmailMsg;
    }

    /** Converts a Gmail Message to a plain Map for Jackson serialization. */
    private Map<String, Object> toMap(Message msg) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id",       nvl(msg.getId()));
        map.put("threadId", nvl(msg.getThreadId()));
        map.put("from",     header(msg, "From"));
        map.put("to",       header(msg, "To"));
        map.put("subject",  header(msg, "Subject"));
        map.put("date",     header(msg, "Date"));
        map.put("body",     plainText(msg));
        return map;
    }

    private String header(Message msg, String name) {
        if (msg.getPayload() == null || msg.getPayload().getHeaders() == null) return "";
        return msg.getPayload().getHeaders().stream()
                .filter(h -> h != null && name.equalsIgnoreCase(h.getName()))
                .map(MessagePartHeader::getValue)
                .findFirst().orElse("");
    }

    private String plainText(Message msg) {
        try {
            if (msg.getPayload() == null) return "";
            if ("text/plain".equalsIgnoreCase(msg.getPayload().getMimeType())
                    && msg.getPayload().getBody() != null
                    && msg.getPayload().getBody().getData() != null)
                return new String(Base64.getUrlDecoder().decode(msg.getPayload().getBody().getData()));
            if (msg.getPayload().getParts() != null)
                for (var part : msg.getPayload().getParts())
                    if ("text/plain".equalsIgnoreCase(part.getMimeType())
                            && part.getBody() != null && part.getBody().getData() != null)
                        return new String(Base64.getUrlDecoder().decode(part.getBody().getData()));
        } catch (Exception e) {
            return "(decode error: " + e.getMessage() + ")";
        }
        return "";
    }

    private boolean notBlankStr(Object o) {
        return o != null && !o.toString().isBlank() && !o.toString().equals("null");
    }

    private boolean notBlank(String s) { return s != null && !s.isBlank(); }
    private String  nvl(String s)      { return s != null ? s : ""; }

    /**
     * Safely resolves the Gmail message/thread format parameter.
     * p.getOrDefault("format", "full") is WRONG — it returns "" when the key
     * exists with an empty value, which causes a 400 Bad Request from the Gmail API.
     * This method always falls back to "full" when the value is null or blank.
     * Valid values: full, metadata, minimal, raw
     */
    private String safeFormat(Object raw) {
        if (raw == null) return "full";
        String s = raw.toString().trim();
        return s.isBlank() ? "full" : s;
    }

    @SuppressWarnings("unchecked")
    private Message deserializeFromMap(Map<String, Object> raw) {
        Message msg = new Message();
        msg.setId((String) raw.get("id"));
        msg.setThreadId((String) raw.get("threadId"));
        Map<String, Object> pm = (Map<String, Object>) raw.get("payload");
        if (pm == null) return msg;
        var payload = new com.google.api.services.gmail.model.MessagePart();
        payload.setMimeType((String) pm.get("mimeType"));
        List<Map<String, String>> hl = (List<Map<String, String>>) pm.get("headers");
        if (hl != null) {
            List<MessagePartHeader> headers = new ArrayList<>();
            for (var h : hl) {
                var hdr = new MessagePartHeader();
                hdr.setName(h.get("name"));
                hdr.setValue(h.get("value"));
                headers.add(hdr);
            }
            payload.setHeaders(headers);
        }
        List<Map<String, Object>> parts = (List<Map<String, Object>>) pm.get("parts");
        if (parts != null) {
            List<com.google.api.services.gmail.model.MessagePart> pl = new ArrayList<>();
            for (var p : parts) {
                var part = new com.google.api.services.gmail.model.MessagePart();
                part.setMimeType((String) p.get("mimeType"));
                Map<String, String> b = (Map<String, String>) p.get("body");
                if (b != null) {
                    var bp = new com.google.api.services.gmail.model.MessagePartBody();
                    bp.setData(b.get("data"));
                    part.setBody(bp);
                }
                pl.add(part);
            }
            payload.setParts(pl);
        }
        Map<String, String> bm = (Map<String, String>) pm.get("body");
        if (bm != null) {
            var bp = new com.google.api.services.gmail.model.MessagePartBody();
            bp.setData(bm.get("data"));
            payload.setBody(bp);
        }
        msg.setPayload(payload);
        return msg;
    }
}

