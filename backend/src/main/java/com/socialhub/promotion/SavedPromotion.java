package com.socialhub.promotion;

import java.time.LocalDate;

/** Lo que hace falta saber de la promoción guardada ({@code status}: PLANNED, ACTIVE, PAUSED o FINISHED). */
public record SavedPromotion(String id, String brandId, String status, LocalDate startsOn, LocalDate endsOn) {}
