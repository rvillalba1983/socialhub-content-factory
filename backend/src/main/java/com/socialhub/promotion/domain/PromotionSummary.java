package com.socialhub.promotion.domain;

public record PromotionSummary(String id, String brandId, String name, String status, java.time.LocalDate startsOn,
                        java.time.LocalDate endsOn) {}
