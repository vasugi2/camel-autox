//package com.example.demo_wanaku.Mail;
//
//
//import org.apache.camel.Exchange;
//import org.apache.camel.builder.RouteBuilder;
//import org.apache.camel.model.rest.RestBindingMode;
//import org.slf4j.Logger;
//import org.slf4j.LoggerFactory;
//import org.springframework.stereotype.Component;
//
//import java.util.Map;
//
//@Component
//public class MailRouteBuilder extends RouteBuilder {
//
//    private static final Logger LOG = LoggerFactory.getLogger(MailRouteBuilder.class);
//
//    @Override
//    public void configure() {
//
//        restConfiguration()
//                .component("servlet")
//                .contextPath("/api/Autox")
//                .bindingMode(RestBindingMode.off);
//
//        rest("/mail")
//                .post()
//                .consumes("application/json")
//                .produces("application/json")
//                .to("direct:handleMail");
//
//        from("direct:handleMail")
//                .routeId("MailDynamicExecutionRoute")
//                .log("📥 Processing Mail request: ${body}")
//
//                // Convert JSON → Map
//                .unmarshal().json(org.apache.camel.model.dataformat.JsonLibrary.Jackson)
//
//                .process(exchange -> {
//                    @SuppressWarnings("unchecked")
//                    Map<String, Object> payload = exchange.getIn().getBody(Map.class);
//
//                    if (payload == null || payload.isEmpty())
//                        throw new IllegalArgumentException("Payload cannot be null or empty");
//
//                    // ── Extract connection fields ──
//                    String host     = (String) payload.remove("host");
//                    Object portObj  = payload.remove("port");
//                    String protocol = (String) payload.getOrDefault("protocol", "smtps");
//                    payload.remove("protocol");
//
//                    if (host == null || host.trim().isEmpty())
//                        throw new IllegalArgumentException("Missing required field: host");
//                    if (portObj == null)
//                        throw new IllegalArgumentException("Missing required field: port");
//
//                    int port = Integer.parseInt(portObj.toString());
//
//                    // ── Auth ──
//                    String username = (String) payload.remove("username");
//                    String password = (String) payload.remove("password");
//
//                    if (username == null || username.trim().isEmpty())
//                        throw new IllegalArgumentException("Missing required field: username");
//                    if (password == null || password.trim().isEmpty())
//                        throw new IllegalArgumentException("Missing required field: password");
//
//                    // ── Email fields → Camel Mail headers ──
//                    String to      = (String) payload.remove("to");
//                    String from    = (String) payload.remove("from");
//                    String subject = (String) payload.remove("subject");
//                    String body    = (String) payload.remove("body");
//                    String cc      = (String) payload.remove("cc");
//                    String bcc     = (String) payload.remove("bcc");
//                    String replyTo = (String) payload.remove("replyTo");
//
//                    if (to == null || to.trim().isEmpty())
//                        throw new IllegalArgumentException("Missing required field: to");
//                    if (subject == null || subject.trim().isEmpty())
//                        throw new IllegalArgumentException("Missing required field: subject");
//
//                    // ── Build Mail URI ──
//                    // protocol = smtp | smtps | imap | imaps | pop3 | pop3s
//                    String mailUri = String.format(
//                            "%s://%s:%d?username=%s&password=%s&mail.smtp.auth=true&mail.smtp.starttls.enable=true",
//                            protocol, host, port,
//                            encode(username), encode(password)
//                    );
//
//                    LOG.info("Mail URI (password redacted): {}://{}:{}?username={}&password=***",
//                            protocol, host, port, username);
//
//                    exchange.setProperty("mailUri", mailUri);
//
//                    // ── Set standard mail headers ──
//                    exchange.getIn().setHeader("To",      to);
//                    exchange.getIn().setHeader("Subject", subject);
//
//                    if (from    != null) exchange.getIn().setHeader("From",    from);
//                    if (cc      != null) exchange.getIn().setHeader("Cc",      cc);
//                    if (bcc     != null) exchange.getIn().setHeader("Bcc",     bcc);
//                    if (replyTo != null) exchange.getIn().setHeader("Reply-To", replyTo);
//
//                    // ── Message body ──
//                    exchange.getIn().setBody(body != null ? body : "");
//                })
//
//                // ── Dynamic routing ──
//                .toD("${exchangeProperty.mailUri}")
//
//                .log("✅ Mail sent successfully")
//
//                .process(exchange -> {
//                    String to      = exchange.getIn().getHeader("To",      String.class);
//                    String subject = exchange.getIn().getHeader("Subject", String.class);
//
//                    String response = String.format(
//                            "{\"status\":\"success\",\"to\":\"%s\",\"subject\":\"%s\"}",
//                            to != null ? to : "",
//                            subject != null ? subject.replace("\"", "\\\"") : ""
//                    );
//
//                    exchange.getIn().setBody(response);
//                    exchange.getIn().setHeader(Exchange.CONTENT_TYPE, "application/json");
//                })
//
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200));
//    }
//
//    /** URL-encode special characters in username/password for the URI */
//    private String encode(String value) {
//        return value.replace("@", "%40")
//                .replace(" ", "%20")
//                .replace("&", "%26");
//    }
//}

package com.example.demo_wanaku.Mail;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonFactoryBuilder;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.activation.DataHandler;
import jakarta.activation.FileDataSource;
import jakarta.mail.*;
import jakarta.mail.internet.*;
import org.apache.camel.Exchange;
import org.apache.camel.builder.RouteBuilder;
import org.apache.camel.model.rest.RestBindingMode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.File;
import java.util.*;

@Component
public class MailRouteBuilder extends RouteBuilder {

    private static final Logger LOG = LoggerFactory.getLogger(MailRouteBuilder.class);

    // Lenient mapper — tolerates unescaped control chars (literal \n in JSON strings)
    private static final ObjectMapper LENIENT_MAPPER;
    static {
        LENIENT_MAPPER = new ObjectMapper();
        LENIENT_MAPPER.configure(
                com.fasterxml.jackson.core.json.JsonReadFeature
                        .ALLOW_UNESCAPED_CONTROL_CHARS.mappedFeature(), true);
    }

    @Override
    public void configure() {

        // ── REST config ──────────────────────────────────────────────────────
        restConfiguration()
                .component("servlet")
                .contextPath("/api/Autox")
                .bindingMode(RestBindingMode.off);

        // ── REST endpoint ─────────────────────────────────────────────────────
        rest("/mail")
                .post()
                .consumes("application/json")
                .produces("application/json")
                .to("direct:handleMail");

        // ══════════════════════════════════════════════════════════════════════
        //  PRODUCER ROUTE
        // ══════════════════════════════════════════════════════════════════════
        from("direct:handleMail")
                .routeId("MailDynamicExecutionRoute")
                .log("📥 Processing Mail request: ${body}")

                // ── Step 1: Fix illegal control chars in JSON (literal newlines) ──
                .process(this::sanitizeJsonBody)

                // ── Step 2: Parse JSON ────────────────────────────────────────
                .unmarshal().json(org.apache.camel.model.dataformat.JsonLibrary.Jackson)

                // ── Step 3: Send via JavaMail directly ────────────────────────
                .process(this::sendMailDirectly)

                // ── Step 4: Build success response ────────────────────────────
                .process(exchange -> {
                    String to      = (String) exchange.getProperty("mailTo");
                    String subject = (String) exchange.getProperty("mailSubject");
                    String msgId   = (String) exchange.getProperty("mailMessageId");

                    String response = String.format(
                            "{\"status\":\"success\",\"to\":\"%s\",\"subject\":\"%s\",\"messageId\":\"%s\"}",
                            nullSafe(to),
                            nullSafe(subject).replace("\"", "\\\""),
                            nullSafe(msgId)
                    );
                    exchange.getIn().setBody(response);
                    exchange.getIn().setHeader(Exchange.CONTENT_TYPE, "application/json");
                })
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200));
    }

    // ════════════════════════════════════════════════════════════════════════
    //  Core Mail Sender — uses jakarta.mail directly
    // ════════════════════════════════════════════════════════════════════════
    @SuppressWarnings("unchecked")
    private void sendMailDirectly(Exchange exchange) throws Exception {

        Map<String, Object> payload = exchange.getIn().getBody(Map.class);
        if (payload == null || payload.isEmpty())
            throw new IllegalArgumentException("Payload cannot be null or empty");

        // ── 1. Extract connection fields ──────────────────────────────────────
        String host     = required(payload, "host");
        int    port     = Integer.parseInt(required(payload, "port"));
        String protocol = (String) payload.getOrDefault("protocol", "smtp");
        String username = required(payload, "username");
        String password = required(payload, "password");

        // ── 2. Extract email fields ───────────────────────────────────────────
        String to          = required(payload, "to");
        String from        = (String) payload.getOrDefault("from", username);
        String subject     = required(payload, "subject");
        String body        = (String) payload.getOrDefault("body", "");
        String cc          = (String) payload.get("cc");
        String bcc         = (String) payload.get("bcc");
        String replyTo     = (String) payload.get("replyTo");
        String contentType = (String) payload.getOrDefault("contentType", "text/plain");
        String priority    = (String) payload.get("priority");

        int connTimeout   = payload.containsKey("connectionTimeout")
                ? Integer.parseInt(payload.get("connectionTimeout").toString()) : 5000;
        int socketTimeout = payload.containsKey("socketTimeout")
                ? Integer.parseInt(payload.get("socketTimeout").toString()) : 10000;

        // ── 3. Build JavaMail Session properties ──────────────────────────────
        Properties props = new Properties();
        props.put("mail.smtp.host", host);
        props.put("mail.smtp.port", String.valueOf(port));
        props.put("mail.smtp.auth", "true");
        props.put("mail.smtp.connectiontimeout", String.valueOf(connTimeout));
        props.put("mail.smtp.timeout",           String.valueOf(socketTimeout));

        boolean useSSL = "smtps".equalsIgnoreCase(protocol) || port == 465;

        if (useSSL) {
            // SSL/TLS — wrap socket from the start (port 465)
            props.put("mail.smtp.ssl.enable",              "true");
            props.put("mail.smtp.ssl.checkserveridentity", "true");
            props.put("mail.smtp.socketFactory.port",      String.valueOf(port));
            props.put("mail.smtp.socketFactory.class",     "javax.net.ssl.SSLSocketFactory");
        } else {
            // STARTTLS — upgrade plain connection (port 587)
            props.put("mail.smtp.starttls.enable",   "true");
            props.put("mail.smtp.starttls.required", "true");
        }

        LOG.info("Sending mail via {}://{}:{} username={}", protocol, host, port, username);

        // ── 4. Authenticate ───────────────────────────────────────────────────
        Session session = Session.getInstance(props, new Authenticator() {
            @Override
            protected PasswordAuthentication getPasswordAuthentication() {
                return new PasswordAuthentication(username, password);
            }
        });

        // ── 5. Build MimeMessage ──────────────────────────────────────────────
        MimeMessage message = new MimeMessage(session);

        message.setFrom(new InternetAddress(from));
        message.setRecipients(Message.RecipientType.TO, InternetAddress.parse(to));
        message.setSubject(subject, "UTF-8");

        if (cc      != null && !cc.isBlank())      message.setRecipients(Message.RecipientType.CC,  InternetAddress.parse(cc));
        if (bcc     != null && !bcc.isBlank())     message.setRecipients(Message.RecipientType.BCC, InternetAddress.parse(bcc));
        if (replyTo != null && !replyTo.isBlank()) message.setReplyTo(InternetAddress.parse(replyTo));

        // ── 6. Priority headers ───────────────────────────────────────────────
        if (priority != null && !priority.isBlank()) {
            message.setHeader("X-Priority", priority);
            String importance = "1".equals(priority) ? "High" : "5".equals(priority) ? "Low" : "Normal";
            message.setHeader("Importance", importance);
        }

        // ── 7. Handle attachments ─────────────────────────────────────────────
        List<Map<String, String>> attachments =
                (List<Map<String, String>>) payload.get("attachments");

        if (attachments != null && !attachments.isEmpty()) {
            // Multipart/mixed: body + file attachments
            MimeBodyPart bodyPart = new MimeBodyPart();
            if ("text/html".equalsIgnoreCase(contentType)) {
                bodyPart.setContent(body, "text/html; charset=UTF-8");
            } else {
                bodyPart.setText(body, "UTF-8", "plain");
            }
            bodyPart.setDisposition(MimeBodyPart.INLINE);

            MimeMultipart multipart = new MimeMultipart("mixed");
            multipart.addBodyPart(bodyPart);

            for (Map<String, String> att : attachments) {
                String filePath = att.get("path");
                String fileName = att.getOrDefault("name", new File(filePath).getName());
                MimeBodyPart filePart = new MimeBodyPart();
                filePart.setDataHandler(new DataHandler(new FileDataSource(filePath)));
                filePart.setFileName(fileName);
                multipart.addBodyPart(filePart);
                LOG.info("📎 Added attachment: {}", fileName);
            }

            message.setContent(multipart);

        } else {
            // ── FIX: Wrap in multipart/alternative with explicit inline disposition.
            //
            //  Calling message.setText() or message.setContent() directly omits the
            //  Content-Disposition header entirely. Gmail interprets a body part with
            //  no Content-Disposition as an unnamed file attachment — the "noname" bug.
            //
            //  Wrapping in multipart/alternative and explicitly setting
            //  Content-Disposition: inline on the body part forces Gmail (and all
            //  other clients) to render the content inline, never as an attachment.
            MimeMultipart multipart = new MimeMultipart("alternative");

            MimeBodyPart inlineBody = new MimeBodyPart();
            if ("text/html".equalsIgnoreCase(contentType)) {
                inlineBody.setContent(body, "text/html; charset=UTF-8");
            } else {
                inlineBody.setText(body, "UTF-8", "plain");
            }
            inlineBody.setDisposition(MimeBodyPart.INLINE); // ← KEY FIX

            multipart.addBodyPart(inlineBody);
            message.setContent(multipart);
        }

        message.setSentDate(new Date());

        // ── 8. Send ───────────────────────────────────────────────────────────
        Transport.send(message);
        LOG.info("✅ Mail sent successfully to: {}", to);

        // ── 9. Store metadata for response ────────────────────────────────────
        exchange.setProperty("mailTo",        to);
        exchange.setProperty("mailSubject",   subject);
        exchange.setProperty("mailMessageId", message.getMessageID());

        exchange.getIn().setBody("sent");
    }

    // ════════════════════════════════════════════════════════════════════════
    //  JSON Sanitizer — fixes literal newlines inside JSON string values.
    // ════════════════════════════════════════════════════════════════════════
    private void sanitizeJsonBody(Exchange exchange) throws Exception {
        String raw = exchange.getIn().getBody(String.class);

        if (raw == null || raw.isBlank()) {
            exchange.getIn().setBody("{}");
            return;
        }

        try {
            // Lenient parse (allows literal \n in strings) → re-serialize cleanly
            @SuppressWarnings("unchecked")
            Map<String, Object> parsed = LENIENT_MAPPER.readValue(raw, Map.class);
            String clean = new ObjectMapper().writeValueAsString(parsed);
            LOG.info("Mail sanitizer: cleaned body ({} → {} bytes)", raw.length(), clean.length());
            exchange.getIn().setBody(clean);
        } catch (Exception e) {
            LOG.warn("Lenient parse failed ({}), applying char-level escape", e.getMessage());
            exchange.getIn().setBody(escapeControlChars(raw));
        }
    }

    private String escapeControlChars(String raw) {
        StringBuilder sb    = new StringBuilder(raw.length() + 64);
        boolean       inStr = false;
        boolean       esc   = false;
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (esc)               { sb.append(c); esc = false; continue; }
            if (c == '\\' && inStr){ sb.append(c); esc = true;  continue; }
            if (c == '"')          { inStr = !inStr; sb.append(c); continue; }
            if (inStr && c < 0x20) {
                switch (c) {
                    case '\n': sb.append("\\n");  break;
                    case '\r': sb.append("\\r");  break;
                    case '\t': sb.append("\\t");  break;
                    default:   sb.append(String.format("\\u%04x", (int) c));
                }
                continue;
            }
            sb.append(c);
        }
        return sb.toString();
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private String required(Map<String, Object> payload, String key) {
        Object val = payload.remove(key);
        if (val == null || val.toString().trim().isEmpty())
            throw new IllegalArgumentException("Missing required field: " + key);
        return val.toString().trim();
    }

    private String nullSafe(String value) {
        return value != null ? value : "";
    }
}