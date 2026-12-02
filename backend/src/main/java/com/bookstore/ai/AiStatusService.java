package com.bookstore.ai;

import org.springframework.stereotype.Component;
import java.time.LocalDateTime;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class AiStatusService {
    private final ConcurrentHashMap<String,LastOperation> operations=new ConcurrentHashMap<>();
    public void success(String feature) { operations.put(feature,new LastOperation("SUCCEEDED",LocalDateTime.now(),null)); }
    public void failure(String feature,String code) { operations.put(feature,new LastOperation("ERROR",LocalDateTime.now(),code)); }
    public LastOperation snapshot(String feature) { return operations.getOrDefault(feature,new LastOperation("NEVER",null,null)); }
    public record LastOperation(String status,LocalDateTime at,String errorCode) {}
}
