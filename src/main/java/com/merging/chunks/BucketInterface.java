package com.merging.chunks;

import com.merging.chunks.dto.UploadIdsDTO;
import org.springframework.http.ResponseEntity;

import java.math.BigInteger;
import java.util.List;

public interface BucketInterface {

    String bucketName();
    UploadIdsDTO getS3UploadId(String fileName, BigInteger fileSize);
    List<Integer> testChunk(String filename, BigInteger filesize);
    void completeMultipart(String uploadId, String fileName);
    ResponseEntity<?> abortMultipartUpload(String uploadId, String filename);
    void abortS3Upload(String uploadId, String filename);
    void completePresignedUpload(String filename, Integer partnumber, String uploadId, String etag, Integer totalPartNumber);
    String getChunksPresignedUrl(String filename, Integer partnumber, String uploadId);
    ResponseEntity<?> getUnfinishedFileUpload();
}

