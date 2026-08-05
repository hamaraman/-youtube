package com.example.demo.dto.request;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 영상 수정 요청.
 * embedUrl/thumbnail 은 UrlValidator 로 별도 검증되며,
 * null 이면 기존 값을 유지(부분 수정), 빈 문자열이면 제거한다.
 */
public record VideoUpdateRequest(
    @NotBlank(message = "제목은 필수입니다.")
    @Size(max = 200, message = "제목은 200자 이하여야 합니다.")
    String title,
    @Size(max = 5000, message = "설명은 5000자 이하여야 합니다.")
    String description,
    String category,
    String visibility,
    String embedUrl,
    String thumbnail
) {}
