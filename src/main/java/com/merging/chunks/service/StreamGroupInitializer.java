package com.merging.chunks.service;

import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.connection.stream.ReadOffset;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

@Component
@Slf4j
public class StreamGroupInitializer {

    private static final String STREAM = "transcoding_stream";
    private static final String GROUP = "transcoding_group";

    private final StringRedisTemplate redisTemplate;

    public StreamGroupInitializer(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    @PostConstruct
    public void init() {
        try {
            redisTemplate.execute((RedisCallback<String>) connection ->
                    connection.streamCommands().xGroupCreate(
                            STREAM.getBytes(StandardCharsets.UTF_8),
                            GROUP,
                            ReadOffset.from("0"),
                            true)); // true = MKSTREAM
            log.info("Created consumer group {} on {}", GROUP, STREAM);
        } catch (Exception e) {
            if (isBusyGroup(e)) {
                log.info("Consumer group {} already exists", GROUP);
            } else {
                throw e;
            }
        }
    }

    private boolean isBusyGroup(Throwable t) {
        while (t != null) {
            if (t.getMessage() != null && t.getMessage().contains("BUSYGROUP")) {
                return true;
            }
            t = t.getCause();
        }
        return false;
    }
}
