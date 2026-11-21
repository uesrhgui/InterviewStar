package com.interviewstar.platform;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.context.annotation.EnableAspectJAutoProxy;

@EnableAspectJAutoProxy
@ConfigurationPropertiesScan
@SpringBootApplication
public class InterviewStarApplication {

    public static void main(String[] args) {
        SpringApplication.run(InterviewStarApplication.class, args);
    }
}
