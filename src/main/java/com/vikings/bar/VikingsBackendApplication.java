package com.vikings.bar;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class VikingsBackendApplication {

    public static void main(String[] args) {
        SpringApplication.run(VikingsBackendApplication.class, args);
    }
}
