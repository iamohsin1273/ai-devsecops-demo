package com.demo.aidevsecops.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
public class HealthController {

    @GetMapping("/")
    public Map<String, String> root() {
        return Map.of(
            "app",    "ai-devsecops-demo",
            "status", "UP",
            "docs",   "/api/products"
        );
    }
}
