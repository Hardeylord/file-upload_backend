package com.merging.chunks.controller;

import com.merging.chunks.BucketInterface;
import com.merging.chunks.dto.PresignedDTO;
import com.merging.chunks.dto.UploadIdsDTO;
import com.merging.chunks.service.BucketRouter;
import com.merging.chunks.service.DirService;
import com.merging.chunks.service.S3MultipartService;
import lombok.AllArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.math.BigInteger;
import java.util.Arrays;
import java.util.List;

@RestController
@RequestMapping("/file/")
@AllArgsConstructor
public class Controller {
    private final DirService dirService;
    private final S3MultipartService s3MultipartService;
    private final BucketRouter bucketRouter;
    private final String UPLOAD_DIRECTORY = "C:\\Users\\Administrator\\Desktop\\ServletJsp\\chunks\\src\\main\\resources\\uploads";


    @GetMapping("/hello")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<String> hello() {
        System.out.println("GOT TO ADMIN URL");
        return ResponseEntity.ok("PRIVATE URL");
    }

//    @GetMapping("/upload")
//    public ResponseEntity<?> checkChunk(@RequestParam Integer resumableChunkNumber, @RequestParam String resumableIdentifier, @RequestParam String resumableFilename) {
//        Path folder = Paths.get(UPLOAD_DIRECTORY,resumableIdentifier, "chunk-"+resumableChunkNumber);
//
//        boolean folderExist = Files.exists(folder);
//
//        if (folderExist) {
//            System.out.println("UPLOADED");
//            return ResponseEntity.ok("FILE FULLY UPLOADED");
//        } else {
//            return ResponseEntity.notFound().build();
//        }
//    }

    @PostMapping("/upload")
    public ResponseEntity<?> getChunk(@RequestParam("file") MultipartFile file,
                         @RequestParam String resumableIdentifier,
                         @RequestParam Integer resumableChunkNumber,
                         @RequestParam Integer resumableTotalChunks,
                         @RequestParam String resumableFilename) throws IOException {
       String resolved = dirService.uploadToDircectory(file, resumableFilename, resumableIdentifier, resumableChunkNumber, resumableTotalChunks);
        return ResponseEntity.ok("Saved to "+resolved);
    }


//    generate upload-ID
    @GetMapping("/CreateMultipartUpload")
    public ResponseEntity<UploadIdsDTO> createUploadId(@RequestParam("filename") String filename,
                                                       @RequestParam("filesize") BigInteger filesize) {
        BucketInterface selectedBucket = bucketRouter.route("CloudFlare");
        return ResponseEntity.ok(selectedBucket.getS3UploadId(filename, filesize));
    }

//    Chunk saving by server
    @PostMapping("/multipartUpload")
    public ResponseEntity<?> chunkUpload(@RequestParam("file") MultipartFile file,
                                         @RequestParam("filename") String filename,
                                         @RequestParam("partnumber") int partnumber,
                                         @RequestParam("uploadid") String uploadId,
                                         @RequestParam("totalparts") int totalparts) throws IOException {

       return s3MultipartService.multipartUpload(file,filename,partnumber,uploadId, totalparts);
    }

//    GET already uploaded chunk list
    @GetMapping("/testChunk")
    public ResponseEntity<?> checkUploadedChunk(@RequestParam("filename") String filename,
                                                @RequestParam("filesize") BigInteger filesize) {
        BucketInterface selectedBucket = bucketRouter.route("CloudFlare");
        return ResponseEntity.ok(selectedBucket.testChunk(filename, filesize));
    }

//    Cancel upload and remove from S3 Bucket
    @PostMapping("/cancelUpload")
    public ResponseEntity<?> abortMultipartUpload(@RequestParam("filename") String filename,
                                                  @RequestParam("uploadId") String uploadId) {
        BucketInterface selectedBucket = bucketRouter.route("CloudFlare");
        return selectedBucket.abortMultipartUpload(uploadId, filename);
    }

//    Save uploaded metadata with eTag from client
    @PostMapping("/presignedUploadChunks")
    public ResponseEntity<?> presignedUploadedChunks(@RequestParam("etag") String etag,
                                                     @RequestParam("filename") String filename,
                                                     @RequestParam("partnumber") int partnumber,
                                                     @RequestParam("uploadid") String uploadId,
                                                     @RequestParam("totalparts") int totalparts) {
        BucketInterface selectedBucket = bucketRouter.route("CloudFlare");
        selectedBucket
                .completePresignedUpload(filename, partnumber, uploadId, etag, totalparts);
        return ResponseEntity.ok("OK");
    }

//   Generate Presigned URL
    @GetMapping("/upload/generatePresignedUrl")
    public ResponseEntity<String> getPresignedUrl(@RequestParam("partnumber") Integer partnumber,
                                             @RequestParam("uploadId") String uploadId,
                                             @RequestParam("filename") String filename) {
        BucketInterface selectedBucket = bucketRouter.route("CloudFlare");
        String presignedUrl = selectedBucket
                .getChunksPresignedUrl(filename, partnumber, uploadId);

        PresignedDTO pdto = new PresignedDTO();
        pdto.setUrl(presignedUrl);
        pdto.setStatusResponse("UPLOADED");

        return ResponseEntity.ok().body(presignedUrl);
    }

    @GetMapping("/files")
    public ResponseEntity<?> getFiles(@RequestParam(required = false) String folder) {
//        System.out.println("FOLDER -> "+folder);
       return s3MultipartService.listObject(folder);
    }

    @GetMapping("/unfinishedUpload")
    public ResponseEntity<?> getUnfinishedFileUpload() {
        BucketInterface selectedBucket = bucketRouter.route("CloudFlare");
        return selectedBucket.getUnfinishedFileUpload();
    }

    @PutMapping("/upload-transcodesegment")
    public ResponseEntity<?> uploadTranscodedSegment(@RequestParam("file") MultipartFile file) throws IOException {
        return s3MultipartService.uploadSegment(file);
    }

    @PostMapping("save-metadata")
    public ResponseEntity<?> syncMetadata(@RequestParam("thumbnail") MultipartFile thumbnail,
                                          @RequestParam("metadata") MultipartFile metadata,
                                          @RequestParam("key") String key,
                                          @RequestParam("categories") List<String> categories,
                                          @RequestParam("title") String title,
                                          @RequestParam("description") String description) throws IOException {
        return s3MultipartService.synctodb(thumbnail, metadata, key, title, description, categories);
    }
}




