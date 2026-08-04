package com.example.demo.dto.request;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
public record VideoUpdateRequest(
    @NotBlank(message = "제목은 필수입니다.")
    @Size(max = 200, message = "제목은 200자 이하여야 합니다.")
    String title,
    @Size(max = 5000, message = "설명은 5000자 이하여야 합니다.")
    String description,
    String category,
    String visibility
) {}
