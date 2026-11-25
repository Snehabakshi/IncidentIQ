package com.incidentiq.backend.service;

import com.incidentiq.backend.ai.KnowledgeMatch;
import com.incidentiq.backend.ai.LlmClient;
import com.incidentiq.backend.dto.IncidentDetail;
import com.incidentiq.backend.dto.StoredSuggestion;
import com.incidentiq.backend.dto.SuggestionResponse;
import com.incidentiq.backend.entity.Incident;
import com.incidentiq.backend.entity.IncidentStatus;
import com.incidentiq.backend.entity.Severity;
import com.incidentiq.backend.exception.IncidentNotFoundException;
import com.incidentiq.backend.repository.SuggestionRepository;
import jdk.jshell.SourceCodeAnalysis;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;


class SuggestionServiceReuseTest {
   private final IncidentQueryService incidentQueryService= mock(IncidentQueryService.class);
   private final LlmClient llmClient=mock(LlmClient.class);
   private final SuggestionRepository suggestionRepository=mock(SuggestionRepository.class);
   private final SuggestionService service=new SuggestionService(incidentQueryService ,llmClient,suggestionRepository, JsonMapper.builder().build());
   private final UUID tenantId= UUID.randomUUID();
   private final UUID incidentId=UUID.randomUUID();
   private IncidentDetail incident(){
       return new IncidentDetail(incidentId, "checkout-api", "DB timeout", Severity.ERROR,
               IncidentStatus.OPEN, 5, Instant.now(), Instant.now(), null, null, null);
   }
   private KnowledgeMatch match(){
       return new KnowledgeMatch(UUID.randomUUID(),"RUNBOOK",UUID.randomUUID(),"Pool exhausted","Pool exhausted. Steps: check the pool size",0.3);
   }
   @Test
   void storedSuggestionIsReusedWithoutCallingTheLlm() {
       UUID storedId=UUID.randomUUID();
       when(incidentQueryService.get(tenantId,incidentId)).thenReturn(incident());
       when(suggestionRepository.findLatest(tenantId,incidentId)).thenReturn(Optional.of(
               new StoredSuggestion(storedId,"stored answer","[{\"ref\":1,\"type\":\"RUNBOOK\",\"title\":\"Pool exhausted\"}]")));
       SuggestionResponse response=service.suggest(tenantId,incidentId,false);
       assertEquals(storedId,response.suggestionId());
       assertEquals("stored answer",response.answer());
       assertEquals(1,response.sources().size());
       verifyNoInteractions(llmClient);
       verify(suggestionRepository, never()).insert(any(), any(), any(), any());

   }
   @Test
   void refreshSkipsTheStoredSuggestionAndGeneratesANewOne() {
       UUID newId = UUID.randomUUID();
       when(incidentQueryService.get(tenantId,incidentId)).thenReturn(incident());
       when(incidentQueryService.similar(tenantId,incidentId,5)).thenReturn(List.of(match()));
       when(llmClient.complete(anyString())).thenReturn("new answer");
       when(suggestionRepository.insert(eq(tenantId),eq(incidentId),eq("new answer"),anyString())).thenReturn(newId);

       SuggestionResponse response=service.suggest(tenantId,incidentId,true);
       assertEquals(newId,response.suggestionId());
       assertEquals("new answer",response.answer());
       verify(llmClient).complete(anyString());
       verify(suggestionRepository,never()).findLatest(any(),any());
   }

    @Test
    void generatesAndSavesWhenNoStoredSuggestionExists() {
      UUID newId=UUID.randomUUID();
      when(incidentQueryService.get(tenantId,incidentId)).thenReturn(incident());
      when(suggestionRepository.findLatest(tenantId,incidentId)).thenReturn(Optional.empty());
      when(incidentQueryService.similar(tenantId,incidentId,5)).thenReturn(List.of(match()));
      when(llmClient.complete(anyString())).thenReturn("fresh answer");
      when(suggestionRepository.insert(eq(tenantId),eq(incidentId),eq("fresh answer"),anyString())).thenReturn(newId);


      SuggestionResponse response=service.suggest(tenantId,incidentId,false);
      assertEquals(newId,response.suggestionId());
      verify(llmClient).complete(anyString());
    }
    @Test
    void unknownIncidentNeverReachesTheLlmOrTheDatabase() {
        when(incidentQueryService.get(tenantId, incidentId)).thenThrow(new IncidentNotFoundException(incidentId));
        assertThrows(IncidentNotFoundException.class, () -> service.suggest(tenantId, incidentId, false));
        verifyNoInteractions(llmClient);
        verifyNoInteractions(suggestionRepository);
    }
}
