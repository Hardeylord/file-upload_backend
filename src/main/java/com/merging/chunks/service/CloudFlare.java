package com.merging.chunks.service;

import com.merging.chunks.BucketInterface;
import com.merging.chunks.dto.CompletedChunks;
import com.merging.chunks.dto.MyUserDetails;
import com.merging.chunks.dto.UploadIdsDTO;
import com.merging.chunks.enums.ChunkStatus;
import com.merging.chunks.enums.STATUS;
import com.merging.chunks.exception.ResourceNotFoundException;
import com.merging.chunks.exception.UserNotFound;
import com.merging.chunks.model.Chunks;
import com.merging.chunks.model.Uploads;
import com.merging.chunks.model.Users;
import com.merging.chunks.repo.ChunksRepo;
import com.merging.chunks.repo.UploadsRepo;
import com.merging.chunks.repo.UsersRepo;
import com.merging.chunks.repo.VideoRepo;
import lombok.AllArgsConstructor;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.*;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.PresignedUploadPartRequest;
import software.amazon.awssdk.services.s3.presigner.model.UploadPartPresignRequest;
import tools.jackson.databind.ObjectMapper;

import java.math.BigInteger;
import java.time.Duration;
import java.util.*;

@Component
public class CloudFlare implements BucketInterface {

    private final String bucket = System.getenv("AWS_BUCKET");

    private final S3Client s3Client;
    private final S3Presigner s3Presigner;
    private final ChunksRepo chunksRepo;
    private final UploadsRepo uploadsRepo;
    private final ApplicationEventPublisher publisher;
    private final UsersRepo usersRepo;

    public CloudFlare(@Qualifier("CloudFlare_CLIENT") S3Client s3Client,
                      @Qualifier("CloudFlare_PRESIGNER") S3Presigner s3Presigner,
                      ChunksRepo chunksRepo, UploadsRepo uploadsRepo, ApplicationEventPublisher publisher, UsersRepo usersRepo) {
        this.s3Client = s3Client;
        this.s3Presigner = s3Presigner;
        this.chunksRepo = chunksRepo;
        this.uploadsRepo = uploadsRepo;
        this.publisher = publisher;
        this.usersRepo = usersRepo;
    }

    private Optional<Users> findUser(UUID id) {
        return usersRepo.findById(id);
    }

    @Override
    public String bucketName() {
        return "CloudFlare";
    }

    @Override
    public UploadIdsDTO getS3UploadId(String fileName, BigInteger fileSize) {
        var securityContext = (MyUserDetails) Objects.requireNonNull(SecurityContextHolder.getContext().getAuthentication()).getPrincipal();
        assert securityContext != null;
        Optional<Users> user = findUser(securityContext.getId());
        if (user.isEmpty()) {
            throw new UserNotFound("USER NOT FOUND, CREATE ACCOUNT OR LOGIN TO CONTINUE", HttpStatus.NOT_FOUND);
        }

        CreateMultipartUploadResponse multiUploadResp = s3Client.createMultipartUpload(
                CreateMultipartUploadRequest.builder()
                        .key(fileName)
                        .bucket(bucket)
                        .build()
        );
        String uid = multiUploadResp.uploadId();
//        UploadIdsDTO ids = new UploadIdsDTO(fileName, uid);

        Uploads fileUpload = new Uploads();
        fileUpload.setUploadId(uid);
        fileUpload.setStatus(STATUS.PROCESSING);
        fileUpload.setFileName(fileName);
        fileUpload.setFileSize(fileSize);
        fileUpload.setUsers(user.get());
        uploadsRepo.save(fileUpload);
        return new UploadIdsDTO(fileName, uid, false, "UPLOAD ID GENERATED");
    }

    @Override
    public List<Integer> testChunk(String filename, BigInteger filesize) {
        Uploads uploads = uploadsRepo.findByFileNameAndFileSize(filename, filesize);
        if (uploads == null) {
            throw new ResourceNotFoundException("FILE NOT FOUNDED", HttpStatus.NOT_FOUND);
        }
        String id = uploads.getUploadId();
        System.out.println("founded " + id);
        ListPartsResponse uploadedChunks = s3Client.listParts(ListPartsRequest.builder()
                .bucket(bucket)
                .key(filename)
                .uploadId(id)
                .build());
        return uploadedChunks.parts().stream().map(Part::partNumber).toList();
    }

    @Override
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
        System.out.println("COMPLETED");
    }

    @Override
    public ResponseEntity<?> abortMultipartUpload(String uploadId, String filename) {

        System.out.println("Attempted");
        chunksRepo.deleteAllByUploadId(uploadId);
        uploadsRepo.deleteByUploadId(uploadId);

        try {
            ListPartsResponse uploadedChunks = s3Client.listParts(ListPartsRequest.builder()
                    .bucket(bucket)
                    .key(filename)
                    .uploadId(uploadId)
                    .build());

            uploadedChunks.parts().forEach(p->{
                System.out.println(p+" Already uploaded");
            });

            if (!uploadedChunks.parts().isEmpty()) abortS3Upload(uploadId, filename);
            return ResponseEntity.ok().build();
        } catch (S3Exception e) {
            System.out.println("s3err -> "+e.getMessage());
            throw new ResourceNotFoundException(e.getMessage(), HttpStatus.NOT_FOUND);
        }
    }


    @Override
    public void abortS3Upload(String uploadId, String filename) {
        AbortMultipartUploadResponse abortUpload = s3Client.abortMultipartUpload(
                AbortMultipartUploadRequest.builder()
                        .bucket(bucket)
                        .uploadId(uploadId)
                        .key(filename)
                        .build());
    }

    @Override
    @Transactional
    public void completePresignedUpload(String filename, Integer partnumber, String uploadId, String etag, Integer totalPartNumber) {

        Chunks completedChunks = new Chunks();

        completedChunks.setFilename(filename);
        completedChunks.setUploadId(uploadId);
        completedChunks.setEtag(etag);
        completedChunks.setPartNumber(partnumber);
        completedChunks.setStatus(ChunkStatus.UPLOADED);

        chunksRepo.save(completedChunks);

        long count = chunksRepo.countByUploadId(uploadId);

        if (count < totalPartNumber) return;
        publisher.publishEvent(new UploadIdsDTO(filename, uploadId, false, "UPLOAD READY"));
    }


    @Override
    public String getChunksPresignedUrl(String filename, Integer partnumber, String uploadId) {

        try {
            UploadPartRequest uploadPartRequest =
                    UploadPartRequest.builder()
                            .bucket(bucket)
                            .key(filename)
                            .uploadId(uploadId)
                            .partNumber(partnumber)
                            .build();

            UploadPartPresignRequest presignRequest =
                    UploadPartPresignRequest.builder()
                            .signatureDuration(Duration.ofMinutes(10))
                            .uploadPartRequest(uploadPartRequest)
                            .build();

            PresignedUploadPartRequest presignedRequest =
                    s3Presigner.presignUploadPart(presignRequest);

            return presignedRequest.url().toString();
        } catch (S3Exception e) {
            throw new RuntimeException(e);
        }

    }


    @Override
    public ResponseEntity<?> getUnfinishedFileUpload() {
        List<CompletedChunks> inProgressFiles = new ArrayList<>();
        List<Uploads> processingUploads = uploadsRepo.getAllByStatus(STATUS.PROCESSING);

        for (Uploads uploadedPart : processingUploads) {
            ListPartsResponse uploadedChunks = s3Client.listParts(ListPartsRequest.builder()
                    .bucket(bucket)
                    .key(uploadedPart.getFileName())
                    .uploadId(uploadedPart.getUploadId())
                    .build());
            List<Integer> parts = uploadedChunks.parts().stream().map(Part::partNumber).toList();

            CompletedChunks processingFiles = new CompletedChunks();
            processingFiles.setCompletedPart(parts);
            processingFiles.setFileSize(uploadedPart.getFileSize());
            processingFiles.setUploadId(uploadedPart.getUploadId());
            processingFiles.setFileName(uploadedPart.getFileName());
            inProgressFiles.add(processingFiles);
        }

        if (processingUploads.isEmpty()) return ResponseEntity.ok(Collections.EMPTY_LIST);

        return ResponseEntity.ok().body(inProgressFiles);
    }
}
