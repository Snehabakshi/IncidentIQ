package com.incidentiq.backend.dto;

public record FeedbackSummary(long totalRatings,long helpful,long wrong,double helpfulPercent) {
}
