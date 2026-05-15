//package com.example.demo_wanaku.googleCalendar;
//
//import com.fasterxml.jackson.databind.ObjectMapper;
//import com.google.api.client.util.DateTime;
//
//// ── Google Calendar model — explicit imports to avoid clash with java.util.Calendar ──
//import com.google.api.services.calendar.model.CalendarList;
//import com.google.api.services.calendar.model.CalendarListEntry;
//import com.google.api.services.calendar.model.ConferenceData;
//import com.google.api.services.calendar.model.ConferenceSolutionKey;
//import com.google.api.services.calendar.model.CreateConferenceRequest;
//import com.google.api.services.calendar.model.Event;
//import com.google.api.services.calendar.model.EventAttendee;
//import com.google.api.services.calendar.model.EventDateTime;
//import com.google.api.services.calendar.model.Events;
//import com.google.api.services.calendar.model.FreeBusyRequest;
//import com.google.api.services.calendar.model.FreeBusyRequestItem;
//import com.google.api.services.calendar.model.FreeBusyResponse;
//
//import org.apache.camel.Exchange;
//import org.apache.camel.builder.RouteBuilder;
//import org.apache.camel.component.google.calendar.GoogleCalendarComponent;
//import org.apache.camel.component.google.calendar.GoogleCalendarConfiguration;
//import org.apache.camel.model.dataformat.JsonLibrary;
//import org.apache.camel.model.rest.RestBindingMode;
//import org.slf4j.Logger;
//import org.slf4j.LoggerFactory;
//import org.springframework.stereotype.Component;
//
//// ── java.util — explicit, NO wildcard (*) so java.util.Calendar is never imported ──
//import java.util.LinkedHashMap;
//import java.util.List;
//import java.util.Map;
//import java.util.Set;
//import java.util.UUID;
//import java.util.concurrent.ConcurrentHashMap;
//
///**
// * Google Calendar RouteBuilder
// *
// * ─────────────────────────────────────────────────────────────────────────────
// * REST ENDPOINT:
// *   POST /api/Autox/googlecalendar
// *   Content-Type: application/json
// *
// * PAYLOAD CONVENTION (unified across all integrations):
// *
// *   "object"    — identifies the Calendar API resource group
// *   "operation" — the specific action to perform
// *
// * Supported object / operation pairs:
// *
// *   object: "events"
// *     operations: listEvents, getEvent, createEvent, updateEvent,
// *                 patchEvent, deleteEvent, quickAddEvent, moveEvent
// *
// *   object: "calendars"
// *     operations: listCalendars, getCalendar, createCalendar,
// *                 deleteCalendar, clearCalendar
// *
// *   object: "freebusy"
// *     operations: queryFreeBusy
// *
// * ─────────────────────────────────────────────────────────────────────────────
// * CAMEL URI PREFIX MAP (GoogleCalendarApiName enum values):
// *
// *   "acl"       → ACL operations
// *   "list"      → CalendarList operations  ← listCalendars / getCalendar use THIS
// *   "calendars" → Calendar CRUD operations ← createCalendar / deleteCalendar / clearCalendar
// *   "channels"  → Channel operations
// *   "events"    → Event operations
// *   "freebusy"  → FreeBusy operations
// *   "settings"  → Settings operations
// *
// *     COMMON MISTAKE — CalendarList URI prefix:
// *    "calendarList"      → IllegalArgumentException (not a valid enum value)
// *    "calendar-list"     → IllegalArgumentException (not a valid enum value)
// *    "calendarListEntry" → IllegalArgumentException (that is a model class, not a prefix)
// *    "list"              → CORRECT — maps to GoogleCalendarApiName.LIST enum constant
// *
// * ─────────────────────────────────────────────────────────────────────────────
// * NOTE: Do NOT use wildcard imports. Use the fully-qualified name for the
// *       Google Calendar model class to avoid clash with java.util.Calendar:
// *         com.google.api.services.calendar.model.Calendar
// * ─────────────────────────────────────────────────────────────────────────────
// *
// * Headers required upstream (set before calling direct:handleGoogleCalendar):
// *   clientId, clientSecret, refreshToken, applicationName
// */
//@Component
//public class GoogleCalendarRouteBuilder extends RouteBuilder {
//
//    private static final Logger LOG = LoggerFactory.getLogger(GoogleCalendarRouteBuilder.class);
//
//    private static final String HDR = "CamelGoogleCalendar.";
//
//    // Valid object values — used for early validation
//    private static final Set<String> VALID_OBJECTS = Set.of("events", "calendars", "freebusy");
//
//    // Valid operations per object
//    private static final Map<String, Set<String>> VALID_OPERATIONS = Map.of(
//            "events",    Set.of("listEvents", "getEvent", "createEvent", "updateEvent",
//                    "patchEvent", "deleteEvent", "quickAddEvent", "moveEvent"),
//            "calendars", Set.of("listCalendars", "getCalendar", "createCalendar",
//                    "deleteCalendar", "clearCalendar"),
//            "freebusy",  Set.of("queryFreeBusy")
//    );
//
//    private final ObjectMapper objectMapper;
//
//    private final Map<String, GoogleCalendarComponent> dynamicComponents =
//            new ConcurrentHashMap<>();
//
//    public GoogleCalendarRouteBuilder(ObjectMapper objectMapper) {
//        this.objectMapper = objectMapper;
//    }
//
//    // ─────────────────────────────────────────────────────────────────────────
//    // RESPONSE HELPERS — build proper JSON via Jackson (mirrors GmailRoute)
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
//    // =========================================================================
//    // ROUTE CONFIGURATION
//    // =========================================================================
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
//        //   POST /api/Autox/googlecalendar
//        // ══════════════════════════════════════════════════════════════════════
//        rest("/googlecalendar")
//                .post()
//                .consumes("application/json")
//                .produces("application/json")
//                .to("direct:handleGoogleCalendar");
//
//        // ══════════════════════════════════════════════════════════════════════
//        // ERROR HANDLER
//        // ══════════════════════════════════════════════════════════════════════
//        onException(Exception.class)
//                .handled(true)
//                .log("Error in GoogleCalendarRoute: ${exception.message}")
//                .process(exchange -> {
//                    Exception ex = exchange.getProperty(Exchange.EXCEPTION_CAUGHT, Exception.class);
//                    try {
//                        setJsonBody(exchange, 400, errorMsg(ex != null ? ex.getMessage() : "Unknown error"));
//                    } catch (Exception jsonEx) {
//                        exchange.getMessage().setBody("{\"status\":\"error\",\"message\":\"Unknown error\"}");
//                        exchange.getMessage().setHeader(Exchange.HTTP_RESPONSE_CODE, 400);
//                        exchange.getMessage().setHeader(Exchange.CONTENT_TYPE, "application/json");
//                    }
//                });
//
//        from("direct:handleGoogleCalendar")
//                .routeId("googleCalendarRoute")
//                .unmarshal().json(JsonLibrary.Jackson)  // ← deserialize JSON body into Map (mirrors GmailRoute)
//                .log("Processing Google Calendar request: object=${body[object]}, operation=${body[operation]}")
//                .process(exchange -> {
//
//                    // STEP 1 — Credentials from Camel HEADERS
//                    String clientId        = requireHeader(exchange, "clientId");
//                    String clientSecret    = requireHeader(exchange, "clientSecret");
//                    String refreshToken    = requireHeader(exchange, "refreshToken");
//                    String applicationName = exchange.getIn()
//                            .getHeader("applicationName", String.class);
//
//                    // STEP 2 — Operation fields from request BODY
//                    Map<String, Object> payload = getPayload(exchange);
//
//                    String object    = requireStr(payload, "object");
//                    String operation = requireStr(payload, "operation");
//
//                    if (!VALID_OBJECTS.contains(object))
//                        throw new IllegalArgumentException(
//                                "Unknown object '" + object + "'. "
//                                        + "Supported: events, calendars, freebusy");
//
//                    if (!VALID_OPERATIONS.get(object).contains(operation))
//                        throw new IllegalArgumentException(
//                                "Operation '" + operation + "' is not valid for object '"
//                                        + object + "'. Supported: "
//                                        + VALID_OPERATIONS.get(object));
//
//                    String calendarId = str(payload, "calendarId");
//                    String eventId    = str(payload, "eventId");
//
//                    // STEP 3 — Register short-lived Camel component
//                    String componentName = registerComponent(
//                            clientId, clientSecret, refreshToken, applicationName, exchange);
//
//                    // STEP 4 — Route by operation
//                    switch (operation) {
//
//                        // ══════════════════════════════════════════════════════
//                        // object: "events"   →   Camel URI prefix: "events"
//                        // ══════════════════════════════════════════════════════
//
//                        case "listEvents": {
//                            String calId = calendarId != null ? calendarId : "primary";
//                            exchange.getIn().setHeader(HDR + "calendarId", calId);
//
//                            String timeMin = str(payload, "timeMin");
//                            String timeMax = str(payload, "timeMax");
//                            Object maxRes  = payload.get("maxResults");
//                            Object single  = payload.get("singleEvents");
//                            String orderBy = str(payload, "orderBy");
//
//                            if (timeMin != null) exchange.getIn().setHeader(HDR + "timeMin",      timeMin);
//                            if (timeMax != null) exchange.getIn().setHeader(HDR + "timeMax",      timeMax);
//                            if (maxRes  != null) exchange.getIn().setHeader(HDR + "maxResults",   Integer.parseInt(maxRes.toString()));
//                            if (single  != null) exchange.getIn().setHeader(HDR + "singleEvents", Boolean.parseBoolean(single.toString()));
//                            if (orderBy != null) exchange.getIn().setHeader(HDR + "orderBy",      orderBy);
//
//                            exchange.getIn().setBody(null);
//                            exchange.getIn().setHeader("calUri", componentName + "://events/list");
//                            LOG.info("listEvents: calendarId={}", calId);
//                            break;
//                        }
//
//                        case "getEvent": {
//                            if (eventId == null)
//                                throw new IllegalArgumentException("Missing 'eventId' for getEvent");
//                            String calId = calendarId != null ? calendarId : "primary";
//
//                            exchange.getIn().setHeader(HDR + "calendarId", calId);
//                            exchange.getIn().setHeader(HDR + "eventId",    eventId);
//                            exchange.getIn().setBody(null);
//                            exchange.getIn().setHeader("calUri", componentName + "://events/get");
//                            LOG.info("getEvent: calendarId={}, eventId={}", calId, eventId);
//                            break;
//                        }
//
//                        case "createEvent": {
//                            String calId = calendarId != null ? calendarId : "primary";
//                            Event event  = buildEvent(payload);
//
//                            exchange.getIn().setHeader(HDR + "calendarId", calId);
//                            exchange.getIn().setHeader(HDR + "content",    event);
//                            exchange.getIn().setBody(event);
//                            exchange.getIn().setHeader("calUri",
//                                    componentName + "://events/insert?inBody=content");
//                            LOG.info("createEvent: calendarId={}, summary={}", calId, event.getSummary());
//                            break;
//                        }
//
//                        case "updateEvent": {
//                            if (eventId == null)
//                                throw new IllegalArgumentException("Missing 'eventId' for updateEvent");
//                            String calId = calendarId != null ? calendarId : "primary";
//                            Event event  = buildEvent(payload);
//
//                            exchange.getIn().setHeader(HDR + "calendarId", calId);
//                            exchange.getIn().setHeader(HDR + "eventId",    eventId);
//                            exchange.getIn().setHeader(HDR + "content",    event);
//                            exchange.getIn().setBody(event);
//                            exchange.getIn().setHeader("calUri",
//                                    componentName + "://events/update?inBody=content");
//                            LOG.info("updateEvent: calendarId={}, eventId={}", calId, eventId);
//                            break;
//                        }
//
//                        case "patchEvent": {
//                            if (eventId == null)
//                                throw new IllegalArgumentException("Missing 'eventId' for patchEvent");
//                            String calId = calendarId != null ? calendarId : "primary";
//                            Event event  = buildEvent(payload);
//
//                            exchange.getIn().setHeader(HDR + "calendarId", calId);
//                            exchange.getIn().setHeader(HDR + "eventId",    eventId);
//                            exchange.getIn().setHeader(HDR + "content",    event);
//                            exchange.getIn().setBody(event);
//                            exchange.getIn().setHeader("calUri",
//                                    componentName + "://events/patch?inBody=content");
//                            LOG.info("patchEvent: calendarId={}, eventId={}", calId, eventId);
//                            break;
//                        }
//
//                        case "deleteEvent": {
//                            if (eventId == null)
//                                throw new IllegalArgumentException("Missing 'eventId' for deleteEvent");
//                            String calId = calendarId != null ? calendarId : "primary";
//
//                            exchange.getIn().setHeader(HDR + "calendarId", calId);
//                            exchange.getIn().setHeader(HDR + "eventId",    eventId);
//                            exchange.getIn().setBody(null);
//                            exchange.getIn().setHeader("calUri", componentName + "://events/delete");
//                            LOG.info("deleteEvent: calendarId={}, eventId={}", calId, eventId);
//                            break;
//                        }
//
//                        case "quickAddEvent": {
//                            String text  = requireStr(payload, "text");
//                            String calId = calendarId != null ? calendarId : "primary";
//
//                            exchange.getIn().setHeader(HDR + "calendarId", calId);
//                            exchange.getIn().setHeader(HDR + "text",       text);
//                            exchange.getIn().setBody(null);
//                            exchange.getIn().setHeader("calUri", componentName + "://events/quickAdd");
//                            LOG.info("quickAddEvent: calendarId={}, text={}", calId, text);
//                            break;
//                        }
//
//                        case "moveEvent": {
//                            if (calendarId == null)
//                                throw new IllegalArgumentException("Missing 'calendarId' for moveEvent");
//                            if (eventId == null)
//                                throw new IllegalArgumentException("Missing 'eventId' for moveEvent");
//                            String destination = requireStr(payload, "destination");
//
//                            exchange.getIn().setHeader(HDR + "calendarId",  calendarId);
//                            exchange.getIn().setHeader(HDR + "eventId",     eventId);
//                            exchange.getIn().setHeader(HDR + "destination", destination);
//                            exchange.getIn().setBody(null);
//                            exchange.getIn().setHeader("calUri", componentName + "://events/move");
//                            LOG.info("moveEvent: from={}, eventId={}, to={}",
//                                    calendarId, eventId, destination);
//                            break;
//                        }
//
//                        // ══════════════════════════════════════════════════════
//                        // object: "calendars"
//                        //
//                        // listCalendars / getCalendar
//                        //   → Camel URI prefix = "list"
//                        //     Maps to GoogleCalendarApiName.LIST (CalendarList API)
//                        //     ✅ "list"          CORRECT
//                        //     ❌ "calendarList"  WRONG — not a valid enum constant
//                        //     ❌ "calendar-list" WRONG — not a valid enum constant
//                        //
//                        // createCalendar / deleteCalendar / clearCalendar
//                        //   → Camel URI prefix = "calendars"
//                        //     Maps to GoogleCalendarApiName.CALENDARS
//                        // ══════════════════════════════════════════════════════
//
//                        case "listCalendars": {
//                            exchange.getIn().setBody(null);
//                            exchange.getIn().setHeader("calUri",
//                                    componentName + "://list/list");          // ✅ prefix = "list"
//                            LOG.info("listCalendars");
//                            break;
//                        }
//
//                        case "getCalendar": {
//                            if (calendarId == null)
//                                throw new IllegalArgumentException("Missing 'calendarId' for getCalendar");
//
//                            exchange.getIn().setHeader(HDR + "calendarId", calendarId);
//                            exchange.getIn().setBody(null);
//                            exchange.getIn().setHeader("calUri",
//                                    componentName + "://list/get");           // ✅ prefix = "list"
//                            LOG.info("getCalendar: calendarId={}", calendarId);
//                            break;
//                        }
//
//                        case "createCalendar": {
//                            String summary = requireStr(payload, "summary");
//
//                            // ✅ Fully-qualified — avoids ambiguity with java.util.Calendar
//                            com.google.api.services.calendar.model.Calendar cal =
//                                    new com.google.api.services.calendar.model.Calendar();
//                            cal.setSummary(summary);
//
//                            String desc = str(payload, "description");
//                            String loc  = str(payload, "location");
//                            String tz   = str(payload, "timeZone");
//
//                            if (desc != null) cal.setDescription(desc);
//                            if (loc  != null) cal.setLocation(loc);
//                            cal.setTimeZone(tz != null ? tz : "UTC");
//
//                            exchange.getIn().setHeader(HDR + "content", cal);
//                            exchange.getIn().setBody(cal);
//                            exchange.getIn().setHeader("calUri",
//                                    componentName + "://calendars/insert?inBody=content");
//                            LOG.info("createCalendar: summary={}", summary);
//                            break;
//                        }
//
//                        case "deleteCalendar": {
//                            if (calendarId == null)
//                                throw new IllegalArgumentException("Missing 'calendarId' for deleteCalendar");
//
//                            exchange.getIn().setHeader(HDR + "calendarId", calendarId);
//                            exchange.getIn().setBody(null);
//                            exchange.getIn().setHeader("calUri",
//                                    componentName + "://calendars/delete");
//                            LOG.info("deleteCalendar: calendarId={}", calendarId);
//                            break;
//                        }
//
//                        case "clearCalendar": {
//                            String calId = calendarId != null ? calendarId : "primary";
//                            exchange.getIn().setHeader(HDR + "calendarId", calId);
//                            exchange.getIn().setBody(null);
//                            exchange.getIn().setHeader("calUri",
//                                    componentName + "://calendars/clear");
//                            LOG.info("clearCalendar: calendarId={}", calId);
//                            break;
//                        }
//
//                        // ══════════════════════════════════════════════════════
//                        // object: "freebusy"   →   Camel URI prefix: "freebusy"
//                        // ══════════════════════════════════════════════════════
//
//                        case "queryFreeBusy": {
//                            String timeMin = requireStr(payload, "timeMin");
//                            String timeMax = requireStr(payload, "timeMax");
//
//                            @SuppressWarnings("unchecked")
//                            List<String> calIds = (List<String>) payload.get("calendarIds");
//                            if (calIds == null || calIds.isEmpty())
//                                throw new IllegalArgumentException(
//                                        "Missing 'calendarIds' list for queryFreeBusy");
//
//                            String tz = str(payload, "timeZone");
//
//                            FreeBusyRequest fbReq = new FreeBusyRequest();
//                            fbReq.setTimeMin(new DateTime(timeMin));
//                            fbReq.setTimeMax(new DateTime(timeMax));
//                            fbReq.setTimeZone(tz != null ? tz : "UTC");
//                            fbReq.setItems(calIds.stream()
//                                    .map(id -> new FreeBusyRequestItem().setId(id))
//                                    .toList());
//
//                            exchange.getIn().setHeader(HDR + "content", fbReq);
//                            exchange.getIn().setBody(fbReq);
//                            exchange.getIn().setHeader("calUri",
//                                    componentName + "://freebusy/query?inBody=content");
//                            LOG.info("queryFreeBusy: timeMin={}, timeMax={}, calendars={}",
//                                    timeMin, timeMax, calIds);
//                            break;
//                        }
//
//                        default:
//                            throw new IllegalArgumentException(
//                                    "Unsupported operation: '" + operation + "'");
//                    }
//                })
//
//                // ── DELEGATE TO CAMEL GOOGLE CALENDAR COMPONENT ──────────────
//                .toD("${header.calUri}")
//
//                // ── NORMALISE RESPONSE ────────────────────────────────────────
//                .process(exchange -> {
//                    Object responseBody = exchange.getIn().getBody();
//                    Map<String, Object> result = new LinkedHashMap<>();
//
//                    try {
//                        if (responseBody == null) {
//                            setJsonBody(exchange, 200, successMsg("Operation completed successfully"));
//
//                        } else if (responseBody instanceof Events events) {
//                            result.put("summary",       events.getSummary());
//                            result.put("totalItems",    events.getItems() != null ? events.getItems().size() : 0);
//                            result.put("items",         events.getItems());
//                            result.put("nextPageToken", events.getNextPageToken());
//                            setJsonBody(exchange, 200, successData(result));
//
//                        } else if (responseBody instanceof Event event) {
//                            result.put("eventId",   event.getId());
//                            result.put("summary",   event.getSummary());
//                            result.put("status",    event.getStatus());
//                            result.put("htmlLink",  event.getHtmlLink());
//                            result.put("start",     event.getStart());
//                            result.put("end",       event.getEnd());
//                            result.put("attendees", event.getAttendees());
//                            result.put("event",     event);
//                            setJsonBody(exchange, 200, successData(result));
//
//                        } else if (responseBody instanceof CalendarList calList) {
//                            result.put("totalItems", calList.getItems() != null ? calList.getItems().size() : 0);
//                            result.put("items",      calList.getItems());
//                            setJsonBody(exchange, 200, successData(result));
//
//                        } else if (responseBody instanceof CalendarListEntry entry) {
//                            result.put("calendarId", entry.getId());
//                            result.put("summary",    entry.getSummary());
//                            result.put("timeZone",   entry.getTimeZone());
//                            result.put("calendar",   entry);
//                            setJsonBody(exchange, 200, successData(result));
//
//                            // ✅ Fully-qualified — avoids java.util.Calendar ambiguity
//                        } else if (responseBody instanceof
//                                com.google.api.services.calendar.model.Calendar cal) {
//                            result.put("calendarId", cal.getId());
//                            result.put("summary",    cal.getSummary());
//                            result.put("calendar",   cal);
//                            setJsonBody(exchange, 200, successData(result));
//
//                        } else if (responseBody instanceof FreeBusyResponse fbResp) {
//                            result.put("calendars", fbResp.getCalendars());
//                            result.put("timeMin",   fbResp.getTimeMin());
//                            result.put("timeMax",   fbResp.getTimeMax());
//                            setJsonBody(exchange, 200, successData(result));
//
//                        } else {
//                            result.put("response", responseBody.toString());
//                            setJsonBody(exchange, 200, successData(result));
//                        }
//
//                    } catch (Exception e) {
//                        LOG.error("Error serializing Google Calendar response", e);
//                        exchange.getMessage().setBody("{\"status\":\"error\",\"message\":\"Response serialization failed\"}");
//                        exchange.getMessage().setHeader(Exchange.HTTP_RESPONSE_CODE, 500);
//                        exchange.getMessage().setHeader(Exchange.CONTENT_TYPE, "application/json");
//                    }
//
//                    LOG.info("Google Calendar operation complete");
//                })
//
//                // ── CLEANUP — remove short-lived dynamic component ────────────
//                .process(exchange -> {
//                    String componentName =
//                            exchange.getIn().getHeader("calComponentName", String.class);
//                    if (componentName != null) {
//                        try {
//                            GoogleCalendarComponent comp = dynamicComponents.remove(componentName);
//                            if (comp != null) {
//                                getContext().removeComponent(componentName);
//                                LOG.info("Removed dynamic Calendar component: {}", componentName);
//                            }
//                        } catch (Exception e) {
//                            LOG.warn("Error removing Calendar component {}: {}. Continuing.",
//                                    componentName, e.getMessage());
//                        }
//                    }
//                });
//    }
//
//    // =========================================================================
//    // REGISTER A SHORT-LIVED GoogleCalendarComponent
//    // =========================================================================
//    private String registerComponent(String clientId, String clientSecret,
//                                     String refreshToken, String applicationName,
//                                     Exchange exchange) {
//
//        GoogleCalendarConfiguration config = new GoogleCalendarConfiguration();
//        config.setClientId(clientId);
//        config.setClientSecret(clientSecret);
//        config.setRefreshToken(refreshToken);
//        config.setApplicationName(applicationName != null ? applicationName : "AutoX");
//        config.setScopes(List.of(
//                "https://www.googleapis.com/auth/calendar",
//                "https://www.googleapis.com/auth/calendar.events"
//        ));
//
//        GoogleCalendarComponent component = new GoogleCalendarComponent(getContext());
//        component.setConfiguration(config);
//
//        String componentName = "googlecalendar-" + System.currentTimeMillis()
//                + "-" + Math.abs(clientId.hashCode());
//        dynamicComponents.put(componentName, component);
//        getContext().addComponent(componentName, component);
//
//        exchange.getIn().setHeader("calComponentName", componentName);
//        LOG.debug("Registered dynamic Calendar component: {}", componentName);
//        return componentName;
//    }
//
//    // =========================================================================
//    // BUILD EVENT OBJECT FROM PAYLOAD MAP
//    // =========================================================================
//    @SuppressWarnings("unchecked")
//    private Event buildEvent(Map<String, Object> payload) {
//        Event event = new Event();
//
//        String summary     = str(payload, "summary");
//        String description = str(payload, "description");
//        String location    = str(payload, "location");
//        String startDt     = str(payload, "startDateTime");
//        String endDt       = str(payload, "endDateTime");
//        String timeZone    = str(payload, "timeZone");
//        boolean allDay     = Boolean.parseBoolean(
//                payload.getOrDefault("allDay", "false").toString());
//
//        if (summary     != null) event.setSummary(summary);
//        if (description != null) event.setDescription(description);
//        if (location    != null) event.setLocation(location);
//
//        String tz = timeZone != null ? timeZone : "UTC";
//
//        if (startDt != null) {
//            EventDateTime start = new EventDateTime().setTimeZone(tz);
//            if (allDay) start.setDate(new DateTime(startDt));
//            else        start.setDateTime(new DateTime(startDt));
//            event.setStart(start);
//        }
//
//        if (endDt != null) {
//            EventDateTime end = new EventDateTime().setTimeZone(tz);
//            if (allDay) end.setDate(new DateTime(endDt));
//            else        end.setDateTime(new DateTime(endDt));
//            event.setEnd(end);
//        }
//
//        // Attendees: list of email strings
//        Object rawAttendees = payload.get("attendees");
//        if (rawAttendees instanceof List<?> list && !list.isEmpty()) {
//            List<EventAttendee> attendees = list.stream()
//                    .map(e -> new EventAttendee().setEmail(e.toString()))
//                    .toList();
//            event.setAttendees(attendees);
//        }
//
//        // Recurrence rules e.g. ["RRULE:FREQ=WEEKLY;COUNT=5"]
//        Object rawRecurrence = payload.get("recurrence");
//        if (rawRecurrence instanceof List<?> rList && !rList.isEmpty()) {
//            event.setRecurrence(rList.stream().map(Object::toString).toList());
//        }
//
//        // Google Meet conferencing
//        if (Boolean.parseBoolean(
//                payload.getOrDefault("addGoogleMeet", "false").toString())) {
//            event.setConferenceData(new ConferenceData()
//                    .setCreateRequest(new CreateConferenceRequest()
//                            .setRequestId(UUID.randomUUID().toString())
//                            .setConferenceSolutionKey(
//                                    new ConferenceSolutionKey().setType("hangoutsMeet"))));
//        }
//
//        return event;
//    }
//
//    // =========================================================================
//    // VALIDATION HELPERS
//    // =========================================================================
//
//    private String requireHeader(Exchange exchange, String name) {
//        String value = exchange.getIn().getHeader(name, String.class);
//        if (value == null || value.isBlank())
//            throw new IllegalArgumentException(
//                    "Required header '" + name + "' is missing — check DynamicHeaderProcessor");
//        return value;
//    }
//
//    private String requireStr(Map<String, Object> payload, String key) {
//        String v = str(payload, key);
//        if (v == null)
//            throw new IllegalArgumentException("Missing required body field: '" + key + "'");
//        return v;
//    }
//
//    private String str(Map<String, Object> map, String key) {
//        Object v = map.get(key);
//        if (v == null) return null;
//        String s = v.toString().trim();
//        return s.isEmpty() ? null : s;
//    }
//
//    @SuppressWarnings("unchecked")
//    private Map<String, Object> getPayload(Exchange exchange) {
//        Map<String, Object> payload = exchange.getIn().getBody(Map.class);
//        if (payload == null)
//            throw new IllegalArgumentException("Request body must not be null");
//        return payload;
//    }
//}




package com.example.demo_wanaku.googleCalendar;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.api.client.util.DateTime;

// ── Google Calendar model — explicit imports to avoid clash with java.util.Calendar ──
import com.google.api.services.calendar.model.CalendarList;
import com.google.api.services.calendar.model.CalendarListEntry;
import com.google.api.services.calendar.model.ConferenceData;
import com.google.api.services.calendar.model.ConferenceSolutionKey;
import com.google.api.services.calendar.model.CreateConferenceRequest;
import com.google.api.services.calendar.model.Event;
import com.google.api.services.calendar.model.EventAttendee;
import com.google.api.services.calendar.model.EventDateTime;
import com.google.api.services.calendar.model.Events;
import com.google.api.services.calendar.model.FreeBusyRequest;
import com.google.api.services.calendar.model.FreeBusyRequestItem;
import com.google.api.services.calendar.model.FreeBusyResponse;

import org.apache.camel.Exchange;
import org.apache.camel.builder.RouteBuilder;
import org.apache.camel.component.google.calendar.GoogleCalendarComponent;
import org.apache.camel.component.google.calendar.GoogleCalendarConfiguration;
import org.apache.camel.model.dataformat.JsonLibrary;
import org.apache.camel.model.rest.RestBindingMode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

// ── java.util — explicit, NO wildcard (*) so java.util.Calendar is never imported ──
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Google Calendar RouteBuilder
 *
 * ─────────────────────────────────────────────────────────────────────────────
 * REST ENDPOINT:
 *   POST /api/Autox/googlecalendar
 *   Content-Type: application/json
 *
 * PAYLOAD CONVENTION (unified across all integrations):
 *
 *   "object"    — identifies the Calendar API resource group
 *   "operation" — the specific action to perform
 *
 * Supported object / operation pairs:
 *
 *   object: "events"
 *     operations: listEvents, getEvent, createEvent, updateEvent,
 *                 patchEvent, deleteEvent, quickAddEvent, moveEvent
 *
 *   object: "calendars"
 *     operations: listCalendars, getCalendar, createCalendar,
 *                 deleteCalendar, clearCalendar
 *
 *   object: "freebusy"
 *     operations: queryFreeBusy
 *
 * ─────────────────────────────────────────────────────────────────────────────
 * CAMEL URI PREFIX MAP (GoogleCalendarApiName enum values):
 *
 *   "list"      → CalendarList operations  ← listCalendars / getCalendar use THIS
 *   "calendars" → Calendar CRUD operations ← createCalendar / deleteCalendar / clearCalendar
 *   "events"    → Event operations
 *   "freebusy"  → FreeBusy operations
 *
 *     COMMON MISTAKE — CalendarList URI prefix:
 *    "calendarList"      → IllegalArgumentException (not a valid enum value)
 *    "calendar-list"     → IllegalArgumentException (not a valid enum value)
 *    "calendarListEntry" → IllegalArgumentException (that is a model class, not a prefix)
 *    "list"              → CORRECT — maps to GoogleCalendarApiName.LIST enum constant
 *
 * ─────────────────────────────────────────────────────────────────────────────
 * NOTE: Do NOT use wildcard imports. Use the fully-qualified name for the
 *       Google Calendar model class to avoid clash with java.util.Calendar:
 *         com.google.api.services.calendar.model.Calendar
 * ─────────────────────────────────────────────────────────────────────────────
 *
 * FIX — attendees / recurrence / calendarIds JSON array injection bug:
 *
 *   When the LLM passes attendees as a JSON array string in a header,
 *   e.g.  ["alice@example.com","bob@example.com"]
 *   and Camel Simple interpolates it inside a quoted JSON value:
 *     "attendees": "${header.attendees}"
 *   the result is broken JSON:
 *     "attendees": "["alice@example.com","bob@example.com"]"
 *                    ^ unescaped inner quote → Jackson parse error
 *
 *   Solution: toStringList() strips [ ] " characters before splitting on comma,
 *   so ANY form of the input (real List, JSON array string, plain CSV) works.
 *
 * Headers required upstream (set before calling direct:handleGoogleCalendar):
 *   clientId, clientSecret, refreshToken, applicationName
 */
@Component
public class GoogleCalendarRouteBuilder extends RouteBuilder {

    private static final Logger LOG = LoggerFactory.getLogger(GoogleCalendarRouteBuilder.class);

    private static final String HDR = "CamelGoogleCalendar.";

    // Valid object values — used for early validation
    private static final Set<String> VALID_OBJECTS = Set.of("events", "calendars", "freebusy");

    // Valid operations per object
    private static final Map<String, Set<String>> VALID_OPERATIONS = Map.of(
            "events",    Set.of("listEvents", "getEvent", "createEvent", "updateEvent",
                    "patchEvent", "deleteEvent", "quickAddEvent", "moveEvent"),
            "calendars", Set.of("listCalendars", "getCalendar", "createCalendar",
                    "deleteCalendar", "clearCalendar"),
            "freebusy",  Set.of("queryFreeBusy")
    );

    private final ObjectMapper objectMapper;

    private final Map<String, GoogleCalendarComponent> dynamicComponents =
            new ConcurrentHashMap<>();

    public GoogleCalendarRouteBuilder(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // RESPONSE HELPERS — build proper JSON via Jackson
    // ─────────────────────────────────────────────────────────────────────────

    private String successData(Object data) throws Exception {
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("status", "success");
        resp.put("data", data);
        return objectMapper.writeValueAsString(resp);
    }

    private String successMsg(String message) throws Exception {
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("status", "success");
        resp.put("message", message);
        return objectMapper.writeValueAsString(resp);
    }

    private String errorMsg(String message) throws Exception {
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("status", "error");
        resp.put("message", message);
        return objectMapper.writeValueAsString(resp);
    }

    private void setJsonBody(Exchange exchange, int httpCode, String json) {
        exchange.getMessage().setBody(json);
        exchange.getMessage().setHeader(Exchange.HTTP_RESPONSE_CODE, httpCode);
        exchange.getMessage().setHeader(Exchange.CONTENT_TYPE, "application/json");
    }

    // =========================================================================
    // ROUTE CONFIGURATION
    // =========================================================================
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
        // REST ENDPOINT  →  POST /api/Autox/googlecalendar
        // ══════════════════════════════════════════════════════════════════════
        rest("/googlecalendar")
                .post()
                .consumes("application/json")
                .produces("application/json")
                .to("direct:handleGoogleCalendar");

        // ══════════════════════════════════════════════════════════════════════
        // ERROR HANDLER
        // ══════════════════════════════════════════════════════════════════════
        onException(Exception.class)
                .handled(true)
                .log("Error in GoogleCalendarRoute: ${exception.message}")
                .process(exchange -> {
                    Exception ex = exchange.getProperty(Exchange.EXCEPTION_CAUGHT, Exception.class);
                    try {
                        setJsonBody(exchange, 400,
                                errorMsg(ex != null ? ex.getMessage() : "Unknown error"));
                    } catch (Exception jsonEx) {
                        exchange.getMessage().setBody(
                                "{\"status\":\"error\",\"message\":\"Unknown error\"}");
                        exchange.getMessage().setHeader(Exchange.HTTP_RESPONSE_CODE, 400);
                        exchange.getMessage().setHeader(Exchange.CONTENT_TYPE, "application/json");
                    }
                });

        // ══════════════════════════════════════════════════════════════════════
        // MAIN ROUTE
        // ══════════════════════════════════════════════════════════════════════
        from("direct:handleGoogleCalendar")
                .routeId("googleCalendarRoute")
                .unmarshal().json(JsonLibrary.Jackson)
                .log("Processing Google Calendar request: object=${body[object]}, operation=${body[operation]}")
                .process(exchange -> {

                    // STEP 1 — Credentials from Camel HEADERS
                    String clientId        = requireHeader(exchange, "clientId");
                    String clientSecret    = requireHeader(exchange, "clientSecret");
                    String refreshToken    = requireHeader(exchange, "refreshToken");
                    String applicationName = exchange.getIn()
                            .getHeader("applicationName", String.class);

                    // STEP 2 — Operation fields from request BODY
                    Map<String, Object> payload = getPayload(exchange);

                    String object    = requireStr(payload, "object");
                    String operation = requireStr(payload, "operation");

                    if (!VALID_OBJECTS.contains(object))
                        throw new IllegalArgumentException(
                                "Unknown object '" + object + "'. "
                                        + "Supported: events, calendars, freebusy");

                    if (!VALID_OPERATIONS.get(object).contains(operation))
                        throw new IllegalArgumentException(
                                "Operation '" + operation + "' is not valid for object '"
                                        + object + "'. Supported: "
                                        + VALID_OPERATIONS.get(object));

                    String calendarId = str(payload, "calendarId");
                    String eventId    = str(payload, "eventId");

                    // STEP 3 — Register short-lived Camel component
                    String componentName = registerComponent(
                            clientId, clientSecret, refreshToken, applicationName, exchange);

                    // STEP 4 — Route by operation
                    switch (operation) {

                        // ══════════════════════════════════════════════════════
                        // object: "events"   →   Camel URI prefix: "events"
                        // ══════════════════════════════════════════════════════

                        case "listEvents": {
                            String calId = calendarId != null ? calendarId : "primary";
                            exchange.getIn().setHeader(HDR + "calendarId", calId);

                            String timeMin = str(payload, "timeMin");
                            String timeMax = str(payload, "timeMax");
                            Object maxRes  = payload.get("maxResults");
                            Object single  = payload.get("singleEvents");
                            String orderBy = str(payload, "orderBy");

                            if (timeMin != null) exchange.getIn().setHeader(HDR + "timeMin",      timeMin);
                            if (timeMax != null) exchange.getIn().setHeader(HDR + "timeMax",      timeMax);
                            if (maxRes  != null) exchange.getIn().setHeader(HDR + "maxResults",   Integer.parseInt(maxRes.toString()));
                            if (single  != null) exchange.getIn().setHeader(HDR + "singleEvents", Boolean.parseBoolean(single.toString()));
                            if (orderBy != null) exchange.getIn().setHeader(HDR + "orderBy",      orderBy);

                            exchange.getIn().setBody(null);
                            exchange.getIn().setHeader("calUri", componentName + "://events/list");
                            LOG.info("listEvents: calendarId={}", calId);
                            break;
                        }

                        case "getEvent": {
                            if (eventId == null)
                                throw new IllegalArgumentException("Missing 'eventId' for getEvent");
                            String calId = calendarId != null ? calendarId : "primary";

                            exchange.getIn().setHeader(HDR + "calendarId", calId);
                            exchange.getIn().setHeader(HDR + "eventId",    eventId);
                            exchange.getIn().setBody(null);
                            exchange.getIn().setHeader("calUri", componentName + "://events/get");
                            LOG.info("getEvent: calendarId={}, eventId={}", calId, eventId);
                            break;
                        }

                        case "createEvent": {
                            String calId = calendarId != null ? calendarId : "primary";
                            Event event  = buildEvent(payload);

                            exchange.getIn().setHeader(HDR + "calendarId", calId);
                            exchange.getIn().setHeader(HDR + "content",    event);
                            exchange.getIn().setBody(event);
                            exchange.getIn().setHeader("calUri",
                                    componentName + "://events/insert?inBody=content");
                            LOG.info("createEvent: calendarId={}, summary={}", calId, event.getSummary());
                            break;
                        }

                        case "updateEvent": {
                            if (eventId == null)
                                throw new IllegalArgumentException("Missing 'eventId' for updateEvent");
                            String calId = calendarId != null ? calendarId : "primary";
                            Event event  = buildEvent(payload);

                            exchange.getIn().setHeader(HDR + "calendarId", calId);
                            exchange.getIn().setHeader(HDR + "eventId",    eventId);
                            exchange.getIn().setHeader(HDR + "content",    event);
                            exchange.getIn().setBody(event);
                            exchange.getIn().setHeader("calUri",
                                    componentName + "://events/update?inBody=content");
                            LOG.info("updateEvent: calendarId={}, eventId={}", calId, eventId);
                            break;
                        }

                        case "patchEvent": {
                            if (eventId == null)
                                throw new IllegalArgumentException("Missing 'eventId' for patchEvent");
                            String calId = calendarId != null ? calendarId : "primary";
                            Event event  = buildEvent(payload);

                            exchange.getIn().setHeader(HDR + "calendarId", calId);
                            exchange.getIn().setHeader(HDR + "eventId",    eventId);
                            exchange.getIn().setHeader(HDR + "content",    event);
                            exchange.getIn().setBody(event);
                            exchange.getIn().setHeader("calUri",
                                    componentName + "://events/patch?inBody=content");
                            LOG.info("patchEvent: calendarId={}, eventId={}", calId, eventId);
                            break;
                        }

                        case "deleteEvent": {
                            if (eventId == null)
                                throw new IllegalArgumentException("Missing 'eventId' for deleteEvent");
                            String calId = calendarId != null ? calendarId : "primary";

                            exchange.getIn().setHeader(HDR + "calendarId", calId);
                            exchange.getIn().setHeader(HDR + "eventId",    eventId);
                            exchange.getIn().setBody(null);
                            exchange.getIn().setHeader("calUri", componentName + "://events/delete");
                            LOG.info("deleteEvent: calendarId={}, eventId={}", calId, eventId);
                            break;
                        }

                        case "quickAddEvent": {
                            String text  = requireStr(payload, "text");
                            String calId = calendarId != null ? calendarId : "primary";

                            exchange.getIn().setHeader(HDR + "calendarId", calId);
                            exchange.getIn().setHeader(HDR + "text",       text);
                            exchange.getIn().setBody(null);
                            exchange.getIn().setHeader("calUri", componentName + "://events/quickAdd");
                            LOG.info("quickAddEvent: calendarId={}, text={}", calId, text);
                            break;
                        }

                        case "moveEvent": {
                            if (calendarId == null)
                                throw new IllegalArgumentException("Missing 'calendarId' for moveEvent");
                            if (eventId == null)
                                throw new IllegalArgumentException("Missing 'eventId' for moveEvent");
                            String destination = requireStr(payload, "destination");

                            exchange.getIn().setHeader(HDR + "calendarId",  calendarId);
                            exchange.getIn().setHeader(HDR + "eventId",     eventId);
                            exchange.getIn().setHeader(HDR + "destination", destination);
                            exchange.getIn().setBody(null);
                            exchange.getIn().setHeader("calUri", componentName + "://events/move");
                            LOG.info("moveEvent: from={}, eventId={}, to={}",
                                    calendarId, eventId, destination);
                            break;
                        }

                        // ══════════════════════════════════════════════════════
                        // object: "calendars"
                        //
                        // listCalendars / getCalendar  → Camel URI prefix = "list"
                        //   ✅ "list"          CORRECT
                        //   ❌ "calendarList"  WRONG — not a valid enum constant
                        //
                        // createCalendar / deleteCalendar / clearCalendar → "calendars"
                        // ══════════════════════════════════════════════════════

                        case "listCalendars": {
                            exchange.getIn().setBody(null);
                            exchange.getIn().setHeader("calUri",
                                    componentName + "://list/list");
                            LOG.info("listCalendars");
                            break;
                        }

                        case "getCalendar": {
                            if (calendarId == null)
                                throw new IllegalArgumentException("Missing 'calendarId' for getCalendar");

                            exchange.getIn().setHeader(HDR + "calendarId", calendarId);
                            exchange.getIn().setBody(null);
                            exchange.getIn().setHeader("calUri",
                                    componentName + "://list/get");
                            LOG.info("getCalendar: calendarId={}", calendarId);
                            break;
                        }

                        case "createCalendar": {
                            String summary = requireStr(payload, "summary");

                            // ✅ Fully-qualified — avoids ambiguity with java.util.Calendar
                            com.google.api.services.calendar.model.Calendar cal =
                                    new com.google.api.services.calendar.model.Calendar();
                            cal.setSummary(summary);

                            String desc = str(payload, "description");
                            String loc  = str(payload, "location");
                            String tz   = str(payload, "timeZone");

                            if (desc != null) cal.setDescription(desc);
                            if (loc  != null) cal.setLocation(loc);
                            cal.setTimeZone(tz != null ? tz : "UTC");

                            exchange.getIn().setHeader(HDR + "content", cal);
                            exchange.getIn().setBody(cal);
                            exchange.getIn().setHeader("calUri",
                                    componentName + "://calendars/insert?inBody=content");
                            LOG.info("createCalendar: summary={}", summary);
                            break;
                        }

                        case "deleteCalendar": {
                            if (calendarId == null)
                                throw new IllegalArgumentException("Missing 'calendarId' for deleteCalendar");

                            exchange.getIn().setHeader(HDR + "calendarId", calendarId);
                            exchange.getIn().setBody(null);
                            exchange.getIn().setHeader("calUri",
                                    componentName + "://calendars/delete");
                            LOG.info("deleteCalendar: calendarId={}", calendarId);
                            break;
                        }

                        case "clearCalendar": {
                            String calId = calendarId != null ? calendarId : "primary";
                            exchange.getIn().setHeader(HDR + "calendarId", calId);
                            exchange.getIn().setBody(null);
                            exchange.getIn().setHeader("calUri",
                                    componentName + "://calendars/clear");
                            LOG.info("clearCalendar: calendarId={}", calId);
                            break;
                        }

                        // ══════════════════════════════════════════════════════
                        // object: "freebusy"   →   Camel URI prefix: "freebusy"
                        // ══════════════════════════════════════════════════════

                        case "queryFreeBusy": {
                            String timeMin = requireStr(payload, "timeMin");
                            String timeMax = requireStr(payload, "timeMax");

                            // FIX: use toStringList() — handles List<String>, JSON array
                            // string e.g. "[\"primary\",\"work@x.com\"]", or plain CSV
                            List<String> calIds = toStringList(payload.get("calendarIds"));
                            if (calIds.isEmpty())
                                throw new IllegalArgumentException(
                                        "Missing 'calendarIds' list for queryFreeBusy");

                            String tz = str(payload, "timeZone");

                            FreeBusyRequest fbReq = new FreeBusyRequest();
                            fbReq.setTimeMin(new DateTime(timeMin));
                            fbReq.setTimeMax(new DateTime(timeMax));
                            fbReq.setTimeZone(tz != null ? tz : "UTC");
                            fbReq.setItems(calIds.stream()
                                    .map(id -> new FreeBusyRequestItem().setId(id))
                                    .toList());

                            exchange.getIn().setHeader(HDR + "content", fbReq);
                            exchange.getIn().setBody(fbReq);
                            exchange.getIn().setHeader("calUri",
                                    componentName + "://freebusy/query?inBody=content");
                            LOG.info("queryFreeBusy: timeMin={}, timeMax={}, calendars={}",
                                    timeMin, timeMax, calIds);
                            break;
                        }

                        default:
                            throw new IllegalArgumentException(
                                    "Unsupported operation: '" + operation + "'");
                    }
                })

                // ── DELEGATE TO CAMEL GOOGLE CALENDAR COMPONENT ──────────────
                .toD("${header.calUri}")

                // ── NORMALISE RESPONSE ────────────────────────────────────────
                .process(exchange -> {
                    Object responseBody = exchange.getIn().getBody();
                    Map<String, Object> result = new LinkedHashMap<>();

                    try {
                        if (responseBody == null) {
                            setJsonBody(exchange, 200,
                                    successMsg("Operation completed successfully"));

                        } else if (responseBody instanceof Events events) {
                            result.put("summary",       events.getSummary());
                            result.put("totalItems",    events.getItems() != null
                                    ? events.getItems().size() : 0);
                            result.put("items",         events.getItems());
                            result.put("nextPageToken", events.getNextPageToken());
                            setJsonBody(exchange, 200, successData(result));

                        } else if (responseBody instanceof Event event) {
                            result.put("eventId",   event.getId());
                            result.put("summary",   event.getSummary());
                            result.put("status",    event.getStatus());
                            result.put("htmlLink",  event.getHtmlLink());
                            result.put("start",     event.getStart());
                            result.put("end",       event.getEnd());
                            result.put("attendees", event.getAttendees());
                            result.put("event",     event);
                            setJsonBody(exchange, 200, successData(result));

                        } else if (responseBody instanceof CalendarList calList) {
                            result.put("totalItems", calList.getItems() != null
                                    ? calList.getItems().size() : 0);
                            result.put("items",      calList.getItems());
                            setJsonBody(exchange, 200, successData(result));

                        } else if (responseBody instanceof CalendarListEntry entry) {
                            result.put("calendarId", entry.getId());
                            result.put("summary",    entry.getSummary());
                            result.put("timeZone",   entry.getTimeZone());
                            result.put("calendar",   entry);
                            setJsonBody(exchange, 200, successData(result));

                            // ✅ Fully-qualified — avoids java.util.Calendar ambiguity
                        } else if (responseBody instanceof
                                com.google.api.services.calendar.model.Calendar cal) {
                            result.put("calendarId", cal.getId());
                            result.put("summary",    cal.getSummary());
                            result.put("calendar",   cal);
                            setJsonBody(exchange, 200, successData(result));

                        } else if (responseBody instanceof FreeBusyResponse fbResp) {
                            result.put("calendars", fbResp.getCalendars());
                            result.put("timeMin",   fbResp.getTimeMin());
                            result.put("timeMax",   fbResp.getTimeMax());
                            setJsonBody(exchange, 200, successData(result));

                        } else {
                            result.put("response", responseBody.toString());
                            setJsonBody(exchange, 200, successData(result));
                        }

                    } catch (Exception e) {
                        LOG.error("Error serializing Google Calendar response", e);
                        exchange.getMessage().setBody(
                                "{\"status\":\"error\",\"message\":\"Response serialization failed\"}");
                        exchange.getMessage().setHeader(Exchange.HTTP_RESPONSE_CODE, 500);
                        exchange.getMessage().setHeader(Exchange.CONTENT_TYPE, "application/json");
                    }

                    LOG.info("Google Calendar operation complete");
                })

                // ── CLEANUP — remove short-lived dynamic component ────────────
                .process(exchange -> {
                    String componentName =
                            exchange.getIn().getHeader("calComponentName", String.class);
                    if (componentName != null) {
                        try {
                            GoogleCalendarComponent comp = dynamicComponents.remove(componentName);
                            if (comp != null) {
                                getContext().removeComponent(componentName);
                                LOG.info("Removed dynamic Calendar component: {}", componentName);
                            }
                        } catch (Exception e) {
                            LOG.warn("Error removing Calendar component {}: {}. Continuing.",
                                    componentName, e.getMessage());
                        }
                    }
                });
    }

    // =========================================================================
    // REGISTER A SHORT-LIVED GoogleCalendarComponent
    // =========================================================================
    private String registerComponent(String clientId, String clientSecret,
                                     String refreshToken, String applicationName,
                                     Exchange exchange) {

        GoogleCalendarConfiguration config = new GoogleCalendarConfiguration();
        config.setClientId(clientId);
        config.setClientSecret(clientSecret);
        config.setRefreshToken(refreshToken);
        config.setApplicationName(applicationName != null ? applicationName : "AutoX");
        config.setScopes(List.of(
                "https://www.googleapis.com/auth/calendar",
                "https://www.googleapis.com/auth/calendar.events"
        ));

        GoogleCalendarComponent component = new GoogleCalendarComponent(getContext());
        component.setConfiguration(config);

        String componentName = "googlecalendar-" + System.currentTimeMillis()
                + "-" + Math.abs(clientId.hashCode());
        dynamicComponents.put(componentName, component);
        getContext().addComponent(componentName, component);

        exchange.getIn().setHeader("calComponentName", componentName);
        LOG.debug("Registered dynamic Calendar component: {}", componentName);
        return componentName;
    }

    // =========================================================================
    // BUILD EVENT OBJECT FROM PAYLOAD MAP
    // =========================================================================
    //
    // FIX: attendees and recurrence may arrive in any of these forms:
    //
    //   (a) List<String>
    //         → Jackson already parsed the JSON array correctly
    //         → ["alice@example.com","bob@example.com"]
    //
    //   (b) JSON array string (LLM passed a raw array literal in a string field)
    //         → "[\"alice@example.com\",\"bob@example.com\"]"
    //         → toStringList() strips [ ] " then splits on comma
    //
    //   (c) Plain comma-separated string (camel.yaml Simple interpolation)
    //         → "alice@example.com,bob@example.com"
    //         → toStringList() splits on comma directly
    //
    // All three forms are handled by toStringList().
    // =========================================================================
    private Event buildEvent(Map<String, Object> payload) {
        Event event = new Event();

        String summary     = str(payload, "summary");
        String description = str(payload, "description");
        String location    = str(payload, "location");
        String startDt     = str(payload, "startDateTime");
        String endDt       = str(payload, "endDateTime");
        String timeZone    = str(payload, "timeZone");
        boolean allDay     = Boolean.parseBoolean(
                payload.getOrDefault("allDay", "false").toString());

        if (summary     != null) event.setSummary(summary);
        if (description != null) event.setDescription(description);
        if (location    != null) event.setLocation(location);

        String tz = timeZone != null ? timeZone : "UTC";

        if (startDt != null) {
            EventDateTime start = new EventDateTime().setTimeZone(tz);
            if (allDay) start.setDate(new DateTime(startDt));
            else        start.setDateTime(new DateTime(startDt));
            event.setStart(start);
        }

        if (endDt != null) {
            EventDateTime end = new EventDateTime().setTimeZone(tz);
            if (allDay) end.setDate(new DateTime(endDt));
            else        end.setDateTime(new DateTime(endDt));
            event.setEnd(end);
        }

        // ── Attendees ────────────────────────────────────────────────────────
        // toStringList() handles List<String>, JSON array string, and plain CSV.
        List<String> emails = toStringList(payload.get("attendees"));
        if (!emails.isEmpty()) {
            event.setAttendees(emails.stream()
                    .map(e -> new EventAttendee().setEmail(e))
                    .toList());
        }

        // ── Recurrence ───────────────────────────────────────────────────────
        // toStringList() handles List<String>, JSON array string, and plain CSV.
        // e.g. "RRULE:FREQ=WEEKLY;COUNT=5" or ["RRULE:FREQ=WEEKLY;COUNT=5"]
        List<String> rules = toStringList(payload.get("recurrence"));
        if (!rules.isEmpty()) {
            event.setRecurrence(rules);
        }

        // ── Google Meet conferencing ─────────────────────────────────────────
        if (Boolean.parseBoolean(
                payload.getOrDefault("addGoogleMeet", "false").toString())) {
            event.setConferenceData(new ConferenceData()
                    .setCreateRequest(new CreateConferenceRequest()
                            .setRequestId(UUID.randomUUID().toString())
                            .setConferenceSolutionKey(
                                    new ConferenceSolutionKey().setType("hangoutsMeet"))));
        }

        return event;
    }

    // =========================================================================
    // SHARED STRING-LIST PARSER
    // =========================================================================
    // Safely converts any of the following into a clean List<String>:
    //
    //   Input form                                Output
    //   ──────────────────────────────────────    ──────────────────────────
    //   null                                   →  []
    //   List<String> (proper Jackson array)    →  same list, trimmed
    //   "[\"alice@x.com\",\"bob@x.com\"]"      →  ["alice@x.com","bob@x.com"]
    //   "alice@x.com,bob@x.com"                →  ["alice@x.com","bob@x.com"]
    //   "RRULE:FREQ=WEEKLY;COUNT=5"            →  ["RRULE:FREQ=WEEKLY;COUNT=5"]
    //   "primary,work@example.com"             →  ["primary","work@example.com"]
    //
    // KEY: replaceAll("[\\[\\]\"']", "") strips [ ] " ' before splitting,
    //      so JSON array literals embedded as strings are handled safely.
    // =========================================================================
    private List<String> toStringList(Object value) {
        if (value == null) return List.of();

        // Already a proper Java List (Jackson parsed a real JSON array)
        if (value instanceof List<?> list) {
            return list.stream()
                    .filter(Objects::nonNull)
                    .map(Object::toString)
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .toList();
        }

        // String — strip JSON array brackets and quotes, then split on comma.
        // This handles both:
        //   "[\"alice@x.com\",\"bob@x.com\"]"  (LLM passed raw JSON array)
        //   "alice@x.com,bob@x.com"             (plain CSV from camel.yaml Simple)
        String s = value.toString().trim();
        if (s.isEmpty()) return List.of();

        String cleaned = s.replaceAll("[\\[\\]\"']", ""); // strip [ ] " '
        return Arrays.stream(cleaned.split(","))
                .map(String::trim)
                .filter(part -> !part.isEmpty())
                .toList();
    }

    // =========================================================================
    // VALIDATION HELPERS
    // =========================================================================

    private String requireHeader(Exchange exchange, String name) {
        String value = exchange.getIn().getHeader(name, String.class);
        if (value == null || value.isBlank())
            throw new IllegalArgumentException(
                    "Required header '" + name + "' is missing — check DynamicHeaderProcessor");
        return value;
    }

    private String requireStr(Map<String, Object> payload, String key) {
        String v = str(payload, key);
        if (v == null)
            throw new IllegalArgumentException(
                    "Missing required body field: '" + key + "'");
        return v;
    }

    private String str(Map<String, Object> map, String key) {
        Object v = map.get(key);
        if (v == null) return null;
        String s = v.toString().trim();
        return s.isEmpty() ? null : s;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> getPayload(Exchange exchange) {
        Map<String, Object> payload = exchange.getIn().getBody(Map.class);
        if (payload == null)
            throw new IllegalArgumentException("Request body must not be null");
        return payload;
    }
}
