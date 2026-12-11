package com.merging.chunks.service;

import com.merging.chunks.BucketInterface;
import com.merging.chunks.exception.ResourceNotFoundException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
public class BucketRouter {

    private final Map<String, BucketInterface> s3Buckets;

    public BucketRouter(List<BucketInterface> s3Buckets) {
        this.s3Buckets = s3Buckets.stream().collect(Collectors.toMap(
                BucketInterface::bucketName, Function.identity()
        ));
    }

    public BucketInterface route (String bucketName) {
        BucketInterface bucketInterface = s3Buckets.get(bucketName);
        if (bucketInterface == null) {
            throw new ResourceNotFoundException("SELECTED BUCKET NOT AVAILABLE", HttpStatus.NOT_FOUND);
        }
        return bucketInterface;
    }
}
