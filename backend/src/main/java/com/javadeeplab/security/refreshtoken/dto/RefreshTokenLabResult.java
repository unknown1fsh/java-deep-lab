package com.javadeeplab.security.refreshtoken.dto;

import java.util.List;
import java.util.Map;

public record RefreshTokenLabResult(String experiment, List<Calculation> calculations, Map<String, String> tokens) {

    public record Calculation(String expression, String type, String value, String expected, Boolean exact) {}
}
