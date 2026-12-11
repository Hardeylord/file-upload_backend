package com.merging.chunks.service;

import com.merging.chunks.dto.VideoCardDTO;
import com.merging.chunks.dto.VideoResponse;
import com.merging.chunks.model.Video;
import com.merging.chunks.model.VideoTranscript;
import com.merging.chunks.repo.VideoRepo;
import com.merging.chunks.repo.VideoTranscriptRepo;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class VideoService {

    private final String CLOUD_FRONT_URL = System.getenv("AWS_CLOUDFRONT_URL");
    private final String R2_PUBLIC_URL = System.getenv("R2_PUBLIC_URL");
    private final VideoRepo videoRepo;
    private final VectorStore vectorStore;
    private final VideoTranscriptRepo transcriptRepo;

    public VideoService(VideoRepo videoRepo, VectorStore vectorStore, VideoTranscriptRepo transcriptRepo) {
        this.videoRepo = videoRepo;
        this.vectorStore = vectorStore;
        this.transcriptRepo = transcriptRepo;
    }

    public ResponseEntity<List<VideoCardDTO>> getAllVideos () {
        List<Video> videos = videoRepo.findAll();
        List<VideoCardDTO> allVideos = videoRepo.getAllVideos();
        return ResponseEntity.ok(allVideos);
    }

    public VideoResponse videoStream(String id) {
        Video video = videoRepo.findById(id).orElseThrow(()-> new RuntimeException("NO SUCH VIDEO"));
        List<VideoTranscript> videoTranscripts = transcriptRepo.findAllByVideo(id);
        return new VideoResponse(
                video.getId(),
                video.getTitle(),
                video.getDescription(),
                video.getCategories(),
                R2_PUBLIC_URL + video.getMasterplaylist(),
                video.getDuration(),
                video.getResolutions(),
                videoTranscripts
        );
    }

    public void videoTranscript(String id) {

    }

    public List<VideoCardDTO> videoSimilaritySearch(String searchRequest) {
        List<Document> relevantChunks = vectorStore.similaritySearch(
                SearchRequest.builder()
                        .topK(4)
                        .query(searchRequest)
                        .build()
        );

        if (relevantChunks.isEmpty()) {
            return Collections.emptyList();
        }

        List<String> searchResultId = relevantChunks.stream().map(doc->
            doc.getMetadata().get("video_id").toString()
        ).distinct().toList();

        Map<String, Video> videos = videoRepo.findAllById(searchResultId).stream()
                .collect(Collectors.toMap(Video::getId, Function.identity()));

        return searchResultId.stream()
                .map(videos::get)
                .filter(Objects::nonNull)
                .map(video -> new VideoCardDTO(
                        video.getId(),
                        video.getTitle(),
                        video.getThumbnail(),
                        video.getDuration()
                ))
                .toList();
    }
}
