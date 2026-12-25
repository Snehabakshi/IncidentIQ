package com.incidentiq.backend.ai;

import com.incidentiq.backend.exception.LlmUnavailableException;
import com.sun.net.httpserver.HttpServer;
import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;


public class RealLlmClientTest {
    private HttpServer server;
    private final AtomicReference<String> seenKey=new AtomicReference<>();
    private final AtomicReference<String> seenVersion=new AtomicReference<>();
    @BeforeEach
    void startServer() throws IOException{
        server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.start();
    }
    @AfterEach()
    void stopServer(){
        server.stop(0);
    }
    private void reply(int status, String body , long delayMs){
        server.createContext("/v1/messages",exchange -> {
            seenKey.set(exchange.getRequestHeaders().getFirst("x-api-key"));
            seenVersion.set(exchange.getRequestHeaders().getFirst("anthropic-version"));
            try{
                Thread.sleep(delayMs);
            }catch(InterruptedException e){
                Thread.currentThread().interrupt();
            }
            byte[] bytes=body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("content-type","application/json");
            exchange.sendResponseHeaders(status,bytes.length);
            try(OutputStream os= exchange.getResponseBody()){
                os.write(bytes);
            }
        });

    }
    private RealLlmClient client(String key, int timeoutSeconds){
        String baseUrl="http://127.0.0.1:"+server.getAddress().getPort();
        return new RealLlmClient(key,"test-model","2026-10-21",600,timeoutSeconds,baseUrl, JsonMapper.builder().build());

    }
    @Test
    void returnsAnswerAndSendsKeyAndVersion(){
        reply(200, """
                {"content":[{"type":"text","text":"Raise the pool size."}],
                             "stop_reason":"end_turn",
                             "usage":{"input_tokens":10,"output_tokens":5}}
                """,0);
        String answer=client("test-key",5).complete("hello");
        assertEquals("Raise the pool size.",answer);
        assertEquals("test-key",seenKey.get());
        assertEquals("2026-10-21",seenVersion.get());

    }
    @Test
    void marksAnswerACutOffAtTokenLimit(){
        reply(200, """
                {"content":[{"type":"text","text":"Half an ans"}],
                             "stop_reason":"max_tokens"}
                """,0);
        String answer=client("test-key",5).complete("hello");
        assertTrue(answer.startsWith("Half an ans"));
        assertTrue(answer.contains("cut off"));
    }
    @Test
    void failsClearlyOnHttpError(){
        reply(401,"{\"error\":\"invalid key\"}",0);
        LlmUnavailableException ex=assertThrows(LlmUnavailableException.class,()->client("bad-key",5).complete("hello"));
        assertTrue(ex.getMessage().contains("401"));
    }
    @Test
    void failsClearlyOnTimeout(){
        reply(200,"{}",3000);
        LlmUnavailableException ex=assertThrows(LlmUnavailableException.class,()->client("test-key",1).complete("hello"));
        assertTrue(ex.getMessage().contains("timed out"));
    }
    @Test
    void failsWhenReplyHasNoText(){
        reply(200,"{\"content\":[],\"stop_reason\":\"end_turn\"}",0);
        assertThrows(LlmUnavailableException.class,()->client("test-key",5).complete("hello"));
    }
    @Test
    void refusesToStartWithoutKey(){
        assertThrows(IllegalStateException.class,()->client("",5));
    }
}
