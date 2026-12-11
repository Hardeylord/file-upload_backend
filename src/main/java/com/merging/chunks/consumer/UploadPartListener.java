package com.merging.chunks.consumer;

import com.merging.chunks.dto.UploadIdsDTO;
import com.merging.chunks.enums.STATUS;
import com.merging.chunks.model.Chunks;
import com.merging.chunks.model.Uploads;
import com.merging.chunks.repo.ChunksRepo;
import com.merging.chunks.repo.UploadsRepo;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.CompleteMultipartUploadRequest;
import software.amazon.awssdk.services.s3.model.CompletedMultipartUpload;
import software.amazon.awssdk.services.s3.model.CompletedPart;
import software.amazon.awssdk.services.s3.model.S3Exception;

import java.util.List;

@Slf4j
@Component
public class UploadPartListener {
    private final ChunksRepo chunksRepo;
    private final S3Client s3Client;
    private final UploadsRepo uploadsRepo;
    private final String bucket = System.getenv("AWS_BUCKET");

    public UploadPartListener(ChunksRepo chunksRepo, @Qualifier("CloudFlare_CLIENT") S3Client s3Client, UploadsRepo uploadsRepo) {
        this.chunksRepo = chunksRepo;
        this.s3Client = s3Client;
        this.uploadsRepo = uploadsRepo;
    }

    @Async
    @EventListener
    @TransactionalEventListener
    public void handlePartUpload(UploadIdsDTO dto) {
        int updated = uploadsRepo.markCompleting(dto.getUploadId());
        if (updated == 0) return;
        try{
            String uploadId=dto.getUploadId();
            String key=dto.getKey();
            completeMultipart(uploadId, key);
        } catch (S3Exception e) {
            uploadsRepo.marFailed(dto.getUploadId());
            log.error("UNABLE TO COMPLETE MULTIPART UPLOAD FOR {}", dto.getUploadId(), e);
            throw new RuntimeException(e);
        }
    }

    public void completeMultipart(String uploadId, String fileName) {

        List<Chunks> completedChunks = chunksRepo.findByUploadIdOrderByPartNumberAsc(uploadId);
        List<CompletedPart> completedParts = completedChunks.stream().
                map(b->CompletedPart.builder()
                        .eTag(b.getEtag())
                        .partNumber(b.getPartNumber())
                        .build())
                .toList();

        s3Client.completeMultipartUpload(CompleteMultipartUploadRequest.builder()
                .uploadId(uploadId)
                .key(fileName)
                .bucket(bucket)
                .multipartUpload(CompletedMultipartUpload.builder().parts(completedParts).build())
                .build());

        Uploads completedUpload = uploadsRepo.findByUploadId(uploadId).orElseThrow(()-> new RuntimeException("FILE NOT FOUND"));
        completedUpload.setStatus(STATUS.COMPLETED);
        uploadsRepo.save(completedUpload);
        log.info("MULTIPART UPLOAD COMPLETED FOR {}", uploadId);
    }
}
