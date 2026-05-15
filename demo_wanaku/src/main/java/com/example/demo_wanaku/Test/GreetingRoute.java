package com.example.demo_wanaku.Test;

import org.apache.camel.builder.RouteBuilder;
import org.springframework.stereotype.Component;

@Component
public class GreetingRoute extends RouteBuilder {

    @Override
    public void configure() {

        rest("/tools")
                .get("/greet")
                .to("direct:greet");

        from("direct:greet")
                .routeId("Welcome-message")
                .log("Received greeting request for: ${header.name}")
                .setBody(simple(
                        "Hello, ${header.name}! Welcome to Wanaku + Camel integration."
                ));
    }
}



