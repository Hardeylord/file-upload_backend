package com.merging.chunks.service;

import com.merging.chunks.BucketInterface;
import com.merging.chunks.dto.UploadIdsDTO;
import com.merging.chunks.repo.ChunksRepo;
import com.merging.chunks.repo.UploadsRepo;
import com.merging.chunks.repo.UsersRepo;
import com.merging.chunks.repo.VideoRepo;
import lombok.AllArgsConstructor;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import tools.jackson.databind.ObjectMapper;

import java.math.BigInteger;
import java.util.List;

@Component
public class AWS implements BucketInterface {

    private final String bucket = System.getenv("AWS_BUCKET");
    private final String CLOUD_FRONT_URL = System.getenv("AWS_CLOUDFRONT_URL");

    private final S3Client s3Client;
    private final S3Presigner s3Presigner;
    private final ChunksRepo chunksRepo;
    private final UploadsRepo uploadsRepo;
    private final VideoRepo videoRepo;
    private final ApplicationEventPublisher publisher;
    private final VectorStore vectorStore;
    private final ObjectMapper objectMapper;
    private final UsersRepo usersRepo;

    public AWS(@Qualifier("AWS_CLIENT") S3Client s3Client,
               @Qualifier("AWS_PRESIGNER") S3Presigner s3Presigner, ChunksRepo chunksRepo, UploadsRepo uploadsRepo, VideoRepo videoRepo, ApplicationEventPublisher publisher, VectorStore vectorStore, ObjectMapper objectMapper, UsersRepo usersRepo) {
        this.s3Client = s3Client;
        this.s3Presigner = s3Presigner;
        this.chunksRepo = chunksRepo;
        this.uploadsRepo = uploadsRepo;
        this.videoRepo = videoRepo;
        this.publisher = publisher;
        this.vectorStore = vectorStore;
        this.objectMapper = objectMapper;
        this.usersRepo = usersRepo;
    }

    @Override
    public String bucketName() {
        return "AWS";
    }

    @Override
    public UploadIdsDTO getS3UploadId(String fileName, BigInteger fileSize) {
        return null;
    }

    @Override
    public List<Integer> testChunk(String filename, BigInteger filesize) {
        return null;
    }

    @Override
    public void completeMultipart(String uploadId, String fileName) {

    }

    @Override
    public ResponseEntity<?> abortMultipartUpload(String uploadId, String filename) {
        return null;
    }

    @Override
    public void abortS3Upload(String uploadId, String filename) {

    }

    @Override
    public void completePresignedUpload(String filename, Integer partnumber, String uploadId, String etag, Integer totalPartNumber) {

    }

    @Override
    public String getChunksPresignedUrl(String filename, Integer partnumber, String uploadId) {
        return "";
    }

    @Override
    public ResponseEntity<?> getUnfinishedFileUpload() {
        return null;
    }
}
