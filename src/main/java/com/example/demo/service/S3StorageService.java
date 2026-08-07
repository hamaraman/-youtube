package com.example.demo.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PresignedGetObjectRequest;

import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;

@Service
public class S3StorageService {

    /** 비공개 영상 presigned GET URL 기본 TTL. 영상 평균 시청 시간 고려 — 만료 시 프론트 폴백으로 재발급. */
    static final Duration DEFAULT_PRESIGN_TTL = Duration.ofMinutes(120);

    private final S3Client s3Client;
    private final S3Presigner s3Presigner;
    private final String bucket;
    private final String publicUrl;
    private final boolean configured;

    public S3StorageService(
            @Value("${minio.endpoint:}") String endpoint,
            @Value("${minio.access-key:}") String accessKey,
            @Value("${minio.secret-key:}") String secretKey,
            @Value("${minio.bucket:}") String bucket,
            @Value("${minio.public-url:}") String publicUrl
    ) {
        this.bucket = bucket;
        String trimmedPublicUrl = publicUrl.endsWith("/") ? publicUrl.substring(0, publicUrl.length() - 1) : publicUrl;
        this.publicUrl = trimmedPublicUrl;
        this.configured = !endpoint.isBlank() && !accessKey.isBlank() && !secretKey.isBlank()
                && !bucket.isBlank() && !publicUrl.isBlank();

        System.out.println("[MinIO] configured=" + configured + " endpoint=" + endpoint + " bucket=" + bucket);
        if (configured) {
            this.s3Client = S3Client.builder()
                    .endpointOverride(URI.create(endpoint))
                    .credentialsProvider(StaticCredentialsProvider.create(
                            AwsBasicCredentials.create(accessKey, secretKey)))
                    .region(Region.of("auto"))
                    .serviceConfiguration(S3Configuration.builder()
                            .pathStyleAccessEnabled(true)
                            .checksumValidationEnabled(false)
                            .chunkedEncodingEnabled(false)
                            .build())
                    .build();
            this.s3Presigner = S3Presigner.builder()
                    .endpointOverride(URI.create(endpoint))
                    .credentialsProvider(StaticCredentialsProvider.create(
                            AwsBasicCredentials.create(accessKey, secretKey)))
                    .region(Region.of("auto"))
                    .serviceConfiguration(S3Configuration.builder()
                            .pathStyleAccessEnabled(true)
                            .build())
                    .build();
        } else {
            this.s3Client = null;
            this.s3Presigner = null;
        }
    }

    public boolean isConfigured() {
        return configured;
    }

    public String upload(Path localFile, String key, String contentType) throws Exception {
        System.out.println("[MinIO] Uploading: " + key);
        s3Client.putObject(
                PutObjectRequest.builder()
                        .bucket(bucket)
                        .key(key)
                        .contentType(contentType)
                        .build(),
                localFile
        );
        // 반환값을 key로 저장하면, 응답 시점에 공개/비공개 여부로 URL을 조립할 수 있다.
        return key;
    }

    /** 공개 영상: 퍼블릭 read용 영구 URL 조립. */
    public String publicUrlOf(String key) {
        if (key == null || key.isBlank()) return null;
        return publicUrl + "/" + key;
    }

    /** 비공개 영상: presigned GET URL 발급. ttl null 시 DEFAULT_PRESIGN_TTL(2h). */
    public String presignedGetUrl(String key, Duration ttl) {
        if (!configured || key == null || key.isBlank()) return null;
        Duration effective = (ttl == null) ? DEFAULT_PRESIGN_TTL : ttl;
        GetObjectPresignRequest preq = GetObjectPresignRequest.builder()
                .signatureDuration(effective)
                .getObjectRequest(b -> b.bucket(bucket).key(key))
                .build();
        PresignedGetObjectRequest pre = s3Presigner.presignGetObject(preq);
        return pre.url().toString();
    }

    /**
     * DB에 저장된 값(과거엔 퍼블릭 URL, 현재는 key)에서 S3 key를 추출.
     * 퍼블릭 URL 접두사(publicUrl)로 시작하면 그 뒤를 key로, 아니면 이미 key/로컬 경로로 간주.
     */
    public String keyFromStored(String stored) {
        if (stored == null || stored.isBlank()) return null;
        if (publicUrl != null && !publicUrl.isBlank() && stored.startsWith(publicUrl + "/")) {
            return stored.substring(publicUrl.length() + 1);
        }
        return stored;
    }

    /** 로컬 서빙 경로(/uploads/...)인지 — VideoAccessFilter가 보호하는 경로. */
    public static boolean isLocalServePath(String value) {
        return value != null && value.startsWith("/uploads/");
    }

    /**
     * MinIO 객체 존재 확인(관리자 파손 영상 감지용).
     * configured 가 아니거나 key 가 로컬/빈 값이면 true(검사 불가 → 정상으로 간주).
     * HEAD 요청; NoSuchKey 면 false 반환.
     */
    public boolean objectExists(String key) {
        if (!configured || key == null || key.isBlank()) return true;
        String k = keyFromStored(key);
        if (k == null || k.startsWith("/uploads/")) return true;
        try {
            s3Client.headObject(HeadObjectRequest.builder().bucket(bucket).key(k).build());
            return true;
        } catch (NoSuchKeyException e) {
            return false;
        } catch (Exception e) {
            return true; // 검사 실패 시 정상으로 간주(오탐지 방지)
        }
    }

    public void download(String key, Path dest) throws Exception {
        s3Client.getObject(
                GetObjectRequest.builder()
                        .bucket(bucket)
                        .key(key)
                        .build(),
                dest
        );
    }

    public void delete(String urlOrKey) {
        if (!configured || urlOrKey == null || urlOrKey.isBlank()) return;
        String key = keyFromStored(urlOrKey);
        // 로컬 경로(/uploads/...)는 MinIO 객체가 아니므로 삭제 스킵.
        if (key == null || key.startsWith("/uploads/")) return;
        try {
            s3Client.deleteObject(DeleteObjectRequest.builder()
                    .bucket(bucket)
                    .key(key)
                    .build());
        } catch (Exception ignored) {}
    }
}
