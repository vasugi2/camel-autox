package com.example.demo_wanaku;

//import org.springframework.boot.SpringApplication;
//import org.springframework.boot.autoconfigure.SpringBootApplication;
//
//@SpringBootApplication  // Remove the exclude parameter
//public class CamelWanakuApplication {
//	public static void main(String[] args) {
//		SpringApplication.run(CamelWanakuApplication.class, args);
//	}
//
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.context.annotation.ComponentScan;

@SpringBootApplication(exclude = { DataSourceAutoConfiguration.class })
@ComponentScan(basePackages = "com.example.demo_wanaku")
public class CamelWanakuApplication {

	public static void main(String[] args) {
		SpringApplication.run(CamelWanakuApplication.class, args);
	}
}
