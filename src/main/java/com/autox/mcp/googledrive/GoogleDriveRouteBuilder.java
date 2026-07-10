//package com.example.demo_wanaku.GoogleDrive;
//
//import com.google.api.client.http.ByteArrayContent;
//import com.google.api.services.drive.model.Channel;
//import com.google.api.services.drive.model.Comment;
//import com.google.api.services.drive.model.Drive;
//import com.google.api.services.drive.model.File;
//import com.google.api.services.drive.model.FileList;
//import com.google.api.services.drive.model.Permission;
//import com.google.api.services.drive.model.Reply;
//import com.google.api.services.drive.model.Revision;
//import org.apache.camel.Exchange;
//import org.apache.camel.ProducerTemplate;
//import org.apache.camel.builder.RouteBuilder;
//import org.apache.camel.model.rest.RestBindingMode;
//import org.slf4j.Logger;
//import org.slf4j.LoggerFactory;
//import org.springframework.stereotype.Component;
//
//import java.nio.file.Files;
//import java.util.Collections;
//import java.util.Map;
//
///**
// * GoogleDriveUnifiedRoute — Camel Google Drive Component (Drive API v3)
// * Camel version: 4.18.x
// *
// * ══════════════════════════════════════════════════════════════
// * CREDENTIAL READING — FIXED
// * ══════════════════════════════════════════════════════════════
// *
// * Wanaku sends credentials as Camel Exchange HEADERS, not in the body.
// * The YAML route builds a body with only object/operation/query fields.
// *
// * Fix: read credentials from headers first, fall back to body for
// * direct REST callers that embed credentials in the JSON body.
// *
// * ══════════════════════════════════════════════════════════════
// * REST ENDPOINT
// *   POST /api/Autox/googledrive
// *   Content-Type: application/json
// *
// * REQUEST BODY SHAPE (direct REST call)
// * {
// *   "clientId":        "<oauth-client-id>",       ← optional if sent as header
// *   "clientSecret":    "<oauth-client-secret>",   ← optional if sent as header
// *   "refreshToken":    "<oauth-refresh-token>",   ← optional if sent as header
// *   "applicationName": "<app-name>",              ← optional, defaults to "AutoX"
// *   "object":          "drive-files",
// *   "operation":       "list"
// *   ... operation-specific params ...
// * }
// * ══════════════════════════════════════════════════════════════
// */
//@Component
//public class GoogleDriveRouteBuilder extends RouteBuilder {
//
//    private static final Logger LOG = LoggerFactory.getLogger(GoogleDriveRouteBuilder.class);
//
//    // ── URI builders ──────────────────────────────────────────────────────────
//
//    private String driveUri(String apiName, String operation) {
//        return "google-drive://" + apiName + "/" + operation
//                + "?clientId=${header.clientId}"
//                + "&clientSecret=${header.clientSecret}"
//                + "&refreshToken=${header.refreshToken}"
//                + "&applicationName=${header.applicationName}";
//    }
//
//    private String driveUriInBodyContent(String apiName, String operation) {
//        return "google-drive://" + apiName + "/" + operation
//                + "?clientId=${header.clientId}"
//                + "&clientSecret=${header.clientSecret}"
//                + "&refreshToken=${header.refreshToken}"
//                + "&applicationName=${header.applicationName}"
//                + "&inBody=content";
//    }
//
//    private String driveUriInBodyFile(String apiName, String operation) {
//        return "google-drive://" + apiName + "/" + operation
//                + "?clientId=${header.clientId}"
//                + "&clientSecret=${header.clientSecret}"
//                + "&refreshToken=${header.refreshToken}"
//                + "&applicationName=${header.applicationName}"
//                + "&inBody=file";
//    }
//
//    // ── Name resolver ─────────────────────────────────────────────────────────
//
//    private String resolveFileId(Exchange exchange, String name, String mimeType) {
//        String clientId     = exchange.getIn().getHeader("clientId",        String.class);
//        String clientSecret = exchange.getIn().getHeader("clientSecret",    String.class);
//        String refreshToken = exchange.getIn().getHeader("refreshToken",    String.class);
//        String appName      = exchange.getIn().getHeader("applicationName", String.class);
//        if (appName == null) appName = "";
//
//        String q = "name = '" + name.replace("'", "\\'") + "' and trashed = false";
//        if (mimeType != null) q += " and mimeType = '" + mimeType + "'";
//
//        String uri = "google-drive://drive-files/list"
//                + "?clientId="        + clientId
//                + "&clientSecret="    + clientSecret
//                + "&refreshToken="    + refreshToken
//                + "&applicationName=" + appName;
//
//        Exchange sub = exchange.copy();
//        sub.getIn().setBody(null);
//        sub.getIn().setHeader("CamelGoogleDrive.q",        q);
//        sub.getIn().setHeader("CamelGoogleDrive.pageSize", 1);
//        sub.getIn().setHeader("CamelGoogleDrive.fields",   "files(id,name)");
//        sub.getIn().removeHeader("CamelGoogleDrive.fileId");
//
//        ProducerTemplate pt = exchange.getContext().createProducerTemplate();
//        Exchange result = pt.send(uri, sub);
//
//        if (result.getException() != null) {
//            throw new RuntimeException("Name resolution failed for '" + name + "': "
//                    + result.getException().getMessage(), result.getException());
//        }
//
//        FileList fileList = result.getMessage().getBody(FileList.class);
//        if (fileList == null || fileList.getFiles() == null || fileList.getFiles().isEmpty()) {
//            return null;
//        }
//        return fileList.getFiles().get(0).getId();
//    }
//
//    // ── Route ─────────────────────────────────────────────────────────────────
//
//    @Override
//    public void configure() {
//
//        // ── REST endpoint ─────────────────────────────────────────────────────
//        restConfiguration()
//                .component("servlet")
//                .contextPath("/api/Autox")
//                .bindingMode(RestBindingMode.off);
//
//        rest("/googledrive")
//                .post()
//                .consumes("application/json")
//                .produces("application/json")
//                .to("direct:handleGoogleDrive");
//
//        // ── Error handler ─────────────────────────────────────────────────────
//        onException(Exception.class)
//                .handled(true)
//                .log("Error in GoogleDriveUnifiedRoute: ${exception.message}")
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(400))
//                .setBody(simple("{\"status\":\"error\",\"message\":\"${exception.message}\"}"));
//
//        // ══════════════════════════════════════════════════════════════════════
//        //  SINGLE ROUTE
//        //
//        //  1. unmarshal JSON → Map
//        //  2. Read credentials from HEADERS first (Wanaku pattern),
//        //     fall back to body fields (direct REST call pattern)
//        //  3. validate credentials
//        //  4. promote/keep in Exchange headers → driveUri() picks them up
//        //  5. validate object + operation
//        //  6. route by object / operation
//        // ══════════════════════════════════════════════════════════════════════
//        from("direct:handleGoogleDrive")
//                .routeId("googleDriveRoute")
//                .log("Processing Google Drive request: ${body}")
//                .unmarshal().json(org.apache.camel.model.dataformat.JsonLibrary.Jackson)
//                .process(exchange -> {
//                    @SuppressWarnings("unchecked")
//                    Map<String, Object> body = exchange.getIn().getBody(Map.class);
//
//                    if (body == null || body.isEmpty())
//                        throw new IllegalArgumentException("Request body cannot be empty");
//
//                    // ══════════════════════════════════════════════════════════
//                    // FIX: Read credentials from HEADERS first.
//                    // Wanaku sends them as Camel Exchange headers via the YAML
//                    // route. The JSON body only contains object/operation/params.
//                    // Fall back to body for direct REST callers.
//                    // ══════════════════════════════════════════════════════════
//                    String clientId        = exchange.getIn().getHeader("clientId",        String.class);
//                    String clientSecret    = exchange.getIn().getHeader("clientSecret",    String.class);
//                    String refreshToken    = exchange.getIn().getHeader("refreshToken",    String.class);
//                    String applicationName = exchange.getIn().getHeader("applicationName", String.class);
//
//                    // Fall back to body for direct REST callers
//                    if (clientId == null)        clientId        = strVal(body.remove("clientId"));
//                    if (clientSecret == null)    clientSecret    = strVal(body.remove("clientSecret"));
//                    if (refreshToken == null)    refreshToken    = strVal(body.remove("refreshToken"));
//                    if (applicationName == null) applicationName = strVal(body.remove("applicationName"));
//
//                    if (clientId == null || clientSecret == null || refreshToken == null)
//                        throw new IllegalArgumentException(
//                                "Missing required credentials: clientId, clientSecret, refreshToken. " +
//                                "Send via Camel headers or include in the request body.");
//
//                    if (applicationName == null) applicationName = "";
//
//                    // Promote to headers — driveUri() reads ${header.clientId} etc.
//                    exchange.getIn().setHeader("clientId",        clientId);
//                    exchange.getIn().setHeader("clientSecret",    clientSecret);
//                    exchange.getIn().setHeader("refreshToken",    refreshToken);
//                    exchange.getIn().setHeader("applicationName", applicationName);
//
//                    LOG.info("Credentials resolved — clientId={}", clientId);
//
//                    // Validate routing fields
//                    if (body.get("object") == null || body.get("object").toString().isBlank())
//                        throw new IllegalArgumentException("Missing required field: 'object'");
//                    if (body.get("operation") == null || body.get("operation").toString().isBlank())
//                        throw new IllegalArgumentException("Missing required field: 'operation'");
//
//                    LOG.info("GoogleDrive → object={}, operation={}",
//                            body.get("object"), body.get("operation"));
//
//                    exchange.getIn().setBody(body);
//                })
//
//                .choice()
//
//                // ══════════════════════════════════════════════════════════════
//                // API: drive-files
//                // ══════════════════════════════════════════════════════════════
//                .when(simple("${body[object]} == 'drive-files'"))
//                .choice()
//
//                .when(simple("${body[operation]} == 'create'"))
//                .process(exchange -> {
//                    Map<String, Object> p = body(exchange);
//                    String filePath = (String) require(p, "filePath");
//                    java.io.File localFile = new java.io.File(filePath);
//                    if (!localFile.exists() || !localFile.canRead())
//                        throw new IllegalArgumentException("File not accessible: " + filePath);
//                    String mimeType = p.get("mimeType") != null ? (String) p.get("mimeType") : "application/octet-stream";
//                    String parentId = (String) p.get("parentFolderId");
//                    if (parentId == null && p.get("parentFolderName") != null) {
//                        parentId = resolveFileId(exchange, (String) p.get("parentFolderName"), "application/vnd.google-apps.folder");
//                        if (parentId == null) throw new IllegalArgumentException("Folder not found: " + p.get("parentFolderName"));
//                    }
//                    File meta = new File();
//                    meta.setName(localFile.getName());
//                    meta.setMimeType(mimeType);
//                    if (parentId != null) meta.setParents(Collections.singletonList(parentId));
//                    byte[] bytes = Files.readAllBytes(localFile.toPath());
//                    exchange.getIn().setHeader("CamelGoogleDrive.mediaContent", new ByteArrayContent(mimeType, bytes));
//                    exchange.getIn().setBody(meta);
//                })
//                .toD(driveUriInBodyContent("drive-files", "create"))
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
//                .setBody(simple("{\"status\":\"success\",\"message\":\"File uploaded\",\"data\":${body}}"))
//
//                .when(simple("${body[operation]} == 'list'"))
//                .process(exchange -> {
//                    Map<String, Object> p = body(exchange);
//                    if (p.get("query")     != null) exchange.getIn().setHeader("CamelGoogleDrive.q",         p.get("query"));
//                    if (p.get("pageSize")  != null) exchange.getIn().setHeader("CamelGoogleDrive.pageSize",  p.get("pageSize"));
//                    if (p.get("pageToken") != null) exchange.getIn().setHeader("CamelGoogleDrive.pageToken", p.get("pageToken"));
//                    if (p.get("spaces")    != null) exchange.getIn().setHeader("CamelGoogleDrive.spaces",    p.get("spaces"));
//                    if (p.get("fields")    != null) exchange.getIn().setHeader("CamelGoogleDrive.fields",    p.get("fields"));
//                    exchange.getIn().setBody(null);
//                })
//                .toD(driveUri("drive-files", "list"))
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
//                .setBody(simple("{\"status\":\"success\",\"data\":${body}}"))
//
//                .when(simple("${body[operation]} == 'get'"))
//                .process(exchange -> {
//                    Map<String, Object> p = body(exchange);
//                    String fileId = (String) p.get("fileId");
//                    if (fileId == null && p.get("fileName") != null) {
//                        fileId = resolveFileId(exchange, (String) p.get("fileName"), null);
//                        if (fileId == null) throw new IllegalArgumentException("File not found: " + p.get("fileName"));
//                    }
//                    if (fileId == null) throw new IllegalArgumentException("Provide 'fileId' or 'fileName'");
//                    exchange.getIn().setHeader("CamelGoogleDrive.fileId", fileId);
//                    if (p.get("fields")            != null) exchange.getIn().setHeader("CamelGoogleDrive.fields",            p.get("fields"));
//                    if (p.get("supportsAllDrives") != null) exchange.getIn().setHeader("CamelGoogleDrive.supportsAllDrives", p.get("supportsAllDrives"));
//                    exchange.getIn().setBody(null);
//                })
//                .toD(driveUri("drive-files", "get"))
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
//                .setBody(simple("{\"status\":\"success\",\"data\":${body}}"))
//
//                .when(simple("${body[operation]} == 'copy'"))
//                .process(exchange -> {
//                    Map<String, Object> p = body(exchange);
//                    String fileId = (String) p.get("fileId");
//                    if (fileId == null && p.get("fileName") != null) {
//                        fileId = resolveFileId(exchange, (String) p.get("fileName"), null);
//                        if (fileId == null) throw new IllegalArgumentException("File not found: " + p.get("fileName"));
//                    }
//                    if (fileId == null) throw new IllegalArgumentException("Provide 'fileId' or 'fileName'");
//                    String parentId = (String) p.get("parentFolderId");
//                    if (parentId == null && p.get("parentFolderName") != null) {
//                        parentId = resolveFileId(exchange, (String) p.get("parentFolderName"), "application/vnd.google-apps.folder");
//                        if (parentId == null) throw new IllegalArgumentException("Folder not found: " + p.get("parentFolderName"));
//                    }
//                    exchange.getIn().setHeader("CamelGoogleDrive.fileId", fileId);
//                    File meta = new File();
//                    if (p.get("name") != null) meta.setName((String) p.get("name"));
//                    if (parentId != null) meta.setParents(Collections.singletonList(parentId));
//                    exchange.getIn().setHeader("CamelGoogleDrive.file", meta);
//                    exchange.getIn().setBody(null);
//                })
//                .toD(driveUri("drive-files", "copy"))
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
//                .setBody(simple("{\"status\":\"success\",\"message\":\"File copied\",\"data\":${body}}"))
//
//                .when(simple("${body[operation]} == 'delete'"))
//                .process(exchange -> {
//                    Map<String, Object> p = body(exchange);
//                    String fileId = (String) p.get("fileId");
//                    if (fileId == null && p.get("fileName") != null) {
//                        fileId = resolveFileId(exchange, (String) p.get("fileName"), null);
//                        if (fileId == null) throw new IllegalArgumentException("File not found: " + p.get("fileName"));
//                    }
//                    if (fileId == null) throw new IllegalArgumentException("Provide 'fileId' or 'fileName'");
//                    exchange.getIn().setHeader("CamelGoogleDrive.fileId", fileId);
//                    exchange.getIn().setBody(null);
//                })
//                .toD(driveUri("drive-files", "delete"))
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
//                .setBody(simple("{\"status\":\"success\",\"message\":\"File permanently deleted\"}"))
//
//                .when(simple("${body[operation]} == 'update'"))
//                .process(exchange -> {
//                    Map<String, Object> p = body(exchange);
//                    String fileId = (String) p.get("fileId");
//                    if (fileId == null && p.get("fileName") != null) {
//                        fileId = resolveFileId(exchange, (String) p.get("fileName"), null);
//                        if (fileId == null) throw new IllegalArgumentException("File not found: " + p.get("fileName"));
//                    }
//                    if (fileId == null) throw new IllegalArgumentException("Provide 'fileId' or 'fileName'");
//                    exchange.getIn().removeHeaders("CamelGoogleDrive.*");
//                    exchange.getIn().setHeader("CamelGoogleDrive.fileId", fileId);
//                    if (p.get("addParents")    != null) exchange.getIn().setHeader("CamelGoogleDrive.addParents",    p.get("addParents"));
//                    if (p.get("removeParents") != null) exchange.getIn().setHeader("CamelGoogleDrive.removeParents", p.get("removeParents"));
//                    if (p.get("filePath") != null) {
//                        java.io.File localFile = new java.io.File((String) p.get("filePath"));
//                        if (!localFile.exists() || !localFile.canRead())
//                            throw new IllegalArgumentException("File not accessible: " + p.get("filePath"));
//                        String mimeType = p.get("mimeType") != null ? (String) p.get("mimeType") : "application/octet-stream";
//                        byte[] bytes = Files.readAllBytes(localFile.toPath());
//                        exchange.getIn().setHeader("CamelGoogleDrive.mediaContent", new ByteArrayContent(mimeType, bytes));
//                    }
//                    File meta = new File();
//                    if (p.get("name")        != null) meta.setName((String) p.get("name"));
//                    if (p.get("description") != null) meta.setDescription((String) p.get("description"));
//                    if (p.get("mimeType")    != null) meta.setMimeType((String) p.get("mimeType"));
//                    exchange.getIn().setBody(meta);
//                })
//                .toD(driveUriInBodyFile("drive-files", "update"))
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
//                .setBody(simple("{\"status\":\"success\",\"message\":\"File updated\",\"data\":${body}}"))
//
//                .otherwise()
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(400))
//                .setBody(simple("{\"status\":\"error\",\"message\":\"drive-files supports: create, list, get, copy, delete, update\"}"))
//                .endChoice()
//
//                // ══════════════════════════════════════════════════════════════
//                // API: drive-changes
//                // ══════════════════════════════════════════════════════════════
//                .when(simple("${body[object]} == 'drive-changes'"))
//                .choice()
//
//                .when(simple("${body[operation]} == 'getStartPageToken'"))
//                .process(exchange -> {
//                    Map<String, Object> p = body(exchange);
//                    if (p.get("driveId")           != null) exchange.getIn().setHeader("CamelGoogleDrive.driveId",           p.get("driveId"));
//                    if (p.get("supportsAllDrives") != null) exchange.getIn().setHeader("CamelGoogleDrive.supportsAllDrives", p.get("supportsAllDrives"));
//                    exchange.getIn().setBody(null);
//                })
//                .toD(driveUri("drive-changes", "getStartPageToken"))
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
//                .setBody(simple("{\"status\":\"success\",\"data\":${body}}"))
//
//                .when(simple("${body[operation]} == 'list'"))
//                .process(exchange -> {
//                    Map<String, Object> p = body(exchange);
//                    exchange.getIn().setHeader("CamelGoogleDrive.pageToken", require(p, "pageToken"));
//                    if (p.get("driveId")                   != null) exchange.getIn().setHeader("CamelGoogleDrive.driveId",                   p.get("driveId"));
//                    if (p.get("pageSize")                  != null) exchange.getIn().setHeader("CamelGoogleDrive.pageSize",                  p.get("pageSize"));
//                    if (p.get("includeItemsFromAllDrives") != null) exchange.getIn().setHeader("CamelGoogleDrive.includeItemsFromAllDrives", p.get("includeItemsFromAllDrives"));
//                    if (p.get("includeRemoved")            != null) exchange.getIn().setHeader("CamelGoogleDrive.includeRemoved",            p.get("includeRemoved"));
//                    if (p.get("restrictToMyDrive")         != null) exchange.getIn().setHeader("CamelGoogleDrive.restrictToMyDrive",         p.get("restrictToMyDrive"));
//                    if (p.get("spaces")                    != null) exchange.getIn().setHeader("CamelGoogleDrive.spaces",                    p.get("spaces"));
//                    if (p.get("supportsAllDrives")         != null) exchange.getIn().setHeader("CamelGoogleDrive.supportsAllDrives",         p.get("supportsAllDrives"));
//                    exchange.getIn().setBody(null);
//                })
//                .toD(driveUri("drive-changes", "list"))
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
//                .setBody(simple("{\"status\":\"success\",\"data\":${body}}"))
//
//                .when(simple("${body[operation]} == 'watch'"))
//                .process(exchange -> {
//                    Map<String, Object> p = body(exchange);
//                    exchange.getIn().setHeader("CamelGoogleDrive.pageToken", require(p, "pageToken"));
//                    if (p.get("driveId")           != null) exchange.getIn().setHeader("CamelGoogleDrive.driveId",           p.get("driveId"));
//                    if (p.get("supportsAllDrives") != null) exchange.getIn().setHeader("CamelGoogleDrive.supportsAllDrives", p.get("supportsAllDrives"));
//                    if (p.get("includeRemoved")    != null) exchange.getIn().setHeader("CamelGoogleDrive.includeRemoved",    p.get("includeRemoved"));
//                    Channel channel = new Channel();
//                    channel.setId((String) require(p, "channelId"));
//                    channel.setType((String) p.getOrDefault("channelType", "web_hook"));
//                    channel.setAddress((String) require(p, "webhookAddress"));
//                    if (p.get("channelToken") != null) channel.setToken((String) p.get("channelToken"));
//                    exchange.getIn().setHeader("CamelGoogleDrive.contentChannel", channel);
//                    exchange.getIn().setBody(null);
//                })
//                .toD(driveUri("drive-changes", "watch"))
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
//                .setBody(simple("{\"status\":\"success\",\"message\":\"Change watch created\",\"data\":${body}}"))
//
//                .otherwise()
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(400))
//                .setBody(simple("{\"status\":\"error\",\"message\":\"drive-changes supports: getStartPageToken, list, watch\"}"))
//                .endChoice()
//
//                // ══════════════════════════════════════════════════════════════
//                // API: drive-channels
//                // ══════════════════════════════════════════════════════════════
//                .when(simple("${body[object]} == 'drive-channels'"))
//                .choice()
//
//                .when(simple("${body[operation]} == 'stop'"))
//                .process(exchange -> {
//                    Map<String, Object> p = body(exchange);
//                    Channel channel = new Channel();
//                    channel.setId((String) require(p, "channelId"));
//                    channel.setResourceId((String) require(p, "resourceId"));
//                    if (p.get("channelToken") != null) channel.setToken((String) p.get("channelToken"));
//                    exchange.getIn().setHeader("CamelGoogleDrive.contentChannel", channel);
//                    exchange.getIn().setBody(null);
//                })
//                .toD(driveUri("drive-channels", "stop"))
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
//                .setBody(simple("{\"status\":\"success\",\"message\":\"Channel stopped\"}"))
//
//                .otherwise()
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(400))
//                .setBody(simple("{\"status\":\"error\",\"message\":\"drive-channels supports: stop\"}"))
//                .endChoice()
//
//                // ══════════════════════════════════════════════════════════════
//                // API: drive-comments
//                // ══════════════════════════════════════════════════════════════
//                .when(simple("${body[object]} == 'drive-comments'"))
//                .choice()
//
//                .when(simple("${body[operation]} == 'create'"))
//                .process(exchange -> {
//                    Map<String, Object> p = body(exchange);
//                    exchange.getIn().setHeader("CamelGoogleDrive.fileId", require(p, "fileId"));
//                    String fields = p.get("fields") != null ? (String) p.get("fields") : "id,content,author,createdTime";
//                    exchange.getIn().setHeader("CamelGoogleDrive.fields", fields);
//                    Comment comment = new Comment();
//                    comment.setContent((String) require(p, "content"));
//                    exchange.getIn().setHeader("CamelGoogleDrive.content", comment);
//                    exchange.getIn().setBody(null);
//                })
//                .toD(driveUri("drive-comments", "create"))
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
//                .setBody(simple("{\"status\":\"success\",\"message\":\"Comment created\",\"data\":${body}}"))
//
//                .when(simple("${body[operation]} == 'get'"))
//                .process(exchange -> {
//                    Map<String, Object> p = body(exchange);
//                    exchange.getIn().setHeader("CamelGoogleDrive.fileId",    require(p, "fileId"));
//                    exchange.getIn().setHeader("CamelGoogleDrive.commentId", require(p, "commentId"));
//                    String fields = p.get("fields") != null ? (String) p.get("fields") : "id,content,author,createdTime";
//                    exchange.getIn().setHeader("CamelGoogleDrive.fields", fields);
//                    if (p.get("includeDeleted") != null) exchange.getIn().setHeader("CamelGoogleDrive.includeDeleted", p.get("includeDeleted"));
//                    exchange.getIn().setBody(null);
//                })
//                .toD(driveUri("drive-comments", "get"))
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
//                .setBody(simple("{\"status\":\"success\",\"data\":${body}}"))
//
//                .when(simple("${body[operation]} == 'list'"))
//                .process(exchange -> {
//                    Map<String, Object> p = body(exchange);
//                    exchange.getIn().setHeader("CamelGoogleDrive.fileId", require(p, "fileId"));
//                    String fields = p.get("fields") != null ? (String) p.get("fields") : "id,content,author,createdTime";
//                    exchange.getIn().setHeader("CamelGoogleDrive.fields", fields);
//                    if (p.get("pageSize")          != null) exchange.getIn().setHeader("CamelGoogleDrive.pageSize",          p.get("pageSize"));
//                    if (p.get("pageToken")         != null) exchange.getIn().setHeader("CamelGoogleDrive.pageToken",         p.get("pageToken"));
//                    if (p.get("includeDeleted")    != null) exchange.getIn().setHeader("CamelGoogleDrive.includeDeleted",    p.get("includeDeleted"));
//                    if (p.get("startModifiedTime") != null) exchange.getIn().setHeader("CamelGoogleDrive.startModifiedTime", p.get("startModifiedTime"));
//                    exchange.getIn().setBody(null);
//                })
//                .toD(driveUri("drive-comments", "list"))
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
//                .setBody(simple("{\"status\":\"success\",\"data\":${body}}"))
//
//                .when(simple("${body[operation]} == 'update'"))
//                .process(exchange -> {
//                    Map<String, Object> p = body(exchange);
//                    exchange.getIn().setHeader("CamelGoogleDrive.fileId",    require(p, "fileId"));
//                    exchange.getIn().setHeader("CamelGoogleDrive.commentId", require(p, "commentId"));
//                    String fields = p.get("fields") != null ? (String) p.get("fields") : "id,content,author,createdTime";
//                    exchange.getIn().setHeader("CamelGoogleDrive.fields", fields);
//                    Comment comment = new Comment();
//                    comment.setContent((String) require(p, "content"));
//                    exchange.getIn().setHeader("CamelGoogleDrive.content", comment);
//                    exchange.getIn().setBody(null);
//                })
//                .toD(driveUri("drive-comments", "update"))
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
//                .setBody(simple("{\"status\":\"success\",\"message\":\"Comment updated\",\"data\":${body}}"))
//
//                .when(simple("${body[operation]} == 'delete'"))
//                .process(exchange -> {
//                    Map<String, Object> p = body(exchange);
//                    exchange.getIn().setHeader("CamelGoogleDrive.fileId",    require(p, "fileId"));
//                    exchange.getIn().setHeader("CamelGoogleDrive.commentId", require(p, "commentId"));
//                    exchange.getIn().setBody(null);
//                })
//                .toD(driveUri("drive-comments", "delete"))
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
//                .setBody(simple("{\"status\":\"success\",\"message\":\"Comment deleted\"}"))
//
//                .otherwise()
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(400))
//                .setBody(simple("{\"status\":\"error\",\"message\":\"drive-comments supports: create, get, list, update, delete\"}"))
//                .endChoice()
//
//                // ══════════════════════════════════════════════════════════════
//                // API: drive-drives
//                // ══════════════════════════════════════════════════════════════
//                .when(simple("${body[object]} == 'drive-drives'"))
//                .choice()
//
//                .when(simple("${body[operation]} == 'create'"))
//                .process(exchange -> {
//                    Map<String, Object> p = body(exchange);
//                    exchange.getIn().setHeader("CamelGoogleDrive.requestId", require(p, "requestId"));
//                    Drive drive = new Drive();
//                    drive.setName((String) require(p, "name"));
//                    exchange.getIn().setHeader("CamelGoogleDrive.content", drive);
//                    exchange.getIn().setBody(null);
//                })
//                .toD(driveUri("drive-drives", "create"))
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
//                .setBody(simple("{\"status\":\"success\",\"message\":\"Shared drive created\",\"data\":${body}}"))
//
//                .when(simple("${body[operation]} == 'get'"))
//                .process(exchange -> {
//                    Map<String, Object> p = body(exchange);
//                    exchange.getIn().setHeader("CamelGoogleDrive.driveId", require(p, "driveId"));
//                    exchange.getIn().setBody(null);
//                })
//                .toD(driveUri("drive-drives", "get"))
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
//                .setBody(simple("{\"status\":\"success\",\"data\":${body}}"))
//
//                .when(simple("${body[operation]} == 'list'"))
//                .process(exchange -> {
//                    Map<String, Object> p = body(exchange);
//                    if (p.get("pageSize")  != null) exchange.getIn().setHeader("CamelGoogleDrive.pageSize",  p.get("pageSize"));
//                    if (p.get("pageToken") != null) exchange.getIn().setHeader("CamelGoogleDrive.pageToken", p.get("pageToken"));
//                    if (p.get("query")     != null) exchange.getIn().setHeader("CamelGoogleDrive.q",         p.get("query"));
//                    exchange.getIn().setBody(null);
//                })
//                .toD(driveUri("drive-drives", "list"))
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
//                .setBody(simple("{\"status\":\"success\",\"data\":${body}}"))
//
//                .when(simple("${body[operation]} == 'update'"))
//                .process(exchange -> {
//                    Map<String, Object> p = body(exchange);
//                    exchange.getIn().setHeader("CamelGoogleDrive.driveId", require(p, "driveId"));
//                    Drive drive = new Drive();
//                    if (p.get("name") != null) drive.setName((String) p.get("name"));
//                    exchange.getIn().setHeader("CamelGoogleDrive.content", drive);
//                    exchange.getIn().setBody(null);
//                })
//                .toD(driveUri("drive-drives", "update"))
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
//                .setBody(simple("{\"status\":\"success\",\"message\":\"Shared drive updated\",\"data\":${body}}"))
//
//                .when(simple("${body[operation]} == 'delete'"))
//                .process(exchange -> {
//                    Map<String, Object> p = body(exchange);
//                    exchange.getIn().setHeader("CamelGoogleDrive.driveId", require(p, "driveId"));
//                    if (p.get("allowItemDeletion") != null) exchange.getIn().setHeader("CamelGoogleDrive.allowItemDeletion", p.get("allowItemDeletion"));
//                    exchange.getIn().setBody(null);
//                })
//                .toD(driveUri("drive-drives", "delete"))
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
//                .setBody(simple("{\"status\":\"success\",\"message\":\"Shared drive permanently deleted\"}"))
//
//                .when(simple("${body[operation]} == 'hide'"))
//                .process(exchange -> {
//                    Map<String, Object> p = body(exchange);
//                    exchange.getIn().setHeader("CamelGoogleDrive.driveId", require(p, "driveId"));
//                    exchange.getIn().setBody(null);
//                })
//                .toD(driveUri("drive-drives", "hide"))
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
//                .setBody(simple("{\"status\":\"success\",\"message\":\"Shared drive hidden\"}"))
//
//                .when(simple("${body[operation]} == 'unhide'"))
//                .process(exchange -> {
//                    Map<String, Object> p = body(exchange);
//                    exchange.getIn().setHeader("CamelGoogleDrive.driveId", require(p, "driveId"));
//                    exchange.getIn().setBody(null);
//                })
//                .toD(driveUri("drive-drives", "unhide"))
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
//                .setBody(simple("{\"status\":\"success\",\"message\":\"Shared drive restored to default view\"}"))
//
//                .otherwise()
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(400))
//                .setBody(simple("{\"status\":\"error\",\"message\":\"drive-drives supports: create, get, list, update, delete, hide, unhide\"}"))
//                .endChoice()
//
//                // ══════════════════════════════════════════════════════════════
//                // API: drive-permissions
//                // ══════════════════════════════════════════════════════════════
//                .when(simple("${body[object]} == 'drive-permissions'"))
//                .choice()
//
//                .when(simple("${body[operation]} == 'create'"))
//                .process(exchange -> {
//                    Map<String, Object> p = body(exchange);
//                    exchange.getIn().setHeader("CamelGoogleDrive.fileId", require(p, "fileId"));
//                    if (p.get("sendNotificationEmail") != null) exchange.getIn().setHeader("CamelGoogleDrive.sendNotificationEmail", p.get("sendNotificationEmail"));
//                    if (p.get("emailMessage")          != null) exchange.getIn().setHeader("CamelGoogleDrive.emailMessage",          p.get("emailMessage"));
//                    if (p.get("supportsAllDrives")     != null) exchange.getIn().setHeader("CamelGoogleDrive.supportsAllDrives",     p.get("supportsAllDrives"));
//                    Permission permission = new Permission();
//                    permission.setType((String) require(p, "type"));
//                    permission.setRole((String) require(p, "role"));
//                    if (p.get("emailAddress") != null) permission.setEmailAddress((String) p.get("emailAddress"));
//                    if (p.get("domain")       != null) permission.setDomain((String) p.get("domain"));
//                    exchange.getIn().setHeader("CamelGoogleDrive.content", permission);
//                    exchange.getIn().setBody(null);
//                })
//                .toD(driveUri("drive-permissions", "create"))
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
//                .setBody(simple("{\"status\":\"success\",\"message\":\"Permission created\",\"data\":${body}}"))
//
//                .when(simple("${body[operation]} == 'get'"))
//                .process(exchange -> {
//                    Map<String, Object> p = body(exchange);
//                    exchange.getIn().setHeader("CamelGoogleDrive.fileId",       require(p, "fileId"));
//                    exchange.getIn().setHeader("CamelGoogleDrive.permissionId", require(p, "permissionId"));
//                    if (p.get("supportsAllDrives") != null) exchange.getIn().setHeader("CamelGoogleDrive.supportsAllDrives", p.get("supportsAllDrives"));
//                    exchange.getIn().setBody(null);
//                })
//                .toD(driveUri("drive-permissions", "get"))
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
//                .setBody(simple("{\"status\":\"success\",\"data\":${body}}"))
//
//                .when(simple("${body[operation]} == 'list'"))
//                .process(exchange -> {
//                    Map<String, Object> p = body(exchange);
//                    exchange.getIn().setHeader("CamelGoogleDrive.fileId", require(p, "fileId"));
//                    if (p.get("pageSize")          != null) exchange.getIn().setHeader("CamelGoogleDrive.pageSize",          p.get("pageSize"));
//                    if (p.get("pageToken")         != null) exchange.getIn().setHeader("CamelGoogleDrive.pageToken",         p.get("pageToken"));
//                    if (p.get("supportsAllDrives") != null) exchange.getIn().setHeader("CamelGoogleDrive.supportsAllDrives", p.get("supportsAllDrives"));
//                    exchange.getIn().setBody(null);
//                })
//                .toD(driveUri("drive-permissions", "list"))
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
//                .setBody(simple("{\"status\":\"success\",\"data\":${body}}"))
//
//                .when(simple("${body[operation]} == 'update'"))
//                .process(exchange -> {
//                    Map<String, Object> p = body(exchange);
//                    exchange.getIn().setHeader("CamelGoogleDrive.fileId",       require(p, "fileId"));
//                    exchange.getIn().setHeader("CamelGoogleDrive.permissionId", require(p, "permissionId"));
//                    if (p.get("supportsAllDrives") != null) exchange.getIn().setHeader("CamelGoogleDrive.supportsAllDrives", p.get("supportsAllDrives"));
//                    if (p.get("transferOwnership") != null) exchange.getIn().setHeader("CamelGoogleDrive.transferOwnership", p.get("transferOwnership"));
//                    Permission permission = new Permission();
//                    permission.setRole((String) require(p, "role"));
//                    exchange.getIn().setHeader("CamelGoogleDrive.content", permission);
//                    exchange.getIn().setBody(null);
//                })
//                .toD(driveUri("drive-permissions", "update"))
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
//                .setBody(simple("{\"status\":\"success\",\"message\":\"Permission updated\",\"data\":${body}}"))
//
//                .when(simple("${body[operation]} == 'delete'"))
//                .process(exchange -> {
//                    Map<String, Object> p = body(exchange);
//                    exchange.getIn().setHeader("CamelGoogleDrive.fileId",       require(p, "fileId"));
//                    exchange.getIn().setHeader("CamelGoogleDrive.permissionId", require(p, "permissionId"));
//                    if (p.get("supportsAllDrives") != null) exchange.getIn().setHeader("CamelGoogleDrive.supportsAllDrives", p.get("supportsAllDrives"));
//                    exchange.getIn().setBody(null);
//                })
//                .toD(driveUri("drive-permissions", "delete"))
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
//                .setBody(simple("{\"status\":\"success\",\"message\":\"Permission removed\"}"))
//
//                .otherwise()
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(400))
//                .setBody(simple("{\"status\":\"error\",\"message\":\"drive-permissions supports: create, get, list, update, delete\"}"))
//                .endChoice()
//
//                // ══════════════════════════════════════════════════════════════
//                // API: drive-replies
//                // ══════════════════════════════════════════════════════════════
//                .when(simple("${body[object]} == 'drive-replies'"))
//                .choice()
//
//                .when(simple("${body[operation]} == 'create'"))
//                .process(exchange -> {
//                    Map<String, Object> p = body(exchange);
//                    exchange.getIn().setHeader("CamelGoogleDrive.fileId",    require(p, "fileId"));
//                    exchange.getIn().setHeader("CamelGoogleDrive.commentId", require(p, "commentId"));
//                    Reply reply = new Reply();
//                    reply.setContent((String) require(p, "content"));
//                    exchange.getIn().setHeader("CamelGoogleDrive.content", reply);
//                    exchange.getIn().setBody(null);
//                })
//                .toD(driveUri("drive-replies", "create"))
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
//                .setBody(simple("{\"status\":\"success\",\"message\":\"Reply created\",\"data\":${body}}"))
//
//                .when(simple("${body[operation]} == 'get'"))
//                .process(exchange -> {
//                    Map<String, Object> p = body(exchange);
//                    exchange.getIn().setHeader("CamelGoogleDrive.fileId",    require(p, "fileId"));
//                    exchange.getIn().setHeader("CamelGoogleDrive.commentId", require(p, "commentId"));
//                    exchange.getIn().setHeader("CamelGoogleDrive.replyId",   require(p, "replyId"));
//                    if (p.get("includeDeleted") != null) exchange.getIn().setHeader("CamelGoogleDrive.includeDeleted", p.get("includeDeleted"));
//                    exchange.getIn().setBody(null);
//                })
//                .toD(driveUri("drive-replies", "get"))
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
//                .setBody(simple("{\"status\":\"success\",\"data\":${body}}"))
//
//                .when(simple("${body[operation]} == 'list'"))
//                .process(exchange -> {
//                    Map<String, Object> p = body(exchange);
//                    exchange.getIn().setHeader("CamelGoogleDrive.fileId",    require(p, "fileId"));
//                    exchange.getIn().setHeader("CamelGoogleDrive.commentId", require(p, "commentId"));
//                    if (p.get("pageSize")       != null) exchange.getIn().setHeader("CamelGoogleDrive.pageSize",       p.get("pageSize"));
//                    if (p.get("pageToken")      != null) exchange.getIn().setHeader("CamelGoogleDrive.pageToken",      p.get("pageToken"));
//                    if (p.get("includeDeleted") != null) exchange.getIn().setHeader("CamelGoogleDrive.includeDeleted", p.get("includeDeleted"));
//                    exchange.getIn().setBody(null);
//                })
//                .toD(driveUri("drive-replies", "list"))
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
//                .setBody(simple("{\"status\":\"success\",\"data\":${body}}"))
//
//                .when(simple("${body[operation]} == 'update'"))
//                .process(exchange -> {
//                    Map<String, Object> p = body(exchange);
//                    exchange.getIn().setHeader("CamelGoogleDrive.fileId",    require(p, "fileId"));
//                    exchange.getIn().setHeader("CamelGoogleDrive.commentId", require(p, "commentId"));
//                    exchange.getIn().setHeader("CamelGoogleDrive.replyId",   require(p, "replyId"));
//                    Reply reply = new Reply();
//                    reply.setContent((String) require(p, "content"));
//                    exchange.getIn().setHeader("CamelGoogleDrive.content", reply);
//                    exchange.getIn().setBody(null);
//                })
//                .toD(driveUri("drive-replies", "update"))
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
//                .setBody(simple("{\"status\":\"success\",\"message\":\"Reply updated\",\"data\":${body}}"))
//
//                .when(simple("${body[operation]} == 'delete'"))
//                .process(exchange -> {
//                    Map<String, Object> p = body(exchange);
//                    exchange.getIn().setHeader("CamelGoogleDrive.fileId",    require(p, "fileId"));
//                    exchange.getIn().setHeader("CamelGoogleDrive.commentId", require(p, "commentId"));
//                    exchange.getIn().setHeader("CamelGoogleDrive.replyId",   require(p, "replyId"));
//                    exchange.getIn().setBody(null);
//                })
//                .toD(driveUri("drive-replies", "delete"))
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
//                .setBody(simple("{\"status\":\"success\",\"message\":\"Reply deleted\"}"))
//
//                .otherwise()
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(400))
//                .setBody(simple("{\"status\":\"error\",\"message\":\"drive-replies supports: create, get, list, update, delete\"}"))
//                .endChoice()
//
//                // ══════════════════════════════════════════════════════════════
//                // API: drive-revisions
//                // ══════════════════════════════════════════════════════════════
//                .when(simple("${body[object]} == 'drive-revisions'"))
//                .choice()
//
//                .when(simple("${body[operation]} == 'get'"))
//                .process(exchange -> {
//                    Map<String, Object> p = body(exchange);
//                    exchange.getIn().setHeader("CamelGoogleDrive.fileId",     require(p, "fileId"));
//                    exchange.getIn().setHeader("CamelGoogleDrive.revisionId", require(p, "revisionId"));
//                    if (p.get("fields") != null) exchange.getIn().setHeader("CamelGoogleDrive.fields", p.get("fields"));
//                    exchange.getIn().setBody(null);
//                })
//                .toD(driveUri("drive-revisions", "get"))
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
//                .setBody(simple("{\"status\":\"success\",\"data\":${body}}"))
//
//                .when(simple("${body[operation]} == 'list'"))
//                .process(exchange -> {
//                    Map<String, Object> p = body(exchange);
//                    exchange.getIn().setHeader("CamelGoogleDrive.fileId", require(p, "fileId"));
//                    if (p.get("pageSize")  != null) exchange.getIn().setHeader("CamelGoogleDrive.pageSize",  p.get("pageSize"));
//                    if (p.get("pageToken") != null) exchange.getIn().setHeader("CamelGoogleDrive.pageToken", p.get("pageToken"));
//                    if (p.get("fields")    != null) exchange.getIn().setHeader("CamelGoogleDrive.fields",    p.get("fields"));
//                    exchange.getIn().setBody(null);
//                })
//                .toD(driveUri("drive-revisions", "list"))
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
//                .setBody(simple("{\"status\":\"success\",\"data\":${body}}"))
//
//                .when(simple("${body[operation]} == 'update'"))
//                .process(exchange -> {
//                    Map<String, Object> p = body(exchange);
//                    exchange.getIn().setHeader("CamelGoogleDrive.fileId",     require(p, "fileId"));
//                    exchange.getIn().setHeader("CamelGoogleDrive.revisionId", require(p, "revisionId"));
//                    Revision revision = new Revision();
//                    if (p.get("keepForever") != null) revision.setKeepForever((Boolean) p.get("keepForever"));
//                    if (p.get("publishAuto") != null) revision.setPublishAuto((Boolean) p.get("publishAuto"));
//                    if (p.get("published")   != null) revision.setPublished((Boolean) p.get("published"));
//                    exchange.getIn().setHeader("CamelGoogleDrive.content", revision);
//                    exchange.getIn().setBody(null);
//                })
//                .toD(driveUri("drive-revisions", "update"))
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
//                .setBody(simple("{\"status\":\"success\",\"message\":\"Revision updated\",\"data\":${body}}"))
//
//                .when(simple("${body[operation]} == 'delete'"))
//                .process(exchange -> {
//                    Map<String, Object> p = body(exchange);
//                    exchange.getIn().setHeader("CamelGoogleDrive.fileId",     require(p, "fileId"));
//                    exchange.getIn().setHeader("CamelGoogleDrive.revisionId", require(p, "revisionId"));
//                    exchange.getIn().setBody(null);
//                })
//                .toD(driveUri("drive-revisions", "delete"))
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
//                .setBody(simple("{\"status\":\"success\",\"message\":\"Revision deleted\"}"))
//
//                .otherwise()
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(400))
//                .setBody(simple("{\"status\":\"error\",\"message\":\"drive-revisions supports: get, list, update, delete\"}"))
//                .endChoice()
//
//                // ══════════════════════════════════════════════════════════════
//                // API: drive-teamdrives (deprecated — prefer drive-drives)
//                // ══════════════════════════════════════════════════════════════
//                .when(simple("${body[object]} == 'drive-teamdrives'"))
//                .choice()
//
//                .when(simple("${body[operation]} == 'create'"))
//                .process(exchange -> {
//                    Map<String, Object> p = body(exchange);
//                    exchange.getIn().setHeader("CamelGoogleDrive.requestId", require(p, "requestId"));
//                    com.google.api.services.drive.model.TeamDrive td = new com.google.api.services.drive.model.TeamDrive();
//                    td.setName((String) require(p, "name"));
//                    exchange.getIn().setHeader("CamelGoogleDrive.content", td);
//                    exchange.getIn().setBody(null);
//                })
//                .toD(driveUri("drive-teamdrives", "create"))
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
//                .setBody(simple("{\"status\":\"success\",\"message\":\"Team Drive created\",\"data\":${body}}"))
//
//                .when(simple("${body[operation]} == 'get'"))
//                .process(exchange -> {
//                    Map<String, Object> p = body(exchange);
//                    exchange.getIn().setHeader("CamelGoogleDrive.teamDriveId", require(p, "teamDriveId"));
//                    exchange.getIn().setBody(null);
//                })
//                .toD(driveUri("drive-teamdrives", "get"))
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
//                .setBody(simple("{\"status\":\"success\",\"data\":${body}}"))
//
//                .when(simple("${body[operation]} == 'list'"))
//                .process(exchange -> {
//                    Map<String, Object> p = body(exchange);
//                    if (p.get("pageSize")  != null) exchange.getIn().setHeader("CamelGoogleDrive.pageSize",  p.get("pageSize"));
//                    if (p.get("pageToken") != null) exchange.getIn().setHeader("CamelGoogleDrive.pageToken", p.get("pageToken"));
//                    if (p.get("query")     != null) exchange.getIn().setHeader("CamelGoogleDrive.q",         p.get("query"));
//                    exchange.getIn().setBody(null);
//                })
//                .toD(driveUri("drive-teamdrives", "list"))
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
//                .setBody(simple("{\"status\":\"success\",\"data\":${body}}"))
//
//                .when(simple("${body[operation]} == 'update'"))
//                .process(exchange -> {
//                    Map<String, Object> p = body(exchange);
//                    exchange.getIn().setHeader("CamelGoogleDrive.teamDriveId", require(p, "teamDriveId"));
//                    com.google.api.services.drive.model.TeamDrive td = new com.google.api.services.drive.model.TeamDrive();
//                    if (p.get("name") != null) td.setName((String) p.get("name"));
//                    exchange.getIn().setHeader("CamelGoogleDrive.content", td);
//                    exchange.getIn().setBody(null);
//                })
//                .toD(driveUri("drive-teamdrives", "update"))
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
//                .setBody(simple("{\"status\":\"success\",\"message\":\"Team Drive updated\",\"data\":${body}}"))
//
//                .when(simple("${body[operation]} == 'delete'"))
//                .process(exchange -> {
//                    Map<String, Object> p = body(exchange);
//                    exchange.getIn().setHeader("CamelGoogleDrive.teamDriveId", require(p, "teamDriveId"));
//                    exchange.getIn().setBody(null);
//                })
//                .toD(driveUri("drive-teamdrives", "delete"))
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
//                .setBody(simple("{\"status\":\"success\",\"message\":\"Team Drive deleted\"}"))
//
//                .otherwise()
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(400))
//                .setBody(simple("{\"status\":\"error\",\"message\":\"drive-teamdrives supports: create, get, list, update, delete\"}"))
//                .endChoice()
//
//                // ── Unknown object ────────────────────────────────────────────
//                .otherwise()
//                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(400))
//                .setBody(simple("{\"status\":\"error\",\"message\":\"Unknown object '${body[object]}'. "
//                        + "Supported: drive-files, drive-changes, drive-channels, drive-comments, "
//                        + "drive-drives, drive-permissions, drive-replies, drive-revisions, drive-teamdrives\"}"))
//                .end();
//    }
//
//    // ── Private helpers ───────────────────────────────────────────────────────
//
//    @SuppressWarnings("unchecked")
//    private Map<String, Object> body(Exchange exchange) {
//        return exchange.getIn().getBody(Map.class);
//    }
//
//    /** Null-safe: returns trimmed string or null if blank */
//    private String strVal(Object raw) {
//        if (raw == null) return null;
//        String s = raw.toString().trim();
//        return s.isEmpty() ? null : s;
//    }
//
//    private Object require(Map<String, Object> map, String key) {
//        Object v = map.get(key);
//        if (v == null || v.toString().isBlank())
//            throw new IllegalArgumentException("Missing required field: '" + key + "'");
//        return v;
//    }
//}
//
//


package com.autox.mcp.googledrive;

import com.google.api.client.http.ByteArrayContent;
import com.google.api.services.drive.model.Channel;
import com.google.api.services.drive.model.Comment;
import com.google.api.services.drive.model.Drive;
import com.google.api.services.drive.model.File;
import com.google.api.services.drive.model.FileList;
import com.google.api.services.drive.model.Permission;
import com.google.api.services.drive.model.Reply;
import com.google.api.services.drive.model.Revision;
import org.apache.camel.Exchange;
import org.apache.camel.ProducerTemplate;
import org.apache.camel.builder.RouteBuilder;
import org.apache.camel.model.rest.RestBindingMode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.Map;

/**
 * GoogleDriveUnifiedRoute — Camel Google Drive Component (Drive API v3)
 * Camel version: 4.18.x
 *
 * FIXES APPLIED:
 * ══════════════════════════════════════════════════════════════
 * FIX 1 — resolveFileId: removeHeaders("CamelGoogleDrive.*") on the
 *          sub-exchange before setting new headers, preventing stale
 *          headers from the parent exchange polluting the list call.
 *
 * FIX 2 — resolveFileId: URLEncoder.encode() on all credential values
 *          in the URI string to handle special characters (+, =, /)
 *          that are common in OAuth tokens and break URI parsing.
 *
 * FIX 3 — resolveFileId: Added detailed LOG.info() before and after
 *          the sub-exchange send for easier debugging.
 *
 * FIX 4 — drive-comments list/create/update: fields default changed
 *          from bare "id,content,author,createdTime" to the correct
 *          wrapped format "comments(id,content,author,createdTime)"
 *          that the Drive API v3 comments.list endpoint requires.
 *
 * FIX 5 — drive-comments get: fields default kept as bare
 *          "id,content,author,createdTime" (single object, no wrapper).
 *
 * CREDENTIAL READING — UNCHANGED FROM ORIGINAL
 * ══════════════════════════════════════════════════════════════
 * Wanaku sends credentials as Camel Exchange HEADERS, not in the body.
 * Fall back to body fields for direct REST callers that embed credentials
 * in the JSON body.
 *
 * REST ENDPOINT
 *   POST /api/Autox/googledrive
 *   Content-Type: application/json
 */
@Component
public class GoogleDriveRouteBuilder extends RouteBuilder {

    private static final Logger LOG = LoggerFactory.getLogger(GoogleDriveRouteBuilder.class);

    // ── URI builders ──────────────────────────────────────────────────────────

    private String driveUri(String apiName, String operation) {
        return "google-drive://" + apiName + "/" + operation
                + "?clientId=${header.clientId}"
                + "&clientSecret=${header.clientSecret}"
                + "&refreshToken=${header.refreshToken}"
                + "&applicationName=${header.applicationName}";
    }

    private String driveUriInBodyContent(String apiName, String operation) {
        return "google-drive://" + apiName + "/" + operation
                + "?clientId=${header.clientId}"
                + "&clientSecret=${header.clientSecret}"
                + "&refreshToken=${header.refreshToken}"
                + "&applicationName=${header.applicationName}"
                + "&inBody=content";
    }

    private String driveUriInBodyFile(String apiName, String operation) {
        return "google-drive://" + apiName + "/" + operation
                + "?clientId=${header.clientId}"
                + "&clientSecret=${header.clientSecret}"
                + "&refreshToken=${header.refreshToken}"
                + "&applicationName=${header.applicationName}"
                + "&inBody=file";
    }

    // ── Name resolver — FIXED ─────────────────────────────────────────────────
    //
    // FIX 1: removeHeaders("CamelGoogleDrive.*") clears all stale headers
    //        copied from the parent exchange before setting the sub-request
    //        headers, preventing header pollution.
    //
    // FIX 2: URLEncoder.encode() on all credential values so that special
    //        characters in OAuth tokens (+, =, /, //) don't corrupt the URI.
    //
    // FIX 3: LOG.info() at key points so failures are visible in logs.

    private String resolveFileId(Exchange exchange, String name, String mimeType) {
        String clientId     = exchange.getIn().getHeader("clientId",        String.class);
        String clientSecret = exchange.getIn().getHeader("clientSecret",    String.class);
        String refreshToken = exchange.getIn().getHeader("refreshToken",    String.class);
        String appName      = exchange.getIn().getHeader("applicationName", String.class);
        if (appName == null) appName = "";

        try {
            String q = "name = '" + name.replace("'", "\\'") + "' and trashed = false";
            if (mimeType != null) q += " and mimeType = '" + mimeType + "'";

            // FIX 2: URL-encode credentials to handle special characters in tokens
            String uri = "google-drive://drive-files/list"
                    + "?clientId="        + URLEncoder.encode(clientId,     StandardCharsets.UTF_8)
                    + "&clientSecret="    + URLEncoder.encode(clientSecret,  StandardCharsets.UTF_8)
                    + "&refreshToken="    + URLEncoder.encode(refreshToken,  StandardCharsets.UTF_8)
                    + "&applicationName=" + URLEncoder.encode(appName,       StandardCharsets.UTF_8);

            LOG.info("resolveFileId → name='{}' mimeType='{}' query='{}'", name, mimeType, q);

            Exchange sub = exchange.copy();
            sub.getIn().setBody(null);

            // FIX 1: Clear ALL CamelGoogleDrive.* headers from the copied exchange
            // before setting the ones we actually want for this sub-request.
            // Without this, stale headers from the parent (e.g. CamelGoogleDrive.fileId,
            // CamelGoogleDrive.fields) pollute the list call and cause 400 errors.
            sub.getIn().removeHeaders("CamelGoogleDrive.*");

            sub.getIn().setHeader("CamelGoogleDrive.q",        q);
            sub.getIn().setHeader("CamelGoogleDrive.pageSize",  1);
            sub.getIn().setHeader("CamelGoogleDrive.fields",   "files(id,name)");

            Exchange result;
            try (ProducerTemplate pt = exchange.getContext().createProducerTemplate()) {
                result = pt.send(uri, sub);
            }

            if (result.getException() != null) {
                throw new RuntimeException("Name resolution failed for '" + name + "': "
                        + result.getException().getMessage(), result.getException());
            }

            FileList fileList = result.getMessage().getBody(FileList.class);

            // FIX 3: Log what came back so silent null returns are visible
            LOG.info("resolveFileId → fileList={}", fileList);

            if (fileList == null || fileList.getFiles() == null || fileList.getFiles().isEmpty()) {
                LOG.warn("resolveFileId → no file found for name='{}'", name);
                return null;
            }

            String resolvedId = fileList.getFiles().get(0).getId();
            LOG.info("resolveFileId → resolved name='{}' to id='{}'", name, resolvedId);
            return resolvedId;

        } catch (Exception e) {
            throw new RuntimeException("resolveFileId failed for '" + name + "': " + e.getMessage(), e);
        }
    }

    // ── Route ─────────────────────────────────────────────────────────────────

    @Override
    public void configure() {

        // ── REST endpoint ─────────────────────────────────────────────────────
        restConfiguration()
                .component("servlet")
                .contextPath("/api/Autox")
                .bindingMode(RestBindingMode.off);

        rest("/googledrive")
                .post()
                .consumes("application/json")
                .produces("application/json")
                .to("direct:handleGoogleDrive");

        // ── Error handler ─────────────────────────────────────────────────────
        onException(Exception.class)
                .handled(true)
                .log("Error in GoogleDriveUnifiedRoute: ${exception.message}")
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(400))
                .setBody(simple("{\"status\":\"error\",\"message\":\"${exception.message}\"}"));

        // ══════════════════════════════════════════════════════════════════════
        //  SINGLE ROUTE
        //
        //  1. unmarshal JSON → Map
        //  2. Read credentials from HEADERS first (Wanaku pattern),
        //     fall back to body fields (direct REST call pattern)
        //  3. validate credentials
        //  4. promote/keep in Exchange headers → driveUri() picks them up
        //  5. validate object + operation
        //  6. route by object / operation
        // ══════════════════════════════════════════════════════════════════════
        from("direct:handleGoogleDrive")
                .routeId("googleDriveRoute")
                .log("Processing Google Drive request: ${body}")
                .unmarshal().json(org.apache.camel.model.dataformat.JsonLibrary.Jackson)
                .process(exchange -> {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> body = exchange.getIn().getBody(Map.class);

                    if (body == null || body.isEmpty())
                        throw new IllegalArgumentException("Request body cannot be empty");

                    // ══════════════════════════════════════════════════════════
                    // Read credentials from HEADERS first (Wanaku pattern).
                    // Fall back to body for direct REST callers.
                    // ══════════════════════════════════════════════════════════
                    String clientId        = exchange.getIn().getHeader("clientId",        String.class);
                    String clientSecret    = exchange.getIn().getHeader("clientSecret",    String.class);
                    String refreshToken    = exchange.getIn().getHeader("refreshToken",    String.class);
                    String applicationName = exchange.getIn().getHeader("applicationName", String.class);

                    if (clientId == null)        clientId        = strVal(body.remove("clientId"));
                    if (clientSecret == null)    clientSecret    = strVal(body.remove("clientSecret"));
                    if (refreshToken == null)    refreshToken    = strVal(body.remove("refreshToken"));
                    if (applicationName == null) applicationName = strVal(body.remove("applicationName"));

                    if (clientId == null || clientSecret == null || refreshToken == null)
                        throw new IllegalArgumentException(
                                "Missing required credentials: clientId, clientSecret, refreshToken. " +
                                "Send via Camel headers or include in the request body.");

                    if (applicationName == null) applicationName = "";

                    exchange.getIn().setHeader("clientId",        clientId);
                    exchange.getIn().setHeader("clientSecret",    clientSecret);
                    exchange.getIn().setHeader("refreshToken",    refreshToken);
                    exchange.getIn().setHeader("applicationName", applicationName);

                    LOG.info("Credentials resolved — clientId={}", clientId);

                    if (body.get("object") == null || body.get("object").toString().isBlank())
                        throw new IllegalArgumentException("Missing required field: 'object'");
                    if (body.get("operation") == null || body.get("operation").toString().isBlank())
                        throw new IllegalArgumentException("Missing required field: 'operation'");

                    LOG.info("GoogleDrive → object={}, operation={}",
                            body.get("object"), body.get("operation"));

                    exchange.getIn().setBody(body);
                })

                .choice()

                // ══════════════════════════════════════════════════════════════
                // API: drive-files
                // ══════════════════════════════════════════════════════════════
                .when(simple("${body[object]} == 'drive-files'"))
                .choice()

                .when(simple("${body[operation]} == 'create'"))
                .process(exchange -> {
                    Map<String, Object> p = body(exchange);
                    String filePath = (String) require(p, "filePath");
                    java.io.File localFile = new java.io.File(filePath);
                    if (!localFile.exists() || !localFile.canRead())
                        throw new IllegalArgumentException("File not accessible: " + filePath);
                    String mimeType = p.get("mimeType") != null
                            ? (String) p.get("mimeType") : "application/octet-stream";
                    String parentId = (String) p.get("parentFolderId");
                    if (parentId == null && p.get("parentFolderName") != null) {
                        parentId = resolveFileId(exchange,
                                (String) p.get("parentFolderName"),
                                "application/vnd.google-apps.folder");
                        if (parentId == null)
                            throw new IllegalArgumentException("Folder not found: " + p.get("parentFolderName"));
                    }
                    File meta = new File();
                    meta.setName(localFile.getName());
                    meta.setMimeType(mimeType);
                    if (parentId != null) meta.setParents(Collections.singletonList(parentId));
                    byte[] bytes = Files.readAllBytes(localFile.toPath());
                    exchange.getIn().setHeader("CamelGoogleDrive.mediaContent",
                            new ByteArrayContent(mimeType, bytes));
                    exchange.getIn().setBody(meta);
                })
                .toD(driveUriInBodyContent("drive-files", "create"))
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
                .setBody(simple("{\"status\":\"success\",\"message\":\"File uploaded\",\"data\":${body}}"))

                .when(simple("${body[operation]} == 'list'"))
                .process(exchange -> {
                    Map<String, Object> p = body(exchange);
                    if (p.get("query")     != null) exchange.getIn().setHeader("CamelGoogleDrive.q",         p.get("query"));
                    if (p.get("pageSize")  != null) exchange.getIn().setHeader("CamelGoogleDrive.pageSize",  p.get("pageSize"));
                    if (p.get("pageToken") != null) exchange.getIn().setHeader("CamelGoogleDrive.pageToken", p.get("pageToken"));
                    if (p.get("spaces")    != null) exchange.getIn().setHeader("CamelGoogleDrive.spaces",    p.get("spaces"));
                    if (p.get("fields")    != null) exchange.getIn().setHeader("CamelGoogleDrive.fields",    p.get("fields"));
                    exchange.getIn().setBody(null);
                })
                .toD(driveUri("drive-files", "list"))
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
                .setBody(simple("{\"status\":\"success\",\"data\":${body}}"))

                .when(simple("${body[operation]} == 'get'"))
                .process(exchange -> {
                    Map<String, Object> p = body(exchange);
                    String fileId = strVal(p.get("fileId"));
                    if (fileId == null && strVal(p.get("fileName")) != null) {
                        fileId = resolveFileId(exchange, strVal(p.get("fileName")), null);
                        if (fileId == null)
                            throw new IllegalArgumentException("File not found: " + p.get("fileName"));
                    }
                    if (fileId == null) throw new IllegalArgumentException("Provide 'fileId' or 'fileName'");
                    exchange.getIn().setHeader("CamelGoogleDrive.fileId", fileId);
                    if (p.get("fields") != null)
                        exchange.getIn().setHeader("CamelGoogleDrive.fields", p.get("fields"));
                    setBooleanHeader(exchange, "CamelGoogleDrive.supportsAllDrives", p.get("supportsAllDrives"));
                    exchange.getIn().setBody(null);
                })
                .toD(driveUri("drive-files", "get"))
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
                .setBody(simple("{\"status\":\"success\",\"data\":${body}}"))

                .when(simple("${body[operation]} == 'copy'"))
                .process(exchange -> {
                    Map<String, Object> p = body(exchange);
                    String fileId = strVal(p.get("fileId"));
                    if (fileId == null && p.get("fileName") != null) {
                        fileId = resolveFileId(exchange, (String) p.get("fileName"), null);
                        if (fileId == null)
                            throw new IllegalArgumentException("File not found: " + p.get("fileName"));
                    }
                    if (fileId == null) throw new IllegalArgumentException("Provide 'fileId' or 'fileName'");
                    String parentId = (String) p.get("parentFolderId");
                    if (parentId == null && p.get("parentFolderName") != null) {
                        parentId = resolveFileId(exchange,
                                (String) p.get("parentFolderName"),
                                "application/vnd.google-apps.folder");
                        if (parentId == null)
                            throw new IllegalArgumentException("Folder not found: " + p.get("parentFolderName"));
                    }
                    exchange.getIn().setHeader("CamelGoogleDrive.fileId", fileId);
                    File meta = new File();
                    if (p.get("name") != null) meta.setName((String) p.get("name"));
                    if (parentId != null) meta.setParents(Collections.singletonList(parentId));
                    exchange.getIn().setHeader("CamelGoogleDrive.file", meta);
                    exchange.getIn().setBody(null);
                })
                .toD(driveUri("drive-files", "copy"))
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
                .setBody(simple("{\"status\":\"success\",\"message\":\"File copied\",\"data\":${body}}"))

                .when(simple("${body[operation]} == 'delete'"))
                .process(exchange -> {
                    Map<String, Object> p = body(exchange);
                    String fileId = strVal(p.get("fileId"));
                    if (fileId == null && p.get("fileName") != null) {
                        fileId = resolveFileId(exchange, (String) p.get("fileName"), null);
                        if (fileId == null)
                            throw new IllegalArgumentException("File not found: " + p.get("fileName"));
                    }
                    if (fileId == null) throw new IllegalArgumentException("Provide 'fileId' or 'fileName'");
                    exchange.getIn().setHeader("CamelGoogleDrive.fileId", fileId);
                    exchange.getIn().setBody(null);
                })
                .toD(driveUri("drive-files", "delete"))
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
                .setBody(simple("{\"status\":\"success\",\"message\":\"File permanently deleted\"}"))

                .when(simple("${body[operation]} == 'update'"))
                .process(exchange -> {
                    Map<String, Object> p = body(exchange);
                    String fileId = strVal(p.get("fileId"));
                    if (fileId == null && p.get("fileName") != null) {
                        fileId = resolveFileId(exchange, (String) p.get("fileName"), null);
                        if (fileId == null)
                            throw new IllegalArgumentException("File not found: " + p.get("fileName"));
                    }
                    if (fileId == null) throw new IllegalArgumentException("Provide 'fileId' or 'fileName'");
                    exchange.getIn().removeHeaders("CamelGoogleDrive.*");
                    exchange.getIn().setHeader("CamelGoogleDrive.fileId", fileId);
                    if (p.get("addParents")    != null)
                        exchange.getIn().setHeader("CamelGoogleDrive.addParents",    p.get("addParents"));
                    if (p.get("removeParents") != null)
                        exchange.getIn().setHeader("CamelGoogleDrive.removeParents", p.get("removeParents"));
                    if (p.get("filePath") != null) {
                        java.io.File localFile = new java.io.File((String) p.get("filePath"));
                        if (!localFile.exists() || !localFile.canRead())
                            throw new IllegalArgumentException("File not accessible: " + p.get("filePath"));
                        String mimeType = p.get("mimeType") != null
                                ? (String) p.get("mimeType") : "application/octet-stream";
                        byte[] bytes = Files.readAllBytes(localFile.toPath());
                        exchange.getIn().setHeader("CamelGoogleDrive.mediaContent",
                                new ByteArrayContent(mimeType, bytes));
                    }
                    File meta = new File();
                    if (p.get("name")        != null) meta.setName((String) p.get("name"));
                    if (p.get("description") != null) meta.setDescription((String) p.get("description"));
                    if (p.get("mimeType")    != null) meta.setMimeType((String) p.get("mimeType"));
                    exchange.getIn().setBody(meta);
                })
                .toD(driveUriInBodyFile("drive-files", "update"))
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
                .setBody(simple("{\"status\":\"success\",\"message\":\"File updated\",\"data\":${body}}"))

                .otherwise()
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(400))
                .setBody(simple("{\"status\":\"error\",\"message\":\"drive-files supports: create, list, get, copy, delete, update\"}"))
                .endChoice()

                // ══════════════════════════════════════════════════════════════
                // API: drive-changes
                // ══════════════════════════════════════════════════════════════
                .when(simple("${body[object]} == 'drive-changes'"))
                .choice()

                .when(simple("${body[operation]} == 'getStartPageToken'"))
                .process(exchange -> {
                    Map<String, Object> p = body(exchange);
                    if (p.get("driveId") != null)
                        exchange.getIn().setHeader("CamelGoogleDrive.driveId", p.get("driveId"));
                    setBooleanHeader(exchange, "CamelGoogleDrive.supportsAllDrives", p.get("supportsAllDrives"));
                    exchange.getIn().setBody(null);
                })
                .toD(driveUri("drive-changes", "getStartPageToken"))
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
                .setBody(simple("{\"status\":\"success\",\"data\":${body}}"))

                .when(simple("${body[operation]} == 'list'"))
                .process(exchange -> {
                    Map<String, Object> p = body(exchange);
                    exchange.getIn().setHeader("CamelGoogleDrive.pageToken", require(p, "pageToken"));
                    if (p.get("driveId")   != null) exchange.getIn().setHeader("CamelGoogleDrive.driveId",   p.get("driveId"));
                    if (p.get("pageSize")  != null) exchange.getIn().setHeader("CamelGoogleDrive.pageSize",  p.get("pageSize"));
                    if (p.get("spaces")    != null) exchange.getIn().setHeader("CamelGoogleDrive.spaces",    p.get("spaces"));
                    setBooleanHeader(exchange, "CamelGoogleDrive.includeItemsFromAllDrives", p.get("includeItemsFromAllDrives"));
                    setBooleanHeader(exchange, "CamelGoogleDrive.includeRemoved",            p.get("includeRemoved"));
                    setBooleanHeader(exchange, "CamelGoogleDrive.restrictToMyDrive",         p.get("restrictToMyDrive"));
                    setBooleanHeader(exchange, "CamelGoogleDrive.supportsAllDrives",         p.get("supportsAllDrives"));
                    exchange.getIn().setBody(null);
                })
                .toD(driveUri("drive-changes", "list"))
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
                .setBody(simple("{\"status\":\"success\",\"data\":${body}}"))

                .when(simple("${body[operation]} == 'watch'"))
                .process(exchange -> {
                    Map<String, Object> p = body(exchange);
                    exchange.getIn().setHeader("CamelGoogleDrive.pageToken", require(p, "pageToken"));
                    if (p.get("driveId") != null)
                        exchange.getIn().setHeader("CamelGoogleDrive.driveId", p.get("driveId"));
                    setBooleanHeader(exchange, "CamelGoogleDrive.supportsAllDrives", p.get("supportsAllDrives"));
                    setBooleanHeader(exchange, "CamelGoogleDrive.includeRemoved",    p.get("includeRemoved"));
                    Channel channel = new Channel();
                    channel.setId((String) require(p, "channelId"));
                    channel.setType((String) p.getOrDefault("channelType", "web_hook"));
                    channel.setAddress((String) require(p, "webhookAddress"));
                    if (p.get("channelToken") != null) channel.setToken((String) p.get("channelToken"));
                    exchange.getIn().setHeader("CamelGoogleDrive.contentChannel", channel);
                    exchange.getIn().setBody(null);
                })
                .toD(driveUri("drive-changes", "watch"))
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
                .setBody(simple("{\"status\":\"success\",\"message\":\"Change watch created\",\"data\":${body}}"))

                .otherwise()
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(400))
                .setBody(simple("{\"status\":\"error\",\"message\":\"drive-changes supports: getStartPageToken, list, watch\"}"))
                .endChoice()

                // ══════════════════════════════════════════════════════════════
                // API: drive-channels
                // ══════════════════════════════════════════════════════════════
                .when(simple("${body[object]} == 'drive-channels'"))
                .choice()

                .when(simple("${body[operation]} == 'stop'"))
                .process(exchange -> {
                    Map<String, Object> p = body(exchange);
                    Channel channel = new Channel();
                    channel.setId((String) require(p, "channelId"));
                    channel.setResourceId((String) require(p, "resourceId"));
                    if (p.get("channelToken") != null) channel.setToken((String) p.get("channelToken"));
                    exchange.getIn().setHeader("CamelGoogleDrive.contentChannel", channel);
                    exchange.getIn().setBody(null);
                })
                .toD(driveUri("drive-channels", "stop"))
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
                .setBody(simple("{\"status\":\"success\",\"message\":\"Channel stopped\"}"))

                .otherwise()
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(400))
                .setBody(simple("{\"status\":\"error\",\"message\":\"drive-channels supports: stop\"}"))
                .endChoice()

                // ══════════════════════════════════════════════════════════════
                // API: drive-comments
                // ══════════════════════════════════════════════════════════════
                .when(simple("${body[object]} == 'drive-comments'"))
                .choice()

                .when(simple("${body[operation]} == 'create'"))
                .process(exchange -> {
                    Map<String, Object> p = body(exchange);
                    exchange.getIn().setHeader("CamelGoogleDrive.fileId", require(p, "fileId"));
                    // FIX 4: comments list/create/update need wrapped format
                    String fields = strVal(p.get("fields"));
                    if (fields == null || fields.startsWith("files("))
                        fields = "comments(id,content,author,createdTime)";
                    exchange.getIn().setHeader("CamelGoogleDrive.fields", fields);
                    Comment comment = new Comment();
                    comment.setContent((String) require(p, "content"));
                    exchange.getIn().setHeader("CamelGoogleDrive.content", comment);
                    exchange.getIn().setBody(null);
                })
                .toD(driveUri("drive-comments", "create"))
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
                .setBody(simple("{\"status\":\"success\",\"message\":\"Comment created\",\"data\":${body}}"))

                .when(simple("${body[operation]} == 'get'"))
                .process(exchange -> {
                    Map<String, Object> p = body(exchange);
                    exchange.getIn().setHeader("CamelGoogleDrive.fileId",    require(p, "fileId"));
                    exchange.getIn().setHeader("CamelGoogleDrive.commentId", require(p, "commentId"));
                    // FIX 5: comments get is a single object — bare fields, no wrapper
                    String fields = strVal(p.get("fields"));
                    if (fields == null || fields.startsWith("files("))
                        fields = "id,content,author,createdTime";
                    exchange.getIn().setHeader("CamelGoogleDrive.fields", fields);
                    setBooleanHeader(exchange, "CamelGoogleDrive.includeDeleted", p.get("includeDeleted"));
                    exchange.getIn().setBody(null);
                })
                .toD(driveUri("drive-comments", "get"))
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
                .setBody(simple("{\"status\":\"success\",\"data\":${body}}"))

                .when(simple("${body[operation]} == 'list'"))
                .process(exchange -> {
                    Map<String, Object> p = body(exchange);
                    exchange.getIn().setHeader("CamelGoogleDrive.fileId", require(p, "fileId"));
                    // FIX 4: list requires wrapped format "comments(...)"
                    String fields = strVal(p.get("fields"));
                    if (fields == null || fields.startsWith("files("))
                        fields = "comments(id,content,author,createdTime)";
                    exchange.getIn().setHeader("CamelGoogleDrive.fields", fields);
                    if (p.get("pageSize")          != null)
                        exchange.getIn().setHeader("CamelGoogleDrive.pageSize",          p.get("pageSize"));
                    if (p.get("pageToken")         != null && !p.get("pageToken").toString().isBlank())
                        exchange.getIn().setHeader("CamelGoogleDrive.pageToken",         p.get("pageToken"));
                    if (p.get("startModifiedTime") != null && !p.get("startModifiedTime").toString().isBlank())
                        exchange.getIn().setHeader("CamelGoogleDrive.startModifiedTime", p.get("startModifiedTime"));
                    setBooleanHeader(exchange, "CamelGoogleDrive.includeDeleted", p.get("includeDeleted"));
                    exchange.getIn().setBody(null);
                })
                .toD(driveUri("drive-comments", "list"))
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
                .setBody(simple("{\"status\":\"success\",\"data\":${body}}"))

                .when(simple("${body[operation]} == 'update'"))
                .process(exchange -> {
                    Map<String, Object> p = body(exchange);
                    exchange.getIn().setHeader("CamelGoogleDrive.fileId",    require(p, "fileId"));
                    exchange.getIn().setHeader("CamelGoogleDrive.commentId", require(p, "commentId"));
                    // FIX 4: update also needs wrapped format
                    String fields = strVal(p.get("fields"));
                    if (fields == null || fields.startsWith("files("))
                        fields = "comments(id,content,author,createdTime)";
                    exchange.getIn().setHeader("CamelGoogleDrive.fields", fields);
                    Comment comment = new Comment();
                    comment.setContent((String) require(p, "content"));
                    exchange.getIn().setHeader("CamelGoogleDrive.content", comment);
                    exchange.getIn().setBody(null);
                })
                .toD(driveUri("drive-comments", "update"))
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
                .setBody(simple("{\"status\":\"success\",\"message\":\"Comment updated\",\"data\":${body}}"))

                .when(simple("${body[operation]} == 'delete'"))
                .process(exchange -> {
                    Map<String, Object> p = body(exchange);
                    exchange.getIn().setHeader("CamelGoogleDrive.fileId",    require(p, "fileId"));
                    exchange.getIn().setHeader("CamelGoogleDrive.commentId", require(p, "commentId"));
                    exchange.getIn().setBody(null);
                })
                .toD(driveUri("drive-comments", "delete"))
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
                .setBody(simple("{\"status\":\"success\",\"message\":\"Comment deleted\"}"))

                .otherwise()
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(400))
                .setBody(simple("{\"status\":\"error\",\"message\":\"drive-comments supports: create, get, list, update, delete\"}"))
                .endChoice()

                // ══════════════════════════════════════════════════════════════
                // API: drive-drives
                // ══════════════════════════════════════════════════════════════
                .when(simple("${body[object]} == 'drive-drives'"))
                .choice()

                .when(simple("${body[operation]} == 'create'"))
                .process(exchange -> {
                    Map<String, Object> p = body(exchange);
                    exchange.getIn().setHeader("CamelGoogleDrive.requestId", require(p, "requestId"));
                    Drive drive = new Drive();
                    drive.setName((String) require(p, "name"));
                    exchange.getIn().setHeader("CamelGoogleDrive.content", drive);
                    exchange.getIn().setBody(null);
                })
                .toD(driveUri("drive-drives", "create"))
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
                .setBody(simple("{\"status\":\"success\",\"message\":\"Shared drive created\",\"data\":${body}}"))

                .when(simple("${body[operation]} == 'get'"))
                .process(exchange -> {
                    Map<String, Object> p = body(exchange);
                    exchange.getIn().setHeader("CamelGoogleDrive.driveId", require(p, "driveId"));
                    exchange.getIn().setBody(null);
                })
                .toD(driveUri("drive-drives", "get"))
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
                .setBody(simple("{\"status\":\"success\",\"data\":${body}}"))

                .when(simple("${body[operation]} == 'list'"))
                .process(exchange -> {
                    Map<String, Object> p = body(exchange);
                    if (p.get("pageSize")  != null) exchange.getIn().setHeader("CamelGoogleDrive.pageSize",  p.get("pageSize"));
                    if (p.get("pageToken") != null) exchange.getIn().setHeader("CamelGoogleDrive.pageToken", p.get("pageToken"));
                    if (p.get("query")     != null) exchange.getIn().setHeader("CamelGoogleDrive.q",         p.get("query"));
                    exchange.getIn().setBody(null);
                })
                .toD(driveUri("drive-drives", "list"))
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
                .setBody(simple("{\"status\":\"success\",\"data\":${body}}"))

                .when(simple("${body[operation]} == 'update'"))
                .process(exchange -> {
                    Map<String, Object> p = body(exchange);
                    exchange.getIn().setHeader("CamelGoogleDrive.driveId", require(p, "driveId"));
                    Drive drive = new Drive();
                    if (p.get("name") != null) drive.setName((String) p.get("name"));
                    exchange.getIn().setHeader("CamelGoogleDrive.content", drive);
                    exchange.getIn().setBody(null);
                })
                .toD(driveUri("drive-drives", "update"))
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
                .setBody(simple("{\"status\":\"success\",\"message\":\"Shared drive updated\",\"data\":${body}}"))

                .when(simple("${body[operation]} == 'delete'"))
                .process(exchange -> {
                    Map<String, Object> p = body(exchange);
                    exchange.getIn().setHeader("CamelGoogleDrive.driveId", require(p, "driveId"));
                    setBooleanHeader(exchange, "CamelGoogleDrive.allowItemDeletion", p.get("allowItemDeletion"));
                    exchange.getIn().setBody(null);
                })
                .toD(driveUri("drive-drives", "delete"))
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
                .setBody(simple("{\"status\":\"success\",\"message\":\"Shared drive permanently deleted\"}"))

                .when(simple("${body[operation]} == 'hide'"))
                .process(exchange -> {
                    Map<String, Object> p = body(exchange);
                    exchange.getIn().setHeader("CamelGoogleDrive.driveId", require(p, "driveId"));
                    exchange.getIn().setBody(null);
                })
                .toD(driveUri("drive-drives", "hide"))
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
                .setBody(simple("{\"status\":\"success\",\"message\":\"Shared drive hidden\"}"))

                .when(simple("${body[operation]} == 'unhide'"))
                .process(exchange -> {
                    Map<String, Object> p = body(exchange);
                    exchange.getIn().setHeader("CamelGoogleDrive.driveId", require(p, "driveId"));
                    exchange.getIn().setBody(null);
                })
                .toD(driveUri("drive-drives", "unhide"))
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
                .setBody(simple("{\"status\":\"success\",\"message\":\"Shared drive restored to default view\"}"))

                .otherwise()
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(400))
                .setBody(simple("{\"status\":\"error\",\"message\":\"drive-drives supports: create, get, list, update, delete, hide, unhide\"}"))
                .endChoice()

                // ══════════════════════════════════════════════════════════════
                // API: drive-permissions
                // ══════════════════════════════════════════════════════════════
                .when(simple("${body[object]} == 'drive-permissions'"))
                .choice()

                .when(simple("${body[operation]} == 'create'"))
                .process(exchange -> {
                    Map<String, Object> p = body(exchange);
                    exchange.getIn().setHeader("CamelGoogleDrive.fileId", require(p, "fileId"));
                    setBooleanHeader(exchange, "CamelGoogleDrive.sendNotificationEmail", p.get("sendNotificationEmail"));
                    if (p.get("emailMessage") != null)
                        exchange.getIn().setHeader("CamelGoogleDrive.emailMessage", p.get("emailMessage"));
                    setBooleanHeader(exchange, "CamelGoogleDrive.supportsAllDrives", p.get("supportsAllDrives"));
                    Permission permission = new Permission();
                    permission.setType((String) require(p, "type"));
                    permission.setRole((String) require(p, "role"));
                    if (p.get("emailAddress") != null) permission.setEmailAddress((String) p.get("emailAddress"));
                    if (p.get("domain")       != null) permission.setDomain((String) p.get("domain"));
                    exchange.getIn().setHeader("CamelGoogleDrive.content", permission);
                    exchange.getIn().setBody(null);
                })
                .toD(driveUri("drive-permissions", "create"))
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
                .setBody(simple("{\"status\":\"success\",\"message\":\"Permission created\",\"data\":${body}}"))

                .when(simple("${body[operation]} == 'get'"))
                .process(exchange -> {
                    Map<String, Object> p = body(exchange);
                    exchange.getIn().setHeader("CamelGoogleDrive.fileId",       require(p, "fileId"));
                    exchange.getIn().setHeader("CamelGoogleDrive.permissionId", require(p, "permissionId"));
                    setBooleanHeader(exchange, "CamelGoogleDrive.supportsAllDrives", p.get("supportsAllDrives"));
                    exchange.getIn().setBody(null);
                })
                .toD(driveUri("drive-permissions", "get"))
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
                .setBody(simple("{\"status\":\"success\",\"data\":${body}}"))

                .when(simple("${body[operation]} == 'list'"))
                .process(exchange -> {
                    Map<String, Object> p = body(exchange);
                    exchange.getIn().setHeader("CamelGoogleDrive.fileId", require(p, "fileId"));
                    if (p.get("pageSize")  != null) exchange.getIn().setHeader("CamelGoogleDrive.pageSize",  p.get("pageSize"));
                    if (p.get("pageToken") != null) exchange.getIn().setHeader("CamelGoogleDrive.pageToken", p.get("pageToken"));
                    setBooleanHeader(exchange, "CamelGoogleDrive.supportsAllDrives", p.get("supportsAllDrives"));
                    exchange.getIn().setBody(null);
                })
                .toD(driveUri("drive-permissions", "list"))
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
                .setBody(simple("{\"status\":\"success\",\"data\":${body}}"))

                .when(simple("${body[operation]} == 'update'"))
                .process(exchange -> {
                    Map<String, Object> p = body(exchange);
                    exchange.getIn().setHeader("CamelGoogleDrive.fileId",       require(p, "fileId"));
                    exchange.getIn().setHeader("CamelGoogleDrive.permissionId", require(p, "permissionId"));
                    setBooleanHeader(exchange, "CamelGoogleDrive.supportsAllDrives", p.get("supportsAllDrives"));
                    setBooleanHeader(exchange, "CamelGoogleDrive.transferOwnership", p.get("transferOwnership"));
                    Permission permission = new Permission();
                    permission.setRole((String) require(p, "role"));
                    exchange.getIn().setHeader("CamelGoogleDrive.content", permission);
                    exchange.getIn().setBody(null);
                })
                .toD(driveUri("drive-permissions", "update"))
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
                .setBody(simple("{\"status\":\"success\",\"message\":\"Permission updated\",\"data\":${body}}"))

                .when(simple("${body[operation]} == 'delete'"))
                .process(exchange -> {
                    Map<String, Object> p = body(exchange);
                    exchange.getIn().setHeader("CamelGoogleDrive.fileId",       require(p, "fileId"));
                    exchange.getIn().setHeader("CamelGoogleDrive.permissionId", require(p, "permissionId"));
                    setBooleanHeader(exchange, "CamelGoogleDrive.supportsAllDrives", p.get("supportsAllDrives"));
                    exchange.getIn().setBody(null);
                })
                .toD(driveUri("drive-permissions", "delete"))
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
                .setBody(simple("{\"status\":\"success\",\"message\":\"Permission removed\"}"))

                .otherwise()
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(400))
                .setBody(simple("{\"status\":\"error\",\"message\":\"drive-permissions supports: create, get, list, update, delete\"}"))
                .endChoice()

                // ══════════════════════════════════════════════════════════════
                // API: drive-replies
                // ══════════════════════════════════════════════════════════════
                .when(simple("${body[object]} == 'drive-replies'"))
                .choice()

                .when(simple("${body[operation]} == 'create'"))
                .process(exchange -> {
                    Map<String, Object> p = body(exchange);
                    exchange.getIn().setHeader("CamelGoogleDrive.fileId",    require(p, "fileId"));
                    exchange.getIn().setHeader("CamelGoogleDrive.commentId", require(p, "commentId"));
                    Reply reply = new Reply();
                    reply.setContent((String) require(p, "content"));
                    exchange.getIn().setHeader("CamelGoogleDrive.content", reply);
                    exchange.getIn().setBody(null);
                })
                .toD(driveUri("drive-replies", "create"))
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
                .setBody(simple("{\"status\":\"success\",\"message\":\"Reply created\",\"data\":${body}}"))

                .when(simple("${body[operation]} == 'get'"))
                .process(exchange -> {
                    Map<String, Object> p = body(exchange);
                    exchange.getIn().setHeader("CamelGoogleDrive.fileId",    require(p, "fileId"));
                    exchange.getIn().setHeader("CamelGoogleDrive.commentId", require(p, "commentId"));
                    exchange.getIn().setHeader("CamelGoogleDrive.replyId",   require(p, "replyId"));
                    setBooleanHeader(exchange, "CamelGoogleDrive.includeDeleted", p.get("includeDeleted"));
                    exchange.getIn().setBody(null);
                })
                .toD(driveUri("drive-replies", "get"))
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
                .setBody(simple("{\"status\":\"success\",\"data\":${body}}"))

                .when(simple("${body[operation]} == 'list'"))
                .process(exchange -> {
                    Map<String, Object> p = body(exchange);
                    exchange.getIn().setHeader("CamelGoogleDrive.fileId",    require(p, "fileId"));
                    exchange.getIn().setHeader("CamelGoogleDrive.commentId", require(p, "commentId"));
                    if (p.get("pageSize")  != null) exchange.getIn().setHeader("CamelGoogleDrive.pageSize",  p.get("pageSize"));
                    if (p.get("pageToken") != null) exchange.getIn().setHeader("CamelGoogleDrive.pageToken", p.get("pageToken"));
                    setBooleanHeader(exchange, "CamelGoogleDrive.includeDeleted", p.get("includeDeleted"));
                    exchange.getIn().setBody(null);
                })
                .toD(driveUri("drive-replies", "list"))
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
                .setBody(simple("{\"status\":\"success\",\"data\":${body}}"))

                .when(simple("${body[operation]} == 'update'"))
                .process(exchange -> {
                    Map<String, Object> p = body(exchange);
                    exchange.getIn().setHeader("CamelGoogleDrive.fileId",    require(p, "fileId"));
                    exchange.getIn().setHeader("CamelGoogleDrive.commentId", require(p, "commentId"));
                    exchange.getIn().setHeader("CamelGoogleDrive.replyId",   require(p, "replyId"));
                    Reply reply = new Reply();
                    reply.setContent((String) require(p, "content"));
                    exchange.getIn().setHeader("CamelGoogleDrive.content", reply);
                    exchange.getIn().setBody(null);
                })
                .toD(driveUri("drive-replies", "update"))
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
                .setBody(simple("{\"status\":\"success\",\"message\":\"Reply updated\",\"data\":${body}}"))

                .when(simple("${body[operation]} == 'delete'"))
                .process(exchange -> {
                    Map<String, Object> p = body(exchange);
                    exchange.getIn().setHeader("CamelGoogleDrive.fileId",    require(p, "fileId"));
                    exchange.getIn().setHeader("CamelGoogleDrive.commentId", require(p, "commentId"));
                    exchange.getIn().setHeader("CamelGoogleDrive.replyId",   require(p, "replyId"));
                    exchange.getIn().setBody(null);
                })
                .toD(driveUri("drive-replies", "delete"))
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
                .setBody(simple("{\"status\":\"success\",\"message\":\"Reply deleted\"}"))

                .otherwise()
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(400))
                .setBody(simple("{\"status\":\"error\",\"message\":\"drive-replies supports: create, get, list, update, delete\"}"))
                .endChoice()

                // ══════════════════════════════════════════════════════════════
                // API: drive-revisions
                // ══════════════════════════════════════════════════════════════
                .when(simple("${body[object]} == 'drive-revisions'"))
                .choice()

                .when(simple("${body[operation]} == 'get'"))
                .process(exchange -> {
                    Map<String, Object> p = body(exchange);
                    exchange.getIn().setHeader("CamelGoogleDrive.fileId",     require(p, "fileId"));
                    exchange.getIn().setHeader("CamelGoogleDrive.revisionId", require(p, "revisionId"));
                    if (p.get("fields") != null)
                        exchange.getIn().setHeader("CamelGoogleDrive.fields", p.get("fields"));
                    exchange.getIn().setBody(null);
                })
                .toD(driveUri("drive-revisions", "get"))
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
                .setBody(simple("{\"status\":\"success\",\"data\":${body}}"))

                .when(simple("${body[operation]} == 'list'"))
                .process(exchange -> {
                    Map<String, Object> p = body(exchange);
                    exchange.getIn().setHeader("CamelGoogleDrive.fileId", require(p, "fileId"));
                    if (p.get("pageSize")  != null) exchange.getIn().setHeader("CamelGoogleDrive.pageSize",  p.get("pageSize"));
                    if (p.get("pageToken") != null) exchange.getIn().setHeader("CamelGoogleDrive.pageToken", p.get("pageToken"));
                    if (p.get("fields")    != null) exchange.getIn().setHeader("CamelGoogleDrive.fields",    p.get("fields"));
                    exchange.getIn().setBody(null);
                })
                .toD(driveUri("drive-revisions", "list"))
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
                .setBody(simple("{\"status\":\"success\",\"data\":${body}}"))

                .when(simple("${body[operation]} == 'update'"))
                .process(exchange -> {
                    Map<String, Object> p = body(exchange);
                    exchange.getIn().setHeader("CamelGoogleDrive.fileId",     require(p, "fileId"));
                    exchange.getIn().setHeader("CamelGoogleDrive.revisionId", require(p, "revisionId"));
                    Revision revision = new Revision();
                    if (p.get("keepForever") != null) revision.setKeepForever((Boolean) p.get("keepForever"));
                    if (p.get("publishAuto") != null) revision.setPublishAuto((Boolean) p.get("publishAuto"));
                    if (p.get("published")   != null) revision.setPublished((Boolean) p.get("published"));
                    exchange.getIn().setHeader("CamelGoogleDrive.content", revision);
                    exchange.getIn().setBody(null);
                })
                .toD(driveUri("drive-revisions", "update"))
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
                .setBody(simple("{\"status\":\"success\",\"message\":\"Revision updated\",\"data\":${body}}"))

                .when(simple("${body[operation]} == 'delete'"))
                .process(exchange -> {
                    Map<String, Object> p = body(exchange);
                    exchange.getIn().setHeader("CamelGoogleDrive.fileId",     require(p, "fileId"));
                    exchange.getIn().setHeader("CamelGoogleDrive.revisionId", require(p, "revisionId"));
                    exchange.getIn().setBody(null);
                })
                .toD(driveUri("drive-revisions", "delete"))
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
                .setBody(simple("{\"status\":\"success\",\"message\":\"Revision deleted\"}"))

                .otherwise()
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(400))
                .setBody(simple("{\"status\":\"error\",\"message\":\"drive-revisions supports: get, list, update, delete\"}"))
                .endChoice()

                // ══════════════════════════════════════════════════════════════
                // API: drive-teamdrives (deprecated — prefer drive-drives)
                // ══════════════════════════════════════════════════════════════
                .when(simple("${body[object]} == 'drive-teamdrives'"))
                .choice()

                .when(simple("${body[operation]} == 'create'"))
                .process(exchange -> {
                    Map<String, Object> p = body(exchange);
                    exchange.getIn().setHeader("CamelGoogleDrive.requestId", require(p, "requestId"));
                    com.google.api.services.drive.model.TeamDrive td =
                            new com.google.api.services.drive.model.TeamDrive();
                    td.setName((String) require(p, "name"));
                    exchange.getIn().setHeader("CamelGoogleDrive.content", td);
                    exchange.getIn().setBody(null);
                })
                .toD(driveUri("drive-teamdrives", "create"))
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
                .setBody(simple("{\"status\":\"success\",\"message\":\"Team Drive created\",\"data\":${body}}"))

                .when(simple("${body[operation]} == 'get'"))
                .process(exchange -> {
                    Map<String, Object> p = body(exchange);
                    exchange.getIn().setHeader("CamelGoogleDrive.teamDriveId", require(p, "teamDriveId"));
                    exchange.getIn().setBody(null);
                })
                .toD(driveUri("drive-teamdrives", "get"))
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
                .setBody(simple("{\"status\":\"success\",\"data\":${body}}"))

                .when(simple("${body[operation]} == 'list'"))
                .process(exchange -> {
                    Map<String, Object> p = body(exchange);
                    if (p.get("pageSize")  != null) exchange.getIn().setHeader("CamelGoogleDrive.pageSize",  p.get("pageSize"));
                    if (p.get("pageToken") != null) exchange.getIn().setHeader("CamelGoogleDrive.pageToken", p.get("pageToken"));
                    if (p.get("query")     != null) exchange.getIn().setHeader("CamelGoogleDrive.q",         p.get("query"));
                    exchange.getIn().setBody(null);
                })
                .toD(driveUri("drive-teamdrives", "list"))
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
                .setBody(simple("{\"status\":\"success\",\"data\":${body}}"))

                .when(simple("${body[operation]} == 'update'"))
                .process(exchange -> {
                    Map<String, Object> p = body(exchange);
                    exchange.getIn().setHeader("CamelGoogleDrive.teamDriveId", require(p, "teamDriveId"));
                    com.google.api.services.drive.model.TeamDrive td =
                            new com.google.api.services.drive.model.TeamDrive();
                    if (p.get("name") != null) td.setName((String) p.get("name"));
                    exchange.getIn().setHeader("CamelGoogleDrive.content", td);
                    exchange.getIn().setBody(null);
                })
                .toD(driveUri("drive-teamdrives", "update"))
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
                .setBody(simple("{\"status\":\"success\",\"message\":\"Team Drive updated\",\"data\":${body}}"))

                .when(simple("${body[operation]} == 'delete'"))
                .process(exchange -> {
                    Map<String, Object> p = body(exchange);
                    exchange.getIn().setHeader("CamelGoogleDrive.teamDriveId", require(p, "teamDriveId"));
                    exchange.getIn().setBody(null);
                })
                .toD(driveUri("drive-teamdrives", "delete"))
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(200))
                .setBody(simple("{\"status\":\"success\",\"message\":\"Team Drive deleted\"}"))

                .otherwise()
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(400))
                .setBody(simple("{\"status\":\"error\",\"message\":\"drive-teamdrives supports: create, get, list, update, delete\"}"))
                .endChoice()

                // ── Unknown object ────────────────────────────────────────────
                .otherwise()
                .setHeader(Exchange.HTTP_RESPONSE_CODE, constant(400))
                .setBody(simple("{\"status\":\"error\",\"message\":\"Unknown object '${body[object]}'. "
                        + "Supported: drive-files, drive-changes, drive-channels, drive-comments, "
                        + "drive-drives, drive-permissions, drive-replies, drive-revisions, drive-teamdrives\"}"))
                .end();
    }

    // ── Private helpers ───────────────────────────────────────────────────────

    @SuppressWarnings("unchecked")
    private Map<String, Object> body(Exchange exchange) {
        return exchange.getIn().getBody(Map.class);
    }

    /** Null-safe: returns trimmed string or null if blank */
    private String strVal(Object raw) {
        if (raw == null) return null;
        String s = raw.toString().trim();
        return s.isEmpty() ? null : s;
    }

    private Object require(Map<String, Object> map, String key) {
        Object v = map.get(key);
        if (v == null || v.toString().isBlank())
            throw new IllegalArgumentException("Missing required field: '" + key + "'");
        return v;
    }

    /**
     * Sets a Boolean Camel header ONLY when the value is a non-blank "true" or
     * "false" string. Silently ignores null, "", and any non-boolean value
     * that the LLM may send for optional fields it doesn't know the value of.
     */
    private void setBooleanHeader(Exchange exchange, String headerName, Object value) {
        if (value == null) return;
        String s = value.toString().trim();
        if (s.isEmpty()) return;
        if (s.equalsIgnoreCase("true") || s.equalsIgnoreCase("false")) {
            exchange.getIn().setHeader(headerName, Boolean.valueOf(s));
        } else {
            LOG.warn("Ignoring non-boolean value '{}' for header '{}'", s, headerName);
        }
    }
}
