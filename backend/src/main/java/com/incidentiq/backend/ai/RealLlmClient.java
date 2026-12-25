package com.incidentiq.backend.ai;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.incidentiq.backend.exception.LlmUnavailableException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Component
@ConditionalOnProperty(name="llm.provider",havingValue = "real")
public class RealLlmClient implements LlmClient{
    private static final Logger log= LoggerFactory.getLogger(RealLlmClient.class);
    private final String apiKey;
    private final String model;
    private final String apiVersion;
    private final int maxTokens;
    private final Duration timeout;
    private final URI endpoint;
    private final HttpClient http;
    private final JsonMapper mapper;

    public RealLlmClient(
            @Value("${llm.api-key}") String apiKey,
            @Value("${llm.model}") String model,
            @Value("${llm.api-version}") String apiVersion,
            @Value("${llm.max-tokens}") int maxTokens,
            @Value("${llm.timeout-seconds}") int timeoutSeconds,
            @Value("${llm.base-url}") String baseUrl,
            JsonMapper mapper) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException("llm.provider =real but LLM_API_KEY is empty");
        }
        this.apiKey=apiKey;
        this.model=model;
        this.apiVersion=apiVersion;
        this.maxTokens=maxTokens;
        this.timeout=Duration.ofSeconds(timeoutSeconds);
        this.endpoint=URI.create(baseUrl + "/v1/messages");
        this.mapper=mapper;
        this.http=HttpClient.newBuilder().connectTimeout(timeout).build();
    }
    private HttpRequest buildRequest(String prompt) {
        Map<String,Object>body= Map.of(
                "model",model,
                "max_tokens",maxTokens,
                "messages", List.of(Map.of("role","user","content",prompt)));
        String json=mapper.writeValueAsString(body);
        return HttpRequest.newBuilder(endpoint)
                .timeout(timeout)
                .header("content-type","application/json")
                .header("x-api-key",apiKey)
                .header("anthropic-version",apiVersion)
                .POST(HttpRequest.BodyPublishers.ofString(json))
                .build();
    }
    @Override
    public String complete(String prompt){
        HttpResponse<String> response;
        try{
            response=http.send(buildRequest(prompt),HttpResponse.BodyHandlers.ofString());
        }catch(HttpTimeoutException e){
            throw new LlmUnavailableException("LLM request timed out",e);
        }
        catch(IOException e){
            throw new LlmUnavailableException("LLM request failed",e);
        }
        catch(InterruptedException e){
            Thread.currentThread().interrupt();
            throw new LlmUnavailableException("LLM request interrupted",e);
        }
        if(response.statusCode()!=200){
            throw new LlmUnavailableException("LLM returned HTTP"+response.statusCode());
        }
        return parseAnswer(response.body());
    }
    private String parseAnswer(String body){
        ApiResponse res;
        try{
            res=mapper.readValue(body, ApiResponse.class);
        }catch(JacksonException e){
            throw new LlmUnavailableException("LLM reply was not readable",e);
        }
        String text=res.content()==null ?"":res.content().stream().filter(b ->"text".equals(b.type())).map(Block::text).collect(Collectors.joining());
        if(text.isBlank()){
            throw new LlmUnavailableException("LLM returned no text");
        }
        if(res.usage()!=null){
            log.info("LLM call done: stop_reason={}, input_tokens={}, output_tokens={}",res.stopReason(),res.usage().inputTokens,res.usage().outputTokens());
        }
        if("max_tokens".equals(res.stopReason())){
            text=text+"\n[Note: answer was cut off at the token limit]";
        }
        return text;
    }
    record ApiResponse(List<Block>content,
                       @JsonProperty("stop_reason") String stopReason,
                       Usage usage){}
    record Block(String type, String text){}
    record Usage(@JsonProperty("input_tokens") int inputTokens,
                 @JsonProperty("output_tokens") int outputTokens){}
}
