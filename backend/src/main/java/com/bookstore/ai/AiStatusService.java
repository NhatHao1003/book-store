package com.bookstore.ai;

import org.springframework.stereotype.Component;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class AiStatusService {
    private final ConcurrentHashMap<String,LastOperation> operations=new ConcurrentHashMap<>();
    public void success(String feature) { operations.put(feature,new LastOperation("SUCCEEDED",Instant.now(),null)); }
    public void failure(String feature,String code) { operations.put(feature,new LastOperation("ERROR",Instant.now(),code)); }
    public LastOperation snapshot(String feature) { return operations.getOrDefault(feature,new LastOperation("NEVER",null,null)); }
    public record LastOperation(String status,Instant at,String errorCode) {}
}
