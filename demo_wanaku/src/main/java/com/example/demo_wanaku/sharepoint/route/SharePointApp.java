//package com.example.demo_wanaku.sharepoint.route;
//
//import com.fasterxml.jackson.databind.JsonNode;
//import com.fasterxml.jackson.databind.ObjectMapper;
//import com.microsoft.aad.msal4j.*;
//import org.apache.camel.Exchange;
//import org.apache.camel.LoggingLevel;
//import org.apache.camel.ProducerTemplate;
//import org.apache.camel.builder.RouteBuilder;
//import org.springframework.boot.SpringApplication;
//import org.springframework.boot.autoconfigure.SpringBootApplication;
//import org.springframework.context.annotation.Bean;
//import org.springframework.http.ResponseEntity;
//import org.springframework.web.bind.annotation.*;
//
//import java.net.URI;
//import java.net.URLEncoder;
//import java.net.http.HttpClient;
//import java.net.http.HttpRequest;
//import java.net.http.HttpResponse;
//import java.nio.charset.StandardCharsets;
//import java.time.Instant;
//import java.util.*;
//
//@SpringBootApplication(exclude = {
//        org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration.class,
//        org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration.class,
//        org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration.class,
//        org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration.class
//})
//@RestController
//@RequestMapping("/sharepoint")
//public class SharePointApp {
//
//    // =========================================================================
//    //  CONFIG
//    // =========================================================================
//    private static final String TENANT_ID        = "c14ed7e0-ebc9-4561-aeb9-db8229535797";
//    private static final String USERNAME         = "vasugi@eminds.ai";
//    private static final String PASSWORD         = "Vasu#2001";
//    private static final String AUTH_MODE        = "device_code"; // "password" | "device_code" | "client_credentials"
//    private static final String CLIENT_ID        = "";
//    private static final String CLIENT_SECRET    = "";
//    private static final String PUBLIC_CLIENT_ID = "14d82eec-204b-4c2f-b7e8-296a70dab67e";
//    private static final String AUTHORITY        = "https://login.microsoftonline.com/" + TENANT_ID;
//    private static final String TOKEN_ENDPOINT   = AUTHORITY + "/oauth2/v2.0/token";
//    private static final String GRAPH_BASE       = "https://graph.microsoft.com/v1.0";
//
//    // ★ Fixed scopes — explicitly request SharePoint + Files permissions
//    private static final Set<String> SCOPES = new LinkedHashSet<>(Arrays.asList(
//            "User.Read",
//            "Sites.Read.All",
//            "Sites.ReadWrite.All",
//            "Files.ReadWrite.All"
//    ));
//
//    private static final ObjectMapper MAPPER = new ObjectMapper();
//    private static String  cachedToken;
//    private static Instant tokenExpiry = Instant.EPOCH;
//
//    // =========================================================================
//    //  MAIN
//    // =========================================================================
//    public static void main(String[] args) {
//        SpringApplication.run(SharePointApp.class, args);
//    }
//
//    // =========================================================================
//    //  GRAPH HTTP HELPER  — replaces all .toD("...?bridgeEndpoint=true") calls
//    //  This fixes the bug where ?bridgeEndpoint=true was being encoded into URL
//    // =========================================================================
//    private static void callGraph(Exchange exchange) throws Exception {
//        String url    = exchange.getIn().getHeader("spGraphUrl", String.class);
//        String method = exchange.getIn().getHeader(Exchange.HTTP_METHOD, "GET", String.class);
//        String token  = exchange.getIn().getHeader("BearerToken", String.class);
//
//        HttpClient http = HttpClient.newHttpClient();
//        HttpRequest.Builder builder = HttpRequest.newBuilder()
//                .uri(URI.create(url))
//                .header("Authorization", "Bearer " + token)
//                .header("Content-Type", "application/json");
//
//        HttpRequest req;
//        switch (method.toUpperCase()) {
//            case "POST": {
//                String body = exchange.getIn().getBody(String.class);
//                req = builder.POST(HttpRequest.BodyPublishers.ofString(body != null ? body : "{}")).build();
//                break;
//            }
//            case "PATCH": {
//                String body = exchange.getIn().getBody(String.class);
//                req = builder.method("PATCH", HttpRequest.BodyPublishers.ofString(body != null ? body : "{}")).build();
//                break;
//            }
//            case "DELETE": {
//                req = builder.DELETE().build();
//                break;
//            }
//            case "PUT": {
//                byte[] bytes = exchange.getIn().getBody(byte[].class);
//                req = builder
//                        .header("Content-Type", "application/octet-stream")
//                        .PUT(HttpRequest.BodyPublishers.ofByteArray(bytes != null ? bytes : new byte[0])).build();
//                break;
//            }
//            default: {
//                req = builder.GET().build();
//                break;
//            }
//        }
//
//        HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
//        exchange.getIn().setBody(resp.body());
//        exchange.getIn().setHeader(Exchange.HTTP_RESPONSE_CODE, resp.statusCode());
//    }
//
//    // =========================================================================
//    //  CAMEL ROUTES
//    // =========================================================================
//    @Bean
//    public RouteBuilder sharepointRoutes() {
//        return new RouteBuilder() {
//            @Override
//            public void configure() {
//
//                onException(IllegalArgumentException.class)
//                        .handled(true)
//                        .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(400))
//                        .setBody(simple("{\"status\":\"error\",\"message\":\"${exception.message}\"}"))
//                        .log(LoggingLevel.WARN, "Validation: ${exception.message}");
//
//                onException(Exception.class)
//                        .handled(true)
//                        .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(500))
//                        .setBody(simple("{\"status\":\"error\",\"message\":\"${exception.message}\"}"))
//                        .log(LoggingLevel.ERROR, "Error: ${exception.message}");
//
//                // ── Token Route ───────────────────────────────────────────────
//                from("direct:spGetToken")
//                        .routeId("sp-get-token")
//                        .process(exchange -> exchange.getIn().setHeader("BearerToken", getToken()));
//
//                // ── Main Dispatch ─────────────────────────────────────────────
//                from("direct:handleSharepoint")
//                        .routeId("sp-handler")
//                        .process(exchange -> {
//                            Map<String, Object> payload = exchange.getIn().getBody(Map.class);
//                            if (payload == null || payload.isEmpty())
//                                throw new IllegalArgumentException("Payload is empty");
//
//                            String op = (String) payload.get("object");
//                            if (op == null || op.isBlank())
//                                throw new IllegalArgumentException("Missing: object (operation)");
//
//                            exchange.getIn().setHeader("spOperation",  op);
//                            exchange.getIn().setHeader("siteId",       payload.get("siteId"));
//                            exchange.getIn().setHeader("listId",       payload.get("listId"));
//                            exchange.getIn().setHeader("itemId",       payload.get("itemId"));
//                            exchange.getIn().setHeader("driveId",      payload.get("driveId"));
//                            exchange.getIn().setHeader("filePath",     payload.get("filePath"));
//                            exchange.getIn().setHeader("fileName",     payload.get("fileName"));
//                            exchange.getIn().setHeader("filterQuery",  payload.get("filterQuery"));
//                            exchange.getIn().setHeader("selectFields", payload.get("selectFields"));
//                            exchange.getIn().setHeader("searchQuery",  payload.get("searchQuery"));
//                            exchange.getIn().setHeader("spTop",        payload.getOrDefault("top", "100").toString());
//                            exchange.getIn().setHeader("spPaginate",   payload.getOrDefault("paginate", "false").toString());
//
//                            Object fields = payload.get("fields");
//                            exchange.getIn().setBody(fields != null
//                                    ? MAPPER.writeValueAsString(Map.of("fields", fields)) : null);
//
//                            if (payload.get("fileContent") != null)
//                                exchange.setProperty("spFileContent", payload.get("fileContent").toString());
//                        })
//                        .to("direct:spGetToken")
//                        .choice()
//                        .when(header("spOperation").isEqualTo("site:search"))   .to("direct:sp-site-search")
//                        .when(header("spOperation").isEqualTo("drive:list"))    .to("direct:sp-drive-list")
//                        .when(header("spOperation").isEqualTo("file:download")) .to("direct:sp-file-download")
//                        .when(header("spOperation").isEqualTo("file:upload"))   .to("direct:sp-file-upload")
//                        .when(header("spOperation").isEqualTo("file:update"))   .to("direct:sp-file-update")
//                        .when(header("spOperation").isEqualTo("item:create"))   .to("direct:sp-item-create")
//                        .when(header("spOperation").isEqualTo("item:upsert"))   .to("direct:sp-item-upsert")
//                        .when(header("spOperation").isEqualTo("item:delete"))   .to("direct:sp-item-delete")
//                        .when(header("spOperation").isEqualTo("item:get"))      .to("direct:sp-item-get")
//                        .when(header("spOperation").isEqualTo("item:getMany"))  .to("direct:sp-item-getMany")
//                        .when(header("spOperation").isEqualTo("item:update"))   .to("direct:sp-item-update")
//                        .when(header("spOperation").isEqualTo("list:get"))      .to("direct:sp-list-get")
//                        .when(header("spOperation").isEqualTo("list:getMany"))  .to("direct:sp-list-getMany")
//                        .otherwise()
//                        .setBody(simple("{\"status\":\"error\",\"message\":\"Unknown operation: ${header.spOperation}\"}"))
//                        .end();
//
//                // ── Site Search ───────────────────────────────────────────────
//                from("direct:sp-site-search").routeId("sp-site-search")
//                        .process(exchange -> {
//                            String q = exchange.getIn().getHeader("searchQuery", String.class);
//                            if (q == null || q.isBlank()) q = "*";
//                            setGetHeaders(exchange);
//                            exchange.getIn().setHeader("spGraphUrl",
//                                    GRAPH_BASE + "/sites?search=" + enc(q));
//                        })
//                        .process(SharePointApp::callGraph)
//                        .log("Site search done");
//
//                // ── Drive List ────────────────────────────────────────────────
//                from("direct:sp-drive-list").routeId("sp-drive-list")
//                        .process(exchange -> {
//                            require(exchange, "siteId", "siteId required for drive:list");
//                            setGetHeaders(exchange);
//                            exchange.getIn().setHeader("spGraphUrl",
//                                    GRAPH_BASE + "/sites/" + exchange.getIn().getHeader("siteId") + "/drives");
//                        })
//                        .process(SharePointApp::callGraph)
//                        .log("Drives listed");
//
//                // ── File Download ─────────────────────────────────────────────
//                from("direct:sp-file-download").routeId("sp-file-download")
//                        .process(exchange -> {
//                            require(exchange, "driveId",  "driveId required");
//                            require(exchange, "filePath", "filePath required");
//                            setGetHeaders(exchange);
//                            exchange.getIn().setHeader("spGraphUrl",
//                                    GRAPH_BASE + "/drives/" + exchange.getIn().getHeader("driveId")
//                                            + "/root:" + exchange.getIn().getHeader("filePath") + ":/content");
//                        })
//                        .process(SharePointApp::callGraph)
//                        .log("File downloaded");
//
//                // ── File Upload ───────────────────────────────────────────────
//                from("direct:sp-file-upload").routeId("sp-file-upload")
//                        .process(exchange -> {
//                            require(exchange, "driveId",  "driveId required");
//                            require(exchange, "filePath", "filePath required");
//                            require(exchange, "fileName", "fileName required");
//                            if (exchange.getProperty("spFileContent") == null)
//                                throw new IllegalArgumentException("fileContent required");
//                            exchange.getIn().setHeader(Exchange.HTTP_METHOD, "PUT");
//                            exchange.getIn().setHeader("Authorization", bearer(exchange));
//                            exchange.getIn().setBody(Base64.getDecoder()
//                                    .decode(exchange.getProperty("spFileContent", String.class)));
//                            exchange.getIn().setHeader("spGraphUrl",
//                                    GRAPH_BASE + "/drives/" + exchange.getIn().getHeader("driveId")
//                                            + "/root:" + exchange.getIn().getHeader("filePath")
//                                            + "/" + exchange.getIn().getHeader("fileName") + ":/content");
//                        })
//                        .process(SharePointApp::callGraph)
//                        .setBody(simple("{\"status\":\"success\",\"operation\":\"file:upload\",\"fileName\":\"${header.fileName}\"}"))
//                        .log("File uploaded");
//
//                // ── File Update ───────────────────────────────────────────────
//                from("direct:sp-file-update").routeId("sp-file-update")
//                        .process(exchange -> {
//                            require(exchange, "driveId",  "driveId required");
//                            require(exchange, "filePath", "filePath required");
//                            if (exchange.getProperty("spFileContent") == null)
//                                throw new IllegalArgumentException("fileContent required");
//                            exchange.getIn().setHeader(Exchange.HTTP_METHOD, "PUT");
//                            exchange.getIn().setHeader("Authorization", bearer(exchange));
//                            exchange.getIn().setBody(Base64.getDecoder()
//                                    .decode(exchange.getProperty("spFileContent", String.class)));
//                            exchange.getIn().setHeader("spGraphUrl",
//                                    GRAPH_BASE + "/drives/" + exchange.getIn().getHeader("driveId")
//                                            + "/root:" + exchange.getIn().getHeader("filePath") + ":/content");
//                        })
//                        .process(SharePointApp::callGraph)
//                        .setBody(simple("{\"status\":\"success\",\"operation\":\"file:update\",\"filePath\":\"${header.filePath}\"}"))
//                        .log("File updated");
//
//                // ── Item Create ───────────────────────────────────────────────
//                from("direct:sp-item-create").routeId("sp-item-create")
//                        .process(exchange -> {
//                            require(exchange, "siteId", "siteId required");
//                            require(exchange, "listId", "listId required");
//                            setPostHeaders(exchange);
//                            exchange.getIn().setHeader("spGraphUrl",
//                                    GRAPH_BASE + "/sites/" + exchange.getIn().getHeader("siteId")
//                                            + "/lists/" + exchange.getIn().getHeader("listId")
//                                            + "/items?$expand=fields");
//                        })
//                        .process(SharePointApp::callGraph)
//                        .log("Item created");
//
//                // ── Item Upsert ───────────────────────────────────────────────
//                from("direct:sp-item-upsert").routeId("sp-item-upsert")
//                        .process(exchange -> {
//                            require(exchange, "siteId", "siteId required");
//                            require(exchange, "listId", "listId required");
//                            exchange.getIn().setHeader("Authorization", bearer(exchange));
//                            exchange.getIn().setHeader("Content-Type", "application/json");
//                        })
//                        .choice()
//                        .when(header("itemId").isNotNull())
//                        .process(exchange -> {
//                            exchange.getIn().setHeader(Exchange.HTTP_METHOD, "PATCH");
//                            exchange.getIn().setHeader("spGraphUrl",
//                                    GRAPH_BASE + "/sites/" + exchange.getIn().getHeader("siteId")
//                                            + "/lists/" + exchange.getIn().getHeader("listId")
//                                            + "/items/" + exchange.getIn().getHeader("itemId") + "/fields");
//                        })
//                        .process(SharePointApp::callGraph)
//                        .setBody(simple("{\"status\":\"success\",\"action\":\"updated\",\"itemId\":\"${header.itemId}\"}"))
//                        .otherwise()
//                        .process(exchange -> {
//                            exchange.getIn().setHeader(Exchange.HTTP_METHOD, "POST");
//                            exchange.getIn().setHeader("spGraphUrl",
//                                    GRAPH_BASE + "/sites/" + exchange.getIn().getHeader("siteId")
//                                            + "/lists/" + exchange.getIn().getHeader("listId") + "/items");
//                        })
//                        .process(SharePointApp::callGraph)
//                        .setBody(simple("{\"status\":\"success\",\"action\":\"created\"}"))
//                        .end()
//                        .log("Upsert done");
//
//                // ── Item Delete ───────────────────────────────────────────────
//                from("direct:sp-item-delete").routeId("sp-item-delete")
//                        .process(exchange -> {
//                            require(exchange, "siteId", "siteId required");
//                            require(exchange, "listId", "listId required");
//                            require(exchange, "itemId", "itemId required");
//                            exchange.getIn().setHeader(Exchange.HTTP_METHOD, "DELETE");
//                            exchange.getIn().setHeader("Authorization", bearer(exchange));
//                            exchange.getIn().setBody(null);
//                            exchange.getIn().setHeader("spGraphUrl",
//                                    GRAPH_BASE + "/sites/" + exchange.getIn().getHeader("siteId")
//                                            + "/lists/" + exchange.getIn().getHeader("listId")
//                                            + "/items/" + exchange.getIn().getHeader("itemId"));
//                        })
//                        .process(SharePointApp::callGraph)
//                        .setBody(simple("{\"status\":\"success\",\"operation\":\"item:delete\",\"itemId\":\"${header.itemId}\"}"))
//                        .log("Item deleted");
//
//                // ── Item Get ──────────────────────────────────────────────────
//                from("direct:sp-item-get").routeId("sp-item-get")
//                        .process(exchange -> {
//                            require(exchange, "siteId", "siteId required");
//                            require(exchange, "listId", "listId required");
//                            require(exchange, "itemId", "itemId required");
//                            setGetHeaders(exchange);
//                            StringBuilder url = new StringBuilder(GRAPH_BASE)
//                                    .append("/sites/").append(exchange.getIn().getHeader("siteId"))
//                                    .append("/lists/").append(exchange.getIn().getHeader("listId"))
//                                    .append("/items/").append(exchange.getIn().getHeader("itemId"))
//                                    .append("?$expand=fields");
//                            String sel = exchange.getIn().getHeader("selectFields", String.class);
//                            if (sel != null && !sel.isBlank()) url.append("&$select=").append(enc(sel));
//                            exchange.getIn().setHeader("spGraphUrl", url.toString());
//                        })
//                        .process(SharePointApp::callGraph)
//                        .log("Item retrieved");
//
//                // ── Item GetMany (with auto-pagination) ───────────────────────
//                from("direct:sp-item-getMany").routeId("sp-item-getMany")
//                        .process(exchange -> {
//                            require(exchange, "siteId", "siteId required");
//                            require(exchange, "listId", "listId required");
//                            setGetHeaders(exchange);
//                            StringBuilder url = new StringBuilder(GRAPH_BASE)
//                                    .append("/sites/").append(exchange.getIn().getHeader("siteId"))
//                                    .append("/lists/").append(exchange.getIn().getHeader("listId"))
//                                    .append("/items?$expand=fields")
//                                    .append("&$top=").append(exchange.getIn().getHeader("spTop"));
//                            String filter = exchange.getIn().getHeader("filterQuery", String.class);
//                            if (filter != null && !filter.isBlank()) url.append("&$filter=").append(enc(filter));
//                            String sel = exchange.getIn().getHeader("selectFields", String.class);
//                            if (sel != null && !sel.isBlank()) url.append("&$select=").append(enc(sel));
//                            exchange.getIn().setHeader("spGraphUrl", url.toString());
//
//                            if ("true".equalsIgnoreCase(exchange.getIn().getHeader("spPaginate", String.class))) {
//                                List<Object> allItems = new ArrayList<>();
//                                String nextUrl = url.toString();
//                                String token   = exchange.getIn().getHeader("BearerToken", String.class);
//                                HttpClient http = HttpClient.newHttpClient();
//                                while (nextUrl != null) {
//                                    HttpRequest req = HttpRequest.newBuilder()
//                                            .uri(URI.create(nextUrl))
//                                            .header("Authorization", "Bearer " + token)
//                                            .GET().build();
//                                    HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
//                                    JsonNode page = MAPPER.readTree(resp.body());
//                                    if (page.has("value")) page.get("value").forEach(allItems::add);
//                                    nextUrl = page.has("@odata.nextLink")
//                                            ? page.get("@odata.nextLink").asText() : null;
//                                }
//                                exchange.getIn().setBody(MAPPER.writeValueAsString(
//                                        Map.of("value", allItems, "count", allItems.size())));
//                                exchange.setProperty("paginationDone", true);
//                            }
//                        })
//                        .choice()
//                        .when(exchangeProperty("paginationDone").isEqualTo(true))
//                        .log("Paginated fetch complete")
//                        .otherwise()
//                        .process(SharePointApp::callGraph)
//                        .log("Items fetched")
//                        .end();
//
//                // ── Item Update ───────────────────────────────────────────────
//                from("direct:sp-item-update").routeId("sp-item-update")
//                        .process(exchange -> {
//                            require(exchange, "siteId", "siteId required");
//                            require(exchange, "listId", "listId required");
//                            require(exchange, "itemId", "itemId required");
//                            exchange.getIn().setHeader(Exchange.HTTP_METHOD, "PATCH");
//                            exchange.getIn().setHeader("Authorization", bearer(exchange));
//                            exchange.getIn().setHeader("Content-Type", "application/json");
//                            exchange.getIn().setHeader("spGraphUrl",
//                                    GRAPH_BASE + "/sites/" + exchange.getIn().getHeader("siteId")
//                                            + "/lists/" + exchange.getIn().getHeader("listId")
//                                            + "/items/" + exchange.getIn().getHeader("itemId") + "/fields");
//                        })
//                        .process(SharePointApp::callGraph)
//                        .setBody(simple("{\"status\":\"success\",\"operation\":\"item:update\",\"itemId\":\"${header.itemId}\"}"))
//                        .log("Item updated");
//
//                // ── List Get ──────────────────────────────────────────────────
//                from("direct:sp-list-get").routeId("sp-list-get")
//                        .process(exchange -> {
//                            require(exchange, "siteId", "siteId required");
//                            require(exchange, "listId", "listId required");
//                            setGetHeaders(exchange);
//                            exchange.getIn().setHeader("spGraphUrl",
//                                    GRAPH_BASE + "/sites/" + exchange.getIn().getHeader("siteId")
//                                            + "/lists/" + exchange.getIn().getHeader("listId"));
//                        })
//                        .process(SharePointApp::callGraph)
//                        .log("List retrieved");
//
//                // ── List GetMany ──────────────────────────────────────────────
//                from("direct:sp-list-getMany").routeId("sp-list-getMany")
//                        .process(exchange -> {
//                            require(exchange, "siteId", "siteId required");
//                            setGetHeaders(exchange);
//                            StringBuilder url = new StringBuilder(GRAPH_BASE)
//                                    .append("/sites/").append(exchange.getIn().getHeader("siteId"))
//                                    .append("/lists?$top=").append(exchange.getIn().getHeader("spTop"));
//                            String filter = exchange.getIn().getHeader("filterQuery", String.class);
//                            if (filter != null && !filter.isBlank()) url.append("&$filter=").append(enc(filter));
//                            exchange.getIn().setHeader("spGraphUrl", url.toString());
//                        })
//                        .process(SharePointApp::callGraph)
//                        .log("Lists retrieved");
//            }
//
//            // ── Helpers ───────────────────────────────────────────────────────
//            private void setGetHeaders(Exchange ex) {
//                ex.getIn().setHeader(Exchange.HTTP_METHOD, "GET");
//                ex.getIn().setHeader("Authorization", bearer(ex));
//                ex.getIn().setBody(null);
//            }
//
//            private void setPostHeaders(Exchange ex) {
//                ex.getIn().setHeader(Exchange.HTTP_METHOD, "POST");
//                ex.getIn().setHeader("Authorization", bearer(ex));
//                ex.getIn().setHeader("Content-Type", "application/json");
//            }
//
//            private String bearer(Exchange ex) {
//                return "Bearer " + ex.getIn().getHeader("BearerToken", String.class);
//            }
//
//            private void require(Exchange ex, String key, String msg) {
//                Object v = ex.getIn().getHeader(key);
//                if (v == null || v.toString().isBlank()) throw new IllegalArgumentException(msg);
//            }
//
//            private String enc(String v) {
//                return URLEncoder.encode(v, StandardCharsets.UTF_8);
//            }
//        };
//    }
//
//    // =========================================================================
//    //  REST ENDPOINTS
//    // =========================================================================
//    private final ProducerTemplate producerTemplate;
//
//    public SharePointApp(ProducerTemplate producerTemplate) {
//        this.producerTemplate = producerTemplate;
//    }
//
//    @GetMapping("/test")
//    public ResponseEntity<String> test() {
//        try {
//            String token = getToken();
//            HttpClient http = HttpClient.newHttpClient();
//            HttpRequest req = HttpRequest.newBuilder()
//                    .uri(URI.create(GRAPH_BASE + "/me"))
//                    .header("Authorization", "Bearer " + token)
//                    .GET().build();
//            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
//            JsonNode me = MAPPER.readTree(resp.body());
//            String name  = me.has("displayName") ? me.get("displayName").asText() : "unknown";
//            String email = me.has("mail")        ? me.get("mail").asText()        : "unknown";
//            return ResponseEntity.ok(
//                    "{\"status\":\"SUCCESS\","
//                            + "\"message\":\"SharePoint connected!\","
//                            + "\"name\":\"" + name + "\","
//                            + "\"email\":\"" + email + "\","
//                            + "\"tenant\":\"" + TENANT_ID + "\"}");
//        } catch (Exception e) {
//            return ResponseEntity.status(500).body(
//                    "{\"status\":\"FAILED\",\"error\":\"" + e.getMessage() + "\","
//                            + "\"hint\":\"Change AUTH_MODE to device_code and re-authenticate\"}");
//        }
//    }
//
//    @GetMapping("/sites")
//    public ResponseEntity<String> sites(@RequestParam(defaultValue = "*") String q) {
//        String result = producerTemplate.requestBody("direct:handleSharepoint",
//                Map.of("object", "site:search", "searchQuery", q), String.class);
//        return ResponseEntity.ok(result);
//    }
//
//    @GetMapping("/drives")
//    public ResponseEntity<String> drives(@RequestParam String siteId) {
//        String result = producerTemplate.requestBody("direct:handleSharepoint",
//                Map.of("object", "drive:list", "siteId", siteId), String.class);
//        return ResponseEntity.ok(result);
//    }
//
//    @GetMapping("/items")
//    public ResponseEntity<String> items(
//            @RequestParam String siteId,
//            @RequestParam String listId,
//            @RequestParam(defaultValue = "100")   String top,
//            @RequestParam(defaultValue = "")      String filter,
//            @RequestParam(defaultValue = "false") String paginate) {
//        String result = producerTemplate.requestBody("direct:handleSharepoint",
//                Map.of("object", "item:getMany",
//                        "siteId", siteId, "listId", listId,
//                        "top", top, "filterQuery", filter, "paginate", paginate), String.class);
//        return ResponseEntity.ok(result);
//    }
//
//    @PostMapping
//    public ResponseEntity<String> handle(@RequestBody Map<String, Object> payload) {
//        String result = producerTemplate.requestBody("direct:handleSharepoint", payload, String.class);
//        return ResponseEntity.ok(result);
//    }
//
//    // =========================================================================
//    //  TOKEN MANAGEMENT
//    // =========================================================================
//    public static synchronized String getToken() throws Exception {
//        if (cachedToken != null && Instant.now().isBefore(tokenExpiry.minusSeconds(60)))
//            return cachedToken;
//
//        return switch (AUTH_MODE) {
//            case "password"           -> tokenByPassword();
//            case "device_code"        -> tokenByDeviceCode();
//            case "client_credentials" -> tokenByClientCredentials();
//            default -> throw new IllegalArgumentException("Unknown AUTH_MODE: " + AUTH_MODE);
//        };
//    }
//
//    private static String tokenByPassword() throws Exception {
//        PublicClientApplication app = PublicClientApplication.builder(PUBLIC_CLIENT_ID)
//                .authority(AUTHORITY).build();
//        IAuthenticationResult r = app.acquireToken(
//                UserNamePasswordParameters.builder(SCOPES, USERNAME, PASSWORD.toCharArray()).build()
//        ).join();
//        return cache(r.accessToken(), r.expiresOnDate().toInstant());
//    }
//
//    private static String tokenByDeviceCode() throws Exception {
//        PublicClientApplication app = PublicClientApplication.builder(PUBLIC_CLIENT_ID)
//                .authority(AUTHORITY).build();
//        IAuthenticationResult r = app.acquireToken(
//                DeviceCodeFlowParameters.builder(SCOPES, dc -> {
//                    System.out.println("\n============================================");
//                    System.out.println("  ACTION REQUIRED — Login to SharePoint:");
//                    System.out.println("  " + dc.message());
//                    System.out.println("============================================\n");
//                }).build()
//        ).join();
//        return cache(r.accessToken(), r.expiresOnDate().toInstant());
//    }
//
//    private static String tokenByClientCredentials() throws Exception {
//        String body = "grant_type=client_credentials"
//                + "&client_id="     + enc(CLIENT_ID)
//                + "&client_secret=" + enc(CLIENT_SECRET)
//                + "&scope="         + enc("https://graph.microsoft.com/.default");
//        HttpClient http = HttpClient.newHttpClient();
//        HttpRequest req = HttpRequest.newBuilder()
//                .uri(URI.create(TOKEN_ENDPOINT))
//                .header("Content-Type", "application/x-www-form-urlencoded")
//                .POST(HttpRequest.BodyPublishers.ofString(body)).build();
//        HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
//        JsonNode json = MAPPER.readTree(resp.body());
//        if (!json.has("access_token"))
//            throw new RuntimeException("Token failed: " + resp.body());
//        long exp = json.has("expires_in") ? json.get("expires_in").asLong() : 3600;
//        return cache(json.get("access_token").asText(), Instant.now().plusSeconds(exp));
//    }
//
//    private static String cache(String token, Instant expiry) {
//        cachedToken = token;
//        tokenExpiry = expiry;
//        System.out.println("✅ SharePoint token obtained successfully");
//        return token;
//    }
//
//    private static String enc(String v) {
//        return URLEncoder.encode(v, StandardCharsets.UTF_8);
//    }
//}



//package com.example.demo_wanaku.sharepoint.route;
//
//import com.fasterxml.jackson.databind.JsonNode;
//import com.fasterxml.jackson.databind.ObjectMapper;
//import com.microsoft.aad.msal4j.*;
//import org.apache.camel.Exchange;
//import org.apache.camel.LoggingLevel;
//import org.apache.camel.ProducerTemplate;
//import org.apache.camel.builder.RouteBuilder;
//import org.springframework.boot.SpringApplication;
//import org.springframework.boot.autoconfigure.SpringBootApplication;
//import org.springframework.context.annotation.Bean;
//import org.springframework.http.ResponseEntity;
//import org.springframework.web.bind.annotation.*;
//
//import java.net.URI;
//import java.net.URLEncoder;
//import java.net.http.HttpClient;
//import java.net.http.HttpRequest;
//import java.net.http.HttpResponse;
//import java.nio.charset.StandardCharsets;
//import java.time.Instant;
//import java.util.*;
//
//@SpringBootApplication(exclude = {
//        org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration.class,
//        org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration.class,
//        org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration.class,
//        org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration.class
//})
//@RestController
//@RequestMapping("/sharepoint")
//public class SharePointApp {
//
//    // =========================================================================
//    //  CONFIG
//    // =========================================================================
//    private static final String TENANT_ID        = "c14ed7e0-ebc9-4561-aeb9-db8229535797";
//    private static final String USERNAME         = "vasugi@eminds.ai";
//    private static final String PASSWORD         = "Vasu#2001";
//
//    // Auth mode: "password" | "device_code" | "client_credentials"
//    private static final String AUTH_MODE        = "device_code";
//
//    private static final String CLIENT_ID        = "";
//    private static final String CLIENT_SECRET    = "";
//    private static final String PUBLIC_CLIENT_ID = "14d82eec-204b-4c2f-b7e8-296a70dab67e";
//    private static final String AUTHORITY        = "https://login.microsoftonline.com/" + TENANT_ID;
//    private static final String TOKEN_ENDPOINT   = AUTHORITY + "/oauth2/v2.0/token";
//    private static final String GRAPH_BASE       = "https://graph.microsoft.com/v1.0";
//
//    // ★ Using .default scope — NO admin approval needed
//    //   Works with whatever permissions your account already has in SharePoint
//    //   After IT admin approves your request, switch to explicit scopes:
//    //   "User.Read", "Sites.Read.All", "Sites.ReadWrite.All", "Files.ReadWrite.All"
//    private static final Set<String> SCOPES = Collections.singleton(
//            "https://graph.microsoft.com/.default"
//    );
//
//    private static final ObjectMapper MAPPER = new ObjectMapper();
//
//    // Token cache — null forces fresh login on every app restart
//    private static String  cachedToken = null;
//    private static Instant tokenExpiry = Instant.EPOCH;
//
//    // =========================================================================
//    //  MAIN
//    // =========================================================================
//    public static void main(String[] args) {
//        SpringApplication.run(SharePointApp.class, args);
//    }
//
//    // =========================================================================
//    //  GRAPH HTTP HELPER
//    //  Direct Java HttpClient — no Camel HTTP component
//    //  Fixes the ?bridgeEndpoint=true URL pollution bug
//    // =========================================================================
//    private static void callGraph(Exchange exchange) throws Exception {
//        String url    = exchange.getIn().getHeader("spGraphUrl", String.class);
//        String method = exchange.getIn().getHeader(Exchange.HTTP_METHOD, "GET", String.class);
//        String token  = exchange.getIn().getHeader("BearerToken", String.class);
//
//        HttpClient http = HttpClient.newHttpClient();
//        HttpRequest.Builder builder = HttpRequest.newBuilder()
//                .uri(URI.create(url))
//                .header("Authorization", "Bearer " + token)
//                .header("Content-Type", "application/json");
//
//        HttpRequest req;
//        switch (method.toUpperCase()) {
//            case "POST": {
//                String body = exchange.getIn().getBody(String.class);
//                req = builder.POST(
//                        HttpRequest.BodyPublishers.ofString(
//                                body != null ? body : "{}")).build();
//                break;
//            }
//            case "PATCH": {
//                String body = exchange.getIn().getBody(String.class);
//                req = builder.method("PATCH",
//                        HttpRequest.BodyPublishers.ofString(
//                                body != null ? body : "{}")).build();
//                break;
//            }
//            case "DELETE": {
//                req = builder.DELETE().build();
//                break;
//            }
//            case "PUT": {
//                byte[] bytes = exchange.getIn().getBody(byte[].class);
//                req = builder
//                        .header("Content-Type", "application/octet-stream")
//                        .PUT(HttpRequest.BodyPublishers.ofByteArray(
//                                bytes != null ? bytes : new byte[0])).build();
//                break;
//            }
//            default: {
//                req = builder.GET().build();
//                break;
//            }
//        }
//
//        HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
//        exchange.getIn().setBody(resp.body());
//        exchange.getIn().setHeader(Exchange.HTTP_RESPONSE_CODE, resp.statusCode());
//    }
//
//    // =========================================================================
//    //  CAMEL ROUTES
//    // =========================================================================
//    @Bean
//    public RouteBuilder sharepointRoutes() {
//        return new RouteBuilder() {
//            @Override
//            public void configure() {
//
//                onException(IllegalArgumentException.class)
//                        .handled(true)
//                        .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(400))
//                        .setBody(simple(
//                                "{\"status\":\"error\",\"message\":\"${exception.message}\"}"))
//                        .log(LoggingLevel.WARN, "Validation: ${exception.message}");
//
//                onException(Exception.class)
//                        .handled(true)
//                        .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(500))
//                        .setBody(simple(
//                                "{\"status\":\"error\",\"message\":\"${exception.message}\"}"))
//                        .log(LoggingLevel.ERROR, "Error: ${exception.message}");
//
//                // ── Token Route ───────────────────────────────────────────────
//                from("direct:spGetToken")
//                        .routeId("sp-get-token")
//                        .process(exchange -> exchange.getIn()
//                                .setHeader("BearerToken", getToken()));
//
//                // ── Main Dispatch ─────────────────────────────────────────────
//                from("direct:handleSharepoint")
//                        .routeId("sp-handler")
//                        .process(exchange -> {
//                            Map<String, Object> payload = exchange.getIn().getBody(Map.class);
//                            if (payload == null || payload.isEmpty())
//                                throw new IllegalArgumentException("Payload is empty");
//
//                            String op = (String) payload.get("object");
//                            if (op == null || op.isBlank())
//                                throw new IllegalArgumentException("Missing: object (operation)");
//
//                            exchange.getIn().setHeader("spOperation",  op);
//                            exchange.getIn().setHeader("siteId",       payload.get("siteId"));
//                            exchange.getIn().setHeader("listId",       payload.get("listId"));
//                            exchange.getIn().setHeader("itemId",       payload.get("itemId"));
//                            exchange.getIn().setHeader("driveId",      payload.get("driveId"));
//                            exchange.getIn().setHeader("filePath",     payload.get("filePath"));
//                            exchange.getIn().setHeader("fileName",     payload.get("fileName"));
//                            exchange.getIn().setHeader("filterQuery",  payload.get("filterQuery"));
//                            exchange.getIn().setHeader("selectFields", payload.get("selectFields"));
//                            exchange.getIn().setHeader("searchQuery",  payload.get("searchQuery"));
//                            exchange.getIn().setHeader("spTop",
//                                    payload.getOrDefault("top", "100").toString());
//                            exchange.getIn().setHeader("spPaginate",
//                                    payload.getOrDefault("paginate", "false").toString());
//
//                            Object fields = payload.get("fields");
//                            exchange.getIn().setBody(fields != null
//                                    ? MAPPER.writeValueAsString(Map.of("fields", fields)) : null);
//
//                            if (payload.get("fileContent") != null)
//                                exchange.setProperty("spFileContent",
//                                        payload.get("fileContent").toString());
//                        })
//                        .to("direct:spGetToken")
//                        .choice()
//                        .when(header("spOperation").isEqualTo("site:search"))
//                        .to("direct:sp-site-search")
//                        .when(header("spOperation").isEqualTo("drive:list"))
//                        .to("direct:sp-drive-list")
//                        .when(header("spOperation").isEqualTo("file:download"))
//                        .to("direct:sp-file-download")
//                        .when(header("spOperation").isEqualTo("file:upload"))
//                        .to("direct:sp-file-upload")
//                        .when(header("spOperation").isEqualTo("file:update"))
//                        .to("direct:sp-file-update")
//                        .when(header("spOperation").isEqualTo("item:create"))
//                        .to("direct:sp-item-create")
//                        .when(header("spOperation").isEqualTo("item:upsert"))
//                        .to("direct:sp-item-upsert")
//                        .when(header("spOperation").isEqualTo("item:delete"))
//                        .to("direct:sp-item-delete")
//                        .when(header("spOperation").isEqualTo("item:get"))
//                        .to("direct:sp-item-get")
//                        .when(header("spOperation").isEqualTo("item:getMany"))
//                        .to("direct:sp-item-getMany")
//                        .when(header("spOperation").isEqualTo("item:update"))
//                        .to("direct:sp-item-update")
//                        .when(header("spOperation").isEqualTo("list:get"))
//                        .to("direct:sp-list-get")
//                        .when(header("spOperation").isEqualTo("list:getMany"))
//                        .to("direct:sp-list-getMany")
//                        .otherwise()
//                        .setBody(simple(
//                                "{\"status\":\"error\","
//                                        + "\"message\":\"Unknown operation: ${header.spOperation}\"}"))
//                        .end();
//
//                // ── Site Search ───────────────────────────────────────────────
//                from("direct:sp-site-search").routeId("sp-site-search")
//                        .process(exchange -> {
//                            String q = exchange.getIn().getHeader("searchQuery", String.class);
//                            if (q == null || q.isBlank()) q = "*";
//                            setGetHeaders(exchange);
//                            exchange.getIn().setHeader("spGraphUrl",
//                                    GRAPH_BASE + "/sites?search=" + enc(q));
//                        })
//                        .process(SharePointApp::callGraph)
//                        .log("Site search done");
//
//                // ── Drive List ────────────────────────────────────────────────
//                from("direct:sp-drive-list").routeId("sp-drive-list")
//                        .process(exchange -> {
//                            require(exchange, "siteId", "siteId required for drive:list");
//                            setGetHeaders(exchange);
//                            exchange.getIn().setHeader("spGraphUrl",
//                                    GRAPH_BASE + "/sites/"
//                                            + exchange.getIn().getHeader("siteId") + "/drives");
//                        })
//                        .process(SharePointApp::callGraph)
//                        .log("Drives listed");
//
//                // ── File Download ─────────────────────────────────────────────
//                from("direct:sp-file-download").routeId("sp-file-download")
//                        .process(exchange -> {
//                            require(exchange, "driveId",  "driveId required");
//                            require(exchange, "filePath", "filePath required");
//                            setGetHeaders(exchange);
//                            exchange.getIn().setHeader("spGraphUrl",
//                                    GRAPH_BASE + "/drives/"
//                                            + exchange.getIn().getHeader("driveId")
//                                            + "/root:" + exchange.getIn().getHeader("filePath")
//                                            + ":/content");
//                        })
//                        .process(SharePointApp::callGraph)
//                        .log("File downloaded");
//
//                // ── File Upload ───────────────────────────────────────────────
//                from("direct:sp-file-upload").routeId("sp-file-upload")
//                        .process(exchange -> {
//                            require(exchange, "driveId",  "driveId required");
//                            require(exchange, "filePath", "filePath required");
//                            require(exchange, "fileName", "fileName required");
//                            if (exchange.getProperty("spFileContent") == null)
//                                throw new IllegalArgumentException("fileContent required");
//                            exchange.getIn().setHeader(Exchange.HTTP_METHOD, "PUT");
//                            exchange.getIn().setHeader("Authorization", bearer(exchange));
//                            exchange.getIn().setBody(Base64.getDecoder()
//                                    .decode(exchange.getProperty("spFileContent", String.class)));
//                            exchange.getIn().setHeader("spGraphUrl",
//                                    GRAPH_BASE + "/drives/"
//                                            + exchange.getIn().getHeader("driveId")
//                                            + "/root:" + exchange.getIn().getHeader("filePath")
//                                            + "/" + exchange.getIn().getHeader("fileName")
//                                            + ":/content");
//                        })
//                        .process(SharePointApp::callGraph)
//                        .setBody(simple(
//                                "{\"status\":\"success\","
//                                        + "\"operation\":\"file:upload\","
//                                        + "\"fileName\":\"${header.fileName}\"}"))
//                        .log("File uploaded");
//
//                // ── File Update ───────────────────────────────────────────────
//                from("direct:sp-file-update").routeId("sp-file-update")
//                        .process(exchange -> {
//                            require(exchange, "driveId",  "driveId required");
//                            require(exchange, "filePath", "filePath required");
//                            if (exchange.getProperty("spFileContent") == null)
//                                throw new IllegalArgumentException("fileContent required");
//                            exchange.getIn().setHeader(Exchange.HTTP_METHOD, "PUT");
//                            exchange.getIn().setHeader("Authorization", bearer(exchange));
//                            exchange.getIn().setBody(Base64.getDecoder()
//                                    .decode(exchange.getProperty("spFileContent", String.class)));
//                            exchange.getIn().setHeader("spGraphUrl",
//                                    GRAPH_BASE + "/drives/"
//                                            + exchange.getIn().getHeader("driveId")
//                                            + "/root:" + exchange.getIn().getHeader("filePath")
//                                            + ":/content");
//                        })
//                        .process(SharePointApp::callGraph)
//                        .setBody(simple(
//                                "{\"status\":\"success\","
//                                        + "\"operation\":\"file:update\","
//                                        + "\"filePath\":\"${header.filePath}\"}"))
//                        .log("File updated");
//
//                // ── Item Create ───────────────────────────────────────────────
//                from("direct:sp-item-create").routeId("sp-item-create")
//                        .process(exchange -> {
//                            require(exchange, "siteId", "siteId required");
//                            require(exchange, "listId", "listId required");
//                            setPostHeaders(exchange);
//                            exchange.getIn().setHeader("spGraphUrl",
//                                    GRAPH_BASE + "/sites/"
//                                            + exchange.getIn().getHeader("siteId")
//                                            + "/lists/"
//                                            + exchange.getIn().getHeader("listId")
//                                            + "/items?$expand=fields");
//                        })
//                        .process(SharePointApp::callGraph)
//                        .log("Item created");
//
//                // ── Item Upsert ───────────────────────────────────────────────
//                from("direct:sp-item-upsert").routeId("sp-item-upsert")
//                        .process(exchange -> {
//                            require(exchange, "siteId", "siteId required");
//                            require(exchange, "listId", "listId required");
//                            exchange.getIn().setHeader("Authorization", bearer(exchange));
//                            exchange.getIn().setHeader("Content-Type", "application/json");
//                        })
//                        .choice()
//                        .when(header("itemId").isNotNull())
//                        .process(exchange -> {
//                            exchange.getIn().setHeader(Exchange.HTTP_METHOD, "PATCH");
//                            exchange.getIn().setHeader("spGraphUrl",
//                                    GRAPH_BASE + "/sites/"
//                                            + exchange.getIn().getHeader("siteId")
//                                            + "/lists/"
//                                            + exchange.getIn().getHeader("listId")
//                                            + "/items/"
//                                            + exchange.getIn().getHeader("itemId")
//                                            + "/fields");
//                        })
//                        .process(SharePointApp::callGraph)
//                        .setBody(simple(
//                                "{\"status\":\"success\","
//                                        + "\"action\":\"updated\","
//                                        + "\"itemId\":\"${header.itemId}\"}"))
//                        .otherwise()
//                        .process(exchange -> {
//                            exchange.getIn().setHeader(Exchange.HTTP_METHOD, "POST");
//                            exchange.getIn().setHeader("spGraphUrl",
//                                    GRAPH_BASE + "/sites/"
//                                            + exchange.getIn().getHeader("siteId")
//                                            + "/lists/"
//                                            + exchange.getIn().getHeader("listId")
//                                            + "/items");
//                        })
//                        .process(SharePointApp::callGraph)
//                        .setBody(simple(
//                                "{\"status\":\"success\",\"action\":\"created\"}"))
//                        .end()
//                        .log("Upsert done");
//
//                // ── Item Delete ───────────────────────────────────────────────
//                from("direct:sp-item-delete").routeId("sp-item-delete")
//                        .process(exchange -> {
//                            require(exchange, "siteId", "siteId required");
//                            require(exchange, "listId", "listId required");
//                            require(exchange, "itemId", "itemId required");
//                            exchange.getIn().setHeader(Exchange.HTTP_METHOD, "DELETE");
//                            exchange.getIn().setHeader("Authorization", bearer(exchange));
//                            exchange.getIn().setBody(null);
//                            exchange.getIn().setHeader("spGraphUrl",
//                                    GRAPH_BASE + "/sites/"
//                                            + exchange.getIn().getHeader("siteId")
//                                            + "/lists/"
//                                            + exchange.getIn().getHeader("listId")
//                                            + "/items/"
//                                            + exchange.getIn().getHeader("itemId"));
//                        })
//                        .process(SharePointApp::callGraph)
//                        .setBody(simple(
//                                "{\"status\":\"success\","
//                                        + "\"operation\":\"item:delete\","
//                                        + "\"itemId\":\"${header.itemId}\"}"))
//                        .log("Item deleted");
//
//                // ── Item Get ──────────────────────────────────────────────────
//                from("direct:sp-item-get").routeId("sp-item-get")
//                        .process(exchange -> {
//                            require(exchange, "siteId", "siteId required");
//                            require(exchange, "listId", "listId required");
//                            require(exchange, "itemId", "itemId required");
//                            setGetHeaders(exchange);
//                            StringBuilder url = new StringBuilder(GRAPH_BASE)
//                                    .append("/sites/")
//                                    .append(exchange.getIn().getHeader("siteId"))
//                                    .append("/lists/")
//                                    .append(exchange.getIn().getHeader("listId"))
//                                    .append("/items/")
//                                    .append(exchange.getIn().getHeader("itemId"))
//                                    .append("?$expand=fields");
//                            String sel = exchange.getIn().getHeader("selectFields", String.class);
//                            if (sel != null && !sel.isBlank())
//                                url.append("&$select=").append(enc(sel));
//                            exchange.getIn().setHeader("spGraphUrl", url.toString());
//                        })
//                        .process(SharePointApp::callGraph)
//                        .log("Item retrieved");
//
//                // ── Item GetMany (with auto-pagination) ───────────────────────
//                from("direct:sp-item-getMany").routeId("sp-item-getMany")
//                        .process(exchange -> {
//                            require(exchange, "siteId", "siteId required");
//                            require(exchange, "listId", "listId required");
//                            setGetHeaders(exchange);
//                            StringBuilder url = new StringBuilder(GRAPH_BASE)
//                                    .append("/sites/")
//                                    .append(exchange.getIn().getHeader("siteId"))
//                                    .append("/lists/")
//                                    .append(exchange.getIn().getHeader("listId"))
//                                    .append("/items?$expand=fields")
//                                    .append("&$top=")
//                                    .append(exchange.getIn().getHeader("spTop"));
//                            String filter = exchange.getIn().getHeader("filterQuery", String.class);
//                            if (filter != null && !filter.isBlank())
//                                url.append("&$filter=").append(enc(filter));
//                            String sel = exchange.getIn().getHeader("selectFields", String.class);
//                            if (sel != null && !sel.isBlank())
//                                url.append("&$select=").append(enc(sel));
//                            exchange.getIn().setHeader("spGraphUrl", url.toString());
//
//                            // Auto-paginate if requested
//                            if ("true".equalsIgnoreCase(
//                                    exchange.getIn().getHeader("spPaginate", String.class))) {
//                                List<Object> allItems = new ArrayList<>();
//                                String nextUrl = url.toString();
//                                String token = exchange.getIn()
//                                        .getHeader("BearerToken", String.class);
//                                HttpClient http = HttpClient.newHttpClient();
//                                while (nextUrl != null) {
//                                    HttpRequest req = HttpRequest.newBuilder()
//                                            .uri(URI.create(nextUrl))
//                                            .header("Authorization", "Bearer " + token)
//                                            .GET().build();
//                                    HttpResponse<String> resp = http.send(req,
//                                            HttpResponse.BodyHandlers.ofString());
//                                    JsonNode page = MAPPER.readTree(resp.body());
//                                    if (page.has("value"))
//                                        page.get("value").forEach(allItems::add);
//                                    nextUrl = page.has("@odata.nextLink")
//                                            ? page.get("@odata.nextLink").asText() : null;
//                                }
//                                exchange.getIn().setBody(MAPPER.writeValueAsString(
//                                        Map.of("value", allItems, "count", allItems.size())));
//                                exchange.setProperty("paginationDone", true);
//                            }
//                        })
//                        .choice()
//                        .when(exchangeProperty("paginationDone").isEqualTo(true))
//                        .log("Paginated fetch complete")
//                        .otherwise()
//                        .process(SharePointApp::callGraph)
//                        .log("Items fetched")
//                        .end();
//
//                // ── Item Update ───────────────────────────────────────────────
//                from("direct:sp-item-update").routeId("sp-item-update")
//                        .process(exchange -> {
//                            require(exchange, "siteId", "siteId required");
//                            require(exchange, "listId", "listId required");
//                            require(exchange, "itemId", "itemId required");
//                            exchange.getIn().setHeader(Exchange.HTTP_METHOD, "PATCH");
//                            exchange.getIn().setHeader("Authorization", bearer(exchange));
//                            exchange.getIn().setHeader("Content-Type", "application/json");
//                            exchange.getIn().setHeader("spGraphUrl",
//                                    GRAPH_BASE + "/sites/"
//                                            + exchange.getIn().getHeader("siteId")
//                                            + "/lists/"
//                                            + exchange.getIn().getHeader("listId")
//                                            + "/items/"
//                                            + exchange.getIn().getHeader("itemId")
//                                            + "/fields");
//                        })
//                        .process(SharePointApp::callGraph)
//                        .setBody(simple(
//                                "{\"status\":\"success\","
//                                        + "\"operation\":\"item:update\","
//                                        + "\"itemId\":\"${header.itemId}\"}"))
//                        .log("Item updated");
//
//                // ── List Get ──────────────────────────────────────────────────
//                from("direct:sp-list-get").routeId("sp-list-get")
//                        .process(exchange -> {
//                            require(exchange, "siteId", "siteId required");
//                            require(exchange, "listId", "listId required");
//                            setGetHeaders(exchange);
//                            exchange.getIn().setHeader("spGraphUrl",
//                                    GRAPH_BASE + "/sites/"
//                                            + exchange.getIn().getHeader("siteId")
//                                            + "/lists/"
//                                            + exchange.getIn().getHeader("listId"));
//                        })
//                        .process(SharePointApp::callGraph)
//                        .log("List retrieved");
//
//                // ── List GetMany ──────────────────────────────────────────────
//                from("direct:sp-list-getMany").routeId("sp-list-getMany")
//                        .process(exchange -> {
//                            require(exchange, "siteId", "siteId required");
//                            setGetHeaders(exchange);
//                            StringBuilder url = new StringBuilder(GRAPH_BASE)
//                                    .append("/sites/")
//                                    .append(exchange.getIn().getHeader("siteId"))
//                                    .append("/lists?$top=")
//                                    .append(exchange.getIn().getHeader("spTop"));
//                            String filter = exchange.getIn().getHeader("filterQuery", String.class);
//                            if (filter != null && !filter.isBlank())
//                                url.append("&$filter=").append(enc(filter));
//                            exchange.getIn().setHeader("spGraphUrl", url.toString());
//                        })
//                        .process(SharePointApp::callGraph)
//                        .log("Lists retrieved");
//            }
//
//            // ── Helpers ───────────────────────────────────────────────────────
//            private void setGetHeaders(Exchange ex) {
//                ex.getIn().setHeader(Exchange.HTTP_METHOD, "GET");
//                ex.getIn().setHeader("Authorization", bearer(ex));
//                ex.getIn().setBody(null);
//            }
//
//            private void setPostHeaders(Exchange ex) {
//                ex.getIn().setHeader(Exchange.HTTP_METHOD, "POST");
//                ex.getIn().setHeader("Authorization", bearer(ex));
//                ex.getIn().setHeader("Content-Type", "application/json");
//            }
//
//            private String bearer(Exchange ex) {
//                return "Bearer " + ex.getIn().getHeader("BearerToken", String.class);
//            }
//
//            private void require(Exchange ex, String key, String msg) {
//                Object v = ex.getIn().getHeader(key);
//                if (v == null || v.toString().isBlank())
//                    throw new IllegalArgumentException(msg);
//            }
//
//            private String enc(String v) {
//                return URLEncoder.encode(v, StandardCharsets.UTF_8);
//            }
//        };
//    }
//
//    // =========================================================================
//    //  REST ENDPOINTS
//    // =========================================================================
//    private final ProducerTemplate producerTemplate;
//
//    public SharePointApp(ProducerTemplate producerTemplate) {
//        this.producerTemplate = producerTemplate;
//    }
//
//    /** Connection test — GET /sharepoint/test */
//    @GetMapping("/test")
//    public ResponseEntity<String> test() {
//        try {
//            String token = getToken();
//            HttpClient http = HttpClient.newHttpClient();
//            HttpRequest req = HttpRequest.newBuilder()
//                    .uri(URI.create(GRAPH_BASE + "/me"))
//                    .header("Authorization", "Bearer " + token)
//                    .GET().build();
//            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
//            JsonNode me = MAPPER.readTree(resp.body());
//            String name  = me.has("displayName") ? me.get("displayName").asText() : "unknown";
//            String email = me.has("mail")        ? me.get("mail").asText()        : "unknown";
//            return ResponseEntity.ok(
//                    "{\"status\":\"SUCCESS\","
//                            + "\"message\":\"SharePoint connected!\","
//                            + "\"name\":\"" + name + "\","
//                            + "\"email\":\"" + email + "\","
//                            + "\"tenant\":\"" + TENANT_ID + "\","
//                            + "\"scope\":\"default — uses existing user permissions\"}");
//        } catch (Exception e) {
//            return ResponseEntity.status(500).body(
//                    "{\"status\":\"FAILED\","
//                            + "\"error\":\"" + e.getMessage() + "\","
//                            + "\"hint\":\"Check console for device code login prompt\"}");
//        }
//    }
//
//    /** Search sites — GET /sharepoint/sites */
//    @GetMapping("/sites")
//    public ResponseEntity<String> sites(
//            @RequestParam(defaultValue = "*") String q) {
//        String result = producerTemplate.requestBody("direct:handleSharepoint",
//                Map.of("object", "site:search", "searchQuery", q), String.class);
//        return ResponseEntity.ok(result);
//    }
//
//    /** List drives — GET /sharepoint/drives?siteId=... */
//    @GetMapping("/drives")
//    public ResponseEntity<String> drives(@RequestParam String siteId) {
//        String result = producerTemplate.requestBody("direct:handleSharepoint",
//                Map.of("object", "drive:list", "siteId", siteId), String.class);
//        return ResponseEntity.ok(result);
//    }
//
//    /** Get items — GET /sharepoint/items?siteId=...&listId=... */
//    @GetMapping("/items")
//    public ResponseEntity<String> items(
//            @RequestParam String siteId,
//            @RequestParam String listId,
//            @RequestParam(defaultValue = "100")   String top,
//            @RequestParam(defaultValue = "")      String filter,
//            @RequestParam(defaultValue = "false") String paginate) {
//        String result = producerTemplate.requestBody("direct:handleSharepoint",
//                Map.of("object",      "item:getMany",
//                        "siteId",      siteId,
//                        "listId",      listId,
//                        "top",         top,
//                        "filterQuery", filter,
//                        "paginate",    paginate), String.class);
//        return ResponseEntity.ok(result);
//    }
//
//    /** All operations — POST /sharepoint */
//    @PostMapping
//    public ResponseEntity<String> handle(@RequestBody Map<String, Object> payload) {
//        String result = producerTemplate.requestBody(
//                "direct:handleSharepoint", payload, String.class);
//        return ResponseEntity.ok(result);
//    }
//
//    // =========================================================================
//    //  TOKEN MANAGEMENT
//    //  cachedToken = null → forces fresh device code login on every app restart
//    //  After login, token cached for ~1 hour automatically
//    // =========================================================================
//    public static synchronized String getToken() throws Exception {
//        if (cachedToken != null && Instant.now().isBefore(tokenExpiry.minusSeconds(60)))
//            return cachedToken;
//
//        return switch (AUTH_MODE) {
//            case "password"           -> tokenByPassword();
//            case "device_code"        -> tokenByDeviceCode();
//            case "client_credentials" -> tokenByClientCredentials();
//            default -> throw new IllegalArgumentException("Unknown AUTH_MODE: " + AUTH_MODE);
//        };
//    }
//
//    private static String tokenByPassword() throws Exception {
//        PublicClientApplication app = PublicClientApplication.builder(PUBLIC_CLIENT_ID)
//                .authority(AUTHORITY).build();
//        IAuthenticationResult r = app.acquireToken(
//                UserNamePasswordParameters.builder(SCOPES, USERNAME, PASSWORD.toCharArray())
//                        .build()).join();
//        return cache(r.accessToken(), r.expiresOnDate().toInstant());
//    }
//
//    private static String tokenByDeviceCode() throws Exception {
//        PublicClientApplication app = PublicClientApplication.builder(PUBLIC_CLIENT_ID)
//                .authority(AUTHORITY).build();
//        IAuthenticationResult r = app.acquireToken(
//                DeviceCodeFlowParameters.builder(SCOPES, dc -> {
//                    System.out.println("\n============================================");
//                    System.out.println("  ACTION REQUIRED — Login to SharePoint:");
//                    System.out.println("  " + dc.message());
//                    System.out.println("============================================\n");
//                }).build()).join();
//        return cache(r.accessToken(), r.expiresOnDate().toInstant());
//    }
//
//    private static String tokenByClientCredentials() throws Exception {
//        String body = "grant_type=client_credentials"
//                + "&client_id="     + enc(CLIENT_ID)
//                + "&client_secret=" + enc(CLIENT_SECRET)
//                + "&scope="         + enc("https://graph.microsoft.com/.default");
//        HttpClient http = HttpClient.newHttpClient();
//        HttpRequest req = HttpRequest.newBuilder()
//                .uri(URI.create(TOKEN_ENDPOINT))
//                .header("Content-Type", "application/x-www-form-urlencoded")
//                .POST(HttpRequest.BodyPublishers.ofString(body)).build();
//        HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
//        JsonNode json = MAPPER.readTree(resp.body());
//        if (!json.has("access_token"))
//            throw new RuntimeException("Token failed: " + resp.body());
//        long exp = json.has("expires_in") ? json.get("expires_in").asLong() : 3600;
//        return cache(json.get("access_token").asText(), Instant.now().plusSeconds(exp));
//    }
//
//    private static String cache(String token, Instant expiry) {
//        cachedToken = token;
//        tokenExpiry = expiry;
//        System.out.println("✅ SharePoint token obtained — valid until: " + expiry);
//        return token;
//    }
//
//    private static String enc(String v) {
//        return URLEncoder.encode(v, StandardCharsets.UTF_8);
//    }
//}





//package com.example.demo_wanaku.sharepoint.route;
//
//import com.fasterxml.jackson.databind.ObjectMapper;
//import com.microsoft.aad.msal4j.*;
//import org.apache.camel.Exchange;
//import org.apache.camel.ProducerTemplate;
//import org.apache.camel.builder.RouteBuilder;
//import org.springframework.boot.SpringApplication;
//import org.springframework.boot.autoconfigure.SpringBootApplication;
//import org.springframework.context.annotation.Bean;
//import org.springframework.http.ResponseEntity;
//import org.springframework.web.bind.annotation.*;
//
//import java.net.URI;
//import java.net.URLEncoder;
//import java.net.http.*;
//import java.net.http.HttpRequest;
//import java.net.http.HttpResponse;
//import java.nio.charset.StandardCharsets;
//import java.time.Instant;
//import java.util.*;
//
//@SpringBootApplication
//@RestController
//@RequestMapping("/sharepoint")
//public class SharePointApp {
//
//    // ================= CONFIG =================
//    private static final String TENANT_ID = "eminds.ai";
//    private static final String PUBLIC_CLIENT_ID = "14d82eec-204b-4c2f-b7e8-296a70dab67e";
//    private static final String AUTHORITY = "https://login.microsoftonline.com/" + TENANT_ID;
//
//    private static final String SP_BASE =
//            "https://mindsenterprise.sharepoint.com/sites/AutoX/_api";
//
//    private static final Set<String> SCOPES = Collections.singleton(
//            "https://mindsenterprise.sharepoint.com/.default"
//    );
//
//    private static final ObjectMapper MAPPER = new ObjectMapper();
//
//    private static String token = null;
//    private static Instant expiry = Instant.EPOCH;
//
//    public static void main(String[] args) {
//        SpringApplication.run(SharePointApp.class, args);
//    }
//
//    // ================= TOKEN =================
//    private static synchronized String getToken() throws Exception {
//        if (token != null && Instant.now().isBefore(expiry.minusSeconds(60)))
//            return token;
//
//        PublicClientApplication app = PublicClientApplication
//                .builder(PUBLIC_CLIENT_ID)
//                .authority(AUTHORITY)
//                .build();
//
//        IAuthenticationResult result = app.acquireToken(
//                DeviceCodeFlowParameters.builder(SCOPES, dc -> {
//                    System.out.println("\nLOGIN:");
//                    System.out.println(dc.message());
//                }).build()).join();
//
//        token = result.accessToken();
//        expiry = result.expiresOnDate().toInstant();
//
//        return token;
//    }
//
//    // ================= HTTP CALL =================
//    private static void callSP(Exchange ex) throws Exception {
//        String url = ex.getIn().getHeader("url", String.class);
//        String method = ex.getIn().getHeader(Exchange.HTTP_METHOD, "GET", String.class);
//        String token = ex.getIn().getHeader("Authorization", String.class);
//
//        HttpClient http = HttpClient.newHttpClient();
//
//        HttpRequest.Builder builder = HttpRequest.newBuilder()
//                .uri(URI.create(url))
//                .header("Authorization", token)
//                .header("Accept", "application/json;odata=nometadata");
//
//        HttpRequest req;
//
//        switch (method) {
//            case "POST":
//                req = builder.POST(HttpRequest.BodyPublishers.ofString(
//                        Optional.ofNullable(ex.getIn().getBody(String.class)).orElse("{}")
//                )).build();
//                break;
//            default:
//                req = builder.GET().build();
//        }
//
//        HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
//
//        ex.getIn().setBody(resp.body());
//    }
//
//    // ================= CAMEL =================
//    @Bean
//    public RouteBuilder routes() {
//        return new RouteBuilder() {
//            @Override
//            public void configure() {
//
//                from("direct:start")
//                        .process(e -> {
//                            Map body = e.getIn().getBody(Map.class);
//
//                            e.getIn().setHeader("op", body.get("object"));
//                            e.getIn().setHeader("listTitle", body.get("listTitle"));
//                            e.getIn().setHeader("itemId", body.get("itemId"));
//
//                            if (body.get("fields") != null)
//                                e.getIn().setBody(MAPPER.writeValueAsString(body.get("fields")));
//                        })
//                        .process(e -> e.getIn().setHeader("Authorization", "Bearer " + getToken()))
//                        .choice()
//
//                        // ===== LISTS =====
//                        .when(header("op").isEqualTo("list:getMany"))
//                        .process(e -> {
//                            e.getIn().setHeader("url",
//                                    SP_BASE + "/web/lists?$select=Title,Id");
//                        })
//                        .process(SharePointApp::callSP)
//
//                        // ===== ITEMS GET =====
//                        .when(header("op").isEqualTo("item:getMany"))
//                        .process(e -> {
//                            String list = e.getIn().getHeader("listTitle", String.class);
//                            e.getIn().setHeader("url",
//                                    SP_BASE + "/web/lists/GetByTitle('" + list + "')/items");
//                        })
//                        .process(SharePointApp::callSP)
//
//                        // ===== CREATE =====
//                        .when(header("op").isEqualTo("item:create"))
//                        .process(e -> {
//                            String list = e.getIn().getHeader("listTitle", String.class);
//
//                            e.getIn().setHeader(Exchange.HTTP_METHOD, "POST");
//                            e.getIn().setHeader("Content-Type", "application/json");
//
//                            e.getIn().setHeader("url",
//                                    SP_BASE + "/web/lists/GetByTitle('" + list + "')/items");
//                        })
//                        .process(SharePointApp::callSP)
//
//                        // ===== UPDATE =====
//                        .when(header("op").isEqualTo("item:update"))
//                        .process(e -> {
//                            String list = e.getIn().getHeader("listTitle", String.class);
//                            String id = e.getIn().getHeader("itemId", String.class);
//
//                            e.getIn().setHeader(Exchange.HTTP_METHOD, "POST");
//                            e.getIn().setHeader("IF-MATCH", "*");
//                            e.getIn().setHeader("X-HTTP-Method", "MERGE");
//
//                            e.getIn().setHeader("url",
//                                    SP_BASE + "/web/lists/GetByTitle('" + list + "')/items(" + id + ")");
//                        })
//                        .process(SharePointApp::callSP)
//
//                        // ===== DELETE =====
//                        .when(header("op").isEqualTo("item:delete"))
//                        .process(e -> {
//                            String list = e.getIn().getHeader("listTitle", String.class);
//                            String id = e.getIn().getHeader("itemId", String.class);
//
//                            e.getIn().setHeader(Exchange.HTTP_METHOD, "POST");
//                            e.getIn().setHeader("IF-MATCH", "*");
//                            e.getIn().setHeader("X-HTTP-Method", "DELETE");
//
//                            e.getIn().setHeader("url",
//                                    SP_BASE + "/web/lists/GetByTitle('" + list + "')/items(" + id + ")");
//                        })
//                        .process(SharePointApp::callSP)
//
//                        .end();
//            }
//        };
//    }
//
//    // ================= REST =================
//    private final ProducerTemplate template;
//
//    public SharePointApp(ProducerTemplate template) {
//        this.template = template;
//    }
//
//    @PostMapping
//    public ResponseEntity<String> handle(@RequestBody Map<String,Object> body) {
//        String res = template.requestBody("direct:start", body, String.class);
//        return ResponseEntity.ok(res);
//    }
//
//    // ================= UTILS =================
//    private static String enc(String v) {
//        return URLEncoder.encode(v, StandardCharsets.UTF_8);
//    }
//}


//
//
//package com.example.demo_wanaku.sharepoint.route;
//
//import com.fasterxml.jackson.databind.ObjectMapper;
//import com.microsoft.aad.msal4j.*;
//import org.apache.camel.Exchange;
//import org.apache.camel.ProducerTemplate;
//import org.apache.camel.builder.RouteBuilder;
//import org.springframework.boot.SpringApplication;
//import org.springframework.boot.autoconfigure.SpringBootApplication;
//import org.springframework.context.annotation.Bean;
//import org.springframework.http.ResponseEntity;
//import org.springframework.web.bind.annotation.*;
//
//import java.net.URI;
//import java.net.URLEncoder;
//import java.net.http.*;
//import java.net.http.HttpRequest;
//import java.net.http.HttpResponse;
//import java.nio.charset.StandardCharsets;
//import java.time.Instant;
//import java.util.*;
//
//@SpringBootApplication
//@RestController
//@RequestMapping("/sharepoint")
//public class SharePointApp {
//
//    // ================= CONFIG =================
//    private static final String TENANT_ID        = "eminds.ai";
//    private static final String PUBLIC_CLIENT_ID = "14d82eec-204b-4c2f-b7e8-296a70dab67e";
//    private static final String AUTHORITY        = "https://login.microsoftonline.com/" + TENANT_ID;
//    private static final String SP_HOST          = "https://mindsenterprise.sharepoint.com";
//    private static final String SP_SITE          = "/sites/AutoX";
//    private static final String SP_BASE          = SP_HOST + SP_SITE + "/_api";
//
//    private static final Set<String> SCOPES = Collections.singleton(
//            "https://mindsenterprise.sharepoint.com/.default"
//    );
//
//    private static final ObjectMapper MAPPER = new ObjectMapper();
//    private static String  token  = null;
//    private static Instant expiry = Instant.EPOCH;
//
//    // ================= MAIN =================
//    public static void main(String[] args) {
//        SpringApplication.run(SharePointApp.class, args);
//    }
//
//    // ================= TOKEN =================
//    private static synchronized String getToken() throws Exception {
//        if (token != null && Instant.now().isBefore(expiry.minusSeconds(60)))
//            return token;
//
//        PublicClientApplication app = PublicClientApplication
//                .builder(PUBLIC_CLIENT_ID)
//                .authority(AUTHORITY)
//                .build();
//
//        IAuthenticationResult result = app.acquireToken(
//                DeviceCodeFlowParameters.builder(SCOPES, dc -> {
//                    System.out.println("\n============================================");
//                    System.out.println("  ACTION REQUIRED — Login to SharePoint:");
//                    System.out.println("  " + dc.message());
//                    System.out.println("============================================\n");
//                }).build()).join();
//
//        token  = result.accessToken();
//        expiry = result.expiresOnDate().toInstant();
//        System.out.println("✅ Token obtained — valid until: " + expiry);
//        return token;
//    }
//
//    // ================= HTTP HELPER =================
//    // Encodes spaces and single quotes in URL before calling SharePoint REST API
//    private static void callSP(Exchange ex) throws Exception {
//        String url    = ex.getIn().getHeader("url", String.class);
//        String method = ex.getIn().getHeader(Exchange.HTTP_METHOD, "GET", String.class);
//        String auth   = ex.getIn().getHeader("Authorization", String.class);
//
//        // ✅ Fix: encode spaces and single quotes so URI.create() doesn't throw
//        url = url.replace(" ", "%20").replace("'", "%27");
//
//        HttpClient http = HttpClient.newHttpClient();
//        HttpRequest.Builder builder = HttpRequest.newBuilder()
//                .uri(URI.create(url))
//                .header("Authorization", auth)
//                .header("Accept", "application/json;odata=nometadata");
//
//        HttpRequest req;
//        switch (method.toUpperCase()) {
//            case "POST": {
//                String body = ex.getIn().getBody(String.class);
//                req = builder
//                        .header("Content-Type", "application/json")
//                        .POST(HttpRequest.BodyPublishers.ofString(
//                                body != null ? body : "{}")).build();
//                break;
//            }
//            case "PATCH": {
//                String body = ex.getIn().getBody(String.class);
//                req = builder
//                        .header("Content-Type", "application/json")
//                        .method("PATCH", HttpRequest.BodyPublishers.ofString(
//                                body != null ? body : "{}")).build();
//                break;
//            }
//            case "DELETE": {
//                req = builder.DELETE().build();
//                break;
//            }
//            default: {
//                req = builder.GET().build();
//                break;
//            }
//        }
//
//        HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
//        ex.getIn().setBody(resp.body());
//        ex.getIn().setHeader(Exchange.HTTP_RESPONSE_CODE, resp.statusCode());
//    }
//
//    // ================= URL ENCODER HELPER =================
//    private static String encodeListTitle(String title) {
//        return title.replace(" ", "%20").replace("'", "%27");
//    }
//
//    // ================= CAMEL ROUTES =================
//    @Bean
//    public RouteBuilder routes() {
//        return new RouteBuilder() {
//            @Override
//            public void configure() {
//
//                // Global exception handler
//                onException(Exception.class)
//                        .handled(true)
//                        .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(500))
//                        .setBody(simple("{\"status\":\"error\",\"message\":\"${exception.message}\"}"))
//                        .log("Error: ${exception.message}");
//
//                from("direct:start")
//                        .process(e -> {
//                            Map<?, ?> body = e.getIn().getBody(Map.class);
//                            if (body == null || body.isEmpty())
//                                throw new IllegalArgumentException("Payload is empty");
//
//                            String op = (String) body.get("object");
//                            if (op == null || op.isBlank())
//                                throw new IllegalArgumentException("Missing: object (operation)");
//
//                            e.getIn().setHeader("op", op);
//                            e.getIn().setHeader("listTitle", body.get("listTitle"));
//                            e.getIn().setHeader("itemId", body.get("itemId"));
//                            e.getIn().setHeader("filter", body.get("filter"));
//                            e.getIn().setHeader("select", body.get("select"));
//
//                            // ✅ Fix for getOrDefault type mismatch
//                            Object topVal = body.get("top");
//                            e.getIn().setHeader("top", topVal != null ? topVal.toString() : "100");
//
//                            // Set body as JSON fields if provided
//                            if (body.get("fields") != null)
//                                e.getIn().setBody(MAPPER.writeValueAsString(body.get("fields")));
//                            else
//                                e.getIn().setBody(null);
//                        })
//                        // Inject Bearer token
//                        .process(e -> e.getIn().setHeader("Authorization", "Bearer " + getToken()))
//
//                        .choice()
//
//                        // ===== list:getMany — get all lists =====
//                        .when(header("op").isEqualTo("list:getMany"))
//                        .process(e -> {
//                            e.getIn().setHeader(Exchange.HTTP_METHOD, "GET");
//                            e.getIn().setHeader("url",
//                                    SP_BASE + "/web/lists?$select=Title,Id,ItemCount,BaseTemplate"
//                                            + "&$filter=Hidden eq false");
//                        })
//                        .process(SharePointApp::callSP)
//                        .log("list:getMany done")
//
//                        // ===== list:get — get a single list by title =====
//                        .when(header("op").isEqualTo("list:get"))
//                        .process(e -> {
//                            String list = e.getIn().getHeader("listTitle", String.class);
//                            e.getIn().setHeader(Exchange.HTTP_METHOD, "GET");
//                            e.getIn().setHeader("url",
//                                    SP_BASE + "/web/lists/GetByTitle('" + list + "')"
//                                            + "?$select=Title,Id,ItemCount,BaseTemplate,Created");
//                        })
//                        .process(SharePointApp::callSP)
//                        .log("list:get done")
//
//                        // ===== item:getMany — get items from a list =====
//                        .when(header("op").isEqualTo("item:getMany"))
//                        .process(e -> {
//                            String list = e.getIn().getHeader("listTitle", String.class);
//                            String top = e.getIn().getHeader("top", String.class);
//                            String filter = e.getIn().getHeader("filter", String.class);
//                            String select = e.getIn().getHeader("select", String.class);
//
//                            StringBuilder url = new StringBuilder(SP_BASE)
//                                    .append("/web/lists/GetByTitle('").append(list).append("')")
//                                    .append("/items?$top=").append(top);
//
//                            if (filter != null && !filter.isBlank())
//                                url.append("&$filter=").append(filter);
//                            if (select != null && !select.isBlank())
//                                url.append("&$select=").append(select);
//
//                            e.getIn().setHeader(Exchange.HTTP_METHOD, "GET");
//                            e.getIn().setHeader("url", url.toString());
//                        })
//                        .process(SharePointApp::callSP)
//                        .log("item:getMany done")
//
//                        // ===== item:get — get single item by ID =====
//                        .when(header("op").isEqualTo("item:get"))
//                        .process(e -> {
//                            String list = e.getIn().getHeader("listTitle", String.class);
//                            String id = e.getIn().getHeader("itemId", String.class);
//                            e.getIn().setHeader(Exchange.HTTP_METHOD, "GET");
//                            e.getIn().setHeader("url",
//                                    SP_BASE + "/web/lists/GetByTitle('" + list + "')/items(" + id + ")");
//                        })
//                        .process(SharePointApp::callSP)
//                        .log("item:get done")
//
//                        // ===== item:create — create new item =====
//                        .when(header("op").isEqualTo("item:create"))
//                        .process(e -> {
//                            String list = e.getIn().getHeader("listTitle", String.class);
//                            e.getIn().setHeader(Exchange.HTTP_METHOD, "POST");
//                            e.getIn().setHeader("url",
//                                    SP_BASE + "/web/lists/GetByTitle('" + list + "')/items");
//                        })
//                        .process(SharePointApp::callSP)
//                        .log("item:create done")
//
//                        // ===== item:update — update existing item (MERGE) =====
//                        .when(header("op").isEqualTo("item:update"))
//                        .process(e -> {
//                            String list = e.getIn().getHeader("listTitle", String.class);
//                            String id = e.getIn().getHeader("itemId", String.class);
//                            // SharePoint REST uses POST + X-HTTP-Method: MERGE for updates
//                            e.getIn().setHeader(Exchange.HTTP_METHOD, "POST");
//                            e.getIn().setHeader("IF-MATCH", "*");
//                            e.getIn().setHeader("X-HTTP-Method", "MERGE");
//                            e.getIn().setHeader("url",
//                                    SP_BASE + "/web/lists/GetByTitle('" + list + "')/items(" + id + ")");
//                        })
//                        .process(SharePointApp::callSP)
//                        .setBody(simple("{\"status\":\"success\",\"operation\":\"item:update\",\"itemId\":\"${header.itemId}\"}"))
//                        .log("item:update done")
//
//                        // ===== item:delete — delete item =====
//                        .when(header("op").isEqualTo("item:delete"))
//                        .process(e -> {
//                            String list = e.getIn().getHeader("listTitle", String.class);
//                            String id = e.getIn().getHeader("itemId", String.class);
//                            // SharePoint REST uses POST + X-HTTP-Method: DELETE
//                            e.getIn().setHeader(Exchange.HTTP_METHOD, "POST");
//                            e.getIn().setHeader("IF-MATCH", "*");
//                            e.getIn().setHeader("X-HTTP-Method", "DELETE");
//                            e.getIn().setHeader("url",
//                                    SP_BASE + "/web/lists/GetByTitle('" + list + "')/items(" + id + ")");
//                        })
//                        .process(SharePointApp::callSP)
//                        .setBody(simple("{\"status\":\"success\",\"operation\":\"item:delete\",\"itemId\":\"${header.itemId}\"}"))
//                        .log("item:delete done")
//
//                        // ===== item:upsert — update if itemId given, else create =====
//                        // ===== item:upsert =====
//                        .when(header("op").isEqualTo("item:upsert"))
//                        .choice()
//                        .when(header("itemId").isNotNull())
//                        .process(e -> {
//                            String list = e.getIn().getHeader("listTitle", String.class);
//                            String id = e.getIn().getHeader("itemId", String.class);
//                            e.getIn().setHeader(Exchange.HTTP_METHOD, "POST");
//                            e.getIn().setHeader("IF-MATCH", "*");
//                            e.getIn().setHeader("X-HTTP-Method", "MERGE");
//                            e.getIn().setHeader("url",
//                                    SP_BASE + "/web/lists/GetByTitle('" + list + "')/items(" + id + ")");
//                        })
//                        .process(SharePointApp::callSP)
//                        .setBody(simple("{\"status\":\"success\",\"action\":\"updated\",\"itemId\":\"${header.itemId}\"}"))
//                        .otherwise()
//                        .process(e -> {
//                            String list = e.getIn().getHeader("listTitle", String.class);
//                            e.getIn().setHeader(Exchange.HTTP_METHOD, "POST");
//                            e.getIn().setHeader("url",
//                                    SP_BASE + "/web/lists/GetByTitle('" + list + "')/items");
//                        })
//                        .process(SharePointApp::callSP)
//                        .setBody(simple("{\"status\":\"success\",\"action\":\"created\"}"))
//                        .end()          // ✅ closes inner choice (item:upsert)
//                        .endChoice()    // ✅ returns control back to outer choice
//
//// ===== unknown operation =====
//                        .otherwise()        // ✅ now correctly belongs to outer choice
//                        .setBody(simple("{\"status\":\"error\",\"message\":\"Unknown operation: ${header.op}\"}"))
//                        .end();             // ✅ closes outer choice
//            }
//        };
//    }
//
//    // ================= REST ENDPOINT =================
//    private final ProducerTemplate template;
//
//    public SharePointApp(ProducerTemplate template) {
//        this.template = template;
//    }
//
//    @PostMapping
//    public ResponseEntity<String> handle(@RequestBody Map<String, Object> body) {
//        String res = template.requestBody("direct:start", body, String.class);
//        return ResponseEntity.ok(res);
//    }
//
//    @GetMapping("/test")
//    public ResponseEntity<String> test() {
//        try {
//            String t = getToken();
//            return ResponseEntity.ok("{\"status\":\"SUCCESS\",\"message\":\"Token obtained\","
//                    + "\"expiry\":\"" + expiry + "\"}");
//        } catch (Exception e) {
//            return ResponseEntity.status(500)
//                    .body("{\"status\":\"FAILED\",\"error\":\"" + e.getMessage() + "\"}");
//        }
//    }
//}


//package com.example.demo_wanaku.sharepoint.route;
//
//import com.fasterxml.jackson.databind.ObjectMapper;
//import com.microsoft.aad.msal4j.*;
//import org.apache.camel.Exchange;
//import org.apache.camel.ProducerTemplate;
//import org.apache.camel.builder.RouteBuilder;
//import org.springframework.boot.SpringApplication;
//import org.springframework.boot.autoconfigure.SpringBootApplication;
//import org.springframework.context.annotation.Bean;
//import org.springframework.http.ResponseEntity;
//import org.springframework.web.bind.annotation.*;
//
//import java.net.URI;
//import java.net.http.*;
//import java.net.http.HttpRequest;
//import java.net.http.HttpResponse;
//import java.time.Instant;
//import java.util.*;
//
//@SpringBootApplication
//@RestController
//@RequestMapping("/sharepoint")
//public class SharePointApp {
//
//    // ================= CONFIG =================
//    private static final String TENANT_ID        = "eminds.ai";
//    private static final String PUBLIC_CLIENT_ID = "14d82eec-204b-4c2f-b7e8-296a70dab67e";
//    private static final String AUTHORITY        = "https://login.microsoftonline.com/" + TENANT_ID;
//    private static final String SP_HOST          = "https://mindsenterprise.sharepoint.com";
//    private static final String SP_SITE          = "/sites/AutoX";
//    private static final String SP_BASE          = SP_HOST + SP_SITE + "/_api";
//
//    private static final Set<String> SCOPES = Collections.singleton(
//            "https://mindsenterprise.sharepoint.com/.default"
//    );
//
//    private static final ObjectMapper MAPPER = new ObjectMapper();
//    private static String  token  = null;
//    private static Instant expiry = Instant.EPOCH;
//
//    // ================= MAIN =================
//    public static void main(String[] args) {
//        SpringApplication.run(SharePointApp.class, args);
//    }
//
//    // ================= TOKEN =================
//    private static synchronized String getToken() throws Exception {
//        if (token != null && Instant.now().isBefore(expiry.minusSeconds(60)))
//            return token;
//
//        PublicClientApplication app = PublicClientApplication
//                .builder(PUBLIC_CLIENT_ID)
//                .authority(AUTHORITY)
//                .build();
//
//        IAuthenticationResult result = app.acquireToken(
//                DeviceCodeFlowParameters.builder(SCOPES, dc -> {
//                    System.out.println("\n============================================");
//                    System.out.println("  ACTION REQUIRED — Login to SharePoint:");
//                    System.out.println("  " + dc.message());
//                    System.out.println("============================================\n");
//                }).build()).join();
//
//        token  = result.accessToken();
//        expiry = result.expiresOnDate().toInstant();
//        System.out.println("✅ Token obtained — valid until: " + expiry);
//        return token;
//    }
//
//    // ================= URL ENCODER HELPER =================
//    /**
//     * Encodes common special characters in SharePoint REST API URLs.
//     * Handles spaces, single quotes, ampersands, hash, and plus signs.
//     */
//    private static String encodeUrl(String url) {
//        return url
//                .replace(" ",  "%20")
//                .replace("'",  "%27")
//                .replace("&",  "%26")
//                .replace("#",  "%23")
//                .replace("+",  "%2B");
//    }
//
//    // ================= __METADATA HELPER =================
//    /**
//     * Converts a SharePoint list title to its OData __metadata type string.
//     * Example: "My Tasks" → "SP.Data.My_x0020_TasksListItem"
//     *
//     * Rules:
//     *  - spaces → _x0020_
//     *  - hyphens → _x002D_
//     *  - other special chars are left as-is (extend if needed)
//     */
//    private static String buildMetadataType(String listTitle) {
//        String sanitized = listTitle
//                .replace(" ", "_x0020_")
//                .replace("-", "_x002D_");
//        return "SP.Data." + sanitized + "ListItem";
//    }
//
//    /**
//     * Injects __metadata into the JSON body so SharePoint REST v1 accepts writes.
//     * If the body is null/empty, returns a JSON object with only __metadata.
//     */
//    @SuppressWarnings("unchecked")
//    private static String injectMetadata(String bodyJson, String listTitle) throws Exception {
//        Map<String, Object> fields = (bodyJson != null && !bodyJson.isBlank())
//                ? MAPPER.readValue(bodyJson, Map.class)
//                : new LinkedHashMap<>();
//
//        // Only inject if not already present
//        fields.putIfAbsent("__metadata", Map.of("type", buildMetadataType(listTitle)));
//        return MAPPER.writeValueAsString(fields);
//    }
//
//    // ================= HTTP HELPER =================
//    /**
//     * Central HTTP dispatcher for all SharePoint REST API calls.
//     * Reads headers: url, Exchange.HTTP_METHOD, Authorization,
//     * IF-MATCH, X-HTTP-Method (for MERGE/DELETE tunnelling).
//     */
//    private static void callSP(Exchange ex) throws Exception {
//        String url    = ex.getIn().getHeader("url", String.class);
//        String method = ex.getIn().getHeader(Exchange.HTTP_METHOD, "GET", String.class);
//        String auth   = ex.getIn().getHeader("Authorization", String.class);
//
//        // Encode special characters so URI.create() never throws
//        url = encodeUrl(url);
//
//        HttpClient http = HttpClient.newHttpClient();
//        HttpRequest.Builder builder = HttpRequest.newBuilder()
//                .uri(URI.create(url))
//                .header("Authorization", auth)
//                .header("Accept", "application/json;odata=nometadata");
//
//        // Forward IF-MATCH and X-HTTP-Method for MERGE/DELETE tunnelling
//        String ifMatch     = ex.getIn().getHeader("IF-MATCH",     String.class);
//        String xHttpMethod = ex.getIn().getHeader("X-HTTP-Method", String.class);
//        if (ifMatch     != null) builder.header("IF-MATCH",      ifMatch);
//        if (xHttpMethod != null) builder.header("X-HTTP-Method", xHttpMethod);
//
//        HttpRequest req;
//        switch (method.toUpperCase()) {
//            case "POST": {
//                String body = ex.getIn().getBody(String.class);
//                req = builder
//                        .header("Content-Type", "application/json;odata=verbose")
//                        .POST(HttpRequest.BodyPublishers.ofString(
//                                body != null ? body : "{}")).build();
//                break;
//            }
//            case "PATCH": {
//                String body = ex.getIn().getBody(String.class);
//                req = builder
//                        .header("Content-Type", "application/json;odata=verbose")
//                        .method("PATCH", HttpRequest.BodyPublishers.ofString(
//                                body != null ? body : "{}")).build();
//                break;
//            }
//            case "DELETE": {
//                req = builder.DELETE().build();
//                break;
//            }
//            default: {
//                req = builder.GET().build();
//                break;
//            }
//        }
//
//        HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
//        ex.getIn().setBody(resp.body());
//        ex.getIn().setHeader(Exchange.HTTP_RESPONSE_CODE, resp.statusCode());
//
//        // Log non-2xx responses to help with debugging
//        int status = resp.statusCode();
//        if (status < 200 || status >= 300) {
//            System.err.println("⚠️  SharePoint returned HTTP " + status + " for " + method + " " + url);
//            System.err.println("    Response body: " + resp.body());
//        }
//    }
//
//    // ================= CAMEL ROUTES =================
//    @Bean
//    public RouteBuilder routes() {
//        return new RouteBuilder() {
//            @Override
//            public void configure() {
//
//                // Global exception handler — returns JSON error to caller
//                onException(Exception.class)
//                        .handled(true)
//                        .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(500))
//                        .setBody(simple("{\"status\":\"error\",\"message\":\"${exception.message}\"}"))
//                        .log("Error: ${exception.message}");
//
//                from("direct:start")
//                        // ── Parse & validate incoming payload ──────────────────────────
//                        .process(e -> {
//                            Map<?, ?> body = e.getIn().getBody(Map.class);
//                            if (body == null || body.isEmpty())
//                                throw new IllegalArgumentException("Payload is empty");
//
//                            String op = (String) body.get("object");
//                            if (op == null || op.isBlank())
//                                throw new IllegalArgumentException("Missing field: 'object' (operation)");
//
//                            e.getIn().setHeader("op",        op);
//                            e.getIn().setHeader("listTitle", body.get("listTitle"));
//                            e.getIn().setHeader("itemId",    body.get("itemId"));
//                            e.getIn().setHeader("filter",    body.get("filter"));
//                            e.getIn().setHeader("select",    body.get("select"));
//
//                            Object topVal = body.get("top");
//                            e.getIn().setHeader("top", topVal != null ? topVal.toString() : "100");
//
//                            // Serialize fields map → JSON string for write operations
//                            if (body.get("fields") != null)
//                                e.getIn().setBody(MAPPER.writeValueAsString(body.get("fields")));
//                            else
//                                e.getIn().setBody(null);
//                        })
//
//                        // ── Inject Bearer token ────────────────────────────────────────
//                        .process(e -> e.getIn().setHeader("Authorization", "Bearer " + getToken()))
//
//                        .choice()
//
//                        // ─────────────────────────────────────────────────────────────
//                        // list:getMany  — retrieve all non-hidden lists in the site
//                        // ─────────────────────────────────────────────────────────────
//                        .when(header("op").isEqualTo("list:getMany"))
//                        .process(e -> {
//                            e.getIn().setHeader(Exchange.HTTP_METHOD, "GET");
//                            e.getIn().setHeader("url",
//                                    SP_BASE + "/web/lists"
//                                            + "?$select=Title,Id,ItemCount,BaseTemplate"
//                                            + "&$filter=Hidden eq false");
//                        })
//                        .process(SharePointApp::callSP)
//                        .log("list:getMany done")
//
//                        // ─────────────────────────────────────────────────────────────
//                        // list:get  — retrieve a single list by title
//                        // ─────────────────────────────────────────────────────────────
//                        .when(header("op").isEqualTo("list:get"))
//                        .process(e -> {
//                            String list = e.getIn().getHeader("listTitle", String.class);
//                            e.getIn().setHeader(Exchange.HTTP_METHOD, "GET");
//                            e.getIn().setHeader("url",
//                                    SP_BASE + "/web/lists/GetByTitle('" + list + "')"
//                                            + "?$select=Title,Id,ItemCount,BaseTemplate,Created");
//                        })
//                        .process(SharePointApp::callSP)
//                        .log("list:get done")
//
//                        // ─────────────────────────────────────────────────────────────
//                        // item:getMany  — fetch items from a list (with optional filters)
//                        // ─────────────────────────────────────────────────────────────
//                        .when(header("op").isEqualTo("item:getMany"))
//                        .process(e -> {
//                            String list   = e.getIn().getHeader("listTitle", String.class);
//                            String top    = e.getIn().getHeader("top",       String.class);
//                            String filter = e.getIn().getHeader("filter",    String.class);
//                            String select = e.getIn().getHeader("select",    String.class);
//
//                            StringBuilder url = new StringBuilder(SP_BASE)
//                                    .append("/web/lists/GetByTitle('").append(list).append("')")
//                                    .append("/items?$top=").append(top);
//
//                            if (filter != null && !filter.isBlank())
//                                url.append("&$filter=").append(filter);
//                            if (select != null && !select.isBlank())
//                                url.append("&$select=").append(select);
//
//                            e.getIn().setHeader(Exchange.HTTP_METHOD, "GET");
//                            e.getIn().setHeader("url", url.toString());
//                        })
//                        .process(SharePointApp::callSP)
//                        .log("item:getMany done")
//
//                        // ─────────────────────────────────────────────────────────────
//                        // item:get  — fetch a single item by its integer ID
//                        // ─────────────────────────────────────────────────────────────
//                        .when(header("op").isEqualTo("item:get"))
//                        .process(e -> {
//                            String list = e.getIn().getHeader("listTitle", String.class);
//                            String id   = e.getIn().getHeader("itemId",    String.class);
//                            e.getIn().setHeader(Exchange.HTTP_METHOD, "GET");
//                            e.getIn().setHeader("url",
//                                    SP_BASE + "/web/lists/GetByTitle('" + list + "')/items(" + id + ")");
//                        })
//                        .process(SharePointApp::callSP)
//                        .log("item:get done")
//
//                        // ─────────────────────────────────────────────────────────────
//                        // item:create  — create a new list item
//                        //   FIX: __metadata type is injected so SharePoint REST v1
//                        //        accepts the write (without it you get HTTP 400)
//                        // ─────────────────────────────────────────────────────────────
//                        .when(header("op").isEqualTo("item:create"))
//                        .process(e -> {
//                            String list     = e.getIn().getHeader("listTitle", String.class);
//                            String bodyJson = e.getIn().getBody(String.class);
//
//                            // ✅ Inject __metadata so SharePoint REST v1 accepts the POST
//                            e.getIn().setBody(injectMetadata(bodyJson, list));
//                            e.getIn().setHeader(Exchange.HTTP_METHOD, "POST");
//                            e.getIn().setHeader("url",
//                                    SP_BASE + "/web/lists/GetByTitle('" + list + "')/items");
//                        })
//                        .process(SharePointApp::callSP)
//                        .log("item:create done")
//
//                        // ─────────────────────────────────────────────────────────────
//                        // item:update  — update an existing item via POST + MERGE tunnel
//                        //   FIX: __metadata type is injected; Content-Type set to
//                        //        application/json;odata=verbose (required for MERGE)
//                        // ─────────────────────────────────────────────────────────────
//                        .when(header("op").isEqualTo("item:update"))
//                        .process(e -> {
//                            String list     = e.getIn().getHeader("listTitle", String.class);
//                            String id       = e.getIn().getHeader("itemId",    String.class);
//                            String bodyJson = e.getIn().getBody(String.class);
//
//                            // ✅ Inject __metadata for MERGE
//                            e.getIn().setBody(injectMetadata(bodyJson, list));
//                            // SharePoint REST v1 uses POST + X-HTTP-Method: MERGE for updates
//                            e.getIn().setHeader(Exchange.HTTP_METHOD, "POST");
//                            e.getIn().setHeader("IF-MATCH",      "*");
//                            e.getIn().setHeader("X-HTTP-Method", "MERGE");
//                            e.getIn().setHeader("url",
//                                    SP_BASE + "/web/lists/GetByTitle('" + list + "')/items(" + id + ")");
//                        })
//                        .process(SharePointApp::callSP)
//                        .process(e -> {
//                            int status = e.getIn().getHeader(Exchange.HTTP_RESPONSE_CODE, Integer.class);
//                            // MERGE returns 204 No Content on success — normalise to JSON
//                            if (status == 204) {
//                                e.getIn().setBody("{\"status\":\"success\","
//                                        + "\"operation\":\"item:update\","
//                                        + "\"itemId\":\"" + e.getIn().getHeader("itemId") + "\"}");
//                            }
//                            // Non-204 bodies (error payloads) are passed through as-is
//                        })
//                        .log("item:update done")
//
//                        // ─────────────────────────────────────────────────────────────
//                        // item:delete  — soft-delete via POST + DELETE tunnel
//                        // ─────────────────────────────────────────────────────────────
//                        .when(header("op").isEqualTo("item:delete"))
//                        .process(e -> {
//                            String list = e.getIn().getHeader("listTitle", String.class);
//                            String id   = e.getIn().getHeader("itemId",    String.class);
//                            // SharePoint REST v1 uses POST + X-HTTP-Method: DELETE
//                            e.getIn().setHeader(Exchange.HTTP_METHOD, "POST");
//                            e.getIn().setHeader("IF-MATCH",      "*");
//                            e.getIn().setHeader("X-HTTP-Method", "DELETE");
//                            e.getIn().setBody("{}");          // POST needs a body even for delete
//                            e.getIn().setHeader("url",
//                                    SP_BASE + "/web/lists/GetByTitle('" + list + "')/items(" + id + ")");
//                        })
//                        .process(SharePointApp::callSP)
//                        .process(e -> {
//                            int status = e.getIn().getHeader(Exchange.HTTP_RESPONSE_CODE, Integer.class);
//                            // DELETE returns 204 No Content on success
//                            if (status == 204) {
//                                e.getIn().setBody("{\"status\":\"success\","
//                                        + "\"operation\":\"item:delete\","
//                                        + "\"itemId\":\"" + e.getIn().getHeader("itemId") + "\"}");
//                            }
//                        })
//                        .log("item:delete done")
//
//                        // ─────────────────────────────────────────────────────────────
//                        // item:upsert  — update if itemId provided, otherwise create
//                        //   FIX: __metadata injected for both branches
//                        // ─────────────────────────────────────────────────────────────
//                        .when(header("op").isEqualTo("item:upsert"))
//                        .choice()
//                        .when(header("itemId").isNotNull())
//                        // UPDATE branch
//                        .process(e -> {
//                            String list     = e.getIn().getHeader("listTitle", String.class);
//                            String id       = e.getIn().getHeader("itemId",    String.class);
//                            String bodyJson = e.getIn().getBody(String.class);
//
//                            e.getIn().setBody(injectMetadata(bodyJson, list));
//                            e.getIn().setHeader(Exchange.HTTP_METHOD, "POST");
//                            e.getIn().setHeader("IF-MATCH",      "*");
//                            e.getIn().setHeader("X-HTTP-Method", "MERGE");
//                            e.getIn().setHeader("url",
//                                    SP_BASE + "/web/lists/GetByTitle('" + list + "')/items(" + id + ")");
//                        })
//                        .process(SharePointApp::callSP)
//                        .process(e -> {
//                            int status = e.getIn().getHeader(Exchange.HTTP_RESPONSE_CODE, Integer.class);
//                            if (status == 204) {
//                                e.getIn().setBody("{\"status\":\"success\","
//                                        + "\"action\":\"updated\","
//                                        + "\"itemId\":\"" + e.getIn().getHeader("itemId") + "\"}");
//                            }
//                        })
//
//                        .otherwise()
//                        // CREATE branch
//                        .process(e -> {
//                            String list     = e.getIn().getHeader("listTitle", String.class);
//                            String bodyJson = e.getIn().getBody(String.class);
//
//                            e.getIn().setBody(injectMetadata(bodyJson, list));
//                            e.getIn().setHeader(Exchange.HTTP_METHOD, "POST");
//                            e.getIn().setHeader("url",
//                                    SP_BASE + "/web/lists/GetByTitle('" + list + "')/items");
//                        })
//                        .process(SharePointApp::callSP)
//                        .process(e -> {
//                            int status = e.getIn().getHeader(Exchange.HTTP_RESPONSE_CODE, Integer.class);
//                            if (status == 201) {
//                                // Parse the created item's ID from the response
//                                try {
//                                    Map<?, ?> resp = MAPPER.readValue(
//                                            e.getIn().getBody(String.class), Map.class);
//                                    Object newId = resp.get("Id");
//                                    e.getIn().setBody("{\"status\":\"success\","
//                                            + "\"action\":\"created\","
//                                            + "\"itemId\":" + newId + "}");
//                                } catch (Exception ex) {
//                                    // Leave body as-is if parsing fails
//                                }
//                            }
//                        })
//                        .end()        // closes inner choice (item:upsert)
//                        .endChoice()  // returns control to outer choice
//
//                        // ─────────────────────────────────────────────────────────────
//                        // Unknown operation fallback
//                        // ─────────────────────────────────────────────────────────────
//                        .otherwise()
//                        .setBody(simple(
//                                "{\"status\":\"error\","
//                                        + "\"message\":\"Unknown operation: ${header.op}\"}"))
//                        .end(); // closes outer choice
//            }
//        };
//    }
//
//    // ================= REST ENDPOINT =================
//    private final ProducerTemplate template;
//
//    public SharePointApp(ProducerTemplate template) {
//        this.template = template;
//    }
//
//    /**
//     * Main entry point — accepts any SharePoint operation as a JSON body.
//     * Returns the SharePoint REST response (or a normalised success/error JSON).
//     */
//    @PostMapping
//    public ResponseEntity<String> handle(@RequestBody Map<String, Object> body) {
//        String res = template.requestBody("direct:start", body, String.class);
//        return ResponseEntity.ok(res);
//    }
//
//    /**
//     * Health-check endpoint — triggers device-code login and confirms token.
//     * Hit this first after every app restart: GET /sharepoint/test
//     */
//    @GetMapping("/test")
//    public ResponseEntity<String> test() {
//        try {
//            getToken();
//            return ResponseEntity.ok("{\"status\":\"SUCCESS\","
//                    + "\"message\":\"Token obtained\","
//                    + "\"expiry\":\"" + expiry + "\"}");
//        } catch (Exception e) {
//            return ResponseEntity.status(500)
//                    .body("{\"status\":\"FAILED\",\"error\":\"" + e.getMessage() + "\"}");
//        }
//    }
//}



package com.example.demo_wanaku.sharepoint.route;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.microsoft.aad.msal4j.*;
import org.apache.camel.Exchange;
import org.apache.camel.ProducerTemplate;
import org.apache.camel.builder.RouteBuilder;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.net.http.*;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.*;

@SpringBootApplication
@RestController
@RequestMapping("/sharepoint")
public class SharePointApp {

    // ================= CONFIG =================
    private static final String TENANT_ID        = "eminds.ai";
    private static final String PUBLIC_CLIENT_ID = "14d82eec-204b-4c2f-b7e8-296a70dab67e";
    private static final String AUTHORITY        = "https://login.microsoftonline.com/" + TENANT_ID;
    private static final String SP_HOST          = "https://mindsenterprise.sharepoint.com";
    private static final String SP_SITE          = "/sites/AutoX";
    private static final String SP_BASE          = SP_HOST + SP_SITE + "/_api";

    private static final Set<String> SCOPES = Collections.singleton(
            "https://mindsenterprise.sharepoint.com/.default"
    );

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static String  token  = null;
    private static Instant expiry = Instant.EPOCH;

    // ================= MAIN =================
    public static void main(String[] args) {
        SpringApplication.run(SharePointApp.class, args);
    }

    // ================= TOKEN =================
    private static synchronized String getToken() throws Exception {
        if (token != null && Instant.now().isBefore(expiry.minusSeconds(60)))
            return token;

        PublicClientApplication app = PublicClientApplication
                .builder(PUBLIC_CLIENT_ID)
                .authority(AUTHORITY)
                .build();

        IAuthenticationResult result = app.acquireToken(
                DeviceCodeFlowParameters.builder(SCOPES, dc -> {
                    System.out.println("\n============================================");
                    System.out.println("  ACTION REQUIRED — Login to SharePoint:");
                    System.out.println("  " + dc.message());
                    System.out.println("============================================\n");
                }).build()).join();

        token  = result.accessToken();
        expiry = result.expiresOnDate().toInstant();
        System.out.println("✅ Token obtained — valid until: " + expiry);
        return token;
    }

    // ================= URL ENCODER HELPER =================
    /**
     * Encodes common special characters in SharePoint REST API URLs.
     * Handles spaces, single quotes, ampersands, hash, and plus signs.
     */
    private static String encodeUrl(String url) {
        return url
                .replace(" ",  "%20")
                .replace("'",  "%27")
                .replace("&",  "%26")
                .replace("#",  "%23")
                .replace("+",  "%2B");
    }

    // ================= __METADATA HELPER =================
    /**
     * Converts a SharePoint list title to its OData __metadata type string.
     * Example: "My Tasks" → "SP.Data.My_x0020_TasksListItem"
     *
     * Rules:
     *  - spaces → _x0020_
     *  - hyphens → _x002D_
     *  - other special chars are left as-is (extend if needed)
     */
    private static String buildMetadataType(String listTitle) {
        String sanitized = listTitle
                .replace(" ", "_x0020_")
                .replace("-", "_x002D_");
        return "SP.Data." + sanitized + "ListItem";
    }

    /**
     * Injects __metadata into the JSON body so SharePoint REST v1 accepts writes.
     * If the body is null/empty, returns a JSON object with only __metadata.
     */
    @SuppressWarnings("unchecked")
    private static String injectMetadata(String bodyJson, String listTitle) throws Exception {
        Map<String, Object> fields = (bodyJson != null && !bodyJson.isBlank())
                ? MAPPER.readValue(bodyJson, Map.class)
                : new LinkedHashMap<>();

        // Only inject if not already present
        fields.putIfAbsent("__metadata", Map.of("type", buildMetadataType(listTitle)));
        return MAPPER.writeValueAsString(fields);
    }

    // ================= HTTP HELPER =================
    /**
     * Central HTTP dispatcher for all SharePoint REST API calls.
     * Reads headers: url, Exchange.HTTP_METHOD, Authorization,
     * IF-MATCH, X-HTTP-Method (for MERGE/DELETE tunnelling).
     */
    private static void callSP(Exchange ex) throws Exception {
        String url    = ex.getIn().getHeader("url", String.class);
        String method = ex.getIn().getHeader(Exchange.HTTP_METHOD, "GET", String.class);
        String auth   = ex.getIn().getHeader("Authorization", String.class);

        // Encode special characters so URI.create() never throws
        url = encodeUrl(url);

        HttpClient http = HttpClient.newHttpClient();
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .header("Authorization", auth)
                .header("Accept", "application/json;odata=nometadata");

        // Forward IF-MATCH and X-HTTP-Method for MERGE/DELETE tunnelling
        String ifMatch     = ex.getIn().getHeader("IF-MATCH",     String.class);
        String xHttpMethod = ex.getIn().getHeader("X-HTTP-Method", String.class);
        if (ifMatch     != null) builder.header("IF-MATCH",      ifMatch);
        if (xHttpMethod != null) builder.header("X-HTTP-Method", xHttpMethod);

        HttpRequest req;
        switch (method.toUpperCase()) {
            case "POST": {
                String body = ex.getIn().getBody(String.class);
                req = builder
                        .header("Content-Type", "application/json;odata=verbose")
                        .POST(HttpRequest.BodyPublishers.ofString(
                                body != null ? body : "{}")).build();
                break;
            }
            case "PATCH": {
                String body = ex.getIn().getBody(String.class);
                req = builder
                        .header("Content-Type", "application/json;odata=verbose")
                        .method("PATCH", HttpRequest.BodyPublishers.ofString(
                                body != null ? body : "{}")).build();
                break;
            }
            case "DELETE": {
                req = builder.DELETE().build();
                break;
            }
            default: {
                req = builder.GET().build();
                break;
            }
        }

        HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
        ex.getIn().setBody(resp.body());
        ex.getIn().setHeader(Exchange.HTTP_RESPONSE_CODE, resp.statusCode());

        // Log non-2xx responses to help with debugging
        int status = resp.statusCode();
        if (status < 200 || status >= 300) {
            System.err.println("⚠️  SharePoint returned HTTP " + status + " for " + method + " " + url);
            System.err.println("    Response body: " + resp.body());
        }
    }

    // ================= CAMEL ROUTES =================
    @Bean
    public RouteBuilder routes() {
        return new RouteBuilder() {
            @Override
            public void configure() {

                // Global exception handler — returns JSON error to caller
                onException(Exception.class)
                        .handled(true)
                        .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(500))
                        .setBody(simple("{\"status\":\"error\",\"message\":\"${exception.message}\"}"))
                        .log("Error: ${exception.message}");

                from("direct:start")
                        // ── Parse & validate incoming payload ──────────────────────────
                        .process(e -> {
                            Map<?, ?> body = e.getIn().getBody(Map.class);
                            if (body == null || body.isEmpty())
                                throw new IllegalArgumentException("Payload is empty");

                            String op = (String) body.get("object");
                            if (op == null || op.isBlank())
                                throw new IllegalArgumentException("Missing field: 'object' (operation)");

                            e.getIn().setHeader("op",        op);
                            e.getIn().setHeader("listTitle", body.get("listTitle"));
                            e.getIn().setHeader("itemId",    body.get("itemId"));
                            e.getIn().setHeader("filter",    body.get("filter"));
                            e.getIn().setHeader("select",    body.get("select"));

                            Object topVal = body.get("top");
                            e.getIn().setHeader("top", topVal != null ? topVal.toString() : "100");

                            // Serialize fields map → JSON string for write operations
                            if (body.get("fields") != null)
                                e.getIn().setBody(MAPPER.writeValueAsString(body.get("fields")));
                            else
                                e.getIn().setBody(null);
                        })

                        // ── Inject Bearer token ────────────────────────────────────────
                        .process(e -> e.getIn().setHeader("Authorization", "Bearer " + getToken()))

                        .choice()

                        // ─────────────────────────────────────────────────────────────
                        // list:getMany  — retrieve all non-hidden lists in the site
                        // ─────────────────────────────────────────────────────────────
                        .when(header("op").isEqualTo("list:getMany"))
                        .process(e -> {
                            e.getIn().setHeader(Exchange.HTTP_METHOD, "GET");
                            e.getIn().setHeader("url",
                                    SP_BASE + "/web/lists"
                                            + "?$select=Title,Id,ItemCount,BaseTemplate"
                                            + "&$filter=Hidden eq false");
                        })
                        .process(SharePointApp::callSP)
                        .log("list:getMany done")

                        // ─────────────────────────────────────────────────────────────
                        // list:get  — retrieve a single list by title
                        // ─────────────────────────────────────────────────────────────
                        .when(header("op").isEqualTo("list:get"))
                        .process(e -> {
                            String list = e.getIn().getHeader("listTitle", String.class);
                            e.getIn().setHeader(Exchange.HTTP_METHOD, "GET");
                            e.getIn().setHeader("url",
                                    SP_BASE + "/web/lists/GetByTitle('" + list + "')"
                                            + "?$select=Title,Id,ItemCount,BaseTemplate,Created");
                        })
                        .process(SharePointApp::callSP)
                        .log("list:get done")

                        // ─────────────────────────────────────────────────────────────
                        // item:getMany  — fetch items from a list (with optional filters)
                        // ─────────────────────────────────────────────────────────────
                        .when(header("op").isEqualTo("item:getMany"))
                        .process(e -> {
                            String list   = e.getIn().getHeader("listTitle", String.class);
                            String top    = e.getIn().getHeader("top",       String.class);
                            String filter = e.getIn().getHeader("filter",    String.class);
                            String select = e.getIn().getHeader("select",    String.class);

                            StringBuilder url = new StringBuilder(SP_BASE)
                                    .append("/web/lists/GetByTitle('").append(list).append("')")
                                    .append("/items?$top=").append(top);

                            if (filter != null && !filter.isBlank())
                                url.append("&$filter=").append(filter);
                            if (select != null && !select.isBlank())
                                url.append("&$select=").append(select);

                            e.getIn().setHeader(Exchange.HTTP_METHOD, "GET");
                            e.getIn().setHeader("url", url.toString());
                        })
                        .process(SharePointApp::callSP)
                        .log("item:getMany done")

                        // ─────────────────────────────────────────────────────────────
                        // item:get  — fetch a single item by its integer ID
                        // ─────────────────────────────────────────────────────────────
                        .when(header("op").isEqualTo("item:get"))
                        .process(e -> {
                            String list = e.getIn().getHeader("listTitle", String.class);
                            String id   = e.getIn().getHeader("itemId",    String.class);
                            e.getIn().setHeader(Exchange.HTTP_METHOD, "GET");
                            e.getIn().setHeader("url",
                                    SP_BASE + "/web/lists/GetByTitle('" + list + "')/items(" + id + ")");
                        })
                        .process(SharePointApp::callSP)
                        .log("item:get done")

                        // ─────────────────────────────────────────────────────────────
                        // item:create  — create a new list item
                        //   FIX: __metadata type is injected so SharePoint REST v1
                        //        accepts the write (without it you get HTTP 400)
                        // ─────────────────────────────────────────────────────────────
                        .when(header("op").isEqualTo("item:create"))
                        .process(e -> {
                            String list     = e.getIn().getHeader("listTitle", String.class);
                            String bodyJson = e.getIn().getBody(String.class);

                            // ✅ Inject __metadata so SharePoint REST v1 accepts the POST
                            e.getIn().setBody(injectMetadata(bodyJson, list));
                            e.getIn().setHeader(Exchange.HTTP_METHOD, "POST");
                            e.getIn().setHeader("url",
                                    SP_BASE + "/web/lists/GetByTitle('" + list + "')/items");
                        })
                        .process(SharePointApp::callSP)
                        .log("item:create done")

                        // ─────────────────────────────────────────────────────────────
                        // item:update  — update an existing item via POST + MERGE tunnel
                        //   FIX: __metadata type is injected; Content-Type set to
                        //        application/json;odata=verbose (required for MERGE)
                        // ─────────────────────────────────────────────────────────────
                        .when(header("op").isEqualTo("item:update"))
                        .process(e -> {
                            String list     = e.getIn().getHeader("listTitle", String.class);
                            String id       = e.getIn().getHeader("itemId",    String.class);
                            String bodyJson = e.getIn().getBody(String.class);

                            // ✅ Inject __metadata for MERGE
                            e.getIn().setBody(injectMetadata(bodyJson, list));
                            // SharePoint REST v1 uses POST + X-HTTP-Method: MERGE for updates
                            e.getIn().setHeader(Exchange.HTTP_METHOD, "POST");
                            e.getIn().setHeader("IF-MATCH",      "*");
                            e.getIn().setHeader("X-HTTP-Method", "MERGE");
                            e.getIn().setHeader("url",
                                    SP_BASE + "/web/lists/GetByTitle('" + list + "')/items(" + id + ")");
                        })
                        .process(SharePointApp::callSP)
                        .process(e -> {
                            int status = e.getIn().getHeader(Exchange.HTTP_RESPONSE_CODE, Integer.class);
                            // MERGE returns 204 No Content on success — normalise to JSON
                            if (status == 204) {
                                e.getIn().setBody("{\"status\":\"success\","
                                        + "\"operation\":\"item:update\","
                                        + "\"itemId\":\"" + e.getIn().getHeader("itemId") + "\"}");
                            }
                            // Non-204 bodies (error payloads) are passed through as-is
                        })
                        .log("item:update done")

                        // ─────────────────────────────────────────────────────────────
                        // item:delete  — soft-delete via POST + DELETE tunnel
                        // ─────────────────────────────────────────────────────────────
                        .when(header("op").isEqualTo("item:delete"))
                        .process(e -> {
                            String list = e.getIn().getHeader("listTitle", String.class);
                            String id   = e.getIn().getHeader("itemId",    String.class);
                            // SharePoint REST v1 uses POST + X-HTTP-Method: DELETE
                            e.getIn().setHeader(Exchange.HTTP_METHOD, "POST");
                            e.getIn().setHeader("IF-MATCH",      "*");
                            e.getIn().setHeader("X-HTTP-Method", "DELETE");
                            e.getIn().setBody("{}");          // POST needs a body even for delete
                            e.getIn().setHeader("url",
                                    SP_BASE + "/web/lists/GetByTitle('" + list + "')/items(" + id + ")");
                        })
                        .process(SharePointApp::callSP)
                        .process(e -> {
                            int status = e.getIn().getHeader(Exchange.HTTP_RESPONSE_CODE, Integer.class);
                            // DELETE returns 204 No Content on success
                            if (status == 204) {
                                e.getIn().setBody("{\"status\":\"success\","
                                        + "\"operation\":\"item:delete\","
                                        + "\"itemId\":\"" + e.getIn().getHeader("itemId") + "\"}");
                            }
                        })
                        .log("item:delete done")

                        // ─────────────────────────────────────────────────────────────
                        // item:upsert  — update if itemId provided, otherwise create
                        //   FIX: __metadata injected for both branches
                        // ─────────────────────────────────────────────────────────────
                        .when(header("op").isEqualTo("item:upsert"))
                        .choice()
                        .when(header("itemId").isNotNull())
                        // UPDATE branch
                        .process(e -> {
                            String list     = e.getIn().getHeader("listTitle", String.class);
                            String id       = e.getIn().getHeader("itemId",    String.class);
                            String bodyJson = e.getIn().getBody(String.class);

                            e.getIn().setBody(injectMetadata(bodyJson, list));
                            e.getIn().setHeader(Exchange.HTTP_METHOD, "POST");
                            e.getIn().setHeader("IF-MATCH",      "*");
                            e.getIn().setHeader("X-HTTP-Method", "MERGE");
                            e.getIn().setHeader("url",
                                    SP_BASE + "/web/lists/GetByTitle('" + list + "')/items(" + id + ")");
                        })
                        .process(SharePointApp::callSP)
                        .process(e -> {
                            int status = e.getIn().getHeader(Exchange.HTTP_RESPONSE_CODE, Integer.class);
                            if (status == 204) {
                                e.getIn().setBody("{\"status\":\"success\","
                                        + "\"action\":\"updated\","
                                        + "\"itemId\":\"" + e.getIn().getHeader("itemId") + "\"}");
                            }
                        })

                        .otherwise()
                        // CREATE branch
                        .process(e -> {
                            String list     = e.getIn().getHeader("listTitle", String.class);
                            String bodyJson = e.getIn().getBody(String.class);

                            e.getIn().setBody(injectMetadata(bodyJson, list));
                            e.getIn().setHeader(Exchange.HTTP_METHOD, "POST");
                            e.getIn().setHeader("url",
                                    SP_BASE + "/web/lists/GetByTitle('" + list + "')/items");
                        })
                        .process(SharePointApp::callSP)
                        .process(e -> {
                            int status = e.getIn().getHeader(Exchange.HTTP_RESPONSE_CODE, Integer.class);
                            if (status == 201) {
                                // Parse the created item's ID from the response
                                try {
                                    Map<?, ?> resp = MAPPER.readValue(
                                            e.getIn().getBody(String.class), Map.class);
                                    Object newId = resp.get("Id");
                                    e.getIn().setBody("{\"status\":\"success\","
                                            + "\"action\":\"created\","
                                            + "\"itemId\":" + newId + "}");
                                } catch (Exception ex) {
                                    // Leave body as-is if parsing fails
                                }
                            }
                        })
                        .end()        // closes inner choice (item:upsert)
                        .endChoice()  // returns control to outer choice

                        // ─────────────────────────────────────────────────────────────
                        // Unknown operation fallback
                        // ─────────────────────────────────────────────────────────────
                        .otherwise()
                        .setBody(simple(
                                "{\"status\":\"error\","
                                        + "\"message\":\"Unknown operation: ${header.op}\"}"))
                        .end(); // closes outer choice
            }
        };
    }

    // ================= REST ENDPOINT =================
    private final ProducerTemplate template;

    public SharePointApp(ProducerTemplate template) {
        this.template = template;
    }

    /**
     * Main entry point — accepts any SharePoint operation as a JSON body.
     * Returns the SharePoint REST response (or a normalised success/error JSON).
     */
    @PostMapping
    public ResponseEntity<String> handle(@RequestBody Map<String, Object> body) {
        String res = template.requestBody("direct:start", body, String.class);
        return ResponseEntity.ok(res);
    }

    /**
     * Health-check endpoint — triggers device-code login and confirms token.
     * Hit this first after every app restart: GET /sharepoint/test
     */
    @GetMapping("/test")
    public ResponseEntity<String> test() {
        try {
            getToken();
            return ResponseEntity.ok("{\"status\":\"SUCCESS\","
                    + "\"message\":\"Token obtained\","
                    + "\"expiry\":\"" + expiry + "\"}");
        } catch (Exception e) {
            return ResponseEntity.status(500)
                    .body("{\"status\":\"FAILED\",\"error\":\"" + e.getMessage() + "\"}");
        }
    }
}

