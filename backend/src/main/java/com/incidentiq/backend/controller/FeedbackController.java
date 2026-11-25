package com.incidentiq.backend.controller;

import com.incidentiq.backend.dto.FeedbackSummary;
import com.incidentiq.backend.service.FeedbackService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/feedback")
public class FeedbackController {
    private final FeedbackService feedbackService;
    public FeedbackController(FeedbackService feedbackService){
        this.feedbackService=feedbackService;
    }
    @GetMapping("/summary")
    public FeedbackSummary summary(@AuthenticationPrincipal Jwt jwt){
        UUID tenantId= UUID.fromString(jwt.getClaimAsString("tenantId"));
        return feedbackService.summary(tenantId);
    }
}
