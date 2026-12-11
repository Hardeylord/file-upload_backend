package com.merging.chunks.service;

//import com.fasterxml.jackson.databind.DeserializationFeature;
//import com.fasterxml.jackson.databind.ObjectMapper;
import com.merging.chunks.dto.MyUserDetails;
import com.merging.chunks.exception.ResourceNotFoundException;
import com.merging.chunks.exception.UserNotFound;
import com.merging.chunks.model.Users;
import com.merging.chunks.repo.UsersRepo;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.DeserializationFeature;
import com.merging.chunks.dto.CompletedChunks;
import com.merging.chunks.dto.UploadIdsDTO;
import com.merging.chunks.enums.ChunkStatus;
import com.merging.chunks.enums.STATUS;
import com.merging.chunks.metadataDTO.Metadata;
import com.merging.chunks.metadataDTO.Variants;
import com.merging.chunks.model.Chunks;
import com.merging.chunks.model.Uploads;
import com.merging.chunks.model.Video;
import com.merging.chunks.repo.ChunksRepo;
import com.merging.chunks.repo.UploadsRepo;
import com.merging.chunks.repo.VideoRepo;
import org.springframework.ai.document.Document;
import org.springframework.ai.transformer.splitter.TextSplitter;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.*;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.*;
import tools.jackson.databind.ObjectReader;

import java.io.File;
import java.io.IOException;
import java.math.BigInteger;
import java.time.Duration;
import java.util.*;

@Service
public class S3MultipartService {

    private final String bucket = System.getenv("AWS_BUCKET");
    private final String CLOUD_FRONT_URL = System.getenv("AWS_CLOUDFRONT_URL");
    String filePath= "etub/";

    private final S3Client s3Client;
    private final S3Presigner s3Presigner;
    private final ChunksRepo chunksRepo;
    private final UploadsRepo uploadsRepo;
    private final VideoRepo videoRepo;
    private final ApplicationEventPublisher publisher;
    private final VectorStore vectorStore;
    private final ObjectMapper objectMapper;
    private final UsersRepo usersRepo;
    public S3MultipartService(@Qualifier("AWS_CLIENT") S3Client s3Client,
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


//    Generate Upload Id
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

    private Optional<Users> findUser(UUID id) {
        return usersRepo.findById(id);
    }

//    Returns Uploaded Chunk based on filename
    public List<Integer> testChunk(String filename, BigInteger filesize) {
       Uploads uploads = uploadsRepo.findByFileNameAndFileSize(filename, filesize);
        String id = uploads.getUploadId();
        System.out.println("founded " + id);
        ListPartsResponse uploadedChunks = s3Client.listParts(ListPartsRequest.builder()
                        .bucket(bucket)
                        .key(filename)
                        .uploadId(id)
                        .build());
        List<Integer> parts = uploadedChunks.parts().stream().map(Part::partNumber).toList();


            return parts;
    }

//    chunk -> server -> S3 upload
    public ResponseEntity<?> multipartUpload(MultipartFile file, String fileName, Integer partNumber, String uploadId, int totalChunksNumber) throws IOException {

        UploadPartResponse uploadPartResponse = s3Client.uploadPart(UploadPartRequest.builder()
                     .partNumber(partNumber)
                     .bucket(bucket)
                     .uploadId(uploadId)
                     .key(fileName)
                     .build(), RequestBody.fromBytes(file.getBytes()));
        String etag = uploadPartResponse.eTag().replace("\"", "");

        Chunks completedChunks = new Chunks();

        completedChunks.setFilename(fileName);
        completedChunks.setUploadId(uploadId);
        completedChunks.setEtag(etag);
        completedChunks.setPartNumber(partNumber);
        completedChunks.setStatus(ChunkStatus.UPLOADED);

        publisher.publishEvent(completedChunks);

        if (Objects.equals(partNumber, totalChunksNumber)) {
            try{
                completeMultipart(uploadId, fileName);
                return ResponseEntity.ok("FILE MERGED");
            } catch (Exception e) {
                System.out.println(e.getMessage());
                throw new RuntimeException(e);
            }
        }
        return ResponseEntity.ok("UPLOADED");
    }

//    Complete upload and call S3 to merge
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

//    Cancel upload and delete already uploaded chunks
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

//    method that calls S3 to abort upload
    public void abortS3Upload(String uploadId, String filename) {
        AbortMultipartUploadResponse abortUpload = s3Client.abortMultipartUpload(
                AbortMultipartUploadRequest.builder()
                        .bucket(bucket)
                        .uploadId(uploadId)
                        .key(filename)
                        .build());
    }

//    Saves metadata , checks if all part has been uploaded and merges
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

//    Generate Presigned URL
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

//    List Object In bucket V2
    public ResponseEntity<?> listObject(String folder) {

        if (!Objects.equals(folder, "null")) {
            try {
                ListObjectsV2Response objectsV2Response = s3Client.listObjectsV2(
                        ListObjectsV2Request.builder()
                                .bucket(bucket)
                                .prefix(folder)
                                .build()
                );
                List<String> files = objectsV2Response.contents()
                        .stream().map(S3Object::key).toList();

                return ResponseEntity.ok().body(files);
            } catch (S3Exception e) {
                System.out.println("UNABLE TO FETCH FILES"+ " : " +e.getMessage());
                throw new RuntimeException(e);
            }
        }

        try {
            ListObjectsV2Response objectsV2Response = s3Client.listObjectsV2(
                    ListObjectsV2Request.builder()
                            .bucket(bucket)
                            .build()
            );
            List<String> fileList = objectsV2Response.contents()
                    .stream().map(S3Object::key).toList();
            return ResponseEntity.ok(fileList);
        } catch (S3Exception e) {
            System.out.println("UNABLE TO FETCH FILES"+ " : " +e.getMessage());
            throw new RuntimeException(e);
        }
    }

//    Check for unfinished[STATUS=> UPLOADS.PROCESSING] uploads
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

//    Upload Transcoding to s3
    public ResponseEntity<?> uploadSegment(MultipartFile file) throws IOException {
        try {
            PutObjectResponse putObjectResponse = s3Client.putObject(
                    PutObjectRequest.builder()
                            .bucket(bucket)
                            .key(file.getOriginalFilename())
                            .build() ,
                    RequestBody.fromBytes(file.getBytes())
            );
            return ResponseEntity.ok("segment uploaded");
        } catch (S3Exception e) {
            throw new RuntimeException(e);
        }

    }

//    sync meta-data to db
    public ResponseEntity<?> synctodb(MultipartFile thumbnail, MultipartFile metadata, String key, String title, String description, List<String> categories) throws IOException {
        Metadata metadata1 = extractMetadata(metadata);
        String id = UUID.randomUUID().toString();
        generateEmbeddings(title, description, categories, id);
        List<String> variants = metadata1.getHls().getVariants().stream().map(Variants::getLabel).toList();
        if (key == null) key = metadata1.getFile().getName()+"/";
        Video videoMetadata = Video.builder()
                .id(id)
                .duration(metadata1.getVideo().getDurationSeconds())
                .filename(metadata1.getFile().getOriginalName())
                .title(title)
                .categories(categories)
                .description(description)
                .masterplaylist(metadata1.getFile().getName()+"/"+metadata1.getHls().getMasterPlaylist())
                .resolutions(variants)
//                .sizeMB(metadata1.getFile().getSizeMB())
                .thumbnail(CLOUD_FRONT_URL + key + thumbnail.getOriginalFilename())
                .build();
        videoRepo.save(videoMetadata);
        try {
                PutObjectResponse putObjectResponse = s3Client.putObject(
                        PutObjectRequest.builder()
                                .bucket(bucket)
                                .key(key+thumbnail.getOriginalFilename())
                                .build(),
                        RequestBody.fromBytes(thumbnail.getBytes())
                );
                return ResponseEntity.ok("Successfully synced meta-data to db");
            } catch (S3Exception | IOException e) {
                throw new RuntimeException(e);
            }
    }

    private void generateEmbeddings(String title, String description, List<String> categories, String id) {
        String content = """
                Title:%s
                Description:%s
                Categories:%s\s
               \s""".formatted(title, description, String.join(", ",categories));
        Document document = new Document(content,
                Map.of(
                        "video_id",id,
                        "video_title",title,
                        "video_categories",categories
                ));
        TextSplitter tokenTextSplitter = TokenTextSplitter.builder().build();
        vectorStore.accept(tokenTextSplitter.apply(List.of(document)));

    }

    Metadata extractMetadata(MultipartFile metadata) throws IOException  {
//        ObjectMapper objectMapper = new ObjectMapper();
//       objectMapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
//        return objectMapper.readValue(metadata.getInputStream(), Metadata.class);
        ObjectReader reader = objectMapper.readerFor(Metadata.class)
                .without(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);

        return reader.readValue(metadata.getInputStream());
    }
}
