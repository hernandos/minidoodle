package de.com.saenz.minidoodle;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

import org.springframework.cache.annotation.EnableCaching;

@EnableCaching
@SpringBootApplication
public class MinidoodleApplication {

    static void main(String[] args) {
        SpringApplication.run(MinidoodleApplication.class, args);
    }

}
