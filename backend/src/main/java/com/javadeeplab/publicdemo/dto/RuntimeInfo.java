package com.javadeeplab.publicdemo.dto;

/**
 * {@code GET /api/v1/runtime}.
 *
 * @param publicDemo true in the hardened {@code public-demo} profile
 * @param dataResetMinutes how often lab data returns to its seed in the public demo; null otherwise
 */
public record RuntimeInfo(boolean publicDemo, Long dataResetMinutes) {}
